package com.bluelink.voice.pro

import com.bluelink.voice.bluetooth.ProtocolFraming
import com.bluelink.voice.bluetooth.ProtocolMessage
import com.bluelink.voice.common.Constants
import com.bluelink.voice.pro.find.CoordinateFormat
import com.bluelink.voice.pro.find.ProFindManager
import com.bluelink.voice.pro.find.ProximityTriggerType
import com.bluelink.voice.pro.find.SavedLocationCategory
import com.bluelink.voice.pro.group.GroupCommunicationManager
import com.bluelink.voice.pro.group.GroupMemberStatus
import com.bluelink.voice.pro.group.GroupVoiceAudioMixer
import com.bluelink.voice.pro.group.GroupVoiceMode
import com.bluelink.voice.pro.group.LinkQualityTier
import com.bluelink.voice.pro.group.MultiPeerTransport
import com.bluelink.voice.pro.preferences.NotificationProfile
import com.bluelink.voice.pro.preferences.ProAudioBitrate
import com.bluelink.voice.pro.preferences.ProCustomizationStore
import com.bluelink.voice.pro.preferences.ProThemePreset
import com.bluelink.voice.pro.security.MigrationValidationOutcome
import com.bluelink.voice.pro.security.SecurityAuditLog
import com.bluelink.voice.pro.security.SecurityEventType
import com.bluelink.voice.pro.security.TrustedIdentityBackupManager
import com.bluelink.voice.pro.wear.WearProSyncPayload
import com.bluelink.voice.pro.wear.WearTrustedShortcut
import com.bluelink.voice.security.AuthorizedDeviceStorage
import com.bluelink.voice.security.DeviceIdentity
import com.bluelink.voice.security.HmacRecordSigner
import com.bluelink.voice.security.InMemoryAuthorizedDeviceStore
import com.bluelink.voice.security.KeyExchange
import com.bluelink.voice.security.LocationPacketKind
import com.bluelink.voice.security.SecureLocationPacket
import com.bluelink.voice.security.SessionCipher
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.GeneralSecurityException
import java.util.concurrent.ConcurrentHashMap

class BlueLinkProTestSuite {

    private fun testSigner(seed: Byte = 0x55): HmacRecordSigner =
        HmacRecordSigner(ByteArray(32) { (it + seed.toInt()).toByte() })

    // =====================================================================
    // 1. Free <-> Pro Bluetooth & Encryption Interoperability
    // =====================================================================

    @Test
    fun freeAndProBluetoothCompatibility_preservesPrimaryUuidAndFraming() {
        // Primary 1-to-1 UUID must stay identical between Free and Pro; Pro group hub uses its own UUID
        assertEquals("fa87c0d0-afac-11de-8a39-0800200c9a66", Constants.BLUELINK_UUID.toString())
        assertNotEquals(Constants.BLUELINK_UUID, Constants.BLUELINK_PRO_GROUP_UUID)

        // Simulate a stream mixing Free 1-to-1 messages and Pro extension frames
        val out = ByteArrayOutputStream()
        val helloFree = ProtocolMessage.Hello("BlueLink Free Peer")
        val callReq = ProtocolMessage.CallRequest("Free Caller")
        val audio = ProtocolMessage.AudioFrame(42, byteArrayOf(1, 2, 3, 4))
        val proGroup = ProtocolMessage.ProGroupPacket(byteArrayOf(9, 8, 7, 6))
        val proWear = ProtocolMessage.ProWearSync(byteArrayOf(5, 4, 3, 2))
        val helloPro = ProtocolMessage.Hello("BlueLink Pro Peer")

        listOf(helloFree, callReq, audio, proGroup, proWear, helloPro).forEach {
            ProtocolFraming.writeMessage(out, it)
        }

        val input = ByteArrayInputStream(out.toByteArray())
        assertEquals(helloFree, ProtocolFraming.readMessage(input))
        assertEquals(callReq, ProtocolFraming.readMessage(input))
        assertEquals(audio, ProtocolFraming.readMessage(input))
        assertEquals(proGroup, ProtocolFraming.readMessage(input))
        assertEquals(proWear, ProtocolFraming.readMessage(input))
        assertEquals(helloPro, ProtocolFraming.readMessage(input))
        assertNull(ProtocolFraming.readMessage(input))

        // End-to-end ECDH P-256 + AES-256-GCM round-trip between Free peer and Pro peer
        val freeKx = KeyExchange(isInitiator = true)
        val proKx = KeyExchange(isInitiator = false)
        val freeCipher = SessionCipher(freeKx.completeKeyExchange(proKx.localPublicKeyBytes))
        val proCipher = SessionCipher(proKx.completeKeyExchange(freeKx.localPublicKeyBytes))
        try {
            val sid = 99887766L
            val env = SecureLocationPacket.encryptEnvelope(
                cipher = freeCipher,
                sessionId = sid,
                kind = LocationPacketKind.CHAT_TEXT,
                plaintext = "Hello from Free to Pro!".toByteArray(Charsets.UTF_8)
            )
            val dec = SecureLocationPacket.decryptEnvelope(
                cipher = proCipher,
                expectedSessionId = sid,
                expectedKind = LocationPacketKind.CHAT_TEXT,
                envelopeBytes = env
            )
            assertEquals("Hello from Free to Pro!", String(dec.payload, Charsets.UTF_8))
        } finally {
            freeCipher.close()
            proCipher.close()
        }
    }

