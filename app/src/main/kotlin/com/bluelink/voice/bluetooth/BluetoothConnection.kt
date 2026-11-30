package com.bluelink.voice.bluetooth

import android.bluetooth.BluetoothSocket
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicBoolean

class BluetoothConnection(
    val socket: BluetoothSocket,
    private val onMessageReceived: (ProtocolMessage) -> Unit,
    private val onDisconnected: (String) -> Unit
) {
    private val TAG = "BluetoothConnection"
    private val isRunning = AtomicBoolean(true)
    private val connectionScope = CoroutineScope(Dispatchers.IO + Job())

    private val inputStream: InputStream = BufferedInputStream(socket.inputStream)
    private val outputStream: OutputStream = BufferedOutputStream(socket.outputStream)

    private var readerThread: Thread? = null
    private var heartbeatJob: Job? = null
    private var watchdogJob: Job? = null

    @Volatile
    private var lastReceivedHeartbeatTime = System.currentTimeMillis()

    fun start() {
        readerThread = Thread({
            readLoop()
        }, "BT-Reader-${socket.remoteDevice?.address}").apply {
            priority = Thread.NORM_PRIORITY + 1
            start()
        }

        // Start heartbeat sender
        heartbeatJob = connectionScope.launch {
            while (isActive && isRunning.get()) {
                delay(com.bluelink.voice.common.Constants.HEARTBEAT_INTERVAL_MS)
                try {
                    sendMessage(ProtocolMessage.Heartbeat())
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to send heartbeat", e)
                    break
                }
            }
        }

        // Start heartbeat watchdog
        watchdogJob = connectionScope.launch {
            while (isActive && isRunning.get()) {
                delay(com.bluelink.voice.common.Constants.HEARTBEAT_INTERVAL_MS)
                val elapsed = System.currentTimeMillis() - lastReceivedHeartbeatTime
                if (elapsed > com.bluelink.voice.common.Constants.HEARTBEAT_TIMEOUT_MS) {
                    Log.e(TAG, "Connection heartbeat timed out ($elapsed ms)")
                    close("Heartbeat timeout")
                    break
                }
            }
        }
    }

    private fun readLoop() {
        try {
            while (isRunning.get()) {
                val message = ProtocolFraming.readMessage(inputStream)
                if (message == null) {
                    Log.i(TAG, "End of stream reached")
                    break
                }
                lastReceivedHeartbeatTime = System.currentTimeMillis()
                onMessageReceived(message)
            }
        } catch (e: Exception) {
            if (isRunning.get()) {
                Log.w(TAG, "Read loop exception: ${e.message}")
            }
        } finally {
            close("Remote socket closed")
        }
    }

    fun sendMessage(message: ProtocolMessage): Boolean {
        if (!isRunning.get()) return false
        return try {
            ProtocolFraming.writeMessage(outputStream, message)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error writing message ${message.type}", e)
            close("Write failed: ${e.message}")
            false
        }
    }

    fun close(reason: String = "Normal closure") {
        if (!isRunning.compareAndSet(true, false)) return

        Log.i(TAG, "Closing Bluetooth connection: $reason")
        heartbeatJob?.cancel()
        watchdogJob?.cancel()
        readerThread?.interrupt()
        readerThread = null

        try {
            inputStream.close()
        } catch (_: Exception) {}
        try {
            outputStream.close()
        } catch (_: Exception) {}
        try {
            socket.close()
        } catch (_: Exception) {}

        onDisconnected(reason)
    }
}
