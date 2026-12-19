package com.bluelink.voice.pro.group

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.util.Log
import com.bluelink.voice.bluetooth.BluetoothConnection
import com.bluelink.voice.bluetooth.ProtocolMessage
import com.bluelink.voice.common.Constants
import com.bluelink.voice.security.AuthorizedDeviceStorage
import com.bluelink.voice.security.DeviceIdentity
import com.bluelink.voice.security.IdentityCheckResult
import com.bluelink.voice.security.KeyExchange
import com.bluelink.voice.security.LocationPacketKind
import com.bluelink.voice.security.SecureLocationPacket
import com.bluelink.voice.security.SessionCipher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Abstraction for multi-peer Bluetooth RFCOMM transport.
 *
 * Unlike BlueLink's 1-to-1 [com.bluelink.voice.bluetooth.BluetoothController] (which holds a single
 * RFCOMM socket on [Constants.BLUELINK_UUID]), BlueLink Pro hosts a star-topology RFCOMM piconet
 * on [Constants.BLUELINK_PRO_GROUP_UUID] capable of maintaining up to [MAX_GROUP_PEERS] concurrent
 * encrypted peer links simultaneously.
 */
interface MultiPeerTransport {
    fun startHostServer(
        onPeerConnected: (address: String, displayName: String, isOutgoing: Boolean) -> Unit,
        onMessage: (fromAddress: String, message: ProtocolMessage) -> Unit,
        onPeerDisconnected: (address: String, reason: String) -> Unit
    ): Boolean

    fun stopHostServer()

    fun connectToPeer(
        address: String,
        displayName: String,
        onPeerConnected: (address: String, displayName: String, isOutgoing: Boolean) -> Unit,
        onMessage: (fromAddress: String, message: ProtocolMessage) -> Unit,
        onPeerDisconnected: (address: String, reason: String) -> Unit
    ): Boolean

    fun sendToPeer(address: String, message: ProtocolMessage): Boolean
    fun disconnectPeer(address: String, reason: String = "Disconnected")
    fun disconnectAll(reason: String = "Group ended")
    fun connectedPeerAddresses(): Set<String>

    companion object {
        const val MAX_GROUP_PEERS = 4
    }
}

/**
 * Production Android Bluetooth Classic RFCOMM star-topology multi-peer transport.
 * Runs on [Constants.BLUELINK_PRO_GROUP_UUID] so 1-to-1 Free↔Pro compatibility on
 * [Constants.BLUELINK_UUID] is never disturbed.
 */