    // =====================================================================
    // 2. Multi-Device Group Communication (3-Peer Star Piconet)
    // =====================================================================

    private class InMemoryMultiPeerMesh {
        private data class NodeCallbacks(
            val address: String,
            val displayName: String,
            val onConnected: (String, String, Boolean) -> Unit,
            val onMessage: (String, ProtocolMessage) -> Unit,
            val onDisconnected: (String, String) -> Unit
        )

        private val nodes = ConcurrentHashMap<String, NodeCallbacks>()
        private val links = ConcurrentHashMap<String, MutableSet<String>>()

        fun transportFor(selfAddress: String, selfName: String): MultiPeerTransport {
            val normSelf = selfAddress.trim().uppercase()
            return object : MultiPeerTransport {
                override fun startHostServer(
                    onPeerConnected: (String, String, Boolean) -> Unit,
                    onMessage: (String, ProtocolMessage) -> Unit,
                    onPeerDisconnected: (String, String) -> Unit
                ): Boolean {
                    nodes[normSelf] = NodeCallbacks(normSelf, selfName, onPeerConnected, onMessage, onPeerDisconnected)
                    return true
                }

                override fun stopHostServer() {
                    nodes.remove(normSelf)
                }

                override fun connectToPeer(
                    address: String,
                    displayName: String,
                    onPeerConnected: (String, String, Boolean) -> Unit,
                    onMessage: (String, ProtocolMessage) -> Unit,
                    onPeerDisconnected: (String, String) -> Unit
                ): Boolean {
                    val target = address.trim().uppercase()
                    nodes[normSelf] = NodeCallbacks(normSelf, selfName, onPeerConnected, onMessage, onPeerDisconnected)
                    val remote = nodes[target] ?: return false
                    links.computeIfAbsent(normSelf) { ConcurrentHashMap.newKeySet() }.add(target)
                    links.computeIfAbsent(target) { ConcurrentHashMap.newKeySet() }.add(normSelf)
                    remote.onConnected(normSelf, selfName, false)
                    onPeerConnected(target, remote.displayName, true)
                    return true
                }

                override fun sendToPeer(address: String, message: ProtocolMessage): Boolean {
                    val target = address.trim().uppercase()
                    if (links[normSelf]?.contains(target) != true) return false
                    val remote = nodes[target] ?: return false
                    // Round-trip through real binary wire framing
                    val bytes = message.serialize()
                    val decoded = ProtocolFraming.readMessage(ByteArrayInputStream(bytes)) ?: return false
                    remote.onMessage(normSelf, decoded)
                    return true
                }

                override fun disconnectPeer(address: String, reason: String) {
                    val target = address.trim().uppercase()
                    links[normSelf]?.remove(target)
                    links[target]?.remove(normSelf)
                    nodes[target]?.onDisconnected?.invoke(normSelf, reason)
                }

                override fun disconnectAll(reason: String) {
                    val peers = links[normSelf]?.toList().orEmpty()
                    peers.forEach { disconnectPeer(it, reason) }
                }

                override fun connectedPeerAddresses(): Set<String> = links[normSelf]?.toSet().orEmpty()
            }
        }
    }

