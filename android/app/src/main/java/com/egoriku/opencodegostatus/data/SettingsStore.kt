package com.egoriku.opencodegostatus.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.egoriku.opencodego.domain.StatusParser
import com.egoriku.opencodego.domain.StatusSnapshot

enum class StoredErrorKind {
    NOT_CONFIGURED,
    INVALID_KEY,
    SESSION_EXPIRED,
    NO_GO_SUBSCRIPTION,
    INVALID_RESPONSE,
    NETWORK,
    SERVER,
    OTHER;

    companion object {
        fun fromName(value: String?): StoredErrorKind? =
            entries.firstOrNull { it.name == value }
    }
}

enum class WidgetFormat {
    FULL,
    MONTH;

    companion object {
        fun fromName(value: String?): WidgetFormat =
            entries.firstOrNull { it.name == value } ?: FULL
    }
}

enum class RefreshFeedback {
    NONE,
    UPDATED,
    FAILED;

    companion object {
        fun fromName(value: String?): RefreshFeedback =
            entries.firstOrNull { it.name == value } ?: NONE
    }
}

data class WidgetState(
    val snapshot: StatusSnapshot?,
    val updatedAtMillis: Long?,
    val errorKind: StoredErrorKind?,
    val errorDetail: String?,
    val refreshFeedback: RefreshFeedback,
)

class SettingsStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val securePrefs: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            appContext,
            SECURE_PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    init {
        migrateLegacySecrets()
    }

    private fun migrateLegacySecrets() {
        listOf(KEY_API_KEY, KEY_OAUTH_ACCESS, KEY_OAUTH_REFRESH).forEach { key ->
            val legacy = prefs.getString(key, null)
            if (legacy != null) {
                if (legacy.isNotEmpty() && securePrefs.getString(key, null) == null) {
                    securePrefs.edit().putString(key, legacy).apply()
                }
                prefs.edit().remove(key).apply()
            }
        }
        prefs.edit().remove("refreshing").apply()
    }

    var apiKey: String
        get() = securePrefs.getString(KEY_API_KEY, "").orEmpty()
        set(value) = securePrefs.edit().putString(KEY_API_KEY, value).apply()

    var oauthAccessToken: String
        get() = securePrefs.getString(KEY_OAUTH_ACCESS, "").orEmpty()
        set(value) = securePrefs.edit().putString(KEY_OAUTH_ACCESS, value).apply()

    var oauthRefreshToken: String
        get() = securePrefs.getString(KEY_OAUTH_REFRESH, "").orEmpty()
        set(value) = securePrefs.edit().putString(KEY_OAUTH_REFRESH, value).apply()

    var oauthExpiresAtMillis: Long
        get() = prefs.getLong(KEY_OAUTH_EXPIRES_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_OAUTH_EXPIRES_AT, value).apply()

    var oauthOrgId: String?
        get() = prefs.getString(KEY_OAUTH_ORG_ID, null)
        set(value) = prefs.edit().putString(KEY_OAUTH_ORG_ID, value).apply()

    var oauthEmail: String?
        get() = prefs.getString(KEY_OAUTH_EMAIL, null)
        set(value) = prefs.edit().putString(KEY_OAUTH_EMAIL, value).apply()

    val hasOAuth: Boolean
        get() = oauthAccessToken.isNotBlank() || oauthRefreshToken.isNotBlank()

    val hasCredentials: Boolean
        get() = hasOAuth || apiKey.isNotBlank()

    fun saveOAuthTokens(
        accessToken: String,
        refreshToken: String,
        expiresAtMillis: Long,
        orgId: String?,
        email: String?,
    ) {
        securePrefs.edit()
            .putString(KEY_OAUTH_ACCESS, accessToken)
            .putString(KEY_OAUTH_REFRESH, refreshToken)
            .apply()
        prefs.edit()
            .putLong(KEY_OAUTH_EXPIRES_AT, expiresAtMillis)
            .putString(KEY_OAUTH_ORG_ID, orgId)
            .putString(KEY_OAUTH_EMAIL, email)
            .apply()
    }

    fun clearOAuth() {
        securePrefs.edit()
            .remove(KEY_OAUTH_ACCESS)
            .remove(KEY_OAUTH_REFRESH)
            .apply()
        prefs.edit()
            .remove(KEY_OAUTH_EXPIRES_AT)
            .remove(KEY_OAUTH_ORG_ID)
            .remove(KEY_OAUTH_EMAIL)
            .apply()
    }

    /**
     * Persists an in-flight device authorization so returning from the browser
     * (including after activity/process recreation) resumes polling instead of
     * dropping the sign-in attempt.
     */
    fun savePendingDevice(device: DeviceAuthorization) {
        securePrefs.edit().putString(KEY_PENDING_DEVICE_CODE, device.deviceCode).apply()
        prefs.edit()
            .putString(KEY_PENDING_USER_CODE, device.userCode)
            .putString(KEY_PENDING_VERIFICATION_URL, device.verificationUrl)
            .putLong(KEY_PENDING_EXPIRES_AT, device.expiresAtMillis)
            .putLong(KEY_PENDING_INTERVAL, device.intervalSeconds)
            .apply()
    }

    fun loadPendingDevice(): DeviceAuthorization? {
        val deviceCode = securePrefs.getString(KEY_PENDING_DEVICE_CODE, null) ?: return null
        val userCode = prefs.getString(KEY_PENDING_USER_CODE, null) ?: return null
        val url = prefs.getString(KEY_PENDING_VERIFICATION_URL, null) ?: return null
        val expiresAt = prefs.getLong(KEY_PENDING_EXPIRES_AT, 0L)
        if (expiresAt <= System.currentTimeMillis()) {
            clearPendingDevice()
            return null
        }
        val interval = prefs.getLong(KEY_PENDING_INTERVAL, 5L).coerceAtLeast(1L)
        return DeviceAuthorization(
            deviceCode = deviceCode,
            userCode = userCode,
            verificationUrl = url,
            expiresAtMillis = expiresAt,
            intervalSeconds = interval,
        )
    }

    fun clearPendingDevice() {
        securePrefs.edit().remove(KEY_PENDING_DEVICE_CODE).apply()
        prefs.edit()
            .remove(KEY_PENDING_USER_CODE)
            .remove(KEY_PENDING_VERIFICATION_URL)
            .remove(KEY_PENDING_EXPIRES_AT)
            .remove(KEY_PENDING_INTERVAL)
            .apply()
    }

    var thresholdAlerts: Boolean
        get() = prefs.getBoolean(KEY_THRESHOLD_ALERTS, false)
        set(value) = prefs.edit().putBoolean(KEY_THRESHOLD_ALERTS, value).apply()
    var widgetFormat: WidgetFormat
        get() = WidgetFormat.fromName(prefs.getString(KEY_WIDGET_FORMAT, null))
        set(value) = prefs.edit().putString(KEY_WIDGET_FORMAT, value.name).apply()

    var language: AppLanguage
        get() = AppLanguage.fromStorage(prefs.getString(KEY_LANGUAGE, null))
        set(value) = prefs.edit().putString(KEY_LANGUAGE, value.storageValue).apply()

    var refreshIntervalMinutes: Int
        get() = prefs.getInt(KEY_REFRESH_INTERVAL, DEFAULT_REFRESH_INTERVAL)
            .takeIf { it in REFRESH_INTERVAL_OPTIONS }
            ?: DEFAULT_REFRESH_INTERVAL
        set(value) = prefs.edit().putInt(KEY_REFRESH_INTERVAL, value).apply()

    fun saveSnapshot(body: String, updatedAtMillis: Long) {
        prefs.edit()
            .putString(KEY_LAST_BODY, body)
            .putLong(KEY_LAST_UPDATED, updatedAtMillis)
            .remove(KEY_ERROR_KIND)
            .remove(KEY_ERROR_DETAIL)
            .apply()
    }

    fun saveError(kind: StoredErrorKind, detail: String? = null) {
        prefs.edit()
            .putString(KEY_ERROR_KIND, kind.name)
            .putString(KEY_ERROR_DETAIL, detail)
            .apply()
    }

    fun clearKey() {
        apiKey = ""
        if (!hasOAuth) saveError(StoredErrorKind.NOT_CONFIGURED)
    }

    fun clearOAuthAndReportIfNeeded() {
        clearOAuth()
        if (apiKey.isBlank()) saveError(StoredErrorKind.NOT_CONFIGURED)
    }

    fun setRefreshFeedback(feedback: RefreshFeedback) {
        prefs.edit().putString(KEY_REFRESH_FEEDBACK, feedback.name).apply()
    }

    fun loadWidgetState(): WidgetState {
        val body = prefs.getString(KEY_LAST_BODY, null)
        val snapshot = body?.let { StatusParser().parse(it).snapshot }
        val updatedAt = prefs.getLong(KEY_LAST_UPDATED, 0L).takeIf { it > 0L && snapshot != null }
        return WidgetState(
            snapshot = snapshot,
            updatedAtMillis = updatedAt,
            errorKind = StoredErrorKind.fromName(prefs.getString(KEY_ERROR_KIND, null)),
            errorDetail = prefs.getString(KEY_ERROR_DETAIL, null),
            refreshFeedback = RefreshFeedback.fromName(prefs.getString(KEY_REFRESH_FEEDBACK, null)),
        )
    }

    companion object {
        const val PREFS_NAME = "opencode_go_settings"
        private const val SECURE_PREFS_NAME = "opencode_go_secure_settings"
        const val DEFAULT_REFRESH_INTERVAL = 1440
        val REFRESH_INTERVAL_OPTIONS = listOf(1440, 15, 30, 60, 180)

        private const val KEY_API_KEY = "api_key"
        private const val KEY_OAUTH_ACCESS = "oauth_access_token"
        private const val KEY_OAUTH_REFRESH = "oauth_refresh_token"
        private const val KEY_OAUTH_EXPIRES_AT = "oauth_expires_at_millis"
        private const val KEY_OAUTH_ORG_ID = "oauth_org_id"
        private const val KEY_OAUTH_EMAIL = "oauth_email"
        private const val KEY_PENDING_DEVICE_CODE = "pending_device_code"
        private const val KEY_PENDING_USER_CODE = "pending_device_user_code"
        private const val KEY_PENDING_VERIFICATION_URL = "pending_device_url"
        private const val KEY_PENDING_EXPIRES_AT = "pending_device_expires_at"
        private const val KEY_PENDING_INTERVAL = "pending_device_interval"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_THRESHOLD_ALERTS = "threshold_alerts"
        private const val KEY_WIDGET_FORMAT = "widget_format"
        private const val KEY_REFRESH_INTERVAL = "refresh_interval_minutes"
        private const val KEY_LAST_BODY = "last_body"
        private const val KEY_LAST_UPDATED = "last_updated_millis"
        private const val KEY_ERROR_KIND = "error_kind"
        private const val KEY_ERROR_DETAIL = "error_detail"
        private const val KEY_REFRESH_FEEDBACK = "refresh_feedback"
    }
}
