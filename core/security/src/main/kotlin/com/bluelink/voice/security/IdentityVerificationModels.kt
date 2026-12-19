package com.bluelink.voice.security

import com.bluelink.voice.common.BluetoothDeviceModel

/**
 * Cryptographic verification state of the currently connected peer session.
 */
enum class PeerVerificationStatus {
    DISCONNECTED,
    HANDSHAKING,
    PENDING_SAS,
    VERIFIED,
    IDENTITY_CHANGED,
    SAS_FAILED
}

/**
 * Real-time security & encryption state for the active Bluetooth RFCOMM peer connection.
 */
data class ActiveSecureSessionState(
    val isConnected: Boolean = false,
    val peerAddress: String? = null,
    val peerDisplayName: String? = null,
    val peerBluetoothName: String? = null,
    val peerDeviceModel: String? = null,
    val connectionStatusLabel: String = "Disconnected",
    val encryptionAlgorithm: String = ENCRYPTION_ALGORITHM,
    val keyExchangeMethod: String = KEY_EXCHANGE_METHOD,
    val verificationStatus: PeerVerificationStatus = PeerVerificationStatus.DISCONNECTED,
    val isEncryptedSessionReady: Boolean = false,
    val isPeerVerified: Boolean = false,
    val sasCode: String? = null,
    val fingerprintHex: String? = null,
    val previousFingerprintHex: String? = null,
    val connectedAtMs: Long? = null,
    val statusDetail: String? = null
) {
    companion object {
        const val ENCRYPTION_ALGORITHM = "AES-256-GCM"
        const val KEY_EXCHANGE_METHOD = "ECDH P-256 (secp256r1)"
    }
}

/**
 * Display model for a verified contact in the Security Dashboard and Contact Details screen.
 * Only created from records that completed ECDH P-256 + 6-digit SAS verification.
 */
data class VerifiedContactUiModel(
    val address: String,
    val displayName: String,
    val bluetoothName: String,
    val deviceModel: String?,
    val isOnline: Boolean,
    val verificationStatusLabel: String,
    val sasVerificationStatusLabel: String,
    val verificationMethod: String,
    val verifiedTimestampMs: Long,
    val lastConnectedTimestampMs: Long?,
    val fingerprintHex: String,
    val encryptionStatusLabel: String,
    val currentSessionStatusLabel: String,
    val hasIdentityWarning: Boolean = false
)

/**
 * Aggregate metrics and lists rendered by the Security Dashboard.
 */
data class SecurityDashboardSummary(
    val totalVerifiedCount: Int = 0,
    val connectedVerifiedCount: Int = 0,
    val pendingVerificationCount: Int = 0,
    val disconnectedVerifiedCount: Int = 0,
    val verifiedContacts: List<VerifiedContactUiModel> = emptyList(),
    val activeSession: ActiveSecureSessionState = ActiveSecureSessionState()
)

/**
 * Builds the Security Dashboard summary from real persisted verified identities and the live
 * encrypted session state. Paired-only Bluetooth devices are NEVER included as verified contacts.
 */
fun buildSecurityDashboardSummary(
    verifiedDevices: List<AuthorizedDevice>,
    pairedDevices: List<BluetoothDeviceModel>,
    activeSession: ActiveSecureSessionState
): SecurityDashboardSummary {
    val pairedByAddress = pairedDevices.associateBy { it.address.trim().uppercase() }
    val activeAddress = activeSession.peerAddress?.trim()?.uppercase()

    val validVerified = verifiedDevices.filter {
        it.isVerified && it.sasVerified && it.fingerprintHex.isNotBlank()
    }

    val contacts = validVerified.map { dev ->
        val normAddress = dev.address.trim().uppercase()
        val pairedMatch = pairedByAddress[normAddress]
        val isOnline = activeSession.isConnected && activeAddress == normAddress
        val identityWarning = isOnline &&
            activeSession.verificationStatus == PeerVerificationStatus.IDENTITY_CHANGED

        val btName = pairedMatch?.name?.takeIf { it.isNotBlank() }
            ?: dev.bluetoothName.ifBlank { dev.name }
        val displayName = dev.name.ifBlank { btName }
        val model = (if (isOnline) activeSession.peerDeviceModel else null)
            ?.takeIf { it.isNotBlank() }
            ?: dev.deviceModel?.takeIf { it.isNotBlank() }

        val encryptionStatus = when {
            isOnline && identityWarning -> "Verification Required (Identity Changed)"
            isOnline && activeSession.isEncryptedSessionReady ->
                "${activeSession.encryptionAlgorithm} • ${activeSession.keyExchangeMethod}"
            isOnline -> "Negotiating ${activeSession.keyExchangeMethod}..."
            else -> "${ActiveSecureSessionState.ENCRYPTION_ALGORITHM} (Active on Connect)"
        }

        val sessionStatus = when {
            identityWarning -> "Online • Identity Changed — Re-verify"
            isOnline && activeSession.verificationStatus == PeerVerificationStatus.VERIFIED ->
                "Online • Verified Secure Session"
            isOnline && activeSession.verificationStatus == PeerVerificationStatus.HANDSHAKING ->
                "Online • Verifying Identity..."
            isOnline -> "Online • Verification Required"
            else -> "Offline"
        }

        VerifiedContactUiModel(
            address = normAddress,
            displayName = displayName,
            bluetoothName = btName,
            deviceModel = model,
            isOnline = isOnline,
            verificationStatusLabel = if (identityWarning) "Identity Changed" else "Verified",
            sasVerificationStatusLabel = if (identityWarning) {
                "6-Digit SAS Re-verification Required"
            } else {
                "6-Digit SAS Confirmed"
            },
            verificationMethod = dev.verificationMethod.ifBlank {
                AuthorizedDevice.DEFAULT_VERIFICATION_METHOD
            },
            verifiedTimestampMs = dev.verifiedTimestamp,
            lastConnectedTimestampMs = if (isOnline) {
                activeSession.connectedAtMs ?: dev.lastConnectedTimestamp
            } else {
                dev.lastConnectedTimestamp
            },
            fingerprintHex = dev.fingerprintHex,
            encryptionStatusLabel = encryptionStatus,
            currentSessionStatusLabel = sessionStatus,
            hasIdentityWarning = identityWarning
        )
    }

    val connectedVerified = contacts.count { it.isOnline && !it.hasIdentityWarning }
    val disconnectedVerified = contacts.count { !it.isOnline }
    val pendingCount = if (
        activeSession.isConnected &&
        (activeSession.verificationStatus == PeerVerificationStatus.PENDING_SAS ||
            activeSession.verificationStatus == PeerVerificationStatus.HANDSHAKING ||
            activeSession.verificationStatus == PeerVerificationStatus.IDENTITY_CHANGED)
    ) {
        1
    } else {
        0
    }

    return SecurityDashboardSummary(
        totalVerifiedCount = contacts.size,
        connectedVerifiedCount = connectedVerified,
        pendingVerificationCount = pendingCount,
        disconnectedVerifiedCount = disconnectedVerified,
        verifiedContacts = contacts,
        activeSession = activeSession
    )
}
