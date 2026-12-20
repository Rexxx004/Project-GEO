package com.geozen.live

import android.content.Context
import android.net.wifi.WifiManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL


private fun networkDeviceText(value: String, english: Boolean): String {
    if (!english) return value
    return when {
        value == "H.264: tersedia" -> "H.264: available"
        value == "H.264: tidak ditemukan" -> "H.264: not found"
        value == "H.265: tersedia" -> "H.265: available"
        value == "H.265: tidak ditemukan" -> "H.265: not found"
        value == "AAC audio encoder: tersedia" -> "AAC audio encoder: available"
        value == "AAC audio encoder: tidak ditemukan" -> "AAC audio encoder: not found"
        value == "Hardware/vendor encoder: ada" -> "Hardware/vendor encoder: available"
        value == "Hardware/vendor encoder: tidak terdeteksi" -> "Hardware/vendor encoder: not detected"
        value.startsWith("Uji encoder H.264 configure/start: berhasil") ->
            value.replaceFirst("Uji encoder H.264 configure/start: berhasil", "H.264 encoder configure/start test: passed")
        value.startsWith("Uji encoder H.264 configure/start: gagal") ->
            value.replaceFirst("Uji encoder H.264 configure/start: gagal", "H.264 encoder configure/start test: failed")
        value.startsWith("Uji encoder H.264 configure/start: tidak ada encoder surface 720p30 yang cocok") ->
            "H.264 encoder configure/start test: no compatible 720p30 surface encoder found"
        value.startsWith("Catatan: uji encoder ini hanya smoke test konfigurasi/start tanpa frame nyata;") ->
            "Note: this encoder check only tests configuration/start without real frames; it does not measure FPS, heat, or long-duration LIVE stability."
        else -> value
    }
}

