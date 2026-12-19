package com.bluelink.voice.common

import java.util.UUID

object Constants {
    const val APP_NAME = "BlueLink"
    const val SERVICE_NAME = "BlueLinkVoiceCall"

    // Standard dedicated UUID for BlueLink 1-to-1 RFCOMM communication (shared across Free & Pro)
    val BLUELINK_UUID: UUID = UUID.fromString("fa87c0d0-afac-11de-8a39-0800200c9a66")

    // Dedicated secondary RFCOMM UUID for BlueLink Pro multi-peer group hosting
    const val PRO_GROUP_SERVICE_NAME = "BlueLinkProGroupHub"
    val BLUELINK_PRO_GROUP_UUID: UUID = UUID.fromString("fa87c0d0-afac-11de-8a39-0800200c9a67")

    // Protocol header magic bytes: 'B', 'L'
    const val MAGIC_BYTE_1: Byte = 0x42
    const val MAGIC_BYTE_2: Byte = 0x4C

    // Audio configuration: 16 kHz, Mono, 16-bit PCM, 20ms frames
    const val AUDIO_SAMPLE_RATE = 16000
    const val AUDIO_CHANNELS = 1
    const val AUDIO_FRAME_DURATION_MS = 20
    const val AUDIO_FRAME_SAMPLES = (AUDIO_SAMPLE_RATE * AUDIO_FRAME_DURATION_MS) / 1000 // 320 samples
    const val AUDIO_FRAME_BYTES = AUDIO_FRAME_SAMPLES * 2 // 640 bytes PCM

    // Opus encoder settings
    const val OPUS_BITRATE = 20000 // 20 kbps (superb voice quality, minimal Bluetooth bandwidth)
    const val OPUS_COMPLEXITY = 4  // Balanced quality & CPU efficiency for mobile

    // Heartbeat & Connection Watchdog
    const val HEARTBEAT_INTERVAL_MS = 1500L
    const val HEARTBEAT_TIMEOUT_MS = 6000L

    // Notification channels & IDs
    const val NOTIFICATION_CHANNEL_ID = "bluelink_call_channel"
    const val SERVICE_NOTIFICATION_CHANNEL_ID = "bluelink_service_channel"
    const val INCOMING_CALL_CHANNEL_ID = "bluelink_incoming_call_channel"
    const val FIND_NOTIFICATION_CHANNEL_ID = "bluelink_find_channel"
    const val NOTIFICATION_ID = 1001
    const val INCOMING_CALL_NOTIFICATION_ID = 1003
    const val FIND_NOTIFICATION_ID = 1004

    // Find Friends & Family configuration
    val FIND_BLE_SERVICE_UUID: UUID = UUID.fromString("0000B10E-0000-1000-8000-00805F9B34FB")
    const val LOCATION_STALE_THRESHOLD_MS = 20_000L
    const val LOCATION_POOR_ACCURACY_METERS = 35f
    const val LOCATION_UPDATE_ACTIVE_MS = 2_000L
    const val LOCATION_UPDATE_BATTERY_SAVER_MS = 8_000L
    const val LOCATION_MIN_DISTANCE_METERS = 1.5f
}
