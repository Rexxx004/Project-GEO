package com.rexxx004.livecanvas

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Bg = Color(0xFF0B0F16)
private val Panel = Color(0xFF171E2A)
private val Accent = Color(0xFF8B6CFF)
private val Muted = Color(0xFF929DB0)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { LiveCanvasApp() }
    }
}

private val tabs = listOf("Studio", "Editor", "Stream", "Settings")
private val availableSources = listOf("Game / Screen", "Camera", "Image / Logo", "Text", "Background", "Alert")

@Composable
fun LiveCanvasApp() {
    var selectedTab by remember { mutableStateOf("Studio") }
    var widthText by remember { mutableStateOf("1080") }
    var heightText by remember { mutableStateOf("1920") }
    var showCustomResolution by remember { mutableStateOf(false) }
    val canvasWidth = widthText.toIntOrNull()?.coerceIn(1, 7680) ?: 1080
    val canvasHeight = heightText.toIntOrNull()?.coerceIn(1, 7680) ?: 1920
    val layers = remember { mutableStateListOf<String>() }

    MaterialTheme(colorScheme = darkColorScheme(
        background = Bg, surface = Panel, primary = Accent,
        onBackground = Color.White, onSurface = Color.White
    )) {
        Scaffold(
            containerColor = Bg,
            bottomBar = {
                NavigationBar(containerColor = Panel, contentColor = Color.White) {
                    tabs.forEach { tab ->
                        val icon = when (tab) {
                            "Studio" -> Icons.Default.Home
                            "Editor" -> Icons.Default.VideoLibrary
                            "Stream" -> Icons.Default.LiveTv
                            else -> Icons.Default.Settings
                        }
                        NavigationBarItem(
                            selected = selectedTab == tab,
                            onClick = { selectedTab = tab },
                            icon = { Icon(icon, contentDescription = tab) },
                            label = { Text(tab, fontSize = 10.sp) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Accent,
                                selectedTextColor = Color.White,
                                indicatorColor = Accent.copy(alpha = .18f),
                                unselectedIconColor = Muted,
                                unselectedTextColor = Muted
                            )
                        )
                    }
                }
            }
        ) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("LIVE CANVAS", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Black)
                        Text("Mobile streaming studio", color = Muted, fontSize = 11.sp)
                    }
                    Surface(color = Color(0xFF252D3B), shape = RoundedCornerShape(50)) {
                        Text("BETA", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp))
                    }
                }
                Spacer(Modifier.height(16.dp))
                when (selectedTab) {
                    "Studio" -> StudioScreen(
                        width = canvasWidth, height = canvasHeight,
                        onCustomResolution = { showCustomResolution = true },
                        onOpenEditor = { selectedTab = "Editor" },
                        onGoLive = { selectedTab = "Stream" }
                    )
                    "Editor" -> EditorScreen(
                        layers = layers,
                        onAddSource = { source -> layers.add(source) },
                        onRemoveLayer = { index -> if (index in layers.indices) layers.removeAt(index) }
                    )
                    "Stream" -> SimpleSection(
                        title = "Stream setup",
                        subtitle = "Pengaturan siaran.",
                        items = listOf("Platform: TikTok LIVE (akses resmi)", "Resolution: ${canvasWidth} × ${canvasHeight}", "FPS dan bitrate: tahap berikutnya", "Status: Offline")
                    )
                    else -> SimpleSection(
                        title = "Settings",
                        subtitle = "Pengaturan aplikasi dan canvas.",
                        items = listOf("Canvas: ${canvasWidth} × ${canvasHeight}", "Theme: Dark", "Account login: belum dikonfigurasi")
                    )
                }
            }
        }

        if (showCustomResolution) {
            AlertDialog(
                onDismissRequest = { showCustomResolution = false },
                title = { Text("Custom canvas resolution") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Masukkan ukuran bebas dalam piksel (1–7680).", color = Muted, fontSize = 12.sp)
                        OutlinedTextField(
                            value = widthText, onValueChange = { widthText = it.filter(Char::isDigit).take(4) },
                            label = { Text("Width (px)") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                        OutlinedTextField(
                            value = heightText, onValueChange = { heightText = it.filter(Char::isDigit).take(4) },
                            label = { Text("Height (px)") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (widthText.toIntOrNull()?.let { it in 1..7680 } == true && heightText.toIntOrNull()?.let { it in 1..7680 } == true) {
                            showCustomResolution = false
                        }
                    }) { Text("Apply") }
                },
                dismissButton = { TextButton(onClick = { showCustomResolution = false }) { Text("Cancel") } },
                containerColor = Panel
            )
        }
    }
}

