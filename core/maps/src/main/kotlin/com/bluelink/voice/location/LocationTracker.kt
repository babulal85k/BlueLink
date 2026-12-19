package com.bluelink.voice.location

import com.bluelink.voice.common.Constants
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class LocationQuality {
    HIGH,      // <= 12m
    GOOD,      // <= 25m
    FAIR,      // <= 35m
    POOR,      // > 35m
    UNKNOWN
}

data class TrackedLocation(
    val snapshot: LocationSnapshot,
    val quality: LocationQuality,
    val receivedAtMs: Long
) {
    fun isStale(nowMs: Long = System.currentTimeMillis()): Boolean {
        return (nowMs - receivedAtMs) > Constants.LOCATION_STALE_THRESHOLD_MS ||
            (nowMs - snapshot.timestampMs) > Constants.LOCATION_STALE_THRESHOLD_MS * 3
    }

    fun isAccurateEnough(): Boolean {
        return snapshot.accuracyMeters.isFinite() &&
            snapshot.accuracyMeters > 0f &&
            snapshot.accuracyMeters <= Constants.LOCATION_POOR_ACCURACY_METERS
    }
}

/**
 * Validates, classifies, and tracks volatile in-memory local & remote GPS positions.
 * Never persists location history to disk; clears temporary coordinates when sharing stops.
 */
class LocationTracker {

    private val _localLocation = MutableStateFlow<TrackedLocation?>(null)
    val localLocation: StateFlow<TrackedLocation?> = _localLocation.asStateFlow()

    private val _remoteLocation = MutableStateFlow<TrackedLocation?>(null)
    val remoteLocation: StateFlow<TrackedLocation?> = _remoteLocation.asStateFlow()

    fun onLocalLocationReceived(
        snapshot: LocationSnapshot,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (!isValidFix(snapshot, nowMs)) return false
        _localLocation.value = TrackedLocation(
            snapshot = snapshot,
            quality = classifyAccuracy(snapshot.accuracyMeters),
            receivedAtMs = nowMs
        )
        return true
    }

    fun onRemoteLocationReceived(
        snapshot: LocationSnapshot,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (!isValidFix(snapshot, nowMs)) return false
        _remoteLocation.value = TrackedLocation(
            snapshot = snapshot,
            quality = classifyAccuracy(snapshot.accuracyMeters),
            receivedAtMs = nowMs
        )
        return true
    }

    fun clearTemporaryData() {
        _localLocation.value = null
        _remoteLocation.value = null
    }

    fun clearRemoteLocation() {
        _remoteLocation.value = null
    }

    private fun isValidFix(snapshot: LocationSnapshot, nowMs: Long): Boolean {
        if (!DistanceCalculator.isValidCoordinate(snapshot.latitude, snapshot.longitude)) return false
        if (!snapshot.accuracyMeters.isFinite() || snapshot.accuracyMeters <= 0f) return false
        // Reject future timestamps skewed more than 60s ahead
        if (snapshot.timestampMs > nowMs + MAX_FUTURE_SKEW_MS) return false
        // Reject extremely old cached coordinates (> 15 minutes old)
        if (snapshot.timestampMs < nowMs - MAX_FIX_AGE_MS) return false
        return true
    }

    companion object {
        private const val MAX_FUTURE_SKEW_MS = 60_000L
        private const val MAX_FIX_AGE_MS = 15 * 60_000L

        fun classifyAccuracy(accuracyMeters: Float): LocationQuality {
            if (!accuracyMeters.isFinite() || accuracyMeters <= 0f) return LocationQuality.UNKNOWN
            return when {
                accuracyMeters <= 12f -> LocationQuality.HIGH
                accuracyMeters <= 25f -> LocationQuality.GOOD
                accuracyMeters <= Constants.LOCATION_POOR_ACCURACY_METERS -> LocationQuality.FAIR
                else -> LocationQuality.POOR
            }
        }
    }
}
