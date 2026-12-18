package com.geozen.live

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import android.content.Context
import android.net.wifi.WifiManager
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URI
import org.json.JSONObject

private val IPanel = Color(0xFF171E2A)
private val IAccent = Color(0xFFE0B15A)
private val IMuted = Color(0xFF929DB0)

private data class HookConfig(val id: Int, val name: String, val endpoint: String, val key: String)

@Composable
fun IntegrationCenter(language: String = "id") {
    val en = language == "en"
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (en) "INTEGRATIONS & WEBHOOKS" else "PUSAT INTEGRASI & WEBHOOK", color = IAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Text(if (en) "Connect supported services, configure webhook endpoints, and review each connection status. Provider LIVE events still depend on an available and authorized event source." else "Hubungkan layanan yang didukung, atur endpoint webhook, dan periksa status tiap koneksi. Event LIVE dari penyedia tetap bergantung pada sumber event dan izin yang tersedia.", color = IMuted, fontSize = 11.sp)
        LiveEventBackendSettings(en)
        ProviderIntegrationCard("TikTok LIVE Events", "Gift, follow, like, share, komentar", listOf("Gift / Coins", "Follow", "Like", "Share", "Comment"), "Akses LIVE Events resmi belum dikonfigurasi.", false)
        ProviderIntegrationCard("Saweria", if (en) "Donation and payment alerts" else "Alert donasi dan pembayaran", listOf("Donation", "Donation message"), if (en) "A webhook URL and credentials are required according to Saweria documentation." else "Perlu URL webhook dan kredensial sesuai dokumentasi Saweria.", true, en)
        ProviderIntegrationCard("Socialbus", if (en) "Service alerts and events" else "Alert dan event layanan", listOf("Support / Donation", "Milestone"), if (en) "A webhook URL and credentials are required according to Socialbus documentation." else "Perlu URL webhook dan kredensial sesuai dokumentasi Socialbus.", true, en)
        ProviderIntegrationCard("Tako", if (en) "Donation and event alerts" else "Alert donasi dan event", listOf("Donation", "Membership / Event"), if (en) "A webhook URL and credentials are required according to Tako documentation." else "Perlu URL webhook dan kredensial sesuai dokumentasi Tako.", true, en)
        CustomWebhookManager()
    }
}


@Composable
private fun LiveEventBackendSettings(english: Boolean) {
    Surface(color = IPanel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (english) "GEOZEN LIVE EVENT RELAY" else "RELAY EVENT LIVE GEOZEN", color = IAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Icon(Icons.Default.CloudSync, contentDescription = null, tint = IAccent)
            }
            Text(
                if (english)
                    "The app connects to the GEOZEN Cloudflare relay automatically after TikTok login. No backend URL or server token is required here."
                else
                    "Aplikasi tersambung otomatis ke Cloudflare LIVE Relay GEOZEN setelah akun TikTok terhubung. Lu tidak perlu memasukkan URL backend atau token server di sini.",
                color = IMuted, fontSize = 11.sp
            )
            Divider(color = Color(0xFF30394A))
            Text(if (english) "EVENT SOURCE REQUIREMENT" else "SYARAT SUMBER EVENT", color = IAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text(
                if (english)
                    "Comments, gifts, follows, shares and likes appear only when the GEOZEN Song Request listener is deployed, running, and configured for the same TikTok account. The Cloudflare Worker relays those events to this app; it does not collect TikTok events by itself."
                else
                    "Komentar, gift, follow, share, dan like baru masuk jika listener GEOZEN Song Request sudah di-deploy, sedang berjalan, dan dikonfigurasi untuk akun TikTok yang sama. Cloudflare Worker hanya meneruskan event ke aplikasi; Worker tidak menangkap event TikTok sendirian.",
                color = IMuted, fontSize = 10.sp
            )
            Text(
                if (english)
                    "Connection to Cloudflare is automatic. If no events arrive, check the listener deployment and its server-side environment configuration."
                else
                    "Koneksi aplikasi ke Cloudflare berjalan otomatis. Jika event belum masuk, yang perlu diperiksa adalah deployment listener dan konfigurasi environment di server backend.",
                color = Color(0xFFFFC16B), fontSize = 10.sp
            )
        }
    }
}

