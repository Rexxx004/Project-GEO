package com.geozen.live

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import kotlinx.coroutines.delay

private var HomePanel by mutableStateOf(Color(0xFF171E2A))
private var HomeAccent by mutableStateOf(Color(0xFFE0B15A))
private var HomeMuted by mutableStateOf(Color(0xFF929DB0))
private var HomeText by mutableStateOf(Color.White)

data class OverlayPreviewItem(val type: String, val x: Float, val y: Float, val width: Float, val height: Float, val detail: String, val textColor: String, val textSize: Float, val bold: Boolean, val visible: Boolean = true)

private val popularLiveGames = listOf(
    "Mobile Legends: Bang Bang", "PUBG Mobile", "Free Fire", "Free Fire MAX", "Honor of Kings",
    "Arena of Valor", "Call of Duty: Mobile", "Genshin Impact", "Honkai: Star Rail", "Zenless Zone Zero",
    "Wuthering Waves", "Minecraft", "Roblox", "Valorant", "League of Legends", "Dota 2",
    "Counter-Strike 2", "Apex Legends", "Fortnite", "PUBG: Battlegrounds", "Grand Theft Auto V",
    "Red Dead Redemption 2", "The Sims 4", "Stumble Guys", "Brawl Stars", "Clash of Clans",
    "Clash Royale", "EA SPORTS FC Mobile", "eFootball", "Asphalt Legends", "Honkai Impact 3rd",
    "Identity V", "LifeAfter", "原神", "逆水寒", "Among Us", "Terraria", "Stardew Valley",
    "Rocket League", "Overwatch 2", "The Finals", "Teamfight Tactics", "Marvel Rivals",
    "A Minecraft server", "Other / Custom"
)


@Composable
private fun HomeQuickAction(
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        color = Color(0xFF202938),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = title, tint = HomeAccent, modifier = Modifier.size(17.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = HomeText, fontSize = 8.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(subtitle, color = HomeMuted, fontSize = 7.sp, maxLines = 1)
            }
        }
    }
}

