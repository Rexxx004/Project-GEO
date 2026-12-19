package com.geozen.live.audio

import android.media.AudioFormat
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import com.pedro.encoder.input.audio.CustomAudioEffect
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.ArrayDeque

/**
 * Copies ExoPlayer's decoded PCM into a bounded queue without changing local playback.
 * RootEncoder consumes the queue from its MixAudioSource CustomAudioEffect callback.
 *
 * Media3 output is converted to 44.1 kHz stereo PCM16 so it matches RootEncoder's
 * configured audio encoder format. A bounded queue prevents a slow encoder callback
 * from allowing unbounded memory growth.
 */
@OptIn(UnstableApi::class)
object GeozenMusicPcmBus : TeeAudioProcessor.AudioBufferSink {
    const val OUTPUT_SAMPLE_RATE = 44_100
    private const val MAX_QUEUED_SAMPLES = OUTPUT_SAMPLE_RATE * 2 * 2

    private val lock = Any()
    private val samples = ArrayDeque<Short>()
    @Volatile private var sourceSampleRate = 0
    @Volatile private var sourceChannels = 0
    @Volatile private var sourceEncoding = C.ENCODING_INVALID
    @Volatile private var liveGain = 0.75f
    @Volatile private var liveMuted = false
    private var resampleAccumulator = 0L

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        synchronized(lock) {
            samples.clear()
            sourceSampleRate = sampleRateHz
            sourceChannels = channelCount
            sourceEncoding = encoding
            resampleAccumulator = 0L
        }
    }

    override fun handleBuffer(buffer: ByteBuffer) {
        val rate = sourceSampleRate
        val channels = sourceChannels
        if (rate <= 0 || channels <= 0 || sourceEncoding != AudioFormat.ENCODING_PCM_16BIT) return

        val input = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val frameBytes = channels * 2
        synchronized(lock) {
            while (input.remaining() >= frameBytes) {
                val left = input.short
                val right = if (channels >= 2) input.short else left
                repeat((channels - 2).coerceAtLeast(0)) { input.short }

                resampleAccumulator += OUTPUT_SAMPLE_RATE.toLong()
                while (resampleAccumulator >= rate.toLong()) {
                    appendFrame(left, right)
                    resampleAccumulator -= rate.toLong()
                }
            }
        }
    }

    private fun appendFrame(left: Short, right: Short) {
        while (samples.size > MAX_QUEUED_SAMPLES - 2) {
            if (samples.isNotEmpty()) samples.removeFirst()
            if (samples.isNotEmpty()) samples.removeFirst()
        }
        samples.addLast(left)
        samples.addLast(right)
    }

    fun setLiveGain(value: Float) {
        liveGain = value.coerceIn(0f, 2f)
        if (liveGain > 0f) liveMuted = false
    }

    fun setLiveMuted(value: Boolean) {
        liveMuted = value
    }

    fun liveGain(): Float = liveGain
    fun isLiveMuted(): Boolean = liveMuted

    fun clear() {
        synchronized(lock) { samples.clear(); resampleAccumulator = 0L }
    }

    /** Returns the same PCM buffer after adding the queued music bus with saturation. */
    fun mixInto(rootEncoderPcm: ByteArray): ByteArray {
        val gain = liveGain
        val muted = liveMuted
        synchronized(lock) {
            var index = 0
            while (index + 3 < rootEncoderPcm.size) {
                val musicLeft = if (samples.size >= 2) samples.removeFirst().toInt() else 0
                val musicRight = if (samples.isNotEmpty()) samples.removeFirst().toInt() else 0
                if (!muted && gain > 0f) {
                    val left = ((rootEncoderPcm[index].toInt() and 0xff) or (rootEncoderPcm[index + 1].toInt() shl 8)).toShort().toInt()
                    val right = ((rootEncoderPcm[index + 2].toInt() and 0xff) or (rootEncoderPcm[index + 3].toInt() shl 8)).toShort().toInt()
                    writeShort(rootEncoderPcm, index, (left + musicLeft * gain).toInt())
                    writeShort(rootEncoderPcm, index + 2, (right + musicRight * gain).toInt())
                }
                index += 4
            }
        }
        return rootEncoderPcm
    }

    private fun writeShort(target: ByteArray, offset: Int, value: Int) {
        val clipped = value.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
        target[offset] = (clipped and 0xff).toByte()
        target[offset + 1] = ((clipped shr 8) and 0xff).toByte()
    }

    fun rootEncoderEffect(): CustomAudioEffect = object : CustomAudioEffect() {
        override fun process(pcmBuffer: ByteArray): ByteArray = mixInto(pcmBuffer)
    }
}
