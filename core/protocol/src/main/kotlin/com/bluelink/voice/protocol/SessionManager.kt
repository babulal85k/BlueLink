package com.bluelink.voice.protocol

import com.bluelink.voice.security.AuthorizedDeviceStorage
import com.bluelink.voice.security.DeviceIdentity
import com.bluelink.voice.security.KeyExchange
import com.bluelink.voice.security.SessionCipher
import com.bluelink.voice.security.VerificationFingerprint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.SecureRandom

sealed interface SessionSecurityState {
    data object Unauthenticated : SessionSecurityState
    data object Authenticating : SessionSecurityState
    data class VerificationPending(
        val fingerprint: VerificationFingerprint,
        val remotePublicKey: ByteArray
    ) : SessionSecurityState {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is VerificationPending) return false
            if (fingerprint != other.fingerprint) return false
            return remotePublicKey.contentEquals(other.remotePublicKey)
        }
        override fun hashCode(): Int = 31 * fingerprint.hashCode() + remotePublicKey.contentHashCode()
    }
    data class Authenticated(
        val fingerprint: VerificationFingerprint,
        val isVerified: Boolean
    ) : SessionSecurityState
    data class Failed(val reason: String) : SessionSecurityState
}

/**
 * Manages the protocol session, end-to-end authenticated encryption, and SAS verification.
 */
class SessionManager(
    val isInitiator: Boolean,
    val remoteDeviceAddress: String,
    private val deviceIdentity: DeviceIdentity,
    private val authorizedStorage: AuthorizedDeviceStorage?,
    private val packetWriter: PacketWriter
) : AutoCloseable {

    val sessionId: Long = SecureRandom().nextLong() and 0x7FFFFFFFFFFFFFFFL

    private val keyExchange = KeyExchange(isInitiator)
    private var sessionCipher: SessionCipher? = null

    private val _securityState = MutableStateFlow<SessionSecurityState>(SessionSecurityState.Unauthenticated)
    val securityState: StateFlow<SessionSecurityState> = _securityState.asStateFlow()

    private var currentFingerprint: VerificationFingerprint? = null
    private var pendingRemotePubKey: ByteArray? = null

    /**
     * Initiates the authenticated key exchange handshake.
     */
    fun startHandshake() {
        _securityState.value = SessionSecurityState.Authenticating
        val pubKey = keyExchange.localPublicKeyBytes
        val challengePacket = Packet(
            type = if (isInitiator) MessageType.AUTH_CHALLENGE else MessageType.AUTH_RESPONSE,
            sessionId = sessionId,
            sequenceNumber = 0L,
            payload = pubKey
        )
        packetWriter.send(challengePacket)
    }

    /**
     * Processes incoming security handshake packets.
     * Returns true if packet was handled by the security session manager, false if it's application-level.
     */
    fun handleSecurityPacket(packet: Packet): Boolean {
        return when (packet.type) {
            MessageType.AUTH_CHALLENGE -> {
                if (!isInitiator) {
                    processRemoteKey(packet.payload)
                    // Reply with our ephemeral key
                    val responsePacket = Packet(
                        type = MessageType.AUTH_RESPONSE,
                        sessionId = sessionId,
                        sequenceNumber = 0L,
                        payload = keyExchange.localPublicKeyBytes
                    )
                    packetWriter.send(responsePacket)
                }
                true
            }
            MessageType.AUTH_RESPONSE -> {
                if (isInitiator) {
                    processRemoteKey(packet.payload)
                }
                true
            }
            MessageType.SESSION_READY -> {
                // Remote confirmed readiness
                true
            }
            else -> false
        }
    }

    private fun processRemoteKey(remoteKeyBytes: ByteArray) {
        try {
            val sessionKeys = keyExchange.completeKeyExchange(remoteKeyBytes)
            val cipher = SessionCipher(sessionKeys)
            sessionCipher = cipher

            val fingerprint = deviceIdentity.computeVerificationFingerprint(remoteKeyBytes)
            currentFingerprint = fingerprint
            pendingRemotePubKey = remoteKeyBytes

            val identityCheck = authorizedStorage?.verifyPeerIdentity(
                address = remoteDeviceAddress,
                presentedPublicKeyBytes = remoteKeyBytes,
                presentedFingerprintHex = fingerprint.hexFingerprint
            )

            if (identityCheck is com.bluelink.voice.security.IdentityCheckResult.VerifiedMatch) {
                authorizedStorage.recordVerifiedConnection(remoteDeviceAddress)
                _securityState.value = SessionSecurityState.Authenticated(fingerprint, isVerified = true)
                sendSessionReady()
            } else {
                _securityState.value = SessionSecurityState.VerificationPending(fingerprint, remoteKeyBytes)
            }
        } catch (e: Exception) {
            _securityState.value = SessionSecurityState.Failed("Key agreement failed: ${e.message}")
        }
    }

    /**
     * User explicitly trusts and approves the device verification fingerprint.
     */
    fun approveVerification(remoteDeviceName: String) {
        val fp = currentFingerprint ?: return
        val pubKey = pendingRemotePubKey ?: return

        val saved = authorizedStorage?.saveAuthorizedDevice(
            address = remoteDeviceAddress,
            name = remoteDeviceName,
            publicKeyBytes = pubKey,
            isVerified = true,
            bluetoothName = remoteDeviceName,
            fingerprintHex = fp.hexFingerprint,
            sasVerified = true
        ) ?: true
        if (!saved) return

        _securityState.value = SessionSecurityState.Authenticated(fp, isVerified = true)
        sendSessionReady()
    }

    private fun sendSessionReady() {
        val readyPacket = Packet(
            type = MessageType.SESSION_READY,
            sessionId = sessionId,
            sequenceNumber = 1L
        )
        packetWriter.send(readyPacket)
    }

    /**
     * Encrypts plaintext and sends via PacketWriter.
     * Uses AES-256-GCM with AAD binding.
     */
    fun encryptAndSend(type: MessageType, plaintext: ByteArray): Boolean {
        val cipher = sessionCipher
        return if (cipher != null) {
            val headerTemplate = Packet(
                type = type,
                sessionId = sessionId,
                sequenceNumber = 0L // sequence set by cipher
            )
            val aad = headerTemplate.getAadHeader()
            val result = cipher.encrypt(plaintext, aad)

            val packet = Packet(
                type = type,
                sessionId = sessionId,
                sequenceNumber = result.sequenceNumber,
                payload = result.ciphertext
            )
            packetWriter.send(packet)
        } else {
            // Unencrypted fallback if session not yet established (e.g. initial HELLO)
            val packet = Packet(
                type = type,
                sessionId = sessionId,
                sequenceNumber = 0L,
                payload = plaintext
            )
            packetWriter.send(packet)
        }
    }

    /**
     * Decrypts an incoming encrypted packet payload.
     */
    fun decryptPayload(packet: Packet): ByteArray {
        val cipher = sessionCipher ?: return packet.payload
        val aad = packet.getAadHeader()
        return cipher.decrypt(packet.sequenceNumber, packet.payload, aad)
    }

    override fun close() {
        sessionCipher?.close()
        sessionCipher = null
        _securityState.value = SessionSecurityState.Unauthenticated
    }
}
