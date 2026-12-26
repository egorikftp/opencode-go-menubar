package com.egoriku.opencodegostatus.data

import android.content.Context
import com.egoriku.opencodegostatus.R

/** Resource-backed strings resolved against a (possibly language-overridden) context. */
class AppStrings(private val context: Context) {
    val appName: String = context.getString(R.string.app_name)
    val cancelled: String = context.getString(R.string.widget_cancelled)
    val noKey: String = context.getString(R.string.widget_no_key)
    val openSettings: String = context.getString(R.string.action_open_settings)
    val refresh: String = context.getString(R.string.action_refresh)
    val console: String = context.getString(R.string.action_open_console)
    val addWidget: String = context.getString(R.string.action_add_widget)
    val widgetPinUnavailable: String = context.getString(R.string.widget_pin_unavailable)
    val settings: String = context.getString(R.string.action_settings)

    val statusTitle: String = context.getString(R.string.status_title)
    val statusNoData: String = context.getString(R.string.status_no_data)
    val statusCancelled: String = context.getString(R.string.widget_cancelled)
    val statusExtraOn: String = context.getString(R.string.status_extra_on)
    val statusExtraOff: String = context.getString(R.string.status_extra_off)
    val statusRefreshing: String = context.getString(R.string.status_refreshing)
    val alertsTitle: String = context.getString(R.string.alerts_title)
    val alertsHint: String = context.getString(R.string.alerts_hint)
    val stale: String = context.getString(R.string.widget_stale)
    val refreshNow: String = context.getString(R.string.action_refresh_now)

    val save: String = context.getString(R.string.action_save)
    val saved: String = context.getString(R.string.action_saved)
    val widgetRefreshed: String = context.getString(R.string.widget_refreshed)
    val widgetUpdateFailed: String = context.getString(R.string.widget_update_failed)
    val actionCheckUpdates: String = context.getString(R.string.action_check_updates)
    val updateUpToDate: String = context.getString(R.string.update_up_to_date)
    val updateError: String = context.getString(R.string.update_error)
    fun appVersion(version: String): String = context.getString(R.string.app_version, version)
    fun updateAvailable(version: String): String = context.getString(R.string.update_available, version)
    val settingsAccount: String = context.getString(R.string.settings_account)
    val settingsSignIn: String = context.getString(R.string.settings_sign_in)
    val settingsSignOut: String = context.getString(R.string.settings_sign_out)
    val settingsSignedIn: String = context.getString(R.string.settings_signed_in)
    val settingsDeviceCode: String = context.getString(R.string.settings_device_code)
    val settingsOpenPage: String = context.getString(R.string.settings_open_page)
    val settingsCancel: String = context.getString(R.string.settings_cancel)
    val settingsSigningIn: String = context.getString(R.string.settings_signing_in)
    val settingsApiKey: String = context.getString(R.string.settings_api_key)
    val settingsApiKeyPlaceholder: String = context.getString(R.string.settings_api_key_placeholder)
    val settingsApiKeyHint: String = context.getString(R.string.settings_api_key_hint)
    val settingsLanguage: String = context.getString(R.string.settings_language)
    val settingsRefresh: String = context.getString(R.string.settings_refresh)
    val settingsWidgetFormat: String = context.getString(R.string.settings_widget_format)
    val widgetFormatFull: String = context.getString(R.string.widget_format_full)
    val widgetFormatMonth: String = context.getString(R.string.widget_format_month)

    val languageSystem: String = context.getString(R.string.language_system)

    fun windowTitle(id: String): String = when (id) {
        "fiveHour" -> context.getString(R.string.window_five_hour)
        "week" -> context.getString(R.string.window_week)
        "month" -> context.getString(R.string.window_month)
        else -> id
    }

    fun widgetFormatLabel(format: WidgetFormat): String = when (format) {
        WidgetFormat.FULL -> widgetFormatFull
        WidgetFormat.MONTH -> widgetFormatMonth
    }

    fun languageLabel(language: AppLanguage): String = when (language) {
        AppLanguage.SYSTEM -> languageSystem
        AppLanguage.ENGLISH -> "English"
        AppLanguage.RUSSIAN -> "Русский"
    }

    fun intervalLabel(minutes: Int): String = when (minutes) {
        15 -> context.getString(R.string.interval_15m)
        30 -> context.getString(R.string.interval_30m)
        60 -> context.getString(R.string.interval_1h)
        180 -> context.getString(R.string.interval_3h)
        1440 -> context.getString(R.string.interval_1d)
        else -> "$minutes min"
    }

    fun until(date: String): String = context.getString(R.string.widget_until, date)

    fun resets(date: String): String = context.getString(R.string.widget_resets, date)

    fun updated(time: String): String = context.getString(R.string.widget_updated, time)

    fun staleUpdated(time: String): String = context.getString(R.string.widget_stale_updated, time)

    fun signInError(detail: String): String {
        val localized = when (detail) {
            "expired_token" -> context.getString(R.string.oauth_error_expired_token)
            "access_denied" -> context.getString(R.string.oauth_error_access_denied)
            "invalid_grant" -> context.getString(R.string.oauth_error_invalid_grant)
            "slow_down" -> context.getString(R.string.oauth_error_slow_down)
            else -> detail
        }
        return context.getString(R.string.settings_sign_in_error, localized)
    }

    fun error(kind: StoredErrorKind, detail: String?): String = when (kind) {
        StoredErrorKind.NOT_CONFIGURED -> context.getString(R.string.error_not_configured)
        StoredErrorKind.INVALID_KEY -> context.getString(R.string.error_invalid_key)
        StoredErrorKind.SESSION_EXPIRED -> context.getString(R.string.error_session_expired)
        StoredErrorKind.NO_GO_SUBSCRIPTION -> context.getString(R.string.error_no_go)
        StoredErrorKind.INVALID_RESPONSE -> context.getString(R.string.error_invalid_response)
        StoredErrorKind.NETWORK -> context.getString(R.string.error_network, detail.orEmpty())
        StoredErrorKind.SERVER -> context.getString(
            R.string.error_server,
            detail?.toIntOrNull() ?: 0,
        )
        StoredErrorKind.OTHER -> context.getString(R.string.error_other, detail.orEmpty())
    }
}
