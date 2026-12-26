package com.egoriku.opencodego.domain

/** Decides when a usage threshold alert should fire as a window crosses levels. */
class ThresholdPolicy {
    fun shouldNotify(previous: UsageLevel?, current: UsageLevel): Boolean = when (previous) {
        null, UsageLevel.CRITICAL -> false
        UsageLevel.NORMAL -> current == UsageLevel.WARNING || current == UsageLevel.CRITICAL
        UsageLevel.WARNING -> current == UsageLevel.CRITICAL
    }
}
