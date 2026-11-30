package com.bluelink.voice.security

/**
 * Sliding window anti-replay filter to prevent replay attacks over RFCOMM.
 * Uses a 64-packet window size.
 */
class ReplayProtectionWindow(private val windowSize: Int = 64) {

    private var highestSeqReceived: Long = -1L
    private var windowMask: Long = 0L

    @Synchronized
    fun checkAndMark(sequenceNumber: Long): Boolean {
        if (sequenceNumber < 0) return false

        // First packet in session
        if (highestSeqReceived == -1L) {
            highestSeqReceived = sequenceNumber
            windowMask = 1L
            return true
        }

        // Newer sequence number received
        if (sequenceNumber > highestSeqReceived) {
            val diff = sequenceNumber - highestSeqReceived
            windowMask = if (diff < windowSize) {
                (windowMask shl diff.toInt()) or 1L
            } else {
                1L
            }
            highestSeqReceived = sequenceNumber
            return true
        }

        // Older sequence number within window
        val diff = highestSeqReceived - sequenceNumber
        if (diff >= windowSize) {
            // Packet is too old to be verified in window
            return false
        }

        val bit = 1L shl diff.toInt()
        if ((windowMask and bit) != 0L) {
            // Replay detected: sequence number already received
            return false
        }

        // Mark packet as received
        windowMask = windowMask or bit
        return true
    }

    @Synchronized
    fun reset() {
        highestSeqReceived = -1L
        windowMask = 0L
    }
}
