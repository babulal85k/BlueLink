package com.bluelink.voice.security

import com.bluelink.voice.common.BluetoothDeviceModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

class SecurityVerificationLifecycleTest {

    private fun testSigner(seedByte: Byte = 0x42): RecordIntegritySigner {
        val secret = ByteArray(32) { (it + seedByte.toInt()).toByte() }
        return HmacRecordSigner(secret)
    }

    private fun performEcdhKeyAgreement(
        localIdentity: DeviceIdentity,
        remoteIdentity: DeviceIdentity
    ): Pair<VerificationFingerprint, VerificationFingerprint> {
        val initiator = KeyExchange(isInitiator = true)
        val responder = KeyExchange(isInitiator = false)
        val initiatorKeys = initiator.completeKeyExchange(responder.localPublicKeyBytes)
        val responderKeys = responder.completeKeyExchange(initiator.localPublicKeyBytes)
        initiatorKeys.close()
        responderKeys.close()

        val localFp = localIdentity.computeVerificationFingerprint(remoteIdentity.encodedPublicKey)
        val remoteFp = remoteIdentity.computeVerificationFingerprint(localIdentity.encodedPublicKey)
        return localFp to remoteFp
    }

    @Test
    fun successfulSasVerification_persistsRealIdentityAndMarksSessionVerified() {
        var nowMs = 1_700_000_000_000L
        val localIdentity = DeviceIdentity.createEphemeralForTesting()
        val remoteIdentity = DeviceIdentity.createEphemeralForTesting()
        val store = InMemoryAuthorizedDeviceStore()
        val storage = AuthorizedDeviceStorage(store, testSigner()) { nowMs }
        val verifier = PeerIdentityVerifier(localIdentity, storage) { nowMs }

        val peer = BluetoothDeviceModel(
            name = "Alex Phone",
            address = "AA:BB:CC:DD:EE:01",
            isBonded = true
        )

        val (localFp, remoteFp) = performEcdhKeyAgreement(localIdentity, remoteIdentity)
        assertEquals(localFp.numericCode, remoteFp.numericCode)
        assertEquals(localFp.hexFingerprint, remoteFp.hexFingerprint)

        verifier.onPeerConnected(peer)
        assertFalse(verifier.isPeerAuthorized.value)
        assertEquals(PeerVerificationStatus.HANDSHAKING, verifier.activeSessionState.value.verificationStatus)

        val statusAfterHandshake = verifier.onHandshakeCompleted(peer, remoteIdentity.encodedPublicKey)
        assertEquals(PeerVerificationStatus.PENDING_SAS, statusAfterHandshake)
        assertEquals(localFp.numericCode, verifier.activeSessionState.value.sasCode)
        assertFalse(verifier.isPeerAuthorized.value)

        verifier.onPeerDeviceModelReceived("Google Pixel 9")
        nowMs += 5_000L
        val confirmed = verifier.confirmSasVerification(peer)

        assertTrue(confirmed)
        assertTrue(verifier.isPeerAuthorized.value)
        assertEquals(PeerVerificationStatus.VERIFIED, verifier.activeSessionState.value.verificationStatus)

        val stored = storage.getAuthorizedDevice(peer.address)
        assertNotNull(stored)
        assertTrue(stored!!.isVerified)
        assertTrue(stored.sasVerified)
        assertEquals(localFp.hexFingerprint, stored.fingerprintHex)
        assertEquals("Google Pixel 9", stored.deviceModel)
        assertEquals("Alex Phone", stored.bluetoothName)
        assertEquals(nowMs, stored.verifiedTimestamp)
        assertEquals(1_700_000_000_000L, stored.lastConnectedTimestamp)
        assertEquals(AuthorizedDevice.DEFAULT_VERIFICATION_METHOD, stored.verificationMethod)
    }

