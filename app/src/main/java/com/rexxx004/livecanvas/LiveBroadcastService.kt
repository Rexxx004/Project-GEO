package com.geozen.live

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.AudioDeviceInfo
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.media.MediaScannerConnection
import android.util.Log
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Environment
import android.provider.MediaStore
import android.os.IBinder
import com.pedro.common.ConnectChecker
import com.pedro.encoder.input.sources.audio.MicrophoneSource
import com.pedro.encoder.input.sources.audio.MixAudioSource
import com.pedro.encoder.input.sources.video.ScreenSource
import com.pedro.encoder.input.sources.video.NoVideoSource
import com.pedro.encoder.input.gl.render.filters.ViewFilterRender
import com.pedro.library.generic.GenericStream
import com.pedro.common.VideoCodec
import com.pedro.encoder.utils.CodecUtil
import com.geozen.live.audio.GeozenMusicPcmBus
import com.geozen.live.audio.AudioDeviceSelector
import com.geozen.live.audio.AudioTelemetryLogger
import com.geozen.live.audio.ConcurrentMicController
import com.geozen.live.audio.ConcurrentMicStatus
import com.geozen.live.audio.LiveAudioMixer
import com.geozen.live.audio.LiveAudioRingBuffer
import com.pedro.encoder.input.audio.CustomAudioEffect

import androidx.media3.common.Player
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Shared music output gain used by the Media3 ExoPlayer instance owned by MainActivity.
 */
object GeozenMusicAudio {
    @Volatile private var activePlayer: Player? = null

    fun currentLevel(context: Context): Float =
        context.getSharedPreferences(LiveBroadcastService.PREFS, Context.MODE_PRIVATE)
            .getFloat(LiveBroadcastService.KEY_MUSIC_VOLUME, 0.45f)
            .coerceIn(0f, 1f)

    @Synchronized
    fun attach(context: Context, player: Player) {
        activePlayer = player
        val level = currentLevel(context)
        runCatching { player.volume = level }
    }

    @Synchronized
    fun detach(player: Player) {
        if (activePlayer === player) activePlayer = null
    }

    @Synchronized
    fun setLevel(context: Context, value: Float) {
        val level = value.coerceIn(0f, 1f)
        context.getSharedPreferences(LiveBroadcastService.PREFS, Context.MODE_PRIVATE)
            .edit().putFloat(LiveBroadcastService.KEY_MUSIC_VOLUME, level).apply()
        runCatching { activePlayer?.let { it.volume = level } }
    }

}

/**
 * Screen + audio broadcast engine backed by RootEncoder.
 * The screen source is attached after encoder preparation, matching the
 * RootEncoder MediaProjection flow and avoiding an uninitialized source surface.
 */
class LiveBroadcastService : Service(), ConnectChecker {

