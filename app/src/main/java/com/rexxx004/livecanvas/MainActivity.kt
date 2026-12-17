package com.rexxx004.livecanvas

import android.os.Bundle
import android.os.Build
import android.media.MediaCodecList
import android.media.MediaFormat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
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

private fun scanDeviceCapabilities(): List<String> {
    val lines = mutableListOf<String>()
    lines += "Device: ${Build.MANUFACTURER} ${Build.MODEL}"
    lines += "Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
    val codecs = try { MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { it.isEncoder } } catch (_: Exception) { emptyList() }
    fun inspect(mime: String, label: String) {
        val matches = codecs.filter { info -> info.supportedTypes.any { it.equals(mime, true) } }
        if (matches.isEmpty()) {
            lines += "$label: tidak ditemukan"
            return
        }
        val hardware = matches.filter { !it.name.startsWith("OMX.google.", true) && !it.name.startsWith("c2.android.", true) }
        val sizes = matches.mapNotNull { info ->
            try {
                val caps = info.getCapabilitiesForType(mime).videoCapabilities
                val supports720 = caps?.areSizeAndRateSupported(1280, 720, 30.0) == true
                val supports1080 = caps?.areSizeAndRateSupported(1920, 1080, 30.0) == true
                "${info.name}: 720p30=${if (supports720) "yes" else "no"}, 1080p30=${if (supports1080) "yes" else "no"}"
            } catch (_: Exception) { null }
        }
        lines += "$label: tersedia"
        lines += "  Hardware/vendor encoder: ${if (hardware.isNotEmpty()) "ada" else "tidak terdeteksi"}"
        lines += sizes.take(3).map { "  $it" }
    }
    inspect(MediaFormat.MIMETYPE_VIDEO_AVC, "H.264")
    inspect(MediaFormat.MIMETYPE_VIDEO_HEVC, "H.265")
    val aac = codecs.any { info -> info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_AUDIO_AAC, true) } }
    lines += "AAC audio encoder: ${if (aac) "tersedia" else "tidak ditemukan"}"
    lines += "Catatan: hasil ini memeriksa dukungan codec, bukan uji performa atau suhu saat LIVE."
    return lines
}

private val Bg = Color(0xFF0B0F16)
private val Panel = Color(0xFF171E2A)
private val Accent = Color(0xFF8B6CFF)
private val Muted = Color(0xFF929DB0)
private val sourceTypes = listOf("Screen Capture", "Game Capture", "Browser Source", "Camera", "Image / Logo", "Text", "Alert", "Background")

private class Layer(val id: Int, val type: String) {
    var detail by mutableStateOf("")
    val title get() = when (type) {
        "Text" -> "Your text"
        "Screen Capture", "Game Capture" -> "$type • MediaProjection permission required"
        "Browser Source" -> if (detail.isBlank()) "BROWSER • URL belum diatur" else detail
        "Camera" -> "CAMERA • permission required"
        "Image / Logo" -> "IMAGE • choose file next"
        "Alert" -> "NEW FOLLOWER • preview"
        else -> "BACKGROUND"
    }
    var x by mutableFloatStateOf(.08f)
    var y by mutableFloatStateOf(.12f)
    var visible by mutableStateOf(true)
}

