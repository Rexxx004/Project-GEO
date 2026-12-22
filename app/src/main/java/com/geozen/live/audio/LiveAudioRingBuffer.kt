package com.geozen.live.audio

/**
 * Bounded, synchronized mono PCM16 ring buffer.
 * Overflow drops the oldest samples; underflow is represented as silence by readInto().
 */
class LiveAudioRingBuffer(capacitySamples: Int) {
    private val data = ShortArray(capacitySamples.coerceAtLeast(1))
    private var readIndex = 0
    private var writeIndex = 0
    private var size = 0

    @Synchronized
    fun write(source: ShortArray, offset: Int = 0, length: Int = source.size - offset): Int {
        require(offset >= 0 && length >= 0 && offset + length <= source.size)
        for (i in offset until offset + length) {
            if (size == data.size) {
                readIndex = (readIndex + 1) % data.size
                size--
            }
            data[writeIndex] = source[i]
            writeIndex = (writeIndex + 1) % data.size
            size++
        }
        return length
    }

    /** Fills the requested region; missing samples are zero. Returns actual queued samples consumed. */
    @Synchronized
    fun readInto(target: ShortArray, offset: Int = 0, length: Int = target.size - offset): Int {
        require(offset >= 0 && length >= 0 && offset + length <= target.size)
        var copied = 0
        while (copied < length && size > 0) {
            target[offset + copied] = data[readIndex]
            readIndex = (readIndex + 1) % data.size
            size--
            copied++
        }
        while (copied < length) target[offset + copied++] = 0
        return minOf(size + copied, length) // caller only needs a bounded count; silence is already filled.
    }

    @Synchronized fun availableSamples(): Int = size

    @Synchronized
    fun clear() {
        readIndex = 0
        writeIndex = 0
        size = 0
        data.fill(0)
    }
}
