package com.bluelink.voice.location

import android.util.Log
import com.bluelink.voice.bluetooth.BluetoothController
import com.bluelink.voice.bluetooth.ProtocolMessage
import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.common.BluetoothDeviceModel
import com.bluelink.voice.security.ActiveSecureSessionState
import com.bluelink.voice.security.AuthorizedDeviceStorage
import com.bluelink.voice.security.DeviceIdentity
import com.bluelink.voice.security.KeyExchange
import com.bluelink.voice.security.LocationPacketKind
import com.bluelink.voice.security.PeerIdentityVerifier
import com.bluelink.voice.security.PeerVerificationStatus
import com.bluelink.voice.security.SecureLocationPacket
import com.bluelink.voice.security.SessionCipher
import com.bluelink.voice.security.VerificationFingerprint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom

data class LocationPayload(
    val deviceIdentity: String,
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double?,
    val accuracyMeters: Float,
    val headingDegrees: Float?,
    val speedMps: Float?,
    val timestampMs: Long,
    val sharingActive: Boolean
) {
    fun encode(): ByteArray {
        val idBytes = deviceIdentity.toByteArray(Charsets.UTF_8).take(128).toByteArray()
        var flags = 0
        if (altitudeMeters != null && altitudeMeters.isFinite()) flags = flags or FLAG_HAS_ALTITUDE
        if (headingDegrees != null && headingDegrees.isFinite()) flags = flags or FLAG_HAS_HEADING
        if (speedMps != null && speedMps.isFinite()) flags = flags or FLAG_HAS_SPEED
        if (sharingActive) flags = flags or FLAG_SHARING_ACTIVE

        val size = 1 + 2 + idBytes.size + 8 + 8 + 4 + 8 + 1 +
            (if ((flags and FLAG_HAS_ALTITUDE) != 0) 8 else 0) +
            (if ((flags and FLAG_HAS_HEADING) != 0) 4 else 0) +
            (if ((flags and FLAG_HAS_SPEED) != 0) 4 else 0)

        val buf = ByteBuffer.allocate(size).order(ByteOrder.BIG_ENDIAN)
        buf.put(PAYLOAD_VERSION)
        buf.putShort(idBytes.size.toShort())
        buf.put(idBytes)
        buf.putDouble(latitude)
        buf.putDouble(longitude)
        buf.putFloat(accuracyMeters)
        buf.putLong(timestampMs)
        buf.put(flags.toByte())
        if ((flags and FLAG_HAS_ALTITUDE) != 0) buf.putDouble(altitudeMeters!!)
        if ((flags and FLAG_HAS_HEADING) != 0) buf.putFloat(headingDegrees!!)
        if ((flags and FLAG_HAS_SPEED) != 0) buf.putFloat(speedMps!!)
        return buf.array()
    }

    fun toSnapshot(): LocationSnapshot {
        return LocationSnapshot(
            latitude = latitude,
            longitude = longitude,
            altitudeMeters = altitudeMeters,
            accuracyMeters = accuracyMeters,
            bearingDegrees = headingDegrees,
            speedMps = speedMps,
            timestampMs = timestampMs,
            provider = "remote_gps",
            elapsedRealtimeNanos = 0L
        )
    }

    companion object {
        private const val PAYLOAD_VERSION: Byte = 0x01
        private const val FLAG_HAS_ALTITUDE = 0x01
        private const val FLAG_HAS_HEADING = 0x02
        private const val FLAG_HAS_SPEED = 0x04
        private const val FLAG_SHARING_ACTIVE = 0x08

        fun fromSnapshot(
            deviceIdentity: String,
            snapshot: LocationSnapshot,
            sharingActive: Boolean
        ): LocationPayload {
            return LocationPayload(
                deviceIdentity = deviceIdentity,
                latitude = snapshot.latitude,
                longitude = snapshot.longitude,
                altitudeMeters = snapshot.altitudeMeters,
                accuracyMeters = snapshot.accuracyMeters,
                headingDegrees = snapshot.bearingDegrees,
                speedMps = snapshot.speedMps,
                timestampMs = snapshot.timestampMs,
                sharingActive = sharingActive
            )
        }

        fun decode(bytes: ByteArray): LocationPayload? {
            if (bytes.size < 24) return null
            return try {
                val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
                val version = buf.get()
                if (version != PAYLOAD_VERSION) return null
                val idLen = buf.short.toInt() and 0xFFFF
                if (idLen > 256 || buf.remaining() < idLen + 21) return null
                val idBytes = ByteArray(idLen)
                buf.get(idBytes)
                val lat = buf.double
                val lon = buf.double
                val accuracy = buf.float
                val timestamp = buf.long
                val flags = buf.get().toInt() and 0xFF

                if (!DistanceCalculator.isValidCoordinate(lat, lon)) return null
                if (!accuracy.isFinite() || accuracy <= 0f) return null

                val alt = if ((flags and FLAG_HAS_ALTITUDE) != 0) {
                    if (buf.remaining() < 8) return null
                    buf.double.takeIf { it.isFinite() }
                } else null

                val heading = if ((flags and FLAG_HAS_HEADING) != 0) {
                    if (buf.remaining() < 4) return null
                    buf.float.takeIf { it.isFinite() }
                } else null

                val speed = if ((flags and FLAG_HAS_SPEED) != 0) {
                    if (buf.remaining() < 4) return null
                    buf.float.takeIf { it.isFinite() }
                } else null

                val sharingActive = (flags and FLAG_SHARING_ACTIVE) != 0

                LocationPayload(
                    deviceIdentity = String(idBytes, Charsets.UTF_8),
                    latitude = lat,
                    longitude = lon,
                    altitudeMeters = alt,
                    accuracyMeters = accuracy,
                    headingDegrees = heading,
                    speedMps = speed,
                    timestampMs = timestamp,
                    sharingActive = sharingActive
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}

/**
 * Encrypted device telemetry and mutual-trust status exchanged over the active RFCOMM session.
 * Contains no GPS coordinates.
 */
data class DeviceInfoPayload(
    val deviceName: String,
    val deviceIdentity: String,
    val batteryPercent: Int,
    val isCharging: Boolean,
    val gpsEnabled: Boolean,
    val hasLocationPermission: Boolean,
    val hasCompass: Boolean,
    val isDeviceAdminActive: Boolean,
    val peerTrustsUs: Boolean,
    val autoShareEnabled: Boolean,
    val timestampMs: Long
) {
    fun encode(): ByteArray {
        val nameBytes = deviceName.toByteArray(Charsets.UTF_8).take(128).toByteArray()
        val idBytes = deviceIdentity.toByteArray(Charsets.UTF_8).take(128).toByteArray()
        var flags = 0
        if (isCharging) flags = flags or FLAG_IS_CHARGING
        if (gpsEnabled) flags = flags or FLAG_GPS_ENABLED
        if (hasLocationPermission) flags = flags or FLAG_HAS_LOC_PERM
        if (hasCompass) flags = flags or FLAG_HAS_COMPASS
        if (isDeviceAdminActive) flags = flags or FLAG_IS_DEVICE_ADMIN
        if (peerTrustsUs) flags = flags or FLAG_PEER_TRUSTS_US
        if (autoShareEnabled) flags = flags or FLAG_AUTO_SHARE

        val size = 1 + 2 + nameBytes.size + 2 + idBytes.size + 1 + 1 + 8
        val buf = ByteBuffer.allocate(size).order(ByteOrder.BIG_ENDIAN)
        buf.put(INFO_VERSION)
        buf.putShort(nameBytes.size.toShort())
        buf.put(nameBytes)
        buf.putShort(idBytes.size.toShort())
        buf.put(idBytes)
        buf.put(batteryPercent.coerceIn(-1, 100).toByte())
        buf.put(flags.toByte())
        buf.putLong(timestampMs)
        return buf.array()
    }

    companion object {
        private const val INFO_VERSION: Byte = 0x01
        private const val FLAG_IS_CHARGING = 0x01
        private const val FLAG_GPS_ENABLED = 0x02
        private const val FLAG_HAS_LOC_PERM = 0x04
        private const val FLAG_HAS_COMPASS = 0x08
        private const val FLAG_IS_DEVICE_ADMIN = 0x10
        private const val FLAG_PEER_TRUSTS_US = 0x20
        private const val FLAG_AUTO_SHARE = 0x40

        fun decode(bytes: ByteArray): DeviceInfoPayload? {
            if (bytes.size < 15) return null
            return try {
                val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
                val version = buf.get()
                if (version != INFO_VERSION) return null
                val nameLen = buf.short.toInt() and 0xFFFF
                if (nameLen > 256 || buf.remaining() < nameLen + 12) return null
                val nameBytes = ByteArray(nameLen)
                buf.get(nameBytes)
                val idLen = buf.short.toInt() and 0xFFFF
                if (idLen > 256 || buf.remaining() < idLen + 10) return null
                val idBytes = ByteArray(idLen)
                buf.get(idBytes)
                val battery = buf.get().toInt()
                val flags = buf.get().toInt() and 0xFF
                val timestamp = buf.long
                DeviceInfoPayload(
                    deviceName = String(nameBytes, Charsets.UTF_8),
                    deviceIdentity = String(idBytes, Charsets.UTF_8),
                    batteryPercent = battery.coerceIn(-1, 100),
                    isCharging = (flags and FLAG_IS_CHARGING) != 0,
                    gpsEnabled = (flags and FLAG_GPS_ENABLED) != 0,
                    hasLocationPermission = (flags and FLAG_HAS_LOC_PERM) != 0,
                    hasCompass = (flags and FLAG_HAS_COMPASS) != 0,
                    isDeviceAdminActive = (flags and FLAG_IS_DEVICE_ADMIN) != 0,
                    peerTrustsUs = (flags and FLAG_PEER_TRUSTS_US) != 0,
                    autoShareEnabled = (flags and FLAG_AUTO_SHARE) != 0,
                    timestampMs = timestamp
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}

sealed interface SharingConsentState {
    data object Idle : SharingConsentState
    data class RequestingPeer(val device: BluetoothDeviceModel) : SharingConsentState
    data class IncomingRequest(val device: BluetoothDeviceModel, val peerIdentity: String) : SharingConsentState
    data class Active(val device: BluetoothDeviceModel) : SharingConsentState
    data class Declined(val reason: String) : SharingConsentState
}

data class IncomingEncryptedPayload(
    val peerAddress: String,
    val peerName: String,
    val kind: LocationPacketKind,
    val payload: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is IncomingEncryptedPayload) return false
        return peerAddress == other.peerAddress &&
            peerName == other.peerName &&
            kind == other.kind &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = peerAddress.hashCode()
        result = 31 * result + peerName.hashCode()
        result = 31 * result + kind.hashCode()
        result = 31 * result + payload.contentHashCode()
        return result
    }
}

/**
 * Coordinates authenticated ECDH encryption, explicit consent, and encrypted GPS coordinate
 * exchange over the existing BlueLink Bluetooth Classic RFCOMM connection.
 */
class LocationExchange(
    private val bluetoothController: BluetoothController,
    private val deviceIdentity: DeviceIdentity,
    private val authorizedStorage: AuthorizedDeviceStorage,
    private val locationTracker: LocationTracker
) {
    private val TAG = "LocationExchange"
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    val identityVerifier = PeerIdentityVerifier(deviceIdentity, authorizedStorage)

    private val _consentState = MutableStateFlow<SharingConsentState>(SharingConsentState.Idle)
    val consentState: StateFlow<SharingConsentState> = _consentState.asStateFlow()

    private val _isEncryptedSessionReady = MutableStateFlow(false)
    val isEncryptedSessionReady: StateFlow<Boolean> = _isEncryptedSessionReady.asStateFlow()

    val isPeerAuthorized: StateFlow<Boolean> = identityVerifier.isPeerAuthorized
    val verificationFingerprint: StateFlow<VerificationFingerprint?> = identityVerifier.verificationFingerprint
    val activeSessionState: StateFlow<ActiveSecureSessionState> = identityVerifier.activeSessionState

    private val _lastCommunicationTimeMs = MutableStateFlow<Long?>(null)
    val lastCommunicationTimeMs: StateFlow<Long?> = _lastCommunicationTimeMs.asStateFlow()

    private val _peerDeviceInfo = MutableStateFlow<DeviceInfoPayload?>(null)
    val peerDeviceInfo: StateFlow<DeviceInfoPayload?> = _peerDeviceInfo.asStateFlow()

    private val _isMutuallyTrusted = MutableStateFlow(false)
    val isMutuallyTrusted: StateFlow<Boolean> = _isMutuallyTrusted.asStateFlow()

    private val _incomingBleToken = MutableSharedFlow<ByteArray>(extraBufferCapacity = 8)
    val incomingBleToken: SharedFlow<ByteArray> = _incomingBleToken.asSharedFlow()

    private val _remoteRequestedRefresh = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val remoteRequestedRefresh: SharedFlow<Unit> = _remoteRequestedRefresh.asSharedFlow()

    private val _incomingRingAlert = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val incomingRingAlert: SharedFlow<String> = _incomingRingAlert.asSharedFlow()

    private val _incomingChatPayloads = MutableSharedFlow<IncomingEncryptedPayload>(extraBufferCapacity = 256)
    val incomingChatPayloads: SharedFlow<IncomingEncryptedPayload> = _incomingChatPayloads.asSharedFlow()

    private val _incomingWearProSync = MutableSharedFlow<ByteArray>(extraBufferCapacity = 16)
    val incomingWearProSync: SharedFlow<ByteArray> = _incomingWearProSync.asSharedFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val events: SharedFlow<String> = _events.asSharedFlow()

    @Volatile
    private var keyExchange: KeyExchange? = null
    @Volatile
    private var sessionCipher: SessionCipher? = null
    @Volatile
    private var sessionId: Long = 0L
    @Volatile
    private var connectedDevice: BluetoothDeviceModel? = null
    @Volatile
    private var handshakePeerAddress: String? = null
    @Volatile
    private var userManuallyStoppedSharing: Boolean = false

    val localIdentityLabel: String by lazy {
        val digest = deviceIdentity.encodedPublicKey
        val tail = digest.takeLast(6).joinToString("") { "%02X".format(it) }
        "BL-$tail"
    }

    init {
        scope.launch {
            bluetoothController.connectionState.collect { connState ->
                when (connState) {
                    is BluetoothConnectionState.Connected -> {
                        onConnected(connState.device)
                    }
                    is BluetoothConnectionState.Disconnected -> {
                        onDisconnected()
                    }
                    else -> {}
                }
            }
        }

        scope.launch {
            bluetoothController.incomingMessages.collect { message ->
                handleProtocolMessage(message)
            }
        }

        scope.launch {
            authorizedStorage.authorizedDevices.collect {
                refreshAuthorizationState()
            }
        }
    }

    @Synchronized
    private fun onConnected(device: BluetoothDeviceModel) {
        val alreadyEstablishedForPeer =
            (connectedDevice?.address == device.address || handshakePeerAddress == device.address) &&
                sessionCipher != null
        connectedDevice = device
        _lastCommunicationTimeMs.value = System.currentTimeMillis()

        if (!alreadyEstablishedForPeer) {
            resetSecuritySession()
            identityVerifier.onPeerConnected(device)
            handshakePeerAddress = device.address
            val isInitiator = bluetoothController.isOutgoingConnectionActive
            if (isInitiator) {
                initiateHandshake()
            }
        }
        updateMutualTrust()
    }

    @Synchronized
    private fun onDisconnected() {
        connectedDevice = null
        handshakePeerAddress = null
        userManuallyStoppedSharing = false
        resetSecuritySession()
        identityVerifier.onPeerDisconnected()
        _consentState.value = SharingConsentState.Idle
        locationTracker.clearTemporaryData()
    }

    @Synchronized
    fun initiateHandshake() {
        val kx = KeyExchange(isInitiator = true)
        keyExchange = kx
        handshakePeerAddress = connectedDevice?.address
        val sid = SecureRandom().nextLong() and 0x7FFFFFFFFFFFFFFFL
        sessionId = sid
        val bundle = SecureLocationPacket.encodeKeyBundle(kx.localPublicKeyBytes, deviceIdentity.encodedPublicKey)
        val payload = ByteBuffer.allocate(8 + bundle.size).order(ByteOrder.BIG_ENDIAN)
            .putLong(sid)
            .put(bundle)
            .array()
        bluetoothController.sendMessage(ProtocolMessage.AuthChallenge(payload))
    }

    @Synchronized
    fun approveCurrentPeer(device: BluetoothDeviceModel): Boolean {
        val confirmed = identityVerifier.confirmSasVerification(device)
        if (!confirmed) {
            if (connectedDevice != null && sessionCipher == null) {
                initiateHandshake()
            }
            emitEvent("Waiting for ECDH P-256 handshake to complete before SAS verification")
            return false
        }
        updateMutualTrust()
        return true
    }

    @Synchronized
    fun rejectCurrentPeerSas(reason: String = "6-digit SAS codes did not match. Device was not trusted."): Boolean {
        val rejected = identityVerifier.rejectSasVerification(reason)
        if (rejected) {
            declineOrStopSharing(notifyRemote = true, reason = "SAS verification rejected", isUserStop = true)
            updateMutualTrust()
            emitEvent(reason)
        }
        return rejected
    }

    @Synchronized
    fun revokeDeviceTrust(address: String) {
        val isCurrentPeer = connectedDevice?.address.equals(address, ignoreCase = true)
        identityVerifier.revokeTrust(address)
        if (isCurrentPeer) {
            declineOrStopSharing(notifyRemote = true, reason = "Trust revoked", isUserStop = true)
        }
        updateMutualTrust()
    }

    @Synchronized
    fun refreshAuthorizationState() {
        identityVerifier.refreshFromStorage()
        updateMutualTrust()
    }

    fun isLocalAutoShareEnabledForCurrentPeer(): Boolean {
        val device = connectedDevice ?: return false
        return authorizedStorage.isFindAutoShareEnabled(device.address)
    }

    fun isUserManuallyStopped(): Boolean = userManuallyStoppedSharing

    fun resetManualStopFlag() {
        userManuallyStoppedSharing = false
    }

    fun requestLocationSharing(isAuto: Boolean = false): Boolean {
        val device = connectedDevice ?: run {
            if (!isAuto) emitEvent("Connect to a friend's device first")
            return false
        }
        if (!isAuto) {
            userManuallyStoppedSharing = false
        }
        refreshAuthorizationState()
        if (!isPeerAuthorized.value) {
            if (!isAuto) emitEvent("Device is not verified/authorized. Verify fingerprint first.")
            return false
        }
        val cipher = sessionCipher ?: run {
            initiateHandshake()
            if (!isAuto) emitEvent("Establishing encrypted session with ${device.name}...")
            return false
        }

        val payload = localIdentityLabel.toByteArray(Charsets.UTF_8)
        val envelope = SecureLocationPacket.encryptEnvelope(
            cipher = cipher,
            sessionId = sessionId,
            kind = LocationPacketKind.SHARE_REQUEST,
            plaintext = payload
        )
        val sent = bluetoothController.sendMessage(ProtocolMessage.LocationShareRequest(envelope))
        if (sent) {
            _consentState.value = SharingConsentState.RequestingPeer(device)
        }
        return sent
    }

    fun acceptIncomingShareRequest(): Boolean {
        val incoming = _consentState.value as? SharingConsentState.IncomingRequest ?: return false
        userManuallyStoppedSharing = false
        refreshAuthorizationState()
        if (!isPeerAuthorized.value) {
            emitEvent("Cannot share location with an unauthorized device")
            return false
        }
        val cipher = sessionCipher ?: return false
        val envelope = SecureLocationPacket.encryptEnvelope(
            cipher = cipher,
            sessionId = sessionId,
            kind = LocationPacketKind.SHARE_ACCEPT,
            plaintext = localIdentityLabel.toByteArray(Charsets.UTF_8)
        )
        val sent = bluetoothController.sendMessage(ProtocolMessage.LocationShareAccept(envelope))
        if (sent) {
            _consentState.value = SharingConsentState.Active(incoming.device)
        }
        return sent
    }

    fun declineOrStopSharing(
        notifyRemote: Boolean = true,
        reason: String = "Stopped by user",
        isUserStop: Boolean = true
    ) {
        if (isUserStop) {
            userManuallyStoppedSharing = true
        }
        val cipher = sessionCipher
        if (notifyRemote && cipher != null && connectedDevice != null) {
            try {
                val envelope = SecureLocationPacket.encryptEnvelope(
                    cipher = cipher,
                    sessionId = sessionId,
                    kind = LocationPacketKind.SHARE_STOP,
                    plaintext = reason.toByteArray(Charsets.UTF_8)
                )
                bluetoothController.sendMessage(ProtocolMessage.LocationShareStop(envelope))
            } catch (e: Exception) {
                Log.w(TAG, "Failed to send SHARE_STOP: ${e.message}")
            }
        }
        _consentState.value = SharingConsentState.Idle
        locationTracker.clearTemporaryData()
    }

    fun sendLocalLocation(snapshot: LocationSnapshot): Boolean {
        if (_consentState.value !is SharingConsentState.Active) return false
        if (!isPeerAuthorized.value) return false
        val cipher = sessionCipher ?: return false

        val payloadBytes = LocationPayload.fromSnapshot(
            deviceIdentity = localIdentityLabel,
            snapshot = snapshot,
            sharingActive = true
        ).encode()

        val envelope = SecureLocationPacket.encryptEnvelope(
            cipher = cipher,
            sessionId = sessionId,
            kind = LocationPacketKind.LOCATION_UPDATE,
            plaintext = payloadBytes
        )
        return bluetoothController.sendMessage(ProtocolMessage.LocationUpdate(envelope))
    }

    fun requestRemoteRefresh(): Boolean {
        if (_consentState.value !is SharingConsentState.Active) return false
        if (!isPeerAuthorized.value) return false
        val cipher = sessionCipher ?: return false
        val envelope = SecureLocationPacket.encryptEnvelope(
            cipher = cipher,
            sessionId = sessionId,
            kind = LocationPacketKind.REQUEST_REFRESH,
            plaintext = ByteArray(0)
        )
        return bluetoothController.sendMessage(ProtocolMessage.LocationRequestRefresh(envelope))
    }

    fun sendBleSessionToken(tokenBytes: ByteArray): Boolean {
        if (!isPeerAuthorized.value) return false
        val cipher = sessionCipher ?: return false
        val envelope = SecureLocationPacket.encryptEnvelope(
            cipher = cipher,
            sessionId = sessionId,
            kind = LocationPacketKind.BLE_TOKEN,
            plaintext = tokenBytes
        )
        return bluetoothController.sendMessage(ProtocolMessage.FindBleToken(envelope))
    }

    fun sendDeviceInfo(info: DeviceInfoPayload): Boolean {
        if (!_isEncryptedSessionReady.value) return false
        val cipher = sessionCipher ?: return false
        val envelope = SecureLocationPacket.encryptEnvelope(
            cipher = cipher,
            sessionId = sessionId,
            kind = LocationPacketKind.DEVICE_INFO,
            plaintext = info.encode()
        )
        return bluetoothController.sendMessage(ProtocolMessage.FindDeviceInfo(envelope))
    }

    fun sendRingAlert(reason: String = "Find device ping"): Boolean {
        if (!isPeerAuthorized.value) {
            emitEvent("Verify and trust this device before sending a finder ring alert")
            return false
        }
        val cipher = sessionCipher ?: return false
        val envelope = SecureLocationPacket.encryptEnvelope(
            cipher = cipher,
            sessionId = sessionId,
            kind = LocationPacketKind.RING_ALERT,
            plaintext = reason.toByteArray(Charsets.UTF_8)
        )
        return bluetoothController.sendMessage(ProtocolMessage.FindRingAlert(envelope))
    }

    fun currentPeerDevice(): BluetoothDeviceModel? = connectedDevice

    fun sendEncryptedChatPacket(kind: LocationPacketKind, plaintext: ByteArray): Boolean {
        if (connectedDevice == null) return false
        val cipher = sessionCipher ?: run {
            initiateHandshake()
            return false
        }
        val envelope = SecureLocationPacket.encryptEnvelope(
            cipher = cipher,
            sessionId = sessionId,
            kind = kind,
            plaintext = plaintext
        )
        val msg = when (kind) {
            LocationPacketKind.CHAT_TEXT -> ProtocolMessage.ChatText(envelope)
            LocationPacketKind.CHAT_MEDIA_META -> ProtocolMessage.ChatMediaMeta(envelope)
            LocationPacketKind.CHAT_MEDIA_CHUNK -> ProtocolMessage.ChatMediaChunk(envelope)
            LocationPacketKind.CHAT_MEDIA_ACK -> ProtocolMessage.ChatMediaAck(envelope)
            else -> return false
        }
        return bluetoothController.sendMessage(msg)
    }

    fun sendWearProSync(plaintext: ByteArray): Boolean {
        if (!_isEncryptedSessionReady.value) return false
        val cipher = sessionCipher ?: return false
        val envelope = SecureLocationPacket.encryptEnvelope(
            cipher = cipher,
            sessionId = sessionId,
            kind = LocationPacketKind.WEAR_PRO_SYNC,
            plaintext = plaintext
        )
        return bluetoothController.sendMessage(ProtocolMessage.ProWearSync(envelope))
    }

    private suspend fun handleProtocolMessage(message: ProtocolMessage) {
        _lastCommunicationTimeMs.value = System.currentTimeMillis()
        when (message) {
            is ProtocolMessage.AuthChallenge -> handleAuthChallenge(message.keyBytes)
            is ProtocolMessage.AuthResponse -> handleAuthResponse(message.keyBytes)
            is ProtocolMessage.LocationShareRequest -> handleShareRequest(message.encryptedEnvelope)
            is ProtocolMessage.LocationShareAccept -> handleShareAccept(message.encryptedEnvelope)
            is ProtocolMessage.LocationShareStop -> handleShareStop(message.encryptedEnvelope)
            is ProtocolMessage.LocationUpdate -> handleLocationUpdate(message.encryptedEnvelope)
            is ProtocolMessage.LocationRequestRefresh -> handleRefreshRequest(message.encryptedEnvelope)
            is ProtocolMessage.FindBleToken -> handleBleToken(message.encryptedEnvelope)
            is ProtocolMessage.FindDeviceInfo -> handleDeviceInfo(message.encryptedEnvelope)
            is ProtocolMessage.FindRingAlert -> handleRingAlert(message.encryptedEnvelope)
            is ProtocolMessage.ChatText -> handleChatEnvelope(LocationPacketKind.CHAT_TEXT, message.encryptedEnvelope)
            is ProtocolMessage.ChatMediaMeta -> handleChatEnvelope(LocationPacketKind.CHAT_MEDIA_META, message.encryptedEnvelope)
            is ProtocolMessage.ChatMediaChunk -> handleChatEnvelope(LocationPacketKind.CHAT_MEDIA_CHUNK, message.encryptedEnvelope)
            is ProtocolMessage.ChatMediaAck -> handleChatEnvelope(LocationPacketKind.CHAT_MEDIA_ACK, message.encryptedEnvelope)
            is ProtocolMessage.ProWearSync -> handleWearProSync(message.encryptedEnvelope)
            else -> {}
        }
    }

    private suspend fun handleWearProSync(envelope: ByteArray) {
        val cipher = sessionCipher ?: return
        try {
            val decrypted = SecureLocationPacket.decryptEnvelope(
                cipher = cipher,
                expectedSessionId = sessionId,
                expectedKind = LocationPacketKind.WEAR_PRO_SYNC,
                envelopeBytes = envelope
            )
            _incomingWearProSync.emit(decrypted.payload)
        } catch (e: Exception) {
            Log.w(TAG, "Rejected invalid PRO_WEAR_SYNC packet: ${e.message}")
        }
    }

    @Synchronized
    private fun handleAuthChallenge(payload: ByteArray) {
        if (payload.size < 16) return
        try {
            if (connectedDevice == null) {
                val conn = bluetoothController.connectionState.value
                if (conn is BluetoothConnectionState.Connected) {
                    connectedDevice = conn.device
                }
            }
            val peerDevice = connectedDevice ?: return
            handshakePeerAddress = peerDevice.address

            val buf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
            val remoteSid = buf.long
            val rest = ByteArray(buf.remaining())
            buf.get(rest)
            val (remoteEphPub, remoteIdPub) = SecureLocationPacket.decodeKeyBundle(rest) ?: return

            val kx = KeyExchange(isInitiator = false)
            keyExchange = kx
            sessionId = remoteSid

            val keys = kx.completeKeyExchange(remoteEphPub)
            sessionCipher?.close()
            sessionCipher = SessionCipher(keys)
            _isEncryptedSessionReady.value = true

            val verificationStatus = identityVerifier.onHandshakeCompleted(
                device = peerDevice,
                remoteIdentityPublicKey = remoteIdPub,
                encryptedSessionReady = true
            )

            val responseBundle = SecureLocationPacket.encodeKeyBundle(kx.localPublicKeyBytes, deviceIdentity.encodedPublicKey)
            bluetoothController.sendMessage(ProtocolMessage.AuthResponse(responseBundle))
            if (verificationStatus == PeerVerificationStatus.IDENTITY_CHANGED) {
                emitEvent("Security alert: ${peerDevice.name}'s identity key changed. Re-verify 6-digit SAS.")
            }
            updateMutualTrust()
        } catch (e: Exception) {
            Log.e(TAG, "AuthChallenge handling failed", e)
            resetSecuritySession()
        }
    }

    @Synchronized
    private fun handleAuthResponse(payload: ByteArray) {
        val kx = keyExchange ?: return
        if (!kx.isInitiator) return
        try {
            val peerDevice = connectedDevice
                ?: (bluetoothController.connectionState.value as? BluetoothConnectionState.Connected)?.device
                ?: return
            connectedDevice = peerDevice

            val (remoteEphPub, remoteIdPub) = SecureLocationPacket.decodeKeyBundle(payload) ?: return
            val keys = kx.completeKeyExchange(remoteEphPub)
            sessionCipher?.close()
            sessionCipher = SessionCipher(keys)
            _isEncryptedSessionReady.value = true

            val verificationStatus = identityVerifier.onHandshakeCompleted(
                device = peerDevice,
                remoteIdentityPublicKey = remoteIdPub,
                encryptedSessionReady = true
            )
            bluetoothController.sendMessage(ProtocolMessage.SessionReady)
            if (verificationStatus == PeerVerificationStatus.IDENTITY_CHANGED) {
                emitEvent("Security alert: ${peerDevice.name}'s identity key changed. Re-verify 6-digit SAS.")
            }
            updateMutualTrust()
        } catch (e: Exception) {
            Log.e(TAG, "AuthResponse handling failed", e)
            resetSecuritySession()
        }
    }

    private fun handleShareRequest(envelope: ByteArray) {
        val device = connectedDevice ?: return
        refreshAuthorizationState()
        if (!isPeerAuthorized.value) {
            Log.w(TAG, "Blocked location share request from unauthorized device ${device.address}")
            emitEvent("Blocked location request from unverified device ${device.name}")
            return
        }
        val cipher = sessionCipher ?: return
        try {
            val decrypted = SecureLocationPacket.decryptEnvelope(
                cipher = cipher,
                expectedSessionId = sessionId,
                expectedKind = LocationPacketKind.SHARE_REQUEST,
                envelopeBytes = envelope
            )
            val peerId = String(decrypted.payload, Charsets.UTF_8)
            val autoAcceptTrusted = authorizedStorage.isFindAutoShareEnabled(device.address) &&
                !userManuallyStoppedSharing
            if (_consentState.value is SharingConsentState.RequestingPeer ||
                _consentState.value is SharingConsentState.Active ||
                autoAcceptTrusted
            ) {
                val acceptEnv = SecureLocationPacket.encryptEnvelope(
                    cipher = cipher,
                    sessionId = sessionId,
                    kind = LocationPacketKind.SHARE_ACCEPT,
                    plaintext = localIdentityLabel.toByteArray(Charsets.UTF_8)
                )
                bluetoothController.sendMessage(ProtocolMessage.LocationShareAccept(acceptEnv))
                _consentState.value = SharingConsentState.Active(device)
                if (autoAcceptTrusted) {
                    emitEvent("Trusted auto-share active with ${device.name}")
                }
            } else {
                _consentState.value = SharingConsentState.IncomingRequest(device, peerId)
                emitEvent("${device.name} wants to share live location")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Rejected tampered/replayed SHARE_REQUEST: ${e.message}")
        }
    }

    private fun handleShareAccept(envelope: ByteArray) {
        val device = connectedDevice ?: return
        refreshAuthorizationState()
        if (!isPeerAuthorized.value) return
        val cipher = sessionCipher ?: return
        try {
            SecureLocationPacket.decryptEnvelope(
                cipher = cipher,
                expectedSessionId = sessionId,
                expectedKind = LocationPacketKind.SHARE_ACCEPT,
                envelopeBytes = envelope
            )
            _consentState.value = SharingConsentState.Active(device)
            emitEvent("Location sharing active with ${device.name}")
        } catch (e: Exception) {
            Log.w(TAG, "Rejected tampered/replayed SHARE_ACCEPT: ${e.message}")
        }
    }

    private fun handleShareStop(envelope: ByteArray) {
        val cipher = sessionCipher ?: return
        try {
            val decrypted = SecureLocationPacket.decryptEnvelope(
                cipher = cipher,
                expectedSessionId = sessionId,
                expectedKind = LocationPacketKind.SHARE_STOP,
                envelopeBytes = envelope
            )
            val reason = String(decrypted.payload, Charsets.UTF_8).ifBlank { "Stopped by peer" }
            _consentState.value = SharingConsentState.Declined(reason)
            locationTracker.clearTemporaryData()
            emitEvent("Location sharing stopped: $reason")
        } catch (e: Exception) {
            Log.w(TAG, "Rejected invalid SHARE_STOP: ${e.message}")
        }
    }

    private fun handleLocationUpdate(envelope: ByteArray) {
        refreshAuthorizationState()
        if (!isPeerAuthorized.value) {
            Log.w(TAG, "Dropped location update from unauthorized device")
            return
        }
        if (_consentState.value !is SharingConsentState.Active) {
            Log.w(TAG, "Dropped location update while sharing is not active")
            return
        }
        val cipher = sessionCipher ?: return
        try {
            val decrypted = SecureLocationPacket.decryptEnvelope(
                cipher = cipher,
                expectedSessionId = sessionId,
                expectedKind = LocationPacketKind.LOCATION_UPDATE,
                envelopeBytes = envelope
            )
            val payload = LocationPayload.decode(decrypted.payload) ?: return
            if (!payload.sharingActive) {
                locationTracker.clearRemoteLocation()
                return
            }
            locationTracker.onRemoteLocationReceived(payload.toSnapshot())
        } catch (e: Exception) {
            Log.w(TAG, "Rejected tampered/replayed LOCATION_UPDATE: ${e.message}")
        }
    }

    private fun handleRefreshRequest(envelope: ByteArray) {
        if (!isPeerAuthorized.value || _consentState.value !is SharingConsentState.Active) return
        val cipher = sessionCipher ?: return
        try {
            SecureLocationPacket.decryptEnvelope(
                cipher = cipher,
                expectedSessionId = sessionId,
                expectedKind = LocationPacketKind.REQUEST_REFRESH,
                envelopeBytes = envelope
            )
            scope.launch { _remoteRequestedRefresh.emit(Unit) }
        } catch (e: Exception) {
            Log.w(TAG, "Rejected invalid REQUEST_REFRESH: ${e.message}")
        }
    }

    private fun handleBleToken(envelope: ByteArray) {
        if (!isPeerAuthorized.value) return
        val cipher = sessionCipher ?: return
        try {
            val decrypted = SecureLocationPacket.decryptEnvelope(
                cipher = cipher,
                expectedSessionId = sessionId,
                expectedKind = LocationPacketKind.BLE_TOKEN,
                envelopeBytes = envelope
            )
            if (decrypted.payload.size == 8) {
                scope.launch { _incomingBleToken.emit(decrypted.payload) }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Rejected invalid BLE_TOKEN: ${e.message}")
        }
    }

    private fun handleDeviceInfo(envelope: ByteArray) {
        val cipher = sessionCipher ?: return
        try {
            val decrypted = SecureLocationPacket.decryptEnvelope(
                cipher = cipher,
                expectedSessionId = sessionId,
                expectedKind = LocationPacketKind.DEVICE_INFO,
                envelopeBytes = envelope
            )
            val info = DeviceInfoPayload.decode(decrypted.payload) ?: return
            _peerDeviceInfo.value = info
            identityVerifier.onPeerDeviceModelReceived(info.deviceName)
            updateMutualTrust()
        } catch (e: Exception) {
            Log.w(TAG, "Rejected invalid DEVICE_INFO: ${e.message}")
        }
    }

    private fun handleRingAlert(envelope: ByteArray) {
        refreshAuthorizationState()
        if (!isPeerAuthorized.value) {
            Log.w(TAG, "Blocked RING_ALERT from unauthorized device")
            return
        }
        val cipher = sessionCipher ?: return
        try {
            val decrypted = SecureLocationPacket.decryptEnvelope(
                cipher = cipher,
                expectedSessionId = sessionId,
                expectedKind = LocationPacketKind.RING_ALERT,
                envelopeBytes = envelope
            )
            val senderName = connectedDevice?.name ?: "Trusted friend"
            val msg = String(decrypted.payload, Charsets.UTF_8).ifBlank { "Find device ping" }
            scope.launch { _incomingRingAlert.emit("$senderName: $msg") }
        } catch (e: Exception) {
            Log.w(TAG, "Rejected invalid RING_ALERT: ${e.message}")
        }
    }

    private suspend fun handleChatEnvelope(kind: LocationPacketKind, envelope: ByteArray) {
        val device = connectedDevice ?: return
        val cipher = sessionCipher ?: return
        try {
            val decrypted = SecureLocationPacket.decryptEnvelope(
                cipher = cipher,
                expectedSessionId = sessionId,
                expectedKind = kind,
                envelopeBytes = envelope
            )
            _incomingChatPayloads.emit(
                IncomingEncryptedPayload(
                    peerAddress = device.address,
                    peerName = device.name.ifBlank { device.address },
                    kind = kind,
                    payload = decrypted.payload
                )
            )
        } catch (e: Exception) {
            Log.w(TAG, "Rejected invalid chat packet ($kind): ${e.message}")
        }
    }

    private fun updateMutualTrust() {
        val info = _peerDeviceInfo.value
        _isMutuallyTrusted.value = _isEncryptedSessionReady.value &&
            isPeerAuthorized.value &&
            (info?.peerTrustsUs == true)
    }

    @Synchronized
    private fun resetSecuritySession() {
        sessionCipher?.close()
        sessionCipher = null
        keyExchange = null
        sessionId = 0L
        _isEncryptedSessionReady.value = false
        _peerDeviceInfo.value = null
        _isMutuallyTrusted.value = false
    }

    private fun emitEvent(msg: String) {
        scope.launch { _events.emit(msg) }
    }
}
