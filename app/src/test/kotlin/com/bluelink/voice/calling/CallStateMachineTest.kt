package com.bluelink.voice.calling

import com.bluelink.voice.common.BluetoothDeviceModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallStateMachineTest {

    private val testDevice = BluetoothDeviceModel(name = "Test Phone", address = "00:11:22:33:44:55")

    @Test
    fun testPushToTalkControllerFloorControl() {
        val ptt = PushToTalkController { null }

        assertEquals(PttState.IDLE, ptt.pttState.value)

        // Local takes floor
        val granted = ptt.startTalking()
        assertTrue("Local should acquire speaking floor when idle", granted)
        assertEquals(PttState.LOCAL_TALKING, ptt.pttState.value)

        // Remote tries to talk while local is talking -> local state remains LOCAL_TALKING
        ptt.onRemotePttStart()
        assertEquals(PttState.LOCAL_TALKING, ptt.pttState.value)

        // Local releases floor
        ptt.stopTalking()
        assertEquals(PttState.IDLE, ptt.pttState.value)

        // Remote takes floor
        ptt.onRemotePttStart()
        assertEquals(PttState.REMOTE_TALKING, ptt.pttState.value)

        // Local attempts to speak while remote holds floor -> denied
        val localAttempt = ptt.startTalking()
        assertFalse("Local speak should be rejected while remote is talking", localAttempt)
        assertEquals(PttState.REMOTE_TALKING, ptt.pttState.value)

        // Remote finishes speaking
        ptt.onRemotePttStop()
        assertEquals(PttState.IDLE, ptt.pttState.value)
    }

    @Test
    fun testCallControllerStateTransitions() {
        val ptt = PushToTalkController { null }
        val controller = CallController({ null }, ptt)

        assertEquals(CallSessionState.Disconnected, controller.callSessionState.value)

        // Bluetooth connected
        controller.onBluetoothConnected(testDevice)
        assertTrue(controller.callSessionState.value is CallSessionState.Idle)

        // Start outgoing call
        val started = controller.startOutgoingCall(testDevice, CallMode.FULL_DUPLEX)
        assertTrue(started)
        assertTrue(controller.callSessionState.value is CallSessionState.Outgoing)

        // Remote accepts
        controller.onCallAcceptedByRemote(CallMode.FULL_DUPLEX)
        assertTrue(controller.callSessionState.value is CallSessionState.Negotiating)

        // Audio negotiation completes
        controller.onNegotiationComplete(testDevice, CallMode.FULL_DUPLEX)
        val activeState = controller.callSessionState.value as CallSessionState.Active
        assertEquals(testDevice.address, activeState.device.address)
        assertEquals(CallMode.FULL_DUPLEX, activeState.mode)

        // Mute toggle
        val isMuted = controller.toggleMute()
        assertTrue(isMuted)
        assertTrue((controller.callSessionState.value as CallSessionState.Active).isMuted)

        // End call
        controller.endCall()
        assertTrue(controller.callSessionState.value is CallSessionState.Idle)
    }

    @Test
    fun testIncomingCallRejection() {
        val ptt = PushToTalkController { null }
        val controller = CallController({ null }, ptt)

        controller.onBluetoothConnected(testDevice)

        // Incoming call received
        controller.onIncomingCall(testDevice, CallMode.PUSH_TO_TALK)
        val incoming = controller.callSessionState.value as CallSessionState.Incoming
        assertEquals(CallMode.PUSH_TO_TALK, incoming.mode)

        // Reject call
        controller.rejectCall()
        assertTrue(controller.callSessionState.value is CallSessionState.Idle)
    }
}
