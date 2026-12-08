package com.bluelink.voice.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.util.Log
import com.bluelink.voice.common.Constants
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

class BluetoothServer(
    private val bluetoothAdapter: BluetoothAdapter,
    private val onSocketAccepted: (BluetoothSocket) -> Unit
) {
    private val TAG = "BluetoothServer"
    private var serverSocket: BluetoothServerSocket? = null
    private val isListening = AtomicBoolean(false)
    private var acceptThread: Thread? = null

    @SuppressLint("MissingPermission")
    fun start() {
        if (isListening.get()) return

        try {
            serverSocket = bluetoothAdapter.listenUsingRfcommWithServiceRecord(
                Constants.SERVICE_NAME,
                Constants.BLUELINK_UUID
            )
            isListening.set(true)

            acceptThread = Thread({
                acceptLoop()
            }, "BT-ServerAcceptThread").apply {
                start()
            }
            Log.d(TAG, "Bluetooth RFCOMM server started listening")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start RFCOMM server socket", e)
            stop()
        }
    }

    @SuppressLint("MissingPermission")
    private fun acceptLoop() {
        while (isListening.get()) {
            val server = serverSocket ?: break
            try {
                val socket = server.accept()
                if (socket != null) {
                    Log.i(TAG, "Accepted incoming connection from ${socket.remoteDevice?.address}")
                    onSocketAccepted(socket)
                }
            } catch (e: IOException) {
                if (isListening.get()) {
                    Log.w(TAG, "ServerSocket accept exception: ${e.message}")
                }
                break
            }
        }
    }

    fun stop() {
        isListening.set(false)
        try {
            serverSocket?.close()
        } catch (e: Exception) {
            Log.e(TAG, "Error closing BluetoothServerSocket", e)
        }
        serverSocket = null
        acceptThread?.interrupt()
        acceptThread = null
        Log.d(TAG, "Bluetooth RFCOMM server stopped")
    }
}
