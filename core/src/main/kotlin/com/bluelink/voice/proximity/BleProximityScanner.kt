package com.bluelink.voice.proximity

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.ParcelUuid
import android.util.Log
import com.bluelink.voice.common.Constants
import com.bluelink.voice.permissions.PermissionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.security.SecureRandom

data class BleRssiReading(
    val rssiDbm: Int,
    val timestampMs: Long
)

/**
 * Optional duty-cycled Bluetooth LE advertiser and scanner for proximity RSSI readings.
 * Uses a rotating 8-byte session-specific token exchanged over the encrypted RFCOMM channel.
 * Respects Android permissions, BLE hardware availability, and throttles during active voice calls.
 */
class BleProximityScanner(private val context: Context) {

    private val TAG = "BleProximityScanner"
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val serviceParcelUuid = ParcelUuid(Constants.FIND_BLE_SERVICE_UUID)
    private val secureRandom = SecureRandom()

    private val bluetoothManager: BluetoothManager? =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter? get() = bluetoothManager?.adapter

    val isBleSupported: Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _isAdvertising = MutableStateFlow(false)
    val isAdvertising: StateFlow<Boolean> = _isAdvertising.asStateFlow()

    private val _bleStatusNote = MutableStateFlow<String?>(null)
    val bleStatusNote: StateFlow<String?> = _bleStatusNote.asStateFlow()

    private val _rssiReadings = MutableSharedFlow<BleRssiReading>(extraBufferCapacity = 32)
    val rssiReadings: SharedFlow<BleRssiReading> = _rssiReadings.asSharedFlow()

    private val _localTokenGenerated = MutableSharedFlow<ByteArray>(extraBufferCapacity = 8)
    val localTokenGenerated: SharedFlow<ByteArray> = _localTokenGenerated.asSharedFlow()

    @Volatile
    private var localToken: ByteArray? = null
    @Volatile
    private var expectedPeerToken: ByteArray? = null
    @Volatile
    private var activeVoiceCallInProgress: Boolean = false

