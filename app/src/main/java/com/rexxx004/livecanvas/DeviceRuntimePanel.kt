package com.geozen.live

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.app.ActivityManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private data class RuntimeDeviceStatus(
    val availableRamMb: Long,
    val totalRamMb: Long,
    val batteryTemperatureC: Float?,
    val thermalLabel: String,
    val thermalWarning: Boolean
)

private fun readRuntimeDeviceStatus(context: Context, language: String): RuntimeDeviceStatus {
    val english = language == "en"
    val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val memory = ActivityManager.MemoryInfo()
    activityManager.getMemoryInfo(memory)

    val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val rawTemperature = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
    val batteryTemperature = if (rawTemperature > 0) rawTemperature / 10f else null

    var thermalLabel = if (english) "Unavailable" else "Tidak tersedia"
    var thermalWarning = false
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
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
    val english = language == "en"
    var status by remember(language) { mutableStateOf(readRuntimeDeviceStatus(context, language)) }

    LaunchedEffect(context, language) {
        while (true) {
            status = readRuntimeDeviceStatus(context, language)
            delay(5_000)
        }
    }

    val lowMemory = status.availableRamMb < 700L
    val hotBattery = (status.batteryTemperatureC ?: 0f) >= 42f
    val warning = status.thermalWarning || lowMemory || hotBattery
    val panelColor = if (warning) Color(0xFF3A3020) else Color(0xFF202938)
    val titleColor = if (warning) Color(0xFFFFC16B) else Color(0xFFE0B15A)

    Surface(color = panelColor, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(if (english) "DEVICE HEALTH" else "KONDISI HP SAAT INI", color = titleColor, fontSize = 10.sp)
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(if (english) "Available RAM" else "RAM tersedia", color = Color.White, fontSize = 10.sp)
                Text("${status.availableRamMb} MB / ${status.totalRamMb} MB", color = Color.White, fontSize = 10.sp)
            }
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(if (english) "Android thermal status" else "Status termal Android", color = Color.White, fontSize = 10.sp)
                Text(status.thermalLabel, color = if (status.thermalWarning) titleColor else Color.White, fontSize = 10.sp)
            }
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(if (english) "Battery temperature" else "Suhu baterai", color = Color.White, fontSize = 10.sp)
                Text(status.batteryTemperatureC?.let { String.format(java.util.Locale.US, "%.1f°C", it) } ?: if (english) "Unavailable" else "Tidak tersedia", color = if (hotBattery) titleColor else Color.White, fontSize = 10.sp)
            }
            if (warning) {
                Text(
                    if (english) "The device shows elevated thermal or memory pressure. Lower resolution/FPS and close demanding apps before going LIVE."
                    else "HP menunjukkan beban suhu atau memori. Turunkan resolusi/FPS dan tutup aplikasi berat sebelum LIVE.",
                    color = Color.White, fontSize = 9.sp
                )
            } else {
                Text(
                    if (english) "No system warning is reported. This does not measure encoder FPS or device surface temperature."
                    else "Belum ada peringatan dari sistem. Ini bukan pengukuran FPS encoder atau suhu permukaan perangkat.",
                    color = Color(0xFFB7C1D0), fontSize = 9.sp
                )
            }
            Text(
                if (english) "Refreshes every 5 seconds while this panel is open."
                else "Diperbarui tiap 5 detik saat panel ini terbuka.",
                color = Color(0xFF929DB0), fontSize = 8.sp
            )
        }
    }
}
