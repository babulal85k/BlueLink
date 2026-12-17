package com.bluelink.voice.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import com.bluelink.voice.common.Constants
import java.util.Locale
import java.util.UUID

/**
 * Filters Bluetooth devices so BlueLink only displays and connects to peer-capable devices
 * (phones, tablets, Wear OS watches, or devices advertising BlueLink) rather than audio
 * peripherals such as earbuds, headphones, speakers, car kits, keyboards, or mice.
 */
object BluetoothDeviceFilter {

    // BluetoothClass.Device.Major constants (mirrored for JVM unit testability)
    const val MAJOR_MISC = 0x0000
    const val MAJOR_COMPUTER = 0x0100
    const val MAJOR_PHONE = 0x0200
    const val MAJOR_NETWORKING = 0x0300
    const val MAJOR_AUDIO_VIDEO = 0x0400
    const val MAJOR_PERIPHERAL = 0x0500
    const val MAJOR_IMAGING = 0x0600
    const val MAJOR_WEARABLE = 0x0700
    const val MAJOR_TOY = 0x0800
    const val MAJOR_HEALTH = 0x0900
    const val MAJOR_UNCATEGORIZED = 0x1F00

    const val DEVICE_WEARABLE_WRIST_WATCH = 0x0704

    const val DEVICE_TYPE_UNKNOWN = 0
    const val DEVICE_TYPE_CLASSIC = 1
    const val DEVICE_TYPE_LE = 2
    const val DEVICE_TYPE_DUAL = 3

    // SDP UUID 16-bit prefixes indicating a peer-capable mobile/tablet/watch host
    private val PEER_CAPABLE_SHORT_UUIDS = setOf(
        "00001105", // OBEX Object Push
        "0000110a", // A2DP Audio Source
        "00001112", // Headset Audio Gateway
        "00001115", // PANU
        "00001116", // NAP
        "0000111f", // Handsfree Audio Gateway
        "0000112f", // PBAP Server
        "00001132"  // MAP Server
    )

    // SDP UUID 16-bit prefixes indicating audio/HID/wearable accessories only
    private val ACCESSORY_ONLY_SHORT_UUIDS = setOf(
        "00001108", // Headset (HSP)
        "0000110b", // A2DP Audio Sink (earbuds, headphones, speakers)
        "0000110c", // AVRCP Target
        "0000110e", // AVRCP
        "0000110f", // AVRCP Controller
        "0000111e", // Handsfree unit (headsets, car kits)
        "00001124", // HID (keyboards, mice, gamepads)
        "00001131", // Headset HS
        "00001812", // BLE HID
        "0000184e", // LE Audio ASCS
        "00001850", // LE Audio PACS
        "00001853", // LE Audio CAS
        "00001844"  // LE Audio VCS
    )

    private val NON_PEER_MAJOR_CLASSES = setOf(
        MAJOR_AUDIO_VIDEO,
        MAJOR_PERIPHERAL,
        MAJOR_IMAGING,
        MAJOR_HEALTH,
        MAJOR_TOY,
        MAJOR_NETWORKING
    )

    // Unambiguous audio accessory, peripheral, TV, car-kit, and fitness-band product keywords
    private val ACCESSORY_NAME_REGEX = Regex(
        pattern = "\\b(" +
            "airpods?|airdopes?|earbuds?|earphones?|headphones?|headsets?|earpiece|neckband|" +
            "buds\\d*|tws|pods\\d*|freebuds|powerbeats|beats|soundcore|rockerz|bullets|enco|" +
            "quietcomfort|qc\\d+|wh-\\d+|wf-\\d+|wi-\\d+|" +
            "speakers?|soundbar|subwoofer|boombox|jbl|bose|marshall|skullcandy|sennheiser|boat|boult|" +
            "keyboard|mouse|trackpad|gamepad|joystick|controller|stylus|pencil|printer|scanner|" +
            "hands-?free|car\\s*(audio|kit|bt|stereo|multimedia)|my\\s*car|obd-?ii?|dashcam|" +
            "smart\\s*tv|android\\s*tv|fire\\s*tv|chromecast|" +
            "mi\\s*band|smart\\s*band|fitbit|whoop|oura" +
            ")\\b",
        option = RegexOption.IGNORE_CASE
    )

