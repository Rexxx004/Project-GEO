package com.geozen.live

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.View
import android.view.animation.LinearInterpolator
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

internal fun formatMusicClockMs(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    return String.format(Locale.US, "%02d:%02d", total / 60L, total % 60L)
}

internal fun applyMusicAlpha(color: Int, alphaFraction: Float): Int {
    val a = (alphaFraction.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
    return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
}

internal class MusicWidgetStyleDrawable(
    private val style: String,
    private val accent: Int,
    private val bgOpacity: Float,
    private val radiusPx: Float,
    private val density: Float
) : Drawable() {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.STROKE }
    private val boundsF = RectF()
    private val rose = Color.parseColor("#FE2C55")
    private val cyan = Color.parseColor("#25F4EE")

    override fun draw(canvas: Canvas) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w <= 0f || h <= 0f) return
        val op = bgOpacity.coerceIn(0f, 1f)
        val strokeW = when (style) {
            "TikTok LIVE", "Cyberpunk" -> 1.4f * density
            "Neon" -> 1.6f * density
            "Minimal", "Cover Only" -> 0f
            else -> 1.0f * density
        }
        val inset = strokeW / 2f
        boundsF.set(inset, inset, w - inset, h - inset)

        fillPaint.shader = when (style) {
            "TikTok LIVE" -> LinearGradient(
                0f, 0f, w, h,
                intArrayOf(
                    applyMusicAlpha(Color.rgb(19, 21, 30), op),
                    applyMusicAlpha(Color.rgb(30, 20, 32), op)
                ),
                null,
                Shader.TileMode.CLAMP
            )
            "Aurora" -> LinearGradient(
                0f, 0f, w, h,
                intArrayOf(
                    applyMusicAlpha(accent, (op * 0.90f).coerceIn(0.2f, 1f)),
                    applyMusicAlpha(Color.parseColor("#6D28D9"), (op * 0.92f).coerceIn(0.2f, 1f)),
                    applyMusicAlpha(Color.parseColor("#0E7490"), (op * 0.92f).coerceIn(0.2f, 1f))
                ),
                null,
                Shader.TileMode.CLAMP
            )
            "Apple Glow" -> RadialGradient(
                w * 0.25f, h * 0.5f, maxOf(w, h) * 0.85f,
                intArrayOf(
                    applyMusicAlpha(accent, (op * 0.62f).coerceIn(0.18f, 0.9f)),
                    applyMusicAlpha(Color.rgb(20, 22, 31), op)
                ),
                null,
                Shader.TileMode.CLAMP
            )
            "Retro Cassette" -> LinearGradient(
                0f, 0f, w, h,
                intArrayOf(
                    applyMusicAlpha(Color.rgb(39, 33, 26), op),
                    applyMusicAlpha(Color.rgb(23, 19, 15), op)
                ),
                null,
                Shader.TileMode.CLAMP
            )
            "Cyberpunk" -> LinearGradient(
                0f, 0f, w, h,
                intArrayOf(
                    applyMusicAlpha(Color.rgb(9, 13, 22), op),
                    applyMusicAlpha(Color.rgb(17, 28, 45), op)
                ),
                null,
                Shader.TileMode.CLAMP
            )
            "Glass" -> LinearGradient(
                0f, 0f, w, h,
                intArrayOf(
                    applyMusicAlpha(Color.rgb(30, 41, 59), op * 0.72f),
                    applyMusicAlpha(Color.rgb(15, 23, 42), op * 0.56f)
                ),
                null,
                Shader.TileMode.CLAMP
            )
            "Neon" -> LinearGradient(
                0f, 0f, w, h,
                intArrayOf(
                    applyMusicAlpha(Color.rgb(7, 11, 18), op),
                    applyMusicAlpha(Color.rgb(16, 24, 41), op)
                ),
                null,
                Shader.TileMode.CLAMP
            )
            "Island" -> LinearGradient(
                0f, 0f, w, h,
                intArrayOf(
                    applyMusicAlpha(Color.rgb(5, 6, 8), op),
                    applyMusicAlpha(Color.rgb(17, 20, 28), op)
                ),
                null,
                Shader.TileMode.CLAMP
            )
            "Minimal" -> LinearGradient(
                0f, 0f, w, 0f,
                intArrayOf(
                    applyMusicAlpha(Color.BLACK, op * 0.30f),
                    Color.TRANSPARENT
                ),
                null,
                Shader.TileMode.CLAMP
            )
            "Ticker" -> LinearGradient(
                0f, 0f, w, 0f,
                intArrayOf(
                    applyMusicAlpha(Color.rgb(14, 18, 27), op * 0.92f),
                    applyMusicAlpha(Color.rgb(26, 34, 51), op * 0.92f)
                ),
                null,
                Shader.TileMode.CLAMP
            )
            "Spotify" -> LinearGradient(
                0f, 0f, w, h,
                intArrayOf(
                    applyMusicAlpha(Color.rgb(27, 35, 48), op),
                    applyMusicAlpha(Color.rgb(13, 17, 24), op)
                ),
                null,
                Shader.TileMode.CLAMP
            )
            else -> LinearGradient(
                0f, 0f, w, h,
                intArrayOf(
                    applyMusicAlpha(Color.rgb(23, 28, 40), op),
                    applyMusicAlpha(Color.rgb(14, 17, 24), op)
                ),
                null,
                Shader.TileMode.CLAMP
            )
        }
        val clampedRadius = radiusPx.coerceIn(0f, min(w, h) / 2f)
        canvas.drawRoundRect(boundsF, clampedRadius, clampedRadius, fillPaint)

        if (strokeW > 0f) {
            strokePaint.strokeWidth = strokeW
            strokePaint.shader = when (style) {
                "TikTok LIVE" -> LinearGradient(0f, 0f, w, h, intArrayOf(rose, cyan), null, Shader.TileMode.CLAMP)
                "Cyberpunk" -> LinearGradient(0f, 0f, w, h, intArrayOf(cyan, accent), null, Shader.TileMode.CLAMP)
                else -> null
            }
            if (strokePaint.shader == null) {
                strokePaint.color = when (style) {
                    "Neon" -> applyMusicAlpha(accent, 0.95f)
                    "Glass" -> applyMusicAlpha(Color.WHITE, 0.34f)
                    "Aurora" -> applyMusicAlpha(Color.WHITE, 0.28f)
                    "Retro Cassette" -> applyMusicAlpha(accent, 0.55f)
                    "Island" -> applyMusicAlpha(Color.WHITE, 0.16f)
                    else -> applyMusicAlpha(accent, 0.35f)
                }
            }
            canvas.drawRoundRect(boundsF, clampedRadius, clampedRadius, strokePaint)
        }
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        strokePaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        strokePaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

