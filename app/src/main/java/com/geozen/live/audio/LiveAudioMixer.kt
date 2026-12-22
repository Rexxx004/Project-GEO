package com.geozen.live.audio

import com.pedro.encoder.input.audio.CustomAudioEffect

/** PCM16 mixer for a mono fallback bus into RootEncoder's interleaved stereo PCM16 frames. */
class LiveAudioMixer(
    private val ringBuffer: LiveAudioRingBuffer,
    initialGain: Float = 1f
) {
    @Volatile private var gain = initialGain.coerceIn(0f, 2f)
    @Volatile private var enabled = false

    fun setGain(value: Float) { gain = value.coerceIn(0f, 2f) }
    fun setEnabled(value: Boolean) { enabled = value }

    fun mixStereoPcm16(rootPcm: ByteArray): ByteArray {
        if (!enabled || rootPcm.size < 4) return rootPcm
        val frameCount = rootPcm.size / 4
        val mono = ShortArray(frameCount)
        ringBuffer.readInto(mono)
        val currentGain = gain
        for (frame in 0 until frameCount) {
            val offset = frame * 4
            val left = ((rootPcm[offset].toInt() and 0xff) or (rootPcm[offset + 1].toInt() shl 8)).toShort().toInt()
            val right = ((rootPcm[offset + 2].toInt() and 0xff) or (rootPcm[offset + 3].toInt() shl 8)).toShort().toInt()
            val add = (mono[frame].toFloat() * currentGain).toInt()
            writeSample(rootPcm, offset, left + add)
            writeSample(rootPcm, offset + 2, right + add)
        }
        return rootPcm
    }

    fun asRootEncoderEffect(): CustomAudioEffect = object : CustomAudioEffect() {
        override fun process(pcmBuffer: ByteArray): ByteArray = mixStereoPcm16(pcmBuffer)
    }

    private fun writeSample(target: ByteArray, offset: Int, value: Int) {
        val clipped = value.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
        target[offset] = (clipped and 0xff).toByte()
        target[offset + 1] = ((clipped shr 8) and 0xff).toByte()
    }
}
