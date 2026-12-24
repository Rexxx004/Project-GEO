package com.geozen.live

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geozen.live.ui.components.GeozenCard
import com.geozen.live.ui.components.GeozenStatusPill
import com.geozen.live.ui.theme.GeozenMonoFont
import com.geozen.live.ui.theme.GeozenTheme
import com.geozen.live.ui.theme.LocalGeozenPalette

data class OverlayPreviewItem(
    val type: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val detail: String,
    val textColor: String,
    val textSize: Float,
    val bold: Boolean,
    val visible: Boolean = true,
    val musicStyle: String = "Modern",
    val musicAccentColor: String = "#D8AA55",
    val musicShowCover: Boolean = true,
    val musicShowTitle: Boolean = true,
    val musicShowArtist: Boolean = true,
    val musicShowRequester: Boolean = true,
    val musicShowProgress: Boolean = true,
    val scale: Float = 1f,
    val rotation: Float = 0f,
    val opacity: Float = 1f,
    val fontFamily: String = "Default",
    val textAlignment: String = "Kiri",
    val textBold: Boolean = bold,
    val marqueeSeparator: String = " • ",
    val scrollSpeed: Float = 35f,
    val scrollDirection: String = "Kiri ke kanan",
    val imageFit: String = "Fit",
    val chromaKeyEnabled: Boolean = false,
    val chromaKeyColor: String = "#00FF00",
    val chromaKeyThreshold: Float = 0.22f,
    val chromaKeySoftness: Float = 0.10f,
    val webTransparentBackground: Boolean = true,
    val borderColor: String = "#E0B15A",
    val borderWidth: Float = 0f,
    val cornerRadius: Float = 0f,
    val backgroundColor: String = "#101827",
    val gradientEndColor: String = "#26364D",
    val musicBgOpacity: Float = 0.92f,
    val musicCornerRadius: Float = 16f,
    val musicShowBadge: Boolean = true,
    val musicShowTime: Boolean = false,
    val musicShowEq: Boolean = true,
    val alertMessageTemplate: String = "{username} • {event}",
    val eventGift: Boolean = true,
    val eventFollow: Boolean = true,
    val showCapturePreview: Boolean = true
)

@Composable
private fun HomeOutputPreview(
    layers: List<OverlayPreviewItem>,
    canvasWidthPx: Int,
    canvasHeightPx: Int,
    captureBitmap: android.graphics.Bitmap?,
    captureReady: Boolean,
    language: String,
    testEvent: String,
    liveMusicTitle: String,
    liveMusicArtist: String,
    liveMusicPlaying: Boolean,
    liveMusicPositionMs: Long,
    liveMusicDurationMs: Long,
    liveMusicQueueTitles: List<String>
) {
    val palette = LocalGeozenPalette.current
    val isEnglish = language == "en"
    Box(Modifier.fillMaxSize().clipToBounds()) {
        GeozenScenePreview(
            layers = layers,
            canvasWidthPx = canvasWidthPx,
            canvasHeightPx = canvasHeightPx,
            accentColor = palette.accent,
            captureBitmap = captureBitmap,
            captureReady = captureReady,
            english = isEnglish,
            testEvent = testEvent,
            liveMusicTitle = liveMusicTitle,
            liveMusicArtist = liveMusicArtist,
            liveMusicPlaying = liveMusicPlaying,
            liveMusicPositionMs = liveMusicPositionMs,
            liveMusicDurationMs = liveMusicDurationMs,
            liveMusicQueueTitles = liveMusicQueueTitles,
            compact = false,
            showEmptyLabel = true
        )

        Row(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC070B12))))
                .padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    if (isEnglish) "OUTPUT PREVIEW" else "PREVIEW OUTPUT",
                    color = Color.White.copy(alpha = 0.9f),
                    fontFamily = GeozenMonoFont,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    when {
                        captureBitmap != null -> if (isEnglish) "Live screen feed active" else "Layar langsung aktif"
                        captureReady -> if (isEnglish) "Capture permission ready" else "Izin capture siap"
                        else -> if (isEnglish) "Showing installed overlays" else "Menampilkan overlay terpasang"
                    },
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 7.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                color = Color(0xCC0A111C),
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(0.75.dp, palette.accent.copy(alpha = 0.45f))
            ) {
                Text(
                    if (isEnglish) "Tap to edit" else "Ketuk edit",
                    color = palette.accent,
                    fontFamily = GeozenMonoFont,
                    fontSize = 7.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }
        }
    }
}

