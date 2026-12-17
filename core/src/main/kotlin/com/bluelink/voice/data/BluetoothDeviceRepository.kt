package com.bluelink.voice.data

import com.bluelink.voice.bluetooth.AutoConnectSettings
import com.bluelink.voice.bluetooth.BluetoothController
import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.common.BluetoothDeviceModel
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

class BluetoothDeviceRepository(
    private val bluetoothController: BluetoothController
) {
    val isBluetoothEnabled: StateFlow<Boolean> = bluetoothController.isBluetoothEnabled
    val isDiscovering: StateFlow<Boolean> = bluetoothController.isDiscovering
    val pairedDevices: StateFlow<List<BluetoothDeviceModel>> = bluetoothController.pairedDevices
    val discoveredDevices: StateFlow<List<BluetoothDeviceModel>> = bluetoothController.discoveredDevices
    val connectionState: StateFlow<BluetoothConnectionState> = bluetoothController.connectionState
    val errorMessage: SharedFlow<String> = bluetoothController.errorMessage
    val autoConnectSettings: StateFlow<AutoConnectSettings> = bluetoothController.autoConnectSettings

    fun refreshPairedDevices() {
        bluetoothController.refreshPairedDevices()
    }

    fun startServer() {
        bluetoothController.startServer()
    }

    fun startDiscovery() {
        bluetoothController.startDiscovery()
    }

    fun stopDiscovery() {
        bluetoothController.stopDiscovery()
    }

    fun pairDevice(device: BluetoothDeviceModel): Boolean {
        return bluetoothController.pairDevice(device)
    }

    fun connect(device: BluetoothDeviceModel) {
        bluetoothController.connectToDevice(device)
    }

    fun disconnect() {
        bluetoothController.disconnect()
    }

    fun setAutoConnectEnabled(enabled: Boolean) {
        bluetoothController.setAutoConnectEnabled(enabled)
    }

    fun setDeviceAutoConnectEnabled(address: String, enabled: Boolean) {
        bluetoothController.setDeviceAutoConnectEnabled(address, enabled)
    }

    fun setAutoReconnectEnabled(enabled: Boolean) {
        bluetoothController.setAutoReconnectEnabled(enabled)
    }

    fun triggerAutoConnect(clearCooldown: Boolean = false) {
        bluetoothController.triggerAutoConnect(clearCooldown)
    }
}
