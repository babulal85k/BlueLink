package com.bluelink.voice.calling

import com.bluelink.voice.common.BluetoothDeviceModel
import com.bluelink.voice.protocol.MessageType
import com.bluelink.voice.protocol.SessionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * High-level state machine controller for BlueLink calls.
 * Enforces valid state transitions across the 9 states:
 * DISCONNECTED -> CONNECTED -> IDLE -> INCOMING / OUTGOING -> NEGOTIATING -> ACTIVE -> ENDING -> RECONNECTING
 */
class CallController(
    private val sessionManagerProvider: () -> SessionManager?,
    val pttController: PushToTalkController
) {

    private val _callSessionState = MutableStateFlow<CallSessionState>(CallSessionState.Disconnected)
    val callSessionState: StateFlow<CallSessionState> = _callSessionState.asStateFlow()

    @Synchronized
    fun onBluetoothConnected(device: BluetoothDeviceModel) {
        _callSessionState.value = CallSessionState.Connected(device)
        _callSessionState.value = CallSessionState.Idle(device)
    }

    @Synchronized
    fun onBluetoothDisconnected() {
        val current = _callSessionState.value
        if (current is CallSessionState.Active) {
            _callSessionState.value = CallSessionState.Reconnecting(current.device, attempt = 1)
        } else {
            _callSessionState.value = CallSessionState.Disconnected
        }
        pttController.reset()
    }

    @Synchronized
    fun startOutgoingCall(device: BluetoothDeviceModel, mode: CallMode): Boolean {
        val current = _callSessionState.value
        if (current !is CallSessionState.Idle && current !is CallSessionState.Connected) {
            return false // Invalid state for initiating a call
        }

        _callSessionState.value = CallSessionState.Outgoing(device, mode)
        sessionManagerProvider()?.encryptAndSend(MessageType.CALL_REQUEST, byteArrayOf(mode.id))
        return true
    }

    @Synchronized
    fun onIncomingCall(device: BluetoothDeviceModel, mode: CallMode): Boolean {
        val current = _callSessionState.value
        // If already in call or ringing, auto-reject or busy
        if (current is CallSessionState.Active || current is CallSessionState.Incoming || current is CallSessionState.Outgoing) {
            sessionManagerProvider()?.encryptAndSend(MessageType.CALL_REJECT, byteArrayOf(0x01)) // Busy
            return false
        }

        _callSessionState.value = CallSessionState.Incoming(device, mode)
        return true
    }

    @Synchronized
    fun acceptCall(): Boolean {
        val current = _callSessionState.value as? CallSessionState.Incoming ?: return false
        _callSessionState.value = CallSessionState.Negotiating(current.device, current.mode)
        sessionManagerProvider()?.encryptAndSend(MessageType.CALL_ACCEPT, byteArrayOf(current.mode.id))
        return true
    }

    @Synchronized
    fun rejectCall() {
        val current = _callSessionState.value as? CallSessionState.Incoming ?: return
        sessionManagerProvider()?.encryptAndSend(MessageType.CALL_REJECT, byteArrayOf(0x00))
        _callSessionState.value = CallSessionState.Ending("Call rejected")
        _callSessionState.value = CallSessionState.Idle(current.device)
    }

    @Synchronized
    fun onCallAcceptedByRemote(mode: CallMode): Boolean {
        val current = _callSessionState.value as? CallSessionState.Outgoing ?: return false
        _callSessionState.value = CallSessionState.Negotiating(current.device, mode)
        return true
    }

    @Synchronized
    fun onCallRejectedByRemote() {
        val current = _callSessionState.value as? CallSessionState.Outgoing ?: return
        _callSessionState.value = CallSessionState.Ending("Call rejected by remote")
        _callSessionState.value = CallSessionState.Idle(current.device)
    }

    @Synchronized
    fun onNegotiationComplete(device: BluetoothDeviceModel, mode: CallMode) {
        val current = _callSessionState.value
        if (current is CallSessionState.Negotiating) {
            _callSessionState.value = CallSessionState.Active(
                device = device,
                mode = mode,
                startTimeMs = System.currentTimeMillis()
            )
        }
    }

    @Synchronized
    fun endCall() {
        val current = _callSessionState.value
        sessionManagerProvider()?.encryptAndSend(MessageType.CALL_END, ByteArray(0))
        _callSessionState.value = CallSessionState.Ending("Call ended")
        val device = when (current) {
            is CallSessionState.Active -> current.device
            is CallSessionState.Outgoing -> current.device
            is CallSessionState.Incoming -> current.device
            is CallSessionState.Negotiating -> current.device
            is CallSessionState.Reconnecting -> current.device
            else -> null
        }
        if (device != null) {
            _callSessionState.value = CallSessionState.Idle(device)
        } else {
            _callSessionState.value = CallSessionState.Disconnected
        }
        pttController.reset()
    }

    @Synchronized
    fun onRemoteCallEnd() {
        val current = _callSessionState.value
        _callSessionState.value = CallSessionState.Ending("Call ended by remote")
        val device = when (current) {
            is CallSessionState.Active -> current.device
            is CallSessionState.Outgoing -> current.device
            is CallSessionState.Incoming -> current.device
            is CallSessionState.Negotiating -> current.device
            is CallSessionState.Reconnecting -> current.device
            else -> null
        }
        if (device != null) {
            _callSessionState.value = CallSessionState.Idle(device)
        } else {
            _callSessionState.value = CallSessionState.Disconnected
        }
        pttController.reset()
    }

    @Synchronized
    fun toggleMute(): Boolean {
        val current = _callSessionState.value as? CallSessionState.Active ?: return false
        val newMute = !current.isMuted
        _callSessionState.value = current.copy(isMuted = newMute)
        return newMute
    }

    @Synchronized
    fun toggleSpeaker(): Boolean {
        val current = _callSessionState.value as? CallSessionState.Active ?: return false
        val newSpeaker = !current.isSpeakerOn
        _callSessionState.value = current.copy(isSpeakerOn = newSpeaker)
        return newSpeaker
    }
}
