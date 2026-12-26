package com.egoriku.opencodegostatus.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.egoriku.opencodego.domain.StatusParser
import com.egoriku.opencodego.domain.UsageLevel
import com.egoriku.opencodego.domain.UsageWindow
import com.egoriku.opencodegostatus.R
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Native HTTP client; parsing and domain rules come from the shared KMP module. */
class StatusRepository(context: Context) {
    private val appContext = context.applicationContext
    private val store = SettingsStore(appContext)
    private val auth = AuthRepository(appContext)

    /**
     * Fetches the status endpoint and persists either the raw body or a normalized error.
     * OAuth is the primary credential; the manual API key is used as a fallback.
     */
    suspend fun refresh(): Boolean = withContext(Dispatchers.IO) {
        var sessionRejected = false
        var oauthForbidden = false

        if (auth.isSignedIn()) {
            try {
                val accessToken = auth.freshAccessToken()
                if (accessToken != null) {
                    var result = fetchStatus(accessToken, store.oauthOrgId)
                    if (result is FetchResult.Unauthorized || result is FetchResult.Forbidden) {
                        val refreshed = auth.freshAccessToken(force = true)
                        if (refreshed != null) {
                            result = fetchStatus(refreshed, store.oauthOrgId)
                        }
                    }
                    when (result) {
                        is FetchResult.Ok -> {
                            store.saveSnapshot(result.body, System.currentTimeMillis())
                            checkThresholds(result.body)
                            return@withContext true
                        }
                        is FetchResult.Unauthorized -> {
                            auth.signOut()
                            sessionRejected = true
                        }
                        is FetchResult.Forbidden -> {
                            oauthForbidden = true
                        }
                        is FetchResult.Failed -> {
                            store.saveError(result.kind, result.detail)
                            return@withContext false
                        }
                    }
                }
            } catch (e: SignedOutException) {
                sessionRejected = true
            } catch (e: AuthException) {
                store.saveError(StoredErrorKind.OTHER, e.message)
                return@withContext false
            } catch (e: IOException) {
                store.saveError(StoredErrorKind.NETWORK, e.message ?: e.javaClass.simpleName)
                return@withContext false
            }
        }

        val key = store.apiKey.trim()
        if (key.isEmpty()) {
            val kind = when {
                sessionRejected -> StoredErrorKind.SESSION_EXPIRED
                oauthForbidden -> StoredErrorKind.NO_GO_SUBSCRIPTION
                else -> StoredErrorKind.NOT_CONFIGURED
            }
            store.saveError(kind)
            return@withContext false
        }

        when (val result = fetchStatus(key, null)) {
            is FetchResult.Ok -> {
                store.saveSnapshot(result.body, System.currentTimeMillis())
                checkThresholds(result.body)
                true
            }
            is FetchResult.Unauthorized -> {
                store.saveError(StoredErrorKind.INVALID_KEY)
                false
            }
            is FetchResult.Forbidden -> {
                store.saveError(StoredErrorKind.NO_GO_SUBSCRIPTION)
                false
            }
            is FetchResult.Failed -> {
                store.saveError(result.kind, result.detail)
                false
            }
        }
    }

    private sealed class FetchResult {
        data class Ok(val body: String) : FetchResult()
        data object Unauthorized : FetchResult()
        data object Forbidden : FetchResult()
        data class Failed(val kind: StoredErrorKind, val detail: String?) : FetchResult()
    }

    private fun fetchStatus(token: String, orgId: String?): FetchResult {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(STATUS_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", AuthRepository.USER_AGENT)
                if (!orgId.isNullOrBlank()) setRequestProperty("x-org-id", orgId)
            }

            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_UNAUTHORIZED) return FetchResult.Unauthorized
            if (code == HttpURLConnection.HTTP_FORBIDDEN) return FetchResult.Forbidden
            if (code != HttpURLConnection.HTTP_OK) {
                return FetchResult.Failed(StoredErrorKind.SERVER, code.toString())
            }

            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val parsed = StatusParser().parse(body)
            if (parsed.snapshot == null) {
                return FetchResult.Failed(StoredErrorKind.INVALID_RESPONSE, parsed.errorMessage)
            }
            return FetchResult.Ok(body)
        } catch (e: IOException) {
            return FetchResult.Failed(StoredErrorKind.NETWORK, e.message ?: e.javaClass.simpleName)
        } finally {
            connection?.disconnect()
        }
    }

    private fun checkThresholds(body: String) {
        if (!store.thresholdAlerts) return
        val snapshot = StatusParser().parse(body).snapshot ?: return
        val previous = ThresholdMonitor.levels
        ThresholdMonitor.levels = snapshot.windows.associate { it.id to it.level }
        snapshot.windows.forEach { window ->
            val old = previous[window.id] ?: return@forEach
            val crossed = (old == UsageLevel.NORMAL &&
                (window.level == UsageLevel.WARNING || window.level == UsageLevel.CRITICAL)) ||
                (old == UsageLevel.WARNING && window.level == UsageLevel.CRITICAL)
            if (crossed) notifyThreshold(window)
        }
    }

    private fun notifyThreshold(window: UsageWindow) {
        val context = appContext
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return

        val manager = NotificationManagerCompat.from(context)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(
                    ALERT_CHANNEL_ID,
                    context.getString(R.string.notification_channel),
                    NotificationManager.IMPORTANCE_DEFAULT,
                )
            )
        }
        val title = AppStrings(Localization.localizedContext(context, store.language))
            .windowTitle(window.id)
        val text = context.getString(R.string.alert_threshold, title, window.percent)
        val notification = NotificationCompat.Builder(context, ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_gauge)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(text)
            .setAutoCancel(true)
            .build()
        manager.notify(ALERT_NOTIFICATION_ID + window.percent, notification)
    }

    private object ThresholdMonitor {
        var levels: Map<String, UsageLevel> = emptyMap()
    }

    companion object {
        const val STATUS_URL = "https://opencode.ai/console/api/go/status"
        private const val TIMEOUT_MS = 20_000
        private const val ALERT_CHANNEL_ID = "opencode_go_alerts"
        private const val ALERT_NOTIFICATION_ID = 1000
    }
}
