package com.geozen.live

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log
import io.github.jwdeveloper.tiktok.api.data.events.common.TikTokEvent
import io.github.jwdeveloper.tiktok.api.live.LiveClient
import io.github.jwdeveloper.tiktok.client.TikTokLive
import java.time.Duration
import java.util.logging.Level

/** Native TikTok LIVE event transport backed by jwdeveloper/TikTokLiveJava. */
class TikTokLiveListenerService : Service() {
    @Volatile private var liveClient: LiveClient? = null
    @Volatile private var stopping = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, notification("Menyiapkan listener TikTok LIVE"))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopping = true
            runCatching { liveClient?.disconnect() }
            liveClient = null
            publishStatus("stopped", "Listener dihentikan")
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val username = (intent?.getStringExtra(EXTRA_USERNAME)
            ?: getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_USERNAME, ""))
            .orEmpty().trim().removePrefix("@")
        if (username.isBlank()) {
            publishStatus("failed", "Username LIVE belum diatur")
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        if (liveClient == null) connect(username)
        return START_NOT_STICKY
    }

    private fun connect(username: String) {
        stopping = false
        publishStatus("connecting", "Menghubungkan ke @$username")
        try {
            val builder = TikTokLive.newClient(username)
                .configure { settings ->
                    settings.setRetryOnConnectionFailure(true)
                    settings.setRetryConnectionTimeout(Duration.ofSeconds(5))
                    settings.setPrintToConsole(false)
                    settings.setLogLevel(Level.WARNING)
                }
                .onEvent(TikTokEvent::class.java) { _, event ->
                    if (!stopping) handleEvent(event)
                }
            builder.buildAndConnectAsync().whenComplete { client, error ->
                if (error != null) {
                    publishStatus("failed", error.cause?.message ?: error.message ?: "Koneksi gagal")
                } else if (!stopping) {
                    liveClient = client
                } else {
                    runCatching { client?.disconnect() }
                }
            }
        } catch (error: Throwable) {
            publishStatus("failed", error.message ?: "Gagal memulai listener")
            Log.w(TAG, "TikTokLiveJava connection could not start", error)
        }
    }

    private fun handleEvent(event: TikTokEvent) {
        val eventName = event.javaClass.simpleName
        val user = read(event, "getUser")
        val username = read(user, "getName", "getUniqueId", "getDisplayId", "getUserName")
        val nickname = read(user, "getProfileName", "getNickname", "getDisplayName").ifBlank { username }
        val type = when (eventName) {
            "TikTokCommentEvent" -> "comment"
            "TikTokGiftEvent" -> "gift"
            "TikTokGiftComboEvent" -> "gift_combo"
            "TikTokFollowEvent" -> "follow"
            "TikTokShareEvent" -> "share"
            "TikTokJoinEvent" -> "join"
            "TikTokLikeEvent" -> "like"
            "TikTokQuestionEvent" -> "question"
            "TikTokSubscribeEvent" -> "subscribe"
            "TikTokRoomInfoEvent" -> "viewer"
            "TikTokConnectedEvent" -> "connected"
            "TikTokConnectingEvent" -> "connecting"
            "TikTokReconnectingEvent" -> "reconnecting"
            "TikTokDisconnectedEvent" -> "disconnected"
            "TikTokLiveEndedEvent" -> "live_ended"
            "TikTokErrorEvent" -> "error"
            else -> return
        }
        val gift = readObject(event, "getGift")
        val room = readObject(event, "getRoomInfo")
        if (eventName == "TikTokGiftComboEvent" && read(event, "getComboState") != "Finished") return
        val data = android.os.Bundle().apply {
            putString("type", type)
            putString("username", username.ifBlank { "unknown" })
            putString("nickname", nickname.ifBlank { username.ifBlank { "Penonton" } })
            putString("text", read(event, "getText", "getComment"))
            putString("giftName", read(gift, "getName").ifBlank { read(event, "getGiftName") })
            putInt("giftCount", readNumber(event, "getCombo", "getRepeatCount", "getCount").coerceAtLeast(1))
            putLong("diamondCount", readNumber(gift, "getDiamondCost").toLong())
            putLong("likeCount", readNumber(event, "getLikes", "getLikeCount", "getCount").toLong())
            putLong("viewerCount", readNumber(room, "getViewersCount").toLong())
            putLong("likeTotal", readNumber(room, "getLikesCount").takeIf { it > 0 }?.toLong()
                ?: readNumber(event, "getTotalLikes").toLong())
            putBoolean("isFollower", readBoolean(user, "isFollower"))
            putBoolean("isModerator", readBoolean(user, "isModerator"))
            putBoolean("isLiveHost", readBoolean(user, "isLiveHost"))
            putBoolean("isAdmin", readBoolean(user, "isAdmin"))
            putString("message", if (type == "error") read(event, "getException") else "")
        }
        sendBroadcast(Intent(ACTION_EVENT).setPackage(packageName).putExtras(data))
        if (type == "connected") publishStatus("connected", "Listener terhubung ke @$username")
        if (type == "reconnecting") publishStatus("reconnecting", "Mencoba menyambungkan ulang")
        if (type == "disconnected") publishStatus("disconnected", "Koneksi listener terputus")
        if (type == "error") publishStatus("failed", data.getString("message").orEmpty())
        if (type == "live_ended") publishStatus("stopped", "LIVE TikTok telah berakhir")
    }

    private fun readObject(target: Any?, vararg methods: String): Any? {
        if (target == null) return null
        for (method in methods) {
            val value = runCatching { target.javaClass.methods.firstOrNull { it.name == method && it.parameterCount == 0 }?.invoke(target) }.getOrNull()
            if (value != null) return value
        }
        return null
    }

    private fun read(target: Any?, vararg methods: String): String {
        if (target == null) return ""
        for (method in methods) {
            val value = runCatching { target.javaClass.methods.firstOrNull { it.name == method && it.parameterCount == 0 }?.invoke(target) }.getOrNull()
            if (value != null) return value.toString()
        }
        return ""
    }

    private fun readNumber(target: Any?, vararg methods: String): Int =
        read(target, *methods).toIntOrNull() ?: 0

    private fun readBoolean(target: Any?, method: String): Boolean {
        if (target == null) return false
        return runCatching {
            target.javaClass.methods.firstOrNull { it.name == method && it.parameterCount == 0 }?.invoke(target) as? Boolean
        }.getOrNull() ?: false
    }

    private fun publishStatus(state: String, message: String) {
        sendBroadcast(Intent(ACTION_STATUS).setPackage(packageName)
            .putExtra("state", state).putExtra("message", message))
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(message))
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "GEOZEN TikTok LIVE listener", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun notification(message: String): Notification {
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL_ID) else Notification.Builder(this)
        return builder.setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("GEOZEN • TikTok LIVE").setContentText(message).setOngoing(true).build()
    }

    override fun onDestroy() {
        stopping = true
        runCatching { liveClient?.disconnect() }
        liveClient = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.geozen.live.TIKTOK_LISTENER_START"
        const val ACTION_STOP = "com.geozen.live.TIKTOK_LISTENER_STOP"
        const val ACTION_EVENT = "com.geozen.live.TIKTOK_LISTENER_EVENT"
        const val ACTION_STATUS = "com.geozen.live.TIKTOK_LISTENER_STATUS"
        const val EXTRA_USERNAME = "username"
        const val PREFS = "geozen_tiktok_auth"
        const val KEY_USERNAME = "live_username"
        private const val CHANNEL_ID = "geozen_tiktok_listener"
        private const val NOTIFICATION_ID = 4102
        private const val TAG = "GeozenTikTokListener"
    }
}
