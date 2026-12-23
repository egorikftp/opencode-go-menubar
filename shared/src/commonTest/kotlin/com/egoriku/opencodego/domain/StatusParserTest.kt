package com.egoriku.opencodego.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StatusParserTest {
    private val parser = StatusParser()

    private val sample = """
        {
          "product": "opencode-go",
          "cancelAtPeriodEnd": false,
          "useBalance": true,
          "access": {
            "startsAt": "2026-12-01T00:00:00Z",
            "endsAt": "2026-12-31T23:59:59Z",
            "cancelAtPeriodEnd": true,
            "meters": {
              "fiveHour": {
                "resetsAt": "2026-12-23T15:30:00.123Z",
                "limitMicroCents": "1000000000",
                "usedMicroCents": "250000000"
              },
              "week": {
                "resetsAt": "2026-12-23T18:00:00Z",
                "limitMicroCents": "5000000000",
                "usedMicroCents": "3600000000"
              },
              "month": {
                "resetsAt": "2026-12-28T00:00:00Z",
                "limitMicroCents": "10000000000",
                "usedMicroCents": "9100000000"
              }
            }
          }
        }
    """.trimIndent()

    @Test
    fun parsesFullSnapshot() {
        val result = parser.parse(sample)

        assertTrue(result.isSuccess)
        assertNull(result.errorMessage)
        val snapshot = assertNotNull(result.snapshot)

        assertEquals("opencode-go", snapshot.product)
        assertTrue(snapshot.cancelAtPeriodEnd)
        assertTrue(snapshot.extraUsage)
        assertEquals(1798761599000L, snapshot.endsAtEpochMillis)

        assertEquals(listOf("fiveHour", "week", "month"), snapshot.windows.map { it.id })

        val fiveHour = snapshot.windows[0]
        assertEquals(1_000_000_000L, fiveHour.limitMicroCents)
        assertEquals(250_000_000L, fiveHour.usedMicroCents)
        assertEquals(1798039800123L, fiveHour.resetsAtEpochMillis)
        assertEquals(0.25, fiveHour.pct)
        assertEquals(25, fiveHour.percent)
        assertEquals(UsageLevel.NORMAL, fiveHour.level)
        assertEquals("$2.50", fiveHour.usedFormatted)
        assertEquals("$10", fiveHour.limitFormatted)

        val week = snapshot.windows[1]
        assertEquals(0.72, week.pct)
        assertEquals(72, week.percent)
        assertEquals(UsageLevel.WARNING, week.level)

        val month = snapshot.windows[2]
        assertEquals(0.91, month.pct)
        assertEquals(91, month.percent)
        assertEquals(UsageLevel.CRITICAL, month.level)
        assertEquals("$91", month.usedFormatted)
        assertEquals("$100", month.limitFormatted)
    }

    @Test
    fun exposesMonthlyPercent() {
        val snapshot = assertNotNull(parser.parse(sample).snapshot)

        assertEquals(91, snapshot.monthlyPercent)
        assertEquals(WINDOW_ID_MONTH, snapshot.monthWindow?.id)
    }

    @Test
    fun skipsUnknownAndMissingMeters() {
        val json = """
            {
              "access": {
                "meters": {
                  "week": {
                    "resetsAt": "2026-12-23T18:00:00Z",
                    "limitMicroCents": 5000000000,
                    "usedMicroCents": 1000000000
                  },
                  "unknown": {
                    "resetsAt": "2026-12-23T18:00:00Z",
                    "limitMicroCents": 1,
                    "usedMicroCents": 1
                  }
                }
              }
            }
        """.trimIndent()

        val snapshot = assertNotNull(parser.parse(json).snapshot)

        assertEquals(listOf("week"), snapshot.windows.map { it.id })
        assertEquals(0.2, snapshot.windows.single().pct)
    }

    @Test
    fun appliesDefaultsForOptionalFields() {
        val json = """
            {
              "cancelAtPeriodEnd": true,
              "access": {
                "meters": {
                  "month": {
                    "resetsAt": "2026-12-28T00:00:00Z",
                    "limitMicroCents": "100",
                    "usedMicroCents": "0"
                  }
                }
              }
            }
        """.trimIndent()

        val snapshot = assertNotNull(parser.parse(json).snapshot)

        assertEquals("", snapshot.product)
        assertTrue(snapshot.cancelAtPeriodEnd)
        assertFalse(snapshot.extraUsage)
        assertNull(snapshot.endsAtEpochMillis)
        assertEquals(0, snapshot.monthlyPercent)
    }

    @Test
    fun rejectsMalformedJson() {
        val result = parser.parse("{not json")

        assertNull(result.snapshot)
        assertNotNull(result.errorMessage)
        assertFalse(result.isSuccess)
    }

    @Test
    fun rejectsResponseWithoutAccess() {
        val result = parser.parse("""{"product":"opencode-go"}""")

        assertNull(result.snapshot)
        assertNotNull(result.errorMessage)
    }

    @Test
    fun rejectsResponseWithoutKnownMeters() {
        val result = parser.parse("""{"access":{"meters":{}}}""")

        assertNull(result.snapshot)
        assertEquals("Response contains no usage meters", result.errorMessage)
    }

    @Test
    fun rejectsInvalidAmount() {
        val json = """
            {
              "access": {
                "meters": {
                  "month": {
                    "resetsAt": "2026-12-28T00:00:00Z",
                    "limitMicroCents": "abc",
                    "usedMicroCents": "0"
                  }
                }
              }
            }
        """.trimIndent()

        val result = parser.parse(json)

        assertNull(result.snapshot)
        assertEquals("Invalid amount 'limitMicroCents'", result.errorMessage)
    }

    @Test
    fun rejectsInvalidTimestamp() {
        val json = """
            {
              "access": {
                "meters": {
                  "month": {
                    "resetsAt": "tomorrow",
                    "limitMicroCents": "1",
                    "usedMicroCents": "0"
                  }
                }
              }
            }
        """.trimIndent()

        val result = parser.parse(json)

        assertNull(result.snapshot)
        assertNotNull(result.errorMessage)
    }
}