    @Test
    fun failedSasVerification_rejectsPeerAndNeverSavesVerifiedRecord() {
        val localIdentity = DeviceIdentity.createEphemeralForTesting()
        val remoteIdentity = DeviceIdentity.createEphemeralForTesting()
        val store = InMemoryAuthorizedDeviceStore()
        val storage = AuthorizedDeviceStorage(store, testSigner())
        val verifier = PeerIdentityVerifier(localIdentity, storage)

        val peer = BluetoothDeviceModel(name = "Stranger", address = "AA:BB:CC:DD:EE:02", isBonded = true)
        verifier.onPeerConnected(peer)
        assertEquals(
            PeerVerificationStatus.PENDING_SAS,
            verifier.onHandshakeCompleted(peer, remoteIdentity.encodedPublicKey)
        )

        val rejected = verifier.rejectSasVerification()
        assertTrue(rejected)
        assertFalse(verifier.isPeerAuthorized.value)
        assertEquals(PeerVerificationStatus.SAS_FAILED, verifier.activeSessionState.value.verificationStatus)
        assertNull(storage.getAuthorizedDevice(peer.address))
        assertTrue(storage.authorizedDevices.value.isEmpty())

        val dashboard = buildSecurityDashboardSummary(
            verifiedDevices = storage.authorizedDevices.value,
            pairedDevices = listOf(peer),
            activeSession = verifier.activeSessionState.value
        )
        assertEquals(0, dashboard.totalVerifiedCount)
        assertTrue(dashboard.verifiedContacts.isEmpty())
    }

    @Test
    fun verifiedContactPersistenceAfterAppRestart_retainsMetadataAndMatchesOnReconnect() {
        var nowMs = 1_700_100_000_000L
        val localIdentity = DeviceIdentity.createEphemeralForTesting()
        val remoteIdentity = DeviceIdentity.createEphemeralForTesting()
        val persistentStore = InMemoryAuthorizedDeviceStore()
        val persistentSigner = testSigner()

        val peer = BluetoothDeviceModel(name = "Priya Phone", address = "11:22:33:44:55:66", isBonded = true)

        // Session 1: verify and disconnect
        val storage1 = AuthorizedDeviceStorage(persistentStore, persistentSigner) { nowMs }
        val verifier1 = PeerIdentityVerifier(localIdentity, storage1) { nowMs }
        verifier1.onPeerConnected(peer)
        verifier1.onHandshakeCompleted(peer, remoteIdentity.encodedPublicKey)
        verifier1.onPeerDeviceModelReceived("Samsung SM-S928B")
        nowMs += 3_000L
        assertTrue(verifier1.confirmSasVerification(peer))
        val expectedFingerprint = verifier1.activeSessionState.value.fingerprintHex!!
        verifier1.onPeerDisconnected()

        // Simulate full app restart with new storage and verifier instances
        nowMs += 60_000L
        val storage2 = AuthorizedDeviceStorage(persistentStore, persistentSigner) { nowMs }
        val verifier2 = PeerIdentityVerifier(localIdentity, storage2) { nowMs }

        assertEquals(1, storage2.authorizedDevices.value.size)
        val reloaded = storage2.getAuthorizedDevice(peer.address)
        assertNotNull(reloaded)
        assertEquals(expectedFingerprint, reloaded!!.fingerprintHex)
        assertEquals("Samsung SM-S928B", reloaded.deviceModel)
        assertEquals(1_700_100_003_000L, reloaded.verifiedTimestamp)

        // Reconnect with same cryptographic identity -> automatically matches & updates lastConnected
        verifier2.onPeerConnected(peer)
        val reconnectStatus = verifier2.onHandshakeCompleted(peer, remoteIdentity.encodedPublicKey)
        assertEquals(PeerVerificationStatus.VERIFIED, reconnectStatus)
        assertTrue(verifier2.isPeerAuthorized.value)
        assertEquals(nowMs, storage2.getAuthorizedDevice(peer.address)?.lastConnectedTimestamp)
    }

