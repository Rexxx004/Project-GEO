package com.geozen.live

import android.content.Context
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.util.Log
import android.widget.ImageView
import java.io.IOException
import kotlin.math.roundToInt

internal class OverlayImageView(context: Context) : ImageView(context) {
    private var loadedUri: Uri? = null
    private var animatedDrawable: Drawable? = null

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
