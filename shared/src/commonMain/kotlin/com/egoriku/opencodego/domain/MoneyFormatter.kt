package com.egoriku.opencodego.domain

/** Formats API amounts the same way on every platform: `$12`, `$12.34`. */
object MoneyFormatter {
    private const val MICRO_CENTS_PER_DOLLAR: Long = 100_000_000L
    private const val MICRO_CENTS_PER_CENT: Long = 1_000_000L

    fun formatMicroCents(microCents: Long): String {
        if (microCents < 0L) return "-" + formatMicroCents(-microCents)

        if (microCents % MICRO_CENTS_PER_DOLLAR == 0L) {
            return "$" + (microCents / MICRO_CENTS_PER_DOLLAR)
        }

        val cents = (microCents + MICRO_CENTS_PER_CENT / 2L) / MICRO_CENTS_PER_CENT
        val dollars = cents / 100L
        val fraction = (cents % 100L).toString().padStart(2, '0')
        return "$$dollars.$fraction"
    }
}
