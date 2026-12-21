package com.geozen.live

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Environment
import android.provider.MediaStore
import android.os.IBinder
import com.pedro.common.ConnectChecker
import com.pedro.encoder.input.sources.audio.MicrophoneSource
import com.pedro.encoder.input.sources.audio.MixAudioSource
import com.pedro.encoder.input.sources.video.NoVideoSource
import com.pedro.encoder.input.gl.render.filters.`object`.ViewSurfaceFilterRender
import com.pedro.library.generic.GenericStream
import com.pedro.common.VideoCodec
import com.pedro.encoder.utils.CodecUtil
import com.geozen.live.audio.GeozenMusicPcmBus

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
 *
 * This service is transport-ready for an authorized RTMP/RTMPS endpoint.
 * It is intentionally separate from the existing preview capture service
 * until the app's LIVE flow is migrated and device-tested.
 */
class LiveBroadcastService : Service(), ConnectChecker {

    private var stream: GenericStream? = null
    private var projection: MediaProjection? = null
    private var overlayCanvas: OverlayCanvasRenderer? = null
    private var overlayFilter: ViewSurfaceFilterRender? = null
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
            val activeStream = stream
            val activeFilter = overlayFilter
            if (activeStream != null && activeFilter != null) {
                val previousCanvas = overlayCanvas
                val sharedCaptureView = previousCanvas?.detachCaptureViewForTransfer()
                val replacementCanvas = try {
                    OverlayCanvasRenderer(
                        applicationContext,
                        outputVideoWidth,
                        outputVideoHeight,
                        outputPresetJson,
                        projection,
                        sharedCaptureView
                    )
                } catch (error: Throwable) {
                    if (sharedCaptureView != null) previousCanvas?.restoreCaptureViewAfterFailedTransfer(sharedCaptureView)
                    setStatus("error", "Gagal menyiapkan overlay LIVE: ${error.message ?: "error"}")
                    return START_STICKY
                }
                overlayCanvas = replacementCanvas
                if (overlayAttached && activeFilter.getSurfaceTexture() != null) {
                    runCatching { activeFilter.setView(replacementCanvas) }
                        .onSuccess {
                            previousCanvas?.release()
                            android.util.Log.i("LiveBroadcastService", "Live overlay preset updated: ${replacementCanvas.childCount} layer(s).")
                        }
                        .onFailure { error ->
                            val returnedCaptureView = replacementCanvas.detachCaptureViewForTransfer()
                            if (returnedCaptureView != null) previousCanvas?.restoreCaptureViewAfterFailedTransfer(returnedCaptureView)
                            overlayCanvas = previousCanvas
                            replacementCanvas.release()
                            setStatus("error", "Gagal memperbarui overlay LIVE: ${error.message ?: "error"}")
                        }
                } else {
                    previousCanvas?.release()
                }
            }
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
                when (target) {
                    "microphone" -> (stream?.audioSource as? MixAudioSource)?.microphoneVolume = level
                    "game" -> (stream?.audioSource as? MixAudioSource)?.internalVolume = level
                    "music" -> {
                        GeozenMusicPcmBus.setLiveGain(level)
                        GeozenMusicPcmBus.setLiveMuted(level <= 0f)
                    }
                }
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
        // Preserve the selected canvas aspect ratio while fitting supported encoder bounds.
        val dimensionScale = minOf(
            1f,
            1920f / maxOf(requestedWidth, requestedHeight, 1).toFloat()
        )
        val scaledWidth = (requestedWidth * dimensionScale).toInt().coerceAtLeast(240)
        val scaledHeight = (requestedHeight * dimensionScale).toInt().coerceAtLeast(240)
        val videoWidth = if (scaledWidth % 2 == 0) scaledWidth else scaledWidth - 1
        val videoHeight = if (scaledHeight % 2 == 0) scaledHeight else scaledHeight - 1
        outputVideoWidth = videoWidth
        outputVideoHeight = videoHeight
        val videoBitrate = intent?.getIntExtra(EXTRA_VIDEO_BITRATE, DEFAULT_VIDEO_BITRATE) ?: DEFAULT_VIDEO_BITRATE
        val targetFps = intent?.getIntExtra(EXTRA_FPS, DEFAULT_FPS) ?: DEFAULT_FPS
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

