package com.bluelink.voice.location

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Computes initial bearing, destination direction (final bearing),
 * relative navigation arrow angle, and cardinal labels.
 */
object BearingCalculator {

    /**
     * Normalizes any angle in degrees to [0, 360).
     */
    fun normalizeDegrees(degrees: Double): Double {
        if (!degrees.isFinite()) return 0.0
        val mod = degrees % 360.0
        return if (mod < 0.0) mod + 360.0 else mod
    }

    /**
     * Calculates the initial bearing (forward azimuth) in degrees [0, 360)
     * from point 1 toward point 2 along a great-circle path relative to True North.
     */
    fun calculateInitialBearing(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Double {
        require(DistanceCalculator.isValidCoordinate(lat1, lon1)) { "Invalid origin coordinates" }
        require(DistanceCalculator.isValidCoordinate(lat2, lon2)) { "Invalid target coordinates" }

        if (lat1 == lat2 && lon1 == lon2) return 0.0

        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val deltaLambda = Math.toRadians(lon2 - lon1)

        val y = sin(deltaLambda) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(deltaLambda)
        val theta = atan2(y, x)

        return normalizeDegrees(Math.toDegrees(theta))
    }

    /**
     * Calculates the destination direction (final bearing upon arriving at point 2) in degrees [0, 360).
     */
    fun calculateDestinationDirection(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Double {
        if (lat1 == lat2 && lon1 == lon2) return 0.0
        val reverseBearing = calculateInitialBearing(lat2, lon2, lat1, lon1)
        return normalizeDegrees(reverseBearing + 180.0)
    }

    /**
     * Computes signed relative angle in [-180, 180] from current phone heading to target bearing.
     * Positive means turn clockwise (right); negative means turn counter-clockwise (left).
     */
    fun calculateRelativeBearing(targetBearingDegrees: Double, deviceHeadingDegrees: Double): Double {
        val diff = normalizeDegrees(targetBearingDegrees - deviceHeadingDegrees)
        return if (diff > 180.0) diff - 360.0 else diff
    }

    /**
     * Computes shortest signed delta in [-180, 180] between two angles for smooth animation.
     */
    fun shortestAngleDelta(fromDegrees: Float, toDegrees: Float): Float {
        val diff = ((toDegrees - fromDegrees + 540f) % 360f) - 180f
        return diff
    }

    fun bearingToCardinal(degrees: Double): String {
        val normalized = normalizeDegrees(degrees)
        val directions = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        val index = ((normalized + 22.5) / 45.0).toInt() % 8
        return directions[index]
    }

    /**
     * Converts a target coordinate relative to an origin into local tangent-plane
     * (eastMeters, northMeters) offsets matching Haversine distance and initial bearing.
     */
    fun toEastNorthMeters(
        originLat: Double,
        originLon: Double,
        targetLat: Double,
        targetLon: Double
    ): Pair<Double, Double> {
        val distance = DistanceCalculator.calculateDistanceMeters(originLat, originLon, targetLat, targetLon)
        if (distance <= 0.0) return 0.0 to 0.0
        val bearingRad = Math.toRadians(calculateInitialBearing(originLat, originLon, targetLat, targetLon))
        val east = distance * sin(bearingRad)
        val north = distance * cos(bearingRad)
        return east to north
    }
}
