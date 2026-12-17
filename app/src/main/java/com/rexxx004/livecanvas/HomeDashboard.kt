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

private val HomePanel = Color(0xFF171E2A)
private val HomeAccent = Color(0xFFE0B15A)
private val HomeMuted = Color(0xFF929DB0)

@Composable
fun HomeDashboard(
    outputName: String,
    resolution: String,
    captureReady: Boolean,
    onGoLive: () -> Unit,
    onOpenEditor: () -> Unit,
    onOpenPerformance: () -> Unit,
    onOpenIntegrations: () -> Unit
) {
    var comment by remember { mutableStateOf("") }
    var demoComments by remember { mutableStateOf(listOf("viewer01: Bang, game apa nih?", "viewer02: Semangat live-nya!", "viewer03: Coba setting grafik tinggi.")) }
    var simulatedViewers by remember { mutableIntStateOf(128) }
    var simulatedLikes by remember { mutableIntStateOf(12500) }
    var simulatedGifts by remember { mutableIntStateOf(3) }
    var lastAlert by remember { mutableStateOf("Belum ada alert simulasi") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(color = HomePanel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(15.dp)) {
                Text("LIVE CONTROL CENTER", color = HomeAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text("Siap untuk LIVE?", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Black)
                Text("Preset output: $outputName • Canvas $resolution", color = HomeMuted, fontSize = 11.sp)
                Spacer(Modifier.height(10.dp))
                Button(onClick = onGoLive, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(7.dp)); Text("GO LIVE", fontWeight = FontWeight.Bold)
                }
                Text(if (captureReady) "Izin tangkap layar diberikan untuk sesi ini. Publishing masih menunggu koneksi LIVE resmi." else "Android akan meminta izin tangkap layar saat lu memulai alur LIVE.", color = HomeMuted, fontSize = 10.sp)
            }
        }
        Text("QUICK STATUS", color = HomeAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HomeMetric("Device", "Terdeteksi", Modifier.weight(1f))
            HomeMetric("Network", "Belum dites", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HomeMetric("Overlay", outputName, Modifier.weight(1f))
            HomeMetric("Integrasi", "Perlu koneksi", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = onOpenEditor, modifier = Modifier.weight(1f)) { Icon(Icons.Default.Layers, null); Text("Overlay") }
            OutlinedButton(onClick = onOpenPerformance, modifier = Modifier.weight(1f)) { Icon(Icons.Default.Speed, null); Text("Performance") }
            OutlinedButton(onClick = onOpenIntegrations, modifier = Modifier.weight(1f)) { Icon(Icons.Default.Link, null); Text("Integrasi") }
        }
        Surface(color = HomePanel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("LIVE INTERACTION CENTER", color = HomeAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text("SIMULATOR", color = Color(0xFFFFC16B), fontSize = 9.sp)
                }
                Text("Angka dan komentar berikut adalah data simulasi, bukan metrik LIVE asli.", color = HomeMuted, fontSize = 10.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    HomeMetric("Viewer", simulatedViewers.toString(), Modifier.weight(1f))
                    HomeMetric("Likes", "%,d".format(simulatedLikes), Modifier.weight(1f))
                    HomeMetric("Gift", simulatedGifts.toString(), Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { simulatedViewers++; lastAlert = "Simulasi: viewer baru bergabung" }, modifier = Modifier.weight(1f)) { Text("+ Viewer", fontSize = 10.sp) }
                    OutlinedButton(onClick = { simulatedLikes += 10; lastAlert = "Simulasi: +10 likes" }, modifier = Modifier.weight(1f)) { Text("+ Likes", fontSize = 10.sp) }
                    OutlinedButton(onClick = { simulatedGifts++; lastAlert = "Simulasi: gift diterima" }, modifier = Modifier.weight(1f)) { Text("Gift", fontSize = 10.sp) }
                }
                OutlinedButton(onClick = { lastAlert = "Simulasi: follower baru"; demoComments = demoComments + "system: follower baru" }, modifier = Modifier.fillMaxWidth()) { Text("Test Follow / Share Alert") }
                Text(lastAlert, color = HomeAccent, fontSize = 10.sp)
                Divider(color = Color(0xFF30394A))
                Text("LIVE CHAT / HOST COMMENT", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                demoComments.takeLast(6).forEach { Text(it, color = Color.White, fontSize = 11.sp) }
                OutlinedTextField(comment, { comment = it }, label = { Text("Tulis komentar simulasi host") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Button(onClick = { if (comment.isNotBlank()) { demoComments = demoComments + "Host: $comment"; comment = "" } }, modifier = Modifier.weight(1f), enabled = comment.isNotBlank()) { Text("Kirim ke simulasi") }
                    OutlinedButton(onClick = { demoComments = demoComments + "Host: Terima kasih sudah mampir!" }, modifier = Modifier.weight(1f)) { Text("Quick Reply") }
                }
                Text("Chat asli dan pengiriman komentar ke TikTok memerlukan akses resmi. Panel ini hanya simulasi dan belum mengirim komentar ke TikTok.", color = HomeMuted, fontSize = 10.sp)
            }
        }
        Surface(color = HomePanel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("CHECKLIST SEBELUM LIVE", color = HomeAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                listOf("Izin Screen Capture", "Mikrofon dan audio game", "Koneksi internet", "Resolusi / FPS / bitrate", "Overlay dan notifikasi").forEach {
                    Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.CheckCircleOutline, null, tint = HomeMuted, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(7.dp)); Text(it, color = Color.White, fontSize = 11.sp) }
                }
            }
        }
        Text("GEOZEN • Mobile Streaming Studio", color = HomeMuted, fontSize = 9.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
private fun HomeMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(color = Color(0xFF202938), shape = RoundedCornerShape(9.dp), modifier = modifier) {
        Column(Modifier.padding(9.dp)) {
            Text(label, color = HomeMuted, fontSize = 9.sp)
            Text(value, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
        }
    }
}
