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
import okhttp3.OkHttpClient
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject
import org.json.JSONArray
import android.content.Context
import android.content.SharedPreferences
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.IBinder
import android.os.Build
import android.view.Gravity
import com.geozen.live.audio.GeozenMusicPcmBus
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.EditText
import android.widget.Toast
import android.content.ClipData
import android.content.ClipboardManager
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.EditorInfo
import android.widget.ImageView
import android.graphics.BitmapFactory
import android.widget.SeekBar
import android.widget.ScrollView
import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import kotlin.math.abs

/**
 * One-time migration from the previous oversized monitor defaults.
 * Explicit user-customized values are preserved unless they exactly match the
 * prior app defaults.
 */
internal fun migrateGeozenMonitorPreferences(prefs: SharedPreferences) {
    if (prefs.getInt("monitor_density_migration", 0) >= 1) return
    val editor = prefs.edit()
    if (prefs.getInt("bubble_size_dp", 54) == 54) editor.putInt("bubble_size_dp", 44)
    if (prefs.getInt("master_width_dp", 360) == 360) editor.putInt("master_width_dp", 320)
    if (prefs.getInt("master_height_dp", 420) == 420) editor.putInt("master_height_dp", 360)
    if (prefs.getFloat("master_icon_sp", 15f) == 15f) editor.putFloat("master_icon_sp", 12f)
    editor.putInt("monitor_density_migration", 1).apply()
}

/**
 * Lightweight floating monitor shell. It is deliberately independent from the
 * broadcast service: closing the bubble never stops the stream.
 */
