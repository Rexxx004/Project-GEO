package com.rexxx004.livecanvas

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import kotlin.system.measureTimeMillis

private val IPanel = Color(0xFF171E2A)
private val IAccent = Color(0xFFE0B15A)
private val IMuted = Color(0xFF929DB0)

@Composable
fun IntegrationCenter() {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("INTEGRASI TERPISAH", color = IAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Text("Setiap layanan punya status, pilihan event, dan Auto Activate sendiri. Koneksi produksi memerlukan API/akses resmi dari masing-masing penyedia.", color = IMuted, fontSize = 11.sp)
        ProviderIntegrationCard("TikTok LIVE Events", "Gift, follow, like, share, komentar", listOf("Gift / Coins", "Follow", "Like", "Share", "Comment"), "Akses LIVE Events resmi belum dikonfigurasi.")
        ProviderIntegrationCard("Saweria", "Alert donasi dan pembayaran", listOf("Donation", "Donation message"), "Integrasi API Saweria perlu kredensial resmi.")
        ProviderIntegrationCard("Socialbus", "Alert dan event layanan", listOf("Support / Donation", "Milestone"), "Integrasi Socialbus perlu dokumentasi dan kredensial resmi.")
        ProviderIntegrationCard("Tako", "Alert donasi dan event", listOf("Donation", "Membership / Event"), "Integrasi Tako perlu API atau konektor resmi.")
        ProviderIntegrationCard("Custom Webhook", "Endpoint milik sendiri", listOf("Test event"), "Endpoint dapat diuji terpisah; event LIVE belum otomatis tersedia.")
    }
}

@Composable
private fun ProviderIntegrationCard(name: String, subtitle: String, events: List<String>, note: String) {
    var expanded by remember(name) { mutableStateOf(false) }
    var autoActivate by remember(name) { mutableStateOf(true) }
    var endpoint by remember(name) { mutableStateOf("") }
    var status by remember(name) { mutableStateOf("Belum terhubung") }
    var selectedEvents by remember(name) { mutableStateOf(events.toSet()) }
    Surface(color = IPanel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text(subtitle, color = IMuted, fontSize = 10.sp)
                    Text(status, color = Color(0xFFFFC16B), fontSize = 10.sp)
                }
                Switch(checked = autoActivate, onCheckedChange = { autoActivate = it }, enabled = true)
                IconButton(onClick = { expanded = !expanded }) { Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = IAccent) }
            }
            Text(if (autoActivate) "Auto Activate: ON saat LIVE (jika sudah terhubung)" else "Auto Activate: OFF", color = IAccent, fontSize = 10.sp)
            if (expanded) {
                Divider(color = Color(0xFF30394A), modifier = Modifier.padding(vertical = 8.dp))
                events.forEach { event ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = event in selectedEvents, onCheckedChange = { checked ->
                            selectedEvents = if (checked) selectedEvents + event else selectedEvents - event
                        })
                        Text(event, color = Color.White, fontSize = 11.sp)
                    }
                }
                if (name == "Custom Webhook") {
                    OutlinedTextField(endpoint, { endpoint = it; status = "Belum diuji" }, label = { Text("HTTPS endpoint") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedButton(onClick = {
                        status = if (endpoint.startsWith("https://")) "Endpoint tersimpan lokal; test koneksi belum dijalankan." else "Masukkan URL HTTPS."
                    }, modifier = Modifier.fillMaxWidth()) { Text("Simpan endpoint") }
                } else {
                    Text(note, color = IMuted, fontSize = 10.sp)
                    OutlinedButton(onClick = { status = "Menunggu API / kredensial resmi" }, modifier = Modifier.fillMaxWidth()) { Text("Connect account • setup required") }
                }
            }
        }
    }
}

