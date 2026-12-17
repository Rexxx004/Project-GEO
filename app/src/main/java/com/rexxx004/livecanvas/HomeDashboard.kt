package com.geozen.live

import androidx.compose.foundation.background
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import android.content.Intent
import android.net.Uri
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast

private val HomePanel = Color(0xFF171E2A)
private val HomeAccent = Color(0xFFE0B15A)
private val HomeMuted = Color(0xFF929DB0)

data class OverlayPreviewItem(val type: String, val x: Float, val y: Float, val width: Float, val height: Float, val detail: String, val textColor: String, val textSize: Float, val bold: Boolean, val visible: Boolean = true)

@Composable
fun HomeDashboard(
    outputName: String,
    resolution: String,
    captureReady: Boolean,
    outputPreview: List<OverlayPreviewItem>,
    language: String,
    testEvent: String,
    onTestEvent: (String) -> Unit,
    liveTitle: String,
    onLiveTitleChange: (String) -> Unit,
    liveDescription: String,
    onLiveDescriptionChange: (String) -> Unit,
    liveGame: String,
    onLiveGameChange: (String) -> Unit,
    broadcastStatus: String,
    broadcastMessage: String,
    onGoLive: () -> Unit,
    onStopLive: () -> Unit,
    onOpenEditor: () -> Unit,
    onOpenPerformance: () -> Unit,
    onOpenIntegrations: () -> Unit
) {
    val context = LocalContext.current
    var testComment by remember { mutableStateOf("Halo GEOZEN!") }
    fun openTikTokLiveCenter() {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://livecenter.tiktok.com/producer")))
        }.onFailure {
            Toast.makeText(context, "Tidak bisa membuka TikTok LIVE Center.", Toast.LENGTH_SHORT).show()
        }
    }
    fun copyLiveDetails() {
        val details = buildString {
            append("Judul LIVE: ").append(liveTitle).append("\n")
            append("Deskripsi: ").append(liveDescription).append("\n")
            append("Game/Kategori: ").append(liveGame)
        }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Detail TikTok LIVE", details))
        Toast.makeText(context, "Detail LIVE disalin. Tempelkan di TikTok LIVE Center.", Toast.LENGTH_SHORT).show()
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(11.dp)) {
        Surface(color = HomePanel, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (language == "en") "LIVE CONTROL CENTER" else "PUSAT KONTROL LIVE", color = HomeAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text(if (language == "en") "Ready to go LIVE?" else "Siap untuk LIVE?", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Black)
                Text("Preset output: $outputName • Canvas $resolution", color = HomeMuted, fontSize = 11.sp)
                HorizontalDivider(color = Color.White.copy(alpha = .08f))
                Text(if (language == "en") "LIVE SETTINGS" else "PENGATURAN LIVE", color = HomeAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = liveTitle, onValueChange = onLiveTitleChange,
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(if (language == "en") "LIVE title" else "Judul LIVE") }, placeholder = { Text(if (language == "en") "Example: Rank push with viewers" else "Contoh: Push rank bareng viewer") }
                )
                OutlinedTextField(
                    value = liveDescription, onValueChange = onLiveDescriptionChange,
                    modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 4,
                    label = { Text(if (language == "en") "LIVE description" else "Deskripsi LIVE") }, placeholder = { Text(if (language == "en") "Write a description for viewers..." else "Tulis deskripsi untuk penonton...") }
                )
                OutlinedTextField(
                    value = liveGame, onValueChange = onLiveGameChange,
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(if (language == "en") "Game / category (copy to TikTok LIVE Center)" else "Game / kategori TikTok (salin ke LIVE Center)") }, placeholder = { Text(if (language == "en") "Game category for this LIVE session" else "Kategori game untuk sesi LIVE") }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = ::openTikTokLiveCenter, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.OpenInNew, null); Spacer(Modifier.width(5.dp))
                        Text(if (language == "en") "Open LIVE Center" else "Buka LIVE Center", fontSize = 10.sp)
                    }
                    OutlinedButton(onClick = ::copyLiveDetails, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.ContentCopy, null); Spacer(Modifier.width(5.dp))
                        Text(if (language == "en") "Copy details" else "Salin detail", fontSize = 10.sp)
                    }
                }
                Text(
                    if (language == "en") "Opens TikTok's official LIVE Center. GEOZEN can copy these details, but TikTok does not currently expose an official API for automatic title/category syncing here."
                    else "Membuka LIVE Center resmi TikTok. GEOZEN bisa menyalin detail ini, tetapi belum tersedia API resmi untuk menyinkronkan judul/kategori secara otomatis.",
                    color = HomeMuted, fontSize = 9.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("Mobile Legends", "PUBG Mobile", "Free Fire").forEach { game ->
                        SuggestionChip(onClick = { onLiveGameChange(game) }, label = { Text(game, fontSize = 9.sp) })
                    }
                }
                if (broadcastStatus == "live" || broadcastStatus == "connecting") {
                    OutlinedButton(onClick = onStopLive, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Stop, null); Spacer(Modifier.width(7.dp))
                        Text(if (language == "en") "STOP OUTPUT" else "HENTIKAN OUTPUT", fontWeight = FontWeight.Bold)
                    }
                } else {
                    Button(onClick = onGoLive, modifier = Modifier.fillMaxWidth(), enabled = liveTitle.isNotBlank() && broadcastStatus != "stopping") {
                        Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(7.dp)); Text(if (language == "en") "GO LIVE" else "MULAI LIVE", fontWeight = FontWeight.Bold)
                    }
                }
                Surface(color = Color(0xFF202938), shape = RoundedCornerShape(9.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("OUTPUT STATUS • " + broadcastStatus.uppercase(), color = if (broadcastStatus == "live") Color(0xFF80D6A2) else HomeAccent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        Text(broadcastMessage, color = Color.White, fontSize = 10.sp)
                        Text(if (captureReady) "Izin screen capture pernah diberikan pada sesi ini." else "Izin screen capture akan diminta saat memulai jalur RTMP fallback.", color = HomeMuted, fontSize = 9.sp)
                    }
                }
                Text(stringResource(R.string.live_center_api_note), color = HomeMuted, fontSize = 9.sp)
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (language == "en") "OUTPUT PRESET" else "PRESET OUTPUT", color = HomeAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = onOpenEditor) { Text(if (language == "en") "Open preset" else "Buka preset", color = HomeAccent); Icon(Icons.Default.ChevronRight, null, tint = HomeAccent) }
        }
        Surface(color = HomePanel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(outputName, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(if (language == "en") "$resolution px • Overlay preview active" else "$resolution px • Preview overlay aktif", color = HomeMuted, fontSize = 10.sp)
                    }
                    Icon(Icons.Default.Layers, null, tint = HomeAccent)
                }
                BoxWithConstraints(Modifier.fillMaxWidth().height(220.dp).background(Color(0xFF070A10), RoundedCornerShape(10.dp)).padding(8.dp), contentAlignment = Alignment.Center) {
                    val dims = resolution.split("×").mapNotNull { it.trim().toFloatOrNull() }
                    val ratio = if (dims.size == 2 && dims[0] > 0f && dims[1] > 0f) dims[0] / dims[1] else 9f / 16f
                    val canvasHeight = maxHeight.coerceAtMost(maxWidth / ratio)
                    val canvasWidth = canvasHeight * ratio
                    Box(Modifier.width(canvasWidth).height(canvasHeight).background(Color(0xFF1B2635), RoundedCornerShape(5.dp))) {
                        if (outputPreview.isEmpty()) {
                            Text(if (language == "en") "EMPTY PRESET" else "PRESET KOSONG", color = HomeMuted, fontSize = 9.sp, modifier = Modifier.align(Alignment.Center))
                        } else {
                            outputPreview.filter { it.visible }.forEach { item ->
                                val left = (canvasWidth * item.x.coerceIn(0f, 1f)).coerceAtLeast(0.dp)
                                val top = (canvasHeight * item.y.coerceIn(0f, 1f)).coerceAtLeast(0.dp)
                                val itemWidth = (canvasWidth * item.width.coerceIn(.01f, 1f)).coerceAtLeast(8.dp)
                                val itemHeight = (canvasHeight * item.height.coerceIn(.01f, 1f)).coerceAtLeast(8.dp)
                                val tint = runCatching { Color(android.graphics.Color.parseColor(item.textColor)) }.getOrDefault(HomeAccent)
                                Surface(color = when (item.type) { "Background" -> Color.Transparent; else -> Color(0xCC101722) },
                                    shape = RoundedCornerShape(3.dp), modifier = Modifier.offset(x = left, y = top).width(itemWidth).height(itemHeight)
                                        .then(if (item.type == "Background") Modifier else Modifier.padding(1.dp))) {
                                    Box(Modifier.fillMaxSize().padding(2.dp), contentAlignment = Alignment.Center) {
                                        if (item.type == "Image / Logo" && item.detail.startsWith("content://")) {
                                            androidx.compose.ui.viewinterop.AndroidView(
                                                factory = { context -> android.widget.ImageView(context).apply {
                                                    setImageURI(android.net.Uri.parse(item.detail))
                                                    scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                                                } },
                                                update = { view -> view.setImageURI(android.net.Uri.parse(item.detail)) },
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Text(
                                                text = when (item.type) {
                                                    "Text", "Running Text" -> item.detail.ifBlank { item.type.uppercase() }
                                                    "Music Widget" -> if (language == "en") "NOW PLAYING • Artist" else "SEDANG DIPUTAR • Artis"
                                                    "Image / Logo" -> if (language == "en") "IMAGE / LOGO" else "GAMBAR / LOGO"
                                                    else -> item.type.uppercase()
                                                },
                                                color = if (item.type == "Text" || item.type == "Running Text") tint else HomeAccent,
                                                fontSize = (item.textSize * (canvasWidth.value / 1080f)).coerceIn(5f, 10f).sp,
                                                fontWeight = if (item.bold) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 2
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Text(if (language == "en") "This preview shows the preset layer layout. It is not the actual LIVE capture output." else "Preview ini merepresentasikan susunan layer preset. Ini bukan capture output LIVE.", color = HomeMuted, fontSize = 9.sp)
            }
        }

        Text(if (language == "en") "TIKTOK EVENT & COMMENT TEST" else "UJI EVENT & KOMENTAR TIKTOK", color = HomeAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Surface(color = HomePanel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (language == "en") "EVENT SIMULATION" else "SIMULASI EVENT", color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("TEST ONLY", color = HomeAccent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedTextField(
                    value = testComment, onValueChange = { testComment = it },
                    label = { Text(if (language == "en") "Enter a test comment" else "Tulis komentar uji") }, modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                Button(onClick = { onTestEvent("COMMENT • $testComment") }, modifier = Modifier.fillMaxWidth(), enabled = testComment.isNotBlank()) {
                    Icon(Icons.Default.Chat, null); Spacer(Modifier.width(7.dp)); Text(if (language == "en") "Test comment" else "Uji komentar")
                }
                listOf(
                    listOf("GIFT", "GIFT COMBO", "FOLLOW"),
                    listOf("LIKE", "SHARE", "JOIN"),
                    listOf("SUBSCRIBE", "QUESTION", "EMOTE"),
                    listOf("GOAL", "FAN CLUB", "PK")
                ).forEach { events ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        events.forEach { event ->
                            OutlinedButton(
                                onClick = { onTestEvent("$event • Event simulasi") },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 2.dp, vertical = 7.dp)
                            ) {
                                Text(event, fontSize = 8.sp, maxLines = 1)
                            }
                        }
                    }
                }
                Surface(color = Color(0xFF202938), shape = RoundedCornerShape(9.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(if (language == "en") "ALERT PREVIEW" else "PREVIEW ALERT", color = HomeAccent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        Text(testEvent, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("Event simulasi hanya untuk memeriksa tampilan. Event asli dan pengiriman ke LIVE memerlukan integrasi TikTok resmi yang saat ini belum aktif.", color = HomeMuted, fontSize = 9.sp)
                    }
                }
            }
        }

        Text(if (language == "en") "SYSTEM STATUS" else "STATUS SISTEM", color = HomeAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Surface(color = HomePanel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusLine("Perangkat", "Terdeteksi")
                StatusLine("Koneksi Wi-Fi", "Belum dimonitor")
                StatusLine("Preset overlay", outputName)
                StatusLine("Integrasi LIVE", "Menunggu otorisasi resmi")
                StatusLine("Akun TikTok", "Belum terhubung")
            }
        }
        Surface(color = HomePanel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (language == "en") "LAST LIVE SESSION" else "HASIL SESI LIVE TERAKHIR", color = HomeAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text(if (language == "en") "No LIVE session history yet." else "Belum ada riwayat LIVE.", color = Color.White, fontWeight = FontWeight.SemiBold)
                Text("Jumlah penonton, likes, gift, dan statistik lainnya akan ditampilkan setelah sesi LIVE selesai dan data aslinya tersedia.", color = HomeMuted, fontSize = 10.sp)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onOpenPerformance, modifier = Modifier.weight(1f)) { Icon(Icons.Default.Speed, null); Spacer(Modifier.width(5.dp)); Text(if (language == "en") "Device & Wi-Fi" else "Perangkat & Wi-Fi") }
            OutlinedButton(onClick = onOpenIntegrations, modifier = Modifier.weight(1f)) { Icon(Icons.Default.Extension, null); Spacer(Modifier.width(5.dp)); Text(if (language == "en") "Integrations" else "Integrasi") }
        }
        Text("GEOZEN • Mobile Streaming Studio", color = HomeMuted, fontSize = 9.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}
@Composable
private fun StatusLine(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = HomeMuted, fontSize = 11.sp, modifier = Modifier.weight(1f))
        Text(value, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}
@Composable
fun FirstLaunchSetup(onGrant: (List<String>) -> Unit, onContinue: () -> Unit) {
    val permissions = buildList {
        add(android.Manifest.permission.RECORD_AUDIO)
        add(android.Manifest.permission.CAMERA)
        if (android.os.Build.VERSION.SDK_INT >= 33) add("android.permission.POST_NOTIFICATIONS")
    }
    Box(Modifier.fillMaxSize().background(Color(0xFF0B0F16)).padding(22.dp), contentAlignment = Alignment.Center) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("GEOZEN", color = HomeAccent, fontSize = 27.sp, fontWeight = FontWeight.Black)
            Text("Persiapan awal", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text("Izin mikrofon, kamera, dan notifikasi digunakan oleh fitur terkait. Izin screen capture dan tampil di atas aplikasi lain akan diminta saat fitur tersebut digunakan.", color = HomeMuted, fontSize = 12.sp)
            Button(onClick = { onGrant(permissions) }, modifier = Modifier.fillMaxWidth()) { Text("Minta izin yang diperlukan") }
            OutlinedButton(onClick = onContinue, modifier = Modifier.fillMaxWidth()) { Text("Lanjutkan tanpa semua izin") }
            Text("Izin yang ditolak bisa diminta lagi saat fitur terkait digunakan.", color = HomeMuted, fontSize = 10.sp)
        }
    }
}

