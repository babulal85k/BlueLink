package com.bluelink.voice.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.util.Log
import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.common.BluetoothDeviceModel
import com.bluelink.voice.permissions.PermissionManager
import com.bluelink.voice.service.BluetoothServerService
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class BluetoothController(
    private val context: Context
) {
    private val TAG = "BluetoothController"
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val bluetoothManager: BluetoothManager? =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    val bluetoothAdapter: BluetoothAdapter? = bluetoothManager?.adapter

    private val _isBluetoothEnabled = MutableStateFlow(bluetoothAdapter?.isEnabled == true)
    val isBluetoothEnabled: StateFlow<Boolean> = _isBluetoothEnabled.asStateFlow()

    private val _isDiscovering = MutableStateFlow(false)
    val isDiscovering: StateFlow<Boolean> = _isDiscovering.asStateFlow()

    private val _pairedDevices = MutableStateFlow<List<BluetoothDeviceModel>>(emptyList())
    val pairedDevices: StateFlow<List<BluetoothDeviceModel>> = _pairedDevices.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<BluetoothDeviceModel>>(emptyList())
    val discoveredDevices: StateFlow<List<BluetoothDeviceModel>> = _discoveredDevices.asStateFlow()

    private val _connectionState = MutableStateFlow<BluetoothConnectionState>(BluetoothConnectionState.Disconnected)
    val connectionState: StateFlow<BluetoothConnectionState> = _connectionState.asStateFlow()

    private val _incomingMessages = MutableSharedFlow<ProtocolMessage>(extraBufferCapacity = 256)
    val incomingMessages: SharedFlow<ProtocolMessage> = _incomingMessages.asSharedFlow()

    private val _errorMessage = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val errorMessage: SharedFlow<String> = _errorMessage.asSharedFlow()

    private var activeConnection: BluetoothConnection? = null
    private var server: BluetoothServer? = null
    private val client: BluetoothClient? = bluetoothAdapter?.let { BluetoothClient(it) }

    @Volatile
    var isOutgoingConnectionActive: Boolean = false
        private set

    private val bluetoothReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE)

                    if (device != null && PermissionManager.hasBluetoothPermissions(context ?: return)) {
                        val name = try {
                            device.name ?: device.address ?: "Unknown Device"
                        } catch (_: SecurityException) {
                            device.address ?: "Unknown Device"
                        }
                        val isBonded = try {
                            device.bondState == BluetoothDevice.BOND_BONDED
                        } catch (_: SecurityException) {
                            false
                        }
                        val model = BluetoothDeviceModel(
                            name = name,
                            address = device.address,
                            isBonded = isBonded,
                            rssi = if (rssi != Short.MIN_VALUE) rssi else null
                        )
                        _discoveredDevices.update { list ->
                            val existingIndex = list.indexOfFirst { it.address == model.address }
                            if (existingIndex >= 0) {
                                list.toMutableList().apply { set(existingIndex, model) }
                            } else {
                                list + model
                            }
                        }
                    }
                }
                BluetoothAdapter.ACTION_DISCOVERY_STARTED -> {
                    _isDiscovering.value = true
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    _isDiscovering.value = false
                }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    refreshPairedDevices()
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val bondState = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)
                    if (device != null) {
                        _discoveredDevices.update { list ->
                            list.map {
                                if (it.address == device.address) {
                                    it.copy(isBonded = (bondState == BluetoothDevice.BOND_BONDED))
                                } else it
                            }
                        }
                    }
                }
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    _isBluetoothEnabled.value = (state == BluetoothAdapter.STATE_ON)
                    if (state == BluetoothAdapter.STATE_ON) {
                        refreshPairedDevices()
                        startServer()
                        context?.let { BluetoothServerService.startIfAllowed(it) }
                    } else if (state == BluetoothAdapter.STATE_OFF) {
                        _isDiscovering.value = false
                        disconnect("Bluetooth turned off")
                    }
                }
            }
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        }
        try {
            ContextCompat.registerReceiver(
                context,
                bluetoothReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
        } catch (_: Exception) {
            try {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                context.registerReceiver(bluetoothReceiver, filter)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to register bluetooth broadcast receiver", e)
            }
        }
        refreshPairedDevices()
    }

    @SuppressLint("MissingPermission")
    fun refreshPairedDevices() {
        val adapter = bluetoothAdapter ?: return
        if (!PermissionManager.hasBluetoothPermissions(context)) return

        try {
            val bonded = adapter.bondedDevices ?: emptySet()
            _pairedDevices.value = bonded.map { device ->
                val name = try { device.name ?: device.address } catch (_: SecurityException) { device.address }
                BluetoothDeviceModel(
                    name = name,
                    address = device.address,
                    isBonded = true
                )
            }.distinctBy { it.address }
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching paired devices", e)
        }
    }

    @SuppressLint("MissingPermission")
    fun startDiscovery() {
        val adapter = bluetoothAdapter ?: run {
            scope.launch { _errorMessage.emit("Bluetooth hardware not available on this device") }
            return
        }

        if (!adapter.isEnabled) {
            scope.launch { _errorMessage.emit("Bluetooth is off. Please turn on Bluetooth in settings.") }
            return
        }

        if (!PermissionManager.hasBluetoothPermissions(context)) {
            scope.launch { _errorMessage.emit("Bluetooth permissions missing. Please grant Nearby Devices permissions.") }
            return
        }

        // On Android 10-11, Location (GPS) must be enabled in device settings for Bluetooth discovery
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.R && !PermissionManager.isLocationEnabled(context)) {
            scope.launch { _errorMessage.emit("Please turn on Location (GPS) in phone settings to scan on this Android version.") }
            return
        }

        scope.launch(Dispatchers.IO) {
            try {
                if (adapter.isDiscovering) {
                    adapter.cancelDiscovery()
                    delay(150)
                }

                _discoveredDevices.value = emptyList()
                var started = adapter.startDiscovery()
                if (!started) {
                    // Hardware controller may still be cancelling; brief delay and retry once
                    delay(300)
                    started = adapter.startDiscovery()
                }

                if (!started) {
                    Log.w(TAG, "adapter.startDiscovery() returned false")
                    _errorMessage.emit("Bluetooth discovery is busy. Try toggling Bluetooth off and on in settings.")
                } else {
                    _isDiscovering.value = true
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error starting discovery", e)
                _errorMessage.emit("Discovery error: ${e.message}")
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun stopDiscovery() {
        scope.launch(Dispatchers.IO) {
            try {
                if (bluetoothAdapter?.isDiscovering == true) {
                    bluetoothAdapter.cancelDiscovery()
                }
                _isDiscovering.value = false
            } catch (e: Exception) {
                Log.e(TAG, "Error stopping discovery", e)
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun pairDevice(deviceModel: BluetoothDeviceModel): Boolean {
        val adapter = bluetoothAdapter ?: return false
        if (!PermissionManager.hasBluetoothPermissions(context)) return false

        try {
            val device = adapter.getRemoteDevice(deviceModel.address)
            return if (device.bondState == BluetoothDevice.BOND_NONE) {
                device.createBond()
            } else {
                true
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error initiating pairing for ${deviceModel.address}", e)
            scope.launch { _errorMessage.emit("Pairing failed: ${e.message}") }
            return false
        }
    }

    @SuppressLint("MissingPermission")
    fun startServer() {
        val adapter = bluetoothAdapter ?: return
        if (!PermissionManager.hasBluetoothPermissions(context)) return
        if (server != null) return

        server = BluetoothServer(adapter) { socket ->
            handleIncomingSocket(socket)
        }.also { it.start() }

        if (_connectionState.value is BluetoothConnectionState.Disconnected) {
            _connectionState.value = BluetoothConnectionState.Listening
        }
    }

    fun stopServer() {
        server?.stop()
        server = null
    }

    @SuppressLint("MissingPermission")
    private fun handleIncomingSocket(socket: BluetoothSocket) {
        if (!PermissionManager.hasBluetoothPermissions(context)) {
            try { socket.close() } catch (_: Exception) {}
            return
        }

        // If we are already connected, close the new socket
        if (activeConnection != null) {
            Log.w(TAG, "Already connected, rejecting new incoming socket")
            try { socket.close() } catch (_: Exception) {}
            return
        }

        val remoteDevice = socket.remoteDevice
        val model = BluetoothDeviceModel(
            name = remoteDevice?.name ?: remoteDevice?.address ?: "Unknown",
            address = remoteDevice?.address ?: "",
            isBonded = remoteDevice?.bondState == BluetoothDevice.BOND_BONDED,
            isConnected = true
        )

        val connection = BluetoothConnection(
            socket = socket,
            onMessageReceived = { msg ->
                if (!_incomingMessages.tryEmit(msg)) {
                    runBlocking { _incomingMessages.emit(msg) }
                }
            },
            onDisconnected = { reason ->
                handleDisconnection(reason)
            }
        )

        activeConnection = connection
        isOutgoingConnectionActive = false
        connection.start()
        _connectionState.value = BluetoothConnectionState.Connected(model)

        // Send HELLO handshake
        val localName = bluetoothAdapter?.name ?: "BlueLink Device"
        connection.sendMessage(ProtocolMessage.Hello(localName))
    }

    @SuppressLint("MissingPermission")
    fun connectToDevice(deviceModel: BluetoothDeviceModel) {
        val adapter = bluetoothAdapter ?: return
        val clientInstance = client ?: return
        if (!PermissionManager.hasBluetoothPermissions(context)) {
            scope.launch { _errorMessage.emit("Bluetooth permissions missing") }
            return
        }

        disconnect("Starting new connection")
        _connectionState.value = BluetoothConnectionState.Connecting(deviceModel.name, deviceModel.address)

        scope.launch {
            try {
                val device = adapter.getRemoteDevice(deviceModel.address)
                val result = clientInstance.connect(device)
                result.onSuccess { socket ->
                    val model = deviceModel.copy(isConnected = true)
                    val connection = BluetoothConnection(
                        socket = socket,
                        onMessageReceived = { msg ->
                            if (!_incomingMessages.tryEmit(msg)) {
                                runBlocking { _incomingMessages.emit(msg) }
                            }
                        },
                        onDisconnected = { reason ->
                            handleDisconnection(reason)
                        }
                    )
                    activeConnection = connection
                    isOutgoingConnectionActive = true
                    connection.start()
                    _connectionState.value = BluetoothConnectionState.Connected(model)

                    // Send HELLO handshake
                    val localName = adapter.name ?: "BlueLink Device"
                    connection.sendMessage(ProtocolMessage.Hello(localName))
                }.onFailure { ex ->
                    Log.e(TAG, "Connection failed to ${deviceModel.address}: ${ex.message}")
                    isOutgoingConnectionActive = false
                    _connectionState.value = BluetoothConnectionState.Disconnected
                    _errorMessage.emit("Connection failed: ${ex.message}")
                    startServer()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error connecting to device", e)
                isOutgoingConnectionActive = false
                _connectionState.value = BluetoothConnectionState.Disconnected
                _errorMessage.emit("Connection error: ${e.message}")
                startServer()
            }
        }
    }

    fun sendMessage(message: ProtocolMessage): Boolean {
        val conn = activeConnection ?: return false
        return conn.sendMessage(message)
    }

    fun sendVideoFrameChunks(chunks: List<ProtocolMessage.VideoFrame>): Boolean {
        val conn = activeConnection ?: return false
        return conn.sendVideoFrameChunks(chunks)
    }

    fun isVideoBackpressured(): Boolean {
        val conn = activeConnection ?: return true
        return conn.isVideoBackpressured()
    }

    private fun handleDisconnection(reason: String) {
        Log.i(TAG, "Bluetooth disconnected: $reason")
        activeConnection = null
        isOutgoingConnectionActive = false
        _connectionState.value = BluetoothConnectionState.Disconnected
        scope.launch {
            _errorMessage.emit("Disconnected: $reason")
        }
        // Resume listening as server
        startServer()
    }

    fun disconnect(reason: String = "User requested") {
        activeConnection?.close(reason)
        activeConnection = null
        isOutgoingConnectionActive = false
        _connectionState.value = BluetoothConnectionState.Disconnected
    }

    fun cleanup() {
        try {
            context.unregisterReceiver(bluetoothReceiver)
        } catch (_: Exception) {}
        stopDiscovery()
        stopServer()
        disconnect("Application cleanup")
    }
}
