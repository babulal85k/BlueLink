package com.bluelink.voice

import android.app.Application
import com.bluelink.voice.bluetooth.BluetoothController
import com.bluelink.voice.domain.CallManager

class BlueLinkApp : Application() {

    lateinit var bluetoothController: BluetoothController
        private set

    lateinit var callManager: CallManager
        private set

    override fun onCreate() {
        super.onCreate()
        bluetoothController = BluetoothController(this)
        callManager = CallManager(this, bluetoothController)

        // Start RFCOMM listening server
        if (bluetoothController.isBluetoothEnabled.value) {
            bluetoothController.startServer()
        }
    }

    override fun onTerminate() {
        callManager.cleanup()
        bluetoothController.cleanup()
        super.onTerminate()
    }
}
