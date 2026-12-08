package com.bluelink.voice.location

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.bluelink.voice.common.Constants
import com.bluelink.voice.permissions.PermissionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LocationSnapshot(
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double?,
    val accuracyMeters: Float,
    val bearingDegrees: Float?,
    val speedMps: Float?,
    val timestampMs: Long,
    val provider: String,
    val elapsedRealtimeNanos: Long
)

/**
 * Offline Android GPS LocationProvider backed directly by Android [LocationManager].
 * Works 100% without internet, mobile network, or Google Play Services.
 */
class LocationProvider(private val context: Context) {

    private val TAG = "LocationProvider"
    private val locationManager: LocationManager? =
        context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    private val _isGpsEnabled = MutableStateFlow(checkGpsProviderEnabled())
    val isGpsEnabled: StateFlow<Boolean> = _isGpsEnabled.asStateFlow()

    private val _isTracking = MutableStateFlow(false)
    val isTracking: StateFlow<Boolean> = _isTracking.asStateFlow()

    private val _latestFix = MutableStateFlow<LocationSnapshot?>(null)
    val latestFix: StateFlow<LocationSnapshot?> = _latestFix.asStateFlow()

    private val _statusError = MutableStateFlow<String?>(null)
    val statusError: StateFlow<String?> = _statusError.asStateFlow()

    private var activeMinTimeMs: Long = Constants.LOCATION_UPDATE_ACTIVE_MS
    private var activeMinDistanceM: Float = Constants.LOCATION_MIN_DISTANCE_METERS
    private var refreshCancellationSignal: CancellationSignal? = null

