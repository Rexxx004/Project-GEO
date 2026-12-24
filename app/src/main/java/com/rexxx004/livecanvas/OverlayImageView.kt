package com.geozen.live

import android.content.Context
import android.graphics.ImageDecoder
import android.graphics.BitmapFactory
import android.util.Base64
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Color
import android.view.View
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.util.Log
import android.widget.ImageView
import java.io.IOException
import kotlin.math.roundToInt


private const val CHROMA_KEY_TAG = "OverlayImageView"
private const val CHROMA_KEY_SHADER = """
    uniform shader content;
    uniform float4 keyColor;
    uniform float threshold;
    uniform float softness;
    half4 main(float2 coord) {
        half4 pixel = content.eval(coord);
        float distanceToKey = distance(pixel.rgb, keyColor.rgb);
        float alpha = smoothstep(threshold, threshold + max(softness, 0.001), distanceToKey);
        return half4(pixel.rgb, pixel.a * alpha);
    }
"""

@Suppress("NewApi")
internal fun applyChromaKeyEffect(
    view: View,
    enabled: Boolean,
    colorHex: String,
    threshold: Float,
    softness: Float
) {
    if (Build.VERSION.SDK_INT < 33) return
    if (!enabled) {
        view.setRenderEffect(null)
        return
    }
    val key = runCatching { Color.parseColor(colorHex) }.getOrDefault(Color.GREEN)
    runCatching {
        val shader = RuntimeShader(CHROMA_KEY_SHADER)
        shader.setFloatUniform(
            "keyColor",
            Color.red(key) / 255f,
            Color.green(key) / 255f,
            Color.blue(key) / 255f,
            1f
        )
        shader.setFloatUniform("threshold", threshold.coerceIn(0.02f, 0.9f))
        shader.setFloatUniform("softness", softness.coerceIn(0.01f, 0.5f))
        view.setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader, "content"))
    }.onFailure {
        view.setRenderEffect(null)
        Log.w(CHROMA_KEY_TAG, "Unable to apply Chroma Key effect", it)
    }
}

internal class OverlayImageView(context: Context) : ImageView(context) {
    private var loadedUri: Uri? = null
    private var animatedDrawable: Drawable? = null

    fun loadDataUri(value: String) {
        if (!value.startsWith("data:image/", ignoreCase = true)) {
            Log.w(TAG, "Unsupported overlay image data URI")
            setImageDrawable(null)
            return
        }
        val comma = value.indexOf(',')
        if (comma < 0 || !value.substring(0, comma).contains(";base64", ignoreCase = true)) {
            Log.w(TAG, "Overlay image data URI is not base64 encoded")
            setImageDrawable(null)
            return
        }
        val bytes = runCatching { Base64.decode(value.substring(comma + 1), Base64.DEFAULT) }
            .getOrElse {
                Log.w(TAG, "Overlay image data URI could not be decoded", it)
                setImageDrawable(null)
                return
            }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            Log.w(TAG, "Overlay image data URI has invalid image dimensions")
            setImageDrawable(null)
            return
        }
        var sample = 1
        while (maxOf(bounds.outWidth / sample, bounds.outHeight / sample) > MAX_DECODED_SIDE) sample *= 2
        val bitmap = runCatching {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
            })
        }.getOrNull()
        if (bitmap == null) {
            Log.w(TAG, "Overlay image data URI could not be rendered")
            setImageDrawable(null)
        } else {
            setImageBitmap(bitmap)
        }
    }

    fun load(uri: Uri) {
        if (loadedUri == uri) return
        loadedUri = uri
        (animatedDrawable as? AnimatedImageDrawable)?.stop()
        animatedDrawable = null

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            setImageURI(uri)
            return
        }

        try {
            val drawable = ImageDecoder.decodeDrawable(
                ImageDecoder.createSource(context.contentResolver, uri)
            ) { decoder, info, _ ->
                val size = info.size
                val longestSide = maxOf(size.width, size.height)
                if (longestSide > MAX_DECODED_SIDE) {
                    val scale = MAX_DECODED_SIDE.toFloat() / longestSide
                    decoder.setTargetSize(
                        (size.width * scale).roundToInt().coerceAtLeast(1),
                        (size.height * scale).roundToInt().coerceAtLeast(1)
                    )
                }
            }
            setImageDrawable(drawable)
            animatedDrawable = drawable as? AnimatedImageDrawable
            (animatedDrawable as? AnimatedImageDrawable)?.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
            if (isAttachedToWindow && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                (animatedDrawable as? AnimatedImageDrawable)?.start()
            }
        } catch (error: IOException) {
            Log.w(TAG, "Overlay image could not be decoded: $uri", error)
            setImageDrawable(null)
        } catch (error: RuntimeException) {
            Log.w(TAG, "Overlay image could not be decoded: $uri", error)
            setImageDrawable(null)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            (animatedDrawable as? AnimatedImageDrawable)?.start()
        }
    }

    override fun onDetachedFromWindow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            (animatedDrawable as? AnimatedImageDrawable)?.stop()
        }
        super.onDetachedFromWindow()
    }

    private companion object {
        const val MAX_DECODED_SIDE = 2048
        const val TAG = "OverlayImageView"
    }
}
