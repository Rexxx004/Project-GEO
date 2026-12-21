package com.geozen.live

import android.content.Context
import android.graphics.Color
import android.graphics.BitmapFactory
import android.graphics.SurfaceTexture
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.projection.MediaProjection
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.animation.ValueAnimator
import android.view.animation.LinearInterpolator
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.Display
import android.util.DisplayMetrics
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt
import java.net.URL
import java.util.concurrent.Executors

internal fun setWebSourceTransparentBackground(webView: WebView, enabled: Boolean) {
    val background = JSONObject.quote(if (enabled) "transparent" else "")
    webView.evaluateJavascript(
        "(function(){document.documentElement.style.backgroundColor=$background;" +
            "if(document.body)document.body.style.backgroundColor=$background;})()",
        null
    )
}

internal fun isValidHttpsSourceUrl(value: String): Boolean {
    val uri = runCatching { java.net.URI(value.trim()) }.getOrNull() ?: return false
    return uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank() && uri.userInfo == null
}

/**
 * Renders the selected GEOZEN output preset as a real Android view tree.
 * RootEncoder's ViewSurfaceFilterRender composites this view as the complete
 * output scene. MediaProjection is rendered only inside its configured capture
 * element so phone UI cannot spill outside that element.
 */
internal class OverlayCanvasRenderer(
    context: Context,
    private val outputWidth: Int,
    private val outputHeight: Int,
    private val outputPresetJson: String = "",
    private val mediaProjection: MediaProjection? = null,
    private val reusableCaptureView: View? = null
) : FrameLayout(context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val imageExecutor = Executors.newSingleThreadExecutor { task -> Thread(task, "geozen-overlay-images").apply { isDaemon = true } }
    private val remoteImageRequests = mutableSetOf<String>()
    private val webViews = mutableListOf<WebView>()
    private val screenCaptureViews = mutableListOf<ScreenCaptureElementView>()
    private var configuredCaptureView: ScreenCaptureElementView? = null
    private var configuredCaptureLayoutParams: LayoutParams? = null
    private val cameraBindings = mutableListOf<Pair<ProcessCameraProvider, Preview>>()
    private val cameraOwners = mutableListOf<CameraLifecycleOwner>()
    private val runningTextAnimators = mutableListOf<ValueAnimator>()
    private val liveAlertViews = mutableListOf<Pair<TextView, JSONObject>>()
    private data class MusicBinding(val root: LinearLayout, val artFrame: FrameLayout, val cover: OverlayImageView, val header: TextView, val title: TextView, val artist: TextView, val requester: TextView, val queue: TextView, val progress: ProgressBar, val layer: JSONObject)
    private val musicViews = mutableListOf<MusicBinding>()
    private val livePrefs = context.getSharedPreferences("geozen_live_overlay", Context.MODE_PRIVATE)
    private val queuePrefs = context.getSharedPreferences("geozen_remote_queue", Context.MODE_PRIVATE)
    private val playbackPrefs = context.getSharedPreferences("geozen_music_playback", Context.MODE_PRIVATE)

    private val refreshDynamicContent = object : Runnable {
        override fun run() {
            updateDynamicContent()
            mainHandler.postDelayed(this, 1000L)
        }
    }

    init {
        setBackgroundColor(Color.BLACK)
        clipChildren = true
        clipToPadding = true
        buildPreset()
        mainHandler.post(refreshDynamicContent)
    }

    private fun buildPreset() {
        val setupPrefs = context.getSharedPreferences("geozen_setup", Context.MODE_PRIVATE)
        val presets = runCatching {
            if (outputPresetJson.isNotBlank()) JSONArray(outputPresetJson)
            else JSONArray(setupPrefs.getString("presets", "[]") ?: "[]")
        }.getOrDefault(JSONArray())
        if (presets.length() == 0) return

        val presetIndex = if (outputPresetJson.isNotBlank()) 0 else setupPrefs.getInt("outputPreset", 0).coerceIn(0, presets.length() - 1)
        val preset = presets.optJSONObject(presetIndex) ?: return
        val layers = preset.optJSONArray("layers") ?: return
        var captureSourceAdded = false

        for (index in 0 until layers.length()) {
            val layer = layers.optJSONObject(index) ?: continue
            if (!layer.optBoolean("visible", true)) continue
            val type = layer.optString("type", "Text")
            val isCaptureSource = type == "Screen Capture" || type == "Game Capture"
            if (isCaptureSource && captureSourceAdded) continue
            if (isCaptureSource) captureSourceAdded = true

            val x = layer.optDouble("x", 0.08).toFloat().coerceIn(0f, 1f)
            val y = layer.optDouble("y", 0.12).toFloat().coerceIn(0f, 1f)
            val normalizedWidth = layer.optDouble("width", 0.42).toFloat().coerceIn(0.01f, 1f)
            val normalizedHeight = layer.optDouble("height", 0.12).toFloat().coerceIn(0.01f, 1f)
            val childWidth = (outputWidth * normalizedWidth).roundToInt().coerceIn(1, outputWidth)
            val childHeight = (outputHeight * normalizedHeight).roundToInt().coerceIn(1, outputHeight)
            val left = (outputWidth * x).roundToInt().coerceIn(0, (outputWidth - childWidth).coerceAtLeast(0))
            val top = (outputHeight * y).roundToInt().coerceIn(0, (outputHeight - childHeight).coerceAtLeast(0))

            val view = if (isCaptureSource) createScreenCaptureView() else createLayerView(layer, type)
            view ?: continue
            view.alpha = layer.optDouble("opacity", 1.0).toFloat().coerceIn(0f, 1f)
            view.rotation = layer.optDouble("rotation", 0.0).toFloat()
            val scale = layer.optDouble("scale", 1.0).toFloat().coerceIn(0.1f, 4f)
            view.scaleX = scale
            view.scaleY = scale

            val layerLayoutParams = LayoutParams(childWidth, childHeight, Gravity.TOP or Gravity.START).apply {
                leftMargin = left
                topMargin = top
            }
            if (isCaptureSource) {
                configuredCaptureView = view as? ScreenCaptureElementView
                configuredCaptureLayoutParams = layerLayoutParams
            }
            addView(view, layerLayoutParams)
        }
    }

    private fun createScreenCaptureView(): View {
        val reused = reusableCaptureView as? ScreenCaptureElementView
        val capture = reused ?: mediaProjection?.let { ScreenCaptureElementView(context, it) }
            ?: return placeholder("SCREEN CAPTURE • PERMISSION REQUIRED")
        configuredCaptureView = capture
        screenCaptureViews.add(capture)
        return capture
    }

    internal fun detachCaptureViewForTransfer(): View? {
        val capture = configuredCaptureView ?: return null
        screenCaptureViews.remove(capture)
        (capture.parent as? ViewGroup)?.removeView(capture)
        return capture
    }

    internal fun restoreCaptureViewAfterFailedTransfer(view: View) {
        val capture = view as? ScreenCaptureElementView ?: return
        (capture.parent as? ViewGroup)?.removeView(capture)
        val params = configuredCaptureLayoutParams
            ?: LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        if (capture.parent == null) addView(capture, params)
        if (capture !in screenCaptureViews) screenCaptureViews.add(capture)
        configuredCaptureView = capture
    }

    private fun createLayerView(layer: JSONObject, type: String): View? {
        val detail = layer.optString("detail", "")
        return when (type) {
            "Text" -> styledText(layer, detail.ifBlank { "Your text" }, marquee = false)
            "Running Text" -> runningTextView(
                layer,
                detail.lineSequence().map { it.trim() }.filter { it.isNotBlank() }
                    .joinToString(layer.optString("marqueeSeparator", " • ").ifBlank { " • " })
                    .ifBlank { "GEOZEN • RUNNING TEXT" }
            )
            "Image / Logo" -> {
                OverlayImageView(context).apply {
                    if (detail.startsWith("data:image/", ignoreCase = true)) {
                        loadDataUri(detail)
                    } else if (detail.startsWith("content://", ignoreCase = true)) {
                        load(Uri.parse(detail))
                    } else if (isValidHttpsSourceUrl(detail)) {
                        loadRemoteImage(detail, this)
                    } else {
                        return placeholder("IMAGE / LOGO")
                    }
                    scaleType = when (layer.optString("imageFit", "Fit").trim().lowercase()) {
                        // Fill stretches the full image into the layer bounds; Crop preserves
                        // aspect ratio while filling the bounds and clipping the excess.
                        "fill" -> ImageView.ScaleType.FIT_XY
                        "crop" -> ImageView.ScaleType.CENTER_CROP
                        else -> ImageView.ScaleType.FIT_CENTER
                    }
                    applyLayerBackground(layer, this)
                }
            }
            "Browser Source" -> {
                if (!isValidHttpsSourceUrl(detail)) return placeholder("BROWSER SOURCE")
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.loadsImagesAutomatically = true
                    settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    setBackgroundColor(Color.TRANSPARENT)
                    overScrollMode = View.OVER_SCROLL_NEVER
                    webViewClient = object : android.webkit.WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView,
                            request: android.webkit.WebResourceRequest
                        ): Boolean =
                            request.isForMainFrame && !isValidHttpsSourceUrl(request.url.toString())

                        override fun onPageFinished(view: WebView, url: String?) {
                            setWebSourceTransparentBackground(
                                view,
                                layer.optBoolean("webTransparentBackground", true)
                            )
                        }
                    }
                    loadUrl(detail.trim())
                    webViews.add(this)
                    applyLayerBackground(layer, this)
                }
            }
            "LIVE Alert" -> styledText(layer, "", marquee = false).also {
                it.visibility = View.GONE
                liveAlertViews.add(it to JSONObject(layer.toString()))
            }
            "Music Widget" -> createMusicWidget(layer)
            "Shape / Panel" -> View(context).apply { background = layerBackground(layer) }
            "Camera" -> createCameraSource(layer)
            "Background" -> View(context).apply {
                background = layerBackground(layer)
            }
            else -> null
        }
    }

    private class CameraLifecycleOwner : LifecycleOwner {
        private val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = registry
        init {
            registry.currentState = Lifecycle.State.CREATED
            registry.currentState = Lifecycle.State.STARTED
        }
        fun destroy() { registry.currentState = Lifecycle.State.DESTROYED }
    }

    private fun createCameraSource(layer: JSONObject): View {
        val preview = PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
            setBackgroundColor(Color.TRANSPARENT)
        }
        if (androidx.core.content.ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.CAMERA
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            return placeholder("CAMERA • IZIN DIPERLUKAN")
        }

        val owner = CameraLifecycleOwner()
        cameraOwners.add(owner)
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (owner.lifecycle.currentState == Lifecycle.State.DESTROYED) return@addListener
            runCatching {
                val provider = future.get()
                val selector = if (layer.optString("detail").equals("back", true) ||
                    layer.optString("detail").equals("rear", true)
                ) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                val useCase = Preview.Builder().build().also {
                    it.setSurfaceProvider(preview.surfaceProvider)
                }
                provider.bindToLifecycle(owner, selector, useCase)
                cameraBindings.add(provider to useCase)
            }.onFailure {
                android.util.Log.e("OverlayCanvasRenderer", "CameraX source failed to bind", it)
                preview.post {
                    if (preview.parent != null) {
                        (preview.parent as? ViewGroup)?.let { parent ->
                            val error = placeholder("CAMERA • GAGAL MEMULAI")
                            val index = parent.indexOfChild(preview)
                            val params = preview.layoutParams
                            parent.removeView(preview)
                            parent.addView(error, index, params)
                        }
                    }
                }
            }
        }, androidx.core.content.ContextCompat.getMainExecutor(context))
        return preview
    }

    private fun styledText(layer: JSONObject, value: String, marquee: Boolean): TextView =
        TextView(context).apply {
            text = value
            val baseSize = layer.optDouble("textSize", 18.0).toFloat().coerceIn(8f, 96f)
            textSize = baseSize
            setTextColor(parseColor(layer.optString("textColor", "#FFFFFF"), Color.WHITE))
            includeFontPadding = false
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
            maxLines = if (marquee) 1 else layer.optInt("maxLines", 5).coerceIn(1, 12)
            ellipsize = if (marquee) android.text.TextUtils.TruncateAt.MARQUEE else android.text.TextUtils.TruncateAt.END
            setPadding(dp(5), dp(3), dp(5), dp(3))
            if (marquee) {
                isSingleLine = true
                marqueeRepeatLimit = -1
                isSelected = true
            } else {
                setHorizontallyScrolling(false)
                android.text.Layout.BREAK_STRATEGY_HIGH_QUALITY.let { breakStrategy = it }
                // Preserve the configured font size; autosizing made the
                // text-size control appear ineffective for long strings.
            }
            if (layer.optBoolean("textOutline", false)) {
                setShadowLayer(dp(1).toFloat(), 0f, 0f, Color.BLACK)
            } else if (layer.optBoolean("textShadow", false)) {
                setShadowLayer(dp(3).toFloat(), 1f, 1f, Color.BLACK)
            }
            applyLayerBackground(layer, this)
        }

    private fun runningTextView(layer: JSONObject, value: String): View {
        val viewport = FrameLayout(context).apply {
            clipChildren = true
            clipToPadding = true
            setBackgroundColor(Color.TRANSPARENT)
            applyLayerBackground(layer, this)
        }
        val label = styledText(layer, value, marquee = false).apply {
            background = null
            setPadding(0, 0, 0, 0)
            isSingleLine = true
            maxLines = 1
            ellipsize = null
            setHorizontallyScrolling(true)
            isSelected = false
        }
        viewport.addView(
            label,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.CENTER_VERTICAL
            )
        )
        viewport.post {
            if (viewport.width <= 0 || viewport.height <= 0) return@post
            label.measure(
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(viewport.height, View.MeasureSpec.AT_MOST)
            )
            val contentWidth = label.measuredWidth.coerceAtLeast(1)
            val contentHeight = label.measuredHeight.coerceAtLeast(1)
            val direction = layer.optString("scrollDirection", "Kanan ke kiri")
            label.layoutParams = FrameLayout.LayoutParams(
                if (direction.contains("atas", true) || direction.contains("bawah", true)) {
                    ViewGroup.LayoutParams.MATCH_PARENT
                } else contentWidth,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_VERTICAL
            )
            if (direction.equals("Diam", true)) return@post
            val vertical = direction.contains("atas", true) || direction.contains("bawah", true)
            val travel = if (vertical) contentHeight + viewport.height else contentWidth + viewport.width
            if (travel <= 0) return@post
            val speed = layer.optDouble("scrollSpeed", 35.0).toFloat().coerceIn(1f, 100f)
            val duration = ((travel / (speed * dp(1).coerceAtLeast(1))) * 1000f)
                .toLong().coerceIn(1800L, 60000L)
            val from = when {
                direction.contains("kanan ke kiri", true) -> viewport.width.toFloat()
                direction.contains("bawah ke atas", true) -> viewport.height.toFloat()
                direction.contains("atas ke bawah", true) -> -contentHeight.toFloat()
                else -> -contentWidth.toFloat()
            }
            val to = when {
                direction.contains("kanan ke kiri", true) -> -contentWidth.toFloat()
                direction.contains("bawah ke atas", true) -> -contentHeight.toFloat()
                direction.contains("atas ke bawah", true) -> viewport.height.toFloat()
                else -> viewport.width.toFloat()
            }
            val animator = ValueAnimator.ofFloat(from, to).apply {
                this.duration = duration
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener { animation ->
                    val offset = animation.animatedValue as Float
                    if (vertical) label.translationY = offset else label.translationX = offset
                }
            }
            runningTextAnimators.add(animator)
            animator.start()
        }
        return viewport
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
        val end = if (layer.optString("type") == "Shape / Panel" && layer.optString("imageFit") == "Gradient") {
            parseColor(layer.optString("gradientEndColor", "#26364D"), start)
        } else {
            start
        }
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

    private fun createMusicWidget(layer: JSONObject): View {
        val accent = parseColor(layer.optString("musicAccentColor", "#D8AA55"), Color.rgb(216, 170, 85))
        val style = layer.optString("musicStyle", "Compact")
        val compact = style == "Compact"
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(if (compact) 6 else 12), dp(if (compact) 5 else 10), dp(if (compact) 6 else 12), dp(if (compact) 5 else 10))
            clipToPadding = true
            clipChildren = true
            background = when (style) {
                "Minimal", "Ticker", "Cover Only", "Compact" -> GradientDrawable().apply {
                    cornerRadius = dp(16).toFloat()
                    setColor(Color.argb(34, 255, 255, 255))
                }
                "Glass" -> GradientDrawable().apply {
                    cornerRadius = dp(16).toFloat()
                    setColor(Color.argb(178, 17, 24, 36))
                    setStroke(dp(1), Color.argb(100, 255, 255, 255))
                }
                "Neon" -> GradientDrawable().apply {
                    cornerRadius = dp(16).toFloat()
                    setColor(Color.rgb(15, 20, 30))
                    setStroke(dp(1), accent)
                }
                else -> GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(Color.rgb(31, 39, 53), Color.rgb(15, 22, 34))
                ).apply {
                    cornerRadius = dp(16).toFloat()
                    setStroke(dp(1), Color.argb(90, Color.red(accent), Color.green(accent), Color.blue(accent)))
                }
            }
        }
        val artFrame = FrameLayout(context).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(accent, Color.rgb(36, 50, 66))
            ).apply { cornerRadius = dp(12).toFloat() }
            clipToOutline = true
        }
        val cover = OverlayImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = artFrame.background
            contentDescription = "Album artwork"
        }
        artFrame.addView(cover, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        root.addView(artFrame, LinearLayout.LayoutParams(
            dp(if (compact) 42 else 76), dp(if (compact) 42 else 76)
        ).apply {
            marginEnd = dp(if (compact) 7 else 13)
        })
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(2), 0, dp(2))
        }
        fun textLine(size: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
            textSize = size
            includeFontPadding = false
            setTextColor(color)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        val title = textLine(if (compact) 11f else 15f, Color.WHITE, true)
        val artist = textLine(if (compact) 9f else 11f, Color.rgb(188, 197, 210))
        val requester = textLine(if (compact) 8f else 10f, accent)
        val progress = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            progressTintList = android.content.res.ColorStateList.valueOf(accent)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.argb(65, 255, 255, 255))
            visibility = View.GONE
        }
        val queue = textLine(9f, Color.rgb(166, 177, 193))
        val header = TextView(context).apply {
            text = "NOW PLAYING  •  LIVE QUEUE"
            textSize = if (compact) 7f else 8f
            includeFontPadding = false
            letterSpacing = .08f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(accent)
            maxLines = 1
        }
        body.addView(header, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(7) })
        body.addView(title)
        body.addView(artist, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(4) })
        body.addView(requester, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(7) })
        body.addView(progress, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(3)
        ).apply { topMargin = dp(8) })
        body.addView(queue, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(7) })
        root.addView(body, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.MATCH_PARENT, 1f
        ))
        root.addOnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
            val width = (right - left).coerceAtLeast(0)
            val height = (bottom - top).coerceAtLeast(0)
            if (width > 0 && height > 0) {
                val artSize = minOf(
                    dp(if (compact) 54 else 104),
                    (height - dp(if (compact) 12 else 20)).coerceAtLeast(dp(28)),
                    (width * if (compact) .28f else .34f).roundToInt().coerceAtLeast(dp(28))
                )
                val params = artFrame.layoutParams as? LinearLayout.LayoutParams
                if (params != null && (params.width != artSize || params.height != artSize)) {
                    params.width = artSize
                    params.height = artSize
                    params.marginEnd = dp(if (compact) 7 else 13)
                    artFrame.layoutParams = params
                }
            }
        }
        musicViews.add(MusicBinding(root, artFrame, cover, header, title, artist, requester, queue, progress, JSONObject(layer.toString())))
        return root
    }

    private fun updateDynamicContent() {
        val latestEvent = livePrefs.getString("latest_event", "").orEmpty()
        val eventType = livePrefs.getString("latest_event_type", "").orEmpty()
        val eventAt = livePrefs.getLong("updated_at", 0L)
        val eventPayload = runCatching { JSONObject(livePrefs.getString("latest_event_payload", "{}") ?: "{}") }.getOrDefault(JSONObject())
        val age = (System.currentTimeMillis() - eventAt).coerceAtLeast(0L)
        liveAlertViews.forEach { (view, layer) ->
            val enabled = when (eventType) {
                "gift" -> layer.optBoolean("eventGift", true)
                "gift_combo" -> layer.optBoolean("eventGiftCombo", false)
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
            val diamondCount = eventPayload.optDouble("diamondCount", 0.0)
            val giftPassesMinimum = eventType != "gift" && eventType != "gift_combo" || diamondCount >= layer.optDouble("minimumGiftValue", 1.0)
            val show = latestEvent.isNotBlank() && eventAt > 0L && age <= duration && enabled && giftPassesMinimum
            val username = eventPayload.optString("nickname", eventPayload.optString("username", "Penonton"))
            val eventName = eventType.replace('_', ' ')
            val giftName = eventPayload.optString("giftName", "")
            val coins = eventPayload.optString("diamondCount", "")
            val comment = eventPayload.optString("text", "")
            val rendered = layer.optString("alertMessageTemplate", "{username} • {event}")
                .replace("{username}", username)
                .replace("{event}", eventName)
                .replace("{gift}", giftName)
                .replace("{coins}", coins)
                .replace("{comment}", comment)
                .replace("{count}", eventPayload.optString("giftCount", ""))
                .replace("{question}", comment)
                .replace("{goal}", eventPayload.optString("goal", ""))
            if (show) {
                val simulatedPrefix = if (eventPayload.optBoolean("testOnly", false)) "TEST • " else ""
                view.text = simulatedPrefix + rendered.ifBlank { latestEvent }
                val isNewEvent = view.tag != eventAt
                if (view.visibility != View.VISIBLE || isNewEvent) {
                    view.animate().cancel()
                    view.tag = eventAt
                    view.visibility = View.VISIBLE
                    when (layer.optString("entranceAnimation", "Fade")) {
                        "Slide" -> { view.translationX = dp(28).toFloat(); view.alpha = 0f; view.animate().translationX(0f).alpha(1f).setDuration(260L).start() }
                        "Scale", "Bounce" -> { view.scaleX = 0.82f; view.scaleY = 0.82f; view.alpha = 0f; view.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(if (layer.optString("entranceAnimation") == "Bounce") 420L else 240L).start() }
                        else -> { view.alpha = 0f; view.animate().alpha(1f).setDuration(240L).start() }
                    }
                }
            } else if (view.visibility == View.VISIBLE) {
                view.animate().cancel()
                val exit = view.animate().alpha(0f).setDuration(220L)
                if (layer.optString("exitAnimation", "Fade") == "Slide") exit.translationX(dp(24).toFloat())
                exit.withEndAction { view.visibility = View.GONE; view.translationX = 0f; view.alpha = 1f; view.scaleX = 1f; view.scaleY = 1f }.start()
            }
        }
        val snapshot = runCatching { JSONObject(queuePrefs.getString("snapshot", "{}") ?: "{}") }.getOrDefault(JSONObject())
        val current = snapshot.optJSONObject("current")
        val titleText = current?.optString("title", "").orEmpty().ifBlank { playbackPrefs.getString("title", "").orEmpty() }
        val artistText = current?.optString("artist", "").orEmpty().ifBlank { playbackPrefs.getString("artist", "").orEmpty() }
        val requesterText = current?.optString("requester", "").orEmpty().ifBlank { playbackPrefs.getString("requester", "").orEmpty() }
        val upcoming = snapshot.optJSONArray("queue") ?: JSONArray()
        musicViews.forEach { binding ->
            val layer = binding.layer
            val hasTrack = titleText.isNotBlank()
            binding.root.visibility = if (hasTrack) View.VISIBLE else View.GONE
            if (!hasTrack) return@forEach
            val style = layer.optString("musicStyle", "Spotify")
            val accent = parseColor(layer.optString("musicAccentColor", "#D8AA55"), Color.rgb(216, 170, 85))
            val showCover = layer.optBoolean("musicShowCover", true)
            binding.artFrame.visibility = if (showCover) View.VISIBLE else View.GONE
            binding.cover.visibility = View.VISIBLE
            binding.cover.background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(accent) }
            val english = context.getSharedPreferences("geozen_setup", Context.MODE_PRIVATE)
                .getString("language", "id") == "en"
            binding.header.text = if (english) "NOW PLAYING  •  LIVE QUEUE" else "SEDANG DIPUTAR  •  ANTREAN LIVE"
            binding.header.visibility = if (style == "Cover Only") View.GONE else View.VISIBLE
            val artworkUrl = current?.optString("artworkUrl", "").orEmpty()
                .ifBlank { current?.optString("thumbnail", "").orEmpty() }
                .ifBlank { playbackPrefs.getString("artwork_url", "").orEmpty() }
            if (binding.cover.tag != artworkUrl) {
                binding.cover.tag = artworkUrl
                binding.cover.setImageDrawable(null)
                if (isValidHttpsSourceUrl(artworkUrl)) loadRemoteImage(artworkUrl, binding.cover)
            }
            binding.title.text = titleText
            binding.title.visibility = if (layer.optBoolean("musicShowTitle", true)) View.VISIBLE else View.GONE
            binding.artist.text = artistText
            binding.artist.visibility = if (layer.optBoolean("musicShowArtist", true)) View.VISIBLE else View.GONE
            binding.requester.text = (if (english) "Requested by " else "Diminta oleh ") + requesterText
            binding.requester.visibility = if (layer.optBoolean("musicShowRequester", true) && requesterText.isNotBlank()) View.VISIBLE else View.GONE
            val durationMs = playbackPrefs.getLong(
                "duration_ms",
                current?.optLong("durationMs", 0L)?.takeIf { it > 0L }
                    ?: ((current?.optDouble("durationSeconds", 0.0) ?: 0.0) * 1000.0).toLong()
            )
            val positionMs = playbackPrefs.getLong("position_ms", current?.optLong("positionMs", 0L) ?: 0L)
            val progressVisible = layer.optBoolean("musicShowProgress", false) && durationMs > 0L
            binding.progress.visibility = if (progressVisible) View.VISIBLE else View.GONE
            if (progressVisible) binding.progress.progress = ((positionMs.toFloat() / durationMs).coerceIn(0f, 1f) * 1000f).roundToInt()
            val count = layer.optInt("musicQueueCount", 3).coerceIn(0, 10)
            val upcomingLines = (0 until minOf(count, upcoming.length())).mapNotNull { index ->
                upcoming.optJSONObject(index)?.let { (index + 1).toString() + ". " + it.optString("title", "Unknown track") }
            }
            binding.queue.text = if (style == "Ticker") upcomingLines.joinToString("   •   ") else upcomingLines.joinToString("\n")
            binding.queue.visibility = if (upcomingLines.isEmpty()) View.GONE else View.VISIBLE
            if (style == "Cover Only") {
                binding.title.visibility = View.GONE
                binding.artist.visibility = View.GONE
                binding.requester.visibility = View.GONE
                binding.progress.visibility = View.GONE
                binding.queue.visibility = View.GONE
            }
        }
    }

    internal fun release() {
        mainHandler.removeCallbacks(refreshDynamicContent)
        runningTextAnimators.forEach { runCatching { it.cancel() } }
        runningTextAnimators.clear()
        webViews.forEach { runCatching { it.stopLoading(); it.destroy() } }
        imageExecutor.shutdownNow()
        remoteImageRequests.clear()
        webViews.clear()
        cameraBindings.groupBy({ it.first }, { it.second }).forEach { (provider, useCases) ->
            runCatching { provider.unbind(*useCases.toTypedArray()) }
        }
        cameraBindings.clear()
        cameraOwners.forEach { runCatching { it.destroy() } }
        cameraOwners.clear()
        screenCaptureViews.forEach { runCatching { it.release() } }
        screenCaptureViews.clear()
        liveAlertViews.clear()
        musicViews.clear()
        removeAllViews()
    }

    private fun loadRemoteImage(url: String, target: OverlayImageView) {
        if (!isValidHttpsSourceUrl(url) || !remoteImageRequests.add(url)) return
        imageExecutor.execute {
            val bitmap = runCatching {
                val connection = URL(url).openConnection() as java.net.HttpURLConnection
                connection.connectTimeout = 8000
                connection.readTimeout = 12000
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("Accept", "image/*")
                connection.connect()
                try {
                    if (connection.responseCode !in 200..299) return@runCatching null
                    val type = connection.contentType.orEmpty().lowercase()
                    if (!type.startsWith("image/")) return@runCatching null
                    connection.inputStream.use { stream ->
                        val bytes = stream.readBytes()
                        if (bytes.isEmpty() || bytes.size > 12 * 1024 * 1024) return@runCatching null
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
                        var sample = 1
                        while (maxOf(bounds.outWidth / sample, bounds.outHeight / sample) > 2048) sample *= 2
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
                            inSampleSize = sample
                            inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
                        })
                    }
                } finally {
                    connection.disconnect()
                }
            }.getOrNull()
            mainHandler.post {
                if (bitmap != null && target.parent != null) target.setImageBitmap(bitmap)
                remoteImageRequests.remove(url)
            }
        }
    }

    private fun parseColor(value: String, fallback: Int): Int =
        runCatching { Color.parseColor(value) }.getOrDefault(fallback)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()
    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).roundToInt()
}


