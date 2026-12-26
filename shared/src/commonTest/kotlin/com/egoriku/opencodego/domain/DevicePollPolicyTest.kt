package com.egoriku.opencodego.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DevicePollPolicyTest {
    @Test
    fun capsDelayAtRemainingLifetime() {
        val policy = DevicePollPolicy(expiresAtMillis = 10_000L, intervalSeconds = 5L)

        assertEquals(5_000L, policy.nextDelayMillis(1_000L))
        assertEquals(2_000L, policy.nextDelayMillis(8_000L))
        assertEquals(0L, policy.nextDelayMillis(10_000L))
    }

    @Test
    fun slowDownIncreasesIntervalAndIsCapped() {
        val policy = DevicePollPolicy(expiresAtMillis = 10_000_000L, intervalSeconds = 5L)

        policy.slowDown()
        assertEquals(10_000L, policy.nextDelayMillis(0L))

        repeat(20) { policy.slowDown() }
        assertEquals(60_000L, policy.nextDelayMillis(0L))
    }

    @Test
    fun reportsExpiry() {
        val policy = DevicePollPolicy(expiresAtMillis = 10_000L)

        assertFalse(policy.isExpired(9_999L))
        assertTrue(policy.isExpired(10_000L))
        assertTrue(policy.isExpired(10_001L))
    }
}