    private var stream: GenericStream? = null
    // Keep the exact MixAudioSource instance used by RootEncoder; do not rely on a
    // nullable GenericStream.audioSource accessor when applying live mixer changes.
    @Volatile private var liveMixAudioSource: MixAudioSource? = null
    private var projection: MediaProjection? = null
    private var thermalPowerManager: PowerManager? = null
    private var thermalStatusListener: Any? = null
    private var requestedLiveBitrate = DEFAULT_VIDEO_BITRATE
    private var overlayCanvas: OverlayCanvasRenderer? = null
    private var overlayFilter: ViewFilterRender? = null
    private var captureFrameFilter: ScreenCaptureFrameFilterRender? = null
    private var outputPresetJson: String = ""
    private var outputVideoWidth: Int = DEFAULT_WIDTH
    private var outputVideoHeight: Int = DEFAULT_HEIGHT
    private val overlayMainHandler = Handler(Looper.getMainLooper())
    private var overlayAttachTask: Runnable? = null
    private var recordOnlySession = false
    private var overlayAttached = false
    private var pendingRecordStart = false
    private var finishRecordOnlyAfterStop = false
    private var finishBroadcastAfterStop = false
    private var currentRecordPath: String? = null
    private var audioManager: AudioManager? = null
    private var recordingCallback: AudioManager.AudioRecordingCallback? = null
    private var concurrentMicController: ConcurrentMicController? = null
    private var probeRingBuffer: LiveAudioRingBuffer? = null
    private var probeMixer: LiveAudioMixer? = null
    private val prefs by lazy { getSharedPreferences(PREFS, Context.MODE_PRIVATE) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            if (pendingRecordStart) {
                pendingRecordStart = false
                setRecordStatus("cancelled", currentRecordPath, "Rekaman dibatalkan sebelum compositor siap.")
                stopBroadcast()
                setStatus("offline", "Siaran dihentikan.")
                stopSelf()
            } else if (prefs.getBoolean(KEY_RECORDING, false)) {
                finishBroadcastAfterStop = true
                stopRecording()
            } else {
                stopBroadcast()
                setStatus("offline", "Siaran dihentikan.")
                stopSelf()
            }
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_STOP_RECORD) {
            if (recordOnlySession) {
                finishRecordOnlyAfterStop = true
                pendingRecordStart = false
                if (prefs.getBoolean(KEY_RECORDING, false)) {
                    stopRecording()
                } else {
                    finishSessionAfterRecording("Rekaman output selesai.", "offline")
                }
            } else if (pendingRecordStart) {
                pendingRecordStart = false
                setRecordStatus("cancelled", currentRecordPath, "Permintaan rekaman dibatalkan sebelum dimulai.")
            } else {
                stopRecording()
            }
            return START_STICKY
        }
        if (intent?.action == ACTION_START_RECORD && stream != null) {
            if (overlayAttached) startRecording() else {
                pendingRecordStart = true
                setRecordStatus("starting", currentRecordPath)
            }
            return START_STICKY
        }
        if (intent?.action == ACTION_UPDATE_OUTPUT_PRESET) {
            val updatedPreset = intent.getStringExtra(EXTRA_OUTPUT_PRESET_JSON).orEmpty()
            if (updatedPreset.isBlank()) return START_STICKY
            outputPresetJson = updatedPreset
            captureFrameFilter?.updatePreset(updatedPreset)
            val activeStream = stream
            val activeFilter = overlayFilter
            if (activeStream != null && activeFilter != null) {
                val previousCanvas = overlayCanvas
                // Transfer the already-running capture view into the replacement canvas.
                // Recreating MediaProjection would be invalid on Android 14+, while
                // dropping this view silently removes Screen Capture from the LIVE output.
                val captureView = previousCanvas?.detachCaptureViewForTransfer()
                val replacementCanvas = try {
                    OverlayCanvasRenderer(
                        applicationContext,
                        outputVideoWidth,
                        outputVideoHeight,
                        outputPresetJson,
                        mediaProjection = null,
                        reusableCaptureView = captureView,
                        externalScreenCapture = true
                    ).also { it.measureAndLayout() }
                } catch (error: Throwable) {
                    if (captureView != null) previousCanvas?.restoreCaptureViewAfterFailedTransfer(captureView)
                    setStatus("error", "Gagal menyiapkan overlay LIVE: ${error.message ?: "error"}")
                    return START_STICKY
                }
                overlayCanvas = replacementCanvas
                runCatching { activeFilter.view = replacementCanvas }
                    .onSuccess {
                        previousCanvas?.release()
                        android.util.Log.i("LiveBroadcastService", "Live overlay preset updated: ${replacementCanvas.childCount} layer(s).")
                    }
                    .onFailure { error ->
                        overlayCanvas = previousCanvas
                        val returnedCapture = replacementCanvas.detachCaptureViewForTransfer()
                        if (returnedCapture != null) previousCanvas?.restoreCaptureViewAfterFailedTransfer(returnedCapture)
                        replacementCanvas.release()
                        setStatus("error", "Gagal memperbarui overlay LIVE: ${error.message ?: "error"}")
                    }
            }
            return START_STICKY
        }
        if (intent?.action == ACTION_RETRY_MIC_PROBE) {
            concurrentMicController?.retryNow()
            return START_STICKY
        }
        if (intent?.action == ACTION_SET_MIC_DEVICE) {
            applyPreferredMicInput()
            return START_STICKY
        }
        if (intent?.action == ACTION_SET_AUDIO_LEVEL) {
            val target = intent.getStringExtra(EXTRA_AUDIO_TARGET).orEmpty()
            val level = intent.getFloatExtra(EXTRA_AUDIO_LEVEL, 1f).coerceIn(0f, 1f)
            val key = when (target) {
                "microphone" -> KEY_MIC_VOLUME
                "game" -> KEY_GAME_VOLUME
                "music" -> KEY_MUSIC_LIVE_VOLUME
                else -> null
            }
            if (key != null) {
                prefs.edit().putFloat(key, level).apply()
                val mixSource = liveMixAudioSource
                var applied = false
                when (target) {
                    "microphone" -> if (mixSource != null) {
                        mixSource.microphoneVolume = level
                        applied = true
                    }
                    "game" -> if (mixSource != null) {
                        mixSource.internalVolume = level
                        applied = true
                    }
                    "music" -> {
                        GeozenMusicPcmBus.setLiveGain(level)
                        GeozenMusicPcmBus.setLiveMuted(level <= 0f)
                        applied = true
                    }
                }
                Log.i(
                    "GEOZEN_AUDIO_MIXER",
                    "target=$target level=$level source=${mixSource?.javaClass?.simpleName ?: "none"} applied=$applied"
                )
            }
            return START_STICKY
        }

