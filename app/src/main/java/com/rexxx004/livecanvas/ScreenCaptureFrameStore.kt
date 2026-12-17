package com.rexxx004.livecanvas

import android.graphics.Bitmap

/** Holds the most recent downscaled frame for the Compose editor preview. */
object ScreenCaptureFrameStore {
    @Volatile
    var latestFrame: Bitmap? = null
        private set

    /** Native source dimensions before preview downscaling; consumers use this for aspect-fit. */
    @Volatile
    var sourceWidth: Int = 0
        private set

    @Volatile
    var sourceHeight: Int = 0
        private set

    @Synchronized
    fun publish(frame: Bitmap, originalWidth: Int, originalHeight: Int) {
        latestFrame = frame
        sourceWidth = originalWidth.coerceAtLeast(1)
        sourceHeight = originalHeight.coerceAtLeast(1)
    }

    @Synchronized
    fun clear() {
        latestFrame = null
        sourceWidth = 0
        sourceHeight = 0
    }
}