    private val providerReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == LocationManager.PROVIDERS_CHANGED_ACTION ||
                intent?.action == LocationManager.MODE_CHANGED_ACTION
            ) {
                val enabled = checkGpsProviderEnabled()
                _isGpsEnabled.value = enabled
                if (!enabled) {
                    _statusError.value = "GPS is disabled. Turn on Location to share coordinates."
                } else {
                    _statusError.value = null
                }
            }
        }
    }

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            emitLocation(location)
        }

        override fun onProviderEnabled(provider: String) {
            _isGpsEnabled.value = checkGpsProviderEnabled()
            _statusError.value = null
        }

        override fun onProviderDisabled(provider: String) {
            _isGpsEnabled.value = checkGpsProviderEnabled()
            if (!_isGpsEnabled.value) {
                _statusError.value = "GPS provider disabled"
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }

    init {
        val filter = IntentFilter().apply {
            addAction(LocationManager.PROVIDERS_CHANGED_ACTION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                addAction(LocationManager.MODE_CHANGED_ACTION)
            }
        }
        try {
            ContextCompat.registerReceiver(context, providerReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
        } catch (_: Exception) {
            try {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                context.registerReceiver(providerReceiver, filter)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to register GPS provider receiver: ${e.message}")
            }
        }
    }

    fun refreshProviderState(): Boolean {
        val enabled = checkGpsProviderEnabled()
        _isGpsEnabled.value = enabled
        return enabled
    }

    private fun checkGpsProviderEnabled(): Boolean {
        val lm = locationManager ?: return false
        return try {
            LocationManagerCompat.isLocationEnabled(lm) &&
                (lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        lm.allProviders.contains(LocationManager.FUSED_PROVIDER) &&
                        lm.isProviderEnabled(LocationManager.FUSED_PROVIDER)))
        } catch (_: Exception) {
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun startUpdates(
        minTimeMs: Long = Constants.LOCATION_UPDATE_ACTIVE_MS,
        minDistanceMeters: Float = Constants.LOCATION_MIN_DISTANCE_METERS
    ): Boolean {
        val lm = locationManager ?: run {
            _statusError.value = "LocationManager unavailable on this device"
            return false
        }
        if (!PermissionManager.hasLocationPermissions(context)) {
            _statusError.value = "Location permission is not granted"
            return false
        }
        val gpsEnabled = refreshProviderState()
        if (!gpsEnabled) {
            _statusError.value = "GPS is turned off in device settings"
            return false
        }

        if (_isTracking.value && activeMinTimeMs == minTimeMs && activeMinDistanceM == minDistanceMeters) {
            return true
        }

        activeMinTimeMs = minTimeMs
        activeMinDistanceM = minDistanceMeters

        return try {
            lm.removeUpdates(locationListener)
            val providers = lm.allProviders
            var registered = false
            if (providers.contains(LocationManager.GPS_PROVIDER) && lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    minTimeMs,
                    minDistanceMeters,
                    locationListener,
                    Looper.getMainLooper()
                )
                registered = true
            }
            if (!registered && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                providers.contains(LocationManager.FUSED_PROVIDER) &&
                lm.isProviderEnabled(LocationManager.FUSED_PROVIDER)
            ) {
                lm.requestLocationUpdates(
                    LocationManager.FUSED_PROVIDER,
                    minTimeMs,
                    minDistanceMeters,
                    locationListener,
                    Looper.getMainLooper()
                )
                registered = true
            }

            if (registered) {
                _isTracking.value = true
                _statusError.value = null
                // Emit recent last-known GPS fix if sufficiently recent (< 60s)
                val lastGps = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                if (lastGps != null && (System.currentTimeMillis() - lastGps.time) <= 60_000L) {
                    emitLocation(lastGps)
                }
            } else {
                _statusError.value = "No offline GPS provider available"
            }
            registered
        } catch (se: SecurityException) {
            _isTracking.value = false
            _statusError.value = "Location permission revoked"
            false
        } catch (e: Exception) {
            _isTracking.value = false
            _statusError.value = "Failed to start GPS updates: ${e.message}"
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun requestSingleRefresh() {
        val lm = locationManager ?: return
        if (!PermissionManager.hasLocationPermissions(context)) {
            _statusError.value = "Location permission is not granted"
            return
        }
        if (!refreshProviderState()) {
            _statusError.value = "GPS is disabled"
            return
        }

        val provider = if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            LocationManager.GPS_PROVIDER
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            lm.allProviders.contains(LocationManager.FUSED_PROVIDER) &&
            lm.isProviderEnabled(LocationManager.FUSED_PROVIDER)
        ) {
            LocationManager.FUSED_PROVIDER
        } else {
            return
        }

        try {
            refreshCancellationSignal?.cancel()
            refreshCancellationSignal = CancellationSignal()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                lm.getCurrentLocation(
                    provider,
                    refreshCancellationSignal,
                    ContextCompat.getMainExecutor(context)
                ) { location ->
                    if (location != null) {
                        emitLocation(location)
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                lm.requestSingleUpdate(provider, locationListener, Looper.getMainLooper())
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error requesting single GPS fix: ${e.message}")
        }
    }

    fun stopUpdates() {
        try {
            refreshCancellationSignal?.cancel()
            refreshCancellationSignal = null
            locationManager?.removeUpdates(locationListener)
        } catch (e: Exception) {
            Log.w(TAG, "Error removing location updates: ${e.message}")
        } finally {
            _isTracking.value = false
        }
    }

    fun clearCachedFix() {
        _latestFix.value = null
    }

    fun cleanup() {
        stopUpdates()
        clearCachedFix()
        try {
            context.unregisterReceiver(providerReceiver)
        } catch (_: Exception) {}
    }

    private fun emitLocation(location: Location) {
        if (!DistanceCalculator.isValidCoordinate(location.latitude, location.longitude)) return
        val speed = if (location.hasSpeed()) location.speed else null
        // Only expose GPS bearing when device is genuinely moving (>= 1.0 m/s)
        val bearing = if (location.hasBearing() && speed != null && speed >= 1.0f) {
            location.bearing
        } else {
            null
        }
        val snapshot = LocationSnapshot(
            latitude = location.latitude,
            longitude = location.longitude,
            altitudeMeters = if (location.hasAltitude()) location.altitude else null,
            accuracyMeters = if (location.hasAccuracy()) location.accuracy else Float.MAX_VALUE,
            bearingDegrees = bearing,
            speedMps = speed,
            timestampMs = location.time.takeIf { it > 0L } ?: System.currentTimeMillis(),
            provider = location.provider ?: LocationManager.GPS_PROVIDER,
            elapsedRealtimeNanos = location.elapsedRealtimeNanos
        )
        _latestFix.value = snapshot
        _statusError.value = null
    }
}