class FloatingMonitorService : Service() {
    private lateinit var windowManager: WindowManager
    private var bubble: View? = null
    private var bubbleAvatar: ImageView? = null
    private var bubbleBadge: TextView? = null
    private var bubblePulseAnimator: ValueAnimator? = null
    private var panel: View? = null
    private var panelContent: LinearLayout? = null
    private var eventPopup: TextView? = null
    private var eventPopupParams: WindowManager.LayoutParams? = null
    private var popupDismissTask: Runnable? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var expanded = false
    private var bubbleAttached = false
    private var panelAttached = false
    private var activeSubpage: String? = null
    private var monitorPanelTab: String = "feed"
    private var relaySocket: WebSocket? = null
    // LIVE events are collected by GEOZEN backend; Android only consumes its account room.
    private val relayClient by lazy { OkHttpClient.Builder().pingInterval(25, java.util.concurrent.TimeUnit.SECONDS).build() }
    @Volatile private var relayConnected = false
    @Volatile private var backendAttachInFlight = false
    @Volatile private var backendListenerActive = false
    // Stable across attach retries; prevents an empty session timestamp from preserving old event history.
    private var backendListenerSessionStartedAt = 0L
    private var listenerHeartbeatTask: Runnable? = null
    private var relayReconnectTask: Runnable? = null
    private var backendAttachRetryTask: Runnable? = null
    private var pendingHostSkip = false
    private var pendingHostClear = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private var latestEvent = "Belum ada event LIVE."
    private var viewerCount = 0
    private var likeTotal = 0L
    private val topLikers = linkedMapOf<String, Long>()
    private val recentJoiners = ArrayDeque<String>()
    private var statusLabel: TextView? = null
    private var messageLabel: TextView? = null
    private var statsLabel: TextView? = null
    private var durationLabel: TextView? = null
    private var bitrateLabel: TextView? = null
    private var relayLabel: TextView? = null
    private var listenerLabel: TextView? = null
    private var monitorRefreshTask: Runnable? = null
    private var composerInput: EditText? = null
    private var lastPanelStatus: String? = null
    private val audioMixerSync = linkedMapOf<String, () -> Unit>()
    private var feedScrollView: ScrollView? = null
    private var backendListenerState = "unknown"
    private val eventHistory = ArrayDeque<String>()
    private var likeSummary: String? = null
    private var lastAggregatedEvent: String? = null
    private var lastAggregatedEventCount = 1
    private var lastAggregatedEventAt = 0L
    private val bubbleIdleTask = Runnable {
        val idleAlpha = uiPrefs.getFloat("bubble_idle_alpha", .38f).coerceIn(.15f, 1f)
        bubble?.animate()?.alpha(idleAlpha)?.setDuration(650)?.start()
    }
    private val refreshTask = object : Runnable {
        override fun run() {
            try {
                applyUiPreferences()
                updateBubbleStatus()
                if (expanded) {
                    updatePanelMetrics()
                    if (activeSubpage == null) {
                        val currentStatus = prefs.getString(LiveBroadcastService.KEY_STATUS, "offline") ?: "offline"
                        if (currentStatus != lastPanelStatus) refreshPanel()
                    }
                }
            } catch (error: Throwable) {
                // A malformed panel update must not crash the foreground monitor.
                latestEvent = "Pembaruan panel tertunda: ${error.message ?: error.javaClass.simpleName}"
            } finally {
                mainHandler.postDelayed(this, 1200)
            }
        }
    }
    private val prefs by lazy { getSharedPreferences(LiveBroadcastService.PREFS, Context.MODE_PRIVATE) }
    private val uiPrefs by lazy { getSharedPreferences("geozen_monitor_ui", Context.MODE_PRIVATE) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        uiPrefs.edit().putBoolean("monitor_visible", false).apply()
        backendAttachRetryTask?.let(mainHandler::removeCallbacks)
        backendAttachRetryTask = null
        removeViews()
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_HOST_SKIP) {
            if (relayConnected) sendRelayCommand("host_skip")
            else {
                pendingHostSkip = true
                connectEventRelay()
            }
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_HOST_CLEAR) {
            if (relayConnected) sendRelayCommand("host_clear")
            else {
                pendingHostClear = true
                connectEventRelay()
            }
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_STOP) {
            uiPrefs.edit().putBoolean("monitor_visible", false).apply()
            removeViews()
            stopForeground(true)
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_HIDE) {
            uiPrefs.edit().putBoolean("monitor_visible", false).apply()
            hideMonitorUi()
            // Keep the account-scoped TikTok listener and relay alive while the
            // floating UI is hidden. LIVE alerts still need to reach the compositor.
            return START_STICKY
        }
        migrateGeozenMonitorPreferences(uiPrefs)
        if (!android.provider.Settings.canDrawOverlays(this)) {
            latestEvent = "Izin tampil di atas aplikasi belum diberikan. Bubble LIVE Monitor tidak dapat ditampilkan."
            stopForeground(true)
            stopSelf()
            return START_NOT_STICKY
        }
        // Keep monitor startup isolated: a foreground-notification or overlay failure
        // must not crash the broadcast activity or prevent the stream service from running.
        try {
            startMonitorForeground()
        } catch (error: Throwable) {
            latestEvent = "Monitor gagal memulai layanan latar: ${error.message ?: error.javaClass.simpleName}"
            runCatching { stopForeground(true) }
            stopSelf()
            return START_NOT_STICKY
        }
        if (bubble == null || !bubbleAttached) {
            try {
                showBubble()
            } catch (error: Throwable) {
                latestEvent = "Gagal menampilkan bubble LIVE Monitor: ${error.message ?: error.javaClass.simpleName}"
                runCatching { removeViews() }
                runCatching { stopForeground(true) }
                stopSelf()
                return START_NOT_STICKY
            }
        }
        runCatching { connectEventRelay() }.onFailure { error ->
            latestEvent = "Monitor aktif, koneksi event gagal: ${error.message ?: error.javaClass.simpleName}"
        }
        mainHandler.removeCallbacks(refreshTask)
        mainHandler.post(refreshTask)
        // Panel rendering is isolated from service startup so a UI rendering fault
        // cannot take down the LIVE monitor service.
        runCatching { refreshPanel() }.onFailure { error ->
            latestEvent = "Panel LIVE gagal diperbarui: ${error.message ?: error.javaClass.simpleName}"
        }
        uiPrefs.edit().putBoolean("monitor_visible", true).apply()
        return START_STICKY
    }

    private fun params(width: Int, height: Int): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            width, height,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = dp(18); y = dp(260) }

    private fun panelGlassBackground(alpha: Int, liveActive: Boolean = false): GradientDrawable =
        GradientDrawable().apply {
            setColor(Color.argb(alpha, 14, 16, 23))
            cornerRadius = dp(20).toFloat()
            val strokeColor = if (liveActive) {
                Color.argb((alpha * 0.72f).toInt(), 254, 44, 85)
            } else {
                Color.argb((alpha * 0.24f).toInt(), 255, 255, 255)
            }
            setStroke(dp(1), strokeColor)
        }

    private fun showBubble() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val container = FrameLayout(this).apply {
            contentDescription = "LIVE monitor"
            clipChildren = false
            clipToPadding = false
            elevation = dp(10).toFloat()
        }
        val avatar = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.rgb(22, 26, 36))
            }
            setImageResource(com.geozen.live.R.mipmap.ic_launcher)
        }
        val avatarLp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ).apply {
            val inset = dp(3)
            setMargins(inset, inset, inset, inset)
        }
        container.addView(avatar, avatarLp)

        val liveBadge = TextView(this).apply {
            text = "IDLE"
            textSize = 7f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            includeFontPadding = false
            letterSpacing = 0.06f
            setPadding(dp(5), dp(1), dp(5), dp(1))
            background = GradientDrawable().apply {
                setColor(Color.rgb(71, 85, 105))
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), Color.rgb(14, 16, 23))
            }
        }
        val badgeLp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(0)
        }
        container.addView(liveBadge, badgeLp)

        val avatarUrl = getSharedPreferences("geozen_tiktok_auth", Context.MODE_PRIVATE)
            .getString("profile_avatar_url", "").orEmpty()
        bubble = container
        bubbleAvatar = avatar
        bubbleBadge = liveBadge
        loadAvatarIntoBubble(avatar, avatarUrl)

        val bubbleSize = uiPrefs.getInt("bubble_size_dp", 44).coerceIn(42, 82)
        val bp = params(dp(bubbleSize + 6), dp(bubbleSize + 6))
        bubbleParams = bp
        updateBubbleStatus()
        container.setOnTouchListener(object : View.OnTouchListener {
            var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var dragged = false
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        mainHandler.removeCallbacks(bubbleIdleTask)
                        v.animate().cancel()
                        v.animate().alpha(1f).scaleX(0.92f).scaleY(0.92f).setDuration(90).start()
                        downX = e.rawX; downY = e.rawY; startX = bp.x; startY = bp.y; dragged = false
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (e.rawX - downX).toInt(); val dy = (e.rawY - downY).toInt()
                        if (abs(dx) + abs(dy) > dp(5)) dragged = true
                        bp.x = (startX + dx).coerceAtLeast(0); bp.y = (startY + dy).coerceAtLeast(0)
                        runCatching { windowManager.updateViewLayout(container, bp) }
                        updateEventPopupPosition()
                        return true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.animate().scaleX(1f).scaleY(1f).setDuration(150).start()
                        if (!dragged) {
                            togglePanel()
                        } else {
                            val screenWidth = resources.displayMetrics.widthPixels
                            val screenHeight = resources.displayMetrics.heightPixels
                            val currentBubbleSize = bp.width
                            val targetX = if (bp.x + currentBubbleSize / 2 < screenWidth / 2) dp(8) else (screenWidth - currentBubbleSize - dp(8)).coerceAtLeast(0)
                            val targetY = bp.y.coerceIn(dp(12), (screenHeight - currentBubbleSize - dp(12)).coerceAtLeast(dp(12)))
                            val fromX = bp.x
                            bp.y = targetY
                            ValueAnimator.ofInt(fromX, targetX).apply {
                                duration = 190L
                                interpolator = DecelerateInterpolator()
                                addUpdateListener { animator ->
                                    bp.x = animator.animatedValue as Int
                                    if (bubbleAttached) runCatching { windowManager.updateViewLayout(container, bp) }
                                    updateEventPopupPosition()
                                }
                                start()
                            }
                        }
                        scheduleBubbleDim()
                        return true
                    }
                }
                return true
            }
        })
        windowManager.addView(container, bp)
        bubbleAttached = true
        scheduleBubbleDim()
    }

    private fun applyUiPreferences() {
        val bubbleSize = dp(uiPrefs.getInt("bubble_size_dp", 44).coerceIn(42, 82) + 6)
        bubbleParams?.let { lp ->
            if (lp.width != bubbleSize || lp.height != bubbleSize) {
                lp.width = bubbleSize
                lp.height = bubbleSize
                lp.x = lp.x.coerceIn(dp(8), (resources.displayMetrics.widthPixels - bubbleSize - dp(8)).coerceAtLeast(dp(8)))
                lp.y = lp.y.coerceIn(dp(12), (resources.displayMetrics.heightPixels - bubbleSize - dp(12)).coerceAtLeast(dp(12)))
                bubble?.let { view -> if (bubbleAttached) runCatching { windowManager.updateViewLayout(view, lp) } }
                updateEventPopupPosition()
            }
        }
        if (expanded) {
            val screenWidth = resources.displayMetrics.widthPixels
            val screenHeight = resources.displayMetrics.heightPixels
            panelParams?.let { lp ->
                val width = minOf(
                    dp(uiPrefs.getInt("master_width_dp", 320).coerceIn(280, 520)),
                    (screenWidth - dp(16)).coerceAtLeast(dp(280))
                )
                val height = minOf(
                    dp(uiPrefs.getInt("master_height_dp", 360).coerceIn(320, 720)),
                    (screenHeight - dp(16)).coerceAtLeast(dp(260))
                )
                if (lp.width != width || lp.height != height) {
                    lp.width = width
                    lp.height = height
                    lp.x = lp.x.coerceIn(0, (screenWidth - width).coerceAtLeast(0))
                    lp.y = lp.y.coerceIn(dp(8), (screenHeight - height - dp(8)).coerceAtLeast(dp(8)))
                    panel?.let { view -> if (panelAttached) runCatching { windowManager.updateViewLayout(view, lp) } }
                }
            }
            val alpha = (255 * uiPrefs.getFloat("master_opacity", 0.96f).coerceIn(.55f, 1f)).toInt()
            val status = prefs.getString(LiveBroadcastService.KEY_STATUS, "offline") ?: "offline"
            panel?.background = panelGlassBackground(alpha, status.equals("live", true))
        }
    }

    private fun scheduleBubbleDim() {
        mainHandler.removeCallbacks(bubbleIdleTask)
        mainHandler.postDelayed(bubbleIdleTask, 4500L)
    }

    private fun updateBubbleStatus() {
        val container = bubble ?: return
        val status = prefs.getString(LiveBroadcastService.KEY_STATUS, "offline")
            ?.lowercase(java.util.Locale.ROOT) ?: "offline"
        val (label, badgeText, ringColor) = when (status) {
            "live" -> Triple("LIVE", "LIVE", Color.rgb(254, 44, 85))
            "connecting" -> Triple("CONNECTING", "LINK", Color.rgb(245, 166, 35))
            "error", "permission_required" -> Triple("ERROR", "ERR", Color.rgb(239, 68, 68))
            else -> Triple("STANDBY", "IDLE", Color.rgb(100, 116, 139))
        }
        container.contentDescription = "LIVE monitor — $label"
        container.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.argb(235, 14, 16, 23))
            setStroke(dp(2), ringColor)
        }
        bubbleBadge?.apply {
            text = badgeText
            background = GradientDrawable().apply {
                setColor(ringColor)
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), Color.rgb(14, 16, 23))
            }
        }
        if (status == "live") {
            if (bubblePulseAnimator == null) {
                bubblePulseAnimator = ValueAnimator.ofFloat(1f, 1.07f, 1f).apply {
                    duration = 1400L
                    repeatCount = ValueAnimator.INFINITE
                    addUpdateListener { anim ->
                        val s = anim.animatedValue as Float
                        bubble?.let {
                            if (bubbleAttached && !expanded) {
                                it.scaleX = s
                                it.scaleY = s
                            }
                        }
                    }
                    start()
                }
            }
        } else {
            bubblePulseAnimator?.cancel()
            bubblePulseAnimator = null
            container.scaleX = 1f
            container.scaleY = 1f
        }
    }

    private fun hideBubble() {
        bubblePulseAnimator?.cancel()
        bubblePulseAnimator = null
        bubble?.let { if (bubbleAttached) runCatching { windowManager.removeView(it) } }
        bubbleAttached = false
        mainHandler.removeCallbacks(bubbleIdleTask)
        popupDismissTask?.let(mainHandler::removeCallbacks)
        popupDismissTask = null
        eventPopup?.let { runCatching { windowManager.removeView(it) } }
        eventPopup = null
        eventPopupParams = null
    }

    private fun showBubbleAgain() {
        val view = bubble ?: return
        val lp = bubbleParams ?: return
        if (!bubbleAttached) runCatching {
            windowManager.addView(view, lp)
            bubbleAttached = true
            updateBubbleStatus()
            scheduleBubbleDim()
        }
    }

    private fun hideMasterForSubpanel() {
        panel?.let { if (panelAttached) runCatching { windowManager.removeView(it) } }
        panelAttached = false
    }

    private fun restoreMasterAfterSubpanel() {
        if (!expanded) return
        val view = panel ?: return
        val lp = panelParams ?: return
        if (!panelAttached) runCatching { windowManager.addView(view, lp); panelAttached = true }
    }

    private fun hidePanel() {
        panel?.let { runCatching { windowManager.removeView(it) } }
        panelAttached = false
        panel = null
        panelContent = null
        activeSubpage = null
        monitorRefreshTask?.let(mainHandler::removeCallbacks)
        monitorRefreshTask = null
        expanded = false
        showBubbleAgain()
    }

    private fun dismissEventPopup() {
        popupDismissTask?.let(mainHandler::removeCallbacks)
        popupDismissTask = null
        eventPopup?.let { view ->
            view.animate().cancel()
            runCatching { windowManager.removeView(view) }
        }
        eventPopup = null
        eventPopupParams = null
    }

    /**
     * Keeps the feed readable during event bursts. Likes already have a dedicated
     * aggregate row; repeated non-chat events are folded into one recent row.
     * When the history is full, low-priority join rows are discarded before comments.
     */
    private fun appendEventHistory(message: String, type: String) {
        val normalizedType = type.lowercase()
        val canAggregate = normalizedType in setOf("gift", "gift_combo", "follow", "join", "share")
        val now = System.currentTimeMillis()
        if (canAggregate && lastAggregatedEvent == message && now - lastAggregatedEventAt <= 3_500L &&
            eventHistory.isNotEmpty()
        ) {
            eventHistory.removeLast()
            lastAggregatedEventCount += 1
            eventHistory.addLast("$message · x$lastAggregatedEventCount")
        } else {
            lastAggregatedEvent = if (canAggregate) message else null
            lastAggregatedEventCount = 1
            eventHistory.addLast(message)
        }
        lastAggregatedEventAt = now

        trimEventHistory()
    }

    /** Applies the same comment-first retention policy to live, host, and restored events. */
    private fun trimEventHistory() {
        while (eventHistory.size > 50) {
            val oldestLowPriority = eventHistory.indexOfFirst {
                it.contains("bergabung", true) || it.contains("joined", true) ||
                    it.contains("membagikan", true) || it.contains("share", true)
            }
            val oldestNonComment = eventHistory.indexOfFirst {
                !it.contains("komentar", true) && !it.contains("comment", true) &&
                    !it.startsWith("HOST •")
            }
            val dropIndex = when {
                oldestLowPriority >= 0 -> oldestLowPriority
                oldestNonComment >= 0 -> oldestNonComment
                else -> 0
            }
            repeat(dropIndex) { eventHistory.addLast(eventHistory.removeFirst()) }
            eventHistory.removeFirst()
        }
    }

    private fun formatLiveEvent(eventData: JSONObject): String {
        val type = eventData.optString("type", "event")
        val name = eventData.optString("nickname", eventData.optString("username", "Penonton"))
        val detail = when (type) {
            "comment" -> "💬  komentar • " + name + ": " + eventData.optString("text", "")
            "gift" -> "🎁  mengirim " + eventData.optString("giftName", "gift") + " x" + eventData.optInt("giftCount", 1) +
                if (eventData.optInt("diamondCount", 0) > 0) " • " + eventData.optInt("diamondCount") + " diamond" else ""
            "gift_combo" -> "✨  combo " + eventData.optString("giftName", "gift") + " x" + eventData.optInt("giftCount", 1)
            "follow" -> "➕  mulai mengikuti"
            "share" -> "↗  membagikan LIVE"
            "join" -> "👋  bergabung"
            "like" -> "♥  memberi like"
            "question" -> "❓  bertanya: " + eventData.optString("text", "")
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
                if (bubbleAvatar === target) target.setImageBitmap(bitmap)
                else bitmap.recycle()
            }
        }.apply { name = "GEOZEN-Avatar"; isDaemon = true }.start()
    }

    private fun togglePanel() {
        if (expanded) {
            hidePanel()
        } else {
            dismissEventPopup()
            hideBubble()
            val content = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(11), dp(8), dp(11), dp(8))
                val alpha = (255 * uiPrefs.getFloat("master_opacity", 0.96f).coerceIn(.55f, 1f)).toInt()
                val liveNow = (prefs.getString(LiveBroadcastService.KEY_STATUS, "offline") ?: "offline").equals("live", true)
                background = panelGlassBackground(alpha, liveNow)
                elevation = dp(18).toFloat()
            }
            panel = content
            panelContent = content
            val screenWidth = resources.displayMetrics.widthPixels
            val screenHeight = resources.displayMetrics.heightPixels
            val requestedWidth = uiPrefs.getInt("master_width_dp", 360).coerceIn(280, 520)
            val requestedHeight = uiPrefs.getInt("master_height_dp", 420).coerceIn(320, 720)
            val fixedWidth = minOf(dp(requestedWidth), (screenWidth - dp(16)).coerceAtLeast(dp(280)))
            val fixedHeight = minOf(dp(requestedHeight), (screenHeight - dp(16)).coerceAtLeast(dp(260)))
            val defaultPanelX = ((bubbleParams?.x ?: dp(18)) + dp(58)).coerceAtMost(
                (screenWidth - fixedWidth).coerceAtLeast(0)
            )
            val defaultPanelY = (bubbleParams?.y ?: dp(260)).coerceIn(
                dp(8), (screenHeight - fixedHeight - dp(8)).coerceAtLeast(dp(8))
            )
            panelParams = params(fixedWidth, fixedHeight).apply {
                x = uiPrefs.getInt("master_panel_x_px", defaultPanelX).coerceIn(0, (screenWidth - fixedWidth).coerceAtLeast(0))
                y = uiPrefs.getInt("master_panel_y_px", defaultPanelY).coerceIn(
                    dp(8), (screenHeight - fixedHeight - dp(8)).coerceAtLeast(dp(8))
                )
                // Fixed dimensions are intentionally preserved across display rotation.
                flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            }
            try {
                refreshPanel()
                content.isFocusableInTouchMode = true
                content.setOnKeyListener { _, keyCode, event ->
                    if (keyCode == android.view.KeyEvent.KEYCODE_BACK &&
                        event.action == android.view.KeyEvent.ACTION_UP) {
                        navigateBack()
                        true
                    } else false
                }
                content.setOnTouchListener { _, event ->
                    if (event.action == MotionEvent.ACTION_OUTSIDE) {
                        hidePanel()
                        true
                    } else false
                }
                windowManager.addView(content, panelParams)
                panelAttached = true
                expanded = true
                content.requestFocus()
            } catch (error: Exception) {
                runCatching { windowManager.removeView(content) }
                panel = null
                panelContent = null
                panelAttached = false
                expanded = false
                showBubbleAgain()
                Toast.makeText(
                    this,
                    "Floating Monitor gagal dibuka: ${error.message ?: "kesalahan overlay"}",
                    Toast.LENGTH_LONG
                ).show()
                return
            }
            content.alpha = 0f
            content.scaleX = 0.94f
            content.scaleY = 0.94f
            content.translationY = dp(12).toFloat()
            content.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .translationY(0f).setDuration(220)
                .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        }
    }

    private fun refreshPanel() {
        try {
            rebuildPanel()
        } catch (error: Exception) {
            android.util.Log.e("FloatingMonitorService", "Failed to render floating monitor panel", error)
            latestEvent = "Panel gagal diperbarui: ${error.message ?: error.javaClass.simpleName}"
        }
    }

    private fun rebuildPanel() {
        if (activeSubpage != null) return
        monitorRefreshTask?.let(mainHandler::removeCallbacks)
        monitorRefreshTask = null
        audioMixerSync.clear()
        val p = panelContent ?: return
        val english = getSharedPreferences("geozen_setup", Context.MODE_PRIVATE).getString("language", "id") == "en"
        val draft = composerInput?.text?.toString().orEmpty()
        val composerHadFocus = composerInput?.hasFocus() == true
        val previousScrollY = feedScrollView?.scrollY ?: 0
        p.removeAllViews()
        composerInput = null
        feedScrollView = null
        val gold = Color.rgb(226, 190, 111)
        val liveRose = Color.rgb(254, 44, 85)
        val cyan = Color.rgb(37, 244, 238)
        val emerald = Color.rgb(74, 217, 145)
        val muted = Color.rgb(152, 162, 179)
        val cardBg = Color.argb(228, 22, 26, 36)
        val pillBg = Color.rgb(32, 37, 50)
        val hairline = Color.argb(34, 255, 255, 255)
        val masterIconSize = uiPrefs.getFloat("master_icon_sp", 12f).coerceIn(10f, 16f)
        val status = prefs.getString(LiveBroadcastService.KEY_STATUS, "offline") ?: "offline"
        lastPanelStatus = status
        val isLive = status.equals("live", true)
        val isConnecting = status.equals("connecting", true)
        val currentlyLive = isLive || isConnecting
        val giftCount = eventHistory.count { it.contains("mengirim", true) || it.contains("gift", true) }

        // TikTok LIVE Mobile-inspired single-bar header with drag handle & pill stats
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(4))
        }
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val dragCluster = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            contentDescription = if (english) "Drag LIVE monitor panel" else "Geser panel monitor LIVE"
            setOnTouchListener(object : View.OnTouchListener {
                var downX = 0f
                var downY = 0f
                var startX = 0
                var startY = 0
                override fun onTouch(v: View, event: MotionEvent): Boolean {
                    val lp = panelParams ?: return false
                    when (event.action) {
                        MotionEvent.ACTION_DOWN -> {
                            downX = event.rawX; downY = event.rawY; startX = lp.x; startY = lp.y
                            return true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val maxX = (resources.displayMetrics.widthPixels - lp.width).coerceAtLeast(0)
                            val maxY = (resources.displayMetrics.heightPixels - lp.height - dp(8)).coerceAtLeast(dp(8))
                            lp.x = (startX + (event.rawX - downX).toInt()).coerceIn(0, maxX)
                            lp.y = (startY + (event.rawY - downY).toInt()).coerceIn(dp(8), maxY)
                            panel?.let { view -> if (panelAttached) runCatching { windowManager.updateViewLayout(view, lp) } }
                            return true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            uiPrefs.edit()
                                .putInt("master_panel_x_px", lp.x)
                                .putInt("master_panel_y_px", lp.y)
                                .apply()
                            return true
                        }
                    }
                    return true
                }
            })
        }
        // LIVE pill badge
        dragCluster.addView(TextView(this).apply {
            text = when {
                isLive -> "● LIVE"
                isConnecting -> "● LINK"
                else -> "STANDBY"
            }
            textSize = 9f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setTextColor(Color.WHITE)
            letterSpacing = 0.05f
            setPadding(dp(8), dp(4), dp(8), dp(4))
            background = GradientDrawable().apply {
                setColor(when {
                    isLive -> liveRose
                    isConnecting -> Color.rgb(245, 166, 35)
                    else -> Color.rgb(55, 65, 81)
                })
                cornerRadius = dp(12).toFloat()
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginEnd = dp(6)
        })
        // Inline viewer & like pill chip
        dragCluster.addView(TextView(this).apply {
            text = "👁 ${compactNumber(viewerCount.toLong())}   ♥ ${compactNumber(likeTotal)}"
            textSize = 9f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(8), dp(4), dp(8), dp(4))
            background = roundedBorder(pillBg, hairline, 12)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginEnd = dp(4)
        })
        topRow.addView(dragCluster, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        fun roundIconBtn(symbol: String, tint: Int, desc: String, bg: Int = pillBg, onClick: () -> Unit) = TextView(this).apply {
            text = symbol
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(tint)
            contentDescription = desc
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(bg)
                setStroke(dp(1), hairline)
            }
            setOnClickListener { onClick() }
        }
        topRow.addView(roundIconBtn("⛶", Color.WHITE, if (english) "Maximize" else "Perbesar") { maximizePanel() },
            LinearLayout.LayoutParams(dp(28), dp(28)).apply { marginEnd = dp(4) })
        topRow.addView(roundIconBtn("⚙", gold, if (english) "Monitor dashboard" else "Dashboard monitor") { showMonitorDashboard() },
            LinearLayout.LayoutParams(dp(28), dp(28)).apply { marginEnd = dp(4) })
        topRow.addView(roundIconBtn("×", muted, if (english) "Close panel" else "Tutup panel") { togglePanel() },
            LinearLayout.LayoutParams(dp(28), dp(28)))
        header.addView(topRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(34)))

        // Compact status + relay + quick pause/stop bar
        val metaRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(2), dp(2), dp(2))
        }
        metaRow.addView(TextView(this).apply {
            text = (if (relayConnected) "● Relay terhubung" else "● Relay offline") +
                (if (giftCount > 0) "  ·  🎁 $giftCount" else "")
            textSize = 8f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(if (relayConnected) emerald else muted)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (currentlyLive) {
            metaRow.addView(TextView(this).apply {
                text = "Ⅱ"
                textSize = 9f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(gold)
                setPadding(dp(8), dp(3), dp(8), dp(3))
                background = roundedBorder(pillBg, hairline, 10)
                setOnClickListener { showPauseNotice() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(4)
            })
            metaRow.addView(TextView(this).apply {
                text = if (english) "END" else "STOP"
                textSize = 8f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                setPadding(dp(8), dp(3), dp(8), dp(3))
                background = rounded(Color.rgb(220, 53, 69), 10)
                setOnClickListener { confirmEndLive() }
            })
        }
        header.addView(metaRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        p.addView(header, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // Segmented pill switcher
        val modeTrack = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(3), dp(3), dp(3), dp(3))
            background = roundedBorder(Color.rgb(22, 26, 36), hairline, 14)
        }
        fun modeButton(label: String, selected: Boolean, target: String) = TextView(this).apply {
            text = label
            textSize = 8.5f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(if (selected) Color.rgb(14, 16, 23) else muted)
            background = if (selected) rounded(Color.WHITE, 11) else null
            setPadding(dp(6), dp(4), dp(6), dp(4))
            setOnClickListener {
                monitorPanelTab = target
                refreshPanel()
            }
        }
        modeTrack.addView(modeButton(if (english) "Chat & Events" else "Chat & Event", monitorPanelTab == "feed", "feed"),
            LinearLayout.LayoutParams(0, dp(25), 1f))
        modeTrack.addView(modeButton(if (english) "Audio & Music" else "Audio & Musik", monitorPanelTab == "controls", "controls"),
            LinearLayout.LayoutParams(0, dp(25), 1f))
        p.addView(modeTrack, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(6)
        })

        if (monitorPanelTab == "feed") {
            // TikTok LIVE Mobile-style chat bubble stream
            val feed = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(2), dp(2), dp(2), dp(4))
            }
            val maxVisibleEvents = uiPrefs.getInt("master_max_events", 25).coerceIn(5, 25)
            val visibleEvents = eventHistory.toList().asReversed()
                .take((maxVisibleEvents - if (likeSummary != null) 1 else 0).coerceAtLeast(0))
                .toMutableList()
            likeSummary?.let { visibleEvents.add(it) }
            if (visibleEvents.isEmpty()) {
                feed.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(12), dp(18), dp(12), dp(18))
                    background = roundedBorder(cardBg, hairline, 14)
                    addView(TextView(this@FloatingMonitorService).apply {
                        text = if (english) "No LIVE events yet" else "Belum ada aktivitas LIVE"
                        textSize = 11f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(Color.WHITE)
                        gravity = Gravity.CENTER
                    })
                    addView(TextView(this@FloatingMonitorService).apply {
                        text = when {
                            !relayConnected -> "Relay Cloudflare belum terhubung. Komentar dan event belum tersedia."
                            backendListenerState != "connected" -> "Menunggu koneksi TikTok Listener untuk akun TikTok ini."
                            else -> "Monitor aktif. Menunggu komentar dan aktivitas LIVE…"
                        }
                        textSize = 9.5f
                        setTextColor(muted)
                        gravity = Gravity.CENTER
                        setPadding(0, dp(4), 0, 0)
                    })
                })
            } else {
                visibleEvents.forEachIndexed { index, event ->
                    val isGift = event.contains("mengirim", true) || event.contains("gift", true)
                    val isFollow = event.contains("mengikuti", true) || event.contains("follow", true)
                    val isLike = event.contains("menyukai", true) || event.contains("like", true)
                    val isShare = event.contains("membagikan", true) || event.contains("share", true)
                    val isHost = event.startsWith("HOST •")
                    val isComment = event.contains("komentar", true) || event.contains("comment", true)

                    val badgeColor = when {
                        isGift -> Color.rgb(255, 200, 87)
                        isFollow -> emerald
                        isLike -> liveRose
                        isShare -> cyan
                        isHost -> gold
                        isComment -> Color.rgb(120, 195, 255)
                        else -> muted
                    }
                    val eventIcon = when {
                        isGift -> "🎁"
                        isFollow -> "＋"
                        isLike -> "♥"
                        isShare -> "↗"
                        isHost -> "★"
                        isComment -> "💬"
                        else -> "•"
                    }
                    val rowBg = when {
                        isGift -> Color.argb(56, 255, 193, 7)
                        isFollow -> Color.argb(44, 74, 217, 145)
                        isHost -> Color.argb(48, 226, 190, 111)
                        index == 0 -> Color.argb(235, 32, 37, 50)
                        else -> Color.argb(190, 22, 26, 36)
                    }
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(8), dp(6), dp(7), dp(6))
                        background = roundedBorder(rowBg, if (index == 0) badgeColor and 0x77FFFFFF else hairline, 12)
                    }
                    row.addView(TextView(this).apply {
                        text = eventIcon
                        textSize = (masterIconSize - 1f).coerceAtLeast(9f)
                        gravity = Gravity.CENTER
                        includeFontPadding = false
                        setTextColor(badgeColor)
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(Color.argb(42, Color.red(badgeColor), Color.green(badgeColor), Color.blue(badgeColor)))
                        }
                    }, LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(7) })
                    val displayEvent = event.replace(
                        Regex(":\\s*(?:💬|🎁|✨|➕|↗|👋|♥|❓)\\s*"),
                        ": "
                    )
                    val item = TextView(this).apply {
                        text = displayEvent
                        textSize = uiPrefs.getFloat("master_text_sp", 10f).coerceIn(9f, 16f)
                        setTextColor(if (index == 0 || isGift || isHost) Color.WHITE else Color.rgb(220, 226, 236))
                        maxLines = 2
                        includeFontPadding = false
                        ellipsize = android.text.TextUtils.TruncateAt.END
                    }
                    row.addView(item, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    row.addView(TextView(this).apply {
                        text = if (english) "Copy" else "Salin"
                        textSize = 8f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(muted)
                        setPadding(dp(7), dp(4), dp(7), dp(4))
                        background = rounded(Color.argb(95, 255, 255, 255) and 0x28FFFFFF, 9)
                        setOnClickListener { copyToClipboard(event) }
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        marginStart = dp(5)
                    })
                    feed.addView(row, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(4) })
                }
            }
            val feedScroll = ScrollView(this).apply {
                isFillViewport = false
                isVerticalScrollBarEnabled = false
                clipToPadding = false
                addView(feed, ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ))
            }
            feedScrollView = feedScroll
            p.addView(feedScroll, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ).apply { bottomMargin = dp(5) })
            feedScroll.post { feedScroll.scrollTo(0, previousScrollY) }

            // Draft composer bar: modern rounded pill
            val composer = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4), dp(3), dp(4), dp(3))
                background = roundedBorder(Color.rgb(24, 28, 38), hairline, 20)
            }
            val input = EditText(this).apply {
                setText(draft)
                hint = if (english) "Write a comment to LIVE…" else "Tulis komentar ke LIVE…"
                textSize = 10f
                setTextColor(Color.WHITE)
                setHintTextColor(muted)
                maxLines = 1
                inputType = android.text.InputType.TYPE_CLASS_TEXT
                imeOptions = EditorInfo.IME_ACTION_SEND
                setPadding(dp(10), 0, dp(6), 0)
                background = null
            }
            composer.addView(input, LinearLayout.LayoutParams(0, dp(34), 1f))
            fun sendDraft() {
                val message = input.text.toString().trim()
                if (message.isBlank()) return
                sendHostComment(message) { accepted, detail ->
                    if (accepted) {
                        appendEventHistory("HOST • $message", "host")
                        input.text.clear()
                        refreshPanel()
                    }
                    Toast.makeText(this@FloatingMonitorService, detail, Toast.LENGTH_LONG).show()
                }
            }
            input.setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) { sendDraft(); true } else false
            }
            composer.addView(TextView(this).apply {
                text = if (english) "Send" else "Kirim"
                textSize = 8.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.rgb(14, 16, 23))
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(7), dp(10), dp(7))
                background = rounded(gold, 14)
                setOnClickListener { sendDraft() }
            })
            composerInput = input
            p.addView(composer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(6)
            })
            if (composerHadFocus) input.requestFocus()
        } else {
            val controlsBody = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(1), dp(2), dp(1), dp(8))
            }
            // LIVE status card with prominent CTA
            val liveCard = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(11), dp(9), dp(10), dp(9))
                background = roundedBorder(
                    if (currentlyLive) Color.argb(40, 254, 44, 85) else cardBg,
                    if (currentlyLive) Color.argb(120, 254, 44, 85) else hairline,
                    14
                )
            }
            val liveMeta = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            liveMeta.addView(TextView(this).apply {
                text = if (currentlyLive) (if (english) "ON AIR" else "SIARAN AKTIF") else (if (english) "STANDBY" else "SIAP SIARAN")
                textSize = 10f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (currentlyLive) liveRose else Color.WHITE)
            })
            liveMeta.addView(TextView(this).apply {
                text = if (currentlyLive) (if (english) "Broadcast running" else "LIVE sedang berjalan") else (if (english) "Tap to open Go LIVE" else "Ketuk untuk mulai siaran")
                textSize = 8.5f
                setTextColor(muted)
            })
            liveCard.addView(liveMeta, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            liveCard.addView(TextView(this).apply {
                text = if (currentlyLive) (if (english) "END LIVE" else "AKHIRI") else (if (english) "GO LIVE" else "MULAI")
                textSize = 9.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (currentlyLive) Color.WHITE else Color.rgb(14, 16, 23))
                setPadding(dp(13), dp(8), dp(13), dp(8))
                background = rounded(if (currentlyLive) liveRose else gold, 16)
                setOnClickListener {
                    if (currentlyLive) {
                        confirmEndLive()
                    } else {
                        runCatching {
                            startActivity(
                                Intent(this@FloatingMonitorService, MainActivity::class.java)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                    .putExtra(MainActivity.EXTRA_OPEN_TAB, "Studio")
                                    .putExtra(MainActivity.EXTRA_START_LIVE, true)
                            )
                        }.onFailure { error ->
                            Toast.makeText(this@FloatingMonitorService, "Gagal membuka alur LIVE: ${error.message ?: "error"}", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            })
            controlsBody.addView(liveCard, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) })

            controlsBody.addView(sectionTitle(if (english) "QUICK AUDIO MIXER" else "MIXER AUDIO CEPAT"))
            val mixerCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10), dp(6), dp(10), dp(6))
                background = roundedBorder(cardBg, hairline, 14)
            }
            addAudioControl(mixerCard, if (english) "Microphone" else "Mikrofon", "microphone", LiveBroadcastService.KEY_MIC_VOLUME)
            addMicStatusLine(mixerCard, "quick_mic_status", english)
            addAudioControl(mixerCard, if (english) "Game / internal audio" else "Audio game / internal", "game", LiveBroadcastService.KEY_GAME_VOLUME)
            addAudioControl(mixerCard, if (english) "LIVE music" else "Musik LIVE", "music_live", LiveBroadcastService.KEY_MUSIC_LIVE_VOLUME)
            controlsBody.addView(mixerCard, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) })

            controlsBody.addView(sectionTitle(if (english) "MUSIC PLAYER" else "PEMUTAR MUSIK"))
            val playbackPrefs = getSharedPreferences("geozen_music_playback", Context.MODE_PRIVATE)
            val remotePrefs = getSharedPreferences("geozen_remote_queue", Context.MODE_PRIVATE)
            val musicCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10), dp(9), dp(10), dp(9))
                background = roundedBorder(cardBg, hairline, 14)
            }
            val nowPlaying = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val artworkTile = TextView(this).apply {
                text = "♫"
                textSize = 20f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(Color.rgb(254, 44, 85), Color.rgb(65, 84, 128))
                ).apply { cornerRadius = dp(10).toFloat() }
            }
            nowPlaying.addView(artworkTile, LinearLayout.LayoutParams(dp(40), dp(40)).apply {
                marginEnd = dp(9)
            })
            val trackInfo = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val nowPlayingTitle = TextView(this).apply {
                textSize = 11.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                maxLines = 1
                includeFontPadding = false
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            val nowPlayingDetails = TextView(this).apply {
                textSize = 8.5f
                setTextColor(muted)
                setPadding(0, dp(2), 0, 0)
                maxLines = 1
                includeFontPadding = false
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            trackInfo.addView(nowPlayingTitle)
            trackInfo.addView(nowPlayingDetails)
            nowPlaying.addView(trackInfo, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            musicCard.addView(nowPlaying, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) })

            fun issueLocalSongCommand(action: String) {
                val commandPrefs = getSharedPreferences("geozen_song_commands", Context.MODE_PRIVATE)
                val issuedAt = maxOf(System.currentTimeMillis(), commandPrefs.getLong("issued_at", 0L) + 1L)
                commandPrefs.edit().putString("action", action).putLong("issued_at", issuedAt).apply()
            }
            fun quickAction(label: String, isPrimary: Boolean = false, action: () -> Unit) = TextView(this).apply {
                text = label
                textSize = 9.5f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(if (isPrimary) Color.rgb(14, 16, 23) else Color.WHITE)
                background = if (isPrimary) rounded(gold, 12) else roundedBorder(pillBg, hairline, 12)
                setPadding(dp(5), dp(6), dp(5), dp(6))
                minHeight = dp(32)
                setOnClickListener { action() }
            }
            val musicControls = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            val previousButton = quickAction("⏮") {
                issueLocalSongCommand("previous")
                Toast.makeText(this@FloatingMonitorService, "Perintah lagu sebelumnya diteruskan.", Toast.LENGTH_SHORT).show()
            }
            val playPauseButton = quickAction("PUTAR", isPrimary = true) { }
            playPauseButton.setOnClickListener {
                val currentPlaying = playbackPrefs.getBoolean("playing", false)
                val currentTitle = playbackPrefs.getString("title", "").orEmpty()
                if (currentTitle.isNotBlank()) issueLocalSongCommand(if (currentPlaying) "pause" else "resume")
            }
            val nextButton = quickAction("⏭") {
                val currentRemoteTrack = runCatching {
                    JSONObject(remotePrefs.getString("snapshot", "{}") ?: "{}")
                        .optJSONObject("current")?.optString("trackId").orEmpty().isNotBlank()
                }.getOrDefault(false)
                if (currentRemoteTrack) {
                    startService(
                        Intent(this@FloatingMonitorService, FloatingMonitorService::class.java)
                            .setAction(ACTION_HOST_SKIP)
                    )
                } else {
                    issueLocalSongCommand("skip")
                }
            }
            musicControls.addView(previousButton, LinearLayout.LayoutParams(0, dp(32), 1f).apply { marginEnd = dp(5) })
            musicControls.addView(playPauseButton, LinearLayout.LayoutParams(0, dp(32), 1.4f).apply { marginEnd = dp(5) })
            musicControls.addView(nextButton, LinearLayout.LayoutParams(0, dp(32), 1f))
            musicCard.addView(musicControls, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            controlsBody.addView(musicCard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

            fun updateQuickPlayer() {
                val title = playbackPrefs.getString("title", "").orEmpty()
                val artist = playbackPrefs.getString("artist", "").orEmpty()
                val currentPlaying = playbackPrefs.getBoolean("playing", false)
                nowPlayingTitle.text = title.ifBlank { if (english) "No active track" else "Belum ada lagu aktif" }
                nowPlayingDetails.text = if (title.isBlank()) {
                    if (english) "Select a track or wait for LIVE request." else "Pilih lagu atau tunggu request LIVE."
                } else {
                    artist.ifBlank { if (english) "Unknown artist" else "Artis tidak diketahui" } +
                        if (currentPlaying) (if (english) " · PLAYING" else " · DIPUTAR") else (if (english) " · PAUSED" else " · DIJEDA")
                }
                playPauseButton.text = if (currentPlaying) (if (english) "PAUSE" else "JEDA") else (if (english) "PLAY" else "PUTAR")
                playPauseButton.alpha = if (title.isBlank()) .45f else 1f
                previousButton.alpha = if (title.isBlank()) .45f else 1f
                nextButton.alpha = if (title.isBlank()) .45f else 1f
            }
            updateQuickPlayer()
            val sync = object : Runnable {
                override fun run() {
                    if (!expanded || activeSubpage != null || monitorPanelTab != "controls") return
                    audioMixerSync.values.toList().forEach { runCatching { it() } }
                    updateQuickPlayer()
                    mainHandler.postDelayed(this, 500L)
                }
            }
            monitorRefreshTask = sync
            sync.run()

            val controlsScroll = ScrollView(this).apply {
                isFillViewport = false
                isVerticalScrollBarEnabled = false
                addView(controlsBody, ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ))
            }
            p.addView(controlsScroll, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ).apply { bottomMargin = dp(5) })
        }

        // Sleek floating bottom dock bar: Viewer, Likes, Mixer, Queue, Monitor + compact resize grip
        val dockRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(2), dp(2), dp(2), dp(2))
            background = roundedBorder(Color.rgb(22, 26, 36), hairline, 14)
        }
        bottom.addView(metricControl("👁", compactNumber(viewerCount.toLong()), "VIEW", cyan) { showViewerDetails() }, bottomCell())
        bottom.addView(metricControl("♥", compactNumber(likeTotal), "LIKE", liveRose) { showLikesDetails() }, bottomCell())
        bottom.addView(iconControl("≋", "MIXER", gold) { showAudioMixer() }, bottomCell())
        bottom.addView(iconControl("♫", "QUEUE", Color.rgb(192, 132, 252)) { showQueuePage() }, bottomCell())
        bottom.addView(iconControl("◉", "STATS", emerald) { showMonitorDashboard() }, bottomCell())
        dockRow.addView(bottom, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(5)
        })

        val resizeGrip = TextView(this).apply {
            text = "↘"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(gold)
            contentDescription = if (english) "Resize panel" else "Ubah ukuran panel"
            background = roundedBorder(pillBg, hairline, 12)
            minimumWidth = dp(34)
            minimumHeight = dp(38)
            isClickable = true
            setOnTouchListener(object : View.OnTouchListener {
                var downX = 0f
                var downY = 0f
                var startWidth = 0
                var startHeight = 0
                override fun onTouch(v: View, event: MotionEvent): Boolean {
                    val lp = panelParams ?: return false
                    when (event.action) {
                        MotionEvent.ACTION_DOWN -> {
                            downX = event.rawX; downY = event.rawY; startWidth = lp.width; startHeight = lp.height
                            return true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val maxWidth = (resources.displayMetrics.widthPixels - lp.x - dp(8)).coerceAtLeast(dp(280))
                            val maxHeight = (resources.displayMetrics.heightPixels - lp.y - dp(8)).coerceAtLeast(dp(260))
                            lp.width = (startWidth + (event.rawX - downX).toInt()).coerceIn(dp(280), maxWidth)
                            lp.height = (startHeight + (event.rawY - downY).toInt()).coerceIn(dp(260), maxHeight)
                            uiPrefs.edit().putInt("master_width_dp", (lp.width / resources.displayMetrics.density).toInt())
                                .putInt("master_height_dp", (lp.height / resources.displayMetrics.density).toInt()).apply()
                            panel?.let { view -> runCatching { windowManager.updateViewLayout(view, lp) } }
                            return true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> return true
                    }
                    return true
                }
            })
        }
        dockRow.addView(resizeGrip, LinearLayout.LayoutParams(dp(34), dp(42)))
        p.addView(dockRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
    }

    private fun bottomCell() = LinearLayout.LayoutParams(
        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
    )

    private fun metricControl(symbol: String, value: String, label: String, color: Int, action: () -> Unit): LinearLayout =
        LinearLayout(this).apply {
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(2), dp(4), dp(2), dp(4))
            addView(TextView(this@FloatingMonitorService).apply {
                text = "$symbol $value"
                textSize = 9.5f
                gravity = Gravity.CENTER
                includeFontPadding = false
                setTextColor(color)
                typeface = Typeface.DEFAULT_BOLD
            })
            addView(TextView(this@FloatingMonitorService).apply {
                text = label
                textSize = 7f
                letterSpacing = 0.05f
                gravity = Gravity.CENTER
                includeFontPadding = false
                setTextColor(Color.rgb(152, 162, 179))
                setPadding(0, dp(2), 0, 0)
            })
        }

    private fun navigateBack(): Boolean {
        if (!expanded) return false
        if (activeSubpage != null) {
            activeSubpage = null
            monitorRefreshTask?.let(mainHandler::removeCallbacks)
            monitorRefreshTask = null
            refreshPanel()
            panel?.requestFocus()
            return true
        }
        hidePanel()
        return true
    }

    private fun openSubpage(page: String, title: String, build: (LinearLayout) -> Unit) {
        val root = panelContent ?: return
        try {
            activeSubpage = page
            monitorRefreshTask?.let(mainHandler::removeCallbacks)
            monitorRefreshTask = null
            root.removeAllViews()
            val hairline = Color.argb(34, 255, 255, 255)
            val pillBg = Color.rgb(32, 37, 50)
            val header = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(2), 0, dp(6))
            }
            header.addView(TextView(this).apply {
                text = "‹"
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                contentDescription = "Kembali ke panel utama"
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(pillBg)
                    setStroke(dp(1), hairline)
                }
                setOnClickListener { navigateBack() }
            }, LinearLayout.LayoutParams(dp(30), dp(30)))
            val titleHandle = TextView(this).apply {
                text = title
                textSize = 11.5f
                letterSpacing = 0.05f
                typeface = Typeface.create("sans-serif", Typeface.BOLD)
                setTextColor(Color.WHITE)
                setPadding(dp(10), dp(6), 0, dp(6))
                isClickable = true
                contentDescription = if (getSharedPreferences("geozen_setup", Context.MODE_PRIVATE).getString("language", "id") == "en") "Drag panel" else "Geser panel"
                setOnTouchListener(object : View.OnTouchListener {
                    var downX = 0f
                    var downY = 0f
                    var startX = 0
                    var startY = 0
                    override fun onTouch(v: View, event: MotionEvent): Boolean {
                        val lp = panelParams ?: return false
                        when (event.action) {
                            MotionEvent.ACTION_DOWN -> {
                                downX = event.rawX
                                downY = event.rawY
                                startX = lp.x
                                startY = lp.y
                                return true
                            }
                            MotionEvent.ACTION_MOVE -> {
                                val maxX = (resources.displayMetrics.widthPixels - lp.width).coerceAtLeast(0)
                                val maxY = (resources.displayMetrics.heightPixels - lp.height - dp(8)).coerceAtLeast(dp(8))
                                lp.x = (startX + (event.rawX - downX).toInt()).coerceIn(0, maxX)
                                lp.y = (startY + (event.rawY - downY).toInt()).coerceIn(dp(8), maxY)
                                panel?.let { view -> if (panelAttached) runCatching { windowManager.updateViewLayout(view, lp) } }
                                return true
                            }
                            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                uiPrefs.edit().putInt("master_panel_x_px", lp.x).putInt("master_panel_y_px", lp.y).apply()
                                return true
                            }
                        }
                        return true
                    }
                })
            }
            header.addView(titleHandle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            header.addView(TextView(this).apply {
                text = "×"
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(Color.rgb(152, 162, 179))
                contentDescription = "Tutup panel"
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(pillBg)
                    setStroke(dp(1), hairline)
                }
                setOnClickListener { navigateBack() }
            }, LinearLayout.LayoutParams(dp(30), dp(30)))
            root.addView(header)
            addDivider(root, Color.argb(28, 255, 255, 255))
            val scroll = ScrollView(this)
            val body = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(8), dp(8), dp(8), dp(12))
            }
            build(body)
            scroll.addView(body)
            root.addView(scroll, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ))
            val resizeGrip = TextView(this).apply {
                text = "↘"
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(Color.rgb(226, 190, 111))
                background = roundedBorder(pillBg, hairline, 12)
                contentDescription = if (getSharedPreferences("geozen_setup", Context.MODE_PRIVATE).getString("language", "id") == "en") "Resize panel" else "Ubah ukuran panel"
                minimumWidth = dp(38)
                minimumHeight = dp(28)
                setOnTouchListener(object : View.OnTouchListener {
                    var downX = 0f
                    var downY = 0f
                    var startWidth = 0
                    var startHeight = 0
                    override fun onTouch(v: View, event: MotionEvent): Boolean {
                        val lp = panelParams ?: return false
                        when (event.action) {
                            MotionEvent.ACTION_DOWN -> {
                                downX = event.rawX
                                downY = event.rawY
                                startWidth = lp.width
                                startHeight = lp.height
                                return true
                            }
                            MotionEvent.ACTION_MOVE -> {
                                val maxWidth = (resources.displayMetrics.widthPixels - lp.x - dp(8)).coerceAtLeast(dp(280))
                                val maxHeight = (resources.displayMetrics.heightPixels - lp.y - dp(8)).coerceAtLeast(dp(260))
                                lp.width = (startWidth + (event.rawX - downX).toInt()).coerceIn(dp(280), maxWidth)
                                lp.height = (startHeight + (event.rawY - downY).toInt()).coerceIn(dp(260), maxHeight)
                                uiPrefs.edit()
                                    .putInt("master_width_dp", (lp.width / resources.displayMetrics.density).toInt())
                                    .putInt("master_height_dp", (lp.height / resources.displayMetrics.density).toInt())
                                    .apply()
                                panel?.let { view -> if (panelAttached) runCatching { windowManager.updateViewLayout(view, lp) } }
                                return true
                            }
                            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> return true
                        }
                        return true
                    }
                })
            }
            root.addView(resizeGrip, LinearLayout.LayoutParams(dp(44), dp(28)).apply {
                gravity = Gravity.END
                topMargin = dp(4)
            })
            root.isFocusableInTouchMode = true
            root.requestFocus()
        } catch (error: Exception) {
            android.util.Log.e("FloatingMonitorService", "Failed to open monitor subpage: $page", error)
            monitorRefreshTask?.let(mainHandler::removeCallbacks)
            monitorRefreshTask = null
            activeSubpage = null
            audioMixerSync.clear()
            latestEvent = "Panel $title gagal dibuka: ${error.message ?: error.javaClass.simpleName}"
            // Restore the monitor dashboard rather than allowing a subpage UI error
            // to take down the foreground service or leave the panel empty.
            runCatching { refreshPanel() }
            Toast.makeText(
                this,
                "GEOZEN: panel $title gagal dibuka. Monitor dipulihkan.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun showViewerDetails() {
        openSubpage("viewer", "VIEWER") { body ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(12), dp(12), dp(12))
                background = roundedBorder(Color.argb(228, 22, 26, 36), Color.argb(34, 255, 255, 255), 14)
            }
            card.addView(TextView(this).apply {
                text = "PENONTON SAAT INI"
                textSize = 9f; letterSpacing = 0.08f; typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.rgb(37, 244, 238))
            })
            card.addView(TextView(this).apply {
                text = compactNumber(viewerCount.toLong())
                textSize = 32f; typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE); setPadding(0, dp(2), 0, dp(4))
            })
            card.addView(TextView(this).apply {
                text = "Daftar lengkap semua penonton tidak disediakan relay. Di bawah ini akun yang baru bergabung."
                textSize = 9.5f; setTextColor(Color.rgb(152, 162, 179))
            })
            body.addView(card, matchWrap())
            body.addView(sectionTitle("BARU BERGABUNG"))
            if (recentJoiners.isEmpty()) {
                body.addView(TextView(this).apply { text = "Belum ada event bergabung."; setTextColor(Color.rgb(152, 162, 179)); textSize = 10.5f; setPadding(dp(4), dp(4), dp(4), dp(4)) })
            } else recentJoiners.toList().asReversed().forEachIndexed { index, name ->
                body.addView(TextView(this).apply {
                    text = "${index + 1}. $name"; textSize = 11f
                    setTextColor(Color.WHITE); setPadding(dp(10), dp(7), dp(10), dp(7))
                    background = roundedBorder(Color.argb(210, 22, 26, 36), Color.argb(24, 255, 255, 255), 10)
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(4) })
            }
        }
    }

    private fun showLikesDetails() {
        openSubpage("likes", "LIKES & TOP LIKERS") { body ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(12), dp(12), dp(12))
                background = roundedBorder(Color.argb(228, 22, 26, 36), Color.argb(34, 255, 255, 255), 14)
            }
            card.addView(TextView(this).apply {
                text = "TOTAL LIKES"; textSize = 9f; letterSpacing = 0.08f; typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.rgb(254, 44, 85))
            })
            card.addView(TextView(this).apply {
                text = compactNumber(likeTotal); textSize = 32f
                typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE)
            })
            body.addView(card, matchWrap())
            body.addView(sectionTitle("TOP LIKERS · SESI RELAY INI"))
            if (topLikers.isEmpty()) body.addView(TextView(this).apply {
                text = "Belum ada data kontribusi like per akun."
                textSize = 10.5f; setTextColor(Color.rgb(152, 162, 179)); setPadding(dp(4), dp(4), dp(4), dp(4))
            }) else topLikers.entries.sortedByDescending { it.value }.take(20).forEachIndexed { index, entry ->
                body.addView(TextView(this).apply {
                    text = "${index + 1}. ${entry.key}  ·  ${compactNumber(entry.value)} likes"
                    textSize = 11f; setTextColor(Color.WHITE); setPadding(dp(10), dp(7), dp(10), dp(7))
                    background = roundedBorder(Color.argb(210, 22, 26, 36), Color.argb(24, 255, 255, 255), 10)
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(4) })
            }
        }
    }

    private fun iconControl(symbol: String, label: String, color: Int, action: () -> Unit): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            setPadding(dp(2), dp(4), dp(2), dp(4))
            addView(TextView(this@FloatingMonitorService).apply {
                text = symbol; textSize = 13f; gravity = Gravity.CENTER; includeFontPadding = false; setTextColor(color)
            })
            addView(TextView(this@FloatingMonitorService).apply {
                text = label; textSize = 7f; letterSpacing = 0.05f; gravity = Gravity.CENTER; includeFontPadding = false
                setTextColor(Color.rgb(152, 162, 179))
                setPadding(0, dp(2), 0, 0)
            })
            setOnClickListener {
                action()
                animate().scaleX(0.92f).scaleY(0.92f).setDuration(75).withEndAction {
                    animate().scaleX(1f).scaleY(1f).setDuration(100).start()
                }.start()
            }
        }

    private fun copyToClipboard(value: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("GEOZEN LIVE comment", value))
        Toast.makeText(this, "Komentar disalin", Toast.LENGTH_SHORT).show()
    }

    private fun showAudioMixer() {
        audioMixerSync.clear()
        openSubpage("mixer", "AUDIO MIXER") { body ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(11), dp(8), dp(11), dp(8))
                background = roundedBorder(Color.argb(228, 22, 26, 36), Color.argb(34, 255, 255, 255), 14)
            }
            addAudioControl(card, "Mikrofon", "microphone", LiveBroadcastService.KEY_MIC_VOLUME)
            addMicStatusLine(card, "subpage_mic_status", english = false)
            addAudioControl(card, "Game / Audio internal", "game", LiveBroadcastService.KEY_GAME_VOLUME)
            addAudioControl(card, "Musik LIVE", "music_live", LiveBroadcastService.KEY_MUSIC_LIVE_VOLUME)
            addAudioControl(card, "Musik monitor / headphone", "music_monitor", LiveBroadcastService.KEY_MUSIC_VOLUME)
            body.addView(card, matchWrap())
            body.addView(TextView(this).apply {
                text = "Mixer monitor dan tab Pengaturan memakai preferensi yang sama. Status mic di atas memberi tahu jika sistem Android membisukan mic saat voice chat game aktif."
                textSize = 9.5f; setTextColor(Color.rgb(152, 162, 179)); setPadding(dp(4), dp(6), dp(4), 0)
            })
            val sync = object : Runnable {
                override fun run() {
                    if (!expanded || activeSubpage != "mixer") return
                    audioMixerSync.values.toList().forEach { runCatching { it() } }
                    mainHandler.postDelayed(this, 500L)
                }
            }
            monitorRefreshTask = sync
            sync.run()
        }
    }

    private fun showQueuePage() {
        audioMixerSync.clear()
        openSubpage("queue", "MUSIC PLAYER · QUEUE") { body ->
            val remotePrefs = getSharedPreferences("geozen_remote_queue", Context.MODE_PRIVATE)
            val playbackPrefs = getSharedPreferences("geozen_music_playback", Context.MODE_PRIVATE)
            val nowPlayingLabel = TextView(this).apply {
                textSize = 13f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE)
                setPadding(0, dp(5), 0, dp(4))
            }
            val playbackStateLabel = TextView(this).apply {
                textSize = 10f; setTextColor(Color.rgb(166, 174, 188)); setPadding(0, 0, 0, dp(12))
            }
            val queueTitle = TextView(this).apply {
                textSize = 10f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.rgb(174, 132, 245))
                setPadding(0, 0, 0, dp(6))
            }
            val queueList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val playbackToggle = TextView(this).apply {
                textSize = 10f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
                setTextColor(Color.WHITE); background = rounded(Color.rgb(45, 54, 70), dp(8))
                setPadding(dp(10), dp(9), dp(10), dp(9))
            }
            body.addView(sectionTitle("NOW PLAYING · PEMUTAR AKTUAL"))
            body.addView(nowPlayingLabel)
            body.addView(playbackStateLabel)
            body.addView(sectionTitle("VOLUME SONG REQUEST"))
            addAudioControl(body, "Volume musik ke siaran LIVE", "music_live", LiveBroadcastService.KEY_MUSIC_LIVE_VOLUME)
            addAudioControl(body, "Volume musik di perangkat", "music_monitor", LiveBroadcastService.KEY_MUSIC_VOLUME)
            body.addView(TextView(this).apply {
                text = "Volume siaran mengatur musik yang didengar penonton; volume perangkat mengatur pemutaran lokal."
                textSize = 9f; setTextColor(Color.rgb(166, 174, 188)); setPadding(0, 0, 0, dp(8))
            })
            body.addView(queueTitle)
            body.addView(queueList)
            var lastQueueUpdatedAt = Long.MIN_VALUE
            fun renderQueue() {
                val snapshot = runCatching {
                    JSONObject(remotePrefs.getString("snapshot", "{}") ?: "{}")
                }.getOrDefault(JSONObject())
                val current = snapshot.optJSONObject("current")
                val title = playbackPrefs.getString("title", "").orEmpty().ifBlank { current?.optString("title", "").orEmpty() }
                val artist = playbackPrefs.getString("artist", "").orEmpty().ifBlank { current?.optString("artist", "").orEmpty() }
                val playing = playbackPrefs.getBoolean("playing", false)
                val position = playbackPrefs.getLong("position_ms", 0L).coerceAtLeast(0L) / 1000L
                val duration = playbackPrefs.getLong("duration_ms", 0L).coerceAtLeast(0L) / 1000L
                fun clock(seconds: Long): String = String.format(java.util.Locale.US, "%02d:%02d", seconds / 60, seconds % 60)
                nowPlayingLabel.text = if (title.isBlank()) "Belum ada lagu yang diputar" else "$title\n$artist"
                playbackStateLabel.text = when {
                    title.isBlank() -> "PLAYER IDLE"
                    playing -> "● PLAYING  ·  ${clock(position)} / ${if (duration > 0L) clock(duration) else "--:--"}"
                    else -> "Ⅱ PAUSED  ·  ${clock(position)} / ${if (duration > 0L) clock(duration) else "--:--"}"
                }
                playbackToggle.text = if (playing) "Ⅱ  PAUSE MUSIC" else "▶  RESUME MUSIC"
                playbackToggle.alpha = if (title.isBlank()) 0.45f else 1f
                val updatedAt = remotePrefs.getLong("updated_at", 0L)
                if (updatedAt != lastQueueUpdatedAt) {
                    lastQueueUpdatedAt = updatedAt
                    val queue = snapshot.optJSONArray("queue") ?: JSONArray()
                    queueTitle.text = "UP NEXT · ${queue.length()} lagu di relay"
                    queueList.removeAllViews()
                    if (queue.length() == 0) {
                        queueList.addView(TextView(this).apply {
                            text = "Belum ada request di antrean relay."
                            textSize = 11f; setTextColor(Color.rgb(166, 174, 188)); setPadding(0, dp(4), 0, dp(10))
                        })
                    } else {
                        for (index in 0 until minOf(queue.length(), 20)) {
                            val item = queue.optJSONObject(index) ?: continue
                            queueList.addView(TextView(this).apply {
                                text = "${index + 1}. ${item.optString("title", "Unknown track")}\n   ${item.optString("artist", "Unknown artist")} • request ${item.optString("requester", "viewer")}"
                                textSize = 11f; setTextColor(Color.WHITE); setPadding(dp(5), dp(7), dp(5), dp(7))
                            })
                        }
                    }
                }
            }
            renderQueue()
            val controls = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            fun actionButton(label: String, action: String) = TextView(this).apply {
                text = label; textSize = 11f; typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER; setTextColor(Color.WHITE)
                background = rounded(Color.rgb(45, 54, 70), dp(8))
                setPadding(dp(12), dp(9), dp(12), dp(9))
                setOnClickListener {
                    if (relayConnected) {
                        sendRelayCommand(action)
                        latestEvent = if (action == "host_skip") "Perintah next dikirim ke antrean LIVE." else "Perintah clear dikirim ke antrean LIVE."
                        showQueuePage()
                    } else {
                        Toast.makeText(this@FloatingMonitorService, "Relay belum tersambung.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            playbackToggle.setOnClickListener {
                if (playbackPrefs.getString("title", "").isNullOrBlank()) {
                    Toast.makeText(this@FloatingMonitorService, "Belum ada lagu yang sedang diputar.", Toast.LENGTH_SHORT).show()
                } else {
                    val commandPrefs = getSharedPreferences("geozen_song_commands", Context.MODE_PRIVATE)
                    val currentlyPlaying = playbackPrefs.getBoolean("playing", false)
                    val action = if (currentlyPlaying) "pause" else "resume"
                    val issuedAt = maxOf(System.currentTimeMillis(), commandPrefs.getLong("issued_at", 0L) + 1L)
                    commandPrefs.edit().putString("action", action).putLong("issued_at", issuedAt).apply()
                    Toast.makeText(this@FloatingMonitorService, if (currentlyPlaying) "Perintah jeda musik diteruskan." else "Perintah lanjut musik diteruskan.", Toast.LENGTH_SHORT).show()
                }
            }
            body.addView(playbackToggle, matchWrap())
            controls.addView(actionButton("NEXT", "host_skip"), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            controls.addView(actionButton("CLEAR QUEUE", "host_clear"), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(8) })
            body.addView(controls)
            body.addView(TextView(this).apply {
                text = "Status judul dan play/pause dibaca dari pemutar GEOZEN; daftar UP NEXT dibaca dari relay. Data diperbarui otomatis."
                textSize = 10f; setTextColor(Color.rgb(166, 174, 188)); setPadding(0, dp(10), 0, 0)
            })
            val refresh = object : Runnable {
                override fun run() {
                    if (!expanded || activeSubpage != "queue") return
                    renderQueue()
                    audioMixerSync.values.toList().forEach { it() }
                    mainHandler.postDelayed(this, 500L)
                }
            }
            monitorRefreshTask = refresh
            refresh.run()
        }
    }
    private fun maximizePanel() {
        val lp = panelParams ?: return
        val screenWidth = resources.displayMetrics.widthPixels
        val screenHeight = resources.displayMetrics.heightPixels
        lp.width = (screenWidth - dp(16)).coerceAtLeast(dp(280))
        lp.height = (screenHeight - dp(16)).coerceAtLeast(dp(260))
        lp.x = 0
        lp.y = dp(8)
        uiPrefs.edit()
            .putInt("master_width_dp", (lp.width / resources.displayMetrics.density).toInt().coerceIn(280, 520))
            .putInt("master_height_dp", (lp.height / resources.displayMetrics.density).toInt().coerceIn(320, 720))
            .apply()
        panel?.let { view -> if (panelAttached) runCatching { windowManager.updateViewLayout(view, lp) } }
    }
    private fun showPauseNotice() {
        openSubpage("pause-unavailable", "JEDA LIVE") { body ->
            body.addView(TextView(this).apply {
                text = "Engine RTMP GEOZEN belum menyediakan pause/resume. Memutus lalu menyambungkan ulang berisiko mengakhiri sesi TikTok, jadi tombol ini tidak berpura-pura menjeda LIVE. Untuk jeda sementara, mute kanal audio dari Mixer; video tetap berjalan."
                textSize = 12f
                setTextColor(Color.LTGRAY)
                setPadding(0, dp(8), 0, dp(12))
            })
            body.addView(subpageActionButton("Mengerti") { navigateBack() }, matchWrap())
        }
    }

    private fun confirmEndLive() {
        val status = prefs.getString(LiveBroadcastService.KEY_STATUS, "offline") ?: "offline"
        if (!status.equals("live", true) && !status.equals("connecting", true)) {
            Toast.makeText(this, "Tidak ada sesi LIVE aktif.", Toast.LENGTH_SHORT).show()
            return
        }
        openSubpage("confirm-end-live", "AKHIRI LIVE?") { body ->
            body.addView(TextView(this).apply {
                text = "Siaran akan dihentikan dan koneksi output akan diputus."
                textSize = 12f
                setTextColor(Color.LTGRAY)
                setPadding(0, dp(8), 0, dp(12))
            })
            body.addView(subpageActionButton("Batal") { navigateBack() }, matchWrap())
            body.addView(subpageActionButton("Akhiri LIVE", Color.rgb(235, 98, 98)) {
                runCatching {
                    startService(Intent(this, LiveBroadcastService::class.java).setAction(LiveBroadcastService.ACTION_STOP))
                }.onSuccess {
                    Toast.makeText(this, "Perintah akhiri LIVE dikirim.", Toast.LENGTH_SHORT).show()
                    navigateBack()
                }.onFailure { error ->
                    Toast.makeText(this, "Gagal mengakhiri LIVE: " + (error.message ?: "error"), Toast.LENGTH_LONG).show()
                }
            }, matchWrap())
        }
    }
    private fun showMonitorDashboard() {
        openSubpage("monitor", "LIVE TECHNICAL MONITOR") { body ->
            val cardBg = Color.argb(228, 22, 26, 36)
            val hairline = Color.argb(34, 255, 255, 255)
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(11), dp(8), dp(11), dp(8))
                background = roundedBorder(cardBg, hairline, 14)
            }
            fun metric(): TextView = TextView(this).apply {
                textSize = 10.5f; setTextColor(Color.WHITE); setPadding(0, dp(5), 0, dp(5))
                card.addView(this)
            }
            val statusView = metric()
            val durationView = metric()
            val bitrateView = metric()
            val relayView = metric()
            val listenerView = metric()
            val viewerView = metric()
            val likesView = metric()
            body.addView(card, matchWrap())

            val warningCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(11), dp(9), dp(11), dp(9))
                background = roundedBorder(Color.argb(42, 245, 166, 35), Color.argb(110, 245, 166, 35), 12)
            }
            val warningView = TextView(this).apply {
                textSize = 10f; setTextColor(Color.rgb(255, 210, 122))
            }
            warningCard.addView(warningView)
            body.addView(warningCard, matchWrap())

            val eventView = TextView(this).apply {
                textSize = 10f; setTextColor(Color.rgb(152, 162, 179))
                setPadding(dp(4), dp(4), dp(4), dp(4))
            }
            body.addView(eventView)

            val refresh = object : Runnable {
                override fun run() {
                    if (!expanded || activeSubpage != "monitor") return
                    val state = prefs.getString(LiveBroadcastService.KEY_STATUS, "offline") ?: "offline"
                    val message = prefs.getString(LiveBroadcastService.KEY_MESSAGE, "Belum ada sesi siaran.") ?: ""
                    val startedAt = prefs.getLong(LiveBroadcastService.KEY_STARTED_AT, 0L)
                    val elapsed = if (state.equals("live", true) && startedAt > 0L)
                        ((System.currentTimeMillis() - startedAt) / 1000L).coerceAtLeast(0L) else 0L
                    val duration = String.format(java.util.Locale.US, "%02d:%02d:%02d", elapsed / 3600, (elapsed % 3600) / 60, elapsed % 60)
                    val bitrate = prefs.getLong(LiveBroadcastService.KEY_BITRATE, 0L)
                    val bitrateText = if (bitrate > 0L) String.format(java.util.Locale.US, "%.2f Mbps", bitrate / 1_000_000.0) else "Belum tersedia"
                    val relayIsConnected = this@FloatingMonitorService.relayConnected
                    statusView.text = "Status siaran: ${state.uppercase(java.util.Locale.ROOT)} · $message"
                    durationView.text = "Durasi LIVE: $duration"
                    bitrateView.text = "Bitrate encoder: $bitrateText"
                    relayView.text = "Event relay: ${if (relayIsConnected) "TERHUBUNG" else "TERPUTUS"}"
                    relayView.setTextColor(if (relayIsConnected) Color.rgb(74, 217, 145) else Color.rgb(254, 44, 85))
                    listenerView.text = "TikTok Listener: $backendListenerState"
                    viewerView.text = "Penonton (snapshot): $viewerCount"
                    likesView.text = "Total likes: ${compactNumber(likeTotal)}"
                    val warnings = mutableListOf<String>()
                    if (!state.equals("live", true)) warnings.add("Output siaran belum berstatus LIVE.")
                    if (!relayIsConnected) warnings.add("Event relay belum tersambung.")
                    if (backendListenerState == "account_unlinked") warnings.add("Akun TikTok belum ditautkan ke relay.")
                    if (backendListenerState == "error" || backendListenerState == "disabled") warnings.add("TikTok Listener berstatus $backendListenerState.")
                    warningView.text = if (warnings.isEmpty()) "✓ Tidak ada peringatan terdeteksi." else "Peringatan:\n• " + warnings.joinToString("\n• ")
                    eventView.text = "Aktivitas terakhir: $latestEvent"
                    mainHandler.postDelayed(this, 1000L)
                }
            }
            refresh.run()
            monitorRefreshTask = refresh
        }
    }

    private fun rounded(color: Int, radius: Int): GradientDrawable =
        GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }

    private fun roundedBorder(color: Int, strokeColor: Int, radius: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), strokeColor)
        }

    private fun subpageActionButton(label: String, color: Int = Color.rgb(224, 177, 90), action: () -> Unit) =
        TextView(this).apply {
            text = label
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(if (Color.red(color) > 190 && Color.green(color) < 120) Color.WHITE else Color.rgb(14, 16, 23))
            setPadding(dp(12), dp(11), dp(12), dp(11))
            background = rounded(color, 14)
            setOnClickListener { action() }
        }

    private fun matchWrap() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = dp(7) }

    private fun weightCell() = LinearLayout.LayoutParams(
        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
    ).apply { marginEnd = dp(5); bottomMargin = dp(5) }

    private fun sectionTitle(value: String) = TextView(this).apply {
        text = value; textSize = 9f; letterSpacing = 0.12f
        setTextColor(Color.rgb(226, 190, 111))
        typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(4), 0, dp(3))
    }

    private fun labelInto(parent: LinearLayout, value: String, size: Float, color: Int, bold: Boolean, top: Int) {
        parent.addView(TextView(this).apply {
            text = value; textSize = size; setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            setPadding(0, top, 0, dp(2))
        })
    }

    private fun statTile(caption: String, initialValue: String): LinearLayout {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(9), dp(6), dp(9))
            background = rounded(Color.rgb(34, 40, 52), 11)
        }
        tile.addView(TextView(this).apply {
            text = caption; textSize = 8f; letterSpacing = 0.08f
            setTextColor(Color.rgb(166, 174, 188))
        })
        tile.addView(TextView(this).apply {
            text = initialValue; textSize = 17f
            setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
            tag = "metric_value"
        })
        return tile
    }

    private fun updateTile(tile: LinearLayout?, value: String) {
        val valueView = tile?.getChildAt(1) as? TextView ?: return
        valueView.text = value
    }

    private fun addDivider(parent: LinearLayout, color: Int) {
        parent.addView(View(this).apply { setBackgroundColor(color) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply {
                topMargin = dp(5); bottomMargin = dp(5)
            })
    }

    private fun actionText(value: String, color: Int, action: () -> Unit) = TextView(this).apply {
        text = value
        textSize = 15f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        minWidth = dp(40)
        minHeight = dp(36)
        setTextColor(color)
        setPadding(dp(6), dp(6), dp(6), dp(6))
        contentDescription = when (value) {
            "‹" -> "Kembali ke panel utama"
            "×" -> "Tutup panel"
            else -> value
        }
        isClickable = true
        isFocusable = true
        setOnClickListener { action() }
    }

    private fun compactNumber(value: Long): String = when {
        value >= 1_000_000 -> String.format(java.util.Locale.US, "%.1fM", value / 1_000_000.0)
        value >= 1_000 -> String.format(java.util.Locale.US, "%.1fK", value / 1_000.0)
        else -> value.toString()
    }

    private fun addAudioControl(parent: LinearLayout, title: String, target: String, preferenceKey: String) {
        val gold = Color.rgb(226, 190, 111)
        val liveRose = Color.rgb(254, 44, 85)
        val accentTint = if (target == "music_live") Color.rgb(192, 132, 252) else gold
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(3), 0, dp(3))
        }
        val defaultLevel = when (target) {
            "music_monitor" -> 0.45f
            "music_live" -> 0.75f
            else -> 0.8f
        }
        val initialPct = (prefs.getFloat(preferenceKey, defaultLevel).coerceIn(0f, 1f) * 100).toInt().coerceIn(0, 100)
        val valueLabel = TextView(this).apply {
            textSize = 9.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.WHITE)
            text = "$title  ·  $initialPct%"
        }
        var muteButton: TextView? = null
        fun styleMute(progress: Int) {
            val mutedNow = progress == 0
            muteButton?.apply {
                text = if (mutedNow) "UNMUTE" else "MUTE"
                setTextColor(if (mutedNow) liveRose else gold)
                background = roundedBorder(
                    if (mutedNow) Color.argb(46, 254, 44, 85) else Color.rgb(32, 37, 50),
                    if (mutedNow) Color.argb(120, 254, 44, 85) else Color.argb(38, 255, 255, 255),
                    10
                )
            }
        }
        var userTrackingVolume = false
        val slider = SeekBar(this).apply {
            max = 100
            progress = initialPct
            progressTintList = ColorStateList.valueOf(accentTint)
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            progressBackgroundTintList = ColorStateList.valueOf(Color.argb(65, 255, 255, 255))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) valueLabel.text = "$title  ·  $progress%"
                    styleMute(progress)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {
                    userTrackingVolume = true
                }
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    val level = ((seekBar?.progress ?: 100).coerceIn(0, 100)) / 100f
                    applyAudioLevel(target, preferenceKey, level)
                    userTrackingVolume = false
                }
            })
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(valueLabel, LinearLayout.LayoutParams(0, WindowManager.LayoutParams.WRAP_CONTENT, 1f))
        val mute = TextView(this).apply {
            textSize = 7.5f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(3), dp(8), dp(3))
            setOnClickListener {
                val next = if (slider.progress == 0) 100 else 0
                slider.progress = next
                valueLabel.text = "$title  ·  $next%"
                styleMute(next)
                applyAudioLevel(target, preferenceKey, next / 100f)
            }
        }
        muteButton = mute
        styleMute(initialPct)
        audioMixerSync[target] = {
            val current = prefs.getFloat(preferenceKey, defaultLevel).coerceIn(0f, 1f)
            if (!userTrackingVolume) {
                val percent = (current * 100f).toInt().coerceIn(0, 100)
                if (slider.progress != percent) slider.progress = percent
                valueLabel.text = "$title  ·  $percent%"
                styleMute(percent)
            }
        }
        header.addView(mute)
        row.addView(header)
        row.addView(slider)
        parent.addView(row)
    }

    private fun addMicStatusLine(parent: LinearLayout, syncKey: String, english: Boolean) {
        val statusView = TextView(this).apply {
            textSize = 9.5f
            setPadding(dp(2), 0, dp(2), dp(4))
            visibility = View.GONE
        }
        val refresh = {
            val state = prefs.getString(LiveBroadcastService.KEY_MIC_CAPTURE_STATE, "idle") ?: "idle"
            val message = prefs.getString(LiveBroadcastService.KEY_MIC_CAPTURE_MESSAGE, "") ?: ""
            if (state == "idle" || message.isBlank()) {
                statusView.visibility = View.GONE
            } else {
                statusView.visibility = View.VISIBLE
                statusView.text = when (state) {
                    "silenced" -> if (english) "Mic muted by Android (in-game voice/call active)" else message
                    "shared" -> if (english) "Mic active (shared with game voice chat)" else message
                    else -> if (english) "LIVE mic active" else message
                }
                statusView.setTextColor(
                    when (state) {
                        "silenced" -> Color.rgb(255, 143, 143)
                        "shared" -> Color.rgb(123, 224, 173)
                        else -> Color.rgb(168, 179, 198)
                    }
                )
            }
        }
        audioMixerSync[syncKey] = refresh
        refresh()
        parent.addView(statusView, matchWrap())
    }

    private fun applyAudioLevel(target: String, preferenceKey: String, level: Float) {
        val safeLevel = level.coerceIn(0f, 1f)
        prefs.edit().putFloat(preferenceKey, safeLevel).apply()
        if (target == "music_monitor") {
            GeozenMusicAudio.setLevel(this, safeLevel)
            return
        }
        if (target == "music_live") {
            GeozenMusicPcmBus.setLiveGain(safeLevel)
            GeozenMusicPcmBus.setLiveMuted(safeLevel <= 0f)
        }
        val status = prefs.getString(LiveBroadcastService.KEY_STATUS, "offline") ?: "offline"
        if (status.equals("live", true) || status.equals("connecting", true) || status.equals("recording", true)) {
            runCatching {
                startService(
                    Intent(this, LiveBroadcastService::class.java)
                        .setAction(LiveBroadcastService.ACTION_SET_AUDIO_LEVEL)
                        .putExtra(LiveBroadcastService.EXTRA_AUDIO_TARGET, if (target == "music_live") "music" else target)
                        .putExtra(LiveBroadcastService.EXTRA_AUDIO_LEVEL, safeLevel)
                )
            }.onFailure {
                Toast.makeText(this, "Gagal menerapkan volume: ${it.message ?: "error"}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun updatePanelMetrics() {
        val status = prefs.getString(LiveBroadcastService.KEY_STATUS, "offline") ?: "offline"
        val message = prefs.getString(LiveBroadcastService.KEY_MESSAGE, "Menunggu sesi LIVE") ?: ""
        statusLabel?.text = "Status: $status"
        statusLabel?.setTextColor(if (status == "live") Color.rgb(100, 220, 150) else Color.LTGRAY)
        messageLabel?.text = message
        statsLabel?.text = "Penonton (snapshot): $viewerCount  •  Likes: $likeTotal"
        val statTiles = statsLabel?.tag as? Array<*>
        updateTile(statTiles?.getOrNull(0) as? LinearLayout, viewerCount.toString())
        updateTile(statTiles?.getOrNull(1) as? LinearLayout, compactNumber(likeTotal))
        val startedAt = prefs.getLong(LiveBroadcastService.KEY_STARTED_AT, 0L)
        val elapsedSeconds = if (startedAt > 0L) ((System.currentTimeMillis() - startedAt) / 1000L).coerceAtLeast(0L) else 0L
        val duration = String.format(java.util.Locale.US, "%02d:%02d:%02d", elapsedSeconds / 3600, (elapsedSeconds % 3600) / 60, elapsedSeconds % 60)
        durationLabel?.text = "Durasi LIVE: $duration"
        updateTile(durationLabel?.tag as? LinearLayout, duration)
        val bitrate = prefs.getLong(LiveBroadcastService.KEY_BITRATE, 0L)
        val bitrateText = if (bitrate > 0L) String.format(java.util.Locale.US, "%.2f Mbps", bitrate / 1_000_000.0) else "—"
        bitrateLabel?.text = "Bitrate: $bitrateText"
        updateTile(bitrateLabel?.tag as? LinearLayout, bitrateText)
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

    private fun resolveBackendControlUrl(): String {
        val relay = BuildConfig.GEOZEN_LIVE_RELAY_URL.trim().trimEnd('/')
        if (relay.startsWith("https://")) return relay
        val oauth = BuildConfig.GEOZEN_OAUTH_BASE_URL.trim().trimEnd('/')
        if (oauth.startsWith("https://")) return oauth
        return relay
    }

    private fun connectBackendListener(token: String) {
        if (backendAttachInFlight || backendListenerActive) return
        val base = resolveBackendControlUrl()
        if (!base.startsWith("https://")) {
            backendListenerState = "not_configured"
            latestEvent = if (base.isBlank()) {
                "URL backend event belum dikonfigurasi. Isi GEOZEN_OAUTH_BASE_URL (Cloudflare Worker) atau GEOZEN_LIVE_RELAY_URL dengan URL HTTPS."
            } else {
                "URL backend event tidak valid. GEOZEN_LIVE_RELAY_URL harus berupa URL HTTPS."
            }
            listenerLabel?.text = "TikTok Listener: belum dikonfigurasi"
            listenerLabel?.setTextColor(Color.rgb(240, 170, 90))
            refreshPanel()
            return
        }
        backendAttachInFlight = true
        val request = Request.Builder()
            .url("$base/api/live/connect")
            .header("Authorization", "Bearer $token")
            .post(JSONObject().put("sessionStartedAt", run {
                val broadcastStartedAt = prefs.getLong(LiveBroadcastService.KEY_STARTED_AT, 0L)
                if (broadcastStartedAt > 0L) broadcastStartedAt
                else {
                    if (backendListenerSessionStartedAt <= 0L) backendListenerSessionStartedAt = System.currentTimeMillis()
                    backendListenerSessionStartedAt
                }
            }).toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        relayClient.newCall(request).enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, error: java.io.IOException) {
                backendAttachInFlight = false
                backendListenerActive = false
                mainHandler.post {
                    backendListenerState = "error"
                    latestEvent = "Backend listener tidak dapat dijangkau: " + (error.message ?: "network error")
                    refreshPanel()
                    scheduleBackendAttachRetry()
                }
            }
            override fun onResponse(call: okhttp3.Call, response: Response) {
                response.use {
                    val code = it.code
                    val successful = it.isSuccessful
                    val payload = runCatching { JSONObject(it.body?.string().orEmpty()) }.getOrNull()
                    backendAttachInFlight = false
                    mainHandler.post {
                        if (successful) {
                            backendListenerActive = true
                            backendAttachRetryTask?.let(mainHandler::removeCallbacks)
                            backendAttachRetryTask = null
                            val state = payload?.optString("listener")?.takeIf { value -> !value.isNullOrBlank() }
                                ?: payload?.optString("state")?.takeIf { value -> !value.isNullOrBlank() } ?: "connecting"
                            backendListenerState = state
                            latestEvent = "Listener LIVE dikelola oleh backend GEOZEN."
                            listenerLabel?.text = "TikTok listener: $state"
                        } else {
                            backendListenerActive = false
                            backendListenerState = "error"
                            val reason = payload?.optString("error").orEmpty().ifBlank { "HTTP $code" }
                            latestEvent = when (reason) {
                                "listener_capacity_reached" -> "Kapasitas listener GEOZEN sedang penuh. Coba lagi nanti."
                                "tiktok_username_unavailable" -> "Username TikTok tidak tersedia dari izin akun."
                                else -> "Backend menolak listener LIVE: $reason"
                            }
                            if (code >= 500) scheduleBackendAttachRetry()
                        }
                        refreshPanel()
                    }
                }
            }
        })
    }

    private fun scheduleBackendAttachRetry() {
        if (backendAttachRetryTask != null) return
        val task = Runnable {
            backendAttachRetryTask = null
            readSessionToken()?.let(::connectBackendListener)
        }
        backendAttachRetryTask = task
        mainHandler.postDelayed(task, 15_000L)
    }

    private fun startListenerHeartbeat() {
        if (listenerHeartbeatTask != null) return
        val task = Runnable {
            listenerHeartbeatTask = null
            val token = readSessionToken()
            if (token != null) {
                if (backendListenerActive) sendListenerHeartbeat(token) else connectBackendListener(token)
                checkBackendListenerDiagnostics(token)
            }
            startListenerHeartbeat()
        }
        listenerHeartbeatTask = task
        mainHandler.postDelayed(task, 30_000L)
    }

    private fun sendHostComment(message: String, onResult: (Boolean, String) -> Unit) {
        val token = readSessionToken()
        if (token.isNullOrBlank()) {
            onResult(false, "Hubungkan akun TikTok terlebih dahulu.")
            return
        }
        val base = resolveBackendControlUrl()
        if (!base.startsWith("https://")) {
            onResult(false, "Server GEOZEN belum dikonfigurasi.")
            return
        }
        val body = JSONObject().put("text", message.trim()).toString()
            .toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder().url("$base/api/live/send-chat")
            .header("Authorization", "Bearer $token").post(body).build()
        relayClient.newCall(request).enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, error: java.io.IOException) {
                mainHandler.post { onResult(false, "Gagal menghubungi server: ${error.message ?: "network error"}") }
            }
            override fun onResponse(call: okhttp3.Call, response: Response) {
                response.use {
                    val payload = runCatching { JSONObject(it.body?.string().orEmpty()) }.getOrNull()
                    val accepted = it.isSuccessful && payload?.optBoolean("accepted", false) == true
                    val detail = when {
                        accepted -> "Perintah kirim diterima. Cek chat TikTok untuk memastikan pesan tampil."
                        payload?.optString("error") == "listener_not_connected" -> "Listener TikTok belum terhubung ke LIVE."
                        payload?.optString("error") == "chat_rate_limited" -> "Tunggu sebentar sebelum mengirim komentar lagi."
                        payload?.optString("error") == "tiktok_chat_send_failed" -> "TikTok menolak pengiriman komentar."
                        payload?.optString("error") == "host_chat_publishing_not_implemented" ->
                            "Listener mandiri saat ini hanya menerima event. Pengiriman chat perlu autentikasi TikTok web terpisah."
                        payload?.optString("error") == "chat_publishing_credentials_not_configured" ->
                            "Sesi TikTok web untuk kirim chat belum disiapkan; Login Kit saja tidak cukup."
                        payload?.optString("error") == "node_control_not_configured" ->
                            "NODE_CONTROL_URL belum diatur di Cloudflare."
                        payload?.optString("error") == "node_control_unreachable" ->
                            "Server Altare tidak dapat dijangkau dari Cloudflare. Periksa NODE_CONTROL_URL."
                        else -> "Komentar gagal dikirim (HTTP ${it.code}): ${payload?.optString("error")?.takeIf { value -> value.isNotBlank() } ?: "unknown_error"}."
                    }
                    mainHandler.post { onResult(accepted, detail) }
                }
            }
        })
    }

    private fun sendListenerHeartbeat(token: String) {
        val base = resolveBackendControlUrl()
        if (!base.startsWith("https://")) return
        val request = Request.Builder().url("$base/api/live/heartbeat")
            .header("Authorization", "Bearer $token")
            .post("{}".toRequestBody("application/json; charset=utf-8".toMediaType())).build()
        relayClient.newCall(request).enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, error: java.io.IOException) { backendListenerActive = false }
            override fun onResponse(call: okhttp3.Call, response: Response) {
                response.use {
                    if (!it.isSuccessful) {
                        backendListenerActive = false
                        readSessionToken()?.let { currentToken -> mainHandler.post { connectBackendListener(currentToken) } }
                    }
                }
            }
        })
    }

    private fun checkBackendListenerDiagnostics(token: String) {
        val base = resolveBackendControlUrl()
        if (!base.startsWith("https://")) return
        val request = Request.Builder().url("$base/api/live/diagnostics")
            .header("Authorization", "Bearer $token").get().build()
        relayClient.newCall(request).enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, error: java.io.IOException) {
                mainHandler.post {
                    if (eventHistory.isEmpty()) latestEvent = "Diagnostik listener gagal dijangkau: ${error.message ?: "network error"}"
                    refreshPanel()
                }
            }
            override fun onResponse(call: okhttp3.Call, response: Response) {
                response.use {
                    val payload = runCatching { JSONObject(it.body?.string().orEmpty()) }.getOrNull() ?: JSONObject()
                    mainHandler.post {
                        if (!it.isSuccessful || !payload.optBoolean("ok", false)) {
                            val reason = payload.optString("error", "HTTP ${it.code}")
                            if (eventHistory.isEmpty()) latestEvent = "Diagnostik listener: $reason"
                            refreshPanel()
                            return@post
                        }
                        backendListenerActive = payload.optBoolean("active", backendListenerActive)
                        val session = payload.optJSONObject("session")
                        val state = session?.optString("state").orEmpty().ifBlank { payload.optString("listenerState", "connecting") }
                        backendListenerState = state
                        if (state.equals("stopped", true)) {
                            backendListenerActive = false
                            backendListenerSessionStartedAt = 0L
                        }
                        val connectError = session?.optString("lastConnectError").orEmpty()
                        val relayError = session?.optString("lastRelayError").orEmpty()
                        val wireAt = session?.optLong("lastWireEventAt", 0L) ?: 0L
                        val relayed = session?.optInt("relayedEventCount", 0) ?: 0
                        val failures = session?.optInt("relayFailureCount", 0) ?: 0
                        listenerLabel?.text = "TikTok listener: $state • wire ${if (wireAt > 0L) "OK" else "—"} • relay $relayed"
                        listenerLabel?.setTextColor(
                            if (state == "connected" && failures == 0) Color.rgb(100, 220, 150)
                            else if (state == "error" || failures > 0) Color.rgb(240, 170, 90)
                            else Color.LTGRAY
                        )
                        if (eventHistory.isEmpty()) {
                            latestEvent = when {
                                connectError.isNotBlank() -> "Listener belum tersambung: $connectError"
                                relayError.isNotBlank() -> "Event TikTok gagal diteruskan: $relayError"
                                state == "connected" && wireAt == 0L -> "Listener tersambung; menunggu frame event TikTok pertama."
                                wireAt > 0L && relayed == 0 -> "Frame TikTok diterima, tetapi belum ada event yang berhasil diteruskan."
                                failures > 0 -> "Sebagian event gagal diteruskan ($failures kali)."
                                else -> latestEvent
                            }
                        }
                        refreshPanel()
                    }
                }
            }
        })
    }

    private fun disconnectBackendListener() {
        val token = readSessionToken() ?: return
        val base = resolveBackendControlUrl()
        if (!base.startsWith("https://")) return
        val request = Request.Builder().url("$base/api/live/disconnect")
            .header("Authorization", "Bearer $token")
            .post("{}".toRequestBody("application/json; charset=utf-8".toMediaType())).build()
        relayClient.newCall(request).enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, error: java.io.IOException) {
                android.util.Log.w("GEOZEN", "Unable to stop backend LIVE listener", error)
            }
            override fun onResponse(call: okhttp3.Call, response: Response) { response.close() }
        })
        backendListenerActive = false
        backendListenerSessionStartedAt = 0L
    }
    private fun connectEventRelay() {
        if (relaySocket != null) return
        val token = readSessionToken()
        if (token.isNullOrBlank()) {
            latestEvent = "Hubungkan akun TikTok untuk autentikasi monitor."
            relayLabel?.text = "Relay: akun TikTok belum terhubung"
            return
        }
        val base = BuildConfig.GEOZEN_OAUTH_BASE_URL.trim().trimEnd('/')
        if (!base.startsWith("https://")) {
            latestEvent = "Konfigurasi server Cloudflare tidak valid."
            relayLabel?.text = "Relay: konfigurasi server tidak valid"
            return
        }
        connectBackendListener(token)
        startListenerHeartbeat()
        val wsUrl = base.replaceFirst("https://", "wss://") + "/v1/live/ws"
        val request = Request.Builder().url(wsUrl).header("Authorization", "Bearer $token").build()
        relaySocket = relayClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                relayConnected = true
                mainHandler.post {
                    latestEvent = "Terhubung ke Cloudflare LIVE relay."
                    relayLabel?.text = "Relay Cloudflare: terhubung"
                    relayLabel?.setTextColor(Color.rgb(100, 220, 150))
                    if (pendingHostSkip) {
                        pendingHostSkip = false
                        sendRelayCommand("host_skip")
                    }
                    if (pendingHostClear) {
                        pendingHostClear = false
                        sendRelayCommand("host_clear")
                    }
                    refreshPanel()
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val packet = runCatching { JSONObject(text) }.getOrNull() ?: return
                mainHandler.post { handleRelayPacket(packet) }
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                onMessage(webSocket, bytes.utf8())
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, reason)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                relayConnected = false
                relaySocket = null
                scheduleRelayReconnect("Koneksi Cloudflare terputus.")
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                relayConnected = false
                relaySocket = null
                val detail = response?.code?.let { "HTTP $it" } ?: (t.message ?: "koneksi gagal")
                scheduleRelayReconnect("Relay Cloudflare: $detail")
            }
        })
    }

    private fun scheduleRelayReconnect(message: String) {
        mainHandler.post {
            latestEvent = message
            relayLabel?.text = "Relay: mencoba sambung ulang"
            relayLabel?.setTextColor(Color.rgb(240, 170, 90))
            refreshPanel()
            relayReconnectTask?.let(mainHandler::removeCallbacks)
            relayReconnectTask = Runnable { connectEventRelay() }.also {
                mainHandler.postDelayed(it, 3000)
            }
        }
    }

    private fun sendRelayCommand(event: String, data: JSONObject = JSONObject()) {
        val packet = JSONObject().put("event", event).put("data", data)
        val sent = relaySocket?.send(packet.toString()) == true
        if (!sent) {
            if (event == "host_skip") pendingHostSkip = true
            if (event == "host_clear") pendingHostClear = true
            connectEventRelay()
        }
    }

    private fun handleRelayPacket(packet: JSONObject) {
        val event = packet.optString("event")
        val data = packet.optJSONObject("data") ?: JSONObject()
        when (event) {
            "queue_update" -> {
                getSharedPreferences("geozen_remote_queue", Context.MODE_PRIVATE).edit()
                    .putString("snapshot", data.toString())
                    .putLong("updated_at", System.currentTimeMillis()).apply()
                latestEvent = "Antrean LIVE diperbarui."
                refreshPanel()
            }
            "live_history" -> {
                val history = packet.optJSONArray("data") ?: return
                eventHistory.clear()
                lastAggregatedEvent = null
                lastAggregatedEventCount = 1
                lastAggregatedEventAt = 0L
                recentJoiners.clear(); topLikers.clear()
                likeTotal = 0L
                likeSummary = null
                // Backend history is newest-first; append oldest-first for the panel's reverse display.
                for (index in history.length() - 1 downTo 0) {
                    val item = history.optJSONObject(index) ?: continue
                    if (item.optString("type") == "viewer") continue
                    if (item.optString("type") == "join") {
                        val joined = item.optString("nickname", item.optString("username", "Penonton"))
                        if (joined.isNotBlank() && joined != "unknown") recentJoiners.addLast(joined)
                    }
                    if (item.optString("type") == "like") {
                        val user = item.optString("nickname", item.optString("username", "Penonton"))
                        val count = item.optLong("likeCount", 0L).coerceAtLeast(0L)
                        if (count > 0L) topLikers[user] = (topLikers[user] ?: 0L) + count
                        likeTotal = maxOf(likeTotal, item.optLong("likeTotal", 0L))
                    } else {
                        appendEventHistory(formatLiveEvent(item), item.optString("type", "event"))
                    }
                }
                val historicalLikes = if (likeTotal > 0L) likeTotal else topLikers.values.sum()
                likeSummary = if (historicalLikes > 0L) "♥ LIKES • ${compactNumber(historicalLikes)} total" else null
                trimEventHistory()
                latestEvent = eventHistory.lastOrNull() ?: likeSummary ?: "Belum ada event LIVE."
                refreshPanel()
            }
            "song_request_accepted" -> {
                val track = data.optJSONObject("track")
                latestEvent = "Request diterima: ${track?.optString("title", "Lagu") ?: "Lagu"} • ${data.optString("requester", "viewer")}"
                refreshPanel()
            }
            "song_request_rejected" -> {
                val reason = data.optString("reason", "Request tidak dapat diproses.")
                latestEvent = "Request ditolak: $reason • ${data.optString("requester", "viewer")}"
                refreshPanel()
            }
            "song_command_result" -> {
                val command = data.optString("command", "command")
                val message = data.optString("message", "Perintah selesai.")
                latestEvent = "!$command — $message"
                refreshPanel()
            }
            "song_control" -> {
                val action = data.optString("action", "")
                val value = data.optDouble("value", -1.0).toFloat()
                getSharedPreferences("geozen_song_commands", Context.MODE_PRIVATE).edit()
                    .putString("action", action).putFloat("value", value)
                    .putLong("issued_at", System.currentTimeMillis()).apply()
                latestEvent = "Song command dari LIVE: $action"
                refreshPanel()
            }
            "live_event" -> {
                val type = data.optString("type", "event")
                if (type == "viewer") {
                    if (!data.isNull("viewerCount")) viewerCount = data.optInt("viewerCount", viewerCount)
                    refreshPanel()
                    return
                }
                if (type == "join") {
                    val joined = data.optString("nickname", data.optString("username", "Penonton"))
                    if (joined.isNotBlank() && joined != "unknown") {
                        recentJoiners.addLast(joined)
                        while (recentJoiners.size > 30) recentJoiners.removeFirst()
                    }
                }
                if (type == "like") {
                    val user = data.optString("nickname", data.optString("username", "Penonton"))
                    val count = data.optLong("likeCount", 0L).coerceAtLeast(0L)
                    if (count > 0L) topLikers[user] = (topLikers[user] ?: 0L) + count
                    likeTotal = if (!data.isNull("likeTotal")) data.optLong("likeTotal", likeTotal)
                        else likeTotal + count
                }
                latestEvent = formatLiveEvent(data)
                getSharedPreferences("geozen_live_overlay", Context.MODE_PRIVATE).edit()
                    .putString("latest_event", latestEvent)
                    .putString("latest_event_type", type)
                    .putString("latest_event_payload", data.toString())
                    .putLong("updated_at", System.currentTimeMillis())
                    .apply()
                if (type == "like") {
                    val aggregate = if (likeTotal > 0L) likeTotal else topLikers.values.sum()
                    likeSummary = "♥ LIKES • ${compactNumber(aggregate)} total"
                } else {
                    appendEventHistory(latestEvent, type)
                }
                showEventPopup(latestEvent, type)
                refreshPanel()
            }
            "live_stats" -> {
                if (data.optBoolean("sessionReset", false)) {
                    viewerCount = 0
                    likeTotal = 0L
                    topLikers.clear()
                    recentJoiners.clear()
                    eventHistory.clear()
                    likeSummary = null
                    lastAggregatedEvent = null
                    lastAggregatedEventCount = 1
                    lastAggregatedEventAt = 0L
                    latestEvent = "Sesi LIVE baru dimulai."
                    getSharedPreferences("geozen_live_overlay", Context.MODE_PRIVATE).edit()
                        .remove("latest_event").remove("latest_event_type")
                        .remove("latest_event_payload").putLong("updated_at", System.currentTimeMillis()).apply()
                }
                if (!data.isNull("viewerCount")) viewerCount = data.optInt("viewerCount", viewerCount)
                if (!data.isNull("likeTotal")) likeTotal = data.optLong("likeTotal", likeTotal)
                val leaders = data.optJSONArray("topLikers")
                if (leaders != null) {
                    topLikers.clear()
                    for (i in 0 until leaders.length()) {
                        val leader = leaders.optJSONObject(i) ?: continue
                        val name = leader.optString("nickname", leader.optString("username", "Penonton"))
                        val count = leader.optLong("likes", 0L)
                        if (name.isNotBlank() && count > 0L) topLikers[name] = count
                    }
                }
                val aggregateLikes = if (likeTotal > 0L) likeTotal else topLikers.values.sum()
                likeSummary = if (aggregateLikes > 0L) "♥ LIKES • ${compactNumber(aggregateLikes)} total" else null
                val listenerState = data.optString("listener", "")
                if (listenerState.isNotBlank()) {
                    backendListenerState = listenerState
                    if (listenerState.equals("stopped", true)) {
                        backendListenerActive = false
                        backendListenerSessionStartedAt = 0L
                    }
                    listenerLabel?.text = if (listenerState == "not_configured") "TikTok Listener: belum dikonfigurasi" else "TikTok Listener: $listenerState"
                    listenerLabel?.setTextColor(
                        if (listenerState == "connected") Color.rgb(100, 220, 150)
                        else if (listenerState == "error" || listenerState == "disabled" || listenerState == "not_configured") Color.rgb(240, 170, 90)
                        else Color.LTGRAY
                    )
                }
                refreshPanel()
            }
            "relay_error" -> {
                latestEvent = "Relay menolak perintah: " + data.optString("error", "unknown")
                refreshPanel()
            }
        }
    }

    /**
     * Shows a short event toast beside the bubble even while the monitor panel
     * is collapsed. This is intentionally independent from the broadcast state.
     */
    private fun showEventPopup(message: String, eventType: String) {
        if (expanded || panelAttached || !bubbleAttached) return
        if (!uiPrefs.getBoolean("popup_enabled", true)) return
        val categoryEnabled = when (eventType.lowercase()) {
            "comment" -> uiPrefs.getBoolean("popup_comment_enabled", true)
            "gift", "gift_combo" -> uiPrefs.getBoolean("popup_gift_enabled", true)
            "follow" -> uiPrefs.getBoolean("popup_follow_enabled", true)
            else -> true
        }
        if (!categoryEnabled) return
        val text = message.take(180)
        val popupOpacity = uiPrefs.getFloat("popup_opacity", 1f).coerceIn(.35f, 1f)
        val popupBgAlpha = (255 * uiPrefs.getFloat("popup_background_alpha", .94f).coerceIn(.35f, 1f)).toInt()
        val popupWidth = uiPrefs.getInt("popup_width_dp", 230).coerceIn(160, 340)
        val popupTextSize = uiPrefs.getFloat("popup_text_sp", 11f).coerceIn(9f, 18f)
        val accentBorder = when (eventType.lowercase()) {
            "gift", "gift_combo" -> Color.argb(popupBgAlpha, 255, 200, 87)
            "follow" -> Color.argb(popupBgAlpha, 74, 217, 145)
            "like" -> Color.argb(popupBgAlpha, 254, 44, 85)
            else -> Color.argb(popupBgAlpha, 37, 244, 238)
        }
        val current = eventPopup
        if (current == null) {
            val view = TextView(this).apply {
                this.text = text
                textSize = popupTextSize
                setTextColor(Color.WHITE)
                setPadding(dp(13), dp(9), dp(13), dp(9))
                maxLines = 3
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(
                        Color.argb(popupBgAlpha, 26, 30, 42),
                        Color.argb(popupBgAlpha, 14, 16, 23)
                    )
                ).apply {
                    cornerRadius = dp(16).toFloat()
                    setStroke(dp(1), accentBorder)
                }
                elevation = dp(16).toFloat()
                alpha = 0f
                translationX = dp(16).toFloat()
            }
            val anchor = bubbleParams
            val popupParams = params(dp(popupWidth), WindowManager.LayoutParams.WRAP_CONTENT)
            eventPopup = view
            eventPopupParams = popupParams
            updateEventPopupPosition()
            runCatching { windowManager.addView(view, popupParams) }
                .onFailure { eventPopup = null; eventPopupParams = null }
        } else {
            current.text = text
            current.textSize = popupTextSize
            eventPopupParams?.width = dp(popupWidth)
            eventPopupParams?.let { layout ->
                if (current.parent != null) runCatching { windowManager.updateViewLayout(current, layout) }
            }
            current.background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    Color.argb(popupBgAlpha, 26, 30, 42),
                    Color.argb(popupBgAlpha, 14, 16, 23)
                )
            ).apply {
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), accentBorder)
            }
            current.animate().cancel()
            current.alpha = 0f
            current.translationX = dp(10).toFloat()
            current.scaleX = 0.985f
            current.scaleY = 0.985f
        }
        updateEventPopupPosition()
        eventPopup?.animate()?.alpha(popupOpacity)?.translationX(0f)
            ?.scaleX(1f)?.scaleY(1f)?.setDuration(190)
            ?.setInterpolator(android.view.animation.DecelerateInterpolator())?.start()
        popupDismissTask?.let(mainHandler::removeCallbacks)
        popupDismissTask = Runnable {
            eventPopup?.let { view ->
                view.animate().alpha(0f).translationX(dp(12).toFloat()).setDuration(180)
                    .withEndAction { runCatching { windowManager.removeView(view) } }.start()
            }
            eventPopup = null
            eventPopupParams = null
            popupDismissTask = null
        }.also { mainHandler.postDelayed(it, uiPrefs.getInt("popup_duration_sec", 4).coerceIn(1, 12) * 1000L) }
    }

    private fun updateEventPopupPosition() {
        val view = eventPopup ?: return
        val layout = eventPopupParams ?: return
        val anchor = bubbleParams
        val width = dp(uiPrefs.getInt("popup_width_dp", 230).coerceIn(160, 340))
        layout.width = width
        val screenWidth = resources.displayMetrics.widthPixels
        layout.x = ((anchor?.x ?: dp(18)) + dp(60)).coerceAtMost(
            (screenWidth - width - dp(10)).coerceAtLeast(0)
        )
        layout.y = (anchor?.y ?: dp(260)) + dp(4)
        if (view.parent != null) runCatching { windowManager.updateViewLayout(view, layout) }
    }

    private fun hideMonitorUi() {
        mainHandler.removeCallbacks(refreshTask)
        mainHandler.removeCallbacks(bubbleIdleTask)
        bubblePulseAnimator?.cancel()
        bubblePulseAnimator = null
        popupDismissTask?.let(mainHandler::removeCallbacks)
        popupDismissTask = null
        monitorRefreshTask?.let(mainHandler::removeCallbacks)
        monitorRefreshTask = null
        eventPopup?.let { runCatching { windowManager.removeView(it) } }
        eventPopup = null
        eventPopupParams = null
        panel?.let { runCatching { windowManager.removeView(it) } }
        bubble?.let { runCatching { windowManager.removeView(it) } }
        panelAttached = false
        bubbleAttached = false
        panel = null
        panelContent = null
        bubble = null
        bubbleAvatar = null
        bubbleBadge = null
        expanded = false
        // Deliberately preserve relaySocket, listener heartbeat, and backend session.
    }

    private fun removeViews() {
        mainHandler.removeCallbacks(refreshTask)
        mainHandler.removeCallbacks(bubbleIdleTask)
        bubblePulseAnimator?.cancel()
        bubblePulseAnimator = null
        relayReconnectTask?.let(mainHandler::removeCallbacks)
        relayReconnectTask = null
        relayConnected = false
        relaySocket?.close(1000, "Monitor ditutup")
        relaySocket = null
        popupDismissTask?.let(mainHandler::removeCallbacks)
        popupDismissTask = null
        monitorRefreshTask?.let(mainHandler::removeCallbacks)
        monitorRefreshTask = null
        eventPopup?.let { runCatching { windowManager.removeView(it) } }
        eventPopup = null
        panel?.let { runCatching { windowManager.removeView(it) } }
        bubble?.let { runCatching { windowManager.removeView(it) } }
        panelAttached = false; bubbleAttached = false
        panel = null; panelContent = null; bubble = null; bubbleAvatar = null; bubbleBadge = null; expanded = false
        listenerHeartbeatTask?.let(mainHandler::removeCallbacks)
        listenerHeartbeatTask = null
        backendAttachRetryTask?.let(mainHandler::removeCallbacks)
        backendAttachRetryTask = null
        disconnectBackendListener()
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

    companion object {
        const val ACTION_HIDE = "com.geozen.live.action.HIDE_MONITOR"
        const val ACTION_STOP = "com.geozen.live.action.STOP_MONITOR"
        const val ACTION_HOST_SKIP = "com.geozen.live.action.HOST_SKIP"
        const val ACTION_HOST_CLEAR = "com.geozen.live.action.HOST_CLEAR"
        const val ACTION_SHOW = "com.geozen.live.action.SHOW_MONITOR"
        private const val CHANNEL_ID = "geozen_floating_monitor"
        private const val NOTIFICATION_ID = 4203
    }
}
