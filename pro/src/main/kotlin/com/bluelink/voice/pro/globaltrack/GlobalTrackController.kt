package com.bluelink.voice.pro.globaltrack

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * BlueLink Pro-only Global Track coordinator.
 *
 * Enforces:
 * - Server-verified Pro entitlement before any cloud tracking operation.
 * - Location history strictly OFF by default until explicit user opt-in.
 * - Balanced adaptive update intervals.
 * - AES-256-GCM encryption for all cloud-stored coordinates.
 * - Mutually approved Pro-to-Pro People Tracking with instant revocation.
 * - Strictly owner-only My Devices & Lost Mode last-known location.
 * - Geofencing enter/exit alerts.
 * - Complete account & cloud location erasure.
 */
class GlobalTrackController(
    private val backend: GlobalTrackBackendGateway,
    private val ownLocationKey: ByteArray = GlobalLocationCrypto.generateKey(),
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val _uiState = MutableStateFlow(
        GlobalTrackUiState(
            entitlementState = if (backend.isConfigured()) {
                GlobalTrackEntitlementState.SIGNED_OUT
            } else {
                GlobalTrackEntitlementState.FIREBASE_NOT_CONFIGURED
            }
        )
    )
    val uiState: StateFlow<GlobalTrackUiState> = _uiState.asStateFlow()

    private var activeAccount: VerifiedProAccount? = null
    private val peerShareKeys = ConcurrentHashMap<String, ByteArray>()
    private val geofenceInsideState = ConcurrentHashMap<String, Boolean>()

    fun registerPeerShareKey(peerUid: String, keyBytes: ByteArray) {
        peerShareKeys[peerUid] = keyBytes.copyOf()
    }

    suspend fun authenticateAndVerifyPro(candidate: VerifiedProAccount): Result<VerifiedProAccount> {
        _uiState.update { it.copy(entitlementState = GlobalTrackEntitlementState.VERIFYING_ENTITLEMENT) }
        val result = backend.verifyCallerEntitlement(candidate)
        return result.fold(
            onSuccess = { verified ->
                activeAccount = verified
                _uiState.update {
                    it.copy(
                        entitlementState = GlobalTrackEntitlementState.ENTITLED_PRO,
                        currentUid = verified.uid,
                        currentDisplayName = verified.displayName,
                        currentProHandle = verified.proHandle,
                        statusBanner = "BlueLink Pro Global Track verified"
                    )
                }
                refreshAll()
                Result.success(verified)
            },
            onFailure = { err ->
                activeAccount = null
                val nextState = if (!backend.isConfigured()) {
                    GlobalTrackEntitlementState.FIREBASE_NOT_CONFIGURED
                } else {
                    GlobalTrackEntitlementState.DENIED_UNENTITLED
                }
                _uiState.update {
                    it.copy(
                        entitlementState = nextState,
                        currentUid = null,
                        statusBanner = err.message ?: "BlueLink Pro entitlement denied"
                    )
                }
                Result.failure(err)
            }
        )
    }

    fun setSharingEnabled(enabled: Boolean) {
        _uiState.update {
            it.copy(
                isSharingEnabled = enabled,
                statusBanner = if (enabled) "Global location sharing active (encrypted)" else "Global location sharing paused"
            )
        }
    }

    fun setLocationHistoryEnabled(enabled: Boolean) {
        _uiState.update {
            it.copy(
                isLocationHistoryEnabled = enabled,
                statusBanner = if (enabled) {
                    "Encrypted location history enabled (you can delete anytime)"
                } else {
                    "Location history OFF"
                }
            )
        }
    }

    suspend fun publishOwnLocation(
        deviceId: String,
        deviceName: String,
        deviceModel: String,
        latitude: Double,
        longitude: Double,
        accuracyMeters: Float,
        speedMps: Float?,
        batteryPercent: Int,
        isCharging: Boolean,
        isLostMode: Boolean = false
    ): Result<Unit> {
        val account = activeAccount ?: return Result.failure(SecurityException("Not signed in to an entitled Pro account"))
        val now = clock()
        val profile = AdaptiveLocationScheduler.selectProfile(isLostMode, batteryPercent, speedMps)
        val point = DecryptedGeoPoint(latitude, longitude, accuracyMeters, speedMps, now)

        // 1. Always update My Devices (encrypted, owner-only)
        val deviceBlob = GlobalLocationCrypto.encrypt(point, ownLocationKey, "${account.uid}|device|$deviceId")
        val deviceResult = backend.upsertOwnDevice(
            account,
            StoredEncryptedDevice(
                deviceId = deviceId,
                ownerUid = account.uid,
                deviceName = deviceName,
                deviceModel = deviceModel,
                encryptedBlob = deviceBlob,
                batteryPercent = batteryPercent,
                isCharging = isCharging,
                isLive = true,
                isLostMode = isLostMode,
                lastSeenAtMs = now
            )
        )
        if (deviceResult.isFailure) return deviceResult

        // 2. Publish People Tracking shared location only if user enabled sharing
        if (_uiState.value.isSharingEnabled) {
            val sharedBlob = GlobalLocationCrypto.encrypt(point, ownLocationKey, "${account.uid}|shared|1")
            backend.publishSharedLocation(
                account,
                StoredEncryptedSharedLocation(
                    sharerUid = account.uid,
                    displayName = account.displayName,
                    proHandle = account.proHandle,
                    encryptedBlob = sharedBlob,
                    keyEpoch = 1,
                    isLive = true,
                    sharingPaused = false,
                    batteryPercent = batteryPercent,
                    updatedAtMs = now
                )
            )
        }

        // 3. Append encrypted location history ONLY if user explicitly opted in (OFF by default)
        if (_uiState.value.isLocationHistoryEnabled) {
            val entryId = "hist_${UUID.randomUUID().toString().take(10)}"
            val histBlob = GlobalLocationCrypto.encrypt(point, ownLocationKey, "${account.uid}|history|$entryId")
            backend.appendLocationHistory(
                account,
                historyEnabled = true,
                entry = StoredEncryptedHistoryEntry(entryId, account.uid, deviceId, histBlob, now)
            )
        }

        // 4. Evaluate Geofences for enter/exit alerts
        evaluateGeofences(deviceName, latitude, longitude, now)

        _uiState.update { it.copy(activeUpdateProfile = profile, lastCloudSyncMs = now) }
        refreshAll()
        return Result.success(Unit)
    }

    suspend fun toggleLostMode(deviceId: String, enableLostMode: Boolean): Result<Unit> {
        val account = activeAccount ?: return Result.failure(SecurityException("Pro account required"))
        val res = backend.setDeviceLostMode(account, deviceId, enableLostMode)
        if (res.isSuccess) {
            if (enableLostMode) {
                recordAlert(
                    GlobalAlertType.LOST_DEVICE,
                    "Lost Mode Activated",
                    "High-priority last-known location tracking enabled for device $deviceId."
                )
            }
            refreshAll()
        }
        return res
    }

    suspend fun sendProTrackingInvite(targetProUid: String): Result<GlobalTrackInvite> {
        val account = activeAccount ?: return Result.failure(SecurityException("Pro account required"))
        val res = backend.sendInvite(account, targetProUid)
        if (res.isSuccess) {
            _uiState.update { it.copy(statusBanner = "Global Track invite sent to Pro user $targetProUid") }
        }
        return res
    }

    suspend fun acceptProTrackingInvite(inviteId: String): Result<Unit> {
        val account = activeAccount ?: return Result.failure(SecurityException("Pro account required"))
        val encodedKey = Base64.getEncoder().encodeToString(ownLocationKey)
        val res = backend.acceptInvite(account, inviteId, encodedKey)
        if (res.isSuccess) {
            refreshAll()
        }
        return res
    }

    suspend fun revokePersonAccess(peerUid: String): Result<Unit> {
        val account = activeAccount ?: return Result.failure(SecurityException("Pro account required"))
        val res = backend.revokeTrackingGrant(account, peerUid)
        if (res.isSuccess) {
            peerShareKeys.remove(peerUid)
            recordAlert(
                GlobalAlertType.SHARING_REVOKED,
                "Location Access Revoked",
                "Revoked Global Track access with $peerUid."
            )
            refreshAll()
        }
        return res
    }

    suspend fun addGeofence(
        label: String,
        latitude: Double,
        longitude: Double,
        radiusMeters: Float,
        triggerOnEnter: Boolean = true,
        triggerOnExit: Boolean = true
    ): Result<GlobalGeofence> {
        val account = activeAccount ?: return Result.failure(SecurityException("Pro account required"))
        val fence = GlobalGeofence(
            geofenceId = "gf_${UUID.randomUUID().toString().take(8)}",
            ownerUid = account.uid,
            label = label.trim().ifBlank { "Safe Zone" },
            latitude = latitude,
            longitude = longitude,
            radiusMeters = radiusMeters.coerceIn(25f, 50_000f),
            triggerOnEnter = triggerOnEnter,
            triggerOnExit = triggerOnExit,
            enabled = true
        )
        val res = backend.saveGeofence(account, fence)
        return if (res.isSuccess) {
            refreshAll()
            Result.success(fence)
        } else {
            Result.failure(res.exceptionOrNull() ?: IllegalStateException("Failed saving geofence"))
        }
    }

    suspend fun removeGeofence(geofenceId: String): Result<Unit> {
        val account = activeAccount ?: return Result.failure(SecurityException("Pro account required"))
        val res = backend.deleteGeofence(account, geofenceId)
        if (res.isSuccess) {
            geofenceInsideState.remove(geofenceId)
            refreshAll()
        }
        return res
    }

    suspend fun deleteHistory(entryId: String? = null): Result<Unit> {
        val account = activeAccount ?: return Result.failure(SecurityException("Pro account required"))
        val res = backend.deleteLocationHistory(account, entryId)
        if (res.isSuccess) refreshAll()
        return res
    }

    suspend fun deleteAllCloudAccountAndLocationData(): Result<Unit> {
        val account = activeAccount ?: return Result.failure(SecurityException("Pro account required"))
        val res = backend.deleteAllAccountAndLocationData(account)
        if (res.isSuccess) {
            activeAccount = null
            peerShareKeys.clear()
            geofenceInsideState.clear()
            _uiState.value = GlobalTrackUiState(
                entitlementState = GlobalTrackEntitlementState.SIGNED_OUT,
                statusBanner = "All Global Track account & cloud location data permanently deleted."
            )
        }
        return res
    }

    suspend fun refreshAll() {
        val account = activeAccount ?: return
        val now = clock()

        val ownedDevices = backend.fetchOwnedDevices(account, account.uid).getOrDefault(emptyList()).map { stored ->
            val decrypted = stored.encryptedBlob?.let { blob ->
                try {
                    GlobalLocationCrypto.decrypt(blob, ownLocationKey, "${account.uid}|device|${stored.deviceId}")
                } catch (_: Exception) {
                    null
                }
            }
            GlobalOwnedDevice(
                deviceId = stored.deviceId,
                ownerUid = stored.ownerUid,
                deviceName = stored.deviceName,
                deviceModel = stored.deviceModel,
                latitude = decrypted?.latitude,
                longitude = decrypted?.longitude,
                accuracyMeters = decrypted?.accuracyMeters,
                batteryPercent = stored.batteryPercent,
                isCharging = stored.isCharging,
                isLive = stored.isLive,
                isLostMode = stored.isLostMode,
                lastSeenAtMs = stored.lastSeenAtMs,
                freshness = AdaptiveLocationScheduler.classifyFreshness(stored.isLive, stored.lastSeenAtMs, now)
            )
        }

        val sharedPeople = backend.fetchApprovedSharedLocations(account).getOrDefault(emptyList()).map { stored ->
            val key = peerShareKeys[stored.sharerUid] ?: ownLocationKey
            val decrypted = try {
                GlobalLocationCrypto.decrypt(
                    stored.encryptedBlob,
                    key,
                    "${stored.sharerUid}|shared|${stored.keyEpoch}"
                )
            } catch (_: Exception) {
                null
            }
            GlobalTrackedPerson(
                uid = stored.sharerUid,
                displayName = stored.displayName,
                proHandle = stored.proHandle,
                latitude = decrypted?.latitude,
                longitude = decrypted?.longitude,
                accuracyMeters = decrypted?.accuracyMeters,
                batteryPercent = stored.batteryPercent,
                updatedAtMs = stored.updatedAtMs,
                isLive = stored.isLive && !stored.sharingPaused,
                sharingPaused = stored.sharingPaused,
                freshness = AdaptiveLocationScheduler.classifyFreshness(
                    isLiveFlag = stored.isLive && !stored.sharingPaused,
                    updatedAtMs = stored.updatedAtMs,
                    nowMs = now
                )
            )
        }

        val invites = backend.fetchInvites(account).getOrDefault(emptyList())
        val fences = backend.fetchGeofences(account).getOrDefault(emptyList())
        val history = backend.fetchLocationHistory(account).getOrDefault(emptyList()).mapNotNull { entry ->
            val pt = try {
                GlobalLocationCrypto.decrypt(entry.encryptedBlob, ownLocationKey, "${account.uid}|history|${entry.entryId}")
            } catch (_: Exception) {
                null
            } ?: return@mapNotNull null
            GlobalLocationHistoryRecord(
                entryId = entry.entryId,
                deviceId = entry.deviceId,
                latitude = pt.latitude,
                longitude = pt.longitude,
                accuracyMeters = pt.accuracyMeters,
                recordedAtMs = entry.recordedAtMs
            )
        }.sortedByDescending { it.recordedAtMs }

        _uiState.update {
            it.copy(
                myDevices = ownedDevices,
                trackedPeople = sharedPeople,
                pendingInvites = invites,
                geofences = fences,
                locationHistory = history,
                lastCloudSyncMs = now
            )
        }
    }

    private fun evaluateGeofences(subjectName: String, lat: Double, lon: Double, nowMs: Long) {
        for (fence in _uiState.value.geofences) {
            if (!fence.enabled) continue
            val isInside = fence.contains(lat, lon)
            val wasInside = geofenceInsideState[fence.geofenceId]
            geofenceInsideState[fence.geofenceId] = isInside
            if (wasInside != null && wasInside != isInside) {
                if (isInside && fence.triggerOnEnter) {
                    recordAlert(
                        GlobalAlertType.GEOFENCE_ENTER,
                        "Entered ${fence.label}",
                        "$subjectName entered geofence ${fence.label} (${fence.radiusMeters.toInt()}m).",
                        nowMs
                    )
                } else if (!isInside && fence.triggerOnExit) {
                    recordAlert(
                        GlobalAlertType.GEOFENCE_EXIT,
                        "Exited ${fence.label}",
                        "$subjectName left geofence ${fence.label} (${fence.radiusMeters.toInt()}m).",
                        nowMs
                    )
                }
            }
        }
    }

    private fun recordAlert(
        type: GlobalAlertType,
        title: String,
        detail: String,
        timestampMs: Long = clock()
    ) {
        val alert = GlobalLocationAlert(
            id = "al_${UUID.randomUUID().toString().take(8)}",
            type = type,
            title = title,
            detail = detail,
            timestampMs = timestampMs
        )
        _uiState.update { it.copy(alerts = (listOf(alert) + it.alerts).take(50)) }
    }
}
