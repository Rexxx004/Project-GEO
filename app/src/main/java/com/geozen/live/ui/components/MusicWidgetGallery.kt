package com.geozen.live.ui.components

import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geozen.live.ui.theme.GeozenMonoFont
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sin

data class MusicStyleOption(
    val id: String,
    val labelId: String,
    val labelEn: String,
    val badge: String,
    val recommendedAccent: String,
    val recommendedRadius: Float
)

val GEOZEN_MUSIC_STYLES: List<MusicStyleOption> = listOf(
    MusicStyleOption("TikTok LIVE", "TikTok LIVE", "TikTok LIVE", "HOT", "#FE2C55", 16f),
    MusicStyleOption("Island", "Island Pill", "Dynamic Island", "NEW", "#25F4EE", 48f),
    MusicStyleOption("Vinyl", "Vinyl Spin", "Vinyl Spin", "PRO", "#E0B15A", 18f),
    MusicStyleOption("Waveform", "Waveform", "Waveform", "PRO", "#A855F7", 16f),
    MusicStyleOption("Cyberpunk", "Cyberpunk", "Cyberpunk", "HUD", "#25F4EE", 6f),
    MusicStyleOption("Retro Cassette", "Kaset Retro", "Cassette", "RETRO", "#F59E0B", 12f),
    MusicStyleOption("Aurora", "Aurora", "Aurora", "NEW", "#8B5CF6", 20f),
    MusicStyleOption("Apple Glow", "Apple Glow", "Ambient Glow", "CLEAN", "#FF375F", 22f),
    MusicStyleOption("Spotify", "Spotify", "Spotify", "CLASSIC", "#1DB954", 16f),
    MusicStyleOption("Glass", "Glass", "Glass", "CLEAN", "#38BDF8", 18f),
    MusicStyleOption("Neon", "Neon", "Neon", "HUD", "#00F5D4", 14f),
    MusicStyleOption("Compact", "Compact", "Compact", "MINI", "#E0B15A", 14f),
    MusicStyleOption("Ticker", "Ticker", "Ticker Bar", "STRIP", "#E0B15A", 12f),
    MusicStyleOption("Minimal", "Minimal", "Minimal", "AIRY", "#FFFFFF", 8f),
    MusicStyleOption("Cover Only", "Cover Saja", "Cover Only", "ICON", "#E0B15A", 16f)
)

val GEOZEN_MUSIC_ACCENTS: List<Pair<String, String>> = listOf(
    "TikTok Rose" to "#FE2C55",
    "Cyber Cyan" to "#25F4EE",
    "Spotify" to "#1DB954",
    "Gold" to "#E0B15A",
    "Violet" to "#A855F7",
    "Sunset" to "#FF6B35",
    "Crimson" to "#EF4444",
    "Ice" to "#FFFFFF"
)

private fun parseWidgetColor(hex: String, fallback: Color = Color(0xFFE0B15A)): Color =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(fallback)

private fun formatClockMs(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    return String.format(Locale.US, "%02d:%02d", total / 60L, total % 60L)
}