@Composable
private fun OutputSpecChip(text: String) {
    val palette = LocalGeozenPalette.current
    Surface(
        color = palette.panelElevated,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, palette.border.copy(alpha = 0.7f))
    ) {
        Text(
            text = text,
            color = palette.text,
            fontFamily = GeozenMonoFont,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            maxLines = 1
        )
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
    onClearCapture: () -> Unit,
    onToggleRecording: () -> Unit,
    darkTheme: Boolean = true,
    accentColor: Color = Color(0xFFE0B15A),
    openLiveSetup: Boolean = false,
    onLiveSetupOpened: () -> Unit = {},
    language: String,
    testEvent: String,
    onTestEvent: (String) -> Unit,
    broadcastStatus: String,
    broadcastMessage: String,
    onGoLive: () -> Unit,
    onStopLive: () -> Unit,
    onOpenTikTokLiveMonitor: () -> Unit,
    onOpenEditor: () -> Unit,
    onOpenOutputSettings: () -> Unit
) {
    GeozenTheme(darkTheme = darkTheme, accentColor = accentColor) {
        HomeDashboardContent(
            outputName = outputName,
            resolution = resolution,
            fps = fps,
            bitrate = bitrate,
            captureReady = captureReady,
            outputPreview = outputPreview,
            recording = recording,
            onClearCapture = onClearCapture,
            onToggleRecording = onToggleRecording,
            openLiveSetup = openLiveSetup,
            onLiveSetupOpened = onLiveSetupOpened,
            language = language,
            testEvent = testEvent,
            onTestEvent = onTestEvent,
            broadcastStatus = broadcastStatus,
            broadcastMessage = broadcastMessage,
            onGoLive = onGoLive,
            onStopLive = onStopLive,
            onOpenTikTokLiveMonitor = onOpenTikTokLiveMonitor,
            onOpenEditor = onOpenEditor,
            onOpenOutputSettings = onOpenOutputSettings
        )
    }
}

