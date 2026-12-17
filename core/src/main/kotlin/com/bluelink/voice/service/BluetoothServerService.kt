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
import com.bluelink.voice.bluetooth.BluetoothController
import com.bluelink.voice.bluetooth.ReconnectionStatus
import com.bluelink.voice.common.BlueLinkAppProvider
import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.common.Constants
import com.bluelink.voice.permissions.PermissionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Foreground service (`connectedDevice`) that keeps an active Bluetooth peer connection,
 * reconnection attempt, or enabled paired-device auto-connect session alive in the background.
 * Automatically stops when idle with no active connection and auto-connect disabled.
 */
class BluetoothServerService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private var monitorJob: Job? = null
    private var stoppedByUserAction = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        val app = application as? BlueLinkAppProvider
        val controller = app?.bluetoothController
        if (controller == null || !shouldRunForController(controller) || !startForegroundServiceWithNotification(controller)) {
            stopSelf()
            return
        }

        if (controller.isBluetoothEnabled.value && PermissionManager.hasBluetoothPermissions(this)) {
            controller.startServer()
        }
        observeSessionLifecycle(controller)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_LISTENING) {
            stoppedByUserAction = true
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val controller = (application as? BlueLinkAppProvider)?.bluetoothController
        if (controller == null || !shouldRunForController(controller)) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        updateNotification(controller)
        return START_NOT_STICKY
    }

    private fun observeSessionLifecycle(controller: BluetoothController) {
        monitorJob?.cancel()
        monitorJob = serviceScope.launch {
            combine(
                controller.connectionState,
                controller.autoConnectSettings,
                controller.pairedDevices,
                controller.reconnectionManager.status,
                controller.isBluetoothEnabled
            ) { _, _, _, _, _ ->
                shouldRunForController(controller)
            }.collect { shouldRun ->
                if (!shouldRun || !PermissionManager.hasBluetoothPermissions(this@BluetoothServerService)) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } else {
                    updateNotification(controller)
                }
            }
        }
    }

    private fun startForegroundServiceWithNotification(controller: BluetoothController): Boolean {
        if (!PermissionManager.hasBluetoothPermissions(this)) {
            Log.w(TAG, "Cannot start connectedDevice FGS without Bluetooth permissions")
            return false
        }

        val notification = buildNotification(controller)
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

    private fun updateNotification(controller: BluetoothController) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        manager.notify(Constants.NOTIFICATION_ID + 1, buildNotification(controller))
    }

    private fun buildNotification(controller: BluetoothController): Notification {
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

        val statusText = when (val conn = controller.connectionState.value) {
            is BluetoothConnectionState.Connected -> "Connected to ${conn.device.name.ifBlank { conn.device.address }}"
            is BluetoothConnectionState.Connecting -> "Connecting to ${conn.deviceName.ifBlank { conn.address }}..."
            else -> when (val reconn = controller.reconnectionManager.status.value) {
                is ReconnectionStatus.Reconnecting -> "Reconnecting to ${reconn.device.name}..."
                else -> "Auto-connect active for paired devices"
            }
        }

        return NotificationCompat.Builder(this, Constants.SERVICE_NOTIFICATION_CHANNEL_ID)
            .setContentTitle("BlueLink Device Connection")
            .setContentText(statusText)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentIntent(openPendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Disconnect & Stop",
                stopPendingIntent
            )
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                Constants.SERVICE_NOTIFICATION_CHANNEL_ID,
                "Background Device Connection",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Maintains active Bluetooth device connections and auto-connect"
                setSound(null, null)
                enableVibration(false)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        monitorJob?.cancel()
        serviceScope.cancel()
        if (stoppedByUserAction) {
            val app = application as? BlueLinkAppProvider
            app?.bluetoothController?.disconnect("Stopped from notification")
            app?.bluetoothController?.stopServer()
        }
        super.onDestroy()
    }

    companion object {
        private const val TAG = "BluetoothServerService"
        const val ACTION_STOP_LISTENING = "com.bluelink.voice.action.STOP_LISTENING"

        private fun shouldRunForController(controller: BluetoothController): Boolean {
            if (!controller.isBluetoothEnabled.value) return false
            val conn = controller.connectionState.value
            if (conn is BluetoothConnectionState.Connected || conn is BluetoothConnectionState.Connecting) {
                return true
            }
            if (controller.reconnectionManager.status.value is ReconnectionStatus.Reconnecting) {
                return true
            }
            val pairedAddresses = controller.pairedDevices.value.map { it.address }
            return controller.autoConnectSettings.value.hasAnyEnabledDevice(pairedAddresses)
        }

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

            val controller = (context.applicationContext as? BlueLinkAppProvider)?.bluetoothController
            if (controller != null && !shouldRunForController(controller)) {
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
