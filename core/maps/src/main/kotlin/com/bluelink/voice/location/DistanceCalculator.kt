package com.bluelink.voice.location

import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Offline geodetic distance calculator implementing the Haversine formula
 * and combined GPS uncertainty estimation.
 */
object DistanceCalculator {

    const val EARTH_RADIUS_METERS = 6_371_000.0

    fun isValidCoordinate(latitude: Double, longitude: Double): Boolean {
        return latitude.isFinite() &&
            longitude.isFinite() &&
            latitude in -90.0..90.0 &&
            longitude in -180.0..180.0
    }

    /**
     * Computes great-circle distance in metres between two WGS-84 coordinates using Haversine.
     */
    fun calculateDistanceMeters(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Double {
        require(isValidCoordinate(lat1, lon1)) { "Invalid origin coordinates: ($lat1, $lon1)" }
        require(isValidCoordinate(lat2, lon2)) { "Invalid target coordinates: ($lat2, $lon2)" }

        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val deltaPhi = Math.toRadians(lat2 - lat1)
        val deltaLambda = Math.toRadians(lon2 - lon1)

        val sinHalfLat = sin(deltaPhi / 2.0)
        val sinHalfLon = sin(deltaLambda / 2.0)

        val a = (sinHalfLat * sinHalfLat) +
            cos(phi1) * cos(phi2) * (sinHalfLon * sinHalfLon)
        val c = 2.0 * atan2(sqrt(a.coerceIn(0.0, 1.0)), sqrt((1.0 - a).coerceIn(0.0, 1.0)))

        return EARTH_RADIUS_METERS * c
    }

    /**
     * Computes great-circle distance in kilometres.
     */
    fun calculateDistanceKm(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Double {
        return calculateDistanceMeters(lat1, lon1, lat2, lon2) / 1000.0
    }

    /**
     * Combines local and remote horizontal GPS accuracies (1-sigma radial approximation).
     */
    fun combinedUncertaintyMeters(localAccuracyMeters: Float, remoteAccuracyMeters: Float): Float {
        val local = localAccuracyMeters.coerceAtLeast(0f)
        val remote = remoteAccuracyMeters.coerceAtLeast(0f)
        return hypot(local.toDouble(), remote.toDouble()).toFloat()
    }

    fun formatDistance(distanceMeters: Double): String {
        if (!distanceMeters.isFinite() || distanceMeters < 0.0) return "--"
        return when {
            distanceMeters < 1000.0 -> String.format(Locale.US, "%.0f m", distanceMeters)
            distanceMeters < 10_000.0 -> String.format(Locale.US, "%.2f km", distanceMeters / 1000.0)
            else -> String.format(Locale.US, "%.1f km", distanceMeters / 1000.0)
        }
    }
}