class RfcommMultiPeerTransport(
    private val bluetoothAdapter: BluetoothAdapter?
) : MultiPeerTransport {

    private val TAG = "RfcommMultiPeerTransport"
    private val links = ConcurrentHashMap<String, BluetoothConnection>()
    private val isHosting = AtomicBoolean(false)
    private var serverSocket: BluetoothServerSocket? = null
    private var acceptThread: Thread? = null

    @SuppressLint("MissingPermission")
    override fun startHostServer(
        onPeerConnected: (String, String, Boolean) -> Unit,
        onMessage: (String, ProtocolMessage) -> Unit,
        onPeerDisconnected: (String, String) -> Unit
    ): Boolean {
        val adapter = bluetoothAdapter ?: return false
        if (!adapter.isEnabled) return false
        if (isHosting.get()) return true

        return try {
            val server = adapter.listenUsingRfcommWithServiceRecord(
                Constants.PRO_GROUP_SERVICE_NAME,
                Constants.BLUELINK_PRO_GROUP_UUID
            )
            serverSocket = server
            isHosting.set(true)
            acceptThread = Thread({
                while (isHosting.get()) {
                    try {
                        val socket = server.accept() ?: continue
                        if (links.size >= MultiPeerTransport.MAX_GROUP_PEERS) {
                            Log.w(TAG, "Rejecting group peer: max ${MultiPeerTransport.MAX_GROUP_PEERS} peers reached")
                            try { socket.close() } catch (_: Exception) {}
                            continue
                        }
                        attachSocket(socket, isOutgoing = false, onPeerConnected, onMessage, onPeerDisconnected)
                    } catch (e: IOException) {
                        if (isHosting.get()) {
                            Log.w(TAG, "Group accept loop stopped: ${e.message}")
                        }
                        break
                    }
                }
            }, "BT-ProGroupHostAccept").apply { start() }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start Pro multi-peer RFCOMM host", e)
            stopHostServer()
            false
        }
    }

    override fun stopHostServer() {
        isHosting.set(false)
        try { serverSocket?.close() } catch (_: Exception) {}
        serverSocket = null
        acceptThread?.interrupt()
        acceptThread = null
    }

    @SuppressLint("MissingPermission")
    override fun connectToPeer(
        address: String,
        displayName: String,
        onPeerConnected: (String, String, Boolean) -> Unit,
        onMessage: (String, ProtocolMessage) -> Unit,
        onPeerDisconnected: (String, String) -> Unit
    ): Boolean {
        val adapter = bluetoothAdapter ?: return false
        if (!adapter.isEnabled) return false
        val norm = address.trim().uppercase()
        if (links.containsKey(norm)) return true
        if (links.size >= MultiPeerTransport.MAX_GROUP_PEERS) return false

        Thread({
            try {
                val remoteDevice = adapter.getRemoteDevice(norm)
                val socket = remoteDevice.createRfcommSocketToServiceRecord(Constants.BLUELINK_PRO_GROUP_UUID)
                socket.connect()
                attachSocket(socket, isOutgoing = true, onPeerConnected, onMessage, onPeerDisconnected)
            } catch (e: Exception) {
                Log.w(TAG, "Failed connecting to Pro group peer $norm: ${e.message}")
                onPeerDisconnected(norm, e.message ?: "Connect failed")
            }
        }, "BT-ProGroupConnect-$norm").start()
        return true
    }

    @SuppressLint("MissingPermission")
    private fun attachSocket(
        socket: BluetoothSocket,
        isOutgoing: Boolean,
        onPeerConnected: (String, String, Boolean) -> Unit,
        onMessage: (String, ProtocolMessage) -> Unit,
        onPeerDisconnected: (String, String) -> Unit
    ) {
        val normAddress = socket.remoteDevice?.address?.trim()?.uppercase() ?: return
        val name = try {
            socket.remoteDevice?.name?.takeIf { it.isNotBlank() } ?: normAddress
        } catch (_: SecurityException) {
            normAddress
        }

        links.remove(normAddress)?.close("Replaced by new group link")

        val conn = BluetoothConnection(
            socket = socket,
            onMessageReceived = { msg -> onMessage(normAddress, msg) },
            onDisconnected = { reason ->
                links.remove(normAddress)
                onPeerDisconnected(normAddress, reason)
            }
        )
        links[normAddress] = conn
        conn.start()
        onPeerConnected(normAddress, name, isOutgoing)
    }

    override fun sendToPeer(address: String, message: ProtocolMessage): Boolean {
        val conn = links[address.trim().uppercase()] ?: return false
        return conn.sendMessage(message)
    }

    override fun disconnectPeer(address: String, reason: String) {
        links.remove(address.trim().uppercase())?.close(reason)
    }

    override fun disconnectAll(reason: String) {
        stopHostServer()
        val snapshot = links.values.toList()
        links.clear()
        snapshot.forEach { it.close(reason) }
    }

    override fun connectedPeerAddresses(): Set<String> = links.keys.toSet()
}

/**
 * Coordinates BlueLink Pro multi-peer encrypted group sessions:
 * - Per-peer ECDH P-256 + AES-256-GCM session keys (no shared plaintext or unencrypted relay)
 * - Group creation, invitations, membership sync, and member removal
 * - Encrypted group chat fan-out and deduplication
 * - Group voice session relay + speaker state + PCM16 mixing support
 * - Real-time per-peer connection quality telemetry (RTT latency, packet loss, link tier)
 */
