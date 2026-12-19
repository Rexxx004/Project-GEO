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
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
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
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

private var IPanel by mutableStateOf(Color(0xFF171E2A))
private val IAccent = Color(0xFFE0B15A)
private var IMuted by mutableStateOf(Color(0xFF929DB0))
private var IText by mutableStateOf(Color.White)
private var IBorder by mutableStateOf(Color(0xFF30394A))

private data class HookConfig(val id: Int, val name: String, val endpoint: String, val key: String)

private object IntegrationSecretStore {
    private const val KEY_ALIAS = "geozen.integration.secrets.v1"

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    fun encrypt(value: String): String {
        if (value.isEmpty()) return ""
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val packed = cipher.iv + encrypted
        return Base64.encodeToString(packed, Base64.NO_WRAP)
    }

    fun decrypt(value: String): String {
        if (value.isBlank()) return ""
        return runCatching {
            val packed = Base64.decode(value, Base64.NO_WRAP)
            require(packed.size > 12) { "Invalid encrypted value" }
            val iv = packed.copyOfRange(0, 12)
            val encrypted = packed.copyOfRange(12, packed.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        }.getOrDefault("")
    }

    fun read(prefs: android.content.SharedPreferences, key: String): String {
        val encrypted = prefs.getString("${key}_enc", null)
        if (!encrypted.isNullOrBlank()) return decrypt(encrypted)
        val legacy = prefs.getString(key, "").orEmpty()
        if (legacy.isNotEmpty()) {
            runCatching { prefs.edit().putString("${key}_enc", encrypt(legacy)).remove(key).apply() }
        }
        return legacy
    }

    fun write(prefs: android.content.SharedPreferences, key: String, value: String) {
        val editor = prefs.edit().remove(key)
        if (value.isBlank()) editor.remove("${key}_enc")
        else editor.putString("${key}_enc", encrypt(value))
        editor.apply()
    }
}


@Composable
fun IntegrationCenter(language: String = "id", darkTheme: Boolean = true) {
    val en = language == "en"
    SideEffect {
        IPanel = if (darkTheme) Color(0xFF171E2A) else Color(0xFFFFFFFF)
        IMuted = if (darkTheme) Color(0xFF929DB0) else Color(0xFF586477)
        IText = if (darkTheme) Color.White else Color(0xFF18202C)
        IBorder = if (darkTheme) Color(0xFF30394A) else Color(0xFFD8DEE8)
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Icon(Icons.Default.Hub, contentDescription = null, tint = IAccent, modifier = Modifier.size(18.dp))
            Text(if (en) "INTEGRATIONS & WEBHOOKS" else "PUSAT INTEGRASI & WEBHOOK", color = IAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Text(if (en) "Connect supported services, configure webhook endpoints, and review each connection status. Provider LIVE events still depend on an available and authorized event source." else "Hubungkan layanan yang didukung, atur endpoint webhook, dan periksa status tiap koneksi. Event LIVE dari penyedia tetap bergantung pada sumber event dan izin yang tersedia.", color = IMuted, fontSize = 11.sp)
        LiveEventBackendSettings(en)
        ProviderAvailabilityCard("TikTok LIVE Events", en)
        ProviderIntegrationCard(
            "Saweria", if (en) "Donation events • webhook endpoint and signing secret" else "Event donasi • URL webhook dan secret penanda tangan",
            listOf("donation", "goal"),
            if (en) "Save the destination URL and secret on this device for reference. Production delivery still requires the same target and secret to be registered in GEOZEN_WEBHOOKS_JSON on the Song Request backend." else "URL tujuan dan secret disimpan di perangkat sebagai konfigurasi. Pengiriman produksi tetap memerlukan target dan secret yang sama didaftarkan pada GEOZEN_WEBHOOKS_JSON di backend Song Request.",
            credentialFields = true, english = en
        )
        ProviderIntegrationCard(
            "Sociabuzz", if (en) "Donation events • webhook endpoint and signing secret" else "Event donasi • URL webhook dan secret penanda tangan",
            listOf("donation", "goal"),
            if (en) "Local configuration only. Register the matching URL and secret in GEOZEN_WEBHOOKS_JSON on the backend to receive production events." else "Konfigurasi lokal saja. Daftarkan URL dan secret yang sama di GEOZEN_WEBHOOKS_JSON pada backend agar event produksi diterima.",
            credentialFields = true, english = en
        )
        ProviderIntegrationCard(
            "Tako", if (en) "Donation events • webhook endpoint and signing secret" else "Event donasi • URL webhook dan secret penanda tangan",
            listOf("donation", "goal"),
            if (en) "Local configuration only. Register the matching URL and secret in GEOZEN_WEBHOOKS_JSON on the backend to receive production events." else "Konfigurasi lokal saja. Daftarkan URL dan secret yang sama di GEOZEN_WEBHOOKS_JSON pada backend agar event produksi diterima.",
            credentialFields = true, english = en
        )
        CustomWebhookManager(en)
    }
}


@Composable
private fun ProviderAvailabilityCard(name: String, english: Boolean) {
    Surface(color = IPanel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(name, color = IText, fontWeight = FontWeight.SemiBold)
            Text(if (english) "Not connected in this build" else "Belum terhubung pada build ini", color = Color(0xFFFFC16B), fontSize = 10.sp)
            Text(
                if (english) "A verified incoming-event adapter is not implemented yet. No API key or webhook URL entered here would make this provider work, so GEOZEN does not show inactive setup controls."
                else "Adaptor event masuk yang terverifikasi belum dibuat. Memasukkan API key atau URL webhook di sini tidak akan membuat layanan ini berfungsi, jadi GEOZEN tidak menampilkan kontrol pengaturan yang belum aktif.",
                color = IMuted, fontSize = 10.sp
            )
        }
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
                    "No relay URL or server token is entered here. GEOZEN derives the WebSocket endpoint from its configured OAuth backend URL and authenticates with the saved app session token. The socket is opened by the Floating Monitor service when that service is started."
                else
                    "Lu tidak perlu memasukkan URL relay atau token server di sini. GEOZEN membentuk endpoint WebSocket dari URL backend OAuth yang sudah dikonfigurasi dan memakai token sesi aplikasi untuk autentikasi. Koneksi relay dibuka oleh layanan Floating Monitor saat layanan itu dijalankan.",
                color = IMuted, fontSize = 11.sp
            )
            Divider(color = IBorder)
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
                    "The relay connection is automatic only while Floating Monitor is running and the backend session is valid. If no events arrive, check the listener deployment and its server-side environment configuration."
                else
                    "Koneksi relay berjalan otomatis hanya saat Floating Monitor aktif dan sesi backend masih valid. Jika event belum masuk, periksa deployment listener dan konfigurasi environment di server backend.",
                color = Color(0xFFFFC16B), fontSize = 10.sp
            )
        }
    }
}

