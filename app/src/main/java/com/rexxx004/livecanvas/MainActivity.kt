package com.rexxx004.livecanvas

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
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

private val tabs = listOf("Studio", "Sources", "Layers", "Stream", "Settings")

@Composable
fun LiveCanvasApp() {
    var selectedTab by remember { mutableStateOf("Studio") }
    var widthText by remember { mutableStateOf("1080") }
    var heightText by remember { mutableStateOf("1920") }
    var showCustomResolution by remember { mutableStateOf(false) }
    val canvasWidth = widthText.toIntOrNull()?.coerceIn(1, 7680) ?: 1080
    val canvasHeight = heightText.toIntOrNull()?.coerceIn(1, 7680) ?: 1920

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
                            "Sources" -> Icons.Default.VideoLibrary
                            "Layers" -> Icons.Default.Layers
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
                        onOpenSources = { selectedTab = "Sources" },
                        onOpenLayers = { selectedTab = "Layers" },
                        onGoLive = { selectedTab = "Stream" }
                    )
                    "Sources" -> SimpleSection(
                        title = "Sources",
                        subtitle = "Tambahkan bahan untuk komposisi siaran.",
                        items = listOf("Game / screen capture", "Camera", "Image & logo", "Text", "Background")
                    )
                    "Layers" -> SimpleSection(
                        title = "Layers",
                        subtitle = "Atur urutan dan visibilitas elemen canvas.",
                        items = listOf("Belum ada layer", "Layer yang ditambahkan akan muncul di sini.")
                    )
                    "Stream" -> SimpleSection(
                        title = "Stream setup",
                        subtitle = "Pengaturan siaran akan dipisahkan di halaman ini.",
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
    onOpenSources: () -> Unit,
    onOpenLayers: () -> Unit,
    onGoLive: () -> Unit
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Studio preview", color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text("● OFFLINE", color = Color(0xFFFFB454), fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(10.dp))

        // Fit the actual canvas aspect ratio inside the preview frame.
        // The canvas is always centered and never allowed to exceed either bound.
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 300.dp, max = 440.dp)
                .background(Color(0xFF070A10), RoundedCornerShape(18.dp))
                .border(1.dp, Color(0xFF303949), RoundedCornerShape(18.dp))
                .padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            val ratio = width.toFloat() / height.toFloat()
            val safeRatio = ratio.coerceIn(0.05f, 20f)
            val availableWidth = maxWidth
            val availableHeight = maxHeight
            val fittedWidth = if (availableWidth / safeRatio <= availableHeight) {
                availableWidth
            } else {
                availableHeight * safeRatio
            }
            val fittedHeight = fittedWidth / safeRatio

            Box(
                modifier = Modifier
                    .width(fittedWidth)
                    .height(fittedHeight)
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
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = onOpenSources, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(5.dp)); Text("Add source")
            }
            OutlinedButton(onClick = onOpenLayers, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Layers, contentDescription = null)
                Spacer(Modifier.width(5.dp)); Text("Layers")
            }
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
