package com.bluelink.voice.security

import com.bluelink.voice.common.BluetoothDeviceModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Single source of truth for the cryptographic peer identity verification lifecycle.
 *
 * Enforces:
 * - Bluetooth pairing/connection alone NEVER marks a peer as verified.
 * - Verification requires a completed ECDH P-256 identity exchange + manual 6-digit SAS confirmation
 *   (or an exact constant-time public-key match against a previously SAS-verified identity).
 * - Reconnecting peers that present a changed cryptographic identity trigger an explicit
 *   [PeerVerificationStatus.IDENTITY_CHANGED] warning and are NEVER silently trusted.
 * - Revoking trust immediately invalidates persisted trust and active session verification.
 */
class PeerIdentityVerifier(
    private val deviceIdentity: DeviceIdentity,
    private val authorizedStorage: AuthorizedDeviceStorage,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val _activeSessionState = MutableStateFlow(ActiveSecureSessionState())
    val activeSessionState: StateFlow<ActiveSecureSessionState> = _activeSessionState.asStateFlow()

    private val _verificationFingerprint = MutableStateFlow<VerificationFingerprint?>(null)
    val verificationFingerprint: StateFlow<VerificationFingerprint?> = _verificationFingerprint.asStateFlow()

    private val _isPeerAuthorized = MutableStateFlow(false)
    val isPeerAuthorized: StateFlow<Boolean> = _isPeerAuthorized.asStateFlow()

    private var connectedDevice: BluetoothDeviceModel? = null
    private var connectedAtMs: Long? = null
    private var pendingRemoteIdentityKey: ByteArray? = null
    private var currentPeerDeviceModel: String? = null
    private var isEncryptedReady: Boolean = false

    @Synchronized
    fun onPeerConnected(device: BluetoothDeviceModel) {
        val now = clock()
        connectedDevice = device
        connectedAtMs = now
        pendingRemoteIdentityKey = null
        currentPeerDeviceModel = authorizedStorage.getAuthorizedDevice(device.address)?.deviceModel
        isEncryptedReady = false
        _verificationFingerprint.value = null
        // Never mark a device verified based on Bluetooth connection or bonding alone.
        _isPeerAuthorized.value = false

        val displayName = device.name.ifBlank { device.address }
        _activeSessionState.value = ActiveSecureSessionState(
            isConnected = true,
            peerAddress = device.address.trim().uppercase(),
            peerDisplayName = displayName,
            peerBluetoothName = displayName,
            peerDeviceModel = currentPeerDeviceModel,
            connectionStatusLabel = "Connected • Establishing E2EE",
            verificationStatus = PeerVerificationStatus.HANDSHAKING,
            isEncryptedSessionReady = false,
            isPeerVerified = false,
            sasCode = null,
            fingerprintHex = null,
            previousFingerprintHex = null,
            connectedAtMs = now,
            statusDetail = "Performing ECDH P-256 identity exchange..."
        )
    }

    /**
     * Called once ECDH P-256 key exchange completes and the peer's long-term EC P-256 identity
     * public key has been received.
     */
    @Synchronized
    fun onHandshakeCompleted(
        device: BluetoothDeviceModel,
        remoteIdentityPublicKey: ByteArray,
        encryptedSessionReady: Boolean = true
    ): PeerVerificationStatus {
        val now = clock()
        if (connectedDevice == null || !connectedDevice!!.address.equals(device.address, ignoreCase = true)) {
            connectedDevice = device
            connectedAtMs = now
        }
        isEncryptedReady = encryptedSessionReady
        val displayName = device.name.ifBlank { device.address }
        val normalizedAddress = device.address.trim().uppercase()

        if (!AuthorizedDeviceStorage.isValidEcPublicKey(remoteIdentityPublicKey)) {
            pendingRemoteIdentityKey = null
            _verificationFingerprint.value = null
            _isPeerAuthorized.value = false
            _activeSessionState.value = ActiveSecureSessionState(
                isConnected = true,
                peerAddress = normalizedAddress,
                peerDisplayName = displayName,
                peerBluetoothName = displayName,
                peerDeviceModel = currentPeerDeviceModel,
                connectionStatusLabel = "Connected • Invalid Identity Key",
                verificationStatus = PeerVerificationStatus.SAS_FAILED,
                isEncryptedSessionReady = false,
                isPeerVerified = false,
                connectedAtMs = connectedAtMs,
                statusDetail = "Peer presented an invalid cryptographic identity key."
            )
            return PeerVerificationStatus.SAS_FAILED
        }

        val fp = deviceIdentity.computeVerificationFingerprint(remoteIdentityPublicKey)
        pendingRemoteIdentityKey = remoteIdentityPublicKey.copyOf()
        _verificationFingerprint.value = fp

        return when (
            val check = authorizedStorage.verifyPeerIdentity(
                address = normalizedAddress,
                presentedPublicKeyBytes = remoteIdentityPublicKey,
                presentedFingerprintHex = fp.hexFingerprint
            )
        ) {
            is IdentityCheckResult.VerifiedMatch -> {
                val resolvedModel = currentPeerDeviceModel ?: check.device.deviceModel
                currentPeerDeviceModel = resolvedModel
                authorizedStorage.recordVerifiedConnection(
                    address = normalizedAddress,
                    connectedAtMs = connectedAtMs ?: now,
                    bluetoothName = displayName,
                    deviceModel = resolvedModel
                )
                _isPeerAuthorized.value = true
                _activeSessionState.value = ActiveSecureSessionState(
                    isConnected = true,
                    peerAddress = normalizedAddress,
                    peerDisplayName = check.device.name.ifBlank { displayName },
                    peerBluetoothName = displayName,
                    peerDeviceModel = resolvedModel,
                    connectionStatusLabel = "Connected • Verified",
                    verificationStatus = PeerVerificationStatus.VERIFIED,
                    isEncryptedSessionReady = encryptedSessionReady,
                    isPeerVerified = true,
                    sasCode = fp.numericCode,
                    fingerprintHex = fp.hexFingerprint,
                    previousFingerprintHex = null,
                    connectedAtMs = connectedAtMs,
                    statusDetail = "Cryptographic identity matches previously verified record."
                )
                PeerVerificationStatus.VERIFIED
            }

            is IdentityCheckResult.IdentityMismatch -> {
                // Never silently trust or overwrite a changed identity key.
                val resolvedModel = currentPeerDeviceModel ?: check.storedDevice.deviceModel
                currentPeerDeviceModel = resolvedModel
                _isPeerAuthorized.value = false
                _activeSessionState.value = ActiveSecureSessionState(
                    isConnected = true,
                    peerAddress = normalizedAddress,
                    peerDisplayName = check.storedDevice.name.ifBlank { displayName },
                    peerBluetoothName = displayName,
                    peerDeviceModel = resolvedModel,
                    connectionStatusLabel = "Connected • Identity Warning",
                    verificationStatus = PeerVerificationStatus.IDENTITY_CHANGED,
                    isEncryptedSessionReady = encryptedSessionReady,
                    isPeerVerified = false,
                    sasCode = fp.numericCode,
                    fingerprintHex = fp.hexFingerprint,
                    previousFingerprintHex = check.storedFingerprintHex,
                    connectedAtMs = connectedAtMs,
                    statusDetail = "Identity key changed since last verification (reinstall, reset, or replacement device). Compare the 6-digit SAS code before trusting."
                )
                PeerVerificationStatus.IDENTITY_CHANGED
            }

            IdentityCheckResult.NotVerified -> {
                _isPeerAuthorized.value = false
                _activeSessionState.value = ActiveSecureSessionState(
                    isConnected = true,
                    peerAddress = normalizedAddress,
                    peerDisplayName = displayName,
                    peerBluetoothName = displayName,
                    peerDeviceModel = currentPeerDeviceModel,
                    connectionStatusLabel = "Connected • Awaiting SAS Verification",
                    verificationStatus = PeerVerificationStatus.PENDING_SAS,
                    isEncryptedSessionReady = encryptedSessionReady,
                    isPeerVerified = false,
                    sasCode = fp.numericCode,
                    fingerprintHex = fp.hexFingerprint,
                    previousFingerprintHex = null,
                    connectedAtMs = connectedAtMs,
                    statusDetail = "Compare the 6-digit SAS code on both devices and confirm they match."
                )
                PeerVerificationStatus.PENDING_SAS
            }
        }
    }

    /**
     * Completes verification ONLY after ECDH P-256 identity exchange has produced a real remote
     * public key and the user has manually confirmed the 6-digit SAS code matches.
     */
    @Synchronized
    fun confirmSasVerification(device: BluetoothDeviceModel): Boolean {
        val active = connectedDevice ?: return false
        if (!active.address.equals(device.address, ignoreCase = true)) return false
        val remoteKey = pendingRemoteIdentityKey ?: return false
        val fp = _verificationFingerprint.value ?: return false
        if (!AuthorizedDeviceStorage.isValidEcPublicKey(remoteKey)) return false

        val now = clock()
        val displayName = device.name.ifBlank { active.name.ifBlank { active.address } }
        val normalizedAddress = active.address.trim().uppercase()

        val saved = authorizedStorage.saveAuthorizedDevice(
            address = normalizedAddress,
            name = displayName,
            publicKeyBytes = remoteKey,
            isVerified = true,
            bluetoothName = displayName,
            deviceModel = currentPeerDeviceModel,
            fingerprintHex = fp.hexFingerprint,
            sasVerified = true,
            verificationMethod = AuthorizedDevice.DEFAULT_VERIFICATION_METHOD,
            verifiedTimestamp = now,
            lastConnectedTimestamp = connectedAtMs ?: now
        )
        if (!saved) return false

        _isPeerAuthorized.value = true
        _activeSessionState.value = ActiveSecureSessionState(
            isConnected = true,
            peerAddress = normalizedAddress,
            peerDisplayName = displayName,
            peerBluetoothName = displayName,
            peerDeviceModel = currentPeerDeviceModel,
            connectionStatusLabel = "Connected • Verified",
            verificationStatus = PeerVerificationStatus.VERIFIED,
            isEncryptedSessionReady = isEncryptedReady,
            isPeerVerified = true,
            sasCode = fp.numericCode,
            fingerprintHex = fp.hexFingerprint,
            previousFingerprintHex = null,
            connectedAtMs = connectedAtMs ?: now,
            statusDetail = "Verified via ECDH P-256 and manual 6-digit SAS confirmation."
        )
        return true
    }

    /**
     * Records an explicit user rejection when the 6-digit SAS codes do not match.
     * Never persists trust for the peer.
     */
    @Synchronized
    fun rejectSasVerification(
        reason: String = "6-digit SAS codes did not match. Device was NOT trusted."
    ): Boolean {
        val current = _activeSessionState.value
        if (!current.isConnected) return false
        _isPeerAuthorized.value = false
        _activeSessionState.value = current.copy(
            connectionStatusLabel = "Connected • SAS Mismatch",
            verificationStatus = PeerVerificationStatus.SAS_FAILED,
            isPeerVerified = false,
            statusDetail = reason
        )
        return true
    }

    /**
     * Revokes persisted trust for [address] and immediately invalidates active session trust
     * if [address] is currently connected.
     */
    @Synchronized
    fun revokeTrust(address: String) {
        val normalized = address.trim().uppercase()
        authorizedStorage.revokeDevice(normalized)

        val active = connectedDevice
        if (active != null && active.address.trim().uppercase() == normalized) {
            _isPeerAuthorized.value = false
            val current = _activeSessionState.value
            val nextStatus = if (pendingRemoteIdentityKey != null && _verificationFingerprint.value != null) {
                PeerVerificationStatus.PENDING_SAS
            } else {
                PeerVerificationStatus.HANDSHAKING
            }
            _activeSessionState.value = current.copy(
                connectionStatusLabel = "Connected • Trust Revoked",
                verificationStatus = nextStatus,
                isPeerVerified = false,
                previousFingerprintHex = null,
                statusDetail = "Trust revoked. Re-verify the 6-digit SAS code to trust this device again."
            )
        }
    }

    @Synchronized
    fun onPeerDeviceModelReceived(deviceModel: String?) {
        val clean = deviceModel?.trim()?.takeIf { it.isNotBlank() } ?: return
        currentPeerDeviceModel = clean
        val current = _activeSessionState.value
        if (current.isConnected) {
            _activeSessionState.value = current.copy(peerDeviceModel = clean)
            val activeAddress = current.peerAddress
            if (activeAddress != null && _isPeerAuthorized.value) {
                authorizedStorage.updateDeviceModel(activeAddress, clean)
            }
        }
    }

    @Synchronized
    fun refreshFromStorage() {
        val active = connectedDevice ?: run {
            _isPeerAuthorized.value = false
            return
        }
        val remoteKey = pendingRemoteIdentityKey
        val fp = _verificationFingerprint.value
        if (remoteKey == null || fp == null) {
            _isPeerAuthorized.value = false
            return
        }
        when (val check = authorizedStorage.verifyPeerIdentity(active.address, remoteKey, fp.hexFingerprint)) {
            is IdentityCheckResult.VerifiedMatch -> {
                _isPeerAuthorized.value = true
                val current = _activeSessionState.value
                if (current.verificationStatus != PeerVerificationStatus.VERIFIED) {
                    _activeSessionState.value = current.copy(
                        connectionStatusLabel = "Connected • Verified",
                        verificationStatus = PeerVerificationStatus.VERIFIED,
                        isPeerVerified = true,
                        previousFingerprintHex = null
                    )
                }
            }
            is IdentityCheckResult.IdentityMismatch -> {
                _isPeerAuthorized.value = false
                val current = _activeSessionState.value
                _activeSessionState.value = current.copy(
                    connectionStatusLabel = "Connected • Identity Warning",
                    verificationStatus = PeerVerificationStatus.IDENTITY_CHANGED,
                    isPeerVerified = false,
                    previousFingerprintHex = check.storedFingerprintHex
                )
            }
            IdentityCheckResult.NotVerified -> {
                _isPeerAuthorized.value = false
                val current = _activeSessionState.value
                if (current.verificationStatus == PeerVerificationStatus.VERIFIED) {
                    _activeSessionState.value = current.copy(
                        connectionStatusLabel = "Connected • Verification Required",
                        verificationStatus = PeerVerificationStatus.PENDING_SAS,
                        isPeerVerified = false,
                        previousFingerprintHex = null
                    )
                }
            }
        }
    }

    @Synchronized
    fun onPeerDisconnected() {
        connectedDevice = null
        connectedAtMs = null
        pendingRemoteIdentityKey = null
        currentPeerDeviceModel = null
        isEncryptedReady = false
        _verificationFingerprint.value = null
        _isPeerAuthorized.value = false
        _activeSessionState.value = ActiveSecureSessionState()
    }
}
