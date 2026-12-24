package com.geozen.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppNavigationTest {
    @Test
    fun routesCurrentAndLegacyOutputNamesToOutput() {
        assertEquals("Output", resolveAppTab("Output"))
        assertEquals("Output", resolveAppTab("Stream"))
    }

    @Test
    fun keepsAppSettingsSeparateFromStreamSettings() {
        assertEquals("Settings", resolveAppTab("Settings"))
        assertEquals("Output", resolveAppTab("Output"))
    }

    @Test
    fun rejectsUnknownTabRequests() {
        assertNull(resolveAppTab("Unknown"))
        assertNull(resolveAppTab(null))
    }
}
