package com.geozen.live

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayWebSourceTest {
    @Test
    fun acceptsSecureWidgetUrls() {
        assertTrue(isValidHttpsSourceUrl("https://overlay.sociabuzz.com/alert?key=private"))
        assertTrue(isValidHttpsSourceUrl(" HTTPS://widgets.example.com/alert "))
    }

    @Test
    fun rejectsInsecureOrMalformedUrls() {
        listOf(
            "http://widgets.example.com/alert",
            "https://",
            "javascript:alert(1)",
            "https://not a host/alert",
            "https://user:pass@widgets.example.com/alert"
        ).forEach { url -> assertFalse(url, isValidHttpsSourceUrl(url)) }
    }
}