private class OverlayPreset(var name: String, var width: Int = 1080, var height: Int = 1920) { val layers = mutableStateListOf<Layer>() }
private data class LayerSnapshot(val id: Int, val type: String, val detail: String, val x: Float, val y: Float, val visible: Boolean)
private data class EditorSnapshot(val width: Int, val height: Int, val layers: List<LayerSnapshot>)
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
    val presets = remember { mutableStateListOf(OverlayPreset("Main")) }
    var activePresetIndex by remember { mutableIntStateOf(0) }
    val activePreset = presets[activePresetIndex.coerceIn(0, presets.lastIndex)]
    val layers = activePreset.layers
    var nextId by remember { mutableIntStateOf(1) }
    var selected by remember { mutableIntStateOf(-1) }
    var streamMode by remember { mutableStateOf("TikTok account") }
    var rtmpUrl by remember { mutableStateOf("") }
    var streamKey by remember { mutableStateOf("") }
    var revealKey by remember { mutableStateOf(false) }
    var outputResolution by remember { mutableStateOf("720p") }
    var fps by remember { mutableStateOf("30") }
    var bitrate by remember { mutableStateOf("4500") }
    var codec by remember { mutableStateOf("H.264") }
    var encoder by remember { mutableStateOf("Auto") }
    var deviceReport by remember { mutableStateOf<List<String>>(emptyList()) }
    var deviceTestExpanded by remember { mutableStateOf(false) }
    var micVolume by remember { mutableFloatStateOf(.8f) }
    var gameVolume by remember { mutableFloatStateOf(.8f) }
    var musicVolume by remember { mutableFloatStateOf(.45f) }
    var micMuted by remember { mutableStateOf(false) }
    var gameMuted by remember { mutableStateOf(false) }
    var musicMuted by remember { mutableStateOf(false) }
    var audioMixerExpanded by remember { mutableStateOf(false) }
    var micFiltersExpanded by remember { mutableStateOf(false) }
    var noiseReduction by remember { mutableStateOf(true) }
    var noiseGate by remember { mutableStateOf(false) }
    var compressor by remember { mutableStateOf(false) }
    var limiter by remember { mutableStateOf(false) }
    var micGain by remember { mutableFloatStateOf(.5f) }
    var noiseReductionLevel by remember { mutableFloatStateOf(.65f) }
    var noiseGateLevel by remember { mutableFloatStateOf(.35f) }
    var compressorLevel by remember { mutableFloatStateOf(.5f) }

    MaterialTheme(colorScheme = darkColorScheme(background = Bg, surface = Panel, primary = Accent)) {
        Scaffold(containerColor = Bg, bottomBar = {
            if (tab != "Editor") NavigationBar(containerColor = Panel) {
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
            Column(Modifier.fillMaxSize().padding(pad).then(if (tab == "Editor") Modifier else Modifier.padding(horizontal = 15.dp, vertical = 10.dp))) {
                if (tab != "Editor") Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("PROJECT GEO", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Black)
                        Text("Mobile live streaming studio", color = Muted, fontSize = 11.sp)
                    }
                    Text("BETA", color = Accent, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                }
                if (tab != "Editor") Spacer(Modifier.height(13.dp))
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
                        w, h, layers, selected, presets.toList(), activePresetIndex,
                        onBack = { tab = "Studio" },
                        onRestore = { snap ->
                            activePreset.width = snap.width; activePreset.height = snap.height; w = snap.width; h = snap.height
                            layers.clear()
                            snap.layers.forEach { item -> layers.add(Layer(item.id, item.type).also { it.detail = item.detail; it.x = item.x; it.y = item.y; it.visible = item.visible }) }
                        },
                        onRenamePreset = { i, name -> presets.getOrNull(i)?.name = name },
                        onPreset = { i -> activePresetIndex = i; w = presets[i].width; h = presets[i].height; selected = -1 },
                        onNewPreset = { name -> presets.add(OverlayPreset(name.ifBlank { "Overlay ${presets.size + 1}" })); activePresetIndex = presets.lastIndex; w = activePreset.width; h = activePreset.height; selected = -1 },
                        onDuplicate = {
                            val cp = OverlayPreset("${activePreset.name} Copy", w, h)
                            activePreset.layers.forEach { oldLayer -> cp.layers.add(Layer(nextId++, oldLayer.type).also { it.x = oldLayer.x; it.y = oldLayer.y; it.visible = oldLayer.visible }) }
                            presets.add(cp); activePresetIndex = presets.lastIndex; selected = -1
                        },
                        onDeletePreset = { if (presets.size > 1) { presets.removeAt(activePresetIndex); activePresetIndex = (activePresetIndex - 1).coerceAtLeast(0); w = presets[activePresetIndex].width; h = presets[activePresetIndex].height; selected = -1 } },
                        onResolution = { nw, nh -> w = nw; h = nh; activePreset.width = nw; activePreset.height = nh },
                        add = { source -> val type = source.substringBefore("|"); layers.add(Layer(nextId++, type).also { it.detail = source.substringAfter("|", ""); selected = it.id }) },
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
                        Text("TIKTOK LIVE EVENTS", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Surface(color = Panel, shape = RoundedCornerShape(11.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text("Event connection: Not connected", color = Color(0xFFFFC16B), fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                listOf("Gift / Coins", "New follower", "Like / interaction", "Share").forEach { event ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Notifications, null, tint = Accent, modifier = Modifier.size(17.dp))
                                        Spacer(Modifier.width(8.dp)); Text(event, color = Color.White, fontSize = 11.sp)
                                        Spacer(Modifier.weight(1f)); Text("Waiting for official API", color = Muted, fontSize = 9.sp)
                                    }
                                }
                                Text("Event preview is placeholder until TikTok LIVE Events access is approved and connected.", color = Muted, fontSize = 10.sp)
                            }
                        }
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
                        Surface(color = Panel, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Test Device", color = Color.White, fontWeight = FontWeight.SemiBold)
                                        Text("Periksa dukungan encoder dan codec HP", color = Muted, fontSize = 10.sp)
                                    }
                                    Button(onClick = { deviceReport = scanDeviceCapabilities(); deviceTestExpanded = true }) { Text("SCAN") }
                                }
                                if (deviceTestExpanded) {
                                    Divider(color = Color(0xFF30394A), modifier = Modifier.padding(vertical = 8.dp))
                                    deviceReport.forEach { Text(it, color = if (it.startsWith("Catatan:")) Muted else Color.White, fontSize = 10.sp) }
                                    TextButton(onClick = { deviceTestExpanded = false }) { Text("Tutup hasil") }
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text("VIDEO OUTPUT", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        Surface(color = Panel, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text("Resolution", color = Muted, fontSize = 11.sp)
                                Row { listOf("480p", "720p", "1080p").forEach { FilterChip(outputResolution == it, { outputResolution = it }, label = { Text(it) }) } }
                                Spacer(Modifier.height(5.dp))
                                Text("Frame rate", color = Muted, fontSize = 11.sp)
                                Row { listOf("30", "60").forEach { FilterChip(fps == it, { fps = it }, label = { Text("$it FPS") }) } }
                                OutlinedTextField(bitrate, { bitrate = it.filter(Char::isDigit).take(5) }, label = { Text("Bitrate (kbps)") }, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                                Spacer(Modifier.height(8.dp))
                                Text("Codec", color = Muted, fontSize = 11.sp)
                                Row { listOf("H.264", "H.265").forEach { FilterChip(codec == it, { codec = it }, label = { Text(it) }) } }
                                Text("Encoder", color = Muted, fontSize = 11.sp)
                                Row { listOf("Auto", "Hardware", "Software").forEach { FilterChip(encoder == it, { encoder = it }, label = { Text(it) }) } }
                                Text("Pengaturan output; dukungan codec bergantung pada perangkat.", color = Muted, fontSize = 10.sp)
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Text("AUDIO MIXER", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        Surface(color = Panel, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Audio Mixer", color = Color.White, fontWeight = FontWeight.SemiBold)
                                        Text("Microphone, game audio, music", color = Muted, fontSize = 10.sp)
                                    }
                                    TextButton(onClick = { audioMixerExpanded = !audioMixerExpanded }) {
                                        Text(if (audioMixerExpanded) "Tutup" else "Buka")
                                        Icon(if (audioMixerExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                                    }
                                }
                                if (audioMixerExpanded) {
                                    @Composable
                                    fun mixerChannel(label: String, value: Float, muted: Boolean, onValue: (Float) -> Unit, onMute: () -> Unit) {
                                        Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(label, color = Color.White, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                                                Text("\${(value * 100).toInt()}%", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                TextButton(onClick = onMute) { Text(if (muted) "UNMUTE" else "MUTE") }
                                            }
                                            Slider(value = value, onValueChange = onValue, enabled = !muted)
                                        }
                                    }
                                    mixerChannel("Microphone", micVolume, micMuted, { micVolume = it }, { micMuted = !micMuted })
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                        Text("Microphone filters", color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                        TextButton(onClick = { micFiltersExpanded = !micFiltersExpanded }) {
                                            Text(if (micFiltersExpanded) "Tutup" else "Atur")
                                            Icon(if (micFiltersExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                                        }
                                    }
                                    if (micFiltersExpanded) {
                                        Text("Noise Reduction", color = Muted, fontSize = 11.sp)
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Checkbox(checked = noiseReduction, onCheckedChange = { noiseReduction = it })
                                            Text("Aktif", color = Color.White, modifier = Modifier.weight(1f))
                                            Text("\${(noiseReductionLevel * 100).toInt()}%", color = Accent, fontSize = 11.sp)
                                        }
                                        Slider(value = noiseReductionLevel, onValueChange = { noiseReductionLevel = it }, enabled = noiseReduction)
                                        Divider(color = Color(0xFF30394A))
                                        Text("Noise Gate", color = Muted, fontSize = 11.sp)
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Checkbox(checked = noiseGate, onCheckedChange = { noiseGate = it })
                                            Text("Aktif", color = Color.White, modifier = Modifier.weight(1f))
                                            Text("\${(noiseGateLevel * 100).toInt()}%", color = Accent, fontSize = 11.sp)
                                        }
                                        Slider(value = noiseGateLevel, onValueChange = { noiseGateLevel = it }, enabled = noiseGate)
                                        Divider(color = Color(0xFF30394A))
                                        Text("Compressor", color = Muted, fontSize = 11.sp)
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Checkbox(checked = compressor, onCheckedChange = { compressor = it })
                                            Text("Aktif", color = Color.White, modifier = Modifier.weight(1f))
                                            Text("\${(compressorLevel * 100).toInt()}%", color = Accent, fontSize = 11.sp)
                                        }
                                        Slider(value = compressorLevel, onValueChange = { compressorLevel = it }, enabled = compressor)
                                        Divider(color = Color(0xFF30394A))
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text("Limiter", color = Color.White, modifier = Modifier.weight(1f))
                                            Checkbox(checked = limiter, onCheckedChange = { limiter = it })
                                        }
                                        Text("Mic Gain", color = Muted, fontSize = 11.sp)
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Slider(value = micGain, onValueChange = { micGain = it }, modifier = Modifier.weight(1f))
                                            Text("\${(micGain * 100).toInt()}%", color = Accent, fontSize = 11.sp)
                                        }
                                        Text("Filter UI saja; efek audio nyata perlu audio processing engine.", color = Muted, fontSize = 10.sp)
                                    }
                                    Divider(color = Color(0xFF30394A), modifier = Modifier.padding(vertical = 8.dp))
                                    mixerChannel("Game audio", gameVolume, gameMuted, { gameVolume = it }, { gameMuted = !gameMuted })
                                    mixerChannel("Music", musicVolume, musicMuted, { musicVolume = it }, { musicMuted = !musicMuted })
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text("Mixer dan filter masih kontrol UI; pemrosesan audio sungguhan belum aktif.", color = Muted, fontSize = 10.sp)
                        Spacer(Modifier.height(12.dp))
                        Text("Project GEO • 0.3.0-dev", color = Muted, fontSize = 11.sp)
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Editor(
    width: Int, height: Int, layers: List<Layer>, selected: Int,
    presets: List<OverlayPreset>, activePresetIndex: Int,
    onBack: () -> Unit, onRestore: (EditorSnapshot) -> Unit, onPreset: (Int) -> Unit, onNewPreset: (String) -> Unit,
    onRenamePreset: (Int, String) -> Unit,
    onDuplicate: () -> Unit, onDeletePreset: () -> Unit, onResolution: (Int, Int) -> Unit,
    add: (String) -> Unit, select: (Int) -> Unit, move: (Int, Float, Float) -> Unit,
    toggle: (Int) -> Unit, delete: (Int) -> Unit, reorder: (Int, Int) -> Unit
) {
    var editing by remember { mutableStateOf(false) }
    var addDialog by remember { mutableStateOf(false) }
    var browserUrl by remember { mutableStateOf("https://") }
    var presetDialog by remember { mutableStateOf(false) }
    var presetName by remember { mutableStateOf("") }
    var renameDialog by remember { mutableStateOf(false) }
    var renameIndex by remember { mutableIntStateOf(-1) }
    var renameText by remember { mutableStateOf("") }
    var menuIndex by remember { mutableIntStateOf(-1) }
    var sizeDialog by remember { mutableStateOf(false) }
    var widthText by remember(width) { mutableStateOf(width.toString()) }
    var heightText by remember(height) { mutableStateOf(height.toString()) }
    val density = LocalDensity.current.density
    val undoStack = remember(activePresetIndex) { mutableStateListOf<EditorSnapshot>() }
    val redoStack = remember(activePresetIndex) { mutableStateListOf<EditorSnapshot>() }
    fun capture() = EditorSnapshot(width, height, layers.map { LayerSnapshot(it.id, it.type, it.detail, it.x, it.y, it.visible) })
    fun checkpoint() {
        undoStack.add(capture())
        if (undoStack.size > 50) undoStack.removeAt(0)
        redoStack.clear()
    }
    fun undoEdit() {
        if (undoStack.isNotEmpty()) {
            redoStack.add(capture())
            onRestore(undoStack.removeAt(undoStack.lastIndex))
        }
    }
    fun redoEdit() {
        if (redoStack.isNotEmpty()) {
            undoStack.add(capture())
            onRestore(redoStack.removeAt(redoStack.lastIndex))
        }
    }
    BackHandler(enabled = true) {
        if (editing) editing = false else onBack()
    }

    if (!editing) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Overlay presets", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                    Text("Pilih preset untuk mengedit. Tahan kartu untuk opsi lainnya.", color = Muted, fontSize = 11.sp)
                }
                FilledTonalIconButton(onClick = { presetName = ""; presetDialog = true }) { Icon(Icons.Default.Add, "Create preset") }
            }
            Spacer(Modifier.height(14.dp))
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                presets.forEachIndexed { i, preset ->
                    Surface(
                        color = if (i == activePresetIndex) Color(0xFF292342) else Panel,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                            .combinedClickable(onClick = { onPreset(i); editing = true }, onLongClick = { menuIndex = i })
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            BoxWithConstraints(Modifier.width(94.dp).height(126.dp).background(Color(0xFF070A10), RoundedCornerShape(8.dp)).padding(7.dp), contentAlignment = Alignment.Center) {
                                val ratio = (preset.width.toFloat() / preset.height.toFloat()).coerceIn(.1f, 10f)
                                val ph = maxHeight.coerceAtMost(maxWidth / ratio)
                                val pw = ph * ratio
                                Box(Modifier.width(pw).height(ph).background(Color(0xFF1B2635), RoundedCornerShape(4.dp)).clipToBounds()) {
                                    preset.layers.filter { it.visible }.forEach { layer ->
                                        Box(Modifier.offset(x = (layer.x * pw.value).dp, y = (layer.y * ph.value).dp).background(Accent.copy(alpha = .9f), RoundedCornerShape(2.dp)).padding(horizontal = 2.dp, vertical = 1.dp)) {
                                            Text(when (layer.type) { "Text" -> "TXT"; "Browser Source" -> "WEB"; "Camera" -> "CAM"; "Screen Capture", "Game Capture" -> "GAME"; else -> "OBJ" }, color = Color.White, fontSize = 5.sp, maxLines = 1)
                                        }
                                    }
                                    if (preset.layers.isEmpty()) Text("EMPTY", color = Muted, fontSize = 6.sp, modifier = Modifier.align(Alignment.Center))
                                }
                            }
                            Spacer(Modifier.width(13.dp))
                            Column(Modifier.weight(1f)) {
                                Text(preset.name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                Text("\${preset.width} × \${preset.height} px", color = Muted, fontSize = 10.sp)
                                Text("\${preset.layers.size} overlay elements", color = Muted, fontSize = 10.sp)
                                if (i == activePresetIndex) { Spacer(Modifier.height(5.dp)); Text("ACTIVE", color = Accent, fontSize = 9.sp, fontWeight = FontWeight.Bold) }
                            }
                            Icon(Icons.Default.ChevronRight, null, tint = Muted)
                        }
                    }
                }
            }
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { editing = false }) { Icon(Icons.Default.ArrowBack, "Exit editor", tint = Color.White) }
                Column(Modifier.weight(1f)) {
                    Text(presets.getOrNull(activePresetIndex)?.name ?: "Overlay editor", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text("CANVAS • $width × $height", color = Muted, fontSize = 9.sp)
                }
                IconButton(onClick = { undoEdit() }, enabled = undoStack.isNotEmpty()) { Icon(Icons.Default.Undo, "Undo", tint = if (undoStack.isNotEmpty()) Color.White else Muted) }
                IconButton(onClick = { redoEdit() }, enabled = redoStack.isNotEmpty()) { Icon(Icons.Default.Redo, "Redo", tint = if (redoStack.isNotEmpty()) Color.White else Muted) }
                IconButton(onClick = { addDialog = true }) { Icon(Icons.Default.Add, "Add element", tint = Color.White) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("OVERLAY CANVAS", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = { widthText = width.toString(); heightText = height.toString(); sizeDialog = true }) { Text("SIZE") }
                Text("\${layers.size} layers", color = Muted, fontSize = 10.sp)
            }
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).background(Color(0xFF070A10)).padding(4.dp), contentAlignment = Alignment.Center) {
                val ratio = (width.toFloat() / height.toFloat()).coerceIn(.1f, 10f)
                val ch = maxHeight.coerceAtMost(maxWidth / ratio)
                val cw = ch * ratio
                Box(Modifier.width(cw).height(ch).background(Color(0xFF1B2635), RoundedCornerShape(7.dp)).border(1.dp, Accent, RoundedCornerShape(7.dp)).clipToBounds()) {
                    Text("$width × $height", color = Muted, fontSize = 8.sp, modifier = Modifier.align(Alignment.TopStart).padding(4.dp))
                    layers.forEach { layer -> if (layer.visible) Surface(
                        color = if (selected == layer.id) Accent else Color(0xDD111827), shape = RoundedCornerShape(5.dp),
                        modifier = Modifier.offset(x = (layer.x * cw.value).dp, y = (layer.y * ch.value).dp).border(1.dp, Color.White.copy(alpha = .65f), RoundedCornerShape(5.dp))
                            .pointerInput(layer.id, cw, ch) { detectDragGestures(onDragStart = { checkpoint() }) { change, drag -> change.consume(); move(layer.id, drag.x / density / cw.value, drag.y / density / ch.value) } }
                    ) { Text(layer.title, color = Color.White, fontSize = 9.sp, modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp)) } }
                    if (layers.isEmpty()) Text("Tap + to add overlay elements", color = Muted, fontSize = 10.sp, modifier = Modifier.align(Alignment.Center))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) { Text("LAYERS", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)); Text("Select a layer to manage it", color = Muted, fontSize = 9.sp) }
            Column(Modifier.fillMaxWidth().heightIn(max = 158.dp).verticalScroll(rememberScrollState())) {
                layers.forEachIndexed { i, layer ->
                    Surface(color = if (selected == layer.id) Color(0xFF292342) else Panel, shape = RoundedCornerShape(9.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(horizontal = 4.dp, vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { select(layer.id) }) { Icon(iconFor(layer.type), null, tint = Accent) }
                            Column(Modifier.weight(1f)) { Text(layer.type, color = Color.White, fontSize = 11.sp); Text(layer.title, color = Muted, fontSize = 9.sp, maxLines = 1) }
                            IconButton(onClick = { checkpoint(); reorder(layer.id, -1) }, enabled = i > 0) { Icon(Icons.Default.KeyboardArrowUp, null, tint = Muted) }
                            IconButton(onClick = { checkpoint(); reorder(layer.id, 1) }, enabled = i < layers.lastIndex) { Icon(Icons.Default.KeyboardArrowDown, null, tint = Muted) }
                            IconButton(onClick = { checkpoint(); toggle(layer.id) }) { Icon(if (layer.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff, null, tint = Muted) }
                            IconButton(onClick = { checkpoint(); delete(layer.id) }) { Icon(Icons.Default.Delete, null, tint = Color(0xFFFF8585)) }
                        }
                    }
                }
            }
        }
    }

    if (menuIndex >= 0) AlertDialog(onDismissRequest = { menuIndex = -1 }, title = { Text(presets.getOrNull(menuIndex)?.name ?: "Preset options") },
        text = { Column {
            TextButton(onClick = { onPreset(menuIndex); menuIndex = -1 }) { Text("Set as active preset") }
            TextButton(onClick = { renameIndex = menuIndex; renameText = presets.getOrNull(menuIndex)?.name ?: ""; renameDialog = true; menuIndex = -1 }) { Text("Rename") }
            TextButton(onClick = { onPreset(menuIndex); onDuplicate(); menuIndex = -1 }) { Text("Duplicate") }
            TextButton(onClick = { onPreset(menuIndex); onDeletePreset(); menuIndex = -1 }, enabled = presets.size > 1) { Text("Delete", color = Color(0xFFFF8585)) }
        } }, confirmButton = { TextButton(onClick = { menuIndex = -1 }) { Text("Close") } }, containerColor = Panel)
    if (presetDialog) AlertDialog(onDismissRequest = { presetDialog = false }, title = { Text("Create overlay preset") },
        text = { OutlinedTextField(presetName, { presetName = it }, label = { Text("Preset name") }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onNewPreset(presetName); presetDialog = false }) { Text("Create") } },
        dismissButton = { TextButton(onClick = { presetDialog = false }) { Text("Cancel") } }, containerColor = Panel)
    if (renameDialog) AlertDialog(onDismissRequest = { renameDialog = false }, title = { Text("Rename preset") },
        text = { OutlinedTextField(renameText, { renameText = it }, label = { Text("Preset name") }, singleLine = true) },
        confirmButton = { TextButton(onClick = { if (renameText.isNotBlank()) onRenamePreset(renameIndex, renameText.trim()); renameDialog = false }) { Text("Save name") } },
        dismissButton = { TextButton(onClick = { renameDialog = false }) { Text("Cancel") } }, containerColor = Panel)
    if (sizeDialog) AlertDialog(onDismissRequest = { sizeDialog = false }, title = { Text("Canvas size") },
        text = { Column {
            OutlinedTextField(widthText, { widthText = it.filter(Char::isDigit).take(4) }, label = { Text("Width") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            OutlinedTextField(heightText, { heightText = it.filter(Char::isDigit).take(4) }, label = { Text("Height") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        } },
        confirmButton = { TextButton(onClick = { val nw = widthText.toIntOrNull(); val nh = heightText.toIntOrNull(); if (nw != null && nh != null && nw in 1..7680 && nh in 1..7680) { checkpoint(); onResolution(nw, nh); sizeDialog = false } }) { Text("Apply") } },
        dismissButton = { TextButton(onClick = { sizeDialog = false }) { Text("Cancel") } }, containerColor = Panel)
    if (addDialog) AlertDialog(onDismissRequest = { addDialog = false }, title = { Text("Add overlay element") },
        text = { Column {
            sourceTypes.forEach { type -> TextButton(onClick = { if (type != "Browser Source") { checkpoint(); add(type); addDialog = false } }, modifier = Modifier.fillMaxWidth()) { Icon(iconFor(type), null, tint = Accent); Spacer(Modifier.width(9.dp)); Text(type, modifier = Modifier.weight(1f)); Icon(Icons.Default.Add, null) } }
            OutlinedTextField(browserUrl, { browserUrl = it }, label = { Text("Browser URL (donation / alert widget)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            TextButton(onClick = { checkpoint(); add("Browser Source|$browserUrl"); addDialog = false }, enabled = browserUrl.startsWith("https://") || browserUrl.startsWith("http://")) { Text("Add Browser Source") }
        } }, confirmButton = { TextButton(onClick = { addDialog = false }) { Text("Close") } }, containerColor = Panel)
}
private fun iconFor(type: String) = when (type) {
    "Game / Screen", "Screen Capture", "Game Capture" -> Icons.Default.PhoneAndroid
    "Browser Source" -> Icons.Default.Language
    "Camera" -> Icons.Default.Videocam
    "Image / Logo" -> Icons.Default.Image
    "Text" -> Icons.Default.TextFields
    "Alert" -> Icons.Default.Notifications
    else -> Icons.Default.Layers
}
