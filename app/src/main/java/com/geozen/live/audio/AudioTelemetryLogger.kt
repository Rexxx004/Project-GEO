package com.geozen.live.audio

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** App-private, size-bounded CSV telemetry. No audio samples or personal content are written. */
class AudioTelemetryLogger(context: Context, private val enabled: Boolean) {
    private val directory = File(context.filesDir, "audio-telemetry")
    private val file = File(directory, "live-audio-probe.csv")
    private val lock = Any()
    private val maxBytes = 512L * 1024L
    private val timestamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US)

    fun log(status: String, detail: String, rms: Double = 0.0, source: Int = -1) {
        if (!enabled) return
        val safeDetail = detail.replace(',', ';').replace('\n', ' ').replace('\r', ' ')
        Log.i("LiveAudioProbe", "$status rms=${"%.2f".format(Locale.US, rms)} source=$source $safeDetail")
        synchronized(lock) {
            val line = "${timestamp.format(Date())},$status,${"%.2f".format(Locale.US, rms)},$source,$safeDetail\n"
            runCatching {
                if (!directory.exists()) directory.mkdirs()
                if (file.exists() && file.length() + line.toByteArray(Charsets.UTF_8).size > maxBytes) {
                    val backup = File(directory, "live-audio-probe.csv.1")
                    if (backup.exists()) backup.delete()
                    file.renameTo(backup)
                }
                if (!file.exists()) file.writeText("timestamp,status,rms,source,detail\n", Charsets.UTF_8)
                file.appendText(line, Charsets.UTF_8)
            }.onFailure { Log.w("LiveAudioProbe", "Telemetry write failed", it) }
        }
    }

    fun dumpFile(): File? = file.takeIf { it.isFile }
}
