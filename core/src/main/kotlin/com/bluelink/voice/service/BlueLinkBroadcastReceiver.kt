package com.bluelink.voice.service

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.bluelink.voice.common.BlueLinkAppProvider
import com.bluelink.voice.permissions.PermissionManager

class BlueLinkBroadcastReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            BluetoothAdapter.ACTION_STATE_CHANGED -> {
                val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
                val bluetoothAdapter = bluetoothManager?.adapter
                if (bluetoothAdapter?.isEnabled == true && PermissionManager.hasBluetoothPermissions(context)) {
                    (context.applicationContext as? BlueLinkAppProvider)?.bluetoothController?.startServer()
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                        BluetoothServerService.startIfAllowed(context)
                    }
                }
            }
        }
    }
}