@Composable
fun NetworkSpeedTest(onRecommendation: (String, String, String) -> Unit) {
    var running by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var uploadMbps by remember { mutableStateOf<Double?>(null) }
    var downloadMbps by remember { mutableStateOf<Double?>(null) }
    var pingMs by remember { mutableStateOf<Long?>(null) }
    val scope = rememberCoroutineScope()
    Surface(color = IPanel, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Wi-Fi Upload Speed Test", color = Color.White, fontWeight = FontWeight.SemiBold)
            Text("Mengukur throughput internet melalui endpoint uji Cloudflare. Hasil bergantung pada rute server dan kondisi jaringan.", color = IMuted, fontSize = 10.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Metric("Upload", uploadMbps?.let { "%.2f Mbps".format(it) } ?: "—", Modifier.weight(1f))
                Metric("Download", downloadMbps?.let { "%.2f Mbps".format(it) } ?: "—", Modifier.weight(1f))
                Metric("Ping", pingMs?.let { "$it ms" } ?: "—", Modifier.weight(1f))
            }
            Button(onClick = {
                running = true
                result = "Sedang menguji jaringan..."
                scope.launch {
                    val test = withContext(Dispatchers.IO) {
                        try {
                            var pingTotal = 0L
                            repeat(4) {
                                val start = System.nanoTime()
                                val c = URL("https://speed.cloudflare.com/__down?bytes=0").openConnection() as HttpURLConnection
                                c.connectTimeout = 8000; c.readTimeout = 8000
                                c.inputStream.use { it.readBytes() }
                                c.disconnect()
                                pingTotal += (System.nanoTime() - start) / 1_000_000
                            }
                            val downBytes = 4_000_000
                            val downStart = System.nanoTime()
                            val down = URL("https://speed.cloudflare.com/__down?bytes=$downBytes").openConnection() as HttpURLConnection
                            down.connectTimeout = 10000; down.readTimeout = 15000
                            val downloaded = down.inputStream.use { input -> val buffer = ByteArray(8192); var total = 0L; while (true) { val n = input.read(buffer); if (n < 0) break; total += n }; total }
                            down.disconnect()
                            val downSeconds = ((System.nanoTime() - downStart).coerceAtLeast(1)) / 1_000_000_000.0
                            val payload = ByteArray(1_000_000)
                            val upStart = System.nanoTime()
                            val up = URL("https://speed.cloudflare.com/__up").openConnection() as HttpURLConnection
                            up.requestMethod = "POST"; up.doOutput = true; up.connectTimeout = 10000; up.readTimeout = 15000
                            up.setRequestProperty("Content-Type", "application/octet-stream")
                            up.setFixedLengthStreamingMode(payload.size)
                            up.outputStream.use { it.write(payload) }
                            val code = up.responseCode
                            up.inputStream?.close(); up.disconnect()
                            if (code !in 200..299) error("Upload test HTTP $code")
                            val upSeconds = ((System.nanoTime() - upStart).coerceAtLeast(1)) / 1_000_000_000.0
                            Triple(downloaded * 8.0 / downSeconds / 1_000_000.0, payload.size * 8.0 / upSeconds / 1_000_000.0, pingTotal / 4)
                        } catch (e: Exception) { throw e }
                    }
                    if (test.isSuccess) {
                        val (down, up, ping) = test.getOrThrow()
                        downloadMbps = down; uploadMbps = up; pingMs = ping
                        val safe = (up * 0.65).coerceAtMost(8.0)
                        val rec = when {
                            safe >= 4.5 -> Triple("1080p", "30", (safe * 1000).toInt().coerceIn(3000, 6000).toString())
                            safe >= 2.0 -> Triple("720p", "30", (safe * 1000).toInt().coerceIn(1500, 3000).toString())
                            safe >= 1.0 -> Triple("480p", "30", (safe * 1000).toInt().coerceIn(800, 1500).toString())
                            else -> Triple("480p", "24", "700")
                        }
                        onRecommendation(rec.first, rec.second, rec.third)
                        result = "Tes selesai. Rekomendasi awal memakai 65% dari upload terukur sebagai cadangan."
                    } else {
                        result = "Tes gagal: " + (test.exceptionOrNull()?.message ?: "koneksi tidak tersedia")
                    }
                    running = false
                }
            }, enabled = !running, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.NetworkCheck, null); Spacer(Modifier.width(6.dp)); Text(if (running) "Testing..." else "Test Upload & Download")
            }
            result?.let { Text(it, color = IMuted, fontSize = 10.sp) }
            Text("Catatan: hasil speed test bukan jaminan kestabilan LIVE. Tes ulang pada jaringan dan lokasi yang akan dipakai siaran.", color = IMuted, fontSize = 10.sp)
        }
    }
}

@Composable
private fun Metric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, color = IMuted, fontSize = 9.sp)
        Text(value, color = IAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}
