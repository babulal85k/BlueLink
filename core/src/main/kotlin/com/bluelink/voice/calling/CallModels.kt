package com.bluelink.voice.calling

import com.bluelink.voice.common.BluetoothDeviceModel

enum class CallMode(val id: Byte) {
    FULL_DUPLEX(0x01),
    PUSH_TO_TALK(0x02);

    companion object {
        fun fromId(id: Byte): CallMode = if (id == PUSH_TO_TALK.id) PUSH_TO_TALK else FULL_DUPLEX
    }
}

enum class PttState {
    IDLE,
    LOCAL_TALKING,
    REMOTE_TALKING
}

/**
 * Explicit 9-state calling state machine per BlueLink specification:
 * DISCONNECTED -> CONNECTED -> IDLE -> INCOMING / OUTGOING -> NEGOTIATING -> ACTIVE -> ENDING -> RECONNECTING
 */
sealed interface CallSessionState {
    data object Disconnected : CallSessionState
    data class Connected(val device: BluetoothDeviceModel) : CallSessionState
    data class Idle(val device: BluetoothDeviceModel) : CallSessionState
    data class Incoming(val device: BluetoothDeviceModel, val mode: CallMode) : CallSessionState
    data class Outgoing(val device: BluetoothDeviceModel, val mode: CallMode) : CallSessionState
    data class Negotiating(val device: BluetoothDeviceModel, val mode: CallMode) : CallSessionState
    data class Active(
        val device: BluetoothDeviceModel,
        val mode: CallMode,
        val startTimeMs: Long,
        val isMuted: Boolean = false,
        val isSpeakerOn: Boolean = true,
        val pttState: PttState = PttState.IDLE
    ) : CallSessionState
    data class Ending(val reason: String) : CallSessionState
    data class Reconnecting(val device: BluetoothDeviceModel, val attempt: Int) : CallSessionState
}