    @Test
    fun multiPeerGroupCommunication_threeDevicesEncryptedMessagingVoiceRelayAndQuality() {
        var nowMs = 1_700_500_000_000L
        val mesh = InMemoryMultiPeerMesh()

        val hostAddr = "AA:00:00:00:00:01"
        val peerAAddr = "AA:00:00:00:00:02"
        val peerBAddr = "AA:00:00:00:00:03"

        val hostId = DeviceIdentity.createEphemeralForTesting()
        val peerAId = DeviceIdentity.createEphemeralForTesting()
        val peerBId = DeviceIdentity.createEphemeralForTesting()

        val hostStorage = AuthorizedDeviceStorage(InMemoryAuthorizedDeviceStore(), testSigner(1)) { nowMs }
        val peerAStorage = AuthorizedDeviceStorage(InMemoryAuthorizedDeviceStore(), testSigner(2)) { nowMs }
        val peerBStorage = AuthorizedDeviceStorage(InMemoryAuthorizedDeviceStore(), testSigner(3)) { nowMs }

        // Pre-verify Peer A on Host so we verify mixed verified/unverified member tracking too
        assertTrue(hostStorage.saveAuthorizedDevice(peerAAddr, "Peer A", peerAId.encodedPublicKey, isVerified = true))

        val host = GroupCommunicationManager({ hostAddr }, { "Host Phone" }, hostId, hostStorage, mesh.transportFor(hostAddr, "Host Phone")) { nowMs }
        val peerA = GroupCommunicationManager({ peerAAddr }, { "Peer A" }, peerAId, peerAStorage, mesh.transportFor(peerAAddr, "Peer A")) { nowMs }
        val peerB = GroupCommunicationManager({ peerBAddr }, { "Peer B" }, peerBId, peerBStorage, mesh.transportFor(peerBAddr, "Peer B")) { nowMs }

        // Host creates group and starts listening
        val created = host.createGroup("Expedition Alpha")
        assertEquals("Expedition Alpha", created.name)
        assertTrue(created.isLocalHost)

        // Both Peer A and Peer B connect to the Pro group host on dedicated RFCOMM channel
        assertTrue(peerA.connectToGroupHost(hostAddr, "Host Phone"))
        assertTrue(peerB.connectToGroupHost(hostAddr, "Host Phone"))

        // Both peers received group invitations after completing individual ECDH P-256 handshakes
        assertEquals(1, peerA.pendingInvitations.value.size)
        assertEquals(1, peerB.pendingInvitations.value.size)

        assertTrue(peerA.acceptInvitation(created.groupId))
        assertTrue(peerB.acceptInvitation(created.groupId))

        // Host and both members have synchronized 3-member roster
        val hostGroup = host.activeGroup.value!!
        assertEquals(3, hostGroup.connectedMemberCount)
        assertTrue(hostGroup.members.first { it.address == peerAAddr }.isIdentityVerified)
        assertFalse(hostGroup.members.first { it.address == peerBAddr }.isIdentityVerified)
        assertEquals(3, peerA.activeGroup.value!!.members.size)
        assertEquals(3, peerB.activeGroup.value!!.members.size)

        // Peer A sends an encrypted group message -> Host decrypts & relays to Peer B under Peer B's own AES-GCM key
        val sentMsg = peerA.sendGroupMessage("Reached Summit Ridge!")
        assertNotNull(sentMsg)
        assertEquals(1, host.messages.value.size)
        assertEquals("Reached Summit Ridge!", host.messages.value.single().text)
        assertEquals(1, peerB.messages.value.size)
        assertEquals("Reached Summit Ridge!", peerB.messages.value.single().text)
        assertEquals("Peer A", peerB.messages.value.single().senderName)

        // Group voice session & voice frame fan-out relay
        assertTrue(host.startGroupVoiceSession(GroupVoiceMode.PUSH_TO_TALK))
        assertTrue(peerA.activeGroup.value!!.isVoiceSessionActive)
        assertTrue(peerB.activeGroup.value!!.isVoiceSessionActive)

        val opusSample = byteArrayOf(0x11, 0x22, 0x33, 0x44, 0x55)
        val relayedToB = runBlocking {
            val deferred = async {
                withTimeout(5_000L) { peerB.incomingVoiceFrames.first() }
            }
            yield()
            val sentVoiceLinks = peerA.sendGroupVoiceFrame(opusSample)
            assertEquals(1, sentVoiceLinks)
            deferred.await()
        }
        assertEquals(peerAAddr, relayedToB.senderAddress)
        assertTrue(opusSample.contentEquals(relayedToB.opusFrame))

        // Multi-speaker PCM16 mixing saturates safely without wrap-around
        val mixed = GroupVoiceAudioMixer.mixPcm16(
            listOf(
                shortArrayOf(20_000, -25_000, 1_000),
                shortArrayOf(20_000, -20_000, 500)
            )
        )
        assertEquals(Short.MAX_VALUE, mixed[0])
        assertEquals(Short.MIN_VALUE, mixed[1])
        assertEquals(1_500.toShort(), mixed[2])

        // Connection quality probe measures RTT and classifies tier
        nowMs += 25L
        host.probeConnectionQuality()
        val peerAQuality = host.activeGroup.value!!.members.first { it.address == peerAAddr }.quality
        assertNotEquals(LinkQualityTier.DISCONNECTED, peerAQuality.tier)

        // Host removes Peer B -> roster updates to 2 members
        host.removeMember(peerBAddr)
        assertEquals(2, host.activeGroup.value!!.members.size)
        assertEquals(GroupMemberStatus.CONNECTED, host.activeGroup.value!!.members.first { it.address == peerAAddr }.status)
    }

