package com.bluelink.voice.bluetooth

import com.bluelink.voice.common.BluetoothDeviceModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

sealed interface ReconnectionStatus {
    data object Idle : ReconnectionStatus
    data class Reconnecting(val device: BluetoothDeviceModel, val attempt: Int, val maxAttempts: Int) : ReconnectionStatus
    data class Failed(val device: BluetoothDeviceModel, val totalAttempts: Int) : ReconnectionStatus
}

/**
 * Manages automatic reconnection with exponential backoff on unexpected RFCOMM link drops.
 */
class ReconnectionManager(
    private val scope: CoroutineScope,
    private val connectAction: (BluetoothDeviceModel) -> Unit
) {

    private val _status = MutableStateFlow<ReconnectionStatus>(ReconnectionStatus.Idle)
    val status: StateFlow<ReconnectionStatus> = _status.asStateFlow()

    private var retryJob: Job? = null
    @Volatile
    var isAutoReconnectEnabled: Boolean = true
        set(value) {
            field = value
            if (!value) {
                cancel()
            }
        }
    var maxAttempts: Int = 4

    fun onUnexpectedDisconnect(lastDevice: BluetoothDeviceModel?) {
        if (!isAutoReconnectEnabled || lastDevice == null) return

        cancel()
        retryJob = scope.launch(Dispatchers.IO) {
            var attempt = 1
            var delayMs = 1500L

            while (isActive && isAutoReconnectEnabled && attempt <= maxAttempts) {
                _status.value = ReconnectionStatus.Reconnecting(lastDevice, attempt, maxAttempts)
                delay(delayMs)

                if (!isAutoReconnectEnabled) break
                connectAction(lastDevice)

                // Wait for connection outcome
                delay(3000L)
                attempt++
                delayMs = minOf(delayMs * 2, 8000L)
            }

            if (_status.value is ReconnectionStatus.Reconnecting) {
                _status.value = if (isAutoReconnectEnabled) {
                    ReconnectionStatus.Failed(lastDevice, maxAttempts)
                } else {
                    ReconnectionStatus.Idle
                }
            }
        }
    }

    fun onConnected() {
        cancel()
        _status.value = ReconnectionStatus.Idle
    }

    fun cancel() {
        retryJob?.cancel()
        retryJob = null
        if (_status.value !is ReconnectionStatus.Idle) {
            _status.value = ReconnectionStatus.Idle
        }
    }
}