@Composable
private fun ProviderIntegrationCard(name: String, subtitle: String, events: List<String>, note: String, credentialFields: Boolean, english: Boolean = false) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember(name) { context.getSharedPreferences("geozen_integrations", Context.MODE_PRIVATE) }
    var expanded by remember(name) { mutableStateOf(true) }
    var endpoint by remember(name) { mutableStateOf(prefs.getString("${name}_endpoint", "").orEmpty()) }
    var apiKey by remember(name) { mutableStateOf(IntegrationSecretStore.read(prefs, "${name}_key")) }
    var revealKey by remember(name) { mutableStateOf(false) }
    var status by remember(name) { mutableStateOf(if (prefs.getBoolean("${name}_saved", false)) { if (english) "Saved on this device (encrypted)" else "Tersimpan aman di perangkat" } else if (english) "Not connected" else "Belum terhubung") }
    var selectedEvents by remember(name) { mutableStateOf(prefs.getStringSet("${name}_events", events.toSet())?.toSet() ?: events.toSet()) }
    Surface(color = IPanel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Link, contentDescription = null, tint = IAccent, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, color = IText, fontWeight = FontWeight.SemiBold)
                    Text(subtitle, color = IMuted, fontSize = 10.sp)
                    Text(status, color = Color(0xFFFFC16B), fontSize = 10.sp)
                }
                IconButton(onClick = { expanded = !expanded }) { Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = IAccent) }
            }
            if (expanded) {
                Divider(color = IBorder, modifier = Modifier.padding(vertical = 8.dp))
                // Donation providers use their full event feed; do not expose redundant event-category checkboxes.
                if (!credentialFields) events.forEach { event ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = event in selectedEvents, onCheckedChange = { checked ->
                            selectedEvents = if (checked) selectedEvents + event else selectedEvents - event
                        })
                        Text(event, color = IText, fontSize = 11.sp)
                    }
                }
                if (credentialFields) {
                    OutlinedTextField(endpoint, { endpoint = it; status = if (english) "Not tested" else "Belum diuji" }, label = { Text(if (english) "Webhook URL (HTTPS)" else "Webhook URL (HTTPS)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(apiKey, { apiKey = it; status = if (english) "Not tested" else "Belum diuji" }, label = { Text(if (english) "HMAC signing secret (optional)" else "Secret penanda tangan HMAC (opsional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                        visualTransformation = if (revealKey) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = { TextButton(onClick = { revealKey = !revealKey }) { Text(if (revealKey) { if (english) "Hide" else "Sembunyikan" } else { if (english) "Show" else "Tampilkan" }) } })
                    Text(note, color = IMuted, fontSize = 10.sp)
                    OutlinedButton(onClick = {
                        val parsed = runCatching { URI(endpoint.trim()) }.getOrNull()
                        status = when {
                            parsed == null || !parsed.scheme.equals("https", true) || parsed.host.isNullOrBlank() || parsed.userInfo != null -> if (english) "Enter a valid HTTPS URL without embedded credentials." else "Masukkan URL HTTPS valid tanpa username/password di URL."
                            else -> {
                                endpoint = parsed.toASCIIString()
                                prefs.edit()
                                    .putString("${name}_endpoint", endpoint)
                                    .putStringSet("${name}_events", selectedEvents)
                                    .putBoolean("${name}_saved", true)
                                    .apply()
                                IntegrationSecretStore.write(prefs, "${name}_key", apiKey)
                                if (english) "Saved encrypted on this device only. Server delivery is not connected yet." else "Tersimpan terenkripsi di perangkat saja. Pengiriman dari server belum terhubung."
                            }
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text(if (english) "Save configuration" else "Simpan konfigurasi") }
                } else {
                    Text(note, color = IMuted, fontSize = 10.sp)
                    Text(if (english) "Official TikTok LIVE Events access is not enabled for this app yet. Connecting the TikTok profile does not grant event access." else "Akses TikTok LIVE Events resmi belum tersedia untuk aplikasi ini. Menghubungkan profil TikTok tidak otomatis memberi akses event.", color = IMuted, fontSize = 10.sp)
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

        }
        val payload = JSONObject()
            .put("source", "GEOZEN")
            .put("type", "webhook.test")
            .put("test", true)
            .put("webhook", hook.name)
            .put("timestamp", System.currentTimeMillis())
            .toString()
        if (hook.key.isNotBlank()) {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(hook.key.toByteArray(Charsets.UTF_8), "HmacSHA256"))
            val signature = mac.doFinal(payload.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
            connection.setRequestProperty("X-GEOZEN-Signature", "sha256=$signature")
        }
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
private fun CustomWebhookManager(english: Boolean = false) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("geozen_integrations", Context.MODE_PRIVATE) }
    val restoredHooks = remember {
        runCatching {
            val saved = org.json.JSONArray(IntegrationSecretStore.read(prefs, "custom_hooks").ifBlank { "[]" })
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
        IntegrationSecretStore.write(prefs, "custom_hooks", encoded.toString())
    }
    var statuses by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var testingId by remember { mutableIntStateOf(-1) }
    val scope = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Icon(Icons.Default.Webhook, contentDescription = null, tint = IAccent, modifier = Modifier.size(18.dp))
            Text("CUSTOM WEBHOOK", color = IAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Text(if (english) "Webhook secrets are encrypted with Android Keystore. Test POST is sent from this device. Production LIVE delivery still requires the URL and secret in GEOZEN_WEBHOOKS_JSON on the backend." else "Secret webhook dienkripsi memakai Android Keystore. Test POST dikirim dari perangkat. Pengiriman event LIVE produksi tetap memerlukan URL dan secret di GEOZEN_WEBHOOKS_JSON pada backend.", color = IMuted, fontSize = 10.sp)
        if (hooks.isEmpty()) {
            Text(if (english) "No custom webhook yet. Tap Add to create the first endpoint." else "Belum ada custom webhook. Tekan Tambah untuk membuat endpoint pertama.", color = IMuted, fontSize = 10.sp)
        }
        hooks.forEach { hook ->
            var expanded by remember(hook.id) { mutableStateOf(true) }
            var reveal by remember(hook.id) { mutableStateOf(false) }
            Surface(color = IPanel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(hook.name.ifBlank { if (english) "Unnamed webhook" else "Webhook tanpa nama" }, color = IText, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        IconButton(onClick = { expanded = !expanded }) { Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = IAccent) }
                        IconButton(onClick = { hooks = hooks.filterNot { it.id == hook.id }; statuses = statuses - hook.id }) { Icon(Icons.Default.Delete, null, tint = Color(0xFFFF8585)) }
                    }
                    if (expanded) {
                        OutlinedTextField(hook.name, { value -> hooks = hooks.map { if (it.id == hook.id) it.copy(name = value) else it }; statuses = statuses + (hook.id to if (english) "Not tested" else "Belum diuji") }, label = { Text(if (english) "Webhook name" else "Nama webhook") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        OutlinedTextField(hook.endpoint, { value -> hooks = hooks.map { if (it.id == hook.id) it.copy(endpoint = value.trim()) else it }; statuses = statuses + (hook.id to if (english) "Not tested" else "Belum diuji") }, label = { Text(if (english) "HTTPS endpoint" else "Endpoint HTTPS") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        OutlinedTextField(hook.key, { value -> hooks = hooks.map { if (it.id == hook.id) it.copy(key = value) else it }; statuses = statuses + (hook.id to "Belum diuji") }, label = { Text(if (english) "HMAC signing secret (optional)" else "Secret penanda tangan HMAC (opsional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true, visualTransformation = if (reveal) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(), trailingIcon = { TextButton(onClick = { reveal = !reveal }) { Text(if (reveal) { if (english) "Hide" else "Sembunyikan" } else { if (english) "Show" else "Tampilkan" }) } })
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (testingId == hook.id) {
                                    if (english) "Sending test payload..." else "Mengirim payload uji..."
                                } else {
                                    statuses[hook.id] ?: if (english) "Not tested" else "Belum diuji"
                                },
                                color = IMuted, fontSize = 10.sp, modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(onClick = {
                                when {
                                    hook.name.isBlank() -> statuses = statuses + (hook.id to if (english) "Enter a webhook name first." else "Isi nama webhook terlebih dahulu.")
                                    hook.endpoint.isBlank() -> statuses = statuses + (hook.id to if (english) "Enter the HTTPS endpoint first." else "Isi endpoint HTTPS terlebih dahulu.")
                                    testingId != -1 -> Unit
                                    else -> {
                                        testingId = hook.id
                                        statuses = statuses + (hook.id to if (english) "Sending test payload..." else "Mengirim payload uji...")
                                        scope.launch {
                                            val result = withContext(Dispatchers.IO) { sendWebhookTest(hook) }
                                            statuses = statuses + (hook.id to result)
                                            testingId = -1
                                        }
                                    }
                                }
                            }, enabled = testingId == -1) { Text(if (english) "Test POST" else "Test POST") }
                        }
                    }
                }
            }
        }
        OutlinedButton(onClick = { val id = nextId; nextId += 1; hooks = hooks + HookConfig(id, if (english) "Webhook $id" else "Webhook $id", "", "") }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text(if (english) "Add custom webhook" else "Tambah Custom Webhook")
        }
        Text(if (english) "The test sends one simulated webhook.test event. A 2xx response means the endpoint accepted the request; it does not prove production event delivery is active." else "Tes mengirim satu event simulasi webhook.test. Respons 2xx berarti endpoint menerima permintaan, bukan jaminan event produksi sudah berjalan.", color = IMuted, fontSize = 10.sp)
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
            Text("TES PERFORMA & KOMPATIBILITAS", color = IText, fontWeight = FontWeight.SemiBold)
            Text("Satu proses berurutan: cek codec/resolusi, uji singkat configure/start encoder H.264 tanpa mengirim frame, lalu ukur upload internet. Ini bukan benchmark FPS atau uji panas jangka panjang.", color = IMuted, fontSize = 10.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Metric("Upload internet", uploadMbps?.let { "%.2f Mbps".format(it) } ?: "—", Modifier.weight(1f))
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
                        result = "Kompatibilitas selesai. Melanjutkan tes upload internet…"
                        val test = withContext(Dispatchers.IO) {
                            runCatching {
                                val payload = ByteArray(2_000_000)
                                val upStart = System.nanoTime()
                                val up = URL("https://speed.cloudflare.com/__up").openConnection() as HttpURLConnection
                                up.requestMethod = "POST"
                                up.doOutput = true
                                up.connectTimeout = 10000
                                up.readTimeout = 20000
                                up.setRequestProperty("Content-Type", "application/octet-stream")
                                up.setFixedLengthStreamingMode(payload.size)
                                up.outputStream.use { it.write(payload) }
                                val code = up.responseCode
                                runCatching { up.inputStream?.close() }
                                up.disconnect()
                                if (code !in 200..299) error("Upload test HTTP $code")
                                val upSeconds = ((System.nanoTime() - upStart).coerceAtLeast(1)) / 1_000_000_000.0
                                payload.size * 8.0 / upSeconds / 1_000_000.0
                            }
                        }
                        if (test.isSuccess) {
                            val up = test.getOrThrow()
                            uploadMbps = up
                            val safe = (up * 0.65).coerceAtMost(8.0)
                            val h264Lines = deviceReport.dropWhile { !it.startsWith("H.264:") }.drop(1).takeWhile { !it.startsWith("H.265:") }
                            val supports480 = h264Lines.any { it.contains("480p30=yes") }
                            val supports720 = h264Lines.any { it.contains("720p30=yes") }
                            val supports1080 = h264Lines.any { it.contains("1080p30=yes") }
                            val supports72060 = h264Lines.any { it.contains("720p60=yes") }
                            val hasH264 = deviceReport.any { it.startsWith("H.264: tersedia") }
                            val rec = when {
                                safe >= 4.5 && supports1080 -> Triple("1080p", "30", (safe * 1000).toInt().coerceIn(3000, 6000).toString())
                                safe >= 2.0 && supports720 -> Triple("720p", "30", (safe * 1000).toInt().coerceIn(1500, 3000).toString())
                                supports480 -> Triple("480p", "30", (safe * 1000).toInt().coerceIn(700, 1500).toString())
                                supports720 -> Triple("720p", "30", (safe * 1000).toInt().coerceIn(1000, 2000).toString())
                                else -> Triple("480p", "24", "700")
                            }
                            val fpsNote = if (supports72060) " Encoder 720p60 juga terdeteksi, tetapi rekomendasi awal tetap 30 FPS agar lebih stabil." else ""
                            val codecNote = if (hasH264) "" else " Encoder H.264 tidak terdeteksi; rekomendasi resolusi ini belum menjamin output bisa dijalankan."
                            onRecommendation(rec.first, rec.second, rec.third)
                            result = "Tes upload selesai. Rekomendasi dibatasi kemampuan H.264 yang terdeteksi dan memakai 65% upload sebagai cadangan.$fpsNote$codecNote"
                        } else {
                            result = "Tes upload gagal: " + (test.exceptionOrNull()?.message ?: "koneksi tidak tersedia")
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