    // =====================================================================
    // 3. Advanced Find Friends (Groups, Saved Locations, Proximity, Opt-In History)
    // =====================================================================

    @Test
    fun proFindFriends_groupsSavedLocationsProximityRulesAndOptInDeletableHistory() {
        var nowMs = 1_700_600_000_000L
        val store = InMemoryAuthorizedDeviceStore()
        val manager = ProFindManager(store) { nowMs }

        // Trusted Contact Group
        val group = manager.createContactGroup(
            name = "Hiking Team",
            memberAddresses = setOf("aa:bb:cc:dd:ee:01"),
            proximityRadiusMeters = 120f
        )
        manager.updateGroupMembership(group.id, "aa:bb:cc:dd:ee:02", isMember = true)
        assertEquals(2, manager.state.value.contactGroups.single().memberAddresses.size)

        // Saved Location + Distance/Bearing + Coordinate Formatting
        val camp = manager.saveLocation(
            label = "Base Camp",
            latitude = 37.7749,
            longitude = -122.4194,
            category = SavedLocationCategory.CAMP
        )
        val (distM, _) = camp.distanceAndBearingFrom(37.7759, -122.4194)
        assertTrue(distM in 100.0..125.0)
        manager.updateMapControls { it.copy(coordinateFormat = CoordinateFormat.DMS) }
        assertTrue(manager.formatCoordinates(37.7749, -122.4194).contains("N"))

        // Proximity Alert Rules with cooldown
        manager.addProximityRule("Near Camp", "AA:BB:CC:DD:EE:01", 100f, ProximityTriggerType.ON_APPROACH)
        manager.addProximityRule("Too Far", "AA:BB:CC:DD:EE:01", 300f, ProximityTriggerType.ON_SEPARATION)
        assertEquals(1, manager.evaluateProximityAlerts("AA:BB:CC:DD:EE:01", 45.0).size)
        // Within cooldown -> does not refire immediately
        assertEquals(0, manager.evaluateProximityAlerts("AA:BB:CC:DD:EE:01", 40.0).size)
        // After cooldown -> separation rule fires at 350m
        nowMs += 35_000L
        assertEquals(1, manager.evaluateProximityAlerts("AA:BB:CC:DD:EE:01", 350.0).size)

        // Opt-in local location history: blocked until explicit user consent
        assertFalse(manager.state.value.isHistoryConsentEnabled)
        assertFalse(manager.recordLocationBreadcrumb("AA:BB:CC:DD:EE:01", "Alex", 37.7749, -122.4194, 5f))
        assertTrue(manager.state.value.locationHistory.isEmpty())

        // Grant consent -> records locally and supports granular + full deletion
        manager.setHistoryConsentEnabled(true)
        assertTrue(manager.recordLocationBreadcrumb("AA:BB:CC:DD:EE:01", "Alex", 37.7749, -122.4194, 5f))
        assertTrue(manager.recordLocationBreadcrumb("AA:BB:CC:DD:EE:02", "Maya", 37.7750, -122.4195, 6f))
        assertEquals(2, manager.state.value.locationHistory.size)

        manager.deleteHistoryForSubject("AA:BB:CC:DD:EE:01")
        assertEquals(1, manager.state.value.locationHistory.size)

        manager.clearAllLocationHistory()
        assertTrue(manager.state.value.locationHistory.isEmpty())

        // Verify persistence after restart
        val reloaded = ProFindManager(store) { nowMs }
        assertEquals(1, reloaded.state.value.contactGroups.size)
        assertEquals(1, reloaded.state.value.savedLocations.size)
        assertEquals(CoordinateFormat.DMS, reloaded.state.value.mapControls.coordinateFormat)
    }

