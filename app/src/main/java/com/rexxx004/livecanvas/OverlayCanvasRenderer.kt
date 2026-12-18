package com.geozen.live

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * Renders the selected GEOZEN output preset as a real Android view tree.
 * RootEncoder's ViewSurfaceFilterRender composites this view over the captured
 * screen, so the stream is no longer limited to the raw phone display.
 */
internal class OverlayCanvasRenderer(
    context: Context,
    private val outputWidth: Int,
    private val outputHeight: Int
) : FrameLayout(context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val webViews = mutableListOf<WebView>()
    private val liveAlertViews = mutableListOf<TextView>()
    private val musicViews = mutableListOf<TextView>()
    private val livePrefs = context.getSharedPreferences("geozen_live_overlay", Context.MODE_PRIVATE)
    private val queuePrefs = context.getSharedPreferences("geozen_remote_queue", Context.MODE_PRIVATE)

    private val refreshDynamicContent = object : Runnable {
        override fun run() {
            updateDynamicContent()
            mainHandler.postDelayed(this, 1000L)
        }
    }

    init {
        setBackgroundColor(Color.TRANSPARENT)
        buildPreset()
        mainHandler.post(refreshDynamicContent)
    }

    private fun buildPreset() {
        val setupPrefs = context.getSharedPreferences("geozen_setup", Context.MODE_PRIVATE)
        val presets = runCatching { JSONArray(setupPrefs.getString("presets", "[]") ?: "[]") }
            .getOrDefault(JSONArray())
        if (presets.length() == 0) return

        val presetIndex = setupPrefs.getInt("outputPreset", 0).coerceIn(0, presets.length() - 1)
        val preset = presets.optJSONObject(presetIndex) ?: return
        val layers = preset.optJSONArray("layers") ?: return
        val hasScreenCapture = (0 until layers.length()).any { index ->
            val layer = layers.optJSONObject(index) ?: return@any false
            layer.optBoolean("visible", true) &&
                layer.optString("type") in listOf("Screen Capture", "Game Capture")
        }

        for (index in 0 until layers.length()) {
            val layer = layers.optJSONObject(index) ?: continue
            if (!layer.optBoolean("visible", true)) continue
            val type = layer.optString("type", "Text")
            if (type == "Screen Capture" || type == "Game Capture") continue
            if (type == "Background" && hasScreenCapture) continue

            val x = layer.optDouble("x", 0.08).toFloat().coerceIn(0f, 1f)
            val y = layer.optDouble("y", 0.12).toFloat().coerceIn(0f, 1f)
            val normalizedWidth = layer.optDouble("width", 0.42).toFloat().coerceIn(0.01f, 1f)
            val normalizedHeight = layer.optDouble("height", 0.12).toFloat().coerceIn(0.01f, 1f)
            val childWidth = (outputWidth * normalizedWidth).roundToInt().coerceIn(1, outputWidth)
            val childHeight = (outputHeight * normalizedHeight).roundToInt().coerceIn(1, outputHeight)
            val left = (outputWidth * x).roundToInt().coerceIn(0, (outputWidth - childWidth).coerceAtLeast(0))
            val top = (outputHeight * y).roundToInt().coerceIn(0, (outputHeight - childHeight).coerceAtLeast(0))

            val view = createLayerView(layer, type) ?: continue
            view.alpha = layer.optDouble("opacity", 1.0).toFloat().coerceIn(0f, 1f)
            view.rotation = layer.optDouble("rotation", 0.0).toFloat()
            val scale = layer.optDouble("scale", 1.0).toFloat().coerceIn(0.1f, 4f)
            view.scaleX = scale
            view.scaleY = scale

            addView(view, LayoutParams(childWidth, childHeight, Gravity.TOP or Gravity.START).apply {
                leftMargin = left
                topMargin = top
            })
        }
    }

    private fun createLayerView(layer: JSONObject, type: String): View? {
        val detail = layer.optString("detail", "")
        return when (type) {
            "Text" -> styledText(layer, detail.ifBlank { "Your text" }, marquee = false)
            "Running Text" -> styledText(
                layer,
                detail.lineSequence().map { it.trim() }.filter { it.isNotBlank() }
                    .joinToString(layer.optString("marqueeSeparator", " • ").ifBlank { " • " })
                    .ifBlank { "GEOZEN • RUNNING TEXT" },
                marquee = true
            )
            "Image / Logo" -> {
                if (!detail.startsWith("content://")) return placeholder("IMAGE / LOGO")
                ImageView(context).apply {
                    setImageURI(Uri.parse(detail))
                    scaleType = when (layer.optString("imageFit", "Fit")) {
                        "Fill", "Crop" -> ImageView.ScaleType.CENTER_CROP
                        else -> ImageView.ScaleType.FIT_CENTER
                    }
                    applyLayerBackground(layer, this)
                }
            }
            "Browser Source" -> {
                if (!detail.startsWith("https://")) return placeholder("BROWSER SOURCE")
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.loadsImagesAutomatically = true
                    setBackgroundColor(Color.TRANSPARENT)
                    overScrollMode = View.OVER_SCROLL_NEVER
                    loadUrl(detail)
                    webViews.add(this)
                    applyLayerBackground(layer, this)
                }
            }
            "LIVE Alert" -> styledText(layer, "LIVE ALERT • Menunggu event", marquee = false).also {
                if (it is TextView) liveAlertViews.add(it)
            }
            "Music Widget" -> styledText(layer, "♫ GEOZEN • Menunggu lagu", marquee = false).also {
                if (it is TextView) musicViews.add(it)
            }
            "Camera" -> placeholder("CAMERA SOURCE")
            "Background" -> View(context).apply {
                background = layerBackground(layer)
            }
            else -> null
        }
    }

    private fun styledText(layer: JSONObject, value: String, marquee: Boolean): TextView =
        TextView(context).apply {
            text = value
            setTextColor(parseColor(layer.optString("textColor", "#FFFFFF"), Color.WHITE))
            textSize = layer.optDouble("textSize", 18.0).toFloat().coerceIn(7f, 96f)
            val bold = layer.optBoolean("textBold", false)
            typeface = Typeface.create(
                layer.optString("fontFamily", "Default").takeIf { it != "Default" } ?: "sans-serif",
                if (bold) Typeface.BOLD else Typeface.NORMAL
            )
            gravity = when (layer.optString("textAlignment", "Kiri")) {
                "Tengah" -> Gravity.CENTER
                "Kanan" -> Gravity.END or Gravity.CENTER_VERTICAL
                else -> Gravity.START or Gravity.CENTER_VERTICAL
            }
            setPadding(dp(4), dp(2), dp(4), dp(2))
            if (marquee) {
                isSingleLine = true
                ellipsize = android.text.TextUtils.TruncateAt.MARQUEE
                marqueeRepeatLimit = -1
                isSelected = true
            }
            if (layer.optBoolean("textShadow", false)) {
                setShadowLayer(dp(3).toFloat(), 1f, 1f, Color.BLACK)
            }
            applyLayerBackground(layer, this)
        }

    private fun placeholder(label: String): TextView =
        TextView(context).apply {
            text = label
            textSize = 10f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.argb(190, 18, 25, 38))
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), Color.rgb(224, 177, 90))
            }
        }

    private fun applyLayerBackground(layer: JSONObject, view: View) {
        val borderWidth = layer.optDouble("borderWidth", 0.0).toFloat().coerceIn(0f, 16f)
        val radius = layer.optDouble("cornerRadius", 0.0).toFloat().coerceIn(0f, 96f)
        val background = layer.optString("backgroundColor", "#101827")
        if (borderWidth > 0f || background != "#101827") {
            view.background = layerBackground(layer)
        } else if (radius > 0f) {
            view.background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                cornerRadius = dp(radius).toFloat()
            }
        }
    }

    private fun layerBackground(layer: JSONObject): GradientDrawable {
        val start = parseColor(layer.optString("backgroundColor", "#101827"), Color.rgb(16, 24, 39))
        val end = parseColor(layer.optString("gradientEndColor", "#26364D"), start)
        val borderWidth = layer.optDouble("borderWidth", 0.0).toFloat().coerceIn(0f, 16f)
        val borderColor = parseColor(layer.optString("borderColor", "#E0B15A"), Color.rgb(224, 177, 90))
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            if (start == end) intArrayOf(start) else intArrayOf(start, end)
        ).apply {
            cornerRadius = dp(layer.optDouble("cornerRadius", 0.0).toFloat().coerceIn(0f, 96f)).toFloat()
            if (borderWidth > 0f) setStroke(dp(borderWidth), borderColor)
        }
    }

    private fun updateDynamicContent() {
        val latestEvent = livePrefs.getString("latest_event", "").orEmpty()
        if (latestEvent.isNotBlank()) liveAlertViews.forEach { it.text = latestEvent }

        val snapshot = runCatching {
            JSONObject(queuePrefs.getString("snapshot", "{}") ?: "{}")
        }.getOrDefault(JSONObject())
        val current = snapshot.optJSONObject("current")
        val title = current?.optString("title", "").orEmpty()
        val artist = current?.optString("artist", "").orEmpty()
        val nowPlaying = if (title.isBlank()) "♫ GEOZEN • Menunggu lagu" else "♫ $title • $artist"
        musicViews.forEach { it.text = nowPlaying }
    }

    internal fun release() {
        mainHandler.removeCallbacks(refreshDynamicContent)
        webViews.forEach { runCatching { it.stopLoading(); it.destroy() } }
        webViews.clear()
        liveAlertViews.clear()
        musicViews.clear()
        removeAllViews()
    }

    private fun parseColor(value: String, fallback: Int): Int =
        runCatching { Color.parseColor(value) }.getOrDefault(fallback)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()
    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).roundToInt()
}
