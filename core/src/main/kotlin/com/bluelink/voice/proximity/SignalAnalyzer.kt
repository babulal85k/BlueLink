package com.bluelink.voice.proximity

enum class SignalQuality(val label: String) {
    EXCELLENT("Excellent"),
    GOOD("Good"),
    FAIR("Fair"),
    WEAK("Weak"),
    UNAVAILABLE("Unavailable")
}

enum class SignalTrend(val label: String) {
    APPROACHING("Approaching"),
    MOVING_AWAY("Moving Away"),
    STEADY("Steady"),
    UNKNOWN("Insufficient Data")
}

data class SignalAnalysis(
    val rawRssiDbm: Int? = null,
    val smoothedRssiDbm: Float? = null,
    val quality: SignalQuality = SignalQuality.UNAVAILABLE,
    val trend: SignalTrend = SignalTrend.UNKNOWN,
    val lastSampleTimeMs: Long? = null,
    val sourceLabel: String = "None"
)

/**
 * Smooths real Bluetooth RSSI samples using EMA + windowed slope hysteresis.
 * Never fabricates RSSI or claims RSSI gives exact physical distance.
 */
class SignalAnalyzer(
    private val maxSamples: Int = 12,
    private val sampleExpiryMs: Long = 30_000L,
    private val emaAlpha: Float = 0.35f
) {
    private data class Sample(val rssiDbm: Int, val timestampMs: Long)

    private val samples = ArrayDeque<Sample>()
    private var smoothedEma: Float? = null
    private var lastSourceLabel: String = "None"

    @Synchronized
    fun addSample(
        rssiDbm: Int,
        sourceLabel: String,
        timestampMs: Long = System.currentTimeMillis()
    ): SignalAnalysis {
        if (rssiDbm !in -127..-1) {
            return currentAnalysis(timestampMs)
        }
        pruneExpired(timestampMs)

        samples.addLast(Sample(rssiDbm, timestampMs))
        while (samples.size > maxSamples) {
            samples.removeFirst()
        }

        val prev = smoothedEma
        smoothedEma = if (prev == null) {
            rssiDbm.toFloat()
        } else {
            prev * (1f - emaAlpha) + rssiDbm * emaAlpha
        }
        lastSourceLabel = sourceLabel

        return currentAnalysis(timestampMs)
    }

    @Synchronized
    fun currentAnalysis(nowMs: Long = System.currentTimeMillis()): SignalAnalysis {
        pruneExpired(nowMs)
        if (samples.isEmpty()) {
            smoothedEma = null
            return SignalAnalysis()
        }

        val latest = samples.last()
        val smoothed = smoothedEma ?: latest.rssiDbm.toFloat()
        val quality = classifyQuality(smoothed)
        val trend = computeTrend()

        return SignalAnalysis(
            rawRssiDbm = latest.rssiDbm,
            smoothedRssiDbm = smoothed,
            quality = quality,
            trend = trend,
            lastSampleTimeMs = latest.timestampMs,
            sourceLabel = lastSourceLabel
        )
    }

    @Synchronized
    fun reset() {
        samples.clear()
        smoothedEma = null
        lastSourceLabel = "None"
    }

    private fun pruneExpired(nowMs: Long) {
        while (samples.isNotEmpty() && (nowMs - samples.first().timestampMs) > sampleExpiryMs) {
            samples.removeFirst()
        }
    }

    private fun computeTrend(): SignalTrend {
        if (samples.size < 4) return SignalTrend.UNKNOWN
        val list = samples.toList()
        val mid = list.size / 2
        val olderAvg = list.subList(0, mid).map { it.rssiDbm }.average()
        val newerAvg = list.subList(mid, list.size).map { it.rssiDbm }.average()
        val delta = newerAvg - olderAvg
        return when {
            delta >= 3.0 -> SignalTrend.APPROACHING
            delta <= -3.0 -> SignalTrend.MOVING_AWAY
            else -> SignalTrend.STEADY
        }
    }

    companion object {
        fun classifyQuality(rssiDbm: Float?): SignalQuality {
            if (rssiDbm == null || !rssiDbm.isFinite()) return SignalQuality.UNAVAILABLE
            return when {
                rssiDbm >= -60f -> SignalQuality.EXCELLENT
                rssiDbm >= -72f -> SignalQuality.GOOD
                rssiDbm >= -84f -> SignalQuality.FAIR
                else -> SignalQuality.WEAK
            }
        }
    }
}
