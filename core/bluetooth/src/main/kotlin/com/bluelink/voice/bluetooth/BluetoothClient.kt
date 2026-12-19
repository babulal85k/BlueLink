package com.bluelink.voice.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.util.Log
import com.bluelink.voice.common.Constants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

class BluetoothClient(
    private val bluetoothAdapter: BluetoothAdapter
) {
    private val TAG = "BluetoothClient"

    @SuppressLint("MissingPermission")
    suspend fun connect(
        device: BluetoothDevice,
        allowChannelFallback: Boolean = true
    ): Result<BluetoothSocket> = withContext(Dispatchers.IO) {
        // Crucial: discovery significantly slows down or fails connections, so always cancel it first
        try {
            if (bluetoothAdapter.isDiscovering) {
                bluetoothAdapter.cancelDiscovery()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to cancel discovery", e)
        }

        var socket: BluetoothSocket? = null
        try {
            Log.i(TAG, "Attempting standard RFCOMM connection to ${device.address}")
            socket = device.createRfcommSocketToServiceRecord(Constants.BLUELINK_UUID)
            socket.connect()
            Log.i(TAG, "Standard RFCOMM connection successful to ${device.address}")
            return@withContext Result.success(socket)
        } catch (e: IOException) {
            Log.w(TAG, "Standard RFCOMM failed (${e.message})", e)
            try {
                socket?.close()
            } catch (_: Exception) {}

            if (!allowChannelFallback) {
                return@withContext Result.failure(e)
            }

            // Fallback for devices where SDP/UUID fails
            try {
                val method = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                socket = method.invoke(device, 1) as BluetoothSocket
                socket.connect()
                Log.i(TAG, "Fallback RFCOMM connection successful to ${device.address}")
                return@withContext Result.success(socket)
            } catch (fallbackEx: Exception) {
                Log.e(TAG, "Fallback RFCOMM connection also failed: ${fallbackEx.message}")
                try {
                    socket?.close()
                } catch (_: Exception) {}
                return@withContext Result.failure(fallbackEx)
            }
        }
    }
}
