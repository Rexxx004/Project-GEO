package com.geozen.live

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.QuestionAnswer
import androidx.compose.material.icons.filled.Redo
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.geozen.live.ui.theme.GeozenDisplayFont
import com.geozen.live.ui.theme.GeozenMonoFont
import java.util.Locale
import kotlin.math.roundToInt

/** Visual category accent per overlay element type for instant scanning. */
internal fun studioAccentForType(type: String, fallback: Color): Color = when (type) {
    "Screen Capture", "Game Capture" -> Color(0xFF25F4EE)
    "Camera" -> Color(0xFF4AD991)
    "Browser Source" -> Color(0xFF60A5FA)
    "Image / Logo" -> Color(0xFFF59E0B)
    "Text" -> Color(0xFFE0B15A)
    "Running Text" -> Color(0xFFFB923C)
    "LIVE Alert" -> Color(0xFFFE2C55)
    "Music Widget" -> Color(0xFFC084FC)
    "Song Request" -> Color(0xFFE0B15A)
    "Shape / Panel" -> Color(0xFF38BDF8)
    else -> fallback
}

internal fun studioIconForType(type: String): ImageVector = when (type) {
    "Screen Capture", "Game Capture" -> Icons.Default.PhoneAndroid
    "Camera" -> Icons.Default.Videocam
    "Browser Source" -> Icons.Default.Language
    "Image / Logo" -> Icons.Default.Image
    "Text", "Running Text" -> Icons.Default.TextFields
    "LIVE Alert" -> Icons.Default.Notifications
    "Music Widget", "Song Request" -> Icons.Default.MusicNote
    "Shape / Panel" -> Icons.Default.CropSquare
    else -> Icons.Default.Layers
}

private fun parseStudioColor(hex: String, fallback: Color): Color =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(fallback)

/**
 * Sleek single-tier top command bar replacing the old cluttered 2-row scrolling bar.
 */
