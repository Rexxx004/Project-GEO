package com.geozen.live.audio

import android.media.AudioDeviceInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioDeviceSelectorTest {
    @Test
    fun acceptsSupportedWiredUsbAndBluetoothInputs() {
        val supportedTypes = listOf(
            AudioDeviceInfo.TYPE_BUILTIN_MIC,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        )

        supportedTypes.forEach { type ->
            assertTrue("Expected input type $type to be supported", AudioDeviceSelector.isSupportedInputType(type))
        }
    }

    @Test
    fun rejectsOutputOnlyAndUnknownDeviceTypes() {
        assertFalse(AudioDeviceSelector.isSupportedInputType(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER))
        assertFalse(AudioDeviceSelector.isSupportedInputType(Int.MIN_VALUE))
    }
}
