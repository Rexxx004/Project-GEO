package com.rexxx004.livecanvas

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Bg = Color(0xFF0B0F16)
private val Panel = Color(0xFF171E2A)
private val Accent = Color(0xFF8B6CFF)
private val Muted = Color(0xFF929DB0)
private val sourceTypes = listOf("Game / Screen", "Camera", "Image / Logo", "Text", "Alert", "Background")

private class Layer(val id: Int, val type: String) {
    val title = when (type) {
        "Text" -> "Your text"
        "Game / Screen" -> "GAME CAPTURE • permission required"
        "Camera" -> "CAMERA • permission required"
        "Image / Logo" -> "IMAGE • choose file next"
        "Alert" -> "NEW FOLLOWER"
        else -> "BACKGROUND"
    }
    var x by mutableFloatStateOf(.08f)
    var y by mutableFloatStateOf(.12f)
    var visible by mutableStateOf(true)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { GeoApp() }
    }
}

@Composable
private fun GeoApp() {
    var tab by remember { mutableStateOf("Studio") }
    var w by remember { mutableIntStateOf(1080) }
    var h by remember { mutableIntStateOf(1920) }
    var resolutionDialog by remember { mutableStateOf(false) }
    val layers = remember { mutableStateListOf<Layer>() }
    var nextId by remember { mutableIntStateOf(1) }
    var selected by remember { mutableIntStateOf(-1) }
    var streamMode by remember { mutableStateOf("TikTok account") }
    var rtmpUrl by remember { mutableStateOf("") }
    var streamKey by remember { mutableStateOf("") }
    var revealKey by remember { mutableStateOf(false) }
    var outputResolution by remember { mutableStateOf("720p") }
    var fps by remember { mutableStateOf("30") }
    var bitrate by remember { mutableStateOf("4500") }

    MaterialTheme(colorScheme = darkColorScheme(background = Bg, surface = Panel, primary = Accent)) {
        Scaffold(containerColor = Bg, bottomBar = {
            NavigationBar(containerColor = Panel) {
                listOf("Studio", "Editor", "Stream", "Settings").forEach { name ->
                    val icon = when (name) {
                        "Studio" -> Icons.Default.Home
                        "Editor" -> Icons.Default.Layers
                        "Stream" -> Icons.Default.LiveTv
                        else -> Icons.Default.Settings
                    }
                    NavigationBarItem(selected = tab == name, onClick = { tab = name },
                        icon = { Icon(icon, name) }, label = { Text(name, fontSize = 10.sp) })
                }
            }
        }) { pad ->
            Column(Modifier.fillMaxSize().padding(pad).padding(horizontal = 15.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("PROJECT GEO", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Black)
                        Text("Mobile live streaming studio", color = Muted, fontSize = 11.sp)
                    }
                    Text("BETA", color = Accent, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                }
                Spacer(Modifier.height(13.dp))
                when (tab) {
                    "Studio" -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Studio preview", color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Text("● OFFLINE", color = Color(0xFFFFB454), fontSize = 10.sp)
                        }
                        Spacer(Modifier.height(9.dp))
                        BoxWithConstraints(Modifier.fillMaxWidth().heightIn(min = 280.dp, max = 400.dp)
                            .background(Color(0xFF070A10), RoundedCornerShape(16.dp)).padding(12.dp), contentAlignment = Alignment.Center) {
                            val ratio = (w.toFloat() / h.toFloat()).coerceIn(.1f, 10f)
                            val cw = if (maxWidth / ratio <= maxHeight) maxWidth else maxHeight * ratio
                            Box(Modifier.width(cw).height(cw / ratio).background(Color(0xFF202A39), RoundedCornerShape(8.dp))
                                .border(1.dp, Accent, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Default.LiveTv, null, tint = Accent, modifier = Modifier.size(30.dp))
                                    Text("GEO CANVAS", color = Color.White, fontWeight = FontWeight.Bold)
                                    Text("$w × $h px • ${layers.size} layers", color = Muted, fontSize = 10.sp)
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Surface(color = Panel, shape = RoundedCornerShape(11.dp)) {
                            Row(Modifier.fillMaxWidth().padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Canvas resolution", color = Color.White, fontWeight = FontWeight.SemiBold)
                                    Text("$w × $h px", color = Muted, fontSize = 11.sp)
                                }
                                TextButton(onClick = { resolutionDialog = true }) { Text("CUSTOM") }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = { tab = "Editor" }, Modifier.fillMaxWidth()) { Icon(Icons.Default.Layers, null); Text("  Open Canvas Editor") }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = { tab = "Stream" }, Modifier.fillMaxWidth()) { Icon(Icons.Default.LiveTv, null); Text("  Stream setup") }
                        Spacer(Modifier.height(10.dp))
                        Text("Preview editor dapat diuji tanpa stream key. Screen capture dan encoder masuk tahap integrasi berikutnya.", color = Muted, fontSize = 10.sp)
                    }
                    "Editor" -> Editor(
                        w, h, layers, selected,
                        add = { type -> layers.add(Layer(nextId++, type).also { selected = it.id }) },
                        select = { selected = it },
                        move = { id, dx, dy -> layers.firstOrNull { it.id == id }?.let { it.x = (it.x + dx).coerceIn(0f, .9f); it.y = (it.y + dy).coerceIn(0f, .9f) } },
                        toggle = { id -> layers.firstOrNull { it.id == id }?.let { it.visible = !it.visible } },
                        delete = { id -> layers.removeAll { it.id == id }; if (selected == id) selected = -1 },
                        reorder = { id, d ->
                            val i = layers.indexOfFirst { it.id == id }; val j = i + d
                            if (i >= 0 && j in layers.indices) { val item = layers.removeAt(i); layers.add(j, item) }
                        }
                    )
                    "Stream" -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        Text("Stream setup", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("TikTok account sebagai jalur utama, RTMP sebagai alternatif.", color = Muted, fontSize = 11.sp)
                        Spacer(Modifier.height(13.dp))
                        listOf("TikTok account", "Custom RTMP").forEach { option ->
                            Surface(color = if (streamMode == option) Color(0xFF292342) else Panel, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(streamMode == option, { streamMode = option })
                                    Column {
                                        Text(option, color = Color.White, fontWeight = FontWeight.SemiBold)
                                        Text(if (option == "TikTok account") "Login resmi; LIVE publishing perlu akses resmi TikTok." else "Masukkan URL dan key jika akun menyediakannya.", color = Muted, fontSize = 10.sp)
                                    }
                                }
                            }
                            Spacer(Modifier.height(7.dp))
                        }
                        if (streamMode == "TikTok account") {
                            Surface(color = Panel, shape = RoundedCornerShape(11.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(14.dp)) {
                                    Text("TikTok account", color = Color.White, fontWeight = FontWeight.SemiBold)
                                    Text("Belum terhubung", color = Color(0xFFFFC16B), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    Text("Login Kit belum dikonfigurasi. Login TikTok juga tidak otomatis memberi izin untuk memulai LIVE dari aplikasi pihak ketiga.", color = Muted, fontSize = 11.sp)
                                    Spacer(Modifier.height(8.dp))
                                    OutlinedButton(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) { Text("TikTok Login • setup required") }
                                }
                            }
                        } else {
                            Surface(color = Panel, shape = RoundedCornerShape(11.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(12.dp)) {
                                    OutlinedTextField(rtmpUrl, { rtmpUrl = it }, label = { Text("RTMP server URL") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                                    Spacer(Modifier.height(7.dp))
                                    OutlinedTextField(streamKey, { streamKey = it }, label = { Text("Stream key") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                                        visualTransformation = if (revealKey) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
                                        trailingIcon = { TextButton(onClick = { revealKey = !revealKey }) { Text(if (revealKey) "Hide" else "Show") } })
                                    Text("Belum tersimpan permanen dan belum digunakan untuk streaming.", color = Muted, fontSize = 10.sp)
                                }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Text("VIDEO OUTPUT", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text("Resolution", color = Muted, fontSize = 11.sp)
                        Row { listOf("480p", "720p", "1080p").forEach { FilterChip(outputResolution == it, { outputResolution = it }, label = { Text(it) }) } }
                        Text("Frame rate", color = Muted, fontSize = 11.sp)
                        Row { listOf("30", "60").forEach { FilterChip(fps == it, { fps = it }, label = { Text("$it FPS") }) } }
                        OutlinedTextField(bitrate, { bitrate = it.filter(Char::isDigit).take(5) }, label = { Text("Bitrate (kbps)") }, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        Spacer(Modifier.height(12.dp))
                        Surface(color = Color(0xFF292342), shape = RoundedCornerShape(9.dp)) {
                            Text("STATUS: OFFLINE • Belum ada koneksi siaran aktif.", color = Color.White, fontSize = 11.sp, modifier = Modifier.padding(12.dp))
                        }
                    }
                    else -> Column(Modifier.fillMaxSize()) {
                        Text("Settings", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(12.dp))
                        Surface(color = Panel, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) { Text("Default canvas", color = Color.White); Text("$w × $h px", color = Muted, fontSize = 11.sp) }
                                TextButton(onClick = { resolutionDialog = true }) { Text("Change") }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text("Project GEO • 0.2.0-dev", color = Muted, fontSize = 11.sp)
                    }
                }
            }
        }
        if (resolutionDialog) {
            var widthText by remember { mutableStateOf(w.toString()) }
            var heightText by remember { mutableStateOf(h.toString()) }
            AlertDialog(onDismissRequest = { resolutionDialog = false }, title = { Text("Canvas resolution") },
                text = { Column {
                    OutlinedTextField(widthText, { widthText = it.filter(Char::isDigit).take(4) }, label = { Text("Width (px)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(heightText, { heightText = it.filter(Char::isDigit).take(4) }, label = { Text("Height (px)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                } },
                confirmButton = { TextButton(onClick = {
                    val nw = widthText.toIntOrNull(); val nh = heightText.toIntOrNull()
                    if (nw != null && nh != null && nw in 1..7680 && nh in 1..7680) { w = nw; h = nh; resolutionDialog = false }
                }) { Text("Apply") } },
                dismissButton = { TextButton(onClick = { resolutionDialog = false }) { Text("Cancel") } },
                containerColor = Panel)
        }
    }
}

@Composable
private fun Editor(
    width: Int, height: Int, layers: List<Layer>, selected: Int,
    add: (String) -> Unit, select: (Int) -> Unit, move: (Int, Float, Float) -> Unit,
    toggle: (Int) -> Unit, delete: (Int) -> Unit, reorder: (Int, Int) -> Unit
) {
    var addDialog by remember { mutableStateOf(false) }
    val density = LocalDensity.current.density
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Canvas editor", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("Sources dan layers dalam satu workspace.", color = Muted, fontSize = 11.sp)
            }
            Button(onClick = { addDialog = true }, contentPadding = PaddingValues(horizontal = 12.dp)) { Icon(Icons.Default.Add, null); Text(" Add") }
        }
        Spacer(Modifier.height(12.dp))
        Text("PREVIEW • DRAG LAYERS", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(7.dp))
        BoxWithConstraints(Modifier.fillMaxWidth().background(Color(0xFF070A10), RoundedCornerShape(13.dp)).padding(10.dp), contentAlignment = Alignment.Center) {
            val ratio = (width.toFloat() / height.toFloat()).coerceIn(.1f, 10f)
            val canvasH = (maxWidth.value / ratio).dp.coerceAtMost(400.dp)
            val canvasW = canvasH * ratio
            Box(Modifier.width(canvasW).height(canvasH).background(Color(0xFF1B2635), RoundedCornerShape(7.dp)).border(1.dp, Accent, RoundedCornerShape(7.dp)).clipToBounds()) {
                Text("$width × $height", color = Muted, fontSize = 8.sp, modifier = Modifier.align(Alignment.TopStart).padding(4.dp))
                layers.forEach { layer ->
                    if (layer.visible) {
                        Surface(color = if (selected == layer.id) Accent else Color(0xDD111827), shape = RoundedCornerShape(5.dp),
                            modifier = Modifier.offset(x = (layer.x * canvasW.value).dp, y = (layer.y * canvasH.value).dp)
                                .border(1.dp, Color.White.copy(alpha = .65f), RoundedCornerShape(5.dp))
                                .pointerInput(layer.id, canvasW, canvasH) {
                                    detectDragGestures { change, drag ->
                                        change.consume()
                                        move(layer.id, drag.x / density / canvasW.value, drag.y / density / canvasH.value)
                                    }
                                }) {
                            Text(layer.title, color = Color.White, fontSize = 9.sp, modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp))
                        }
                    }
                }
                if (layers.isEmpty()) Text("Tap + Add to place a source", color = Muted, fontSize = 10.sp, modifier = Modifier.align(Alignment.Center))
            }
        }
        Spacer(Modifier.height(13.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("SOURCES & LAYERS", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("${layers.size} items", color = Muted, fontSize = 10.sp)
        }
        Spacer(Modifier.height(7.dp))
        layers.forEachIndexed { index, layer ->
            Surface(color = if (selected == layer.id) Color(0xFF292342) else Panel, shape = RoundedCornerShape(9.dp), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 5.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { select(layer.id) }) { Icon(iconFor(layer.type), null, tint = Accent) }
                    Column(Modifier.weight(1f)) {
                        Text(layer.type, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        Text(layer.title, color = Muted, fontSize = 9.sp, maxLines = 1)
                    }
                    IconButton(onClick = { reorder(layer.id, -1) }, enabled = index > 0) { Icon(Icons.Default.KeyboardArrowUp, null, tint = Muted) }
                    IconButton(onClick = { reorder(layer.id, 1) }, enabled = index < layers.lastIndex) { Icon(Icons.Default.KeyboardArrowDown, null, tint = Muted) }
                    IconButton(onClick = { toggle(layer.id) }) { Icon(if (layer.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff, null, tint = Muted) }
                    IconButton(onClick = { delete(layer.id) }) { Icon(Icons.Default.Delete, null, tint = Color(0xFFFF8585)) }
                }
            }
            Spacer(Modifier.height(5.dp))
        }
        Text("Capture game, kamera, pemilih gambar, dan encoder belum aktif pada build ini; elemen di atas adalah editor preview yang bisa diuji.", color = Muted, fontSize = 10.sp)
    }
    if (addDialog) AlertDialog(onDismissRequest = { addDialog = false }, title = { Text("Add source") },
        text = { Column { sourceTypes.forEach { type ->
            TextButton(onClick = { add(type); addDialog = false }, modifier = Modifier.fillMaxWidth()) {
                Icon(iconFor(type), null, tint = Accent); Spacer(Modifier.width(9.dp)); Text(type, modifier = Modifier.weight(1f)); Icon(Icons.Default.Add, null)
            }
        } } },
        confirmButton = { TextButton(onClick = { addDialog = false }) { Text("Close") } }, containerColor = Panel)
}

private fun iconFor(type: String) = when (type) {
    "Game / Screen" -> Icons.Default.PhoneAndroid
    "Camera" -> Icons.Default.Videocam
    "Image / Logo" -> Icons.Default.Image
    "Text" -> Icons.Default.TextFields
    "Alert" -> Icons.Default.Notifications
    else -> Icons.Default.Layers
}