    @Test
    fun onlineOfflineStatusChanges_updateDashboardCountsAndRetainVerifiedContacts() {
        var nowMs = 1_700_200_000_000L
        val localIdentity = DeviceIdentity.createEphemeralForTesting()
        val remoteIdentity = DeviceIdentity.createEphemeralForTesting()
        val storage = AuthorizedDeviceStorage(InMemoryAuthorizedDeviceStore(), testSigner()) { nowMs }
        val verifier = PeerIdentityVerifier(localIdentity, storage) { nowMs }

        val peer = BluetoothDeviceModel(name = "Jordan Watch", address = "AA:11:BB:22:CC:33", isBonded = true)
        verifier.onPeerConnected(peer)
        verifier.onHandshakeCompleted(peer, remoteIdentity.encodedPublicKey)
        assertTrue(verifier.confirmSasVerification(peer))

        // Online state
        val onlineDashboard = buildSecurityDashboardSummary(
            verifiedDevices = storage.authorizedDevices.value,
            pairedDevices = listOf(peer),
            activeSession = verifier.activeSessionState.value
        )
        assertEquals(1, onlineDashboard.totalVerifiedCount)
        assertEquals(1, onlineDashboard.connectedVerifiedCount)
        assertEquals(0, onlineDashboard.disconnectedVerifiedCount)
        assertEquals(0, onlineDashboard.pendingVerificationCount)
        assertTrue(onlineDashboard.verifiedContacts.single().isOnline)
        assertTrue(onlineDashboard.activeSession.isConnected)

        // Offline state
        nowMs += 15_000L
        verifier.onPeerDisconnected()
        val offlineDashboard = buildSecurityDashboardSummary(
            verifiedDevices = storage.authorizedDevices.value,
            pairedDevices = listOf(peer),
            activeSession = verifier.activeSessionState.value
        )
        assertEquals(1, offlineDashboard.totalVerifiedCount)
        assertEquals(0, offlineDashboard.connectedVerifiedCount)
        assertEquals(1, offlineDashboard.disconnectedVerifiedCount)
        assertEquals(0, offlineDashboard.pendingVerificationCount)
        assertFalse(offlineDashboard.verifiedContacts.single().isOnline)
        assertFalse(offlineDashboard.activeSession.isConnected)
    }

    @Test
    fun identityMismatchAfterReconnection_showsWarningBlocksTrustAndRequiresFreshSas() {
        var nowMs = 1_700_300_000_000L
        val localIdentity = DeviceIdentity.createEphemeralForTesting()
        val originalRemoteIdentity = DeviceIdentity.createEphemeralForTesting()
        val replacementRemoteIdentity = DeviceIdentity.createEphemeralForTesting()
        val storage = AuthorizedDeviceStorage(InMemoryAuthorizedDeviceStore(), testSigner()) { nowMs }
        val verifier = PeerIdentityVerifier(localIdentity, storage) { nowMs }

        val peer = BluetoothDeviceModel(name = "Sam Device", address = "DE:AD:BE:EF:00:01", isBonded = true)

        // Verify original identity
        verifier.onPeerConnected(peer)
        verifier.onHandshakeCompleted(peer, originalRemoteIdentity.encodedPublicKey)
        assertTrue(verifier.confirmSasVerification(peer))
        val originalFingerprint = verifier.activeSessionState.value.fingerprintHex!!
        verifier.onPeerDisconnected()

        // Peer reinstalls / changes key and reconnects from same Bluetooth MAC
        nowMs += 30_000L
        verifier.onPeerConnected(peer)
        val mismatchStatus = verifier.onHandshakeCompleted(peer, replacementRemoteIdentity.encodedPublicKey)

        assertEquals(PeerVerificationStatus.IDENTITY_CHANGED, mismatchStatus)
        assertFalse(verifier.isPeerAuthorized.value)
        assertEquals(originalFingerprint, verifier.activeSessionState.value.previousFingerprintHex)
        assertNotEquals(originalFingerprint, verifier.activeSessionState.value.fingerprintHex)

        // Stored identity must NOT be silently overwritten
        assertEquals(originalFingerprint, storage.getAuthorizedDevice(peer.address)?.fingerprintHex)

        val warningDashboard = buildSecurityDashboardSummary(
            verifiedDevices = storage.authorizedDevices.value,
            pairedDevices = listOf(peer),
            activeSession = verifier.activeSessionState.value
        )
        assertEquals(1, warningDashboard.pendingVerificationCount)
        assertEquals(0, warningDashboard.connectedVerifiedCount)
        assertTrue(warningDashboard.verifiedContacts.single().hasIdentityWarning)

        // Fresh manual 6-digit SAS confirmation explicitly trusts the replacement identity
        nowMs += 10_000L
        assertTrue(verifier.confirmSasVerification(peer))
        assertTrue(verifier.isPeerAuthorized.value)
        assertEquals(PeerVerificationStatus.VERIFIED, verifier.activeSessionState.value.verificationStatus)
        assertNotEquals(originalFingerprint, storage.getAuthorizedDevice(peer.address)?.fingerprintHex)
    }