            val candidate = GenericStream(
                applicationContext,
                this,
                NoVideoSource(),
                MicrophoneSource()
            )
            candidate.getGlInterface().setForceRender(true, targetFps)
            candidate.setVideoCodec(if (requestedCodec.equals("H.265", true)) VideoCodec.H265 else VideoCodec.H264)
            val codecType = when (requestedEncoder) {
                "Hardware" -> CodecUtil.CodecType.HARDWARE
                "Software" -> CodecUtil.CodecType.SOFTWARE
                else -> CodecUtil.CodecType.FIRST_COMPATIBLE_FOUND
            }
            candidate.forceCodecType(codecType, CodecUtil.CodecType.FIRST_COMPATIBLE_FOUND)

            val prepared = candidate.prepareVideo(
                videoWidth,
                videoHeight,
                videoBitrate,
                rotation = VIDEO_ROTATION
            ) && candidate.prepareAudio(
                AUDIO_SAMPLE_RATE,
                true,
                AUDIO_BITRATE,
                echoCanceler = prefs.getBoolean(KEY_ECHO_CANCELLATION, true),
                noiseSuppressor = prefs.getBoolean(KEY_NOISE_SUPPRESSION, true)
            )

            if (!prepared) {
                candidate.release()
                throw IllegalStateException("Encoder audio/video gagal disiapkan")
            }

            // Keep the candidate reachable by stopBroadcast before configuring optional sources.
            stream = candidate
            // MediaProjection is rendered only inside the Screen Capture element.
            // A raw ScreenSource here would mirror the full phone display into the
            // output frame and ignore the capture element's configured bounds.
            val outputCanvas = OverlayCanvasRenderer(
                applicationContext, videoWidth, videoHeight, outputPresetJson, activeProjection
            )
            val canvasFilter = ViewSurfaceFilterRender().apply {
                setScale(100f, 100f)
                setPosition(0f, 0f)
            }
            overlayCanvas = outputCanvas
            overlayFilter = canvasFilter
            candidate.getGlInterface().addFilter(canvasFilter)

            // RootEncoder 2.7.0 creates the VirtualDisplay/Presentation inside
            // ViewSurfaceFilterRender.initGlFilter(). Calling setView() before that
            // point is a no-op because its internal Context and VirtualDisplay are null.
            // Wait until GL initialization exposes the SurfaceTexture, then attach the
            // already-built overlay view on the main thread.
            overlayAttachTask?.let(overlayMainHandler::removeCallbacks)
            var attachAttempts = 0
            var canvasViewAttached = false
            val attachTask = object : Runnable {
                override fun run() {
                    if (stream !== candidate) return
                    val activeCanvas = overlayCanvas ?: return
                    if (canvasFilter.getSurfaceTexture() != null) {
                        // setView() posts Presentation setup to the main thread.
                        // Attach once, then wait for the nested capture TextureView
                        // to receive a real frame before unmuting encoder video.
                        if (!canvasViewAttached) {
                            canvasFilter.setView(activeCanvas)
                            canvasViewAttached = true
                        }

                        if (activeCanvas.hasScreenCaptureSource) {
                            val captureFailure = activeCanvas.screenCaptureFailureReason
                            if (captureFailure != null) {
                                val message = "Capture layar gagal: $captureFailure"
                                android.util.Log.e("LiveBroadcastService", message)
                                setStatus("error", message)
                                stopBroadcast()
                                stopSelf()
                                overlayAttachTask = null
                                return
                            }
                            if (!activeCanvas.hasActiveScreenCaptureSource) {
                                val message = "Preset LIVE memiliki sumber Screen Capture yang tidak aktif. Aktifkan layer capture lalu coba lagi."
                                android.util.Log.e("LiveBroadcastService", message)
                                setStatus("error", message)
                                stopBroadcast()
                                stopSelf()
                                overlayAttachTask = null
                                return
                            }
                            if (!activeCanvas.isScreenCaptureFrameReady) {
                                attachAttempts++
                                if (attachAttempts < 240) {
                                    overlayMainHandler.postDelayed(this, 50L)
                                    return
                                }
                                val message = "Capture layar belum menghasilkan frame. Pastikan izin capture seluruh layar aktif, lalu coba lagi."
                                android.util.Log.e("LiveBroadcastService", message)
                                setStatus("error", message)
                                stopBroadcast()
                                stopSelf()
                                overlayAttachTask = null
                                return
                            }
                        }

                        overlayAttached = true
                        candidate.getGlInterface().unMuteVideo()
                        android.util.Log.i("LiveBroadcastService", "Output overlay and capture ready: ${activeCanvas.childCount} rendered layer(s), ${videoWidth}x${videoHeight}.")
                        if (recordOnlySession) {
                            setStatus("recording", "Compositor dan capture siap. Rekaman output sedang berjalan.")
                        } else {
                            setStatus("connecting", "Compositor dan capture siap. Menghubungkan ke server siaran…")
                        }
                        if (pendingRecordStart) {
                            pendingRecordStart = false
                            startRecording()
                        }
                        overlayAttachTask = null
                        return
                    }
                    attachAttempts++
                    if (attachAttempts < 240) {
                        overlayMainHandler.postDelayed(this, 50L)
                    } else {
                        android.util.Log.e("LiveBroadcastService", "Overlay filter did not initialize its VirtualDisplay; overlay was not attached.")
                        setStatus("error", "Compositor overlay gagal terpasang ke encoder. Siaran dihentikan agar tidak mengirim layar mentah.")
                        stopBroadcast()
                        stopSelf()
                        overlayAttachTask = null
                    }
                }
            }
            overlayAttachTask = attachTask
            overlayMainHandler.post(attachTask)

