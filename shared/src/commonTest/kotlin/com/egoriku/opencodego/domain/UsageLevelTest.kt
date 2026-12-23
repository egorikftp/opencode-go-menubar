package com.egoriku.opencodego.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class UsageLevelTest {
    @Test
    fun classifiesByThresholds() {
        assertEquals(UsageLevel.NORMAL, usageLevelFor(0.0))
        assertEquals(UsageLevel.NORMAL, usageLevelFor(0.69))
        assertEquals(UsageLevel.WARNING, usageLevelFor(0.7))
        assertEquals(UsageLevel.WARNING, usageLevelFor(0.89))
        assertEquals(UsageLevel.CRITICAL, usageLevelFor(0.9))
        assertEquals(UsageLevel.CRITICAL, usageLevelFor(1.2))
    }

    @Test
    fun clampsProgressAndRoundsPercent() {
        val overLimit = UsageWindow(
            id = "month",
            limitMicroCents = 100,
            usedMicroCents = 150,
            resetsAtEpochMillis = 0,
        )
        assertEquals(1.5, overLimit.pct)
        assertEquals(1.0, overLimit.progress)
        assertEquals(150, overLimit.percent)

        val unlimited = UsageWindow(
            id = "week",
            limitMicroCents = 0,
            usedMicroCents = 42,
            resetsAtEpochMillis = 0,
        )
        assertEquals(0.0, unlimited.pct)
        assertEquals(0.0, unlimited.progress)
        assertEquals(UsageLevel.NORMAL, unlimited.level)
    }
}
