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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay

private var HomePanel by mutableStateOf(Color(0xFF171E2A))
private var HomeAccent by mutableStateOf(Color(0xFFE0B15A))
private var HomeMuted by mutableStateOf(Color(0xFF929DB0))
private var HomeText by mutableStateOf(Color.White)

data class OverlayPreviewItem(val type: String, val x: Float, val y: Float, val width: Float, val height: Float, val detail: String, val textColor: String, val textSize: Float, val bold: Boolean, val visible: Boolean = true, val musicStyle: String = "Modern", val musicAccentColor: String = "#D8AA55", val musicShowCover: Boolean = true, val musicShowTitle: Boolean = true, val musicShowArtist: Boolean = true, val musicShowRequester: Boolean = true, val musicShowProgress: Boolean = true)

@Composable
private fun HomeOutputPreview(layers: List<OverlayPreviewItem>, captureReady: Boolean, language: String, testEvent: String) {
    BoxWithConstraints(
        Modifier.fillMaxSize().clipToBounds()
            .background(Brush.verticalGradient(listOf(Color(0xFF17283A), Color(0xFF0B1320), Color(0xFF111C2B))))
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val horizon = size.height * .68f
            val far = Path().apply {
                moveTo(0f, horizon); lineTo(size.width * .18f, size.height * .36f)
                lineTo(size.width * .31f, size.height * .60f); lineTo(size.width * .48f, size.height * .29f)
                lineTo(size.width * .66f, size.height * .58f); lineTo(size.width * .82f, size.height * .38f)
                lineTo(size.width, size.height * .60f); lineTo(size.width, size.height); lineTo(0f, size.height); close()
            }
            drawPath(far, Color(0xFF263E50))
            val near = Path().apply {
                moveTo(0f, size.height * .77f); lineTo(size.width * .20f, size.height * .57f)
                lineTo(size.width * .38f, size.height * .76f); lineTo(size.width * .60f, size.height * .49f)
                lineTo(size.width * .78f, size.height * .75f); lineTo(size.width, size.height * .58f)
                lineTo(size.width, size.height); lineTo(0f, size.height); close()
            }
            drawPath(near, Color(0xFF172D39))
            val grid = Color(0xFF8BA7B8).copy(alpha = .13f)
            for (i in 1..5) {
                val x = size.width * i / 6f
                drawLine(grid, Offset(x, horizon), Offset(size.width / 2f + (x - size.width / 2f) * 1.35f, size.height), 1f)
            }
            for (i in 1..3) {
                val y = horizon + (size.height - horizon) * i / 4f
                drawLine(grid, Offset(0f, y), Offset(size.width, y), 1f)
            }
            val crosshair = Color(0xFFE0B15A).copy(alpha = .55f)
            drawLine(crosshair, Offset(size.width * .5f - 8f, size.height * .54f), Offset(size.width * .5f + 8f, size.height * .54f), 1.5f)
            drawLine(crosshair, Offset(size.width * .5f, size.height * .54f - 8f), Offset(size.width * .5f, size.height * .54f + 8f), 1.5f)
        }
        val isPortraitCanvas = maxHeight > maxWidth
        val canvasRatioLabel = if (isPortraitCanvas) "9:16" else "16:9"
        Surface(
            color = Color(0xCC0A111C), shape = RoundedCornerShape(7.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x55E0B15A)),
            modifier = Modifier.align(Alignment.TopStart).padding(9.dp)
        ) {
            Row(Modifier.padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.ScreenShare, null, tint = HomeAccent, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(5.dp))
                Text(
                    if (language == "en") if (isPortraitCanvas) "PORTRAIT OUTPUT" else "LANDSCAPE OUTPUT"
                    else if (isPortraitCanvas) "OUTPUT POTRET" else "OUTPUT LANDSCAPE",
                    color = Color.White, fontSize = 7.sp, fontWeight = FontWeight.Bold
                )
            }
        }
        Surface(
            color = Color(0xCC0A111C), shape = RoundedCornerShape(7.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = .13f)),
            modifier = Modifier.align(Alignment.TopEnd).padding(9.dp)
        ) {
            Text(canvasRatioLabel, color = HomeAccent, fontSize = 8.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
        }
        layers.filter { it.visible && it.type !in listOf("Screen Capture", "Game Capture") }.forEach { layer ->
            val layerWidth = (maxWidth * layer.width.coerceIn(.06f, 1f)).coerceIn(34.dp, maxWidth)
            val layerHeight = (maxHeight * layer.height.coerceIn(.04f, 1f)).coerceIn(18.dp, maxHeight)
            val x = (maxWidth * layer.x.coerceIn(0f, 1f)).coerceIn(0.dp, (maxWidth - layerWidth).coerceAtLeast(0.dp))
            val y = (maxHeight * layer.y.coerceIn(0f, 1f)).coerceIn(0.dp, (maxHeight - layerHeight).coerceAtLeast(0.dp))
            val textColor = runCatching { Color(android.graphics.Color.parseColor(layer.textColor)) }.getOrDefault(Color.White)
            Box(
                Modifier.offset(x, y).width(layerWidth).height(layerHeight).clip(RoundedCornerShape(6.dp))
                    .background(when (layer.type) {
                        "Shape / Panel" -> Color(0xDD172434)
                        "LIVE Alert" -> Color(0xDD101A28)
                        "Music Widget" -> Color(0xDD111C2A)
                        else -> Color(0xAA0A111C)
                    }).padding(horizontal = 5.dp, vertical = 3.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                when (layer.type) {
                    "Text", "Running Text" -> {
                        val content = layer.detail.ifBlank { if (layer.type == "Running Text") "LIVE • FOLLOW • GIFT" else "Teks overlay" }
                        val estimatedFit = if (content.isNotBlank()) layerWidth.value / (content.length.coerceAtLeast(1) * .55f) else layer.textSize
                        val fittedSize = minOf(
                            layer.textSize.coerceIn(8f, 96f),
                            (layerHeight.value * .58f).coerceAtLeast(8f),
                            estimatedFit.coerceAtLeast(8f)
                        )
                        Text(
                            content,
                            color = textColor, fontSize = fittedSize.sp,
                            fontWeight = if (layer.bold) FontWeight.Bold else FontWeight.Medium,
                            maxLines = if (layer.type == "Running Text") 1 else 5,
                            softWrap = layer.type != "Running Text",
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }
                    "LIVE Alert" -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Notifications, null, tint = HomeAccent, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(testEvent.ifBlank { "LIVE EVENT PREVIEW" }, color = Color.White, fontSize = 8.sp, maxLines = 2)
                    }
                    "Music Widget" -> {
                        val widgetAccent = runCatching { Color(android.graphics.Color.parseColor(layer.musicAccentColor)) }.getOrDefault(Color(0xFFD8AA55))
                        Row(
                            Modifier.fillMaxSize().clip(RoundedCornerShape(9.dp))
                                .background(Brush.linearGradient(listOf(Color(0xFF202B3B), Color(0xFF101824))))
                                .padding(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (layer.musicShowCover) {
                                Box(
                                    Modifier.fillMaxHeight(.76f).aspectRatio(1f)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(Brush.linearGradient(listOf(widgetAccent, Color(0xFF293A50)))),
                                    contentAlignment = Alignment.Center
                                ) { Icon(Icons.Default.Album, null, tint = Color.White, modifier = Modifier.fillMaxSize(.54f)) }
                                Spacer(Modifier.width(7.dp))
                            }
                            Column(
                                Modifier.weight(1f).fillMaxHeight(),
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(if (language == "en") "NOW PLAYING" else "SEDANG DIPUTAR", color = widgetAccent, fontSize = 6.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                if (layer.musicShowTitle) Text(
                                    layer.detail.ifBlank { "Midnight City" }, color = Color.White,
                                    fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                                if (layer.musicShowArtist) Text(
                                    "M83 • Hurry Up, We're Dreaming", color = Color.White.copy(alpha = .72f),
                                    fontSize = 7.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                                if (layer.musicShowRequester) Text(
                                    if (language == "en") "Requested by @viewer" else "Diminta oleh @viewer", color = widgetAccent,
                                    fontSize = 6.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                                if (layer.musicShowProgress) {
                                    Spacer(Modifier.height(4.dp))
                                    Box(Modifier.fillMaxWidth().height(2.dp).background(Color.White.copy(alpha = .2f), RoundedCornerShape(3.dp))) {
                                        Box(Modifier.fillMaxWidth(.42f).fillMaxHeight().background(widgetAccent, RoundedCornerShape(3.dp)))
                                    }
                                }
                            }
                        }
                    }
                    "Browser Source" -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Language, null, tint = HomeAccent, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("WEB SOURCE", color = Color.White, fontSize = 7.sp, fontWeight = FontWeight.Bold)
                    }
                    "Camera" -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Videocam, null, tint = HomeAccent, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("CAMERA", color = Color.White, fontSize = 7.sp, fontWeight = FontWeight.Bold)
                    }
                    "Image / Logo" -> Icon(Icons.Default.Image, null, tint = HomeAccent, modifier = Modifier.size(15.dp))
                    else -> Text(layer.type.uppercase(), color = Color.White, fontSize = 7.sp, maxLines = 1)
                }
            }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(if (language == "en") "OUTPUT PREVIEW" else "PREVIEW OUTPUT", color = Color.White.copy(alpha = .8f), fontSize = 7.sp, fontWeight = FontWeight.Bold)
            Text(
                if (captureReady) {
                    if (language == "en") "Screen consent ready for this session" else "Izin capture siap untuk sesi ini"
                } else {
                    if (language == "en") "Live screen appears after capture starts" else "Tampilan layar asli muncul saat capture dimulai"
                },
                color = Color.White.copy(alpha = .65f), fontSize = 6.sp
            )
        }
    }
}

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
        color = HomePanel,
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
    recording: Boolean,
    onPrepareCapture: () -> Unit,
    onClearCapture: () -> Unit,
    onToggleRecording: () -> Unit,
    darkTheme: Boolean = true,
    accentColor: Color = Color(0xFFE0B15A),
    openLiveSetup: Boolean = false,
    onLiveSetupOpened: () -> Unit = {},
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
        HomeMuted = if (darkTheme) Color(0xFF929DB0) else Color(0xFF536174)
        HomeText = if (darkTheme) Color.White else Color(0xFF172235)
        HomeAccent = accentColor
    }
    var testComment by remember { mutableStateOf("Halo GEOZEN!") }
    var showAllTestEvents by remember { mutableStateOf(false) }
    var floatingVisible by remember { mutableStateOf(false) }
    var showLiveSetupDialog by remember { mutableStateOf(false) }
    LaunchedEffect(openLiveSetup) {
        if (openLiveSetup) {
            showLiveSetupDialog = true
            onLiveSetupOpened()
        }
    }
    LaunchedEffect(context) {
        val monitorPrefs = context.getSharedPreferences("geozen_monitor_ui", android.content.Context.MODE_PRIVATE)
        while (true) {
            floatingVisible = monitorPrefs.getBoolean("monitor_visible", false)
            delay(500)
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
                    Box(
                        Modifier.width(canvasWidth).height(canvasHeight)
                            .background(Color(0xFF101827), RoundedCornerShape(5.dp))
                            .clipToBounds()
                    ) {
                        HomeOutputPreview(
                            layers = outputPreview,
                            captureReady = captureReady,
                            language = language,
                            testEvent = testEvent
                        )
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

        Surface(
            color = HomePanel,
            shape = RoundedCornerShape(15.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, HomeAccent.copy(alpha = .30f)),
            modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenOutputSettings)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    Modifier.size(46.dp).background(HomeAccent.copy(alpha = .16f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Tune, null, tint = HomeAccent, modifier = Modifier.size(24.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        if (language == "en") "STREAM SETTINGS" else "PENGATURAN SIARAN",
                        color = HomeAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        letterSpacing = .25.sp, maxLines = 1
                    )
                    Text(
                        if (language == "en") "Set resolution, FPS, bitrate, audio volume, encoder and floating panel size before going LIVE."
                        else "Atur resolusi, FPS, bitrate, volume audio, encoder, dan ukuran panel mengambang sebelum mulai LIVE.",
                        color = HomeMuted, fontSize = 10.sp, lineHeight = 14.sp, maxLines = 3,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
                Icon(Icons.Default.ChevronRight, null, tint = HomeAccent, modifier = Modifier.size(22.dp))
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
                        color = if (floatingVisible) Color(0xFF24382F) else HomePanel,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                    ) {
                        Row(Modifier.padding(horizontal = 9.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Radio, null, tint = if (floatingVisible) Color(0xFF80D6A2) else HomeAccent, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                if (floatingVisible) (if (language == "en") "Bubble Active" else "Bubble Aktif")
                                else if (isLive) (if (language == "en") "Starting…" else "Menyiapkan…")
                                else if (language == "en") "Auto on LIVE" else "Aktif saat LIVE",
                                color = HomeText, fontSize = 9.sp, fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (isLive) {
                        OutlinedButton(
                            onClick = onStopLive,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 43.dp),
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
                            modifier = Modifier.fillMaxWidth().heightIn(min = 43.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = HomeAccent, contentColor = Color(0xFF17130B))
                        ) {
                            Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (language == "en") "START LIVE" else "MULAI LIVE", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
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
                Surface(color = HomePanel, shape = RoundedCornerShape(9.dp), modifier = Modifier.fillMaxWidth()) {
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

        Surface(color = HomePanel, shape = RoundedCornerShape(13.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(if (language == "en") "SIMULATE LIVE EVENTS" else "SIMULASI EVENT LIVE", color = HomeText, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                        Text(if (language == "en") "Preview only • not real TikTok events" else "Hanya untuk preview • bukan event asli", color = HomeMuted, fontSize = 7.sp)
                    }
                    Text("TEST ONLY", color = HomeAccent, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                    TextButton(
                        onClick = { showAllTestEvents = !showAllTestEvents },
                        contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)
                    ) {
                        Text(if (showAllTestEvents) (if (language == "en") "Less" else "Ringkas") else (if (language == "en") "More" else "Lainnya"), fontSize = 9.sp)
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = testComment,
                        onValueChange = { testComment = it },
                        modifier = Modifier.weight(1f).height(40.dp),
                        singleLine = true,
                        placeholder = { Text(if (language == "en") "Test comment" else "Komentar uji", fontSize = 10.sp) },
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 11.sp)
                    )
                    FilledTonalIconButton(
                        onClick = { onTestEvent("COMMENT • $testComment") },
                        enabled = testComment.isNotBlank(),
                        modifier = Modifier.size(36.dp)
                    ) { Icon(Icons.Default.Send, contentDescription = if (language == "en") "Send test comment" else "Kirim komentar uji") }
                }
                val standardEvents = listOf("GIFT", "FOLLOW", "LIKE", "SHARE", "JOIN", "COMMENT")
                val extraEvents = listOf("GIFT COMBO", "SUBSCRIBE", "QUESTION", "EMOTE", "GOAL", "FAN CLUB", "PK")
                (if (showAllTestEvents) standardEvents + extraEvents else standardEvents).chunked(3).forEach { events ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        events.forEach { event ->
                            Surface(
                                color = HomePanel,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f).height(27.dp).clickable { onTestEvent("$event • Event simulasi") },
                                contentColor = HomeText
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(event, color = HomeText, fontSize = 7.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                }
                            }
                        }
                        repeat(3 - events.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                if (testEvent.isNotBlank()) {
                    Text(
                        (if (language == "en") "Preview: " else "Preview: ") + testEvent,
                        color = HomeAccent, fontSize = 9.sp, maxLines = 2
                    )
                }
            }
        }

        Text(if (language == "en") "Mobile streaming studio" else "Studio streaming mobile", color = HomeMuted, fontSize = 9.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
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