    // =====================================================================
    // 4. Encrypted Trust Backup, Safe Free->Pro Migration & Security Audit Log
    // =====================================================================

    @Test
    fun encryptedBackupAndSafeMigration_neverExportsSecretsAndNeverAutoTrustsWithoutKeyValidation() {
        val localProIdentity = DeviceIdentity.createEphemeralForTesting()
        val peerRealIdentity = DeviceIdentity.createEphemeralForTesting()
        val impostorIdentity = DeviceIdentity.createEphemeralForTesting()

        val freeStorage = AuthorizedDeviceStorage(InMemoryAuthorizedDeviceStore(), testSigner(10))
        val peerAddr = "DE:AD:BE:EF:11:22"
        assertTrue(
            freeStorage.saveAuthorizedDevice(
                address = peerAddr,
                name = "Trusted Friend",
                publicKeyBytes = peerRealIdentity.encodedPublicKey,
                isVerified = true,
                deviceModel = "Google Pixel 9 Pro"
            )
        )

        val backupManager = TrustedIdentityBackupManager(InMemoryAuthorizedDeviceStore())
        val passphrase = "StrongOfflinePassphrase#2026"
        val encryptedBundle = backupManager.exportEncryptedBackup(
            passphrase = passphrase,
            verifiedDevices = freeStorage.authorizedDevices.value,
            sourceEdition = "BlueLink Free"
        )

        assertTrue(encryptedBundle.startsWith(TrustedIdentityBackupManager.BUNDLE_PREFIX))
        // Ciphertext must not leak plaintext contact names or addresses
        assertFalse(encryptedBundle.contains("Trusted Friend"))
        assertFalse(encryptedBundle.contains(peerAddr))

        // Wrong passphrase must fail AES-GCM authentication
        var wrongPassFailed = false
        try {
            backupManager.importEncryptedBackupForValidation("WrongPassphrase123", encryptedBundle)
        } catch (_: GeneralSecurityException) {
            wrongPassFailed = true
        }
        assertTrue(wrongPassFailed)

        // Importing into a fresh BlueLink Pro installation stages record as pending — NEVER auto-trusted!
        val proStorage = AuthorizedDeviceStorage(InMemoryAuthorizedDeviceStore(), testSigner(20))
        val proBackupManager = TrustedIdentityBackupManager(InMemoryAuthorizedDeviceStore())
        val summary = proBackupManager.importEncryptedBackupForValidation(passphrase, encryptedBundle)

        assertEquals(1, summary.importedPendingContacts.size)
        assertEquals(0, summary.rejectedInvalidRecords)
        assertFalse(proStorage.isDeviceAuthorized(peerAddr))
        assertTrue(proStorage.authorizedDevices.value.isEmpty())

        // Impostor presenting a different EC P-256 key is BLOCKED
        val impostorOutcome = proBackupManager.validateAndPromoteMigratedIdentity(
            address = peerAddr,
            livePresentedPublicKey = impostorIdentity.encodedPublicKey,
            localIdentity = localProIdentity,
            authorizedStorage = proStorage
        )
        assertEquals(MigrationValidationOutcome.KEY_MISMATCH_BLOCKED, impostorOutcome)
        assertFalse(proStorage.isDeviceAuthorized(peerAddr))

        // Genuine peer presenting matching EC P-256 key is cryptographically validated & promoted
        val validOutcome = proBackupManager.validateAndPromoteMigratedIdentity(
            address = peerAddr,
            livePresentedPublicKey = peerRealIdentity.encodedPublicKey,
            localIdentity = localProIdentity,
            authorizedStorage = proStorage
        )
        assertEquals(MigrationValidationOutcome.MATCHED_AND_PROMOTED, validOutcome)
        assertTrue(proStorage.isDeviceAuthorized(peerAddr))
        assertTrue(proBackupManager.pendingMigrations.value.isEmpty())

        // Fingerprint comparator & audit log
        val cmpMatch = TrustedIdentityBackupManager.compareFingerprints("ABCD-1234-EF56", "abcd-1234-ef56")
        assertTrue(cmpMatch.isExactMatch)
        val cmpDiff = TrustedIdentityBackupManager.compareFingerprints("ABCD-1234-EF56", "ABCD-9999-EF56")
        assertFalse(cmpDiff.isExactMatch)
        assertFalse(cmpDiff.chunks[1].matches)

        val auditLog = SecurityAuditLog(InMemoryAuthorizedDeviceStore())
        auditLog.record(SecurityEventType.MIGRATION_VALIDATED, "Trusted Friend", peerAddr, "ABCD-1234")
        assertEquals(1, auditLog.events.value.size)
        assertEquals(SecurityEventType.MIGRATION_VALIDATED, auditLog.events.value.single().type)
    }

