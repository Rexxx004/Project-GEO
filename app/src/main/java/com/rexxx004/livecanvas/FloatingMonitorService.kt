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
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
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
    private var panel: View? = null
    private var panelContent: LinearLayout? = null
    private var eventPopup: TextView? = null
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

    private fun showBubble() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val b = ImageView(this).apply {
            contentDescription = "LIVE monitor"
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
        val bubbleSize = uiPrefs.getInt("bubble_size_dp", 44).coerceIn(42, 82)
        val bp = params(dp(bubbleSize), dp(bubbleSize))
        bubble = b
        bubbleParams = bp
        updateBubbleStatus()
        b.setOnTouchListener(object : View.OnTouchListener {
            var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var dragged = false
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        mainHandler.removeCallbacks(bubbleIdleTask)
                        v.animate().cancel()
                        v.animate().alpha(1f).scaleX(0.90f).scaleY(0.90f).setDuration(90).start()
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
                        v.animate().scaleX(1f).scaleY(1f).setDuration(150).start()
                        if (!dragged) {
                            togglePanel()
                        } else {
                            val screenWidth = resources.displayMetrics.widthPixels
                            val screenHeight = resources.displayMetrics.heightPixels
                            val currentBubbleSize = bp.width
                            bp.x = if (bp.x + currentBubbleSize / 2 < screenWidth / 2) dp(8) else (screenWidth - currentBubbleSize - dp(8)).coerceAtLeast(0)
                            bp.y = bp.y.coerceIn(dp(8), (screenHeight - currentBubbleSize - dp(8)).coerceAtLeast(dp(8)))
                            runCatching { windowManager.updateViewLayout(b, bp) }
                        }
                        scheduleBubbleDim()
                        return true
                    }
                }
                return true
            }
        })
        windowManager.addView(b, bp)
        bubbleAttached = true
        scheduleBubbleDim()
    }

    private fun applyUiPreferences() {
        val bubbleSize = dp(uiPrefs.getInt("bubble_size_dp", 54).coerceIn(42, 82))
        bubbleParams?.let { lp ->
            if (lp.width != bubbleSize || lp.height != bubbleSize) {
                lp.width = bubbleSize
                lp.height = bubbleSize
                lp.x = lp.x.coerceIn(dp(8), (resources.displayMetrics.widthPixels - bubbleSize - dp(8)).coerceAtLeast(dp(8)))
                lp.y = lp.y.coerceIn(dp(8), (resources.displayMetrics.heightPixels - bubbleSize - dp(8)).coerceAtLeast(dp(8)))
                bubble?.let { view -> if (bubbleAttached) runCatching { windowManager.updateViewLayout(view, lp) } }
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
            val alpha = (255 * uiPrefs.getFloat("master_opacity", 1f).coerceIn(.55f, 1f)).toInt()
            panel?.background = GradientDrawable().apply {
                setColor(Color.argb(alpha, 20, 24, 33))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.argb((alpha * .9f).toInt(), 190, 150, 65))
            }
        }
    }

    private fun scheduleBubbleDim() {
        mainHandler.removeCallbacks(bubbleIdleTask)
        mainHandler.postDelayed(bubbleIdleTask, 4500L)
    }

    private fun updateBubbleStatus() {
        val view = bubble as? ImageView ?: return
        val status = prefs.getString(LiveBroadcastService.KEY_STATUS, "offline")
            ?.lowercase(java.util.Locale.ROOT) ?: "offline"
        val (label, color) = when (status) {
            "live" -> "LIVE" to Color.rgb(80, 220, 135)
            "connecting" -> "CONNECTING" to Color.rgb(255, 190, 80)
            "error", "permission_required" -> "ERROR" to Color.rgb(245, 100, 100)
            else -> "STANDBY" to Color.rgb(150, 158, 172)
        }
        view.contentDescription = "LIVE monitor — $label"
        view.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.rgb(190, 150, 65))
            setStroke(dp(3), color)
        }
    }

    private fun hideBubble() {
        bubble?.let { if (bubbleAttached) runCatching { windowManager.removeView(it) } }
        bubbleAttached = false
        mainHandler.removeCallbacks(bubbleIdleTask)
    }

    private fun showBubbleAgain() {
        val view = bubble ?: return
        val lp = bubbleParams ?: return
        if (!bubbleAttached) runCatching { windowManager.addView(view, lp); bubbleAttached = true; scheduleBubbleDim() }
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

    private fun formatLiveEvent(eventData: JSONObject): String {
        val type = eventData.optString("type", "event")
        val name = eventData.optString("nickname", eventData.optString("username", "Penonton"))
        val detail = when (type) {
            "comment" -> "💬  " + eventData.optString("text", "")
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
                if (bubble === target) target.setImageBitmap(bitmap)
                else bitmap.recycle()
            }
        }.apply { name = "GEOZEN-Avatar"; isDaemon = true }.start()
    }

    private fun togglePanel() {
        if (expanded) {
            hidePanel()
        } else {
            hideBubble()
            val content = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10), dp(6), dp(10), dp(6))
                background = GradientDrawable().apply {
                    val alpha = (255 * uiPrefs.getFloat("master_opacity", 1f).coerceIn(.55f, 1f)).toInt()
                    setColor(Color.argb(alpha, 20, 24, 33))
                    cornerRadius = dp(16).toFloat()
                    setStroke(dp(1), Color.argb((alpha * .9f).toInt(), 190, 150, 65))
                }
                elevation = dp(12).toFloat()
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
        val muted = Color.rgb(166, 174, 188)
        val masterIconSize = uiPrefs.getFloat("master_icon_sp", 12f).coerceIn(10f, 16f)
        val status = prefs.getString(LiveBroadcastService.KEY_STATUS, "offline") ?: "offline"
        lastPanelStatus = status
        val isLive = status.equals("live", true)

        // Responsive two-row header: title never competes with the five action targets.
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(2))
        }
        val brandRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }
        brand.addView(TextView(this).apply {
            text = "LIVE MONITOR"
            textSize = 11f
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        brand.addView(TextView(this).apply {
            text = if (isLive) "● LIVE  ·  RELAY " + if (relayConnected) "CONNECTED" else "RECONNECTING" else "● STANDBY"
            textSize = 8f
            setTextColor(if (isLive) Color.rgb(104, 224, 153) else muted)
            letterSpacing = 0.04f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        brandRow.addView(brand, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        brandRow.addView(TextView(this).apply {
            text = "♥ ${compactNumber(likeTotal)}   🎁 ${eventHistory.count { it.contains("mengirim", true) }}"
            textSize = 8f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(muted)
            gravity = Gravity.CENTER
            maxLines = 1
            setPadding(dp(4), 0, 0, 0)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        brandRow.isClickable = true
        brandRow.contentDescription = if (english) "Drag LIVE monitor panel" else "Geser panel monitor LIVE"
        brandRow.setOnTouchListener(object : View.OnTouchListener {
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
        header.addView(brandRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(32)
        ))

        val headerActions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        listOf(
            actionText("Ⅱ", gold) { showPauseNotice() },
            actionText("■", Color.rgb(238, 120, 120)) { confirmEndLive() },
            actionText("⛶", gold) { maximizePanel() },
            actionText("⚙", gold) { showMonitorDashboard() },
            actionText("×", muted) { togglePanel() }
        ).forEach { action ->
            headerActions.addView(action, LinearLayout.LayoutParams(
                0, dp(34), 1f
            ))
        }
        header.addView(headerActions, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(34)
        ))
        p.addView(header, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        addDivider(p, Color.rgb(57, 64, 78))
        val modeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(5))
        }
        fun modeButton(label: String, selected: Boolean, target: String) = TextView(this).apply {
            text = label
            textSize = 9f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(if (selected) Color.rgb(25, 28, 35) else muted)
            background = rounded(if (selected) gold else Color.rgb(39, 46, 59), dp(8))
            setPadding(dp(7), dp(5), dp(7), dp(5))
            setOnClickListener {
                monitorPanelTab = target
                refreshPanel()
            }
        }
        modeRow.addView(modeButton(if (english) "CHAT & EVENTS" else "CHAT & EVENT", monitorPanelTab == "feed", "feed"),
            LinearLayout.LayoutParams(0, dp(30), 1f).apply { marginEnd = dp(5) })
        modeRow.addView(modeButton(if (english) "QUICK CONTROLS" else "KONTROL CEPAT", monitorPanelTab == "controls", "controls"),
            LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginStart = dp(5) })
        p.addView(modeRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addDivider(p, Color.rgb(57, 64, 78))

        if (monitorPanelTab == "feed") {
        // Main upper area: TikTok chat and activity feed. Every event row can be copied.
        val feedTitle = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        feedTitle.addView(sectionTitle("LIVE CHAT / ACTIVITY FEED"),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        feedTitle.addView(TextView(this).apply {
            text = if (relayConnected) "● RELAY ONLINE" else "● RELAY OFFLINE"
            textSize = 8f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (relayConnected) Color.rgb(104, 224, 153) else muted)
        })
        p.addView(feedTitle, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val simulationRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(5), 0, dp(6))
        }
        fun simulationButton(label: String, message: String, color: Int) = TextView(this).apply {
            text = label
            textSize = 9f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(color)
            background = rounded(Color.rgb(35, 42, 55), dp(8))
            setPadding(dp(5), dp(8), dp(5), dp(8))
            setOnClickListener {
                eventHistory.addLast("[SIMULASI] $message")
                while (eventHistory.size > 200) eventHistory.removeFirst()
                refreshPanel()
            }
        }
        simulationRow.addView(simulationButton("+ GIFT", "Penonton mengirim Rose (uji)", Color.rgb(240, 191, 105)),
            LinearLayout.LayoutParams(0, dp(32), 1f).apply { marginEnd = dp(4) })
        simulationRow.addView(simulationButton("+ FOLLOW", "Penonton baru mengikuti (uji)", Color.rgb(104, 224, 153)),
            LinearLayout.LayoutParams(0, dp(32), 1f).apply { marginStart = dp(4); marginEnd = dp(4) })
        simulationRow.addView(simulationButton("+ LIKE", "Penonton menyukai LIVE (uji)", Color.rgb(238, 112, 143)),
            LinearLayout.LayoutParams(0, dp(32), 1f).apply { marginStart = dp(4) })
        p.addView(simulationRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val feed = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(3), dp(8), dp(3))
            background = rounded(Color.rgb(31, 37, 49), 10)
        }
        val visibleEvents = eventHistory.toList().asReversed().take(uiPrefs.getInt("master_max_events", 25).coerceIn(5, 25))
        if (visibleEvents.isEmpty()) {
            feed.addView(TextView(this).apply {
                text = when {
                    !relayConnected -> "Relay Cloudflare belum terhubung. Komentar dan event belum tersedia."
                    backendListenerState != "connected" -> "Menunggu koneksi Euler Stream untuk akun TikTok ini."
                    else -> "Monitor aktif. Menunggu komentar dan aktivitas LIVE…"
                }
                textSize = 10f; setTextColor(muted); setPadding(0, dp(8), 0, dp(8))
            })
        } else {
            visibleEvents.forEachIndexed { index, event ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(2), 0, dp(2))
                }
                val eventIcon = when {
                    event.contains("mengirim", true) || event.contains("gift", true) -> "🎁"
                    event.contains("mengikuti", true) || event.contains("follow", true) -> "＋"
                    event.contains("menyukai", true) || event.contains("like", true) -> "♥"
                    event.contains("komentar", true) || event.contains("comment", true) -> "▤"
                    event.contains("membagikan", true) || event.contains("share", true) -> "↗"
                    else -> "•"
                }
                row.addView(TextView(this).apply {
                    text = eventIcon
                    textSize = masterIconSize
                    gravity = Gravity.CENTER
                    includeFontPadding = false
                    setTextColor(if (index == 0) gold else muted)
                }, LinearLayout.LayoutParams(dp((masterIconSize + 7f).toInt()), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = dp(5)
                })
                val displayEvent = event.replace(
                    Regex(":\\s*(?:💬|🎁|✨|➕|↗|👋|♥|❓)\\s*"),
                    ": "
                )
                val item = TextView(this).apply {
                    text = displayEvent
                    textSize = uiPrefs.getFloat("master_text_sp", 10f).coerceIn(9f, 16f)
                    setTextColor(if (index == 0) Color.WHITE else muted)
                    maxLines = 2
                    includeFontPadding = false
                    ellipsize = android.text.TextUtils.TruncateAt.END
                }
                row.addView(item, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(TextView(this).apply {
                    text = "COPY"; textSize = 8f; typeface = Typeface.DEFAULT_BOLD
                    setTextColor(gold); setPadding(dp(7), dp(5), dp(2), dp(5))
                    setOnClickListener { copyToClipboard(event) }
                })
                feed.addView(row)
                if (index < visibleEvents.lastIndex) addDivider(feed, Color.rgb(57, 64, 78))
            }
        }
        val feedScroll = ScrollView(this).apply {
            isFillViewport = false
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

        // Draft composer only: the current relay has no authorized TikTok host-chat send endpoint.
        val composer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(5), 0, dp(4))
        }
        val input = EditText(this).apply {
            setText(draft)
            hint = "Draft komentar saja; belum bisa dikirim…"
            textSize = 10f
            setTextColor(Color.WHITE)
            setHintTextColor(muted)
            maxLines = 1
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEND
            setPadding(dp(10), 0, dp(10), 0)
            background = rounded(Color.rgb(37, 44, 57), 20)
        }
        composer.addView(input, LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(7) })
        composer.addView(TextView(this).apply {
            text = "SALIN"; textSize = 9f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(20, 24, 33))
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = rounded(gold, 18)
            setOnClickListener {
                if (input.text.isNotBlank()) copyToClipboard(input.text.toString())
            }
        })
        composer.addView(TextView(this).apply {
            text = "CATAT"; textSize = 9f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(9), dp(10), dp(9), dp(10))
            background = rounded(Color.rgb(45, 54, 70), 18)
            setOnClickListener {
                val note = input.text.toString().trim()
                if (note.isNotBlank()) {
                    eventHistory.addLast("HOST • $note")
                    while (eventHistory.size > 200) eventHistory.removeFirst()
                    input.text.clear()
                    refreshPanel()
                }
            }
        })
        composerInput = input
        p.addView(composer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        if (composerHadFocus) input.requestFocus()

        addDivider(p, Color.rgb(57, 64, 78))
        } else {
            val controlsBody = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(2), dp(4), dp(2), dp(10))
            }
            controlsBody.addView(sectionTitle(if (english) "LIVE CONTROL" else "KONTROL LIVE"))
            val currentStatus = prefs.getString(LiveBroadcastService.KEY_STATUS, "offline") ?: "offline"
            val currentlyLive = currentStatus.equals("live", true) || currentStatus.equals("connecting", true)
            controlsBody.addView(TextView(this).apply {
                text = if (currentlyLive) { if (english) "LIVE is running" else "LIVE sedang berjalan" } else { if (english) "Stream offline" else "Siaran offline" }
                textSize = 10f; typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (currentlyLive) Color.rgb(104, 224, 153) else muted)
                setPadding(0, 0, 0, dp(6))
            })
            controlsBody.addView(actionText(
                if (currentlyLive) { if (english) "END LIVE" else "AKHIRI LIVE" } else { if (english) "START LIVE" else "MULAI LIVE" },
                if (currentlyLive) Color.rgb(238, 120, 120) else gold
            ) {
                if (currentlyLive) {
                    confirmEndLive()
                } else {
                    runCatching {
                        startActivity(
                            Intent(this, MainActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                .putExtra(MainActivity.EXTRA_OPEN_TAB, "Studio")
                                .putExtra(MainActivity.EXTRA_START_LIVE, true)
                        )
                    }.onFailure { error ->
                        Toast.makeText(this, "Gagal membuka alur LIVE: ${error.message ?: "error"}", Toast.LENGTH_LONG).show()
                    }
                }
            })
            addDivider(controlsBody, Color.rgb(57, 64, 78))
            controlsBody.addView(sectionTitle(if (english) "QUICK AUDIO CONTROLS" else "KONTROL AUDIO CEPAT"))
            addAudioControl(controlsBody, if (english) "Microphone" else "Mikrofon", "microphone", LiveBroadcastService.KEY_MIC_VOLUME)
            addAudioControl(controlsBody, if (english) "Game / internal audio" else "Audio game / internal", "game", LiveBroadcastService.KEY_GAME_VOLUME)
            addAudioControl(controlsBody, if (english) "LIVE music" else "Musik LIVE", "music_live", LiveBroadcastService.KEY_MUSIC_LIVE_VOLUME)

            addDivider(controlsBody, Color.rgb(57, 64, 78))
            controlsBody.addView(sectionTitle(if (english) "MUSIC PLAYER" else "PEMUTAR MUSIK"))
            val playbackPrefs = getSharedPreferences("geozen_music_playback", Context.MODE_PRIVATE)
            val remotePrefs = getSharedPreferences("geozen_remote_queue", Context.MODE_PRIVATE)
            val nowPlaying = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(9), dp(8), dp(9), dp(8))
                background = rounded(Color.rgb(31, 37, 49), dp(11))
            }
            val artworkTile = TextView(this).apply {
                text = "♫"
                textSize = 25f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                background = rounded(Color.rgb(70, 84, 107), dp(9))
            }
            nowPlaying.addView(artworkTile, LinearLayout.LayoutParams(dp(48), dp(48)).apply {
                marginEnd = dp(9)
            })
            val trackInfo = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val nowPlayingTitle = TextView(this).apply {
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                maxLines = 2
                includeFontPadding = false
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            val nowPlayingDetails = TextView(this).apply {
                textSize = 9f
                setTextColor(muted)
                setPadding(0, dp(3), 0, 0)
                maxLines = 1
                includeFontPadding = false
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            trackInfo.addView(nowPlayingTitle)
            trackInfo.addView(nowPlayingDetails)
            nowPlaying.addView(trackInfo, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            controlsBody.addView(nowPlaying, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) })

            fun issueLocalSongCommand(action: String) {
                val commandPrefs = getSharedPreferences("geozen_song_commands", Context.MODE_PRIVATE)
                val issuedAt = maxOf(System.currentTimeMillis(), commandPrefs.getLong("issued_at", 0L) + 1L)
                commandPrefs.edit().putString("action", action).putLong("issued_at", issuedAt).apply()
            }
            fun quickAction(label: String, enabled: Boolean = true, action: () -> Unit) = TextView(this).apply {
                text = label
                textSize = 10f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(if (enabled) Color.WHITE else muted)
                background = rounded(Color.rgb(45, 54, 70), dp(9))
                alpha = if (enabled) 1f else .45f
                setPadding(dp(5), dp(7), dp(5), dp(7))
                minHeight = dp(34)
                setOnClickListener { if (enabled) action() }
            }
            val trackSnapshot = runCatching {
                JSONObject(remotePrefs.getString("snapshot", "{}") ?: "{}")
                    .optJSONObject("current")?.optString("trackId").orEmpty()
            }.getOrDefault("")
            val remoteTrack = trackSnapshot.isNotBlank()
            val musicControls = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            val previousButton = quickAction("|◀") {
                issueLocalSongCommand("previous")
                Toast.makeText(this@FloatingMonitorService, "Perintah lagu sebelumnya diteruskan.", Toast.LENGTH_SHORT).show()
            }
            val playPauseButton = quickAction("PLAY") { }
            playPauseButton.setOnClickListener {
                val currentPlaying = playbackPrefs.getBoolean("playing", false)
                val currentTitle = playbackPrefs.getString("title", "").orEmpty()
                if (currentTitle.isNotBlank()) issueLocalSongCommand(if (currentPlaying) "pause" else "resume")
            }
            val nextButton = quickAction("▶|") {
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
            musicControls.addView(previousButton, LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(4) })
            musicControls.addView(playPauseButton, LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginStart = dp(4); marginEnd = dp(4) })
            musicControls.addView(nextButton, LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginStart = dp(4) })
            controlsBody.addView(musicControls, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

            val note = TextView(this).apply {
                text = "Mikrofon, audio game, dan volume musik mengatur mixer siaran. Kontrol lagu berlaku pada pemutar aktif atau antrean LIVE."
                textSize = 8f; setTextColor(muted); setPadding(0, dp(6), 0, 0)
            }
            controlsBody.addView(note)
            fun updateQuickPlayer() {
                val title = playbackPrefs.getString("title", "").orEmpty()
                val artist = playbackPrefs.getString("artist", "").orEmpty()
                val currentPlaying = playbackPrefs.getBoolean("playing", false)
                nowPlayingTitle.text = title.ifBlank { if (english) "No active track" else "Belum ada lagu aktif" }
                nowPlayingDetails.text = if (title.isBlank()) { if (english) "Choose a local file or wait for a LIVE request." else "Pilih file lokal atau tunggu request dari LIVE." }
                    else artist.ifBlank { if (english) "Unknown artist" else "Artis tidak diketahui" } + if (currentPlaying) { if (english) "  ·  PLAYING" else "  ·  DIPUTAR" } else { if (english) "  ·  PAUSED" else "  ·  DIJEDA" }
                playPauseButton.text = if (currentPlaying) { if (english) "PAUSE" else "JEDA" } else { if (english) "PLAY" else "PUTAR" }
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
            ))
        }

        // Bottom strip remains the original five controls: Viewer, Likes, Mixer, Queue, Monitor.
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        bottom.addView(metricControl("♙", compactNumber(viewerCount.toLong()), "VIEWER", gold) { showViewerDetails() }, bottomCell())
        bottom.addView(metricControl("♥", compactNumber(likeTotal), "LIKES", Color.rgb(238, 112, 143)) { showLikesDetails() }, bottomCell())
        bottom.addView(iconControl("≋", "MIXER", gold) { showAudioMixer() }, bottomCell())
        bottom.addView(iconControl("♫", "QUEUE", Color.rgb(174, 132, 245)) { showQueuePage() }, bottomCell())
        bottom.addView(iconControl("▣", "MONITOR", gold) { showMonitorDashboard() }, bottomCell())
        p.addView(bottom, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(2) })

        // Bottom-right resize grip: panel dimensions are user-controlled and
        // are not recalculated when the device orientation changes.
        val resizeGrip = TextView(this).apply {
            text = "↘"
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(gold)
            contentDescription = if (english) "Resize panel" else "Ubah ukuran panel"
            background = rounded(Color.rgb(39, 46, 59), dp(8))
            setPadding(dp(5), 0, dp(5), 0)
            minimumWidth = dp(44)
            minimumHeight = dp(28)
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
        p.addView(resizeGrip, LinearLayout.LayoutParams(
            dp(44), dp(28)
        ).apply {
            gravity = Gravity.END
            topMargin = dp(3)
        })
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
            setPadding(dp(2), dp(5), dp(2), dp(5))
            addView(TextView(this@FloatingMonitorService).apply {
                text = symbol; textSize = 14f; gravity = Gravity.CENTER; setTextColor(color)
            })
            addView(TextView(this@FloatingMonitorService).apply {
                text = value; textSize = 10f; gravity = Gravity.CENTER
                setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
            })
            addView(TextView(this@FloatingMonitorService).apply {
                text = label; textSize = 8f; gravity = Gravity.CENTER; setTextColor(Color.LTGRAY)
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
            val header = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(2), 0, dp(8))
            }
            header.addView(actionText("‹", Color.rgb(226, 190, 111)) { navigateBack() })
            val titleHandle = TextView(this).apply {
                text = title
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                setPadding(dp(10), dp(8), 0, dp(8))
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
            header.addView(actionText("×", Color.LTGRAY) { navigateBack() })
            root.addView(header)
            addDivider(root, Color.rgb(57, 64, 78))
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
                textSize = 16f
                gravity = Gravity.CENTER
                setTextColor(Color.rgb(226, 190, 111))
                background = rounded(Color.rgb(39, 46, 59), dp(8))
                contentDescription = if (getSharedPreferences("geozen_setup", Context.MODE_PRIVATE).getString("language", "id") == "en") "Resize panel" else "Ubah ukuran panel"
                minimumWidth = dp(44)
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
            body.addView(TextView(this).apply {
                text = "PENONTON SAAT INI"
                textSize = 10f; setTextColor(Color.rgb(166, 174, 188))
            })
            body.addView(TextView(this).apply {
                text = viewerCount.toString()
                textSize = 34f; typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE); setPadding(0, 0, 0, dp(8))
            })
            body.addView(TextView(this).apply {
                text = "Daftar semua akun yang sedang menonton tidak disediakan oleh relay yang terhubung. Data berikut hanya akun yang baru bergabung."
                textSize = 10f; setTextColor(Color.rgb(166, 174, 188))
            })
            body.addView(sectionTitle("BARU BERGABUNG"))
            if (recentJoiners.isEmpty()) {
                body.addView(TextView(this).apply { text = "Belum ada event bergabung."; setTextColor(Color.LTGRAY); textSize = 11f })
            } else recentJoiners.toList().asReversed().forEachIndexed { index, name ->
                body.addView(TextView(this).apply {
                    text = "${index + 1}. $name"; textSize = 12f
                    setTextColor(Color.WHITE); setPadding(0, dp(5), 0, dp(5))
                })
            }
        }
    }

    private fun showLikesDetails() {
        openSubpage("likes", "LIKES & TOP LIKERS") { body ->
            body.addView(TextView(this).apply {
                text = "TOTAL LIKES"; textSize = 10f
                setTextColor(Color.rgb(166, 174, 188))
            })
            body.addView(TextView(this).apply {
                text = compactNumber(likeTotal); textSize = 34f
                typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE)
            })
            body.addView(sectionTitle("TOP LIKERS · SESI RELAY INI"))
            if (topLikers.isEmpty()) body.addView(TextView(this).apply {
                text = "Belum ada data kontribusi like per akun."
                textSize = 11f; setTextColor(Color.LTGRAY)
            }) else topLikers.entries.sortedByDescending { it.value }.take(20).forEachIndexed { index, entry ->
                body.addView(TextView(this).apply {
                    text = "${index + 1}. ${entry.key}  ·  ${compactNumber(entry.value)} likes"
                    textSize = 12f; setTextColor(Color.WHITE); setPadding(0, dp(5), 0, dp(5))
                })
            }
        }
    }

    private fun iconControl(symbol: String, label: String, color: Int, action: () -> Unit): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isClickable = true
            setPadding(dp(2), dp(5), dp(2), dp(5))
            addView(TextView(this@FloatingMonitorService).apply {
                text = symbol; textSize = 15f; gravity = Gravity.CENTER; setTextColor(color)
            })
            addView(TextView(this@FloatingMonitorService).apply {
                text = label; textSize = 8f; gravity = Gravity.CENTER; setTextColor(Color.LTGRAY)
            })
            setOnClickListener { action(); animate().scaleX(0.94f).scaleY(0.94f).setDuration(75).withEndAction {
                animate().scaleX(1f).scaleY(1f).setDuration(100).start()
            }.start() }
        }

    private fun copyToClipboard(value: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("GEOZEN LIVE comment", value))
        Toast.makeText(this, "Komentar disalin", Toast.LENGTH_SHORT).show()
    }

    private fun showAudioMixer() {
        audioMixerSync.clear()
        openSubpage("mixer", "AUDIO MIXER") { body ->
            addAudioControl(body, "Mikrofon", "microphone", LiveBroadcastService.KEY_MIC_VOLUME)
            addAudioControl(body, "Game / Audio internal", "game", LiveBroadcastService.KEY_GAME_VOLUME)
            addAudioControl(body, "Musik LIVE", "music_live", LiveBroadcastService.KEY_MUSIC_LIVE_VOLUME)
            addAudioControl(body, "Musik monitor / headphone", "music_monitor", LiveBroadcastService.KEY_MUSIC_VOLUME)
            body.addView(TextView(this).apply {
                text = "Mixer monitor dan tab Pengaturan memakai preferensi yang sama. Musik LIVE mengatur level yang dikirim ke siaran; musik monitor hanya mengatur volume lokal."
                textSize = 10f; setTextColor(Color.rgb(166, 174, 188)); setPadding(0, dp(10), 0, 0)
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
            fun metric(): TextView = TextView(this).apply {
                textSize = 11f; setTextColor(Color.WHITE); setPadding(0, dp(6), 0, dp(6))
                body.addView(this)
            }
            val statusView = metric()
            val durationView = metric()
            val bitrateView = metric()
            val relayView = metric()
            val listenerView = metric()
            val viewerView = metric()
            val likesView = metric()
            val warningView = metric().apply { setTextColor(Color.rgb(238, 150, 110)) }
            val eventView = metric()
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
                    listenerView.text = "Euler Stream: $backendListenerState"
                    viewerView.text = "Penonton (snapshot): $viewerCount"
                    likesView.text = "Total likes: ${compactNumber(likeTotal)}"
                    val warnings = mutableListOf<String>()
                    if (!state.equals("live", true)) warnings.add("Output siaran belum berstatus LIVE.")
                    if (!relayIsConnected) warnings.add("Event relay belum tersambung.")
                    if (backendListenerState == "account_unlinked") warnings.add("Akun TikTok belum ditautkan ke relay.")
                    if (backendListenerState == "error" || backendListenerState == "disabled") warnings.add("Euler Stream berstatus $backendListenerState.")
                    warningView.text = if (warnings.isEmpty()) "Peringatan: tidak ada peringatan terdeteksi." else "Peringatan:\\n• " + warnings.joinToString("\\n• ")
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

    private fun subpageActionButton(label: String, color: Int = Color.rgb(224, 177, 90), action: () -> Unit) =
        TextView(this).apply {
            text = label
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(20, 24, 33))
            setPadding(dp(12), dp(11), dp(12), dp(11))
            background = rounded(color, 10)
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
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(2), 0, dp(2))
        }
        val defaultLevel = when (target) {
            "music_monitor" -> 0.45f
            "music_live" -> 0.75f
            else -> 0.8f
        }
        val valueLabel = TextView(this).apply {
            textSize = 9f
            setTextColor(Color.LTGRAY)
            text = "$title: ${(prefs.getFloat(preferenceKey, defaultLevel).coerceIn(0f, 1f) * 100).toInt()}%"
        }
        var muteButton: TextView? = null
        val slider = SeekBar(this).apply {
            max = 100
            progress = (prefs.getFloat(preferenceKey, defaultLevel).coerceIn(0f, 1f) * 100).toInt().coerceIn(0, 100)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) valueLabel.text = "$title: $progress%"
                    muteButton?.text = if (progress == 0) "NYALAKAN" else "MUTE"
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    val level = ((seekBar?.progress ?: 100).coerceIn(0, 100)) / 100f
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
        audioMixerSync[target] = {
            val current = prefs.getFloat(preferenceKey, defaultLevel).coerceIn(0f, 1f)
            if (!slider.isPressed) {
                val percent = (current * 100f).toInt().coerceIn(0, 100)
                if (slider.progress != percent) slider.progress = percent
                valueLabel.text = "$title: $percent%"
                mute.text = if (percent == 0) "NYALAKAN" else "MUTE"
            }
        }
        header.addView(mute)
        row.addView(header)
        row.addView(slider)
        parent.addView(row)
    }

    private fun applyAudioLevel(target: String, preferenceKey: String, level: Float) {
        val safeLevel = level.coerceIn(0f, 1f)
        prefs.edit().putFloat(preferenceKey, safeLevel).apply()
        if (target == "music_monitor") {
            GeozenMusicAudio.setLevel(this, safeLevel)
            return
        }
        val status = prefs.getString(LiveBroadcastService.KEY_STATUS, "offline") ?: "offline"
        if (status.equals("live", true) || status.equals("connecting", true)) {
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

    private fun connectBackendListener(token: String) {
        if (backendAttachInFlight || backendListenerActive) return
        val base = BuildConfig.GEOZEN_LIVE_RELAY_URL.trim().trimEnd('/')
        if (!base.startsWith("https://")) {
            backendListenerState = "error"
            latestEvent = "Backend listener GEOZEN belum dikonfigurasi."
            listenerLabel?.text = "TikTok listener: tidak dikonfigurasi"
            refreshPanel()
            return
        }
        backendAttachInFlight = true
        val request = Request.Builder()
            .url("$base/api/live/connect")
            .header("Authorization", "Bearer $token")
            .post("{}".toRequestBody("application/json; charset=utf-8".toMediaType()))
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
            }
            startListenerHeartbeat()
        }
        listenerHeartbeatTask = task
        mainHandler.postDelayed(task, 30_000L)
    }

    private fun sendListenerHeartbeat(token: String) {
        val base = BuildConfig.GEOZEN_LIVE_RELAY_URL.trim().trimEnd('/')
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

    private fun disconnectBackendListener() {
        val token = readSessionToken() ?: return
        val base = BuildConfig.GEOZEN_LIVE_RELAY_URL.trim().trimEnd('/')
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
                eventHistory.clear(); recentJoiners.clear(); topLikers.clear()
                for (index in 0 until history.length()) {
                    val item = history.optJSONObject(index) ?: continue
                    if (item.optString("type") == "viewer") continue
                    if (item.optString("type") == "join") {
                        val joined = item.optString("nickname", item.optString("username", "Penonton"))
                        if (joined.isNotBlank() && joined != "unknown") recentJoiners.addLast(joined)
                    }
                    if (item.optString("type") == "like") {
                        val user = item.optString("nickname", item.optString("username", "Penonton"))
                        val count = item.optLong("likeCount", 0L)
                        if (count > 0L) topLikers[user] = (topLikers[user] ?: 0L) + count
                    }
                    eventHistory.addLast(formatLiveEvent(item))
                }
                while (eventHistory.size > 50) eventHistory.removeFirst()
                latestEvent = eventHistory.lastOrNull() ?: "Belum ada event LIVE."
                refreshPanel()
            }
            "song_request_accepted" -> {
                val track = data.optJSONObject("track")
                latestEvent = "Request diterima: ${track?.optString("title", "Lagu") ?: "Lagu"} • ${data.optString("requester", "viewer")}"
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
                    val count = data.optLong("likeCount", 0L)
                    if (count > 0L) topLikers[user] = (topLikers[user] ?: 0L) + count
                }
                latestEvent = formatLiveEvent(data)
                getSharedPreferences("geozen_live_overlay", Context.MODE_PRIVATE).edit()
                    .putString("latest_event", latestEvent)
                    .putString("latest_event_type", type)
                    .putString("latest_event_payload", data.toString())
                    .putLong("updated_at", System.currentTimeMillis())
                    .apply()
                eventHistory.addLast(latestEvent)
                while (eventHistory.size > 50) eventHistory.removeFirst()
                showEventPopup(latestEvent, type)
                refreshPanel()
            }
            "live_stats" -> {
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
                val listenerState = data.optString("listener", "")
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
        val current = eventPopup
        if (current == null) {
            val view = TextView(this).apply {
                this.text = text
                textSize = popupTextSize
                setTextColor(Color.WHITE)
                setPadding(dp(14), dp(11), dp(14), dp(11))
                maxLines = 3
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(
                        Color.argb(popupBgAlpha, 43, 50, 66),
                        Color.argb(popupBgAlpha, 20, 25, 36)
                    )
                ).apply {
                    cornerRadius = dp(14).toFloat()
                    setStroke(dp(1), Color.argb(popupBgAlpha, 226, 190, 111))
                }
                elevation = dp(14).toFloat()
                alpha = 0f
                translationX = dp(16).toFloat()
            }
            val anchor = bubbleParams
            val popupParams = params(dp(popupWidth), WindowManager.LayoutParams.WRAP_CONTENT).apply {
                x = ((anchor?.x ?: dp(18)) + dp(60)).coerceAtMost(
                    (resources.displayMetrics.widthPixels - dp(popupWidth + 10)).coerceAtLeast(0)
                )
                y = (anchor?.y ?: dp(260)) + dp(4)
            }
            eventPopup = view
            runCatching { windowManager.addView(view, popupParams) }
                .onFailure { eventPopup = null }
        } else {
            current.text = text
            current.animate().cancel()
            current.alpha = 1f
            current.translationX = 0f
            current.scaleX = 1f
            current.scaleY = 1f
            current.animate().scaleX(1.025f).scaleY(1.025f).setDuration(80)
                .withEndAction { current.animate().scaleX(1f).scaleY(1f).setDuration(100).start() }.start()
        }
        eventPopup?.animate()?.alpha(popupOpacity)?.translationX(0f)?.setDuration(220)
            ?.setInterpolator(android.view.animation.DecelerateInterpolator())?.start()
        popupDismissTask?.let(mainHandler::removeCallbacks)
        popupDismissTask = Runnable {
            eventPopup?.let { view ->
                view.animate().alpha(0f).translationX(dp(12).toFloat()).setDuration(180)
                    .withEndAction { runCatching { windowManager.removeView(view) } }.start()
            }
            eventPopup = null
            popupDismissTask = null
        }.also { mainHandler.postDelayed(it, uiPrefs.getInt("popup_duration_sec", 4).coerceIn(1, 12) * 1000L) }
    }

    private fun hideMonitorUi() {
        mainHandler.removeCallbacks(refreshTask)
        mainHandler.removeCallbacks(bubbleIdleTask)
        popupDismissTask?.let(mainHandler::removeCallbacks)
        popupDismissTask = null
        monitorRefreshTask?.let(mainHandler::removeCallbacks)
        monitorRefreshTask = null
        eventPopup?.let { runCatching { windowManager.removeView(it) } }
        eventPopup = null
        panel?.let { runCatching { windowManager.removeView(it) } }
        bubble?.let { runCatching { windowManager.removeView(it) } }
        panelAttached = false
        bubbleAttached = false
        panel = null
        panelContent = null
        bubble = null
        expanded = false
        // Deliberately preserve relaySocket, listener heartbeat, and backend session.
    }

    private fun removeViews() {
        mainHandler.removeCallbacks(refreshTask)
        mainHandler.removeCallbacks(bubbleIdleTask)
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
        panel = null; panelContent = null; bubble = null; expanded = false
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
