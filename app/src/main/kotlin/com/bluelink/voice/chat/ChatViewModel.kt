package com.bluelink.voice.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bluelink.voice.bluetooth.BluetoothController
import com.bluelink.voice.common.BlueLinkAppProvider
import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.common.BluetoothDeviceModel
import com.bluelink.voice.find.FindRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ChatViewModel(
    private val chatRepository: ChatRepository,
    private val bluetoothController: BluetoothController,
    private val findRepository: FindRepository
) : ViewModel() {

    val connectionState: StateFlow<BluetoothConnectionState> = chatRepository.connectionState
    val isEncryptedSessionReady: StateFlow<Boolean> = chatRepository.isEncryptedSessionReady
    val isPeerAuthorized: StateFlow<Boolean> = chatRepository.isPeerAuthorized
    val pairedDevices: StateFlow<List<BluetoothDeviceModel>> = bluetoothController.pairedDevices
    val unreadCounts: StateFlow<Map<String, Int>> = chatRepository.unreadCounts
    val totalUnreadCount: StateFlow<Int> = chatRepository.totalUnreadCount
    val events: SharedFlow<String> = chatRepository.events

    private val _manualSelectedPeer = MutableStateFlow<BluetoothDeviceModel?>(null)
    private val _isChatScreenVisible = MutableStateFlow(false)

    val selectedPeer: StateFlow<BluetoothDeviceModel?> = combine(
        connectionState,
        pairedDevices,
        _manualSelectedPeer,
        chatRepository.messagesByPeer
    ) { conn, paired, manual, historyMap ->
        when {
            conn is BluetoothConnectionState.Connected -> conn.device
            manual != null -> paired.firstOrNull { it.address == manual.address } ?: manual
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
            combine(_isChatScreenVisible, selectedPeer) { visible, peer ->
                if (visible) peer?.address else null
            }.collect { openAddr ->
                chatRepository.setOpenPeer(openAddr)
            }
        }
    }

    fun setChatVisible(visible: Boolean) {
        _isChatScreenVisible.value = visible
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

    fun sendOptimizedMedia(media: OptimizedMediaResult, caption: String): Boolean {
        val peer = selectedPeer.value ?: return false
        return chatRepository.sendOptimizedMedia(
            peerAddress = peer.address,
            peerName = peer.name,
            sourceFile = media.file,
            mediaType = media.mediaType,
            mimeType = media.mimeType,
            width = media.width,
            height = media.height,
            durationMs = media.durationMs,
            originalSizeBytes = media.originalBytes,
            caption = caption
        )
    }

    fun clearCurrentChat() {
        val peer = selectedPeer.value ?: return
        chatRepository.clearConversation(peer.address)
    }
}

class ChatViewModelFactory(
    private val app: BlueLinkAppProvider
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(ChatViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return ChatViewModel(
                chatRepository = app.chatRepository,
                bluetoothController = app.bluetoothController,
                findRepository = app.findRepository
            ) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
