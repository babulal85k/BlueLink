package com.bluelink.voice.pro.globaltrack

import android.content.Context
import com.bluelink.voice.pro.ProEntitlementVerifier
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.tasks.await
import java.util.Date
import java.util.UUID

/**
 * Caller identity verified on the backend. Never constructed from a client-side `isPro` boolean;
 * requires server-verified Firebase Auth token claims (`bluelinkPro == true` and
 * `proPackageId == "com.bluelink.voice.pro"`).
 */
data class VerifiedProAccount(
    val uid: String,
    val displayName: String,
    val proHandle: String,
    val hasServerProClaim: Boolean,
    val packageId: String
)

data class StoredEncryptedDevice(
    val deviceId: String,
    val ownerUid: String,
    val deviceName: String,
    val deviceModel: String,
    val encryptedBlob: EncryptedLocationBlob?,
    val batteryPercent: Int,
    val isCharging: Boolean,
    val isLive: Boolean,
    val isLostMode: Boolean,
    val lastSeenAtMs: Long
)

data class StoredEncryptedSharedLocation(
    val sharerUid: String,
    val displayName: String,
    val proHandle: String,
    val encryptedBlob: EncryptedLocationBlob,
    val keyEpoch: Int,
    val isLive: Boolean,
    val sharingPaused: Boolean,
    val batteryPercent: Int,
    val updatedAtMs: Long
)

data class StoredEncryptedHistoryEntry(
    val entryId: String,
    val ownerUid: String,
    val deviceId: String,
    val encryptedBlob: EncryptedLocationBlob,
    val recordedAtMs: Long
)

/**
 * Backend contract for BlueLink Pro Global Track.
 * Production uses [FirebaseGlobalTrackBackend]; unit tests exercise server authorization,
 * Free-app rejection, mutual grants, My Devices owner isolation, revocation, and account deletion
 * deterministically via an in-memory server-enforcing implementation.
 */
interface GlobalTrackBackendGateway {
    fun isConfigured(): Boolean
    suspend fun verifyCallerEntitlement(caller: VerifiedProAccount): Result<VerifiedProAccount>
    suspend fun upsertOwnDevice(caller: VerifiedProAccount, device: StoredEncryptedDevice): Result<Unit>
    suspend fun fetchOwnedDevices(caller: VerifiedProAccount, ownerUid: String): Result<List<StoredEncryptedDevice>>
    suspend fun setDeviceLostMode(caller: VerifiedProAccount, deviceId: String, lostMode: Boolean): Result<Unit>
    suspend fun sendInvite(caller: VerifiedProAccount, toUid: String): Result<GlobalTrackInvite>
    suspend fun fetchInvites(caller: VerifiedProAccount): Result<List<GlobalTrackInvite>>
    suspend fun acceptInvite(caller: VerifiedProAccount, inviteId: String, shareKeyBase64: String): Result<Unit>
    suspend fun declineInvite(caller: VerifiedProAccount, inviteId: String): Result<Unit>
    suspend fun revokeTrackingGrant(caller: VerifiedProAccount, peerUid: String): Result<Unit>
    suspend fun publishSharedLocation(caller: VerifiedProAccount, location: StoredEncryptedSharedLocation): Result<Unit>
    suspend fun fetchApprovedSharedLocations(caller: VerifiedProAccount): Result<List<StoredEncryptedSharedLocation>>
    suspend fun saveGeofence(caller: VerifiedProAccount, geofence: GlobalGeofence): Result<Unit>
    suspend fun deleteGeofence(caller: VerifiedProAccount, geofenceId: String): Result<Unit>
    suspend fun fetchGeofences(caller: VerifiedProAccount): Result<List<GlobalGeofence>>
    suspend fun appendLocationHistory(
        caller: VerifiedProAccount,
        historyEnabled: Boolean,
        entry: StoredEncryptedHistoryEntry
    ): Result<Unit>
    suspend fun fetchLocationHistory(caller: VerifiedProAccount): Result<List<StoredEncryptedHistoryEntry>>
    suspend fun deleteLocationHistory(caller: VerifiedProAccount, entryId: String? = null): Result<Unit>
    suspend fun deleteAllAccountAndLocationData(caller: VerifiedProAccount): Result<Unit>
}

