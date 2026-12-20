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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext

private var HomePanel by mutableStateOf(Color(0xFF171E2A))
private val HomeAccent = Color(0xFFE0B15A)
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
    darkTheme: Boolean = true,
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
    }
    var testComment by remember { mutableStateOf("Halo GEOZEN!") }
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
                        Text(if (language == "en") "OUTPUT PREVIEW" else "PREVIEW OUTPUT", color = HomeAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text(outputName + "  •  " + resolution, color = HomeText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = onOpenEditor, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
                        Text(if (language == "en") "Preset" else "Preset", color = HomeAccent, fontSize = 10.sp)
                        Icon(Icons.Default.KeyboardArrowUp, null, tint = HomeAccent, modifier = Modifier.size(17.dp))
                    }
                }
                BoxWithConstraints(
                    Modifier.fillMaxWidth().height(142.dp).background(Color(0xFF070A10), RoundedCornerShape(10.dp))
                        .border(1.dp, HomeAccent.copy(alpha = .35f), RoundedCornerShape(10.dp)).padding(7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val dims = resolution.split("×").mapNotNull { it.trim().toFloatOrNull() }
                    val ratio = if (dims.size == 2 && dims[0] > 0f && dims[1] > 0f) dims[0] / dims[1] else 9f / 16f
                    val canvasHeight = maxHeight.coerceAtMost(maxWidth / ratio)
                    val canvasWidth = canvasHeight * ratio
                    Box(Modifier.width(canvasWidth).height(canvasHeight).background(Color(0xFF1B2635), RoundedCornerShape(5.dp))) {
                        if (outputPreview.none { it.visible }) {
                            Text(if (language == "en") "No visible overlay layers" else "Belum ada layer overlay yang terlihat", color = HomeMuted, fontSize = 8.sp, modifier = Modifier.align(Alignment.Center))
                        } else {
                            outputPreview.filter { it.visible || it.type == "Screen Capture" || it.type == "Game Capture" }.forEach { item ->
                                val left = (canvasWidth * item.x.coerceIn(0f, 1f)).coerceAtMost(canvasWidth - 2.dp)
                                val top = (canvasHeight * item.y.coerceIn(0f, 1f)).coerceAtMost(canvasHeight - 2.dp)
                                val itemWidth = (canvasWidth * item.width.coerceIn(.01f, 1f)).coerceAtLeast(5.dp).coerceAtMost(canvasWidth)
                                val itemHeight = (canvasHeight * item.height.coerceIn(.01f, 1f)).coerceAtLeast(5.dp).coerceAtMost(canvasHeight)
                                val tint = runCatching { Color(android.graphics.Color.parseColor(item.textColor)) }.getOrDefault(HomeAccent)
                                Surface(
                                    color = when (item.type) { "Background" -> Color.Transparent; else -> Color(0xCC101722) },
                                    shape = RoundedCornerShape(3.dp),
                                    modifier = Modifier.offset(x = left, y = top).width(itemWidth).height(itemHeight)
                                        .then(if (item.type == "Background") Modifier else Modifier.border(.5.dp, HomeAccent.copy(alpha = .35f), RoundedCornerShape(3.dp)))
                                ) {
                                    Box(Modifier.fillMaxSize().padding(2.dp), contentAlignment = Alignment.Center) {
                                        if (item.type == "Image / Logo" && item.detail.startsWith("content://")) {
                                            androidx.compose.ui.viewinterop.AndroidView(
                                                factory = { ctx -> android.widget.ImageView(ctx).apply {
                                                    setImageURI(android.net.Uri.parse(item.detail))
                                                    scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                                                } },
                                                update = { view -> view.setImageURI(android.net.Uri.parse(item.detail)) },
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            val previewText = when (item.type) {
                                                "Text" -> item.detail.ifBlank { "Teks overlay" }
                                                "Running Text" -> item.detail.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.joinToString("  •  ").ifBlank { "GEOZEN • RUNNING TEXT" }
                                                "Music Widget" -> if (language == "en") "♫ NOW PLAYING • Song title" else "♫ SEDANG DIPUTAR • Judul lagu"
                                                "LIVE Alert" -> if (testEvent.isNotBlank() && !testEvent.startsWith("Belum")) testEvent else "LIVE ALERT • Preview"
                                                "Image / Logo" -> if (language == "en") "IMAGE / LOGO" else "GAMBAR / LOGO"
                                                "Browser Source" -> "WEB SOURCE"
                                                "Camera" -> "CAMERA UNAVAILABLE"
                                                else -> item.type.uppercase()
                                            }
                                            Text(
                                                previewText,
                                                color = if (item.type == "Text" || item.type == "Running Text") tint else HomeAccent,
                                                fontSize = (item.textSize * (canvasWidth.value / 1080f)).coerceIn(5f, 9f).sp,
                                                fontWeight = if (item.bold) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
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
                val activeOverlayCount = outputPreview.count { it.visible && it.type != "Screen Capture" && it.type != "Game Capture" }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    HomeQuickAction(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Default.Layers,
                        title = if (language == "en") "EDITOR" else "EDITOR",
                        subtitle = if (language == "en") "Edit overlay" else "Atur overlay",
                        onClick = onOpenEditor
                    )
                    HomeQuickAction(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Default.Tune,
                        title = if (language == "en") "OUTPUT" else "OUTPUT",
                        subtitle = if (language == "en") "Stream setup" else "Atur siaran",
                        onClick = onOpenOutputSettings
                    )
                    HomeQuickAction(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Default.Radio,
                        title = if (language == "en") "LIVE" else "LIVE",
                        subtitle = if (isLive) "Monitor aktif" else "Siap siaran",
                        onClick = { if (isLive) onStopLive() else onGoLive() }
                    )
                }
                Text(
                    if (language == "en") "$activeOverlayCount active overlays • Preview layout only; real sources appear when active." else "$activeOverlayCount overlay aktif • Preview susunan; sumber asli tampil saat aktif.",
                    color = HomeMuted, fontSize = 8.sp
                )
            }
        }

        Surface(color = HomePanel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(if (language == "en") "LIVE CONTROL CENTER" else "PUSAT KONTROL LIVE", color = HomeAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text(if (language == "en") "Ready to go LIVE?" else "Siap untuk LIVE?", color = HomeText, fontSize = 20.sp, fontWeight = FontWeight.Black)
                Text(
                    if (language == "en") "Session notes are stored on this device; RTMP destinations do not receive this metadata."
                    else "Catatan sesi disimpan di perangkat ini; tujuan RTMP tidak menerima metadata ini.",
                    color = HomeMuted, fontSize = 10.sp
                )
                OutlinedTextField(
                    value = liveTitle, onValueChange = onLiveTitleChange,
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(if (language == "en") "LIVE title" else "Judul LIVE", fontSize = 12.sp) },
                    placeholder = { Text(if (language == "en") "Example: Rank push with viewers" else "Contoh: Push rank bareng viewer", fontSize = 12.sp) }
                )
                OutlinedTextField(
                    value = liveDescription, onValueChange = onLiveDescriptionChange,
                    modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 3,
                    label = { Text(if (language == "en") "LIVE description" else "Deskripsi LIVE", fontSize = 12.sp) },
                    placeholder = { Text(if (language == "en") "Write a description for viewers..." else "Tulis deskripsi untuk penonton...", fontSize = 12.sp) }
                )
                Box {
                    OutlinedTextField(
                        value = liveGame, onValueChange = {}, readOnly = true,
                        modifier = Modifier.fillMaxWidth().clickable { gameMenu = true },
                        label = { Text(if (language == "en") "Game / category" else "Game / kategori", fontSize = 12.sp) },
                        placeholder = { Text(if (language == "en") "Choose a game or search" else "Pilih atau cari game", fontSize = 12.sp) },
                        trailingIcon = {
                            IconButton(onClick = { gameMenu = true }) { Icon(Icons.Default.ArrowDropDown, null) }
                        }
                    )
                    DropdownMenu(
                        expanded = gameMenu,
                        onDismissRequest = { gameMenu = false; gameSearch = "" },
                        modifier = Modifier.fillMaxWidth(.88f).heightIn(max = 390.dp).background(HomePanel)
                    ) {
                        Column(Modifier.padding(10.dp)) {
                            OutlinedTextField(
                                value = gameSearch, onValueChange = { gameSearch = it },
                                modifier = Modifier.fillMaxWidth(), singleLine = true,
                                label = { Text(if (language == "en") "Search game" else "Cari game", fontSize = 11.sp) },
                                trailingIcon = { Icon(Icons.Default.Search, null) }
                            )
                            Spacer(Modifier.height(5.dp))
                            Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                                filteredGames.forEach { game ->
                                    DropdownMenuItem(
                                        text = { Text(game, fontSize = 12.sp) },
                                        onClick = {
                                            onLiveGameChange(if (game == "Other / Custom") "" else game)
                                            gameMenu = false
                                            gameSearch = ""
                                        }
                                    )
                                }
                                if (filteredGames.isEmpty()) {
                                    TextButton(onClick = {
                                        onLiveGameChange(gameSearch.trim())
                                        gameMenu = false
                                        gameSearch = ""
                                    }) { Text(if (language == "en") "Use custom: $gameSearch" else "Gunakan kategori: $gameSearch") }
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (isLive) {
                        OutlinedButton(onClick = onStopLive, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Stop, null); Spacer(Modifier.width(5.dp))
                            Text(if (language == "en") "END LIVE" else "AKHIRI LIVE", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                    } else {
                        Button(onClick = onGoLive, modifier = Modifier.weight(1f), enabled = broadcastStatus != "stopping") {
                            Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(5.dp))
                            Text(if (language == "en") "START LIVE" else "MULAI LIVE", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                    }
                }
                if (broadcastStatus == "live") {
                    Button(
                        onClick = onOpenTikTokLiveMonitor,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF252B35), contentColor = HomeText)
                    ) {
                        Icon(Icons.Default.Edit, null, tint = HomeAccent)
                        Spacer(Modifier.width(7.dp))
                        Text(if (language == "en") "EDIT LIVE TITLE IN TIKTOK" else "UBAH JUDUL LIVE DI TIKTOK", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    }
                    Text(
                        if (language == "en") "Opens TikTok LIVE Monitor in your browser. Sign in to the TikTok account currently hosting the LIVE to edit its title." else "Membuka Pantau LIVE TikTok di browser. Pastikan browser login ke akun TikTok yang sedang menyiarkan LIVE untuk mengubah judulnya.",
                        color = HomeMuted, fontSize = 9.sp
                    )
                }
                Surface(color = if (broadcastStatus == "live") Color(0xFF173629) else Color(0xFF202938), shape = RoundedCornerShape(9.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("OUTPUT STATUS • " + broadcastStatus.uppercase(), color = if (broadcastStatus == "live") Color(0xFF80D6A2) else HomeAccent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        Text(broadcastMessage, color = HomeText, fontSize = 10.sp)
                        Text(if (captureReady) "Izin screen capture tersedia pada sesi ini." else "Izin screen capture diminta saat memulai jalur output yang didukung.", color = HomeMuted, fontSize = 9.sp)
                    }
                }
                OutlinedButton(
                    onClick = onOpenOutputSettings,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Settings, null, tint = HomeAccent)
                    Spacer(Modifier.width(7.dp))
                    Text(if (language == "en") "LIVE OUTPUT SETTINGS" else "SETELAN OUTPUT LIVE", color = HomeAccent, fontWeight = FontWeight.Bold)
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
}