    @SuppressLint("MissingPermission")
    fun isCompatiblePeer(
        device: BluetoothDevice,
        intentBluetoothClass: BluetoothClass? = null,
        knownBlueLinkAddresses: Set<String> = emptySet()
    ): Boolean {
        val address = device.address ?: return false
        val name = try {
            device.name
        } catch (_: SecurityException) {
            null
        }
        val btClass = intentBluetoothClass ?: try {
            device.bluetoothClass
        } catch (_: SecurityException) {
            null
        }
        val deviceType = try {
            device.type
        } catch (_: SecurityException) {
            DEVICE_TYPE_UNKNOWN
        }
        val uuids = try {
            device.uuids?.mapNotNull { it?.uuid }.orEmpty()
        } catch (_: SecurityException) {
            emptyList()
        }

        return isCompatiblePeer(
            name = name,
            address = address,
            majorDeviceClass = btClass?.majorDeviceClass,
            deviceClass = btClass?.deviceClass,
            deviceType = deviceType,
            uuids = uuids,
            isKnownBlueLinkPeer = address in knownBlueLinkAddresses
        )
    }

    /**
     * Pure JVM-testable compatibility check.
     */
    fun isCompatiblePeer(
        name: String?,
        address: String,
        majorDeviceClass: Int?,
        deviceClass: Int?,
        deviceType: Int = DEVICE_TYPE_UNKNOWN,
        uuids: List<UUID> = emptyList(),
        isKnownBlueLinkPeer: Boolean = false
    ): Boolean {
        if (address.isBlank()) return false

        // 1. Always allow devices already verified/connected in BlueLink or advertising BlueLink UUID
        if (isKnownBlueLinkPeer || uuids.any { it == Constants.BLUELINK_UUID }) {
            return true
        }

        // 2. Pure BLE-only devices cannot establish Classic RFCOMM call/chat links
        if (deviceType == DEVICE_TYPE_LE) {
            return false
        }

        // 3. Explicitly reject audio/video, HID peripheral, imaging, health, toy, and networking classes
        if (majorDeviceClass != null && majorDeviceClass in NON_PEER_MAJOR_CLASSES) {
            return false
        }

        // 4. Reject obvious audio/peripheral/car/band accessories by name
        if (hasAccessoryName(name)) {
            return false
        }

        val shortUuids = uuids.map { it.toString().lowercase(Locale.US).take(8) }
        val hasPeerUuid = shortUuids.any { it in PEER_CAPABLE_SHORT_UUIDS }
        val hasAccessoryUuid = shortUuids.any { it in ACCESSORY_ONLY_SHORT_UUIDS }

        // 5. Phones are always compatible peers (unless somehow advertising only accessory sink profiles)
        if (majorDeviceClass == MAJOR_PHONE) {
            return !hasAccessoryUuid || hasPeerUuid
        }

        // 6. Tablets / PCs (COMPUTER major class) are compatible unless accessory-only
        if (majorDeviceClass == MAJOR_COMPUTER) {
            return !hasAccessoryUuid || hasPeerUuid
        }

        // 7. Wearables: only allow wrist watches (Wear OS), excluding glasses/helmets/pagers/etc.
        if (majorDeviceClass == MAJOR_WEARABLE) {
            if (deviceClass == DEVICE_WEARABLE_WRIST_WATCH) {
                return !hasAccessoryUuid || hasPeerUuid
            }
            return false
        }

        // 8. Uncategorized / Misc / Unknown class: require peer-capable SDP profiles
        return hasPeerUuid
    }

    fun hasAccessoryName(name: String?): Boolean {
        val trimmed = name?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        return ACCESSORY_NAME_REGEX.containsMatchIn(trimmed)
    }
}