    @Test
    fun trustRevocation_invalidatesStorageAndActiveSessionAndRequiresReverification() {
        val localIdentity = DeviceIdentity.createEphemeralForTesting()
        val remoteIdentity = DeviceIdentity.createEphemeralForTesting()
        val storage = AuthorizedDeviceStorage(InMemoryAuthorizedDeviceStore(), testSigner())
        val verifier = PeerIdentityVerifier(localIdentity, storage)

        val peer = BluetoothDeviceModel(name = "Maya Phone", address = "FE:ED:FA:CE:00:02", isBonded = true)
        verifier.onPeerConnected(peer)
        verifier.onHandshakeCompleted(peer, remoteIdentity.encodedPublicKey)
        assertTrue(verifier.confirmSasVerification(peer))
        assertTrue(verifier.isPeerAuthorized.value)

        // Revoke while connected
        verifier.revokeTrust(peer.address)

        assertFalse(verifier.isPeerAuthorized.value)
        assertFalse(storage.isDeviceAuthorized(peer.address))
        assertNull(storage.getAuthorizedDevice(peer.address))
        assertTrue(storage.authorizedDevices.value.isEmpty())
        assertEquals(PeerVerificationStatus.PENDING_SAS, verifier.activeSessionState.value.verificationStatus)

        // Disconnecting and reconnecting requires fresh SAS confirmation
        verifier.onPeerDisconnected()
        verifier.onPeerConnected(peer)
        val reconnectStatus = verifier.onHandshakeCompleted(peer, remoteIdentity.encodedPublicKey)
        assertEquals(PeerVerificationStatus.PENDING_SAS, reconnectStatus)
        assertFalse(verifier.isPeerAuthorized.value)
    }

    @Test
    fun emptyVerifiedContactsState_returnsZeroCountsEvenWhenBondedPeersExist() {
        val storage = AuthorizedDeviceStorage(InMemoryAuthorizedDeviceStore(), testSigner())
        val bondedPeers = listOf(
            BluetoothDeviceModel(name = "Phone A", address = "00:11:22:33:44:55", isBonded = true),
            BluetoothDeviceModel(name = "Phone B", address = "00:11:22:33:44:66", isBonded = true)
        )

        val dashboard = buildSecurityDashboardSummary(
            verifiedDevices = storage.authorizedDevices.value,
            pairedDevices = bondedPeers,
            activeSession = ActiveSecureSessionState()
        )

        assertEquals(0, dashboard.totalVerifiedCount)
        assertEquals(0, dashboard.connectedVerifiedCount)
        assertEquals(0, dashboard.pendingVerificationCount)
        assertEquals(0, dashboard.disconnectedVerifiedCount)
        assertTrue(dashboard.verifiedContacts.isEmpty())
        assertFalse(dashboard.activeSession.isConnected)
    }

    @Test
    fun multipleVerifiedDevices_tracksOnlineOfflineAndIndependentIdentities() {
        var nowMs = 1_700_400_000_000L
        val localIdentity = DeviceIdentity.createEphemeralForTesting()
        val id1 = DeviceIdentity.createEphemeralForTesting()
        val id2 = DeviceIdentity.createEphemeralForTesting()
        val id3 = DeviceIdentity.createEphemeralForTesting()
        val storage = AuthorizedDeviceStorage(InMemoryAuthorizedDeviceStore(), testSigner()) { nowMs }
        val verifier = PeerIdentityVerifier(localIdentity, storage) { nowMs }

        val p1 = BluetoothDeviceModel(name = "Peer One", address = "AA:00:00:00:00:01", isBonded = true)
        val p2 = BluetoothDeviceModel(name = "Peer Two", address = "AA:00:00:00:00:02", isBonded = true)
        val p3 = BluetoothDeviceModel(name = "Peer Three", address = "AA:00:00:00:00:03", isBonded = true)

        // Verify all 3 devices independently
        listOf(p1 to id1, p2 to id2, p3 to id3).forEach { (peer, id) ->
            nowMs += 1_000L
            verifier.onPeerConnected(peer)
            verifier.onHandshakeCompleted(peer, id.encodedPublicKey)
            assertTrue(verifier.confirmSasVerification(peer))
            verifier.onPeerDisconnected()
        }

        // Reconnect only Peer Two
        nowMs += 10_000L
        verifier.onPeerConnected(p2)
        assertEquals(PeerVerificationStatus.VERIFIED, verifier.onHandshakeCompleted(p2, id2.encodedPublicKey))

        val dashboard = buildSecurityDashboardSummary(
            verifiedDevices = storage.authorizedDevices.value,
            pairedDevices = listOf(p1, p2, p3),
            activeSession = verifier.activeSessionState.value
        )

        assertEquals(3, dashboard.totalVerifiedCount)
        assertEquals(1, dashboard.connectedVerifiedCount)
        assertEquals(2, dashboard.disconnectedVerifiedCount)
        assertEquals(0, dashboard.pendingVerificationCount)
        assertEquals(1, dashboard.verifiedContacts.count { it.isOnline })
        assertEquals(p2.address, dashboard.verifiedContacts.first { it.isOnline }.address)
        assertEquals(3, dashboard.verifiedContacts.map { it.fingerprintHex }.toSet().size)
    }

