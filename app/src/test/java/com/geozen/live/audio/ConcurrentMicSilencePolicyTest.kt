package com.geozen.live.audio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConcurrentMicSilencePolicyTest {
    @Test fun onlyAndroidSilenceFlagForProbeTriggersFallback() {
        assertTrue(ConcurrentMicSilencePolicy.shouldFallback(ownClientSilenced = true))
        assertFalse(ConcurrentMicSilencePolicy.shouldFallback(ownClientSilenced = false))
    }

    @Test fun quietInputAloneDoesNotImplySystemSilencing() {
        // A quiet room or a muted external app must not force the probe into fallback.
        assertFalse(ConcurrentMicSilencePolicy.shouldFallback(ownClientSilenced = false))
    }
}