private fun networkText(value: String, english: Boolean): String = if (english) networkEnglishText[value] ?: value else value
private val networkEnglishText = mapOf(
    "TES PERFORMA & KOMPATIBILITAS" to "PERFORMANCE & COMPATIBILITY TEST",
    "Cek encoder dan resolusi, lalu uji upload internet. Ini bukan benchmark FPS atau uji panas jangka panjang." to "Check encoders and resolutions, then test internet upload. This is not an FPS benchmark or a long-duration heat test.",
    "Upload internet" to "Internet upload",
    "Link Wi-Fi" to "Wi-Fi link",
    "KOMPATIBILITAS PERANGKAT" to "DEVICE COMPATIBILITY",
    "Tahap 1/2 • Memeriksa encoder dan ukuran video…" to "Step 1/2 • Checking encoders and video sizes…",
    "Tahap 2/2 • Menguji upload dan jaringan…" to "Step 2/2 • Testing upload and network…",
    "Menyiapkan tes…" to "Preparing test…",
    "Pemeriksaan perangkat gagal: " to "Device check failed: ",
    "tidak dapat membaca encoder" to "could not read encoders",
    " Encoder 720p60 juga terdeteksi, tetapi rekomendasi awal tetap 30 FPS agar lebih stabil." to " A 720p60 encoder is also available, but the initial recommendation stays at 30 FPS for stability.",
    " Encoder H.264 tidak terdeteksi; rekomendasi resolusi ini belum menjamin output bisa dijalankan." to " No H.264 encoder detected; this resolution recommendation does not guarantee that output can run.",
    "Tes upload selesai. Rekomendasi memakai 65% upload sebagai cadangan." to "Upload test complete. The recommendation reserves 35% of measured upload as headroom.",
    "Tes upload gagal: " to "Upload test failed: ",
    "koneksi tidak tersedia" to "network unavailable",
    "Sedang menguji…" to "Testing…",
    "Test Performa" to "Run performance test"
)
@Composable
fun NetworkSpeedTest(
    language: String,
    onDeviceTest: () -> List<String>,
    onDeviceReport: (List<String>) -> Unit = {},
    onRecommendation: (String, String, String) -> Unit
) {
    var running by remember { mutableStateOf(false) }
    var stage by remember { mutableStateOf("idle") }
    var result by remember { mutableStateOf<String?>(null) }
    var uploadMbps by remember { mutableStateOf<Double?>(null) }
    var deviceReport by remember { mutableStateOf<List<String>>(emptyList()) }
    var wifiRssi by remember { mutableStateOf<Int?>(null) }
    var wifiLinkSpeed by remember { mutableStateOf<Int?>(null) }
    val context = LocalContext.current
    val english = language == "en"

    LaunchedEffect(context) {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        while (true) {
            val info = runCatching { wifi.connectionInfo }.getOrNull()
            wifiRssi = info?.rssi?.takeIf { it in -127..0 }
            wifiLinkSpeed = info?.linkSpeed?.takeIf { it > 0 }
            delay(1000)
        }
    }

    val scope = rememberCoroutineScope()
    Surface(
        color = Color(0xFF171E2A),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(networkText("TES PERFORMA & KOMPATIBILITAS", english), color = Color.White, fontWeight = FontWeight.SemiBold)
            Text(
                networkText("Cek encoder dan resolusi, lalu uji upload internet. Ini bukan benchmark FPS atau uji panas jangka panjang.", english),
                color = Color(0xFF929DB0),
                fontSize = 10.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Metric(networkText("Upload internet", english), uploadMbps?.let { "%.2f Mbps".format(it) } ?: "—", Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Metric(networkText("Wi-Fi RSSI", english), wifiRssi?.let { "$it dBm" } ?: "—", Modifier.weight(1f))
                Metric(networkText("Link Wi-Fi", english), wifiLinkSpeed?.let { "$it Mbps" } ?: "—", Modifier.weight(1f))
            }
            if (deviceReport.isNotEmpty()) {
                Text(networkText("KOMPATIBILITAS PERANGKAT", english), color = Color(0xFFE0B15A), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                deviceReport.forEach { Text(networkDeviceText(it, english), color = Color(0xFF929DB0), fontSize = 9.sp) }
            }
            if (running) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(
                    when (stage) {
                        "device" -> networkText("Tahap 1/2 • Memeriksa encoder dan ukuran video…", english)
                        "network" -> networkText("Tahap 2/2 • Menguji upload dan jaringan…", english)
                        else -> networkText("Menyiapkan tes…", english)
                    },
                    color = Color(0xFFE0B15A),
                    fontSize = 10.sp
                )
            }
            Button(
                onClick = {
                    running = true
                    stage = "device"
                    result = null
                    uploadMbps = null
                    scope.launch {
                        val scan = withContext(Dispatchers.Default) { runCatching { onDeviceTest() } }
                        if (scan.isFailure) {
                            result = networkText("Pemeriksaan perangkat gagal: ", english) +
                                (scan.exceptionOrNull()?.message ?: networkText("tidak dapat membaca encoder", english))
                            stage = "done"
                            running = false
                            return@launch
                        }
                        deviceReport = scan.getOrThrow()
                        onDeviceReport(deviceReport)
                        stage = "network"
                        val test = withContext(Dispatchers.IO) {
                            runCatching {
                                val payload = ByteArray(2_000_000)
                                val start = System.nanoTime()
                                val connection = (URL("https://speed.cloudflare.com/__up")
                                    .openConnection() as HttpURLConnection).apply {
                                    requestMethod = "POST"
                                    doOutput = true
                                    connectTimeout = 10_000
                                    readTimeout = 20_000
                                    setRequestProperty("Content-Type", "application/octet-stream")
                                    setFixedLengthStreamingMode(payload.size)
                                }
                                val responseCode = try {
                                    connection.outputStream.use { it.write(payload) }
                                    connection.responseCode
                                } finally {
                                    connection.disconnect()
                                }
                                check(responseCode in 200..299) { "Upload test HTTP $responseCode" }
                                val seconds = ((System.nanoTime() - start).coerceAtLeast(1)) / 1_000_000_000.0
                                payload.size * 8.0 / seconds / 1_000_000.0
                            }
                        }
                        if (test.isSuccess) {
                            val speed = test.getOrThrow()
                            uploadMbps = speed
                            val safe = (speed * 0.65).coerceAtMost(8.0)
                            val h264Lines = deviceReport.dropWhile { !it.startsWith("H.264:") }
                                .drop(1).takeWhile { !it.startsWith("H.265:") }
                            val supports480 = h264Lines.any { it.contains("480p30=yes") }
                            val supports720 = h264Lines.any { it.contains("720p30=yes") }
                            val supports1080 = h264Lines.any { it.contains("1080p30=yes") }
                            val supports72060 = h264Lines.any { it.contains("720p60=yes") }
                            val hasH264 = deviceReport.any { it.startsWith("H.264: tersedia") }
                            val recommendation = when {
                                safe >= 4.5 && supports1080 ->
                                    Triple("1080p", "30", (safe * 1000).toInt().coerceIn(3000, 6000).toString())
                                safe >= 2.0 && supports720 ->
                                    Triple("720p", "30", (safe * 1000).toInt().coerceIn(1500, 3000).toString())
                                supports480 ->
                                    Triple("480p", "30", (safe * 1000).toInt().coerceIn(700, 1500).toString())
                                supports720 ->
                                    Triple("720p", "30", (safe * 1000).toInt().coerceIn(1000, 2000).toString())
                                else -> Triple("480p", "24", "700")
                            }
                            val fpsNote = if (supports72060) {
                                networkText(" Encoder 720p60 juga terdeteksi, tetapi rekomendasi awal tetap 30 FPS agar lebih stabil.", english)
                            } else {
                                ""
                            }
                            val codecNote = if (hasH264) {
                                ""
                            } else {
                                networkText(" Encoder H.264 tidak terdeteksi; rekomendasi resolusi ini belum menjamin output bisa dijalankan.", english)
                            }
                            onRecommendation(recommendation.first, recommendation.second, recommendation.third)
                            result = networkText("Tes upload selesai. Rekomendasi memakai 65% upload sebagai cadangan.", english) + fpsNote + codecNote
                        } else {
                            result = networkText("Tes upload gagal: ", english) +
                                (test.exceptionOrNull()?.message ?: networkText("koneksi tidak tersedia", english))
                        }
                        stage = "done"
                        running = false
                    }
                },
                enabled = !running,
                modifier = Modifier.fillMaxWidth()
            ) {
                androidx.compose.material3.Icon(Icons.Default.Speed, null)
                Spacer(Modifier.width(6.dp))
                Text(if (running) networkText("Sedang menguji…", english) else networkText("Test Performa", english))
            }
            result?.let { Text(it, color = Color(0xFF929DB0), fontSize = 10.sp) }
        }
    }
}

@Composable
private fun Metric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, color = Color(0xFF929DB0), fontSize = 9.sp)
        Text(value, color = Color(0xFFE0B15A), fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}
