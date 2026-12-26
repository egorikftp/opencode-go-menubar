package com.egoriku.opencodego.domain

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VersionComparatorTest {
    private val comparator = VersionComparator()

    @Test
    fun detectsNewerVersions() {
        assertTrue(comparator.isNewer("v0.1.1", "0.1.0"))
        assertTrue(comparator.isNewer("0.2.0", "v0.1.9"))
        assertTrue(comparator.isNewer("1.0", "0.9.9"))
        assertTrue(comparator.isNewer("v0.1.1-rc1", "0.1.0"))
    }

    @Test
    fun ignoresSameAndOlderVersions() {
        assertFalse(comparator.isNewer("v0.1.0", "0.1.0"))
        assertFalse(comparator.isNewer("0.1.0", "0.1.1"))
        assertFalse(comparator.isNewer("invalid", "0.1.0"))
    }
}
