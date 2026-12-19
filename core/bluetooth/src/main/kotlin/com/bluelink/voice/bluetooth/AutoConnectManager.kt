package com.bluelink.voice.bluetooth

import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.common.BluetoothDeviceModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.random.Random

/**
 * Orchestrates automatic RFCOMM connections to paired BlueLink devices when the user
 * enables the Auto-Connect option, with collision-avoidance jitter and progressive backoff.
 */
class AutoConnectManager(
    private val scope: CoroutineScope,
    private val pairedDevices: StateFlow<List<BluetoothDeviceModel>>,
    private val connectionState: StateFlow<BluetoothConnectionState>,
    private val isBluetoothEnabled: StateFlow<Boolean>,
    private val isDiscovering: StateFlow<Boolean>,
    private val settings: StateFlow<AutoConnectSettings>,
    private val reconnectionStatus: StateFlow<ReconnectionStatus>,
    private val authorizedAddressesProvider: () -> Set<String>,
    private val hasPermissions: () -> Boolean,
    private val connectSuspend: suspend (BluetoothDeviceModel) -> Boolean,
    private val initialJitterMs: () -> Long = { Random.nextLong(400L, 1800L) },
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val manualDisconnectCooldownMs: Long = DEFAULT_MANUAL_DISCONNECT_COOLDOWN_MS,
    private val workerDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val wakeSignal = Channel<Unit>(Channel.CONFLATED)

    @Volatile
    private var loopJob: Job? = null

    @Volatile
    private var suppressedUntilMs: Long = 0L

    @Volatile
    private var isStarted = false

    fun start() {
        if (isStarted) return
        isStarted = true

        scope.launch(workerDispatcher) {
            settings.drop(1).collect { current ->
                if (!current.hasAnyEnabledDevice(pairedDevices.value.map { it.address })) {
                    cancelLoop()
                } else {
                    ensureLoopOrWake(resetBackoff = true)
                }
            }
        }

        scope.launch(workerDispatcher) {
            pairedDevices.drop(1).collect { devices ->
                if (!settings.value.hasAnyEnabledDevice(devices.map { it.address })) {
                    cancelLoop()
                } else {
                    ensureLoopOrWake(resetBackoff = false)
                }
            }
        }

        scope.launch(workerDispatcher) {
            isBluetoothEnabled.drop(1).collect { enabled ->
                if (!enabled) {
                    cancelLoop()
                } else {
                    suppressedUntilMs = 0L
                    ensureLoopOrWake(resetBackoff = true)
                }
            }
        }

        scope.launch(workerDispatcher) {
            isDiscovering.drop(1).collect { discovering ->
                if (discovering) {
                    cancelLoop()
                } else {
                    ensureLoopOrWake(resetBackoff = true)
                }
            }
        }

        scope.launch(workerDispatcher) {
            connectionState.drop(1).collect { state ->
                when (state) {
                    is BluetoothConnectionState.Connected -> {
                        suppressedUntilMs = 0L
                        cancelLoop()
                    }
                    is BluetoothConnectionState.Disconnected,
                    is BluetoothConnectionState.Listening -> {
                        ensureLoopOrWake(resetBackoff = false)
                    }
                    is BluetoothConnectionState.Connecting -> {
                        // Do not cancel here because connectSuspend transitions state to Connecting.
                    }
                }
            }
        }

        scope.launch(workerDispatcher) {
            reconnectionStatus.drop(1).collect { status ->
                if (status !is ReconnectionStatus.Reconnecting) {
                    ensureLoopOrWake(resetBackoff = false)
                }
            }
        }

        ensureLoopOrWake(resetBackoff = true)
    }

    fun triggerNow(clearCooldown: Boolean = true) {
        if (clearCooldown) {
            suppressedUntilMs = 0L
        }
        ensureLoopOrWake(resetBackoff = true)
    }

    fun notifyManualDisconnect() {
        suppressedUntilMs = clockMs() + manualDisconnectCooldownMs
        cancelLoop()
        ensureLoopOrWake(resetBackoff = false)
    }

    fun stop() {
        cancelLoop()
    }

    @Synchronized
    private fun ensureLoopOrWake(resetBackoff: Boolean) {
        if (!isStarted) return
        if (!canRunAnyAutoConnect()) {
            return
        }

        val activeJob = loopJob
        if (activeJob == null || !activeJob.isActive) {
            loopJob = scope.launch(workerDispatcher) {
                runAutoConnectLoop()
            }
        } else if (resetBackoff) {
            wakeSignal.trySend(Unit)
        }
    }

    @Synchronized
    private fun cancelLoop() {
        loopJob?.cancel()
        loopJob = null
    }

    private fun canRunAnyAutoConnect(): Boolean {
        if (!isBluetoothEnabled.value) return false
        if (!hasPermissions()) return false
        if (isDiscovering.value) return false
        val conn = connectionState.value
        if (conn is BluetoothConnectionState.Connected) return false
        val candidates = selectCandidates(
            pairedDevices = pairedDevices.value,
            settings = settings.value,
            authorizedAddresses = authorizedAddressesProvider()
        )
        return candidates.isNotEmpty()
    }

    private fun isReadyToAttempt(): Boolean {
        if (!canRunAnyAutoConnect()) return false
        if (reconnectionStatus.value is ReconnectionStatus.Reconnecting) return false
        val conn = connectionState.value
        return conn is BluetoothConnectionState.Disconnected ||
            conn is BluetoothConnectionState.Listening
    }

    private suspend fun runAutoConnectLoop() {
        // Drain any stale wake signal before entering the loop.
        while (wakeSignal.tryReceive().isSuccess) {
            // no-op
        }

        var backoffMs = INITIAL_BACKOFF_MS
        var isFirstCycle = true

        try {
            while (scope.isActive && canRunAnyAutoConnect()) {
                val cooldownRemaining = suppressedUntilMs - clockMs()
                if (cooldownRemaining > 0L) {
                    val woken = withTimeoutOrNull(cooldownRemaining) {
                        wakeSignal.receive()
                    }
                    if (woken != null) {
                        backoffMs = INITIAL_BACKOFF_MS
                        isFirstCycle = true
                    }
                    continue
                }

                if (isFirstCycle) {
                    isFirstCycle = false
                    val jitter = initialJitterMs().coerceAtLeast(0L)
                    if (jitter > 0L) {
                        delay(jitter)
                    }
                }

                if (!isReadyToAttempt()) {
                    val woken = withTimeoutOrNull(IDLE_WAIT_MS) {
                        wakeSignal.receive()
                    }
                    if (woken != null) {
                        backoffMs = INITIAL_BACKOFF_MS
                    }
                    continue
                }

                val candidates = selectCandidates(
                    pairedDevices = pairedDevices.value,
                    settings = settings.value,
                    authorizedAddresses = authorizedAddressesProvider()
                )
                if (candidates.isEmpty()) break

                var connected = false
                for (candidate in candidates) {
                    if (!isReadyToAttempt()) break
                    connected = connectSuspend(candidate)
                    if (connected || connectionState.value is BluetoothConnectionState.Connected) {
                        connected = true
                        break
                    }
                    delay(BETWEEN_CANDIDATES_DELAY_MS)
                }

                if (connected || connectionState.value is BluetoothConnectionState.Connected) {
                    break
                }

                val woken = withTimeoutOrNull(backoffMs) {
                    wakeSignal.receive()
                }
                if (woken != null) {
                    backoffMs = INITIAL_BACKOFF_MS
                    isFirstCycle = true
                } else {
                    backoffMs = minOf(backoffMs * 2L, MAX_BACKOFF_MS)
                }
            }
        } catch (_: CancellationException) {
            // Expected when connected or cancelled
        } finally {
            synchronized(this) {
                if (loopJob?.isCompleted == true || loopJob?.isCancelled == true) {
                    loopJob = null
                }
            }
        }
    }

    companion object {
        private const val INITIAL_BACKOFF_MS = 4_000L
        private const val MAX_BACKOFF_MS = 30_000L
        private const val IDLE_WAIT_MS = 2_000L
        private const val BETWEEN_CANDIDATES_DELAY_MS = 300L
        const val DEFAULT_MANUAL_DISCONNECT_COOLDOWN_MS = 60_000L

        /**
         * Returns bonded devices enabled for auto-connect, prioritized by last connected,
         * then verified/authorized peers, then remaining enabled paired devices.
         */
        fun selectCandidates(
            pairedDevices: List<BluetoothDeviceModel>,
            settings: AutoConnectSettings,
            authorizedAddresses: Set<String>
        ): List<BluetoothDeviceModel> {
            val eligible = pairedDevices.filter { it.isBonded && settings.isDeviceEnabled(it.address) }
            if (eligible.size <= 1) return eligible

            return eligible.sortedBy { device ->
                when {
                    device.address == settings.lastConnectedAddress -> 0
                    device.address in authorizedAddresses -> 1
                    else -> 2
                }
            }
        }
    }
}