    private var dutyCycleJob: Job? = null
    private var tokenRotationJob: Job? = null
    private var activeScanner: BluetoothLeScanner? = null
    private var activeAdvertiser: BluetoothLeAdvertiser? = null
    private var activeAdvertiseCallback: AdvertiseCallback? = null

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            processScanResult(result)
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
            results.forEach { processScanResult(it) }
        }

        override fun onScanFailed(errorCode: Int) {
            _isScanning.value = false
            _bleStatusNote.value = when (errorCode) {
                SCAN_FAILED_ALREADY_STARTED -> "BLE scan already active"
                SCAN_FAILED_APPLICATION_REGISTRATION_FAILED -> "BLE scan registration failed"
                SCAN_FAILED_FEATURE_UNSUPPORTED -> "BLE scanning unsupported on device"
                SCAN_FAILED_INTERNAL_ERROR -> "BLE internal scan error"
                else -> "BLE scan failed (code $errorCode)"
            }
            Log.w(TAG, "BLE scan failed with code $errorCode")
        }
    }

    fun setVoiceCallActive(active: Boolean) {
        activeVoiceCallInProgress = active
    }

    fun setExpectedPeerToken(token: ByteArray) {
        if (token.size == 8) {
            expectedPeerToken = token.copyOf()
        }
    }

    fun start() {
        if (!isBleSupported) {
            _bleStatusNote.value = "BLE hardware not supported"
            return
        }
        val btAdapter = adapter
        if (btAdapter == null || !btAdapter.isEnabled) {
            _bleStatusNote.value = "Bluetooth disabled"
            return
        }
        if (!PermissionManager.hasBluetoothPermissions(context)) {
            _bleStatusNote.value = "Bluetooth permissions required for BLE proximity"
            return
        }

        startTokenRotationAndAdvertising()
        startDutyCycledScanning()
    }

    fun stop() {
        dutyCycleJob?.cancel()
        dutyCycleJob = null
        tokenRotationJob?.cancel()
        tokenRotationJob = null
        stopSingleScanBurst()
        stopAdvertising()
        localToken = null
        expectedPeerToken = null
        _bleStatusNote.value = null
    }

    private fun startTokenRotationAndAdvertising() {
        tokenRotationJob?.cancel()
        tokenRotationJob = scope.launch {
            while (isActive) {
                val newToken = ByteArray(8).also { secureRandom.nextBytes(it) }
                localToken = newToken
                _localTokenGenerated.emit(newToken)
                restartAdvertising(newToken)
                delay(TOKEN_ROTATION_INTERVAL_MS)
            }
        }
    }

    private fun startDutyCycledScanning() {
        if (dutyCycleJob?.isActive == true) return
        dutyCycleJob = scope.launch {
            while (isActive) {
                val btAdapter = adapter
                if (btAdapter?.isEnabled == true && PermissionManager.hasBluetoothPermissions(context)) {
                    startSingleScanBurst(btAdapter)
                    delay(if (activeVoiceCallInProgress) 2500L else 4000L)
                    stopSingleScanBurst()
                }
                // Longer idle gap during voice calls so RFCOMM audio stays completely clear
                delay(if (activeVoiceCallInProgress) 22_000L else 10_000L)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startSingleScanBurst(btAdapter: BluetoothAdapter) {
        if (!PermissionManager.hasBluetoothPermissions(context)) return
        val scanner = btAdapter.bluetoothLeScanner ?: run {
            _bleStatusNote.value = "BLE scanner unavailable"
            return
        }
        activeScanner = scanner
        val filter = ScanFilter.Builder()
            .setServiceUuid(serviceParcelUuid)
            .build()
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_POWER)
            .build()
        try {
            scanner.startScan(listOf(filter), settings, scanCallback)
            _isScanning.value = true
            _bleStatusNote.value = null
        } catch (se: SecurityException) {
            _isScanning.value = false
            _bleStatusNote.value = "BLE scan permission missing"
        } catch (e: Exception) {
            _isScanning.value = false
            _bleStatusNote.value = "BLE scan unavailable: ${e.message}"
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopSingleScanBurst() {
        try {
            if (PermissionManager.hasBluetoothPermissions(context)) {
                activeScanner?.stopScan(scanCallback)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error stopping BLE scan: ${e.message}")
        } finally {
            _isScanning.value = false
        }
    }

    @SuppressLint("MissingPermission")
    private fun restartAdvertising(token: ByteArray) {
        stopAdvertising()
        val btAdapter = adapter ?: return
        if (!btAdapter.isEnabled || !PermissionManager.hasBleAdvertisePermission(context)) {
            return
        }
        val advertiser = btAdapter.bluetoothLeAdvertiser ?: return
        activeAdvertiser = advertiser

        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_POWER)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
            .setConnectable(false)
            .build()

        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .addServiceUuid(serviceParcelUuid)
            .addServiceData(serviceParcelUuid, token)
            .build()

        val callback = object : AdvertiseCallback() {
            override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
                _isAdvertising.value = true
            }

            override fun onStartFailure(errorCode: Int) {
                _isAdvertising.value = false
                Log.w(TAG, "BLE advertise failed with code $errorCode")
            }
        }
        activeAdvertiseCallback = callback

        try {
            advertiser.startAdvertising(settings, data, callback)
        } catch (e: Exception) {
            _isAdvertising.value = false
            Log.w(TAG, "Failed to start BLE advertising: ${e.message}")
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopAdvertising() {
        val cb = activeAdvertiseCallback
        val adv = activeAdvertiser
        if (cb != null && adv != null && PermissionManager.hasBleAdvertisePermission(context)) {
            try {
                adv.stopAdvertising(cb)
            } catch (_: Exception) {}
        }
        activeAdvertiseCallback = null
        _isAdvertising.value = false
    }

    private fun processScanResult(result: ScanResult) {
        val peerToken = expectedPeerToken ?: return
        val record = result.scanRecord ?: return
        val data = record.getServiceData(serviceParcelUuid) ?: return
        if (data.contentEquals(peerToken)) {
            scope.launch {
                _rssiReadings.emit(
                    BleRssiReading(
                        rssiDbm = result.rssi,
                        timestampMs = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    fun cleanup() {
        stop()
    }

    companion object {
        private const val TOKEN_ROTATION_INTERVAL_MS = 5 * 60_000L
    }
}
