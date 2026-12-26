package com.egoriku.opencodego.domain

/** Coarse time remaining until a usage window resets. */
data class RemainingTime(
    val days: Int,
    val hours: Int,
    val minutes: Int,
)

/** Formats countdowns for reset times using a compact, locale-aware representation. */
class TimeFormatter {
    fun remainingBetween(fromEpochMillis: Long, toEpochMillis: Long): RemainingTime {
        val totalMinutes = ((toEpochMillis - fromEpochMillis) / 60_000L).coerceAtLeast(0L)
        return RemainingTime(
            days = (totalMinutes / 1440L).toInt(),
            hours = ((totalMinutes % 1440L) / 60L).toInt(),
            minutes = (totalMinutes % 60L).toInt(),
        )
    }

    fun formatRemaining(fromEpochMillis: Long, toEpochMillis: Long, language: String): String {
        val r = remainingBetween(fromEpochMillis, toEpochMillis)
        val ru = language == "ru"
        val dayUnit = if (ru) "д" else "d"
        val hourUnit = if (ru) "ч" else "h"
        val minuteUnit = if (ru) "м" else "m"
        val parts = mutableListOf<String>()
        if (r.days > 0) parts += "${r.days}$dayUnit"
        if (r.hours > 0) parts += "${r.hours}$hourUnit"
        if (r.minutes > 0 || parts.isEmpty()) parts += "${r.minutes}$minuteUnit"
        return parts.take(2).joinToString(" ")
    }
}
