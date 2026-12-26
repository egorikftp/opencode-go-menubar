package com.egoriku.opencodegostatus.data

import android.content.Context
import com.egoriku.opencodego.domain.StatusParser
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

    companion object {
        const val STATUS_URL = "https://opencode.ai/console/api/go/status"
        private const val TIMEOUT_MS = 20_000
    }
}
