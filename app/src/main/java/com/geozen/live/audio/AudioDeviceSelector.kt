package com.geozen.live.audio

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

/** Safe input-device selection. Android remains the final authority on routing. */
object AudioDeviceSelector {
    fun availableInputs(context: Context): List<AudioDeviceInfo> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return emptyList()
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return emptyList()
        return manager.getDevices(AudioManager.GET_DEVICES_INPUTS).filter { isSupportedInputType(it.type) }
    }

    fun resolvePreferred(
        context: Context,
        savedId: Int,
        savedType: Int = -1,
        savedName: String = ""
    ): AudioDeviceInfo? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return null
        if (savedId < 0 && savedType < 0) return null
        val inputs = availableInputs(context)
        if (savedId >= 0) inputs.firstOrNull { it.id == savedId }?.let { return it }
        if (savedType >= 0) {
            inputs.firstOrNull {
                it.type == savedType && (savedName.isBlank() || it.productName.toString().equals(savedName, true))
            }?.let { return it }
        }
        return inputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
    }

    fun isSupportedInputType(type: Int): Boolean {
        if (type in setOf(
                AudioDeviceInfo.TYPE_BUILTIN_MIC,
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_USB_DEVICE,
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO
            )
        ) return true
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            type == AudioDeviceInfo.TYPE_BLE_HEADSET
    }
}