@Composable
internal fun StudioEditorTopBar(
    presetName: String,
    width: Int,
    height: Int,
    canUndo: Boolean,
    canRedo: Boolean,
    showSafeGuides: Boolean,
    panelColor: Color,
    textColor: Color,
    mutedColor: Color,
    accentColor: Color,
    onBack: () -> Unit,
    onOpenSize: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleGrid: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = panelColor.copy(alpha = 0.94f),
        shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp),
        border = BorderStroke(1.dp, textColor.copy(alpha = 0.08f)),
        shadowElevation = 10.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("editor_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Kembali", tint = textColor, modifier = Modifier.size(21.dp))
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenSize)
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            ) {
                Text(
                    presetName.ifBlank { "Overlay" },
                    fontFamily = GeozenDisplayFont,
                    color = textColor,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Default.AspectRatio, null, tint = accentColor, modifier = Modifier.size(11.dp))
                    Text(
                        "${width}×${height}",
                        fontFamily = GeozenMonoFont,
                        color = accentColor,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
            IconButton(onClick = onUndo, enabled = canUndo) {
                Icon(
                    Icons.Default.Undo,
                    "Undo",
                    tint = if (canUndo) textColor else mutedColor.copy(alpha = 0.35f),
                    modifier = Modifier.size(19.dp)
                )
            }
            IconButton(onClick = onRedo, enabled = canRedo) {
                Icon(
                    Icons.Default.Redo,
                    "Redo",
                    tint = if (canRedo) textColor else mutedColor.copy(alpha = 0.35f),
                    modifier = Modifier.size(19.dp)
                )
            }
            IconButton(onClick = onToggleGrid) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (showSafeGuides) accentColor.copy(alpha = 0.2f) else Color.Transparent)
                        .border(
                            1.dp,
                            if (showSafeGuides) accentColor.copy(alpha = 0.6f) else Color.Transparent,
                            RoundedCornerShape(9.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.GridOn,
                        "Grid",
                        tint = if (showSafeGuides) accentColor else mutedColor,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
            Button(
                onClick = onSave,
                shape = RoundedCornerShape(11.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accentColor,
                    contentColor = Color(0xFF14110B)
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .padding(end = 4.dp)
                    .heightIn(min = 38.dp)
                    .testTag("editor_save_button")
            ) {
                Icon(Icons.Default.Save, null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("SIMPAN", fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/**
 * Floating contextual action pill shown right below the top bar when a layer is selected on canvas.
 */
@Composable
internal fun StudioSelectedQuickBar(
    layerType: String,
    xPercent: Int,
    yPercent: Int,
    isLocked: Boolean,
    isCapture: Boolean,
    panelColor: Color,
    textColor: Color,
    mutedColor: Color,
    accentColor: Color,
    onCenter: () -> Unit,
    onSettings: () -> Unit,
    onDuplicate: () -> Unit,
    onToggleLock: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val typeColor = studioAccentForType(layerType, accentColor)
    Surface(
        color = panelColor.copy(alpha = 0.94f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, typeColor.copy(alpha = 0.42f)),
        shadowElevation = 8.dp,
        modifier = modifier.padding(horizontal = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Box(
                Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(typeColor.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(studioIconForType(layerType), null, tint = typeColor, modifier = Modifier.size(14.dp))
            }
            Spacer(Modifier.width(5.dp))
            Column(Modifier.padding(end = 4.dp)) {
                Text(
                    if (layerType == "Browser Source") "Web Source" else layerType,
                    color = textColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    "X $xPercent% · Y $yPercent%",
                    fontFamily = GeozenMonoFont,
                    color = mutedColor,
                    fontSize = 8.sp
                )
            }
            QuickPillIcon(Icons.Default.Tune, "Atur", accentColor, onSettings)
            QuickPillIcon(Icons.Default.CenterFocusStrong, "Tengah", textColor, onCenter, enabled = !isLocked)
            QuickPillIcon(Icons.Default.ContentCopy, "Duplikat", textColor, onDuplicate, enabled = !isLocked && !isCapture)
            QuickPillIcon(
                if (isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                "Kunci",
                if (isLocked) accentColor else mutedColor,
                onToggleLock
            )
            QuickPillIcon(Icons.Default.Delete, "Hapus", Color(0xFFFF6B73), onDelete, enabled = !isLocked && !isCapture)
        }
    }
}

@Composable
private fun QuickPillIcon(
    icon: ImageVector,
    description: String,
    tint: Color,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    IconButton(
        onClick = onClick,
        enabled = enabled
    ) {
        Icon(
            icon,
            contentDescription = description,
            tint = if (enabled) tint else tint.copy(alpha = 0.30f),
            modifier = Modifier.size(17.dp)
        )
    }
}

/**
 * Sleek bottom studio toolbar (respecting system navigation bar insets).
 */
@Composable
internal fun StudioBottomToolbar(
    activeTab: String,
    layerCount: Int,
    hasSelection: Boolean,
    english: Boolean,
    panelColor: Color,
    textColor: Color,
    mutedColor: Color,
    accentColor: Color,
    onSelectTab: (String) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = panelColor.copy(alpha = 0.96f),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, textColor.copy(alpha = 0.10f)),
        shadowElevation = 12.dp,
        modifier = modifier
            .navigationBarsPadding()
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ToolbarDockItem(
                label = "Canvas",
                icon = Icons.Default.CenterFocusStrong,
                selected = activeTab == "Canvas",
                textColor = textColor,
                mutedColor = mutedColor,
                accentColor = accentColor,
                modifier = Modifier.weight(1f)
            ) { onSelectTab("Canvas") }

            ToolbarDockItem(
                label = if (english) "Layers ($layerCount)" else "Layer ($layerCount)",
                icon = Icons.Default.Layers,
                selected = activeTab == "Layers",
                textColor = textColor,
                mutedColor = mutedColor,
                accentColor = accentColor,
                modifier = Modifier.weight(1f)
            ) { onSelectTab("Layers") }

            ToolbarDockItem(
                label = if (english) "Edit" else "Atur",
                icon = Icons.Default.Tune,
                selected = activeTab == "Settings",
                badgeDot = hasSelection && activeTab != "Settings",
                textColor = textColor,
                mutedColor = mutedColor,
                accentColor = accentColor,
                modifier = Modifier.weight(1f)
            ) { onSelectTab("Settings") }

            Button(
                onClick = onAdd,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accentColor,
                    contentColor = Color(0xFF14110B)
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("editor_add_element_button")
            ) {
                Icon(Icons.Default.Add, if (english) "Add element" else "Tambah elemen", modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(3.dp))
                Text(if (english) "Add" else "Tambah", fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ToolbarDockItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    textColor: Color,
    mutedColor: Color,
    accentColor: Color,
    modifier: Modifier = Modifier,
    badgeDot: Boolean = false,
    onClick: () -> Unit
) {
    val bgColor by animateColorAsState(
        if (selected) accentColor.copy(alpha = 0.16f) else Color.Transparent,
        label = "dockBg"
    )
    val contentTint = if (selected) accentColor else mutedColor
    Surface(
        color = bgColor,
        shape = RoundedCornerShape(14.dp),
        border = if (selected) BorderStroke(1.dp, accentColor.copy(alpha = 0.38f)) else null,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box {
                Icon(icon, label, tint = contentTint, modifier = Modifier.size(18.dp))
                if (badgeDot) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(accentColor)
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                label,
                color = if (selected) accentColor else textColor.copy(alpha = 0.78f),
                fontSize = 9.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Categorized 2-column visual Add Element Picker Dialog replacing the plain list.
 */
@Composable
internal fun StudioElementPickerDialog(
    sourceTypes: List<String>,
    english: Boolean,
    panelColor: Color,
    elevatedColor: Color,
    textColor: Color,
    mutedColor: Color,
    accentColor: Color,
    descriptionFor: (String) -> String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val groups = listOf(
        (if (english) "Core Sources" else "Sumber Utama") to listOf("Screen Capture", "Camera", "Browser Source"),
        (if (english) "Visual & Text" else "Visual & Teks") to listOf("Text", "Running Text", "Image / Logo", "Shape / Panel"),
        (if (english) "Interactive LIVE" else "Interaktif LIVE") to listOf("LIVE Alert", "Music Widget", "Song Request")
    )
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = panelColor,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.30f)),
            shadowElevation = 20.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (english) "Add Overlay Element" else "Tambah Elemen Overlay",
                            fontFamily = GeozenDisplayFont,
                            color = textColor,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            if (english) "Choose a source to place on your LIVE canvas." else "Pilih elemen untuk dipasang ke canvas siaran.",
                            color = mutedColor,
                            fontSize = 10.sp
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, "Tutup", tint = mutedColor)
                    }
                }
                Column(
                    modifier = Modifier
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    groups.forEach { (groupTitle, items) ->
                        val available = items.filter { it in sourceTypes }
                        if (available.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Text(
                                    groupTitle.uppercase(),
                                    fontFamily = GeozenMonoFont,
                                    color = accentColor,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp
                                )
                                available.chunked(2).forEach { pair ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        pair.forEach { type ->
                                            val typeColor = studioAccentForType(type, accentColor)
                                            Surface(
                                                color = elevatedColor,
                                                shape = RoundedCornerShape(14.dp),
                                                border = BorderStroke(1.dp, typeColor.copy(alpha = 0.25f)),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .clickable { onSelect(type) }
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(10.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .height(40.dp)
                                                            .clip(RoundedCornerShape(10.dp))
                                                            .background(
                                                                Brush.linearGradient(
                                                                    listOf(typeColor.copy(alpha = 0.24f), typeColor.copy(alpha = 0.06f))
                                                                )
                                                            ),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Icon(studioIconForType(type), null, tint = typeColor, modifier = Modifier.size(21.dp))
                                                    }
                                                    Text(
                                                        if (type == "Browser Source") "Web Source" else type,
                                                        color = textColor,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        descriptionFor(type),
                                                        color = mutedColor,
                                                        fontSize = 8.5.sp,
                                                        lineHeight = 11.5.sp,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Clean collapsible section card used inside the rebuilt Element Inspector.
 */
@Composable
internal fun StudioInspectorCard(
    title: String,
    subtitle: String = "",
    accentColor: Color,
    panelColor: Color,
    textColor: Color,
    mutedColor: Color,
    icon: ImageVector? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        color = panelColor,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, textColor.copy(alpha = 0.08f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                if (icon != null) {
                    Box(
                        Modifier
                            .size(24.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(accentColor.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(icon, null, tint = accentColor, modifier = Modifier.size(13.dp))
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(title, color = textColor, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    if (subtitle.isNotBlank()) {
                        Text(subtitle, color = mutedColor, fontSize = 8.5.sp, lineHeight = 11.5.sp)
                    }
                }
            }
            content()
        }
    }
}

/**
 * Segmented chip pill row for choosing between styles, fonts, directions, modes, or animations.
 */
@Composable
internal fun StudioChoiceChipsRow(
    label: String,
    selected: String,
    options: List<Pair<String, String>>,
    textColor: Color,
    mutedColor: Color,
    accentColor: Color,
    onSelect: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (label.isNotBlank()) {
            Text(label, color = mutedColor, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEach { (value, display) ->
                val isSelected = selected.equals(value, ignoreCase = true)
                Surface(
                    color = if (isSelected) accentColor.copy(alpha = 0.18f) else textColor.copy(alpha = 0.05f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        if (isSelected) 1.3.dp else 1.dp,
                        if (isSelected) accentColor else textColor.copy(alpha = 0.10f)
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelect(value) }
                ) {
                    Text(
                        display,
                        color = if (isSelected) accentColor else textColor.copy(alpha = 0.82f),
                        fontSize = 10.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
                    )
                }
            }
        }
    }
}

/**
 * Visual 3x3 anchor snap grid for instant positioning of any overlay element.
 */
@Composable
internal fun StudioSnapPositionGrid(
    textColor: Color,
    mutedColor: Color,
    accentColor: Color,
    onSnap: (horizontalFraction: Float, verticalFraction: Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "POSISI CEPAT (3×3 SNAP)",
            fontFamily = GeozenMonoFont,
            color = mutedColor,
            fontSize = 8.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp
        )
        val rows = listOf(
            listOf("↖" to (0f to 0f), "↑" to (0.5f to 0f), "↗" to (1f to 0f)),
            listOf("←" to (0f to 0.5f), "●" to (0.5f to 0.5f), "→" to (1f to 0.5f)),
            listOf("↙" to (0f to 1f), "↓" to (0.5f to 1f), "↘" to (1f to 1f))
        )
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            rows.forEach { cols ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    cols.forEach { (symbol, frac) ->
                        val isCenter = frac.first == 0.5f && frac.second == 0.5f
                        Surface(
                            color = if (isCenter) accentColor.copy(alpha = 0.16f) else textColor.copy(alpha = 0.05f),
                            shape = RoundedCornerShape(9.dp),
                            border = BorderStroke(1.dp, if (isCenter) accentColor.copy(alpha = 0.5f) else textColor.copy(alpha = 0.09f)),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 42.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .clickable { onSnap(frac.first, frac.second) }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    symbol,
                                    color = if (isCenter) accentColor else textColor.copy(alpha = 0.8f),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Compact 2-column event toggle chip for LIVE Alert configuration.
 */
@Composable
internal fun StudioEventToggleTile(
    label: String,
    checked: Boolean,
    icon: ImageVector,
    accentColor: Color,
    textColor: Color,
    mutedColor: Color,
    modifier: Modifier = Modifier,
    onToggle: (Boolean) -> Unit
) {
    Surface(
        color = if (checked) accentColor.copy(alpha = 0.16f) else textColor.copy(alpha = 0.04f),
        shape = RoundedCornerShape(11.dp),
        border = BorderStroke(
            if (checked) 1.2.dp else 1.dp,
            if (checked) accentColor.copy(alpha = 0.65f) else textColor.copy(alpha = 0.08f)
        ),
        modifier = modifier
            .heightIn(min = 46.dp)
            .clip(RoundedCornerShape(11.dp))
            .clickable { onToggle(!checked) }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(
                icon,
                null,
                tint = if (checked) accentColor else mutedColor,
                modifier = Modifier.size(16.dp)
            )
            Text(
                label,
                color = if (checked) textColor else mutedColor,
                fontSize = 10.sp,
                fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (checked) accentColor else textColor.copy(alpha = 0.14f))
            )
        }
    }
}

/**
 * Compact sleek slider with mono value pill and +/- fine nudging.
 */
@Composable
internal fun StudioCompactSlider(
    label: String,
    value: Float,
    min: Float,
    max: Float,
    suffix: String,
    textColor: Color,
    mutedColor: Color,
    accentColor: Color,
    percentageIsFraction: Boolean = true,
    onValue: (Float) -> Unit
) {
    val step = when {
        max - min <= 1.01f -> 0.01f
        max - min <= 10f -> 0.25f
        else -> 1f
    }
    val scaled = value * if (suffix == "%" && percentageIsFraction) 100f else 1f
    val formatted = if (suffix == "sp" || suffix == "dp" || suffix == "×") {
        String.format(Locale.US, "%.1f", scaled).trimEnd('0').trimEnd('.')
    } else scaled.roundToInt().toString()

    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, color = textColor.copy(alpha = 0.88f), fontSize = 10.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            IconButton(
                onClick = { onValue((value - step).coerceIn(min, max)) },
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("−", color = mutedColor, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            Surface(color = accentColor.copy(alpha = 0.14f), shape = RoundedCornerShape(7.dp)) {
                Text(
                    "$formatted$suffix",
                    fontFamily = GeozenMonoFont,
                    color = accentColor,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                )
            }
            IconButton(
                onClick = { onValue((value + step).coerceIn(min, max)) },
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("+", color = textColor, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
        Slider(
            value = value.coerceIn(min, max),
            onValueChange = onValue,
            valueRange = min..max,
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = textColor.copy(alpha = 0.14f)
            )
        )
    }
}

/**
 * Compact boolean toggle pill row inside inspector cards.
 */
@Composable
internal fun StudioCompactSwitchRow(
    label: String,
    subtitle: String = "",
    checked: Boolean,
    textColor: Color,
    mutedColor: Color,
    accentColor: Color,
    onChecked: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (checked) accentColor.copy(alpha = 0.08f) else Color.Transparent)
            .clickable { onChecked(!checked) }
            .padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(label, color = textColor, fontSize = 10.5.sp, fontWeight = FontWeight.Medium)
            if (subtitle.isNotBlank()) {
                Text(subtitle, color = mutedColor, fontSize = 8.5.sp, lineHeight = 11.sp)
            }
        }
        Switch(checked = checked, onCheckedChange = onChecked)
    }
}

/**
 * Docked bottom studio sheet container header with expand/compact toggle & close.
 */
@Composable
internal fun StudioDockHeader(
    mode: String,
    expanded: Boolean,
    layerCount: Int,
    english: Boolean,
    textColor: Color,
    mutedColor: Color,
    accentColor: Color,
    onSwitchMode: (String) -> Unit,
    onToggleExpand: () -> Unit,
    onDragResize: (Float) -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, start = 10.dp, end = 6.dp, bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        onDragResize(dragAmount.y)
                    }
                }
                .clickable(onClick = onToggleExpand),
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier
                    .width(38.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(textColor.copy(alpha = 0.22f))
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                "Layers" to (if (english) "Layers ($layerCount)" else "Layer ($layerCount)"),
                "Settings" to (if (english) "Inspector" else "Pengaturan")
            ).forEach { (id, title) ->
                val selected = mode == id
                Surface(
                    color = if (selected) accentColor.copy(alpha = 0.18f) else textColor.copy(alpha = 0.05f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        1.dp,
                        if (selected) accentColor.copy(alpha = 0.55f) else textColor.copy(alpha = 0.08f)
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSwitchMode(id) }
                ) {
                    Text(
                        title,
                        color = if (selected) accentColor else mutedColor,
                        fontSize = 10.5.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onToggleExpand) {
                Icon(
                    if (expanded) Icons.Default.CloseFullscreen else Icons.Default.OpenInFull,
                    if (expanded) "Ringkas" else "Perluas",
                    tint = accentColor,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, "Tutup", tint = mutedColor, modifier = Modifier.size(19.dp))
            }
        }
    }
}

/**
 * Alignment icon button group (Left / Center / Right) for Text inspector.
 */
@Composable
internal fun StudioTextAlignRow(
    selected: String,
    textColor: Color,
    mutedColor: Color,
    accentColor: Color,
    onSelect: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        listOf(
            "Kiri" to Icons.AutoMirrored.Filled.FormatAlignLeft,
            "Tengah" to Icons.Default.FormatAlignCenter,
            "Kanan" to Icons.AutoMirrored.Filled.FormatAlignRight
        ).forEach { (value, icon) ->
            val active = selected == value
            Surface(
                color = if (active) accentColor.copy(alpha = 0.18f) else textColor.copy(alpha = 0.05f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, if (active) accentColor else textColor.copy(alpha = 0.09f)),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelect(value) }
            ) {
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(icon, value, tint = if (active) accentColor else mutedColor, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(value, color = if (active) accentColor else mutedColor, fontSize = 9.5.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
    }
}