@Composable
private fun HomeDashboardContent(
    outputName: String,
    resolution: String,
    fps: String,
    bitrate: String,
    captureReady: Boolean,
    outputPreview: List<OverlayPreviewItem>,
    recording: Boolean,
    onClearCapture: () -> Unit,
    onToggleRecording: () -> Unit,
    openLiveSetup: Boolean,
    onLiveSetupOpened: () -> Unit,
    language: String,
    testEvent: String,
    onTestEvent: (String) -> Unit,
    broadcastStatus: String,
    broadcastMessage: String,
    onGoLive: () -> Unit,
    onStopLive: () -> Unit,
    onOpenTikTokLiveMonitor: () -> Unit,
    onOpenEditor: () -> Unit,
    onOpenOutputSettings: () -> Unit
) {
    val palette = LocalGeozenPalette.current
    val context = LocalContext.current
    val isEnglish = language == "en"
    var testComment by remember { mutableStateOf("Halo GEOZEN!") }
    var showAllTestEvents by remember { mutableStateOf(false) }
    var showLiveSetupDialog by remember { mutableStateOf(false) }
    var showPreviewDialog by remember { mutableStateOf(false) }

    val monitorPrefs = remember(context) {
        context.getSharedPreferences("geozen_monitor_ui", Context.MODE_PRIVATE)
    }
    var floatingVisible by remember(monitorPrefs) {
        mutableStateOf(monitorPrefs.getBoolean("monitor_visible", false))
    }
    DisposableEffect(monitorPrefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == "monitor_visible") {
                floatingVisible = prefs.getBoolean("monitor_visible", false)
            }
        }
        monitorPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { monitorPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    // Observe live screen capture frames + live music playback state for Home output preview
    val liveCaptureBitmap by LiveCapturePreviewBridge.frame.collectAsState()
    DisposableEffect(Unit) {
        LiveCapturePreviewBridge.registerObserver()
        onDispose { LiveCapturePreviewBridge.unregisterObserver() }
    }
    val musicPlaybackPrefs = remember(context) {
        context.getSharedPreferences("geozen_music_playback", Context.MODE_PRIVATE)
    }
    var liveMusicTitle by remember { mutableStateOf(musicPlaybackPrefs.getString("title", "").orEmpty()) }
    var liveMusicArtist by remember { mutableStateOf(musicPlaybackPrefs.getString("artist", "").orEmpty()) }
    var liveMusicPlaying by remember { mutableStateOf(musicPlaybackPrefs.getBoolean("playing", false)) }
    var liveMusicPositionMs by remember { mutableStateOf(musicPlaybackPrefs.getLong("position_ms", 0L)) }
    var liveMusicDurationMs by remember { mutableStateOf(musicPlaybackPrefs.getLong("duration_ms", 0L)) }
    val remoteQueuePrefs = remember(context) {
        context.getSharedPreferences("geozen_remote_queue", Context.MODE_PRIVATE)
    }
    var liveMusicQueueTitles by remember(remoteQueuePrefs) {
        mutableStateOf(readSongRequestPreviewTitles(context))
    }
    DisposableEffect(remoteQueuePrefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "snapshot") liveMusicQueueTitles = readSongRequestPreviewTitles(context)
        }
        remoteQueuePrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { remoteQueuePrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    DisposableEffect(musicPlaybackPrefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { p, _ ->
            liveMusicTitle = p.getString("title", "").orEmpty()
            liveMusicArtist = p.getString("artist", "").orEmpty()
            liveMusicPlaying = p.getBoolean("playing", false)
            liveMusicPositionMs = p.getLong("position_ms", 0L)
            liveMusicDurationMs = p.getLong("duration_ms", 0L)
        }
        musicPlaybackPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { musicPlaybackPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    LaunchedEffect(openLiveSetup) {
        if (openLiveSetup) {
            showLiveSetupDialog = true
            onLiveSetupOpened()
        }
    }

    val isLive = broadcastStatus == "live" || broadcastStatus == "connecting"
    val statusColor = when (broadcastStatus.lowercase()) {
        "live" -> palette.success
        "connecting" -> palette.warning
        "error", "permission_required" -> palette.danger
        else -> palette.accent
    }
    val statusContainer = when (broadcastStatus.lowercase()) {
        "live" -> palette.successContainer
        "connecting" -> palette.warningContainer
        "error", "permission_required" -> palette.dangerContainer
        else -> palette.panelElevated
    }

    val pulseTransition = rememberInfiniteTransition(label = "livePulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
        label = "pulseAlpha"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Primary Output Monitor Card
        GeozenCard(highlighted = isLive, contentPadding = 12.dp, verticalSpacing = 10.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        if (isEnglish) "COMPOSITED OUTPUT" else "OUTPUT KOMPOSISI",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.accent,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        outputName,
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                TextButton(
                    onClick = onOpenEditor,
                    modifier = Modifier.testTag("open_editor_preset_button"),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Layers, null, tint = palette.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        if (isEnglish) "Edit Preset" else "Edit Preset",
                        color = palette.accent,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }

            BoxWithConstraints(
                Modifier
                    .fillMaxWidth()
                    .height(250.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF06090F))
                    .border(
                        width = if (isLive) 1.5.dp else 1.dp,
                        color = if (isLive) palette.success.copy(alpha = 0.65f) else palette.accent.copy(alpha = 0.32f),
                        shape = RoundedCornerShape(12.dp)
                    )
                    .clickable(onClick = onOpenEditor)
                    .testTag("home_output_preview")
                    .padding(8.dp),
                contentAlignment = Alignment.Center
            ) {
                val dims = resolution.split("×").mapNotNull { it.trim().toFloatOrNull() }
                val ratio = if (dims.size == 2 && dims[0] > 0f && dims[1] > 0f) dims[0] / dims[1] else 9f / 16f
                val canvasHeight = maxHeight.coerceAtMost(maxWidth / ratio)
                val canvasWidth = canvasHeight * ratio
                Box(
                    Modifier
                        .width(canvasWidth)
                        .height(canvasHeight)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF0E1624))
                        .clipToBounds()
                ) {
                    HomeOutputPreview(
                        layers = outputPreview,
                        canvasWidthPx = dims.getOrNull(0)?.toInt() ?: 720,
                        canvasHeightPx = dims.getOrNull(1)?.toInt() ?: 1280,
                        captureBitmap = liveCaptureBitmap,
                        captureReady = captureReady,
                        language = language,
                        testEvent = testEvent,
                        liveMusicTitle = liveMusicTitle,
                        liveMusicArtist = liveMusicArtist,
                        liveMusicPlaying = liveMusicPlaying,
                        liveMusicPositionMs = liveMusicPositionMs,
                        liveMusicDurationMs = liveMusicDurationMs,
                        liveMusicQueueTitles = liveMusicQueueTitles
                    )
                }
                IconButton(
                    onClick = { showPreviewDialog = true },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .testTag("expand_output_preview_button")
                ) {
                    Surface(
                        color = Color(0xCC0A111C),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.35f))
                    ) {
                        Icon(
                            Icons.Default.Fullscreen,
                            contentDescription = if (isEnglish) "Expand preview" else "Perbesar preview",
                            tint = palette.accent,
                            modifier = Modifier.padding(4.dp).size(18.dp)
                        )
                    }
                }
            }

            val activeOverlayCount = outputPreview.count {
                it.visible && it.type != "Screen Capture" && it.type != "Game Capture"
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutputSpecChip(resolution)
                OutputSpecChip("$fps FPS")
                OutputSpecChip("$bitrate kbps")
                Spacer(Modifier.weight(1f))
                Text(
                    if (isEnglish) "$activeOverlayCount overlays" else "$activeOverlayCount overlay",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.muted
                )
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = if (captureReady) onClearCapture else onOpenEditor,
                    enabled = !isLive && !recording,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        1.dp,
                        if (captureReady) palette.success.copy(alpha = 0.55f) else palette.border
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("prepare_capture_button"),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Icon(
                        if (captureReady) Icons.Default.CheckCircle else Icons.Default.ScreenShare,
                        contentDescription = null,
                        tint = if (captureReady) palette.success else palette.accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (captureReady) (if (isEnglish) "Capture Ready" else "Capture Siap")
                        else (if (isEnglish) "Add Capture Source" else "Tambah Sumber Capture"),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Button(
                    onClick = onToggleRecording,
                    enabled = recording || captureReady || isLive,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("record_output_button"),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (recording) palette.danger else palette.accent,
                        contentColor = if (recording) Color.White else palette.onAccent
                    )
                ) {
                    Icon(
                        if (recording) Icons.Default.Stop else Icons.Default.FiberManualRecord,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (recording) (if (isEnglish) "Stop Rec" else "Stop Rekam")
                        else (if (isEnglish) "Record MP4" else "Rekam MP4"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Text(
                when {
                    recording -> if (isEnglish) "Recording composed screen and overlays to MP4." else "Merekam layar dan overlay menjadi file MP4."
                    isLive -> if (isEnglish) "Recording can run alongside the LIVE output." else "Perekaman bisa berjalan bersamaan dengan output LIVE."
                    captureReady -> if (isEnglish) "Capture permission is ready. You can record without going LIVE." else "Izin capture siap. Rekaman bisa dimulai tanpa harus LIVE."
                    else -> if (isEnglish) "Prepare screen capture to preview or record the composed output." else "Siapkan capture terlebih dahulu untuk merekam hasil komposisi."
                },
                style = MaterialTheme.typography.bodySmall,
                color = palette.muted
            )
        }

        // Stream Settings Quick Entry Card
        Surface(
            color = palette.panel,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.34f)),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onOpenOutputSettings)
                .testTag("stream_settings_card")
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    palette.accent.copy(alpha = 0.22f),
                                    palette.accent.copy(alpha = 0.08f)
                                )
                            )
                        )
                        .border(1.dp, palette.accent.copy(alpha = 0.28f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Tune, contentDescription = null, tint = palette.accent, modifier = Modifier.size(22.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        if (isEnglish) "STREAM SETTINGS" else "PENGATURAN SIARAN",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.accent,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        if (isEnglish) "Resolution, FPS, bitrate, audio mixer, encoder & floating panel."
                        else "Resolusi, FPS, bitrate, mixer audio, encoder & panel mengambang.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = palette.accent, modifier = Modifier.size(22.dp))
            }
        }

        // LIVE Control Center Card
        GeozenCard(contentPadding = 14.dp, verticalSpacing = 12.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        if (isEnglish) "LIVE Control Center" else "Pusat Kontrol LIVE",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.text
                    )
                    Text(
                        if (isEnglish) "Screen capture and active overlays combined."
                        else "Screen capture digabung dengan overlay aktif.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted
                    )
                }
                GeozenStatusPill(
                    text = when {
                        floatingVisible -> if (isEnglish) "BUBBLE ON" else "BUBBLE AKTIF"
                        isLive -> if (isEnglish) "STARTING" else "MENYIAPKAN"
                        else -> if (isEnglish) "AUTO ON LIVE" else "SAAT LIVE"
                    },
                    color = if (floatingVisible) palette.success else palette.accent,
                    containerColor = if (floatingVisible) palette.successContainer else palette.panelElevated,
                    icon = Icons.Default.Radio
                )
            }

            if (isLive) {
                OutlinedButton(
                    onClick = onStopLive,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.2.dp, palette.danger.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("end_live_button"),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.danger)
                ) {
                    Icon(Icons.Default.Stop, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (isEnglish) "END LIVE" else "AKHIRI LIVE",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                Button(
                    onClick = { showLiveSetupDialog = true },
                    enabled = broadcastStatus != "stopping",
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("start_live_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.onAccent
                    )
                ) {
                    Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (isEnglish) "START LIVE" else "MULAI LIVE",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Surface(
                color = statusContainer,
                shape = RoundedCornerShape(11.dp),
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .alpha(if (isLive) pulseAlpha else 1f)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        broadcastStatus.replace('_', ' ').uppercase(),
                        fontFamily = GeozenMonoFont,
                        color = statusColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        broadcastMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.text,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Surface(
                color = palette.panelElevated,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        if (isEnglish) "OUTPUT PIPELINE" else "ALUR OUTPUT",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.text,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        if (isEnglish) "Broadcast sends composed screen and overlays to your configured RTMP destination. Direct TikTok publishing is not claimed."
                        else "Siaran mengirim layar dan overlay ke destinasi RTMP yang dikonfigurasi. Publikasi langsung TikTok belum diklaim.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted
                    )
                }
            }

            AnimatedVisibility(visible = broadcastStatus == "live") {
                OutlinedButton(
                    onClick = onOpenTikTokLiveMonitor,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.Edit, null, tint = palette.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (isEnglish) "EDIT LIVE TITLE IN TIKTOK" else "UBAH JUDUL LIVE DI TIKTOK",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Event Simulation Card
        GeozenCard(contentPadding = 12.dp, verticalSpacing = 10.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        if (isEnglish) "Simulate LIVE Events" else "Simulasi Event LIVE",
                        style = MaterialTheme.typography.titleSmall,
                        color = palette.text
                    )
                    Text(
                        if (isEnglish) "Preview alerts only • not real TikTok events"
                        else "Hanya preview alert • bukan event TikTok asli",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted
                    )
                }
                GeozenStatusPill(
                    text = "TEST",
                    color = palette.accent
                )
                TextButton(
                    onClick = { showAllTestEvents = !showAllTestEvents },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        if (showAllTestEvents) (if (isEnglish) "Less" else "Ringkas")
                        else (if (isEnglish) "More" else "Lainnya"),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.accent
                    )
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = testComment,
                    onValueChange = { testComment = it },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("test_comment_input"),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    placeholder = {
                        Text(
                            if (isEnglish) "Test comment" else "Komentar uji",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    },
                    textStyle = MaterialTheme.typography.bodyMedium
                )
                FilledTonalIconButton(
                    onClick = { onTestEvent("COMMENT • $testComment") },
                    enabled = testComment.isNotBlank(),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("send_test_comment_button"),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = palette.accent.copy(alpha = 0.18f),
                        contentColor = palette.accent
                    )
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Send,
                        contentDescription = if (isEnglish) "Send test comment" else "Kirim komentar uji",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            val standardEvents = listOf("GIFT", "FOLLOW", "LIKE", "SHARE", "JOIN", "COMMENT")
            val extraEvents = listOf("GIFT COMBO", "SUBSCRIBE", "QUESTION", "EMOTE", "GOAL", "FAN CLUB", "PK")
            (if (showAllTestEvents) standardEvents + extraEvents else standardEvents).chunked(3).forEach { events ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    events.forEach { event ->
                        Surface(
                            color = palette.panelElevated,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, palette.border.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .heightIn(min = 44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onTestEvent("$event • Event simulasi") }
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                                Text(
                                    event,
                                    color = palette.text,
                                    fontFamily = GeozenMonoFont,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    repeat(3 - events.size) { Spacer(Modifier.weight(1f)) }
                }
            }

            if (testEvent.isNotBlank()) {
                Surface(
                    color = palette.accent.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(9.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Preview: $testEvent",
                        color = palette.accent,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
            }
        }

        Text(
            if (isEnglish) "GEOZEN Mobile Live Studio" else "GEOZEN Studio Siaran Langsung Seluler",
            style = MaterialTheme.typography.bodySmall,
            color = palette.muted,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(bottom = 8.dp)
        )
    }

    if (showLiveSetupDialog) {
        AlertDialog(
            onDismissRequest = { showLiveSetupDialog = false },
            containerColor = palette.panel,
            titleContentColor = palette.text,
            textContentColor = palette.text,
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        if (isEnglish) "LIVE Setup" else "Persiapan LIVE",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        if (isEnglish) "Continue to the configured broadcast output."
                        else "Lanjutkan ke output siaran yang sudah dikonfigurasi.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted
                    )
                }
            },
            text = {
                Surface(
                    color = palette.accent.copy(alpha = 0.10f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            if (isEnglish) "After the broadcast starts, change the LIVE title and game category using the Edit LIVE title in TikTok button in LIVE Control Center."
                            else "Setelah siaran dimulai, ubah judul LIVE dan kategori game melalui tombol Ubah Judul LIVE di TikTok pada Pusat Kontrol LIVE.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.text
                        )
                        Text(
                            if (isEnglish) "GEOZEN does not send these details to TikTok automatically."
                            else "GEOZEN tidak mengirim judul atau kategori tersebut ke TikTok secara otomatis.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.muted
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showLiveSetupDialog = false; onGoLive() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.onAccent
                    )
                ) {
                    Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isEnglish) "Continue" else "Lanjutkan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLiveSetupDialog = false }) {
                    Text(if (isEnglish) "Cancel" else "Batal", color = palette.muted)
                }
            }
        )
    }

    if (showPreviewDialog) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { showPreviewDialog = false }) {
            Surface(
                color = palette.panel,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                outputName,
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "$resolution • $fps FPS • $bitrate kbps",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.muted
                            )
                        }
                        IconButton(onClick = { showPreviewDialog = false }) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = if (isEnglish) "Close" else "Tutup",
                                tint = palette.muted
                            )
                        }
                    }
                    BoxWithConstraints(
                        Modifier
                            .fillMaxWidth()
                            .height(380.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF06090F))
                            .border(1.dp, palette.accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                            .padding(8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val dims = resolution.split("×").mapNotNull { it.trim().toFloatOrNull() }
                        val ratio = if (dims.size == 2 && dims[0] > 0f && dims[1] > 0f) dims[0] / dims[1] else 9f / 16f
                        val canvasHeight = maxHeight.coerceAtMost(maxWidth / ratio)
                        val canvasWidth = canvasHeight * ratio
                        Box(
                            Modifier
                                .width(canvasWidth)
                                .height(canvasHeight)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF0E1624))
                                .clipToBounds()
                        ) {
                            HomeOutputPreview(
                                layers = outputPreview,
                                canvasWidthPx = dims.getOrNull(0)?.toInt() ?: 720,
                                canvasHeightPx = dims.getOrNull(1)?.toInt() ?: 1280,
                                captureBitmap = liveCaptureBitmap,
                                captureReady = captureReady,
                                language = language,
                                testEvent = testEvent,
                                liveMusicTitle = liveMusicTitle,
                                liveMusicArtist = liveMusicArtist,
                                liveMusicPlaying = liveMusicPlaying,
                                liveMusicPositionMs = liveMusicPositionMs,
                                liveMusicDurationMs = liveMusicDurationMs,
                                liveMusicQueueTitles = liveMusicQueueTitles
                            )
                        }
                    }
                    Button(
                        onClick = { showPreviewDialog = false; onOpenEditor() },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = palette.onAccent
                        ),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.Layers, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (isEnglish) "Open in Editor" else "Buka di Editor")
                    }
                }
            }
        }
    }
}
