package com.bluelink.voice.pro.globaltrack

import com.bluelink.voice.location.DistanceCalculator

enum class GlobalTrackEntitlementState {
    FIREBASE_NOT_CONFIGURED,
    SIGNED_OUT,
    VERIFYING_ENTITLEMENT,
    ENTITLED_PRO,
    DENIED_UNENTITLED
}

enum class LocationFreshness(val label: String) {
    LIVE("Live"),
    LAST_KNOWN("Last Known"),
    STALE("Stale"),
    OFFLINE("Offline")
}

enum class AdaptiveUpdateProfile(val intervalMs: Long, val label: String) {
    LOST_MODE_URGENT(10_000L, "Lost Mode (10s)"),
    MOVING_BALANCED(20_000L, "Moving Balanced (20s)"),
    STATIONARY_BALANCED(120_000L, "Stationary Balanced (2m)"),
    LOW_BATTERY_SAVER(300_000L, "Low-Battery Saver (5m)")
}

object AdaptiveLocationScheduler {
    fun selectProfile(
        isLostMode: Boolean,
        batteryPercent: Int,
        speedMps: Float?
    ): AdaptiveUpdateProfile {
        if (isLostMode) return AdaptiveUpdateProfile.LOST_MODE_URGENT
        if (batteryPercent in 0..15) return AdaptiveUpdateProfile.LOW_BATTERY_SAVER
        val speed = speedMps ?: 0f
        return if (speed >= 1.2f) {
            AdaptiveUpdateProfile.MOVING_BALANCED
        } else {
            AdaptiveUpdateProfile.STATIONARY_BALANCED
        }
    }

    fun classifyFreshness(
        isLiveFlag: Boolean,
        updatedAtMs: Long,
        nowMs: Long
    ): LocationFreshness {
        if (updatedAtMs <= 0L) return LocationFreshness.OFFLINE
        val ageMs = (nowMs - updatedAtMs).coerceAtLeast(0L)
        return when {
            !isLiveFlag && ageMs > STALE_THRESHOLD_MS -> LocationFreshness.OFFLINE
            !isLiveFlag -> LocationFreshness.LAST_KNOWN
            ageMs <= LIVE_THRESHOLD_MS -> LocationFreshness.LIVE
            ageMs <= STALE_THRESHOLD_MS -> LocationFreshness.LAST_KNOWN
            else -> LocationFreshness.STALE
        }
    }

    const val LIVE_THRESHOLD_MS = 90_000L
    const val STALE_THRESHOLD_MS = 15 * 60_000L
}

data class DecryptedGeoPoint(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val speedMps: Float? = null,
    val timestampMs: Long
)

data class GlobalTrackedPerson(
    val uid: String,
    val displayName: String,
    val proHandle: String,
    val latitude: Double?,
    val longitude: Double?,
    val accuracyMeters: Float?,
    val batteryPercent: Int,
    val updatedAtMs: Long,
    val isLive: Boolean,
    val sharingPaused: Boolean,
    val freshness: LocationFreshness
)

data class GlobalOwnedDevice(
    val deviceId: String,
    val ownerUid: String,
    val deviceName: String,
    val deviceModel: String,
    val latitude: Double?,
    val longitude: Double?,
    val accuracyMeters: Float?,
    val batteryPercent: Int,
    val isCharging: Boolean,
    val isLive: Boolean,
    val isLostMode: Boolean,
    val lastSeenAtMs: Long,
    val freshness: LocationFreshness
)

enum class GlobalInviteStatus {
    PENDING,
    ACCEPTED,
    DECLINED,
    REVOKED
}

data class GlobalTrackInvite(
    val inviteId: String,
    val fromUid: String,
    val fromDisplayName: String,
    val toUid: String,
    val status: GlobalInviteStatus,
    val createdAtMs: Long
)

data class GlobalGeofence(
    val geofenceId: String,
    val ownerUid: String,
    val label: String,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Float,
    val triggerOnEnter: Boolean = true,
    val triggerOnExit: Boolean = true,
    val enabled: Boolean = true
) {
    fun contains(lat: Double, lon: Double): Boolean {
        val dist = DistanceCalculator.calculateDistanceMeters(latitude, longitude, lat, lon)
        return dist <= radiusMeters
    }
}

enum class GlobalAlertType {
    GEOFENCE_ENTER,
    GEOFENCE_EXIT,
    LOST_DEVICE,
    INVITE_RECEIVED,
    SHARING_REVOKED
}

data class GlobalLocationAlert(
    val id: String,
    val type: GlobalAlertType,
    val title: String,
    val detail: String,
    val timestampMs: Long
)

data class GlobalLocationHistoryRecord(
    val entryId: String,
    val deviceId: String,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val recordedAtMs: Long
)

data class GlobalTrackUiState(
    val entitlementState: GlobalTrackEntitlementState = GlobalTrackEntitlementState.SIGNED_OUT,
    val currentUid: String? = null,
    val currentDisplayName: String = "",
    val currentProHandle: String = "",
    val isSharingEnabled: Boolean = false,
    val isLocationHistoryEnabled: Boolean = false, // Strictly OFF by default
    val activeUpdateProfile: AdaptiveUpdateProfile = AdaptiveUpdateProfile.STATIONARY_BALANCED,
    val trackedPeople: List<GlobalTrackedPerson> = emptyList(),
    val myDevices: List<GlobalOwnedDevice> = emptyList(),
    val pendingInvites: List<GlobalTrackInvite> = emptyList(),
    val geofences: List<GlobalGeofence> = emptyList(),
    val alerts: List<GlobalLocationAlert> = emptyList(),
    val locationHistory: List<GlobalLocationHistoryRecord> = emptyList(),
    val lastCloudSyncMs: Long? = null,
    val statusBanner: String? = null
)
