package com.bluelink.voice.chat

import android.content.Context
import android.util.Log
import com.bluelink.voice.bluetooth.BluetoothController
import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.domain.CallManager
import com.bluelink.voice.location.LocationExchange
import com.bluelink.voice.security.LocationPacketKind
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class ChatRepository(
    private val storageDir: File,
    private val transport: ChatTransport,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    constructor(
        context: Context,
        bluetoothController: BluetoothController,
        callManager: CallManager,
        locationExchange: LocationExchange
    ) : this(
        storageDir = File(context.filesDir, "bluelink_chat"),
        transport = LocationExchangeChatTransport(
            bluetoothController = bluetoothController,
            callManager = callManager,
            locationExchange = locationExchange
        )
    )

    private val TAG = "ChatRepository"
    private val scope = CoroutineScope(ioDispatcher + SupervisorJob())
    private val mediaDir = File(storageDir, "media")
    private val historyFile = File(storageDir, "chat_history.bin")
    private val historyLock = Any()

    val connectionState: StateFlow<BluetoothConnectionState> = transport.connectionState
    val isEncryptedSessionReady: StateFlow<Boolean> = transport.isEncryptedSessionReady
    val isPeerAuthorized: StateFlow<Boolean> = transport.isPeerAuthorized

    private val _messagesByPeer = MutableStateFlow<Map<String, List<ChatMessage>>>(emptyMap())
    val messagesByPeer: StateFlow<Map<String, List<ChatMessage>>> = _messagesByPeer.asStateFlow()

    private val _unreadCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
    val unreadCounts: StateFlow<Map<String, Int>> = _unreadCounts.asStateFlow()

    private val _totalUnreadCount = MutableStateFlow(0)
    val totalUnreadCount: StateFlow<Int> = _totalUnreadCount.asStateFlow()

    private val _activeOpenPeerAddress = MutableStateFlow<String?>(null)
    val activeOpenPeerAddress: StateFlow<String?> = _activeOpenPeerAddress.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val activeSendJobs = ConcurrentHashMap<String, Job>()
    private val incomingAssemblies = ConcurrentHashMap<String, IncomingMediaAssembly>()

    init {
        storageDir.mkdirs()
        mediaDir.mkdirs()
        loadHistoryFromDisk()

        scope.launch {
            transport.incomingPayloads.collect { payload ->
                handleIncomingPayload(payload)
            }
        }

        scope.launch {
            transport.connectionState.collect { state ->
                if (state is BluetoothConnectionState.Disconnected) {
                    onTransportDisconnected()
                }
            }
        }
    }

    fun setOpenPeer(peerAddress: String?) {
        _activeOpenPeerAddress.value = peerAddress
        if (peerAddress != null) {
            markPeerRead(peerAddress)
        }
    }

    fun markPeerRead(peerAddress: String) {
        updateUnreadCounts { map ->
            if ((map[peerAddress] ?: 0) == 0) map else map - peerAddress
        }
    }

    fun sendTextMessage(
        peerAddress: String,
        peerName: String,
        rawText: String
    ): Boolean {
        val text = rawText.trim()
        if (text.isEmpty()) return false

        val connectedPeer = (transport.connectionState.value as? BluetoothConnectionState.Connected)?.device
        if (connectedPeer == null || connectedPeer.address != peerAddress) {
            emitEvent("Connect to $peerName over Bluetooth first")
            return false
        }
        if (!transport.isEncryptedSessionReady.value) {
            emitEvent("Waiting for encrypted E2EE session with $peerName...")
            return false
        }

        val messageId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val message = ChatMessage(
            id = messageId,
            peerAddress = peerAddress,
            peerName = peerName.ifBlank { connectedPeer.name },
            isOutgoing = true,
            timestampMs = now,
            text = text,
            media = null,
            transferState = ChatTransferState.SENDING,
            transferProgress = 0.5f
        )
        upsertMessage(peerAddress, message)

        val wireBytes = ChatCodec.encodeText(
            ChatTextWire(
                messageId = messageId,
                timestampMs = now,
                text = text
            )
        )
        val sent = transport.sendPacket(LocationPacketKind.CHAT_TEXT, wireBytes)
        updateMessage(peerAddress, messageId) { msg ->
            if (sent) {
                msg.copy(transferState = ChatTransferState.SENT, transferProgress = 1f)
            } else {
                msg.copy(
                    transferState = ChatTransferState.FAILED,
                    transferProgress = 0f,
                    errorMessage = "Bluetooth send failed"
                )
            }
        }
        persistHistoryToDisk()
        return sent
    }

    fun sendOptimizedMedia(
        peerAddress: String,
        peerName: String,
        sourceFile: File,
        mediaType: ChatMediaType,
        mimeType: String,
        width: Int,
        height: Int,
        durationMs: Long,
        originalSizeBytes: Long,
        caption: String = ""
    ): Boolean {
        if (!sourceFile.exists() || sourceFile.length() <= 0L) {
            emitEvent("Captured media file is missing")
            return false
        }
        if (sourceFile.length() > ChatCodec.MAX_MEDIA_BYTES) {
            emitEvent("Optimized media exceeds 8 MB Bluetooth limit")
            return false
        }

        val connectedPeer = (transport.connectionState.value as? BluetoothConnectionState.Connected)?.device
        if (connectedPeer == null || connectedPeer.address != peerAddress) {
            emitEvent("Connect to $peerName over Bluetooth first")
            return false
        }
        if (!transport.isEncryptedSessionReady.value) {
            emitEvent("Waiting for encrypted E2EE session with $peerName...")
            return false
        }

        val messageId = UUID.randomUUID().toString()
        val mediaId = UUID.randomUUID().toString()
        val ext = ChatCodec.extensionForMime(mimeType, mediaType)
        val permanentFile = File(mediaDir, "$mediaId.$ext")
        try {
            if (sourceFile.absolutePath != permanentFile.absolutePath) {
                sourceFile.copyTo(permanentFile, overwrite = true)
            }
        } catch (e: Exception) {
            emitEvent("Unable to stage media file: ${e.message}")
            return false
        }

        val bytes = try {
            permanentFile.readBytes()
        } catch (e: Exception) {
            emitEvent("Unable to read media file: ${e.message}")
            return false
        }

        val sha256 = ChatCodec.sha256Hex(bytes)
        val totalBytes = bytes.size
        val totalChunks = (totalBytes + ChatCodec.CHUNK_SIZE_BYTES - 1) / ChatCodec.CHUNK_SIZE_BYTES
        val now = System.currentTimeMillis()

        val attachment = ChatMediaAttachment(
            mediaId = mediaId,
            mediaType = mediaType,
            localFilePath = permanentFile.absolutePath,
            mimeType = mimeType,
            width = width,
            height = height,
            durationMs = durationMs,
            originalSizeBytes = originalSizeBytes.coerceAtLeast(totalBytes.toLong()),
            optimizedSizeBytes = totalBytes.toLong(),
            sha256Hex = sha256
        )
        val chatMessage = ChatMessage(
            id = messageId,
            peerAddress = peerAddress,
            peerName = peerName.ifBlank { connectedPeer.name },
            isOutgoing = true,
            timestampMs = now,
            text = caption.trim(),
            media = attachment,
            transferState = ChatTransferState.SENDING,
            transferProgress = 0f
        )
        upsertMessage(peerAddress, chatMessage)
        persistHistoryToDisk()

        val job = scope.launch {
            try {
                val metaWire = ChatCodec.encodeMediaMeta(
                    ChatMediaMetaWire(
                        messageId = messageId,
                        mediaId = mediaId,
                        mediaType = mediaType,
                        mimeType = mimeType,
                        width = width,
                        height = height,
                        durationMs = durationMs,
                        originalSizeBytes = attachment.originalSizeBytes,
                        totalBytes = totalBytes,
                        totalChunks = totalChunks,
                        sha256Hex = sha256,
                        caption = caption.trim(),
                        timestampMs = now
                    )
                )
                if (!transport.sendPacket(LocationPacketKind.CHAT_MEDIA_META, metaWire)) {
                    markSendFailed(peerAddress, messageId, "Failed to send media metadata")
                    return@launch
                }

                for (chunkIndex in 0 until totalChunks) {
                    if (!isActive ||
                        (transport.connectionState.value as? BluetoothConnectionState.Connected)?.device?.address != peerAddress ||
                        !transport.isEncryptedSessionReady.value
                    ) {
                        markSendFailed(peerAddress, messageId, "Connection lost during transfer")
                        return@launch
                    }

                    val start = chunkIndex * ChatCodec.CHUNK_SIZE_BYTES
                    val end = minOf(start + ChatCodec.CHUNK_SIZE_BYTES, totalBytes)
                    val slice = bytes.copyOfRange(start, end)
                    val chunkWire = ChatCodec.encodeMediaChunk(
                        ChatMediaChunkWire(
                            mediaId = mediaId,
                            chunkIndex = chunkIndex,
                            totalChunks = totalChunks,
                            data = slice
                        )
                    )
                    if (!transport.sendPacket(LocationPacketKind.CHAT_MEDIA_CHUNK, chunkWire)) {
                        markSendFailed(peerAddress, messageId, "Failed on chunk ${chunkIndex + 1}/$totalChunks")
                        return@launch
                    }

                    val progress = (chunkIndex + 1).toFloat() / totalChunks.toFloat()
                    updateMessage(peerAddress, messageId) { msg ->
                        if (msg.transferState == ChatTransferState.SENDING) {
                            msg.copy(transferProgress = progress)
                        } else {
                            msg
                        }
                    }

                    val paceDelayMs = if (transport.isVoiceCallActive.value) 10L else 4L
                    delay(paceDelayMs)
                }

                updateMessage(peerAddress, messageId) { msg ->
                    if (msg.transferState == ChatTransferState.SENDING) {
                        msg.copy(transferState = ChatTransferState.SENT, transferProgress = 1f)
                    } else {
                        msg
                    }
                }
                persistHistoryToDisk()
            } finally {
                activeSendJobs.remove(mediaId)
            }
        }
        activeSendJobs[mediaId] = job
        return true
    }

    fun clearConversation(peerAddress: String) {
        activeSendJobs.values.forEach { it.cancel() }
        activeSendJobs.clear()
        incomingAssemblies.entries.removeIf { it.value.peerAddress == peerAddress }

        val removed = _messagesByPeer.value[peerAddress].orEmpty()
        removed.mapNotNull { it.media?.localFilePath }.forEach { path ->
            try {
                File(path).delete()
            } catch (_: Exception) {}
        }

        _messagesByPeer.update { it - peerAddress }
        updateUnreadCounts { it - peerAddress }
        persistHistoryToDisk()
    }

    fun cleanup() {
        activeSendJobs.values.forEach { it.cancel() }
        activeSendJobs.clear()
        incomingAssemblies.clear()
        scope.cancel()
    }

    private fun markSendFailed(peerAddress: String, messageId: String, reason: String) {
        updateMessage(peerAddress, messageId) { msg ->
            msg.copy(
                transferState = ChatTransferState.FAILED,
                errorMessage = reason
            )
        }
        persistHistoryToDisk()
        emitEvent(reason)
    }

    private fun handleIncomingPayload(incoming: IncomingChatPayload) {
        when (incoming.kind) {
            LocationPacketKind.CHAT_TEXT -> handleIncomingText(incoming)
            LocationPacketKind.CHAT_MEDIA_META -> handleIncomingMediaMeta(incoming)
            LocationPacketKind.CHAT_MEDIA_CHUNK -> handleIncomingMediaChunk(incoming)
            LocationPacketKind.CHAT_MEDIA_ACK -> handleIncomingAck(incoming)
            else -> {}
        }
    }

    private fun handleIncomingText(incoming: IncomingChatPayload) {
        val wire = ChatCodec.decodeText(incoming.payload) ?: return
        val existing = _messagesByPeer.value[incoming.peerAddress].orEmpty().any { it.id == wire.messageId }
        if (!existing) {
            val msg = ChatMessage(
                id = wire.messageId,
                peerAddress = incoming.peerAddress,
                peerName = incoming.peerName,
                isOutgoing = false,
                timestampMs = wire.timestampMs,
                text = wire.text,
                media = null,
                transferState = ChatTransferState.DELIVERED,
                transferProgress = 1f
            )
            upsertMessage(incoming.peerAddress, msg)
            incrementUnreadIfNeeded(incoming.peerAddress)
            persistHistoryToDisk()
        }
        sendAck(wire.messageId, mediaId = null, success = true, reason = "OK")
    }

    private fun handleIncomingMediaMeta(incoming: IncomingChatPayload) {
        val meta = ChatCodec.decodeMediaMeta(incoming.payload) ?: return
        val assembly = IncomingMediaAssembly(
            peerAddress = incoming.peerAddress,
            peerName = incoming.peerName,
            meta = meta,
            chunks = arrayOfNulls(meta.totalChunks)
        )
        incomingAssemblies[meta.mediaId] = assembly

        val placeholder = ChatMessage(
            id = meta.messageId,
            peerAddress = incoming.peerAddress,
            peerName = incoming.peerName,
            isOutgoing = false,
            timestampMs = meta.timestampMs,
            text = meta.caption,
            media = ChatMediaAttachment(
                mediaId = meta.mediaId,
                mediaType = meta.mediaType,
                localFilePath = null,
                mimeType = meta.mimeType,
                width = meta.width,
                height = meta.height,
                durationMs = meta.durationMs,
                originalSizeBytes = meta.originalSizeBytes,
                optimizedSizeBytes = meta.totalBytes.toLong(),
                sha256Hex = meta.sha256Hex
            ),
            transferState = ChatTransferState.RECEIVING,
            transferProgress = 0f
        )
        upsertMessage(incoming.peerAddress, placeholder)
    }

    private fun handleIncomingMediaChunk(incoming: IncomingChatPayload) {
        val chunk = ChatCodec.decodeMediaChunk(incoming.payload) ?: return
        val assembly = incomingAssemblies[chunk.mediaId] ?: return
        if (chunk.totalChunks != assembly.meta.totalChunks ||
            chunk.chunkIndex !in 0 until assembly.meta.totalChunks
        ) {
            return
        }

        val isComplete = synchronized(assembly) {
            if (assembly.chunks[chunk.chunkIndex] == null) {
                assembly.chunks[chunk.chunkIndex] = chunk.data
                assembly.receivedCount++
            }
            assembly.receivedCount == assembly.meta.totalChunks
        }

        val progress = synchronized(assembly) {
            assembly.receivedCount.toFloat() / assembly.meta.totalChunks.toFloat()
        }

        if (!isComplete) {
            updateMessage(assembly.peerAddress, assembly.meta.messageId) { msg ->
                msg.copy(
                    transferState = ChatTransferState.RECEIVING,
                    transferProgress = progress
                )
            }
            return
        }

        incomingAssemblies.remove(chunk.mediaId)
        val out = ByteArrayOutputStream(assembly.meta.totalBytes)
        for (part in assembly.chunks) {
            if (part == null) {
                failIncomingMedia(assembly, "Missing chunk")
                return
            }
            out.write(part)
        }
        val assembledBytes = out.toByteArray()
        if (assembledBytes.size != assembly.meta.totalBytes) {
            failIncomingMedia(assembly, "Media byte count mismatch")
            return
        }
        val actualSha = ChatCodec.sha256Hex(assembledBytes)
        if (!actualSha.equals(assembly.meta.sha256Hex, ignoreCase = true)) {
            failIncomingMedia(assembly, "SHA-256 verification failed")
            return
        }

        val ext = ChatCodec.extensionForMime(assembly.meta.mimeType, assembly.meta.mediaType)
        val destFile = File(mediaDir, "${assembly.meta.mediaId}.$ext")
        try {
            FileOutputStream(destFile).use { it.write(assembledBytes) }
        } catch (e: Exception) {
            failIncomingMedia(assembly, "Failed saving media: ${e.message}")
            return
        }

        updateMessage(assembly.peerAddress, assembly.meta.messageId) { msg ->
            msg.copy(
                media = msg.media?.copy(localFilePath = destFile.absolutePath),
                transferState = ChatTransferState.DELIVERED,
                transferProgress = 1f,
                errorMessage = null
            )
        }
        incrementUnreadIfNeeded(assembly.peerAddress)
        persistHistoryToDisk()
        sendAck(assembly.meta.messageId, assembly.meta.mediaId, success = true, reason = "OK")
    }

    private fun failIncomingMedia(assembly: IncomingMediaAssembly, reason: String) {
        updateMessage(assembly.peerAddress, assembly.meta.messageId) { msg ->
            msg.copy(
                transferState = ChatTransferState.FAILED,
                errorMessage = reason
            )
        }
        persistHistoryToDisk()
        sendAck(assembly.meta.messageId, assembly.meta.mediaId, success = false, reason = reason)
    }

    private fun handleIncomingAck(incoming: IncomingChatPayload) {
        val ack = ChatCodec.decodeMediaAck(incoming.payload) ?: return
        updateMessage(incoming.peerAddress, ack.messageId) { msg ->
            if (ack.success) {
                msg.copy(
                    transferState = ChatTransferState.DELIVERED,
                    transferProgress = 1f,
                    errorMessage = null
                )
            } else {
                msg.copy(
                    transferState = ChatTransferState.FAILED,
                    errorMessage = ack.reason.ifBlank { "Delivery rejected by peer" }
                )
            }
        }
        persistHistoryToDisk()
    }

    private fun sendAck(messageId: String, mediaId: String?, success: Boolean, reason: String) {
        val bytes = ChatCodec.encodeMediaAck(
            ChatMediaAckWire(
                messageId = messageId,
                mediaId = mediaId,
                success = success,
                reason = reason
            )
        )
        transport.sendPacket(LocationPacketKind.CHAT_MEDIA_ACK, bytes)
    }

    private fun onTransportDisconnected() {
        activeSendJobs.values.forEach { it.cancel() }
        activeSendJobs.clear()
        incomingAssemblies.clear()

        var changed = false
        _messagesByPeer.update { all ->
            all.mapValues { (_, list) ->
                list.map { msg ->
                    if (msg.transferState == ChatTransferState.SENDING ||
                        msg.transferState == ChatTransferState.RECEIVING
                    ) {
                        changed = true
                        msg.copy(
                            transferState = ChatTransferState.FAILED,
                            errorMessage = "Bluetooth disconnected"
                        )
                    } else {
                        msg
                    }
                }
            }
        }
        if (changed) {
            persistHistoryToDisk()
        }
    }

    private fun incrementUnreadIfNeeded(peerAddress: String) {
        if (_activeOpenPeerAddress.value != peerAddress) {
            updateUnreadCounts { map ->
                map + (peerAddress to ((map[peerAddress] ?: 0) + 1))
            }
        }
    }

    private fun updateUnreadCounts(transform: (Map<String, Int>) -> Map<String, Int>) {
        synchronized(historyLock) {
            _unreadCounts.update(transform)
            _totalUnreadCount.value = _unreadCounts.value.values.sum()
        }
    }

    private fun upsertMessage(peerAddress: String, message: ChatMessage) {
        synchronized(historyLock) {
            _messagesByPeer.update { current ->
                val list = current[peerAddress].orEmpty()
                val idx = list.indexOfFirst { it.id == message.id }
                val updated = if (idx >= 0) {
                    list.toMutableList().apply { set(idx, message) }
                } else {
                    (list + message).sortedBy { it.timestampMs }
                }
                current + (peerAddress to updated)
            }
        }
    }

    private fun updateMessage(
        peerAddress: String,
        messageId: String,
        transform: (ChatMessage) -> ChatMessage
    ) {
        synchronized(historyLock) {
            _messagesByPeer.update { current ->
                val list = current[peerAddress] ?: return@update current
                val idx = list.indexOfFirst { it.id == messageId }
                if (idx < 0) return@update current
                val updated = list.toMutableList().apply { set(idx, transform(this[idx])) }
                current + (peerAddress to updated)
            }
        }
    }

    private fun persistHistoryToDisk() {
        val snapshot = synchronized(historyLock) { _messagesByPeer.value }
        try {
            synchronized(historyLock) {
                storageDir.mkdirs()
                val tmp = File(storageDir, "chat_history.bin.tmp")
                DataOutputStream(BufferedOutputStream(FileOutputStream(tmp))).use { out ->
                    out.writeInt(HISTORY_MAGIC)
                    out.writeInt(HISTORY_VERSION)
                    out.writeInt(snapshot.size)
                    for ((peerAddress, messages) in snapshot) {
                        writeString(out, peerAddress)
                        out.writeInt(messages.size)
                        for (msg in messages) {
                            writeString(out, msg.id)
                            writeString(out, msg.peerAddress)
                            writeString(out, msg.peerName)
                            out.writeBoolean(msg.isOutgoing)
                            out.writeLong(msg.timestampMs)
                            writeString(out, msg.text)
                            out.writeUTF(msg.transferState.name)
                            out.writeFloat(msg.transferProgress)
                            writeNullableString(out, msg.errorMessage)
                            val media = msg.media
                            out.writeBoolean(media != null)
                            if (media != null) {
                                writeString(out, media.mediaId)
                                out.writeByte(media.mediaType.id.toInt())
                                writeNullableString(out, media.localFilePath)
                                writeString(out, media.mimeType)
                                out.writeInt(media.width)
                                out.writeInt(media.height)
                                out.writeLong(media.durationMs)
                                out.writeLong(media.originalSizeBytes)
                                out.writeLong(media.optimizedSizeBytes)
                                writeString(out, media.sha256Hex)
                            }
                        }
                    }
                }
                if (historyFile.exists()) historyFile.delete()
                tmp.renameTo(historyFile)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed saving chat history: ${e.message}")
        }
    }

    private fun loadHistoryFromDisk() {
        if (!historyFile.exists()) return
        try {
            synchronized(historyLock) {
                DataInputStream(BufferedInputStream(FileInputStream(historyFile))).use { input ->
                    val magic = input.readInt()
                    val version = input.readInt()
                    if (magic != HISTORY_MAGIC || version != HISTORY_VERSION) return
                    val peerCount = input.readInt().coerceIn(0, 1000)
                    val loaded = LinkedHashMap<String, List<ChatMessage>>(peerCount)
                    repeat(peerCount) {
                        val peerAddress = readString(input)
                        val msgCount = input.readInt().coerceIn(0, 10000)
                        val list = ArrayList<ChatMessage>(msgCount)
                        repeat(msgCount) {
                            val id = readString(input)
                            val msgPeerAddr = readString(input)
                            val peerName = readString(input)
                            val isOutgoing = input.readBoolean()
                            val timestampMs = input.readLong()
                            val text = readString(input)
                            val rawState = runCatching {
                                ChatTransferState.valueOf(input.readUTF())
                            }.getOrDefault(ChatTransferState.FAILED)
                            val progress = input.readFloat()
                            val errMsg = readNullableString(input)
                            val hasMedia = input.readBoolean()
                            val media = if (hasMedia) {
                                val mediaId = readString(input)
                                val mediaType = ChatMediaType.fromId(input.readByte()) ?: ChatMediaType.IMAGE
                                val localPath = readNullableString(input)
                                val mimeType = readString(input)
                                val width = input.readInt()
                                val height = input.readInt()
                                val durationMs = input.readLong()
                                val originalBytes = input.readLong()
                                val optimizedBytes = input.readLong()
                                val sha = readString(input)
                                ChatMediaAttachment(
                                    mediaId = mediaId,
                                    mediaType = mediaType,
                                    localFilePath = localPath,
                                    mimeType = mimeType,
                                    width = width,
                                    height = height,
                                    durationMs = durationMs,
                                    originalSizeBytes = originalBytes,
                                    optimizedSizeBytes = optimizedBytes,
                                    sha256Hex = sha
                                )
                            } else null

                            val finalState = if (rawState == ChatTransferState.SENDING ||
                                rawState == ChatTransferState.RECEIVING
                            ) {
                                ChatTransferState.FAILED
                            } else {
                                rawState
                            }
                            val finalErr = if (rawState != finalState && errMsg == null) {
                                "Interrupted before completion"
                            } else {
                                errMsg
                            }

                            list.add(
                                ChatMessage(
                                    id = id,
                                    peerAddress = msgPeerAddr,
                                    peerName = peerName,
                                    isOutgoing = isOutgoing,
                                    timestampMs = timestampMs,
                                    text = text,
                                    media = media,
                                    transferState = finalState,
                                    transferProgress = if (finalState == ChatTransferState.FAILED) progress else 1f,
                                    errorMessage = finalErr
                                )
                            )
                        }
                        loaded[peerAddress] = list
                    }
                    _messagesByPeer.value = loaded
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed loading chat history: ${e.message}")
        }
    }

    private fun writeString(out: DataOutputStream, value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        out.writeInt(bytes.size)
        if (bytes.isNotEmpty()) out.write(bytes)
    }

    private fun writeNullableString(out: DataOutputStream, value: String?) {
        if (value == null) {
            out.writeInt(-1)
        } else {
            writeString(out, value)
        }
    }

    private fun readString(input: DataInputStream): String {
        val len = input.readInt()
        if (len <= 0) return ""
        val bytes = ByteArray(len)
        input.readFully(bytes)
        return String(bytes, Charsets.UTF_8)
    }

    private fun readNullableString(input: DataInputStream): String? {
        val len = input.readInt()
        if (len < 0) return null
        if (len == 0) return ""
        val bytes = ByteArray(len)
        input.readFully(bytes)
        return String(bytes, Charsets.UTF_8)
    }

    private fun emitEvent(msg: String) {
        scope.launch { _events.emit(msg) }
    }

    private class IncomingMediaAssembly(
        val peerAddress: String,
        val peerName: String,
        val meta: ChatMediaMetaWire,
        val chunks: Array<ByteArray?>,
        var receivedCount: Int = 0
    )

    companion object {
        private const val HISTORY_MAGIC = 0x424C4348 // "BLCH"
        private const val HISTORY_VERSION = 1
    }
}
