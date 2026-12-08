package com.bluelink.voice.proximity

import android.content.Context
import com.bluelink.voice.bluetooth.BluetoothController
import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.location.LocationExchange
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ProximityState(
    val rssiDbm: Int? = null,
    val smoothedRssiDbm: Float? = null,
    val signalQuality: SignalQuality = SignalQuality.UNAVAILABLE,
    val signalTrend: SignalTrend = SignalTrend.UNKNOWN,
    val connectionStability: ConnectionStability = ConnectionStability.DISCONNECTED,
    val lastSuccessfulCommMs: Long? = null,
    val rssiSourceLabel: String = "Unavailable",
    val isBleScanning: Boolean = false,
    val isBleAdvertising: Boolean = false,
    val bleStatusNote: String? = null
)

/**
 * Coordinates Bluetooth Classic RFCOMM link health monitoring, optional BLE proximity RSSI
 * scanning/advertising, signal smoothing, and audible proximity alerts.
 */
class ProximityManager(
    context: Context,
    private val bluetoothController: BluetoothController,
    private val locationExchange: LocationExchange
) {
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    val rssiMonitor = BluetoothRssiMonitor(bluetoothController)
    val bleScanner = BleProximityScanner(context)
    val signalAnalyzer = SignalAnalyzer()
    val alertManager = ProximityAlertManager(context)

    private val _proximityState = MutableStateFlow(ProximityState())
    val proximityState: StateFlow<ProximityState> = _proximityState.asStateFlow()

    private var wasConnected = false
    private var isBleActive = false

    init {
        scope.launch {
            bluetoothController.connectionState.collect { connState ->
                when (connState) {
                    is BluetoothConnectionState.Connected -> {
                        if (!wasConnected) {
                            wasConnected = true
                            alertManager.playConnectedAlert()
                        }
                        rssiMonitor.setTargetPeerAddress(connState.device.address)
                    }
                    is BluetoothConnectionState.Disconnected -> {
                        if (wasConnected) {
                            wasConnected = false
                            alertManager.playDisconnectedAlert()
                        }
                        signalAnalyzer.reset()
                        publishState()
                    }
                    else -> {}
                }
            }
        }

        scope.launch {
            rssiMonitor.linkHealth.collect { health ->
                val discRssi = health.discoveryRssiDbm
                if (discRssi != null && signalAnalyzer.currentAnalysis().rawRssiDbm == null) {
                    signalAnalyzer.addSample(discRssi, "Classic Discovery")
                }
                publishState()
            }
        }

        scope.launch {
            bleScanner.rssiReadings.collect { reading ->
                signalAnalyzer.addSample(reading.rssiDbm, "BLE Proximity", reading.timestampMs)
                publishState()
            }
        }

        scope.launch {
            bleScanner.localTokenGenerated.collect { token ->
                locationExchange.sendBleSessionToken(token)
            }
        }

        scope.launch {
            locationExchange.incomingBleToken.collect { peerToken ->
                bleScanner.setExpectedPeerToken(peerToken)
            }
        }

        scope.launch {
            bleScanner.isScanning.collect { publishState() }
        }
        scope.launch {
            bleScanner.isAdvertising.collect { publishState() }
        }
        scope.launch {
            bleScanner.bleStatusNote.collect { publishState() }
        }
    }

    fun startBleProximity() {
        if (isBleActive) return
        isBleActive = true
        bleScanner.start()
        publishState()
    }

    fun stopBleProximity() {
        isBleActive = false
        bleScanner.stop()
        signalAnalyzer.reset()
        publishState()
    }

    fun setVoiceCallActive(active: Boolean) {
        bleScanner.setVoiceCallActive(active)
    }

    fun updateAlertSettings(settings: ProximityAlertSettings) {
        alertManager.settings = settings
    }

    fun evaluateDistanceAlert(
        distanceMeters: Double?,
        localAccuracyMeters: Float?,
        remoteAccuracyMeters: Float?,
        isLocalStale: Boolean,
        isRemoteStale: Boolean
    ): Boolean {
        return alertManager.evaluateProximityAndAlert(
            distanceMeters = distanceMeters,
            localAccuracyMeters = localAccuracyMeters,
            remoteAccuracyMeters = remoteAccuracyMeters,
            isLocalStale = isLocalStale,
            isRemoteStale = isRemoteStale,
            signalAnalysis = signalAnalyzer.currentAnalysis()
        )
    }

    fun cleanup() {
        stopBleProximity()
        alertManager.release()
    }

    private fun publishState() {
        val analysis = signalAnalyzer.currentAnalysis()
        val health = rssiMonitor.linkHealth.value
        _proximityState.value = ProximityState(
            rssiDbm = analysis.rawRssiDbm,
            smoothedRssiDbm = analysis.smoothedRssiDbm,
            signalQuality = analysis.quality,
            signalTrend = analysis.trend,
            connectionStability = health.stability,
            lastSuccessfulCommMs = health.lastSuccessfulCommMs,
            rssiSourceLabel = analysis.sourceLabel,
            isBleScanning = bleScanner.isScanning.value,
            isBleAdvertising = bleScanner.isAdvertising.value,
            bleStatusNote = bleScanner.bleStatusNote.value
        )
    }
}
