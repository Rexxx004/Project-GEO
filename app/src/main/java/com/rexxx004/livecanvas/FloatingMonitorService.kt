package com.geozen.live

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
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
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var expanded = false
    private val prefs by lazy { getSharedPreferences(LiveBroadcastService.PREFS, Context.MODE_PRIVATE) }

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
        if (bubble == null) showBubble()
        refreshPanel()
        return START_STICKY
    }

    private fun params(width: Int, height: Int): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            width, height,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = 18; y = 260 }

    private fun showBubble() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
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
        windowManager.addView(b, bp)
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
            windowManager.addView(p, panelParams)
            expanded = true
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
        label("Event LIVE akan muncul saat sumber event terhubung.", 10f, Color.LTGRAY)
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

    private fun removeViews() {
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
