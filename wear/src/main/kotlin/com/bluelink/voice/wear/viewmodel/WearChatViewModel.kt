package com.bluelink.voice.wear.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bluelink.voice.bluetooth.AutoConnectSettings
import com.bluelink.voice.bluetooth.BluetoothController
import com.bluelink.voice.chat.ChatContactSummary
import com.bluelink.voice.chat.ChatMessage
import com.bluelink.voice.chat.ChatRepository
import com.bluelink.voice.chat.buildChatContacts
import com.bluelink.voice.common.BlueLinkAppProvider
import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.common.BluetoothDeviceModel
import com.bluelink.voice.domain.CallManager
import com.bluelink.voice.find.FindRepository
import com.bluelink.voice.security.AuthorizedDevice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class WearChatViewModel(
    private val chatRepository: ChatRepository,
    private val bluetoothController: BluetoothController,
    private val callManager: CallManager,
    private val findRepository: FindRepository
) : ViewModel() {

    val connectionState: StateFlow<BluetoothConnectionState> = chatRepository.connectionState
    val isEncryptedSessionReady: StateFlow<Boolean> = chatRepository.isEncryptedSessionReady
    val isPeerAuthorized: StateFlow<Boolean> = chatRepository.isPeerAuthorized
    val pairedDevices: StateFlow<List<BluetoothDeviceModel>> = bluetoothController.pairedDevices
    val autoConnectSettings: StateFlow<AutoConnectSettings> = bluetoothController.autoConnectSettings
    val unreadCounts: StateFlow<Map<String, Int>> = chatRepository.unreadCounts
    val totalUnreadCount: StateFlow<Int> = chatRepository.totalUnreadCount
    val events: SharedFlow<String> = chatRepository.events

    private val _manualSelectedPeer = MutableStateFlow<BluetoothDeviceModel?>(null)
    private val _isChatVisible = MutableStateFlow(false)

    val contacts: StateFlow<List<ChatContactSummary>> = combine(
        pairedDevices,
        chatRepository.messagesByPeer,
        unreadCounts,
        connectionState,
        callManager.authorizedStorage.authorizedDevices,
        autoConnectSettings
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val paired = values[0] as List<BluetoothDeviceModel>
        @Suppress("UNCHECKED_CAST")
        val historyMap = values[1] as Map<String, List<ChatMessage>>
        @Suppress("UNCHECKED_CAST")
        val unreads = values[2] as Map<String, Int>
        val conn = values[3] as BluetoothConnectionState
        @Suppress("UNCHECKED_CAST")
        val authorized = values[4] as List<AuthorizedDevice>
        val autoSettings = values[5] as AutoConnectSettings

        buildChatContacts(
            pairedDevices = paired,
            messagesByPeer = historyMap,
            unreadCounts = unreads,
            connectionState = conn,
            authorizedAddresses = authorized.filter { it.isVerified }.map { it.address }.toSet(),
            autoConnectSettings = autoSettings
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val selectedPeer: StateFlow<BluetoothDeviceModel?> = combine(
        connectionState,
        pairedDevices,
        _manualSelectedPeer,
        chatRepository.messagesByPeer
    ) { conn, paired, manual, historyMap ->
        val connectedDevice = (conn as? BluetoothConnectionState.Connected)?.device
        when {
            manual != null -> {
                if (connectedDevice?.address == manual.address) {
                    connectedDevice
                } else {
                    paired.firstOrNull { it.address == manual.address } ?: manual
                }
            }
            connectedDevice != null -> connectedDevice
            paired.isNotEmpty() -> paired.first()
            historyMap.isNotEmpty() -> {
                val firstAddr = historyMap.keys.first()
                val firstName = historyMap[firstAddr]?.lastOrNull()?.peerName ?: firstAddr
                BluetoothDeviceModel(name = firstName, address = firstAddr, isBonded = true)
            }
            else -> null
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val messages: StateFlow<List<ChatMessage>> = combine(
        selectedPeer,
        chatRepository.messagesByPeer
    ) { peer, byPeer ->
        if (peer == null) emptyList() else byPeer[peer.address].orEmpty()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        viewModelScope.launch {
            combine(_isChatVisible, selectedPeer) { visible, peer ->
                if (visible) peer?.address else null
            }.collect { openAddr ->
                chatRepository.setOpenPeer(openAddr)
            }
        }
    }

    fun setChatVisible(visible: Boolean) {
        _isChatVisible.value = visible
        if (visible) {
            selectedPeer.value?.address?.let { chatRepository.markPeerRead(it) }
        }
    }

    fun selectPeer(device: BluetoothDeviceModel) {
        _manualSelectedPeer.value = device
        chatRepository.markPeerRead(device.address)
    }

    fun connectToSelectedPeer() {
        val peer = selectedPeer.value ?: return
        bluetoothController.connectToDevice(peer)
    }

    fun disconnectPeer() {
        bluetoothController.disconnect("User disconnected from Wear chat")
    }

    fun setDeviceAutoConnectEnabled(address: String, enabled: Boolean) {
        bluetoothController.setDeviceAutoConnectEnabled(address, enabled)
    }

    fun startVoiceCallWithSelected() {
        val peer = selectedPeer.value ?: return
        callManager.initiateCall(peer)
    }

    fun startVideoCallWithSelected() {
        val peer = selectedPeer.value ?: return
        callManager.initiateVideoCall(peer)
    }

    fun verifyCurrentPeer() {
        val peer = (connectionState.value as? BluetoothConnectionState.Connected)?.device
            ?: selectedPeer.value
            ?: return
        findRepository.locationExchange.approveCurrentPeer(peer)
    }

    fun sendText(text: String): Boolean {
        val peer = selectedPeer.value ?: return false
        return chatRepository.sendTextMessage(
            peerAddress = peer.address,
            peerName = peer.name,
            rawText = text
        )
    }

    fun clearCurrentChat() {
        val peer = selectedPeer.value ?: return
        chatRepository.clearConversation(peer.address)
    }
}

class WearChatViewModelFactory(
    private val app: BlueLinkAppProvider
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(WearChatViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return WearChatViewModel(
                chatRepository = app.chatRepository,
                bluetoothController = app.bluetoothController,
                callManager = app.callManager,
                findRepository = app.findRepository
            ) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
