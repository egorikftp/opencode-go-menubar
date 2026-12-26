package com.egoriku.opencodegostatus.data

import android.content.Context
import com.egoriku.opencodego.domain.AuthParser
import com.egoriku.opencodego.domain.OAuthTokenResult
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class DeviceAuthorization(
    val deviceCode: String,
    val userCode: String,
    val verificationUrl: String,
    val expiresAtMillis: Long,
    val intervalSeconds: Long,
)

class AuthException(message: String) : Exception(message)

/** Raised when the stored OAuth session was revoked or expired; tokens are cleared. */
class SignedOutException : Exception("signed_out")

/**
 * OpenCode Console OAuth 2.0 device authorization flow (RFC 8628) used by
 * OpenCode Go. Tokens are stored in [SettingsStore]; access tokens are
 * refreshed single-flight before expiry and whenever the API returns 401.
 */
class AuthRepository(context: Context) {
    private val store = SettingsStore(context.applicationContext)
    private val parser = AuthParser()

    fun isSignedIn(): Boolean = store.hasOAuth

    suspend fun requestDeviceCode(): DeviceAuthorization = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("client_id", CLIENT_ID)
            .put("supports_org_scope", true)
            .toString()
        val response = postJson(DEVICE_CODE_URL, body)
        val parsed = parser.parseDeviceCode(response.body)
        val deviceCode = parsed.deviceCode
        val userCode = parsed.userCode
        val verificationUrl = parsed.verificationUrl
        if (response.code != HttpURLConnection.HTTP_OK || deviceCode == null ||
            userCode == null || verificationUrl == null
        ) {
            throw AuthException(parsed.errorMessage ?: "HTTP ${response.code}")
        }
        DeviceAuthorization(
            deviceCode = deviceCode,
            userCode = userCode,
            verificationUrl = verificationUrl,
            expiresAtMillis = System.currentTimeMillis() + parsed.expiresInSeconds * 1000L,
            intervalSeconds = parsed.intervalSeconds,
        )
    }

    suspend fun pollToken(deviceCode: String): OAuthTokenResult = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("grant_type", DEVICE_GRANT_TYPE)
            .put("device_code", deviceCode)
            .put("client_id", CLIENT_ID)
            .toString()
        val response = postJson(DEVICE_TOKEN_URL, body)
        // Transient failures while the user is finishing browser authorization must not
        // abort the device flow; surface them as IO errors so polling can retry.
        if (response.code == 408 || response.code >= 500) {
            throw IOException("HTTP ${response.code}")
        }
        val parsed = parser.parseToken(response.body)
        if (response.code == 429 && parsed.error == null) {
            return@withContext OAuthTokenResult(
                accessToken = null,
                refreshToken = null,
                expiresInSeconds = 0L,
                orgId = null,
                error = "slow_down",
                errorDescription = "HTTP 429",
            )
        }
        if (response.code != HttpURLConnection.HTTP_OK &&
            response.code != HttpURLConnection.HTTP_BAD_REQUEST &&
            response.code != 429
        ) {
            throw IOException("HTTP ${response.code}")
        }
        parsed
    }

    suspend fun completeSignIn(token: OAuthTokenResult): Boolean = withContext(Dispatchers.IO) {
        val accessToken = token.accessToken ?: return@withContext false
        val fallbackRefresh = store.oauthRefreshToken
        val refreshToken = token.refreshToken?.takeIf { it.isNotBlank() } ?: fallbackRefresh
        if (refreshToken.isBlank()) return@withContext false
        val orgId = token.orgId ?: store.oauthOrgId
        // Save tokens immediately; fetching the account email is best-effort and must
        // not delay or block completing sign-in.
        store.saveOAuthTokens(
            accessToken = accessToken,
            refreshToken = refreshToken,
            expiresAtMillis = System.currentTimeMillis() + token.expiresInSeconds * 1000L,
            orgId = orgId,
            email = store.oauthEmail,
        )
        true
    }

    /** Best-effort profile lookup after sign-in; ignores sessions that changed meanwhile. */
    suspend fun fetchAndStoreEmail(expectedAccessToken: String): String? = withContext(Dispatchers.IO) {
        val email = fetchEmail(expectedAccessToken) ?: return@withContext null
        if (store.oauthAccessToken == expectedAccessToken) {
            store.oauthEmail = email
            email
        } else {
            null
        }
    }

    /**
     * Returns a valid access token, refreshing it when it is close to expiry
     * or when [force] is set. [staleToken] is the token a caller just saw rejected;
     * if another refresh already replaced it, that newer token is returned instead of
     * rotating the single-use refresh token a second time.
     * Returns null when no OAuth session is stored.
     * Throws [SignedOutException] when the refresh token is no longer valid.
     */
    suspend fun freshAccessToken(force: Boolean = false, staleToken: String? = null): String? {
        if (!store.hasOAuth) return null
        val observedAccess = store.oauthAccessToken
        val expectedStale = staleToken ?: observedAccess
        if (!force && isFresh(observedAccess)) {
            return observedAccess
        }
        if (force && observedAccess.isNotBlank() && observedAccess != expectedStale &&
            isFresh(observedAccess)
        ) {
            return observedAccess
        }
        // Refresh tokens are single-use and rotate; serialize refreshes so concurrent
        // callers (timer, widget action, WorkManager) cannot invalidate each other.
        return refreshMutex.withLock {
            withContext(Dispatchers.IO) {
                if (!store.hasOAuth) return@withContext null
                val access = store.oauthAccessToken
                if (access.isNotBlank() && isFresh(access) && (!force || access != expectedStale)) {
                    return@withContext access
                }
                val refreshToken = store.oauthRefreshToken
                if (refreshToken.isBlank()) {
                    clearSessionAndThrow()
                }
                val body = JSONObject()
                    .put("grant_type", "refresh_token")
                    .put("refresh_token", refreshToken)
                    .put("client_id", CLIENT_ID)
                    .toString()
                val response = postJson(DEVICE_TOKEN_URL, body)
                val parsed = parser.parseToken(response.body)
                if (response.code == HttpURLConnection.HTTP_UNAUTHORIZED || parsed.error == "invalid_grant") {
                    // Only clear the session if the tokens we tried are still stored. If
                    // another process already rotated them, keep the fresh session.
                    if (store.oauthRefreshToken != refreshToken) {
                        val latest = store.oauthAccessToken
                        if (latest.isNotBlank() && isFresh(latest)) {
                            return@withContext latest
                        }
                        throw SignedOutException()
                    }
                    clearSessionAndThrow()
                }
                if (response.code == 429 || response.code == 408 || response.code >= 500) {
                    throw IOException("HTTP ${response.code}")
                }
                val newAccess = parsed.accessToken
                if (response.code != HttpURLConnection.HTTP_OK || newAccess.isNullOrBlank()) {
                    throw AuthException(parsed.errorDescription ?: parsed.error ?: "HTTP ${response.code}")
                }
                val rotatedRefresh = parsed.refreshToken?.takeIf { it.isNotBlank() } ?: refreshToken
                val orgId = parsed.orgId ?: store.oauthOrgId
                store.saveOAuthTokens(
                    accessToken = newAccess,
                    refreshToken = rotatedRefresh,
                    expiresAtMillis = System.currentTimeMillis() + parsed.expiresInSeconds * 1000L,
                    orgId = orgId,
                    email = store.oauthEmail,
                )
                newAccess
            }
        }
    }

    private fun isFresh(accessToken: String): Boolean =
        accessToken.isNotBlank() &&
            store.oauthExpiresAtMillis > System.currentTimeMillis() + REFRESH_WINDOW_MS

    /** Best-effort server-side revocation of the refresh token before local cleanup. */
    suspend fun revoke() = withContext(Dispatchers.IO) {
        val refresh = store.oauthRefreshToken
        if (refresh.isBlank()) return@withContext
        val body = buildString {
            append("token=").append(URLEncoder.encode(refresh, "UTF-8"))
            append("&token_type_hint=refresh_token")
            append("&client_id=").append(URLEncoder.encode(CLIENT_ID, "UTF-8"))
        }
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(REVOKE_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = REVOKE_TIMEOUT_MS
                readTimeout = REVOKE_TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                setRequestProperty("User-Agent", USER_AGENT)
            }
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            connection.responseCode
        } catch (_: Exception) {
            // Revocation is best-effort; local credentials are removed regardless.
        } finally {
            connection?.disconnect()
        }
    }

    fun signOut() {
        store.clearOAuth()
    }

    private fun clearSessionAndThrow(): Nothing {
        store.clearOAuth()
        throw SignedOutException()
    }

    private fun fetchEmail(accessToken: String): String? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(USER_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("Authorization", "Bearer $accessToken")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", USER_AGENT)
            }
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            JSONObject(body).optString("email").takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    private data class HttpResponse(val code: Int, val body: String)

    private fun postJson(url: String, body: String): HttpResponse {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = false
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", USER_AGENT)
            }
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val responseBody = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            return HttpResponse(code, responseBody)
        } catch (e: IOException) {
            throw e
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        const val CLIENT_ID = "opencode-cli"
        const val ORIGIN = "https://opencode.ai/console"
        const val DEVICE_CODE_URL = "$ORIGIN/auth/device/code"
        const val DEVICE_TOKEN_URL = "$ORIGIN/auth/device/token"
        const val USER_URL = "$ORIGIN/api/user"
        const val REVOKE_URL = "$ORIGIN/auth/oauth/revoke"
        const val DEVICE_GRANT_TYPE = "urn:ietf:params:oauth:grant-type:device_code"
        const val USER_AGENT = "OpenCodeGoStatus-Android/0.1"
        private const val TIMEOUT_MS = 20_000
        private const val REVOKE_TIMEOUT_MS = 5_000
        private val refreshMutex = Mutex()
        private const val REFRESH_WINDOW_MS = 5 * 60 * 1000L
    }
}
