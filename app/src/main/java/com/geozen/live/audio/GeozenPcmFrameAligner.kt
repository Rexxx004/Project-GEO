package com.geozen.live.audio

/**
 * Timestamp-aligned PCM packet collector for the three LIVE buses.
 *
 * Timestamps use one monotonic clock and microseconds. A packet is emitted only
 * when every present bus refers to the same capture window; stale frames are
 * discarded instead of reusing old audio and creating repeats/echoes.
 *
 * This is a synchronization primitive for the capture integration. It does not
 * capture audio or replace the current RootEncoder source by itself.
 */
class GeozenPcmFrameAligner(
    private val maxSkewUs: Long = 8_000L,
    private val maxQueueDepth: Int = 8
) {
    enum class Bus { MIC, GAME, MUSIC }

    data class Frame(
        val timestampUs: Long,
        val samples: ShortArray
    )

    data class Packet(
        val timestampUs: Long,
        val mic: ShortArray?,
        val game: ShortArray?,
        val music: ShortArray?
    )

    private val queues = Bus.entries.associateWith { ArrayDeque<Frame>() }

    init {
        require(maxSkewUs >= 0) { "maxSkewUs must not be negative" }
        require(maxQueueDepth >= 1) { "maxQueueDepth must be positive" }
    }

    @Synchronized
    fun offer(bus: Bus, frame: Frame) {
        val queue = queues.getValue(bus)
        if (queue.lastOrNull()?.timestampUs?.let { frame.timestampUs < it } == true) {
            // Out-of-order callbacks are ignored; never rewind a bus clock.
            return
        }
        queue.addLast(frame)
        while (queue.size > maxQueueDepth) queue.removeFirst()
    }

    /**
     * Returns the next common capture window when all buses have a frame within
     * maxSkewUs. If they are not aligned yet, returns null without consuming data.
     */
    @Synchronized
    fun poll(): Packet? {
        val micQueue = queues.getValue(Bus.MIC)
        val gameQueue = queues.getValue(Bus.GAME)
        val musicQueue = queues.getValue(Bus.MUSIC)
        if (micQueue.isEmpty() || gameQueue.isEmpty() || musicQueue.isEmpty()) return null

        // Anchor on the oldest head and advance only queues that are behind it.
        repeat(maxQueueDepth * 3) {
            val heads = listOf(micQueue.first(), gameQueue.first(), musicQueue.first())
            val oldest = heads.minOf { it.timestampUs }
            val newest = heads.maxOf { it.timestampUs }
            if (newest - oldest <= maxSkewUs) {
                val timestamp = heads.map { it.timestampUs }.average().toLong()
                return Packet(
                    timestampUs = timestamp,
                    mic = micQueue.removeFirst().samples,
                    game = gameQueue.removeFirst().samples,
                    music = musicQueue.removeFirst().samples
                )
            }
            if (micQueue.first().timestampUs == oldest) micQueue.removeFirst()
            if (gameQueue.first().timestampUs == oldest) gameQueue.removeFirst()
            if (musicQueue.first().timestampUs == oldest) musicQueue.removeFirst()
            if (micQueue.isEmpty() || gameQueue.isEmpty() || musicQueue.isEmpty()) return null
        }
        return null
    }

    @Synchronized
    fun clear() {
        queues.values.forEach { it.clear() }
    }

    @Synchronized
    fun queuedFrames(bus: Bus): Int = queues.getValue(bus).size
}