@Composable
private fun StudioScreen(
    width: Int,
    height: Int,
    onCustomResolution: () -> Unit,
    onOpenEditor: () -> Unit,
    onGoLive: () -> Unit
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Studio preview", color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text("● OFFLINE", color = Color(0xFFFFB454), fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(10.dp))
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 300.dp, max = 440.dp)
                .background(Color(0xFF070A10), RoundedCornerShape(18.dp))
                .border(1.dp, Color(0xFF303949), RoundedCornerShape(18.dp))
                .padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            val ratio = (width.toFloat() / height.toFloat()).coerceIn(0.05f, 20f)
            val fittedWidth = if (maxWidth / ratio <= maxHeight) maxWidth else maxHeight * ratio
            val fittedHeight = fittedWidth / ratio
            Box(
                modifier = Modifier.width(fittedWidth).height(fittedHeight)
                    .background(Color(0xFF202938), RoundedCornerShape(10.dp))
                    .border(1.dp, Accent.copy(alpha = .7f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.LiveTv, contentDescription = null, tint = Accent, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("Your stream canvas", color = Color.White, fontWeight = FontWeight.Bold)
                    Text("${width} × ${height}", color = Muted, fontSize = 10.sp)
                    Text("Add sources and arrange layers", color = Muted, fontSize = 10.sp)
                }
                Text("PREVIEW", color = Color.White.copy(alpha = .5f), fontSize = 9.sp,
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
        Surface(color = Panel, shape = RoundedCornerShape(12.dp)) {
            Row(Modifier.fillMaxWidth().padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Canvas resolution", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text("${width} × ${height} px", color = Muted, fontSize = 12.sp)
                }
                TextButton(onClick = onCustomResolution) { Text("CUSTOM") }
            }
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = onOpenEditor, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp)); Text("Open Canvas Editor")
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = onGoLive, modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF278B68))
        ) {
            Icon(Icons.Default.LiveTv, contentDescription = null)
            Spacer(Modifier.width(8.dp)); Text("Configure LIVE")
        }
    }
}

@Composable
private fun EditorScreen(
    layers: List<String>,
    onAddSource: (String) -> Unit,
    onRemoveLayer: (Int) -> Unit
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text("Canvas editor", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("Tambah sumber dan atur layer dari satu tempat.", color = Muted, fontSize = 12.sp)
        Spacer(Modifier.height(16.dp))
        Text("ADD SOURCE", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        availableSources.forEach { source ->
            Surface(color = Panel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(source, color = Color.White, modifier = Modifier.weight(1f))
                    TextButton(onClick = { onAddSource(source) }) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Text("Add")
                    }
                }
            }
            Spacer(Modifier.height(7.dp))
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("LAYERS", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("${layers.size} item", color = Muted, fontSize = 11.sp)
        }
        Spacer(Modifier.height(8.dp))
        if (layers.isEmpty()) {
            Surface(color = Panel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Text("Belum ada layer. Tambahkan source di atas.", color = Muted, modifier = Modifier.padding(16.dp))
            }
        } else {
            layers.forEachIndexed { index, layer ->
                Surface(color = Panel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Layers, contentDescription = null, tint = Accent)
                        Spacer(Modifier.width(10.dp))
                        Text("${index + 1}. ${layer}", color = Color.White, modifier = Modifier.weight(1f))
                        TextButton(onClick = { onRemoveLayer(index) }) { Text("Remove", color = Color(0xFFFF8B8B)) }
                    }
                }
                Spacer(Modifier.height(7.dp))
            }
        }
    }
}

@Composable
private fun SimpleSection(title: String, subtitle: String, items: List<String>) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text(title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(5.dp))
        Text(subtitle, color = Muted, fontSize = 12.sp)
        Spacer(Modifier.height(18.dp))
        items.forEach { item ->
            Surface(color = Panel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Text(item, color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(16.dp))
            }
            Spacer(Modifier.height(9.dp))
        }
    }
}
