package com.bluelink.voice.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DistanceAndBearingTest {

    @Test
    fun testHaversineZeroDistance() {
        val d = DistanceCalculator.calculateDistanceMeters(28.6139, 77.2090, 28.6139, 77.2090)
        assertEquals(0.0, d, 0.001)
    }

    @Test
    fun testHaversineKnownShortAndLongDistances() {
        // ~111.19 km per degree of latitude
        val oneDegLatMeters = DistanceCalculator.calculateDistanceMeters(0.0, 0.0, 1.0, 0.0)
        assertEquals(111_195.0, oneDegLatMeters, 200.0)

        // London (51.5074, -0.1278) to Paris (48.8566, 2.3522) ~ 343.5 km
        val londonToParisKm = DistanceCalculator.calculateDistanceKm(51.5074, -0.1278, 48.8566, 2.3522)
        assertEquals(343.5, londonToParisKm, 2.0)
    }

    @Test
    fun testInvalidCoordinatesRejected() {
        assertFalse(DistanceCalculator.isValidCoordinate(Double.NaN, 0.0))
        assertFalse(DistanceCalculator.isValidCoordinate(95.0, 0.0))
        assertFalse(DistanceCalculator.isValidCoordinate(0.0, 181.0))
        assertThrows(IllegalArgumentException::class.java) {
            DistanceCalculator.calculateDistanceMeters(91.0, 0.0, 0.0, 0.0)
        }
    }

    @Test
    fun testDistanceFormattingAndUncertainty() {
        assertEquals("--", DistanceCalculator.formatDistance(Double.NaN))
        assertEquals("42 m", DistanceCalculator.formatDistance(42.3))
        assertEquals("1.45 km", DistanceCalculator.formatDistance(1450.0))
        assertEquals("12.4 km", DistanceCalculator.formatDistance(12400.0))

        val combined = DistanceCalculator.combinedUncertaintyMeters(3f, 4f)
        assertEquals(5f, combined, 0.01f)
    }

    @Test
    fun testCardinalBearingsAndRelativeAngles() {
        val north = BearingCalculator.calculateInitialBearing(10.0, 20.0, 11.0, 20.0)
        assertEquals(0.0, north, 0.5)

        val east = BearingCalculator.calculateInitialBearing(0.0, 20.0, 0.0, 21.0)
        assertEquals(90.0, east, 0.5)

        val south = BearingCalculator.calculateInitialBearing(11.0, 20.0, 10.0, 20.0)
        assertEquals(180.0, south, 0.5)

        val west = BearingCalculator.calculateInitialBearing(0.0, 21.0, 0.0, 20.0)
        assertEquals(270.0, west, 0.5)

        // Shortest relative bearing & wraparound
        assertEquals(20.0, BearingCalculator.calculateRelativeBearing(10.0, 350.0), 0.01)
        assertEquals(-20.0, BearingCalculator.calculateRelativeBearing(350.0, 10.0), 0.01)
        assertEquals(2f, BearingCalculator.shortestAngleDelta(359f, 1f), 0.01f)
        assertEquals(-2f, BearingCalculator.shortestAngleDelta(1f, 359f), 0.01f)

        assertEquals("N", BearingCalculator.bearingToCardinal(359.0))
        assertEquals("NE", BearingCalculator.bearingToCardinal(45.0))
        assertEquals("SW", BearingCalculator.bearingToCardinal(225.0))
        assertTrue(BearingCalculator.calculateDestinationDirection(10.0, 20.0, 11.0, 21.0) in 0.0..360.0)
    }

    @Test
    fun testLocalEastNorthProjection() {
        val (e0, n0) = BearingCalculator.toEastNorthMeters(28.6139, 77.2090, 28.6139, 77.2090)
        assertEquals(0.0, e0, 0.001)
        assertEquals(0.0, n0, 0.001)

        // ~1 km North
        val (eN, nN) = BearingCalculator.toEastNorthMeters(28.6139, 77.2090, 28.6229, 77.2090)
        assertEquals(0.0, eN, 5.0)
        assertTrue(nN in 990.0..1010.0)

        // East from equator
        val (eE, nE) = BearingCalculator.toEastNorthMeters(0.0, 77.2090, 0.0, 77.2180)
        assertTrue(eE in 990.0..1010.0)
        assertEquals(0.0, nE, 5.0)
    }
}
