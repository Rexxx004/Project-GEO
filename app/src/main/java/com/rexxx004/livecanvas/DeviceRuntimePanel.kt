package com.geozen.live

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeviceThermostat
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geozen.live.ui.components.GeozenStatusPill
import com.geozen.live.ui.theme.GeozenMonoFont
import com.geozen.live.ui.theme.LocalGeozenPalette
import kotlinx.coroutines.delay
import java.util.Locale

private data class RuntimeDeviceStatus(
    val availableRamMb: Long,
    val totalRamMb: Long,
    val batteryTemperatureC: Float?,
    val thermalLabel: String,
    val thermalWarning: Boolean
)

private fun readRuntimeDeviceStatus(context: Context, language: String): RuntimeDeviceStatus {
    val english = language == "en"
    val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val memory = ActivityManager.MemoryInfo()
    activityManager?.getMemoryInfo(memory)

    val batteryIntent = runCatching {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull()
    val rawTemperature = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
    val batteryTemperature = if (rawTemperature > 0) rawTemperature / 10f else null

    var thermalLabel = if (english) "Unavailable" else "Tidak tersedia"
    var thermalWarning = false
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (powerManager != null) {
            val status = powerManager.currentThermalStatus
            thermalLabel = when (status) {
                PowerManager.THERMAL_STATUS_NONE -> "Normal"
                PowerManager.THERMAL_STATUS_LIGHT -> if (english) "Light" else "Ringan"
                PowerManager.THERMAL_STATUS_MODERATE -> if (english) "Moderate" else "Sedang"
                PowerManager.THERMAL_STATUS_SEVERE -> if (english) "Severe" else "Berat"
                PowerManager.THERMAL_STATUS_CRITICAL -> if (english) "Critical" else "Kritis"
                PowerManager.THERMAL_STATUS_EMERGENCY -> if (english) "Emergency" else "Darurat"
                PowerManager.THERMAL_STATUS_SHUTDOWN -> "Shutdown"
                else -> if (english) "Unknown" else "Tidak diketahui"
            }
            thermalWarning = status >= PowerManager.THERMAL_STATUS_MODERATE
        }
    }

    return RuntimeDeviceStatus(
        availableRamMb = memory.availMem / (1024L * 1024L),
        totalRamMb = memory.totalMem / (1024L * 1024L),
        batteryTemperatureC = batteryTemperature,
        thermalLabel = thermalLabel,
        thermalWarning = thermalWarning
    )
}

@Composable
internal fun DeviceRuntimePanel(language: String) {
    val context = LocalContext.current
    val palette = LocalGeozenPalette.current
    val english = language == "en"
    var status by remember(language) { mutableStateOf(readRuntimeDeviceStatus(context, language)) }

    LaunchedEffect(context, language) {
        while (true) {
            status = readRuntimeDeviceStatus(context, language)
            delay(5_000)
        }
    }

    val lowMemory = status.totalRamMb > 0L && status.availableRamMb < 700L
    val hotBattery = (status.batteryTemperatureC ?: 0f) >= 42f
    val warning = status.thermalWarning || lowMemory || hotBattery
    val panelColor = if (warning) palette.warningContainer else palette.panel
    val titleColor = if (warning) palette.warning else palette.accent
    val borderColor = if (warning) palette.warning.copy(alpha = 0.45f) else palette.border.copy(alpha = 0.72f)

    Surface(
        color = panelColor,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (warning) Icons.Default.Warning else Icons.Default.Memory,
                    contentDescription = null,
                    tint = titleColor,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (english) "DEVICE HEALTH" else "KONDISI HP SAAT INI",
                    style = MaterialTheme.typography.labelMedium,
                    color = titleColor,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                GeozenStatusPill(
                    text = if (warning) (if (english) "CHECK" else "PERLU CEK") else "OK",
                    color = if (warning) palette.warning else palette.success,
                    showDot = true
                )
            }
            HorizontalDivider(color = palette.divider)
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(
                    if (english) "Available RAM" else "RAM tersedia",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted
                )
                Text(
                    "${status.availableRamMb} / ${status.totalRamMb} MB",
                    fontFamily = GeozenMonoFont,
                    color = if (lowMemory) titleColor else palette.text,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(
                    if (english) "Android thermal status" else "Status termal Android",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted
                )
                Text(
                    status.thermalLabel,
                    fontFamily = GeozenMonoFont,
                    color = if (status.thermalWarning) titleColor else palette.text,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.DeviceThermostat, null, tint = palette.muted, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (english) "Battery temperature" else "Suhu baterai",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted
                    )
                }
                Text(
                    status.batteryTemperatureC?.let { String.format(Locale.US, "%.1f°C", it) }
                        ?: if (english) "Unavailable" else "Tidak tersedia",
                    fontFamily = GeozenMonoFont,
                    color = if (hotBattery) titleColor else palette.text,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Text(
                if (warning) {
                    if (english) "Elevated thermal or memory pressure detected. Lower resolution/FPS and close heavy apps before going LIVE."
                    else "HP menunjukkan beban suhu atau memori. Turunkan resolusi/FPS dan tutup aplikasi berat sebelum LIVE."
                } else {
                    if (english) "No system warning reported. Refreshes every 5 seconds while open."
                    else "Belum ada peringatan sistem. Diperbarui tiap 5 detik saat panel terbuka."
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (warning) palette.text else palette.muted
            )
        }
    }
}
