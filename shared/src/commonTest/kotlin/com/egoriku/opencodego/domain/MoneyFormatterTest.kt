package com.egoriku.opencodego.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class MoneyFormatterTest {
    @Test
    fun formatsWholeDollarsWithoutDecimals() {
        assertEquals("$0", MoneyFormatter.formatMicroCents(0))
        assertEquals("$1", MoneyFormatter.formatMicroCents(100_000_000))
        assertEquals("$100", MoneyFormatter.formatMicroCents(10_000_000_000))
    }

    @Test
    fun formatsFractionalDollarsWithTwoDecimals() {
        assertEquals("$0.01", MoneyFormatter.formatMicroCents(1_000_000))
        assertEquals("$2.50", MoneyFormatter.formatMicroCents(250_000_000))
        assertEquals("$12.35", MoneyFormatter.formatMicroCents(1_234_567_890))
        assertEquals("$0.10", MoneyFormatter.formatMicroCents(9_999_999))
        assertEquals("$0.00", MoneyFormatter.formatMicroCents(100_000))
    }

    @Test
    fun roundsHalfUpToCents() {
        assertEquals("$0.01", MoneyFormatter.formatMicroCents(500_000))
        assertEquals("$0.01", MoneyFormatter.formatMicroCents(1_499_999))
        assertEquals("$0.02", MoneyFormatter.formatMicroCents(1_500_000))
    }

    @Test
    fun formatsNegativeAmounts() {
        assertEquals("-$2.50", MoneyFormatter.formatMicroCents(-250_000_000))
    }
}
