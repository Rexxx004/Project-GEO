package com.geozen.live

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OutputValidationTest {
    @Test
    fun acceptsRtmpAndRtmpsEndpoints() {
        assertTrue(isValidRtmpServerUrl("rtmp://live.example.com/app"))
        assertTrue(isValidRtmpServerUrl(" RTMPS://live.example.com:443/app "))
    }

    @Test
    fun rejectsInvalidSchemesHostsAndEmbeddedCredentials() {
        listOf(
            "https://live.example.com/app",
            "rtmp://",
            "rtmp:///app",
            "rtmps://user:pass@live.example.com/app",
            "rtmp://live.example.com:70000/app",
            "rtmp://live.example.com/app#fragment"
        ).forEach { url -> assertFalse(url, isValidRtmpServerUrl(url)) }
    }
}
