package com.geozen.live.audio

import org.junit.Assert.*
import org.junit.Test

class GeozenPcmFrameAlignerTest {
    private fun frame(time: Long, sample: Short = 1) =
        GeozenPcmFrameAligner.Frame(time, shortArrayOf(sample))

    @Test fun emitsOnlyFramesFromAlignedCaptureWindows() {
        val aligner = GeozenPcmFrameAligner(maxSkewUs = 5)
        aligner.offer(GeozenPcmFrameAligner.Bus.MIC, frame(100))
        aligner.offer(GeozenPcmFrameAligner.Bus.GAME, frame(104))
        aligner.offer(GeozenPcmFrameAligner.Bus.MUSIC, frame(102))
        val packet = aligner.poll()
        assertNotNull(packet)
        assertEquals(102L, packet!!.timestampUs)
    }

    @Test fun waitsUntilEveryBusHasData() {
        val aligner = GeozenPcmFrameAligner()
        aligner.offer(GeozenPcmFrameAligner.Bus.MIC, frame(100))
        aligner.offer(GeozenPcmFrameAligner.Bus.GAME, frame(100))
        assertNull(aligner.poll())
        assertEquals(1, aligner.queuedFrames(GeozenPcmFrameAligner.Bus.MIC))
    }

    @Test fun dropsStaleHeadInsteadOfReusingIt() {
        val aligner = GeozenPcmFrameAligner(maxSkewUs = 5)
        aligner.offer(GeozenPcmFrameAligner.Bus.MIC, frame(10))
        aligner.offer(GeozenPcmFrameAligner.Bus.MIC, frame(100))
        aligner.offer(GeozenPcmFrameAligner.Bus.GAME, frame(100))
        aligner.offer(GeozenPcmFrameAligner.Bus.MUSIC, frame(101))
        val packet = aligner.poll()
        assertNotNull(packet)
        assertEquals(100L, packet!!.timestampUs)
        assertEquals(0, aligner.queuedFrames(GeozenPcmFrameAligner.Bus.MIC))
    }

    @Test fun ignoresOutOfOrderFramesAndBoundsQueue() {
        val aligner = GeozenPcmFrameAligner(maxQueueDepth = 2)
        val bus = GeozenPcmFrameAligner.Bus.MIC
        aligner.offer(bus, frame(10))
        aligner.offer(bus, frame(9))
        aligner.offer(bus, frame(11))
        aligner.offer(bus, frame(12))
        assertEquals(2, aligner.queuedFrames(bus))
    }

    @Test fun clearRemovesAllPendingFrames() {
        val aligner = GeozenPcmFrameAligner()
        GeozenPcmFrameAligner.Bus.entries.forEach { aligner.offer(it, frame(1)) }
        aligner.clear()
        assertTrue(GeozenPcmFrameAligner.Bus.entries.all { aligner.queuedFrames(it) == 0 })
    }
}
