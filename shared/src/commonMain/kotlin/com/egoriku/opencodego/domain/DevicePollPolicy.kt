package com.egoriku.opencodego.domain

/**
 * Polling schedule for the OAuth 2.0 device authorization grant (RFC 8628).
 * Keeps polling responsive until the device code expires and applies the
 * required +5s backoff when the server asks to slow down.
 */
class DevicePollPolicy(
    private val expiresAtMillis: Long,
    intervalSeconds: Long = 5L,
) {
    private var intervalSeconds: Long = intervalSeconds.coerceIn(1L, 60L)

    fun isExpired(nowMillis: Long): Boolean = nowMillis >= expiresAtMillis

    /** Delay before the next poll, capped so the final poll still observes expiry. */
    fun nextDelayMillis(nowMillis: Long): Long {
        val remaining = expiresAtMillis - nowMillis
        if (remaining <= 0L) return 0L
        return minOf(intervalSeconds * 1000L, remaining)
    }

    fun slowDown() {
        intervalSeconds = minOf(intervalSeconds + 5L, 60L)
    }
}