/**
 * MediaProjection source embedded in the actual Screen/Game Capture element.
 * One VirtualDisplay is created per projection session and resized on display
 * rotation. The texture is aspect-fitted and clipped to the configured overlay.
 */
private class ScreenCaptureElementView(
    context: Context,
    private val projection: MediaProjection
) : FrameLayout(context) {

    private val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
    private val callbackThread = HandlerThread("geozen-screen-capture").apply { start() }
    private val callbackHandler = Handler(callbackThread.looper)
    private val textureView = TextureView(context)
    private var captureSurface: Surface? = null
    private var captureDisplay: VirtualDisplay? = null
    private var captureTexture: SurfaceTexture? = null
    private var sourceWidth = 0
    private var sourceHeight = 0
    @Volatile private var projectionStopped = false
    @Volatile private var released = false

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            projectionStopped = true
            releaseVirtualDisplay()
            post { setBackgroundColor(Color.BLACK) }
        }

        override fun onCapturedContentResize(width: Int, height: Int) {
            updateCaptureSize(width, height)
        }
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) {
                val metrics = DisplayMetrics()
                displayManager.getDisplay(displayId)?.getRealMetrics(metrics)
                if (metrics.widthPixels > 0 && metrics.heightPixels > 0) {
                    updateCaptureSize(metrics.widthPixels, metrics.heightPixels)
                }
            }
        }
    }

    init {
        setBackgroundColor(Color.BLACK)
        clipChildren = true
        clipToPadding = true
        textureView.isOpaque = true
        textureView.setBackgroundColor(Color.BLACK)
        addView(
            textureView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        val metrics = DisplayMetrics()
        displayManager.getDisplay(Display.DEFAULT_DISPLAY)?.getRealMetrics(metrics)
        val fallback = context.resources.displayMetrics
        sourceWidth = evenDimension(metrics.widthPixels.takeIf { it > 0 } ?: fallback.widthPixels)
        sourceHeight = evenDimension(metrics.heightPixels.takeIf { it > 0 } ?: fallback.heightPixels)
        projection.registerCallback(projectionCallback, callbackHandler)
        displayManager.registerDisplayListener(displayListener, callbackHandler)
        textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
                attachCaptureSurface(surfaceTexture)
                updateFitTransform()
            }
            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                updateFitTransform()
            }
            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean = false
        }
    }

    private fun attachCaptureSurface(surfaceTexture: SurfaceTexture) {
        if (released || projectionStopped || captureDisplay != null) return
        captureTexture = surfaceTexture
        runCatching {
            surfaceTexture.setDefaultBufferSize(sourceWidth, sourceHeight)
            val surface = Surface(surfaceTexture)
            captureSurface = surface
            captureDisplay = projection.createVirtualDisplay(
                "GEOZEN overlay screen",
                sourceWidth,
                sourceHeight,
                resources.displayMetrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                surface,
                object : VirtualDisplay.Callback() {},
                callbackHandler
            ) ?: throw IllegalStateException("MediaProjection virtual display unavailable")
        }.onFailure {
            android.util.Log.e("GEOZEN.ScreenCapture", "Unable to start capture element", it)
            setBackgroundColor(Color.BLACK)
        }
    }

    private fun updateCaptureSize(width: Int, height: Int) {
        if (released || projectionStopped || width < 2 || height < 2) return
        val nextWidth = evenDimension(width)
        val nextHeight = evenDimension(height)
        if (nextWidth == sourceWidth && nextHeight == sourceHeight) {
            post { updateFitTransform() }
            return
        }
        sourceWidth = nextWidth
        sourceHeight = nextHeight
        runCatching {
            val texture = captureTexture ?: return@runCatching
            texture.setDefaultBufferSize(nextWidth, nextHeight)
            val nextSurface = Surface(texture)
            captureDisplay?.resize(nextWidth, nextHeight, resources.displayMetrics.densityDpi)
            captureDisplay?.setSurface(nextSurface)
            val previousSurface = captureSurface
            captureSurface = nextSurface
            previousSurface?.release()
        }.onFailure {
            android.util.Log.w("GEOZEN.ScreenCapture", "Unable to resize capture element", it)
        }
        post { updateFitTransform() }
    }

    private fun updateFitTransform() {
        if (width <= 0 || height <= 0 || sourceWidth <= 0 || sourceHeight <= 0) return
        val scale = minOf(width.toFloat() / sourceWidth, height.toFloat() / sourceHeight)
        val offsetX = (width - sourceWidth * scale) / 2f
        val offsetY = (height - sourceHeight * scale) / 2f
        val transform = android.graphics.Matrix().apply {
            setScale(scale, scale)
            postTranslate(offsetX, offsetY)
        }
        textureView.setTransform(transform)
    }

    private fun releaseVirtualDisplay() {
        runCatching { captureDisplay?.release() }
        captureDisplay = null
        runCatching { captureSurface?.release() }
        captureSurface = null
    }

    fun release() {
        if (released) return
        released = true
        runCatching { displayManager.unregisterDisplayListener(displayListener) }
        runCatching { projection.unregisterCallback(projectionCallback) }
        releaseVirtualDisplay()
        runCatching { captureTexture?.release() }
        captureTexture = null
        callbackThread.quitSafely()
    }

    private fun evenDimension(value: Int): Int = (value.coerceAtLeast(2) / 2) * 2
}