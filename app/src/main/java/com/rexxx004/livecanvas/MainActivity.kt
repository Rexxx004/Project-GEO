package com.rexxx004.livecanvas

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Bg = Color(0xFF0D1117)
private val Panel = Color(0xFF171D27)
private val Accent = Color(0xFF7C5CFC)
private val Muted = Color(0xFF8C96A8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { LiveCanvasApp() }
    }
}

@Composable
fun LiveCanvasApp() {
    var selectedTab by remember { mutableStateOf("Studio") }
    var ratio by remember { mutableStateOf("9:16") }
    var showSettings by remember { mutableStateOf(false) }

    MaterialTheme(
        colorScheme = darkColorScheme(
            background = Bg, surface = Panel, primary = Accent,
            onBackground = Color.White, onSurface = Color.White
        )
    ) {
        Scaffold(containerColor = Bg) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp, vertical = 14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("LIVE CANVAS", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black)
                        Text("Mobile streaming studio", color = Muted, fontSize = 12.sp)
                    }
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings", tint = Color.White)
                    }
                }
                Spacer(Modifier.height(18.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Preview canvas", color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("● OFFLINE", color = Color(0xFFFFB454), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier.fillMaxWidth().weight(1f).background(Color(0xFF080B10), RoundedCornerShape(18.dp))
                        .border(1.dp, Color(0xFF303949), RoundedCornerShape(18.dp)).padding(14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val aspect = when (ratio) { "16:9" -> 16f/9f; "1:1" -> 1f; "Custom" -> 4f/3f; else -> 9f/16f }
                    Box(
                        Modifier.fillMaxHeight().aspectRatio(aspect).background(Color(0xFF202938), RoundedCornerShape(10.dp))
                            .border(1.dp, Accent.copy(alpha = .7f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.LiveTv, contentDescription = null, tint = Accent, modifier = Modifier.size(34.dp))
                            Spacer(Modifier.height(8.dp))
                            Text("Your stream canvas", color = Color.White, fontWeight = FontWeight.Bold)
                            Text("Add sources and arrange layers", color = Muted, fontSize = 10.sp)
                        }
                        Text("PREVIEW", color = Color.White.copy(alpha = .5f), fontSize = 9.sp,
                            modifier = Modifier.align(Alignment.TopStart).padding(8.dp))
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text("Canvas ratio", color = Color.White, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("9:16", "16:9", "1:1", "Custom").forEach { item ->
                        FilterChip(selected = ratio == item, onClick = { ratio = item }, label = { Text(item) })
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { selectedTab = "Sources" }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(6.dp)); Text("Add source")
                    }
                    OutlinedButton(onClick = { selectedTab = "Layers" }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Layers, contentDescription = null)
                        Spacer(Modifier.width(6.dp)); Text("Layers")
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Scene 1", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text("0 sources", color = Muted, fontSize = 12.sp)
                }
                Spacer(Modifier.height(12.dp))
                Button(onClick = { }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2C9B70))) {
                    Icon(Icons.Default.LiveTv, contentDescription = null)
                    Spacer(Modifier.width(8.dp)); Text("Start LIVE")
                }
            }
        }
        if (showSettings) {
            AlertDialog(
                onDismissRequest = { showSettings = false },
                title = { Text("Studio settings") },
                text = { Text("Resolusi, FPS, bitrate, audio, dan koneksi LIVE akan tersedia pada tahap berikutnya.") },
                confirmButton = { TextButton(onClick = { showSettings = false }) { Text("OK") } },
                containerColor = Panel
            )
        }
    }
}
