package com.egoriku.opencodego.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/** Parsed response of `POST https://opencode.ai/console/auth/device/code`. */
data class DeviceCodeResult(
    val deviceCode: String?,
    val userCode: String?,
    val verificationUrl: String?,
    val expiresInSeconds: Long,
    val intervalSeconds: Long,
    val errorMessage: String?,
)

/** Parsed response of `POST https://opencode.ai/console/auth/device/token`. */
data class OAuthTokenResult(
    val accessToken: String?,
    val refreshToken: String?,
    val expiresInSeconds: Long,
    val orgId: String?,
    val error: String?,
    val errorDescription: String?,
)

/**
 * Parses responses of the OpenCode Console OAuth device flow (RFC 8628).
 *
 * The device flow is shared by OpenCode Console and OpenCode Go; both
 * platforms only perform the HTTP calls natively and parse them here.
 */
class AuthParser {
    fun parseDeviceCode(json: String): DeviceCodeResult = try {
        val root = Json.parseToJsonElement(json).jsonObject
        val deviceCode = root.optionalString("device_code")
        val userCode = root.optionalString("user_code")
        val verification = root.optionalString("verification_uri_complete")
            ?: root.optionalString("verification_uri")
        if (deviceCode == null || userCode == null || verification == null) {
            throw IllegalArgumentException("Incomplete device code response")
        }
        DeviceCodeResult(
            deviceCode = deviceCode,
            userCode = userCode,
            verificationUrl = resolveVerificationUrl(verification),
            expiresInSeconds = root.positiveLong("expires_in", DEFAULT_EXPIRES_IN_SECONDS),
            intervalSeconds = root.positiveLong("interval", DEFAULT_INTERVAL_SECONDS),
            errorMessage = null,
        )
    } catch (e: Exception) {
        DeviceCodeResult(
            deviceCode = null,
            userCode = null,
            verificationUrl = null,
            expiresInSeconds = DEFAULT_EXPIRES_IN_SECONDS,
            intervalSeconds = DEFAULT_INTERVAL_SECONDS,
            errorMessage = e.message ?: "Invalid response",
        )
    }

    fun parseToken(json: String): OAuthTokenResult = try {
        val root = Json.parseToJsonElement(json).jsonObject
        val error = root.optionalString("error")
        if (error != null) {
            OAuthTokenResult(
                accessToken = null,
                refreshToken = null,
                expiresInSeconds = DEFAULT_TOKEN_LIFETIME_SECONDS,
                orgId = null,
                error = error,
                errorDescription = root.optionalString("error_description"),
            )
        } else {
            OAuthTokenResult(
                accessToken = root.optionalString("access_token"),
                refreshToken = root.optionalString("refresh_token"),
                expiresInSeconds = root.positiveLong("expires_in", DEFAULT_TOKEN_LIFETIME_SECONDS),
                orgId = root.optionalString("org_id"),
                error = null,
                errorDescription = null,
            )
        }
    } catch (e: Exception) {
        OAuthTokenResult(
            accessToken = null,
            refreshToken = null,
            expiresInSeconds = DEFAULT_TOKEN_LIFETIME_SECONDS,
            orgId = null,
            error = "invalid_response",
            errorDescription = e.message ?: "Invalid response",
        )
    }

    private fun JsonObject.optionalString(key: String): String? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        return primitive.takeIf { it.isString }?.content
    }

    private fun JsonObject.positiveLong(key: String, fallback: Long): Long {
        val primitive = this[key] as? JsonPrimitive ?: return fallback
        val value = primitive.content.toLongOrNull() ?: return fallback
        return value.takeIf { it > 0L } ?: fallback
    }

    private fun resolveVerificationUrl(value: String): String = when {
        value.startsWith("https://") || value.startsWith("http://") -> value
        value.startsWith("/") -> "$OPENCODE_ORIGIN$value"
        else -> "$OPENCODE_ORIGIN/$value"
    }

    private companion object {
        const val OPENCODE_ORIGIN = "https://opencode.ai"
        const val DEFAULT_EXPIRES_IN_SECONDS = 600L
        const val DEFAULT_INTERVAL_SECONDS = 5L
        const val DEFAULT_TOKEN_LIFETIME_SECONDS = 3600L
    }
}
