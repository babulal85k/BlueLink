package com.bluelink.voice.pro

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import com.bluelink.voice.bluetooth.BluetoothController
import com.bluelink.voice.domain.CallManager
import com.bluelink.voice.find.FindRepository
import com.bluelink.voice.pro.find.ProFindManager
import com.bluelink.voice.pro.group.GroupCommunicationManager
import com.bluelink.voice.pro.group.RfcommMultiPeerTransport
import com.bluelink.voice.pro.preferences.ProCustomizationStore
import com.bluelink.voice.pro.security.SecurityAuditLog
import com.bluelink.voice.pro.security.SecurityEventType
import com.bluelink.voice.pro.security.TrustedIdentityBackupManager
import com.bluelink.voice.pro.wear.WearProSyncPayload
import com.bluelink.voice.pro.wear.WearTrustedShortcut
import com.bluelink.voice.security.PeerVerificationStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Holds all BlueLink Pro subsystem managers. Instantiated ONLY when running the verified Pro
 * edition (`com.bluelink.voice.pro`). Always null in Free builds.
 */
class ProServicesContainer(
    context: Context,
    val entitlementReport: ProEntitlementReport,
    private val bluetoothController: BluetoothController,
    private val callManager: CallManager,
    private val findRepository: FindRepository
) {
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    val customizationStore = ProCustomizationStore(context)
    val proFindManager = ProFindManager(context)
    val securityAuditLog = SecurityAuditLog(context)
    val backupManager = TrustedIdentityBackupManager(context)

    @SuppressLint("MissingPermission")
    val groupManager = GroupCommunicationManager(
        localAddressProvider = {
            "LOCAL-${callManager.deviceIdentity.encodedPublicKey.takeLast(4).joinToString("") { "%02X".format(it) }}"
        },
        localNameProvider = {
            try {
                bluetoothController.bluetoothAdapter?.name?.takeIf { it.isNotBlank() } ?: Build.MODEL
            } catch (_: SecurityException) {
                Build.MODEL
            }
        },
        deviceIdentity = callManager.deviceIdentity,
        authorizedStorage = callManager.authorizedStorage,
        transport = RfcommMultiPeerTransport(bluetoothController.bluetoothAdapter)
    )

    private val _syncedWearPayload = MutableStateFlow<WearProSyncPayload?>(null)
    val syncedWearPayload: StateFlow<WearProSyncPayload?> = _syncedWearPayload.asStateFlow()

    private var lastObservedVerificationStatus: PeerVerificationStatus = PeerVerificationStatus.DISCONNECTED
    private var lastObservedPeerAddress: String? = null
    private var previousVerifiedAddresses: Set<String> =
        callManager.authorizedStorage.authorizedDevices.value.map { it.address }.toSet()

    init {
        // Record cryptographic verification lifecycle events into the local Pro Security Audit Log
        scope.launch {
            findRepository.locationExchange.activeSessionState.collect { session ->
                val peerAddr = session.peerAddress
                val statusChanged = session.verificationStatus != lastObservedVerificationStatus ||
                    peerAddr != lastObservedPeerAddress
                if (statusChanged && peerAddr != null) {
                    val peerName = session.peerDisplayName ?: peerAddr
                    when (session.verificationStatus) {
                        PeerVerificationStatus.VERIFIED -> {
                            securityAuditLog.record(
                                type = SecurityEventType.SAS_VERIFIED,
                                peerName = peerName,
                                peerAddress = peerAddr,
                                fingerprintHex = session.fingerprintHex.orEmpty(),
                                detail = session.statusDetail ?: "Verified via ECDH P-256 + 6-digit SAS"
                            )
                        }
                        PeerVerificationStatus.SAS_FAILED -> {
                            securityAuditLog.record(
                                type = SecurityEventType.SAS_REJECTED,
                                peerName = peerName,
                                peerAddress = peerAddr,
                                fingerprintHex = session.fingerprintHex.orEmpty(),
                                detail = session.statusDetail ?: "6-digit SAS mismatch rejected"
                            )
                        }
                        PeerVerificationStatus.IDENTITY_CHANGED -> {
                            securityAuditLog.record(
                                type = SecurityEventType.IDENTITY_CHANGED,
                                peerName = peerName,
                                peerAddress = peerAddr,
                                fingerprintHex = session.fingerprintHex.orEmpty(),
                                detail = "Presented key differed from stored fingerprint ${session.previousFingerprintHex.orEmpty()}"
                            )
                        }
                        else -> Unit
                    }
                }
                lastObservedVerificationStatus = session.verificationStatus
                lastObservedPeerAddress = peerAddr
            }
        }

        // Detect trust revocations
        scope.launch {
            callManager.authorizedStorage.authorizedDevices.collect { devices ->
                val currentAddresses = devices.map { it.address }.toSet()
                val removed = previousVerifiedAddresses - currentAddresses
                removed.forEach { addr ->
                    securityAuditLog.record(
                        type = SecurityEventType.TRUST_REVOKED,
                        peerName = addr,
                        peerAddress = addr,
                        detail = "Verified identity removed from trust store"
                    )
                }
                previousVerifiedAddresses = currentAddresses
                pushWearProSyncSnapshot()
            }
        }

        // Receive encrypted Phone <-> Wear Pro sync payloads
        scope.launch {
            findRepository.locationExchange.incomingWearProSync.collect { raw ->
                val decoded = WearProSyncPayload.decode(raw)
                if (decoded != null) {
                    _syncedWearPayload.value = decoded
                }
            }
        }

        // Push Pro sync snapshot whenever encrypted session becomes ready
        scope.launch {
            findRepository.locationExchange.isEncryptedSessionReady.collect { ready ->
                if (ready) {
                    pushWearProSyncSnapshot()
                }
            }
        }
    }

    fun pushWearProSyncSnapshot(): Boolean {
        if (!findRepository.locationExchange.isEncryptedSessionReady.value) return false
        val verified = callManager.authorizedStorage.authorizedDevices.value
        val pinned = customizationStore.state.value.pinnedShortcutAddresses
        val groups = proFindManager.state.value.contactGroups
        val shortcuts = verified
            .sortedByDescending { pinned.contains(it.address.uppercase()) }
            .take(WearProSyncPayload.MAX_SHORTCUTS)
            .map { dev ->
                val groupTag = groups.firstOrNull { it.memberAddresses.contains(dev.address.uppercase()) }?.name.orEmpty()
                WearTrustedShortcut(
                    address = dev.address,
                    displayName = dev.name,
                    isVerified = dev.isVerified && dev.sasVerified,
                    groupTag = groupTag
                )
            }
        val activeGroup = groupManager.activeGroup.value
        val payload = WearProSyncPayload(
            notificationProfile = customizationStore.state.value.notificationProfile,
            activeGroupName = activeGroup?.name,
            activeGroupMemberCount = activeGroup?.connectedMemberCount ?: 0,
            verifiedContactCount = verified.size,
            pinnedShortcuts = shortcuts,
            syncedAtMs = System.currentTimeMillis()
        )
        return findRepository.locationExchange.sendWearProSync(payload.encode())
    }

    fun cleanup() {
        groupManager.leaveOrEndGroup()
    }
}
