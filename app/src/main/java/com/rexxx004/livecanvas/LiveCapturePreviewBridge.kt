package com.geozen.live

import android.graphics.Bitmap
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Lightweight, read-only preview frame bridge shared between the active
 * MediaProjection [ScreenCaptureElementView] and Compose previews (Home output
 * preview, Editor canvas, and Preset cards).
 *
 * Avoids redeeming a second MediaProjection token (which Android 14+ forbids)
 * and throttles bitmap copies so encoding / RTMP throughput stays unaffected.
 */
object LiveCapturePreviewBridge {
    private const val MIN_INTERVAL_MS = 160L
    const val MAX_PREVIEW_SIDE_PX = 360

    private val _frame = MutableStateFlow<Bitmap?>(null)
    val frame: StateFlow<Bitmap?> = _frame.asStateFlow()

    private val _isActive = MutableStateFlow(false)
    val isActive: StateFlow<Boolean> = _isActive.asStateFlow()

    private val observers = AtomicInteger(0)
    private val lastFrameMs = AtomicLong(0L)

    fun registerObserver() {
        observers.incrementAndGet()
    }

    fun unregisterObserver() {
        val next = observers.decrementAndGet()
        if (next < 0) observers.set(0)
    }

    fun markActive(active: Boolean) {
        _isActive.value = active
        if (!active) clear()
    }

    fun shouldCaptureFrame(): Boolean {
        if (observers.get() <= 0) return false
        val now = SystemClock.elapsedRealtime()
        val prev = lastFrameMs.get()
        if (now - prev < MIN_INTERVAL_MS) return false
        return lastFrameMs.compareAndSet(prev, now)
    }

    fun publishFrame(bitmap: Bitmap) {
        _isActive.value = true
        _frame.value = bitmap
    }

    fun clear() {
        lastFrameMs.set(0L)
        _isActive.value = false
        _frame.value = null
    }
}
