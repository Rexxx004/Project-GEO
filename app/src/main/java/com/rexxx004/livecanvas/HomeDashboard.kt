package com.rexxx004.livecanvas

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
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
fun HomeDashboard(outputName: String, resolution: String, captureReady: Boolean, onGoLive: () -> Unit, onOpenEditor: () -> Unit, onOpenPerformance: () -> Unit, onOpenIntegrations: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(color = HomePanel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(15.dp)) {
                Text("LIVE CONTROL CENTER", color = HomeAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text("Siap untuk LIVE?", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Black)
                Text("Preset output: $outputName • Canvas $resolution", color = HomeMuted, fontSize = 11.sp)
                Spacer(Modifier.height(10.dp))
                Button(onClick = onGoLive, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(7.dp)); Text("GO LIVE", fontWeight = FontWeight.Bold) }
                Text(if (captureReady) "Izin screen capture diberikan untuk sesi ini. Status publikasi LIVE menunggu akses resmi." else "Izin screen capture akan diminta saat memulai alur LIVE.", color = HomeMuted, fontSize = 10.sp)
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
                Button(onClick = { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://www.tiktok.com/live/creator-center"))) }, modifier = Modifier.fillMaxWidth()) { Text("Buka TikTok LIVE Center") }
                OutlinedButton(onClick = { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://developers.tiktok.com/"))) }, modifier = Modifier.fillMaxWidth()) { Text("TikTok for Developers") }
            }
        }
        Text("Jika akun belum memenuhi syarat LIVE atau akses pihak ketiga belum disetujui, GEOZEN tidak akan menampilkan status seolah-olah sudah bisa siaran.", color = HomeMuted, fontSize = 11.sp)
    }
}
