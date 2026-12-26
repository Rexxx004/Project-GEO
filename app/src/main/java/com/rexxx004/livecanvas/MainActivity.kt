package com.geozen.live

import android.os.Bundle
import android.util.Base64
import android.widget.Toast
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.lifecycle.lifecycleScope
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.content.Intent
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.EncodeHintType
import com.google.zxing.BarcodeFormat
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import android.provider.MediaStore
import android.content.ContentValues
import android.net.Uri
import android.webkit.WebView
import androidx.compose.ui.viewinterop.AndroidView
import android.app.Activity
import android.media.projection.MediaProjectionManager
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.geozen.live.audio.GeozenMusicPcmBus
import android.os.Build
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.io.PrintWriter
import java.io.StringWriter
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.core.view.WindowCompat
import com.geozen.live.ui.components.GeozenBrandMark
import com.geozen.live.ui.components.GeozenCard
import com.geozen.live.ui.components.GeozenMusicWidgetPreview
import com.geozen.live.ui.components.GeozenPremiumSplashScreen
import com.geozen.live.ui.components.GeozenStatusPill
import com.geozen.live.ui.components.MusicAccentQuickRow
import com.geozen.live.ui.components.MusicWidgetStylePicker
import com.geozen.live.ui.theme.GeozenDisplayFont
import com.geozen.live.ui.theme.GeozenMonoFont
import com.geozen.live.ui.theme.GeozenTheme
import com.geozen.live.ui.theme.buildGeozenPalette
import com.geozen.live.ui.theme.geozenAccentColor
import org.json.JSONObject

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
                val supports480 = caps?.let { it.areSizeAndRateSupported(854, 480, 30.0) || it.areSizeAndRateSupported(480, 854, 30.0) } == true
                val supports720 = caps?.let { it.areSizeAndRateSupported(1280, 720, 30.0) || it.areSizeAndRateSupported(720, 1280, 30.0) } == true
                val supports1080 = caps?.let { it.areSizeAndRateSupported(1920, 1080, 30.0) || it.areSizeAndRateSupported(1080, 1920, 30.0) } == true
                val supports72060 = caps?.let { it.areSizeAndRateSupported(1280, 720, 60.0) || it.areSizeAndRateSupported(720, 1280, 60.0) } == true
                val supports108060 = caps?.let { it.areSizeAndRateSupported(1920, 1080, 60.0) || it.areSizeAndRateSupported(1080, 1920, 60.0) } == true
                "${info.name}: 480p30=${if (supports480) "yes" else "no"}, 720p30=${if (supports720) "yes" else "no"}, 1080p30=${if (supports1080) "yes" else "no"}, 720p60=${if (supports72060) "yes" else "no"}, 1080p60=${if (supports108060) "yes" else "no"}"
            } catch (_: Exception) { null }
        }
        lines += "$label: tersedia"
        lines += "  Hardware/vendor encoder: ${if (hardware.isNotEmpty()) "ada" else "tidak terdeteksi"}"
        lines += sizes.take(6).map { "  $it" }
    }
    inspect(MediaFormat.MIMETYPE_VIDEO_AVC, "H.264")
    inspect(MediaFormat.MIMETYPE_VIDEO_HEVC, "H.265")
    val aac = codecs.any { info -> info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_AUDIO_AAC, true) } }
    lines += "AAC audio encoder: ${if (aac) "tersedia" else "tidak ditemukan"}"

    val h264Candidates = codecs.filter { info ->
        info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, true) }
    }.sortedBy { info ->
        if (info.name.startsWith("OMX.google.", true) || info.name.startsWith("c2.android.", true)) 1 else 0
    }
    val smokeResult = h264Candidates.firstNotNullOfOrNull { info ->
        val codecCapabilities = runCatching { info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC) }.getOrNull()
            ?: return@firstNotNullOfOrNull null
        val caps = codecCapabilities.videoCapabilities ?: return@firstNotNullOfOrNull null
        val dimensions = listOf(720 to 1280, 1280 to 720).firstOrNull { (width, height) ->
            runCatching { caps.areSizeAndRateSupported(width, height, 30.0) }.getOrDefault(false) &&
                codecCapabilities.colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
        } ?: return@firstNotNullOfOrNull null
        val result = runCatching {
            val codec = MediaCodec.createByCodecName(info.name)
            var inputSurface: android.view.Surface? = null
            var started = false
            try {
                val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, dimensions.first, dimensions.second).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                    setInteger(MediaFormat.KEY_BIT_RATE, 2_500_000)
                    setInteger(MediaFormat.KEY_FRAME_RATE, 30)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
                }
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                inputSurface = codec.createInputSurface()
                codec.start()
                started = true
                "berhasil • ${dimensions.first}×${dimensions.second} @30 FPS • ${info.name}"
            } finally {
                if (started) runCatching { codec.stop() }
                runCatching { inputSurface?.release() }
                runCatching { codec.release() }
            }
        }.getOrElse { "gagal • ${info.name}: ${it.message ?: "konfigurasi ditolak"}" }
        return@firstNotNullOfOrNull result
    }
    lines += "Uji encoder H.264 configure/start: ${smokeResult ?: "tidak ada encoder surface 720p30 yang cocok"}"
    lines += "Catatan: uji encoder ini hanya smoke test konfigurasi/start tanpa frame nyata; bukan benchmark FPS, panas, atau kestabilan LIVE jangka panjang."
    return lines
}

private var Bg by mutableStateOf(Color(0xFF0B0F16))
private var Panel by mutableStateOf(Color(0xFF171E2A))
private var Accent by mutableStateOf(Color(0xFFE0B15A))
private var Muted by mutableStateOf(Color(0xFF929DB0))
private var UiText by mutableStateOf(Color.White)
private val sourceTypes = listOf("Screen Capture", "Camera", "Browser Source", "Image / Logo", "Text", "Running Text", "LIVE Alert", "Music Widget", "Song Request", "Shape / Panel")

private class Layer(val id: Int, val type: String) {
    var detail by mutableStateOf("")
    val title get() = when (type) {
        "Text" -> "Your text"
        "Screen Capture", "Game Capture" -> "$type • MediaProjection permission required"
        "Camera" -> if (detail.equals("back", true) || detail.equals("rear", true)) "CAMERA • Rear lens" else "CAMERA • Front lens"
        "Shape / Panel" -> "Shape panel"
        "Browser Source" -> if (detail.isBlank()) {
            "BROWSER • URL belum diatur"
        } else {
            "BROWSER • ${android.net.Uri.parse(detail).host ?: "URL tersimpan"}"
        }
        "Image / Logo" -> "IMAGE • PNG / JPG / GIF"
        "LIVE Alert" -> "LIVE ALERT • Gift / Follow / Like / Share / Comment / Join / Subscribe / Goal / PK"
        "Running Text" -> if (detail.isBlank()) "LIVE • Running Text" else detail
        "Music Widget" -> "MUSIC • Now Playing / Queue / Requests"
        "Song Request" -> "SONG REQUEST • Now Playing / Up Next"
        else -> "BACKGROUND"
    }
    var x by mutableFloatStateOf(.08f)
    var y by mutableFloatStateOf(.12f)
    var width by mutableFloatStateOf(.42f)
    var height by mutableFloatStateOf(.12f)
    var scale by mutableFloatStateOf(1f)
    var rotation by mutableFloatStateOf(0f)
    var opacity by mutableFloatStateOf(1f)
    var textSize by mutableFloatStateOf(18f)
    var textColor by mutableStateOf("#FFFFFF")
    var scrollSpeed by mutableFloatStateOf(35f)
    var scrollDirection by mutableStateOf("Kiri ke kanan")
    var entranceAnimation by mutableStateOf("Fade")
    var exitAnimation by mutableStateOf("Fade")
    var durationSeconds by mutableFloatStateOf(5f)
    var eventGift by mutableStateOf(true)
    var eventFollow by mutableStateOf(true)
    var eventLike by mutableStateOf(false)
    var eventShare by mutableStateOf(false)
    var eventComment by mutableStateOf(false)
    var eventJoin by mutableStateOf(false)
    var eventGiftCombo by mutableStateOf(false)
    var eventSubscribe by mutableStateOf(false)
    var eventQuestion by mutableStateOf(false)
    var eventEmote by mutableStateOf(false)
    var eventGoal by mutableStateOf(false)
    var eventBattle by mutableStateOf(false)
    var eventFanClub by mutableStateOf(false)
    var fontFamily by mutableStateOf("Default")
    var textBold by mutableStateOf(false)
    var textAlignment by mutableStateOf("Kiri")
    var textOutline by mutableStateOf(false)
    var textShadow by mutableStateOf(false)
    var marqueeSeparator by mutableStateOf(" • ")
    var imageFit by mutableStateOf(if (type == "Screen Capture" || type == "Game Capture") "Crop" else "Fit")
    var chromaKeyEnabled by mutableStateOf(false)
    var chromaKeyColor by mutableStateOf("#00FF00")
    var chromaKeyThreshold by mutableFloatStateOf(0.22f)
    var chromaKeySoftness by mutableFloatStateOf(0.10f)
    var webTransparentBackground by mutableStateOf(true)
    var borderColor by mutableStateOf("#E0B15A")
    var borderWidth by mutableFloatStateOf(0f)
    var cornerRadius by mutableFloatStateOf(0f)
    var backgroundColor by mutableStateOf("#101827")
    var gradientEndColor by mutableStateOf("#26364D")
    var alertMessageTemplate by mutableStateOf("{username} • {event}")
    var minimumGiftValue by mutableFloatStateOf(1f)
    var musicShowCover by mutableStateOf(true)
    var musicShowTitle by mutableStateOf(true)
    var musicShowArtist by mutableStateOf(true)
    var musicShowRequester by mutableStateOf(true)
    var musicShowProgress by mutableStateOf(false)
    var musicQueueCount by mutableIntStateOf(3)
    var musicStyle by mutableStateOf("Spotify")
    var musicAccentColor by mutableStateOf("#1DB954")
    var musicBgOpacity by mutableFloatStateOf(0.92f)
    var musicCornerRadius by mutableFloatStateOf(16f)
    var musicShowBadge by mutableStateOf(true)
    var musicShowTime by mutableStateOf(false)
    var musicShowEq by mutableStateOf(true)
    var browserReloadToken by mutableIntStateOf(0)
    var showCapturePreview by mutableStateOf(true)
    var visible by mutableStateOf(true)
    var locked by mutableStateOf(false)
}

private class OverlayPreset(var name: String, var width: Int = 1920, var height: Int = 1080) { val layers = mutableStateListOf<Layer>() }

private fun normalizeCapturePresetLandscape(preset: OverlayPreset) {
    val captures = preset.layers.filter { it.type == "Screen Capture" || it.type == "Game Capture" }
    if (captures.isEmpty()) return

    // Preserve the selected canvas dimensions; only the capture element is made 16:9 landscape.
    val canvasAspect = preset.width.coerceAtLeast(1).toFloat() / preset.height.coerceAtLeast(1).toFloat()
    val frameAspectFactor = canvasAspect / (16f / 9f)
    captures.forEach { layer ->
        val wasFullCanvas = layer.width >= .98f && layer.height >= .98f
        val maxFrameWidth = minOf(.96f, .92f / frameAspectFactor).coerceIn(.08f, 1f)
        val frameWidth = if (wasFullCanvas) maxFrameWidth else layer.width.coerceIn(.08f, maxFrameWidth)
        val frameHeight = (frameWidth * frameAspectFactor).coerceIn(.04f, .92f)
        layer.width = frameWidth
        layer.height = frameHeight
        if (wasFullCanvas) {
            layer.x = (1f - frameWidth) / 2f
            layer.y = (1f - frameHeight) / 2f
        }
        layer.x = layer.x.coerceIn(0f, (1f - layer.width).coerceAtLeast(0f))
        layer.y = layer.y.coerceIn(0f, (1f - layer.height).coerceAtLeast(0f))
        layer.visible = true
        layer.rotation = 0f
    }
}

private fun outputFrameDimensions(resolution: String, orientation: String): Pair<Int, Int> {
    val shortSide = when (resolution) { "480p" -> 480; "1080p" -> 1080; else -> 720 }
    val longSide = when (resolution) { "480p" -> 854; "1080p" -> 1920; else -> 1280 }
    return if (orientation.equals("Portrait", ignoreCase = true)) shortSide to longSide else longSide to shortSide
}

private fun outputDimensionsForCanvas(resolution: String, canvasWidth: Int, canvasHeight: Int): Pair<Int, Int> {
    val longSide = when (resolution) { "480p" -> 854; "1080p" -> 1920; else -> 1280 }
    val safeWidth = canvasWidth.coerceAtLeast(1)
    val safeHeight = canvasHeight.coerceAtLeast(1)
    val aspect = safeWidth.toFloat() / safeHeight.toFloat()
    val width = if (aspect >= 1f) longSide else (longSide * aspect).toInt()
    val height = if (aspect >= 1f) (longSide / aspect).toInt() else longSide
    return (width.coerceAtLeast(240) / 2 * 2) to (height.coerceAtLeast(240) / 2 * 2)
}


private data class BrowserPreviewState(
    val url: String,
    val reloadToken: Int,
    val transparentBackground: Boolean
)

private fun serializePresets(presets: List<OverlayPreset>): String = org.json.JSONArray().apply {
    presets.forEach { preset ->
        put(JSONObject().put("name", preset.name).put("width", preset.width).put("height", preset.height).put("layers", org.json.JSONArray().apply {
            preset.layers.forEach { layer ->
                put(JSONObject().put("id", layer.id).put("type", layer.type).put("detail", layer.detail)
                    .put("x", layer.x.toDouble()).put("y", layer.y.toDouble()).put("width", layer.width.toDouble()).put("height", layer.height.toDouble())
                    .put("scale", layer.scale.toDouble()).put("rotation", layer.rotation.toDouble()).put("opacity", layer.opacity.toDouble())
                    .put("textSize", layer.textSize.toDouble()).put("textColor", layer.textColor).put("scrollSpeed", layer.scrollSpeed.toDouble())
                    .put("scrollDirection", layer.scrollDirection).put("entranceAnimation", layer.entranceAnimation).put("exitAnimation", layer.exitAnimation)
                    .put("durationSeconds", layer.durationSeconds.toDouble()).put("eventGift", layer.eventGift).put("eventFollow", layer.eventFollow)
                    .put("eventLike", layer.eventLike).put("eventShare", layer.eventShare).put("eventComment", layer.eventComment).put("eventJoin", layer.eventJoin)
                    .put("eventGiftCombo", layer.eventGiftCombo).put("eventSubscribe", layer.eventSubscribe)
                    .put("eventQuestion", layer.eventQuestion).put("eventEmote", layer.eventEmote)
                    .put("eventGoal", layer.eventGoal).put("eventBattle", layer.eventBattle).put("eventFanClub", layer.eventFanClub)
                    .put("fontFamily", layer.fontFamily).put("textBold", layer.textBold).put("textAlignment", layer.textAlignment)
                    .put("textOutline", layer.textOutline).put("textShadow", layer.textShadow).put("marqueeSeparator", layer.marqueeSeparator)
                    .put("imageFit", layer.imageFit).put("chromaKeyEnabled", layer.chromaKeyEnabled)
                    .put("chromaKeyColor", layer.chromaKeyColor).put("chromaKeyThreshold", layer.chromaKeyThreshold.toDouble())
                    .put("chromaKeySoftness", layer.chromaKeySoftness.toDouble()).put("webTransparentBackground", layer.webTransparentBackground)
                    .put("borderColor", layer.borderColor).put("borderWidth", layer.borderWidth.toDouble())
                    .put("cornerRadius", layer.cornerRadius.toDouble()).put("backgroundColor", layer.backgroundColor).put("gradientEndColor", layer.gradientEndColor)
                    .put("alertMessageTemplate", layer.alertMessageTemplate).put("minimumGiftValue", layer.minimumGiftValue.toDouble())
                    .put("musicShowCover", layer.musicShowCover).put("musicShowTitle", layer.musicShowTitle).put("musicShowArtist", layer.musicShowArtist)
                    .put("musicShowRequester", layer.musicShowRequester).put("musicShowProgress", layer.musicShowProgress).put("musicQueueCount", layer.musicQueueCount)
                    .put("musicStyle", layer.musicStyle).put("musicAccentColor", layer.musicAccentColor)
                    .put("musicBgOpacity", layer.musicBgOpacity.toDouble()).put("musicCornerRadius", layer.musicCornerRadius.toDouble())
                    .put("musicShowBadge", layer.musicShowBadge).put("musicShowTime", layer.musicShowTime).put("musicShowEq", layer.musicShowEq)
                    .put("browserReloadToken", layer.browserReloadToken)
                    .put("showCapturePreview", layer.showCapturePreview)
                    .put("visible", layer.visible).put("locked", layer.locked))
            }
        }))
    }
}.toString()
private fun restorePresets(raw: String): List<OverlayPreset> = runCatching {
    val array = org.json.JSONArray(raw)
    buildList {
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val preset = OverlayPreset(obj.optString("name", "Main"), obj.optInt("width", 1920), obj.optInt("height", 1080))
            val items = obj.optJSONArray("layers") ?: org.json.JSONArray()
            for (j in 0 until items.length()) {
                val v = items.getJSONObject(j)
                val savedType = v.optString("type", "Text")
                val type = when (savedType) {
                    "Game Capture" -> "Screen Capture"
                    "Background" -> "Shape / Panel"
                    else -> savedType
                }
                val layer = Layer(v.optInt("id", j + 1), type).also {
                    it.detail = v.optString("detail", ""); it.x = v.optDouble("x", .08).toFloat(); it.y = v.optDouble("y", .12).toFloat()
                    val savedWidth = v.optDouble("width", .42).toFloat()
                    val savedHeight = v.optDouble("height", .12).toFloat()
                    val legacySongRequestSize = type == "Song Request" &&
                        savedWidth > .819f && savedWidth < .821f &&
                        savedHeight > .199f && savedHeight < .201f
                    val legacyMusicWidgetSize = type == "Music Widget" &&
                        savedWidth > .819f && savedWidth < .821f &&
                        savedHeight > .179f && savedHeight < .181f
                    it.width = when {
                        legacySongRequestSize -> .76f
                        legacyMusicWidgetSize -> .48f
                        else -> savedWidth
                    }
                    it.height = when {
                        legacySongRequestSize -> .16f
                        legacyMusicWidgetSize -> .10f
                        else -> savedHeight
                    }
                    when {
                        legacySongRequestSize -> { it.x = .06f; it.y = .76f }
                        legacyMusicWidgetSize -> { it.x = .04f; it.y = .86f }
                    }
                    it.scale = v.optDouble("scale", 1.0).toFloat(); it.rotation = v.optDouble("rotation", 0.0).toFloat(); it.opacity = v.optDouble("opacity", 1.0).toFloat()
                    it.textSize = v.optDouble("textSize", 18.0).toFloat(); it.textColor = v.optString("textColor", "#FFFFFF")
                    it.scrollSpeed = v.optDouble("scrollSpeed", 35.0).toFloat(); it.scrollDirection = v.optString("scrollDirection", "Kiri ke kanan")
                    it.entranceAnimation = v.optString("entranceAnimation", "Fade"); it.exitAnimation = v.optString("exitAnimation", "Fade")
                    it.durationSeconds = v.optDouble("durationSeconds", 5.0).toFloat()
                    it.eventGift = v.optBoolean("eventGift", true); it.eventFollow = v.optBoolean("eventFollow", true); it.eventLike = v.optBoolean("eventLike", false)
                    it.eventShare = v.optBoolean("eventShare", false); it.eventComment = v.optBoolean("eventComment", false); it.eventJoin = v.optBoolean("eventJoin", false)
                    it.eventGiftCombo = v.optBoolean("eventGiftCombo", false); it.eventSubscribe = v.optBoolean("eventSubscribe", false)
                    it.eventQuestion = v.optBoolean("eventQuestion", false); it.eventEmote = v.optBoolean("eventEmote", false)
                    it.eventGoal = v.optBoolean("eventGoal", false); it.eventBattle = v.optBoolean("eventBattle", false); it.eventFanClub = v.optBoolean("eventFanClub", false)
                    it.fontFamily = v.optString("fontFamily", "Default"); it.textBold = v.optBoolean("textBold", false)
                    it.textAlignment = v.optString("textAlignment", "Kiri"); it.textOutline = v.optBoolean("textOutline", false); it.textShadow = v.optBoolean("textShadow", false)
                    it.marqueeSeparator = v.optString("marqueeSeparator", " • "); it.imageFit = v.optString("imageFit", "Fit")
                    it.chromaKeyEnabled = v.optBoolean("chromaKeyEnabled", false)
                    it.chromaKeyColor = v.optString("chromaKeyColor", "#00FF00")
                    it.chromaKeyThreshold = v.optDouble("chromaKeyThreshold", 0.22).toFloat().coerceIn(0.02f, 0.9f)
                    it.chromaKeySoftness = v.optDouble("chromaKeySoftness", 0.10).toFloat().coerceIn(0.01f, 0.5f)
                    it.webTransparentBackground = v.optBoolean("webTransparentBackground", true)
                    it.borderColor = v.optString("borderColor", "#E0B15A"); it.borderWidth = v.optDouble("borderWidth", 0.0).toFloat()
                    it.cornerRadius = v.optDouble("cornerRadius", 0.0).toFloat(); it.backgroundColor = v.optString("backgroundColor", "#101827")
                    it.gradientEndColor = v.optString("gradientEndColor", "#26364D")
                    val savedAlertTemplate = v.optString("alertMessageTemplate", "{username} • {event}")
                    it.alertMessageTemplate = if (savedAlertTemplate == "{username} mengirim {gift}") "{username} • {event}" else savedAlertTemplate
                    it.minimumGiftValue = v.optDouble("minimumGiftValue", 1.0).toFloat()
                    it.musicShowCover = v.optBoolean("musicShowCover", true); it.musicShowTitle = v.optBoolean("musicShowTitle", true)
                    it.musicShowArtist = v.optBoolean("musicShowArtist", true); it.musicShowRequester = v.optBoolean("musicShowRequester", true)
                    it.musicShowProgress = v.optBoolean("musicShowProgress", false); it.musicQueueCount = v.optInt("musicQueueCount", 3)
                    it.musicStyle = if (legacyMusicWidgetSize && v.optString("musicStyle", "Spotify") == "Spotify") "Compact" else v.optString("musicStyle", "Spotify")
                    it.musicAccentColor = v.optString("musicAccentColor", "#1DB954")
                    it.musicBgOpacity = v.optDouble("musicBgOpacity", 0.92).toFloat().coerceIn(0f, 1f)
                    it.musicCornerRadius = v.optDouble("musicCornerRadius", 16.0).toFloat().coerceIn(0f, 48f)
                    it.musicShowBadge = v.optBoolean("musicShowBadge", true)
                    it.musicShowTime = v.optBoolean("musicShowTime", false)
                    it.musicShowEq = v.optBoolean("musicShowEq", true)
                    it.browserReloadToken = v.optInt("browserReloadToken", 0)
                    it.showCapturePreview = v.optBoolean("showCapturePreview", true)
                    it.visible = v.optBoolean("visible", true); it.locked = v.optBoolean("locked", false)
                }
                preset.layers.add(layer)
            }
            normalizeCapturePresetLandscape(preset)
            add(preset)
        }
    }
}.getOrDefault(emptyList())
private data class LayerSnapshot(
    val id: Int, val type: String, val detail: String, val x: Float, val y: Float, val visible: Boolean, val locked: Boolean = false,
    val width: Float = .42f, val height: Float = .12f, val scale: Float = 1f, val rotation: Float = 0f, val opacity: Float = 1f,
    val textSize: Float = 18f, val textColor: String = "#FFFFFF", val scrollSpeed: Float = 35f,
    val scrollDirection: String = "Kiri ke kanan", val entranceAnimation: String = "Fade", val exitAnimation: String = "Fade",
    val durationSeconds: Float = 5f, val eventGift: Boolean = true, val eventFollow: Boolean = true, val eventLike: Boolean = false,
    val eventShare: Boolean = false, val eventComment: Boolean = false, val eventJoin: Boolean = false,
    val fontFamily: String = "Default", val textBold: Boolean = false, val textAlignment: String = "Kiri",
    val textOutline: Boolean = false, val textShadow: Boolean = false, val marqueeSeparator: String = " • ",
    val imageFit: String = "Fit",
    val chromaKeyEnabled: Boolean = false, val chromaKeyColor: String = "#00FF00",
    val chromaKeyThreshold: Float = 0.22f, val chromaKeySoftness: Float = 0.10f,
    val webTransparentBackground: Boolean = true,
    val borderColor: String = "#E0B15A", val borderWidth: Float = 0f, val cornerRadius: Float = 0f,
    val backgroundColor: String = "#101827", val gradientEndColor: String = "#26364D",
    val alertMessageTemplate: String = "{username} • {event}", val minimumGiftValue: Float = 1f,
    val musicShowCover: Boolean = true, val musicShowTitle: Boolean = true, val musicShowArtist: Boolean = true,
    val musicShowRequester: Boolean = true, val musicShowProgress: Boolean = false, val musicQueueCount: Int = 3,
    val musicStyle: String = "Spotify", val musicAccentColor: String = "#1DB954",
    val musicBgOpacity: Float = 0.92f, val musicCornerRadius: Float = 16f,
    val musicShowBadge: Boolean = true, val musicShowTime: Boolean = false, val musicShowEq: Boolean = true,
    val eventGiftCombo: Boolean = false, val eventSubscribe: Boolean = false, val eventQuestion: Boolean = false,
    val eventEmote: Boolean = false, val eventGoal: Boolean = false, val eventBattle: Boolean = false, val eventFanClub: Boolean = false,
    val browserReloadToken: Int = 0,
    val showCapturePreview: Boolean = true
)
private data class EditorSnapshot(val width: Int, val height: Int, val layers: List<LayerSnapshot>)
private fun Layer.toSnapshot() = LayerSnapshot(
    id, type, detail, x, y, visible, locked, width, height, scale, rotation, opacity,
    textSize, textColor, scrollSpeed, scrollDirection, entranceAnimation, exitAnimation, durationSeconds,
    eventGift, eventFollow, eventLike, eventShare, eventComment, eventJoin,
    fontFamily, textBold, textAlignment, textOutline, textShadow, marqueeSeparator,
    imageFit, chromaKeyEnabled, chromaKeyColor, chromaKeyThreshold, chromaKeySoftness,
    webTransparentBackground, borderColor, borderWidth, cornerRadius, backgroundColor, gradientEndColor,
    alertMessageTemplate, minimumGiftValue,
    musicShowCover, musicShowTitle, musicShowArtist, musicShowRequester, musicShowProgress,
    musicQueueCount, musicStyle, musicAccentColor,
    musicBgOpacity, musicCornerRadius, musicShowBadge, musicShowTime, musicShowEq,
    eventGiftCombo, eventSubscribe, eventQuestion, eventEmote, eventGoal, eventBattle, eventFanClub,
    browserReloadToken, showCapturePreview
)

private fun LayerSnapshot.toLayer() = Layer(id, type).also {
    it.detail = detail; it.x = x; it.y = y; it.visible = visible; it.locked = locked
    it.width = width; it.height = height; it.scale = scale; it.rotation = rotation; it.opacity = opacity
    it.textSize = textSize; it.textColor = textColor; it.scrollSpeed = scrollSpeed; it.scrollDirection = scrollDirection
    it.entranceAnimation = entranceAnimation; it.exitAnimation = exitAnimation; it.durationSeconds = durationSeconds
    it.eventGift = eventGift; it.eventFollow = eventFollow; it.eventLike = eventLike
    it.eventShare = eventShare; it.eventComment = eventComment; it.eventJoin = eventJoin
    it.eventGiftCombo = eventGiftCombo; it.eventSubscribe = eventSubscribe; it.eventQuestion = eventQuestion
    it.eventEmote = eventEmote; it.eventGoal = eventGoal; it.eventBattle = eventBattle; it.eventFanClub = eventFanClub
    it.fontFamily = fontFamily; it.textBold = textBold; it.textAlignment = textAlignment
    it.textOutline = textOutline; it.textShadow = textShadow; it.marqueeSeparator = marqueeSeparator
    it.imageFit = imageFit; it.chromaKeyEnabled = chromaKeyEnabled; it.chromaKeyColor = chromaKeyColor
    it.chromaKeyThreshold = chromaKeyThreshold; it.chromaKeySoftness = chromaKeySoftness
    it.webTransparentBackground = webTransparentBackground
    it.borderColor = borderColor; it.borderWidth = borderWidth; it.cornerRadius = cornerRadius
    it.backgroundColor = backgroundColor; it.gradientEndColor = gradientEndColor
    it.alertMessageTemplate = alertMessageTemplate; it.minimumGiftValue = minimumGiftValue
    it.musicShowCover = musicShowCover; it.musicShowTitle = musicShowTitle; it.musicShowArtist = musicShowArtist
    it.musicShowRequester = musicShowRequester; it.musicShowProgress = musicShowProgress; it.musicQueueCount = musicQueueCount
    it.musicStyle = musicStyle; it.musicAccentColor = musicAccentColor
    it.musicBgOpacity = musicBgOpacity; it.musicCornerRadius = musicCornerRadius
    it.musicShowBadge = musicShowBadge; it.musicShowTime = musicShowTime; it.musicShowEq = musicShowEq
    it.browserReloadToken = browserReloadToken
    it.showCapturePreview = showCapturePreview
}

private fun Layer.toPreviewItem(): OverlayPreviewItem = OverlayPreviewItem(
    type = type,
    x = x,
    y = y,
    width = width,
    height = height,
    detail = detail,
    textColor = textColor,
    textSize = textSize,
    bold = textBold,
    visible = visible,
    musicStyle = musicStyle,
    musicAccentColor = musicAccentColor,
    musicShowCover = musicShowCover,
    musicShowTitle = musicShowTitle,
    musicShowArtist = musicShowArtist,
    musicShowRequester = musicShowRequester,
    musicShowProgress = musicShowProgress,
    scale = scale,
    rotation = rotation,
    opacity = opacity,
    fontFamily = fontFamily,
    textAlignment = textAlignment,
    textBold = textBold,
    marqueeSeparator = marqueeSeparator,
    scrollSpeed = scrollSpeed,
    scrollDirection = scrollDirection,
    imageFit = imageFit,
    chromaKeyEnabled = chromaKeyEnabled,
    chromaKeyColor = chromaKeyColor,
    chromaKeyThreshold = chromaKeyThreshold,
    chromaKeySoftness = chromaKeySoftness,
    webTransparentBackground = webTransparentBackground,
    borderColor = borderColor,
    borderWidth = borderWidth,
    cornerRadius = cornerRadius,
    backgroundColor = backgroundColor,
    gradientEndColor = gradientEndColor,
    musicBgOpacity = musicBgOpacity,
    musicCornerRadius = musicCornerRadius,
    musicShowBadge = musicShowBadge,
    musicShowTime = musicShowTime,
    musicShowEq = musicShowEq,
    alertMessageTemplate = alertMessageTemplate,
    eventGift = eventGift,
    eventFollow = eventFollow,
    showCapturePreview = showCapturePreview
)
private data class SongRequest(
    val title: String,
    val artist: String,
    val requester: String,
    val sourceUri: String = "",
    val trackId: String = "",
    val id: String = java.util.UUID.randomUUID().toString(),
    val artworkUrl: String = "",
    val durationMs: Long = 0L
)

private fun createYouTubeMusicRequest(query: String, requester: String = "viewer"): SongRequest {
    val cleanQuery = query.trim()
    return SongRequest(cleanQuery, "Request demo", requester, "")
}

private const val GEOZEN_QRIS_PAYLOAD = "00020101021126570011ID.DANA.WWW011893600915383718666302098371866630303UMI51440014ID.CO.QRIS.WWW0215ID10253766863880303UMI5204594553033605802ID5911Kuli Teyvat6015Kota Bengkulu S6105385136304ECCF"

private fun createGeozenQrisBitmap(size: Int = 900): android.graphics.Bitmap {
    val hints = mapOf(EncodeHintType.MARGIN to 2, EncodeHintType.CHARACTER_SET to "UTF-8")
    val matrix = QRCodeWriter().encode(GEOZEN_QRIS_PAYLOAD, BarcodeFormat.QR_CODE, size, size, hints)
    return android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888).also { bitmap ->
        for (x in 0 until size) for (y in 0 until size) {
            bitmap.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
        }
    }
}

@Composable
private fun SupportDeveloperSection(language: String) {
    val english = language == "en"
    val context = LocalContext.current
    val qrBitmap = remember { createGeozenQrisBitmap(900) }
    var showLargeQr by remember { mutableStateOf(false) }
    var saveMessage by remember { mutableStateOf("") }
    Surface(color = Panel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Favorite, null, tint = Accent)
                Spacer(Modifier.width(8.dp))
                Text(if (english) "SUPPORT GEOZEN" else "DUKUNG GEOZEN", color = Accent, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            }
            Text(if (english) "Support GEOZEN development" else "Dukung pengembangan GEOZEN", color = UiText, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(if (english) "Donations are optional. Thank you for supporting the development of this app." else "Donasi bersifat sukarela. Terima kasih sudah membantu pengembangan aplikasi ini.", color = Muted, fontSize = 11.sp)
            Image(bitmap = qrBitmap.asImageBitmap(), contentDescription = if (english) "QRIS donation code" else "QRIS Kuli Teyvat", modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(Color.White).clickable { showLargeQr = true }.padding(10.dp))
            Text(if (english) "Recipient: Kuli Teyvat • QRIS" else "Penerima: Kuli Teyvat • QRIS", color = UiText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { showLargeQr = true }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.ZoomIn, null); Spacer(Modifier.width(5.dp)); Text(if (english) "Enlarge" else "Perbesar")
                }
                Button(onClick = {
                    runCatching {
                        val values = ContentValues().apply {
                            put(MediaStore.Images.Media.DISPLAY_NAME, "GEOZEN_QRIS.png")
                            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/GEOZEN")
                        }
                        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                            ?: error(if (english) "Unable to create image file" else "Tidak dapat membuat file gambar")
                        context.contentResolver.openOutputStream(uri)?.use { stream ->
                            if (!qrBitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, stream)) error(if (english) "Failed to save image" else "Gagal menyimpan gambar")
                        } ?: error(if (english) "Unable to open file" else "Tidak dapat membuka file")
                    }.onSuccess { saveMessage = if (english) "QRIS saved in Pictures/GEOZEN." else "QRIS tersimpan di Pictures/GEOZEN." }
                     .onFailure { saveMessage = (if (english) "Failed to save QRIS: " else "Gagal menyimpan QRIS: ") + (it.message ?: if (english) "unknown error" else "kesalahan tidak diketahui") }
                }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Download, null); Spacer(Modifier.width(5.dp)); Text(if (english) "Save QRIS" else "Simpan QRIS")
                }
            }
            if (saveMessage.isNotBlank()) Text(saveMessage, color = HomeAccentOrAccent(), fontSize = 10.sp)
            Text(if (english) "Check that the recipient name shown by your payment app is correct before completing the payment." else "Pastikan nama penerima yang tampil di aplikasi pembayaran sesuai sebelum menyelesaikan transaksi.", color = Muted, fontSize = 9.sp)
        }
    }
    if (showLargeQr) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { showLargeQr = false }) {
            Surface(color = Panel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("QRIS • Kuli Teyvat", color = Accent, fontWeight = FontWeight.Bold)
                    Image(bitmap = qrBitmap.asImageBitmap(), contentDescription = if (english) "Enlarged QRIS code" else "QRIS diperbesar", modifier = Modifier.fillMaxWidth().background(Color.White).padding(10.dp))
                    Text(if (english) "Scan with a payment app that supports QRIS." else "Scan menggunakan aplikasi pembayaran yang mendukung QRIS.", color = Muted, fontSize = 11.sp)
                    Button(onClick = { showLargeQr = false }, modifier = Modifier.fillMaxWidth()) { Text(if (english) "Close" else "Tutup") }
                }
            }
        }
    }
}

private fun HomeAccentOrAccent() = Accent

private object CrashDiagnostics {
    const val PREFS = "geozen_crash_diagnostics"
    const val REPORT_KEY = "last_uncaught_exception"
    @Volatile private var installed = false

    @Synchronized
    fun install(context: android.content.Context) {
        if (installed) return
        val appContext = context.applicationContext
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val stack = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
                val report = buildString {
                    appendLine("GEOZEN crash • Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                    appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
                    appendLine("Thread: ${thread.name}")
                    append(stack)
                }
                    .replace(Regex("(?i)(rtmps?://)[^\\s\"']+"), "$1<redacted>")
                    .replace(Regex("(?i)(access[_-]?token|authorization|stream[_-]?key)(\\s*[:=]\\s*)[^\\s,]+"), "$1$2<redacted>")
                    .take(12_000)
                appContext.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
                    .edit().putString(REPORT_KEY, report).commit()
            }.onFailure { saveError ->
                android.util.Log.e("CrashDiagnostics", "Could not persist crash report", saveError)
            }
            if (previousHandler != null) {
                previousHandler.uncaughtException(thread, error)
            } else {
                android.os.Process.killProcess(android.os.Process.myPid())
                kotlin.system.exitProcess(10)
            }
        }
        installed = true
    }
}

@Composable
private fun CrashReportDialog(report: String, onDismiss: () -> Unit, onCopied: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Laporan crash GEOZEN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Salin laporan ini dan kirim di chat agar penyebab force close bisa ditelusuri.", fontSize = 12.sp)
                Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        Text(report, fontSize = 10.sp, color = Muted)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                runCatching {
                    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("GEOZEN crash report", report))
                }.onSuccess {
                    Toast.makeText(context, "Laporan crash disalin.", Toast.LENGTH_SHORT).show()
                    onCopied()
                }.onFailure { error ->
                    Toast.makeText(context, "Gagal menyalin laporan: ${error.message ?: "error"}", Toast.LENGTH_LONG).show()
                }
            }) { Text("Salin laporan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Nanti") } },
        containerColor = Panel
    )
}

class MainActivity : ComponentActivity() {
    private val tiktokConnectedState = mutableStateOf(false)
    private val tiktokDisplayNameState = mutableStateOf("")
    private val tiktokUsernameState = mutableStateOf("")
    private val tiktokStatusState = mutableStateOf("")
    private val requestedTabState = mutableStateOf<String?>(null)
    private val requestedStartLiveState = mutableStateOf(false)
    private val crashReportState = mutableStateOf<String?>(null)
    private val authPrefs by lazy { getSharedPreferences("geozen_tiktok_auth", MODE_PRIVATE) }

    private class TikTokSessionExpiredException : Exception()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        CrashDiagnostics.install(applicationContext)
        crashReportState.value = getSharedPreferences(CrashDiagnostics.PREFS, MODE_PRIVATE)
            .getString(CrashDiagnostics.REPORT_KEY, null)
        requestedTabState.value = intent?.getStringExtra(EXTRA_OPEN_TAB)
        requestedStartLiveState.value = intent?.getBooleanExtra(EXTRA_START_LIVE, false) == true
        setContent {
            GeoApp(
                onTikTokLogin = { startTikTokLogin() },
                tiktokConnected = tiktokConnectedState.value,
                tiktokDisplayName = tiktokDisplayNameState.value,
                tiktokUsername = tiktokUsernameState.value,
                tiktokSessionToken = readEncryptedSessionToken().orEmpty(),
                tiktokStatus = tiktokStatusState.value,
                onTikTokLiveConnect = { username -> controlTikTokListener(username, true) },
                onTikTokLiveDisconnect = { controlTikTokListener("", false) },
                onTikTokLogout = { logoutTikTok() },
                requestedTab = requestedTabState.value,
                onRequestedTabHandled = { requestedTabState.value = null },
                requestedStartLive = requestedStartLiveState.value,
                onRequestedStartLiveHandled = { requestedStartLiveState.value = false },
                crashReport = crashReportState.value,
                onCrashReportDismissed = { crashReportState.value = null },
                onCrashReportCopied = {
                    getSharedPreferences(CrashDiagnostics.PREFS, MODE_PRIVATE).edit()
                        .remove(CrashDiagnostics.REPORT_KEY).apply()
                    crashReportState.value = null
                }
            )
        }
        handleWebOAuthIntent(intent)
        verifySavedTikTokSession()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_OPEN_TAB)?.let { requestedTabState.value = it }
        if (intent.getBooleanExtra(EXTRA_START_LIVE, false)) requestedStartLiveState.value = true
        handleWebOAuthIntent(intent)
    }

    companion object {
        const val EXTRA_OPEN_TAB = "geozen.open.tab"
        const val EXTRA_START_LIVE = "geozen.start.live"
    }

    private fun startTikTokLogin() {
        val base = BuildConfig.GEOZEN_OAUTH_BASE_URL.trim().trimEnd('/')
        if (!base.startsWith("https://")) {
            Toast.makeText(this, "URL Cloudflare GEOZEN_OAUTH_BASE_URL belum dikonfigurasi pada build ini.", Toast.LENGTH_LONG).show()
            return
        }
        val loginUrl = Uri.parse("$base/oauth/tiktok/start")
        runCatching {
            androidx.browser.customtabs.CustomTabsIntent.Builder().build().launchUrl(this, loginUrl)
        }.onFailure {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, loginUrl)) }
                .onFailure { Toast.makeText(this, "Browser tidak dapat dibuka.", Toast.LENGTH_LONG).show() }
        }
    }

    private fun handleWebOAuthIntent(callbackIntent: Intent?) {
        val data = callbackIntent?.data ?: return
        if (data.scheme != "geozen" || data.host != "oauth" || data.path != "/tiktok/callback") return
        val ticket = data.getQueryParameter("ticket").orEmpty()
        if (ticket.length < 32) {
            Toast.makeText(this, "Tiket login tidak valid. Silakan coba lagi.", Toast.LENGTH_LONG).show()
            return
        }
        lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val endpoint = BuildConfig.GEOZEN_OAUTH_BASE_URL.trimEnd('/') + "/v1/tiktok/oauth/complete"
                    val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        connectTimeout = 15000
                        readTimeout = 20000
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json")
                    }
                    val payload = JSONObject().put("ticket", ticket).toString()
                    connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                    val status = connection.responseCode
                    val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                    val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    connection.disconnect()
                    if (status !in 200..299) {
                        val errorBody = runCatching { JSONObject(body) }.getOrNull()
                        throw IllegalStateException(errorBody?.optString("detail")?.takeIf { it.isNotBlank() }
                            ?: errorBody?.optString("error")?.takeIf { it.isNotBlank() }
                            ?: "Backend tidak dapat menyelesaikan login TikTok.")
                    }
                    JSONObject(body)
                }
                val sessionToken = result.getString("sessionToken")
                saveEncryptedSessionToken(sessionToken)
                val connectedProfile = result.optJSONObject("profile") ?: JSONObject()
                if (readEncryptedSessionToken() != sessionToken) return@launch
                authPrefs.edit()
                    .putString("profile_display_name", connectedProfile.optString("displayName"))
                    .putString("profile_avatar_url", connectedProfile.optString("avatarUrl"))
                    .putString("profile_tiktok_username", connectedProfile.optString("username"))
                    .apply()
                tiktokConnectedState.value = true
                tiktokDisplayNameState.value = connectedProfile.optString("displayName")
                tiktokUsernameState.value = connectedProfile.optString("username")
                tiktokStatusState.value = "Akun TikTok berhasil dihubungkan."
                Toast.makeText(this@MainActivity, "TikTok berhasil terhubung.", Toast.LENGTH_SHORT).show()
            } catch (error: Exception) {
                tiktokStatusState.value = error.message ?: "Login TikTok gagal."
                Toast.makeText(this@MainActivity, tiktokStatusState.value, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun saveEncryptedSessionToken(token: String) {
        val alias = "geozen_tiktok_session"
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val key = if (store.containsAlias(alias)) {
            store.getKey(alias, null) as java.security.Key
        } else {
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            generator.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true).build())
            generator.generateKey()
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val encrypted = cipher.iv + cipher.doFinal(token.toByteArray(Charsets.UTF_8))
        authPrefs.edit().putString("encrypted_session_token", Base64.encodeToString(encrypted, Base64.NO_WRAP)).apply()
    }

    private fun readEncryptedSessionToken(): String? {
        val encoded = authPrefs.getString("encrypted_session_token", null) ?: return null
        return runCatching {
            val bytes = Base64.decode(encoded, Base64.NO_WRAP)
            val iv = bytes.copyOfRange(0, 12)
            val ciphertext = bytes.copyOfRange(12, bytes.size)
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val key = store.getKey("geozen_tiktok_session", null) as java.security.Key
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }.getOrNull()
    }

    private fun verifySavedTikTokSession() {
        val token = readEncryptedSessionToken() ?: return
        lifecycleScope.launch {
            try {
                val profile = withContext(Dispatchers.IO) {
                    val endpoint = BuildConfig.GEOZEN_OAUTH_BASE_URL.trimEnd('/') + "/v1/tiktok/session"
                    val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 12000
                        readTimeout = 15000
                        setRequestProperty("Authorization", "Bearer ${token}")
                    }
                    val status = connection.responseCode
                    val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                    val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    connection.disconnect()
                    if (status == HttpURLConnection.HTTP_UNAUTHORIZED || status == HttpURLConnection.HTTP_FORBIDDEN) {
                        throw TikTokSessionExpiredException()
                    }
                    if (status !in 200..299) {
                        throw java.io.IOException("Backend verifikasi sesi merespons HTTP $status.")
                    }
                    JSONObject(body).optJSONObject("profile") ?: JSONObject()
                }
                if (readEncryptedSessionToken() != token) return@launch
                authPrefs.edit()
                    .putString("profile_display_name", profile.optString("displayName"))
                    .putString("profile_avatar_url", profile.optString("avatarUrl"))
                    .putString("profile_tiktok_username", profile.optString("username"))
                    .apply()
                tiktokConnectedState.value = true
                tiktokDisplayNameState.value = profile.optString("displayName")
                tiktokUsernameState.value = profile.optString("username")
            } catch (_: TikTokSessionExpiredException) {
                if (readEncryptedSessionToken() == token) {
                    clearTikTokSession(token)
                    tiktokStatusState.value = "Sesi TikTok berakhir. Hubungkan akun lagi."
                }
            } catch (error: Exception) {
                if (readEncryptedSessionToken() == token) {
                    tiktokStatusState.value =
                        "Tidak dapat memverifikasi sesi TikTok: ${error.message ?: "koneksi bermasalah"}. Sesi tetap disimpan."
                }
            }
        }
    }

    private fun logoutTikTok() {
        val token = readEncryptedSessionToken()
        lifecycleScope.launch {
            val serverRevoked = if (token.isNullOrBlank()) {
                true
            } else if (BuildConfig.GEOZEN_OAUTH_BASE_URL.startsWith("https://")) {
                try {
                    withContext(Dispatchers.IO) {
                        val connection = (URL(BuildConfig.GEOZEN_OAUTH_BASE_URL.trimEnd('/') + "/v1/tiktok/logout").openConnection() as HttpURLConnection).apply {
                            requestMethod = "POST"
                            connectTimeout = 8000
                            readTimeout = 8000
                            setRequestProperty("Authorization", "Bearer ${token}")
                        }
                        try {
                            connection.responseCode in 200..299
                        } finally {
                            connection.disconnect()
                        }
                    }
                } catch (error: Exception) {
                    android.util.Log.w("GEOZEN", "Unable to revoke TikTok session on the backend", error)
                    false
                }
            } else {
                false
            }
            clearTikTokSession(token)
            Toast.makeText(
                this@MainActivity,
                if (serverRevoked) "Akun TikTok diputus dari perangkat." else "Akun diputus dari perangkat, tetapi sesi backend belum bisa dicabut. Coba logout lagi saat online.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun controlTikTokListener(username: String, connect: Boolean) {
        val token = readEncryptedSessionToken()
        if (token.isNullOrBlank()) {
            Toast.makeText(this, "Hubungkan akun TikTok terlebih dahulu.", Toast.LENGTH_SHORT).show()
            return
        }
        if (connect && username.isBlank()) {
            Toast.makeText(this, "Username TikTok tidak tersedia dari izin profil akun.", Toast.LENGTH_LONG).show()
            return
        }
        val base = BuildConfig.GEOZEN_OAUTH_BASE_URL.trim().trimEnd('/')
        if (!base.startsWith("https://")) {
            Toast.makeText(this, "URL Cloudflare GEOZEN belum dikonfigurasi pada build ini.", Toast.LENGTH_LONG).show()
            return
        }
        if (connect) {
            if (!android.provider.Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Aktifkan izin tampil di atas aplikasi untuk menjalankan LIVE Monitor.", Toast.LENGTH_LONG).show()
                return
            }
            runCatching {
                val monitorIntent = Intent(this, FloatingMonitorService::class.java)
                    .setAction(FloatingMonitorService.ACTION_SHOW)
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    startForegroundService(monitorIntent)
                } else {
                    startService(monitorIntent)
                }
            }.onSuccess {
                Toast.makeText(this, "LIVE Monitor dimulai. Username diambil dari akun TikTok terhubung.", Toast.LENGTH_SHORT).show()
            }.onFailure { error ->
                Toast.makeText(this, "Gagal menjalankan LIVE Monitor: ${error.message ?: "error"}", Toast.LENGTH_LONG).show()
            }
        } else {
            runCatching {
                stopService(Intent(this, FloatingMonitorService::class.java))
            }.onSuccess {
                Toast.makeText(this, "LIVE Monitor dihentikan.", Toast.LENGTH_SHORT).show()
            }.onFailure { error ->
                Toast.makeText(this, "Gagal menghentikan LIVE Monitor: ${error.message ?: "error"}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun clearTikTokSession(expectedToken: String? = null) {
        if (expectedToken != null && readEncryptedSessionToken() != expectedToken) return
        // Stop the authenticated relay before removing the session used by its WebSocket.
        runCatching { stopService(Intent(this, FloatingMonitorService::class.java)) }
            .onFailure { error -> android.util.Log.w("GEOZEN", "Unable to stop the LIVE monitor after logout", error) }
        authPrefs.edit().remove("encrypted_session_token").remove("pending_code_verifier").remove("pending_state")
            .remove("profile_display_name").remove("profile_avatar_url").remove("profile_tiktok_username").apply()
        tiktokConnectedState.value = false
        tiktokDisplayNameState.value = ""
        tiktokUsernameState.value = ""
        tiktokStatusState.value = ""
    }
}

private fun readEncryptedRtmpKey(prefs: android.content.SharedPreferences): String {
    val encoded = prefs.getString("encrypted_rtmp_key", null)
    if (!encoded.isNullOrBlank()) {
        val value = runCatching {
            val bytes = Base64.decode(encoded, Base64.NO_WRAP)
            val iv = bytes.copyOfRange(0, 12)
            val ciphertext = bytes.copyOfRange(12, bytes.size)
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val key = store.getKey("geozen_rtmp_key", null) as java.security.Key
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }.getOrNull()
        if (value != null) return value
    }
    val legacy = prefs.getString("rtmp_key", "").orEmpty()
    if (legacy.isNotBlank()) {
        saveEncryptedRtmpKey(prefs, legacy)
        prefs.edit().remove("rtmp_key").apply()
    }
    return legacy
}

private fun saveEncryptedRtmpKey(prefs: android.content.SharedPreferences, token: String) {
    val alias = "geozen_rtmp_key"
    val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    val key = if (store.containsAlias(alias)) {
        store.getKey(alias, null) as java.security.Key
    } else {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        generator.generateKey()
    }
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, key)
    val encrypted = cipher.iv + cipher.doFinal(token.toByteArray(Charsets.UTF_8))
    prefs.edit()
        .putString("encrypted_rtmp_key", Base64.encodeToString(encrypted, Base64.NO_WRAP))
        .remove("rtmp_key")
        .apply()
}

@Composable
private fun GeoApp(
    onTikTokLogin: () -> Unit,
    tiktokConnected: Boolean,
    tiktokDisplayName: String,
    tiktokUsername: String,
    tiktokSessionToken: String,
    tiktokStatus: String,
    onTikTokLiveConnect: (String) -> Unit,
    onTikTokLiveDisconnect: () -> Unit,
    onTikTokLogout: () -> Unit,
    requestedTab: String?,
    onRequestedTabHandled: () -> Unit,
    requestedStartLive: Boolean,
    onRequestedStartLiveHandled: () -> Unit,
    crashReport: String?,
    onCrashReportDismissed: () -> Unit,
    onCrashReportCopied: () -> Unit
) {
    var tab by remember { mutableStateOf("Studio") }
    LaunchedEffect(requestedTab) {
        val destination = resolveAppTab(requestedTab)
        if (destination != null) tab = destination
        if (requestedTab != null) onRequestedTabHandled()
    }
    var showRequestedLiveSetup by remember { mutableStateOf(false) }
    LaunchedEffect(requestedStartLive) {
        if (requestedStartLive) {
            tab = "Studio"
            showRequestedLiveSetup = true
            onRequestedStartLiveHandled()
        }
    }
    var immersiveEditor by remember { mutableStateOf(false) }
    var capturePermissionGranted by remember { mutableStateOf(false) }
    var capturePermissionData by remember { mutableStateOf<Intent?>(null) }
    var capturePermissionResultCode by remember { mutableIntStateOf(0) }
    var pendingCaptureAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pendingCameraAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pendingLivePermissionAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pendingOverlayPermissionAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var notificationPromptedForLive by remember { mutableStateOf(false) }
    var liveMonitorManaged by remember { mutableStateOf(false) }
    var broadcastStatus by remember { mutableStateOf("offline") }
    var broadcastMessage by remember { mutableStateOf("Belum ada sesi siaran.") }
    var recording by remember { mutableStateOf(false) }
    var showLogoutConfirm by remember { mutableStateOf(false) }
    var showResetLocalDataConfirm by remember { mutableStateOf(false) }
    val context = LocalContext.current
    if (!crashReport.isNullOrBlank()) {
        CrashReportDialog(
            report = crashReport,
            onDismiss = onCrashReportDismissed,
            onCopied = onCrashReportCopied
        )
    }
    val setupPrefs = remember { context.getSharedPreferences("geozen_setup", android.content.Context.MODE_PRIVATE) }
    val hadSavedOutputOrientation = remember { setupPrefs.contains("output_orientation") }
    var selectedLanguage by remember { mutableStateOf(setupPrefs.getString("language", "id") ?: "id") }
    var darkThemeEnabled by remember { mutableStateOf(setupPrefs.getBoolean("dark_theme", true)) }
    var accentColorName by remember { mutableStateOf(setupPrefs.getString("accent_color", "Amber") ?: "Amber") }
    val resolvedAccent = remember(accentColorName) { geozenAccentColor(accentColorName) }
    val resolvedPalette = remember(darkThemeEnabled, resolvedAccent) { buildGeozenPalette(darkThemeEnabled, resolvedAccent) }
    SideEffect {
        Accent = resolvedAccent
        Bg = resolvedPalette.bg
        Panel = resolvedPalette.panel
        Muted = resolvedPalette.muted
        UiText = resolvedPalette.text
        (context as? Activity)?.window?.let { window ->
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = !darkThemeEnabled
                isAppearanceLightNavigationBars = !darkThemeEnabled
            }
        }
    }
    var languageMenuExpanded by remember { mutableStateOf(false) }
    var setupComplete by remember { mutableStateOf(setupPrefs.getBoolean("onboarding_complete_v3", false)) }
    var splashVisible by remember { mutableStateOf(true) }
    var permissionRefreshKey by remember { mutableIntStateOf(0) }
    val permissionRequestLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        permissionRefreshKey++
        val liveAction = pendingLivePermissionAction
        if (liveAction != null) {
            pendingLivePermissionAction = null
            val microphoneGranted = androidx.core.content.ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.RECORD_AUDIO
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (microphoneGranted) liveAction.invoke()
            else {
                broadcastStatus = "permission_required"
                broadcastMessage = "Izin mikrofon diperlukan untuk memulai siaran."
                Toast.makeText(context, "Izin mikrofon diperlukan untuk LIVE.", Toast.LENGTH_LONG).show()
            }
        } else {
            val cameraAction = pendingCameraAction
            if (cameraAction != null) {
                pendingCameraAction = null
                val granted = results[android.Manifest.permission.CAMERA] == true ||
                    androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED
                if (granted) cameraAction.invoke()
                else Toast.makeText(context, "Izin kamera ditolak. Sumber kamera tidak ditambahkan.", Toast.LENGTH_LONG).show()
            }
        }
    }
    val overlayPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val action = pendingOverlayPermissionAction
        pendingOverlayPermissionAction = null
        if (android.provider.Settings.canDrawOverlays(context)) action?.invoke()
        else {
            broadcastStatus = "permission_required"
            broadcastMessage = "Izin tampil di atas aplikasi diperlukan agar Bubble LIVE muncul otomatis."
            Toast.makeText(context, "Aktifkan izin tampil di atas aplikasi untuk Bubble LIVE.", Toast.LENGTH_LONG).show()
        }
    }
    var w by remember { mutableIntStateOf(1920) }
    var h by remember { mutableIntStateOf(1080) }
    val presets = remember {
        mutableStateListOf<OverlayPreset>().apply {
            addAll(restorePresets(setupPrefs.getString("presets", "").orEmpty()))
            if (isEmpty()) add(OverlayPreset("Main"))
            forEach(::normalizeCapturePresetLandscape)
            setupPrefs.edit().putString("presets", serializePresets(this)).apply()
        }
    }
    var activePresetIndex by remember { mutableIntStateOf(setupPrefs.getInt("activePreset", 0).coerceIn(0, presets.lastIndex)) }
    var outputPresetIndex by remember { mutableIntStateOf(setupPrefs.getInt("outputPreset", 0).coerceIn(0, presets.lastIndex)) }
    val activePreset = presets[activePresetIndex.coerceIn(0, presets.lastIndex)]
    val outputPreset = presets[outputPresetIndex.coerceIn(0, presets.lastIndex)]
    val layers = activePreset.layers
    var nextId by remember { mutableIntStateOf((presets.flatMap { it.layers }.maxOfOrNull { it.id } ?: 0) + 1) }
    var selected by remember { mutableIntStateOf(-1) }
    var streamMode by remember { mutableStateOf(setupPrefs.getString("stream_mode", "TikTok account") ?: "TikTok account") }
    var rtmpUrl by remember { mutableStateOf(setupPrefs.getString("rtmp_url", "") ?: "") }
    var streamKey by remember { mutableStateOf(readEncryptedRtmpKey(setupPrefs)) }
    var rtmpConfigSaved by remember { mutableStateOf(setupPrefs.getBoolean("rtmp_saved", false)) }
    var revealKey by remember { mutableStateOf(false) }
    var outputResolution by remember { mutableStateOf(setupPrefs.getString("output_resolution", "720p") ?: "720p") }
    var outputOrientation by remember {
        mutableStateOf(setupPrefs.getString("output_orientation", "Portrait") ?: "Portrait")
    }
    var fps by remember { mutableStateOf(setupPrefs.getString("output_fps", "30") ?: "30") }
    var bitrate by remember { mutableStateOf(setupPrefs.getString("output_bitrate", "4500") ?: "4500") }
    var codec by remember { mutableStateOf(setupPrefs.getString("output_codec", "H.264") ?: "H.264") }
    var encoder by remember { mutableStateOf(setupPrefs.getString("output_encoder", "Auto") ?: "Auto") }
    var qualityMode by remember { mutableStateOf(setupPrefs.getString("quality_mode", "Automatic") ?: "Automatic") }
    LaunchedEffect(outputResolution, outputOrientation, fps, bitrate, codec, encoder, qualityMode) {
        setupPrefs.edit()
            .putString("output_resolution", outputResolution)
            .putString("output_orientation", outputOrientation)
            .putString("output_fps", fps)
            .putString("output_bitrate", bitrate)
            .putString("output_codec", codec)
            .putString("output_encoder", encoder)
            .putString("quality_mode", qualityMode)
            .apply()
    }

    LaunchedEffect(Unit) {
        if (!hadSavedOutputOrientation) {
            // Do not rewrite a saved preset's canvas on first launch. Infer the
            // initial selector from the real canvas dimensions instead.
            outputOrientation = if (outputPreset.width >= outputPreset.height) "Landscape" else "Portrait"
            setupPrefs.edit()
                .putString("output_orientation", outputOrientation)
                .putString("presets", serializePresets(presets))
                .putInt("outputPreset", outputPresetIndex)
                .apply()
        }
    }
    val captureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val approved = result.resultCode == Activity.RESULT_OK && result.data != null
        if (approved) {
            capturePermissionGranted = true
            capturePermissionResultCode = result.resultCode
            capturePermissionData = result.data
            val action = pendingCaptureAction
            pendingCaptureAction = null
            action?.invoke()
            Toast.makeText(context, "Izin capture siap untuk sesi LIVE berikutnya.", Toast.LENGTH_SHORT).show()
        } else {
            pendingCaptureAction = null
            capturePermissionGranted = capturePermissionData != null
            Toast.makeText(context, "Izin perekaman layar belum diberikan. Sumber capture tidak ditambahkan.", Toast.LENGTH_LONG).show()
        }
    }
    fun requestScreenCapture(action: () -> Unit) {
        pendingCaptureAction = action
        try {
            val manager = context.getSystemService(android.content.Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            // GEOZEN streams games and other foreground apps. On Android 14+,
            // request the full display rather than an individual app window.
            val captureIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                manager.createScreenCaptureIntent(
                    android.media.projection.MediaProjectionConfig.createConfigForDefaultDisplay()
                )
            } else {
                manager.createScreenCaptureIntent()
            }
            captureLauncher.launch(captureIntent)
        } catch (error: Exception) {
            pendingCaptureAction = null
            Toast.makeText(context, "Tidak bisa meminta izin capture: ${error.message ?: "error"}", Toast.LENGTH_LONG).show()
        }
    }
    fun insertOverlayLayer(source: String) {
        val type = source.substringBefore("|")
        layers.add(Layer(nextId++, type).also { layer ->
            layer.detail = source.substringAfter("|", "")
            when (type) {
                "Screen Capture", "Game Capture" -> { layer.x = 0f; layer.y = 0f; layer.width = 1f; layer.height = 1f }
                "Camera" -> { layer.x = .58f; layer.y = .62f; layer.width = .34f; layer.height = .30f }
                "Shape / Panel" -> {
                    layer.x = .04f; layer.y = .76f; layer.width = .68f; layer.height = .16f
                    layer.backgroundColor = "#1B2635"; layer.gradientEndColor = "#334155"
                    layer.imageFit = "Gradient"; layer.cornerRadius = 18f
                    layer.borderColor = "#E0B15A"; layer.borderWidth = 1f
                }
                "Text" -> { layer.x = .08f; layer.y = .79f; layer.width = .58f; layer.height = .1f; layer.textBold = true }
                "Music Widget" -> {
                    layer.x = .04f; layer.y = .84f; layer.width = .62f; layer.height = .12f
                    layer.musicStyle = "TikTok LIVE"
                    layer.musicAccentColor = "#FE2C55"
                    layer.musicBgOpacity = 0.92f
                    layer.musicCornerRadius = 16f
                    layer.musicShowProgress = true
                    layer.musicShowBadge = true
                    layer.musicShowEq = true
                }
                "Song Request" -> {
                    layer.x = .06f; layer.y = .76f; layer.width = .76f; layer.height = .16f
                    layer.musicStyle = "Compact"
                    layer.musicAccentColor = "#E0B15A"
                    layer.musicBgOpacity = 0.90f
                    layer.musicCornerRadius = 14f
                    layer.musicShowCover = false
                    layer.musicShowTitle = true
                    layer.musicShowArtist = true
                    layer.musicShowRequester = true
                    layer.musicShowProgress = true
                    layer.musicShowBadge = true
                    layer.musicShowEq = false
                    layer.musicQueueCount = 3
                }
                "LIVE Alert" -> { layer.x = .04f; layer.y = .12f; layer.width = .62f; layer.height = .16f }
            }
            selected = layer.id
        })
    }
    fun addOverlaySource(source: String) {
        val type = source.substringBefore("|")
        val insert = {
            insertOverlayLayer(source)
            if (type == "Screen Capture" || type == "Game Capture") {
                normalizeCapturePresetLandscape(activePreset)
                w = activePreset.width
                h = activePreset.height
                setupPrefs.edit()
                    .putString("presets", serializePresets(presets))
                    .putInt("activePreset", activePresetIndex)
                    .apply()
            }
        }
        if (type == "Camera" &&
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            pendingCameraAction = insert
            permissionRequestLauncher.launch(arrayOf(android.Manifest.permission.CAMERA))
            return
        }
        if (type == "Screen Capture" || type == "Game Capture") {
            if (layers.any { it.type == "Screen Capture" || it.type == "Game Capture" }) {
                Toast.makeText(context, "Preset ini sudah memiliki sumber Screen Capture.", Toast.LENGTH_SHORT).show()
                return
            }
            if (capturePermissionData != null && capturePermissionResultCode == Activity.RESULT_OK) insert()
            else requestScreenCapture(insert)
        } else insert()
    }
    fun startLiveFlow() {
        if (streamMode != "Custom RTMP (fallback)") {
            Toast.makeText(context, "Login TikTok belum memberikan izin publikasi LIVE. Jalur akun langsung belum tersedia; jangan anggap screen capture sebagai LIVE.", Toast.LENGTH_LONG).show()
            broadcastStatus = "offline"
            broadcastMessage = "Akun TikTok terhubung belum otomatis memberi akses publikasi LIVE. Koneksi publikasi resmi belum tersedia."
            return
        }
        if (!rtmpConfigSaved || !isValidRtmpServerUrl(rtmpUrl) || streamKey.isBlank()) {
            Toast.makeText(context, "Simpan URL RTMP dan stream key fallback di Pengaturan terlebih dahulu.", Toast.LENGTH_LONG).show()
            return
        }
        val livePermissions = buildList {
            if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                add(android.Manifest.permission.RECORD_AUDIO)
            }
            if (Build.VERSION.SDK_INT >= 33 && !notificationPromptedForLive &&
                androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) add(android.Manifest.permission.POST_NOTIFICATIONS)
        }
        if (livePermissions.isNotEmpty()) {
            notificationPromptedForLive = true
            pendingLivePermissionAction = { startLiveFlow() }
            permissionRequestLauncher.launch(livePermissions.toTypedArray())
            return
        }
        if (outputPreset.layers.any { it.type == "Camera" && it.visible } &&
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            broadcastStatus = "permission_required"
            broadcastMessage = "Output memakai sumber kamera. Berikan izin kamera, lalu tekan Mulai LIVE lagi."
            pendingCameraAction = { startLiveFlow() }
            permissionRequestLauncher.launch(arrayOf(android.Manifest.permission.CAMERA))
            return
        }
        if (!android.provider.Settings.canDrawOverlays(context)) {
            pendingOverlayPermissionAction = { startLiveFlow() }
            val permissionIntent = Intent(
                android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
            runCatching { overlayPermissionLauncher.launch(permissionIntent) }
                .onFailure {
                    pendingOverlayPermissionAction = null
                    broadcastStatus = "permission_required"
                    broadcastMessage = "Izin Bubble LIVE belum bisa dibuka."
                }
            return
        }
        normalizeCapturePresetLandscape(outputPreset)
        var captureLayer = outputPreset.layers.firstOrNull { it.type == "Screen Capture" || it.type == "Game Capture" }
        if (captureLayer == null) {
            captureLayer = Layer(nextId++, "Screen Capture").also {
                it.x = 0f
                it.y = 0f
                it.width = 1f
                it.height = 1f
                it.visible = true
                it.locked = true
            }
            outputPreset.layers.add(0, captureLayer)
        }
        normalizeCapturePresetLandscape(outputPreset)
        setupPrefs.edit()
            .putString("presets", serializePresets(presets))
            .putInt("outputPreset", outputPresetIndex)
            .apply()
        val data = capturePermissionData
        if (data == null || capturePermissionResultCode != Activity.RESULT_OK) {
            requestScreenCapture { startLiveFlow() }
            return
        }
        val endpoint = rtmpUrl.trim().trimEnd('/') + "/" + streamKey.trim().trimStart('/')
        val serviceIntent = Intent(context, LiveBroadcastService::class.java)
            .setAction(LiveBroadcastService.ACTION_START)
            .putExtra(LiveBroadcastService.EXTRA_RESULT_CODE, capturePermissionResultCode)
            .putExtra(LiveBroadcastService.EXTRA_DATA, data)
            .putExtra(LiveBroadcastService.EXTRA_ENDPOINT, endpoint)
            .putExtra(LiveBroadcastService.EXTRA_OUTPUT_PRESET_JSON, serializePresets(listOf(outputPreset)))
            .putExtra(LiveBroadcastService.EXTRA_WIDTH, outputDimensionsForCanvas(outputResolution, outputPreset.width, outputPreset.height).first)
            .putExtra(LiveBroadcastService.EXTRA_HEIGHT, outputDimensionsForCanvas(outputResolution, outputPreset.width, outputPreset.height).second)
            .putExtra(LiveBroadcastService.EXTRA_VIDEO_BITRATE, ((bitrate.toIntOrNull() ?: 2500).coerceIn(500, 12000) * 1000))
            .putExtra(LiveBroadcastService.EXTRA_FPS, (fps.toIntOrNull() ?: 30).coerceIn(15, 60))
            .putExtra(LiveBroadcastService.EXTRA_VIDEO_CODEC, codec)
            .putExtra(LiveBroadcastService.EXTRA_ENCODER_TYPE, encoder)
        try {
            setupPrefs.edit()
                .putString("presets", serializePresets(presets))
                .putInt("activePreset", activePresetIndex)
                .putInt("outputPreset", outputPresetIndex)
                .apply()
            context.startForegroundService(serviceIntent)
            capturePermissionData = null
            capturePermissionResultCode = 0
            capturePermissionGranted = false
            broadcastStatus = "connecting"
            broadcastMessage = "Izin sudah lolos validasi. Menghubungkan encoder ke endpoint RTMP fallback…"
        } catch (error: Exception) {
            android.util.Log.e("GEOZEN", "Unable to start broadcast service", error)
            broadcastStatus = "error"
            broadcastMessage = error.message ?: error.javaClass.simpleName
            Toast.makeText(context, broadcastMessage, Toast.LENGTH_LONG).show()
            return
        }

    }
    fun stopLiveFlow() {
        context.startService(Intent(context, LiveBroadcastService::class.java).setAction(LiveBroadcastService.ACTION_STOP))
        broadcastStatus = "stopping"
        broadcastMessage = "Menghentikan siaran…"
    }
    LaunchedEffect(broadcastStatus) {
        when (broadcastStatus) {
            "connecting", "live" -> {
                if (!liveMonitorManaged) {
                    liveMonitorManaged = true
                    if (android.provider.Settings.canDrawOverlays(context)) {
                        runCatching {
                            val monitorIntent = Intent(context, FloatingMonitorService::class.java).setAction(FloatingMonitorService.ACTION_SHOW)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(monitorIntent)
                            else context.startService(monitorIntent)
                        }.onFailure { error ->
                            android.util.Log.e("GEOZEN", "Unable to show LIVE bubble", error)
                            Toast.makeText(context, "Siaran berjalan, tetapi Bubble LIVE gagal tampil: ${error.message ?: "error"}", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
            "stopping", "offline", "error" -> {
                if (liveMonitorManaged) {
                    runCatching { context.startService(Intent(context, FloatingMonitorService::class.java).setAction(FloatingMonitorService.ACTION_STOP)) }
                    liveMonitorManaged = false
                }
                if (broadcastStatus == "offline") notificationPromptedForLive = false
            }
        }
    }
    fun notifyLiveOutputPresetChanged(index: Int = outputPresetIndex) {
        if (!recording && broadcastStatus != "live" && broadcastStatus != "connecting") return
        val selectedOutput = presets.getOrNull(index) ?: return
        runCatching {
            val updateIntent = Intent(context, LiveBroadcastService::class.java)
                .setAction(LiveBroadcastService.ACTION_UPDATE_OUTPUT_PRESET)
                .putExtra(LiveBroadcastService.EXTRA_OUTPUT_PRESET_JSON, serializePresets(listOf(selectedOutput)))
            context.startService(updateIntent)
        }.onFailure { error ->
            Toast.makeText(
                context,
                "Gagal memperbarui overlay LIVE: ${error.message ?: "error"}",
                Toast.LENGTH_LONG
            ).show()
        }
    }
    fun ensureOutputCaptureLayer() {
        if (outputPreset.layers.none { it.type == "Screen Capture" || it.type == "Game Capture" }) {
            outputPreset.layers.add(0, Layer(nextId++, "Screen Capture").also {
                it.x = 0f; it.y = 0f; it.width = 1f; it.height = 1f
                it.visible = true
                it.locked = true
            })
        }
        normalizeCapturePresetLandscape(outputPreset)
        if (activePresetIndex == outputPresetIndex) {
            w = outputPreset.width
            h = outputPreset.height
        }
        setupPrefs.edit()
            .putString("presets", serializePresets(presets))
            .putInt("activePreset", activePresetIndex)
            .putInt("outputPreset", outputPresetIndex)
            .apply()
    }
    fun clearOutputCapture() {
        if (broadcastStatus == "live" || broadcastStatus == "connecting" || recording) {
            Toast.makeText(context, "Capture sedang dipakai oleh sesi output.", Toast.LENGTH_SHORT).show()
            return
        }
        capturePermissionData = null
        capturePermissionResultCode = 0
        capturePermissionGranted = false
    }
    fun startOutputRecording() {
        if (recording) return
        val status = broadcastStatus.lowercase(java.util.Locale.ROOT)
        if (status == "live" || status == "connecting") {
            context.startService(Intent(context, LiveBroadcastService::class.java).setAction(LiveBroadcastService.ACTION_START_RECORD))
            return
        }
        if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(context, "Izin mikrofon diperlukan untuk merekam audio output.", Toast.LENGTH_LONG).show()
            permissionRequestLauncher.launch(arrayOf(android.Manifest.permission.RECORD_AUDIO))
            return
        }
        val data = capturePermissionData
        if (data == null || capturePermissionResultCode != Activity.RESULT_OK) {
            requestScreenCapture { startOutputRecording() }
            return
        }
        ensureOutputCaptureLayer()
        val recordIntent = Intent(context, LiveBroadcastService::class.java)
            .setAction(LiveBroadcastService.ACTION_START_RECORD)
            .putExtra(LiveBroadcastService.EXTRA_RESULT_CODE, capturePermissionResultCode)
            .putExtra(LiveBroadcastService.EXTRA_DATA, data)
            .putExtra(LiveBroadcastService.EXTRA_OUTPUT_PRESET_JSON, serializePresets(listOf(outputPreset)))
            .putExtra(LiveBroadcastService.EXTRA_WIDTH, outputDimensionsForCanvas(outputResolution, outputPreset.width, outputPreset.height).first)
            .putExtra(LiveBroadcastService.EXTRA_HEIGHT, outputDimensionsForCanvas(outputResolution, outputPreset.width, outputPreset.height).second)
            .putExtra(LiveBroadcastService.EXTRA_VIDEO_BITRATE, (bitrate.toIntOrNull() ?: 2500).coerceIn(500, 12000) * 1000)
            .putExtra(LiveBroadcastService.EXTRA_FPS, (fps.toIntOrNull() ?: 30).coerceIn(15, 60))
            .putExtra(LiveBroadcastService.EXTRA_VIDEO_CODEC, codec)
            .putExtra(LiveBroadcastService.EXTRA_ENCODER_TYPE, encoder)
        try {
            context.startForegroundService(recordIntent)
            capturePermissionData = null
            capturePermissionResultCode = 0
            capturePermissionGranted = false
        } catch (error: Exception) {
            Toast.makeText(context, "Tidak dapat memulai rekaman: ${error.message ?: "error"}", Toast.LENGTH_LONG).show()
        }
    }
    fun stopOutputRecording() {
        context.startService(Intent(context, LiveBroadcastService::class.java).setAction(LiveBroadcastService.ACTION_STOP_RECORD))
    }
    LaunchedEffect(Unit) {
        while (true) {
            val livePrefs = context.getSharedPreferences(LiveBroadcastService.PREFS, android.content.Context.MODE_PRIVATE)
            broadcastStatus = livePrefs.getString(LiveBroadcastService.KEY_STATUS, "offline") ?: "offline"
            broadcastMessage = livePrefs.getString(LiveBroadcastService.KEY_MESSAGE, "Belum ada sesi siaran.") ?: "Belum ada sesi siaran."
            recording = livePrefs.getBoolean(LiveBroadcastService.KEY_RECORDING, false)
            delay(500)
        }
    }
    var deviceReport by remember { mutableStateOf<List<String>>(emptyList()) }
    var deviceTestExpanded by remember { mutableStateOf(false) }
    var recommendedResolution by remember { mutableStateOf("720p") }
    var recommendedFps by remember { mutableStateOf("30") }
    var recommendedBitrate by remember { mutableStateOf("2500") }
    var hasNetworkRecommendation by remember { mutableStateOf(false) }
    val mixerPrefs = remember { context.getSharedPreferences(LiveBroadcastService.PREFS, android.content.Context.MODE_PRIVATE) }
    var micVolume by remember { mutableFloatStateOf(mixerPrefs.getFloat(LiveBroadcastService.KEY_MIC_VOLUME, .8f).coerceIn(0f, 1f)) }
    var gameVolume by remember { mutableFloatStateOf(mixerPrefs.getFloat(LiveBroadcastService.KEY_GAME_VOLUME, .8f).coerceIn(0f, 1f)) }
    var musicVolume by remember { mutableFloatStateOf(GeozenMusicAudio.currentLevel(context)) }
    var musicLiveVolume by remember { mutableFloatStateOf(mixerPrefs.getFloat(LiveBroadcastService.KEY_MUSIC_LIVE_VOLUME, .75f).coerceIn(0f, 1f)) }
    var echoCancellation by remember { mutableStateOf(mixerPrefs.getBoolean(LiveBroadcastService.KEY_ECHO_CANCELLATION, false)) }
    var noiseSuppression by remember { mutableStateOf(mixerPrefs.getBoolean(LiveBroadcastService.KEY_NOISE_SUPPRESSION, false)) }
    var micMuted by remember { mutableStateOf(micVolume <= 0f) }
    var gameMuted by remember { mutableStateOf(gameVolume <= 0f) }
    var musicMuted by remember { mutableStateOf(musicVolume <= 0f) }
    var musicLiveMuted by remember { mutableStateOf(musicLiveVolume <= 0f) }
    var mixerDragging by remember { mutableStateOf(false) }
    fun applyMixerLevel(target: String, level: Float) {
        val safeLevel = level.coerceIn(0f, 1f)
        val key = if (target == "microphone") LiveBroadcastService.KEY_MIC_VOLUME else LiveBroadcastService.KEY_GAME_VOLUME
        mixerPrefs.edit().putFloat(key, safeLevel).apply()
        val status = mixerPrefs.getString(LiveBroadcastService.KEY_STATUS, "offline") ?: "offline"
        if (status.equals("live", true) || status.equals("connecting", true) || status.equals("recording", true)) {
            runCatching {
                context.startService(
                    Intent(context, LiveBroadcastService::class.java)
                        .setAction(LiveBroadcastService.ACTION_SET_AUDIO_LEVEL)
                        .putExtra(LiveBroadcastService.EXTRA_AUDIO_TARGET, target)
                        .putExtra(LiveBroadcastService.EXTRA_AUDIO_LEVEL, safeLevel)
                )
            }.onFailure {
                Toast.makeText(context, "Gagal menerapkan volume: ${it.message ?: "error"}", Toast.LENGTH_SHORT).show()
            }
        }
    }
    fun applyMusicVolume(level: Float) {
        val safeLevel = level.coerceIn(0f, 1f)
        musicVolume = safeLevel
        musicMuted = safeLevel <= 0f
        GeozenMusicAudio.setLevel(context, safeLevel)
    }
    fun applyMusicLiveVolume(level: Float) {
        val safeLevel = level.coerceIn(0f, 1f)
        musicLiveVolume = safeLevel
        musicLiveMuted = safeLevel <= 0f
        mixerPrefs.edit().putFloat(LiveBroadcastService.KEY_MUSIC_LIVE_VOLUME, safeLevel).apply()
        GeozenMusicPcmBus.setLiveGain(safeLevel)
        GeozenMusicPcmBus.setLiveMuted(safeLevel <= 0f)
        val status = mixerPrefs.getString(LiveBroadcastService.KEY_STATUS, "offline") ?: "offline"
        if (status.equals("live", true) || status.equals("connecting", true) || status.equals("recording", true)) {
            runCatching {
                context.startService(Intent(context, LiveBroadcastService::class.java)
                    .setAction(LiveBroadcastService.ACTION_SET_AUDIO_LEVEL)
                    .putExtra(LiveBroadcastService.EXTRA_AUDIO_TARGET, "music")
                    .putExtra(LiveBroadcastService.EXTRA_AUDIO_LEVEL, safeLevel))
            }
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            if (!mixerDragging) {
                micVolume = mixerPrefs.getFloat(LiveBroadcastService.KEY_MIC_VOLUME, .8f).coerceIn(0f, 1f)
                gameVolume = mixerPrefs.getFloat(LiveBroadcastService.KEY_GAME_VOLUME, .8f).coerceIn(0f, 1f)
                micMuted = micVolume <= 0f
                gameMuted = gameVolume <= 0f
                musicVolume = GeozenMusicAudio.currentLevel(context)
                musicMuted = musicVolume <= 0f
                musicLiveVolume = mixerPrefs.getFloat(LiveBroadcastService.KEY_MUSIC_LIVE_VOLUME, .75f).coerceIn(0f, 1f)
                musicLiveMuted = musicLiveVolume <= 0f
            }
            delay(500)
        }
    }
    var audioMixerExpanded by remember { mutableStateOf(false) }
    val songQueue = remember { mutableStateListOf<SongRequest>() }
    var songNowPlaying by remember { mutableStateOf<SongRequest?>(null) }
    var songCommandInput by remember { mutableStateOf(if (selectedLanguage == "en") "!play song title" else "!play judul lagu") }
    var songCommandResult by remember { mutableStateOf("Mode demo: komentar LIVE belum terhubung.") }
    var songRole by remember { mutableStateOf("Host") }
    var songPlaying by remember { mutableStateOf(false) }
    var songProgress by remember { mutableFloatStateOf(0f) }
    var songSearchBusy by remember { mutableStateOf(false) }
    var homeTestEvent by remember { mutableStateOf("Belum ada event uji.") }
    val songHistory = remember { mutableStateListOf<SongRequest>() }
    val musicScope = rememberCoroutineScope()
    var songPlayer by remember { mutableStateOf<ExoPlayer?>(null) }
    fun stopSongPlayer() {
        songPlayer?.let { player ->
            GeozenMusicAudio.detach(player)
            GeozenMusicPcmBus.clear()
            runCatching { player.stop() }
            runCatching { player.release() }
        }
        songPlayer = null
        songPlaying = false
    }
    fun triggerHomeTestEvent(label: String) {
        homeTestEvent = label
        val eventLabel = label.substringBefore(" •").trim().uppercase(java.util.Locale.ROOT)
        val eventType = when (eventLabel) {
            "GIFT" -> "gift"
            "GIFT COMBO" -> "gift_combo"
            "FOLLOW" -> "follow"
            "LIKE" -> "like"
            "SHARE" -> "share"
            "COMMENT" -> "comment"
            "JOIN" -> "join"
            "SUBSCRIBE" -> "subscribe"
            "QUESTION" -> "question"
            "EMOTE" -> "emote"
            "GOAL" -> "goal"
            "FAN CLUB" -> "fan_club"
            "PK" -> "battle"
            else -> "other"
        }
        val message = label.substringAfter(" • ", "").trim()
        val payload = JSONObject().apply {
            put("nickname", "GEOZEN Test Viewer")
            put("username", "geozen_test")
            put("testOnly", true)
            put("text", message)
            put("giftName", if (eventType == "gift" || eventType == "gift_combo") "Rose" else "")
            put("diamondCount", if (eventType == "gift" || eventType == "gift_combo") 1 else 0)
            put("giftCount", if (eventType == "gift_combo") 2 else 1)
            put("goal", if (eventType == "goal") "Test goal" else "")
        }
        context.getSharedPreferences("geozen_live_overlay", android.content.Context.MODE_PRIVATE)
            .edit()
            .putString("latest_event", "TEST • $label")
            .putString("latest_event_type", eventType)
            .putString("latest_event_payload", payload.toString())
            .putLong("updated_at", System.currentTimeMillis())
            .apply()
    }
    @OptIn(UnstableApi::class)
    fun startSongPlayback(track: SongRequest) {
        stopSongPlayer()
        if (track.sourceUri.isBlank()) { songCommandResult = "Sumber audio tidak tersedia."; return }
        val renderersFactory = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                context: android.content.Context,
                enableFloatOutput: Boolean,
                enableAudioOutputPlaybackParams: Boolean
            ): AudioSink {
                val tap = TeeAudioProcessor(GeozenMusicPcmBus)
                return DefaultAudioSink.Builder(context)
                    .setAudioProcessors(arrayOf(tap))
                    .build()
            }
        }
        val player = ExoPlayer.Builder(context, renderersFactory).build()
        songPlayer = player
        try {
            val musicAttributes = androidx.media3.common.AudioAttributes.Builder()
                .setUsage(androidx.media3.common.C.USAGE_MEDIA)
                .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MUSIC)
                .apply {
                    // The decoded music is already tapped by GeozenMusicPcmBus.
                    // Do not let playback capture feed the same ExoPlayer signal back
                    // into MixAudioSource and double it in the LIVE encoder.
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        setAllowedCapturePolicy(android.media.AudioAttributes.ALLOW_CAPTURE_BY_NONE)
                    }
                }
                .build()
            player.setAudioAttributes(musicAttributes, false)
            GeozenMusicAudio.attach(context, player)
            player.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (songPlayer !== player) return
                    when (playbackState) {
                        Player.STATE_READY -> {
                            if (player.playWhenReady) {
                                songPlaying = true
                                songCommandResult = "Sedang memutar: " + track.title
                            }
                        }
                        Player.STATE_ENDED -> {
                            songHistory.add(track)
                            if (track.trackId.isNotBlank()) {
                                stopSongPlayer()
                                songCommandResult = "Lagu selesai. Meminta relay melanjutkan antrean…"
                                context.startService(Intent(context, FloatingMonitorService::class.java).setAction(FloatingMonitorService.ACTION_HOST_SKIP))
                            } else {
                                songNowPlaying = if (songQueue.isNotEmpty()) songQueue.removeAt(0) else null
                                songNowPlaying?.let { startSongPlayback(it) } ?: run {
                                    stopSongPlayer()
                                    songCommandResult = "Antrean kosong."
                                }
                            }
                        }
                    }
                }
                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    if (songPlayer !== player) return
                    val remoteTrack = track.trackId.isNotBlank()
                    stopSongPlayer()
                    songCommandResult = if (remoteTrack) "Stream gagal diputar; mencoba lagu berikutnya…" else "Gagal memutar audio: " + (error.message ?: "error")
                    if (remoteTrack) context.startService(Intent(context, FloatingMonitorService::class.java).setAction(FloatingMonitorService.ACTION_HOST_SKIP))
                }
            })
            val source = if (track.sourceUri.startsWith("local:")) track.sourceUri.removePrefix("local:") else track.sourceUri
            player.setMediaItem(MediaItem.fromUri(Uri.parse(source)))
            player.prepare()
            player.playWhenReady = true
            songCommandResult = "Menyiapkan preview audio…"
        } catch (e: Exception) {
            stopSongPlayer()
            songCommandResult = "Tidak bisa memutar preview: " + (e.message ?: "error")
        }
    }
    fun playNextSong() {
        val next = if (songQueue.isNotEmpty()) songQueue.removeAt(0) else null
        if (next == null) { stopSongPlayer(); songNowPlaying = null; songCommandResult = "Antrean kosong." }
        else { songNowPlaying?.let { songHistory.add(it) }; songNowPlaying = next; startSongPlayback(next) }
    }
    fun playPreviousSong() {
        val current = songNowPlaying
        if (current != null && (songPlayer?.currentPosition ?: 0) > 3000) { startSongPlayback(current); return }
        val previous = songHistory.removeLastOrNull()
        if (previous == null) { songCommandResult = "Belum ada lagu sebelumnya."; return }
        current?.let { songQueue.add(0, it) }
        songNowPlaying = previous
        startSongPlayback(previous)
    }
    LaunchedEffect(Unit) {
        val commandPrefs = context.getSharedPreferences("geozen_song_commands", android.content.Context.MODE_PRIVATE)
        var lastCommandAt = commandPrefs.getLong("issued_at", 0L)
        while (true) {
            val issuedAt = commandPrefs.getLong("issued_at", 0L)
            if (issuedAt > lastCommandAt) {
                lastCommandAt = issuedAt
                when (commandPrefs.getString("action", "")) {
                    "skip" -> {
                        playNextSong()
                        songCommandResult = "Command LIVE: lanjut ke lagu berikutnya."
                    }
                    "previous" -> {
                        playPreviousSong()
                        songCommandResult = "Command LIVE: lagu sebelumnya."
                    }
                    "clear" -> {
                        songQueue.clear()
                        stopSongPlayer()
                        songNowPlaying = null
                        songCommandResult = "Command LIVE: antrean lokal dikosongkan."
                    }
                    "pause" -> {
                        runCatching { songPlayer?.pause() }
                        songPlaying = false
                        songCommandResult = "Command LIVE: pemutaran dijeda."
                    }
                    "resume" -> {
                        runCatching { songPlayer?.play() }
                        songPlaying = songPlayer != null
                        songCommandResult = if (songPlaying) "Command LIVE: pemutaran dilanjutkan." else "Tidak ada audio lokal untuk dilanjutkan."
                    }
                    "volume" -> {
                        val level = commandPrefs.getFloat("value", 0.45f).coerceIn(0f, 1f)
                        applyMusicLiveVolume(level)
                        songCommandResult = "Command LIVE: gain musik siaran " + (level * 100f).toInt() + "%."
                    }
                }
            }
            delay(250)
        }
    }
    LaunchedEffect(Unit) {
        val playbackPrefs = context.getSharedPreferences("geozen_music_playback", android.content.Context.MODE_PRIVATE)
        while (true) {
            val player = songPlayer
            val track = songNowPlaying
            if (player != null && track != null) {
                val positionMs = runCatching { player.currentPosition.toLong() }.getOrDefault(0L)
                val durationMs = runCatching { player.duration.toLong() }.getOrDefault(0L)
                songProgress = if (durationMs > 0L) {
                    (positionMs.toFloat() / durationMs.toFloat() * 100f).coerceIn(0f, 100f)
                } else 0f
                playbackPrefs.edit()
                    .putString("title", track.title)
                    .putString("artist", track.artist)
                    .putString("requester", track.requester)
                    .putString("artwork_url", track.artworkUrl)
                    .putLong("position_ms", positionMs)
                    .putLong("duration_ms", durationMs)
                    .putBoolean("playing", songPlaying)
                    .apply()
            } else {
                songProgress = 0f
                playbackPrefs.edit().clear().apply()
            }
            delay(350)
        }
    }
    LaunchedEffect(Unit) {
        val remoteQueuePrefs = context.getSharedPreferences("geozen_remote_queue", android.content.Context.MODE_PRIVATE)
        var lastSnapshotAt = 0L
        while (true) {
            val updatedAt = remoteQueuePrefs.getLong("updated_at", 0L)
            if (updatedAt > lastSnapshotAt) {
                lastSnapshotAt = updatedAt
                val raw = remoteQueuePrefs.getString("snapshot", null)
                if (!raw.isNullOrBlank()) {
                    runCatching {
                        val snapshot = JSONObject(raw)
                        val remoteCurrent = snapshot.optJSONObject("current")
                        val remoteItems = snapshot.optJSONArray("queue") ?: org.json.JSONArray()
                        val previousTrackId = songNowPlaying?.trackId.orEmpty()
                        val nextCurrent = remoteCurrent?.let { item ->
                            SongRequest(
                                item.optString("title", "Unknown track"),
                                item.optString("artist", "Unknown artist"),
                                item.optString("requester", "LIVE viewer"),
                                item.optString("streamUrl", ""),
                                item.optString("trackId", ""),
                                artworkUrl = item.optString("thumbnail", item.optString("artworkUrl", "")),
                                durationMs = (item.optDouble("durationSeconds", 0.0) * 1000.0).toLong()
                            )
                        }
                        songQueue.clear()
                        for (i in 0 until remoteItems.length()) {
                            val item = remoteItems.optJSONObject(i) ?: continue
                            songQueue.add(SongRequest(
                                item.optString("title", "Unknown track"),
                                item.optString("artist", "Unknown artist"),
                                item.optString("requester", "LIVE viewer"),
                                item.optString("streamUrl", ""),
                                item.optString("trackId", ""),
                                artworkUrl = item.optString("thumbnail", item.optString("artworkUrl", "")),
                                durationMs = (item.optDouble("durationSeconds", 0.0) * 1000.0).toLong()
                            ))
                        }
                        if (nextCurrent?.trackId != previousTrackId) {
                            stopSongPlayer()
                            songNowPlaying = nextCurrent
                            if (nextCurrent != null && nextCurrent.sourceUri.isNotBlank()) {
                                startSongPlayback(nextCurrent)
                            } else if (nextCurrent != null) {
                                songCommandResult = "Lagu diterima, tetapi relay belum memberikan URL stream."
                            } else {
                                songCommandResult = if (songQueue.isEmpty()) "Queue LIVE kosong." else "Menunggu lagu berikutnya."
                            }
                        } else {
                            songNowPlaying = nextCurrent
                        }
                    }
                }
            }
            delay(400)
        }
    }
    val localAudioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val name = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':')?.ifBlank { "Audio lokal" } ?: "Audio lokal"
            songQueue.add(0, SongRequest(
                name,
                if (selectedLanguage == "en") "Local file" else "File lokal",
                "Host",
                "local:$uri"
            ))
            if (songNowPlaying == null) playNextSong() else songCommandResult = "File lokal ditambahkan ke antrean."
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            songPlayer?.let { player ->
                GeozenMusicAudio.detach(player)
                runCatching { player.stop() }
                runCatching { player.release() }
            }
            songPlayer = null
        }
    }
    var songRequestsEnabled by remember { mutableStateOf(setupPrefs.getBoolean("song_requests_enabled", true)) }
    var songMaxQueue by remember { mutableIntStateOf(setupPrefs.getInt("song_max_queue", 20).coerceIn(1, 20)) }
    var songCooldown by remember { mutableIntStateOf(setupPrefs.getInt("song_cooldown", 10).coerceIn(0, 120)) }
    var songRejectDuplicates by remember { mutableStateOf(setupPrefs.getBoolean("song_reject_duplicates", true)) }
    var songSettingsSyncStatus by remember { mutableStateOf("") }
    LaunchedEffect(songRequestsEnabled, songMaxQueue, songCooldown, songRejectDuplicates) {
        setupPrefs.edit()
            .putBoolean("song_requests_enabled", songRequestsEnabled)
            .putInt("song_max_queue", songMaxQueue)
            .putInt("song_cooldown", songCooldown)
            .putBoolean("song_reject_duplicates", songRejectDuplicates)
            .apply()
    }
    LaunchedEffect(tiktokSessionToken, songRequestsEnabled, songMaxQueue, songCooldown, songRejectDuplicates) {
        if (tiktokSessionToken.isBlank()) {
            songSettingsSyncStatus = if (selectedLanguage == "en") "Connect TikTok to sync LIVE request settings." else "Hubungkan TikTok untuk menyinkronkan pengaturan request LIVE."
        } else {
            delay(450)
            val relayBase = BuildConfig.GEOZEN_LIVE_RELAY_URL.trim().trimEnd('/')
            val oauthBase = BuildConfig.GEOZEN_OAUTH_BASE_URL.trim().trimEnd('/')
            val endpointBase = if (relayBase.startsWith("https://")) relayBase else oauthBase
            if (!endpointBase.startsWith("https://")) {
                songSettingsSyncStatus = if (selectedLanguage == "en") "LIVE backend URL is not configured." else "URL backend LIVE belum dikonfigurasi."
            } else {
                songSettingsSyncStatus = if (selectedLanguage == "en") "Syncing settings…" else "Menyinkronkan pengaturan…" 
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val connection = (URL("$endpointBase/api/song-settings").openConnection() as HttpURLConnection).apply {
                            requestMethod = "PUT"
                            connectTimeout = 10000
                            readTimeout = 12000
                            doOutput = true
                            setRequestProperty("Authorization", "Bearer $tiktokSessionToken")
                            setRequestProperty("Content-Type", "application/json; charset=utf-8")
                            setRequestProperty("Accept", "application/json")
                        }
                        try {
                            val payload = JSONObject()
                                .put("enabled", songRequestsEnabled)
                                .put("maxQueue", songMaxQueue)
                                .put("cooldownSeconds", songCooldown)
                                .put("rejectDuplicates", songRejectDuplicates)
                                .toString()
                            connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                            val status = connection.responseCode
                            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                            val responseBody = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                            if (status !in 200..299) {
                                val error = runCatching { JSONObject(responseBody).optString("error") }.getOrNull().orEmpty()
                                throw IllegalStateException(if (error.isBlank()) "HTTP $status" else "$error (HTTP $status)")
                            }
                            true
                        } finally { connection.disconnect() }
                    }.fold(
                        onSuccess = { true to "" },
                        onFailure = { false to (it.message ?: "network error") }
                    )
                }
                songSettingsSyncStatus = if (result.first) {
                    if (selectedLanguage == "en") "Settings synced to this TikTok account’s LIVE listener." else "Pengaturan tersinkron ke listener LIVE akun TikTok ini."
                } else {
                    (if (selectedLanguage == "en") "Settings sync failed: " else "Gagal sinkron pengaturan: ") + result.second
                }
            }
        }
    }

    val shellStage = when {
        splashVisible -> "splash"
        !setupComplete -> "onboarding"
        else -> "app"
    }
    if (shellStage != "app") {
        Crossfade(
            targetState = shellStage,
            animationSpec = androidx.compose.animation.core.tween(durationMillis = 380),
            label = "geozenLaunchFlow"
        ) { stage ->
            if (stage == "splash") {
                GeozenPremiumSplashScreen(
                    darkTheme = darkThemeEnabled,
                    accentColor = resolvedAccent,
                    onFinished = { splashVisible = false }
                )
            } else {
                GeozenFirstLaunchSetup(
                    language = selectedLanguage,
                    darkTheme = darkThemeEnabled,
                    accentColor = resolvedAccent,
                    tiktokConnected = tiktokConnected,
                    onTikTokLogin = onTikTokLogin,
                    onLanguageChange = { code ->
                        selectedLanguage = code
                        setupPrefs.edit().putString("language", code).apply()
                        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(code))
                    },
                    onContinue = {
                        setupPrefs.edit()
                            .putString("language", selectedLanguage)
                            .putBoolean("complete", true)
                            .putBoolean("permission_setup_v2", true)
                            .putBoolean("onboarding_complete_v3", true)
                            .apply()
                        setupComplete = true
                    }
                )
            }
        }
        return
    }
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        val originalFlags = window?.decorView?.systemUiVisibility ?: 0
        onDispose { window?.decorView?.systemUiVisibility = originalFlags }
    }
    SideEffect {
        EditorEnglish = selectedLanguage == "en"
        val decor = (context as? Activity)?.window?.decorView
        @Suppress("DEPRECATION")
        if (decor != null) decor.systemUiVisibility = if (immersiveEditor) {
            android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        } else 0
    }
    BackHandler(enabled = tab != "Studio" && !immersiveEditor) {
        tab = "Studio"
    }
    GeozenTheme(darkTheme = darkThemeEnabled, accentColor = resolvedAccent) {
        Scaffold(
            containerColor = Bg,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!immersiveEditor && tab != "Output") Surface(
                    color = Panel,
                    shadowElevation = 8.dp
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        HorizontalDivider(color = resolvedPalette.border.copy(alpha = 0.7f))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .heightIn(min = 66.dp)
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf("Studio", "Editor", "Songs", "Account Management", "Settings").forEach { name ->
                                val isSelected = tab == name
                                val navLabel = if (selectedLanguage == "en") when (name) {
                                    "Studio" -> "Home"
                                    "Songs" -> "Music"
                                    "Account Management" -> "Account"
                                    "Output" -> (if (selectedLanguage == "en") "Stream" else "Siaran")
                                    "Settings" -> (if (selectedLanguage == "en") "Settings" else "Setelan")
                                    else -> name
                                } else when (name) {
                                    "Studio" -> "Home"
                                    "Editor" -> "Editor"
                                    "Songs" -> "Musik"
                                    "Account Management" -> "Akun"
                                    "Output" -> "Siaran"
                                    "Settings" -> "Setelan"
                                    else -> name
                                }
                                val icon = when (name) {
                                    "Studio" -> Icons.Default.Home
                                    "Editor" -> Icons.Default.Layers
                                    "Songs" -> Icons.Default.MusicNote
                                    "Account Management" -> Icons.Default.AccountCircle
                                    else -> Icons.Default.Settings
                                }
                                Column(
                                    Modifier
                                        .weight(1f)
                                        .heightIn(min = 56.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .selectable(selected = isSelected, onClick = { tab = name }, role = Role.Tab)
                                        .testTag("nav_${name.lowercase().replace(' ', '_')}")
                                        .padding(horizontal = 2.dp, vertical = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Box(
                                        Modifier
                                            .width(46.dp)
                                            .height(30.dp)
                                            .background(
                                                if (isSelected) Accent.copy(alpha = 0.18f) else Color.Transparent,
                                                RoundedCornerShape(999.dp)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            icon,
                                            contentDescription = navLabel,
                                            tint = if (isSelected) Accent else Muted,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        navLabel,
                                        color = if (isSelected) Accent else Muted,
                                        fontSize = 10.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        ) { pad ->
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(pad)
                    .imePadding()
                    .then(
                        when {
                            tab == "Editor" && immersiveEditor -> Modifier
                            tab == "Songs" -> Modifier.padding(horizontal = 15.dp)
                            else -> Modifier.padding(horizontal = 15.dp, vertical = 8.dp)
                        }
                    )
            ) {
                if (tab != "Editor" || !immersiveEditor) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        GeozenBrandMark(size = 34.dp)
                        if (tab == "Output") {
                            IconButton(onClick = { tab = "Studio" }) {
                                Icon(Icons.Default.ArrowBack, contentDescription = if (selectedLanguage == "en") "Back to Home" else "Kembali ke Home", tint = Accent)
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                when (tab) {
                                    "Studio" -> "Home"
                                    "Editor" -> "Editor"
                                    "Output" -> if (selectedLanguage == "en") "Stream Settings" else "Pengaturan Siaran"
                                    "Songs" -> if (selectedLanguage == "en") "Music" else "Musik"
                                    "Account Management" -> if (selectedLanguage == "en") "Account" else "Akun"
                                    else -> if (selectedLanguage == "en") "Settings" else "Setelan"
                                },
                                fontFamily = GeozenDisplayFont,
                                color = UiText,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "GEOZEN • ${if (selectedLanguage == "en") "Live Studio" else "Studio LIVE"}",
                                fontFamily = GeozenMonoFont,
                                color = Muted,
                                fontSize = 9.sp,
                                letterSpacing = 0.6.sp
                            )
                        }
                        if (broadcastStatus == "live" || broadcastStatus == "connecting") {
                            GeozenStatusPill(
                                text = if (broadcastStatus == "live") "ON AIR" else "LINKING",
                                color = if (broadcastStatus == "live") resolvedPalette.danger else resolvedPalette.warning,
                                showDot = true
                            )
                        }
                    }
                }
                when (tab) {
                    "Studio" -> HomeDashboard(
                        openLiveSetup = showRequestedLiveSetup,
                        onLiveSetupOpened = { showRequestedLiveSetup = false },
                        outputName = outputPreset.name,
                        resolution = "${outputPreset.width} × ${outputPreset.height}",
                        fps = fps,
                        bitrate = bitrate,
                        captureReady = capturePermissionGranted,
                        outputPreview = outputPreset.layers.map { it.toPreviewItem() },
                        recording = recording,
                        onClearCapture = { clearOutputCapture() },
                        onToggleRecording = { if (recording) stopOutputRecording() else startOutputRecording() },
                        darkTheme = darkThemeEnabled,
                        accentColor = Accent,
                        language = selectedLanguage,
                        testEvent = homeTestEvent,
                        onTestEvent = { triggerHomeTestEvent(it) },
                        broadcastStatus = broadcastStatus,
                        broadcastMessage = broadcastMessage,
                        onGoLive = { startLiveFlow() },
                        onStopLive = { stopLiveFlow() },
                        onOpenTikTokLiveMonitor = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://livecenter.tiktok.com/live_monitor?apply_mode=11")))
                            }.onFailure { error ->
                                Toast.makeText(context, "Tidak bisa membuka TikTok LIVE Monitor: ${error.message ?: "error"}", Toast.LENGTH_LONG).show()
                            }
                        },
                        onOpenEditor = { tab = "Editor" },
                        onOpenOutputSettings = { tab = "Output" },
                    )
                    "Editor" -> Editor(
                        w, h, layers, selected, homeTestEvent, presets.toList(), activePresetIndex, outputPresetIndex,
                        onBack = { tab = "Studio"; immersiveEditor = false },
                        onNavigate = { destination -> tab = destination; immersiveEditor = false },
                        onImmersiveChange = { immersiveEditor = it },
                        onTestEvent = { triggerHomeTestEvent(it) },
                        onSave = {
                            setupPrefs.edit().putString("presets", serializePresets(presets))
                                .putInt("activePreset", activePresetIndex).putInt("outputPreset", outputPresetIndex).apply()
                            if (activePresetIndex == outputPresetIndex) {
                                notifyLiveOutputPresetChanged(outputPresetIndex)
                            }
                        },
                        onRestore = { snap ->
                            activePreset.width = snap.width; activePreset.height = snap.height; w = snap.width; h = snap.height
                            layers.clear()
                            snap.layers.forEach { layers.add(it.toLayer()) }
                        },
                        onRenamePreset = { i, name -> presets.getOrNull(i)?.name = name },
                        onPreset = { i -> activePresetIndex = i; w = presets[i].width; h = presets[i].height; selected = -1 },
                        onSetOutputPreset = { i ->
                            val safeIndex = i.coerceIn(0, presets.lastIndex)
                            outputPresetIndex = safeIndex
                            val selectedOutput = presets[safeIndex]
                            val dimensions = outputFrameDimensions(outputResolution, outputOrientation)
                            selectedOutput.width = dimensions.first
                            selectedOutput.height = dimensions.second
                            normalizeCapturePresetLandscape(selectedOutput)
                            if (activePresetIndex == safeIndex) { w = dimensions.first; h = dimensions.second }
                            setupPrefs.edit()
                                .putString("presets", serializePresets(presets))
                                .putString("output_orientation", outputOrientation)
                                .putInt("activePreset", activePresetIndex)
                                .putInt("outputPreset", safeIndex)
                                .apply()
                            notifyLiveOutputPresetChanged(safeIndex)
                        },
                        onAuthorizeCapture = { requestScreenCapture {} },
                        onNewPreset = { name -> presets.add(OverlayPreset(name.ifBlank { "Overlay ${presets.size + 1}" })); activePresetIndex = presets.lastIndex; w = activePreset.width; h = activePreset.height; selected = -1 },
                        onDuplicate = { sourceIndex ->
                            val source = presets.getOrNull(sourceIndex)
                            if (source != null) {
                                val copy = OverlayPreset("${source.name} Copy", source.width, source.height)
                                source.layers.forEach { layer ->
                                    copy.layers.add(layer.toSnapshot().copy(id = nextId++).toLayer())
                                }
                                presets.add(copy)
                                activePresetIndex = presets.lastIndex
                                w = copy.width
                                h = copy.height
                                selected = -1
                                setupPrefs.edit()
                                    .putString("presets", serializePresets(presets))
                                    .putInt("activePreset", activePresetIndex)
                                    .apply()
                            }
                        },
                        onDeletePreset = { deleteIndex ->
                            if (presets.size > 1 && deleteIndex in presets.indices) {
                                val oldActive = activePresetIndex
                                val oldOutput = outputPresetIndex
                                presets.removeAt(deleteIndex)
                                activePresetIndex = when {
                                    oldActive == deleteIndex -> deleteIndex.coerceAtMost(presets.lastIndex)
                                    oldActive > deleteIndex -> oldActive - 1
                                    else -> oldActive
                                }.coerceIn(0, presets.lastIndex)
                                outputPresetIndex = when {
                                    oldOutput == deleteIndex -> activePresetIndex
                                    oldOutput > deleteIndex -> oldOutput - 1
                                    else -> oldOutput
                                }.coerceIn(0, presets.lastIndex)
                                w = presets[activePresetIndex].width
                                h = presets[activePresetIndex].height
                                selected = -1
                                setupPrefs.edit()
                                    .putString("presets", serializePresets(presets))
                                    .putInt("activePreset", activePresetIndex)
                                    .putInt("outputPreset", outputPresetIndex)
                                    .apply()
                                notifyLiveOutputPresetChanged(outputPresetIndex)
                            }
                        },
                        onResolution = { nw, nh ->
                            activePreset.width = nw
                            activePreset.height = nh
                            normalizeCapturePresetLandscape(activePreset)
                            w = nw
                            h = nh
                            if (activePresetIndex == outputPresetIndex) {
                                outputOrientation = if (nw >= nh) "Landscape" else "Portrait"
                                setupPrefs.edit().putString("output_orientation", outputOrientation).apply()
                            }
                        },
                        onApplyTemplate = { name, items ->
                            val createTemplate = {
                                val preset = OverlayPreset(name)
                                items.forEach { source ->
                                    val type = source.substringBefore("|")
                                    preset.layers.add(Layer(nextId++, type).also { layer ->
                                        layer.detail = source.substringAfter("|", "")
                                        when (type) {
                                            "Screen Capture", "Game Capture" -> { layer.x = 0f; layer.y = 0f; layer.width = 1f; layer.height = 1f }
                                            "Shape / Panel" -> {
                                                layer.x = .04f; layer.y = .76f; layer.width = .68f; layer.height = .16f
                                                layer.backgroundColor = "#1B2635"; layer.gradientEndColor = "#334155"
                                                layer.imageFit = "Gradient"; layer.cornerRadius = 18f
                                                layer.borderColor = "#E0B15A"; layer.borderWidth = 1f
                                            }
                                            "Text" -> { layer.x = .08f; layer.y = .79f; layer.width = .58f; layer.height = .1f; layer.textBold = true }
                                            "LIVE Alert" -> { layer.x = .04f; layer.y = .12f; layer.width = .62f; layer.height = .16f }
                                            "Music Widget" -> { layer.x = .04f; layer.y = .78f; layer.width = .82f; layer.height = .18f }
                                            "Song Request" -> {
                                                layer.x = .06f; layer.y = .76f; layer.width = .76f; layer.height = .16f
                                                layer.musicStyle = "Compact"; layer.musicAccentColor = "#E0B15A"
                                                layer.musicShowCover = false; layer.musicShowProgress = true
                                                layer.musicShowRequester = true; layer.musicQueueCount = 3
                                            }
                                            "Running Text" -> { layer.x = .04f; layer.y = .04f; layer.width = .92f; layer.height = .06f }
                                            else -> { layer.x = .06f; layer.y = .12f; layer.width = .55f; layer.height = .1f }
                                        }
                                    })
                                }
                                presets.add(preset)
                                activePresetIndex = presets.lastIndex
                                w = preset.width; h = preset.height; selected = -1
                            }
                            if (items.any { it.substringBefore("|") == "Screen Capture" || it.substringBefore("|") == "Game Capture" } &&
                                (capturePermissionData == null || capturePermissionResultCode != Activity.RESULT_OK)) {
                                requestScreenCapture(createTemplate)
                            } else createTemplate()
                        },
                        add = { source -> addOverlaySource(source) },
                        select = { selected = it },
                        move = { id, dx, dy -> layers.firstOrNull { it.id == id && !it.locked }?.let {
                            val layerScale = it.scale.coerceIn(0.1f, 4f)
                            val maxX = (1f - it.width * layerScale).coerceAtLeast(0f)
                            val maxY = (1f - it.height * layerScale).coerceAtLeast(0f)
                            it.x = (it.x + dx).coerceIn(0f, maxX)
                            it.y = (it.y + dy).coerceIn(0f, maxY)
                        } },
                        toggle = { id -> layers.firstOrNull { it.id == id && !it.locked }?.let { it.visible = !it.visible } },
                        delete = { id -> if (layers.firstOrNull { it.id == id }?.locked != true) { layers.removeAll { it.id == id }; if (selected == id) selected = -1 } },
                        reorder = { id, d ->
                            val i = layers.indexOfFirst { it.id == id }
                            if (i >= 0 && !layers[i].locked && layers[i].type !in listOf("Screen Capture", "Game Capture")) {
                                val target = if (d < 0) {
                                    (i - 1 downTo 0).firstOrNull { layers[it].type !in listOf("Screen Capture", "Game Capture") }
                                } else {
                                    (i + 1 until layers.size).firstOrNull { layers[it].type !in listOf("Screen Capture", "Game Capture") }
                                }
                                if (target != null) {
                                    val item = layers[i]
                                    layers[i] = layers[target]
                                    layers[target] = item
                                }
                            }
                        },
                        duplicateLayer = { id ->
                            val index = layers.indexOfFirst { it.id == id }
                            if (index >= 0) {
                                val source = layers[index]
                                val duplicate = source.toSnapshot().copy(
                                    id = nextId++,
                                    x = (source.x + .03f).coerceIn(0f, (1f - source.width).coerceAtLeast(0f)),
                                    y = (source.y + .03f).coerceIn(0f, (1f - source.height).coerceAtLeast(0f)),
                                    locked = false
                                ).toLayer()
                                layers.add(index + 1, duplicate)
                                selected = duplicate.id
                            }
                        },
                        language = selectedLanguage,
                        captureReady = capturePermissionGranted
                    )
                    "Songs" -> SongRequestScreen(
                        language = selectedLanguage,
                        settingsSyncStatus = songSettingsSyncStatus,
                        queue = songQueue.toList(), nowPlaying = songNowPlaying,
                        commandInput = songCommandInput, onCommandInput = { songCommandInput = it }, commandResult = songCommandResult,
                        role = songRole, onRole = { songRole = it }, playing = songPlaying,
                        progressPercent = songProgress,
                        volume = musicVolume,
                        onVolumeChange = { applyMusicVolume(it) },
                        onTogglePlaying = {
                            val current = songNowPlaying
                            songPlayer?.let { player ->
                                runCatching { if (player.isPlaying) { player.pause(); songPlaying = false } else { player.play(); songPlaying = true } }
                                    .onFailure { songCommandResult = "Kontrol pemutar gagal: ${it.message ?: "error"}" }
                            } ?: run { songCommandResult = "Belum ada lagu yang bisa diputar." }
                        },
                        enabled = songRequestsEnabled, onEnabled = { songRequestsEnabled = it },
                        maxQueue = songMaxQueue, onMaxQueue = { songMaxQueue = it.coerceIn(1, 20) },
                        cooldown = songCooldown, onCooldown = { songCooldown = it.coerceIn(0, 120) },
                        rejectDuplicates = songRejectDuplicates, onRejectDuplicates = { songRejectDuplicates = it },
                        onPrevious = { playPreviousSong() },
                        onNext = {
                            if (songNowPlaying?.trackId?.isNotBlank() == true || songQueue.any { it.trackId.isNotBlank() }) {
                                context.startService(Intent(context, FloatingMonitorService::class.java).setAction(FloatingMonitorService.ACTION_HOST_SKIP))
                            } else playNextSong()
                        },
                        onClear = {
                            if (songNowPlaying?.trackId?.isNotBlank() == true || songQueue.any { it.trackId.isNotBlank() }) {
                                context.startService(Intent(context, FloatingMonitorService::class.java).setAction(FloatingMonitorService.ACTION_HOST_CLEAR))
                            } else {
                                songQueue.clear()
                                stopSongPlayer()
                                songNowPlaying = null
                                songCommandResult = "Antrean lokal dikosongkan."
                            }
                        },
                        onRemoveItem = { id ->
                            val index = songQueue.indexOfFirst { it.id == id }
                            if (index >= 0 && songQueue[index].trackId.isBlank()) {
                                songQueue.removeAt(index)
                                songCommandResult = "Lagu dihapus dari antrean lokal."
                            }
                        },
                        onMoveItem = { id, direction ->
                            val index = songQueue.indexOfFirst { it.id == id }
                            val target = if (direction == "up") index - 1 else index + 1
                            if (index >= 0 && target in songQueue.indices &&
                                songQueue[index].trackId.isBlank() && songQueue[target].trackId.isBlank()
                            ) {
                                val item = songQueue.removeAt(index)
                                songQueue.add(target, item)
                                songCommandResult = "Urutan antrean lokal diperbarui."
                            }
                        },
                        searching = songSearchBusy,
                        onPickLocal = { localAudioPicker.launch(arrayOf("audio/*")) },
                        onRunCommand = {
                            val raw = songCommandInput.trim()
                            val command = LiveCommandParser.parse(raw)
                            val privileged = songRole != "Viewer belum follow"
                            when {
                                !songRequestsEnabled -> songCommandResult = "Song Request sedang nonaktif."
                                command == null -> songCommandResult = "Command tidak dikenal. Ketik !help."
                                command is LiveChatCommand.SongRequest -> {
                                    val allowedRequest = privileged || raw.startsWith("!play ", ignoreCase = true)
                                    when {
                                        !allowedRequest -> songCommandResult = "Viewer belum follow hanya boleh memakai !play."
                                        (songQueue.size + (if (songNowPlaying == null) 0 else 1)) >= songMaxQueue -> songCommandResult = "Antrean sudah mencapai batas."
                                        songRejectDuplicates && (songNowPlaying?.title.equals(command.query, true) || songQueue.any { it.title.equals(command.query, true) }) -> songCommandResult = "Lagu tersebut sudah ada di antrean."
                                        else -> {
                                            songSearchBusy = true
                                            songCommandResult = "Mencari lagu di katalog Audius…"
                                            musicScope.launch {
                                                try {
                                                    val result = withContext(Dispatchers.IO) {
                                                        val query = URLEncoder.encode(command.query, "UTF-8")
                                                        val apiBases = listOf(
                                                            "https://api.audius.co/v1",
                                                            "https://discoveryprovider.audius.co/v1"
                                                        )
                                                        var foundTrack: SongRequest? = null
                                                        var lastSearchError: Exception? = null
                                                        for (apiBase in apiBases) {
                                                            val endpoint = URL("$apiBase/tracks/search?query=$query&limit=12&sort_method=relevant&app_name=GEOZEN")
                                                            val connection = (endpoint.openConnection() as HttpURLConnection).apply {
                                                                requestMethod = "GET"
                                                                connectTimeout = 10_000
                                                                readTimeout = 10_000
                                                                setRequestProperty("Accept", "application/json")
                                                            }
                                                            try {
                                                                if (connection.responseCode !in 200..299) {
                                                                    throw IllegalStateException("Katalog Audius merespons HTTP ${connection.responseCode}.")
                                                                }
                                                                val payload = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                                                                lastSearchError = null
                                                                val tracks = payload.optJSONArray("data") ?: org.json.JSONArray()
                                                                foundTrack = (0 until tracks.length()).asSequence()
                                                                    .mapNotNull { tracks.optJSONObject(it) }
                                                                    .firstOrNull { item ->
                                                                        item.optString("id").isNotBlank() &&
                                                                            item.optBoolean("is_streamable", true) &&
                                                                            item.optInt("duration", 0) in 1..600
                                                                    }?.let { item ->
                                                                        val id = item.optString("id")
                                                                        SongRequest(
                                                                            item.optString("title", command.query),
                                                                            item.optJSONObject("user")?.optString("name", "Audius artist") ?: "Audius artist",
                                                                            songRole,
                                                                            "$apiBase/tracks/${URLEncoder.encode(id, "UTF-8")}/stream?app_name=GEOZEN",
                                                                            id,
                                                                            artworkUrl = item.optJSONObject("artwork")?.optString("480x480")
                                                                                ?.takeIf { it.isNotBlank() }
                                                                                ?: item.optJSONObject("artwork")?.optString("150x150").orEmpty(),
                                                                            durationMs = item.optLong("duration", 0L) * 1000L
                                                                        )
                                                                    }
                                                                if (foundTrack != null) break
                                                            } catch (error: Exception) {
                                                                lastSearchError = error
                                                            } finally {
                                                                connection.disconnect()
                                                            }
                                                        }
                                                        if (foundTrack == null && lastSearchError != null) throw lastSearchError!!
                                                        foundTrack
                                                    }
                                                    if (result == null) {
                                                        songCommandResult = "Lagu tidak ditemukan, tidak streamable, atau durasinya melebihi 10 menit."
                                                    } else {
                                                        val duplicate = songNowPlaying?.let { it.title.equals(result.title, true) && it.artist.equals(result.artist, true) } == true ||
                                                            songQueue.any { it.title.equals(result.title, true) && it.artist.equals(result.artist, true) }
                                                        if (duplicate && songRejectDuplicates) {
                                                            songCommandResult = "Lagu tersebut sudah ada di antrean."
                                                        } else if (songQueue.size + (if (songNowPlaying == null) 0 else 1) >= songMaxQueue) {
                                                            songCommandResult = "Antrean sudah mencapai batas."
                                                        } else if (songNowPlaying == null) {
                                                            songNowPlaying = result
                                                            startSongPlayback(result)
                                                        } else {
                                                            songQueue.add(result)
                                                            songCommandResult = "Lagu ditambahkan ke antrean: ${result.title}"
                                                        }
                                                    }
                                                } catch (error: Exception) {
                                                    songCommandResult = "Pencarian lagu gagal: ${error.message ?: "koneksi bermasalah"}"
                                                } finally {
                                                    songSearchBusy = false
                                                }
                                            }
                                        }
                                    }
                                }
                                command == LiveChatCommand.Skip -> if (privileged) {
                                    if (songNowPlaying?.trackId?.isNotBlank() == true || songQueue.any { it.trackId.isNotBlank() }) {
                                        context.startService(Intent(context, FloatingMonitorService::class.java).setAction(FloatingMonitorService.ACTION_HOST_SKIP))
                                        songCommandResult = "Perintah next dikirim ke antrean LIVE."
                                    } else playNextSong()
                                } else songCommandResult = "Command ini hanya untuk host, moderator, atau viewer yang follow."
                                command == LiveChatCommand.Pause -> if (privileged && songPlayer != null) {
                                    runCatching { songPlayer?.pause() }
                                    songPlaying = false
                                    songCommandResult = "Pemutaran file lokal dijeda."
                                } else songCommandResult = "Pause hanya mengontrol audio lokal GEOZEN pada mode demo."
                                command == LiveChatCommand.Resume -> if (privileged && songPlayer != null) {
                                    runCatching { songPlayer?.play() }
                                    songPlaying = true
                                    songCommandResult = "Pemutaran file lokal dilanjutkan."
                                } else songCommandResult = "Tidak ada pemutar audio lokal yang bisa dilanjutkan."
                                command == LiveChatCommand.ShowQueue -> songCommandResult = "Antrean: ${songQueue.size} lagu."
                                command == LiveChatCommand.NowPlaying -> songCommandResult = songNowPlaying?.let { "Sedang dipilih: ${it.title} — ${it.artist}" } ?: "Belum ada lagu aktif."
                                command == LiveChatCommand.ClearQueue -> if (privileged) {
                                    if (songNowPlaying?.trackId?.isNotBlank() == true || songQueue.any { it.trackId.isNotBlank() }) {
                                        context.startService(Intent(context, FloatingMonitorService::class.java).setAction(FloatingMonitorService.ACTION_HOST_CLEAR))
                                        songCommandResult = "Perintah kosongkan antrean dikirim ke LIVE."
                                    } else {
                                        songQueue.clear()
                                        stopSongPlayer()
                                        songNowPlaying = null
                                        songCommandResult = "Antrean lokal dikosongkan."
                                    }
                                } else songCommandResult = "Command ini hanya untuk host, moderator, atau viewer yang follow."
                                command == LiveChatCommand.Help -> songCommandResult = "!play Judul Lagu • !req Judul Lagu • !skip • !pause • !resume • !queue • !np • !clear"
                            }
                        }
                    )
                    "Output" -> OutputSettingsPanel(
                        language = selectedLanguage,
                        darkTheme = darkThemeEnabled,
                        accentColorName = accentColorName,
                        onLanguageChange = { next ->
                            selectedLanguage = next
                            setupPrefs.edit().putString("language", next).apply()
                            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(next))
                        },
                        onDarkThemeChange = { next ->
                            darkThemeEnabled = next
                            setupPrefs.edit().putBoolean("dark_theme", next).apply()
                        },
                        onAccentColorChange = { next ->
                            accentColorName = next
                            setupPrefs.edit().putString("accent_color", next).apply()
                        },
                        onResetLocalData = { showResetLocalDataConfirm = true },
                        broadcastStatus = broadcastStatus,
                        broadcastMessage = broadcastMessage,
                        onGoLive = { startLiveFlow() },
                        onStopLive = { stopLiveFlow() },
                        rtmpUrl = rtmpUrl,
                        onRtmpUrlChange = { rtmpUrl = it; rtmpConfigSaved = false },
                        streamKey = streamKey,
                        onStreamKeyChange = { streamKey = it; rtmpConfigSaved = false },
                        revealKey = revealKey,
                        onRevealKey = { revealKey = it },
                        rtmpConfigSaved = rtmpConfigSaved,
                        onSaveRtmp = {
                            val validUrl = isValidRtmpServerUrl(rtmpUrl)
                            if (!validUrl || streamKey.isBlank()) {
                                rtmpConfigSaved = false
                                Toast.makeText(context, "Masukkan server RTMP/RTMPS dan stream key yang valid.", Toast.LENGTH_LONG).show()
                            } else {
                                streamMode = "Custom RTMP (fallback)"
                                setupPrefs.edit()
                                    .putString("stream_mode", streamMode)
                                    .putString("rtmp_url", rtmpUrl.trim())
                                    .putBoolean("rtmp_saved", true)
                                    .apply()
                                saveEncryptedRtmpKey(setupPrefs, streamKey.trim())
                                rtmpConfigSaved = true
                                Toast.makeText(context, "Output RTMP tersimpan aman di perangkat.", Toast.LENGTH_SHORT).show()
                            }
                        },
                        canvasWidth = outputPreset.width,
                        canvasHeight = outputPreset.height,
                        editorPresetName = presets.getOrNull(activePresetIndex)?.name.orEmpty(),
                        outputPresetName = outputPreset.name,
                        isEditorPresetOutput = activePresetIndex == outputPresetIndex,
                        onCanvasSizeChange = { width, height ->
                            outputPreset.width = width
                            outputPreset.height = height
                            normalizeCapturePresetLandscape(outputPreset)
                            outputOrientation = if (width >= height) "Landscape" else "Portrait"
                            if (activePresetIndex == outputPresetIndex) { w = width; h = height }
                            setupPrefs.edit()
                                .putString("presets", serializePresets(presets))
                                .putString("output_orientation", outputOrientation)
                                .putInt("outputPreset", outputPresetIndex)
                                .apply()
                            notifyLiveOutputPresetChanged(outputPresetIndex)
                        },
                        captureReady = capturePermissionData != null && capturePermissionResultCode == Activity.RESULT_OK,
                        outputResolution = outputResolution,
                        outputOrientation = outputOrientation,
                        onOrientationChange = { orientation ->
                            outputOrientation = if (orientation == "Portrait") "Portrait" else "Landscape"
                            val dimensions = outputFrameDimensions(outputResolution, outputOrientation)
                            outputPreset.width = dimensions.first
                            outputPreset.height = dimensions.second
                            normalizeCapturePresetLandscape(outputPreset)
                            if (activePresetIndex == outputPresetIndex) { w = dimensions.first; h = dimensions.second }
                            setupPrefs.edit().putString("presets", serializePresets(presets))
                                .putString("output_orientation", outputOrientation).apply()
                            notifyLiveOutputPresetChanged(outputPresetIndex)
                        },
                        onResolutionChange = { resolution ->
                            outputResolution = resolution
                            qualityMode = "Custom"
                            val dimensions = outputFrameDimensions(resolution, outputOrientation)
                            outputPreset.width = dimensions.first
                            outputPreset.height = dimensions.second
                            normalizeCapturePresetLandscape(outputPreset)
                            if (activePresetIndex == outputPresetIndex) { w = dimensions.first; h = dimensions.second }
                            setupPrefs.edit().putString("presets", serializePresets(presets)).apply()
                            notifyLiveOutputPresetChanged(outputPresetIndex)
                        },
                        fps = fps,
                        onFpsChange = { fps = it; qualityMode = "Custom" },
                        bitrate = bitrate,
                        onBitrateChange = { bitrate = it.filter(Char::isDigit).take(5); qualityMode = "Custom" },
                        codec = codec,
                        onCodecChange = { codec = it },
                        encoder = encoder,
                        onEncoderChange = { encoder = it },
                        qualityMode = qualityMode,
                        onQualityModeChange = { mode ->
                            qualityMode = mode
                            when (mode) {
                                "Automatic" -> {
                                    outputResolution = if (hasNetworkRecommendation) recommendedResolution else "720p"
                                    fps = if (hasNetworkRecommendation) recommendedFps else "30"
                                    bitrate = if (hasNetworkRecommendation) recommendedBitrate else "2500"
                                }
                                "Light" -> { outputResolution = "480p"; fps = "30"; bitrate = "1200" }
                                "Heavy" -> { outputResolution = "1080p"; fps = "30"; bitrate = "4500" }
                            }
                            val dimensions = outputFrameDimensions(outputResolution, outputOrientation)
                            outputPreset.width = dimensions.first
                            outputPreset.height = dimensions.second
                            normalizeCapturePresetLandscape(outputPreset)
                            if (activePresetIndex == outputPresetIndex) { w = dimensions.first; h = dimensions.second }
                            setupPrefs.edit().putString("presets", serializePresets(presets)).apply()
                            notifyLiveOutputPresetChanged(outputPresetIndex)
                        },
                        deviceReport = deviceReport,
                        onDeviceTest = { scanDeviceCapabilities() },
                        onDeviceReport = { deviceReport = it },
                        recommendedResolution = recommendedResolution,
                        recommendedFps = recommendedFps,
                        recommendedBitrate = recommendedBitrate,
                        hasNetworkRecommendation = hasNetworkRecommendation,
                        onRecommendation = { res, frameRate, videoBitrate ->
                            recommendedResolution = res
                            recommendedFps = frameRate
                            recommendedBitrate = videoBitrate
                            hasNetworkRecommendation = true
                        },
                        onApplyRecommendation = {
                            outputResolution = recommendedResolution
                            fps = recommendedFps
                            bitrate = recommendedBitrate
                            qualityMode = "Custom"
                        }
                    )
                    "Account Management" -> Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(if (selectedLanguage == "en") "Account Management" else "Manajemen Akun", color = if (darkThemeEnabled) Color.White else Color(0xFF18202C), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Text(
                                if (selectedLanguage == "en") "Manage the TikTok account and its LIVE connection."
                                else "Kelola akun TikTok dan koneksi LIVE yang terhubung.",
                                color = Muted, fontSize = 11.sp
                            )
                        }
                        Surface(color = Panel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Box(
                                        Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(Accent.copy(alpha = .14f))
                                            .border(1.dp, Accent.copy(alpha = .32f), RoundedCornerShape(13.dp)),
                                        contentAlignment = Alignment.Center
                                    ) { Icon(Icons.Default.AccountCircle, null, tint = Accent, modifier = Modifier.size(25.dp)) }
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(if (selectedLanguage == "en") "TikTok connection" else "Koneksi TikTok", color = Muted, fontSize = 10.sp)
                                        Text(
                                            if (tiktokConnected) tiktokDisplayName.ifBlank { "TikTok account connected" }
                                            else if (selectedLanguage == "en") "No account connected" else "Belum ada akun terhubung",
                                            color = if (darkThemeEnabled) Color.White else Color(0xFF18202C), fontSize = 14.sp, fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Surface(color = (if (tiktokConnected) Color(0xFF80D6A2) else Accent).copy(alpha = .13f), shape = RoundedCornerShape(20.dp)) {
                                        Text(if (tiktokConnected) "CONNECTED" else "DISCONNECTED", color = if (tiktokConnected) Color(0xFF80D6A2) else Accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp))
                                    }
                                }
                                HorizontalDivider(color = Muted.copy(alpha = .18f))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(if (selectedLanguage == "en") "Account identity" else "Identitas akun", color = Muted, fontSize = 9.sp)
                                        Text(if (tiktokUsername.isNotBlank()) "@$tiktokUsername" else "—", color = if (darkThemeEnabled) Color.White else Color(0xFF18202C), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(if (selectedLanguage == "en") "LIVE publishing access" else "Akses publikasi LIVE", color = Muted, fontSize = 9.sp)
                                        Text(
                                            if (selectedLanguage == "en") "Not verified" else "Belum terverifikasi",
                                            color = if (darkThemeEnabled) Color.White else Color(0xFF18202C), fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                        Surface(color = Panel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(if (tiktokConnected) (if (selectedLanguage == "en") "CONNECTED" else "TERHUBUNG") else (if (selectedLanguage == "en") "NOT CONNECTED" else "BELUM TERHUBUNG"), color = if (tiktokConnected) Color(0xFF80D6A2) else Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Text(if (tiktokConnected) tiktokDisplayName.ifBlank { "TikTok account connected" } else if (selectedLanguage == "en") "Connect your TikTok account through the official login page." else "Hubungkan akun TikTok melalui halaman login resmi.", color = if (darkThemeEnabled) Color.White else Color(0xFF18202C), fontWeight = FontWeight.SemiBold)
                                if (tiktokStatus.isNotBlank()) Text(tiktokStatus, color = Muted, fontSize = 10.sp)
                                if (tiktokConnected) Text(
                                    if (selectedLanguage == "en") "Connecting an account does not grant LIVE publishing permission. Official direct publishing is not available yet; use the optional RTMP fallback in Output when configured." else "Akun yang terhubung belum otomatis memberi izin untuk memublikasikan siaran LIVE. Publikasi langsung resmi belum tersedia; gunakan RTMP fallback di Output jika sudah dikonfigurasi.",
                                    color = Muted, fontSize = 10.sp, lineHeight = 14.sp
                                )
                                if (tiktokConnected) {
                                    OutlinedButton(onClick = onTikTokLogout, modifier = Modifier.fillMaxWidth()) { Text(if (selectedLanguage == "en") "Disconnect account" else "Putuskan akun") }
                                } else {
                                    Button(
                                        onClick = onTikTokLogin,
                                        modifier = Modifier.fillMaxWidth(),
                                        enabled = BuildConfig.GEOZEN_OAUTH_BASE_URL.trim().startsWith("https://")
                                    ) { Text(if (selectedLanguage == "en") "Connect TikTok" else "Hubungkan TikTok") }
                                }
                            }
                        }
                        Surface(color = Panel, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Text(
                                    if (selectedLanguage == "en") "TikTok LIVE monitor" else "Monitor TikTok LIVE",
                                    color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold
                                )
                                Text(
                                    if (selectedLanguage == "en") "The monitor listens to the TikTok account connected above. The username comes from that account's authorized profile; it cannot be overridden here."
                                    else "Monitor memakai akun TikTok yang terhubung di atas. Username diambil dari profil akun yang diizinkan dan tidak bisa diganti dari sini.",
                                    color = Muted, fontSize = 10.sp
                                )
                                if (tiktokUsername.isNotBlank()) {
                                    Text("@$tiktokUsername", color = if (darkThemeEnabled) Color.White else Color(0xFF18202C), fontWeight = FontWeight.SemiBold)
                                } else {
                                    Text(
                                        if (selectedLanguage == "en") "This TikTok account did not provide an authorized username. Reconnect with the required profile scope before starting the monitor."
                                        else "Akun TikTok belum memberikan username yang diizinkan. Hubungkan ulang dengan izin profil yang diperlukan sebelum memulai monitor.",
                                        color = Muted, fontSize = 9.sp
                                    )
                                }
                                Surface(
                                    color = resolvedPalette.panelElevated,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, resolvedPalette.border.copy(alpha = 0.65f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            if (selectedLanguage == "en") "AUTOMATIC LIVE LISTENER" else "LISTENER LIVE OTOMATIS",
                                            color = Accent,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            if (!tiktokConnected) {
                                                if (selectedLanguage == "en") "Connect your TikTok account first. GEOZEN starts its self-hosted TikTok LIVE listener automatically when a GEOZEN LIVE session begins."
                                                else "Hubungkan akun TikTok terlebih dahulu. GEOZEN menjalankan listener TikTok LIVE mandiri saat sesi LIVE melalui GEOZEN dimulai."
                                            } else {
                                                if (selectedLanguage == "en") "The listener starts with a GEOZEN LIVE session and stops when that session ends. Check its connection status in the Floating LIVE Monitor."
                                                else "Listener tersambung saat sesi LIVE melalui GEOZEN dimulai dan berhenti saat sesi berakhir. Periksa status koneksinya melalui Floating LIVE Monitor."
                                            },
                                            color = Muted,
                                            fontSize = 9.sp,
                                            lineHeight = 13.sp
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Surface(color = Panel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    if (selectedLanguage == "en") "Official LIVE access status: Not verified" else "Status akses LIVE resmi: Belum terverifikasi",
                                    color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold
                                )
                                Text(
                                    if (selectedLanguage == "en") "TikTok Login Kit confirms profile identity only. LIVE eligibility and direct publishing cannot currently be verified through an official TikTok API. Use TikTok LIVE Center for eligibility and category settings."
                                    else "TikTok Login Kit hanya mengonfirmasi identitas profil. Kelayakan LIVE dan publikasi langsung belum dapat diverifikasi melalui API resmi TikTok. Periksa kelayakan dan kategori melalui TikTok LIVE Center.",
                                    color = Muted, fontSize = 10.sp, lineHeight = 14.sp
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                    Button(
                                        onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://livecenter.tiktok.com/live_monitor?apply_mode=11"))) },
                                        modifier = Modifier.weight(1.15f)
                                    ) { Text(if (selectedLanguage == "en") "LIVE Center" else "LIVE Center", fontSize = 9.sp, maxLines = 1) }
                                    OutlinedButton(
                                        onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.tiktok.com/live/studio/help/article/Before-you-go-LIVE/Apply-for-LIVE-access"))) },
                                        modifier = Modifier.weight(1f)
                                    ) { Text(if (selectedLanguage == "en") "LIVE guide" else "Panduan", fontSize = 9.sp, maxLines = 1) }
                                    OutlinedButton(
                                        onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://support.tiktok.com/id/live-gifts-wallet/tiktok-live/issues-with-tiktok-live"))) },
                                        modifier = Modifier.weight(1f)
                                    ) { Text(if (selectedLanguage == "en") "TikTok Help" else "Bantuan", fontSize = 9.sp, maxLines = 1) }
                                }
                            }
                        }
                    }
                    "Settings" -> Column(Modifier.fillMaxSize()) {
                        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
                            Text(if (selectedLanguage == "en") "App settings" else "Pengaturan aplikasi", color = if (darkThemeEnabled) Color.White else Color(0xFF18202C), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Text(
                                if (selectedLanguage == "en") "Language, appearance, updates and support."
                                else "Bahasa, tampilan, pembaruan, dan dukungan pengembang.",
                                color = Muted, fontSize = 11.sp
                            )
                        Spacer(Modifier.height(8.dp))
                        Surface(color = Panel, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Text(if (selectedLanguage == "en") "App language" else "Bahasa aplikasi", color = if (darkThemeEnabled) Color.White else Color(0xFF18202C), fontWeight = FontWeight.SemiBold)
                                Text(if (selectedLanguage == "en") "Choose the language used by the app. Your choice is saved on this device." else "Pilih bahasa yang digunakan aplikasi. Pilihan disimpan di perangkat ini.", color = Muted, fontSize = 10.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(selected = selectedLanguage == "id", onClick = {
                                        selectedLanguage = "id"
                                        setupPrefs.edit().putString("language", "id").apply()
                                        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("id"))
                                    }, label = { Text("Bahasa Indonesia") })
                                    FilterChip(selected = selectedLanguage == "en", onClick = {
                                        selectedLanguage = "en"
                                        setupPrefs.edit().putString("language", "en").apply()
                                        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("en"))
                                    }, label = { Text("English") })
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Surface(color = Panel, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Text(if (selectedLanguage == "en") "Accent color" else "Warna aksen", color = if (darkThemeEnabled) Color.White else Color(0xFF18202C), fontWeight = FontWeight.SemiBold)
                                Text(if (selectedLanguage == "en") "Choose the accent color used throughout the app. Your choice is saved on this device." else "Mengubah warna aksen tampilan aplikasi. Pilihan disimpan di perangkat ini.", color = Muted, fontSize = 10.sp)
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                                ) {
                                    listOf("Amber", "Blue", "Violet", "Emerald", "Rose", "Cyan", "Coral", "Indigo", "Lime", "Silver").forEach { colorName ->
                                        val swatch = geozenAccentColor(colorName)
                                        FilterChip(
                                            selected = accentColorName == colorName,
                                            onClick = {
                                                accentColorName = colorName
                                                setupPrefs.edit().putString("accent_color", colorName).apply()
                                            },
                                            leadingIcon = {
                                                Box(
                                                    Modifier
                                                        .size(12.dp)
                                                        .clip(RoundedCornerShape(50))
                                                        .background(swatch)
                                                        .border(1.dp, UiText.copy(alpha = 0.25f), RoundedCornerShape(50))
                                                )
                                            },
                                            label = {
                                                Text(if (selectedLanguage == "en") colorName else when (colorName) {
                                                    "Amber" -> "Emas"; "Blue" -> "Biru"; "Violet" -> "Ungu"; "Emerald" -> "Hijau";
                                                    "Rose" -> "Merah muda"; "Cyan" -> "Sian"; "Coral" -> "Koral";
                                                    "Indigo" -> "Nila"; "Lime" -> "Lime"; else -> "Perak"
                                                })
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Surface(color = Panel, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Text(if (selectedLanguage == "en") "Appearance" else "Tampilan", color = if (darkThemeEnabled) Color.White else Color(0xFF18202C), fontWeight = FontWeight.SemiBold)
                                Text(if (selectedLanguage == "en") "Choose dark or light appearance. The setting is saved on this device." else "Pilih tampilan gelap atau terang. Pengaturan disimpan di perangkat ini.", color = Muted, fontSize = 10.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(selected = darkThemeEnabled, onClick = {
                                        darkThemeEnabled = true
                                        setupPrefs.edit().putBoolean("dark_theme", true).apply()
                                    }, label = { Text(if (selectedLanguage == "en") "Dark" else "Gelap") })
                                    FilterChip(selected = !darkThemeEnabled, onClick = {
                                        darkThemeEnabled = false
                                        setupPrefs.edit().putBoolean("dark_theme", false).apply()
                                    }, label = { Text(if (selectedLanguage == "en") "Light" else "Terang") })
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text("GEOZEN • " + BuildConfig.VERSION_NAME, color = Muted, fontSize = 11.sp)
                        Spacer(Modifier.height(14.dp))
                        SupportDeveloperSection(language = selectedLanguage)
                        Spacer(Modifier.height(12.dp))
                        AppUpdateCard(language = selectedLanguage)
                        Spacer(Modifier.height(12.dp))
                        Surface(color = Panel, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Text(if (selectedLanguage == "en") "Local studio data" else "Data studio lokal", color = if (darkThemeEnabled) Color.White else Color(0xFF18202C), fontWeight = FontWeight.SemiBold)
                                Text(
                                    if (selectedLanguage == "en") "Reset presets, output settings, music preferences and floating monitor preferences on this device. Your connected TikTok account is kept."
                                    else "Atur ulang preset, pengaturan output, preferensi musik, dan preferensi floating monitor di perangkat ini. Akun TikTok yang terhubung tetap disimpan.",
                                    color = Muted, fontSize = 10.sp, lineHeight = 14.sp
                                )
                                OutlinedButton(
                                    onClick = { showResetLocalDataConfirm = true },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFF8585))
                                ) {
                                    Icon(Icons.Default.RestartAlt, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (selectedLanguage == "en") "Reset local studio data" else "Reset data studio lokal")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (showLogoutConfirm) AlertDialog(
        onDismissRequest = { showLogoutConfirm = false },
        title = { Text(if (selectedLanguage == "en") "Log out of TikTok?" else "Logout TikTok?") },
        text = { Text(if (selectedLanguage == "en") "This disconnects the GEOZEN account session from this device and the backend." else "Sesi akun TikTok akan diputus dari perangkat dan backend.") },
        confirmButton = { TextButton(onClick = { onTikTokLogout(); showLogoutConfirm = false }) { Text("Logout") } },
        dismissButton = { TextButton(onClick = { showLogoutConfirm = false }) { Text(if (selectedLanguage == "en") "Cancel" else "Batal") } },
        containerColor = Panel
    )
    if (showResetLocalDataConfirm) AlertDialog(
        onDismissRequest = { showResetLocalDataConfirm = false },
        title = { Text(if (selectedLanguage == "en") "Reset local studio data?" else "Reset data studio lokal?") },
        text = {
            Text(
                if (selectedLanguage == "en") "This removes saved presets, output configuration (including the saved RTMP key), language/theme/accent preferences, song settings and floating monitor preferences. Your TikTok login session is not removed. This cannot be undone."
                else "Tindakan ini menghapus preset tersimpan, konfigurasi output (termasuk stream key RTMP tersimpan), preferensi bahasa/tampilan/aksen, pengaturan musik, dan preferensi floating monitor. Sesi login TikTok tetap tersimpan. Tindakan ini tidak bisa dibatalkan."
            )
        },
        confirmButton = {
            TextButton(onClick = {
                setupPrefs.edit().clear().putBoolean("onboarding_complete_v3", true).apply()
                context.getSharedPreferences("geozen_monitor_ui", android.content.Context.MODE_PRIVATE).edit().clear().apply()
                context.getSharedPreferences("geozen_song_commands", android.content.Context.MODE_PRIVATE).edit().clear().apply()
                context.getSharedPreferences("geozen_music_playback", android.content.Context.MODE_PRIVATE).edit().clear().apply()
                context.getSharedPreferences("geozen_remote_queue", android.content.Context.MODE_PRIVATE).edit().clear().apply()
                showResetLocalDataConfirm = false
                (context as? Activity)?.recreate()
            }) { Text(if (selectedLanguage == "en") "Reset data" else "Reset data", color = Color(0xFFFF8585)) }
        },
        dismissButton = { TextButton(onClick = { showResetLocalDataConfirm = false }) { Text(if (selectedLanguage == "en") "Cancel" else "Batal") } },
        containerColor = Panel
    )
}
}


@Composable
private fun AppUpdateCard(language: String) {
    val english = language == "en"
    val context = LocalContext.current
    var checking by remember { mutableStateOf(false) }
    var status by remember(language) { mutableStateOf(if (english) "Not checked yet." else "Belum diperiksa.") }
    var latestVersion by remember { mutableStateOf<String?>(null) }
    var releaseUrl by remember { mutableStateOf<String?>(null) }
    var apkUrl by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun checkUpdate() {
        if (checking) return
        checking = true
        status = if (english) "Checking GEOZEN releases on GitHub…" else "Memeriksa rilis GEOZEN di GitHub…"
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val connection = (URL("https://api.github.com/repos/Rexxx004/Project-GEO/releases/latest").openConnection() as HttpURLConnection).apply {
                        connectTimeout = 8000
                        readTimeout = 10000
                        setRequestProperty("Accept", "application/vnd.github+json")
                        setRequestProperty("User-Agent", "GEOZEN-Android")
                    }
                    val code = connection.responseCode
                    val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                        ?.bufferedReader()?.use { it.readText() }.orEmpty()
                    connection.disconnect()
                    if (code == 404) return@runCatching null
                    if (code !in 200..299) error("GitHub HTTP $code")
                    val json = JSONObject(body)
                    val assets = json.optJSONArray("assets")
                    var download: String? = null
                    if (assets != null) for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        if (asset.optString("name").endsWith(".apk", true)) {
                            download = asset.optString("browser_download_url").takeIf { it.startsWith("https://") }
                            break
                        }
                    }
                    Triple(json.optString("tag_name"), json.optString("html_url"), download)
                }
            }
            checking = false
            if (result.isSuccess) {
                val release = result.getOrNull()
                if (release == null) {
                    latestVersion = null
                    releaseUrl = null
                    apkUrl = null
                    status = (if (english) "No public GEOZEN release is available. Installed version: " else "Belum ada rilis publik GEOZEN. Versi ini: ") + BuildConfig.VERSION_NAME
                } else {
                    latestVersion = release.first
                    releaseUrl = release.second.takeIf { it.startsWith("https://") }
                    apkUrl = release.third
                    status = if (release.first.trimStart('v') == BuildConfig.VERSION_NAME) { if (english) "The app is already on the latest release." else "Aplikasi sudah memakai versi rilis terbaru." } else { (if (english) "Release available: " else "Rilis tersedia: ") + release.first }
                }
            } else {
                status = (if (english) "Update check failed: " else "Pemeriksaan gagal: ") + (result.exceptionOrNull()?.message ?: if (english) "network unavailable" else "koneksi tidak tersedia")
            }
        }
    }
    Surface(color = Panel, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(if (english) "VERSION & UPDATES" else "VERSI & PEMBARUAN", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text((if (english) "Installed version: " else "Versi terpasang: ") + BuildConfig.VERSION_NAME, color = UiText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(status, color = Muted, fontSize = 10.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { checkUpdate() }, enabled = !checking, modifier = Modifier.weight(1f)) {
                    Text(if (checking) (if (english) "Checking…" else "Memeriksa…") else if (english) "Check for updates" else "Periksa update")
                }
                if (apkUrl != null) {
                    Button(onClick = {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(apkUrl))) }
                            .onFailure { Toast.makeText(context, if (english) "Cannot open APK download." else "Tidak bisa membuka unduhan APK.", Toast.LENGTH_SHORT).show() }
                    }, modifier = Modifier.weight(1f)) { Text(if (english) "Download APK" else "Unduh APK") }
                } else if (releaseUrl != null) {
                    OutlinedButton(onClick = {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(releaseUrl))) }
                    }, modifier = Modifier.weight(1f)) { Text(if (english) "View release" else "Lihat rilis") }
                }
            }
            Text(if (english) "Updates are offered only when an official GitHub release exists. The app does not install APKs automatically." else "Pembaruan hanya ditawarkan jika ada rilis GitHub resmi. Aplikasi tidak memasang APK secara otomatis.", color = Muted, fontSize = 9.sp)
        }
    }
}

@Composable
private fun FloatingMonitorSettingsCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val avatarUrl = remember {
        context.getSharedPreferences("geozen_tiktok_auth", android.content.Context.MODE_PRIVATE)
            .getString("profile_avatar_url", "").orEmpty()
    }
    val avatarBitmap by produceState<Bitmap?>(initialValue = null, key1 = avatarUrl) {
        value = withContext(Dispatchers.IO) {
            if (!avatarUrl.startsWith("https://")) null else runCatching {
                val connection = (URL(avatarUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                    instanceFollowRedirects = true
                }
                try { connection.inputStream.use { BitmapFactory.decodeStream(it) } }
                finally { connection.disconnect() }
            }.getOrNull()
        }
    }
    val prefs = remember {
        context.getSharedPreferences("geozen_monitor_ui", android.content.Context.MODE_PRIVATE)
            .also(::migrateGeozenMonitorPreferences)
    }
    var bubbleSize by remember { mutableFloatStateOf(prefs.getInt("bubble_size_dp", 44).toFloat()) }
    var bubbleIdleAlpha by remember { mutableFloatStateOf(prefs.getFloat("bubble_idle_alpha", .38f)) }
    var popupEnabled by remember { mutableStateOf(prefs.getBoolean("popup_enabled", true)) }
    var popupComments by remember { mutableStateOf(prefs.getBoolean("popup_comment_enabled", true)) }
    var popupGifts by remember { mutableStateOf(prefs.getBoolean("popup_gift_enabled", true)) }
    var popupFollows by remember { mutableStateOf(prefs.getBoolean("popup_follow_enabled", true)) }
    var popupDuration by remember { mutableFloatStateOf(prefs.getInt("popup_duration_sec", 4).toFloat()) }
    var popupWidth by remember { mutableFloatStateOf(prefs.getInt("popup_width_dp", 230).toFloat()) }
    var popupTextSize by remember { mutableFloatStateOf(prefs.getFloat("popup_text_sp", 11f)) }
    var popupOpacity by remember { mutableFloatStateOf(prefs.getFloat("popup_opacity", 1f)) }
    var popupBackground by remember { mutableFloatStateOf(prefs.getFloat("popup_background_alpha", .94f)) }
    var masterWidth by remember { mutableFloatStateOf(prefs.getInt("master_width_dp", 320).coerceIn(280, 520).toFloat()) }
    var masterHeight by remember { mutableFloatStateOf(prefs.getInt("master_height_dp", 360).coerceIn(320, 720).toFloat()) }
    var masterOpacity by remember { mutableFloatStateOf(prefs.getFloat("master_opacity", 0.96f).coerceIn(.55f, 1f)) }
    var masterTextSize by remember { mutableFloatStateOf(prefs.getFloat("master_text_sp", 10f).coerceIn(9f, 16f)) }
    var masterIconSize by remember { mutableFloatStateOf(prefs.getFloat("master_icon_sp", 12f).coerceIn(10f, 16f)) }
    var maxEvents by remember { mutableFloatStateOf(prefs.getInt("master_max_events", 25).toFloat()) }
    Surface(color = Panel, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(editorText("FLOATING MONITOR & LIVE BUBBLE", EditorEnglish), color = Accent, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(editorText("Atur tampilan monitor yang muncul di atas aplikasi saat LIVE. Perubahan disimpan di HP dan diterapkan saat monitor diperbarui atau dibuka kembali.", EditorEnglish), color = Muted, fontSize = 10.sp)
            Surface(color = Color(0xFF0E1017), shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, Color.White.copy(alpha = .1f)), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(editorText("LIVE PREVIEW • SIMULASI", EditorEnglish), color = Accent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        Surface(color = Color(0xFFFE2C55), shape = RoundedCornerShape(10.dp)) {
                            Text("● LIVE", color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp))
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Surface(color = Color(0xFF202532), shape = RoundedCornerShape(8.dp)) {
                            Text("● LIVE", color = Color.White, fontSize = 7.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
                        }
                        Surface(color = Color(0xFF202532), shape = RoundedCornerShape(8.dp)) {
                            Text("👁 128  ♥ 2.4K", color = Color.White, fontSize = 7.sp, modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
                        }
                        Spacer(Modifier.weight(1f))
                        Text("⛶  ⚙  ×", color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("● Relay terhubung  ·  🎁 12", color = Color(0xFF4AD991), fontSize = 7.sp, modifier = Modifier.weight(1f))
                        Text("Ⅱ   STOP", color = Color.White, fontSize = 7.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(Modifier.fillMaxWidth().background(Color(0xFF202532), RoundedCornerShape(8.dp)).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Chat & Event", color = Color(0xFF0E1017), fontSize = 7.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).background(Color.White, RoundedCornerShape(6.dp)).padding(vertical = 4.dp), textAlign = TextAlign.Center)
                        Text("Audio & Musik", color = Muted, fontSize = 7.sp, modifier = Modifier.weight(1f).padding(vertical = 4.dp), textAlign = TextAlign.Center)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size((bubbleSize + 6f).dp).graphicsLayer { alpha = bubbleIdleAlpha },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                Modifier.size((bubbleSize + 6f).dp)
                                    .background(Color(0xFF0E1017), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                if (avatarBitmap != null) {
                                    Image(
                                        bitmap = avatarBitmap!!.asImageBitmap(),
                                        contentDescription = "Foto profil TikTok untuk LIVE bubble",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(bubbleSize.dp).clip(CircleShape)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Videocam,
                                        contentDescription = "LIVE bubble preview",
                                        tint = Color.White,
                                        modifier = Modifier.size(bubbleSize.dp)
                                    )
                                }
                            }
                            Surface(color = Color(0xFFFE2C55), shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, Color(0xFF0E1017)), modifier = Modifier.align(Alignment.BottomCenter)) {
                                Text("LIVE", color = Color.White, fontSize = 6.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Surface(
                                color = Color(0xFF1A1E2A).copy(alpha = popupBackground),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, Color(0xFFFFC857).copy(alpha = .55f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(horizontal = 9.dp, vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    if (popupEnabled && popupComments) Text(editorText("💬 @viewer: Halo bre!", EditorEnglish), color = Color.White.copy(alpha = popupOpacity), fontSize = popupTextSize.sp, maxLines = 1)
                                    if (popupEnabled && popupGifts) Text(editorText("🎁 @viewer mengirim Rose", EditorEnglish), color = Color(0xFFFFD27A).copy(alpha = popupOpacity), fontSize = popupTextSize.sp, maxLines = 1)
                                    if (popupEnabled && popupFollows) Text(editorText("＋ @viewer mulai mengikuti", EditorEnglish), color = Color(0xFF4AD991).copy(alpha = popupOpacity), fontSize = popupTextSize.sp, maxLines = 1)
                                    if (!popupEnabled || (!popupComments && !popupGifts && !popupFollows)) Text(editorText("Popup event disembunyikan", EditorEnglish), color = Muted, fontSize = 9.sp)
                                }
                            }
                            Text(editorText(if (EditorEnglish) "Duration ${popupDuration.toInt()}s • width ${popupWidth.toInt()} dp" else "Durasi ${popupDuration.toInt()} dtk • lebar ${popupWidth.toInt()} dp", EditorEnglish), color = Muted, fontSize = 8.sp)
                        }
                    }
                    Surface(
                        color = Color(0xFF161A24).copy(alpha = masterOpacity),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Color(0xFFFE2C55).copy(alpha = .45f)),
                        modifier = Modifier.width((masterWidth / 3f).dp).height((masterHeight / 3f).dp)
                    ) {
                        Column(Modifier.padding(7.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Surface(color = Color(0xFFFE2C55), shape = RoundedCornerShape(8.dp)) {
                                    Text("● LIVE", color = Color.White, fontSize = 7.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                }
                                Surface(color = Color(0xFF202532), shape = RoundedCornerShape(8.dp)) {
                                    Text("👁 128  ♥ 2.4K", color = Color.White, fontSize = 7.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                }
                                Spacer(Modifier.weight(1f))
                                Text("${masterWidth.toInt()}×${masterHeight.toInt()}", color = Muted, fontFamily = GeozenMonoFont, fontSize = 7.sp)
                            }
                            Surface(color = Color(0xFF202532), shape = RoundedCornerShape(9.dp), modifier = Modifier.fillMaxWidth()) {
                                Row(Modifier.padding(horizontal = 7.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Default.Chat, null, tint = Color(0xFF25F4EE), modifier = Modifier.size((masterIconSize * .72f).dp))
                                    Text(editorText("Komentar: Halo, suaranya jelas!", EditorEnglish), color = Color.White, fontSize = (masterTextSize * .72f).sp, maxLines = 1)
                                }
                            }
                            Surface(color = Color(0x38FFC107), shape = RoundedCornerShape(9.dp), modifier = Modifier.fillMaxWidth()) {
                                Row(Modifier.padding(horizontal = 7.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Default.CardGiftcard, null, tint = Color(0xFFFFD27A), modifier = Modifier.size((masterIconSize * .72f).dp))
                                    Text(editorText("Gift: Rose  •  Follow: @viewer", EditorEnglish), color = Color.White.copy(alpha = .9f), fontSize = (masterTextSize * .72f).sp, maxLines = 1)
                                }
                            }
                            Text(editorText(if (EditorEnglish) "Max ${maxEvents.toInt()} events • TikTok LIVE dark glass style" else "Maks ${maxEvents.toInt()} event • gaya dark glass", EditorEnglish), color = Muted, fontSize = 8.sp)
                        }
                    }
                    Text(editorText("Simulasi tampilan berdasarkan pengaturan. Ini bukan event LIVE sungguhan.", EditorEnglish), color = Muted, fontSize = 8.sp)
                }
            }
            MonitorSettingsGroup(editorText("Gelembung LIVE"), editorText("Atur ukuran dan transparansi gelembung LIVE.")) {
                SettingSlider(editorText("Ukuran gelembung"), bubbleSize, 42f, 82f, {
                    bubbleSize = it
                    prefs.edit().putInt("bubble_size_dp", it.toInt()).apply()
                }, " dp", "Atur besar kecil ikon LIVE.")
                SettingSlider(editorText("Opacity saat diam"), bubbleIdleAlpha, .15f, 1f, {
                    bubbleIdleAlpha = it
                    prefs.edit().putFloat("bubble_idle_alpha", it).apply()
                }, "%", "Saat tidak disentuh, gelembung meredup sesuai nilai ini.")
            }
            MonitorSettingsGroup(editorText("Notifikasi komentar, gift & follow"), editorText("Popup singkat yang muncul dekat gelembung saat event diterima.")) {
                EventSetting(editorText("Tampilkan popup event"), popupEnabled, "Matikan jika tidak ingin notifikasi kecil muncul di layar.") {
                    popupEnabled = it
                    prefs.edit().putBoolean("popup_enabled", it).apply()
                }
                EventSetting(editorText("Popup komentar"), popupComments, "Tampilkan pemberitahuan saat komentar masuk.") {
                    popupComments = it
                    prefs.edit().putBoolean("popup_comment_enabled", it).apply()
                }
                EventSetting(editorText("Popup gift"), popupGifts, "Tampilkan pemberitahuan saat penonton mengirim gift.") {
                    popupGifts = it
                    prefs.edit().putBoolean("popup_gift_enabled", it).apply()
                }
                EventSetting(editorText("Popup follow"), popupFollows, "Tampilkan pemberitahuan saat ada follower baru.") {
                    popupFollows = it
                    prefs.edit().putBoolean("popup_follow_enabled", it).apply()
                }
                SettingSlider(editorText("Lama tampil"), popupDuration, 1f, 12f, {
                    popupDuration = it
                    prefs.edit().putInt("popup_duration_sec", it.toInt()).apply()
                }, " dtk", "Berapa lama popup bertahan sebelum menghilang.", percentageIsFraction = false)
                SettingSlider(editorText("Lebar popup"), popupWidth, 160f, 340f, {
                    popupWidth = it
                    prefs.edit().putInt("popup_width_dp", it.toInt()).apply()
                }, " dp", "Lebar lebih besar menampilkan teks event lebih banyak.", percentageIsFraction = false)
                SettingSlider(editorText("Ukuran teks popup"), popupTextSize, 9f, 18f, {
                    popupTextSize = it
                    prefs.edit().putFloat("popup_text_sp", it).apply()
                }, " sp", "Besarkan teks agar komentar dan detail gift lebih mudah dibaca.", percentageIsFraction = false)
                SettingSlider(editorText("Kejelasan popup"), popupOpacity, .35f, 1f, {
                    popupOpacity = it
                    prefs.edit().putFloat("popup_opacity", it).apply()
                }, "%", "Mengatur transparansi keseluruhan popup.")
                SettingSlider(editorText("Kekuatan latar popup"), popupBackground, .35f, 1f, {
                    popupBackground = it
                    prefs.edit().putFloat("popup_background_alpha", it).apply()
                }, "%", "Latar lebih pekat membuat tulisan lebih kontras.")
            }
            MonitorSettingsGroup(editorText("Panel master LIVE"), editorText("Atur ukuran awal, transparansi, kepadatan, dan keterbacaan panel utama.")) {
                SettingSlider(editorText("Lebar panel"), masterWidth, 280f, 520f, {
                    masterWidth = it
                    prefs.edit().putInt("master_width_dp", it.toInt()).apply()
                }, " dp", "Ukuran awal panel; tetap bisa diubah manual dengan pegangan sudut.", percentageIsFraction = false)
                SettingSlider(editorText("Tinggi panel"), masterHeight, 320f, 720f, {
                    masterHeight = it
                    prefs.edit().putInt("master_height_dp", it.toInt()).apply()
                }, " dp", "Ukuran awal panel master.", percentageIsFraction = false)
                SettingSlider(editorText("Opacity panel"), masterOpacity, .55f, 1f, {
                    masterOpacity = it
                    prefs.edit().putFloat("master_opacity", it).apply()
                }, "%", "Mengatur kekuatan latar panel.")
                SettingSlider(editorText("Ukuran teks panel"), masterTextSize, 9f, 16f, {
                    masterTextSize = it
                    prefs.edit().putFloat("master_text_sp", it).apply()
                }, " sp", "Mengatur ukuran teks komentar dan informasi panel.", percentageIsFraction = false)
                SettingSlider(editorText("Ukuran ikon event"), masterIconSize, 10f, 16f, {
                    masterIconSize = it
                    prefs.edit().putFloat("master_icon_sp", it).apply()
                }, " sp", "Mengatur ukuran ikon di samping komentar dan event.", percentageIsFraction = false)
                SettingSlider(editorText("Jumlah event terlihat"), maxEvents, 5f, 25f, {
                    maxEvents = it
                    prefs.edit().putInt("master_max_events", it.toInt()).apply()
                }, " event", "Jumlah baris aktivitas yang ditampilkan sekaligus.", percentageIsFraction = false)
            }
            Text(editorText("Catatan: ukuran panel bisa disesuaikan langsung dari pegangan ↘. Pengaturan ini menentukan ukuran awal dan gaya tampilan.", EditorEnglish), color = Muted, fontSize = 9.sp)
        }
    }
}

@Composable
private fun OutputSettingsPanel(
    language: String,
    darkTheme: Boolean,
    accentColorName: String,
    onLanguageChange: (String) -> Unit,
    onDarkThemeChange: (Boolean) -> Unit,
    onAccentColorChange: (String) -> Unit,
    onResetLocalData: () -> Unit,
    broadcastStatus: String,
    broadcastMessage: String,
    onGoLive: () -> Unit,
    onStopLive: () -> Unit,
    rtmpUrl: String,
    onRtmpUrlChange: (String) -> Unit,
    streamKey: String,
    onStreamKeyChange: (String) -> Unit,
    revealKey: Boolean,
    onRevealKey: (Boolean) -> Unit,
    rtmpConfigSaved: Boolean,
    onSaveRtmp: () -> Unit,
    canvasWidth: Int,
    canvasHeight: Int,
    editorPresetName: String,
    outputPresetName: String,
    isEditorPresetOutput: Boolean,
    onCanvasSizeChange: (Int, Int) -> Unit,
    captureReady: Boolean,
    outputResolution: String,
    outputOrientation: String,
    onOrientationChange: (String) -> Unit,
    onResolutionChange: (String) -> Unit,
    fps: String,
    onFpsChange: (String) -> Unit,
    bitrate: String,
    onBitrateChange: (String) -> Unit,
    codec: String,
    onCodecChange: (String) -> Unit,
    encoder: String,
    onEncoderChange: (String) -> Unit,
    qualityMode: String,
    onQualityModeChange: (String) -> Unit,
    deviceReport: List<String>,
    onDeviceTest: () -> List<String>,
    onDeviceReport: (List<String>) -> Unit,
    recommendedResolution: String,
    recommendedFps: String,
    recommendedBitrate: String,
    hasNetworkRecommendation: Boolean,
    onRecommendation: (String, String, String) -> Unit,
    onApplyRecommendation: () -> Unit
) {
    val isEnglish = language == "en"
    val isActive = broadcastStatus.equals("live", true) || broadcastStatus.equals("connecting", true)
    var canvasDialog by remember { mutableStateOf(false) }
    var canvasWidthText by remember(canvasWidth) { mutableStateOf(canvasWidth.toString()) }
    var canvasHeightText by remember(canvasHeight) { mutableStateOf(canvasHeight.toString()) }
    val textColor = if (darkTheme) Color.White else Color(0xFF18202C)
    val statusColor = when (broadcastStatus.lowercase(java.util.Locale.ROOT)) {
        "live" -> Color(0xFF80D6A2)
        "connecting" -> Color(0xFFFFC16B)
        "error", "permission_required" -> Color(0xFFFF8585)
        else -> Muted
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(if (isEnglish) "LIVE OUTPUT" else "OUTPUT LIVE", color = textColor, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(
            if (isEnglish) "Configure the stream, canvas, audio and floating LIVE monitor in one place."
            else "Atur tujuan siaran, canvas, audio, dan LIVE Monitor mengambang di satu tempat.",
            color = Muted, fontSize = 11.sp
        )
        if (!isEditorPresetOutput) {
            Surface(
                color = Color(0xFFFFC16B).copy(alpha = 0.12f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, Color(0xFFFFC16B).copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(if (isEnglish) "OUTPUT PRESET IS DIFFERENT" else "PRESET OUTPUT BERBEDA", color = Color(0xFFFFC16B), fontWeight = FontWeight.Bold, fontSize = 10.sp)
                    Text(
                        if (isEnglish) "Editor: $editorPresetName • LIVE output: $outputPresetName. The stream uses the LIVE output preset, not the preset currently open in the editor."
                        else "Editor: $editorPresetName • Output LIVE: $outputPresetName. Siaran memakai preset output LIVE, bukan preset yang sedang dibuka di editor.",
                        color = textColor, fontSize = 10.sp
                    )
                }
            }
        }

        Surface(color = Panel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(broadcastStatus.uppercase(java.util.Locale.ROOT), color = statusColor, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(broadcastMessage, color = Muted, fontSize = 10.sp)
                    }
                    Button(onClick = if (isActive) onStopLive else onGoLive) {
                        Text(if (isActive) "STOP LIVE" else if (isEnglish) "START LIVE" else "MULAI LIVE")
                    }
                }
                Text(
                    if (isEnglish) "TikTok profile login does not publish a stream. This build sends video through an authorized RTMP/RTMPS destination."
                    else "Login profil TikTok tidak mengirim siaran. Build ini mengirim video lewat tujuan RTMP/RTMPS yang memang sudah diizinkan.",
                    color = Muted, fontSize = 9.sp
                )
            }
        }

        OutputSection(editorText("DESTINASI SIARAN", isEnglish), editorText("URL dan stream key RTMP/RTMPS.", isEnglish)) {
            OutlinedTextField(
                value = rtmpUrl,
                onValueChange = onRtmpUrlChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(editorText("Server URL (rtmp:// atau rtmps://)", isEnglish)) }
            )
            OutlinedTextField(
                value = streamKey,
                onValueChange = onStreamKeyChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(editorText("Stream key", isEnglish)) },
                visualTransformation = if (revealKey) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    TextButton(onClick = { onRevealKey(!revealKey) }) {
                        Text(if (revealKey) (if (isEnglish) "Hide" else "Sembunyikan") else (if (isEnglish) "Show" else "Tampilkan"))
                    }
                }
            )
            Button(onClick = onSaveRtmp, modifier = Modifier.fillMaxWidth()) {
                Text(if (rtmpConfigSaved) (if (isEnglish) "OUTPUT SAVED" else "OUTPUT TERSIMPAN") else (if (isEnglish) "SAVE RTMP OUTPUT" else "SIMPAN OUTPUT RTMP"))
            }
        }

        OutputSection(
            editorText("CAPTURE & CANVAS", isEnglish),
            editorText(
                "Atur ukuran canvas. Izin layar diminta saat menambahkan Screen Capture/Game Capture di editor atau ketika memulai LIVE.",
                isEnglish
            )
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(editorText("Canvas overlay", isEnglish), color = textColor, fontWeight = FontWeight.SemiBold)
                    Text(editorText("$canvasWidth × $canvasHeight px", isEnglish), color = Muted, fontSize = 10.sp)
                }
                TextButton(onClick = {
                    canvasWidthText = canvasWidth.toString()
                    canvasHeightText = canvasHeight.toString()
                    canvasDialog = true
                }) { Text(editorText("UKURAN", isEnglish)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.ScreenShare,
                    contentDescription = null,
                    tint = if (captureReady) Color(0xFF4AD991) else Muted,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(editorText("Izin capture layar", isEnglish), color = textColor, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (captureReady) editorText("Izin sesi tersedia. Android akan meminta ulang untuk sesi baru.", isEnglish)
                        else editorText("Belum diminta. Tambahkan Screen Capture/Game Capture melalui Overlay Editor.", isEnglish),
                        color = Muted,
                        fontSize = 9.sp
                    )
                }
            }
        }

        OutputSection(editorText("VIDEO", isEnglish), editorText("Profil awal yang lebih ringan untuk mengurangi panas dan putus siaran.", isEnglish)) {
            Surface(color = Panel, shape = RoundedCornerShape(11.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(if (isEnglish) "OUTPUT ORIENTATION" else "ORIENTASI OUTPUT", color = textColor, fontWeight = FontWeight.SemiBold, fontSize = 10.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.fillMaxWidth()) {
                        FilterChip(
                            selected = outputOrientation == "Landscape",
                            onClick = { onOrientationChange("Landscape") },
                            label = { Text("Landscape 16:9") },
                            leadingIcon = { Icon(Icons.Default.StayCurrentLandscape, null, modifier = Modifier.size(15.dp)) },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = outputOrientation == "Portrait",
                            onClick = { onOrientationChange("Portrait") },
                            label = { Text("Portrait 9:16") },
                            leadingIcon = { Icon(Icons.Default.StayCurrentPortrait, null, modifier = Modifier.size(15.dp)) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text(if (isEnglish) "The canvas uses this orientation and selected resolution. Phone rotation will not change the canvas." else "Canvas mengikuti orientasi dan resolusi ini. Rotasi HP tidak mengubah canvas.", color = Muted, fontSize = 9.sp)
                }
            }
            Text(editorText("Kualitas", isEnglish), color = textColor, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf("Automatic", "Light", "Heavy").forEach { mode ->
                    FilterChip(selected = qualityMode == mode, onClick = { onQualityModeChange(mode) }, label = { Text(when(mode) { "Light" -> if (isEnglish) "Light" else "Ringan"; "Heavy" -> if (isEnglish) "High" else "Tinggi"; else -> if (isEnglish) "Automatic" else "Otomatis" }) })
                }
            }
            Text(editorText("Resolusi output", isEnglish), color = textColor, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf("480p", "720p", "1080p").forEach { option ->
                    FilterChip(selected = outputResolution == option, onClick = { onResolutionChange(option) }, label = { Text(option) })
                }
            }
            Text(editorText("FPS", isEnglish), color = textColor, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf("30", "60").forEach { option ->
                    FilterChip(selected = fps == option, onClick = { onFpsChange(option) }, label = { Text(editorText("$option FPS", isEnglish)) })
                }
            }
            OutlinedTextField(
                value = bitrate,
                onValueChange = onBitrateChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(editorText("Bitrate (kbps)", isEnglish)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
            Text(editorText("Codec", isEnglish), color = textColor, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf("H.264", "H.265").forEach { option ->
                    FilterChip(selected = codec == option, onClick = { onCodecChange(option) }, label = { Text(option) })
                }
            }
            Text(editorText("Encoder", isEnglish), color = textColor, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf("Auto", "Hardware", "Software").forEach { option ->
                    FilterChip(selected = encoder == option, onClick = { onEncoderChange(option) }, label = { Text(option) })
                }
            }
            val warnings = buildList {
                if (outputResolution == "1080p" && fps == "60") add(if (isEnglish) "1080p60 is demanding for many phones; start with 720p30." else "1080p60 berat untuk banyak HP; mulai dengan 720p30.")
                if (encoder == "Software") add(if (isEnglish) "Software encoding may heat up the phone quickly." else "Software encoder dapat membuat HP cepat panas.")
                if (codec == "H.265") add(if (isEnglish) "H.265 is not supported by every LIVE destination; H.264 is more compatible." else "H.265 belum didukung semua tujuan LIVE; H.264 lebih kompatibel.")
                val value = bitrate.toIntOrNull() ?: 0
                if (value > 8000) add(if (isEnglish) "Bitrate above 8000 kbps may be rejected or overload the upload connection." else "Bitrate di atas 8000 kbps bisa ditolak atau membebani upload.")
                if (value in 1..999) add(if (isEnglish) "The bitrate is very low; video quality may drop." else "Bitrate sangat rendah; kualitas video bisa turun.")
            }
            warnings.forEach { Text(editorText("• $it", isEnglish), color = Color(0xFFFFC16B), fontSize = 9.sp) }
        }

        OutputSection(editorText("AUDIO OUTPUT & MIXER", isEnglish), editorText("Level musik siaran berbeda dari level monitor headphone.", isEnglish)) {
            OutputAudioMixerCard()
        }

        ConcurrentMicrophoneDiagnosticsSection(
            language = language,
            darkTheme = darkTheme,
            broadcastStatus = broadcastStatus
        )
        DeviceRuntimePanel(language)
        NetworkSpeedTest(
            language = language,
            onDeviceTest = onDeviceTest,
            onDeviceReport = onDeviceReport,
            onRecommendation = onRecommendation
        )
        if (hasNetworkRecommendation) {
            Surface(
                color = Accent.copy(alpha = 0.14f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, Accent.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(editorText("SARAN PERANGKAT & JARINGAN", isEnglish), color = Accent, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                    Text(editorText("$recommendedResolution • $recommendedFps FPS • $recommendedBitrate kbps", isEnglish), color = textColor, fontWeight = FontWeight.SemiBold)
                    Button(onClick = onApplyRecommendation, modifier = Modifier.fillMaxWidth()) { Text(editorText("PAKAI REKOMENDASI", isEnglish)) }
                }
            }
        } else if (deviceReport.isNotEmpty()) {
            Text(editorText(if (isEnglish) "Encoder scan is complete. Run the network test to get a bitrate recommendation." else "Pemindaian encoder selesai. Jalankan tes jaringan untuk mendapat rekomendasi bitrate.", isEnglish), color = Muted, fontSize = 9.sp)
        }

        OutputSection(editorText("LIVE MONITOR MENGAMBANG", isEnglish), editorText("Bubble untuk komentar, event, statistik, dan kontrol cepat saat membuka aplikasi lain.", isEnglish)) {
            FloatingMonitorSettingsCard()
        }
    }

    if (canvasDialog) {
        AlertDialog(
            onDismissRequest = { canvasDialog = false },
            title = { Text(editorText("Ukuran canvas overlay", isEnglish)) },
            text = {
                Column {
                    OutlinedTextField(
                        canvasWidthText,
                        { canvasWidthText = it.filter(Char::isDigit).take(4) },
                        label = { Text(editorText("Lebar (px)", isEnglish)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    OutlinedTextField(
                        canvasHeightText,
                        { canvasHeightText = it.filter(Char::isDigit).take(4) },
                        label = { Text(editorText("Tinggi (px)", isEnglish)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val width = canvasWidthText.toIntOrNull()
                    val height = canvasHeightText.toIntOrNull()
                    if (width != null && height != null && width in 240..7680 && height in 240..7680) {
                        onCanvasSizeChange(width, height)
                        canvasDialog = false
                    }
                }) { Text(editorText("SIMPAN", isEnglish)) }
            },
            dismissButton = { TextButton(onClick = { canvasDialog = false }) { Text(editorText("BATAL", isEnglish)) } },
            containerColor = Panel
        )
    }
}

@Composable
private fun ConcurrentMicrophoneDiagnosticsSection(
    language: String,
    darkTheme: Boolean,
    broadcastStatus: String
) {
    val context = LocalContext.current
    val micPrefs = remember { context.getSharedPreferences("geozen_broadcast", android.content.Context.MODE_PRIVATE) }
    var probeEnabled by remember { mutableStateOf(micPrefs.getBoolean("broadcast_enable_concurrent_mic_probe", false)) }
    var ringMixerEnabled by remember { mutableStateOf(micPrefs.getBoolean("broadcast_enable_ring_buffer_mixer", false)) }
    var telemetryEnabled by remember { mutableStateOf(micPrefs.getBoolean("broadcast_enable_audio_telemetry", true)) }
    val en = language == "en"
    OutputSection(
        if (en) "CONCURRENT MICROPHONE & DIAGNOSTICS" else "MIKROFON BERSAMA & DIAGNOSTIK",
        if (en) "Keep the broadcast mic and game voice input available together where Android/OEM permits. Changes apply on the next LIVE session."
        else "Pertahankan mic siaran dan input voice chat game tetap aktif bersamaan selama diizinkan Android/OEM. Perubahan berlaku pada sesi LIVE berikutnya."
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(if (en) "Auto-Probe" else "Auto-Probe", color = if (darkTheme) Color.White else Color(0xFF18202C), fontSize = 11.sp)
            FilterChip(selected = probeEnabled, onClick = {
                probeEnabled = !probeEnabled
                if (!probeEnabled) ringMixerEnabled = false
                micPrefs.edit().putBoolean("broadcast_enable_concurrent_mic_probe", probeEnabled)
                    .putBoolean("broadcast_enable_ring_buffer_mixer", ringMixerEnabled).apply()
            }, label = { Text(if (probeEnabled) "ON" else "OFF") })
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(if (en) "Ring-buffer fallback mixer (experimental)" else "Mixer fallback ring-buffer (eksperimental)", color = if (darkTheme) Color.White else Color(0xFF18202C), fontSize = 10.sp)
            FilterChip(selected = ringMixerEnabled, enabled = probeEnabled, onClick = {
                ringMixerEnabled = !ringMixerEnabled
                micPrefs.edit().putBoolean("broadcast_enable_ring_buffer_mixer", ringMixerEnabled).apply()
            }, label = { Text(if (ringMixerEnabled) "ON" else "OFF") })
        }
        Text(
            if (en) "Keep this OFF unless testing confirms the encoder mic is silenced while the probe input remains live; otherwise it can duplicate your voice. RootEncoder's callback does not expose source timestamps, so perfect sync is not guaranteed."
            else "Biarkan OFF kecuali pengujian membuktikan mic encoder dibisukan sementara input probe tetap hidup; kalau tidak, suara bisa dobel. Callback RootEncoder tidak menyediakan timestamp sumber, jadi sinkronisasi sempurna belum dijamin.",
            color = Muted, fontSize = 9.sp, lineHeight = 13.sp
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(if (en) "Audio telemetry log" else "Log telemetry audio", color = if (darkTheme) Color.White else Color(0xFF18202C), fontSize = 11.sp)
            FilterChip(selected = telemetryEnabled, onClick = {
                telemetryEnabled = !telemetryEnabled
                micPrefs.edit().putBoolean("broadcast_enable_audio_telemetry", telemetryEnabled).apply()
            }, label = { Text(if (telemetryEnabled) "ON" else "OFF") })
        }
        OutlinedButton(
            onClick = { context.startService(Intent(context, LiveBroadcastService::class.java).setAction(LiveBroadcastService.ACTION_RETRY_MIC_PROBE)) },
            enabled = probeEnabled && broadcastStatus in listOf("live", "connecting", "recording"),
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (en) "Retry Mic" else "Coba ulang mic") }
    }
}

@Composable
private fun AppSettingsSection(
    language: String,
    darkTheme: Boolean,
    accentColorName: String,
    broadcastStatus: String,
    onLanguageChange: (String) -> Unit,
    onDarkThemeChange: (Boolean) -> Unit,
    onAccentColorChange: (String) -> Unit,
    onResetLocalData: () -> Unit
) {
    val context = LocalContext.current
    val micPrefs = remember { context.getSharedPreferences("geozen_broadcast", android.content.Context.MODE_PRIVATE) }
    var probeEnabled by remember { mutableStateOf(micPrefs.getBoolean("broadcast_enable_concurrent_mic_probe", false)) }
    var ringMixerEnabled by remember { mutableStateOf(micPrefs.getBoolean("broadcast_enable_ring_buffer_mixer", false)) }
    var telemetryEnabled by remember { mutableStateOf(micPrefs.getBoolean("broadcast_enable_audio_telemetry", true)) }
    val en = language == "en"
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (en) "APP PREFERENCES & DIAGNOSTICS" else "PREFERENSI & DIAGNOSTIK APLIKASI", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        OutputSection(if (en) "LANGUAGE" else "BAHASA", if (en) "Choose the app language." else "Pilih bahasa aplikasi.") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = language == "id", onClick = { onLanguageChange("id") }, label = { Text("Bahasa Indonesia") })
                FilterChip(selected = language == "en", onClick = { onLanguageChange("en") }, label = { Text("English") })
            }
        }
        OutputSection(if (en) "APPEARANCE" else "TAMPILAN", if (en) "Theme and accent color." else "Tema dan warna aksen.") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = darkTheme, onClick = { onDarkThemeChange(true) }, label = { Text(if (en) "Dark" else "Gelap") })
                FilterChip(selected = !darkTheme, onClick = { onDarkThemeChange(false) }, label = { Text(if (en) "Light" else "Terang") })
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Amber", "Blue", "Violet", "Emerald", "Rose", "Cyan", "Coral", "Indigo", "Lime", "Silver").forEach { colorName ->
                    FilterChip(
                        selected = accentColorName == colorName,
                        onClick = { onAccentColorChange(colorName) },
                        leadingIcon = { Box(Modifier.size(11.dp).clip(CircleShape).background(geozenAccentColor(colorName))) },
                        label = { Text(if (en) colorName else when (colorName) {
                            "Amber" -> "Emas"; "Blue" -> "Biru"; "Violet" -> "Ungu"; "Emerald" -> "Hijau"
                            "Rose" -> "Merah muda"; "Cyan" -> "Sian"; "Coral" -> "Koral"; "Indigo" -> "Nila"
                            "Lime" -> "Lime"; else -> "Perak"
                        }) }
                    )
                }
            }
        }
        OutputSection(if (en) "CONCURRENT MICROPHONE & DIAGNOSTICS" else "MIKROFON BERSAMA & DIAGNOSTIK", if (en) "Optional second-client probe. Changes apply on the next LIVE session." else "Probe opsional untuk klien mic kedua. Perubahan berlaku pada sesi LIVE berikutnya.") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Auto-Probe", color = if (darkTheme) Color.White else Color(0xFF18202C), fontSize = 11.sp)
                FilterChip(selected = probeEnabled, onClick = {
                    probeEnabled = !probeEnabled
                    if (!probeEnabled) ringMixerEnabled = false
                    micPrefs.edit().putBoolean("broadcast_enable_concurrent_mic_probe", probeEnabled)
                        .putBoolean("broadcast_enable_ring_buffer_mixer", ringMixerEnabled).apply()
                }, label = { Text(if (probeEnabled) "ON" else "OFF") })
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(if (en) "Ring-buffer fallback mixer (experimental)" else "Mixer fallback ring-buffer (eksperimental)", color = if (darkTheme) Color.White else Color(0xFF18202C), fontSize = 10.sp)
                FilterChip(selected = ringMixerEnabled, enabled = probeEnabled, onClick = {
                    ringMixerEnabled = !ringMixerEnabled
                    micPrefs.edit().putBoolean("broadcast_enable_ring_buffer_mixer", ringMixerEnabled).apply()
                }, label = { Text(if (ringMixerEnabled) "ON" else "OFF") })
            }
            Text(
                if (en) "Leave this OFF unless testing confirms the encoder mic is silenced while the probe input remains live; otherwise it can duplicate your voice. RootEncoder's callback does not expose source timestamps, so perfect sync is not guaranteed."
                else "Biarkan OFF kecuali pengujian membuktikan mic encoder dibisukan sementara input probe tetap aktif; kalau tidak, suara bisa dobel. Callback RootEncoder tidak menyediakan timestamp sumber, jadi sinkronisasi sempurna belum dijamin.",
                color = Muted, fontSize = 9.sp, lineHeight = 13.sp
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(if (en) "Audio telemetry log" else "Log telemetry audio", color = if (darkTheme) Color.White else Color(0xFF18202C), fontSize = 11.sp)
                FilterChip(selected = telemetryEnabled, onClick = {
                    telemetryEnabled = !telemetryEnabled
                    micPrefs.edit().putBoolean("broadcast_enable_audio_telemetry", telemetryEnabled).apply()
                }, label = { Text(if (telemetryEnabled) "ON" else "OFF") })
            }
            OutlinedButton(
                onClick = { context.startService(Intent(context, LiveBroadcastService::class.java).setAction(LiveBroadcastService.ACTION_RETRY_MIC_PROBE)) },
                enabled = probeEnabled && broadcastStatus in listOf("live", "connecting", "recording"),
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (en) "Retry Mic" else "Coba ulang mic") }
        }
        OutputSection(if (en) "LOCAL STUDIO DATA" else "DATA STUDIO LOKAL", if (en) "Reset local presets and preferences. Your TikTok login stays connected." else "Reset preset dan preferensi lokal. Login TikTok tetap tersimpan.") {
            OutlinedButton(onClick = onResetLocalData, modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFF8585))) {
                Icon(Icons.Default.RestartAlt, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (en) "Reset local studio data" else "Reset data studio lokal")
            }
        }
        Text("GEOZEN • " + BuildConfig.VERSION_NAME, color = Muted, fontSize = 11.sp)
        SupportDeveloperSection(language = language)
        AppUpdateCard(language = language)
    }
}

@Composable
private fun ChromaKeyInspector(item: Layer, english: Boolean, accentColor: Color) {
    StudioCompactSwitchRow(
        if (english) "Chroma Key" else "Chroma Key",
        if (english) "Remove a solid background from image, camera or browser video." else "Hilangkan latar satu warna dari gambar, kamera, atau video browser.",
        item.chromaKeyEnabled, UiText, Muted, accentColor
    ) { item.chromaKeyEnabled = it }
    if (item.chromaKeyEnabled) {
        StudioChoiceChipsRow(
            if (english) "Key color" else "Warna kunci",
            item.chromaKeyColor,
            listOf("#00FF00" to "Green", "#0000FF" to "Blue", "#00FFFF" to "Cyan", "#FF00FF" to "Magenta"),
            UiText, Muted, accentColor
        ) { item.chromaKeyColor = it }
        StudioCompactSlider(
            if (english) "Color tolerance" else "Toleransi warna",
            item.chromaKeyThreshold, 0.02f, 0.75f, "", UiText, Muted, accentColor
        ) { item.chromaKeyThreshold = it }
        StudioCompactSlider(
            if (english) "Edge softness" else "Kelembutan tepi",
            item.chromaKeySoftness, 0.01f, 0.45f, "", UiText, Muted, accentColor
        ) { item.chromaKeySoftness = it }
    }
    if (android.os.Build.VERSION.SDK_INT < 33) {
        Text(
            if (english) "Live Chroma Key requires Android 13 or newer." else "Chroma Key LIVE memerlukan Android 13 atau lebih baru.",
            color = Muted, fontSize = 9.sp
        )
    }
}

@Composable
private fun OutputSection(title: String, description: String, content: @Composable ColumnScope.() -> Unit) {
    GeozenCard(contentPadding = 14.dp, verticalSpacing = 9.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(editorText(title), style = MaterialTheme.typography.labelMedium, color = Accent, fontWeight = FontWeight.Bold)
            Text(editorText(description), style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        content()
    }
}

@Composable
private fun OutputAudioMixerCard() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(LiveBroadcastService.PREFS, android.content.Context.MODE_PRIVATE) }
    var microphone by remember { mutableFloatStateOf(prefs.getFloat(LiveBroadcastService.KEY_MIC_VOLUME, .8f).coerceIn(0f, 1f)) }
    var gameAudio by remember { mutableFloatStateOf(prefs.getFloat(LiveBroadcastService.KEY_GAME_VOLUME, .8f).coerceIn(0f, 1f)) }
    var liveMusic by remember { mutableFloatStateOf(prefs.getFloat(LiveBroadcastService.KEY_MUSIC_LIVE_VOLUME, .75f).coerceIn(0f, 1f)) }
    var localMusic by remember { mutableFloatStateOf(GeozenMusicAudio.currentLevel(context)) }
    var gameMicCompatibility by remember { mutableStateOf(prefs.getBoolean(LiveBroadcastService.KEY_GAME_MIC_COMPATIBILITY, true)) }
    var echoCancellation by remember { mutableStateOf(prefs.getBoolean(LiveBroadcastService.KEY_ECHO_CANCELLATION, false)) }
    var noiseSuppression by remember { mutableStateOf(prefs.getBoolean(LiveBroadcastService.KEY_NOISE_SUPPRESSION, false)) }
    var micCaptureState by remember { mutableStateOf(prefs.getString(LiveBroadcastService.KEY_MIC_CAPTURE_STATE, "idle") ?: "idle") }
    var micCaptureMessage by remember { mutableStateOf(prefs.getString(LiveBroadcastService.KEY_MIC_CAPTURE_MESSAGE, "") ?: "") }
    var micInputStatus by remember { mutableStateOf(prefs.getString(LiveBroadcastService.KEY_MIC_INPUT_STATUS, "") ?: "") }
    val micAudioManager = remember { context.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager }
    var micInputDevices by remember {
        mutableStateOf(
            micAudioManager.getDevices(android.media.AudioManager.GET_DEVICES_INPUTS)
                .filter { com.geozen.live.audio.AudioDeviceSelector.isSupportedInputType(it.type) }
        )
    }
    var micInputMenuExpanded by remember { mutableStateOf(false) }
    var selectedMicDeviceId by remember { mutableIntStateOf(prefs.getInt(LiveBroadcastService.KEY_MIC_INPUT_DEVICE_ID, -1)) }
    var selectedMicDeviceType by remember { mutableIntStateOf(prefs.getInt(LiveBroadcastService.KEY_MIC_INPUT_DEVICE_TYPE, -1)) }
    var selectedMicDeviceName by remember { mutableStateOf(prefs.getString(LiveBroadcastService.KEY_MIC_INPUT_DEVICE_NAME, "") ?: "") }
    DisposableEffect(micAudioManager) {
        val callback = object : android.media.AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out android.media.AudioDeviceInfo>) {
                micInputDevices = micAudioManager.getDevices(android.media.AudioManager.GET_DEVICES_INPUTS)
                    .filter { com.geozen.live.audio.AudioDeviceSelector.isSupportedInputType(it.type) }
            }
            override fun onAudioDevicesRemoved(removedDevices: Array<out android.media.AudioDeviceInfo>) {
                micInputDevices = micAudioManager.getDevices(android.media.AudioManager.GET_DEVICES_INPUTS)
                    .filter { com.geozen.live.audio.AudioDeviceSelector.isSupportedInputType(it.type) }
            }
        }
        micAudioManager.registerAudioDeviceCallback(callback, android.os.Handler(android.os.Looper.getMainLooper()))
        onDispose { micAudioManager.unregisterAudioDeviceCallback(callback) }
    }
    val selectedMicDevice = micInputDevices.firstOrNull { it.id == selectedMicDeviceId }
        ?: micInputDevices.firstOrNull {
            selectedMicDeviceType >= 0 && it.type == selectedMicDeviceType &&
                it.productName.toString().equals(selectedMicDeviceName, ignoreCase = true)
        }
    fun micDeviceLabel(device: android.media.AudioDeviceInfo): String {
        val kind = when (device.type) {
            android.media.AudioDeviceInfo.TYPE_BUILTIN_MIC -> "Mic internal"
            android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Headset kabel"
            android.media.AudioDeviceInfo.TYPE_USB_HEADSET, android.media.AudioDeviceInfo.TYPE_USB_DEVICE -> "Mic USB"
            android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Headset Bluetooth"
            else -> if (android.os.Build.VERSION.SDK_INT >= 31 &&
                device.type == android.media.AudioDeviceInfo.TYPE_BLE_HEADSET) "Headset Bluetooth LE" else "Input audio"
        }
        val name = device.productName?.toString()?.takeIf { it.isNotBlank() }
        return if (name == null) kind else "$kind • $name"
    }
    fun selectMicInput(device: android.media.AudioDeviceInfo?) {
        selectedMicDeviceId = device?.id ?: -1
        selectedMicDeviceType = device?.type ?: -1
        selectedMicDeviceName = device?.productName?.toString().orEmpty()
        micInputStatus = if (device == null) "Menggunakan rute mic default Android." else "Input tersimpan: ${micDeviceLabel(device)}."
        prefs.edit()
            .putInt(LiveBroadcastService.KEY_MIC_INPUT_DEVICE_ID, selectedMicDeviceId)
            .putInt(LiveBroadcastService.KEY_MIC_INPUT_DEVICE_TYPE, selectedMicDeviceType)
            .putString(LiveBroadcastService.KEY_MIC_INPUT_DEVICE_NAME, selectedMicDeviceName)
            .apply()
        micInputMenuExpanded = false
        val status = prefs.getString(LiveBroadcastService.KEY_STATUS, "offline") ?: "offline"
        if (status.equals("live", true) || status.equals("connecting", true) || status.equals("recording", true)) {
            runCatching {
                context.startService(
                    Intent(context, LiveBroadcastService::class.java)
                        .setAction(LiveBroadcastService.ACTION_SET_MIC_DEVICE)
                )
            }.onFailure {
                Toast.makeText(context, "Gagal mengubah input mic: ${it.message ?: "error"}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun applyLevel(target: String, level: Float) {
        val safeLevel = level.coerceIn(0f, 1f)
        when (target) {
            "microphone" -> {
                microphone = safeLevel
                prefs.edit().putFloat(LiveBroadcastService.KEY_MIC_VOLUME, safeLevel).apply()
            }
            "game" -> {
                gameAudio = safeLevel
                prefs.edit().putFloat(LiveBroadcastService.KEY_GAME_VOLUME, safeLevel).apply()
            }
            "music" -> {
                liveMusic = safeLevel
                prefs.edit().putFloat(LiveBroadcastService.KEY_MUSIC_LIVE_VOLUME, safeLevel).apply()
                GeozenMusicPcmBus.setLiveGain(safeLevel)
                GeozenMusicPcmBus.setLiveMuted(safeLevel <= 0f)
            }
            "monitor" -> {
                localMusic = safeLevel
                GeozenMusicAudio.setLevel(context, safeLevel)
                return
            }
        }
        val status = prefs.getString(LiveBroadcastService.KEY_STATUS, "offline") ?: "offline"
        if (status.equals("live", true) || status.equals("connecting", true) || status.equals("recording", true)) {
            val serviceTarget = if (target == "music") "music" else target
            runCatching {
                context.startService(
                    Intent(context, LiveBroadcastService::class.java)
                        .setAction(LiveBroadcastService.ACTION_SET_AUDIO_LEVEL)
                        .putExtra(LiveBroadcastService.EXTRA_AUDIO_TARGET, serviceTarget)
                        .putExtra(LiveBroadcastService.EXTRA_AUDIO_LEVEL, safeLevel)
                )
            }.onFailure { error ->
                Toast.makeText(context, "Gagal menerapkan level audio: ${error.message ?: "error"}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    DisposableEffect(prefs, context) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            when (key) {
                LiveBroadcastService.KEY_MIC_VOLUME -> microphone = prefs.getFloat(LiveBroadcastService.KEY_MIC_VOLUME, .8f).coerceIn(0f, 1f)
                LiveBroadcastService.KEY_GAME_VOLUME -> gameAudio = prefs.getFloat(LiveBroadcastService.KEY_GAME_VOLUME, .8f).coerceIn(0f, 1f)
                LiveBroadcastService.KEY_MUSIC_LIVE_VOLUME -> liveMusic = prefs.getFloat(LiveBroadcastService.KEY_MUSIC_LIVE_VOLUME, .75f).coerceIn(0f, 1f)
                LiveBroadcastService.KEY_GAME_MIC_COMPATIBILITY -> gameMicCompatibility = prefs.getBoolean(LiveBroadcastService.KEY_GAME_MIC_COMPATIBILITY, true)
                LiveBroadcastService.KEY_MIC_CAPTURE_STATE -> micCaptureState = prefs.getString(LiveBroadcastService.KEY_MIC_CAPTURE_STATE, "idle") ?: "idle"
                LiveBroadcastService.KEY_MIC_CAPTURE_MESSAGE -> micCaptureMessage = prefs.getString(LiveBroadcastService.KEY_MIC_CAPTURE_MESSAGE, "") ?: ""
                LiveBroadcastService.KEY_MIC_INPUT_STATUS -> micInputStatus = prefs.getString(LiveBroadcastService.KEY_MIC_INPUT_STATUS, "") ?: ""
            }
            localMusic = GeozenMusicAudio.currentLevel(context)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    AudioLevelControl(editorText("Mikrofon LIVE"), microphone, { microphone = it }, { applyLevel("microphone", it) }, enabled = true)
    Column(Modifier.fillMaxWidth()) {
        Text(editorText("Input mikrofon LIVE"), color = UiText, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        androidx.compose.material3.OutlinedButton(
            onClick = { micInputMenuExpanded = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                selectedMicDevice?.let(::micDeviceLabel)
                    ?: if (selectedMicDeviceId >= 0) "Perangkat mic tersimpan tidak terhubung" else "Default / mic internal",
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
        androidx.compose.material3.DropdownMenu(
            expanded = micInputMenuExpanded,
            onDismissRequest = { micInputMenuExpanded = false }
        ) {
            androidx.compose.material3.DropdownMenuItem(
                text = { Text("Default / mic internal") },
                onClick = { selectMicInput(null) }
            )
            micInputDevices.forEach { device ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(micDeviceLabel(device)) },
                    onClick = { selectMicInput(device) }
                )
            }
        }
        Text(
            editorText("Pilih mic untuk suara LIVE GEOZEN. Untuk dua mic, pilih USB/headset di sini lalu pilih mic lain di pengaturan audio game bila tersedia. GEOZEN tidak bisa memaksa game memilih perangkat input tertentu; Android/OEM tetap dapat membisukan salah satu aplikasi saat dua aplikasi merekam. Gunakan headset agar suara game tidak masuk kembali melalui mic."),
            color = Muted,
            fontSize = 9.sp,
            lineHeight = 12.sp
        )
        if (micInputStatus.isNotBlank()) {
            Text(editorText(micInputStatus), color = Accent, fontSize = 9.sp, lineHeight = 12.sp)
        }
    }
    if (micCaptureMessage.isNotBlank() && micCaptureState != "idle") {
        val statusColor = when (micCaptureState) {
            "silenced" -> Color(0xFFFF8F8F)
            "shared" -> Color(0xFF7BE0AD)
            else -> Muted
        }
        Text(editorText(micCaptureMessage), color = statusColor, fontSize = 9.sp, modifier = Modifier.padding(bottom = 4.dp))
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        AudioLevelControl(editorText("Audio perangkat / game"), gameAudio, { gameAudio = it }, { applyLevel("game", it) }, enabled = true)
    } else {
        Text(editorText("Audio internal perangkat memerlukan Android 10 atau lebih baru."), color = Muted, fontSize = 9.sp)
    }
    AudioLevelControl(editorText("Musik ke siaran"), liveMusic, { liveMusic = it }, { applyLevel("music", it) }, enabled = true)
    AudioLevelControl(editorText("Monitor musik di HP"), localMusic, { localMusic = it }, { applyLevel("monitor", it) }, enabled = true)
    EventSetting(
        "Kompatibel mic in-game",
        gameMicCompatibility,
        "Memakai AudioSource DEFAULT agar GEOZEN lebih kompatibel saat game memakai mic. AEC/NS dinonaktifkan; gunakan headset agar suara speaker tidak tertangkap ulang. Android/HP tetap menentukan apakah dua aplikasi bisa memakai mic bersamaan."
    ) {
        gameMicCompatibility = it
        if (it) {
            echoCancellation = false
            noiseSuppression = false
            prefs.edit()
                .putBoolean(LiveBroadcastService.KEY_ECHO_CANCELLATION, false)
                .putBoolean(LiveBroadcastService.KEY_NOISE_SUPPRESSION, false)
                .apply()
        }
        prefs.edit().putBoolean(LiveBroadcastService.KEY_GAME_MIC_COMPATIBILITY, it).apply()
    }
    EventSetting(
        "Echo cancellation",
        echoCancellation,
        if (gameMicCompatibility) "Nonaktif saat kompatibilitas mic game aktif." else "Mengurangi gema mic LIVE; diterapkan saat LIVE berikutnya."
    ) {
        echoCancellation = it
        if (it && gameMicCompatibility) {
            gameMicCompatibility = false
            prefs.edit().putBoolean(LiveBroadcastService.KEY_GAME_MIC_COMPATIBILITY, false).apply()
        }
        prefs.edit().putBoolean(LiveBroadcastService.KEY_ECHO_CANCELLATION, it).apply()
    }
    val filterSupportNote = buildList {
        if (!android.media.audiofx.AcousticEchoCanceler.isAvailable()) add("AEC tidak didukung perangkat.")
        if (!android.media.audiofx.NoiseSuppressor.isAvailable()) add("Noise Suppression tidak didukung perangkat.")
    }.joinToString(" ")
    Text(
        editorText(listOf(
            "Echo Cancellation dan Noise Suppression memakai efek input Android saat encoder mulai. Perubahan filter berlaku pada sesi LIVE berikutnya.",
            filterSupportNote
        ).filter { it.isNotBlank() }.joinToString(" ")),
        color = Muted,
        fontSize = 9.sp,
        lineHeight = 12.sp,
        modifier = Modifier.padding(top = 3.dp)
    )
    EventSetting(
        "Noise suppression",
        noiseSuppression,
        if (gameMicCompatibility) "Nonaktif saat kompatibilitas mic game aktif." else "Mengurangi suara latar mic LIVE; diterapkan saat LIVE berikutnya."
    ) {
        noiseSuppression = it
        if (it && gameMicCompatibility) {
            gameMicCompatibility = false
            prefs.edit().putBoolean(LiveBroadcastService.KEY_GAME_MIC_COMPATIBILITY, false).apply()
        }
        prefs.edit().putBoolean(LiveBroadcastService.KEY_NOISE_SUPPRESSION, it).apply()
    }
}

@Composable
private fun AudioLevelControl(
    label: String,
    level: Float,
    onPreview: (Float) -> Unit,
    onCommit: (Float) -> Unit,
    enabled: Boolean
) {
    var pendingLevel by remember { mutableFloatStateOf(level.coerceIn(0f, 1f)) }
    var isDragging by remember { mutableStateOf(false) }
    // External preference/service updates must not overwrite the thumb while the
    // user is dragging; otherwise Compose can visibly snap the slider backwards.
    LaunchedEffect(level, isDragging) {
        if (!isDragging) pendingLevel = level.coerceIn(0f, 1f)
    }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(editorText(label), color = UiText, fontSize = 10.sp, modifier = Modifier.weight(1f))
            Text("${(pendingLevel * 100).toInt()}%", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = pendingLevel,
            onValueChange = {
                isDragging = true
                pendingLevel = it.coerceIn(0f, 1f)
                onPreview(pendingLevel)
            },
            onValueChangeFinished = {
                onCommit(pendingLevel)
                isDragging = false
            },
            valueRange = 0f..1f,
            enabled = enabled
        )
    }
}

@Composable
private fun MonitorSettingsGroup(title: String, description: String, content: @Composable ColumnScope.() -> Unit) {
    var expanded by remember(title) { mutableStateOf(false) }
    Surface(color = Panel, shape = RoundedCornerShape(9.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Column(Modifier.padding(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }) {
                Column(Modifier.weight(1f)) {
                    Text(editorText(title), color = UiText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(editorText(description), color = Muted, fontSize = 11.sp)
                }
                Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = Accent)
            }
            if (expanded) {
                Spacer(Modifier.height(7.dp))
                content()
            }
        }
    }
}

@Composable
private fun SongRequestScreen(
    language: String,
    settingsSyncStatus: String,
    queue: List<SongRequest>, nowPlaying: SongRequest?,
    commandInput: String, onCommandInput: (String) -> Unit, commandResult: String,
    role: String, onRole: (String) -> Unit, playing: Boolean, onTogglePlaying: () -> Unit,
    progressPercent: Float, volume: Float, onVolumeChange: (Float) -> Unit,
    enabled: Boolean, onEnabled: (Boolean) -> Unit, maxQueue: Int, onMaxQueue: (Int) -> Unit,
    cooldown: Int, onCooldown: (Int) -> Unit, rejectDuplicates: Boolean, onRejectDuplicates: (Boolean) -> Unit,
    onPrevious: () -> Unit, onNext: () -> Unit, onClear: () -> Unit,
    onRemoveItem: (String) -> Unit, onMoveItem: (String, String) -> Unit,
    searching: Boolean, onPickLocal: () -> Unit, onRunCommand: () -> Unit
) {
    val en = language == "en"
    var roleMenu by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 0.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Surface(color = Accent.copy(alpha = .16f), shape = RoundedCornerShape(12.dp)) {
                Icon(Icons.Default.QueueMusic, contentDescription = null, tint = Accent, modifier = Modifier.padding(6.dp).size(17.dp))
            }
            Column(Modifier.weight(1f)) {
                Text("Song Request", color = UiText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(if (en) "Music playback, queue controls, and viewer chat commands." else "Kontrol musik, antrean, dan command penonton.", color = Muted, fontSize = 9.sp)
                Text(
                    if (en) "Catalog: Audius. Full playback is limited to streamable tracks available in this catalog."
                    else "Katalog: Audius. Pemutaran penuh terbatas pada lagu yang tersedia dan bisa di-stream dari katalog ini.",
                    color = Muted, fontSize = 8.sp
                )
            }
        }

        Surface(color = Panel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.MusicNote, null, tint = Accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Song Request", color = UiText, fontWeight = FontWeight.SemiBold)
                        Text(if (enabled) (if (en) "Requests enabled" else "Fitur aktif") else (if (en) "Requests disabled" else "Fitur nonaktif"), color = Muted, fontSize = 9.sp)
                    }
                    Switch(checked = enabled, onCheckedChange = onEnabled)
                }
                HorizontalDivider(color = Muted.copy(alpha = 0.22f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AdminPanelSettings, null, tint = Accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(7.dp))
                    Text(if (en) "Command permissions (simulation)" else "Hak akses command (simulasi)", color = UiText, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                }
                Text(
                    if (en) "This role selector is for local testing only, not LIVE viewer verification. The backend checks the host, configured moderators, and follow status received from the listener."
                    else "Pemilih role ini hanya untuk simulasi di aplikasi, bukan verifikasi akun penonton LIVE. Backend memeriksa host, moderator yang dikonfigurasi, dan status follow yang diterima dari listener.",
                    color = Muted, fontSize = 9.sp
                )
                Box {
                    OutlinedButton(onClick = { roleMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text((if (en) "Test role: " else "Role uji: ") + when (role) {
                            "Viewer sudah follow" -> if (en) "Viewer follows" else role
                            "Viewer belum follow" -> if (en) "Viewer not following" else role
                            else -> role
                        }, modifier = Modifier.weight(1f), maxLines = 1)
                        Icon(Icons.Default.ArrowDropDown, null)
                    }
                    DropdownMenu(expanded = roleMenu, onDismissRequest = { roleMenu = false }) {
                        listOf("Host", "Moderator", "Viewer sudah follow", "Viewer belum follow").forEach { item ->
                            DropdownMenuItem(text = { Text(item) }, onClick = { onRole(item); roleMenu = false })
                        }
                    }
                }
                OutlinedTextField(
                    value = commandInput,
                    onValueChange = onCommandInput,
                    label = { Text(if (en) "LIVE command test" else "Uji command LIVE") },
                    placeholder = { Text(if (en) "Example: !play song title" else "Contoh: !play judul lagu") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    trailingIcon = {
                        IconButton(onClick = onRunCommand, enabled = enabled && !searching && commandInput.isNotBlank()) {
                            Icon(Icons.Default.Send, contentDescription = if (en) "Run command" else "Jalankan command", tint = Accent)
                        }
                    }
                )
                Button(onClick = onRunCommand, enabled = enabled && !searching && commandInput.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.PlayArrow, null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (searching) (if (en) "Searching…" else "Mencari lagu…") else (if (en) "Run command" else "Cari & putar / uji command"))
                }
                if (commandResult.isNotBlank()) {
                    Surface(color = Panel, shape = RoundedCornerShape(9.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(commandResult, color = Accent, fontSize = 10.sp, modifier = Modifier.padding(9.dp))
                    }
                }
                Text(
                    if (searching) {
                        if (en) "Searching the Audius catalog…" else "Sedang mencari lagu di katalog Audius…"
                    } else if (en) {
                        "Local test commands search and play tracks in the music player. Commands from LIVE comments are handled by the backend while the listener is connected."
                    } else {
                        "Command uji mencari dan memutar lagu di pemutar musik. Command dari komentar LIVE diproses backend saat listener aktif."
                    },
                    color = Muted, fontSize = 9.sp
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    listOf("!help", "!queue", "!np", "!skip", "!pause", "!resume", "!clear").chunked(4).forEach { commands ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            commands.forEach { command ->
                                TextButton(
                                    onClick = { onCommandInput(command) },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp)
                                ) {
                                    Text(command, fontSize = 9.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                                }
                            }
                            repeat(4 - commands.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }

        Surface(color = Panel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.GraphicEq, null, tint = Accent, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(7.dp))
                    Text(if (en) "Music player" else "Pemutar musik", color = UiText, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Text(if (playing) (if (en) "PLAYING" else "DIPUTAR") else (if (en) "PAUSED" else "DIJEDA"), color = if (playing) Color(0xFF80D6A2) else Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
                Surface(color = Panel, shape = RoundedCornerShape(11.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(color = Accent.copy(alpha = .15f), shape = RoundedCornerShape(9.dp)) {
                            Icon(Icons.Default.Album, null, tint = Accent, modifier = Modifier.padding(9.dp).size(23.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(nowPlaying?.title ?: if (en) "No active track" else "Belum ada lagu aktif", color = UiText, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, maxLines = 2)
                            Text(
                                nowPlaying?.let { it.artist + " • " + (if (en) "Requested by " else "Diminta oleh ") + it.requester }
                                    ?: if (en) "Pick a local file or request a track in LIVE chat" else "Pilih file lokal atau kirim request dari LIVE",
                                color = Muted, fontSize = 9.sp, maxLines = 2
                            )
                            Text(when {
                                nowPlaying?.sourceUri?.startsWith("https://") == true && playing -> if (en) "Streaming from Audius" else "Streaming dari katalog Audius"
                                nowPlaying?.sourceUri?.startsWith("local:") == true && playing -> if (en) "Local audio file playing" else "File audio lokal sedang diputar"
                                nowPlaying != null -> if (en) "Preparing audio source" else "Sumber audio sedang disiapkan"
                                else -> if (en) "Waiting for a request" else "Menunggu request"
                            }, color = Accent, fontSize = 9.sp)
                        }
                    }
                }
                OutlinedButton(onClick = onPickLocal, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.FolderOpen, null)
                    Spacer(Modifier.width(7.dp))
                    Text(if (en) "Choose local audio file" else "Pilih file musik dari perangkat")
                }
                Text(
                    if (settingsSyncStatus.isNotBlank()) settingsSyncStatus
                    else if (en) "Settings are saved locally. Connect TikTok to apply queue limits, cooldown and duplicate rules to LIVE chat requests."
                    else "Pengaturan disimpan di perangkat. Hubungkan TikTok untuk menerapkan batas antrean, cooldown, dan aturan duplikat ke request komentar LIVE.",
                    color = if (settingsSyncStatus.contains("failed", true) || settingsSyncStatus.contains("gagal", true)) Color(0xFFFFC16B) else Muted,
                    fontSize = 10.sp
                )
                Box(
                    Modifier.fillMaxWidth().height(5.dp)
                        .clip(RoundedCornerShape(50)).background(Muted.copy(alpha = 0.24f))
                ) {
                    Box(
                        Modifier.fillMaxHeight()
                            .fillMaxWidth((progressPercent / 100f).coerceIn(0f, 1f))
                            .background(Accent, RoundedCornerShape(50))
                    )
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalIconButton(onClick = onPrevious, enabled = nowPlaying != null || queue.isNotEmpty()) {
                        Icon(Icons.Default.SkipPrevious, if (en) "Previous" else "Sebelumnya")
                    }
                    FilledIconButton(
                        onClick = onTogglePlaying,
                        enabled = nowPlaying != null,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (playing) (if (en) "Pause" else "Jeda") else (if (en) "Play" else "Putar"))
                    }
                    FilledTonalIconButton(onClick = onNext, enabled = nowPlaying != null || queue.isNotEmpty()) {
                        Icon(Icons.Default.SkipNext, if (en) "Next" else "Berikutnya")
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.VolumeUp, null, tint = Accent, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (en) "Local volume" else "Volume lokal", color = Muted, fontSize = 10.sp, modifier = Modifier.weight(1f))
                            Text("${(volume.coerceIn(0f, 1f) * 100f).toInt()}%", fontFamily = GeozenMonoFont, color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                        Slider(
                            value = volume.coerceIn(0f, 1f),
                            onValueChange = onVolumeChange,
                            valueRange = 0f..1f
                        )
                    }
                }
                HorizontalDivider(color = Muted.copy(alpha = 0.22f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.QueueMusic, null, tint = Accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(7.dp))
                    Text(if (en) "UP NEXT" else "ANTREAN BERIKUTNYA", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onClear, enabled = queue.isNotEmpty() || nowPlaying != null, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
                        Icon(Icons.Default.DeleteSweep, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (en) "Clear" else "Kosongkan", fontSize = 11.sp)
                    }
                    Surface(color = Accent.copy(alpha = .14f), shape = RoundedCornerShape(20.dp)) {
                        Text("${queue.size}", fontFamily = GeozenMonoFont, color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp))
                    }
                }
                if (queue.isEmpty()) {
                    Text(
                        if (en) "Queue is empty. Use !play <title> or pick a local audio file."
                        else "Belum ada request di antrean.",
                        color = Muted, fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp)
                    )
                } else {
                    queue.forEachIndexed { index, item ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text((index + 1).toString().padStart(2, '0'), fontFamily = GeozenMonoFont, color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                Text(item.title, color = UiText, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    item.artist + " • " + (if (en) "requested by " else "diminta ") + item.requester +
                                        if (item.trackId.isNotBlank()) " • LIVE" else "",
                                    color = Muted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { onMoveItem(item.id, "up") },
                                    enabled = index > 0 && item.trackId.isBlank() && queue.getOrNull(index - 1)?.trackId.isNullOrBlank()
                                ) { Icon(Icons.Default.KeyboardArrowUp, if (en) "Move up" else "Naik", tint = Muted, modifier = Modifier.size(20.dp)) }
                                IconButton(
                                    onClick = { onMoveItem(item.id, "down") },
                                    enabled = index < queue.lastIndex && item.trackId.isBlank() && queue.getOrNull(index + 1)?.trackId.isNullOrBlank()
                                ) { Icon(Icons.Default.KeyboardArrowDown, if (en) "Move down" else "Turun", tint = Muted, modifier = Modifier.size(20.dp)) }
                                IconButton(
                                    onClick = { onRemoveItem(item.id) },
                                    enabled = item.trackId.isBlank()
                                ) { Icon(Icons.Default.Close, if (en) "Remove" else "Hapus", tint = Color(0xFFFF8585), modifier = Modifier.size(18.dp)) }
                            }
                        }
                        if (index != queue.lastIndex) HorizontalDivider(color = Muted.copy(alpha = 0.16f))
                    }
                }
            }
        }

        Surface(color = Panel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Tune, null, tint = Accent, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(7.dp))
                    Text(if (en) "Queue rules" else "Aturan request", color = UiText, fontWeight = FontWeight.SemiBold)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (en) "Maximum queue size" else "Maksimal antrean", color = Muted, modifier = Modifier.weight(1f), fontSize = 11.sp)
                    Text(if (en) "$maxQueue tracks" else "$maxQueue lagu", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Slider(value = maxQueue.toFloat(), onValueChange = { onMaxQueue(it.toInt()) }, valueRange = 1f..20f, steps = 18)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (en) "Viewer request cooldown (local)" else "Cooldown per viewer (lokal)", color = Muted, modifier = Modifier.weight(1f), fontSize = 11.sp)
                    Text(if (en) "$cooldown sec" else "$cooldown detik", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Slider(value = cooldown.toFloat(), onValueChange = { onCooldown(it.toInt()) }, valueRange = 0f..120f, steps = 23)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (en) "Reject duplicate tracks" else "Tolak lagu duplikat", color = UiText, fontSize = 11.sp)
                        Text(
                            if (en) "Synced to the connected TikTok account when the LIVE backend is available."
                            else "Disinkronkan ke akun TikTok yang terhubung saat backend LIVE tersedia.",
                            color = Muted, fontSize = 9.sp
                        )
                    }
                    Switch(checked = rejectDuplicates, onCheckedChange = onRejectDuplicates)
                }
                Text(
                    if (en) "Queue size, cooldown, and duplicate rules are synced per TikTok account and enforced by that account’s LIVE song-request listener."
                    else "Batas antrean, cooldown, dan aturan duplikat disinkronkan per akun TikTok dan diterapkan oleh listener Song Request LIVE akun tersebut.",
                    color = Muted, fontSize = 9.sp
                )
            }
        }

        Surface(color = Panel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Terminal, null, tint = Accent, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(7.dp))
                    Text(if (en) "Available commands" else "Daftar command", color = UiText, fontWeight = FontWeight.SemiBold)
                }
                Text("!play judul lagu • !queue • !np\n!skip • !pause • !resume • !clear • !help", color = UiText, fontSize = 11.sp)
                Text(
                    if (en) "Except for !play, control commands require the host, a moderator, or a viewer who follows the channel."
                    else "Selain !play, command kontrol memerlukan role host, moderator, atau viewer yang sudah follow.",
                    color = Muted, fontSize = 9.sp
                )
            }
        }
    }
}

private var EditorEnglish by mutableStateOf(false)
private fun editorText(value: String, english: Boolean = EditorEnglish): String = if (english) editorEnglishText[value] ?: value else value
private val editorEnglishText = mapOf(
    "Pilih preset untuk mengedit. Tahan kartu untuk opsi lainnya." to "Choose a preset to edit. Long-press a card for more actions.",
    "TOTAL PRESET" to "TOTAL PRESETS",
    "OUTPUT LIVE" to "LIVE OUTPUT",
    "JADIKAN OUTPUT LIVE" to "SET AS LIVE OUTPUT",
    "SIMPAN" to "SAVE",
    "Sumber" to "Sources",
    "Tutup" to "Close",
    "Belum ada layer. Tekan + untuk menambahkan." to "No layers yet. Tap + to add one.",
    "Pilih layer dari tab Layers." to "Select a layer from the Layers tab.",
    "Masukkan URL HTTPS yang valid dan memiliki host." to "Enter a valid HTTPS URL with a host.",
    "Muat ulang preview" to "Reload preview",
    "Buka di browser" to "Open in browser",
    "Tengah horizontal" to "Center horizontally",
    "Tengah vertikal" to "Center vertically",
    "Posisikan di tengah canvas" to "Center on canvas",
    "Contoh format warna: #FFFFFF untuk putih atau #E0B15A untuk amber." to "Color format example: #FFFFFF for white or #E0B15A for amber.",
    "Pemisah antarbaris" to "Line separator",
    "Tekan Enter untuk membuat baris baru. Setiap baris akan digabung dengan pemisah ini saat berjalan; teks tidak digandakan." to "Press Enter to add a new line. Lines are joined with this separator while scrolling; text is not duplicated.",
    "Template pesan alert" to "Alert message template",
    "Variabel template: {username}, {event}, {gift}, {coins}, {comment}, {count}, {question}, {goal}. Isi variabel mengikuti data yang dikirim sumber event." to "Template variables: {username}, {event}, {gift}, {coins}, {comment}, {count}, {question}, {goal}. Values come from the connected event source.",
    "Alert suara belum didukung; untuk sekarang alert hanya tampil secara visual." to "Audio alerts are not supported yet; alerts are visual only for now.",
    "Tombol uji di Home mengirim simulasi ke preview layer, bukan event TikTok asli. Event real-time memerlukan sumber event yang sah dan tersedia." to "Home test buttons send simulated events to the preview layer, not real TikTok events. Real-time events require a valid connected event source.",
    "WebView menjalankan JavaScript dan DOM storage. Link overlay bisa berisi token privat—jangan dibagikan." to "WebView runs JavaScript and DOM storage. Overlay links may contain private tokens; do not share them.",
    "Sumber ini mengambil seluruh layar perangkat melalui MediaProjection Android. Tidak ada pemilihan aplikasi atau crop per game. Preview hanya ilustrasi, bukan gambar capture langsung." to "This source captures the full device screen through Android MediaProjection. App selection and per-game cropping are not available. The preview is illustrative, not a live capture image.",
    "Izinkan / perbarui izin capture" to "Grant / refresh capture permission",
    "Warna border (HEX)" to "Border color (HEX)",
    "Informasi lagu diambil dari pemutar dan antrean yang aktif." to "Song details come from the active player and queue.",
    "Tempel URL overlay HTTPS dari SociaBuzz atau layanan widget lain." to "Paste an HTTPS overlay URL from SociaBuzz or another widget service.",
    "Template bawaan • bisa diedit setelah ditambahkan. Template online pihak ketiga belum diimpor pada versi ini." to "Built-in templates • editable after adding. Third-party online templates are not imported in this version.",
    "elemen" to "elements",
    "Pakai" to "Apply",
    "Tambah ke overlay" to "Add to overlay",
    "Pilih sumber, lalu atur posisi dan tampilannya di canvas." to "Choose a source, then set its position and appearance on the canvas.",
    "Konten" to "Content",
    "Atur isi utama overlay yang sedang dipilih." to "Edit the primary content of the selected overlay.",
    "Posisi & Ukuran" to "Position & Size",
    "Atur letak dan ukuran elemen pada canvas output. Nilai memakai persentase canvas, bukan ukuran layar HP." to "Set the element position and size on the output canvas. Values are percentages of the canvas, not the phone screen.",
    "Tipografi" to "Typography",
    "Pengaturan khusus teks agar mudah dibaca di siaran." to "Text styling controls to keep stream text readable.",
    "Tampilan Teks" to "Text Appearance",
    "Atur gaya tulisan yang berjalan di layar." to "Set the appearance of scrolling text.",
    "Gerakan" to "Motion",
    "Atur arah dan kecepatan pergerakan tulisan." to "Set scrolling direction and speed.",
    "Jenis Event" to "Event Types",
    "Pilih event yang boleh memicu alert. Event asli hanya tersedia jika integrasi resmi mengirim datanya." to "Choose which events trigger alerts. Real events are available only when an authorized integration sends them.",
    "Animasi & Durasi" to "Animation & Duration",
    "Atur bagaimana alert muncul, bertahan, lalu menghilang." to "Set how an alert appears, stays visible, and disappears.",
    "Sumber Web" to "Web Source",
    "Tempel URL overlay dari SociaBuzz, Streamlabs, StreamElements, atau widget HTTPS lain." to "Paste an overlay URL from SociaBuzz, Streamlabs, StreamElements, or another HTTPS widget.",
    "Sumber Capture" to "Capture Source",
    "Screen Capture adalah sumber dasar output dan tidak bisa dipindah atau diubah ukurannya." to "Screen Capture is the base output source and cannot be moved or resized.",
    "Tampilan Panel" to "Panel Appearance",
    "Buat panel untuk lower-third, label, atau latar informasi." to "Create a panel for lower thirds, labels, or information backgrounds.",
    "Gambar / Logo" to "Image / Logo",
    "Pilih file gambar, lalu atur tampilannya." to "Choose an image file, then adjust its appearance.",
    "Atur tampilan judul dan artis lagu." to "Set how the track title and artist are displayed.",
    "Ukuran teks" to "Text size",
    "Mengubah tinggi huruf running text." to "Changes the height of the scrolling text.",
    "Ukuran huruf pada canvas output." to "Text size on the output canvas.",
    "Warna teks" to "Text color",
    "Jenis font" to "Font family",
    "Pilih karakter huruf." to "Choose the font style.",
    "Perataan" to "Alignment",
    "Kiri" to "Left",
    "Tengah" to "Center",
    "Kanan" to "Right",
    "Atur posisi teks di dalam kotak." to "Set text alignment inside its box.",
    "Teks tebal" to "Bold text",
    "Gunakan ketebalan huruf lebih kuat." to "Use a heavier font weight.",
    "Outline" to "Outline",
    "Tambahkan garis tepi agar huruf terbaca." to "Add an outline to improve readability.",
    "Bayangan" to "Shadow",
    "Tambahkan bayangan di belakang teks." to "Add a shadow behind the text.",
    "Tebalkan tulisan berjalan." to "Use a heavier font weight for scrolling text.",
    "Kecepatan" to "Speed",
    "Nilai lebih tinggi membuat tulisan bergerak lebih cepat." to "Higher values move the text faster.",
    "Arah gerak" to "Motion direction",
    "Kiri ke kanan" to "Left to right",
    "Kanan ke kiri" to "Right to left",
    "Atas ke bawah" to "Top to bottom",
    "Bawah ke atas" to "Bottom to top",
    "Diam" to "Stationary",
    "Pilih jalur gerak tulisan." to "Choose the text movement direction.",
    "Animasi masuk" to "Entrance animation",
    "Efek saat alert pertama kali tampil." to "Effect used when the alert first appears.",
    "Animasi keluar" to "Exit animation",
    "Efek saat alert selesai ditampilkan." to "Effect used when the alert disappears.",
    "Gift / Coins" to "Gift / Coins",
    "Tampilkan alert saat penonton mengirim gift." to "Show an alert when a viewer sends a gift.",
    "Follower baru" to "New follower",
    "Tampilkan alert saat ada pengikut baru." to "Show an alert when someone follows.",
    "Tampilkan alert untuk event like jika sumber data mendukungnya." to "Show an alert for likes when supported by the event source.",
    "Tampilkan alert saat LIVE dibagikan jika sumber data mendukungnya." to "Show an alert when the LIVE is shared, if supported by the event source.",
    "Tampilkan komentar yang diterima dari integrasi." to "Show comments received from the integration.",
    "Penonton baru masuk ke ruang LIVE." to "A new viewer enters the LIVE room.",
    "Gift streak / combo selesai" to "Gift streak / combo completed",
    "Alert saat rangkaian gift selesai; butuh data combo dari sumber event." to "Alert when a gift combo ends; requires combo data from the event source.",
    "Alert langganan jika fitur dan data subscription tersedia." to "Subscription alert when the feature and data are available.",
    "Pertanyaan LIVE" to "LIVE question",
    "Alert saat penonton mengirim pertanyaan LIVE." to "Alert when a viewer submits a LIVE question.",
    "Alert saat penonton mengirim emote atau stiker." to "Alert when a viewer sends an emote or sticker.",
    "Goal / Target" to "Goal / Target",
    "Alert saat progres target LIVE berubah." to "Alert when LIVE goal progress changes.",
    "Alert level atau badge jika sumber event menyediakan datanya." to "Level or badge alert when event data is available.",
    "Alert saat event battle/PK tersedia dari sumber event." to "Alert when battle/PK events are available from the event source.",
    "Durasi tampil" to "Display duration",
    "Lama alert terlihat sebelum ditutup." to "How long the alert stays visible before closing.",
    "Minimum gift" to "Minimum gift",
    "Filter hanya berlaku bila nilai gift tersedia." to "The filter applies only when gift value data is available.",
    "Latar transparan" to "Transparent background",
    "Aktifkan untuk alert overlay; matikan jika halaman memang perlu latar sendiri." to "Enable for overlay alerts; disable if the page needs its own background.",
    "Warna utama" to "Main color",
    "Warna aksen" to "Accent color",
    "Warna border" to "Border color",
    "Sudut panel" to "Panel corner radius",
    "Atur seberapa bulat sudut panel." to "Set how rounded the panel corners are.",
    "Ketebalan border" to "Border thickness",
    "0 menonaktifkan border." to "0 disables the border.",
    "Sudut membulat" to "Corner radius",
    "Radius sudut gambar." to "Image corner radius.",
    "0 menonaktifkan bingkai." to "0 disables the frame.",
    "Mode gambar" to "Image mode",
    "Fit menampilkan seluruh gambar; Fill memenuhi area dan bisa memotong." to "Fit shows the whole image; Fill occupies the area and may crop.",
    "Tampilkan cover" to "Show cover",
    "Artwork lagu jika metadata menyediakannya." to "Track artwork when metadata provides it.",
    "Tampilkan judul" to "Show title",
    "Judul lagu yang sedang diputar." to "Title of the currently playing track.",
    "Tampilkan artis" to "Show artist",
    "Nama artis lagu." to "Track artist name.",
    "Tampilkan peminta" to "Show requester",
    "Nama viewer yang meminta lagu jika tersedia." to "Name of the viewer who requested the track, if available.",
    "Tampilkan progres" to "Show progress",
    "Bar progres visual; posisi aktual memerlukan data pemutar." to "Visual progress bar; actual position requires player data.",
    "Jumlah antrean" to "Queue count",
    "lagu" to "tracks",
    "Atur jumlah lagu berikutnya; 0 menyembunyikan daftar antrean." to "Set how many upcoming tracks to show; 0 hides the queue.",
    "Warna aksen player" to "Player accent color",
    "DESTINASI SIARAN" to "STREAM DESTINATION",
    "URL dan stream key RTMP/RTMPS." to "RTMP/RTMPS server URL and stream key.",
    "CAPTURE & CANVAS" to "CAPTURE & CANVAS",
    "Ukuran desain overlay dan izin capture layar." to "Overlay design size and screen-capture permission.",
    "Ukuran canvas overlay" to "Overlay canvas size",
    "Lebar (px)" to "Width (px)",
    "Tinggi (px)" to "Height (px)",
    "VIDEO" to "VIDEO",
    "Profil awal yang lebih ringan untuk mengurangi panas dan putus siaran." to "A lighter starting profile to reduce heat and stream interruptions.",
    "AUDIO OUTPUT & MIXER" to "AUDIO OUTPUT & MIXER",
    "Level musik siaran berbeda dari level monitor headphone." to "Stream music level is separate from local headphone monitoring.",
    "LIVE MONITOR MENGAMBANG" to "FLOATING LIVE MONITOR",
    "Bubble untuk komentar, event, statistik, dan kontrol cepat saat membuka aplikasi lain." to "Bubble for comments, events, statistics, and quick controls while using other apps.",
    "OUTPUT TERSIMPAN" to "OUTPUT SAVED",
    "SIMPAN OUTPUT RTMP" to "SAVE RTMP OUTPUT",
    "Sembunyikan" to "Hide",
    "Tampilkan" to "Show",
    "Canvas overlay" to "Overlay canvas",
    "UKURAN" to "SIZE",
    "Capture layar" to "Screen capture",
    "Izin sesi aktif; Android meminta ulang pada sesi LIVE berikutnya." to "Session permission approved; Android will request it again for the next LIVE session.",
    "Android meminta izin setiap kali sesi LIVE baru dimulai." to "Android requests screen-capture consent for every new LIVE session.",
    "SIAPKAN" to "PREPARE",
    "Orientasi output" to "Output orientation",
    "Vertikal" to "Portrait",
    "Horizontal" to "Landscape",
    "Ikuti canvas" to "Follow canvas",
    "Kualitas" to "Quality",
    "Ringan" to "Light",
    "Tinggi" to "High",
    "Otomatis" to "Automatic",
    "Resolusi output" to "Output resolution",
    "Bitrate sangat rendah; kualitas video bisa turun." to "The bitrate is very low; video quality may drop.",
    "1080p60 berat untuk banyak HP; mulai dengan 720p30." to "1080p60 is demanding for many phones; start with 720p30.",
    "Software encoder dapat membuat HP cepat panas." to "Software encoding may heat up the phone quickly.",
    "H.265 belum didukung semua tujuan LIVE; H.264 lebih kompatibel." to "H.265 is not supported by every LIVE destination; H.264 is more compatible.",
    "Bitrate di atas 8000 kbps bisa ditolak atau membebani upload." to "Bitrate above 8000 kbps may be rejected or overload the upload connection.",
    "SARAN PERANGKAT & JARINGAN" to "DEVICE & NETWORK RECOMMENDATION",
    "PAKAI REKOMENDASI" to "APPLY RECOMMENDATION",
    "Pemindaian encoder selesai. Jalankan tes jaringan untuk mendapat rekomendasi bitrate." to "Encoder scan is complete. Run the network test to get a bitrate recommendation.",
    "FLOATING MONITOR & LIVE BUBBLE" to "FLOATING MONITOR & LIVE BUBBLE",
    "Atur tampilan monitor yang muncul di atas aplikasi saat LIVE. Perubahan disimpan di HP dan diterapkan saat monitor diperbarui atau dibuka kembali." to "Configure the monitor shown over other apps during LIVE. Changes are saved on this phone and applied when the monitor is refreshed or reopened.",
    "LIVE PREVIEW • SIMULASI" to "LIVE PREVIEW • SIMULATION",
    "Komentar • @viewer: Halo bre!" to "Comment • @viewer: Hello!",
    "Gift • @viewer mengirim Rose" to "Gift • @viewer sent a Rose",
    "Follow • @viewer mengikuti" to "Follow • @viewer followed",
    "Popup event disembunyikan" to "Event popups are hidden",
    "Komentar masuk: Halo, suaranya jelas!" to "Incoming comment: Hello, audio sounds clear!",
    "Simulasi tampilan berdasarkan pengaturan. Ini bukan event LIVE sungguhan." to "Preview based on these settings. This is not a real LIVE event.",
    "Catatan: ukuran panel bisa disesuaikan langsung dari pegangan ↘. Pengaturan ini menentukan ukuran awal dan gaya tampilan." to "Panel size can also be adjusted with the ↘ handle. These settings define its initial size and appearance.",
    "Gelembung LIVE" to "LIVE bubble",
    "Ukuran dan keterlihatan ikon GEOZEN yang mengambang." to "Adjust the size and transparency of the floating LIVE bubble.",
    "Ukuran gelembung" to "Bubble size",
    "Atur besar kecil ikon LIVE." to "Set the size of the LIVE icon.",
    "Opacity saat diam" to "Idle opacity",
    "Saat tidak disentuh, gelembung meredup sesuai nilai ini." to "The bubble dims to this level when it is not being touched.",
    "Notifikasi komentar, gift & follow" to "Comment, gift & follow notifications",
    "Popup singkat yang muncul dekat gelembung saat event diterima." to "Short popups shown beside the bubble when an event arrives.",
    "Tampilkan popup event" to "Show event popups",
    "Matikan jika tidak ingin notifikasi kecil muncul di layar." to "Turn this off to hide small on-screen notifications.",
    "Popup komentar" to "Comment popup",
    "Tampilkan pemberitahuan saat komentar masuk." to "Show a notification when a comment arrives.",
    "Popup gift" to "Gift popup",
    "Tampilkan pemberitahuan saat penonton mengirim gift." to "Show a notification when a viewer sends a gift.",
    "Popup follow" to "Follow popup",
    "Tampilkan pemberitahuan saat ada follower baru." to "Show a notification when a new follower arrives.",
    "Lama tampil" to "Display duration",
    "Berapa lama popup bertahan sebelum menghilang." to "How long a popup stays visible before it disappears.",
    "Lebar popup" to "Popup width",
    "Lebar lebih besar menampilkan teks event lebih banyak." to "A wider popup shows more event text.",
    "Ukuran teks popup" to "Popup text size",
    "Besarkan teks agar komentar dan detail gift lebih mudah dibaca." to "Increase the text size to make comments and gift details easier to read.",
    "Kejelasan popup" to "Popup opacity",
    "Mengatur transparansi keseluruhan popup." to "Controls the transparency of the entire popup.",
    "Kekuatan latar popup" to "Popup background strength",
    "Latar lebih pekat membuat tulisan lebih kontras." to "A stronger background improves text contrast.",
    "Panel master LIVE" to "LIVE master panel",
    "Atur ukuran awal, transparansi, kepadatan, dan keterbacaan panel utama." to "Set the main panel's initial size, opacity, density, and readability.",
    "Lebar panel" to "Panel width",
    "Ukuran awal panel; tetap bisa diubah manual dengan pegangan sudut." to "Initial panel width; it can still be resized manually with the corner handle.",
    "Tinggi panel" to "Panel height",
    "Ukuran awal panel master." to "Initial size of the master panel.",
    "Opacity panel" to "Panel opacity",
    "Mengatur kekuatan latar panel." to "Controls panel background opacity.",
    "Ukuran teks panel" to "Panel text size",
    "Mengatur ukuran teks komentar dan informasi panel." to "Controls the size of comments and panel information.",
    "Jumlah event terlihat" to "Visible event count",
    "Jumlah baris aktivitas yang ditampilkan sekaligus." to "Number of activity rows shown at once.",
    "Tes performa & kompatibilitas" to "Performance & compatibility test",
    "Tes upload selesai. Rekomendasi memakai 65% upload sebagai cadangan." to "Upload test complete. The recommendation reserves 35% of measured upload as headroom.",
    "Gagal menerapkan level audio: " to "Failed to apply audio level: ",
    "Audio internal perangkat memerlukan Android 10 atau lebih baru." to "Device audio capture requires Android 10 or later.",
    "Mikrofon" to "Microphone",
    "Audio perangkat / game" to "Device / game audio",
    "Musik ke siaran" to "Music to stream",
    "Monitor musik di HP" to "Local music monitor",
    "Mengurangi gema mikrofon." to "Reduces microphone echo.",
    "Mengurangi suara latar mikrofon." to "Reduces microphone background noise.",
    "Server URL (rtmp:// atau rtmps://)" to "Server URL (rtmp:// or rtmps://)",
    "Stream key" to "Stream key"
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Editor(
    width: Int, height: Int, layers: List<Layer>, selected: Int, testEvent: String,
    presets: List<OverlayPreset>, activePresetIndex: Int, outputPresetIndex: Int,
    onBack: () -> Unit, onNavigate: (String) -> Unit, onImmersiveChange: (Boolean) -> Unit, onSave: () -> Unit,
    onRestore: (EditorSnapshot) -> Unit, onPreset: (Int) -> Unit, onSetOutputPreset: (Int) -> Unit, onNewPreset: (String) -> Unit,
    onRenamePreset: (Int, String) -> Unit,
    onDuplicate: (Int) -> Unit, onDeletePreset: (Int) -> Unit, onResolution: (Int, Int) -> Unit,
    onAuthorizeCapture: () -> Unit,
    onApplyTemplate: (String, List<String>) -> Unit,
    add: (String) -> Unit, select: (Int) -> Unit, move: (Int, Float, Float) -> Unit,
    toggle: (Int) -> Unit, delete: (Int) -> Unit, reorder: (Int, Int) -> Unit,
    duplicateLayer: (Int) -> Unit,
    language: String,
    onTestEvent: (String) -> Unit = {},
    captureReady: Boolean = false
) {
    val en = language == "en"
    val context = LocalContext.current
    val musicPlaybackPrefs = remember { context.getSharedPreferences("geozen_music_playback", android.content.Context.MODE_PRIVATE) }
    var liveMusicTitle by remember { mutableStateOf(musicPlaybackPrefs.getString("title", "").orEmpty()) }
    var liveMusicArtist by remember { mutableStateOf(musicPlaybackPrefs.getString("artist", "").orEmpty()) }
    var liveMusicPlaying by remember { mutableStateOf(musicPlaybackPrefs.getBoolean("playing", false)) }
    var liveMusicPositionMs by remember { mutableStateOf(musicPlaybackPrefs.getLong("position_ms", 0L)) }
    var liveMusicDurationMs by remember { mutableStateOf(musicPlaybackPrefs.getLong("duration_ms", 0L)) }
    val remoteQueuePrefs = remember(context) {
        context.getSharedPreferences("geozen_remote_queue", android.content.Context.MODE_PRIVATE)
    }
    var liveMusicQueueTitles by remember(remoteQueuePrefs) {
        mutableStateOf(readSongRequestPreviewTitles(context))
    }
    DisposableEffect(remoteQueuePrefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "snapshot") liveMusicQueueTitles = readSongRequestPreviewTitles(context)
        }
        remoteQueuePrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { remoteQueuePrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    DisposableEffect(musicPlaybackPrefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { p, _ ->
            liveMusicTitle = p.getString("title", "").orEmpty()
            liveMusicArtist = p.getString("artist", "").orEmpty()
            liveMusicPlaying = p.getBoolean("playing", false)
            liveMusicPositionMs = p.getLong("position_ms", 0L)
            liveMusicDurationMs = p.getLong("duration_ms", 0L)
        }
        musicPlaybackPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { musicPlaybackPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val liveCaptureFrame by LiveCapturePreviewBridge.frame.collectAsState()
    DisposableEffect(Unit) {
        LiveCapturePreviewBridge.registerObserver()
        onDispose { LiveCapturePreviewBridge.unregisterObserver() }
    }
    var editing by remember { mutableStateOf(false) }
    var editorTab by remember { mutableStateOf("Canvas") }
    var layerDetailText by remember(selected) { mutableStateOf(layers.firstOrNull { it.id == selected }?.detail.orEmpty()) }
    var showVerticalCenterGuide by remember { mutableStateOf(false) }
    var showHorizontalCenterGuide by remember { mutableStateOf(false) }
    var showSafeGuides by remember { mutableStateOf(false) }
    var saveStatus by remember { mutableStateOf("") }
    LaunchedEffect(saveStatus) {
        if (saveStatus.isNotBlank()) {
            val shownStatus = saveStatus
            delay(2_200L)
            if (saveStatus == shownStatus) saveStatus = ""
        }
    }
    var addDialog by remember { mutableStateOf(false) }
    var browserDialog by remember { mutableStateOf(false) }
    var browserUrl by remember { mutableStateOf("https://") }
    var browserUrlError by remember { mutableStateOf("") }
    var presetDialog by remember { mutableStateOf(false) }
    var templateDialog by remember { mutableStateOf(false) }
    var presetName by remember { mutableStateOf("") }
    var renameDialog by remember { mutableStateOf(false) }
    var renameIndex by remember { mutableIntStateOf(-1) }
    var renameText by remember { mutableStateOf("") }
    var menuIndex by remember { mutableIntStateOf(-1) }
    var layerPanelExpanded by remember { mutableStateOf(false) }
    val panelScreen = androidx.compose.ui.platform.LocalConfiguration.current
    val panelScreenHeight = panelScreen.screenHeightDp.toFloat().coerceAtLeast(480f)
    var inspectorSection by remember { mutableStateOf("Style") }
    var sizeDialog by remember { mutableStateOf(false) }
    var widthText by remember(width) { mutableStateOf(width.toString()) }
    var heightText by remember(height) { mutableStateOf(height.toString()) }
    val editorContext = androidx.compose.ui.platform.LocalContext.current
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { editorContext.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            layers.firstOrNull { it.id == selected && it.type == "Image / Logo" }?.let { it.detail = uri.toString() }
        }
    }
    val density = LocalDensity.current.density
    val undoStack = remember(activePresetIndex) { mutableStateListOf<EditorSnapshot>() }
    val redoStack = remember(activePresetIndex) { mutableStateListOf<EditorSnapshot>() }
    fun capture() = EditorSnapshot(width, height, layers.map(Layer::toSnapshot))
    fun checkpoint() {
        undoStack.add(capture())
        if (undoStack.size > 50) undoStack.removeAt(0)
        redoStack.clear()
    }
    fun inspectLayer(layer: Layer) {
        if (layer.locked) return
        if (selected != layer.id || editorTab != "Settings") checkpoint()
        select(layer.id)
        editorTab = "Settings"
        layerDetailText = layer.detail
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
    SideEffect {
        onImmersiveChange(editing)
        EditorEnglish = en
    }
    BackHandler(enabled = true) {
        if (editing) editing = false else onBack()
    }

    if (!editing) {
        Column(Modifier.fillMaxSize().padding(vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(editorText("Overlay presets", en), color = UiText, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text(editorText("Pilih preset untuk mengedit. Tahan kartu untuk opsi lainnya.", en), color = Muted, fontSize = 10.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton(onClick = { templateDialog = true }, modifier = Modifier.heightIn(min = 44.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) { Icon(Icons.Default.Apps, null, modifier = Modifier.size(17.dp)); Spacer(Modifier.width(5.dp)); Text(editorText("Library", en), fontSize = 11.sp) }
                    FilledTonalIconButton(onClick = { presetName = ""; presetDialog = true }) { Icon(Icons.Default.Add, "Create preset", modifier = Modifier.size(20.dp)) }
                }
            }
            Spacer(Modifier.height(12.dp))
            Surface(color = Panel, shape = RoundedCornerShape(13.dp), border = BorderStroke(1.dp, Muted.copy(alpha = 0.2f)), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(editorText("TOTAL PRESET", en), color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        Text(editorText("${presets.size}", en), color = UiText, fontFamily = GeozenMonoFont, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(Modifier.width(1.dp).height(28.dp).background(Muted.copy(alpha = 0.24f)))
                    Column(Modifier.weight(1f)) {
                        Text(editorText("ACTIVE", en), color = Muted, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                        Text(presets.getOrNull(activePresetIndex)?.name ?: "—", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                    Box(Modifier.width(1.dp).height(28.dp).background(Muted.copy(alpha = 0.24f)))
                    Column(Modifier.weight(1f)) {
                        Text(editorText("OUTPUT LIVE", en), color = Muted, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                        Text(presets.getOrNull(outputPresetIndex)?.name ?: "—", color = Color(0xFF80D6A2), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                presets.mapIndexed { i, preset -> i to preset }.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { (i, preset) ->
                            val isEditing = i == activePresetIndex
                            val isOutput = i == outputPresetIndex
                            val cardBorder = when {
                                isOutput -> Color(0xFF4AD991).copy(alpha = .7f)
                                isEditing -> Accent.copy(alpha = .75f)
                                else -> UiText.copy(alpha = .08f)
                            }
                            Surface(
                                color = if (isEditing) Accent.copy(alpha = 0.11f) else Panel,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(if (isEditing || isOutput) 1.5.dp else 1.dp, cardBorder),
                                modifier = Modifier.weight(1f)
                                    .testTag("preset_card_$i")
                                    .combinedClickable(onClick = { onPreset(i); editing = true }, onLongClick = { menuIndex = i })
                            ) {
                                Column(Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    BoxWithConstraints(
                                        Modifier.fillMaxWidth().height(104.dp).background(Color(0xFF0A0D14), RoundedCornerShape(10.dp)).padding(6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        val ratio = (preset.width.toFloat() / preset.height.toFloat()).coerceIn(.1f, 10f)
                                        val ph = maxHeight.coerceAtMost(maxWidth / ratio)
                                        val pw = ph * ratio
                                        Box(Modifier.width(pw).height(ph).clip(RoundedCornerShape(6.dp)).background(Color(0xFF0E141E)).border(0.75.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(6.dp)).clipToBounds()) {
                                            GeozenScenePreview(
                                                layers = preset.layers.map { it.toPreviewItem() },
                                                canvasWidthPx = preset.width,
                                                canvasHeightPx = preset.height,
                                                accentColor = Accent,
                                                captureBitmap = liveCaptureFrame,
                                                captureReady = captureReady,
                                                english = en,
                                                testEvent = testEvent,
                                                liveMusicTitle = liveMusicTitle,
                                                liveMusicArtist = liveMusicArtist,
                                                liveMusicPlaying = liveMusicPlaying,
                                                liveMusicPositionMs = liveMusicPositionMs,
                                                liveMusicDurationMs = liveMusicDurationMs,
                                                liveMusicQueueTitles = liveMusicQueueTitles,
                                                compact = true,
                                                showEmptyLabel = true
                                            )
                                        }
                                    }
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(preset.name, color = UiText, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    }
                                    Text(editorText("${preset.width}×${preset.height} · ${preset.layers.size} layer", en), color = Muted, fontFamily = GeozenMonoFont, fontSize = 8.5.sp, maxLines = 1)
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        if (isEditing) Surface(color = Accent.copy(alpha = .16f), shape = RoundedCornerShape(6.dp)) {
                                            Text(editorText("EDIT", en), color = Accent, fontSize = 7.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
                                        }
                                        if (isOutput) Surface(color = Color(0xFF4AD991).copy(alpha = .18f), shape = RoundedCornerShape(6.dp)) {
                                            Text(editorText("LIVE OUT", en), color = Color(0xFF4AD991), fontSize = 7.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = { onSetOutputPreset(i) },
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 38.dp).testTag("set_output_preset_$i"),
                                        shape = RoundedCornerShape(9.dp),
                                        border = BorderStroke(1.dp, if (isOutput) Color(0xFF4AD991).copy(alpha = .6f) else Accent.copy(alpha = .4f)),
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            if (isOutput) editorText("OUTPUT AKTIF", en) else editorText("PAKAI LIVE", en),
                                            color = if (isOutput) Color(0xFF4AD991) else Accent,
                                            fontSize = 8.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            // Uses the shared application navigation bar from Scaffold.
        }
    } else {
        val selectedLayerOnCanvas = layers.firstOrNull { it.id == selected }
        var dockHeightDp by remember(panelScreenHeight) {
            mutableFloatStateOf((panelScreenHeight * 0.42f).coerceIn(230f, 380f))
        }
        val maxDockHeightDp = (panelScreenHeight * 0.68f).coerceIn(300f, 560f)
        val canvasBottomInset by androidx.compose.animation.core.animateDpAsState(
            targetValue = if (editorTab != "Canvas") (dockHeightDp + 76f).dp else 82.dp,
            animationSpec = androidx.compose.animation.core.tween(240),
            label = "canvasBottomInset"
        )
        val canvasTopInset = if (selectedLayerOnCanvas != null && editorTab == "Canvas") 122.dp else 72.dp
        Box(Modifier.fillMaxSize().background(Color(0xFF06090F))) {
            BoxWithConstraints(
                Modifier
                    .fillMaxSize()
                    .padding(top = canvasTopInset, bottom = canvasBottomInset, start = 10.dp, end = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                val availableHeight = maxHeight.coerceAtLeast(100.dp)
                val availableWidth = maxWidth.coerceAtLeast(100.dp)
                val outputRatio = width.toFloat() / height.toFloat().coerceAtLeast(1f)
                val canvasWidth = if (availableWidth.value / availableHeight.value.coerceAtLeast(1f) > outputRatio) availableHeight * outputRatio else availableWidth
                val canvasHeight = canvasWidth / outputRatio
                val ch = canvasHeight
                val cw = canvasWidth
                Box(
                    Modifier
                        .width(cw)
                        .height(ch)
                        .background(Color(0xFF121A26), RoundedCornerShape(10.dp))
                        .border(1.2.dp, Accent.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                        .clipToBounds()
                ) {
                    (layers.filter { it.type == "Screen Capture" || it.type == "Game Capture" } +
                        layers.filterNot { it.type == "Screen Capture" || it.type == "Game Capture" })
                        .forEach { layer -> if (layer.visible || layer.type == "Screen Capture" || layer.type == "Game Capture") {
                        val isCaptureSource = layer.type == "Screen Capture" || layer.type == "Game Capture"
                        val isCanvasBase = false
                        val visualScale = layer.scale.coerceIn(0.1f, 4f)
                        val visualWidth = (layer.width * visualScale).coerceAtLeast(0.005f)
                        val visualHeight = (layer.height * visualScale).coerceAtLeast(0.005f)
                        val visualX = layer.x.coerceIn(0f, (1f - visualWidth).coerceAtLeast(0f))
                        val visualY = layer.y.coerceIn(0f, (1f - visualHeight).coerceAtLeast(0f))
                        val layerShape = when {
                            layer.type == "Image / Logo" || layer.type == "Shape / Panel" -> RoundedCornerShape(layer.cornerRadius.coerceIn(0f, 64f).dp)
                            else -> RoundedCornerShape(5.dp)
                        }
                        Surface(
                            color = Color.Transparent,
                            shape = layerShape,
                            modifier = Modifier
                                .then(if (isCanvasBase) Modifier.fillMaxSize() else Modifier.offset(x = (visualX * cw.value).dp, y = (visualY * ch.value).dp)
                                    .width((cw.value * visualWidth).dp).height((ch.value * visualHeight).dp))
                                .clickable { if (!layer.locked) inspectLayer(layer) }
                                // Observe taps in the Initial pass so embedded WebViews and
                                // AndroidViews cannot swallow canvas selection gestures.
                                .pointerInput(layer.id, layer.locked) {
                                    if (!layer.locked) {
                                        val touchSlop = viewConfiguration.touchSlop
                                        awaitPointerEventScope {
                                            while (true) {
                                                val downEvent = awaitPointerEvent(PointerEventPass.Initial)
                                                val down = downEvent.changes.firstOrNull { it.pressed && !it.previousPressed } ?: continue
                                                var moved = false
                                                while (true) {
                                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                    if ((change.position - down.position).getDistance() > touchSlop) moved = true
                                                    if (!change.pressed) {
                                                        if (!moved) inspectLayer(layer)
                                                        break
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                .pointerInput(layer.id, cw, ch, layer.locked) {
                                    if (!layer.locked && !isCanvasBase) {
                                        var originX = layer.x
                                        var originY = layer.y
                                        var totalDx = 0f
                                        var totalDy = 0f
                                        var releaseCenterSnapX = false
                                        var releaseCenterSnapY = false
                                        detectDragGestures(
                                            onDragStart = {
                                                checkpoint()
                                                originX = layer.x
                                                originY = layer.y
                                                totalDx = 0f
                                                totalDy = 0f
                                                val activeScale = layer.scale.coerceIn(0.1f, 4f)
                                                releaseCenterSnapX = kotlin.math.abs(originX + layer.width * activeScale / 2f - .5f) < .01f
                                                releaseCenterSnapY = kotlin.math.abs(originY + layer.height * activeScale / 2f - .5f) < .01f
                                            },
                                            onDragEnd = { showVerticalCenterGuide = false; showHorizontalCenterGuide = false },
                                            onDragCancel = { showVerticalCenterGuide = false; showHorizontalCenterGuide = false }
                                        ) { change, drag ->
                                            change.consume()
                                            totalDx += drag.x / density / cw.value
                                            totalDy += drag.y / density / ch.value
                                            val requestedX = originX + totalDx
                                            val requestedY = originY + totalDy
                                            val activeScale = layer.scale.coerceIn(0.1f, 4f)
                                            val visibleWidth = layer.width * activeScale
                                            val visibleHeight = layer.height * activeScale
                                            val requestedCenterX = requestedX + visibleWidth / 2f
                                            val requestedCenterY = requestedY + visibleHeight / 2f
                                            if (releaseCenterSnapX && kotlin.math.abs(requestedCenterX - .5f) > .006f) releaseCenterSnapX = false
                                            if (releaseCenterSnapY && kotlin.math.abs(requestedCenterY - .5f) > .006f) releaseCenterSnapY = false
                                            val snapX = !releaseCenterSnapX && kotlin.math.abs(requestedCenterX - .5f) < .01f
                                            val snapY = !releaseCenterSnapY && kotlin.math.abs(requestedCenterY - .5f) < .01f
                                            val targetX = ((1f - visibleWidth) / 2f).coerceAtLeast(0f)
                                            val targetY = ((1f - visibleHeight) / 2f).coerceAtLeast(0f)
                                            val maxX = (1f - visibleWidth).coerceAtLeast(0f)
                                            val maxY = (1f - visibleHeight).coerceAtLeast(0f)
                                            val finalX = (if (snapX) targetX else requestedX).coerceIn(0f, maxX)
                                            val finalY = (if (snapY) targetY else requestedY).coerceIn(0f, maxY)
                                            showVerticalCenterGuide = snapX
                                            showHorizontalCenterGuide = snapY
                                            move(layer.id, finalX - layer.x, finalY - layer.y)
                                        }
                                    }
                                }
                                .graphicsLayer { rotationZ = layer.rotation; alpha = layer.opacity }
                                .then(if (!isCanvasBase && selected == layer.id) Modifier.border(1.dp, Accent, layerShape) else Modifier)
                                .then(if (layer.type in listOf("Image / Logo", "Shape / Panel") && layer.borderWidth > 0f) Modifier.border(
                                    layer.borderWidth.coerceIn(0f, 12f).dp,
                                    runCatching { Color(android.graphics.Color.parseColor(layer.borderColor)) }.getOrDefault(Accent),
                                    layerShape
                                ) else Modifier)
                                
                                
                        ) {
                            Box(Modifier.fillMaxSize()) {
                            when (layer.type) {
                                "Browser Source" -> if (isValidHttpsSourceUrl(layer.detail)) AndroidView(
                                    factory = { ctx ->
                                        val requestedUrl = layer.detail.trim()
                                        WebView(ctx).apply {
                                            setBackgroundColor(android.graphics.Color.TRANSPARENT)
                                            overScrollMode = android.view.View.OVER_SCROLL_NEVER
                                            settings.javaScriptEnabled = true
                                            settings.domStorageEnabled = true
                                            tag = BrowserPreviewState(
                                                requestedUrl,
                                                layer.browserReloadToken,
                                                layer.webTransparentBackground
                                            )
                                            webViewClient = object : android.webkit.WebViewClient() {
                                                override fun onPageFinished(view: WebView, url: String?) {
                                                    setWebSourceTransparentBackground(view, layer.webTransparentBackground)
                                                }
                                            }
                                            loadUrl(requestedUrl)
                                        }
                                    },
                                    update = { view ->
                                        val requestedUrl = layer.detail.trim()
                                        val request = BrowserPreviewState(
                                            requestedUrl,
                                            layer.browserReloadToken,
                                            layer.webTransparentBackground
                                        )
                                        val previous = view.tag as? BrowserPreviewState
                                        when {
                                            previous?.url != request.url -> {
                                                view.tag = request
                                                view.loadUrl(request.url)
                                            }
                                            previous?.reloadToken != request.reloadToken -> {
                                                view.tag = request
                                                view.reload()
                                            }
                                            previous?.transparentBackground != request.transparentBackground -> {
                                                view.tag = request
                                                setWebSourceTransparentBackground(view, request.transparentBackground)
                                            }
                                            else -> {
                                                view.tag = request
                                            }
                                        }
                                    }, modifier = Modifier.fillMaxSize()
                                ) else SourcePlaceholder("BROWSER SOURCE", "Masukkan URL HTTPS di pengaturan.")
                                "Running Text" -> RunningTextPreview(
                                    layer.detail.lineSequence().map { it.trim() }.filter { it.isNotBlank() }
                                        .joinToString(layer.marqueeSeparator.ifBlank { " • " })
                                        .ifBlank { "LIVE • RUNNING TEXT" },
                                    layer.textSize, layer.textColor, layer.scrollSpeed, layer.scrollDirection,
                                    layer.textBold, layer.fontFamily, layer.textOutline, layer.textShadow
                                )
                                "Text" -> BoxWithConstraints(Modifier.fillMaxSize().clipToBounds(), contentAlignment = Alignment.Center) {
                                    val content = layer.detail.ifBlank { "Your text" }
                                    val configuredSize = layer.textSize.coerceIn(8f, 96f)
                                    val previewShadow = when {
                                        layer.textOutline -> androidx.compose.ui.graphics.Shadow(
                                            Color.Black, androidx.compose.ui.geometry.Offset.Zero, with(LocalDensity.current) { 1.dp.toPx() }
                                        )
                                        layer.textShadow -> androidx.compose.ui.graphics.Shadow(
                                            Color.Black, androidx.compose.ui.geometry.Offset(1f, 1f), with(LocalDensity.current) { 3.dp.toPx() }
                                        )
                                        else -> null
                                    }
                                    Text(
                                        content,
                                        color = runCatching { Color(android.graphics.Color.parseColor(layer.textColor)) }.getOrDefault(Color.White),
                                        fontSize = configuredSize.sp,
                                        style = androidx.compose.ui.text.TextStyle(shadow = previewShadow),
                                        fontWeight = if (layer.textBold) FontWeight.Bold else FontWeight.Normal,
                                        fontFamily = when (layer.fontFamily) { "Serif" -> androidx.compose.ui.text.font.FontFamily.Serif; "Monospace" -> androidx.compose.ui.text.font.FontFamily.Monospace; "Sans Serif" -> androidx.compose.ui.text.font.FontFamily.SansSerif; else -> androidx.compose.ui.text.font.FontFamily.Default },
                                        textAlign = when (layer.textAlignment) { "Tengah" -> androidx.compose.ui.text.style.TextAlign.Center; "Kanan" -> androidx.compose.ui.text.style.TextAlign.End; else -> androidx.compose.ui.text.style.TextAlign.Start },
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 5.dp),
                                        maxLines = (maxHeight.value / (configuredSize * 1.25f)).toInt().coerceIn(1, 8),
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                    )
                                }
                                "LIVE Alert" -> LiveAlertPreview(layer, testEvent)
                                "Music Widget", "Song Request" -> BoxWithConstraints(Modifier.fillMaxSize()) {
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
                                    cornerRadiusDp = layer.musicCornerRadius,
                                    isPlaying = liveMusicPlaying,
                                    positionMs = if (liveMusicDurationMs > 0L) liveMusicPositionMs else 84_000L,
                                    durationMs = if (liveMusicDurationMs > 0L) liveMusicDurationMs else 225_000L,
                                    queueTitles = liveMusicQueueTitles,
                                    showQueuePreview = layer.type == "Song Request",
                                    english = en,
                                    adaptiveCompact = maxHeight < 64.dp || maxWidth < 140.dp
                                    )
                                }
                                "Camera" -> SourcePlaceholder(
                                    "CAMERA • " + if (layer.detail.equals("back", true) || layer.detail.equals("rear", true)) "REAR" else "FRONT",
                                    "Preview kamera aktif pada output saat izin kamera tersedia."
                                )
                                "Screen Capture", "Game Capture" -> {
                                    GeozenCapturePreview(
                                        english = en,
                                        showPreview = layer.showCapturePreview,
                                        captureBitmap = liveCaptureFrame,
                                        captureReady = captureReady,
                                        fit = layer.imageFit.equals("Fit", true)
                                    )
                                }
                                "Image / Logo" -> if (layer.detail.startsWith("content://")) AndroidView(
                                    factory = { ctx ->
                                        OverlayImageView(ctx).apply {
                                            load(android.net.Uri.parse(layer.detail))
                                            scaleType = when (layer.imageFit) {
                                                "Fill", "Crop" -> android.widget.ImageView.ScaleType.CENTER_CROP
                                                else -> android.widget.ImageView.ScaleType.FIT_CENTER
                                            }
                                        }
                                    },
                                    update = { view ->
                                        view.load(android.net.Uri.parse(layer.detail))
                                        applyChromaKeyEffect(view, layer.chromaKeyEnabled, layer.chromaKeyColor, layer.chromaKeyThreshold, layer.chromaKeySoftness)
                                        view.scaleType = when (layer.imageFit) {
                                            "Fill", "Crop" -> android.widget.ImageView.ScaleType.CENTER_CROP
                                            else -> android.widget.ImageView.ScaleType.FIT_CENTER
                                        }
                                    },
                                    modifier = Modifier.fillMaxSize()
                                ) else SourcePlaceholder("IMAGE / LOGO", "Pilih gambar dari galeri melalui pengaturan.")
                                "Shape / Panel" -> {
                                    val start = runCatching { Color(android.graphics.Color.parseColor(layer.backgroundColor)) }.getOrDefault(Color(0xFF101827))
                                    val end = if (layer.imageFit == "Gradient") runCatching { Color(android.graphics.Color.parseColor(layer.gradientEndColor)) }.getOrDefault(start) else start
                                    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(start, end)), layerShape))
                                }
                                else -> SourcePlaceholder(layer.type.uppercase(), layer.title)
                            }
                            if (selected == layer.id && !layer.locked && !isCanvasBase) {
                                // Four corner grips keep resize usable on touch screens.
                                fun resizeGripModifier(horizontal: Int, vertical: Int): Modifier =
                                    Modifier
                                        .padding(1.dp)
                                        .size(22.dp)
                                        .background(Color.White, CircleShape)
                                        .border(2.2.dp, Accent, CircleShape)
                                        .pointerInput(layer.id, cw, ch, horizontal, vertical) {
                                            detectDragGestures(onDragStart = { checkpoint() }) { change, drag ->
                                                change.consume()
                                                val activeScale = layer.scale.coerceIn(0.1f, 4f)
                                                val dx = drag.x / density / cw.value / activeScale
                                                val dy = drag.y / density / ch.value / activeScale
                                                val minWidth = .05f
                                                val minHeight = .03f
                                                if (horizontal > 0) {
                                                    layer.width = (layer.width + dx).coerceIn(minWidth, ((1f - layer.x) / activeScale).coerceAtLeast(minWidth))
                                                } else if (horizontal < 0) {
                                                    val visibleRight = layer.x + layer.width * activeScale
                                                    val nextWidth = (layer.width - dx).coerceIn(minWidth, (visibleRight / activeScale).coerceAtLeast(minWidth))
                                                    layer.x = (visibleRight - nextWidth * activeScale).coerceAtLeast(0f)
                                                    layer.width = nextWidth
                                                }
                                                if (vertical > 0) {
                                                    layer.height = (layer.height + dy).coerceIn(minHeight, ((1f - layer.y) / activeScale).coerceAtLeast(minHeight))
                                                } else if (vertical < 0) {
                                                    val visibleBottom = layer.y + layer.height * activeScale
                                                    val nextHeight = (layer.height - dy).coerceIn(minHeight, (visibleBottom / activeScale).coerceAtLeast(minHeight))
                                                    layer.y = (visibleBottom - nextHeight * activeScale).coerceAtLeast(0f)
                                                    layer.height = nextHeight
                                                }
                                            }
                                        }
                                Box(Modifier.align(Alignment.TopStart).then(resizeGripModifier(-1, -1)))
                                Box(Modifier.align(Alignment.TopEnd).then(resizeGripModifier(1, -1)))
                                Box(Modifier.align(Alignment.BottomStart).then(resizeGripModifier(-1, 1)))
                                Box(Modifier.align(Alignment.BottomEnd).then(resizeGripModifier(1, 1)))
                            }
                            }
                        }
                    } }
                    if (showSafeGuides) {
                        Canvas(Modifier.fillMaxSize()) {
                            val insetX = size.width * .05f
                            val insetY = size.height * .05f
                            val stroke = 1.dp.toPx()
                            val guideColor = Accent.copy(alpha = .48f)
                            drawRect(
                                color = guideColor,
                                topLeft = Offset(insetX, insetY),
                                size = Size(size.width - insetX * 2f, size.height - insetY * 2f),
                                style = Stroke(stroke)
                            )
                            for (division in 1..2) {
                                val fraction = division / 3f
                                drawLine(guideColor, Offset(size.width * fraction, 0f), Offset(size.width * fraction, size.height), stroke)
                                drawLine(guideColor, Offset(0f, size.height * fraction), Offset(size.width, size.height * fraction), stroke)
                            }
                        }
                    }
                    if (showVerticalCenterGuide) Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().width(1.dp).background(Color(0xFFFFC857)))
                    if (showHorizontalCenterGuide) Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(1.dp).background(Color(0xFFFFC857)))
                    if (layers.isEmpty()) Text(editorText("Tap + to add overlay elements", en), color = Muted, fontSize = 10.sp, modifier = Modifier.align(Alignment.Center))
                }
            }

            Column(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
                StudioEditorTopBar(
                    presetName = presets.getOrNull(activePresetIndex)?.name ?: "Overlay",
                    width = width,
                    height = height,
                    canUndo = undoStack.isNotEmpty(),
                    canRedo = redoStack.isNotEmpty(),
                    showSafeGuides = showSafeGuides,
                    panelColor = Panel,
                    textColor = UiText,
                    mutedColor = Muted,
                    accentColor = Accent,
                    onBack = { editing = false },
                    onOpenSize = { widthText = width.toString(); heightText = height.toString(); sizeDialog = true },
                    onUndo = { undoEdit() },
                    onRedo = { redoEdit() },
                    onToggleGrid = { showSafeGuides = !showSafeGuides },
                    onSave = { onSave(); saveStatus = if (en) "Preset saved to device." else "Preset tersimpan di perangkat." }
                )
                if (selectedLayerOnCanvas != null && editorTab == "Canvas") {
                    val isCap = selectedLayerOnCanvas.type == "Screen Capture" || selectedLayerOnCanvas.type == "Game Capture"
                    Spacer(Modifier.height(6.dp))
                    StudioSelectedQuickBar(
                        layerType = selectedLayerOnCanvas.type,
                        xPercent = (selectedLayerOnCanvas.x * 100f).toInt(),
                        yPercent = (selectedLayerOnCanvas.y * 100f).toInt(),
                        isLocked = selectedLayerOnCanvas.locked,
                        isCapture = isCap,
                        panelColor = Panel,
                        textColor = UiText,
                        mutedColor = Muted,
                        accentColor = Accent,
                        onCenter = {
                            checkpoint()
                            selectedLayerOnCanvas.x = ((1f - selectedLayerOnCanvas.width) / 2f).coerceAtLeast(0f)
                            selectedLayerOnCanvas.y = ((1f - selectedLayerOnCanvas.height) / 2f).coerceAtLeast(0f)
                        },
                        onSettings = { editorTab = "Settings"; layerDetailText = selectedLayerOnCanvas.detail },
                        onDuplicate = { checkpoint(); duplicateLayer(selectedLayerOnCanvas.id) },
                        onToggleLock = { checkpoint(); selectedLayerOnCanvas.locked = !selectedLayerOnCanvas.locked },
                        onDelete = { checkpoint(); delete(selectedLayerOnCanvas.id) }
                    )
                }
            }

            // Rebuilt Docked Studio Drawer (keeps live canvas clearly visible above)
            if (editorTab != "Canvas") {
                Surface(
                    color = Panel.copy(alpha = 0.985f),
                    shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                    border = BorderStroke(1.dp, Accent.copy(alpha = 0.28f)),
                    shadowElevation = 20.dp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(bottom = 72.dp)
                        .height(dockHeightDp.dp)
                ) {
                    Column(Modifier.fillMaxSize()) {
                        StudioDockHeader(
                            mode = editorTab,
                            expanded = layerPanelExpanded,
                            layerCount = layers.size,
                            english = en,
                            textColor = UiText,
                            mutedColor = Muted,
                            accentColor = Accent,
                            onSwitchMode = { editorTab = it },
                            onToggleExpand = {
                                layerPanelExpanded = !layerPanelExpanded
                                dockHeightDp = if (layerPanelExpanded) {
                                    (panelScreenHeight * 0.62f).coerceIn(280f, maxDockHeightDp)
                                } else {
                                    (panelScreenHeight * 0.42f).coerceIn(230f, 380f)
                                }
                            },
                            onDragResize = { dragAmountPx ->
                                dockHeightDp = (dockHeightDp - dragAmountPx / density)
                                    .coerceIn(220f, maxDockHeightDp)
                                layerPanelExpanded = dockHeightDp >= panelScreenHeight * 0.54f
                            },
                            onClose = { editorTab = "Canvas" }
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            if (editorTab == "Layers") {
                                if (layers.isEmpty()) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, UiText.copy(alpha = 0.08f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(20.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(Icons.Default.Layers, null, tint = Accent, modifier = Modifier.size(28.dp))
                                            Text(
                                                if (en) "No overlay layers yet" else "Belum ada elemen overlay",
                                                color = UiText,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                if (en) "Tap + Add to place alerts, music, text, camera, or panels." else "Ketuk + Tambah untuk memasang alert, musik, teks, kamera, atau panel.",
                                                color = Muted,
                                                fontSize = 9.5.sp
                                            )
                                        }
                                    }
                                } else {
                                    layers.forEachIndexed { i, layer ->
                                        val isSelected = selected == layer.id
                                        val isCaptureSource = layer.type == "Screen Capture" || layer.type == "Game Capture"
                                        val typeColor = studioAccentForType(layer.type, Accent)
                                        val canMoveUp = !isCaptureSource && (0 until i).any {
                                            layers[it].type !in listOf("Screen Capture", "Game Capture")
                                        }
                                        val canMoveDown = !isCaptureSource && (i + 1 until layers.size).any {
                                            layers[it].type !in listOf("Screen Capture", "Game Capture")
                                        }
                                        val liveSummary = when (layer.type) {
                                            "Music Widget", "Song Request" -> "${layer.musicStyle} · ${layer.musicAccentColor}"
                                            "LIVE Alert" -> {
                                                val count = listOf(
                                                    layer.eventGift, layer.eventFollow, layer.eventLike, layer.eventShare,
                                                    layer.eventComment, layer.eventJoin, layer.eventGiftCombo, layer.eventSubscribe,
                                                    layer.eventQuestion, layer.eventEmote, layer.eventGoal, layer.eventBattle, layer.eventFanClub
                                                ).count { it }
                                                if (en) "$count active events" else "$count event aktif"
                                            }
                                            "Text", "Running Text" -> layer.detail.ifBlank { layer.title }
                                            "Camera" -> if (layer.detail.equals("back", true) || layer.detail.equals("rear", true)) (if (en) "Rear lens" else "Kamera belakang") else (if (en) "Front lens" else "Kamera depan")
                                            "Browser Source" -> android.net.Uri.parse(layer.detail.ifBlank { "" }).host ?: (if (en) "URL not set" else "URL belum diatur")
                                            "Shape / Panel" -> "${layer.imageFit} · ${layer.cornerRadius.toInt()}dp"
                                            "Image / Logo" -> if (layer.detail.startsWith("content://")) "${layer.imageFit} · Gallery" else (if (en) "No image" else "Belum ada gambar")
                                            else -> "16:9 MediaProjection"
                                        }
                                        Surface(
                                            color = if (isSelected) typeColor.copy(alpha = 0.13f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                                            shape = RoundedCornerShape(14.dp),
                                            border = BorderStroke(
                                                if (isSelected) 1.4.dp else 1.dp,
                                                if (isSelected) typeColor.copy(alpha = 0.75f) else UiText.copy(alpha = 0.07f)
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable { inspectLayer(layer) }
                                        ) {
                                            Column(Modifier.padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 4.dp)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Box(
                                                        Modifier
                                                            .size(34.dp)
                                                            .clip(RoundedCornerShape(10.dp))
                                                            .background(typeColor.copy(alpha = 0.20f)),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Icon(studioIconForType(layer.type), null, tint = typeColor, modifier = Modifier.size(18.dp))
                                                    }
                                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                            Text(
                                                                if (layer.type == "Browser Source") "Web Source" else layer.type,
                                                                color = UiText,
                                                                fontSize = 11.5.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                maxLines = 1
                                                            )
                                                            Surface(color = UiText.copy(alpha = 0.08f), shape = RoundedCornerShape(5.dp)) {
                                                                Text(
                                                                    "#${i + 1}",
                                                                    fontFamily = GeozenMonoFont,
                                                                    color = Muted,
                                                                    fontSize = 8.sp,
                                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                                )
                                                            }
                                                            if (isCaptureSource) {
                                                                Surface(color = Color(0xFF25F4EE).copy(alpha = 0.16f), shape = RoundedCornerShape(5.dp)) {
                                                                    Text("LIVE", color = Color(0xFF25F4EE), fontSize = 7.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
                                                                }
                                                            }
                                                            if (layer.locked) {
                                                                Surface(color = Accent.copy(alpha = 0.16f), shape = RoundedCornerShape(5.dp)) {
                                                                    Text(if (en) "LOCK" else "KUNCI", color = Accent, fontSize = 7.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
                                                                }
                                                            }
                                                            if (!layer.visible && !isCaptureSource) {
                                                                Surface(color = Muted.copy(alpha = 0.2f), shape = RoundedCornerShape(5.dp)) {
                                                                    Text(if (en) "HIDDEN" else "SEMBUNYI", color = Muted, fontSize = 7.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
                                                                }
                                                            }
                                                        }
                                                        Text(
                                                            liveSummary,
                                                            color = Muted,
                                                            fontSize = 9.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    IconButton(onClick = { checkpoint(); reorder(layer.id, -1) }, enabled = canMoveUp && !layer.locked) {
                                                        Icon(Icons.Default.KeyboardArrowUp, "Naik", tint = if (canMoveUp && !layer.locked) UiText else Muted.copy(alpha = 0.30f), modifier = Modifier.size(18.dp))
                                                    }
                                                    IconButton(onClick = { checkpoint(); reorder(layer.id, 1) }, enabled = canMoveDown && !layer.locked) {
                                                        Icon(Icons.Default.KeyboardArrowDown, "Turun", tint = if (canMoveDown && !layer.locked) UiText else Muted.copy(alpha = 0.30f), modifier = Modifier.size(18.dp))
                                                    }
                                                    IconButton(onClick = { checkpoint(); toggle(layer.id) }, enabled = !isCaptureSource && !layer.locked) {
                                                        Icon(if (layer.visible || isCaptureSource) Icons.Default.Visibility else Icons.Default.VisibilityOff, "Tampil", tint = if (layer.visible || isCaptureSource) typeColor else Muted, modifier = Modifier.size(17.dp))
                                                    }
                                                    IconButton(onClick = { checkpoint(); layer.locked = !layer.locked }) {
                                                        Icon(if (layer.locked) Icons.Default.Lock else Icons.Default.LockOpen, "Kunci", tint = if (layer.locked) Accent else Muted, modifier = Modifier.size(16.dp))
                                                    }
                                                    IconButton(onClick = { checkpoint(); duplicateLayer(layer.id) }, enabled = !layer.locked && !isCaptureSource) {
                                                        Icon(Icons.Default.ContentCopy, "Duplikat", tint = if (!layer.locked && !isCaptureSource) UiText else Muted.copy(alpha = 0.30f), modifier = Modifier.size(15.dp))
                                                    }
                                                    IconButton(onClick = { checkpoint(); delete(layer.id) }, enabled = !layer.locked && !isCaptureSource) {
                                                        Icon(Icons.Default.Delete, "Hapus", tint = if (!layer.locked && !isCaptureSource) Color(0xFFFF6B73) else Muted.copy(alpha = 0.30f), modifier = Modifier.size(17.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                // Rebuilt Element Inspector with smart element-specific tabs (zero dead tabs!)
                                val item = layers.firstOrNull { it.id == selected }
                                val isCaptureLayer = item?.type == "Screen Capture" || item?.type == "Game Capture"
                                if (item == null) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(20.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(Icons.Default.Tune, null, tint = Accent, modifier = Modifier.size(26.dp))
                                            Text(
                                                if (en) "Select an element to customize" else "Pilih elemen untuk diatur",
                                                color = UiText,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                if (en) "Tap any element on canvas or open the Layers tab." else "Ketuk elemen di canvas atau pilih lewat tab Layer.",
                                                color = Muted,
                                                fontSize = 9.5.sp
                                            )
                                        }
                                    }
                                } else {
                                    val typeColor = studioAccentForType(item.type, Accent)
                                    // Smart tabs per element type
                                    val inspectorTabs: List<Pair<String, String>> = when (item.type) {
                                        "LIVE Alert" -> listOf(
                                            "Trigger" to (if (en) "Events" else "Event"),
                                            "Style" to (if (en) "Motion & Test" else "Animasi & Uji"),
                                            "Properties" to (if (en) "Position" else "Posisi")
                                        )
                                        "Music Widget", "Song Request" -> listOf(
                                            "Style" to (if (en) "Design (15)" else "Desain (15)"),
                                            "Elements" to (if (en) "Elements" else "Elemen"),
                                            "Properties" to (if (en) "Position" else "Posisi")
                                        )
                                        else -> listOf(
                                            "Style" to (if (en) "Customize" else "Kustomisasi"),
                                            "Properties" to (if (en) "Position" else "Posisi")
                                        )
                                    }
                                    val activeSection = if (inspectorTabs.any { it.first == inspectorSection }) inspectorSection else inspectorTabs.first().first

                                    // Compact Element Identity Banner + Quick Actions
                                    Surface(
                                        color = typeColor.copy(alpha = 0.12f),
                                        shape = RoundedCornerShape(13.dp),
                                        border = BorderStroke(1.dp, typeColor.copy(alpha = 0.35f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Box(
                                                Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(typeColor.copy(alpha = 0.22f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(studioIconForType(item.type), null, tint = typeColor, modifier = Modifier.size(16.dp))
                                            }
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    (if (item.type == "Browser Source") "Web Source" else item.type).uppercase(),
                                                    fontFamily = GeozenMonoFont,
                                                    color = typeColor,
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    if (item.locked) (if (en) "Locked" else "Terkunci") else (if (item.visible || isCaptureLayer) (if (en) "Visible on LIVE" else "Tampil di LIVE") else (if (en) "Hidden" else "Disembunyikan")),
                                                    color = Muted,
                                                    fontSize = 8.5.sp
                                                )
                                            }
                                            IconButton(onClick = { checkpoint(); item.locked = !item.locked }) {
                                                Icon(if (item.locked) Icons.Default.Lock else Icons.Default.LockOpen, "Kunci", tint = if (item.locked) Accent else UiText, modifier = Modifier.size(17.dp))
                                            }
                                            if (!isCaptureLayer) {
                                                IconButton(onClick = { checkpoint(); toggle(item.id) }, enabled = !item.locked) {
                                                    Icon(if (item.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff, "Tampil", tint = if (item.visible) typeColor else Muted, modifier = Modifier.size(17.dp))
                                                }
                                                IconButton(onClick = { checkpoint(); duplicateLayer(item.id) }, enabled = !item.locked) {
                                                    Icon(Icons.Default.ContentCopy, "Duplikat", tint = if (!item.locked) UiText else Muted.copy(alpha = 0.35f), modifier = Modifier.size(16.dp))
                                                }
                                                IconButton(onClick = { checkpoint(); delete(item.id) }, enabled = !item.locked) {
                                                    Icon(Icons.Default.Delete, "Hapus", tint = if (!item.locked) Color(0xFFFF6B73) else Muted.copy(alpha = 0.35f), modifier = Modifier.size(17.dp))
                                                }
                                            }
                                        }
                                    }

                                    // Smart category tab strip
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        inspectorTabs.forEach { (id, label) ->
                                            val sel = activeSection == id
                                            Surface(
                                                color = if (sel) typeColor.copy(alpha = 0.18f) else UiText.copy(alpha = 0.05f),
                                                shape = RoundedCornerShape(10.dp),
                                                border = BorderStroke(1.dp, if (sel) typeColor.copy(alpha = 0.65f) else UiText.copy(alpha = 0.08f)),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 38.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .clickable { inspectorSection = id }
                                            ) {
                                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp, vertical = 7.dp)) {
                                                    Text(label, color = if (sel) typeColor else Muted, fontSize = 9.5.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
                                                }
                                            }
                                        }
                                    }

                                    if (item.locked && !isCaptureLayer) {
                                        Surface(
                                            color = Accent.copy(alpha = 0.14f),
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(1.dp, Accent.copy(alpha = 0.38f)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                Modifier.padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Icon(Icons.Default.Lock, null, tint = Accent)
                                                Text(
                                                    if (en) "Unlock this layer to edit its settings." else "Buka kunci untuk mengubah pengaturan elemen ini.",
                                                    color = UiText,
                                                    fontSize = 10.sp,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                OutlinedButton(onClick = { checkpoint(); item.locked = false }) {
                                                    Text(if (en) "Unlock" else "Buka", fontSize = 10.sp)
                                                }
                                            }
                                        }
                                    } else {
                                        when {
                                            activeSection == "Properties" -> {
                                                if (isCaptureLayer) {
                                                    val captureAspectFactor = width.toFloat().coerceAtLeast(1f) / height.toFloat().coerceAtLeast(1f) / (16f / 9f)
                                                    val captureMaxWidth = minOf(.96f, .92f / captureAspectFactor).coerceIn(.08f, 1f)
                                                    StudioInspectorCard(
                                                        title = if (en) "16:9 Capture Frame" else "Bingkai Capture 16:9",
                                                        subtitle = if (en) "Move & resize without distorting aspect ratio." else "Geser & ubah ukuran tanpa merusak rasio 16:9.",
                                                        accentColor = typeColor, panelColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                                        textColor = UiText, mutedColor = Muted, icon = Icons.Default.ScreenShare
                                                    ) {
                                                        StudioSnapPositionGrid(UiText, Muted, typeColor) { hx, vy ->
                                                            checkpoint()
                                                            item.x = ((1f - item.width) * hx).coerceIn(0f, (1f - item.width).coerceAtLeast(0f))
                                                            item.y = ((1f - item.height) * vy).coerceIn(0f, (1f - item.height).coerceAtLeast(0f))
                                                        }
                                                        StudioCompactSlider(if (en) "Frame width" else "Lebar bingkai", item.width, .08f, captureMaxWidth, "%", UiText, Muted, typeColor) { nextW ->
                                                            item.width = nextW
                                                            item.height = (nextW * captureAspectFactor).coerceIn(.04f, .92f)
                                                            item.x = item.x.coerceAtMost((1f - item.width).coerceAtLeast(0f))
                                                            item.y = item.y.coerceAtMost((1f - item.height).coerceAtLeast(0f))
                                                        }
                                                        StudioCompactSlider("Position X", item.x, 0f, (1f - item.width).coerceAtLeast(.01f), "%", UiText, Muted, typeColor) { item.x = it }
                                                        StudioCompactSlider("Position Y", item.y, 0f, (1f - item.height).coerceAtLeast(.01f), "%", UiText, Muted, typeColor) { item.y = it }
                                                    }
                                                } else {
                                                    StudioInspectorCard(
                                                        title = if (en) "Position & Transform" else "Posisi & Transformasi",
                                                        accentColor = typeColor, panelColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                                        textColor = UiText, mutedColor = Muted, icon = Icons.Default.CenterFocusStrong
                                                    ) {
                                                        StudioSnapPositionGrid(UiText, Muted, typeColor) { hx, vy ->
                                                            checkpoint()
                                                            item.x = ((1f - item.width) * hx).coerceIn(0f, (1f - item.width).coerceAtLeast(0f))
                                                            item.y = ((1f - item.height) * vy).coerceIn(0f, (1f - item.height).coerceAtLeast(0f))
                                                        }
                                                        StudioCompactSlider("Posisi X", item.x, 0f, .95f, "%", UiText, Muted, typeColor) { item.x = it }
                                                        StudioCompactSlider("Posisi Y", item.y, 0f, .95f, "%", UiText, Muted, typeColor) { item.y = it }
                                                        StudioCompactSlider("Lebar", item.width, .05f, 1f, "%", UiText, Muted, typeColor) { item.width = it }
                                                        StudioCompactSlider("Tinggi", item.height, .03f, 1f, "%", UiText, Muted, typeColor) { item.height = it }
                                                        StudioCompactSlider("Skala", item.scale, .25f, 3f, "×", UiText, Muted, typeColor) {
                                                            item.scale = it
                                                            item.x = item.x.coerceIn(0f, (1f - item.width * it).coerceAtLeast(0f))
                                                            item.y = item.y.coerceIn(0f, (1f - item.height * it).coerceAtLeast(0f))
                                                        }
                                                        StudioCompactSlider("Rotasi", item.rotation, -180f, 180f, "°", UiText, Muted, typeColor) { item.rotation = it }
                                                        StudioCompactSlider("Opasitas", item.opacity, 0f, 1f, "%", UiText, Muted, typeColor) { item.opacity = it }
                                                        OutlinedButton(
                                                            onClick = { checkpoint(); item.scale = 1f; item.rotation = 0f; item.opacity = 1f },
                                                            modifier = Modifier.fillMaxWidth()
                                                        ) {
                                                            Icon(Icons.Default.RestartAlt, null, modifier = Modifier.size(16.dp))
                                                            Spacer(Modifier.width(6.dp))
                                                            Text(if (en) "Reset transform" else "Reset transformasi", fontSize = 10.sp)
                                                        }
                                                    }
                                                }
                                            }
                                            isCaptureLayer && activeSection == "Style" -> {
                                                StudioInspectorCard(
                                                    title = if (en) "Capture framing" else "Mode tampilan capture",
                                                    subtitle = if (en) "Choose whether the screen is cropped to fill the frame or fitted without cutting edges." else "Pilih apakah layar dipotong agar memenuhi bingkai atau ditampilkan utuh tanpa terpotong.",
                                                    accentColor = typeColor, panelColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                                    textColor = UiText, mutedColor = Muted, icon = Icons.Default.Crop
                                                ) {
                                                    StudioChoiceChipsRow(
                                                        if (en) "Frame mode" else "Mode bingkai",
                                                        item.imageFit,
                                                        listOf("Crop" to (if (en) "Crop / Fill" else "Potong / Isi"), "Fit" to (if (en) "Fit / Show all" else "Utuh / Fit")),
                                                        UiText, Muted, typeColor
                                                    ) { item.imageFit = it }
                                                }
                                            }
                                            item.type == "Text" -> {
                                                StudioInspectorCard(
                                                    title = if (en) "Text Content & Style" else "Isi & Gaya Teks",
                                                    accentColor = typeColor, panelColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                                    textColor = UiText, mutedColor = Muted, icon = Icons.Default.TextFields
                                                ) {
                                                    OutlinedTextField(
                                                        layerDetailText,
                                                        { layerDetailText = it; item.detail = it },
                                                        label = { Text(if (en) "Text content" else "Isi teks") },
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                    StudioCompactSlider(if (en) "Font size" else "Ukuran huruf", item.textSize, 8f, 96f, "sp", UiText, Muted, typeColor) { item.textSize = it }
                                                    StudioChoiceChipsRow(
                                                        if (en) "Font style" else "Jenis huruf",
                                                        item.fontFamily,
                                                        listOf("Default" to "Default", "Sans Serif" to "Sans", "Serif" to "Serif", "Monospace" to "Mono"),
                                                        UiText, Muted, typeColor
                                                    ) { item.fontFamily = it }
                                                    StudioTextAlignRow(item.textAlignment, UiText, Muted, typeColor) { item.textAlignment = it }
                                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        listOf(
                                                            Triple(if (en) "Bold" else "Tebal", item.textBold) { v: Boolean -> item.textBold = v },
                                                            Triple("Outline", item.textOutline) { v: Boolean -> item.textOutline = v },
                                                            Triple(if (en) "Shadow" else "Bayangan", item.textShadow) { v: Boolean -> item.textShadow = v }
                                                        ).forEach { (lbl, checked, setter) ->
                                                            Surface(
                                                                color = if (checked) typeColor.copy(alpha = 0.18f) else UiText.copy(alpha = 0.05f),
                                                                shape = RoundedCornerShape(10.dp),
                                                                border = BorderStroke(1.dp, if (checked) typeColor else UiText.copy(alpha = 0.09f)),
                                                                modifier = Modifier.weight(1f).heightIn(min = 42.dp).clip(RoundedCornerShape(10.dp)).clickable { setter(!checked) }
                                                            ) {
                                                                Box(contentAlignment = Alignment.Center) {
                                                                    Text(lbl, color = if (checked) typeColor else Muted, fontSize = 10.sp, fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium)
                                                                }
                                                            }
                                                        }
                                                    }
                                                    ColorPaletteSetting(if (en) "Text color" else "Warna teks", item.textColor) { item.textColor = it }
                                                }
                                            }
                                            item.type == "Running Text" -> {
                                                StudioInspectorCard(
                                                    title = if (en) "Marquee Content & Motion" else "Teks & Gerakan Running Text",
                                                    accentColor = typeColor, panelColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                                    textColor = UiText, mutedColor = Muted, icon = Icons.Default.TextFields
                                                ) {
                                                    OutlinedTextField(
                                                        layerDetailText,
                                                        { layerDetailText = it; item.detail = it },
                                                        label = { Text(if (en) "Scrolling lines (Enter for new)" else "Baris teks (Enter untuk pisah)") },
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                    StudioChoiceChipsRow(
                                                        if (en) "Separator" else "Pemisah antarbaris",
                                                        item.marqueeSeparator,
                                                        listOf(" • " to "•", " | " to "|", " ★ " to "★", " — " to "—"),
                                                        UiText, Muted, typeColor
                                                    ) { item.marqueeSeparator = it }
                                                    StudioChoiceChipsRow(
                                                        if (en) "Scroll direction" else "Arah gerak",
                                                        item.scrollDirection,
                                                        listOf(
                                                            "Kiri ke kanan" to "→",
                                                            "Kanan ke kiri" to "←",
                                                            "Atas ke bawah" to "↓",
                                                            "Bawah ke atas" to "↑",
                                                            "Diam" to "■"
                                                        ),
                                                        UiText, Muted, typeColor
                                                    ) { item.scrollDirection = it }
                                                    StudioChoiceChipsRow(
                                                        if (en) "Speed preset" else "Kecepatan cepat",
                                                        when {
                                                            item.scrollSpeed <= 25f -> "slow"
                                                            item.scrollSpeed >= 65f -> "fast"
                                                            else -> "normal"
                                                        },
                                                        listOf("slow" to (if (en) "Slow" else "Pelan"), "normal" to "Normal", "fast" to (if (en) "Fast" else "Cepat")),
                                                        UiText, Muted, typeColor
                                                    ) { p ->
                                                        item.scrollSpeed = when (p) { "slow" -> 18f; "fast" -> 76f; else -> 42f }
                                                    }
                                                    StudioCompactSlider(if (en) "Speed" else "Kecepatan detail", item.scrollSpeed, 1f, 100f, "%", UiText, Muted, typeColor, percentageIsFraction = false) { item.scrollSpeed = it }
                                                    StudioCompactSlider(if (en) "Font size" else "Ukuran huruf", item.textSize, 8f, 96f, "sp", UiText, Muted, typeColor) { item.textSize = it }
                                                    StudioChoiceChipsRow(
                                                        if (en) "Font style" else "Jenis huruf",
                                                        item.fontFamily,
                                                        listOf("Default" to "Default", "Sans Serif" to "Sans", "Serif" to "Serif", "Monospace" to "Mono"),
                                                        UiText, Muted, typeColor
                                                    ) { item.fontFamily = it }
                                                    StudioCompactSwitchRow(if (en) "Bold text" else "Teks tebal", "", item.textBold, UiText, Muted, typeColor) { item.textBold = it }
                                                    ColorPaletteSetting(if (en) "Text color" else "Warna teks", item.textColor) { item.textColor = it }
                                                }
                                            }
                                            item.type == "LIVE Alert" && activeSection == "Trigger" -> {
                                                StudioInspectorCard(
                                                    title = if (en) "TikTok LIVE Events" else "Pilih Event Pemicu Alert",
                                                    subtitle = if (en) "Tap cards to enable/disable viewer triggers." else "Ketuk kartu untuk mengaktifkan atau mematikan event.",
                                                    accentColor = typeColor, panelColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                                    textColor = UiText, mutedColor = Muted, icon = Icons.Default.Bolt
                                                ) {
                                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        OutlinedButton(
                                                            onClick = {
                                                                item.eventGift = true; item.eventFollow = true; item.eventComment = true
                                                                item.eventSubscribe = true; item.eventGiftCombo = true
                                                            },
                                                            modifier = Modifier.weight(1f).heightIn(min = 36.dp),
                                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                                                        ) { Text(if (en) "Popular" else "Aktifkan Populer", fontSize = 9.5.sp) }
                                                        OutlinedButton(
                                                            onClick = {
                                                                item.eventGift = false; item.eventFollow = false; item.eventLike = false; item.eventShare = false
                                                                item.eventComment = false; item.eventJoin = false; item.eventGiftCombo = false; item.eventSubscribe = false
                                                                item.eventQuestion = false; item.eventEmote = false; item.eventGoal = false; item.eventBattle = false; item.eventFanClub = false
                                                            },
                                                            modifier = Modifier.weight(1f).heightIn(min = 36.dp),
                                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                                                        ) { Text(if (en) "Clear all" else "Matikan Semua", fontSize = 9.5.sp) }
                                                    }
                                                    val eventRows = listOf(
                                                        Triple("Gift", item.eventGift, Icons.Default.CardGiftcard) to { v: Boolean -> item.eventGift = v },
                                                        Triple("Follow", item.eventFollow, Icons.Default.PersonAdd) to { v: Boolean -> item.eventFollow = v },
                                                        Triple("Like", item.eventLike, Icons.Default.Favorite) to { v: Boolean -> item.eventLike = v },
                                                        Triple("Share", item.eventShare, Icons.Default.Share) to { v: Boolean -> item.eventShare = v },
                                                        Triple("Comment", item.eventComment, Icons.Default.ChatBubbleOutline) to { v: Boolean -> item.eventComment = v },
                                                        Triple("Join", item.eventJoin, Icons.Default.GroupAdd) to { v: Boolean -> item.eventJoin = v },
                                                        Triple("Gift Combo", item.eventGiftCombo, Icons.Default.AutoAwesome) to { v: Boolean -> item.eventGiftCombo = v },
                                                        Triple("Subscribe", item.eventSubscribe, Icons.Default.WorkspacePremium) to { v: Boolean -> item.eventSubscribe = v },
                                                        Triple("Question", item.eventQuestion, Icons.Default.QuestionAnswer) to { v: Boolean -> item.eventQuestion = v },
                                                        Triple("Emote", item.eventEmote, Icons.Default.Star) to { v: Boolean -> item.eventEmote = v },
                                                        Triple("Goal", item.eventGoal, Icons.Default.TrackChanges) to { v: Boolean -> item.eventGoal = v },
                                                        Triple("Fan Club", item.eventFanClub, Icons.Default.Star) to { v: Boolean -> item.eventFanClub = v },
                                                        Triple("PK / Battle", item.eventBattle, Icons.Default.SportsEsports) to { v: Boolean -> item.eventBattle = v }
                                                    )
                                                    eventRows.chunked(2).forEach { pair ->
                                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                            pair.forEach { (meta, setter) ->
                                                                StudioEventToggleTile(meta.first, meta.second, meta.third, typeColor, UiText, Muted, Modifier.weight(1f), setter)
                                                            }
                                                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                                                        }
                                                    }
                                                }
                                            }
                                            item.type == "LIVE Alert" && activeSection == "Style" -> {
                                                StudioInspectorCard(
                                                    title = if (en) "Animation, Template & Test" else "Animasi, Template & Uji Coba",
                                                    accentColor = typeColor, panelColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                                    textColor = UiText, mutedColor = Muted, icon = Icons.Default.Notifications
                                                ) {
                                                    StudioChoiceChipsRow(if (en) "Entrance" else "Animasi masuk", item.entranceAnimation, listOf("Fade" to "Fade", "Slide" to "Slide", "Scale" to "Scale", "Bounce" to "Bounce"), UiText, Muted, typeColor) { item.entranceAnimation = it }
                                                    StudioChoiceChipsRow(if (en) "Exit" else "Animasi keluar", item.exitAnimation, listOf("Fade" to "Fade", "Slide" to "Slide", "Scale" to "Scale"), UiText, Muted, typeColor) { item.exitAnimation = it }
                                                    StudioCompactSlider(if (en) "Duration" else "Durasi tampil", item.durationSeconds, 1f, 30f, "s", UiText, Muted, typeColor) { item.durationSeconds = it }
                                                    OutlinedTextField(
                                                        item.alertMessageTemplate,
                                                        { item.alertMessageTemplate = it },
                                                        label = { Text(if (en) "Message template" else "Template pesan alert") },
                                                        modifier = Modifier.fillMaxWidth(),
                                                        minLines = 2
                                                    )
                                                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                        listOf("{username}", "{event}", "{gift}", "{coins}", "{comment}").forEach { token ->
                                                            Surface(
                                                                color = typeColor.copy(alpha = 0.14f),
                                                                shape = RoundedCornerShape(7.dp),
                                                                modifier = Modifier.clip(RoundedCornerShape(7.dp)).clickable {
                                                                    item.alertMessageTemplate = (item.alertMessageTemplate + " " + token).trim()
                                                                }
                                                            ) {
                                                                Text(token, fontFamily = GeozenMonoFont, color = typeColor, fontSize = 8.5.sp, modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp))
                                                            }
                                                        }
                                                    }
                                                    StudioCompactSlider(if (en) "Min gift coins" else "Minimum gift", item.minimumGiftValue, 1f, 10000f, " c", UiText, Muted, typeColor) { item.minimumGiftValue = it }
                                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                        listOf(
                                                            "Gift" to "GIFT • @viewer mengirim Rose",
                                                            "Follow" to "FOLLOW • @viewer mulai mengikuti",
                                                            "Chat" to "COMMENT • @viewer: Mantap!",
                                                            "Sub" to "SUBSCRIBE • @viewer bergabung"
                                                        ).forEach { (lbl, msg) ->
                                                            OutlinedButton(
                                                                onClick = { onTestEvent(msg) },
                                                                modifier = Modifier.weight(1f).heightIn(min = 38.dp),
                                                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                                                            ) { Text(lbl, fontSize = 9.sp, maxLines = 1) }
                                                        }
                                                    }
                                                }
                                            }
                                            item.type in listOf("Music Widget", "Song Request") && activeSection == "Style" -> {
                                                StudioInspectorCard(
                                                    title = if (en) "Design Gallery (15 Styles)" else "Galeri Desain (15 Gaya)",
                                                    accentColor = typeColor, panelColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                                    textColor = UiText, mutedColor = Muted, icon = Icons.Default.MusicNote
                                                ) {
                                                    MusicWidgetStylePicker(
                                                        selectedStyle = item.musicStyle,
                                                        accentHex = item.musicAccentColor,
                                                        english = en,
                                                        textColor = UiText,
                                                        mutedColor = Muted,
                                                        panelColor = Panel,
                                                        accentUiColor = Accent
                                                    ) { option ->
                                                        checkpoint()
                                                        item.musicStyle = option.id
                                                        item.musicAccentColor = option.recommendedAccent
                                                        item.musicCornerRadius = option.recommendedRadius
                                                    }
                                                    MusicAccentQuickRow(
                                                        selectedHex = item.musicAccentColor,
                                                        textColor = UiText,
                                                        accentUiColor = Accent
                                                    ) { hex -> item.musicAccentColor = hex }
                                                    ColorPaletteSetting(if (en) "Custom HEX accent" else "Warna aksen kustom", item.musicAccentColor) { item.musicAccentColor = it }
                                                    StudioCompactSlider(if (en) "Background opacity" else "Transparansi latar", item.musicBgOpacity, 0f, 1f, "%", UiText, Muted, typeColor) { item.musicBgOpacity = it }
                                                    StudioCompactSlider(if (en) "Corner radius" else "Kelengkungan sudut", item.musicCornerRadius, 0f, 48f, "dp", UiText, Muted, typeColor) { item.musicCornerRadius = it }
                                                }
                                            }
                                            item.type in listOf("Music Widget", "Song Request") && activeSection == "Elements" -> {
                                                StudioInspectorCard(
                                                    title = if (en) "Now Playing Elements" else "Elemen Now Playing",
                                                    accentColor = typeColor, panelColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                                    textColor = UiText, mutedColor = Muted, icon = Icons.Default.MusicNote
                                                ) {
                                                    StudioCompactSwitchRow(if (en) "Cover / Disc art" else "Cover / Piringan animasi", "", item.musicShowCover, UiText, Muted, typeColor) { item.musicShowCover = it }
                                                    StudioCompactSwitchRow(if (en) "Track title" else "Judul lagu", "", item.musicShowTitle, UiText, Muted, typeColor) { item.musicShowTitle = it }
                                                    StudioCompactSwitchRow(if (en) "Artist name" else "Nama artis", "", item.musicShowArtist, UiText, Muted, typeColor) { item.musicShowArtist = it }
                                                    StudioCompactSwitchRow(if (en) "Requester name" else "Nama peminta lagu", "", item.musicShowRequester, UiText, Muted, typeColor) { item.musicShowRequester = it }
                                                    StudioCompactSwitchRow(if (en) "LIVE status badge" else "Badge status LIVE", "♪ ON AIR / PLAYING / SIDE A", item.musicShowBadge, UiText, Muted, typeColor) { item.musicShowBadge = it }
                                                    StudioCompactSwitchRow(if (en) "Animated equalizer" else "Equalizer animasi", "", item.musicShowEq, UiText, Muted, typeColor) { item.musicShowEq = it }
                                                    StudioCompactSwitchRow(if (en) "Progress bar" else "Bar progres lagu", "", item.musicShowProgress, UiText, Muted, typeColor) { item.musicShowProgress = it }
                                                    StudioCompactSwitchRow(if (en) "Elapsed / duration" else "Waktu lagu (01:24 / 03:45)", "", item.musicShowTime, UiText, Muted, typeColor) { item.musicShowTime = it }
                                                    StudioCompactSlider(if (en) "Queue tracks" else "Jumlah antrean", item.musicQueueCount.toFloat(), 0f, 10f, " tr", UiText, Muted, typeColor) { item.musicQueueCount = it.toInt() }
                                                    OutlinedButton(onClick = { onNavigate("Songs") }, modifier = Modifier.fillMaxWidth()) {
                                                        Icon(Icons.Default.MusicNote, null, modifier = Modifier.size(16.dp))
                                                        Spacer(Modifier.width(6.dp))
                                                        Text(
                                                            if (liveMusicTitle.isNotBlank()) (if (en) "Open Songs · Now Playing" else "Buka Musik · Aktif")
                                                            else (if (en) "Open Music & Queue" else "Buka Musik & Antrean"),
                                                            fontSize = 10.sp
                                                        )
                                                    }
                                                }
                                            }
                                            item.type == "Shape / Panel" -> {
                                                val pStart = runCatching { Color(android.graphics.Color.parseColor(item.backgroundColor)) }.getOrDefault(Color(0xFF101827))
                                                val pEnd = if (item.imageFit == "Gradient") runCatching { Color(android.graphics.Color.parseColor(item.gradientEndColor)) }.getOrDefault(pStart) else pStart
                                                StudioInspectorCard(
                                                    title = if (en) "Panel Appearance" else "Tampilan Panel",
                                                    accentColor = typeColor, panelColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                                    textColor = UiText, mutedColor = Muted, icon = Icons.Default.CropSquare
                                                ) {
                                                    Box(
                                                        Modifier
                                                            .fillMaxWidth()
                                                            .height(40.dp)
                                                            .clip(RoundedCornerShape(item.cornerRadius.coerceIn(0f, 20f).dp))
                                                            .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(pStart, pEnd)))
                                                            .then(
                                                                if (item.borderWidth > 0f) Modifier.border(
                                                                    item.borderWidth.coerceIn(0f, 6f).dp,
                                                                    runCatching { Color(android.graphics.Color.parseColor(item.borderColor)) }.getOrDefault(Accent),
                                                                    RoundedCornerShape(item.cornerRadius.coerceIn(0f, 20f).dp)
                                                                ) else Modifier
                                                            )
                                                    )
                                                    StudioChoiceChipsRow(if (en) "Fill mode" else "Mode isi", item.imageFit, listOf("Solid" to "Solid", "Gradient" to "Gradient"), UiText, Muted, typeColor) { item.imageFit = it }
                                                    ColorPaletteSetting(if (en) "Primary color" else "Warna utama", item.backgroundColor) { item.backgroundColor = it }
                                                    if (item.imageFit == "Gradient") {
                                                        ColorPaletteSetting(if (en) "Gradient end" else "Warna gradasi akhir", item.gradientEndColor) { item.gradientEndColor = it }
                                                    }
                                                    StudioCompactSlider(if (en) "Corner radius" else "Sudut panel", item.cornerRadius, 0f, 64f, "dp", UiText, Muted, typeColor) { item.cornerRadius = it }
                                                    StudioCompactSlider(if (en) "Border width" else "Ketebalan border", item.borderWidth, 0f, 12f, "dp", UiText, Muted, typeColor) { item.borderWidth = it }
                                                    if (item.borderWidth > 0f) {
                                                        ColorPaletteSetting(if (en) "Border color" else "Warna border", item.borderColor) { item.borderColor = it }
                                                    }
                                                }
                                            }
                                            item.type == "Image / Logo" -> {
                                                StudioInspectorCard(
                                                    title = if (en) "Image & Frame" else "Gambar & Bingkai",
                                                    accentColor = typeColor, panelColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                                    textColor = UiText, mutedColor = Muted, icon = Icons.Default.Image
                                                ) {
                                                    Button(onClick = { imagePicker.launch(arrayOf("image/*")) }, modifier = Modifier.fillMaxWidth()) {
                                                        Icon(Icons.Default.FolderOpen, null, modifier = Modifier.size(17.dp))
                                                        Spacer(Modifier.width(7.dp))
                                                        Text(if (item.detail.startsWith("content://")) (if (en) "Replace image" else "Ganti gambar") else (if (en) "Pick from gallery" else "Pilih dari galeri"), fontSize = 11.sp)
                                                    }
                                                    StudioChoiceChipsRow(if (en) "Fit mode" else "Mode gambar", item.imageFit, listOf("Fit" to "Fit", "Fill" to "Fill", "Crop" to "Crop"), UiText, Muted, typeColor) { item.imageFit = it }
                                                    ChromaKeyInspector(item, en, typeColor)
                                                    StudioCompactSlider(if (en) "Corner radius" else "Sudut membulat", item.cornerRadius, 0f, 48f, "dp", UiText, Muted, typeColor) { item.cornerRadius = it }
                                                    StudioCompactSlider(if (en) "Border width" else "Ketebalan border", item.borderWidth, 0f, 12f, "dp", UiText, Muted, typeColor) { item.borderWidth = it }
                                                    if (item.borderWidth > 0f) {
                                                        ColorPaletteSetting(if (en) "Border color" else "Warna border", item.borderColor) { item.borderColor = it }
                                                    }
                                                }
                                            }
                                            item.type == "Browser Source" -> {
                                                val valid = isValidHttpsSourceUrl(layerDetailText)
                                                StudioInspectorCard(
                                                    title = if (en) "Web Overlay Source" else "Sumber Web Overlay",
                                                    accentColor = typeColor, panelColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                                    textColor = UiText, mutedColor = Muted, icon = Icons.Default.Language
                                                ) {
                                                    Surface(
                                                        color = (if (valid) Color(0xFF4AD991) else Color(0xFFFFC15E)).copy(alpha = 0.14f),
                                                        shape = RoundedCornerShape(8.dp)
                                                    ) {
                                                        Text(
                                                            if (valid) "VALID HTTPS" else (if (en) "ENTER HTTPS URL" else "URL BELUM VALID"),
                                                            fontFamily = GeozenMonoFont,
                                                            color = if (valid) Color(0xFF4AD991) else Color(0xFFFFC15E),
                                                            fontSize = 8.5.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                        )
                                                    }
                                                    OutlinedTextField(
                                                        layerDetailText,
                                                        { layerDetailText = it; item.detail = it },
                                                        label = { Text("HTTPS URL") },
                                                        isError = !valid,
                                                        singleLine = true,
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                    StudioCompactSwitchRow(if (en) "Transparent background" else "Latar transparan", if (en) "Best for alert widgets." else "Direkomendasikan untuk alert overlay.", item.webTransparentBackground, UiText, Muted, typeColor) { item.webTransparentBackground = it }
                                                    ChromaKeyInspector(item, en, typeColor)
                                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        OutlinedButton(onClick = { if (valid) { checkpoint(); item.browserReloadToken++ } }, enabled = valid, modifier = Modifier.weight(1f)) {
                                                            Icon(Icons.Default.Refresh, null, modifier = Modifier.size(15.dp)); Spacer(Modifier.width(4.dp)); Text(if (en) "Reload" else "Muat ulang", fontSize = 10.sp)
                                                        }
                                                        OutlinedButton(onClick = { if (valid) runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.detail.trim()))) } }, enabled = valid, modifier = Modifier.weight(1f)) {
                                                            Icon(Icons.Default.OpenInBrowser, null, modifier = Modifier.size(15.dp)); Spacer(Modifier.width(4.dp)); Text(if (en) "Browser" else "Buka Web", fontSize = 10.sp)
                                                        }
                                                    }
                                                }
                                            }
                                            item.type == "Camera" -> {
                                                val isRear = item.detail.equals("back", true) || item.detail.equals("rear", true)
                                                StudioInspectorCard(
                                                    title = if (en) "Camera Source" else "Sumber Kamera",
                                                    accentColor = typeColor, panelColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                                    textColor = UiText, mutedColor = Muted, icon = Icons.Default.Videocam
                                                ) {
                                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        listOf(false to (if (en) "Front Camera" else "Kamera Depan"), true to (if (en) "Rear Camera" else "Kamera Belakang")).forEach { (rear, lbl) ->
                                                            val active = isRear == rear
                                                            Surface(
                                                                color = if (active) typeColor.copy(alpha = 0.18f) else UiText.copy(alpha = 0.05f),
                                                                shape = RoundedCornerShape(12.dp),
                                                                border = BorderStroke(1.2.dp, if (active) typeColor else UiText.copy(alpha = 0.10f)),
                                                                modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { item.detail = if (rear) "back" else "front" }
                                                            ) {
                                                                Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                                    Icon(Icons.Default.Videocam, null, tint = if (active) typeColor else Muted, modifier = Modifier.size(22.dp))
                                                                    Text(lbl, color = if (active) typeColor else UiText, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                                                }
                                                            }
                                                        }
                                                    }
                                                    Text(if (en) "Rendered via CameraX on LIVE output." else "Dirender lewat CameraX saat siaran LIVE berlangsung.", color = Muted, fontSize = 9.sp)
                                                    ChromaKeyInspector(item, en, typeColor)
                                                }
                                            }
                                            isCaptureLayer -> {
                                                StudioInspectorCard(
                                                    title = if (en) "Screen Capture (16:9)" else "Screen Capture (16:9)",
                                                    subtitle = if (en) "Mirror your captured screen in preview and LIVE output." else "Tampilkan tangkapan layar asli di preview dan output LIVE.",
                                                    accentColor = typeColor, panelColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                                    textColor = UiText, mutedColor = Muted, icon = Icons.Default.ScreenShare
                                                ) {
                                                    StudioCompactSwitchRow(
                                                        label = if (en) "Show live screen preview" else "Tampilkan preview layar langsung",
                                                        checked = item.showCapturePreview,
                                                        textColor = UiText,
                                                        mutedColor = Muted,
                                                        accentColor = typeColor,
                                                        onChecked = { item.showCapturePreview = it }
                                                    )
                                                    Surface(
                                                        color = when {
                                                            !item.showCapturePreview -> Muted.copy(alpha = 0.14f)
                                                            liveCaptureFrame != null -> Color(0xFF4AD991).copy(alpha = 0.14f)
                                                            captureReady -> typeColor.copy(alpha = 0.14f)
                                                            else -> UiText.copy(alpha = 0.06f)
                                                        },
                                                        shape = RoundedCornerShape(9.dp),
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Text(
                                                            text = when {
                                                                !item.showCapturePreview -> if (en) "Preview hidden on Home & Editor (LIVE broadcast still captures your screen)." else "Preview disembunyikan di Home & Editor (siaran LIVE tetap menangkap layar)."
                                                                liveCaptureFrame != null -> if (en) "Live feed active — showing captured screen frames." else "Layar langsung aktif — menampilkan tangkapan layar asli."
                                                                captureReady -> if (en) "Capture permission ready — live feed displays automatically during LIVE or Record." else "Izin capture siap — layar asli tampil otomatis saat LIVE atau Rekam."
                                                                else -> if (en) "Grant capture permission below to enable screen mirroring." else "Berikan izin capture di bawah agar layar bisa ditampilkan."
                                                            },
                                                            color = UiText.copy(alpha = 0.85f),
                                                            fontSize = 9.5.sp,
                                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                                        )
                                                    }
                                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        Button(onClick = onAuthorizeCapture, modifier = Modifier.weight(1f)) {
                                                            Icon(Icons.Default.ScreenShare, null, modifier = Modifier.size(16.dp))
                                                            Spacer(Modifier.width(5.dp))
                                                            Text(if (en) "Capture Perm" else "Izin Capture", fontSize = 10.sp)
                                                        }
                                                        OutlinedButton(onClick = { onNavigate("Output") }, modifier = Modifier.weight(1f)) {
                                                            Icon(Icons.Default.Tune, null, modifier = Modifier.size(16.dp))
                                                            Spacer(Modifier.width(5.dp))
                                                            Text(if (en) "LIVE Output" else "Output LIVE", fontSize = 10.sp)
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
                }
            }

            StudioBottomToolbar(
                activeTab = editorTab,
                layerCount = layers.size,
                hasSelection = selectedLayerOnCanvas != null,
                english = en,
                panelColor = Panel,
                textColor = UiText,
                mutedColor = Muted,
                accentColor = Accent,
                onSelectTab = { editorTab = it },
                onAdd = { checkpoint(); addDialog = true },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
            if (saveStatus.isNotBlank()) {
                Surface(
                    color = Color(0xFF4AD991).copy(alpha = .18f),
                    border = BorderStroke(1.dp, Color(0xFF4AD991).copy(alpha = .45f)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 82.dp)
                ) {
                    Text(saveStatus, color = UiText, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp))
                }
            }
        }
    }
    if (menuIndex >= 0) AlertDialog(onDismissRequest = { menuIndex = -1 }, title = { Text(presets.getOrNull(menuIndex)?.name ?: "Preset options") },
        text = { Column {
            TextButton(onClick = { onSetOutputPreset(menuIndex); menuIndex = -1 }) { Text(editorText("JADIKAN OUTPUT LIVE", en)) }
            TextButton(onClick = { onPreset(menuIndex); menuIndex = -1 }) { Text(editorText("Edit preset", en)) }
            TextButton(onClick = { renameIndex = menuIndex; renameText = presets.getOrNull(menuIndex)?.name ?: ""; renameDialog = true; menuIndex = -1 }) { Text(editorText("Rename", en)) }
            TextButton(onClick = { onDuplicate(menuIndex); menuIndex = -1 }) { Text(editorText("Duplicate", en)) }
            TextButton(onClick = { onDeletePreset(menuIndex); menuIndex = -1 }, enabled = presets.size > 1) { Text(editorText("Delete", en), color = Color(0xFFFF8585)) }
        } }, confirmButton = { TextButton(onClick = { menuIndex = -1 }) { Text(editorText("Close", en)) } }, containerColor = Panel)
    if (browserDialog) AlertDialog(
        onDismissRequest = { browserDialog = false },
        title = { Text(editorText("Add Browser Source", en)) },
        text = {
            Column {
                Text(editorText("Tempel URL overlay HTTPS dari SociaBuzz atau layanan widget lain.", en), color = Muted, fontSize = 11.sp)
                OutlinedTextField(
                    browserUrl,
                    { browserUrl = it; browserUrlError = "" },
                    label = { Text(editorText("Browser URL", en)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    isError = browserUrlError.isNotBlank(),
                    supportingText = { if (browserUrlError.isNotBlank()) Text(browserUrlError) }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val url = browserUrl.trim()
                if (isValidHttpsSourceUrl(url)) {
                    checkpoint()
                    add("Browser Source|$url")
                    browserDialog = false
                } else {
                    browserUrlError = "Masukkan URL HTTPS yang valid dan memiliki host."
                }
            }) { Text(editorText("Add Source", en)) }
        },
        dismissButton = { TextButton(onClick = { browserDialog = false }) { Text(editorText("Cancel", en)) } },
        containerColor = Panel
    )
    if (templateDialog) AlertDialog(
        onDismissRequest = { templateDialog = false },
        title = { Text(editorText("Template Library", en)) },
        text = {
            Column(Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    editorText("Template bawaan bisa diedit setelah ditambahkan. Widget eksternal bisa dipasang melalui Browser Source dengan menempelkan URL HTTPS dari penyedianya.", en),
                    color = Muted,
                    fontSize = 10.sp
                )
                val templates = listOf(
                    Triple("LIVE Minimal", if (en) "Screen Capture + running text + LIVE alert" else "Screen Capture + teks berjalan + alert LIVE", listOf("Screen Capture", "Running Text|LIVE • {username}", "LIVE Alert")),
                    Triple("Chat Focus", if (en) "Screen area + comment and question alert" else "Area layar + alert komentar dan pertanyaan", listOf("Screen Capture", "LIVE Alert|{username}: {comment}")),
                    Triple("Gift & Follow", if (en) "Gift and new follower alert" else "Alert gift dan follower baru", listOf("Screen Capture", "LIVE Alert|{username} • {event}")),
                    Triple("Music Corner", if (en) "Now-playing music widget overlay at the bottom" else "Overlay pemutar musik di bagian bawah", listOf("Screen Capture", "Music Widget")),
                    Triple("Song Request Corner", if (en) "Compact now-playing panel with up to three requested tracks" else "Panel ringkas lagu aktif dan hingga tiga request berikutnya", listOf("Screen Capture", "Song Request")),
                    Triple("Streamer Essentials", if (en) "Header ticker, event alert, and music widget" else "Header berjalan, alert event, dan widget musik", listOf("Screen Capture", "Running Text|LIVE", "LIVE Alert", "Music Widget")),
                    Triple("Creator Lower Third", if (en) "Gradient panel with creator title and LIVE alert" else "Panel gradasi dengan identitas creator dan alert LIVE", listOf("Screen Capture", "Shape / Panel", "Text|CREATOR", "LIVE Alert")),
                    Triple("Screen Only", if (en) "Clean screen view with no additional overlays" else "Tampilan layar tanpa overlay tambahan", listOf("Screen Capture"))
                )
                templates.forEach { (name, description, elements) ->
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(name, color = UiText, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                Text(editorText(description), color = Muted, fontSize = 9.sp)
                                Text(if (en) "${elements.size} elements" else "${elements.size} elemen", color = Accent, fontSize = 9.sp)
                            }
                            TextButton(onClick = { onApplyTemplate(name, elements); templateDialog = false }) { Text(editorText("Pakai", en)) }
                        }
                    }
                }
                Text(editorText("Widget eksternal siap pakai", en), color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(
                    editorText("Pilih widget di penyedia, salin URL personalnya, lalu tambahkan melalui Browser Source. Beberapa widget memerlukan akun atau aplikasi desktop penyedia agar event LIVE masuk.", en),
                    color = Muted,
                    fontSize = 9.sp,
                    lineHeight = 13.sp
                )
                TextButton(
                    onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://tikfinity.zerody.one/tiktok/obsoverlays"))) } },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("TikFinity • Interactive Overlay Gallery") }
                TextButton(
                    onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://streamingin.com/elements/"))) } },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("StreamingIn • Element Library") }
                TextButton(
                    onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://streamtik.app/id/overlays"))) } },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("StreamTik • Overlay Widgets") }
            }
        },
        confirmButton = { TextButton(onClick = { templateDialog = false }) { Text(editorText("Tutup", en)) } },
        containerColor = Panel
    )
    if (presetDialog) AlertDialog(onDismissRequest = { presetDialog = false }, title = { Text(editorText("Create overlay preset", en)) },
        text = { OutlinedTextField(presetName, { presetName = it }, label = { Text(editorText("Preset name", en)) }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onNewPreset(presetName); presetDialog = false }) { Text(editorText("Create", en)) } },
        dismissButton = { TextButton(onClick = { presetDialog = false }) { Text(editorText("Cancel", en)) } }, containerColor = Panel)
    if (renameDialog) AlertDialog(onDismissRequest = { renameDialog = false }, title = { Text(editorText("Rename preset", en)) },
        text = { OutlinedTextField(renameText, { renameText = it }, label = { Text(editorText("Preset name", en)) }, singleLine = true) },
        confirmButton = { TextButton(onClick = { if (renameText.isNotBlank()) onRenamePreset(renameIndex, renameText.trim()); renameDialog = false }) { Text(editorText("Save name", en)) } },
        dismissButton = { TextButton(onClick = { renameDialog = false }) { Text(editorText("Cancel", en)) } }, containerColor = Panel)
    if (sizeDialog) AlertDialog(onDismissRequest = { sizeDialog = false }, title = { Text(editorText("Canvas size", en)) },
        text = { Column {
            OutlinedTextField(widthText, { widthText = it.filter(Char::isDigit).take(4) }, label = { Text(editorText("Width", en)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            OutlinedTextField(heightText, { heightText = it.filter(Char::isDigit).take(4) }, label = { Text(editorText("Height", en)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        } },
        confirmButton = { TextButton(onClick = { val nw = widthText.toIntOrNull(); val nh = heightText.toIntOrNull(); if (nw != null && nh != null && nw in 1..7680 && nh in 1..7680) { checkpoint(); onResolution(nw, nh); sizeDialog = false } }) { Text(editorText("Apply", en)) } },
        dismissButton = { TextButton(onClick = { sizeDialog = false }) { Text(editorText("Cancel", en)) } }, containerColor = Panel)
    if (addDialog) StudioElementPickerDialog(
        sourceTypes = sourceTypes,
        english = en,
        panelColor = Panel,
        elevatedColor = MaterialTheme.colorScheme.surfaceVariant,
        textColor = UiText,
        mutedColor = Muted,
        accentColor = Accent,
        descriptionFor = { sourceDescription(it, en) },
        onSelect = { type ->
            if (type == "Browser Source") {
                browserUrl = "https://"
                browserUrlError = ""
                addDialog = false
                browserDialog = true
            } else {
                checkpoint()
                add(type)
                addDialog = false
            }
        },
        onDismiss = { addDialog = false }
    )
}
private fun iconFor(type: String) = when (type) {
    "Game / Screen", "Screen Capture", "Game Capture" -> Icons.Default.PhoneAndroid
    "Camera" -> Icons.Default.Videocam
    "Browser Source" -> Icons.Default.Language
    "Image / Logo" -> Icons.Default.Image
    "Text", "Running Text" -> Icons.Default.TextFields
    "Alert", "TikTok LIVE Event", "LIVE Alert" -> Icons.Default.Notifications
    "Music Widget", "Song Request" -> Icons.Default.MusicNote
    "Shape / Panel" -> Icons.Default.CropSquare
    else -> Icons.Default.Layers
}

private fun sourceDescription(type: String, english: Boolean = EditorEnglish) = when (type) {
    "Screen Capture" -> if (english) "Capture the full device screen for LIVE output." else "Ambil seluruh layar untuk output LIVE."
    "Camera" -> if (english) "Use the front or rear camera as a LIVE video layer." else "Gunakan kamera depan atau belakang sebagai layer video LIVE."
    "Browser Source" -> if (english) "Paste an HTTPS alert or widget URL, such as SociaBuzz." else "Tempel URL alert/widget HTTPS, misalnya SociaBuzz."
    "Image / Logo" -> if (english) "Add a PNG, JPG, or GIF image from your device." else "Tambahkan PNG/JPG/GIF dari galeri."
    "Text" -> if (english) "Add static text for a title or label." else "Teks statis untuk judul atau label."
    "Running Text" -> if (english) "Add scrolling text for announcements or information." else "Teks berjalan untuk info atau pengumuman."
    "LIVE Alert" -> if (english) "Show visual alerts for supported viewer events." else "Alert visual untuk event penonton yang didukung."
    "Music Widget" -> if (english) "Show the current track and music queue." else "Lagu yang sedang diputar dan antrean musik."
    "Song Request" -> if (english) "Show the playing track and a compact viewer-request queue from the LIVE relay." else "Tampilkan lagu yang diputar dan antrean request penonton dari relay LIVE dalam panel ringkas."
    "Shape / Panel" -> if (english) "Add a colored or gradient panel for lower thirds and labels." else "Panel warna/gradasi untuk lower-third dan label."
    else -> ""
}


@Composable
private fun GeozenCapturePreview(
    english: Boolean,
    showPreview: Boolean = true,
    captureBitmap: android.graphics.Bitmap? = null,
    captureReady: Boolean = false,
    fit: Boolean = false
) {
    ScreenCaptureSceneFrame(
        showPreview = showPreview,
        captureBitmap = captureBitmap,
        captureReady = captureReady,
        fit = fit,
        accentColor = Accent,
        english = english,
        compact = false,
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(8.dp))
    )
}

@Composable
private fun SettingSlider(label: String, value: Float, min: Float, max: Float, onValue: (Float) -> Unit, suffix: String, description: String = "", percentageIsFraction: Boolean = true) {
    val step = when {
        max - min <= 1.01f -> 0.01f
        max - min <= 10f -> 0.25f
        else -> 1f
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(editorText(label), color = UiText, fontSize = 10.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            TextButton(
                onClick = { onValue((value - step).coerceIn(min, max)) },
                contentPadding = PaddingValues(horizontal = 3.dp, vertical = 0.dp),
                modifier = Modifier.minimumInteractiveComponentSize().height(26.dp)
            ) { Text("−", color = UiText, fontSize = 14.sp) }
            val scaledValue = value * if (suffix == "%" && percentageIsFraction) 100 else 1
            val shownValue = if (suffix == "sp" || suffix == "dp" || suffix == "×") {
                String.format(java.util.Locale.US, "%.1f", scaledValue).trimEnd('0').trimEnd('.')
            } else scaledValue.toInt().toString()
            val suffixText = if (EditorEnglish && suffix == "lagu") " tracks" else suffix
            Surface(color = Accent.copy(alpha = .13f), shape = RoundedCornerShape(6.dp)) {
                Text(shownValue + suffixText, color = Accent, fontFamily = GeozenMonoFont, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp))
            }
            TextButton(
                onClick = { onValue((value + step).coerceIn(min, max)) },
                contentPadding = PaddingValues(horizontal = 3.dp, vertical = 0.dp),
                modifier = Modifier.minimumInteractiveComponentSize().height(26.dp)
            ) { Text("+", color = UiText, fontSize = 13.sp) }
        }
        if (description.isNotBlank()) Text(editorText(description), color = Muted, fontSize = 8.5.sp, lineHeight = 12.sp)
        Slider(value = value.coerceIn(min, max), onValueChange = onValue, valueRange = min..max)
    }
}

@Composable
private fun ChoiceSetting(label: String, value: String, options: List<String>, description: String = "", onSelect: (String) -> Unit) {
    var expanded by remember(label) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(editorText(label), color = UiText, fontSize = 10.5.sp, fontWeight = FontWeight.Medium)
        Box {
            Surface(
                color = Panel,
                shape = RoundedCornerShape(9.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Accent.copy(alpha = .28f)),
                modifier = Modifier.fillMaxWidth().clickable { expanded = true }
            ) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(editorText(value), color = UiText, fontSize = 10.5.sp, modifier = Modifier.weight(1f))
                    Icon(Icons.Default.ExpandMore, null, tint = Accent, modifier = Modifier.size(18.dp))
                }
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { option -> DropdownMenuItem(text = { Text(editorText(option)) }, onClick = { onSelect(option); expanded = false }) }
            }
        }
        if (description.isNotBlank()) Text(editorText(description), color = Muted, fontSize = 8.5.sp, lineHeight = 12.sp)
    }
}
@Composable
private fun EventSetting(label: String, checked: Boolean, description: String = "", onChecked: (Boolean) -> Unit) {
    Surface(
        color = if (checked) Accent.copy(alpha = .09f) else Panel,
        shape = RoundedCornerShape(9.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, if (checked) Accent.copy(alpha = .28f) else UiText.copy(alpha = .07f)),
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(editorText(label), color = UiText, fontSize = 10.5.sp, fontWeight = FontWeight.Medium)
                if (description.isNotBlank()) Text(editorText(description), color = Muted, fontSize = 8.5.sp, lineHeight = 11.sp)
            }
            Switch(checked = checked, onCheckedChange = onChecked)
        }
    }
}

@Composable
private fun OverlaySettingsGroup(title: String, description: String, content: @Composable ColumnScope.() -> Unit) {
    var expanded by remember(title) { mutableStateOf(true) }
    Surface(
        color = Panel,
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, UiText.copy(alpha = .08f)),
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { expanded = !expanded }
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(editorText(title), color = UiText, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(editorText(description), color = Muted, fontSize = 8.5.sp, lineHeight = 12.sp)
                }
                Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = Accent, modifier = Modifier.size(18.dp))
            }
            if (expanded) content()
        }
    }
}

@Composable
private fun SourcePlaceholder(title: String, description: String) {
    Box(Modifier.fillMaxSize().background(Color(0xCC111827)).padding(6.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = Accent, fontSize = 8.sp, fontWeight = FontWeight.Bold)
            Text(description, color = Color.White.copy(alpha = .8f), fontSize = 7.sp)
        }
    }
}

@Composable
private fun LiveAlertPreview(layer: Layer, testEvent: String) {
    val enabledEvents = listOf(
        layer.eventGift, layer.eventFollow, layer.eventLike, layer.eventShare, layer.eventComment, layer.eventJoin,
        layer.eventGiftCombo, layer.eventSubscribe, layer.eventQuestion, layer.eventEmote, layer.eventGoal, layer.eventFanClub, layer.eventBattle
    ).count { it }
    val sampleEvent = when {
        layer.eventGift -> "Gift"
        layer.eventFollow -> "Follower baru"
        layer.eventLike -> "Like"
        layer.eventShare -> "Share"
        layer.eventComment -> "Komentar"
        layer.eventJoin -> "Viewer masuk"
        layer.eventGiftCombo -> "Gift combo"
        layer.eventSubscribe -> "Subscription"
        layer.eventQuestion -> "Pertanyaan LIVE"
        layer.eventEmote -> "Emote / Sticker"
        layer.eventGoal -> "Goal / Target"
        layer.eventFanClub -> "Fan Club / Badge"
        layer.eventBattle -> "PK / Battle"
        else -> "Tidak ada event aktif"
    }
    val simulatedType = testEvent.substringBefore(" •").trim().uppercase()
    val simulatedEnabled = when (simulatedType) {
        "GIFT" -> layer.eventGift
        "GIFT COMBO" -> layer.eventGiftCombo
        "FOLLOW" -> layer.eventFollow
        "LIKE" -> layer.eventLike
        "SHARE" -> layer.eventShare
        "COMMENT" -> layer.eventComment
        "JOIN" -> layer.eventJoin
        "SUBSCRIBE" -> layer.eventSubscribe
        "QUESTION" -> layer.eventQuestion
        "EMOTE" -> layer.eventEmote
        "GOAL" -> layer.eventGoal
        "FAN CLUB" -> layer.eventFanClub
        "PK" -> layer.eventBattle
        else -> false
    }
    val hasSimulation = testEvent.isNotBlank() && testEvent != "Belum ada event uji."
    if (!hasSimulation || !simulatedEnabled) return
    val previewMessage = when {
        hasSimulation && simulatedEnabled -> testEvent
        hasSimulation && simulatedType.isNotBlank() && simulatedType != "BELUM ADA EVENT UJI." -> "$simulatedType • event dimatikan di pengaturan"
        else -> layer.alertMessageTemplate
            .replace("{username}", "Viewer")
            .replace("{event}", sampleEvent)
            .replace("{gift}", if (layer.eventGift || layer.eventGiftCombo) "Rose" else "")
            .replace("{coins}", if (layer.eventGift || layer.eventGiftCombo) "1" else "")
            .replace("{comment}", "Halo GEOZEN!")
            .replace("{count}", "5")
            .replace("{question}", "Bisa mabar?")
            .replace("{goal}", "Target LIVE")
    }
    Surface(color = Color.Transparent, shape = RoundedCornerShape(0.dp), modifier = Modifier.fillMaxSize()) {
        Column(Modifier.padding(7.dp), verticalArrangement = Arrangement.Center) {
            Text("LIVE ALERT • SIMULASI", color = Accent, fontSize = 7.sp, fontWeight = FontWeight.Bold)
            Text(previewMessage, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 3)
            Text("$enabledEvents jenis event dipilih • bukan event TikTok asli", color = Muted, fontSize = 7.sp)
        }
    }
}

@Composable
private fun ColorPaletteSetting(title: String, selected: String, onSelect: (String) -> Unit) {
    // Keep the native palette aligned with the web editor, while allowing a
    // creator to enter any HEX color instead of being limited to preset swatches.
    val colors = listOf(
        "#E0B15A", "#FFFFFF", "#1DB954", "#64B5F6", "#B39DDB",
        "#FF6B6B", "#4ECDC4", "#101827", "#1B2635", "#334155"
    )
    var hexInput by remember(selected) { mutableStateOf(selected.uppercase()) }
    val candidate = hexInput.trim().uppercase().let { if (it.startsWith("#")) it else "#$it" }
    val validHex = candidate.matches(Regex("^#[0-9A-F]{6}$"))
    val previewColor = if (validHex) {
        runCatching { Color(android.graphics.Color.parseColor(candidate)) }.getOrDefault(Accent)
    } else Accent

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(editorText(title), color = UiText, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Row(
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
        ) {
            colors.forEach { hex ->
                val color = Color(android.graphics.Color.parseColor(hex))
                Box(
                    Modifier.size(27.dp).clip(RoundedCornerShape(50)).background(color)
                        .border(
                            if (selected.equals(hex, true)) 3.dp else 1.dp,
                            if (selected.equals(hex, true)) Accent else Color.White.copy(alpha = .35f),
                            RoundedCornerShape(50)
                        )
                        .clickable { hexInput = hex; onSelect(hex) }
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            OutlinedTextField(
                value = hexInput,
                onValueChange = { raw ->
                    val cleaned = raw.uppercase().filter { it == '#' || it in '0'..'9' || it in 'A'..'F' }.take(7)
                    hexInput = cleaned
                    val value = cleaned.trim().let { if (it.startsWith("#")) it else "#$it" }
                    if (value.matches(Regex("^#[0-9A-F]{6}$"))) onSelect(value)
                },
                label = { Text(if (EditorEnglish) "Custom HEX color" else "Warna HEX khusus") },
                supportingText = {
                    Text(
                        if (validHex) {
                            if (EditorEnglish) "Applied to the selected overlay." else "Diterapkan ke overlay yang dipilih."
                        } else {
                            if (EditorEnglish) "Enter 6 digits, for example #E0B15A." else "Masukkan 6 digit, contoh #E0B15A."
                        }
                    )
                },
                isError = hexInput.isNotBlank() && !validHex,
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(9.dp)).background(previewColor)
                    .border(1.dp, Color.White.copy(alpha = .45f), RoundedCornerShape(9.dp))
            )
        }
    }
}

@Composable
private fun RunningTextPreview(
    text: String, textSize: Float, textColor: String, speed: Float, direction: String,
    bold: Boolean, font: String, outline: Boolean = false, shadow: Boolean = false
) {
    val color = runCatching { Color(android.graphics.Color.parseColor(textColor)) }.getOrDefault(Color.White)
    BoxWithConstraints(
        Modifier.fillMaxSize().clipToBounds(),
        contentAlignment = if (direction.contains("atas", true) || direction.contains("bawah", true)) Alignment.TopCenter else Alignment.CenterStart
    ) {
        val density = LocalDensity.current.density
        val previewShadow = when {
            outline -> androidx.compose.ui.graphics.Shadow(
                Color.Black, androidx.compose.ui.geometry.Offset.Zero, with(LocalDensity.current) { 1.dp.toPx() }
            )
            shadow -> androidx.compose.ui.graphics.Shadow(
                Color.Black, androidx.compose.ui.geometry.Offset(1f, 1f), with(LocalDensity.current) { 3.dp.toPx() }
            )
            else -> null
        }
        val viewportWidthPx = with(LocalDensity.current) { maxWidth.toPx() }
        val viewportHeightPx = with(LocalDensity.current) { maxHeight.toPx() }
        val vertical = direction.contains("atas", true) || direction.contains("bawah", true)
        val estimatedTextWidthPx = text.length.coerceAtLeast(1) * textSize.coerceIn(8f, 96f) * density * .58f
        val estimatedTextHeightPx = textSize.coerceIn(8f, 96f) * density * 1.35f
        val travelPx = if (vertical) viewportHeightPx + estimatedTextHeightPx else viewportWidthPx + estimatedTextWidthPx
        val duration = (travelPx / (speed.coerceIn(1f, 100f) * density).coerceAtLeast(1f) * 1000f)
            .toInt().coerceIn(1800, 60000)
        val transition = rememberInfiniteTransition(label = "runningTextPreview")
        val progress by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(durationMillis = duration, easing = LinearEasing)),
            label = "runningText"
        )
        Text(
            text = text,
            color = color,
            fontSize = minOf(textSize.coerceIn(8f, 96f), (maxHeight.value * .68f).coerceAtLeast(8f)).sp,
            maxLines = 1,
            softWrap = false,
            overflow = androidx.compose.ui.text.style.TextOverflow.Clip,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            style = androidx.compose.ui.text.TextStyle(shadow = previewShadow),
            fontFamily = when (font) { "Serif" -> androidx.compose.ui.text.font.FontFamily.Serif; "Monospace" -> androidx.compose.ui.text.font.FontFamily.Monospace; "Sans Serif" -> androidx.compose.ui.text.font.FontFamily.SansSerif; else -> androidx.compose.ui.text.font.FontFamily.Default },
            modifier = Modifier.wrapContentWidth(unbounded = true).wrapContentHeight().graphicsLayer {
                when {
                    direction.equals("Diam", true) -> { translationX = 0f; translationY = 0f }
                    direction.equals("Kanan ke kiri", true) -> translationX = viewportWidthPx - (viewportWidthPx + size.width) * progress
                    direction.equals("Kiri ke kanan", true) -> translationX = -size.width + (viewportWidthPx + size.width) * progress
                    direction.equals("Atas ke bawah", true) -> translationY = -size.height + (viewportHeightPx + size.height) * progress
                    direction.equals("Bawah ke atas", true) -> translationY = viewportHeightPx - (viewportHeightPx + size.height) * progress
                    else -> translationX = viewportWidthPx - (viewportWidthPx + size.width) * progress
                }
            }
        )
    }
}

@Composable
private fun AppPermissionSettingsCard(language: String, refreshKey: Int) {
    val context = LocalContext.current
    val isEnglish = language == "en"
    var localRefresh by remember { mutableIntStateOf(refreshKey) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, refreshKey) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) localRefresh++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val micGranted = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
    val cameraGranted = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED
    val notificationsGranted = Build.VERSION.SDK_INT < 33 || androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
    val overlayGranted = android.provider.Settings.canDrawOverlays(context)
    val runtimeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        localRefresh++
        val denied = results.filterValues { !it }.keys
        if (denied.isNotEmpty()) {
            Toast.makeText(
                context,
                if (isEnglish) "Some permissions were not granted. You can enable them in Android App Info."
                else "Sebagian izin belum diberikan. Anda dapat mengaktifkannya melalui Info Aplikasi Android.",
                Toast.LENGTH_LONG
            ).show()
        }
    }
    fun requestRuntimePermissions() {
        val missing = buildList {
            if (!micGranted) add(android.Manifest.permission.RECORD_AUDIO)
            if (!cameraGranted) add(android.Manifest.permission.CAMERA)
            if (Build.VERSION.SDK_INT >= 33 && !notificationsGranted) add(android.Manifest.permission.POST_NOTIFICATIONS)
        }
        if (missing.isNotEmpty()) runtimeLauncher.launch(missing.toTypedArray())
    }
    fun openOverlaySettings() {
        if (Build.VERSION.SDK_INT >= 23) {
            runCatching {
                context.startActivity(
                    Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }.onFailure {
                Toast.makeText(
                    context,
                    if (isEnglish) "Unable to open overlay permission settings. Open Android App Info manually."
                    else "Tidak bisa membuka pengaturan overlay. Buka Info Aplikasi secara manual.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }
    @Composable
    fun permissionRow(title: String, description: String, granted: Boolean) {
        val statusColor = if (granted) Color(0xFF4AD991) else Accent
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(editorText(title), color = UiText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(description, color = Muted, fontSize = 11.sp)
            }
            Spacer(Modifier.width(8.dp))
            GeozenStatusPill(
                text = if (granted) (if (isEnglish) "ALLOWED" else "DIIZINKAN") else (if (isEnglish) "NEEDED" else "PERLU IZIN"),
                color = statusColor,
                showDot = true
            )
        }
    }
    GeozenCard(contentPadding = 14.dp, verticalSpacing = 8.dp) {
        Text(if (isEnglish) "App permissions" else "Izin Aplikasi", color = Accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text(
            if (isEnglish) "Grant permissions before using the related features. Android will show a system prompt where supported; special access opens Android Settings."
            else "Berikan izin sebelum memakai fitur terkait. Android akan menampilkan dialog sistem jika didukung; izin khusus akan membuka Pengaturan Android.",
            color = Muted, fontSize = 11.sp
        )
        permissionRow(if (isEnglish) "Camera" else "Kamera", if (isEnglish) "Used by Camera overlay sources in LIVE output." else "Dipakai oleh sumber overlay Kamera saat LIVE.", cameraGranted)
        permissionRow(if (isEnglish) "Microphone" else "Mikrofon", if (isEnglish) "Captures your voice during a broadcast." else "Menangkap suara Anda selama siaran.", micGranted)
        if (Build.VERSION.SDK_INT >= 33) permissionRow(if (isEnglish) "Notifications" else "Notifikasi", if (isEnglish) "Shows foreground LIVE/capture service status." else "Menampilkan status layanan LIVE dan capture.", notificationsGranted)
        permissionRow(if (isEnglish) "Display over other apps" else "Tampil di atas aplikasi lain", if (isEnglish) "Needed for the floating LIVE monitor." else "Diperlukan untuk monitor LIVE mengambang.", overlayGranted)
        Button(
            onClick = { requestRuntimePermissions() },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            enabled = !micGranted || !cameraGranted || !notificationsGranted
        ) {
            Icon(Icons.Default.Security, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (isEnglish) "Request app permissions" else "Minta izin aplikasi")
        }
        OutlinedButton(
            onClick = { openOverlaySettings() },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            enabled = !overlayGranted
        ) {
            Icon(Icons.Default.Layers, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (isEnglish) "Open overlay permission settings" else "Buka izin tampil di atas aplikasi lain")
        }
        Text(
            if (isEnglish) "Screen capture uses a separate Android system consent dialog when you start a supported capture/stream. It cannot be pre-approved by the app."
            else "Screen capture memakai dialog persetujuan sistem Android tersendiri saat Anda memulai capture/siaran yang didukung. Izin ini tidak bisa disetujui otomatis oleh aplikasi.",
            color = Muted, fontSize = 10.sp
        )
    }
}

@Composable
private fun GeozenFirstLaunchSetup(
    language: String,
    darkTheme: Boolean = true,
    accentColor: Color = Accent,
    tiktokConnected: Boolean,
    onTikTokLogin: () -> Unit,
    onLanguageChange: (String) -> Unit,
    onContinue: () -> Unit
) {
    val isEnglish = language == "en"
    GeozenTheme(darkTheme = darkTheme, accentColor = accentColor) {
        Surface(color = Bg, modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                GeozenBrandMark(size = 76.dp)
                Spacer(Modifier.height(16.dp))
                Text("GEOZEN", fontFamily = GeozenDisplayFont, color = accentColor, fontSize = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
                Text(
                    if (isEnglish) "Mobile LIVE Studio" else "Studio LIVE untuk Android",
                    color = UiText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(24.dp))
                GeozenCard(contentPadding = 18.dp, verticalSpacing = 14.dp) {
                    Text(
                        if (isEnglish) "Welcome to GEOZEN" else "Selamat datang di GEOZEN",
                        fontFamily = GeozenDisplayFont,
                        color = UiText, fontSize = 20.sp, fontWeight = FontWeight.Bold
                    )
                    Text(
                        if (isEnglish) "Choose your preferred language and configure your initial studio setup."
                        else "Pilih bahasa dan selesaikan pengaturan awal studio siaran Anda.",
                        color = Muted, fontSize = 13.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        FilterChip(
                            selected = language == "id",
                            onClick = { onLanguageChange("id") },
                            label = { Text("Bahasa Indonesia") },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        )
                        FilterChip(
                            selected = language == "en",
                            onClick = { onLanguageChange("en") },
                            label = { Text("English") },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        )
                    }
                    HorizontalDivider(color = Muted.copy(alpha = 0.2f))
                    if (tiktokConnected) {
                        GeozenStatusPill(
                            text = if (isEnglish) "TIKTOK CONNECTED" else "TIKTOK TERHUBUNG",
                            color = Color(0xFF4AD991),
                            showDot = true
                        )
                    } else {
                        OutlinedButton(
                            onClick = onTikTokLogin,
                            enabled = BuildConfig.GEOZEN_OAUTH_BASE_URL.trim().startsWith("https://"),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Text(if (isEnglish) "Connect TikTok (optional)" else "Login TikTok (opsional)")
                        }
                        Text(
                            if (isEnglish) "You can connect now or do it later from Account Management."
                            else "Anda dapat menghubungkan sekarang atau nanti lewat Manajemen Akun.",
                            color = Muted,
                            fontSize = 11.sp
                        )
                    }
                    Text(
                        if (isEnglish) "Screen capture permission is requested only when you add or re-authorize a capture source in Editor."
                        else "Izin perekaman layar hanya diminta saat Anda menambahkan atau memperbarui izin sumber capture di Editor.",
                        color = Muted, fontSize = 11.sp
                    )
                }
                Spacer(Modifier.height(18.dp))
                Button(
                    onClick = onContinue,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("finish_setup_button")
                ) {
                    Text(
                        if (isEnglish) "Finish setup" else "Selesaikan setup",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
