package com.egoriku.opencodego.domain

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ThresholdPolicyTest {
    private val policy = ThresholdPolicy()

    @Test
    fun notifiesWhenCrossingThresholds() {
        assertTrue(policy.shouldNotify(UsageLevel.NORMAL, UsageLevel.WARNING))
        assertTrue(policy.shouldNotify(UsageLevel.NORMAL, UsageLevel.CRITICAL))
        assertTrue(policy.shouldNotify(UsageLevel.WARNING, UsageLevel.CRITICAL))
    }

    @Test
    fun ignoresBaselineRepeatsAndRecovery() {
        assertFalse(policy.shouldNotify(null, UsageLevel.WARNING))
        assertFalse(policy.shouldNotify(UsageLevel.NORMAL, UsageLevel.NORMAL))
        assertFalse(policy.shouldNotify(UsageLevel.WARNING, UsageLevel.WARNING))
        assertFalse(policy.shouldNotify(UsageLevel.CRITICAL, UsageLevel.CRITICAL))
        assertFalse(policy.shouldNotify(UsageLevel.CRITICAL, UsageLevel.WARNING))
        assertFalse(policy.shouldNotify(UsageLevel.WARNING, UsageLevel.NORMAL))
    }
}