@Composable
fun HomeDashboard(
    outputName: String,
    resolution: String,
    fps: String,
    bitrate: String,
    captureReady: Boolean,
    outputPreview: List<OverlayPreviewItem>,
    outputPresetJson: String,
    recording: Boolean,
    onPrepareCapture: () -> Unit,
    onClearCapture: () -> Unit,
    onToggleRecording: () -> Unit,
    darkTheme: Boolean = true,
    accentColor: Color = Color(0xFFE0B15A),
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
    onOpenTikTokLiveMonitor: () -> Unit,
    onOpenEditor: () -> Unit,
    onOpenOutputSettings: () -> Unit
) {
    val context = LocalContext.current
    SideEffect {
        HomePanel = if (darkTheme) Color(0xFF171E2A) else Color.White
        HomeMuted = if (darkTheme) Color(0xFF929DB0) else Color(0xFF586477)
        HomeText = if (darkTheme) Color.White else Color(0xFF18202C)
        HomeAccent = accentColor
    }
    var testComment by remember { mutableStateOf("Halo GEOZEN!") }
    var floatingVisible by remember { mutableStateOf(false) }
    var showLiveSetupDialog by remember { mutableStateOf(false) }
    LaunchedEffect(context) {
        val monitorPrefs = context.getSharedPreferences("geozen_monitor_ui", android.content.Context.MODE_PRIVATE)
        while (true) {
            floatingVisible = monitorPrefs.getBoolean("monitor_visible", false)
            delay(500)
        }
    }
    val toggleFloating: () -> Unit = {
        if (!floatingVisible && !Settings.canDrawOverlays(context)) {
            Toast.makeText(context, "Aktifkan izin tampil di atas aplikasi untuk menjalankan Bubble LIVE.", Toast.LENGTH_LONG).show()
            runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + context.packageName))) }
        } else {
            runCatching {
                val intent = Intent(context, FloatingMonitorService::class.java).setAction(
                    if (floatingVisible) FloatingMonitorService.ACTION_HIDE else FloatingMonitorService.ACTION_SHOW
                )
                if (floatingVisible) context.startService(intent)
                else if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) context.startForegroundService(intent)
                else context.startService(intent)
                floatingVisible = !floatingVisible
            }.onFailure {
                Toast.makeText(context, "Gagal mengubah Bubble LIVE: " + (it.message ?: "error"), Toast.LENGTH_LONG).show()
            }
            Unit
        }
    }
    var gameMenu by remember { mutableStateOf(false) }
    var gameSearch by remember { mutableStateOf("") }
    val filteredGames = remember(gameSearch) {
        popularLiveGames.filter { it.contains(gameSearch, ignoreCase = true) }
    }
    val isLive = broadcastStatus == "live" || broadcastStatus == "connecting"

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        // Compact output monitor intentionally sits above the live controls.
        Surface(color = HomePanel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (language == "en") "COMPOSITED OUTPUT" else "OUTPUT KOMPOSISI", color = HomeAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text(outputName + "  •  " + resolution, color = HomeText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = onOpenEditor, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
                        Text(if (language == "en") "Preset" else "Preset", color = HomeAccent, fontSize = 10.sp)
                        Icon(Icons.Default.KeyboardArrowUp, null, tint = HomeAccent, modifier = Modifier.size(17.dp))
                    }
                }
                BoxWithConstraints(
                    Modifier.fillMaxWidth().height(240.dp).background(Color(0xFF070A10), RoundedCornerShape(10.dp))
                        .border(1.dp, HomeAccent.copy(alpha = .35f), RoundedCornerShape(10.dp)).padding(7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val dims = resolution.split("×").mapNotNull { it.trim().toFloatOrNull() }
                    val ratio = if (dims.size == 2 && dims[0] > 0f && dims[1] > 0f) dims[0] / dims[1] else 9f / 16f
                    val canvasHeight = maxHeight.coerceAtMost(maxWidth / ratio)
                    val canvasWidth = canvasHeight * ratio
                    val previewWidthPx = with(LocalDensity.current) { canvasWidth.roundToPx().coerceAtLeast(1) }
                    val previewHeightPx = with(LocalDensity.current) { canvasHeight.roundToPx().coerceAtLeast(1) }
                    Box(
                        Modifier.width(canvasWidth).height(canvasHeight)
                            .background(Color(0xFF101827), RoundedCornerShape(5.dp))
                    ) {
                        Column(
                            Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.Monitor, null, tint = HomeMuted.copy(alpha = .65f), modifier = Modifier.size(22.dp))
                            Text(
                                if (language == "en") "SCREEN CAPTURE PREVIEW" else "PREVIEW CAPTURE LAYAR",
                                color = HomeMuted.copy(alpha = .8f), fontSize = 7.sp, fontWeight = FontWeight.Bold
                            )
                            Text(
                                if (captureReady) {
                                    if (language == "en") "Permission ready for next session" else "Izin siap untuk sesi berikutnya"
                                } else {
                                    if (language == "en") "Actual screen appears after capture starts" else "Layar asli tampil saat capture dimulai"
                                },
                                color = HomeMuted, fontSize = 6.sp
                            )
                        }
                        key(outputPresetJson, previewWidthPx, previewHeightPx) {
                            AndroidView(
                                factory = { viewContext ->
                                    OverlayCanvasRenderer(viewContext, previewWidthPx, previewHeightPx, outputPresetJson)
                                },
                                modifier = Modifier.fillMaxSize(),
                                update = {},
                                onRelease = { renderer -> renderer.release() }
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("▣  $resolution", color = HomeMuted, fontSize = 9.sp, fontWeight = FontWeight.Medium)
                    Text("•  $fps FPS", color = HomeMuted, fontSize = 9.sp)
                    Text("•  $bitrate kbps", color = HomeMuted, fontSize = 9.sp)
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = if (captureReady) onClearCapture else onPrepareCapture,
                        enabled = !isLive && !recording,
                        modifier = Modifier.weight(1f).heightIn(min = 38.dp),
                        contentPadding = PaddingValues(horizontal = 7.dp, vertical = 6.dp)
                    ) {
                        Icon(if (captureReady) Icons.Default.CheckCircle else Icons.Default.ScreenShare, null, tint = HomeAccent, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            if (captureReady) (if (language == "en") "Capture Ready" else "Capture Siap")
                            else (if (language == "en") "Prepare Capture" else "Siapkan Capture"),
                            fontSize = 8.sp, maxLines = 1
                        )
                    }
                    Button(
                        onClick = onToggleRecording,
                        enabled = recording || captureReady || isLive,
                        modifier = Modifier.weight(1f).heightIn(min = 38.dp),
                        contentPadding = PaddingValues(horizontal = 7.dp, vertical = 6.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (recording) Color(0xFF9D3945) else HomeAccent,
                            contentColor = if (recording) Color.White else Color(0xFF17130B)
                        )
                    ) {
                        Icon(if (recording) Icons.Default.Stop else Icons.Default.FiberManualRecord, null, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            if (recording) (if (language == "en") "Stop Recording" else "Stop Rekam")
                            else (if (language == "en") "Record Output" else "Rekam Output"),
                            fontSize = 8.sp, maxLines = 1
                        )
                    }
                }
                Text(
                    when {
                        recording -> if (language == "en") "Recording the composed screen and overlays to an MP4 file." else "Merekam layar dan overlay menjadi file MP4."
                        isLive -> if (language == "en") "Recording can run alongside the LIVE output." else "Perekaman bisa berjalan bersamaan dengan output LIVE."
                        captureReady -> if (language == "en") "Capture permission is ready. Recording can start without going LIVE." else "Izin capture siap. Rekaman dapat dimulai tanpa harus LIVE."
                        else -> if (language == "en") "Prepare capture first to preview or record the composed output." else "Siapkan capture untuk merekam hasil komposisi."
                    },
                    color = HomeMuted, fontSize = 8.sp
                )
                val activeOverlayCount = outputPreview.count { it.visible && it.type != "Screen Capture" && it.type != "Game Capture" }
                Text(
                    if (language == "en") "$activeOverlayCount active overlays • Preview layout only; real sources appear when active." else "$activeOverlayCount overlay aktif • Preview susunan; sumber asli tampil saat aktif.",
                    color = HomeMuted, fontSize = 8.sp
                )
            }
        }

        Surface(color = HomePanel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(if (language == "en") "LIVE CONTROL CENTER" else "PUSAT KONTROL LIVE", color = HomeText, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text(
                            if (language == "en") "Screen capture and visible overlays are combined in the output preview."
                            else "Output menggabungkan screen capture dengan seluruh overlay yang aktif.",
                            color = HomeMuted, fontSize = 10.sp
                        )
                    }
                    Surface(
                        color = if (floatingVisible) Color(0xFF24382F) else Color(0xFF202938),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.clickable(onClick = toggleFloating)
                    ) {
                        Row(Modifier.padding(horizontal = 9.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Radio, null, tint = if (floatingVisible) Color(0xFF80D6A2) else HomeAccent, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(if (floatingVisible) (if (language == "en") "Bubble On" else "Bubble Aktif") else (if (language == "en") "Floating" else "Bubble LIVE"), color = HomeText, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (isLive) {
                        OutlinedButton(
                            onClick = onStopLive,
                            modifier = Modifier.weight(1f).heightIn(min = 43.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFF8585))
                        ) {
                            Icon(Icons.Default.Stop, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (language == "en") "END LIVE" else "AKHIRI LIVE", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Button(
                            onClick = { showLiveSetupDialog = true },
                            enabled = broadcastStatus != "stopping",
                            modifier = Modifier.weight(1f).heightIn(min = 43.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = HomeAccent, contentColor = Color(0xFF17130B))
                        ) {
                            Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (language == "en") "START LIVE" else "MULAI LIVE", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    OutlinedButton(
                        onClick = onOpenOutputSettings,
                        modifier = Modifier.heightIn(min = 43.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp)
                    ) {
                        Icon(Icons.Default.Settings, null, tint = HomeAccent, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(if (language == "en") "Configure Output" else "Atur Output", fontSize = 10.sp)
                    }
                }
                Surface(
                    color = if (broadcastStatus == "live") Color(0xFF173629) else Color(0xFF202938),
                    shape = RoundedCornerShape(9.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(Modifier.padding(horizontal = 11.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(7.dp).background(if (broadcastStatus == "live") Color(0xFF65D99A) else HomeAccent, RoundedCornerShape(50)))
                        Spacer(Modifier.width(8.dp))
                        Text(broadcastStatus.replace('_', ' ').uppercase(), color = if (broadcastStatus == "live") Color(0xFF80D6A2) else HomeAccent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(9.dp))
                        Text(broadcastMessage, color = HomeText, fontSize = 10.sp, modifier = Modifier.weight(1f))
                    }
                }
                Surface(color = Color(0xFF202938), shape = RoundedCornerShape(9.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(if (language == "en") "OUTPUT PIPELINE" else "ALUR OUTPUT", color = HomeText, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text(
                            if (language == "en") "Use the configured output destination to send the composed screen and overlays. Browser-based RTMP publishing needs a server relay; GEOZEN does not claim direct TikTok publishing access."
                            else "Gunakan tujuan output yang sudah dikonfigurasi untuk mengirim layar dan overlay. Push RTMP dari browser memerlukan relay server; GEOZEN belum mengklaim memiliki akses publikasi LIVE langsung ke TikTok.",
                            color = HomeMuted, fontSize = 9.sp, lineHeight = 13.sp
                        )
                    }
                }
                if (broadcastStatus == "live") {
                    OutlinedButton(onClick = onOpenTikTokLiveMonitor, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Edit, null, tint = HomeAccent, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(7.dp))
                        Text(if (language == "en") "EDIT LIVE TITLE IN TIKTOK" else "UBAH JUDUL LIVE DI TIKTOK", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Text(if (language == "en") "EVENT & COMMENT TEST" else "UJI EVENT & KOMENTAR", color = HomeAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Surface(color = HomePanel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (language == "en") "EVENT SIMULATION" else "SIMULASI EVENT", color = HomeText, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("TEST ONLY", color = HomeAccent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedTextField(value = testComment, onValueChange = { testComment = it },
                    label = { Text(if (language == "en") "Enter a test comment" else "Tulis komentar uji") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true)
                Button(onClick = { onTestEvent("COMMENT • $testComment") }, modifier = Modifier.fillMaxWidth(), enabled = testComment.isNotBlank()) {
                    Icon(Icons.Default.Chat, null); Spacer(Modifier.width(6.dp)); Text(if (language == "en") "Test comment" else "Uji komentar")
                }
                listOf(listOf("GIFT", "GIFT COMBO", "FOLLOW"), listOf("LIKE", "SHARE", "JOIN"), listOf("SUBSCRIBE", "QUESTION", "EMOTE"), listOf("GOAL", "FAN CLUB", "PK")).forEach { events ->
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                        events.forEach { event ->
                            OutlinedButton(onClick = { onTestEvent("$event • Event simulasi") }, modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 2.dp, vertical = 6.dp)) {
                                Text(event, fontSize = 8.sp, maxLines = 1)
                            }
                        }
                    }
                }
                Surface(color = Color(0xFF202938), shape = RoundedCornerShape(9.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(if (language == "en") "ALERT PREVIEW" else "PREVIEW ALERT", color = HomeAccent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        Text(testEvent, color = HomeText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        Text(if (language == "en") "Simulated events only. Real events require a connected event source." else "Event simulasi saja. Event asli memerlukan sumber event yang terhubung.", color = HomeMuted, fontSize = 9.sp)
                    }
                }
            }
        }

        Text("GEOZEN • Mobile Streaming Studio", color = HomeMuted, fontSize = 9.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
    }

    if (showLiveSetupDialog) {
        AlertDialog(
            onDismissRequest = { showLiveSetupDialog = false; gameMenu = false },
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(if (language == "en") "LIVE setup" else "Persiapan LIVE")
                    Text(
                        if (language == "en") "Review your stream information before opening the output flow."
                        else "Periksa informasi siaran sebelum membuka alur output.",
                        color = HomeMuted,
                        fontSize = 10.sp
                    )
                }
            },
            text = {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = liveTitle,
                        onValueChange = onLiveTitleChange,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(if (language == "en") "LIVE title" else "Judul LIVE") },
                        placeholder = { Text(if (language == "en") "Enter a stream title" else "Masukkan judul siaran") }
                    )
                    OutlinedTextField(
                        value = liveDescription,
                        onValueChange = onLiveDescriptionChange,
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 4,
                        label = { Text(if (language == "en") "Description" else "Deskripsi") },
                        placeholder = { Text(if (language == "en") "What is this LIVE about?" else "LIVE ini tentang apa?") }
                    )
                    Box(Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = liveGame,
                            onValueChange = {
                                onLiveGameChange(it)
                                gameSearch = it
                                gameMenu = true
                            },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text(if (language == "en") "Game / category" else "Game / kategori") },
                            trailingIcon = {
                                IconButton(onClick = { gameSearch = ""; gameMenu = true }) {
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = if (language == "en") "Choose game" else "Pilih game")
                                }
                            }
                        )
                        DropdownMenu(
                            expanded = gameMenu,
                            onDismissRequest = { gameMenu = false },
                            modifier = Modifier.heightIn(max = 280.dp)
                        ) {
                            filteredGames.take(30).forEach { game ->
                                DropdownMenuItem(
                                    text = { Text(game, fontSize = 12.sp) },
                                    onClick = {
                                        onLiveGameChange(game)
                                        gameSearch = ""
                                        gameMenu = false
                                    }
                                )
                            }
                            if (filteredGames.isEmpty()) {
                                DropdownMenuItem(
                                    text = { Text(if (language == "en") "Keep custom category" else "Gunakan kategori sendiri") },
                                    onClick = {
                                        onLiveGameChange(gameSearch)
                                        gameMenu = false
                                    }
                                )
                            }
                        }
                    }
                    Surface(
                        color = HomeAccent.copy(alpha = .10f),
                        shape = RoundedCornerShape(9.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (language == "en") "Note: GEOZEN stores these details locally. They are not sent to TikTok automatically; set the title and category in TikTok LIVE Center when required."
                            else "Catatan: GEOZEN menyimpan informasi ini secara lokal. Informasi tidak dikirim otomatis ke TikTok; atur judul dan kategori melalui TikTok LIVE Center bila diperlukan.",
                            color = HomeMuted,
                            fontSize = 9.sp,
                            lineHeight = 13.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showLiveSetupDialog = false
                        gameMenu = false
                        onGoLive()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = HomeAccent, contentColor = Color(0xFF17130B))
                ) {
                    Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(if (language == "en") "Continue" else "Lanjutkan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLiveSetupDialog = false; gameMenu = false }) {
                    Text(if (language == "en") "Cancel" else "Batal")
                }
            },
            containerColor = HomePanel
        )
    }
}