        if (stream != null) return START_STICKY
        recordOnlySession = intent?.action == ACTION_START_RECORD
        overlayAttached = false
        pendingRecordStart = false
        val endpoint = intent?.getStringExtra(EXTRA_ENDPOINT).orEmpty()
        outputPresetJson = intent?.getStringExtra(EXTRA_OUTPUT_PRESET_JSON).orEmpty()
        val requestedWidth = intent?.getIntExtra(EXTRA_WIDTH, DEFAULT_WIDTH) ?: DEFAULT_WIDTH
        val requestedHeight = intent?.getIntExtra(EXTRA_HEIGHT, DEFAULT_HEIGHT) ?: DEFAULT_HEIGHT
        // Prefer a cooler encoder profile when Android reports elevated device heat.
        // The canvas aspect ratio is preserved, so normalized overlay positions remain valid.
        val thermalStatus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                (getSystemService(Context.POWER_SERVICE) as PowerManager).currentThermalStatus
            }.getOrDefault(PowerManager.THERMAL_STATUS_NONE)
        } else PowerManager.THERMAL_STATUS_NONE
        val thermalConstrained = thermalStatus >= PowerManager.THERMAL_STATUS_MODERATE
        val thermalSevere = thermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
        val initialOverlayFps = when {
            thermalSevere -> 8
            thermalConstrained -> 12
            else -> 15
        }
        val maxOutputDimension = if (thermalSevere) 1280f else 1920f
        val dimensionScale = minOf(
            1f,
            maxOutputDimension / maxOf(requestedWidth, requestedHeight, 1).toFloat()
        )
        val scaledWidth = (requestedWidth * dimensionScale).toInt().coerceAtLeast(240)
        val scaledHeight = (requestedHeight * dimensionScale).toInt().coerceAtLeast(240)
        val videoWidth = if (scaledWidth % 2 == 0) scaledWidth else scaledWidth - 1
        val videoHeight = if (scaledHeight % 2 == 0) scaledHeight else scaledHeight - 1
        outputVideoWidth = videoWidth
        outputVideoHeight = videoHeight
        val requestedBitrate = intent?.getIntExtra(EXTRA_VIDEO_BITRATE, DEFAULT_VIDEO_BITRATE) ?: DEFAULT_VIDEO_BITRATE
        val videoBitrate = when {
            thermalSevere -> minOf(requestedBitrate, 2_500_000)
            thermalConstrained -> minOf(requestedBitrate, 3_500_000)
            else -> requestedBitrate
        }
        val requestedFps = intent?.getIntExtra(EXTRA_FPS, DEFAULT_FPS) ?: DEFAULT_FPS
        val targetFps = if (thermalConstrained) minOf(requestedFps, 30) else requestedFps
        val thermalNote = when {
            thermalSevere -> "Suhu perangkat tinggi: output otomatis dibatasi maksimal 720p/30 FPS."
            thermalConstrained && requestedFps > 30 -> "Suhu perangkat meningkat: FPS output dibatasi ke 30."
            thermalConstrained && requestedBitrate > videoBitrate -> "Suhu perangkat meningkat: bitrate output diturunkan."
            else -> ""
        }
        val requestedCodec = intent?.getStringExtra(EXTRA_VIDEO_CODEC).orEmpty().ifBlank { "H.264" }
        val requestedEncoder = intent?.getStringExtra(EXTRA_ENCODER_TYPE).orEmpty().ifBlank { "Auto" }
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        val data = if (Build.VERSION.SDK_INT >= 33) {
            intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_DATA)
        }

        if ((!recordOnlySession && !(endpoint.startsWith("rtmp://") || endpoint.startsWith("rtmps://"))) ||
            resultCode != android.app.Activity.RESULT_OK || data == null
        ) {
            setStatus("error", if (recordOnlySession) "Izin capture belum siap untuk merekam." else "Endpoint atau izin tangkap layar belum siap. Periksa pengaturan RTMP dan izin capture di Editor.")
            stopSelf()
            return START_NOT_STICKY
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
            checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            setStatus("permission_required", "Izin mikrofon belum aktif. Aktifkan izin mikrofon di Android lalu coba lagi.")
            stopSelf()
            return START_NOT_STICKY
        }

        return try {
            createNotificationChannel()
            val notification = buildNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val activeProjection = manager.getMediaProjection(resultCode, data)
                ?: throw IllegalStateException("MediaProjection tidak tersedia")
            projection = activeProjection

            val gameMicCompat = prefs.getBoolean(KEY_GAME_MIC_COMPATIBILITY, true)
            val probeEnabled = prefs.getBoolean(KEY_ENABLE_CONCURRENT_MIC_PROBE, false)
            if (!probeEnabled) {
                prefs.edit().remove(KEY_CONCURRENT_MIC_STATUS).remove(KEY_CONCURRENT_MIC_MESSAGE).apply()
            }
            val ringMixerEnabled = probeEnabled && prefs.getBoolean(KEY_ENABLE_RING_BUFFER_MIXER, false)
            probeRingBuffer = if (probeEnabled || ringMixerEnabled) LiveAudioRingBuffer(AUDIO_SAMPLE_RATE * 2) else null
            probeMixer = probeRingBuffer?.let { LiveAudioMixer(it).apply { setEnabled(ringMixerEnabled) } }
            val musicEffect = GeozenMusicPcmBus.rootEncoderEffect()
            val combinedAudioEffect = object : CustomAudioEffect() {
                override fun process(pcmBuffer: ByteArray): ByteArray {
                    val withMusic = musicEffect.process(pcmBuffer)
                    return probeMixer?.mixStereoPcm16(withMusic) ?: withMusic
                }
            }
            val audioSource = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MixAudioSource(
                    mediaProjection = activeProjection,
                    mediaProjectionCallback = null,
                    microphoneAudioSource = MediaRecorder.AudioSource.DEFAULT
                ).apply {
                    microphoneVolume = prefs.getFloat(KEY_MIC_VOLUME, 0.8f).coerceIn(0f, 1f)
                    internalVolume = prefs.getFloat(KEY_GAME_VOLUME, 0.8f).coerceIn(0f, 1f)
                    setPreferredDevice(resolvePreferredMicInputDevice())
                    setAudioEffect(combinedAudioEffect)
                }
            } else {
                MicrophoneSource(MediaRecorder.AudioSource.DEFAULT).apply {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        setPreferredDevice(resolvePreferredMicInputDevice())
                    }
                    setAudioEffect(GeozenMusicPcmBus.rootEncoderEffect())
                }
            }
            liveMixAudioSource = audioSource as? MixAudioSource
            val musicLiveLevel = prefs.getFloat(KEY_MUSIC_LIVE_VOLUME, .75f).coerceIn(0f, 1f)
            GeozenMusicPcmBus.setLiveGain(musicLiveLevel)
            GeozenMusicPcmBus.setLiveMuted(musicLiveLevel <= 0f)

            // RootEncoder's screen-stream example prepares the encoder with NoVideoSource,
            // then attaches ScreenSource using changeVideoSource after prepareVideo().
            // This ordering is important for the MediaProjection input surface.
            val candidate = GenericStream(
                applicationContext,
                this,
                NoVideoSource(),
                audioSource
            )
            // MediaProjection already manages display rotation. Force rendering so static
            // screens still emit frames, and set orientation after prepareVideo() below.
            candidate.getGlInterface().setForceRender(true, targetFps)
            candidate.setVideoCodec(if (requestedCodec.equals("H.265", true)) VideoCodec.H265 else VideoCodec.H264)
            val codecType = when (requestedEncoder) {
                "Hardware" -> CodecUtil.CodecType.HARDWARE
                "Software" -> CodecUtil.CodecType.SOFTWARE
                // Auto prefers hardware to reduce CPU load and heat, with fallback.
                else -> CodecUtil.CodecType.HARDWARE
            }
            candidate.forceCodecType(codecType, CodecUtil.CodecType.FIRST_COMPATIBLE_FOUND)

            // Skip duplicate hardware AEC/NS when game mic compatibility is enabled so Android's
            // audio HAL is less likely to silence the broadcast mic when MLBB/PUBGM opens voice chat.
            val echoRequested = !gameMicCompat && prefs.getBoolean(KEY_ECHO_CANCELLATION, false)
            val noiseRequested = !gameMicCompat && prefs.getBoolean(KEY_NOISE_SUPPRESSION, false)
            val echoAvailable = AcousticEchoCanceler.isAvailable()
            val noiseAvailable = NoiseSuppressor.isAvailable()
            val useEchoCanceler = echoRequested && echoAvailable
            val useNoiseSuppressor = noiseRequested && noiseAvailable
            if (echoRequested && !echoAvailable) {
                android.util.Log.w("LiveBroadcastService", "Echo Cancellation requested but unavailable on this device.")
            }
            if (noiseRequested && !noiseAvailable) {
                android.util.Log.w("LiveBroadcastService", "Noise Suppression requested but unavailable on this device.")
            }

            val prepared = candidate.prepareVideo(
                width = videoWidth,
                height = videoHeight,
                bitrate = videoBitrate,
                fps = targetFps,
                iFrameInterval = KEYFRAME_INTERVAL_SECONDS,
                rotation = VIDEO_ROTATION
            ) && candidate.prepareAudio(
                sampleRate = AUDIO_SAMPLE_RATE,
                isStereo = true,
                bitrate = AUDIO_BITRATE,
                echoCanceler = useEchoCanceler,
                noiseSuppressor = useNoiseSuppressor
            )

            if (!prepared) {
                candidate.release()
                throw IllegalStateException("Encoder audio/video gagal disiapkan")
            }

            // RootEncoder requires the screen orientation override after prepareVideo(),
            // then the MediaProjection source is attached to the prepared encoder.
            candidate.getGlInterface().setCameraOrientation(0)
            candidate.changeVideoSource(ScreenSource(applicationContext, activeProjection))

            // Crop the screen texture into the exact normalized Screen/Game Capture frame
            // configured in the selected editor preset. Black remains outside that frame.
            val frameFilter = ScreenCaptureFrameFilterRender(outputPresetJson)
            candidate.getGlInterface().addFilter(frameFilter)
            captureFrameFilter = frameFilter

            // Keep the candidate reachable by stopBroadcast before configuring overlays.
            stream = candidate

            // Composite overlays transparently on top of ScreenSource using ViewFilterRender.
            // This avoids RootEncoder ViewSurfaceFilterRender VirtualDisplay/Presentation
            // black-screen bug and avoids creating a second VirtualDisplay on the same MediaProjection.
            val outputCanvas = OverlayCanvasRenderer(
                applicationContext,
                videoWidth,
                videoHeight,
                outputPresetJson,
                mediaProjection = null,
                reusableCaptureView = null,
                externalScreenCapture = true
            ).also { it.measureAndLayout() }
            val canvasFilter = ViewFilterRender().apply {
                view = outputCanvas
                // The game capture remains at the selected stream FPS; the UI overlay
                // only needs 15 FPS and this avoids a busy render loop on the UI filter.
                this.targetFps = initialOverlayFps
            }
            overlayCanvas = outputCanvas
            overlayFilter = canvasFilter
            candidate.getGlInterface().addFilter(canvasFilter)
            overlayAttached = true
            startMicStateMonitoring()
            android.util.Log.i(
                "LiveBroadcastService",
                "ScreenSource frame crop + ViewFilterRender ready: ${outputCanvas.childCount} overlay layer(s), ${videoWidth}x${videoHeight} @ ${targetFps}fps, gameMicCompat=$gameMicCompat, echoCanceler=$useEchoCanceler, noiseSuppressor=$useNoiseSuppressor."
            )

            if (recordOnlySession) {
                setStatus("recording", listOf("Menyiapkan rekaman layar dan overlay…", thermalNote).filter { it.isNotBlank() }.joinToString(" "))
                startRecording()
            } else {
                setStatus("connecting", listOf("Menghubungkan video layar dan overlay ke server siaran…", thermalNote).filter { it.isNotBlank() }.joinToString(" "))
                candidate.startStream(endpoint)
            }
            startThermalMonitoring(requestedBitrate)
            START_STICKY
        } catch (error: Exception) {
            android.util.Log.e("LiveBroadcastService", "Failed to initialize broadcast", error)
            stopBroadcast()
            setStatus("error", error.message ?: error.javaClass.simpleName)
            stopSelf()
            START_NOT_STICKY
        }
    }

    private fun startRecording() {
        val activeStream = stream ?: run {
            setRecordStatus("error", currentRecordPath, "Encoder belum siap.")
            return
        }
        if (prefs.getBoolean(KEY_RECORDING, false)) return
        val directory = File(getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: filesDir, "GEOZEN")
        if (!directory.exists() && !directory.mkdirs()) {
            setRecordStatus("error", currentRecordPath, "Folder rekaman tidak dapat dibuat.")
            return
        }
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(directory, "GEOZEN_${timestamp}.mp4")
        currentRecordPath = file.absolutePath
        setRecordStatus("starting", file.absolutePath)
        try {
            activeStream.startRecord(file.absolutePath) { status ->
                when (status.name) {
                    "RECORDING" -> setRecordStatus("recording", file.absolutePath)
                    "STOPPED" -> {
                        val galleryUri = publishRecordingToGallery(file)
                        val savedLocation = galleryUri ?: file.absolutePath
                        val saveMessage = if (galleryUri != null) {
                            "Video tersimpan di Galeri • Movies/GEOZEN."
                        } else {
                            "Video tersimpan di folder aplikasi: Movies/GEOZEN."
                        }
                        setRecordStatus("saved", savedLocation, saveMessage)
                        if (galleryUri == null) {
                            MediaScannerConnection.scanFile(this, arrayOf(file.absolutePath), arrayOf("video/mp4"), null)
                        }
                        if (finishRecordOnlyAfterStop || finishBroadcastAfterStop) {
                            overlayMainHandler.post {
                                val recordOnly = finishRecordOnlyAfterStop
                                finishRecordOnlyAfterStop = false
                                finishBroadcastAfterStop = false
                                finishSessionAfterRecording(
                                    if (recordOnly) "Rekaman output selesai." else "Siaran dan rekaman dihentikan.",
                                    "offline"
                                )
                            }
                        }
                    }
                    "FAILED" -> {
                        setRecordStatus("error", file.absolutePath, "RootEncoder gagal menulis file rekaman.")
                        if (finishRecordOnlyAfterStop || finishBroadcastAfterStop) {
                            overlayMainHandler.post {
                                finishRecordOnlyAfterStop = false
                                finishBroadcastAfterStop = false
                                finishSessionAfterRecording("Rekaman gagal diselesaikan.", "error")
                            }
                        }
                    }
                }
            }
        } catch (error: Exception) {
            setRecordStatus("error", file.absolutePath, error.message ?: "Tidak dapat memulai rekaman.")
        }
    }

    private fun publishRecordingToGallery(source: File): String? {
        if (!source.exists() || source.length() <= 0L || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        var destination: android.net.Uri? = null
        return try {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, source.name)
                put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/GEOZEN")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val inserted = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("MediaStore tidak dapat membuat file video.")
            destination = inserted
            val output = contentResolver.openOutputStream(inserted, "w")
                ?: throw IllegalStateException("MediaStore tidak dapat membuka file video.")
            output.use { target ->
                source.inputStream().use { input -> input.copyTo(target) }
            }
            val ready = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            contentResolver.update(inserted, ready, null, null)
            source.delete()
            inserted.toString()
        } catch (error: Exception) {
            destination?.let { runCatching { contentResolver.delete(it, null, null) } }
            android.util.Log.e("LiveBroadcastService", "Unable to publish recording to gallery", error)
            null
        }
    }

    private fun stopRecording() {
        val activeStream = stream
        if (activeStream == null || !prefs.getBoolean(KEY_RECORDING, false)) return
        val path = currentRecordPath ?: prefs.getString(KEY_RECORD_PATH, null)
        setRecordStatus("stopping", path)
        runCatching { activeStream.stopRecord() }
            .onFailure {
                setRecordStatus("error", path, it.message ?: "Gagal menghentikan rekaman.")
                if (finishRecordOnlyAfterStop || finishBroadcastAfterStop) {
                    finishRecordOnlyAfterStop = false
                    finishBroadcastAfterStop = false
                    finishSessionAfterRecording("Rekaman gagal dihentikan.", "error")
                }
            }
    }

    private fun finishSessionAfterRecording(message: String, status: String) {
        stopBroadcast()
        setStatus(status, message)
        stopSelf()
    }

    private fun setRecordStatus(status: String, path: String?, message: String = "") {
        val active = status == "starting" || status == "recording" || status == "stopping"
        prefs.edit()
            .putString(KEY_RECORD_STATUS, status)
            .putString(KEY_RECORD_PATH, path)
            .putString(KEY_RECORD_MESSAGE, message)
            .putBoolean(KEY_RECORDING, active)
            .apply()
    }

    private fun stopBroadcast() {
        // Detach references before stopping RootEncoder: stopStream() may synchronously
        // invoke onDisconnect(), and the callback must not recursively stop the same stream.
        overlayAttachTask?.let(overlayMainHandler::removeCallbacks)
        overlayAttachTask = null
        stopThermalMonitoring()
        val activeStream = stream
        val activeCanvas = overlayCanvas
        val activeProjection = projection
        if (prefs.getBoolean(KEY_RECORDING, false)) {
            val path = currentRecordPath ?: prefs.getString(KEY_RECORD_PATH, null)
            runCatching { activeStream?.stopRecord() }
            setRecordStatus("interrupted", path, "Sesi output dihentikan sebelum rekaman selesai.")
        }
        recordOnlySession = false
        overlayAttached = false
        pendingRecordStart = false
        finishRecordOnlyAfterStop = false
        finishBroadcastAfterStop = false
        currentRecordPath = null
        stream = null
        liveMixAudioSource = null
        overlayCanvas = null
        overlayFilter = null
        captureFrameFilter = null
        outputPresetJson = ""
        outputVideoWidth = DEFAULT_WIDTH
        outputVideoHeight = DEFAULT_HEIGHT
        projection = null

        runCatching { activeStream?.stopStream() }
        runCatching { activeStream?.release() }
        runCatching { activeCanvas?.release() }
        stopMicStateMonitoring()
        probeRingBuffer?.clear()
        probeRingBuffer = null
        probeMixer = null
        prefs.edit().remove(KEY_CONCURRENT_MIC_STATUS).remove(KEY_CONCURRENT_MIC_MESSAGE).apply()
        GeozenMusicPcmBus.clear()
        prefs.edit().remove(KEY_STARTED_AT).apply()
        runCatching { activeProjection?.stop() }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    private fun startThermalMonitoring(requestedBitrate: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        stopThermalMonitoring()
        val manager = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        requestedLiveBitrate = requestedBitrate
        val listener = PowerManager.OnThermalStatusChangedListener { status ->
            val activeStream = stream ?: return@OnThermalStatusChangedListener
            val severe = status >= PowerManager.THERMAL_STATUS_SEVERE
            val constrained = status >= PowerManager.THERMAL_STATUS_MODERATE
            val bitrateLimit = when {
                severe -> 2_500_000
                constrained -> 3_500_000
                else -> requestedLiveBitrate
            }
            val nextBitrate = minOf(requestedLiveBitrate, bitrateLimit)
            runCatching { activeStream.setVideoBitrateOnFly(nextBitrate) }
                .onFailure { android.util.Log.w("LiveBroadcastService", "Thermal bitrate adaptation failed.", it) }
            overlayFilter?.targetFps = when {
                severe -> 8
                constrained -> 12
                else -> 15
            }
            if (constrained) {
                android.util.Log.w(
                    "LiveBroadcastService",
                    "Thermal status=$status; limiting output bitrate to $nextBitrate and overlay refresh to ${overlayFilter?.targetFps ?: 0} FPS."
                )
            } else {
                android.util.Log.i("LiveBroadcastService", "Thermal status recovered; output bitrate restored to $nextBitrate.")
            }
        }
        thermalPowerManager = manager
        thermalStatusListener = listener
        runCatching { manager.addThermalStatusListener(mainExecutor, listener) }
            .onFailure {
                thermalPowerManager = null
                thermalStatusListener = null
                android.util.Log.w("LiveBroadcastService", "Thermal status listener unavailable.", it)
            }
    }

    private fun stopThermalMonitoring() {
        val manager = thermalPowerManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val listener = thermalStatusListener as? PowerManager.OnThermalStatusChangedListener
            if (manager != null && listener != null) {
                runCatching { manager.removeThermalStatusListener(listener) }
            }
        }
        thermalPowerManager = null
        thermalStatusListener = null
    }

    private fun startMicStateMonitoring() {
        stopMicStateMonitoring()
        val manager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        if (prefs.getBoolean(KEY_ENABLE_CONCURRENT_MIC_PROBE, false)) {
            val telemetry = AudioTelemetryLogger(this, prefs.getBoolean(KEY_ENABLE_TELEMETRY_LOGGER, true))
            val controller = ConcurrentMicController(this, telemetry, probeRingBuffer) { status, message ->
                val state = when (status) {
                    ConcurrentMicStatus.MIXED_ACTIVE -> "concurrent_ok"
                    ConcurrentMicStatus.SILENCED_BY_SYSTEM -> "muted_by_game"
                    ConcurrentMicStatus.UNSUPPORTED_ON_DEVICE -> "fallback_only"
                    ConcurrentMicStatus.PROBING -> "auto_probe"
                }
                setConcurrentMicState(state, message)
                if (stream != null) {
                    val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    notificationManager.notify(NOTIFICATION_ID, buildNotification())
                }
            }
            concurrentMicController = controller
            controller.start()
        }
        audioManager = manager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val callback = object : AudioManager.AudioRecordingCallback() {
                override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
                    updateMicCaptureState(configs)
                }
            }
            recordingCallback = callback
            runCatching { manager.registerAudioRecordingCallback(callback, overlayMainHandler) }
            runCatching { updateMicCaptureState(manager.activeRecordingConfigurations) }
        } else {
            setMicCaptureState("active", "Mic LIVE aktif.")
        }
    }

    private fun stopMicStateMonitoring() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            recordingCallback?.let { cb ->
                runCatching { audioManager?.unregisterAudioRecordingCallback(cb) }
            }
        }
        recordingCallback = null
        audioManager = null
        concurrentMicController?.stop()
        concurrentMicController = null
        setMicCaptureState("idle", "")
    }

    private fun updateMicCaptureState(configs: List<AudioRecordingConfiguration>) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            setMicCaptureState("active", "Mic LIVE aktif.")
            return
        }
        val micConfigs = configs.filter {
            it.clientAudioSource != MediaRecorder.AudioSource.REMOTE_SUBMIX
        }
        // Android does not expose a public app-UID field for each recording config to
        // ordinary apps. Report any system-silenced mic client honestly instead of
        // claiming that GEOZEN itself is the one being silenced.
        val anySilenced = micConfigs.any { it.isClientSilenced }
        val hasVoiceComm = micConfigs.any { it.clientAudioSource == MediaRecorder.AudioSource.VOICE_COMMUNICATION }
        when {
            anySilenced -> setMicCaptureState(
                "silenced",
                "Android membisukan salah satu input mic aktif. Periksa mic LIVE dan voice chat game."
            )
            hasVoiceComm && micConfigs.size >= 2 -> setMicCaptureState(
                "shared",
                "Beberapa aplikasi sedang berbagi input mic; hasilnya bergantung pada kebijakan audio perangkat."
            )
            micConfigs.isNotEmpty() -> setMicCaptureState(
                "active",
                "Mic LIVE aktif."
            )
            else -> setMicCaptureState("active", "Menunggu sinyal mikrofon…")
        }
    }

    private fun setMicCaptureState(state: String, message: String) {
        prefs.edit()
            .putString(KEY_MIC_CAPTURE_STATE, state)
            .putString(KEY_MIC_CAPTURE_MESSAGE, message)
            .apply()
    }

    private fun setConcurrentMicState(state: String, message: String) {
        prefs.edit()
            .putString(KEY_CONCURRENT_MIC_STATUS, state)
            .putString(KEY_CONCURRENT_MIC_MESSAGE, message)
            .apply()
    }

    private fun resolvePreferredMicInputDevice(): AudioDeviceInfo? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return null
        val savedId = prefs.getInt(KEY_MIC_INPUT_DEVICE_ID, -1)
        val savedType = prefs.getInt(KEY_MIC_INPUT_DEVICE_TYPE, -1)
        val savedName = prefs.getString(KEY_MIC_INPUT_DEVICE_NAME, "").orEmpty()
        if (savedId < 0 && savedType < 0) return null
        val manager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return null
        return AudioDeviceSelector.resolvePreferred(this, savedId, savedType, savedName)
    }

    private fun applyPreferredMicInput() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            prefs.edit().putString(KEY_MIC_INPUT_STATUS, "Pemilihan perangkat mic memerlukan Android 6 atau lebih baru.").apply()
            return
        }
        val selectedId = prefs.getInt(KEY_MIC_INPUT_DEVICE_ID, -1)
        val selectedName = prefs.getString(KEY_MIC_INPUT_DEVICE_NAME, "").orEmpty()
        val selected = resolvePreferredMicInputDevice()
        val source = stream?.audioSource
        val accepted = when (source) {
            is MixAudioSource -> source.setPreferredDevice(selected)
            is MicrophoneSource -> source.setPreferredDevice(selected)
            else -> false
        }
        val message = when {
            source == null -> if (selectedId < 0) "Default mic akan dipakai saat LIVE berikutnya."
                else "Input mic tersimpan; akan dipakai saat LIVE berikutnya."
            selectedId >= 0 && selected == null -> "Perangkat '$selectedName' tidak terhubung; Android memakai rute mic default."
            selectedId < 0 -> if (accepted) "Rute mic default diterapkan." else "Rute mic default akan dipakai."
            accepted -> "Input mic LIVE diarahkan ke $selectedName."
            else -> "Android menolak rute input mic yang dipilih; rute default tetap digunakan."
        }
        prefs.edit().putString(KEY_MIC_INPUT_STATUS, message).apply()
        android.util.Log.i("LiveBroadcastService", message)
    }

    private fun setStatus(status: String, message: String) {
        prefs.edit()
            .putString(KEY_STATUS, status)
            .putString(KEY_MESSAGE, message)
            .apply()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "GEOZEN LIVE Broadcast",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val micLine = when (prefs.getString(KEY_CONCURRENT_MIC_STATUS, "").orEmpty()) {
            "concurrent_ok" -> "Concurrent OK • mic LIVE terdeteksi aktif"
            "muted_by_game" -> "Muted by Game • Android membatasi input mic"
            "fallback_only" -> "Fallback Only • probe mic tidak didukung"
            "auto_probe" -> "Auto-Probe • memeriksa input mic"
            else -> "GEOZEN sedang menyiapkan output siaran."
        }
        return builder
            .setSmallIcon(android.R.drawable.presence_video_online)
            .setContentTitle("GEOZEN • Siaran aktif")
            .setContentText(micLine)
            .setOngoing(true)
            .build()
    }

    override fun onConnectionStarted(url: String) {
        setStatus("connecting", "Menyambungkan output siaran…")
    }

    override fun onConnectionSuccess() {
        prefs.edit().putLong(KEY_STARTED_AT, System.currentTimeMillis()).apply()
        setStatus("live", "Koneksi output siaran berhasil.")
    }

    override fun onNewBitrate(bitrate: Long) {
        prefs.edit().putLong(KEY_BITRATE, bitrate).apply()
    }

    override fun onConnectionFailed(reason: String) {
        stopBroadcast()
        setStatus("error", reason)
        stopSelf()
    }

    override fun onDisconnect() {
        stopBroadcast()
        setStatus("offline", "Koneksi siaran terputus. Sumber dan encoder sudah dilepas; siaran bisa dicoba ulang.")
    }

    override fun onAuthError() {
        stopBroadcast()
        setStatus("error", "Server menolak autentikasi output siaran.")
        stopSelf()
    }

    override fun onAuthSuccess() {
        setStatus("connecting", "Autentikasi output siaran berhasil.")
    }

    override fun onDestroy() {
        stopBroadcast()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.geozen.live.action.START_BROADCAST"
        const val ACTION_STOP = "com.geozen.live.action.STOP_BROADCAST"
        const val EXTRA_RESULT_CODE = "broadcast_result_code"
        const val EXTRA_DATA = "broadcast_result_data"
        const val EXTRA_ENDPOINT = "broadcast_endpoint"
        const val EXTRA_OUTPUT_PRESET_JSON = "broadcast_output_preset_json"
        const val EXTRA_WIDTH = "broadcast_width"
        const val EXTRA_HEIGHT = "broadcast_height"
        const val EXTRA_VIDEO_BITRATE = "broadcast_video_bitrate"
        const val EXTRA_FPS = "broadcast_fps"
        const val EXTRA_VIDEO_CODEC = "broadcast_video_codec"
        const val EXTRA_ENCODER_TYPE = "broadcast_encoder_type"
        const val PREFS = "geozen_broadcast"
        const val KEY_STATUS = "broadcast_status"
        const val KEY_MESSAGE = "broadcast_message"
        const val KEY_BITRATE = "broadcast_bitrate"
        const val KEY_STARTED_AT = "broadcast_started_at"
        const val KEY_MIC_VOLUME = "broadcast_mic_volume"
        const val KEY_GAME_VOLUME = "broadcast_game_volume"
        const val KEY_MUSIC_VOLUME = "broadcast_music_volume"
        const val KEY_MUSIC_LIVE_VOLUME = "broadcast_music_live_volume"
        const val KEY_ECHO_CANCELLATION = "broadcast_echo_cancellation"
        const val KEY_NOISE_SUPPRESSION = "broadcast_noise_suppression"
        const val KEY_GAME_MIC_COMPATIBILITY = "broadcast_game_mic_compatibility"
        const val KEY_MIC_CAPTURE_STATE = "broadcast_mic_capture_state"
        const val KEY_MIC_CAPTURE_MESSAGE = "broadcast_mic_capture_message"
        const val KEY_MIC_INPUT_DEVICE_ID = "broadcast_mic_input_device_id"
        const val KEY_MIC_INPUT_DEVICE_TYPE = "broadcast_mic_input_device_type"
        const val KEY_MIC_INPUT_DEVICE_NAME = "broadcast_mic_input_device_name"
        const val KEY_MIC_INPUT_STATUS = "broadcast_mic_input_status"
        const val KEY_ENABLE_CONCURRENT_MIC_PROBE = "broadcast_enable_concurrent_mic_probe"
        const val KEY_ENABLE_RING_BUFFER_MIXER = "broadcast_enable_ring_buffer_mixer"
        const val KEY_ENABLE_TELEMETRY_LOGGER = "broadcast_enable_audio_telemetry"
        const val KEY_CONCURRENT_MIC_STATUS = "broadcast_concurrent_mic_status"
        const val KEY_CONCURRENT_MIC_MESSAGE = "broadcast_concurrent_mic_message"
        const val ACTION_RETRY_MIC_PROBE = "com.geozen.live.action.RETRY_MIC_PROBE"
        const val ACTION_SET_MIC_DEVICE = "com.geozen.live.action.SET_MIC_DEVICE"
        const val ACTION_SET_AUDIO_LEVEL = "com.geozen.live.action.SET_AUDIO_LEVEL"
        const val ACTION_UPDATE_OUTPUT_PRESET = "com.geozen.live.action.UPDATE_OUTPUT_PRESET"
        const val ACTION_START_RECORD = "com.geozen.live.action.START_RECORD"
        const val ACTION_STOP_RECORD = "com.geozen.live.action.STOP_RECORD"
        const val KEY_RECORDING = "broadcast_recording"
        const val KEY_RECORD_STATUS = "broadcast_record_status"
        const val KEY_RECORD_PATH = "broadcast_record_path"
        const val KEY_RECORD_MESSAGE = "broadcast_record_message"
        const val EXTRA_AUDIO_TARGET = "audio_target"
        const val EXTRA_AUDIO_LEVEL = "audio_level"
        const val NOTIFICATION_ID = 4202
        private const val CHANNEL_ID = "geozen_broadcast"
        private const val DEFAULT_WIDTH = 720
        private const val DEFAULT_HEIGHT = 1280
        private const val DEFAULT_VIDEO_BITRATE = 2_500_000
        private const val VIDEO_ROTATION = 0
        private const val KEYFRAME_INTERVAL_SECONDS = 2
        private const val DEFAULT_FPS = 30
        private const val AUDIO_SAMPLE_RATE = 44_100
        private const val AUDIO_BITRATE = 128_000
    }
}
