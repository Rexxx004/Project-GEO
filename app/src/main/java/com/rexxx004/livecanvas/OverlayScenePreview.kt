package com.geozen.live

import android.graphics.Bitmap
import android.net.Uri
import android.widget.ImageView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.geozen.live.ui.components.GeozenMusicWidgetPreview
import com.geozen.live.ui.theme.GeozenMonoFont

/**
 * Shared live-fidelity Compose scene preview renderer.
 *
 * Used identically by:
 * - Home Output Preview & Fullscreen Preview Dialog
 * - Editor Preset Selection Cards (compact = true)
 *
 * Renders every installed overlay layer at its exact normalized coordinates,
 * aspect ratio, scale, rotation, opacity, colors, gradients, borders, font,
 * music widget style, image URI, and live Screen Capture bitmap.
 */
@Composable
fun GeozenScenePreview(
    layers: List<OverlayPreviewItem>,
    canvasWidthPx: Int,
    canvasHeightPx: Int,
    accentColor: Color,
    captureBitmap: Bitmap?,
    captureReady: Boolean,
    english: Boolean,
    testEvent: String = "",
    liveMusicTitle: String = "",
    liveMusicArtist: String = "",
    liveMusicPlaying: Boolean = false,
    liveMusicPositionMs: Long = 0L,
    liveMusicDurationMs: Long = 0L,
    liveMusicQueueTitles: List<String> = emptyList(),
    compact: Boolean = false,
    showEmptyLabel: Boolean = false,
    modifier: Modifier = Modifier
) {
    val visibleLayers = layers.filter {
        it.visible || it.type == "Screen Capture" || it.type == "Game Capture"
    }
    // Render capture sources underneath regular overlays (matching OverlayCanvasRenderer Z-order)
    val orderedLayers =
        visibleLayers.filter { it.type == "Screen Capture" || it.type == "Game Capture" } +
            visibleLayers.filterNot { it.type == "Screen Capture" || it.type == "Game Capture" }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .background(Color(0xFF0E141E))
    ) {
        val cw = maxWidth
        val ch = maxHeight
        // Scale factor comparing this preview box to a reference ~360dp phone canvas width
        val refScale = (cw.value / 360f).coerceIn(0.16f, 2.2f)
        val hasCaptureLayer = orderedLayers.any { it.type == "Screen Capture" || it.type == "Game Capture" }

        // Subtle studio backdrop grid only when there's no live capture feed filling it
        if (!hasCaptureLayer || captureBitmap == null) {
            Canvas(Modifier.fillMaxSize()) {
                val step = if (compact) 18.dp.toPx() else 28.dp.toPx()
                val line = Color.White.copy(alpha = 0.04f)
                var x = step
                while (x < size.width) {
                    drawLine(line, Offset(x, 0f), Offset(x, size.height), 0.75f)
                    x += step
                }
                var y = step
                while (y < size.height) {
                    drawLine(line, Offset(0f, y), Offset(size.width, y), 0.75f)
                    y += step
                }
            }
        }

        if (orderedLayers.isEmpty() && showEmptyLabel) {
            Text(
                text = if (english) "EMPTY" else "KOSONG",
                color = Color.White.copy(alpha = 0.45f),
                fontFamily = GeozenMonoFont,
                fontSize = if (compact) 8.sp else 11.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        orderedLayers.forEach { layer ->
            val layerScale = layer.scale.coerceIn(0.1f, 4f)
            val visibleWidth = layer.width.coerceIn(0.03f, 1f) * layerScale
            val visibleHeight = layer.height.coerceIn(0.02f, 1f) * layerScale
            val lw = (cw * visibleWidth).coerceAtLeast(if (compact) 6.dp else 12.dp)
            val lh = (ch * visibleHeight).coerceAtLeast(if (compact) 4.dp else 10.dp)
            val lx = cw * layer.x.coerceIn(0f, (1f - visibleWidth).coerceAtLeast(0f))
            val ly = ch * layer.y.coerceIn(0f, (1f - visibleHeight).coerceAtLeast(0f))
            val shapeRadius = when (layer.type) {
                "Image / Logo", "Shape / Panel" -> (layer.cornerRadius.coerceIn(0f, 64f) * refScale).dp
                else -> (5f * refScale).coerceAtLeast(2f).dp
            }
            val layerShape = RoundedCornerShape(shapeRadius)
            val borderModifier = if (
                layer.type in listOf("Image / Logo", "Shape / Panel") && layer.borderWidth > 0f
            ) {
                val stroke = (layer.borderWidth.coerceIn(0f, 12f) * refScale).coerceAtLeast(0.5f).dp
                val borderCol = parseSceneColor(layer.borderColor, accentColor)
                Modifier.border(stroke, borderCol, layerShape)
            } else {
                Modifier
            }

            Box(
                modifier = Modifier
                    .offset(x = lx, y = ly)
                    .width(lw)
                    .height(lh)
                    .graphicsLayer {
                        rotationZ = layer.rotation
                        alpha = layer.opacity.coerceIn(0f, 1f)
                    }
                    .clip(layerShape)
                    .then(borderModifier)
            ) {
                when (layer.type) {
                    "Screen Capture", "Game Capture" -> {
                        ScreenCaptureSceneFrame(
                            showPreview = layer.showCapturePreview,
                            captureBitmap = captureBitmap,
                            captureReady = captureReady,
                            fit = layer.imageFit.equals("Fit", true),
                            accentColor = accentColor,
                            english = english,
                            compact = compact
                        )
                    }

                    "Shape / Panel" -> {
                        val start = parseSceneColor(layer.backgroundColor, Color(0xFF101827))
                        val end = if (layer.imageFit == "Gradient") {
                            parseSceneColor(layer.gradientEndColor, start)
                        } else {
                            start
                        }
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(Brush.linearGradient(listOf(start, end)), layerShape)
                        )
                    }

                    "Text" -> {
                        val content = layer.detail.ifBlank { if (english) "Your text" else "Teks" }
                        val textColor = parseSceneColor(layer.textColor, Color.White)
                        val scaledSp = (layer.textSize.coerceIn(8f, 96f) * refScale).coerceIn(if (compact) 4.5f else 6f, 42f)
                        val align = when (layer.textAlignment) {
                            "Tengah" -> TextAlign.Center
                            "Kanan" -> TextAlign.End
                            else -> TextAlign.Start
                        }
                        val family = sceneFontFamily(layer.fontFamily)
                        Box(
                            Modifier
                                .fillMaxSize()
                                .padding(horizontal = (6f * refScale).dp, vertical = (3f * refScale).dp),
                            contentAlignment = when (layer.textAlignment) {
                                "Tengah" -> Alignment.Center
                                "Kanan" -> Alignment.CenterEnd
                                else -> Alignment.CenterStart
                            }
                        ) {
                            Text(
                                text = content,
                                color = textColor,
                                fontSize = scaledSp.sp,
                                lineHeight = (scaledSp * 1.18f).sp,
                                fontWeight = if (layer.textBold) FontWeight.Bold else FontWeight.Normal,
                                fontFamily = family,
                                textAlign = align,
                                maxLines = if (compact) 2 else 6,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    "Running Text" -> {
                        val joined = layer.detail
                            .lineSequence()
                            .map { it.trim() }
                            .filter { it.isNotBlank() }
                            .joinToString(layer.marqueeSeparator.ifBlank { " • " })
                            .ifBlank { "LIVE • RUNNING TEXT" }
                        val textColor = parseSceneColor(layer.textColor, Color.White)
                        val scaledSp = (layer.textSize.coerceIn(8f, 96f) * refScale).coerceIn(if (compact) 4.5f else 6f, 36f)
                        val family = sceneFontFamily(layer.fontFamily)
                        if (compact) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.28f))
                                    .padding(horizontal = 3.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Text(
                                    text = joined,
                                    color = textColor,
                                    fontSize = scaledSp.sp,
                                    fontWeight = if (layer.textBold) FontWeight.Bold else FontWeight.Normal,
                                    fontFamily = family,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            SceneRunningText(
                                text = joined,
                                textColor = textColor,
                                fontSizeSp = scaledSp,
                                speed = layer.scrollSpeed,
                                direction = layer.scrollDirection,
                                bold = layer.textBold,
                                family = family
                            )
                        }
                    }

                    "Music Widget", "Song Request" -> {
                        GeozenMusicWidgetPreview(
                            title = liveMusicTitle.ifBlank { layer.detail },
                            artist = liveMusicArtist,
                            style = layer.musicStyle,
                            accentHex = layer.musicAccentColor,
                            showCover = layer.musicShowCover,
                            showTitle = layer.musicShowTitle,
                            showArtist = layer.musicShowArtist,
                            showRequester = layer.musicShowRequester,
                            showProgress = layer.musicShowProgress,
                            showBadge = layer.musicShowBadge,
                            showTime = layer.musicShowTime,
                            showEq = layer.musicShowEq,
                            bgOpacity = layer.musicBgOpacity,
                            cornerRadiusDp = (layer.musicCornerRadius * refScale).coerceIn(2f, 24f),
                            isPlaying = liveMusicPlaying,
                            positionMs = if (liveMusicDurationMs > 0L) liveMusicPositionMs else 84_000L,
                            durationMs = if (liveMusicDurationMs > 0L) liveMusicDurationMs else 225_000L,
                            queueTitles = liveMusicQueueTitles,
                            showQueuePreview = layer.type == "Song Request",
                            english = english,
                            compactMini = compact,
                            adaptiveCompact = !compact && (lh < 64.dp || lw < 140.dp)
                        )
                    }

                    "Image / Logo" -> {
                        if (layer.detail.startsWith("content://")) {
                            AndroidView(
                                factory = { ctx ->
                                    OverlayImageView(ctx).apply {
                                        load(Uri.parse(layer.detail))
                                        applyChromaKeyEffect(this, layer.chromaKeyEnabled, layer.chromaKeyColor, layer.chromaKeyThreshold, layer.chromaKeySoftness)
                                        scaleType = when (layer.imageFit) {
                                            "Fill", "Crop" -> ImageView.ScaleType.CENTER_CROP
                                            else -> ImageView.ScaleType.FIT_CENTER
                                        }
                                    }
                                },
                                update = { view ->
                                    view.load(Uri.parse(layer.detail))
                                    applyChromaKeyEffect(view, layer.chromaKeyEnabled, layer.chromaKeyColor, layer.chromaKeyThreshold, layer.chromaKeySoftness)
                                    view.scaleType = when (layer.imageFit) {
                                        "Fill", "Crop" -> ImageView.ScaleType.CENTER_CROP
                                        else -> ImageView.ScaleType.FIT_CENTER
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .background(Color(0xAA131A26))
                                    .border(0.75.dp, Color.White.copy(alpha = 0.14f), layerShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "IMG",
                                    color = accentColor.copy(alpha = 0.85f),
                                    fontFamily = GeozenMonoFont,
                                    fontSize = (9f * refScale).coerceAtLeast(5f).sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    "LIVE Alert" -> {
                        val hasSim = testEvent.isNotBlank() && testEvent != "Belum ada event uji."
                        val message = when {
                            hasSim -> testEvent
                            else -> layer.alertMessageTemplate
                                .replace("{username}", "Viewer")
                                .replace("{event}", if (layer.eventGift) "Gift" else "Follow")
                                .replace("{gift}", "Rose")
                                .replace("{coins}", "1")
                                .replace("{comment}", "Halo!")
                                .replace("{count}", "5")
                                .replace("{question}", "Mabar?")
                                .replace("{goal}", "Target")
                        }
                        if (compact) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color(0xD8121924), layerShape)
                                    .border(0.6.dp, accentColor.copy(alpha = 0.45f), layerShape)
                                    .padding(horizontal = 3.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    Icons.Default.Notifications,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size((10f * refScale).coerceIn(5f, 11f).dp)
                                )
                                Text(
                                    text = message,
                                    color = Color.White,
                                    fontSize = (8f * refScale).coerceIn(4.5f, 9f).sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else if (hasSim) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color(0xD8111822), layerShape)
                                    .border(0.8.dp, accentColor.copy(alpha = 0.5f), layerShape)
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Default.Notifications,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size((16f * refScale).coerceIn(10f, 18f).dp)
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = "LIVE ALERT",
                                        color = accentColor,
                                        fontFamily = GeozenMonoFont,
                                        fontSize = (7.5f * refScale).coerceIn(5.5f, 8.5f).sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = message,
                                        color = Color.White,
                                        fontSize = (11f * refScale).coerceIn(7f, 13f).sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        } else {
                            // Subtle dashed/hairline alert slot marker on Home preview so the user sees its installed placement
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color(0x88111822), layerShape)
                                    .border(0.75.dp, accentColor.copy(alpha = 0.35f), layerShape)
                                    .padding(horizontal = 6.dp, vertical = 3.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Notifications,
                                        contentDescription = null,
                                        tint = accentColor.copy(alpha = 0.78f),
                                        modifier = Modifier.size((12f * refScale).coerceIn(8f, 14f).dp)
                                    )
                                    Text(
                                        text = message,
                                        color = Color.White.copy(alpha = 0.78f),
                                        fontSize = (9f * refScale).coerceIn(6f, 11f).sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    "Browser Source" -> {
                        val host = runCatching { Uri.parse(layer.detail).host }.getOrNull().orEmpty()
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(
                                    if (layer.webTransparentBackground) Color(0x55121B28) else Color(0xE6121B28),
                                    layerShape
                                )
                                .border(0.7.dp, Color(0xFF60A5FA).copy(alpha = 0.48f), layerShape)
                                .padding(horizontal = (6f * refScale).dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    Icons.Default.Language,
                                    contentDescription = null,
                                    tint = Color(0xFF60A5FA),
                                    modifier = Modifier.size((12f * refScale).coerceIn(6f, 14f).dp)
                                )
                                Text(
                                    text = host.ifBlank { "WEB" },
                                    color = Color.White.copy(alpha = 0.88f),
                                    fontFamily = GeozenMonoFont,
                                    fontSize = (8.5f * refScale).coerceIn(4.5f, 10f).sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    "Camera" -> {
                        val rear = layer.detail.equals("back", true) || layer.detail.equals("rear", true)
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(Color(0xD9101824), layerShape)
                                .border(0.7.dp, Color(0xFF34D399).copy(alpha = 0.55f), layerShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    Icons.Default.Videocam,
                                    contentDescription = null,
                                    tint = Color(0xFF34D399),
                                    modifier = Modifier.size((16f * refScale).coerceIn(8f, 18f).dp)
                                )
                                if (!compact) {
                                    Text(
                                        text = if (rear) "CAM REAR" else "CAM FRONT",
                                        color = Color.White.copy(alpha = 0.85f),
                                        fontFamily = GeozenMonoFont,
                                        fontSize = (7.5f * refScale).coerceIn(5.5f, 9f).sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(Color(0xAA17202D), layerShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = layer.type.uppercase(),
                                color = Color.White.copy(alpha = 0.8f),
                                fontSize = (7.5f * refScale).coerceIn(4.5f, 9f).sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ScreenCaptureSceneFrame(
    showPreview: Boolean,
    captureBitmap: Bitmap?,
    captureReady: Boolean,
    fit: Boolean = false,
    accentColor: Color,
    english: Boolean,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0A0F17)),
        contentAlignment = Alignment.Center
    ) {
        when {
            !showPreview -> {
                // User explicitly toggled off screen capture preview
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = Color.White.copy(alpha = 0.06f)
                    drawLine(stroke, Offset(0f, 0f), Offset(size.width, size.height), 1f)
                    drawLine(stroke, Offset(size.width, 0f), Offset(0f, size.height), 1f)
                    drawRoundRect(
                        color = accentColor.copy(alpha = 0.25f),
                        topLeft = Offset(1f, 1f),
                        size = Size((size.width - 2f).coerceAtLeast(1f), (size.height - 2f).coerceAtLeast(1f)),
                        cornerRadius = CornerRadius(4.dp.toPx()),
                        style = Stroke(1.dp.toPx())
                    )
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (compact) 1.dp else 3.dp),
                    modifier = Modifier.padding(4.dp)
                ) {
                    Icon(
                        Icons.Default.VisibilityOff,
                        contentDescription = if (english) "Preview hidden" else "Preview disembunyikan",
                        tint = Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.size(if (compact) 11.dp else 20.dp)
                    )
                    if (!compact) {
                        Text(
                            text = if (english) "PREVIEW HIDDEN" else "PREVIEW DISEMBUNYIKAN",
                            color = Color.White.copy(alpha = 0.72f),
                            fontFamily = GeozenMonoFont,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        Text(
                            text = if (english) "Turn on in Screen Capture settings" else "Aktifkan di pengaturan Screen Capture",
                            color = Color.White.copy(alpha = 0.45f),
                            fontSize = 7.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            captureBitmap != null && !captureBitmap.isRecycled -> {
                // Real live screen feed captured via active MediaProjection session
                Image(
                    bitmap = captureBitmap.asImageBitmap(),
                    contentDescription = if (english) "Live screen capture preview" else "Preview tangkapan layar langsung",
                    contentScale = if (fit) ContentScale.Fit else ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                if (!compact) {
                    Surface(
                        color = Color(0xBB090D14),
                        shape = RoundedCornerShape(5.dp),
                        border = BorderStroke(0.75.dp, Color(0xFF4AD991).copy(alpha = 0.6f)),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF4AD991))
                            )
                            Text(
                                text = if (english) "LIVE SCREEN" else "LAYAR ASLI",
                                color = Color.White,
                                fontFamily = GeozenMonoFont,
                                fontSize = 6.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            else -> {
                // Clean honest waiting state when no active MediaProjection session is running yet
                Canvas(Modifier.fillMaxSize()) {
                    val line = accentColor.copy(alpha = 0.10f)
                    for (i in 1..3) {
                        val x = size.width * i / 4f
                        drawLine(line, Offset(x, 0f), Offset(x, size.height), 0.8f)
                    }
                    for (i in 1..2) {
                        val y = size.height * i / 3f
                        drawLine(line, Offset(0f, y), Offset(size.width, y), 0.8f)
                    }
                    drawRoundRect(
                        color = accentColor.copy(alpha = 0.35f),
                        topLeft = Offset(1f, 1f),
                        size = Size((size.width - 2f).coerceAtLeast(1f), (size.height - 2f).coerceAtLeast(1f)),
                        cornerRadius = CornerRadius(4.dp.toPx()),
                        style = Stroke(1.dp.toPx())
                    )
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (compact) 1.dp else 3.dp),
                    modifier = Modifier.padding(horizontal = 6.dp)
                ) {
                    Icon(
                        Icons.Default.ScreenShare,
                        contentDescription = null,
                        tint = if (captureReady) Color(0xFF4AD991) else accentColor.copy(alpha = 0.85f),
                        modifier = Modifier.size(if (compact) 11.dp else 20.dp)
                    )
                    if (!compact) {
                        Text(
                            text = if (captureReady) {
                                if (english) "CAPTURE READY" else "CAPTURE SIAP"
                            } else {
                                if (english) "SCREEN CAPTURE" else "CAPTURE LAYAR"
                            },
                            color = Color.White.copy(alpha = 0.9f),
                            fontFamily = GeozenMonoFont,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        Text(
                            text = if (captureReady) {
                                if (english) "Live feed shows during LIVE / Record" else "Tampilan langsung muncul saat LIVE / Rekam"
                            } else {
                                if (english) "Grant capture permission to mirror screen" else "Berikan izin capture untuk menampilkan layar"
                            },
                            color = Color.White.copy(alpha = 0.56f),
                            fontSize = 7.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SceneRunningText(
    text: String,
    textColor: Color,
    fontSizeSp: Float,
    speed: Float,
    direction: String,
    bold: Boolean,
    family: FontFamily
) {
    BoxWithConstraints(
        Modifier.fillMaxSize().clipToBounds(),
        contentAlignment = if (direction.contains("atas", true) || direction.contains("bawah", true)) {
            Alignment.TopCenter
        } else {
            Alignment.CenterStart
        }
    ) {
        val density = LocalDensity.current.density
        val vw = with(LocalDensity.current) { maxWidth.toPx() }
        val vh = with(LocalDensity.current) { maxHeight.toPx() }
        val vertical = direction.contains("atas", true) || direction.contains("bawah", true)
        val estW = text.length.coerceAtLeast(1) * fontSizeSp * density * 0.58f
        val estH = fontSizeSp * density * 1.35f
        val travel = if (vertical) vh + estH else vw + estW
        val duration = (travel / (speed.coerceIn(1f, 100f) * density).coerceAtLeast(1f) * 1000f)
            .toInt().coerceIn(2200, 60000)
        val transition = rememberInfiniteTransition(label = "sceneRunningText")
        val progress by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(durationMillis = duration, easing = LinearEasing)),
            label = "sceneRunningOffset"
        )
        Text(
            text = text,
            color = textColor,
            fontSize = fontSizeSp.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            fontFamily = family,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            modifier = Modifier
                .wrapContentWidth(unbounded = true)
                .wrapContentHeight()
                .graphicsLayer {
                    when {
                        direction.equals("Diam", true) -> {
                            translationX = 0f; translationY = 0f
                        }
                        direction.equals("Kanan ke kiri", true) -> {
                            translationX = vw - (vw + size.width) * progress
                        }
                        direction.equals("Kiri ke kanan", true) -> {
                            translationX = -size.width + (vw + size.width) * progress
                        }
                        direction.equals("Bawah ke atas", true) -> {
                            translationY = vh - (vh + size.height) * progress
                        }
                        else -> {
                            translationY = -size.height + (vh + size.height) * progress
                        }
                    }
                }
        )
    }
}

private fun sceneFontFamily(name: String): FontFamily = when (name) {
    "Serif" -> FontFamily.Serif
    "Monospace" -> FontFamily.Monospace
    "Sans Serif" -> FontFamily.SansSerif
    else -> FontFamily.Default
}

private fun parseSceneColor(hex: String, fallback: Color): Color =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(fallback)
