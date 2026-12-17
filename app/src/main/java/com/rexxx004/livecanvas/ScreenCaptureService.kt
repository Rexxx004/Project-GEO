package com.rexxx004.livecanvas

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Bitmap
import android.os.SystemClock
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager

class ScreenCaptureService : Service() {
    private var projection: MediaProjection? = null
    private var projectionCallback: MediaProjection.Callback? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var workerThread: HandlerThread? = null
    private var frameCount = 0
    private var lastPreviewAt = 0L
    private val prefs by lazy { getSharedPreferences("geozen_capture", Context.MODE_PRIVATE) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (projection != null) return START_STICKY

        createNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        val data = if (Build.VERSION.SDK_INT >= 33) {
            intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_DATA)
        }
        if (resultCode != android.app.Activity.RESULT_OK || data == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = manager.getMediaProjection(resultCode, data)
            workerThread = HandlerThread("GeozenScreenCapture").also { it.start() }
            val handler = Handler(workerThread!!.looper)
            projectionCallback = object : MediaProjection.Callback() {
                override fun onStop() {
                    stopSelf()
                }
            }
            projection?.registerCallback(projectionCallback!!, handler)

            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            (getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
            val width = metrics.widthPixels.coerceAtLeast(1)
            val height = metrics.heightPixels.coerceAtLeast(1)
            val density = metrics.densityDpi

            frameCount = 0
            lastPreviewAt = 0L
            ScreenCaptureFrameStore.clear()
            prefs.edit().putBoolean(KEY_ACTIVE, true).putInt(KEY_FRAMES, 0).apply()
            imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            imageReader?.setOnImageAvailableListener({ reader ->
                val image = reader.acquireLatestImage()
                if (image != null) {
                    try {
                        frameCount += 1
                        if (frameCount % 15 == 0) prefs.edit().putInt(KEY_FRAMES, frameCount).apply()
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastPreviewAt >= 100) {
                            val plane = image.planes.firstOrNull()
                            if (plane != null) {
                                val pixelStride = plane.pixelStride
                                val rowStride = plane.rowStride
                                val paddedWidth = (rowStride / pixelStride).coerceAtLeast(width)
                                val padded = Bitmap.createBitmap(paddedWidth, height, Bitmap.Config.ARGB_8888)
                                val buffer = plane.buffer.duplicate()
                                buffer.rewind()
                                padded.copyPixelsFromBuffer(buffer)
                                val cropped = if (paddedWidth == width) padded else Bitmap.createBitmap(padded, 0, 0, width, height)
                                val previewWidth = width.coerceAtMost(720)
                                val previewHeight = (height * (previewWidth.toFloat() / width)).toInt().coerceAtLeast(1)
                                val preview = if (cropped.width != previewWidth) Bitmap.createScaledBitmap(cropped, previewWidth, previewHeight, true) else cropped
                                if (cropped !== padded && cropped !== preview) cropped.recycle()
                                if (padded !== preview) padded.recycle()
                                ScreenCaptureFrameStore.publish(preview, width, height)
                                lastPreviewAt = now
                            }
                        }
                    } catch (_: Exception) {
                        // Keep capture alive even if a preview frame cannot be copied.
                    } finally {
                        image.close()
                    }
                }
            }, handler)

            virtualDisplay = projection?.createVirtualDisplay(
                "GEOZEN Screen Capture",
                width,
                height,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader?.surface,
                null,
                handler
            )
            if (virtualDisplay == null) {
                stopSelf()
                return START_NOT_STICKY
            }
            return START_STICKY
        } catch (_: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "GEOZEN screen capture", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val stopIntent = Intent(this, ScreenCaptureService::class.java).setAction(ACTION_STOP)
        val stopPendingIntent = PendingIntent.getService(
            this, 1, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(android.R.drawable.presence_video_online)
            .setContentTitle("GEOZEN • Screen Capture aktif")
            .setContentText("Layar sedang ditangkap untuk pengujian. Tekan Stop untuk mengakhiri.")
            .setOngoing(true)
            .addAction(Notification.Action.Builder(android.R.drawable.ic_media_pause, "Stop", stopPendingIntent).build())
            .build()
    }

    override fun onDestroy() {
        projectionCallback?.let { callback -> runCatching { projection?.unregisterCallback(callback) } }
        projectionCallback = null
        virtualDisplay?.release()
        imageReader?.setOnImageAvailableListener(null, null)
        imageReader?.close()
        projection?.stop()
        projection = null
        ScreenCaptureFrameStore.clear()
        prefs.edit().putBoolean(KEY_ACTIVE, false).putInt(KEY_FRAMES, frameCount).apply()
        workerThread?.quitSafely()
        workerThread = null
        super.onDestroy()
    }


    companion object {
        const val ACTION_STOP = "com.rexxx004.livecanvas.action.STOP_CAPTURE"
        const val EXTRA_RESULT_CODE = "capture_result_code"
        const val EXTRA_DATA = "capture_result_data"
        const val KEY_ACTIVE = "capture_active"
        const val KEY_FRAMES = "capture_frames"
        const val NOTIFICATION_ID = 4201
        private const val CHANNEL_ID = "geozen_capture"
    }
}