    @Test
    fun bluetoothPairingAlone_neverGrantsAutomaticTrustOrBypassesEcdhSas() {
        val localIdentity = DeviceIdentity.createEphemeralForTesting()
        val storage = AuthorizedDeviceStorage(InMemoryAuthorizedDeviceStore(), testSigner())
        val verifier = PeerIdentityVerifier(localIdentity, storage)

        val bondedPeer = BluetoothDeviceModel(
            name = "Bonded Only Phone",
            address = "BB:CC:DD:EE:FF:01",
            isBonded = true
        )

        // Connecting a Bluetooth-bonded device without ECDH + SAS must NOT authorize it
        verifier.onPeerConnected(bondedPeer)
        assertFalse(verifier.isPeerAuthorized.value)
        assertFalse(storage.isDeviceAuthorized(bondedPeer.address))

        // Attempting to confirm SAS before ECDH key exchange completes must fail
        assertFalse(verifier.confirmSasVerification(bondedPeer))
        assertFalse(verifier.isPeerAuthorized.value)
        assertTrue(storage.authorizedDevices.value.isEmpty())

        // Attempting to save dummy MAC address bytes instead of a valid EC P-256 public key is rejected
        val savedDummy = storage.saveAuthorizedDevice(
            address = bondedPeer.address,
            name = bondedPeer.name,
            publicKeyBytes = bondedPeer.address.toByteArray(Charsets.UTF_8),
            isVerified = true,
            sasVerified = true
        )
        assertFalse(savedDummy)
        assertFalse(storage.isDeviceAuthorized(bondedPeer.address))

        // Attempting to save with sasVerified = false is rejected
        val validRemote = DeviceIdentity.createEphemeralForTesting()
        val savedWithoutSas = storage.saveAuthorizedDevice(
            address = bondedPeer.address,
            name = bondedPeer.name,
            publicKeyBytes = validRemote.encodedPublicKey,
            isVerified = true,
            sasVerified = false
        )
        assertFalse(savedWithoutSas)
        assertTrue(storage.authorizedDevices.value.isEmpty())
    }

    @Test
    fun tamperedOrCorruptedStorageRecord_isRejectedAndNeverReportedVerified() {
        val store = InMemoryAuthorizedDeviceStore()
        val signer = testSigner()
        val remoteIdentity = DeviceIdentity.createEphemeralForTesting()
        val storage1 = AuthorizedDeviceStorage(store, signer)

        val address = "CC:DD:EE:FF:00:11"
        assertTrue(
            storage1.saveAuthorizedDevice(
                address = address,
                name = "Trusted Device",
                publicKeyBytes = remoteIdentity.encodedPublicKey,
                isVerified = true,
                sasVerified = true
            )
        )

        // Tamper with stored JSON payload (modify name without updating HMAC)
        val key = "dev_$address"
        val originalJson = store.getString(key)!!
        store.putString(key, originalJson.replace("Trusted Device", "Spoofed Device"))

        // Reloading storage must detect HMAC mismatch and reject the tampered record
        val storage2 = AuthorizedDeviceStorage(store, signer)
        assertNull(storage2.getAuthorizedDevice(address))
        assertFalse(storage2.isDeviceAuthorized(address))
        assertTrue(storage2.authorizedDevices.value.isEmpty())

        // Corrupt JSON is also safely rejected
        val randomBytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
        store.putString("dev_99:88:77:66:55:44", "not-valid-json-${randomBytes.size}")
        val storage3 = AuthorizedDeviceStorage(store, signer)
        assertTrue(storage3.authorizedDevices.value.isEmpty())
    }
}
