package com.geozen.live

import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EulerWebSocketUrlTest {
    @Test
    fun createsWebSocketRequestFromSecureHttpUrlBuilder() {
        val url = buildEulerWebSocketUrl("jwt+token/with?reserved=value", "creator name")

        assertTrue(url.startsWith("wss://ws.eulerstream.com/"))
        val requestUrl = Request.Builder().url(url).build().url
        assertEquals("https", requestUrl.scheme)
        assertEquals("ws.eulerstream.com", requestUrl.host)
        assertEquals("jwt+token/with?reserved=value", requestUrl.queryParameter("jwtKey"))
        assertEquals("creator name", requestUrl.queryParameter("uniqueId"))
        assertEquals("true", requestUrl.queryParameter("features.bundleEvents"))
    }

    @Test
    fun rejectsMissingCredentialsBeforeBuildingUrl() {
        listOf(
            { buildEulerWebSocketUrl("", "creator") },
            { buildEulerWebSocketUrl("jwt", " ") }
        ).forEach { build ->
            try {
                build()
                throw AssertionError("Expected blank Euler credentials to be rejected")
            } catch (_: IllegalArgumentException) {
                // Expected validation failure before a network request is created.
            }
        }
    }
}