    // =====================================================================
    // 5. Wear OS Pro Encrypted Sync, Entitlement & Customization
    // =====================================================================

    @Test
    fun wearProSyncEntitlementAndCustomization_roundTripAndVerifyIntegrity() {
        val syncPayload = WearProSyncPayload(
            notificationProfile = NotificationProfile.STEALTH_VIBRATE,
            activeGroupName = "Summit Crew",
            activeGroupMemberCount = 3,
            verifiedContactCount = 5,
            pinnedShortcuts = listOf(
                WearTrustedShortcut("11:22:33:44:55:66", "Alex", isVerified = true, groupTag = "Family"),
                WearTrustedShortcut("66:55:44:33:22:11", "Priya", isVerified = true, groupTag = "Trail")
            ),
            syncedAtMs = 1_700_700_000_000L
        )
        val decoded = WearProSyncPayload.decode(syncPayload.encode())
        assertEquals(syncPayload, decoded)

        // Paid-app entitlement checks (not a spoofable boolean)
        val validPro = ProEntitlementVerifier.evaluatePure(
            compiledEdition = AppEdition.PRO,
            packageName = ProEntitlementVerifier.PRO_APPLICATION_ID,
            signingCertificateSha256 = "39:FE:77:3C",
            installerPackageName = ProEntitlementVerifier.PLAY_STORE_INSTALLER
        )
        assertTrue(validPro.isProEntitled)
        assertEquals(InstallerTrustSource.GOOGLE_PLAY_STORE, validPro.installerTrustSource)

        val tamperedPkg = ProEntitlementVerifier.evaluatePure(
            compiledEdition = AppEdition.PRO,
            packageName = ProEntitlementVerifier.FREE_APPLICATION_ID,
            signingCertificateSha256 = "39:FE:77:3C",
            installerPackageName = ProEntitlementVerifier.PLAY_STORE_INSTALLER
        )
        assertFalse(tamperedPkg.isProEntitled)

        val freeBuild = ProEntitlementVerifier.evaluatePure(
            compiledEdition = AppEdition.FREE,
            packageName = ProEntitlementVerifier.FREE_APPLICATION_ID,
            signingCertificateSha256 = "17:E3:D1:9C",
            installerPackageName = ProEntitlementVerifier.PLAY_STORE_INSTALLER
        )
        assertFalse(freeBuild.isProEntitled)

        // Pro Customization persistence
        val prefStore = InMemoryAuthorizedDeviceStore()
        val custom1 = ProCustomizationStore(prefStore)
        custom1.setThemePreset(ProThemePreset.OBSIDIAN_GOLD)
        custom1.setNotificationProfile(NotificationProfile.OUTDOOR_PRIORITY)
        custom1.setAudioBitrate(ProAudioBitrate.HD_PRO_32K)
        custom1.setAutoSpeakerphoneOnCall(true)
        custom1.setPinnedShortcut("11:22:33:44:55:66", true)

        val custom2 = ProCustomizationStore(prefStore)
        assertEquals(ProThemePreset.OBSIDIAN_GOLD, custom2.state.value.themePreset)
        assertEquals(NotificationProfile.OUTDOOR_PRIORITY, custom2.state.value.notificationProfile)
        assertEquals(ProAudioBitrate.HD_PRO_32K, custom2.state.value.audioBitrate)
        assertTrue(custom2.state.value.autoSpeakerphoneOnCall)
        assertTrue(custom2.state.value.pinnedShortcutAddresses.contains("11:22:33:44:55:66"))
    }
}
