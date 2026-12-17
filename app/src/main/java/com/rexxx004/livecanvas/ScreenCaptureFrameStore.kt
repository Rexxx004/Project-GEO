package com.rexxx004.livecanvas

import android.graphics.Bitmap

/** Holds the most recent downscaled frame for the Compose editor preview. */
object ScreenCaptureFrameStore {
    @Volatile
    var latestFrame: Bitmap? = null
        private set

    @Synchronized
    fun publish(frame: Bitmap) {
        latestFrame = frame
    }

    @Synchronized
    fun clear() {
        latestFrame = null
    }
}
