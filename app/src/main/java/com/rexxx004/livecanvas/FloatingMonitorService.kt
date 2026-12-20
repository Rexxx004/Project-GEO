package com.geozen.live

import android.app.Service
import android.os.Handler
import android.os.Looper
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import io.socket.client.IO
import io.socket.client.Socket
import org.json.JSONObject
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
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
    private var bubble: TextView? = null
    private var panel: LinearLayout? = null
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
    private val refreshTask = object : Runnable {
        override fun run() {
            if (expanded) refreshPanel()
            mainHandler.postDelayed(this, 1200)
        }
    }
    private val prefs by lazy { getSharedPreferences(LiveBroadcastService.PREFS, Context.MODE_PRIVATE) }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_HIDE) {
            removeViews()
            stopSelf()
            return START_NOT_STICKY
        }
        if (!android.provider.Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (bubble == null && !showBubble()) {
            stopSelf()
            return START_NOT_STICKY
        }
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
        ).apply { gravity = Gravity.TOP or Gravity.START; x = 18; y = 260 }

    private fun showBubble(): Boolean {
        val b = TextView(this).apply {
            text = "G"
            textSize = 19f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.rgb(190, 150, 65))
                setStroke(dp(2), Color.WHITE)
            }
            elevation = dp(8).toFloat()
        }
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
                        if (!dragged) togglePanel()
                        return true
                    }
                }
                return true
            }
        })
        return try {
            windowManager.addView(b, bp)
            true
        } catch (error: WindowManager.BadTokenException) {
            bubble = null
            bubbleParams = null
            latestEvent = "Bubble gagal ditampilkan: ${error.message ?: "token overlay tidak valid"}"
            false
        } catch (error: SecurityException) {
            bubble = null
            bubbleParams = null
            latestEvent = "Izin tampil di atas aplikasi lain sudah tidak tersedia."
            false
        }
    }

    private fun togglePanel() {
        if (expanded) {
            panel?.let { runCatching { windowManager.removeView(it) } }
            panel = null; expanded = false
        } else {
            val p = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
                background = GradientDrawable().apply {
                    setColor(Color.rgb(24, 29, 39))
                    cornerRadius = dp(16).toFloat()
                    setStroke(dp(1), Color.rgb(190, 150, 65))
                }
                elevation = dp(12).toFloat()
            }
            panel = p
            panelParams = params(dp(240), WindowManager.LayoutParams.WRAP_CONTENT).apply {
                x = (bubbleParams?.x ?: 18) + dp(58)
                y = bubbleParams?.y ?: dp(260)
                flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            }
            refreshPanel()
            try {
                windowManager.addView(p, panelParams)
                expanded = true
            } catch (error: WindowManager.BadTokenException) {
                panel = null
                latestEvent = "Panel gagal dibuka: ${error.message ?: "token overlay tidak valid"}"
            } catch (error: SecurityException) {
                panel = null
                latestEvent = "Izin overlay dicabut; panel tidak dapat dibuka."
            }
        }
    }

    private fun refreshPanel() {
        val p = panel ?: return
        p.removeAllViews()
        fun label(value: String, size: Float = 12f, color: Int = Color.WHITE, bold: Boolean = false) {
            p.addView(TextView(this).apply {
                text = value; textSize = size; setTextColor(color)
                if (bold) typeface = Typeface.DEFAULT_BOLD
                setPadding(0, dp(3), 0, dp(3))
            })
        }
        val status = prefs.getString(LiveBroadcastService.KEY_STATUS, "offline") ?: "offline"
        val message = prefs.getString(LiveBroadcastService.KEY_MESSAGE, "Menunggu sesi LIVE") ?: ""
        label("GEOZEN  •  LIVE MONITOR", 13f, Color.rgb(226, 190, 111), true)
        label("Status: $status", 12f, if (status == "connected") Color.rgb(100, 220, 150) else Color.LTGRAY, true)
        label(message, 10f, Color.LTGRAY)
        label("Penonton: $viewerCount  •  Likes: $likeTotal", 11f, Color.WHITE, true)
        label(latestEvent, 10f, Color.LTGRAY)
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
        if (socket?.connected() == true) return
        val token = readSessionToken()
        if (token.isNullOrBlank()) {
            latestEvent = "Hubungkan akun TikTok untuk autentikasi monitor."
            return
        }
        val integrations = getSharedPreferences("geozen_integrations", Context.MODE_PRIVATE)
        val endpoint = integrations.getString("live_backend_url", "")?.trim()?.trimEnd('/')
        if (endpoint.isNullOrBlank() || !endpoint.startsWith("https://")) {
            latestEvent = "Atur HTTPS backend LIVE di Integrasi."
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
                    mainHandler.post { latestEvent = "Terhubung ke relay LIVE."; refreshPanel() }
                }
                on(Socket.EVENT_CONNECT_ERROR) { args ->
                    val reason = args.firstOrNull()?.toString() ?: "koneksi ditolak"
                    mainHandler.post { latestEvent = "Relay: " + reason; refreshPanel() }
                }
                on("live_event") { args ->
                    val eventData = args.firstOrNull() as? JSONObject ?: return@on
                    val type = eventData.optString("type", "event")
                    val name = eventData.optString("nickname", eventData.optString("username", "Penonton"))
                    val detail = when (type) {
                        "comment" -> eventData.optString("text", "")
                        "gift" -> "mengirim " + eventData.optString("giftName", "gift") + " x" + eventData.optInt("giftCount", 1)
                        "follow" -> "mulai mengikuti"
                        "share" -> "membagikan LIVE"
                        "join" -> "bergabung"
                        "like" -> "memberi like"
                        else -> eventData.optString("text", type)
                    }
                    mainHandler.post {
                        latestEvent = name + ": " + detail
                        showEventPopup(latestEvent)
                        refreshPanel()
                    }
                }
                on("live_stats") { args ->
                    val stats = args.firstOrNull() as? JSONObject ?: return@on
                    mainHandler.post {
                        viewerCount = stats.optInt("viewerCount", viewerCount)
                        likeTotal = stats.optLong("likeTotal", likeTotal)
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
            try {
                windowManager.addView(view, popupParams)
            } catch (error: WindowManager.BadTokenException) {
                eventPopup = null
                latestEvent = "Popup event tidak dapat ditampilkan."
            } catch (error: SecurityException) {
                eventPopup = null
                latestEvent = "Izin overlay dicabut; popup event tidak dapat ditampilkan."
            }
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
        panel = null; bubble = null; expanded = false
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    override fun onDestroy() { removeViews(); super.onDestroy() }

    companion object {
        const val ACTION_HIDE = "com.geozen.live.action.HIDE_MONITOR"
        const val ACTION_SHOW = "com.geozen.live.action.SHOW_MONITOR"
    }
}
