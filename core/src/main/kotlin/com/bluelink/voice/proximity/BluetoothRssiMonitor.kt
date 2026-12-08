package com.bluelink.voice.proximity

import com.bluelink.voice.bluetooth.BluetoothController
import com.bluelink.voice.bluetooth.MessageType
import com.bluelink.voice.bluetooth.ProtocolMessage
import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.common.Constants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class ConnectionStability(val label: String) {
    STABLE("Stable"),
    MODERATE("Moderate"),
    UNSTABLE("Unstable"),
    DISCONNECTED("Disconnected")
}

data class ClassicLinkHealth(
    val isConnected: Boolean = false,
    val stability: ConnectionStability = ConnectionStability.DISCONNECTED,
    val lastSuccessfulCommMs: Long? = null,
    val discoveryRssiDbm: Int? = null
)

/**
 * Monitors Bluetooth Classic RFCOMM link health, communication freshness,
 * disconnection events, and genuine discovery RSSI when Android provides it.
 * Note: Android standard APIs do not provide live RFCOMM socket RSSI directly.
 */
class BluetoothRssiMonitor(
    private val bluetoothController: BluetoothController
) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val _linkHealth = MutableStateFlow(ClassicLinkHealth())
    val linkHealth: StateFlow<ClassicLinkHealth> = _linkHealth.asStateFlow()

    @Volatile
    private var lastPacketTimestampMs: Long? = null
    @Volatile
    private var selectedPeerAddress: String? = null
    @Volatile
    private var lastDiscoveryRssi: Int? = null

    init {
        scope.launch {
            bluetoothController.connectionState.collect { state ->
                when (state) {
                    is BluetoothConnectionState.Connected -> {
                        val now = System.currentTimeMillis()
                        lastPacketTimestampMs = now
                        selectedPeerAddress = state.device.address
                        _linkHealth.value = ClassicLinkHealth(
                            isConnected = true,
                            stability = ConnectionStability.STABLE,
                            lastSuccessfulCommMs = now,
                            discoveryRssiDbm = state.device.rssi?.toInt() ?: lastDiscoveryRssi
                        )
                    }
                    is BluetoothConnectionState.Disconnected -> {
                        _linkHealth.value = _linkHealth.value.copy(
                            isConnected = false,
                            stability = ConnectionStability.DISCONNECTED
                        )
                    }
                    else -> {}
                }
            }
        }

        scope.launch {
            bluetoothController.incomingMessages.collect { msg ->
                if (msg.type != MessageType.AUDIO_FRAME || lastPacketTimestampMs == null) {
                    val now = System.currentTimeMillis()
                    lastPacketTimestampMs = now
                    val current = _linkHealth.value
                    if (current.isConnected) {
                        _linkHealth.value = current.copy(lastSuccessfulCommMs = now)
                    }
                } else {
                    lastPacketTimestampMs = System.currentTimeMillis()
                }
            }
        }

        scope.launch {
            bluetoothController.discoveredDevices.collect { devices ->
                val targetAddr = selectedPeerAddress ?: return@collect
                val match = devices.firstOrNull { it.address == targetAddr }
                val rssi = match?.rssi?.toInt()
                if (rssi != null) {
                    lastDiscoveryRssi = rssi
                    _linkHealth.value = _linkHealth.value.copy(discoveryRssiDbm = rssi)
                }
            }
        }

        // Periodic health & stability evaluator
        scope.launch {
            while (isActive) {
                delay(2000L)
                val connected = bluetoothController.connectionState.value is BluetoothConnectionState.Connected
                val lastComm = lastPacketTimestampMs
                val stability = if (!connected) {
                    ConnectionStability.DISCONNECTED
                } else if (lastComm == null) {
                    ConnectionStability.MODERATE
                } else {
                    val ageMs = System.currentTimeMillis() - lastComm
                    when {
                        ageMs <= Constants.HEARTBEAT_INTERVAL_MS * 2 -> ConnectionStability.STABLE
                        ageMs <= Constants.HEARTBEAT_TIMEOUT_MS -> ConnectionStability.MODERATE
                        else -> ConnectionStability.UNSTABLE
                    }
                }
                _linkHealth.value = _linkHealth.value.copy(
                    isConnected = connected,
                    stability = stability,
                    lastSuccessfulCommMs = lastComm
                )
            }
        }
    }

    fun setTargetPeerAddress(address: String?) {
        selectedPeerAddress = address
        lastDiscoveryRssi = null
    }
}
