package com.bluelink.voice.calling

import com.bluelink.voice.protocol.MessageType
import com.bluelink.voice.protocol.SessionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Coordinates Push-To-Talk floor control and speaking token transitions.
 */
class PushToTalkController(
    private val sessionManagerProvider: () -> SessionManager?
) {

    private val _pttState = MutableStateFlow(PttState.IDLE)
    val pttState: StateFlow<PttState> = _pttState.asStateFlow()

    @Synchronized
    fun startTalking(): Boolean {
        // Cannot speak if remote peer currently holds the floor
        if (_pttState.value == PttState.REMOTE_TALKING) {
            return false
        }

        _pttState.value = PttState.LOCAL_TALKING
        sessionManagerProvider()?.encryptAndSend(MessageType.PTT_START, ByteArray(0))
        return true
    }

    @Synchronized
    fun stopTalking() {
        if (_pttState.value == PttState.LOCAL_TALKING) {
            _pttState.value = PttState.IDLE
            sessionManagerProvider()?.encryptAndSend(MessageType.PTT_STOP, ByteArray(0))
        }
    }

    @Synchronized
    fun onRemotePttStart() {
        if (_pttState.value != PttState.LOCAL_TALKING) {
            _pttState.value = PttState.REMOTE_TALKING
        }
    }

    @Synchronized
    fun onRemotePttStop() {
        if (_pttState.value == PttState.REMOTE_TALKING) {
            _pttState.value = PttState.IDLE
        }
    }

    fun reset() {
        _pttState.value = PttState.IDLE
    }
}
