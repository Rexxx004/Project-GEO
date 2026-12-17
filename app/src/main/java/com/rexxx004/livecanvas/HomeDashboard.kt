package com.rexxx004.livecanvas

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
    onGoLive: () -> Unit,
    onOpenEditor: () -> Unit,
    onOpenPerformance: () -> Unit,
    onOpenIntegrations: () -> Unit
) {
    var testComment by remember { mutableStateOf("Halo GEOZEN!") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(11.dp)) {
        Surface(color = HomePanel, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("LIVE CONTROL CENTER", color = HomeAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text("Siap untuk LIVE?", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Black)
                Text("Preset output: $outputName • Canvas $resolution", color = HomeMuted, fontSize = 11.sp)
                HorizontalDivider(color = Color.White.copy(alpha = .08f))
                Text("PENGATURAN LIVE", color = HomeAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = liveTitle, onValueChange = onLiveTitleChange,
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Judul LIVE") }, placeholder = { Text("Contoh: Push rank bareng viewer") }
                )
                OutlinedTextField(
                    value = liveDescription, onValueChange = onLiveDescriptionChange,
                    modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 4,
                    label = { Text("Deskripsi LIVE") }, placeholder = { Text("Tulis deskripsi untuk penonton...") }
                )
                OutlinedTextField(
                    value = liveGame, onValueChange = onLiveGameChange,
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Game / kategori (catatan GEOZEN)") }, placeholder = { Text("Catatan game untuk sesi LIVE") }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("Mobile Legends", "PUBG Mobile", "Free Fire").forEach { game ->
                        SuggestionChip(onClick = { onLiveGameChange(game) }, label = { Text(game, fontSize = 9.sp) })
                    }
                }
                Button(onClick = onGoLive, modifier = Modifier.fillMaxWidth(), enabled = liveTitle.isNotBlank()) {
                    Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(7.dp)); Text("GO LIVE", fontWeight = FontWeight.Bold)
                }
                Text(if (captureReady) "Izin screen capture tersedia untuk sesi ini. Publikasi LIVE masih menunggu integrasi resmi." else "Izin screen capture akan diminta saat memulai alur LIVE.", color = HomeMuted, fontSize = 10.sp)
                Text(stringResource(R.string.live_center_api_note), color = HomeMuted, fontSize = 9.sp)
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("PRESET OUTPUT", color = HomeAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = onOpenEditor) { Text("Buka preset", color = HomeAccent); Icon(Icons.Default.ChevronRight, null, tint = HomeAccent) }
        }
        Surface(color = HomePanel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(outputName, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text("$resolution px • Preview overlay aktif", color = HomeMuted, fontSize = 10.sp)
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
                Text("Preview ini merepresentasikan susunan layer preset. Ini bukan capture output LIVE.", color = HomeMuted, fontSize = 9.sp)
            }
        }

        Text("TIKTOK EVENT & COMMENT TEST", color = HomeAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Surface(color = HomePanel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("SIMULASI EVENT", color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("TEST ONLY", color = HomeAccent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedTextField(
                    value = testComment, onValueChange = { testComment = it },
                    label = { Text("Tulis komentar uji") }, modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                Button(onClick = { onTestEvent("COMMENT • $testComment") }, modifier = Modifier.fillMaxWidth(), enabled = testComment.isNotBlank()) {
                    Icon(Icons.Default.Chat, null); Spacer(Modifier.width(7.dp)); Text("Test comment")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("GIFT", "FOLLOW", "LIKE", "SHARE").forEach { event ->
                        OutlinedButton(onClick = { onTestEvent("$event • Event simulasi") }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 3.dp, vertical = 8.dp)) {
                            Text(event, fontSize = 9.sp)
                        }
                    }
                }
                Surface(color = Color(0xFF202938), shape = RoundedCornerShape(9.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("PREVIEW ALERT", color = HomeAccent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        Text(testEvent, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("Event simulasi hanya untuk memeriksa tampilan. Event asli dan pengiriman ke LIVE memerlukan integrasi TikTok resmi yang saat ini belum aktif.", color = HomeMuted, fontSize = 9.sp)
                    }
                }
            }
        }

        Text("STATUS SISTEM", color = HomeAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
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
                Text("HASIL SESI LIVE TERAKHIR", color = HomeAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text("Belum ada riwayat LIVE.", color = Color.White, fontWeight = FontWeight.SemiBold)
                Text("Jumlah penonton, likes, gift, dan statistik lainnya akan ditampilkan setelah sesi LIVE selesai dan data aslinya tersedia.", color = HomeMuted, fontSize = 10.sp)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onOpenPerformance, modifier = Modifier.weight(1f)) { Icon(Icons.Default.Speed, null); Spacer(Modifier.width(5.dp)); Text("Device & Wi-Fi") }
            OutlinedButton(onClick = onOpenIntegrations, modifier = Modifier.weight(1f)) { Icon(Icons.Default.Extension, null); Spacer(Modifier.width(5.dp)); Text("Integrasi") }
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
@Composable
fun LiveAccessScreen() {
    val context = androidx.compose.ui.platform.LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("TikTok LIVE Access", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Surface(color = HomePanel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("STATUS AKSES LIVE", color = HomeAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text("Belum diverifikasi", color = Color(0xFFFFC16B), fontWeight = FontWeight.SemiBold)
                Text("Login TikTok tidak otomatis memberi izin untuk menyiarkan LIVE dari aplikasi pihak ketiga. Akses LIVE Studio/publishing harus tersedia untuk akun dan integrasi GEOZEN secara resmi.", color = HomeMuted, fontSize = 11.sp)
                Button(onClick = { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://www.tiktok.com/live/creator-center"))) }, modifier = Modifier.fillMaxWidth()) { Text("Buka TikTok LIVE Center / Monitor") }
                OutlinedButton(onClick = { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://developers.tiktok.com/"))) }, modifier = Modifier.fillMaxWidth()) { Text("TikTok for Developers") }
            }
        }
        Text("Jika akun belum memenuhi syarat LIVE atau akses pihak ketiga belum disetujui, GEOZEN tidak akan menampilkan status seolah-olah sudah bisa siaran.", color = HomeMuted, fontSize = 11.sp)
    }
}
