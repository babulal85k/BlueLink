package com.bluelink.voice.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.bluelink.voice.common.BlueLinkAppProvider
import com.bluelink.voice.common.Constants
import com.bluelink.voice.permissions.PermissionManager

class BluetoothServerService : Service() {

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        if (!startForegroundServiceWithNotification()) {
            stopSelf()
            return
        }

        val app = application as? BlueLinkAppProvider
        app?.bluetoothController?.let { controller ->
            if (controller.isBluetoothEnabled.value && PermissionManager.hasBluetoothPermissions(this)) {
                controller.startServer()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_LISTENING) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        return START_NOT_STICKY
    }

    private fun startForegroundServiceWithNotification(): Boolean {
        if (!PermissionManager.hasBluetoothPermissions(this)) {
            Log.w(TAG, "Cannot start connectedDevice FGS without Bluetooth permissions")
            return false
        }

        val notification = buildNotification()
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                } else {
                    0
                }
                startForeground(Constants.NOTIFICATION_ID + 1, notification, type)
            } else {
                startForeground(Constants.NOTIFICATION_ID + 1, notification)
            }
            true
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException starting BluetoothServerService foreground", e)
            false
        } catch (e: IllegalStateException) {
            Log.e(TAG, "ForegroundServiceStartNotAllowedException / IllegalStateException", e)
            false
        }
    }

    private fun buildNotification(): Notification {
        val appProvider = application as? BlueLinkAppProvider
        val openAppIntent = appProvider?.launchActivityClass?.let { activityClass ->
            Intent(this, activityClass).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        } ?: packageManager.getLaunchIntentForPackage(packageName)

        val openPendingIntent = PendingIntent.getActivity(
            this, 0, openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, BluetoothServerService::class.java).apply {
            action = ACTION_STOP_LISTENING
        }
        val stopPendingIntent = PendingIntent.getService(
            this, 11, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, Constants.NOTIFICATION_CHANNEL_ID)
            .setContentTitle("BlueLink Background Service")
            .setContentText("Listening for incoming calls & devices")
            .setSmallIcon(android.R.drawable.stat_sys_phone_call)
            .setContentIntent(openPendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Stop Listening",
                stopPendingIntent
            )
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                Constants.NOTIFICATION_CHANNEL_ID,
                "Voice Call Notifications",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Shows ongoing voice call status and background listening"
                setSound(null, null)
                enableVibration(false)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        val app = application as? BlueLinkAppProvider
        app?.bluetoothController?.stopServer()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "BluetoothServerService"
        const val ACTION_STOP_LISTENING = "com.bluelink.voice.action.STOP_LISTENING"

        @Suppress("MissingPermission")
        fun startIfAllowed(context: Context) {
            if (!PermissionManager.hasBluetoothPermissions(context)) {
                return
            }
            val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = bluetoothManager?.adapter ?: return
            if (!adapter.isEnabled) {
                return
            }
            val hasBondedDevices = try {
                !adapter.bondedDevices.isNullOrEmpty()
            } catch (_: SecurityException) {
                false
            }
            if (!hasBondedDevices) {
                return
            }
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, BluetoothServerService::class.java)
                )
            } catch (e: SecurityException) {
                Log.w(TAG, "Cannot start BluetoothServerService due to missing permissions", e)
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Cannot start BluetoothServerService in current app state", e)
            }
        }
    }
}