/**
 * Production Firebase backend for BlueLink Pro (`com.bluelink.voice.pro`).
 * Compiled ONLY into the `pro` flavor; never referenced by BlueLink Free.
 */
class FirebaseGlobalTrackBackend(private val context: Context) : GlobalTrackBackendGateway {

    private var appCheckInstalled = false

    override fun isConfigured(): Boolean {
        return try {
            val apps = FirebaseApp.getApps(context)
            if (apps.isNotEmpty()) {
                ensureAppCheck()
                true
            } else {
                val initialized = FirebaseApp.initializeApp(context)
                if (initialized != null) {
                    ensureAppCheck()
                    true
                } else {
                    false
                }
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun ensureAppCheck() {
        if (appCheckInstalled) return
        try {
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                PlayIntegrityAppCheckProviderFactory.getInstance()
            )
            appCheckInstalled = true
        } catch (_: Exception) {
        }
    }

    private fun requireConfigured(): Result<Unit> {
        return if (isConfigured()) {
            Result.success(Unit)
        } else {
            Result.failure(
                IllegalStateException(
                    "Firebase project not configured for BlueLink Pro. Add app/src/pro/google-services.json to enable cloud Global Track."
                )
            )
        }
    }

    override suspend fun verifyCallerEntitlement(caller: VerifiedProAccount): Result<VerifiedProAccount> {
        requireConfigured().onFailure { return Result.failure(it) }
        return try {
            val user = FirebaseAuth.getInstance().currentUser
                ?: return Result.failure(SecurityException("Sign in with your BlueLink Pro account first."))
            val tokenResult = user.getIdToken(true).await()
            val claims = tokenResult.claims
            val isPro = claims["bluelinkPro"] == true &&
                claims["proPackageId"] == ProEntitlementVerifier.PRO_APPLICATION_ID
            if (!isPro) {
                return Result.failure(
                    SecurityException("Server Pro entitlement claim not verified for com.bluelink.voice.pro.")
                )
            }
            Result.success(
                caller.copy(
                    uid = user.uid,
                    hasServerProClaim = true,
                    packageId = ProEntitlementVerifier.PRO_APPLICATION_ID
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun upsertOwnDevice(
        caller: VerifiedProAccount,
        device: StoredEncryptedDevice
    ): Result<Unit> {
        requireConfigured().onFailure { return Result.failure(it) }
        return try {
            val now = Timestamp(Date(device.lastSeenAtMs))
            val data = hashMapOf(
                "deviceId" to device.deviceId,
                "ownerUid" to caller.uid,
                "deviceName" to device.deviceName.take(64),
                "deviceModel" to device.deviceModel.take(64),
                "encryptedLocationBlob" to (device.encryptedBlob?.ciphertextBase64 ?: ""),
                "locationIvBase64" to (device.encryptedBlob?.ivBase64 ?: ""),
                "isLostMode" to device.isLostMode,
                "batteryPercent" to device.batteryPercent.coerceIn(-1, 100),
                "isCharging" to device.isCharging,
                "isLive" to device.isLive,
                "lastSeenAt" to now,
                "updatedAt" to Timestamp.now()
            )
            FirebaseFirestore.getInstance()
                .collection("pro_users").document(caller.uid)
                .collection("devices").document(device.deviceId)
                .set(data)
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun fetchOwnedDevices(
        caller: VerifiedProAccount,
        ownerUid: String
    ): Result<List<StoredEncryptedDevice>> {
        if (caller.uid != ownerUid) {
            return Result.failure(SecurityException("My Devices access is strictly restricted to the authenticated owner."))
        }
        requireConfigured().onFailure { return Result.failure(it) }
        return try {
            val snap = FirebaseFirestore.getInstance()
                .collection("pro_users").document(ownerUid)
                .collection("devices")
                .get()
                .await()
            val devices = snap.documents.mapNotNull { doc ->
                val enc = doc.getString("encryptedLocationBlob").orEmpty()
                val iv = doc.getString("locationIvBase64").orEmpty()
                StoredEncryptedDevice(
                    deviceId = doc.getString("deviceId") ?: doc.id,
                    ownerUid = doc.getString("ownerUid") ?: ownerUid,
                    deviceName = doc.getString("deviceName") ?: "Device",
                    deviceModel = doc.getString("deviceModel") ?: "",
                    encryptedBlob = if (enc.isNotBlank() && iv.isNotBlank()) EncryptedLocationBlob(enc, iv) else null,
                    batteryPercent = (doc.getLong("batteryPercent") ?: -1L).toInt(),
                    isCharging = doc.getBoolean("isCharging") ?: false,
                    isLive = doc.getBoolean("isLive") ?: false,
                    isLostMode = doc.getBoolean("isLostMode") ?: false,
                    lastSeenAtMs = doc.getTimestamp("lastSeenAt")?.toDate()?.time ?: 0L
                )
            }
            Result.success(devices)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun setDeviceLostMode(
        caller: VerifiedProAccount,
        deviceId: String,
        lostMode: Boolean
    ): Result<Unit> {
        requireConfigured().onFailure { return Result.failure(it) }
        return try {
            FirebaseFunctions.getInstance()
                .getHttpsCallable("triggerLostDeviceAlert")
                .call(mapOf("deviceId" to deviceId, "enableLostMode" to lostMode))
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun sendInvite(caller: VerifiedProAccount, toUid: String): Result<GlobalTrackInvite> {
        requireConfigured().onFailure { return Result.failure(it) }
        return try {
            val id = "inv_${UUID.randomUUID().toString().take(12)}"
            val now = Timestamp.now()
            val data = hashMapOf(
                "inviteId" to id,
                "fromUid" to caller.uid,
                "fromDisplayName" to caller.displayName.take(60),
                "toUid" to toUid,
                "status" to "pending",
                "createdAt" to now,
                "updatedAt" to now
            )
            FirebaseFirestore.getInstance()
                .collection("pro_tracking_invites").document(id)
                .set(data)
                .await()
            Result.success(
                GlobalTrackInvite(id, caller.uid, caller.displayName, toUid, GlobalInviteStatus.PENDING, now.toDate().time)
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun fetchInvites(caller: VerifiedProAccount): Result<List<GlobalTrackInvite>> {
        requireConfigured().onFailure { return Result.failure(it) }
        return try {
            val snap = FirebaseFirestore.getInstance()
                .collection("pro_tracking_invites")
                .whereEqualTo("toUid", caller.uid)
                .whereEqualTo("status", "pending")
                .get()
                .await()
            val list = snap.documents.mapNotNull { doc ->
                GlobalTrackInvite(
                    inviteId = doc.getString("inviteId") ?: doc.id,
                    fromUid = doc.getString("fromUid") ?: return@mapNotNull null,
                    fromDisplayName = doc.getString("fromDisplayName") ?: "Pro User",
                    toUid = doc.getString("toUid") ?: caller.uid,
                    status = GlobalInviteStatus.PENDING,
                    createdAtMs = doc.getTimestamp("createdAt")?.toDate()?.time ?: 0L
                )
            }
            Result.success(list)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun acceptInvite(
        caller: VerifiedProAccount,
        inviteId: String,
        shareKeyBase64: String
    ): Result<Unit> {
        requireConfigured().onFailure { return Result.failure(it) }
        return try {
            FirebaseFunctions.getInstance()
                .getHttpsCallable("acceptGlobalTrackInvite")
                .call(
                    mapOf(
                        "inviteId" to inviteId,
                        "encryptedKeyForSender" to shareKeyBase64,
                        "encryptedKeyForRecipient" to shareKeyBase64
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun declineInvite(caller: VerifiedProAccount, inviteId: String): Result<Unit> {
        requireConfigured().onFailure { return Result.failure(it) }
        return try {
            FirebaseFirestore.getInstance()
                .collection("pro_tracking_invites").document(inviteId)
                .update(mapOf("status" to "declined", "updatedAt" to Timestamp.now()))
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun revokeTrackingGrant(caller: VerifiedProAccount, peerUid: String): Result<Unit> {
        requireConfigured().onFailure { return Result.failure(it) }
        return try {
            FirebaseFunctions.getInstance()
                .getHttpsCallable("revokeGlobalTrackGrant")
                .call(mapOf("peerUid" to peerUid))
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun publishSharedLocation(
        caller: VerifiedProAccount,
        location: StoredEncryptedSharedLocation
    ): Result<Unit> {
        requireConfigured().onFailure { return Result.failure(it) }
        return try {
            val data = hashMapOf(
                "sharerUid" to caller.uid,
                "encryptedLocationBlob" to location.encryptedBlob.ciphertextBase64,
                "locationIvBase64" to location.encryptedBlob.ivBase64,
                "keyEpoch" to location.keyEpoch,
                "isLive" to location.isLive,
                "sharingPaused" to location.sharingPaused,
                "batteryPercent" to location.batteryPercent.coerceIn(-1, 100),
                "updatedAt" to Timestamp(Date(location.updatedAtMs))
            )
            FirebaseFirestore.getInstance()
                .collection("pro_shared_locations").document(caller.uid)
                .set(data)
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun fetchApprovedSharedLocations(
        caller: VerifiedProAccount
    ): Result<List<StoredEncryptedSharedLocation>> {
        requireConfigured().onFailure { return Result.failure(it) }
        return try {
            val db = FirebaseFirestore.getInstance()
            val grants = db.collection("pro_tracking_grants")
                .whereEqualTo("viewerUid", caller.uid)
                .whereEqualTo("status", "active")
                .get()
                .await()
            val results = mutableListOf<StoredEncryptedSharedLocation>()
            for (g in grants.documents) {
                val sharerUid = g.getString("sharerUid") ?: continue
                val locDoc = db.collection("pro_shared_locations").document(sharerUid).get().await()
                if (!locDoc.exists()) continue
                val ct = locDoc.getString("encryptedLocationBlob") ?: continue
                val iv = locDoc.getString("locationIvBase64") ?: continue
                val dirDoc = db.collection("pro_public_directory").document(sharerUid).get().await()
                results.add(
                    StoredEncryptedSharedLocation(
                        sharerUid = sharerUid,
                        displayName = dirDoc.getString("displayName") ?: sharerUid,
                        proHandle = dirDoc.getString("proHandle") ?: "",
                        encryptedBlob = EncryptedLocationBlob(ct, iv),
                        keyEpoch = (locDoc.getLong("keyEpoch") ?: 1L).toInt(),
                        isLive = locDoc.getBoolean("isLive") ?: false,
                        sharingPaused = locDoc.getBoolean("sharingPaused") ?: false,
                        batteryPercent = (locDoc.getLong("batteryPercent") ?: -1L).toInt(),
                        updatedAtMs = locDoc.getTimestamp("updatedAt")?.toDate()?.time ?: 0L
                    )
                )
            }
            Result.success(results)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun saveGeofence(caller: VerifiedProAccount, geofence: GlobalGeofence): Result<Unit> {
        requireConfigured().onFailure { return Result.failure(it) }
        return try {
            val data = hashMapOf(
                "geofenceId" to geofence.geofenceId,
                "ownerUid" to caller.uid,
                "label" to geofence.label.take(64),
                "latitude" to geofence.latitude,
                "longitude" to geofence.longitude,
                "radiusMeters" to geofence.radiusMeters.toDouble(),
                "triggerOnEnter" to geofence.triggerOnEnter,
                "triggerOnExit" to geofence.triggerOnExit,
                "enabled" to geofence.enabled,
                "updatedAt" to Timestamp.now()
            )
            FirebaseFirestore.getInstance()
                .collection("pro_users").document(caller.uid)
                .collection("geofences").document(geofence.geofenceId)
                .set(data)
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun deleteGeofence(caller: VerifiedProAccount, geofenceId: String): Result<Unit> {
        requireConfigured().onFailure { return Result.failure(it) }
        return try {
            FirebaseFirestore.getInstance()
                .collection("pro_users").document(caller.uid)
                .collection("geofences").document(geofenceId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun fetchGeofences(caller: VerifiedProAccount): Result<List<GlobalGeofence>> {
        requireConfigured().onFailure { return Result.failure(it) }
        return try {
            val snap = FirebaseFirestore.getInstance()
                .collection("pro_users").document(caller.uid)
                .collection("geofences")
                .get()
                .await()
            val list = snap.documents.mapNotNull { d ->
                GlobalGeofence(
                    geofenceId = d.getString("geofenceId") ?: d.id,
                    ownerUid = caller.uid,
                    label = d.getString("label") ?: "Zone",
                    latitude = d.getDouble("latitude") ?: return@mapNotNull null,
                    longitude = d.getDouble("longitude") ?: return@mapNotNull null,
                    radiusMeters = (d.getDouble("radiusMeters") ?: 150.0).toFloat(),
                    triggerOnEnter = d.getBoolean("triggerOnEnter") ?: true,
                    triggerOnExit = d.getBoolean("triggerOnExit") ?: true,
                    enabled = d.getBoolean("enabled") ?: true
                )
            }
            Result.success(list)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun appendLocationHistory(
        caller: VerifiedProAccount,
        historyEnabled: Boolean,
        entry: StoredEncryptedHistoryEntry
    ): Result<Unit> {
        if (!historyEnabled) {
            return Result.failure(IllegalStateException("Location history is disabled by default until user opts in."))
        }
        requireConfigured().onFailure { return Result.failure(it) }
        return try {
            val data = hashMapOf(
                "entryId" to entry.entryId,
                "ownerUid" to caller.uid,
                "deviceId" to entry.deviceId,
                "encryptedLocationBlob" to entry.encryptedBlob.ciphertextBase64,
                "locationIvBase64" to entry.encryptedBlob.ivBase64,
                "recordedAt" to Timestamp(Date(entry.recordedAtMs))
            )
            FirebaseFirestore.getInstance()
                .collection("pro_users").document(caller.uid)
                .collection("location_history").document(entry.entryId)
                .set(data)
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun fetchLocationHistory(caller: VerifiedProAccount): Result<List<StoredEncryptedHistoryEntry>> {
        requireConfigured().onFailure { return Result.failure(it) }
        return try {
            val snap = FirebaseFirestore.getInstance()
                .collection("pro_users").document(caller.uid)
                .collection("location_history")
                .get()
                .await()
            val list = snap.documents.mapNotNull { d ->
                val ct = d.getString("encryptedLocationBlob") ?: return@mapNotNull null
                val iv = d.getString("locationIvBase64") ?: return@mapNotNull null
                StoredEncryptedHistoryEntry(
                    entryId = d.getString("entryId") ?: d.id,
                    ownerUid = caller.uid,
                    deviceId = d.getString("deviceId") ?: "",
                    encryptedBlob = EncryptedLocationBlob(ct, iv),
                    recordedAtMs = d.getTimestamp("recordedAt")?.toDate()?.time ?: 0L
                )
            }
            Result.success(list)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun deleteLocationHistory(caller: VerifiedProAccount, entryId: String?): Result<Unit> {
        requireConfigured().onFailure { return Result.failure(it) }
        return try {
            val col = FirebaseFirestore.getInstance()
                .collection("pro_users").document(caller.uid)
                .collection("location_history")
            if (entryId != null) {
                col.document(entryId).delete().await()
            } else {
                val snap = col.get().await()
                val batch = FirebaseFirestore.getInstance().batch()
                snap.documents.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun deleteAllAccountAndLocationData(caller: VerifiedProAccount): Result<Unit> {
        requireConfigured().onFailure { return Result.failure(it) }
        return try {
            FirebaseFunctions.getInstance()
                .getHttpsCallable("deleteGlobalTrackAccountData")
                .call()
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
