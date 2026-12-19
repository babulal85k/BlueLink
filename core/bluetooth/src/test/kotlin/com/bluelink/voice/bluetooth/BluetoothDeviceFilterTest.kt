package com.bluelink.voice.bluetooth

import com.bluelink.voice.common.Constants
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class BluetoothDeviceFilterTest {

    private val a2dpSinkUuid = UUID.fromString("0000110b-0000-1000-8000-00805f9b34fb")
    private val headsetUuid = UUID.fromString("00001108-0000-1000-8000-00805f9b34fb")
    private val a2dpSourceUuid = UUID.fromString("0000110a-0000-1000-8000-00805f9b34fb")
    private val obexPushUuid = UUID.fromString("00001105-0000-1000-8000-00805f9b34fb")
    private val hfpGatewayUuid = UUID.fromString("0000111f-0000-1000-8000-00805f9b34fb")

    @Test
    fun compatiblePhonesTabletsAndWearWatches_areIncluded() {
        assertTrue(
            BluetoothDeviceFilter.isCompatiblePeer(
                name = "Pixel 9 Pro",
                address = "AA:BB:CC:11:22:01",
                majorDeviceClass = BluetoothDeviceFilter.MAJOR_PHONE,
                deviceClass = BluetoothDeviceFilter.MAJOR_PHONE,
                deviceType = BluetoothDeviceFilter.DEVICE_TYPE_DUAL,
                uuids = listOf(a2dpSourceUuid, obexPushUuid, hfpGatewayUuid)
            )
        )

        assertTrue(
            BluetoothDeviceFilter.isCompatiblePeer(
                name = "OnePlus 13",
                address = "AA:BB:CC:11:22:02",
                majorDeviceClass = BluetoothDeviceFilter.MAJOR_PHONE,
                deviceClass = BluetoothDeviceFilter.MAJOR_PHONE,
                deviceType = BluetoothDeviceFilter.DEVICE_TYPE_CLASSIC
            )
        )

        assertTrue(
            BluetoothDeviceFilter.isCompatiblePeer(
                name = "Galaxy Tab S9",
                address = "AA:BB:CC:11:22:03",
                majorDeviceClass = BluetoothDeviceFilter.MAJOR_COMPUTER,
                deviceClass = BluetoothDeviceFilter.MAJOR_COMPUTER,
                deviceType = BluetoothDeviceFilter.DEVICE_TYPE_DUAL
            )
        )

        assertTrue(
            BluetoothDeviceFilter.isCompatiblePeer(
                name = "Pixel Watch 3",
                address = "AA:BB:CC:11:22:04",
                majorDeviceClass = BluetoothDeviceFilter.MAJOR_WEARABLE,
                deviceClass = BluetoothDeviceFilter.DEVICE_WEARABLE_WRIST_WATCH,
                deviceType = BluetoothDeviceFilter.DEVICE_TYPE_DUAL
            )
        )
    }

    @Test
    fun earbudsHeadphonesSpeakersAndAccessories_areExcluded() {
        // Standard AUDIO_VIDEO class (AirPods, headphones, speakers)
        assertFalse(
            BluetoothDeviceFilter.isCompatiblePeer(
                name = "AirPods Pro",
                address = "AA:BB:CC:22:00:01",
                majorDeviceClass = BluetoothDeviceFilter.MAJOR_AUDIO_VIDEO,
                deviceClass = BluetoothDeviceFilter.MAJOR_AUDIO_VIDEO,
                deviceType = BluetoothDeviceFilter.DEVICE_TYPE_DUAL,
                uuids = listOf(a2dpSinkUuid, headsetUuid)
            )
        )

        // Earbuds reporting UNCATEGORIZED class
        assertFalse(
            BluetoothDeviceFilter.isCompatiblePeer(
                name = "Galaxy Buds2 Pro",
                address = "AA:BB:CC:22:00:02",
                majorDeviceClass = BluetoothDeviceFilter.MAJOR_UNCATEGORIZED,
                deviceClass = BluetoothDeviceFilter.MAJOR_UNCATEGORIZED,
                deviceType = BluetoothDeviceFilter.DEVICE_TYPE_DUAL
            )
        )

        assertFalse(
            BluetoothDeviceFilter.isCompatiblePeer(
                name = "boAt Airdopes 141",
                address = "AA:BB:CC:22:00:03",
                majorDeviceClass = BluetoothDeviceFilter.MAJOR_MISC,
                deviceClass = BluetoothDeviceFilter.MAJOR_MISC,
                deviceType = BluetoothDeviceFilter.DEVICE_TYPE_CLASSIC
            )
        )

        assertFalse(
            BluetoothDeviceFilter.isCompatiblePeer(
                name = "WH-1000XM5",
                address = "AA:BB:CC:22:00:04",
                majorDeviceClass = null,
                deviceClass = null,
                deviceType = BluetoothDeviceFilter.DEVICE_TYPE_DUAL,
                uuids = listOf(a2dpSinkUuid)
            )
        )

        assertFalse(
            BluetoothDeviceFilter.isCompatiblePeer(
                name = "JBL Flip 6",
                address = "AA:BB:CC:22:00:05",
                majorDeviceClass = BluetoothDeviceFilter.MAJOR_UNCATEGORIZED,
                deviceClass = BluetoothDeviceFilter.MAJOR_UNCATEGORIZED,
                deviceType = BluetoothDeviceFilter.DEVICE_TYPE_CLASSIC
            )
        )

        // Keyboard / Mouse / Printer / Fitness band / BLE-only
        assertFalse(
            BluetoothDeviceFilter.isCompatiblePeer(
                name = "Logitech MX Keys",
                address = "AA:BB:CC:22:00:06",
                majorDeviceClass = BluetoothDeviceFilter.MAJOR_PERIPHERAL,
                deviceClass = BluetoothDeviceFilter.MAJOR_PERIPHERAL,
                deviceType = BluetoothDeviceFilter.DEVICE_TYPE_DUAL
            )
        )

        assertFalse(
            BluetoothDeviceFilter.isCompatiblePeer(
                name = "Mi Band 8",
                address = "AA:BB:CC:22:00:07",
                majorDeviceClass = BluetoothDeviceFilter.MAJOR_WEARABLE,
                deviceClass = BluetoothDeviceFilter.DEVICE_WEARABLE_WRIST_WATCH,
                deviceType = BluetoothDeviceFilter.DEVICE_TYPE_DUAL
            )
        )

        assertFalse(
            BluetoothDeviceFilter.isCompatiblePeer(
                name = "BLE Sensor",
                address = "AA:BB:CC:22:00:08",
                majorDeviceClass = BluetoothDeviceFilter.MAJOR_PHONE,
                deviceClass = BluetoothDeviceFilter.MAJOR_PHONE,
                deviceType = BluetoothDeviceFilter.DEVICE_TYPE_LE
            )
        )

        // Generic uncategorized accessory with only A2DP sink UUID
        assertFalse(
            BluetoothDeviceFilter.isCompatiblePeer(
                name = "My Audio Device",
                address = "AA:BB:CC:22:00:09",
                majorDeviceClass = BluetoothDeviceFilter.MAJOR_UNCATEGORIZED,
                deviceClass = BluetoothDeviceFilter.MAJOR_UNCATEGORIZED,
                deviceType = BluetoothDeviceFilter.DEVICE_TYPE_CLASSIC,
                uuids = listOf(a2dpSinkUuid, headsetUuid)
            )
        )
    }

    @Test
    fun uncategorizedPhoneWithPeerUuidsOrBlueLinkUuid_isIncluded() {
        assertTrue(
            BluetoothDeviceFilter.isCompatiblePeer(
                name = "Redmi Note 14",
                address = "AA:BB:CC:33:00:01",
                majorDeviceClass = BluetoothDeviceFilter.MAJOR_UNCATEGORIZED,
                deviceClass = BluetoothDeviceFilter.MAJOR_UNCATEGORIZED,
                deviceType = BluetoothDeviceFilter.DEVICE_TYPE_DUAL,
                uuids = listOf(obexPushUuid, a2dpSourceUuid)
            )
        )

        assertTrue(
            BluetoothDeviceFilter.isCompatiblePeer(
                name = "Custom Peer",
                address = "AA:BB:CC:33:00:02",
                majorDeviceClass = BluetoothDeviceFilter.MAJOR_UNCATEGORIZED,
                deviceClass = BluetoothDeviceFilter.MAJOR_UNCATEGORIZED,
                deviceType = BluetoothDeviceFilter.DEVICE_TYPE_CLASSIC,
                uuids = listOf(Constants.BLUELINK_UUID)
            )
        )

        assertTrue(
            BluetoothDeviceFilter.isCompatiblePeer(
                name = "Verified Peer",
                address = "AA:BB:CC:33:00:03",
                majorDeviceClass = BluetoothDeviceFilter.MAJOR_UNCATEGORIZED,
                deviceClass = BluetoothDeviceFilter.MAJOR_UNCATEGORIZED,
                deviceType = BluetoothDeviceFilter.DEVICE_TYPE_CLASSIC,
                isKnownBlueLinkPeer = true
            )
        )
    }
}
