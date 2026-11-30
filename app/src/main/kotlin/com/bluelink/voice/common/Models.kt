package com.bluelink.voice.common

data class BluetoothDeviceModel(
    val name: String,
    val address: String,
    val isBonded: Boolean = false,
    val isConnected: Boolean = false,
    val rssi: Short? = null
)

sealed interface BluetoothConnectionState {
    data object Disconnected : BluetoothConnectionState
    data object Listening : BluetoothConnectionState
    data class Connecting(val deviceName: String, val address: String) : BluetoothConnectionState
    data class Connected(val device: BluetoothDeviceModel) : BluetoothConnectionState
}

sealed interface CallState {
    data object Idle : CallState
    data class Outgoing(val device: BluetoothDeviceModel) : CallState
    data class Incoming(val device: BluetoothDeviceModel) : CallState
    data class InCall(
        val device: BluetoothDeviceModel,
        val startTimeMs: Long,
        val isMuted: Boolean = false,
        val isSpeakerOn: Boolean = true
    ) : CallState
    data class Ended(val reason: String) : CallState
}

data class CallStatistics(
    val packetsSent: Long = 0L,
    val packetsReceived: Long = 0L,
    val bytesSent: Long = 0L,
    val bytesReceived: Long = 0L,
    val localAudioLevel: Float = 0f,
    val remoteAudioLevel: Float = 0f,
    val callDurationSeconds: Long = 0L
)