@Composable
fun MusicWidgetStylePicker(
    selectedStyle: String,
    accentHex: String,
    english: Boolean,
    textColor: Color,
    mutedColor: Color,
    panelColor: Color,
    accentUiColor: Color,
    onSelect: (MusicStyleOption) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                if (english) "Design Gallery (${GEOZEN_MUSIC_STYLES.size} styles)" else "Galeri Desain (${GEOZEN_MUSIC_STYLES.size} gaya)",
                color = textColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                if (english) "Tap to preview →" else "Ketuk untuk coba →",
                color = mutedColor,
                fontSize = 8.5.sp
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            GEOZEN_MUSIC_STYLES.forEach { option ->
                val selected = selectedStyle.equals(option.id, ignoreCase = true)
                val optionAccent = parseWidgetColor(option.recommendedAccent, accentUiColor)
                Surface(
                    color = if (selected) accentUiColor.copy(alpha = 0.16f) else panelColor,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        if (selected) 1.5.dp else 1.dp,
                        if (selected) accentUiColor else textColor.copy(alpha = 0.08f)
                    ),
                    modifier = Modifier
                        .width(126.dp)
                        .clickable { onSelect(option) }
                ) {
                    Column(
                        modifier = Modifier.padding(6.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF0A0D14))
                                .padding(3.dp)
                        ) {
                            GeozenMusicWidgetPreview(
                                title = "Midnight",
                                artist = "M83",
                                style = option.id,
                                accentHex = if (selected) accentHex else option.recommendedAccent,
                                showCover = true,
                                showTitle = true,
                                showArtist = option.id != "Ticker" && option.id != "Compact",
                                showRequester = false,
                                showProgress = option.id !in listOf("Cover Only", "Ticker"),
                                showBadge = false,
                                showTime = false,
                                showEq = true,
                                bgOpacity = 0.94f,
                                cornerRadiusDp = option.recommendedRadius.coerceAtMost(22f),
                                isPlaying = selected,
                                english = english,
                                compactMini = true
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                Modifier
                                    .size(7.dp)
                                    .background(optionAccent, CircleShape)
                            )
                            Text(
                                if (english) option.labelEn else option.labelId,
                                color = if (selected) accentUiColor else textColor,
                                fontSize = 9.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MusicAccentQuickRow(
    selectedHex: String,
    textColor: Color,
    accentUiColor: Color,
    onSelect: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        GEOZEN_MUSIC_ACCENTS.forEach { (label, hex) ->
            val color = parseWidgetColor(hex)
            val selected = selectedHex.equals(hex, ignoreCase = true)
            Surface(
                color = if (selected) color.copy(alpha = 0.22f) else textColor.copy(alpha = 0.05f),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(
                    if (selected) 1.5.dp else 1.dp,
                    if (selected) color else textColor.copy(alpha = 0.12f)
                ),
                modifier = Modifier.clickable { onSelect(hex) }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        Modifier
                            .size(11.dp)
                            .background(color, CircleShape)
                            .border(0.6.dp, Color.Black.copy(alpha = 0.25f), CircleShape)
                    )
                    Text(
                        label,
                        color = if (selected) textColor else textColor.copy(alpha = 0.78f),
                        fontSize = 8.5.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun GeozenMusicWidgetPreview(
    title: String,
    artist: String,
    style: String,
    accentHex: String,
    showCover: Boolean,
    showTitle: Boolean,
    showArtist: Boolean,
    showRequester: Boolean,
    showProgress: Boolean,
    showBadge: Boolean = true,
    showTime: Boolean = false,
    showEq: Boolean = true,
    bgOpacity: Float = 0.92f,
    cornerRadiusDp: Float = 16f,
    isPlaying: Boolean = false,
    positionMs: Long = 84_000L,
    durationMs: Long = 225_000L,
    queueTitles: List<String> = emptyList(),
    showQueuePreview: Boolean = false,
    english: Boolean = false,
    compactMini: Boolean = false,
    adaptiveCompact: Boolean = false
) {
    val accent = parseWidgetColor(accentHex)
    val safeOpacity = bgOpacity.coerceIn(0f, 1f)
    val resolvedRadius = when (style) {
        "Island" -> 48.dp
        "Cyberpunk" -> cornerRadiusDp.coerceIn(2f, 10f).dp
        "Minimal" -> 6.dp
        else -> cornerRadiusDp.coerceIn(0f, 48f).dp
    }
    val cardShape = RoundedCornerShape(resolvedRadius)
    val displayTitle = title.ifBlank { "Midnight City" }
    val displayArtist = artist.ifBlank { "M83 • Hurry Up" }
    val progressFraction = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0.08f, 0.95f) else 0.48f
    val compactLayout = compactMini || adaptiveCompact

    val transition = rememberInfiniteTransition(label = "musicWidgetAnim")
    val spinAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "vinylSpin"
    )
    val eqPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 6.28318f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
        label = "eqPhase"
    )
    val activeSpin = if (isPlaying || compactMini) spinAngle else 0f
    val activePhase = if (isPlaying || compactMini) eqPhase else 1.2f

    val rose = Color(0xFFFE2C55)
    val cyan = Color(0xFF25F4EE)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .clip(cardShape)
    ) {
        val h = maxHeight
        val w = maxWidth
        val artSize = minOf(
            if (compactLayout) 34.dp else 82.dp,
            (h - if (compactLayout) 6.dp else 14.dp).coerceAtLeast(22.dp),
            (w * 0.30f).coerceAtLeast(22.dp)
        )

        val backgroundBrush: Brush = when (style) {
            "TikTok LIVE" -> Brush.linearGradient(
                listOf(
                    Color(0xFF13151E).copy(alpha = safeOpacity),
                    Color(0xFF1E1420).copy(alpha = safeOpacity)
                )
            )
            "Aurora" -> Brush.linearGradient(
                listOf(
                    accent.copy(alpha = (safeOpacity * 0.90f).coerceIn(0.2f, 1f)),
                    Color(0xFF6D28D9).copy(alpha = (safeOpacity * 0.92f).coerceIn(0.2f, 1f)),
                    Color(0xFF0E7490).copy(alpha = (safeOpacity * 0.92f).coerceIn(0.2f, 1f))
                )
            )
            "Apple Glow" -> Brush.radialGradient(
                listOf(
                    accent.copy(alpha = (safeOpacity * 0.62f).coerceIn(0.18f, 0.9f)),
                    Color(0xFF14161F).copy(alpha = safeOpacity)
                )
            )
            "Retro Cassette" -> Brush.linearGradient(
                listOf(
                    Color(0xFF27211A).copy(alpha = safeOpacity),
                    Color(0xFF17130F).copy(alpha = safeOpacity)
                )
            )
            "Cyberpunk" -> Brush.linearGradient(
                listOf(
                    Color(0xFF090D16).copy(alpha = safeOpacity),
                    Color(0xFF111C2D).copy(alpha = safeOpacity)
                )
            )
            "Glass" -> Brush.linearGradient(
                listOf(
                    Color(0xFF1E293B).copy(alpha = safeOpacity * 0.72f),
                    Color(0xFF0F172A).copy(alpha = safeOpacity * 0.56f)
                )
            )
            "Neon" -> Brush.linearGradient(
                listOf(
                    Color(0xFF070B12).copy(alpha = safeOpacity),
                    Color(0xFF101829).copy(alpha = safeOpacity)
                )
            )
            "Island" -> Brush.linearGradient(
                listOf(
                    Color(0xFF050608).copy(alpha = safeOpacity),
                    Color(0xFF11141C).copy(alpha = safeOpacity)
                )
            )
            "Minimal" -> Brush.linearGradient(
                listOf(
                    Color.Black.copy(alpha = (safeOpacity * 0.28f)),
                    Color.Transparent
                )
            )
            "Ticker" -> Brush.linearGradient(
                listOf(
                    Color(0xFF0E121B).copy(alpha = safeOpacity * 0.92f),
                    Color(0xFF1A2233).copy(alpha = safeOpacity * 0.92f)
                )
            )
            "Spotify" -> Brush.linearGradient(
                listOf(
                    Color(0xFF1B2330).copy(alpha = safeOpacity),
                    Color(0xFF0D1118).copy(alpha = safeOpacity)
                )
            )
            else -> Brush.linearGradient(
                listOf(
                    Color(0xFF171C28).copy(alpha = safeOpacity),
                    Color(0xFF0E1118).copy(alpha = safeOpacity)
                )
            )
        }

        val borderStroke: BorderStroke? = when (style) {
            "TikTok LIVE" -> BorderStroke(
                if (compactLayout) 1.dp else 1.4.dp,
                Brush.linearGradient(listOf(rose, cyan))
            )
            "Neon" -> BorderStroke(if (compactLayout) 1.dp else 1.6.dp, accent.copy(alpha = 0.95f))
            "Cyberpunk" -> BorderStroke(if (compactLayout) 1.dp else 1.3.dp, Brush.linearGradient(listOf(cyan, accent)))
            "Glass" -> BorderStroke(1.dp, Color.White.copy(alpha = 0.34f))
            "Aurora" -> BorderStroke(1.dp, Color.White.copy(alpha = 0.28f))
            "Retro Cassette" -> BorderStroke(1.dp, accent.copy(alpha = 0.55f))
            "Minimal" -> null
            "Island" -> BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
            else -> BorderStroke(0.8.dp, accent.copy(alpha = 0.35f))
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(backgroundBrush, cardShape)
                .then(if (borderStroke != null) Modifier.border(borderStroke, cardShape) else Modifier)
        ) {
            // Cyberpunk corner HUD brackets
            if (style == "Cyberpunk") {
                Canvas(Modifier.fillMaxSize()) {
                    val b = if (compactLayout) 6.dp.toPx() else 12.dp.toPx()
                    val stroke = if (compactLayout) 1.5.dp.toPx() else 2.2.dp.toPx()
                    drawLine(cyan, Offset(2f, 2f), Offset(b, 2f), stroke)
                    drawLine(cyan, Offset(2f, 2f), Offset(2f, b), stroke)
                    drawLine(accent, Offset(size.width - b, size.height - 2f), Offset(size.width - 2f, size.height - 2f), stroke)
                    drawLine(accent, Offset(size.width - 2f, size.height - b), Offset(size.width - 2f, size.height - 2f), stroke)
                }
            }

            // Cover Only layout
            if (style == "Cover Only") {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Brush.linearGradient(listOf(accent, Color(0xFF1F2937)))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.MusicNote, null, tint = Color.White, modifier = Modifier.size(artSize * 0.65f))
                    }
                    if (showBadge) {
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .padding(if (compactLayout) 3.dp else 6.dp)
                                .size(if (compactLayout) 6.dp else 9.dp)
                                .background(if (isPlaying) Color(0xFF4AD991) else accent, CircleShape)
                                .border(1.dp, Color.Black, CircleShape)
                        )
                    }
                    if (showProgress) {
                        Box(
                            Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .height(3.dp)
                                .background(Color.Black.copy(alpha = 0.45f))
                        ) {
                            Box(Modifier.fillMaxWidth(progressFraction).fillMaxHeight().background(accent))
                        }
                    }
                }
                return@Box
            }

            // Ticker ultra-thin strip layout
            if (style == "Ticker") {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = if (compactLayout) 5.dp else 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (compactLayout) 4.dp else 7.dp)
                ) {
                    Box(
                        Modifier
                            .size(if (compactLayout) 18.dp else 26.dp)
                            .background(accent, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.MusicNote, null, tint = Color(0xFF0E1017), modifier = Modifier.size(if (compactLayout) 11.dp else 15.dp))
                    }
                    val stripText = buildString {
                        if (showTitle) append(displayTitle)
                        if (showArtist) {
                            if (isNotEmpty()) append("  •  ")
                            append(displayArtist)
                        }
                        if (showRequester && !compactMini) {
                            if (isNotEmpty()) append("  •  @viewer")
                        }
                    }.ifBlank { displayTitle }
                    Text(
                        stripText,
                        color = Color.White,
                        fontSize = if (compactLayout) 8.sp else 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (showEq && !compactMini) {
                        EqualizerBars(
                            phase = activePhase,
                            color = accent,
                            modifier = Modifier.width(22.dp).height(14.dp),
                            barCount = 4
                        )
                    }
                }
                return@Box
            }

            // Main horizontal layout (with custom art/decor per style)
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = if (compactLayout) 5.dp else 10.dp, vertical = if (compactLayout) 4.dp else 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (style == "Minimal") {
                    Box(
                        Modifier
                            .width(if (compactLayout) 2.5.dp else 3.5.dp)
                            .fillMaxHeight(0.76f)
                            .clip(RoundedCornerShape(4.dp))
                            .background(accent)
                    )
                    Spacer(Modifier.width(if (compactLayout) 5.dp else 9.dp))
                } else if (showCover) {
                    when (style) {
                        "Vinyl" -> {
                            VinylDiscView(
                                accent = accent,
                                rotationDeg = activeSpin,
                                modifier = Modifier.size(artSize)
                            )
                        }
                        "Retro Cassette" -> {
                            CassetteReelArt(
                                accent = accent,
                                rotationDeg = activeSpin,
                                modifier = Modifier.width(artSize * 1.18f).height(artSize * 0.80f)
                            )
                        }
                        else -> {
                            val artShape = if (style == "Island" || style == "TikTok LIVE") CircleShape else RoundedCornerShape(if (style == "Cyberpunk") 5.dp else 10.dp)
                            Box(
                                modifier = Modifier
                                    .size(artSize)
                                    .clip(artShape)
                                    .background(
                                        when (style) {
                                            "TikTok LIVE" -> Brush.linearGradient(listOf(rose, Color(0xFF1F2436), cyan))
                                            "Aurora" -> Brush.linearGradient(listOf(Color.White.copy(alpha = 0.28f), accent))
                                            else -> Brush.linearGradient(listOf(accent, Color(0xFF233247)))
                                        }
                                    )
                                    .then(
                                        if (style == "TikTok LIVE" || style == "Neon")
                                            Modifier.border(1.dp, Color.White.copy(alpha = 0.45f), artShape)
                                        else Modifier
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    if (style == "Waveform") Icons.Default.GraphicEq else Icons.Default.MusicNote,
                                    null,
                                    tint = Color.White,
                                    modifier = Modifier.size(artSize * 0.50f)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(if (compactLayout) 5.dp else 9.dp))
                }

                // Track info column
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.Center
                ) {
                    if (showBadge && !compactMini && style != "Compact") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                Modifier
                                    .size(5.dp)
                                    .background(
                                        when {
                                            style == "TikTok LIVE" -> rose
                                            isPlaying -> Color(0xFF4AD991)
                                            else -> accent
                                        },
                                        CircleShape
                                    )
                            )
                            Text(
                                when {
                                    style == "Retro Cassette" -> "SIDE A · STEREO"
                                    style == "Cyberpunk" -> "AUDIO_FEED // ON"
                                    style == "TikTok LIVE" -> "♪ ON AIR"
                                    isPlaying && english -> "PLAYING"
                                    isPlaying -> "DIPUTAR"
                                    english -> "NOW PLAYING"
                                    else -> "SEDANG DIPUTAR"
                                },
                                color = when {
                                    style == "Aurora" -> Color.White.copy(alpha = 0.92f)
                                    style == "TikTok LIVE" -> cyan
                                    isPlaying -> Color(0xFF4AD991)
                                    else -> accent
                                },
                                fontFamily = if (style == "Cyberpunk" || style == "Retro Cassette") GeozenMonoFont else FontFamily.Default,
                                fontSize = 6.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.7.sp,
                                maxLines = 1
                            )
                        }
                    }
                    if (showTitle) {
                        Text(
                            displayTitle,
                            color = Color.White,
                            fontSize = when {
                                compactLayout -> 8.5.sp
                                style == "Compact" -> 10.sp
                                style == "Island" -> 11.sp
                                else -> 12.sp
                            },
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (showArtist) {
                        Text(
                            displayArtist,
                            color = if (style == "Aurora") Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.72f),
                            fontSize = if (compactLayout) 6.5.sp else 8.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (showRequester && !compactMini) {
                        Text(
                            if (english) "Req: @viewer" else "Req: @viewer",
                            color = if (style == "Aurora") Color.White.copy(alpha = 0.92f) else accent.copy(alpha = 0.95f),
                            fontSize = 7.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val requestQueueSummary = queueTitles.filter { it.isNotBlank() }.take(3).joinToString("  •  ")
                    if (showQueuePreview && !compactMini && requestQueueSummary.isNotBlank()) {
                        Text(
                            (if (english) "NEXT" else "BERIKUT") + " · " + requestQueueSummary,
                            color = if (style == "Aurora") Color.White.copy(alpha = 0.82f) else accent.copy(alpha = 0.92f),
                            fontSize = if (compactLayout) 5.5.sp else 7.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (showProgress) {
                        Spacer(Modifier.height(if (compactLayout) 3.dp else 4.dp))
                        if (style == "Cyberpunk") {
                            SegmentedProgressBar(
                                fraction = progressFraction,
                                activeColor = accent,
                                modifier = Modifier.fillMaxWidth().height(if (compactLayout) 2.5.dp else 3.5.dp)
                            )
                        } else {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(if (compactLayout) 2.dp else 3.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color.White.copy(alpha = 0.20f))
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth(progressFraction)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(
                                            when (style) {
                                                "TikTok LIVE" -> Brush.horizontalGradient(listOf(rose, cyan))
                                                "Aurora" -> Brush.horizontalGradient(listOf(Color.White, cyan))
                                                else -> Brush.horizontalGradient(listOf(accent, accent))
                                            }
                                        )
                                )
                            }
                        }
                        if (showTime && !compactMini) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(formatClockMs(positionMs), color = Color.White.copy(alpha = 0.65f), fontFamily = GeozenMonoFont, fontSize = 6.5.sp)
                                Text(formatClockMs(durationMs), color = Color.White.copy(alpha = 0.65f), fontFamily = GeozenMonoFont, fontSize = 6.5.sp)
                            }
                        }
                    }
                }

                // Right-side visual flair: Equalizer bars or TikTok mini spinning disc
                if (style == "TikTok LIVE" && !compactMini) {
                    Spacer(Modifier.width(7.dp))
                    VinylDiscView(
                        accent = rose,
                        rotationDeg = activeSpin,
                        modifier = Modifier.size((artSize * 0.62f).coerceAtLeast(22.dp))
                    )
                } else if (showEq && style in listOf("Waveform", "Island", "Neon", "Cyberpunk", "Spotify", "Apple Glow", "Aurora")) {
                    Spacer(Modifier.width(if (compactLayout) 3.dp else 7.dp))
                    EqualizerBars(
                        phase = activePhase,
                        color = when (style) {
                            "Aurora" -> Color.White
                            "Cyberpunk" -> cyan
                            else -> accent
                        },
                        modifier = Modifier
                            .width(if (compactLayout) 12.dp else 22.dp)
                            .height(if (compactLayout) 12.dp else 22.dp),
                        barCount = if (style == "Waveform") 5 else 4
                    )
                }
            }
        }
    }
}

