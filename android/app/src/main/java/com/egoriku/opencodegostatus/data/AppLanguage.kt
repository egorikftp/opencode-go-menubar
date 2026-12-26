package com.egoriku.opencodegostatus.data

import android.content.Context
import com.egoriku.opencodego.domain.TimeFormatter
import android.content.res.Configuration
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class AppLanguage(val storageValue: String) {
    SYSTEM("system"),
    ENGLISH("en"),
    RUSSIAN("ru");

    fun locale(): Locale = when (this) {
        SYSTEM -> Locale.getDefault()
        ENGLISH -> Locale.forLanguageTag("en")
        RUSSIAN -> Locale.forLanguageTag("ru")
    }

    companion object {
        fun fromStorage(value: String?): AppLanguage =
            entries.firstOrNull { it.storageValue == value } ?: SYSTEM
    }
}

object Localization {
    fun localizedContext(context: Context, language: AppLanguage): Context {
        if (language == AppLanguage.SYSTEM) return context
        val configuration = Configuration(context.resources.configuration)
        configuration.setLocale(language.locale())
        return context.createConfigurationContext(configuration)
    }

    fun formatDateTime(
        millis: Long,
        language: AppLanguage,
        dateStyle: Int = DateFormat.MEDIUM,
        timeStyle: Int = DateFormat.SHORT,
    ): String = DateFormat.getDateTimeInstance(dateStyle, timeStyle, language.locale())
        .format(Date(millis))

    fun formatDate(
        millis: Long,
        language: AppLanguage,
        dateStyle: Int = DateFormat.MEDIUM,
    ): String = DateFormat.getDateInstance(dateStyle, language.locale()).format(Date(millis))

    fun formatRemaining(nowMillis: Long, targetMillis: Long, language: AppLanguage): String {
        val locale = if (language.locale().language == "ru") "ru" else "en"
        return TimeFormatter().formatRemaining(nowMillis, targetMillis, locale)
    }

    /** Formats using a CLDR skeleton such as `MMMdjmm`, respecting the locale's order and 12/24h setting. */
    fun formatSkeleton(millis: Long, skeleton: String, language: AppLanguage): String {
        val locale = language.locale()
        val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, skeleton)
        return SimpleDateFormat(pattern, locale).format(Date(millis))
    }
}