            val musicLiveLevel = prefs.getFloat(KEY_MUSIC_LIVE_VOLUME, .75f).coerceIn(0f, 1f)
            GeozenMusicPcmBus.setLiveGain(musicLiveLevel)
            GeozenMusicPcmBus.setLiveMuted(musicLiveLevel <= 0f)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val mixSource = MixAudioSource(activeProjection)
                mixSource.microphoneVolume = prefs.getFloat(KEY_MIC_VOLUME, 0.8f).coerceIn(0f, 1f)
                mixSource.internalVolume = prefs.getFloat(KEY_GAME_VOLUME, 0.8f).coerceIn(0f, 1f)
                mixSource.setAudioEffect(GeozenMusicPcmBus.rootEncoderEffect())
                candidate.changeAudioSource(mixSource)
            } else {
                (candidate.audioSource as? MicrophoneSource)?.setAudioEffect(GeozenMusicPcmBus.rootEncoderEffect())
            }
            // RootEncoder starts its GL thread from startStream(). Mute video first,
            // then attach the ViewSurfaceFilterRender on that GL thread's initialization.
            // Unmute only after the compositor is live so no raw-screen frame can escape.
            candidate.getGlInterface().muteVideo()
            if (recordOnlySession) {
                setStatus("recording", "Menyiapkan rekaman compositor layar dan overlay…")
                startRecording()
            } else {
                setStatus("connecting", "Menyiapkan compositor overlay sebelum membuka video ke RTMP…")
                candidate.startStream(endpoint)
            }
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
        overlayCanvas = null
        overlayFilter = null
        outputPresetJson = ""
        outputVideoWidth = DEFAULT_WIDTH
        outputVideoHeight = DEFAULT_HEIGHT
        projection = null

        runCatching { activeStream?.stopStream() }
        runCatching { activeStream?.release() }
        runCatching { activeCanvas?.release() }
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
        return builder
            .setSmallIcon(android.R.drawable.presence_video_online)
            .setContentTitle("GEOZEN • Siaran aktif")
            .setContentText("GEOZEN sedang menyiapkan output siaran.")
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
        private const val DEFAULT_FPS = 30
        private const val AUDIO_SAMPLE_RATE = 44_100
        private const val AUDIO_BITRATE = 128_000
    }
}