@Composable
private fun VinylDiscView(accent: Color, rotationDeg: Float, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val radius = size.minDimension / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        rotate(rotationDeg, pivot = center) {
            drawCircle(Color(0xFF0E1015), radius, center)
            drawCircle(Color.White.copy(alpha = 0.14f), radius * 0.88f, center, style = Stroke(1.dp.toPx()))
            drawCircle(Color.White.copy(alpha = 0.10f), radius * 0.72f, center, style = Stroke(0.8.dp.toPx()))
            drawCircle(Color.White.copy(alpha = 0.10f), radius * 0.56f, center, style = Stroke(0.8.dp.toPx()))
            // Specular highlight arc
            drawArc(
                color = Color.White.copy(alpha = 0.25f),
                startAngle = -55f,
                sweepAngle = 38f,
                useCenter = false,
                topLeft = Offset(center.x - radius * 0.8f, center.y - radius * 0.8f),
                size = Size(radius * 1.6f, radius * 1.6f),
                style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round)
            )
            // Center label
            drawCircle(accent, radius * 0.36f, center)
            drawCircle(Color(0xFF0E1015), radius * 0.10f, center)
        }
    }
}

@Composable
private fun CassetteReelArt(accent: Color, rotationDeg: Float, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        drawRoundRect(
            color = Color(0xFF1A1612),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
        )
        drawRoundRect(
            color = accent.copy(alpha = 0.65f),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
            style = Stroke(1.dp.toPx())
        )
        val reelY = size.height * 0.52f
        val reelRadius = minOf(size.width * 0.18f, size.height * 0.28f)
        listOf(size.width * 0.30f, size.width * 0.70f).forEach { rx ->
            val center = Offset(rx, reelY)
            rotate(rotationDeg, pivot = center) {
                drawCircle(Color(0xFF332920), reelRadius, center)
                drawCircle(accent, reelRadius * 0.52f, center, style = Stroke(1.2.dp.toPx()))
                drawLine(Color.White.copy(alpha = 0.8f), Offset(rx - reelRadius * 0.6f, reelY), Offset(rx + reelRadius * 0.6f, reelY), 1.dp.toPx())
                drawLine(Color.White.copy(alpha = 0.8f), Offset(rx, reelY - reelRadius * 0.6f), Offset(rx, reelY + reelRadius * 0.6f), 1.dp.toPx())
            }
        }
    }
}

@Composable
private fun EqualizerBars(phase: Float, color: Color, modifier: Modifier = Modifier, barCount: Int = 4) {
    Canvas(modifier = modifier) {
        val gap = size.width * 0.12f
        val barWidth = ((size.width - gap * (barCount - 1)) / barCount).coerceAtLeast(1.5f)
        for (i in 0 until barCount) {
            val wave = abs(sin(phase + i * 0.9f)).toFloat()
            val barHeight = (size.height * (0.28f + 0.72f * wave)).coerceAtLeast(barWidth)
            val left = i * (barWidth + gap)
            drawRoundRect(
                color = color,
                topLeft = Offset(left, size.height - barHeight),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
private fun SegmentedProgressBar(fraction: Float, activeColor: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val segments = 12
        val gap = 2.dp.toPx()
        val segW = (size.width - gap * (segments - 1)) / segments
        val lit = (fraction * segments).toInt().coerceIn(0, segments)
        for (i in 0 until segments) {
            drawRect(
                color = if (i < lit) activeColor else Color.White.copy(alpha = 0.16f),
                topLeft = Offset(i * (segW + gap), 0f),
                size = Size(segW, size.height)
            )
        }
    }
}
