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
    private val liveAlertViews = mutableListOf<Pair<TextView, JSONObject>>()
    private val musicViews = mutableListOf<Pair<TextView, JSONObject>>()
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
            "LIVE Alert" -> styledText(layer, "", marquee = false).also {
                it.visibility = View.GONE
                liveAlertViews.add(it to JSONObject(layer.toString()))
            }
            "Music Widget" -> styledText(layer, "", marquee = false).also {
                it.visibility = View.GONE
                musicViews.add(it to JSONObject(layer.toString()))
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
        val eventType = livePrefs.getString("latest_event_type", "").orEmpty()
        val eventAt = livePrefs.getLong("updated_at", 0L)
        val age = (System.currentTimeMillis() - eventAt).coerceAtLeast(0L)
        liveAlertViews.forEach { (view, layer) ->
            val enabled = when (eventType) {
                "gift" -> layer.optBoolean("eventGift", true)
                "gift_combo" -> layer.optBoolean("eventGiftCombo", false) || layer.optBoolean("eventGift", true)
                "follow" -> layer.optBoolean("eventFollow", true)
                "like" -> layer.optBoolean("eventLike", false)
                "share" -> layer.optBoolean("eventShare", false)
                "comment" -> layer.optBoolean("eventComment", false)
                "join" -> layer.optBoolean("eventJoin", false)
                "subscribe" -> layer.optBoolean("eventSubscribe", false)
                "question" -> layer.optBoolean("eventQuestion", false)
                "emote" -> layer.optBoolean("eventEmote", false)
                "goal" -> layer.optBoolean("eventGoal", false)
                "battle" -> layer.optBoolean("eventBattle", false)
                "fan_club" -> layer.optBoolean("eventFanClub", false)
                else -> false
            }
            val duration = (layer.optDouble("durationSeconds", 5.0) * 1000.0).toLong().coerceAtLeast(1000L)
            val show = latestEvent.isNotBlank() && eventAt > 0L && age <= duration && enabled
            view.text = if (show) latestEvent else ""
            view.visibility = if (show) View.VISIBLE else View.GONE
        }
        val snapshot = runCatching { JSONObject(queuePrefs.getString("snapshot", "{}") ?: "{}") }.getOrDefault(JSONObject())
        val current = snapshot.optJSONObject("current")
        val title = current?.optString("title", "").orEmpty()
        val artist = current?.optString("artist", "").orEmpty()
        val requester = current?.optString("requester", "").orEmpty()
        val queue = snapshot.optJSONArray("queue") ?: JSONArray()
        musicViews.forEach { (view, layer) ->
            val show = title.isNotBlank()
            view.visibility = if (show) View.VISIBLE else View.GONE
            if (show) {
                val style = layer.optString("musicStyle", "Spotify")
                val accent = parseColor(layer.optString("musicAccentColor", "#1DB954"), Color.rgb(29, 185, 84))
                val lines = mutableListOf<String>()
                if (layer.optBoolean("musicShowTitle", true)) lines.add(title)
                if (layer.optBoolean("musicShowArtist", true) && artist.isNotBlank()) lines.add(artist)
                if (layer.optBoolean("musicShowRequester", true) && requester.isNotBlank()) lines.add("Requested by " + requester)
                val count = layer.optInt("musicQueueCount", 3).coerceIn(0, 10)
                for (index in 0 until minOf(count, queue.length())) {
                    val item = queue.optJSONObject(index) ?: continue
                    lines.add((index + 1).toString() + ". " + item.optString("title", "Unknown track"))
                }
                view.text = if (style == "Ticker") lines.joinToString("   •   ") else "♫  " + lines.joinToString("\n")
                view.textSize = if (style == "Compact") 11f else 14f
                view.setTextColor(Color.WHITE)
                view.setPadding(dp(8), dp(5), dp(8), dp(5))
                view.background = when (style) {
                    "Minimal", "Ticker", "Cover Only" -> null
                    "Glass" -> GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(Color.argb(145, 18, 24, 34)) }
                    "Neon" -> GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(Color.argb(220, 10, 14, 24)); setStroke(dp(1), accent) }
                    else -> GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(Color.argb(235, 18, 23, 31)) }
                }
                if (style == "Cover Only") view.text = "♫"
            }
        }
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
