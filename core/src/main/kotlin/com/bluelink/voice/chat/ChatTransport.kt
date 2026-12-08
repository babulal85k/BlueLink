package com.bluelink.voice.chat

import com.bluelink.voice.bluetooth.BluetoothController
import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.common.CallState
import com.bluelink.voice.domain.CallManager
import com.bluelink.voice.location.LocationExchange
import com.bluelink.voice.security.LocationPacketKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class IncomingChatPayload(
    val peerAddress: String,
    val peerName: String,
    val kind: LocationPacketKind,
    val payload: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is IncomingChatPayload) return false
        return peerAddress == other.peerAddress &&
            peerName == other.peerName &&
            kind == other.kind &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = peerAddress.hashCode()
        result = 31 * result + peerName.hashCode()
        result = 31 * result + kind.hashCode()
        result = 31 * result + payload.contentHashCode()
        return result
    }
}

interface ChatTransport {
    val connectionState: StateFlow<BluetoothConnectionState>
    val isEncryptedSessionReady: StateFlow<Boolean>
    val isPeerAuthorized: StateFlow<Boolean>
    val isVoiceCallActive: StateFlow<Boolean>
    val incomingPayloads: SharedFlow<IncomingChatPayload>
    fun sendPacket(kind: LocationPacketKind, plaintext: ByteArray): Boolean
}

class LocationExchangeChatTransport(
    private val bluetoothController: BluetoothController,
    private val callManager: CallManager,
    private val locationExchange: LocationExchange
) : ChatTransport {

    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    override val connectionState: StateFlow<BluetoothConnectionState> = bluetoothController.connectionState
    override val isEncryptedSessionReady: StateFlow<Boolean> = locationExchange.isEncryptedSessionReady
    override val isPeerAuthorized: StateFlow<Boolean> = locationExchange.isPeerAuthorized

    private val _isVoiceCallActive = MutableStateFlow(callManager.callState.value is CallState.InCall)
    override val isVoiceCallActive: StateFlow<Boolean> = _isVoiceCallActive.asStateFlow()

    private val _incomingPayloads = MutableSharedFlow<IncomingChatPayload>(extraBufferCapacity = 256)
    override val incomingPayloads: SharedFlow<IncomingChatPayload> = _incomingPayloads.asSharedFlow()

    init {
        scope.launch {
            callManager.callState.collect { state ->
                _isVoiceCallActive.value = state is CallState.InCall
            }
        }
        scope.launch {
            locationExchange.incomingChatPayloads.collect { incoming ->
                _incomingPayloads.emit(
                    IncomingChatPayload(
                        peerAddress = incoming.peerAddress,
                        peerName = incoming.peerName,
                        kind = incoming.kind,
                        payload = incoming.payload
                    )
                )
            }
        }
    }

    override fun sendPacket(kind: LocationPacketKind, plaintext: ByteArray): Boolean {
        return locationExchange.sendEncryptedChatPacket(kind, plaintext)
    }
}
