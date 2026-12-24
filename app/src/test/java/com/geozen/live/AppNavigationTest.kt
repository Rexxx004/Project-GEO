package com.geozen.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppNavigationRouteTest {
    @Test
    fun resolvesEveryNativeTab() {
        assertEquals("Studio", resolveAppTab("Studio"))
        assertEquals("Editor", resolveAppTab("Editor"))
        assertEquals("Output", resolveAppTab("Output"))
        assertEquals("Output", resolveAppTab("Stream"))
        assertEquals("Songs", resolveAppTab("Songs"))
        assertEquals("Account Management", resolveAppTab("Account Management"))
        assertEquals("Settings", resolveAppTab("Settings"))
    }

    @Test
    fun rejectsUnknownTabsInsteadOfOpeningAnUnmappedScreen() {
        assertNull(resolveAppTab(null))
        assertNull(resolveAppTab(""))
        assertNull(resolveAppTab("Unknown"))
    }
}
