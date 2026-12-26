package com.egoriku.opencodego.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class TimeFormatterTest {
    private val formatter = TimeFormatter()

    @Test
    fun formatsHoursAndMinutes() {
        val now = 1_700_000_000_000L
        val target = now + (3L * 60 + 15) * 60_000L
        assertEquals("3h 15m", formatter.formatRemaining(now, target, "en"))
        assertEquals("3ч 15м", formatter.formatRemaining(now, target, "ru"))
    }

    @Test
    fun formatsDaysAndDropsSmallerUnit() {
        val now = 1_700_000_000_000L
        val target = now + (2L * 1440 + 5 * 60) * 60_000L
        assertEquals("2d 5h", formatter.formatRemaining(now, target, "en"))
    }

    @Test
    fun formatsMinutesOnlyAndZero() {
        val now = 1_700_000_000_000L
        assertEquals("45m", formatter.formatRemaining(now, now + 45 * 60_000L, "en"))
        assertEquals("0m", formatter.formatRemaining(now, now - 60_000L, "en"))
    }
}