@Composable
private fun ProviderIntegrationCard(name: String, subtitle: String, events: List<String>, note: String, credentialFields: Boolean, english: Boolean = false) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember(name) { context.getSharedPreferences("geozen_integrations", Context.MODE_PRIVATE) }
    var expanded by remember(name) { mutableStateOf(false) }
    var autoActivate by remember(name) { mutableStateOf(prefs.getBoolean("${name}_auto", true)) }
    var endpoint by remember(name) { mutableStateOf(prefs.getString("${name}_endpoint", "").orEmpty()) }
    var apiKey by remember(name) { mutableStateOf(prefs.getString("${name}_key", "").orEmpty()) }
    var revealKey by remember(name) { mutableStateOf(false) }
    var status by remember(name) { mutableStateOf(if (prefs.getBoolean("${name}_saved", false)) { if (english) "Saved on this device" else "Tersimpan di perangkat" } else if (english) "Not connected" else "Belum terhubung") }
    var selectedEvents by remember(name) { mutableStateOf(prefs.getStringSet("${name}_events", events.toSet())?.toSet() ?: events.toSet()) }
    Surface(color = IPanel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text(subtitle, color = IMuted, fontSize = 10.sp)
                    Text(status, color = Color(0xFFFFC16B), fontSize = 10.sp)
                }
                Switch(checked = autoActivate, onCheckedChange = { autoActivate = it; prefs.edit().putBoolean("${name}_auto", it).apply() })
                IconButton(onClick = { expanded = !expanded }) { Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = IAccent) }
            }
            Text(if (autoActivate) { if (english) "Auto Activate: ON (when connected)" else "Auto Activate: ON (setelah koneksi tersedia)" } else "Auto Activate: OFF", color = IAccent, fontSize = 10.sp)
            if (expanded) {
                Divider(color = Color(0xFF30394A), modifier = Modifier.padding(vertical = 8.dp))
                // Donation providers use their full event feed; do not expose redundant event-category checkboxes.
                if (!credentialFields) events.forEach { event ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = event in selectedEvents, onCheckedChange = { checked ->
                            selectedEvents = if (checked) selectedEvents + event else selectedEvents - event
                        })
                        Text(event, color = Color.White, fontSize = 11.sp)
                    }
                }
                if (credentialFields) {
                    OutlinedTextField(endpoint, { endpoint = it; status = "Belum diuji" }, label = { Text(if (english) "Webhook URL (HTTPS)" else "Webhook URL (HTTPS)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(apiKey, { apiKey = it; status = "Belum diuji" }, label = { Text(if (english) "API / Secret Key (optional)" else "API / Secret Key (opsional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                        visualTransformation = if (revealKey) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = { TextButton(onClick = { revealKey = !revealKey }) { Text(if (revealKey) { if (english) "Hide" else "Sembunyikan" } else { if (english) "Show" else "Tampilkan" }) } })
                    Text(note, color = IMuted, fontSize = 10.sp)
                    OutlinedButton(onClick = {
                        status = when {
                            !endpoint.startsWith("https://") -> "Masukkan URL HTTPS yang valid."
                            else -> {
                                prefs.edit()
                                    .putString("${name}_endpoint", endpoint)
                                    .putString("${name}_key", apiKey)
                                    .putBoolean("${name}_auto", autoActivate)
                                    .putStringSet("${name}_events", selectedEvents)
                                    .putBoolean("${name}_saved", true)
                                    .apply()
                                if (english) "Saved on this device; provider delivery is not verified." else "Tersimpan di perangkat; pengiriman event penyedia belum diverifikasi."
                            }
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text(if (english) "Save configuration" else "Simpan konfigurasi") }
                } else {
                    Text(note, color = IMuted, fontSize = 10.sp)
                    OutlinedButton(onClick = { status = "Menunggu OAuth / akses LIVE Events resmi" }, modifier = Modifier.fillMaxWidth()) { Text("Hubungkan akun TikTok") }
                }
            }
        }
    }
}

private fun sendWebhookTest(hook: HookConfig): String {
    val endpoint = runCatching { URI(hook.endpoint.trim()) }.getOrNull()
        ?: return "URL tidak valid."
    if (!endpoint.scheme.equals("https", true) || endpoint.host.isNullOrBlank() || endpoint.userInfo != null) {
        return "Gunakan URL HTTPS yang valid tanpa username/password di URL."
    }

    return try {
        val connection = (URL(endpoint.toASCIIString()).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 8000
            doOutput = true
            instanceFollowRedirects = false
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json, text/plain, */*")
            setRequestProperty("X-GEOZEN-Test", "true")
            if (hook.key.isNotBlank()) setRequestProperty("Authorization", "Bearer ${hook.key}")
        }
        val payload = JSONObject()
            .put("source", "GEOZEN")
            .put("type", "webhook.test")
            .put("test", true)
            .put("webhook", hook.name)
            .put("timestamp", System.currentTimeMillis())
            .toString()
        connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
        val code = connection.responseCode
        val responseText = runCatching {
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            stream?.bufferedReader()?.use { it.readText().take(180) }.orEmpty()
        }.getOrDefault("")
        connection.disconnect()
        when {
            code in 200..299 -> "Berhasil • HTTP $code (POST)"
            code in 300..399 -> "Endpoint mengalihkan permintaan (HTTP $code). Gunakan URL tujuan langsung."
            responseText.isNotBlank() -> "Endpoint menolak • HTTP $code: $responseText"
            else -> "Endpoint menolak • HTTP $code"
        }
    } catch (error: Exception) {
        "Test gagal: ${error.message ?: "koneksi gagal"}"
    }
}

@Composable
private fun CustomWebhookManager() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("geozen_integrations", Context.MODE_PRIVATE) }
    val restoredHooks = remember {
        runCatching {
            val saved = org.json.JSONArray(prefs.getString("custom_hooks", "[]"))
            buildList {
                for (i in 0 until saved.length()) {
                    val item = saved.getJSONObject(i)
                    add(HookConfig(item.optInt("id", i + 1), item.optString("name", "Webhook ${i + 1}"), item.optString("endpoint", ""), item.optString("key", "")))
                }
            }
        }.getOrDefault(emptyList())
    }
    var hooks by remember { mutableStateOf(restoredHooks) }
    var nextId by remember { mutableIntStateOf((restoredHooks.maxOfOrNull { it.id } ?: 1) + 1) }
    LaunchedEffect(hooks) {
        val encoded = org.json.JSONArray().apply {
            hooks.forEach { hook ->
                put(org.json.JSONObject().put("id", hook.id).put("name", hook.name).put("endpoint", hook.endpoint).put("key", hook.key))
            }
        }
        prefs.edit().putString("custom_hooks", encoded.toString()).apply()
    }
    var statuses by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var testingId by remember { mutableIntStateOf(-1) }
    val scope = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("CUSTOM WEBHOOK", color = IAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Text("Test POST dikirim langsung dari perangkat untuk memeriksa endpoint. Agar event LIVE asli diteruskan saat server aktif, daftarkan URL dan secret di GEOZEN_WEBHOOKS_JSON pada backend; konfigurasi lokal di sini tidak otomatis mengaktifkan pengiriman produksi.", color = IMuted, fontSize = 10.sp)
        if (hooks.isEmpty()) {
            Text("Belum ada custom webhook. Tekan Tambah untuk membuat endpoint pertama.", color = IMuted, fontSize = 10.sp)
        }
        hooks.forEach { hook ->
            var expanded by remember(hook.id) { mutableStateOf(true) }
            var reveal by remember(hook.id) { mutableStateOf(false) }
            Surface(color = IPanel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(hook.name.ifBlank { "Webhook tanpa nama" }, color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        IconButton(onClick = { expanded = !expanded }) { Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = IAccent) }
                        IconButton(onClick = { hooks = hooks.filterNot { it.id == hook.id }; statuses = statuses - hook.id }) { Icon(Icons.Default.Delete, null, tint = Color(0xFFFF8585)) }
                    }
                    if (expanded) {
                        OutlinedTextField(hook.name, { value -> hooks = hooks.map { if (it.id == hook.id) it.copy(name = value) else it }; statuses = statuses + (hook.id to "Belum diuji") }, label = { Text("Nama webhook") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        OutlinedTextField(hook.endpoint, { value -> hooks = hooks.map { if (it.id == hook.id) it.copy(endpoint = value.trim()) else it }; statuses = statuses + (hook.id to "Belum diuji") }, label = { Text("Endpoint HTTPS") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        OutlinedTextField(hook.key, { value -> hooks = hooks.map { if (it.id == hook.id) it.copy(key = value) else it }; statuses = statuses + (hook.id to "Belum diuji") }, label = { Text("Bearer token / API key (opsional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true, visualTransformation = if (reveal) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(), trailingIcon = { TextButton(onClick = { reveal = !reveal }) { Text(if (reveal) "Sembunyikan" else "Tampilkan") } })
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (testingId == hook.id) "Mengirim payload uji..." else statuses[hook.id] ?: "Belum diuji", color = IMuted, fontSize = 10.sp, modifier = Modifier.weight(1f))
                            OutlinedButton(onClick = {
                                when {
                                    hook.name.isBlank() -> statuses = statuses + (hook.id to "Isi nama webhook terlebih dahulu.")
                                    hook.endpoint.isBlank() -> statuses = statuses + (hook.id to "Isi endpoint HTTPS terlebih dahulu.")
                                    testingId != -1 -> Unit
                                    else -> {
                                        testingId = hook.id
                                        statuses = statuses + (hook.id to "Mengirim payload uji...")
                                        scope.launch {
                                            val result = withContext(Dispatchers.IO) { sendWebhookTest(hook) }
                                            statuses = statuses + (hook.id to result)
                                            testingId = -1
                                        }
                                    }
                                }
                            }, enabled = testingId == -1) { Text("Test POST") }
                        }
                    }
                }
            }
        }
        OutlinedButton(onClick = { val id = nextId; nextId += 1; hooks = hooks + HookConfig(id, "Webhook $id", "", "") }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Tambah Custom Webhook")
        }
        Text("Tes mengirim satu event simulasi bertipe webhook.test. Respons 2xx berarti endpoint menerima permintaan, bukan jaminan integrasi event produksi sudah berjalan.", color = IMuted, fontSize = 10.sp)
    }
}

@Composable
fun NetworkSpeedTest(
    onDeviceTest: () -> List<String>,
    onDeviceReport: (List<String>) -> Unit = {},
    onRecommendation: (String, String, String) -> Unit
) {
    var running by remember { mutableStateOf(false) }
    var stage by remember { mutableStateOf("idle") }
    var result by remember { mutableStateOf<String?>(null) }
    var uploadMbps by remember { mutableStateOf<Double?>(null) }
    var downloadMbps by remember { mutableStateOf<Double?>(null) }
    var pingMs by remember { mutableStateOf<Long?>(null) }
    var deviceReport by remember { mutableStateOf<List<String>>(emptyList()) }
    var wifiRssi by remember { mutableStateOf<Int?>(null) }
    var wifiLinkSpeed by remember { mutableStateOf<Int?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) {
        while (true) {
            val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val info = runCatching { wifi.connectionInfo }.getOrNull()
            wifiRssi = info?.rssi?.takeIf { it in -127..0 }
            wifiLinkSpeed = info?.linkSpeed?.takeIf { it > 0 }
            delay(1000)
        }
    }
    val scope = rememberCoroutineScope()
    Surface(color = IPanel, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text("TES PERFORMA & KOMPATIBILITAS", color = Color.White, fontWeight = FontWeight.SemiBold)
            Text("Satu proses berurutan: cek encoder dan resolusi yang didukung HP, lalu ukur upload/download dan latensi jaringan. Pengukuran ini bukan uji panas atau jaminan FPS saat LIVE.", color = IMuted, fontSize = 10.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Metric("Upload", uploadMbps?.let { "%.2f Mbps".format(it) } ?: "—", Modifier.weight(1f))
                Metric("Download", downloadMbps?.let { "%.2f Mbps".format(it) } ?: "—", Modifier.weight(1f))
                Metric("Ping HTTP", pingMs?.let { "$it ms" } ?: "—", Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Metric("Wi-Fi RSSI", wifiRssi?.let { "$it dBm" } ?: "—", Modifier.weight(1f))
                Metric("Link Wi-Fi", wifiLinkSpeed?.let { "$it Mbps" } ?: "—", Modifier.weight(1f))
            }
            if (deviceReport.isNotEmpty()) {
                Text("KOMPATIBILITAS PERANGKAT", color = IAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                deviceReport.forEach { Text(it, color = IMuted, fontSize = 9.sp) }
            }
            if (running) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(
                    when (stage) {
                        "device" -> "Tahap 1/2 • Memeriksa encoder, codec, dan ukuran video…"
                        "network" -> "Tahap 2/2 • Pemeriksaan perangkat selesai. Menguji upload dan jaringan…"
                        else -> "Menyiapkan tes…"
                    },
                    color = IAccent, fontSize = 10.sp
                )
            }
            Button(
                onClick = {
                    running = true
                    stage = "device"
                    result = null
                    uploadMbps = null
                    downloadMbps = null
                    pingMs = null
                    scope.launch {
                        val scan = withContext(Dispatchers.Default) { runCatching { onDeviceTest() } }
                        if (scan.isFailure) {
                            result = "Pemeriksaan perangkat gagal: " + (scan.exceptionOrNull()?.message ?: "tidak dapat membaca encoder")
                            stage = "done"
                            running = false
                            return@launch
                        }
                        deviceReport = scan.getOrThrow()
                        onDeviceReport(deviceReport)
                        stage = "network"
                        result = "Kompatibilitas selesai. Melanjutkan tes upload dan download…"
                        val test = withContext(Dispatchers.IO) {
                            runCatching {
                                var pingTotal = 0L
                                repeat(4) {
                                    val start = System.nanoTime()
                                    val c = URL("https://speed.cloudflare.com/__down?bytes=0").openConnection() as HttpURLConnection
                                    c.connectTimeout = 8000
                                    c.readTimeout = 8000
                                    c.inputStream.use { it.readBytes() }
                                    c.disconnect()
                                    pingTotal += (System.nanoTime() - start) / 1_000_000
                                }
                                val downBytes = 4_000_000
                                val downStart = System.nanoTime()
                                val down = URL("https://speed.cloudflare.com/__down?bytes=$downBytes").openConnection() as HttpURLConnection
                                down.connectTimeout = 10000
                                down.readTimeout = 20000
                                val downloaded = down.inputStream.use { input ->
                                    val buffer = ByteArray(32 * 1024)
                                    var total = 0L
                                    while (true) {
                                        val count = input.read(buffer)
                                        if (count < 0) break
                                        total += count
                                    }
                                    total
                                }
                                down.disconnect()
                                val downSeconds = ((System.nanoTime() - downStart).coerceAtLeast(1)) / 1_000_000_000.0
                                val payload = ByteArray(1_000_000)
                                val upStart = System.nanoTime()
                                val up = URL("https://speed.cloudflare.com/__up").openConnection() as HttpURLConnection
                                up.requestMethod = "POST"
                                up.doOutput = true
                                up.connectTimeout = 10000
                                up.readTimeout = 15000
                                up.setRequestProperty("Content-Type", "application/octet-stream")
                                up.setFixedLengthStreamingMode(payload.size)
                                up.outputStream.use { it.write(payload) }
                                val code = up.responseCode
                                runCatching { up.inputStream?.close() }
                                up.disconnect()
                                if (code !in 200..299) error("Upload test HTTP $code")
                                val upSeconds = ((System.nanoTime() - upStart).coerceAtLeast(1)) / 1_000_000_000.0
                                Triple(downloaded * 8.0 / downSeconds / 1_000_000.0, payload.size * 8.0 / upSeconds / 1_000_000.0, pingTotal / 4)
                            }
                        }
                        if (test.isSuccess) {
                            val (down, up, ping) = test.getOrThrow()
                            downloadMbps = down
                            uploadMbps = up
                            pingMs = ping
                            val safe = (up * 0.65).coerceAtMost(8.0)
                            val h264Lines = deviceReport.dropWhile { !it.startsWith("H.264:") }.drop(1).takeWhile { !it.startsWith("H.265:") }
                            val supports480 = h264Lines.any { it.contains("480p30=yes") }
                            val supports720 = h264Lines.any { it.contains("720p30=yes") }
                            val supports1080 = h264Lines.any { it.contains("1080p30=yes") }
                            val supports72060 = h264Lines.any { it.contains("720p60=yes") }
                            val rec = when {
                                safe >= 4.5 && supports1080 -> Triple("1080p", "30", (safe * 1000).toInt().coerceIn(3000, 6000).toString())
                                safe >= 2.0 && supports720 -> Triple("720p", "30", (safe * 1000).toInt().coerceIn(1500, 3000).toString())
                                supports480 -> Triple("480p", "30", (safe * 1000).toInt().coerceIn(700, 1500).toString())
                                supports720 -> Triple("720p", "30", (safe * 1000).toInt().coerceIn(1000, 2000).toString())
                                else -> Triple("480p", "24", "700")
                            }
                            val fpsNote = if (supports72060) " Encoder 720p60 juga terdeteksi, tetapi rekomendasi awal tetap 30 FPS agar lebih stabil." else ""
                            onRecommendation(rec.first, rec.second, rec.third)
                            result = "Tes selesai. Rekomendasi dibatasi kemampuan H.264 yang terdeteksi dan memakai 65% upload sebagai cadangan.$fpsNote"
                        } else {
                            result = "Tes jaringan gagal: " + (test.exceptionOrNull()?.message ?: "koneksi tidak tersedia")
                        }
                        stage = "done"
                        running = false
                    }
                },
                enabled = !running,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Speed, null)
                Spacer(Modifier.width(6.dp))
                Text(if (running) "Sedang menguji…" else "Test Performa")
            }
            result?.let { Text(it, color = IMuted, fontSize = 10.sp) }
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
