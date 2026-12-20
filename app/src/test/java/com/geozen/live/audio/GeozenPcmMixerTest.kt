package com.geozen.live.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class GeozenPcmMixerTest {
    @Test fun mixesThreeIndependentSources() {
        val mixer = GeozenPcmMixer()
        assertArrayEquals(shortArrayOf(600, -600), mixer.mix(
            shortArrayOf(100, -100), shortArrayOf(200, -200), shortArrayOf(300, -300)
        ))
    }

    @Test fun muteOnlyAffectsItsOwnLiveBus() {
        val mixer = GeozenPcmMixer()
        mixer.setMic(GeozenPcmMixer.ChannelControl(liveMuted = true))
        assertArrayEquals(shortArrayOf(500), mixer.mix(shortArrayOf(1000), shortArrayOf(200), shortArrayOf(300)))
    }

    @Test fun gainIsIndependentPerBus() {
        val mixer = GeozenPcmMixer()
        mixer.setMic(GeozenPcmMixer.ChannelControl(liveGain = .5f))
        mixer.setGame(GeozenPcmMixer.ChannelControl(liveGain = 0f))
        assertArrayEquals(shortArrayOf(350), mixer.mix(shortArrayOf(100), shortArrayOf(900), shortArrayOf(300)))
    }

    @Test fun saturatesInsteadOfWrapping() {
        val mixer = GeozenPcmMixer()
        assertArrayEquals(shortArrayOf(Short.MAX_VALUE, Short.MIN_VALUE), mixer.mix(
            shortArrayOf(30_000, -30_000), shortArrayOf(30_000, -30_000), null
        ))
    }

    @Test fun rejectsMisalignedBlocks() {
        val mixer = GeozenPcmMixer()
        assertThrows(IllegalArgumentException::class.java) {
            mixer.mix(shortArrayOf(1, 2), shortArrayOf(3), null)
        }
    }
}
