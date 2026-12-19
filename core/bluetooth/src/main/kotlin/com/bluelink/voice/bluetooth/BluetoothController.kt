package com.bluelink.voice.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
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
import androidx.core.content.ContextCompat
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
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

    private val connectionLock = Any()
    private var activeConnection: BluetoothConnection? = null
    private var activeConnectJob: Job? = null
    private var lastConnectedDevice: BluetoothDeviceModel? = null
    @Volatile
    private var intentionalDisconnectInProgress = false

    private var server: BluetoothServer? = null
    private val client: BluetoothClient? = bluetoothAdapter?.let { BluetoothClient(it) }

    val autoConnectPreferences = AutoConnectPreferences(context)
    val autoConnectSettings: StateFlow<AutoConnectSettings> = autoConnectPreferences.settings

    private var authorizedAddressesProvider: () -> Set<String> = { emptySet() }

    val reconnectionManager = ReconnectionManager(scope) { device ->
        scope.launch {
            connectSuspending(
                deviceModel = device,
                isAutoConnect = true,
                allowChannelFallback = true
            )
        }
    }

    val autoConnectManager = AutoConnectManager(
        scope = scope,
        pairedDevices = _pairedDevices,
        connectionState = _connectionState,
        isBluetoothEnabled = _isBluetoothEnabled,
        isDiscovering = _isDiscovering,
        settings = autoConnectPreferences.settings,
        reconnectionStatus = reconnectionManager.status,
        authorizedAddressesProvider = { authorizedAddressesProvider() },
        hasPermissions = { PermissionManager.hasBluetoothPermissions(context) },
        connectSuspend = { device ->
            connectSuspending(
                deviceModel = device,
                isAutoConnect = true,
                allowChannelFallback = false
            )
        }
    )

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
                    val deviceClass: BluetoothClass? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_CLASS, BluetoothClass::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_CLASS)
                    }
                    val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE)

                    if (device != null && PermissionManager.hasBluetoothPermissions(context ?: return)) {
                        if (!BluetoothDeviceFilter.isCompatiblePeer(
                                device = device,
                                intentBluetoothClass = deviceClass,
                                knownBlueLinkAddresses = knownBlueLinkPeerAddresses()
                            )
                        ) {
                            return
                        }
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
                        val isCompatible = BluetoothDeviceFilter.isCompatiblePeer(
                            device = device,
                            knownBlueLinkAddresses = knownBlueLinkPeerAddresses()
                        )
                        _discoveredDevices.update { list ->
                            if (!isCompatible) {
                                list.filterNot { it.address == device.address }
                            } else {
                                list.map {
                                    if (it.address == device.address) {
                                        it.copy(isBonded = (bondState == BluetoothDevice.BOND_BONDED))
                                    } else it
                                }
                            }
                        }
                        if (bondState == BluetoothDevice.BOND_BONDED && isCompatible) {
                            autoConnectManager.triggerNow(clearCooldown = true)
                        }
                    }
                }
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    _isBluetoothEnabled.value = (state == BluetoothAdapter.STATE_ON)
                    if (state == BluetoothAdapter.STATE_ON) {
                        refreshPairedDevices()
                        startServer()
                        context?.let { serverServiceStarter?.invoke(it) }
                        autoConnectManager.triggerNow(clearCooldown = true)
                    } else if (state == BluetoothAdapter.STATE_OFF) {
                        _isDiscovering.value = false
                        reconnectionManager.cancel()
                        disconnectInternal("Bluetooth turned off", intentional = true)
                    }
                }
            }
        }
    }

    init {
        reconnectionManager.isAutoReconnectEnabled = autoConnectPreferences.settings.value.isAutoReconnectEnabled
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
        autoConnectManager.start()
    }

    fun setAuthorizedAddressesProvider(provider: () -> Set<String>) {
        authorizedAddressesProvider = provider
        refreshPairedDevices()
        autoConnectManager.triggerNow(clearCooldown = false)
    }

    private fun knownBlueLinkPeerAddresses(): Set<String> {
        val result = authorizedAddressesProvider().toMutableSet()
        (_connectionState.value as? BluetoothConnectionState.Connected)?.device?.address
            ?.takeIf { it.isNotBlank() }
            ?.let { result.add(it) }
        autoConnectPreferences.settings.value.lastConnectedAddress
            ?.takeIf { it.isNotBlank() }
            ?.let { result.add(it) }
        return result
    }

    fun setAutoConnectEnabled(enabled: Boolean) {
        autoConnectPreferences.setAutoConnectEnabled(enabled)
        if (enabled) {
            serverServiceStarter?.invoke(context)
            autoConnectManager.triggerNow(clearCooldown = true)
        }
    }

    fun setDeviceAutoConnectEnabled(address: String, enabled: Boolean) {
        autoConnectPreferences.setDeviceAutoConnectEnabled(address, enabled)
        if (enabled) {
            serverServiceStarter?.invoke(context)
            autoConnectManager.triggerNow(clearCooldown = true)
        }
    }

    fun setAutoReconnectEnabled(enabled: Boolean) {
        autoConnectPreferences.setAutoReconnectEnabled(enabled)
        reconnectionManager.isAutoReconnectEnabled = enabled
    }

    fun triggerAutoConnect(clearCooldown: Boolean = false) {
        autoConnectManager.triggerNow(clearCooldown = clearCooldown)
    }

    @SuppressLint("MissingPermission")
    fun refreshPairedDevices() {
        val adapter = bluetoothAdapter ?: return
        if (!PermissionManager.hasBluetoothPermissions(context)) return

        try {
            val connectedAddress = (_connectionState.value as? BluetoothConnectionState.Connected)?.device?.address
            val knownPeers = knownBlueLinkPeerAddresses()
            val bonded = adapter.bondedDevices ?: emptySet()
            _pairedDevices.value = bonded
                .filter { device ->
                    BluetoothDeviceFilter.isCompatiblePeer(
                        device = device,
                        knownBlueLinkAddresses = knownPeers
                    )
                }
                .map { device ->
                    val name = try { device.name ?: device.address } catch (_: SecurityException) { device.address }
                    BluetoothDeviceModel(
                        name = name,
                        address = device.address,
                        isBonded = true,
                        isConnected = (device.address == connectedAddress)
                    )
                }
                .distinctBy { it.address }
            autoConnectManager.triggerNow(clearCooldown = false)
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching paired devices", e)
        }
    }

    private fun updateDeviceConnectionFlags(connectedAddress: String?) {
        _pairedDevices.update { list ->
            list.map { it.copy(isConnected = (connectedAddress != null && it.address == connectedAddress)) }
        }
        _discoveredDevices.update { list ->
            list.map { it.copy(isConnected = (connectedAddress != null && it.address == connectedAddress)) }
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

        val remoteDevice = socket.remoteDevice
        val model = BluetoothDeviceModel(
            name = remoteDevice?.name ?: remoteDevice?.address ?: "Unknown",
            address = remoteDevice?.address ?: "",
            isBonded = remoteDevice?.bondState == BluetoothDevice.BOND_BONDED,
            isConnected = true
        )

        val connection: BluetoothConnection
        synchronized(connectionLock) {
            // If we are already connected, close the new socket
            if (activeConnection != null) {
                Log.w(TAG, "Already connected, rejecting new incoming socket")
                try { socket.close() } catch (_: Exception) {}
                return
            }

            // Cancel any pending outgoing connect attempt so incoming wins cleanly
            activeConnectJob?.cancel()
            activeConnectJob = null

            lateinit var createdConn: BluetoothConnection
            createdConn = BluetoothConnection(
                socket = socket,
                onMessageReceived = { msg ->
                    if (!_incomingMessages.tryEmit(msg)) {
                        runBlocking { _incomingMessages.emit(msg) }
                    }
                },
                onDisconnected = { reason ->
                    handleDisconnection(createdConn, reason)
                }
            )
            connection = createdConn
            activeConnection = connection
            lastConnectedDevice = model
            isOutgoingConnectionActive = false
            _connectionState.value = BluetoothConnectionState.Connected(model)
            updateDeviceConnectionFlags(model.address)
        }

        reconnectionManager.onConnected()
        if (model.address.isNotBlank()) {
            autoConnectPreferences.setLastConnectedAddress(model.address)
        }
        serverServiceStarter?.invoke(context)
        connection.start()

        // Send HELLO handshake
        val localName = bluetoothAdapter?.name ?: "BlueLink Device"
        connection.sendMessage(ProtocolMessage.Hello(localName))
    }

    fun connectToDevice(deviceModel: BluetoothDeviceModel) {
        scope.launch {
            connectSuspending(
                deviceModel = deviceModel,
                isAutoConnect = false,
                allowChannelFallback = true
            )
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun connectSuspending(
        deviceModel: BluetoothDeviceModel,
        isAutoConnect: Boolean,
        allowChannelFallback: Boolean
    ): Boolean {
        val adapter = bluetoothAdapter ?: return false
        val clientInstance = client ?: return false
        if (!PermissionManager.hasBluetoothPermissions(context)) {
            if (!isAutoConnect) {
                scope.launch { _errorMessage.emit("Bluetooth permissions missing") }
            }
            return false
        }

        val jobToJoin: Job
        synchronized(connectionLock) {
            val currentConn = _connectionState.value
            if (activeConnection != null &&
                currentConn is BluetoothConnectionState.Connected &&
                currentConn.device.address == deviceModel.address
            ) {
                return true
            }
            if (isAutoConnect && (activeConnection != null || activeConnectJob?.isActive == true)) {
                return false
            }

            activeConnectJob?.cancel()
            activeConnectJob = null

            if (!isAutoConnect) {
                reconnectionManager.cancel()
            }

            lateinit var launchedJob: Job
            launchedJob = scope.launch {
                if (!isAutoConnect) {
                    disconnectInternal("Starting new connection", intentional = true)
                }
                synchronized(connectionLock) {
                    if (activeConnection != null) return@launch
                    _connectionState.value = BluetoothConnectionState.Connecting(deviceModel.name, deviceModel.address)
                }

                try {
                    val device = adapter.getRemoteDevice(deviceModel.address)
                    val result = clientInstance.connect(device, allowChannelFallback = allowChannelFallback)
                    result.onSuccess { socket ->
                        val model = deviceModel.copy(isConnected = true)
                        var accepted = false
                        var connectionToStart: BluetoothConnection? = null
                        synchronized(connectionLock) {
                            if (!isActive || activeConnection != null || activeConnectJob !== launchedJob) {
                                try { socket.close() } catch (_: Exception) {}
                            } else {
                                lateinit var createdConn: BluetoothConnection
                                createdConn = BluetoothConnection(
                                    socket = socket,
                                    onMessageReceived = { msg ->
                                        if (!_incomingMessages.tryEmit(msg)) {
                                            runBlocking { _incomingMessages.emit(msg) }
                                        }
                                    },
                                    onDisconnected = { reason ->
                                        handleDisconnection(createdConn, reason)
                                    }
                                )
                                activeConnection = createdConn
                                activeConnectJob = null
                                lastConnectedDevice = model
                                isOutgoingConnectionActive = true
                                _connectionState.value = BluetoothConnectionState.Connected(model)
                                updateDeviceConnectionFlags(model.address)
                                connectionToStart = createdConn
                                accepted = true
                            }
                        }

                        val startedConnection = connectionToStart
                        if (accepted && startedConnection != null) {
                            reconnectionManager.onConnected()
                            if (model.address.isNotBlank()) {
                                autoConnectPreferences.setLastConnectedAddress(model.address)
                            }
                            serverServiceStarter?.invoke(context)
                            startedConnection.start()

                            // Send HELLO handshake
                            val localName = adapter.name ?: "BlueLink Device"
                            startedConnection.sendMessage(ProtocolMessage.Hello(localName))
                        }
                    }.onFailure { ex ->
                        Log.e(TAG, "Connection failed to ${deviceModel.address}: ${ex.message}")
                        var shouldResumeServer = false
                        synchronized(connectionLock) {
                            if (activeConnectJob === launchedJob) {
                                activeConnectJob = null
                            }
                            if (activeConnection == null && activeConnectJob == null) {
                                isOutgoingConnectionActive = false
                                _connectionState.value = BluetoothConnectionState.Disconnected
                                updateDeviceConnectionFlags(null)
                                shouldResumeServer = true
                            }
                        }
                        if (!isAutoConnect) {
                            _errorMessage.emit("Connection failed: ${ex.message}")
                        }
                        if (shouldResumeServer) {
                            startServer()
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error connecting to device", e)
                    var shouldResumeServer = false
                    synchronized(connectionLock) {
                        if (activeConnectJob === launchedJob) {
                            activeConnectJob = null
                        }
                        if (activeConnection == null && activeConnectJob == null) {
                            isOutgoingConnectionActive = false
                            _connectionState.value = BluetoothConnectionState.Disconnected
                            updateDeviceConnectionFlags(null)
                            shouldResumeServer = true
                        }
                    }
                    if (!isAutoConnect) {
                        _errorMessage.emit("Connection error: ${e.message}")
                    }
                    if (shouldResumeServer) {
                        startServer()
                    }
                }
            }
            activeConnectJob = launchedJob
            jobToJoin = launchedJob
        }

        try {
            jobToJoin.join()
        } catch (_: Exception) {
            return false
        }
        return _connectionState.value is BluetoothConnectionState.Connected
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

    private fun handleDisconnection(connection: BluetoothConnection, reason: String) {
        val wasIntentional: Boolean
        val droppedDevice: BluetoothDeviceModel?
        synchronized(connectionLock) {
            if (activeConnection != null && activeConnection !== connection) {
                return
            }
            wasIntentional = intentionalDisconnectInProgress
            droppedDevice = lastConnectedDevice
            activeConnection = null
            isOutgoingConnectionActive = false
            _connectionState.value = BluetoothConnectionState.Disconnected
            updateDeviceConnectionFlags(null)
        }

        Log.i(TAG, "Bluetooth disconnected: $reason (intentional=$wasIntentional)")
        if (!wasIntentional) {
            scope.launch {
                _errorMessage.emit("Disconnected: $reason")
            }
            // Resume listening as server
            startServer()
            if (droppedDevice != null) {
                reconnectionManager.onUnexpectedDisconnect(droppedDevice)
            }
        }
    }

    fun disconnect(reason: String = "User requested") {
        reconnectionManager.cancel()
        autoConnectManager.notifyManualDisconnect()
        disconnectInternal(reason, intentional = true)
        startServer()
    }

    private fun disconnectInternal(reason: String, intentional: Boolean) {
        val connToClose: BluetoothConnection?
        synchronized(connectionLock) {
            activeConnectJob?.cancel()
            activeConnectJob = null
            intentionalDisconnectInProgress = intentional
            connToClose = activeConnection
        }
        try {
            connToClose?.close(reason)
        } finally {
            synchronized(connectionLock) {
                intentionalDisconnectInProgress = false
                if (activeConnection === connToClose || activeConnection == null) {
                    activeConnection = null
                    isOutgoingConnectionActive = false
                    _connectionState.value = BluetoothConnectionState.Disconnected
                    updateDeviceConnectionFlags(null)
                }
            }
        }
    }

    fun cleanup() {
        try {
            context.unregisterReceiver(bluetoothReceiver)
        } catch (_: Exception) {}
        autoConnectManager.stop()
        reconnectionManager.cancel()
        stopDiscovery()
        stopServer()
        disconnectInternal("Application cleanup", intentional = true)
    }

    companion object {
        @Volatile
        var serverServiceStarter: ((Context) -> Unit)? = null
    }
}
