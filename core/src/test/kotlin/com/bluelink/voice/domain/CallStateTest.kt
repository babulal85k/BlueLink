package com.bluelink.voice.domain

import com.bluelink.voice.common.BluetoothDeviceModel
import com.bluelink.voice.common.CallState
import com.bluelink.voice.common.CallStatistics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallStateTest {

    @Test
    fun testCallStateModels() {
        val device = BluetoothDeviceModel(name = "Device A", address = "00:11:22:33:44:55", isBonded = true)

        val idle = CallState.Idle
        assertTrue(idle is CallState)

        val outgoing = CallState.Outgoing(device)
        assertEquals("Device A", outgoing.device.name)

        val incoming = CallState.Incoming(device)
        assertEquals("00:11:22:33:44:55", incoming.device.address)

        val inCall = CallState.InCall(
            device = device,
            startTimeMs = 1000L,
            isMuted = false,
            isSpeakerOn = true
        )
        assertFalse(inCall.isMuted)
        assertTrue(inCall.isSpeakerOn)

        val mutedCall = inCall.copy(isMuted = true)
        assertTrue(mutedCall.isMuted)

        val ended = CallState.Ended("Call completed")
        assertEquals("Call completed", ended.reason)
    }

    @Test
    fun testCallStatistics() {
        val stats = CallStatistics(
            packetsSent = 100,
            packetsReceived = 98,
            bytesSent = 4000,
            bytesReceived = 3920,
            localAudioLevel = 0.45f,
            remoteAudioLevel = 0.60f,
            callDurationSeconds = 25
        )
        assertEquals(100L, stats.packetsSent)
        assertEquals(98L, stats.packetsReceived)
        assertEquals(25L, stats.callDurationSeconds)
    }
}
