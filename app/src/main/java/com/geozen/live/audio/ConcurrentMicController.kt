package com.geozen.live.audio

import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

enum class ConcurrentMicStatus { PROBING, MIXED_ACTIVE, SILENCED_BY_SYSTEM, UNSUPPORTED_ON_DEVICE }

/**
 * Optional second-client microphone probe. It never changes the existing RootEncoder source.
 * AudioRecord and AudioManager callbacks are owned by a dedicated worker/lifecycle pair.
 */
class ConcurrentMicController(
    private val context: Context,
    private val telemetry: AudioTelemetryLogger,
    private val ringBuffer: LiveAudioRingBuffer? = null,
    private val onStatus: (ConcurrentMicStatus, String) -> Unit = { _, _ -> }
) {
    companion object {
        private const val SAMPLE_RATE = 44_100
        private const val RMS_SILENCE_THRESHOLD = 120.0
        private const val SILENCE_WINDOW_MS = 400L
        private const val COOLDOWN_MS = 30_000L
        private val RETRY_DELAYS = longArrayOf(600L, 1_200L, 2_400L)
    }

    private val running = AtomicBoolean(false)
    private val stateLock = Any()
    private val activeConfigs = mutableListOf<AudioRecordingConfiguration>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var callback: AudioManager.AudioRecordingCallback? = null
    private var worker: Thread? = null
    @Volatile private var currentStatus = ConcurrentMicStatus.PROBING
    @Volatile private var currentSource = MediaRecorder.AudioSource.MIC

    private val deviceKey = "${Build.MANUFACTURER}|${Build.MODEL}|${Build.VERSION.SDK_INT}"
    private val cachePrefs = context.getSharedPreferences("geozen_mic_probe_cache", Context.MODE_PRIVATE)

    fun start() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            publish(ConcurrentMicStatus.UNSUPPORTED_ON_DEVICE, "Audio recording callbacks are unavailable on this Android version.")
            return
        }
        if (!running.compareAndSet(false, true)) return
        registerRecordingCallback()
        worker = Thread({ probeLoop() }, "GEOZEN-Mic-Probe").apply {
            priority = Thread.NORM_PRIORITY
            start()
        }
    }

    fun stop() {
        running.set(false)
        worker?.interrupt()
        runCatching { activeRecord?.stop() }
        worker?.join(1_000)
        worker = null
        callback?.let { runCatching { audioManager.unregisterAudioRecordingCallback(it) } }
        callback = null
        ringBuffer?.clear()
    }

    fun status(): ConcurrentMicStatus = currentStatus

    fun retryNow() {
        cachePrefs.edit().remove(deviceKey).apply()
        stop()
        start()
    }

    private fun registerRecordingCallback() {
        val listener = object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
                synchronized(stateLock) {
                    activeConfigs.clear()
                    activeConfigs.addAll(configs)
                }
                val own = configs.firstOrNull { it.clientAudioSessionId == probeSessionId }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && own?.isClientSilenced == true) {
                    publish(ConcurrentMicStatus.SILENCED_BY_SYSTEM, "Android reports the probe microphone client as silenced.")
                }
            }
        }
        callback = listener
        runCatching {
            audioManager.registerAudioRecordingCallback(listener, mainHandler)
            synchronized(stateLock) {
                activeConfigs.clear()
                activeConfigs.addAll(audioManager.activeRecordingConfigurations)
            }
        }.onFailure { telemetry.log("CALLBACK_ERROR", it.message ?: "callback registration failed") }
    }

    @Volatile private var probeSessionId = -1
    @Volatile private var activeRecord: AudioRecord? = null

    private fun probeLoop() {
        val cached = cachePrefs.getString(deviceKey, null)
        if (cached == ConcurrentMicStatus.UNSUPPORTED_ON_DEVICE.name) {
            publish(ConcurrentMicStatus.UNSUPPORTED_ON_DEVICE, "Probe previously failed on this device/API combination; retry is available after clearing the cache.")
            running.set(false)
            return
        }
        var retry = 0
        while (running.get()) {
            val source = if (retry == 0) MediaRecorder.AudioSource.MIC else MediaRecorder.AudioSource.CAMCORDER
            currentSource = source
            val record = createRecorder(source)
            if (record == null) {
                telemetry.log("OPEN_FAILED", "AudioRecord initialization failed", source = source)
                if (retry >= RETRY_DELAYS.size) {
                    cachePrefs.edit().putString(deviceKey, ConcurrentMicStatus.UNSUPPORTED_ON_DEVICE.name).apply()
                    publish(ConcurrentMicStatus.UNSUPPORTED_ON_DEVICE, "Android could not initialize a second microphone input.")
                    running.set(false)
                    return
                }
                sleepRetry(retry++)
                continue
            }
            activeRecord = record
            probeSessionId = record.audioSessionId
            var lowSince = 0L
            var retryRequested = false
            val buffer = ShortArray(1024)
            try {
                record.startRecording()
                if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw IllegalStateException("AudioRecord did not enter recording state")
                publish(ConcurrentMicStatus.PROBING, "Second microphone client opened; checking concurrent capture.")
                while (running.get() && !retryRequested) {
                    val count = record.read(buffer, 0, buffer.size, AudioRecord.READ_BLOCKING)
                    if (count <= 0) {
                        if (count < 0) throw IllegalStateException("AudioRecord.read error=$count")
                        continue
                    }
                    val rms = calculateRms(buffer, count)
                    ringBuffer?.write(buffer, 0, count)
                    val configs = synchronized(stateLock) { activeConfigs.toList() }
                    val multiClient = configs.size >= 3
                    val ownConfig = configs.firstOrNull { it.clientAudioSessionId == probeSessionId }
                    val ownSilenced = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && ownConfig?.isClientSilenced == true
                    val anySystemSilenced = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && configs.any { it.isClientSilenced }
                    if (ownSilenced || anySystemSilenced || (multiClient && rms < RMS_SILENCE_THRESHOLD)) {
                        if (lowSince == 0L) lowSince = System.currentTimeMillis()
                        if (ownSilenced || anySystemSilenced || System.currentTimeMillis() - lowSince >= SILENCE_WINDOW_MS) {
                            val detail = if (ownSilenced) "Android marked the probe client silenced." else if (anySystemSilenced) "Android marked an active recording client silenced." else "Probe input stayed near-silent for 400 ms with an additional capture client."
                            publish(ConcurrentMicStatus.SILENCED_BY_SYSTEM, detail)
                            telemetry.log("SILENCED_BY_SYSTEM", "multi-client system silence; clients=${configs.size}; ownSilenced=$ownSilenced", rms, source)
                            retryRequested = true
                        }
                    } else if (rms >= RMS_SILENCE_THRESHOLD) {
                        lowSince = 0L
                        publish(ConcurrentMicStatus.MIXED_ACTIVE, "Concurrent capture probe has non-silent input; clients=${configs.size}.")
                        telemetry.log("MIXED_ACTIVE", "non-silent probe; clients=${configs.size}", rms, source)
                    } else {
                        lowSince = 0L
                        publish(ConcurrentMicStatus.PROBING, "Low microphone level; waiting for voice or a reliable system-silence signal.")
                    }
                }
            } catch (error: Throwable) {
                if (running.get()) telemetry.log("READ_ERROR", error.message ?: error.javaClass.simpleName, source = source)
                retryRequested = true
            } finally {
                runCatching { if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) record.stop() }
                record.release()
                activeRecord = null
                probeSessionId = -1
            }
            if (!running.get()) break
            if (!retryRequested) break
            if (retry >= RETRY_DELAYS.size) {
                publish(ConcurrentMicStatus.SILENCED_BY_SYSTEM, "Concurrent mic was silenced after three recovery attempts; retry is cooling down.")
                telemetry.log("COOLDOWN", "three retries exhausted", source = source)
                sleep(COOLDOWN_MS)
                retry = 0
            } else {
                sleepRetry(retry++)
            }
        }
    }

    private fun createRecorder(source: Int): AudioRecord? {
        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuffer <= 0) return null
        return runCatching {
            AudioRecord.Builder()
                .setAudioSource(source)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(minBuffer, 4096))
                .build()
                .takeIf { it.state == AudioRecord.STATE_INITIALIZED }
                ?.also { telemetry.log("OPENED", "AudioRecord initialized", source = source) }
        }.getOrNull()
    }

    private fun calculateRms(samples: ShortArray, count: Int): Double {
        if (count <= 0) return 0.0
        var sum = 0.0
        for (i in 0 until count) {
            val sample = samples[i].toDouble()
            sum += sample * sample
        }
        return sqrt(sum / count)
    }

    private fun sleepRetry(index: Int) = sleep(RETRY_DELAYS[index.coerceIn(RETRY_DELAYS.indices)])
    private fun sleep(ms: Long) {
        try { Thread.sleep(ms) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
    }

    private fun publish(status: ConcurrentMicStatus, message: String) {
        currentStatus = status
        if (status != ConcurrentMicStatus.PROBING) {
            cachePrefs.edit().putString(deviceKey, status.name).apply()
        }
        telemetry.log(status.name, message, source = currentSource)
        mainHandler.post { if (running.get() || status == ConcurrentMicStatus.UNSUPPORTED_ON_DEVICE) onStatus(status, message) }
    }
}
