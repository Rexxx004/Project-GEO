package com.geozen.live

import android.content.Context
import android.graphics.Color
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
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
import android.util.TypedValue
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
    private val reusableCaptureView: View? = null,
    private val externalScreenCapture: Boolean = false
) : FrameLayout(context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val imageExecutor = Executors.newSingleThreadExecutor { task -> Thread(task, "geozen-overlay-images").apply { isDaemon = true } }
    private val remoteImageRequests = mutableSetOf<String>()
    private val webViews = mutableListOf<WebView>()
    private val screenCaptureViews = mutableListOf<ScreenCaptureElementView>()
    private var configuredCaptureView: ScreenCaptureElementView? = null
    private var configuredCaptureLayoutParams: LayoutParams? = null
    private var captureSourceDeclared = false

    internal val hasScreenCaptureSource: Boolean
        get() = captureSourceDeclared
    internal val hasActiveScreenCaptureSource: Boolean
        get() = externalScreenCapture || configuredCaptureView != null
    internal val isScreenCaptureFrameReady: Boolean
        get() = externalScreenCapture || configuredCaptureView?.isFirstFrameReady == true
    internal val screenCaptureFailureReason: String?
        get() = configuredCaptureView?.captureFailureReason
    private val cameraBindings = mutableListOf<Pair<ProcessCameraProvider, Preview>>()
    private val cameraOwners = mutableListOf<CameraLifecycleOwner>()
    private val runningTextAnimators = mutableListOf<ValueAnimator>()
    private val liveAlertViews = mutableListOf<Pair<TextView, JSONObject>>()
    private data class MusicBinding(
        val container: FrameLayout,
        val artFrame: FrameLayout?,
        val cover: OverlayImageView?,
        val badgeRow: View?,
        val badgeDot: View?,
        val header: TextView?,
        val title: TextView?,
        val artist: TextView?,
        val requester: TextView?,
        val queue: TextView?,
        val progress: ProgressBar?,
        val segmentedProgress: SegmentedProgressOverlayView?,
        val timeRow: View?,
        val elapsedLabel: TextView?,
        val durationLabel: TextView?,
        val eqView: View?,
        val tiktokDiscView: View?,
        val animatables: List<AnimatableMusicView>,
        val layer: JSONObject
    )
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
        setBackgroundColor(if (externalScreenCapture) Color.TRANSPARENT else Color.BLACK)
        clipChildren = true
        clipToPadding = true
        buildPreset()
        if (externalScreenCapture) measureAndLayout()
        mainHandler.post(refreshDynamicContent)
    }

    internal fun measureAndLayout() {
        val widthSpec = MeasureSpec.makeMeasureSpec(outputWidth.coerceAtLeast(1), MeasureSpec.EXACTLY)
        val heightSpec = MeasureSpec.makeMeasureSpec(outputHeight.coerceAtLeast(1), MeasureSpec.EXACTLY)
        measure(widthSpec, heightSpec)
        layout(0, 0, outputWidth.coerceAtLeast(1), outputHeight.coerceAtLeast(1))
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
            val type = layer.optString("type", "Text")
            val isCaptureSource = type == "Screen Capture" || type == "Game Capture"
            if (isCaptureSource) captureSourceDeclared = true
            if (!layer.optBoolean("visible", true)) continue
            if (isCaptureSource && captureSourceAdded) continue
            if (isCaptureSource) captureSourceAdded = true

            val x = layer.optDouble("x", 0.08).toFloat().coerceIn(0f, 1f)
            val y = layer.optDouble("y", 0.12).toFloat().coerceIn(0f, 1f)
            val normalizedWidth = layer.optDouble("width", 0.42).toFloat().coerceIn(0.01f, 1f)
            val normalizedHeight = layer.optDouble("height", 0.12).toFloat().coerceIn(0.01f, 1f)
            val childWidth = (outputWidth * normalizedWidth).roundToInt().coerceIn(1, outputWidth)
            val childHeight = (outputHeight * normalizedHeight).roundToInt().coerceIn(1, outputHeight)
            val scale = layer.optDouble("scale", 1.0).toFloat().coerceIn(0.1f, 4f)
            val displayWidth = (childWidth * scale).roundToInt().coerceAtLeast(1)
            val displayHeight = (childHeight * scale).roundToInt().coerceAtLeast(1)
            val left = (outputWidth * x).roundToInt().coerceIn(0, (outputWidth - displayWidth).coerceAtLeast(0))
            val top = (outputHeight * y).roundToInt().coerceIn(0, (outputHeight - displayHeight).coerceAtLeast(0))

            val view = if (isCaptureSource) {
                if (externalScreenCapture) createCaptureFrameDecoration(layer) else createScreenCaptureView()
            } else createLayerView(layer, type)
            view ?: continue
            if (type in setOf("Image / Logo", "Camera", "Browser Source")) {
                applyChromaKeyEffect(
                    view,
                    layer.optBoolean("chromaKeyEnabled", false),
                    layer.optString("chromaKeyColor", "#00FF00"),
                    layer.optDouble("chromaKeyThreshold", 0.22).toFloat(),
                    layer.optDouble("chromaKeySoftness", 0.10).toFloat()
                )
            }
            view.alpha = layer.optDouble("opacity", 1.0).toFloat().coerceIn(0f, 1f)
            view.rotation = layer.optDouble("rotation", 0.0).toFloat()

            val layerLayoutParams = LayoutParams(displayWidth, displayHeight, Gravity.TOP or Gravity.START).apply {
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

    /**
     * The game pixels are already composited by ScreenCaptureFrameFilterRender.
     * This transparent view only draws the capture frame's configured border,
     * so it cannot cover the screen image.
     */
    private fun createCaptureFrameDecoration(layer: JSONObject): View {
        val strokeWidth = dp(layer.optDouble("borderWidth", 0.0).toFloat().coerceIn(0f, 16f)).toFloat()
        val strokeColor = parseColor(layer.optString("borderColor", "#E0B15A"), Color.rgb(224, 177, 90))
        val radius = dp(layer.optDouble("cornerRadius", 0.0).toFloat().coerceIn(0f, 96f)).toFloat()
        return object : View(context) {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = strokeColor
                this.strokeWidth = strokeWidth
            }
            private val bounds = RectF()
            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                if (strokeWidth <= 0f || width <= 0 || height <= 0) return
                val inset = strokeWidth / 2f
                bounds.set(inset, inset, width - inset, height - inset)
                canvas.drawRoundRect(bounds, radius, radius, paint)
            }
        }.apply {
            setBackgroundColor(Color.TRANSPARENT)
            setWillNotDraw(false)
        }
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
                        // Match Overlay Editor preview: Fill and Crop both preserve image
                        // aspect ratio while filling the layer bounds and clipping excess.
                        "fill", "crop" -> ImageView.ScaleType.CENTER_CROP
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
            "Music Widget", "Song Request" -> createMusicWidget(layer)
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
            val layerScale = layer.optDouble("scale", 1.0).toFloat().coerceIn(0.1f, 4f)
            val layerHeightPx = outputHeight * layer.optDouble("height", 0.12).toFloat().coerceIn(0.01f, 1f) * layerScale
            val resolvedMaxLines = (layerHeightPx / (canvasTextSize(baseSize) * 1.25f)).toInt().coerceIn(1, 8)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, canvasTextSize(baseSize))
            setTextColor(parseColor(layer.optString("textColor", "#FFFFFF"), Color.WHITE))
            includeFontPadding = false
            val bold = layer.optBoolean("textBold", false)
            val family = when (layer.optString("fontFamily", "Default")) {
                "Sans Serif" -> Typeface.SANS_SERIF
                "Serif" -> Typeface.SERIF
                "Monospace" -> Typeface.MONOSPACE
                else -> Typeface.DEFAULT
            }
            typeface = Typeface.create(family, if (bold) Typeface.BOLD else Typeface.NORMAL)
            gravity = when (layer.optString("textAlignment", "Kiri")) {
                "Tengah" -> Gravity.CENTER
                "Kanan" -> Gravity.END or Gravity.CENTER_VERTICAL
                else -> Gravity.START or Gravity.CENTER_VERTICAL
            }
            maxLines = if (marquee) 1 else layer.optInt("maxLines", resolvedMaxLines).coerceIn(1, 8)
            ellipsize = if (marquee) android.text.TextUtils.TruncateAt.MARQUEE else android.text.TextUtils.TruncateAt.END
            setPadding(dp(7), dp(5), dp(7), dp(5))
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
        var animationStarted = false
        lateinit var layoutListener: View.OnLayoutChangeListener
        fun startAnimationWhenReady() {
            if (animationStarted || viewport.width <= 0 || viewport.height <= 0) return
            animationStarted = true
            viewport.removeOnLayoutChangeListener(layoutListener)
            label.measure(
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(viewport.height, View.MeasureSpec.AT_MOST)
            )
            val contentWidth = label.measuredWidth.coerceAtLeast(1)
            val contentHeight = label.measuredHeight.coerceAtLeast(1)
            val direction = layer.optString("scrollDirection", "Kanan ke kiri")
            val vertical = direction.contains("atas", true) || direction.contains("bawah", true)
            label.layoutParams = FrameLayout.LayoutParams(
                if (vertical) ViewGroup.LayoutParams.MATCH_PARENT else contentWidth,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_VERTICAL
            )
            if (direction.equals("Diam", true)) return
            val travel = if (vertical) contentHeight + viewport.height else contentWidth + viewport.width
            if (travel <= 0) return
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
        layoutListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            startAnimationWhenReady()
        }
        viewport.addOnLayoutChangeListener(layoutListener)
        viewport.post { startAnimationWhenReady() }
        return viewport
    }

    private fun placeholder(label: String): TextView =
        TextView(context).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_PX, canvasTextSize(10f))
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
        val bgOpacity = layer.optDouble("musicBgOpacity", 0.92).toFloat().coerceIn(0f, 1f)
        val rawRadiusDp = layer.optDouble("musicCornerRadius", 16.0).toFloat()
        val scale = layer.optDouble("scale", 1.0).toFloat().coerceIn(0.1f, 4f)
        fun widgetDp(value: Number): Int = dp(value.toFloat() * scale)
        fun widgetTextSize(value: Float): Float = canvasTextSize(value * scale)
        val resolvedRadiusDp = when (style) {
            "Island" -> 48f
            "Cyberpunk" -> rawRadiusDp.coerceIn(2f, 10f)
            "Minimal" -> 6f
            else -> rawRadiusDp.coerceIn(0f, 48f)
        }
        val radiusPx = widgetDp(resolvedRadiusDp).toFloat()
        val availableWidthDp = outputWidth * layer.optDouble("width", 0.42).toFloat().coerceIn(0.01f, 1f) * scale / resources.displayMetrics.density
        val availableHeightDp = outputHeight * layer.optDouble("height", 0.12).toFloat().coerceIn(0.01f, 1f) * scale / resources.displayMetrics.density
        val compact = style == "Compact" || availableWidthDp < 140f || availableHeightDp < 64f
        val rose = Color.parseColor("#FE2C55")
        val cyan = Color.parseColor("#25F4EE")
        val animatables = mutableListOf<AnimatableMusicView>()

        val container = FrameLayout(context).apply {
            clipChildren = true
            clipToPadding = false
            background = MusicWidgetStyleDrawable(style, accent, bgOpacity, radiusPx, canvasScale * scale)
        }

        // Cover Only full-bleed layout
        if (style == "Cover Only") {
            val artFrame = FrameLayout(context).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(accent, Color.rgb(31, 41, 55))
                ).apply { cornerRadius = radiusPx }
                clipToOutline = true
            }
            val cover = OverlayImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                contentDescription = "Album artwork"
            }
            artFrame.addView(cover, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            container.addView(artFrame, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

            val liveDot = View(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(accent)
                    setStroke(widgetDp(1), Color.BLACK)
                }
            }
            container.addView(liveDot, LayoutParams(widgetDp(9), widgetDp(9), Gravity.TOP or Gravity.END).apply {
                topMargin = widgetDp(6)
                marginEnd = widgetDp(6)
            })
            val progress = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 1000
                progressTintList = android.content.res.ColorStateList.valueOf(accent)
                progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.argb(120, 0, 0, 0))
            }
            container.addView(progress, LayoutParams(LayoutParams.MATCH_PARENT, widgetDp(3), Gravity.BOTTOM))
            musicViews.add(
                MusicBinding(
                    container = container, artFrame = artFrame, cover = cover,
                    badgeRow = liveDot, badgeDot = liveDot, header = null,
                    title = null, artist = null, requester = null, queue = null,
                    progress = progress, segmentedProgress = null,
                    timeRow = null, elapsedLabel = null, durationLabel = null,
                    eqView = null, tiktokDiscView = null,
                    animatables = animatables, layer = JSONObject(layer.toString())
                )
            )
            return container
        }

        // Cyberpunk corner HUD brackets
        if (style == "Cyberpunk") {
            container.addView(
                CyberBracketOverlayView(context, cyan, accent),
                LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
            )
        }

        // Ticker ultra-thin strip layout
        if (style == "Ticker") {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(widgetDp(10), widgetDp(4), widgetDp(10), widgetDp(4))
            }
            val badgeCircle = TextView(context).apply {
                text = "♪"
                setTextSize(TypedValue.COMPLEX_UNIT_PX, widgetTextSize(13f))
                gravity = Gravity.CENTER
                setTextColor(Color.rgb(14, 16, 23))
                typeface = Typeface.DEFAULT_BOLD
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(accent)
                }
            }
            row.addView(badgeCircle, LinearLayout.LayoutParams(widgetDp(26), widgetDp(26)).apply { marginEnd = widgetDp(8) })
            val stripLabel = TextView(context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_PX, widgetTextSize(11f))
                setTextColor(Color.WHITE)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                includeFontPadding = false
            }
            row.addView(stripLabel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val eqView = EqualizerOverlayView(context, accent, 4).also { animatables.add(it) }
            row.addView(eqView, LinearLayout.LayoutParams(widgetDp(22), widgetDp(14)).apply { marginStart = widgetDp(8) })
            container.addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            musicViews.add(
                MusicBinding(
                    container = container, artFrame = null, cover = null,
                    badgeRow = null, badgeDot = null, header = null,
                    title = stripLabel, artist = null, requester = null, queue = null,
                    progress = null, segmentedProgress = null,
                    timeRow = null, elapsedLabel = null, durationLabel = null,
                    eqView = eqView, tiktokDiscView = null,
                    animatables = animatables, layer = JSONObject(layer.toString())
                )
            )
            return container
        }

        // Standard horizontal card (supports TikTok LIVE, Island, Vinyl, Waveform, Cyberpunk, Retro Cassette, Aurora, Apple Glow, Spotify, Glass, Neon, Compact, Minimal)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(widgetDp(if (compact) 7 else 11), widgetDp(if (compact) 5 else 8), widgetDp(if (compact) 7 else 11), widgetDp(if (compact) 5 else 8))
            clipChildren = true
            clipToPadding = true
        }
        container.addView(root, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        var artFrame: FrameLayout? = null
        var cover: OverlayImageView? = null
        var vinylMain: VinylDiscOverlayView? = null
        var cassetteMain: CassetteReelOverlayView? = null

        when (style) {
            "Minimal" -> {
                val bar = View(context).apply {
                    background = GradientDrawable().apply {
                        cornerRadius = widgetDp(4).toFloat()
                        setColor(accent)
                    }
                }
                root.addView(bar, LinearLayout.LayoutParams(widgetDp(4), ViewGroup.LayoutParams.MATCH_PARENT).apply {
                    topMargin = widgetDp(6)
                    bottomMargin = widgetDp(6)
                    marginEnd = widgetDp(10)
                })
            }
            "Vinyl" -> {
                val vinyl = VinylDiscOverlayView(context, accent).also {
                    vinylMain = it
                    animatables.add(it)
                }
                root.addView(vinyl, LinearLayout.LayoutParams(widgetDp(64), widgetDp(64)).apply { marginEnd = widgetDp(11) })
            }
            "Retro Cassette" -> {
                val cassette = CassetteReelOverlayView(context, accent).also {
                    cassetteMain = it
                    animatables.add(it)
                }
                root.addView(cassette, LinearLayout.LayoutParams(widgetDp(74), widgetDp(50)).apply { marginEnd = widgetDp(11) })
            }
            else -> {
                val isCircleArt = style == "Island" || style == "TikTok LIVE"
                val artCorner = when {
                    isCircleArt -> widgetDp(999).toFloat()
                    style == "Cyberpunk" -> widgetDp(5).toFloat()
                    else -> widgetDp(10).toFloat()
                }
                val frame = FrameLayout(context).apply {
                    background = GradientDrawable(
                        GradientDrawable.Orientation.TL_BR,
                        when (style) {
                            "TikTok LIVE" -> intArrayOf(rose, Color.rgb(31, 36, 54), cyan)
                            "Aurora" -> intArrayOf(applyMusicAlpha(Color.WHITE, 0.30f), accent)
                            else -> intArrayOf(accent, Color.rgb(35, 50, 71))
                        }
                    ).apply {
                        cornerRadius = artCorner
                        if (style == "TikTok LIVE" || style == "Neon") {
                            setStroke(widgetDp(1), applyMusicAlpha(Color.WHITE, 0.45f))
                        }
                    }
                    clipToOutline = true
                }
                val img = OverlayImageView(context).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    contentDescription = "Album artwork"
                }
                frame.addView(img, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
                artFrame = frame
                cover = img
                root.addView(frame, LinearLayout.LayoutParams(
                    widgetDp(if (compact) 42 else 68),
                    widgetDp(if (compact) 42 else 68)
                ).apply { marginEnd = widgetDp(if (compact) 7 else 11) })
            }
        }

        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }

        // Badge row: dot + status label
        val badgeRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val badgeDot = View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (style == "TikTok LIVE") rose else accent)
            }
        }
        val header = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_PX, widgetTextSize(if (compact) 7f else 8f))
            includeFontPadding = false
            letterSpacing = 0.08f
            typeface = Typeface.create(
                if (style == "Cyberpunk" || style == "Retro Cassette") "monospace" else "sans-serif-medium",
                Typeface.BOLD
            )
            setTextColor(
                when (style) {
                    "Aurora" -> applyMusicAlpha(Color.WHITE, 0.92f)
                    "TikTok LIVE" -> cyan
                    else -> accent
                }
            )
            maxLines = 1
        }
        badgeRow.addView(badgeDot, LinearLayout.LayoutParams(widgetDp(5), widgetDp(5)).apply { marginEnd = widgetDp(5) })
        badgeRow.addView(header)

        fun textLine(size: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_PX, widgetTextSize(size))
            includeFontPadding = false
            setTextColor(color)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }

        val title = textLine(if (compact) 11f else if (style == "Island") 12.5f else 14f, Color.WHITE, true)
        val artist = textLine(
            if (compact) 9f else 10.5f,
            if (style == "Aurora") applyMusicAlpha(Color.WHITE, 0.85f) else applyMusicAlpha(Color.WHITE, 0.72f)
        )
        val requester = textLine(
            if (compact) 8f else 9f,
            if (style == "Aurora") applyMusicAlpha(Color.WHITE, 0.92f) else accent,
            bold = true
        )
        val progress: ProgressBar?
        val segmentedProgress: SegmentedProgressOverlayView?
        if (style == "Cyberpunk") {
            progress = null
            segmentedProgress = SegmentedProgressOverlayView(context, accent).apply { visibility = View.GONE }
        } else {
            segmentedProgress = null
            progress = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 1000
                progressTintList = android.content.res.ColorStateList.valueOf(
                    when (style) {
                        "TikTok LIVE" -> rose
                        "Aurora" -> cyan
                        else -> accent
                    }
                )
                progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.argb(56, 255, 255, 255))
                visibility = View.GONE
            }
        }
        val timeRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
        }
        val elapsedLabel = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_PX, widgetTextSize(7.5f))
            typeface = Typeface.MONOSPACE
            setTextColor(applyMusicAlpha(Color.WHITE, 0.65f))
            includeFontPadding = false
        }
        val durationLabel = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_PX, widgetTextSize(7.5f))
            typeface = Typeface.MONOSPACE
            setTextColor(applyMusicAlpha(Color.WHITE, 0.65f))
            includeFontPadding = false
            gravity = Gravity.END
        }
        timeRow.addView(elapsedLabel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        timeRow.addView(durationLabel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val queue = textLine(8.5f, Color.rgb(166, 177, 193))

        body.addView(badgeRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = widgetDp(3) })
        body.addView(title)
        body.addView(artist, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = widgetDp(2) })
        body.addView(requester, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = widgetDp(2) })
        val progressView = segmentedProgress ?: progress
        if (progressView != null) {
            body.addView(progressView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, widgetDp(3.5f)).apply { topMargin = widgetDp(5) })
        }
        body.addView(timeRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = widgetDp(2) })
        body.addView(queue, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = widgetDp(3) })

        root.addView(body, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        // Right-side flair: TikTok mini spinning disc or animated equalizer bars
        var tiktokDiscView: View? = null
        var eqView: View? = null
        if (style == "TikTok LIVE") {
            val disc = VinylDiscOverlayView(context, rose).also { animatables.add(it) }
            tiktokDiscView = disc
            root.addView(disc, LinearLayout.LayoutParams(widgetDp(42), widgetDp(42)).apply { marginStart = widgetDp(8) })
        } else if (style in listOf("Waveform", "Island", "Neon", "Cyberpunk", "Spotify", "Apple Glow", "Aurora")) {
            val eqColor = when (style) {
                "Aurora" -> Color.WHITE
                "Cyberpunk" -> cyan
                else -> accent
            }
            val eq = EqualizerOverlayView(context, eqColor, if (style == "Waveform") 5 else 4).also { animatables.add(it) }
            eqView = eq
            root.addView(eq, LinearLayout.LayoutParams(widgetDp(24), widgetDp(22)).apply { marginStart = widgetDp(8) })
        }

        // Responsive artwork & disc sizing on layout changes
        container.addOnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
            val w = (right - left).coerceAtLeast(0)
            val h = (bottom - top).coerceAtLeast(0)
            if (w <= 0 || h <= 0) return@addOnLayoutChangeListener
            val baseSize = minOf(
                widgetDp(if (compact) 52 else 92),
                (h - widgetDp(if (compact) 10 else 16)).coerceAtLeast(widgetDp(24)),
                (w * if (compact) 0.26f else 0.30f).roundToInt().coerceAtLeast(widgetDp(24))
            )
            artFrame?.let { af ->
                val p = af.layoutParams as? LinearLayout.LayoutParams
                if (p != null && (p.width != baseSize || p.height != baseSize)) {
                    p.width = baseSize
                    p.height = baseSize
                    af.layoutParams = p
                }
            }
            vinylMain?.let { vn ->
                val p = vn.layoutParams as? LinearLayout.LayoutParams
                if (p != null && (p.width != baseSize || p.height != baseSize)) {
                    p.width = baseSize
                    p.height = baseSize
                    vn.layoutParams = p
                }
            }
            cassetteMain?.let { cs ->
                val cw = (baseSize * 1.18f).roundToInt()
                val ch = (baseSize * 0.80f).roundToInt()
                val p = cs.layoutParams as? LinearLayout.LayoutParams
                if (p != null && (p.width != cw || p.height != ch)) {
                    p.width = cw
                    p.height = ch
                    cs.layoutParams = p
                }
            }
            tiktokDiscView?.let { td ->
                val ds = (baseSize * 0.64f).roundToInt().coerceAtLeast(widgetDp(22))
                val p = td.layoutParams as? LinearLayout.LayoutParams
                if (p != null && (p.width != ds || p.height != ds)) {
                    p.width = ds
                    p.height = ds
                    td.layoutParams = p
                }
            }
        }

        musicViews.add(
            MusicBinding(
                container = container,
                artFrame = artFrame,
                cover = cover,
                badgeRow = badgeRow,
                badgeDot = badgeDot,
                header = header,
                title = title,
                artist = artist,
                requester = requester,
                queue = queue,
                progress = progress,
                segmentedProgress = segmentedProgress,
                timeRow = timeRow,
                elapsedLabel = elapsedLabel,
                durationLabel = durationLabel,
                eqView = eqView,
                tiktokDiscView = tiktokDiscView,
                animatables = animatables,
                layer = JSONObject(layer.toString())
            )
        )
        return container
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
                    if (externalScreenCapture) {
                        // Unattached Service views drawn via AndroidViewFilterRender do not drive
                        // Window-backed ViewPropertyAnimator; show immediately at full opacity.
                        view.alpha = 1f
                        view.translationX = 0f
                        view.scaleX = 1f
                        view.scaleY = 1f
                    } else {
                        when (layer.optString("entranceAnimation", "Fade")) {
                            "Slide" -> { view.translationX = dp(28).toFloat(); view.alpha = 0f; view.animate().translationX(0f).alpha(1f).setDuration(260L).start() }
                            "Scale", "Bounce" -> { view.scaleX = 0.82f; view.scaleY = 0.82f; view.alpha = 0f; view.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(if (layer.optString("entranceAnimation") == "Bounce") 420L else 240L).start() }
                            else -> { view.alpha = 0f; view.animate().alpha(1f).setDuration(240L).start() }
                        }
                    }
                }
            } else if (view.visibility == View.VISIBLE) {
                view.animate().cancel()
                if (externalScreenCapture) {
                    view.visibility = View.GONE
                    view.translationX = 0f
                    view.alpha = 1f
                    view.scaleX = 1f
                    view.scaleY = 1f
                } else {
                    val exit = view.animate().alpha(0f).setDuration(220L)
                    if (layer.optString("exitAnimation", "Fade") == "Slide") exit.translationX(dp(24).toFloat())
                    exit.withEndAction { view.visibility = View.GONE; view.translationX = 0f; view.alpha = 1f; view.scaleX = 1f; view.scaleY = 1f }.start()
                }
            }
        }
        val snapshot = runCatching { JSONObject(queuePrefs.getString("snapshot", "{}") ?: "{}") }.getOrDefault(JSONObject())
        val current = snapshot.optJSONObject("current")
        val titleText = current?.optString("title", "").orEmpty().ifBlank { playbackPrefs.getString("title", "").orEmpty() }
        val artistText = current?.optString("artist", "").orEmpty().ifBlank { playbackPrefs.getString("artist", "").orEmpty() }
        val requesterText = current?.optString("requester", "").orEmpty().ifBlank { playbackPrefs.getString("requester", "").orEmpty() }
        val upcoming = snapshot.optJSONArray("queue") ?: JSONArray()
        val isPlayingNow = playbackPrefs.getBoolean("playing", false)
        val english = context.getSharedPreferences("geozen_setup", Context.MODE_PRIVATE)
            .getString("language", "id") == "en"
        musicViews.forEach { binding ->
            val layer = binding.layer
            val hasTrack = titleText.isNotBlank()
            binding.container.visibility = if (hasTrack) View.VISIBLE else View.GONE
            if (!hasTrack) {
                binding.animatables.forEach { it.setPlaying(false) }
                return@forEach
            }
            binding.animatables.forEach { it.setPlaying(isPlayingNow) }

            val style = layer.optString("musicStyle", "Spotify")
            val accent = parseColor(layer.optString("musicAccentColor", "#D8AA55"), Color.rgb(216, 170, 85))
            val rose = Color.parseColor("#FE2C55")
            val cyan = Color.parseColor("#25F4EE")
            val showCover = layer.optBoolean("musicShowCover", true)
            val showTitle = layer.optBoolean("musicShowTitle", true)
            val showArtist = layer.optBoolean("musicShowArtist", true)
            val showRequester = layer.optBoolean("musicShowRequester", true)
            val showBadge = layer.optBoolean("musicShowBadge", true)
            val showTime = layer.optBoolean("musicShowTime", false)
            val showEq = layer.optBoolean("musicShowEq", true)
            val showProgress = layer.optBoolean("musicShowProgress", false)

            binding.artFrame?.visibility = if (showCover || style == "Cover Only") View.VISIBLE else View.GONE
            val artworkUrl = current?.optString("artworkUrl", "").orEmpty()
                .ifBlank { current?.optString("thumbnail", "").orEmpty() }
                .ifBlank { playbackPrefs.getString("artwork_url", "").orEmpty() }
            binding.cover?.let { cover ->
                if (cover.tag != artworkUrl) {
                    cover.tag = artworkUrl
                    cover.setImageDrawable(null)
                    if (isValidHttpsSourceUrl(artworkUrl)) loadRemoteImage(artworkUrl, cover)
                }
            }

            val durationMs = playbackPrefs.getLong(
                "duration_ms",
                current?.optLong("durationMs", 0L)?.takeIf { it > 0L }
                    ?: ((current?.optDouble("durationSeconds", 0.0) ?: 0.0) * 1000.0).toLong()
            )
            val positionMs = playbackPrefs.getLong("position_ms", current?.optLong("positionMs", 0L) ?: 0L)
            val fraction = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

            if (style == "Cover Only") {
                binding.badgeRow?.visibility = if (showBadge) View.VISIBLE else View.GONE
                binding.badgeDot?.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (isPlayingNow) Color.parseColor("#4AD991") else accent)
                    setStroke(dp(1), Color.BLACK)
                }
                binding.progress?.visibility = if (showProgress && durationMs > 0L) View.VISIBLE else View.GONE
                if (showProgress && durationMs > 0L) binding.progress?.progress = (fraction * 1000f).roundToInt()
                return@forEach
            }

            if (style == "Ticker") {
                val strip = buildString {
                    if (showTitle) append(titleText)
                    if (showArtist && artistText.isNotBlank()) {
                        if (isNotEmpty()) append("  •  ")
                        append(artistText)
                    }
                    if (showRequester && requesterText.isNotBlank()) {
                        if (isNotEmpty()) append("  •  $requesterText")
                    }
                }.ifBlank { titleText }
                binding.title?.text = strip
                binding.title?.visibility = View.VISIBLE
                binding.eqView?.visibility = if (showEq) View.VISIBLE else View.GONE
                return@forEach
            }

            binding.badgeRow?.visibility = if (showBadge && style != "Compact") View.VISIBLE else View.GONE
            binding.badgeDot?.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(
                    when {
                        style == "TikTok LIVE" -> rose
                        isPlayingNow -> Color.parseColor("#4AD991")
                        else -> accent
                    }
                )
            }
            binding.header?.text = when {
                style == "Retro Cassette" -> "SIDE A · STEREO"
                style == "Cyberpunk" -> "AUDIO_FEED // ON"
                style == "TikTok LIVE" -> "♪ ON AIR"
                isPlayingNow && english -> "PLAYING"
                isPlayingNow -> "DIPUTAR"
                english -> "NOW PLAYING"
                else -> "SEDANG DIPUTAR"
            }
            binding.header?.setTextColor(
                when {
                    style == "Aurora" -> applyMusicAlpha(Color.WHITE, 0.92f)
                    style == "TikTok LIVE" -> cyan
                    isPlayingNow -> Color.parseColor("#4AD991")
                    else -> accent
                }
            )
            binding.title?.text = titleText
            binding.title?.visibility = if (showTitle) View.VISIBLE else View.GONE
            binding.artist?.text = artistText
            binding.artist?.visibility = if (showArtist && artistText.isNotBlank()) View.VISIBLE else View.GONE
            binding.requester?.text = (if (english) "Req: " else "Req: ") + requesterText
            binding.requester?.visibility = if (showRequester && requesterText.isNotBlank()) View.VISIBLE else View.GONE

            val progressVisible = showProgress && durationMs > 0L
            binding.progress?.visibility = if (progressVisible) View.VISIBLE else View.GONE
            if (progressVisible) binding.progress?.progress = (fraction * 1000f).roundToInt()
            binding.segmentedProgress?.visibility = if (progressVisible) View.VISIBLE else View.GONE
            if (progressVisible) binding.segmentedProgress?.fraction = fraction

            binding.timeRow?.visibility = if (progressVisible && showTime) View.VISIBLE else View.GONE
            if (progressVisible && showTime) {
                binding.elapsedLabel?.text = formatMusicClockMs(positionMs)
                binding.durationLabel?.text = formatMusicClockMs(durationMs)
            }

            binding.eqView?.visibility = if (showEq) View.VISIBLE else View.GONE
            binding.tiktokDiscView?.visibility = View.VISIBLE

            val count = layer.optInt("musicQueueCount", 3).coerceIn(0, 10)
            val upcomingLines = (0 until minOf(count, upcoming.length())).mapNotNull { index ->
                upcoming.optJSONObject(index)?.let { (index + 1).toString() + ". " + it.optString("title", "Unknown track") }
            }
            binding.queue?.text = upcomingLines.joinToString("  •  ")
            val requestLayer = layer.optString("type", "") == "Song Request"
            binding.queue?.visibility = if (upcomingLines.isNotEmpty() && style != "Island" && (style != "Compact" || requestLayer)) View.VISIBLE else View.GONE
        }
        if (externalScreenCapture) {
            measureAndLayout()
            invalidate()
        }
    }

    internal fun release() {
        mainHandler.removeCallbacks(refreshDynamicContent)
        runningTextAnimators.forEach { runCatching { it.cancel() } }
        runningTextAnimators.clear()
        musicViews.forEach { binding -> binding.animatables.forEach { runCatching { it.stop() } } }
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

    // Overlay editor uses a 360 dp reference canvas. The output renderer is
    // measured in encoded pixels, so dp/sp-based styling follows the actual canvas.
    private val canvasScale: Float
        get() = outputWidth.coerceAtLeast(1).toFloat() / 360f
    private fun canvasTextSize(value: Float): Float = value * canvasScale
    private fun dp(value: Int): Int = (value * canvasScale).roundToInt()
    private fun dp(value: Float): Int = (value * canvasScale).roundToInt()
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
    @Volatile private var firstFrameReceived = false
    @Volatile private var capturedContentVisible = true
    @Volatile var captureFailureReason: String? = null
        private set

    val isFirstFrameReady: Boolean
        get() = !released && !projectionStopped && captureDisplay != null &&
            firstFrameReceived && capturedContentVisible

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            projectionStopped = true
            firstFrameReceived = false
            captureFailureReason = "Sesi MediaProjection dihentikan Android."
            LiveCapturePreviewBridge.clear()
            releaseVirtualDisplay()
            post { setBackgroundColor(Color.BLACK) }
        }

        override fun onCapturedContentResize(width: Int, height: Int) {
            updateCaptureSize(width, height)
        }

        override fun onCapturedContentVisibilityChanged(isVisible: Boolean) {
            capturedContentVisible = isVisible
            if (!isVisible) firstFrameReceived = false
            android.util.Log.i("GEOZEN.ScreenCapture", "Captured display visibility changed: $isVisible")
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
            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
                if (!released && !projectionStopped && capturedContentVisible && captureDisplay != null) {
                    firstFrameReceived = true
                }
                if (!released && !projectionStopped && capturedContentVisible && LiveCapturePreviewBridge.shouldCaptureFrame()) {
                    val tw = textureView.width
                    val th = textureView.height
                    if (tw > 0 && th > 0) {
                        val maxSide = LiveCapturePreviewBridge.MAX_PREVIEW_SIDE_PX
                        val scale = minOf(1f, maxSide.toFloat() / maxOf(tw, th).toFloat())
                        val bw = (tw * scale).toInt().coerceAtLeast(2)
                        val bh = (th * scale).toInt().coerceAtLeast(2)
                        runCatching { textureView.getBitmap(bw, bh) }
                            .getOrNull()
                            ?.let { LiveCapturePreviewBridge.publishFrame(it) }
                    }
                }
            }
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
            captureFailureReason = null
            firstFrameReceived = false
            android.util.Log.i(
                "GEOZEN.ScreenCapture",
                "VirtualDisplay created at ${sourceWidth}x${sourceHeight}; waiting for first frame."
            )
        }.onFailure {
            captureFailureReason = it.message ?: "MediaProjection virtual display gagal dibuat."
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
        LiveCapturePreviewBridge.clear()
        runCatching { displayManager.unregisterDisplayListener(displayListener) }
        runCatching { projection.unregisterCallback(projectionCallback) }
        releaseVirtualDisplay()
        runCatching { captureTexture?.release() }
        captureTexture = null
        callbackThread.quitSafely()
    }

    private fun evenDimension(value: Int): Int = (value.coerceAtLeast(2) / 2) * 2
}