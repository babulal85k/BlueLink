package com.bluelink.voice.proximity

import com.bluelink.voice.location.LocationQuality
import com.bluelink.voice.location.LocationSnapshot
import com.bluelink.voice.location.LocationTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalAndLocationTrackerTest {

    @Test
    fun testSignalAnalyzerSmoothingAndTrends() {
        val analyzer = SignalAnalyzer()
        val t0 = 1_000_000L

        assertEquals(SignalQuality.UNAVAILABLE, analyzer.currentAnalysis(t0).quality)

        // Approaching trend (-82 -> -78 -> -70 -> -60)
        analyzer.addSample(-82, "BLE Proximity", t0)
        analyzer.addSample(-78, "BLE Proximity", t0 + 1000)
        analyzer.addSample(-70, "BLE Proximity", t0 + 2000)
        val approaching = analyzer.addSample(-60, "BLE Proximity", t0 + 3000)

        assertEquals(-60, approaching.rawRssiDbm)
        assertNotNull(approaching.smoothedRssiDbm)
        assertEquals(SignalTrend.APPROACHING, approaching.trend)
        assertTrue(approaching.quality == SignalQuality.GOOD || approaching.quality == SignalQuality.FAIR)

        analyzer.reset()
        assertNull(analyzer.currentAnalysis(t0 + 4000).rawRssiDbm)
    }

    @Test
    fun testLocationTrackerValidationStalenessAndClear() {
        val tracker = LocationTracker()
        val now = 1_700_000_000_000L

        // Reject invalid future timestamp (> 60s ahead)
        val futureFix = LocationSnapshot(
            latitude = 28.61,
            longitude = 77.20,
            altitudeMeters = 200.0,
            accuracyMeters = 8f,
            bearingDegrees = null,
            speedMps = 0f,
            timestampMs = now + 120_000L,
            provider = "gps",
            elapsedRealtimeNanos = 1L
        )
        assertFalse(tracker.onLocalLocationReceived(futureFix, now))
        assertNull(tracker.localLocation.value)

        // Accept valid high-accuracy fix
        val validFix = futureFix.copy(timestampMs = now - 2000L, accuracyMeters = 8f)
        assertTrue(tracker.onLocalLocationReceived(validFix, now))
        val local = tracker.localLocation.value!!
        assertEquals(LocationQuality.HIGH, local.quality)
        assertFalse(local.isStale(now))
        assertTrue(local.isStale(now + 30_000L))

        // Remote poor accuracy fix classified properly
        val poorRemote = validFix.copy(accuracyMeters = 65f)
        assertTrue(tracker.onRemoteLocationReceived(poorRemote, now))
        val remote = tracker.remoteLocation.value!!
        assertEquals(LocationQuality.POOR, remote.quality)
        assertFalse(remote.isAccurateEnough())

        // Clearing temporary location data removes both local and remote positions
        tracker.clearTemporaryData()
        assertNull(tracker.localLocation.value)
        assertNull(tracker.remoteLocation.value)
    }
}