internal interface AnimatableMusicView {
    fun setPlaying(playing: Boolean)
    fun stop()
}

internal class VinylDiscOverlayView(context: Context, private val accent: Int) : View(context), AnimatableMusicView {
    private val discPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(14, 16, 21) }
    private val groovePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(68, 255, 255, 255)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
    private val arcRect = RectF()
    private var angle = 0f
    private val density = resources.displayMetrics.density

    private val animator = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 4200L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            angle = it.animatedValue as Float
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f
        if (r <= 1f) return
        canvas.save()
        canvas.rotate(angle, cx, cy)
        canvas.drawCircle(cx, cy, r, discPaint)
        groovePaint.color = Color.argb(38, 255, 255, 255)
        groovePaint.strokeWidth = 1f * density
        canvas.drawCircle(cx, cy, r * 0.88f, groovePaint)
        groovePaint.color = Color.argb(26, 255, 255, 255)
        groovePaint.strokeWidth = 0.8f * density
        canvas.drawCircle(cx, cy, r * 0.72f, groovePaint)
        canvas.drawCircle(cx, cy, r * 0.56f, groovePaint)
        highlightPaint.strokeWidth = 1.6f * density
        arcRect.set(cx - r * 0.8f, cy - r * 0.8f, cx + r * 0.8f, cy + r * 0.8f)
        canvas.drawArc(arcRect, -55f, 38f, false, highlightPaint)
        canvas.drawCircle(cx, cy, r * 0.36f, labelPaint)
        canvas.drawCircle(cx, cy, r * 0.10f, discPaint)
        canvas.restore()
    }

    override fun setPlaying(playing: Boolean) {
        if (playing) {
            if (!animator.isStarted) animator.start() else if (animator.isPaused) animator.resume()
        } else if (animator.isRunning) {
            animator.pause()
        }
    }

    override fun stop() {
        animator.cancel()
    }
}

