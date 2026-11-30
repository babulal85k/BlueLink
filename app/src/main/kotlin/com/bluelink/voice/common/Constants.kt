package com.bluelink.voice.common

import java.util.UUID

object Constants {
    const val APP_NAME = "BlueLink"
    const val SERVICE_NAME = "BlueLinkVoiceCall"

    // Standard dedicated UUID for BlueLink RFCOMM communication
    val BLUELINK_UUID: UUID = UUID.fromString("fa87c0d0-afac-11de-8a39-0800200c9a66")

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

    // Notification channel
    const val NOTIFICATION_CHANNEL_ID = "bluelink_call_channel"
    const val NOTIFICATION_ID = 1001
}
