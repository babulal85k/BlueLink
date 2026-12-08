package com.bluelink.voice.wear

import com.bluelink.voice.calling.CallMode
import com.bluelink.voice.common.BluetoothDeviceModel
import com.bluelink.voice.common.CallState
import com.bluelink.voice.wear.navigation.WearChatRoute
import com.bluelink.voice.wear.navigation.WearFindRoute
import com.bluelink.voice.wear.navigation.WearHomeRoute
import com.bluelink.voice.wear.navigation.WearNearbyDevicesRoute
import com.bluelink.voice.wear.navigation.WearPairedDevicesRoute
import com.bluelink.voice.wear.navigation.WearSecurityRoute
import com.bluelink.voice.wear.navigation.WearSettingsRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WearRoutesTest {

    @Test
    fun wearNavigationRoutesAreDistinct() {
        val routes = setOf(
            WearHomeRoute,
            WearNearbyDevicesRoute,
            WearPairedDevicesRoute,
            WearFindRoute,
            WearChatRoute,
            WearSecurityRoute,
            WearSettingsRoute
        )
        assertEquals(7, routes.size)
    }

    @Test
    fun sharedCoreModelsWorkAcrossWearModule() {
        val device = BluetoothDeviceModel(
            name = "Pixel Watch",
            address = "11:22:33:44:55:66",
            isBonded = true
        )
        val inCall = CallState.InCall(
            device = device,
            startTimeMs = 1000L,
            isVideoCall = true,
            isRemoteVideoEnabled = true
        )
        assertTrue(inCall.device.isBonded)
        assertEquals("Pixel Watch", inCall.device.name)
        assertTrue(inCall.isVideoCall)
        assertTrue(inCall.isRemoteVideoEnabled)
        assertFalse(inCall.isMuted)
        assertNotEquals(CallMode.FULL_DUPLEX, CallMode.PUSH_TO_TALK)
    }
}
