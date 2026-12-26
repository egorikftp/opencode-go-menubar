package com.egoriku.opencodegostatus.data

import com.egoriku.opencodego.domain.UsageLevel
import com.egoriku.opencodego.domain.usageLevelFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsEnumsTest {
    @Test
    fun widgetFormatDefaultsToFullAndParsesMonth() {
        assertEquals(WidgetFormat.FULL, WidgetFormat.fromName(null))
        assertEquals(WidgetFormat.FULL, WidgetFormat.fromName("unknown"))
        assertEquals(WidgetFormat.FULL, WidgetFormat.fromName("FULL"))
        assertEquals(WidgetFormat.MONTH, WidgetFormat.fromName("MONTH"))
    }

    @Test
    fun refreshFeedbackParsesKnownNames() {
        assertEquals(RefreshFeedback.NONE, RefreshFeedback.fromName(null))
        assertEquals(RefreshFeedback.UPDATED, RefreshFeedback.fromName("UPDATED"))
        assertEquals(RefreshFeedback.FAILED, RefreshFeedback.fromName("FAILED"))
        assertEquals(RefreshFeedback.NONE, RefreshFeedback.fromName("bogus"))
    }

    @Test
    fun storedErrorKindParsesKnownNames() {
        assertEquals(StoredErrorKind.NETWORK, StoredErrorKind.fromName("NETWORK"))
        assertEquals(StoredErrorKind.NO_GO_SUBSCRIPTION, StoredErrorKind.fromName("NO_GO_SUBSCRIPTION"))
        assertEquals(null, StoredErrorKind.fromName("nope"))
    }

    @Test
    fun appLanguageParsesStorageValues() {
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromStorage(null))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromStorage("en"))
        assertEquals(AppLanguage.RUSSIAN, AppLanguage.fromStorage("ru"))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromStorage("de"))
    }

    @Test
    fun thresholdLevelHelpersMatchExpectedShape() {
        assertTrue(usageLevelFor(0.7) == UsageLevel.WARNING)
        assertTrue(usageLevelFor(0.9) == UsageLevel.CRITICAL)
        assertFalse(usageLevelFor(0.69) == UsageLevel.WARNING)
    }
}