class GroupCommunicationManager(
    private val localAddressProvider: () -> String,
    private val localNameProvider: () -> String,
    private val deviceIdentity: DeviceIdentity,
    private val authorizedStorage: AuthorizedDeviceStorage,
    private val transport: MultiPeerTransport,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private data class PeerCryptoState(
        val address: String,
        val displayName: String,
        var keyExchange: KeyExchange? = null,
        var cipher: SessionCipher? = null,
        var sessionId: Long = 0L,
        var isIdentityVerified: Boolean = false,
        var sentPackets: Int = 0,
        var failedPackets: Int = 0,
        var lastPingSentAtMs: Long = 0L,
        var lastLatencyMs: Long = 0L,
        var lastSeenMs: Long = 0L
    )

    private val peerSessions = ConcurrentHashMap<String, PeerCryptoState>()
    private val seenMessageIds = ConcurrentHashMap.newKeySet<String>()
    private val voiceSeqCounter = AtomicInteger(0)

    private val _activeGroup = MutableStateFlow<GroupSession?>(null)
    val activeGroup: StateFlow<GroupSession?> = _activeGroup.asStateFlow()

    private val _pendingInvitations = MutableStateFlow<List<GroupInvitation>>(emptyList())
    val pendingInvitations: StateFlow<List<GroupInvitation>> = _pendingInvitations.asStateFlow()

    private val _messages = MutableStateFlow<List<GroupMessage>>(emptyList())
    val messages: StateFlow<List<GroupMessage>> = _messages.asStateFlow()

    private val _incomingVoiceFrames = MutableSharedFlow<GroupVoiceWirePayload>(extraBufferCapacity = 64)
    val incomingVoiceFrames: SharedFlow<GroupVoiceWirePayload> = _incomingVoiceFrames.asSharedFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val events: SharedFlow<String> = _events.asSharedFlow()

    @Synchronized
    fun createGroup(name: String, invitedPeers: List<Pair<String, String>> = emptyList()): GroupSession {
        val cleanName = name.trim().ifBlank { "BlueLink Pro Group" }
        val groupId = "grp-${UUID.randomUUID().toString().take(8)}"
        val hostAddress = localAddressProvider().trim().uppercase()
        val hostName = localNameProvider().ifBlank { "Host" }

        val initialMembers = mutableListOf(
            GroupMember(
                address = hostAddress,
                displayName = hostName,
                role = GroupMemberRole.HOST,
                status = GroupMemberStatus.CONNECTED,
                isIdentityVerified = true,
                quality = PeerConnectionQuality(
                    address = hostAddress,
                    latencyMs = 0L,
                    packetLossPercent = 0f,
                    lastHeartbeatMs = clock(),
                    tier = LinkQualityTier.EXCELLENT
                )
            )
        )

        invitedPeers.take(MultiPeerTransport.MAX_GROUP_PEERS).forEach { (addr, peerName) ->
            val norm = addr.trim().uppercase()
            if (norm != hostAddress) {
                initialMembers.add(
                    GroupMember(
                        address = norm,
                        displayName = peerName.ifBlank { norm },
                        role = GroupMemberRole.MEMBER,
                        status = GroupMemberStatus.INVITED,
                        isIdentityVerified = authorizedStorage.isDeviceAuthorized(norm)
                    )
                )
            }
        }

        val session = GroupSession(
            groupId = groupId,
            name = cleanName,
            hostAddress = hostAddress,
            hostName = hostName,
            isLocalHost = true,
            members = initialMembers,
            createdAtMs = clock()
        )
        _activeGroup.value = session
        _messages.value = emptyList()

        transport.startHostServer(
            onPeerConnected = ::handlePeerConnected,
            onMessage = ::handleProtocolMessage,
            onPeerDisconnected = ::handlePeerDisconnected
        )

        initialMembers.filter { it.role == GroupMemberRole.MEMBER }.forEach { member ->
            connectAndInviteMember(member.address, member.displayName)
        }
        return session
    }

    @Synchronized
    fun inviteMember(address: String, displayName: String): Boolean {
        val group = _activeGroup.value ?: return false
        if (!group.isLocalHost) return false
        val norm = address.trim().uppercase()
        if (group.members.count { it.role == GroupMemberRole.MEMBER && it.status != GroupMemberStatus.REMOVED && it.status != GroupMemberStatus.LEFT } >= MultiPeerTransport.MAX_GROUP_PEERS) {
            emitEvent("Maximum ${MultiPeerTransport.MAX_GROUP_PEERS} group peers reached for Bluetooth RFCOMM piconet")
            return false
        }
        val exists = group.members.any { it.address == norm }
        val updatedMembers = if (exists) {
            group.members.map {
                if (it.address == norm) it.copy(status = GroupMemberStatus.CONNECTING) else it
            }
        } else {
            group.members + GroupMember(
                address = norm,
                displayName = displayName.ifBlank { norm },
                role = GroupMemberRole.MEMBER,
                status = GroupMemberStatus.CONNECTING,
                isIdentityVerified = authorizedStorage.isDeviceAuthorized(norm)
            )
        }
        _activeGroup.value = group.copy(members = updatedMembers)
        connectAndInviteMember(norm, displayName)
        return true
    }

    @Synchronized
    fun removeMember(address: String) {
        val group = _activeGroup.value ?: return
        if (!group.isLocalHost) return
        val norm = address.trim().uppercase()
        sendEncryptedGroupControl(
            peerAddress = norm,
            payload = GroupControlPayload(
                action = GroupControlAction.LEAVE,
                groupId = group.groupId,
                groupName = group.name,
                senderAddress = group.hostAddress,
                senderName = group.hostName,
                detail = "Removed by group host"
            )
        )
        transport.disconnectPeer(norm, "Removed from group")
        peerSessions.remove(norm)?.cipher?.close()
        _activeGroup.value = group.copy(
            members = group.members.filterNot { it.address == norm }
        )
        broadcastMembershipSync()
    }

    @Synchronized
    fun acceptInvitation(groupId: String): Boolean {
        val invite = _pendingInvitations.value.firstOrNull { it.groupId == groupId } ?: return false
        _pendingInvitations.update { list -> list.filterNot { it.groupId == groupId } }

        val localAddr = localAddressProvider().trim().uppercase()
        val localName = localNameProvider().ifBlank { "Member" }
        _activeGroup.value = GroupSession(
            groupId = invite.groupId,
            name = invite.groupName,
            hostAddress = invite.hostAddress,
            hostName = invite.hostName,
            isLocalHost = false,
            members = listOf(
                GroupMember(
                    address = invite.hostAddress,
                    displayName = invite.hostName,
                    role = GroupMemberRole.HOST,
                    status = GroupMemberStatus.CONNECTED,
                    isIdentityVerified = peerSessions[invite.hostAddress]?.isIdentityVerified == true
                ),
                GroupMember(
                    address = localAddr,
                    displayName = localName,
                    role = GroupMemberRole.MEMBER,
                    status = GroupMemberStatus.CONNECTED,
                    isIdentityVerified = true
                )
            ),
            createdAtMs = clock()
        )
        _messages.value = emptyList()

        return sendEncryptedGroupControl(
            peerAddress = invite.hostAddress,
            payload = GroupControlPayload(
                action = GroupControlAction.JOIN_ACCEPT,
                groupId = invite.groupId,
                groupName = invite.groupName,
                senderAddress = localAddr,
                senderName = localName
            )
        )
    }

    @Synchronized
    fun declineInvitation(groupId: String) {
        val invite = _pendingInvitations.value.firstOrNull { it.groupId == groupId } ?: return
        _pendingInvitations.update { list -> list.filterNot { it.groupId == groupId } }
        sendEncryptedGroupControl(
            peerAddress = invite.hostAddress,
            payload = GroupControlPayload(
                action = GroupControlAction.JOIN_DECLINE,
                groupId = invite.groupId,
                groupName = invite.groupName,
                senderAddress = localAddressProvider().trim().uppercase(),
                senderName = localNameProvider()
            )
        )
        transport.disconnectPeer(invite.hostAddress, "Invitation declined")
    }

    @Synchronized
    fun connectToGroupHost(hostAddress: String, hostName: String): Boolean {
        val norm = hostAddress.trim().uppercase()
        return transport.connectToPeer(
            address = norm,
            displayName = hostName,
            onPeerConnected = ::handlePeerConnected,
            onMessage = ::handleProtocolMessage,
            onPeerDisconnected = ::handlePeerDisconnected
        )
    }

    @Synchronized
    fun startGroupVoiceSession(mode: GroupVoiceMode = GroupVoiceMode.PUSH_TO_TALK): Boolean {
        val group = _activeGroup.value ?: return false
        _activeGroup.value = group.copy(
            isVoiceSessionActive = true,
            voiceMode = mode,
            isLocalMuted = false
        )
        broadcastVoiceState("ACTIVE:${mode.name}")
        return true
    }

    @Synchronized
    fun stopGroupVoiceSession() {
        val group = _activeGroup.value ?: return
        _activeGroup.value = group.copy(
            isVoiceSessionActive = false,
            isLocalSpeaking = false
        )
        broadcastVoiceState("STOPPED")
    }

    @Synchronized
    fun setLocalVoiceTalking(talking: Boolean) {
        val group = _activeGroup.value ?: return
        if (!group.isVoiceSessionActive) return
        _activeGroup.value = group.copy(isLocalSpeaking = talking)
        broadcastVoiceState(if (talking) "TALKING:1" else "TALKING:0")
    }

    @Synchronized
    fun toggleLocalMute(): Boolean {
        val group = _activeGroup.value ?: return false
        val next = !group.isLocalMuted
        _activeGroup.value = group.copy(isLocalMuted = next, isLocalSpeaking = if (next) false else group.isLocalSpeaking)
        return next
    }

    @Synchronized
    fun sendGroupMessage(rawText: String): GroupMessage? {
        val group = _activeGroup.value ?: return null
        val text = rawText.trim()
        if (text.isEmpty()) return null

        val localAddr = localAddressProvider().trim().uppercase()
        val localName = localNameProvider().ifBlank { "Me" }
        val msgId = UUID.randomUUID().toString()
        val now = clock()
        seenMessageIds.add(msgId)

        val wire = GroupChatWirePayload(
            messageId = msgId,
            groupId = group.groupId,
            senderAddress = localAddr,
            senderName = localName,
            text = text,
            timestampMs = now
        )

        var delivered = 0
        val targets = peerSessions.values.filter { it.cipher != null }
        for (peer in targets) {
            if (sendEncryptedGroupPacket(peer.address, LocationPacketKind.GROUP_CHAT, wire.encode())) {
                delivered++
            }
        }

        val message = GroupMessage(
            messageId = msgId,
            groupId = group.groupId,
            senderAddress = localAddr,
            senderName = localName,
            text = text,
            timestampMs = now,
            isFromMe = true,
            deliveredCount = delivered
        )
        _messages.update { it + message }
        return message
    }

    fun sendGroupVoiceFrame(opusFrame: ByteArray): Int {
        val group = _activeGroup.value ?: return 0
        if (!group.isVoiceSessionActive || group.isLocalMuted) return 0
        val wire = GroupVoiceWirePayload(
            groupId = group.groupId,
            senderAddress = localAddressProvider().trim().uppercase(),
            sequenceNumber = voiceSeqCounter.incrementAndGet(),
            opusFrame = opusFrame
        )
        val encoded = wire.encode()
        var sentCount = 0
        for (peer in peerSessions.values) {
            if (peer.cipher != null && sendEncryptedGroupPacket(peer.address, LocationPacketKind.GROUP_VOICE, encoded)) {
                sentCount++
            }
        }
        return sentCount
    }

    fun probeConnectionQuality() {
        val group = _activeGroup.value ?: return
        val now = clock()
        for (peer in peerSessions.values) {
            if (peer.cipher != null) {
                peer.lastPingSentAtMs = now
                sendEncryptedGroupControl(
                    peerAddress = peer.address,
                    payload = GroupControlPayload(
                        action = GroupControlAction.PING,
                        groupId = group.groupId,
                        groupName = group.name,
                        senderAddress = localAddressProvider().trim().uppercase(),
                        senderName = localNameProvider(),
                        timestampMs = now
                    )
                )
            }
        }
    }

    @Synchronized
    fun leaveOrEndGroup() {
        val group = _activeGroup.value ?: return
        val localAddr = localAddressProvider().trim().uppercase()
        val localName = localNameProvider()
        for (peer in peerSessions.values) {
            sendEncryptedGroupControl(
                peerAddress = peer.address,
                payload = GroupControlPayload(
                    action = GroupControlAction.LEAVE,
                    groupId = group.groupId,
                    groupName = group.name,
                    senderAddress = localAddr,
                    senderName = localName
                )
            )
        }
        peerSessions.values.forEach { it.cipher?.close() }
        peerSessions.clear()
        transport.disconnectAll("Group closed")
        _activeGroup.value = null
    }

    private fun connectAndInviteMember(address: String, displayName: String) {
        val norm = address.trim().uppercase()
        if (peerSessions[norm]?.cipher != null) {
            sendInviteToPeer(norm)
            return
        }
        transport.connectToPeer(
            address = norm,
            displayName = displayName,
            onPeerConnected = ::handlePeerConnected,
            onMessage = ::handleProtocolMessage,
            onPeerDisconnected = ::handlePeerDisconnected
        )
    }

    @Synchronized
    private fun handlePeerConnected(address: String, displayName: String, isOutgoing: Boolean) {
        val norm = address.trim().uppercase()
        val state = PeerCryptoState(
            address = norm,
            displayName = displayName,
            lastSeenMs = clock()
        )
        peerSessions[norm]?.cipher?.close()
        peerSessions[norm] = state

        if (isOutgoing) {
            val kx = KeyExchange(isInitiator = true)
            val sid = SecureRandom().nextLong() and 0x7FFFFFFFFFFFFFFFL
            state.keyExchange = kx
            state.sessionId = sid
            val bundle = SecureLocationPacket.encodeKeyBundle(kx.localPublicKeyBytes, deviceIdentity.encodedPublicKey)
            val payload = ByteBuffer.allocate(8 + bundle.size).order(ByteOrder.BIG_ENDIAN)
                .putLong(sid)
                .put(bundle)
                .array()
            transport.sendToPeer(norm, ProtocolMessage.AuthChallenge(payload))
        }
    }

    @Synchronized
    private fun handlePeerDisconnected(address: String, reason: String) {
        val norm = address.trim().uppercase()
        peerSessions.remove(norm)?.cipher?.close()
        _activeGroup.update { group ->
            if (group == null) return@update null
            group.copy(
                members = group.members.map { m ->
                    if (m.address == norm) {
                        m.copy(
                            status = GroupMemberStatus.LEFT,
                            isSpeaking = false,
                            quality = m.quality.copy(tier = LinkQualityTier.DISCONNECTED)
                        )
                    } else m
                }
            )
        }
        emitEvent("Group peer $norm disconnected ($reason)")
    }

    @Synchronized
    private fun handleProtocolMessage(fromAddress: String, message: ProtocolMessage) {
        val norm = fromAddress.trim().uppercase()
        val peer = peerSessions[norm] ?: return
        peer.lastSeenMs = clock()

        when (message) {
            is ProtocolMessage.AuthChallenge -> handleGroupAuthChallenge(peer, message.keyBytes)
            is ProtocolMessage.AuthResponse -> handleGroupAuthResponse(peer, message.keyBytes)
            is ProtocolMessage.ProGroupPacket -> handleEncryptedGroupPacket(peer, message.encryptedEnvelope)
            else -> {}
        }
    }

    private fun handleGroupAuthChallenge(peer: PeerCryptoState, payload: ByteArray) {
        if (payload.size < 16) return
        try {
            val buf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
            val remoteSid = buf.long
            val rest = ByteArray(buf.remaining())
            buf.get(rest)
            val (remoteEphPub, remoteIdPub) = SecureLocationPacket.decodeKeyBundle(rest) ?: return

            val kx = KeyExchange(isInitiator = false)
            val keys = kx.completeKeyExchange(remoteEphPub)
            peer.cipher?.close()
            peer.cipher = SessionCipher(keys)
            peer.sessionId = remoteSid
            peer.isIdentityVerified = authorizedStorage.verifyPeerIdentity(peer.address, remoteIdPub) is IdentityCheckResult.VerifiedMatch

            val responseBundle = SecureLocationPacket.encodeKeyBundle(kx.localPublicKeyBytes, deviceIdentity.encodedPublicKey)
            transport.sendToPeer(peer.address, ProtocolMessage.AuthResponse(responseBundle))
            onPeerEncryptedLinkReady(peer)
        } catch (_: Exception) {
            transport.disconnectPeer(peer.address, "Group ECDH challenge failed")
        }
    }

    private fun handleGroupAuthResponse(peer: PeerCryptoState, payload: ByteArray) {
        val kx = peer.keyExchange ?: return
        if (!kx.isInitiator) return
        try {
            val (remoteEphPub, remoteIdPub) = SecureLocationPacket.decodeKeyBundle(payload) ?: return
            val keys = kx.completeKeyExchange(remoteEphPub)
            peer.cipher?.close()
            peer.cipher = SessionCipher(keys)
            peer.isIdentityVerified = authorizedStorage.verifyPeerIdentity(peer.address, remoteIdPub) is IdentityCheckResult.VerifiedMatch
            transport.sendToPeer(peer.address, ProtocolMessage.SessionReady)
            onPeerEncryptedLinkReady(peer)
        } catch (_: Exception) {
            transport.disconnectPeer(peer.address, "Group ECDH response failed")
        }
    }

    private fun onPeerEncryptedLinkReady(peer: PeerCryptoState) {
        updateMemberQuality(peer)
        val group = _activeGroup.value
        if (group != null && group.isLocalHost) {
            sendInviteToPeer(peer.address)
        }
    }

    private fun sendInviteToPeer(peerAddress: String) {
        val group = _activeGroup.value ?: return
        sendEncryptedGroupControl(
            peerAddress = peerAddress,
            payload = GroupControlPayload(
                action = GroupControlAction.INVITE,
                groupId = group.groupId,
                groupName = group.name,
                senderAddress = group.hostAddress,
                senderName = group.hostName
            )
        )
    }

    private fun handleEncryptedGroupPacket(peer: PeerCryptoState, envelope: ByteArray) {
        val cipher = peer.cipher ?: return
        val decrypted = try {
            SecureLocationPacket.decryptEnvelope(
                cipher = cipher,
                expectedSessionId = peer.sessionId,
                expectedKind = null,
                envelopeBytes = envelope
            )
        } catch (_: Exception) {
            peer.failedPackets++
            updateMemberQuality(peer)
            return
        }

        when (decrypted.kind) {
            LocationPacketKind.GROUP_CONTROL -> {
                val ctrl = GroupControlPayload.decode(decrypted.payload) ?: return
                handleGroupControl(peer, ctrl)
            }
            LocationPacketKind.GROUP_CHAT -> {
                val chat = GroupChatWirePayload.decode(decrypted.payload) ?: return
                handleIncomingGroupChat(peer, chat)
            }
            LocationPacketKind.GROUP_VOICE -> {
                val voice = GroupVoiceWirePayload.decode(decrypted.payload) ?: return
                handleIncomingGroupVoice(peer, voice)
            }
            else -> {}
        }
    }

    private fun handleGroupControl(peer: PeerCryptoState, ctrl: GroupControlPayload) {
        when (ctrl.action) {
            GroupControlAction.INVITE -> {
                val invite = GroupInvitation(
                    groupId = ctrl.groupId,
                    groupName = ctrl.groupName,
                    hostAddress = peer.address,
                    hostName = ctrl.senderName.ifBlank { peer.displayName },
                    receivedAtMs = clock()
                )
                _pendingInvitations.update { existing ->
                    existing.filterNot { it.groupId == invite.groupId } + invite
                }
                emitEvent("Group invite from ${invite.hostName}: ${invite.groupName}")
            }

            GroupControlAction.JOIN_ACCEPT -> {
                val group = _activeGroup.value ?: return
                if (!group.isLocalHost || group.groupId != ctrl.groupId) return
                val updated = group.members.filterNot { it.address == peer.address } + GroupMember(
                    address = peer.address,
                    displayName = ctrl.senderName.ifBlank { peer.displayName },
                    role = GroupMemberRole.MEMBER,
                    status = GroupMemberStatus.CONNECTED,
                    isIdentityVerified = peer.isIdentityVerified,
                    quality = buildQuality(peer, isConnected = true)
                )
                _activeGroup.value = group.copy(members = updated)
                broadcastMembershipSync()
                emitEvent("${ctrl.senderName} joined ${group.name}")
            }

            GroupControlAction.JOIN_DECLINE -> {
                val group = _activeGroup.value ?: return
                if (!group.isLocalHost || group.groupId != ctrl.groupId) return
                _activeGroup.value = group.copy(
                    members = group.members.filterNot { it.address == peer.address }
                )
                transport.disconnectPeer(peer.address, "Declined invite")
                emitEvent("${ctrl.senderName} declined group invitation")
            }

            GroupControlAction.MEMBERSHIP_SYNC -> {
                val group = _activeGroup.value ?: return
                if (group.groupId != ctrl.groupId) return
                val parsed = parseMembershipList(ctrl.detail, group.hostAddress)
                if (parsed.isNotEmpty()) {
                    _activeGroup.value = group.copy(members = parsed)
                }
            }

            GroupControlAction.LEAVE -> {
                val group = _activeGroup.value ?: return
                if (group.groupId != ctrl.groupId) return
                if (peer.address == group.hostAddress) {
                    peerSessions.values.forEach { it.cipher?.close() }
                    peerSessions.clear()
                    transport.disconnectAll("Host ended group")
                    _activeGroup.value = null
                    emitEvent("Group ${group.name} ended by host")
                } else {
                    _activeGroup.value = group.copy(
                        members = group.members.map {
                            if (it.address == peer.address) it.copy(status = GroupMemberStatus.LEFT, isSpeaking = false) else it
                        }
                    )
                    if (group.isLocalHost) broadcastMembershipSync()
                }
            }

            GroupControlAction.VOICE_STATE -> {
                val group = _activeGroup.value ?: return
                if (group.groupId != ctrl.groupId) return
                val detail = ctrl.detail
                _activeGroup.update { current ->
                    if (current == null) return@update null
                    when {
                        detail.startsWith("ACTIVE:") -> {
                            val modeName = detail.removePrefix("ACTIVE:")
                            val mode = GroupVoiceMode.entries.firstOrNull { it.name == modeName } ?: GroupVoiceMode.PUSH_TO_TALK
                            current.copy(isVoiceSessionActive = true, voiceMode = mode)
                        }
                        detail == "STOPPED" -> current.copy(isVoiceSessionActive = false)
                        detail == "TALKING:1" || detail == "TALKING:0" -> {
                            val speaking = detail.endsWith("1")
                            current.copy(
                                members = current.members.map { m ->
                                    if (m.address == ctrl.senderAddress.trim().uppercase()) m.copy(isSpeaking = speaking) else m
                                }
                            )
                        }
                        else -> current
                    }
                }
                if (group.isLocalHost) {
                    relayControlToOthers(excludeAddress = peer.address, payload = ctrl)
                }
            }

            GroupControlAction.PING -> {
                sendEncryptedGroupControl(
                    peerAddress = peer.address,
                    payload = GroupControlPayload(
                        action = GroupControlAction.PONG,
                        groupId = ctrl.groupId,
                        groupName = ctrl.groupName,
                        senderAddress = localAddressProvider().trim().uppercase(),
                        senderName = localNameProvider(),
                        timestampMs = ctrl.timestampMs
                    )
                )
            }

            GroupControlAction.PONG -> {
                val rtt = (clock() - ctrl.timestampMs).coerceAtLeast(1L)
                peer.lastLatencyMs = rtt
                updateMemberQuality(peer)
            }
        }
    }

    private fun handleIncomingGroupChat(peer: PeerCryptoState, chat: GroupChatWirePayload) {
        val group = _activeGroup.value ?: return
        if (group.groupId != chat.groupId) return
        if (!seenMessageIds.add(chat.messageId)) return

        val msg = GroupMessage(
            messageId = chat.messageId,
            groupId = chat.groupId,
            senderAddress = chat.senderAddress,
            senderName = chat.senderName,
            text = chat.text,
            timestampMs = chat.timestampMs,
            isFromMe = false
        )
        _messages.update { it + msg }

        // Host relays encrypted group messages to all other connected members via each peer's own cipher
        if (group.isLocalHost) {
            val encoded = chat.encode()
            for (other in peerSessions.values) {
                if (other.address != peer.address && other.cipher != null) {
                    sendEncryptedGroupPacket(other.address, LocationPacketKind.GROUP_CHAT, encoded)
                }
            }
        }
    }

    private fun handleIncomingGroupVoice(peer: PeerCryptoState, voice: GroupVoiceWirePayload) {
        val group = _activeGroup.value ?: return
        if (group.groupId != voice.groupId) return
        scope.launch { _incomingVoiceFrames.emit(voice) }

        if (group.isLocalHost) {
            val encoded = voice.encode()
            for (other in peerSessions.values) {
                if (other.address != peer.address && other.cipher != null) {
                    sendEncryptedGroupPacket(other.address, LocationPacketKind.GROUP_VOICE, encoded)
                }
            }
        }
    }

    private fun broadcastMembershipSync() {
        val group = _activeGroup.value ?: return
        val serializedMembers = group.members.joinToString("\n") { m ->
            "${m.address}|${m.displayName.replace("|", " ")}|${m.role.name}|${m.status.name}|${m.isIdentityVerified}"
        }
        val ctrl = GroupControlPayload(
            action = GroupControlAction.MEMBERSHIP_SYNC,
            groupId = group.groupId,
            groupName = group.name,
            senderAddress = group.hostAddress,
            senderName = group.hostName,
            detail = serializedMembers
        )
        for (peer in peerSessions.values) {
            if (peer.cipher != null) {
                sendEncryptedGroupControl(peer.address, ctrl)
            }
        }
    }

    private fun broadcastVoiceState(detail: String) {
        val group = _activeGroup.value ?: return
        val ctrl = GroupControlPayload(
            action = GroupControlAction.VOICE_STATE,
            groupId = group.groupId,
            groupName = group.name,
            senderAddress = localAddressProvider().trim().uppercase(),
            senderName = localNameProvider(),
            detail = detail
        )
        for (peer in peerSessions.values) {
            if (peer.cipher != null) {
                sendEncryptedGroupControl(peer.address, ctrl)
            }
        }
    }

    private fun relayControlToOthers(excludeAddress: String, payload: GroupControlPayload) {
        for (other in peerSessions.values) {
            if (other.address != excludeAddress && other.cipher != null) {
                sendEncryptedGroupControl(other.address, payload)
            }
        }
    }

    private fun sendEncryptedGroupControl(peerAddress: String, payload: GroupControlPayload): Boolean {
        return sendEncryptedGroupPacket(peerAddress, LocationPacketKind.GROUP_CONTROL, payload.encode())
    }

    private fun sendEncryptedGroupPacket(
        peerAddress: String,
        kind: LocationPacketKind,
        plaintext: ByteArray
    ): Boolean {
        val peer = peerSessions[peerAddress.trim().uppercase()] ?: return false
        val cipher = peer.cipher ?: return false
        peer.sentPackets++
        val envelope = SecureLocationPacket.encryptEnvelope(
            cipher = cipher,
            sessionId = peer.sessionId,
            kind = kind,
            plaintext = plaintext
        )
        val ok = transport.sendToPeer(peer.address, ProtocolMessage.ProGroupPacket(envelope))
        if (!ok) {
            peer.failedPackets++
        }
        updateMemberQuality(peer)
        return ok
    }

    private fun buildQuality(peer: PeerCryptoState, isConnected: Boolean): PeerConnectionQuality {
        val loss = if (peer.sentPackets > 0) {
            (peer.failedPackets * 100f) / peer.sentPackets
        } else {
            0f
        }
        return PeerConnectionQuality(
            address = peer.address,
            latencyMs = peer.lastLatencyMs,
            packetLossPercent = loss,
            lastHeartbeatMs = peer.lastSeenMs,
            tier = PeerConnectionQuality.classify(isConnected, peer.lastLatencyMs, loss)
        )
    }

    private fun updateMemberQuality(peer: PeerCryptoState) {
        val q = buildQuality(peer, isConnected = peer.cipher != null)
        _activeGroup.update { group ->
            if (group == null) return@update null
            group.copy(
                members = group.members.map { m ->
                    if (m.address == peer.address) {
                        m.copy(isIdentityVerified = peer.isIdentityVerified, quality = q)
                    } else m
                }
            )
        }
    }

    private fun parseMembershipList(raw: String, hostAddress: String): List<GroupMember> {
        return raw.lines().mapNotNull { line ->
            val parts = line.split("|")
            if (parts.size < 5) return@mapNotNull null
            val addr = parts[0].trim().uppercase()
            val name = parts[1]
            val role = GroupMemberRole.entries.firstOrNull { it.name == parts[2] }
                ?: if (addr == hostAddress) GroupMemberRole.HOST else GroupMemberRole.MEMBER
            val status = GroupMemberStatus.entries.firstOrNull { it.name == parts[3] }
                ?: GroupMemberStatus.CONNECTED
            val verified = parts[4].toBooleanStrictOrNull() ?: false
            GroupMember(
                address = addr,
                displayName = name,
                role = role,
                status = status,
                isIdentityVerified = verified,
                quality = PeerConnectionQuality(
                    address = addr,
                    tier = if (status == GroupMemberStatus.CONNECTED) LinkQualityTier.GOOD else LinkQualityTier.DISCONNECTED
                )
            )
        }
    }

    private fun emitEvent(message: String) {
        scope.launch { _events.emit(message) }
    }
}
