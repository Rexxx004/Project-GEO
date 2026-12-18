package com.geozen.live

import android.app.Service
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.os.Handler
import android.os.Looper
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import io.socket.client.IO
import io.socket.client.Socket
import org.json.JSONObject
import org.json.JSONArray
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.IBinder
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ImageView
import android.graphics.BitmapFactory
import android.widget.SeekBar
import android.widget.ScrollView
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import kotlin.math.abs

/**
 * Lightweight floating monitor shell. It is deliberately independent from the
 * broadcast service: closing the bubble never stops the stream.
 */
class FloatingMonitorService : Service() {
    private lateinit var windowManager: WindowManager
    private var bubble: View? = null
    private var panel: ScrollView? = null
    private var panelContent: LinearLayout? = null
    private var eventPopup: TextView? = null
    private var popupDismissTask: Runnable? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var expanded = false
    private var socket: Socket? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var latestEvent = "Belum ada event LIVE."
    private var viewerCount = 0
    private var likeTotal = 0L
    private var statusLabel: TextView? = null
    private var messageLabel: TextView? = null
    private var statsLabel: TextView? = null
    private var durationLabel: TextView? = null
    private var bitrateLabel: TextView? = null
    private var relayLabel: TextView? = null
    private var listenerLabel: TextView? = null
    private var backendListenerState = "unknown"
    private val eventHistory = ArrayDeque<String>()
    private val refreshTask = object : Runnable {
        override fun run() {
            if (expanded) updatePanelMetrics()
            mainHandler.postDelayed(this, 1200)
        }
    }
    private val prefs by lazy { getSharedPreferences(LiveBroadcastService.PREFS, Context.MODE_PRIVATE) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        removeViews()
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_HIDE) {
            removeViews()
            stopForeground(true)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!android.provider.Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        startMonitorForeground()
        if (bubble == null) showBubble()
        connectEventRelay()
        mainHandler.removeCallbacks(refreshTask)
        mainHandler.post(refreshTask)
        refreshPanel()
        return START_STICKY
    }

