package com.geozen.live

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Android-side status bridge only.
 *
 * TikTokLiveJava is a JVM/server library and must not be loaded in Android's ART runtime.
 * The actual listener now runs beside the GEOZEN relay on the backend. This service polls
 * the relay health endpoint and exposes its real connection state to the existing UI.
 */
class TikTokLiveListenerService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val client by lazy { OkHttpClient.Builder().callTimeout(6, TimeUnit.SECONDS).build() }
    private var polling = false

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (!polling) return
            pollBackend()
            handler.postDelayed(this, POLL_INTERVAL_MS)
        }
    }

    override fun onBind(intent: android.content.Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            polling = false
            handler.removeCallbacks(pollRunnable)
            publishStatus("monitor_stopped", "Pemantauan status backend dihentikan di perangkat ini.")
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        startForeground(NOTIFICATION_ID, notification("Memeriksa listener TikTok LIVE di server…"))
        if (!polling) {
            polling = true
            handler.post(pollRunnable)
        }
        return START_STICKY
    }

    private fun pollBackend() {
        val base = BuildConfig.GEOZEN_LIVE_RELAY_URL.trim().trimEnd('/')
        if (base.isBlank()) {
            publishStatus("failed", "URL relay GEOZEN belum dikonfigurasi.")
            return
        }
        val request = Request.Builder().url("$base/health").get().build()
        client.newCall(request).enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, error: java.io.IOException) {
                publishStatus("offline", "Server listener tidak dapat dijangkau: ${error.message ?: "network error"}")
            }

            override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                response.use {
                    if (!it.isSuccessful) {
                        publishStatus("offline", "Relay GEOZEN merespons HTTP ${it.code}.")
                        return
                    }
                    val body = it.body?.string().orEmpty()
                    val json = runCatching { JSONObject(body) }.getOrNull()
                    if (json == null) {
                        publishStatus("error", "Respons status listener tidak valid.")
                        return
                    }
                    val listenerState = json.optString("listener", "unknown")
                    val state = if (!json.optBoolean("relayLinked", false)) {
                        "account_unlinked"
                    } else {
                        listenerState
                    }
                    val error = json.optString("lastError", "")
                    val message = when (state) {
                        "account_unlinked" -> "Listener aktif, tapi akun TikTok aplikasi belum ditautkan ke relay."
                        "connected" -> "Euler Stream terhubung ke LIVE di server."
                        "connecting" -> "Server sedang menghubungkan TikTok LIVE."
                        "reconnecting" -> "Koneksi TikTok LIVE terputus; server mencoba menyambungkan ulang."
                        "error" -> error.ifBlank { "Listener TikTok LIVE mengalami kesalahan." }
                        "stopped" -> "Listener TikTok LIVE dihentikan."
                        "waiting_for_native" -> "Menunggu listener TikTok LIVE di server."
                        else -> "Status listener: $state"
                    }
                    publishStatus(state, message)
                }
            }
        })
    }

    private fun publishStatus(state: String, message: String) {
        sendBroadcast(Intent(ACTION_STATUS).setPackage(packageName)
            .putExtra("state", state).putExtra("message", message))
        if (polling) getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, notification(message))
        Log.d(TAG, "$state: $message")
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "GEOZEN TikTok LIVE listener", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun notification(message: String): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder.setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("GEOZEN • TikTok LIVE")
            .setContentText(message)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        polling = false
        handler.removeCallbacks(pollRunnable)
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.geozen.live.TIKTOK_LISTENER_START"
        const val ACTION_STOP = "com.geozen.live.TIKTOK_LISTENER_STOP"
        const val ACTION_STATUS = "com.geozen.live.TIKTOK_LISTENER_STATUS"
        private const val CHANNEL_ID = "geozen_tiktok_listener"
        private const val NOTIFICATION_ID = 4102
        private const val POLL_INTERVAL_MS = 5_000L
        private const val TAG = "GeozenTikTokListener"
    }
}
