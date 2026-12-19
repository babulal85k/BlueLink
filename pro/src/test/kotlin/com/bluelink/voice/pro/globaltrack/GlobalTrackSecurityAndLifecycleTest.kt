package com.bluelink.voice.pro.globaltrack

import com.bluelink.voice.pro.BlueLinkProUiHost
import com.bluelink.voice.pro.ProEntitlementVerifier
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class GlobalTrackSecurityAndLifecycleTest {

    /**
     * In-memory Global Track backend enforcing the exact same server-side authorization rules as
     * `backend/firebase/firestore.rules` and `backend/firebase/functions/index.js`.
     */
    private class AuthoritativeServerBackend(
        private val entitledUids: MutableSet<String>
    ) : GlobalTrackBackendGateway {

        private val devicesByOwner = ConcurrentHashMap<String, MutableMap<String, StoredEncryptedDevice>>()
        private val invites = ConcurrentHashMap<String, GlobalTrackInvite>()
        private val activeGrants = ConcurrentHashMap<String, Boolean>() // "${sharerUid}_${viewerUid}"
        private val sharedLocations = ConcurrentHashMap<String, StoredEncryptedSharedLocation>()
        private val geofencesByOwner = ConcurrentHashMap<String, MutableMap<String, GlobalGeofence>>()
        private val historyByOwner = ConcurrentHashMap<String, MutableList<StoredEncryptedHistoryEntry>>()

        override fun isConfigured(): Boolean = true

        private fun requireEntitledPro(caller: VerifiedProAccount): Result<Unit> {
            val authorized = caller.hasServerProClaim &&
                caller.packageId == ProEntitlementVerifier.PRO_APPLICATION_ID &&
                entitledUids.contains(caller.uid)
            return if (authorized) {
                Result.success(Unit)
            } else {
                Result.failure(
                    SecurityException("Forbidden: server Pro entitlement required (Free installations rejected)")
                )
            }
        }

        override suspend fun verifyCallerEntitlement(caller: VerifiedProAccount): Result<VerifiedProAccount> {
            return requireEntitledPro(caller).map { caller }
        }

        override suspend fun upsertOwnDevice(
            caller: VerifiedProAccount,
            device: StoredEncryptedDevice
        ): Result<Unit> {
            requireEntitledPro(caller).onFailure { return Result.failure(it) }
            if (device.ownerUid != caller.uid) {
                return Result.failure(SecurityException("Owner mismatch on My Devices write"))
            }
            devicesByOwner.computeIfAbsent(caller.uid) { ConcurrentHashMap() }[device.deviceId] = device
            return Result.success(Unit)
        }

        override suspend fun fetchOwnedDevices(
            caller: VerifiedProAccount,
            ownerUid: String
        ): Result<List<StoredEncryptedDevice>> {
            requireEntitledPro(caller).onFailure { return Result.failure(it) }
            if (caller.uid != ownerUid) {
                return Result.failure(SecurityException("My Devices read strictly restricted to owner"))
            }
            return Result.success(devicesByOwner[ownerUid]?.values?.toList().orEmpty())
        }

        override suspend fun setDeviceLostMode(
            caller: VerifiedProAccount,
            deviceId: String,
            lostMode: Boolean
        ): Result<Unit> {
            requireEntitledPro(caller).onFailure { return Result.failure(it) }
            val own = devicesByOwner[caller.uid] ?: return Result.failure(NoSuchElementException("Device not found"))
            val existing = own[deviceId] ?: return Result.failure(NoSuchElementException("Device not found"))
            own[deviceId] = existing.copy(isLostMode = lostMode)
            return Result.success(Unit)
        }

        override suspend fun sendInvite(caller: VerifiedProAccount, toUid: String): Result<GlobalTrackInvite> {
            requireEntitledPro(caller).onFailure { return Result.failure(it) }
            if (!entitledUids.contains(toUid)) {
                return Result.failure(SecurityException("Target user is not an entitled BlueLink Pro account"))
            }
            val inv = GlobalTrackInvite(
                inviteId = "inv_${UUID.randomUUID().toString().take(8)}",
                fromUid = caller.uid,
                fromDisplayName = caller.displayName,
                toUid = toUid,
                status = GlobalInviteStatus.PENDING,
                createdAtMs = System.currentTimeMillis()
            )
            invites[inv.inviteId] = inv
            return Result.success(inv)
        }

        override suspend fun fetchInvites(caller: VerifiedProAccount): Result<List<GlobalTrackInvite>> {
            requireEntitledPro(caller).onFailure { return Result.failure(it) }
            return Result.success(
                invites.values.filter { it.toUid == caller.uid && it.status == GlobalInviteStatus.PENDING }
            )
        }

        override suspend fun acceptInvite(
            caller: VerifiedProAccount,
            inviteId: String,
            shareKeyBase64: String
        ): Result<Unit> {
            requireEntitledPro(caller).onFailure { return Result.failure(it) }
            val inv = invites[inviteId] ?: return Result.failure(NoSuchElementException("Invite not found"))
            if (inv.toUid != caller.uid || inv.status != GlobalInviteStatus.PENDING) {
                return Result.failure(SecurityException("Only invited Pro recipient can accept pending invite"))
            }
            if (!entitledUids.contains(inv.fromUid)) {
                return Result.failure(SecurityException("Sender does not hold Pro entitlement"))
            }
            invites[inviteId] = inv.copy(status = GlobalInviteStatus.ACCEPTED)
            activeGrants["${inv.fromUid}_${inv.toUid}"] = true
            activeGrants["${inv.toUid}_${inv.fromUid}"] = true
            return Result.success(Unit)
        }

        override suspend fun declineInvite(caller: VerifiedProAccount, inviteId: String): Result<Unit> {
            requireEntitledPro(caller).onFailure { return Result.failure(it) }
            val inv = invites[inviteId] ?: return Result.failure(NoSuchElementException("Invite not found"))
            if (inv.toUid != caller.uid) return Result.failure(SecurityException("Forbidden"))
            invites[inviteId] = inv.copy(status = GlobalInviteStatus.DECLINED)
            return Result.success(Unit)
        }

        override suspend fun revokeTrackingGrant(caller: VerifiedProAccount, peerUid: String): Result<Unit> {
            requireEntitledPro(caller).onFailure { return Result.failure(it) }
            activeGrants.remove("${caller.uid}_$peerUid")
            activeGrants.remove("${peerUid}_${caller.uid}")
            return Result.success(Unit)
        }

        override suspend fun publishSharedLocation(
            caller: VerifiedProAccount,
            location: StoredEncryptedSharedLocation
        ): Result<Unit> {
            requireEntitledPro(caller).onFailure { return Result.failure(it) }
            sharedLocations[caller.uid] = location
            return Result.success(Unit)
        }

        override suspend fun fetchApprovedSharedLocations(
            caller: VerifiedProAccount
        ): Result<List<StoredEncryptedSharedLocation>> {
            requireEntitledPro(caller).onFailure { return Result.failure(it) }
            val visible = sharedLocations.values.filter { loc ->
                activeGrants["${loc.sharerUid}_${caller.uid}"] == true
            }
            return Result.success(visible)
        }

        override suspend fun saveGeofence(caller: VerifiedProAccount, geofence: GlobalGeofence): Result<Unit> {
            requireEntitledPro(caller).onFailure { return Result.failure(it) }
            geofencesByOwner.computeIfAbsent(caller.uid) { ConcurrentHashMap() }[geofence.geofenceId] = geofence
            return Result.success(Unit)
        }

        override suspend fun deleteGeofence(caller: VerifiedProAccount, geofenceId: String): Result<Unit> {
            requireEntitledPro(caller).onFailure { return Result.failure(it) }
            geofencesByOwner[caller.uid]?.remove(geofenceId)
            return Result.success(Unit)
        }

        override suspend fun fetchGeofences(caller: VerifiedProAccount): Result<List<GlobalGeofence>> {
            requireEntitledPro(caller).onFailure { return Result.failure(it) }
            return Result.success(geofencesByOwner[caller.uid]?.values?.toList().orEmpty())
        }

        override suspend fun appendLocationHistory(
            caller: VerifiedProAccount,
            historyEnabled: Boolean,
            entry: StoredEncryptedHistoryEntry
        ): Result<Unit> {
            requireEntitledPro(caller).onFailure { return Result.failure(it) }
            if (!historyEnabled) {
                return Result.failure(SecurityException("Location history is disabled"))
            }
            historyByOwner.computeIfAbsent(caller.uid) { mutableListOf() }.add(entry)
            return Result.success(Unit)
        }

        override suspend fun fetchLocationHistory(
            caller: VerifiedProAccount
        ): Result<List<StoredEncryptedHistoryEntry>> {
            requireEntitledPro(caller).onFailure { return Result.failure(it) }
            return Result.success(historyByOwner[caller.uid]?.toList().orEmpty())
        }

        override suspend fun deleteLocationHistory(caller: VerifiedProAccount, entryId: String?): Result<Unit> {
            requireEntitledPro(caller).onFailure { return Result.failure(it) }
            val list = historyByOwner[caller.uid] ?: return Result.success(Unit)
            if (entryId == null) list.clear() else list.removeAll { it.entryId == entryId }
            return Result.success(Unit)
        }

        override suspend fun deleteAllAccountAndLocationData(caller: VerifiedProAccount): Result<Unit> {
            requireEntitledPro(caller).onFailure { return Result.failure(it) }
            devicesByOwner.remove(caller.uid)
            sharedLocations.remove(caller.uid)
            geofencesByOwner.remove(caller.uid)
            historyByOwner.remove(caller.uid)
            activeGrants.keys.removeIf { it.startsWith("${caller.uid}_") || it.endsWith("_${caller.uid}") }
            invites.entries.removeIf { it.value.fromUid == caller.uid || it.value.toUid == caller.uid }
            return Result.success(Unit)
        }

        fun storedRawSharedCiphertext(sharerUid: String): String? =
            sharedLocations[sharerUid]?.encryptedBlob?.ciphertextBase64
    }

    @Test
    fun proEntitlementAndBackendAuthorization_rejectsFreeInstallationsAndUnentitledCallers() = runBlocking {
        assertTrue(BlueLinkProUiHost.isProEdition)

        val server = AuthoritativeServerBackend(mutableSetOf("pro_alice"))
        val freeCaller = VerifiedProAccount(
            uid = "free_bob",
            displayName = "Free Bob",
            proHandle = "bob",
            hasServerProClaim = false,
            packageId = ProEntitlementVerifier.FREE_APPLICATION_ID
        )
        val spoofedClientFlagCaller = VerifiedProAccount(
            uid = "free_bob",
            displayName = "Spoofed Bob",
            proHandle = "bob",
            hasServerProClaim = true, // Client-side spoofed claim NOT granted on server
            packageId = ProEntitlementVerifier.PRO_APPLICATION_ID
        )

        val controller = GlobalTrackController(server)
        assertTrue(controller.authenticateAndVerifyPro(freeCaller).isFailure)
        assertEquals(GlobalTrackEntitlementState.DENIED_UNENTITLED, controller.uiState.value.entitlementState)

        assertTrue(controller.authenticateAndVerifyPro(spoofedClientFlagCaller).isFailure)
        assertTrue(server.sendInvite(freeCaller, "pro_alice").isFailure)

        // Even an entitled Pro user cannot invite a Free user into Global Track
        val alice = VerifiedProAccount("pro_alice", "Alice Pro", "alice", true, ProEntitlementVerifier.PRO_APPLICATION_ID)
        assertTrue(server.sendInvite(alice, "free_bob").isFailure)
    }

    @Test
    fun proToProSharing_encryptedLocationsInstantRevocationAndOwnerOnlyMyDevices() = runBlocking {
        var nowMs = 1_700_800_000_000L
        val server = AuthoritativeServerBackend(mutableSetOf("pro_alice", "pro_bob"))
        val alice = VerifiedProAccount("pro_alice", "Alice Pro", "alice", true, ProEntitlementVerifier.PRO_APPLICATION_ID)
        val bob = VerifiedProAccount("pro_bob", "Bob Pro", "bob", true, ProEntitlementVerifier.PRO_APPLICATION_ID)

        val aliceKey = GlobalLocationCrypto.generateKey()
        val aliceCtrl = GlobalTrackController(server, ownLocationKey = aliceKey) { nowMs }
        val bobCtrl = GlobalTrackController(server) { nowMs }

        assertTrue(aliceCtrl.authenticateAndVerifyPro(alice).isSuccess)
        assertTrue(bobCtrl.authenticateAndVerifyPro(bob).isSuccess)

        // Pro-to-Pro mutual invitation & acceptance
        val invite = aliceCtrl.sendProTrackingInvite("pro_bob").getOrThrow()
        bobCtrl.refreshAll()
        assertEquals(1, bobCtrl.uiState.value.pendingInvites.size)
        assertTrue(bobCtrl.acceptProTrackingInvite(invite.inviteId).isSuccess)
        bobCtrl.registerPeerShareKey("pro_alice", aliceKey)

        // Alice enables sharing (location history stays OFF by default!)
        assertFalse(aliceCtrl.uiState.value.isLocationHistoryEnabled)
        aliceCtrl.setSharingEnabled(true)
        assertTrue(
            aliceCtrl.publishOwnLocation(
                deviceId = "pixel_9_alice",
                deviceName = "Alice Pixel",
                deviceModel = "Google Pixel 9",
                latitude = 37.7749,
                longitude = -122.4194,
                accuracyMeters = 6f,
                speedMps = 2.5f,
                batteryPercent = 82,
                isCharging = false
            ).isSuccess
        )

        // Verify cloud blob is AES-256-GCM encrypted (plaintext coordinates not stored)
        val rawCiphertext = server.storedRawSharedCiphertext("pro_alice")
        assertNotNull(rawCiphertext)
        assertFalse(rawCiphertext!!.contains("37.7749"))
        assertFalse(rawCiphertext.contains("-122.4194"))
        assertEquals(AdaptiveUpdateProfile.MOVING_BALANCED, aliceCtrl.uiState.value.activeUpdateProfile)
        assertTrue(aliceCtrl.uiState.value.locationHistory.isEmpty())

        // Bob sees Alice LIVE with decrypted coordinates
        bobCtrl.refreshAll()
        val trackedAlice = bobCtrl.uiState.value.trackedPeople.single()
        assertEquals(LocationFreshness.LIVE, trackedAlice.freshness)
        assertEquals(37.7749, trackedAlice.latitude!!, 0.0001)
        assertEquals(-122.4194, trackedAlice.longitude!!, 0.0001)

        // Owner-only My Devices: Alice reads her own device; Bob is strictly denied
        assertEquals(1, aliceCtrl.uiState.value.myDevices.size)
        assertTrue(server.fetchOwnedDevices(bob, "pro_alice").isFailure)

        // Lost Mode switches adaptive profile to urgent 10s
        assertTrue(aliceCtrl.toggleLostMode("pixel_9_alice", true).isSuccess)
        assertTrue(aliceCtrl.uiState.value.myDevices.single().isLostMode)
        assertEquals(
            AdaptiveUpdateProfile.LOST_MODE_URGENT,
            AdaptiveLocationScheduler.selectProfile(isLostMode = true, batteryPercent = 50, speedMps = 0f)
        )

        // Stale / Last-Known handling as time advances without fresh updates
        nowMs += 5 * 60_000L // 5 min -> LAST_KNOWN
        bobCtrl.refreshAll()
        assertEquals(LocationFreshness.LAST_KNOWN, bobCtrl.uiState.value.trackedPeople.single().freshness)

        nowMs += 20 * 60_000L // 25 min -> STALE
        bobCtrl.refreshAll()
        assertEquals(LocationFreshness.STALE, bobCtrl.uiState.value.trackedPeople.single().freshness)

        // Instant revocation removes Bob's access immediately
        assertTrue(aliceCtrl.revokePersonAccess("pro_bob").isSuccess)
        bobCtrl.refreshAll()
        assertTrue(bobCtrl.uiState.value.trackedPeople.isEmpty())
    }

    @Test
    fun geofencingOptInHistoryAndFullAccountDeletion_workEndToEnd() = runBlocking {
        var nowMs = 1_700_900_000_000L
        val server = AuthoritativeServerBackend(mutableSetOf("pro_carol"))
        val carol = VerifiedProAccount("pro_carol", "Carol Pro", "carol", true, ProEntitlementVerifier.PRO_APPLICATION_ID)
        val ctrl = GlobalTrackController(server) { nowMs }
        assertTrue(ctrl.authenticateAndVerifyPro(carol).isSuccess)

        // Create geofence at (37.7749, -122.4194) radius 200m
        assertTrue(ctrl.addGeofence("Home", 37.7749, -122.4194, 200f).isSuccess)

        // Opt-in to encrypted location history
        ctrl.setLocationHistoryEnabled(true)

        // Start outside geofence -> enter -> exit
        assertTrue(ctrl.publishOwnLocation("dev1", "Carol Phone", "Pixel", 37.7800, -122.4194, 5f, 1.5f, 90, false).isSuccess)
        nowMs += 30_000L
        assertTrue(ctrl.publishOwnLocation("dev1", "Carol Phone", "Pixel", 37.7749, -122.4194, 5f, 1.5f, 89, false).isSuccess)
        assertTrue(ctrl.uiState.value.alerts.any { it.type == GlobalAlertType.GEOFENCE_ENTER })

        nowMs += 30_000L
        assertTrue(ctrl.publishOwnLocation("dev1", "Carol Phone", "Pixel", 37.7850, -122.4194, 5f, 1.5f, 88, false).isSuccess)
        assertTrue(ctrl.uiState.value.alerts.any { it.type == GlobalAlertType.GEOFENCE_EXIT })
        assertEquals(3, ctrl.uiState.value.locationHistory.size)

        // Delete all history
        assertTrue(ctrl.deleteHistory(null).isSuccess)
        assertTrue(ctrl.uiState.value.locationHistory.isEmpty())

        // Delete entire account & cloud location data
        assertTrue(ctrl.deleteAllCloudAccountAndLocationData().isSuccess)
        assertEquals(GlobalTrackEntitlementState.SIGNED_OUT, ctrl.uiState.value.entitlementState)
        assertTrue(server.fetchOwnedDevices(carol, "pro_carol").getOrThrow().isEmpty())
        assertTrue(server.fetchGeofences(carol).getOrThrow().isEmpty())
    }
}
