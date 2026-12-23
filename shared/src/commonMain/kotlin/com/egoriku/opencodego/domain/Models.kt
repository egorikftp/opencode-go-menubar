package com.egoriku.opencodego.domain

import kotlin.math.roundToInt

/** Severity bucket used by every client to color a usage meter. */
enum class UsageLevel {
    NORMAL,
    WARNING,
    CRITICAL,
}

/** Thresholds shared by the macOS menu bar app and the Android widget. */
fun usageLevelFor(pct: Double): UsageLevel = when {
    pct >= CRITICAL_THRESHOLD -> UsageLevel.CRITICAL
    pct >= WARNING_THRESHOLD -> UsageLevel.WARNING
    else -> UsageLevel.NORMAL
}

internal const val WARNING_THRESHOLD: Double = 0.7
internal const val CRITICAL_THRESHOLD: Double = 0.9

internal const val WINDOW_ID_FIVE_HOUR: String = "fiveHour"
internal const val WINDOW_ID_WEEK: String = "week"
internal const val WINDOW_ID_MONTH: String = "month"

/**
 * A single usage meter from the OpenCode Go status endpoint.
 *
 * Amounts are kept in micro-cents (1/1,000,000 of a cent, i.e. 100,000,000 micro-cents per dollar)
 * exactly as the API returns them.
 */
data class UsageWindow(
    val id: String,
    val limitMicroCents: Long,
    val usedMicroCents: Long,
    val resetsAtEpochMillis: Long,
) {
    val pct: Double
        get() = if (limitMicroCents > 0L) {
            usedMicroCents.toDouble() / limitMicroCents.toDouble()
        } else {
            0.0
        }

    /** Usage clamped to 0..1 for progress indicators. */
    val progress: Double
        get() = pct.coerceIn(0.0, 1.0)

    val percent: Int
        get() = (pct * 100.0).roundToInt()

    val level: UsageLevel
        get() = usageLevelFor(pct)

    val usedFormatted: String
        get() = MoneyFormatter.formatMicroCents(usedMicroCents)

    val limitFormatted: String
        get() = MoneyFormatter.formatMicroCents(limitMicroCents)
}

/** Parsed snapshot of `GET https://opencode.ai/console/api/go/status`. */
data class StatusSnapshot(
    val product: String,
    val cancelAtPeriodEnd: Boolean,
    val extraUsage: Boolean,
    val endsAtEpochMillis: Long?,
    val windows: List<UsageWindow>,
) {
    val monthWindow: UsageWindow?
        get() = windows.firstOrNull { it.id == WINDOW_ID_MONTH }

    /** Rounded monthly usage percentage, or `null` when the response has no month window. */
    val monthlyPercent: Int?
        get() = monthWindow?.percent
}

/** Result of [StatusParser.parse]; either [snapshot] or [errorMessage] is set. */
data class ParseResult(
    val snapshot: StatusSnapshot?,
    val errorMessage: String?,
) {
    val isSuccess: Boolean
        get() = snapshot != null
}