    private fun params(width: Int, height: Int): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            width, height,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = dp(18); y = dp(260) }

    private fun showBubble() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val b = ImageView(this).apply {
            contentDescription = "GEOZEN LIVE monitor"
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.rgb(190, 150, 65))
                setStroke(dp(2), Color.WHITE)
            }
            clipToOutline = true
            setImageResource(com.geozen.live.R.mipmap.ic_launcher)
            elevation = dp(8).toFloat()
        }
        val avatarUrl = getSharedPreferences("geozen_tiktok_auth", Context.MODE_PRIVATE)
            .getString("profile_avatar_url", "").orEmpty()
        loadAvatarIntoBubble(b, avatarUrl)
        val bp = params(dp(54), dp(54))
        bubble = b
        bubbleParams = bp
        b.setOnTouchListener(object : View.OnTouchListener {
            var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var dragged = false
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = e.rawX; downY = e.rawY; startX = bp.x; startY = bp.y; dragged = false
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (e.rawX - downX).toInt(); val dy = (e.rawY - downY).toInt()
                        if (abs(dx) + abs(dy) > dp(5)) dragged = true
                        bp.x = (startX + dx).coerceAtLeast(0); bp.y = (startY + dy).coerceAtLeast(0)
                        runCatching { windowManager.updateViewLayout(b, bp) }
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!dragged) {
                            togglePanel()
                        } else {
                            val screenWidth = resources.displayMetrics.widthPixels
                            val screenHeight = resources.displayMetrics.heightPixels
                            bp.x = if (bp.x + dp(27) < screenWidth / 2) dp(8) else (screenWidth - dp(62)).coerceAtLeast(0)
                            bp.y = bp.y.coerceIn(dp(8), (screenHeight - dp(62)).coerceAtLeast(dp(8)))
                            runCatching { windowManager.updateViewLayout(b, bp) }
                        }
                        return true
                    }
                }
                return true
            }
        })
        windowManager.addView(b, bp)
    }

    private fun formatLiveEvent(eventData: JSONObject): String {
        val type = eventData.optString("type", "event")
        val name = eventData.optString("nickname", eventData.optString("username", "Penonton"))
        val detail = when (type) {
            "comment" -> eventData.optString("text", "")
            "gift" -> "mengirim " + eventData.optString("giftName", "gift") + " x" + eventData.optInt("giftCount", 1) +
                if (eventData.optInt("diamondCount", 0) > 0) " • " + eventData.optInt("diamondCount") + " diamond" else ""
            "gift_combo" -> "combo " + eventData.optString("giftName", "gift") + " x" + eventData.optInt("giftCount", 1)
            "follow" -> "mulai mengikuti"
            "share" -> "membagikan LIVE"
            "join" -> "bergabung"
            "like" -> "memberi like"
            "question" -> "bertanya: " + eventData.optString("text", "")
            "subscribe" -> "berlangganan"
            "emote" -> "mengirim emote"
            "social" -> eventData.optString("text", "aktivitas sosial")
            else -> eventData.optString("text", type)
        }
        return "$name: $detail"
    }

    private fun loadAvatarIntoBubble(target: ImageView, url: String) {
        if (!url.startsWith("https://")) return
        Thread {
            val bitmap = runCatching {
                val connection = java.net.URL(url).openConnection().apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                    setRequestProperty("User-Agent", "GEOZEN-Android")
                }
                connection.getInputStream().use { BitmapFactory.decodeStream(it) }
            }.getOrNull()
            if (bitmap != null) mainHandler.post {
                if (bubble === target) target.setImageBitmap(bitmap)
                else bitmap.recycle()
            }
        }.apply { name = "GEOZEN-Avatar"; isDaemon = true }.start()
    }

    private fun togglePanel() {
        if (expanded) {
            panel?.let { runCatching { windowManager.removeView(it) } }
            panel = null; panelContent = null; expanded = false
        } else {
            val content = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
            }
            val scroll = ScrollView(this).apply {
                isFillViewport = true
                clipToPadding = false
                background = GradientDrawable().apply {
                    setColor(Color.rgb(24, 29, 39))
                    cornerRadius = dp(16).toFloat()
                    setStroke(dp(1), Color.rgb(190, 150, 65))
                }
                elevation = dp(12).toFloat()
                addView(content, ScrollView.LayoutParams(
                    ScrollView.LayoutParams.MATCH_PARENT,
                    ScrollView.LayoutParams.WRAP_CONTENT
                ))
            }
            panel = scroll
            panelContent = content
            val maxPanelHeight = (resources.displayMetrics.heightPixels - dp(140)).coerceAtLeast(dp(300))
            panelParams = params(dp(250), maxPanelHeight).apply {
                x = ((bubbleParams?.x ?: dp(18)) + dp(58)).coerceAtMost(
                    (resources.displayMetrics.widthPixels - dp(260)).coerceAtLeast(0)
                )
                y = (bubbleParams?.y ?: dp(260)).coerceIn(dp(8), (resources.displayMetrics.heightPixels - maxPanelHeight - dp(8)).coerceAtLeast(dp(8)))
                flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            }
            refreshPanel()
            windowManager.addView(scroll, panelParams)
            expanded = true
        }
    }

    private fun refreshPanel() {
        val p = panelContent ?: return
        p.removeAllViews()
        fun label(value: String, size: Float = 12f, color: Int = Color.WHITE, bold: Boolean = false): TextView {
            val view = TextView(this).apply {
                text = value; textSize = size; setTextColor(color)
                if (bold) typeface = Typeface.DEFAULT_BOLD
                setPadding(0, dp(3), 0, dp(3))
            }
            p.addView(view)
            return view
        }
        val status = prefs.getString(LiveBroadcastService.KEY_STATUS, "offline") ?: "offline"
        val message = prefs.getString(LiveBroadcastService.KEY_MESSAGE, "Menunggu sesi LIVE") ?: ""
        label("GEOZEN  •  LIVE MONITOR", 13f, Color.rgb(226, 190, 111), true)
        relayLabel = label(
            if (socket?.connected() == true) "Relay: terhubung" else "Relay: menghubungkan…",
            10f,
            if (socket?.connected() == true) Color.rgb(100, 220, 150) else Color.LTGRAY
        )
        listenerLabel = label("TikTok listener: $backendListenerState", 10f, Color.LTGRAY)
        statusLabel = label("Status: $status", 12f, if (status == "live") Color.rgb(100, 220, 150) else Color.LTGRAY, true)
        messageLabel = label(message, 10f, Color.LTGRAY)
        statsLabel = label("Penonton (snapshot): $viewerCount  •  Likes: $likeTotal", 11f, Color.WHITE, true)
        durationLabel = label("Durasi LIVE: 00:00:00", 10f, Color.LTGRAY)
        bitrateLabel = label("Bitrate: Belum tersedia", 10f, Color.LTGRAY)
        updatePanelMetrics()
        label("AUDIO MIXER", 10f, Color.rgb(226, 190, 111), true)
        addAudioControl(p, "Mic", "microphone", LiveBroadcastService.KEY_MIC_VOLUME)
        addAudioControl(p, "Game / Audio internal", "game", LiveBroadcastService.KEY_GAME_VOLUME)
        label("EVENT TERBARU", 10f, Color.rgb(226, 190, 111), true)
        if (eventHistory.isEmpty()) label("Belum ada event masuk.", 9f, Color.LTGRAY)
        eventHistory.toList().asReversed().take(20).forEach { label("• $it", 9f, Color.LTGRAY) }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END }
        row.addView(TextView(this).apply {
            text = "TUTUP PANEL"; textSize = 10f; setTextColor(Color.rgb(226, 190, 111))
            setPadding(dp(8), dp(8), dp(8), dp(4))
            setOnClickListener { togglePanel() }
        })
        row.addView(TextView(this).apply {
            text = "SEMBUNYIKAN"; textSize = 10f; setTextColor(Color.LTGRAY)
            setPadding(dp(8), dp(8), dp(2), dp(4))
            setOnClickListener { removeViews(); stopSelf() }
        })
        p.addView(row)
    }


    private fun addAudioControl(parent: LinearLayout, title: String, target: String, preferenceKey: String) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(2), 0, dp(2))
        }
        val valueLabel = TextView(this).apply {
            textSize = 9f
            setTextColor(Color.LTGRAY)
            text = "$title: ${(prefs.getFloat(preferenceKey, 1f) * 100).toInt()}%"
        }
        var muteButton: TextView? = null
        val slider = SeekBar(this).apply {
            max = 200
            progress = (prefs.getFloat(preferenceKey, 1f) * 100).toInt().coerceIn(0, 200)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) valueLabel.text = "$title: $progress%"
                    muteButton?.text = if (progress == 0) "NYALAKAN" else "MUTE"
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    val level = ((seekBar?.progress ?: 100).coerceIn(0, 200)) / 100f
                    applyAudioLevel(target, preferenceKey, level)
                }
            })
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(valueLabel, LinearLayout.LayoutParams(0, WindowManager.LayoutParams.WRAP_CONTENT, 1f))
        val mute = TextView(this).apply {
            text = if (slider.progress == 0) "NYALAKAN" else "MUTE"
            textSize = 9f
            setTextColor(Color.rgb(226, 190, 111))
            setPadding(dp(6), dp(3), dp(2), dp(3))
            setOnClickListener {
                val next = if (slider.progress == 0) 100 else 0
                slider.progress = next
                valueLabel.text = "$title: $next%"
                text = if (next == 0) "NYALAKAN" else "MUTE"
                applyAudioLevel(target, preferenceKey, next / 100f)
            }
        }
        muteButton = mute
        header.addView(mute)
        row.addView(header)
        row.addView(slider)
        parent.addView(row)
    }

    private fun applyAudioLevel(target: String, preferenceKey: String, level: Float) {
        prefs.edit().putFloat(preferenceKey, level).apply()
        startService(
            Intent(this, LiveBroadcastService::class.java)
                .setAction(LiveBroadcastService.ACTION_SET_AUDIO_LEVEL)
                .putExtra(LiveBroadcastService.EXTRA_AUDIO_TARGET, target)
                .putExtra(LiveBroadcastService.EXTRA_AUDIO_LEVEL, level)
        )
    }

    private fun updatePanelMetrics() {
        val status = prefs.getString(LiveBroadcastService.KEY_STATUS, "offline") ?: "offline"
        val message = prefs.getString(LiveBroadcastService.KEY_MESSAGE, "Menunggu sesi LIVE") ?: ""
        statusLabel?.text = "Status: $status"
        statusLabel?.setTextColor(if (status == "live") Color.rgb(100, 220, 150) else Color.LTGRAY)
        messageLabel?.text = message
        statsLabel?.text = "Penonton (snapshot): $viewerCount  •  Likes: $likeTotal"
        val startedAt = prefs.getLong(LiveBroadcastService.KEY_STARTED_AT, 0L)
        val elapsedSeconds = if (startedAt > 0L) ((System.currentTimeMillis() - startedAt) / 1000L).coerceAtLeast(0L) else 0L
        val duration = String.format(java.util.Locale.US, "%02d:%02d:%02d", elapsedSeconds / 3600, (elapsedSeconds % 3600) / 60, elapsedSeconds % 60)
        durationLabel?.text = "Durasi LIVE: $duration"
        val bitrate = prefs.getLong(LiveBroadcastService.KEY_BITRATE, 0L)
        bitrateLabel?.text = "Bitrate: " + if (bitrate > 0L) String.format(java.util.Locale.US, "%.2f Mbps", bitrate / 1_000_000.0) else "Belum tersedia"
    }

    private fun readSessionToken(): String? {
        val prefs = getSharedPreferences("geozen_tiktok_auth", Context.MODE_PRIVATE)
        val encoded = prefs.getString("encrypted_session_token", null) ?: return null
        return runCatching {
            val bytes = Base64.decode(encoded, Base64.NO_WRAP)
            val iv = bytes.copyOfRange(0, 12)
            val ciphertext = bytes.copyOfRange(12, bytes.size)
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val key = store.getKey("geozen_tiktok_session", null) as java.security.Key
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }.getOrNull()
    }

    private fun connectEventRelay() {
        socket?.let { existing ->
            if (!existing.connected()) existing.connect()
            return
        }
        val token = readSessionToken()
        if (token.isNullOrBlank()) {
            latestEvent = "Hubungkan akun TikTok untuk autentikasi monitor."
            relayLabel?.text = "Relay: akun TikTok belum terhubung"
            return
        }
        val integrations = getSharedPreferences("geozen_integrations", Context.MODE_PRIVATE)
        val endpoint = integrations.getString("live_backend_url", "")?.trim()?.trimEnd('/')
        if (endpoint.isNullOrBlank() || !endpoint.startsWith("https://")) {
            latestEvent = "Atur HTTPS backend LIVE di Integrasi."
            relayLabel?.text = "Relay: URL backend belum diatur"
            return
        }
        runCatching {
            val options = IO.Options.builder()
                .setAuth(mapOf("token" to token))
                .setReconnection(true)
                .setReconnectionAttempts(Int.MAX_VALUE)
                .setReconnectionDelay(1000)
                .setTimeout(10000)
                .build()
            socket = IO.socket(endpoint, options).apply {
                on(Socket.EVENT_CONNECT) {
                    mainHandler.post {
                        latestEvent = "Terhubung ke relay LIVE."
                        relayLabel?.text = "Relay: terhubung"
                        relayLabel?.setTextColor(Color.rgb(100, 220, 150))
                        refreshPanel()
                    }
                }
                on(Socket.EVENT_DISCONNECT) { args ->
                    mainHandler.post {
                        relayLabel?.text = "Relay: terputus • mencoba sambung ulang"
                        relayLabel?.setTextColor(Color.rgb(240, 170, 90))
                        latestEvent = "Koneksi relay terputus."
                        refreshPanel()
                    }
                }
                on(Socket.EVENT_CONNECT_ERROR) { args ->
                    val reason = args.firstOrNull()?.toString() ?: "koneksi ditolak"
                    mainHandler.post {
                        latestEvent = "Relay: " + reason
                        relayLabel?.text = "Relay: gagal tersambung • retry otomatis"
                        relayLabel?.setTextColor(Color.rgb(240, 170, 90))
                        refreshPanel()
                    }
                }
                on("live_history") { args ->
                    val history = args.firstOrNull() as? JSONArray ?: return@on
                    mainHandler.post {
                        eventHistory.clear()
                        for (index in (history.length() - 1 downTo 0)) {
                            val item = history.optJSONObject(index) ?: continue
                            if (item.optString("type") == "viewer") continue
                            eventHistory.addLast(formatLiveEvent(item))
                        }
                        while (eventHistory.size > 20) eventHistory.removeFirst()
                        latestEvent = eventHistory.lastOrNull() ?: "Belum ada event LIVE."
                        refreshPanel()
                    }
                }
                on("live_event") { args ->
                    val eventData = args.firstOrNull() as? JSONObject ?: return@on
                    val type = eventData.optString("type", "event")
                    mainHandler.post {
                        if (type == "viewer") {
                            if (!eventData.isNull("viewerCount")) viewerCount = eventData.optInt("viewerCount", viewerCount)
                            refreshPanel()
                            return@post
                        }
                        latestEvent = formatLiveEvent(eventData)
                        eventHistory.addLast(latestEvent)
                        while (eventHistory.size > 20) eventHistory.removeFirst()
                        showEventPopup(latestEvent)
                        refreshPanel()
                    }
                }
                on("live_stats") { args ->
                    val stats = args.firstOrNull() as? JSONObject ?: return@on
                    mainHandler.post {
                        if (!stats.isNull("viewerCount")) viewerCount = stats.optInt("viewerCount", viewerCount)
                        if (!stats.isNull("likeTotal")) likeTotal = stats.optLong("likeTotal", likeTotal)
                        val listenerState = stats.optString("listener", "")
                        if (listenerState.isNotBlank()) {
                            backendListenerState = listenerState
                            listenerLabel?.text = "TikTok listener: $listenerState"
                            listenerLabel?.setTextColor(
                                if (listenerState == "connected") Color.rgb(100, 220, 150)
                                else if (listenerState == "error" || listenerState == "disabled") Color.rgb(240, 170, 90)
                                else Color.LTGRAY
                            )
                        }
                        refreshPanel()
                    }
                }
                connect()
            }
        }.onFailure { error -> latestEvent = "Relay gagal: " + (error.message ?: "error") }
    }


    /**
     * Shows a short event toast beside the bubble even while the monitor panel
     * is collapsed. This is intentionally independent from the broadcast state.
     */
    private fun showEventPopup(message: String) {
        val text = message.take(180)
        val current = eventPopup
        if (current == null) {
            val view = TextView(this).apply {
                this.text = text
                textSize = 11f
                setTextColor(Color.WHITE)
                setPadding(dp(12), dp(9), dp(12), dp(9))
                maxLines = 3
                background = GradientDrawable().apply {
                    setColor(Color.rgb(24, 29, 39))
                    cornerRadius = dp(12).toFloat()
                    setStroke(dp(1), Color.rgb(190, 150, 65))
                }
                elevation = dp(10).toFloat()
            }
            val anchor = bubbleParams
            val popupParams = params(dp(230), WindowManager.LayoutParams.WRAP_CONTENT).apply {
                x = ((anchor?.x ?: dp(18)) + dp(60)).coerceAtMost(
                    (resources.displayMetrics.widthPixels - dp(240)).coerceAtLeast(0)
                )
                y = (anchor?.y ?: dp(260)) + dp(4)
            }
            eventPopup = view
            runCatching { windowManager.addView(view, popupParams) }
                .onFailure { eventPopup = null }
        } else {
            current.text = text
        }
        popupDismissTask?.let(mainHandler::removeCallbacks)
        popupDismissTask = Runnable {
            eventPopup?.let { view -> runCatching { windowManager.removeView(view) } }
            eventPopup = null
            popupDismissTask = null
        }.also { mainHandler.postDelayed(it, 3500) }
    }

    private fun removeViews() {
        mainHandler.removeCallbacks(refreshTask)
        socket?.disconnect()
        socket?.off()
        socket = null
        popupDismissTask?.let(mainHandler::removeCallbacks)
        popupDismissTask = null
        eventPopup?.let { runCatching { windowManager.removeView(it) } }
        eventPopup = null
        panel?.let { runCatching { windowManager.removeView(it) } }
        bubble?.let { runCatching { windowManager.removeView(it) } }
        panel = null; panelContent = null; bubble = null; expanded = false
        stopForeground(true)
    }

    private fun startMonitorForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "GEOZEN LIVE Monitor", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val openApp = PendingIntent.getActivity(
            this, 4203, Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.presence_online)
            .setContentTitle("GEOZEN • LIVE Monitor")
            .setContentText("Memantau event LIVE dan menampilkan bubble di atas game.")
            .setContentIntent(openApp)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    override fun onDestroy() { removeViews(); super.onDestroy() }

    companion object {
        const val ACTION_HIDE = "com.geozen.live.action.HIDE_MONITOR"
        const val ACTION_SHOW = "com.geozen.live.action.SHOW_MONITOR"
        private const val CHANNEL_ID = "geozen_floating_monitor"
        private const val NOTIFICATION_ID = 4203
    }
}
