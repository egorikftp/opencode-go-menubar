package com.egoriku.opencodego.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AuthParserTest {
    private val parser = AuthParser()

    @Test
    fun parsesDeviceCodeWithRelativeVerificationUrl() {
        val result = parser.parseDeviceCode(
            """{"device_code":"dev","user_code":"ABCD-EFGH","verification_uri":"/console/device","verification_uri_complete":"/console/device?user_code=ABCD-EFGH&client_id=opencode-cli","expires_in":600,"interval":5}""",
        )

        assertNull(result.errorMessage)
        assertEquals("dev", result.deviceCode)
        assertEquals("ABCD-EFGH", result.userCode)
        assertEquals(
            "https://opencode.ai/console/device?user_code=ABCD-EFGH&client_id=opencode-cli",
            result.verificationUrl,
        )
        assertEquals(600L, result.expiresInSeconds)
        assertEquals(5L, result.intervalSeconds)
    }

    @Test
    fun parsesTokenResponse() {
        val result = parser.parseToken(
            """{"access_token":"at","refresh_token":"rt","expires_in":28800,"org_id":"wrk_1"}""",
        )

        assertNull(result.error)
        assertEquals("at", result.accessToken)
        assertEquals("rt", result.refreshToken)
        assertEquals(28800L, result.expiresInSeconds)
        assertEquals("wrk_1", result.orgId)
    }

    @Test
    fun parsesPendingError() {
        val result = parser.parseToken(
            """{"_tag":"DeviceTokenError","error":"authorization_pending","error_description":"The authorization request is still pending"}""",
        )

        assertEquals("authorization_pending", result.error)
        assertEquals("The authorization request is still pending", result.errorDescription)
        assertNull(result.accessToken)
    }

    @Test
    fun parsesRefreshWithoutRotatedRefreshToken() {
        val result = parser.parseToken("""{"access_token":"new","expires_in":3600}""")

        assertEquals("new", result.accessToken)
        assertNull(result.refreshToken)
        assertNull(result.orgId)
    }
}
