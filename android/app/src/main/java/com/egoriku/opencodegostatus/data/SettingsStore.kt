package com.egoriku.opencodegostatus.data

import android.content.Context
import com.egoriku.opencodego.domain.StatusParser
import com.egoriku.opencodego.domain.StatusSnapshot

enum class StoredErrorKind {
    NOT_CONFIGURED,
    INVALID_KEY,
    INVALID_RESPONSE,
    NETWORK,
    SERVER,
    OTHER;

    companion object {
        fun fromName(value: String?): StoredErrorKind? =
            entries.firstOrNull { it.name == value }
    }
}

data class WidgetState(
    val snapshot: StatusSnapshot?,
    val updatedAtMillis: Long?,
    val errorKind: StoredErrorKind?,
    val errorDetail: String?,
    val refreshing: Boolean,
)

class SettingsStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var apiKey: String
        get() = prefs.getString(KEY_API_KEY, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_API_KEY, value).apply()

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
        saveError(StoredErrorKind.NOT_CONFIGURED)
    }

    fun setRefreshing(refreshing: Boolean) {
        prefs.edit().putBoolean(KEY_REFRESHING, refreshing).apply()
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
            refreshing = prefs.getBoolean(KEY_REFRESHING, false),
        )
    }

    companion object {
        const val PREFS_NAME = "opencode_go_settings"
        const val DEFAULT_REFRESH_INTERVAL = 1440
        val REFRESH_INTERVAL_OPTIONS = listOf(1440, 15, 30, 60, 180)

        private const val KEY_API_KEY = "api_key"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_REFRESH_INTERVAL = "refresh_interval_minutes"
        private const val KEY_LAST_BODY = "last_body"
        private const val KEY_LAST_UPDATED = "last_updated_millis"
        private const val KEY_ERROR_KIND = "error_kind"
        private const val KEY_ERROR_DETAIL = "error_detail"
        private const val KEY_REFRESHING = "refreshing"
    }
}
