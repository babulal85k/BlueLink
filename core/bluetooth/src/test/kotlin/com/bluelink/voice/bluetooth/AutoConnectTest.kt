package com.bluelink.voice.bluetooth

import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.common.BluetoothDeviceModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AutoConnectTest {

    private class FakeKeyValueStore : AutoConnectKeyValueStore {
        private val booleans = mutableMapOf<String, Boolean>()
        private val strings = mutableMapOf<String, String>()
        private val stringSets = mutableMapOf<String, Set<String>>()

        override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
            booleans[key] ?: defaultValue

        override fun putBoolean(key: String, value: Boolean) {
            booleans[key] = value
        }

        override fun getString(key: String, defaultValue: String?): String? =
            strings[key] ?: defaultValue

        override fun putString(key: String, value: String?) {
            if (value == null) strings.remove(key) else strings[key] = value
        }

        override fun getStringSet(key: String): Set<String> =
            stringSets[key] ?: emptySet()

        override fun putStringSet(key: String, value: Set<String>) {
            stringSets[key] = value.toSet()
        }
    }

    @Test
    fun preferences_defaultsAndPersistenceWorkCorrectly() {
        val store = FakeKeyValueStore()
        val prefs = AutoConnectPreferences(store)

        assertFalse(prefs.settings.value.isAutoConnectEnabled)
        assertTrue(prefs.settings.value.isAutoReconnectEnabled)
        assertFalse(prefs.settings.value.isDeviceEnabled("AA:BB:CC:00:00:01"))

        // Enable single device while global toggle is off
        prefs.setDeviceAutoConnectEnabled("AA:BB:CC:00:00:01", true)
        assertTrue(prefs.settings.value.isDeviceEnabled("AA:BB:CC:00:00:01"))
        assertFalse(prefs.settings.value.isDeviceEnabled("AA:BB:CC:00:00:02"))

        // Enable global toggle -> both devices enabled unless excluded
        prefs.setAutoConnectEnabled(true)
        assertTrue(prefs.settings.value.isAutoConnectEnabled)
        assertTrue(prefs.settings.value.isDeviceEnabled("AA:BB:CC:00:00:01"))
        assertTrue(prefs.settings.value.isDeviceEnabled("AA:BB:CC:00:00:02"))

        // Exclude device 2 (e.g., headphones)
        prefs.setDeviceAutoConnectEnabled("AA:BB:CC:00:00:02", false)
        assertTrue(prefs.settings.value.isDeviceEnabled("AA:BB:CC:00:00:01"))
        assertFalse(prefs.settings.value.isDeviceEnabled("AA:BB:CC:00:00:02"))

        // Re-create from same store -> persisted
        val reloaded = AutoConnectPreferences(store)
        assertTrue(reloaded.settings.value.isAutoConnectEnabled)
        assertTrue(reloaded.settings.value.isDeviceEnabled("AA:BB:CC:00:00:01"))
        assertFalse(reloaded.settings.value.isDeviceEnabled("AA:BB:CC:00:00:02"))

        // Turning global off disables all devices
        reloaded.setAutoConnectEnabled(false)
        assertFalse(reloaded.settings.value.isAutoConnectEnabled)
        assertFalse(reloaded.settings.value.isDeviceEnabled("AA:BB:CC:00:00:01"))
        assertFalse(reloaded.settings.value.isDeviceEnabled("AA:BB:CC:00:00:02"))
    }

    @Test
    fun selectCandidates_prioritizesLastConnectedThenAuthorizedThenOthers() {
        val headset = BluetoothDeviceModel("Headset", "00:00:00:00:00:01", isBonded = true)
        val friendA = BluetoothDeviceModel("Friend A", "00:00:00:00:00:02", isBonded = true)
        val friendB = BluetoothDeviceModel("Friend B", "00:00:00:00:00:03", isBonded = true)
        val unbonded = BluetoothDeviceModel("Nearby", "00:00:00:00:00:04", isBonded = false)

        val settings = AutoConnectSettings(
            isAutoConnectEnabled = true,
            excludedAddresses = setOf(headset.address),
            lastConnectedAddress = friendB.address
        )

        val candidates = AutoConnectManager.selectCandidates(
            pairedDevices = listOf(headset, friendA, friendB, unbonded),
            settings = settings,
            authorizedAddresses = setOf(friendA.address)
        )

        assertEquals(listOf(friendB, friendA), candidates)
    }

    @Test
    fun autoConnectManager_connectsOnlyWhenOptionEnabled() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val managerScope = TestScope(dispatcher + SupervisorJob())
        val peer = BluetoothDeviceModel("Peer Phone", "AA:BB:CC:11:22:33", isBonded = true)

        val pairedDevices = MutableStateFlow(listOf(peer))
        val connectionState = MutableStateFlow<BluetoothConnectionState>(BluetoothConnectionState.Listening)
        val isBtEnabled = MutableStateFlow(true)
        val isDiscovering = MutableStateFlow(false)
        val prefs = AutoConnectPreferences(FakeKeyValueStore())
        val reconnectionStatus = MutableStateFlow<ReconnectionStatus>(ReconnectionStatus.Idle)

        val attempted = mutableListOf<String>()
        val manager = AutoConnectManager(
            scope = managerScope,
            pairedDevices = pairedDevices,
            connectionState = connectionState,
            isBluetoothEnabled = isBtEnabled,
            isDiscovering = isDiscovering,
            settings = prefs.settings,
            reconnectionStatus = reconnectionStatus,
            authorizedAddressesProvider = { emptySet() },
            hasPermissions = { true },
            connectSuspend = { dev ->
                attempted.add(dev.address)
                connectionState.value = BluetoothConnectionState.Connected(dev.copy(isConnected = true))
                true
            },
            initialJitterMs = { 0L },
            workerDispatcher = dispatcher
        )

        manager.start()
        advanceTimeBy(10_000L)
        runCurrent()

        // Should NOT attempt when auto-connect is off
        assertTrue(attempted.isEmpty())

        // Turn ON auto-connect -> should connect to paired device
        prefs.setAutoConnectEnabled(true)
        advanceTimeBy(1_000L)
        runCurrent()

        assertEquals(listOf(peer.address), attempted)
        assertTrue(connectionState.value is BluetoothConnectionState.Connected)

        manager.stop()
        managerScope.cancel()
    }

    @Test
    fun autoConnectManager_waitsDuringDiscoveryAndRetriesUntilPeerReady() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val managerScope = TestScope(dispatcher + SupervisorJob())
        val peer = BluetoothDeviceModel("Peer Phone", "AA:BB:CC:11:22:33", isBonded = true)

        val pairedDevices = MutableStateFlow(listOf(peer))
        val connectionState = MutableStateFlow<BluetoothConnectionState>(BluetoothConnectionState.Listening)
        val isBtEnabled = MutableStateFlow(true)
        val isDiscovering = MutableStateFlow(true)
        val prefs = AutoConnectPreferences(FakeKeyValueStore()).apply {
            setAutoConnectEnabled(true)
        }
        val reconnectionStatus = MutableStateFlow<ReconnectionStatus>(ReconnectionStatus.Idle)

        var attempts = 0
        val manager = AutoConnectManager(
            scope = managerScope,
            pairedDevices = pairedDevices,
            connectionState = connectionState,
            isBluetoothEnabled = isBtEnabled,
            isDiscovering = isDiscovering,
            settings = prefs.settings,
            reconnectionStatus = reconnectionStatus,
            authorizedAddressesProvider = { emptySet() },
            hasPermissions = { true },
            connectSuspend = { dev ->
                attempts++
                if (attempts >= 2) {
                    connectionState.value = BluetoothConnectionState.Connected(dev.copy(isConnected = true))
                    true
                } else {
                    false
                }
            },
            initialJitterMs = { 0L },
            workerDispatcher = dispatcher
        )

        manager.start()
        advanceTimeBy(5_000L)
        runCurrent()
        // Must not interrupt active Bluetooth discovery
        assertEquals(0, attempts)

        // Discovery finishes -> first attempt fails, second attempt succeeds after backoff
        isDiscovering.value = false
        advanceTimeBy(500L)
        runCurrent()
        assertEquals(1, attempts)
        assertTrue(connectionState.value is BluetoothConnectionState.Listening)

        advanceTimeBy(4_500L)
        runCurrent()
        assertEquals(2, attempts)
        assertTrue(connectionState.value is BluetoothConnectionState.Connected)

        manager.stop()
        managerScope.cancel()
    }

    @Test
    fun autoConnectManager_respectsManualDisconnectCooldownUntilTriggered() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val managerScope = TestScope(dispatcher + SupervisorJob())
        val peer = BluetoothDeviceModel("Peer Phone", "AA:BB:CC:11:22:33", isBonded = true)

        val pairedDevices = MutableStateFlow(listOf(peer))
        val connectionState = MutableStateFlow<BluetoothConnectionState>(BluetoothConnectionState.Disconnected)
        val isBtEnabled = MutableStateFlow(true)
        val isDiscovering = MutableStateFlow(false)
        val prefs = AutoConnectPreferences(FakeKeyValueStore()).apply {
            setAutoConnectEnabled(true)
        }
        val reconnectionStatus = MutableStateFlow<ReconnectionStatus>(ReconnectionStatus.Idle)

        val nowMs = 1_000L
        var attempts = 0
        val manager = AutoConnectManager(
            scope = managerScope,
            pairedDevices = pairedDevices,
            connectionState = connectionState,
            isBluetoothEnabled = isBtEnabled,
            isDiscovering = isDiscovering,
            settings = prefs.settings,
            reconnectionStatus = reconnectionStatus,
            authorizedAddressesProvider = { emptySet() },
            hasPermissions = { true },
            connectSuspend = { dev ->
                attempts++
                connectionState.value = BluetoothConnectionState.Connected(dev.copy(isConnected = true))
                true
            },
            initialJitterMs = { 0L },
            clockMs = { nowMs },
            manualDisconnectCooldownMs = 30_000L,
            workerDispatcher = dispatcher
        )

        manager.start()
        manager.notifyManualDisconnect()
        advanceTimeBy(10_000L)
        runCurrent()
        assertEquals(0, attempts)

        // User explicitly triggers (e.g., toggles option or refreshes) -> connects immediately
        manager.triggerNow(clearCooldown = true)
        advanceTimeBy(500L)
        runCurrent()
        assertEquals(1, attempts)
        assertTrue(connectionState.value is BluetoothConnectionState.Connected)

        manager.stop()
        managerScope.cancel()
    }
}