internal class CassetteReelOverlayView(context: Context, private val accent: Int) : View(context), AnimatableMusicView {
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(26, 22, 18) }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = applyMusicAlpha(accent, 0.65f)
    }
    private val reelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(51, 41, 32) }
    private val accentStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = accent
    }
    private val spokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(205, 255, 255, 255) }
    private val rect = RectF()
    private var angle = 0f
    private val density = resources.displayMetrics.density

    private val animator = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 3800L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            angle = it.animatedValue as Float
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 2f || h <= 2f) return
        val corner = 6f * density
        val inset = 0.5f * density
        rect.set(inset, inset, w - inset, h - inset)
        canvas.drawRoundRect(rect, corner, corner, bodyPaint)
        strokePaint.strokeWidth = 1f * density
        canvas.drawRoundRect(rect, corner, corner, strokePaint)
        val reelY = h * 0.52f
        val reelR = min(w * 0.18f, h * 0.28f)
        accentStroke.strokeWidth = 1.2f * density
        spokePaint.strokeWidth = 1f * density
        listOf(w * 0.30f, w * 0.70f).forEach { rx ->
            canvas.save()
            canvas.rotate(angle, rx, reelY)
            canvas.drawCircle(rx, reelY, reelR, reelPaint)
            canvas.drawCircle(rx, reelY, reelR * 0.52f, accentStroke)
            canvas.drawLine(rx - reelR * 0.6f, reelY, rx + reelR * 0.6f, reelY, spokePaint)
            canvas.drawLine(rx, reelY - reelR * 0.6f, rx, reelY + reelR * 0.6f, spokePaint)
            canvas.restore()
        }
    }

    override fun setPlaying(playing: Boolean) {
        if (playing) {
            if (!animator.isStarted) animator.start() else if (animator.isPaused) animator.resume()
        } else if (animator.isRunning) {
            animator.pause()
        }
    }

    override fun stop() {
        animator.cancel()
    }
}

internal class EqualizerOverlayView(
    context: Context,
    private val barColor: Int,
    private val barCount: Int = 4
) : View(context), AnimatableMusicView {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = barColor }
    private val rect = RectF()
    private var phase = 1.2f

    private val animator = ValueAnimator.ofFloat(0f, 6.28318f).apply {
        duration = 1100L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 1f || h <= 1f) return
        val gap = w * 0.12f
        val barW = ((w - gap * (barCount - 1)) / barCount).coerceAtLeast(2f)
        for (i in 0 until barCount) {
            val wave = abs(sin(phase + i * 0.9f)).toFloat()
            val barH = (h * (0.28f + 0.72f * wave)).coerceAtLeast(barW)
            val left = i * (barW + gap)
            rect.set(left, h - barH, left + barW, h)
            canvas.drawRoundRect(rect, barW / 2f, barW / 2f, paint)
        }
    }

    override fun setPlaying(playing: Boolean) {
        if (playing) {
            if (!animator.isStarted) animator.start() else if (animator.isPaused) animator.resume()
        } else if (animator.isRunning) {
            animator.pause()
        }
    }

    override fun stop() {
        animator.cancel()
    }
}

internal class CyberBracketOverlayView(
    context: Context,
    private val cyanColor: Int,
    private val accentColor: Int
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val density = resources.displayMetrics.density

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 4f || h <= 4f) return
        val b = 12f * density
        paint.strokeWidth = 2.2f * density
        paint.color = cyanColor
        canvas.drawLine(2f, 2f, b, 2f, paint)
        canvas.drawLine(2f, 2f, 2f, b, paint)
        paint.color = accentColor
        canvas.drawLine(w - b, h - 2f, w - 2f, h - 2f, paint)
        canvas.drawLine(w - 2f, h - b, w - 2f, h - 2f, paint)
    }
}

internal class SegmentedProgressOverlayView(
    context: Context,
    private val activeColor: Int
) : View(context) {
    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = activeColor }
    private val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(42, 255, 255, 255) }
    private val density = resources.displayMetrics.density
    var fraction: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 4f || h <= 1f) return
        val segments = 12
        val gap = 2f * density
        val segW = (w - gap * (segments - 1)) / segments
        val lit = (fraction * segments).toInt().coerceIn(0, segments)
        for (i in 0 until segments) {
            val left = i * (segW + gap)
            canvas.drawRect(left, 0f, left + segW, h, if (i < lit) activePaint else dimPaint)
        }
    }
}
