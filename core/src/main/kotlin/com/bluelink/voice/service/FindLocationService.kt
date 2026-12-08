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
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.bluelink.voice.common.BlueLinkAppProvider
import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.common.Constants
import com.bluelink.voice.permissions.PermissionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Dedicated foreground service for active offline Find Friends & Family location sharing.
 * Starts ONLY when location sharing is explicitly enabled and required permissions are granted.
 * Coordinates with [VoiceCallService] and [BluetoothServerService] without creating duplicate
 * RFCOMM connections or foreground services.
 */
class FindLocationService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var monitorJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var peerName: String = "Friend"

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BlueLink::FindLocationWakeLock")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SHARING -> {
                (application as? BlueLinkAppProvider)?.findRepository?.stopLocationSharing("Stopped from notification")
                stopCleanly()
                return START_NOT_STICKY
            }
            ACTION_START_SHARING, null -> {
                peerName = intent?.getStringExtra(EXTRA_PEER_NAME) ?: "Friend"
                if (!hasRequiredPermissions() || !isBluetoothEnabled()) {
                    Log.w(TAG, "Refusing FindLocationService start: missing permissions or Bluetooth off")
                    stopCleanly()
                    return START_NOT_STICKY
                }
                if (!startForegroundWithNotification()) {
                    stopCleanly()
                    return START_NOT_STICKY
                }
                acquireWakeLock()
                (application as? BlueLinkAppProvider)?.findRepository?.onForegroundServiceStateChanged(true)
                startHealthMonitor()
            }
        }
        return START_NOT_STICKY
    }

    private fun startHealthMonitor() {
        monitorJob?.cancel()
        monitorJob = serviceScope.launch {
            val appProvider = application as? BlueLinkAppProvider
            val repo = appProvider?.findRepository
            while (isActive) {
                delay(3000L)
                // Handle runtime permission revocation
                if (!PermissionManager.hasLocationPermissions(this@FindLocationService) ||
                    !PermissionManager.hasBluetoothPermissions(this@FindLocationService)
                ) {
                    Log.w(TAG, "Permissions revoked during FindLocationService; stopping sharing safely")
                    repo?.stopLocationSharing("Permissions revoked")
                    stopCleanly()
                    break
                }

                // Handle connection loss or sharing stop
                val conn = appProvider?.bluetoothController?.connectionState?.value
                val sharingActive = repo?.uiState?.value?.isSharingActive == true
                if (!sharingActive || conn !is BluetoothConnectionState.Connected) {
                    Log.i(TAG, "Sharing stopped or Bluetooth disconnected; terminating FindLocationService")
                    stopCleanly()
                    break
                }

                updateNotification(repo.uiState.value.distanceFormatted)
            }
        }
    }

    private fun hasRequiredPermissions(): Boolean {
        return PermissionManager.hasLocationPermissions(this) &&
            PermissionManager.hasBluetoothPermissions(this)
    }

    private fun isBluetoothEnabled(): Boolean {
        val bm = getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return bm?.adapter?.isEnabled == true
    }

    private fun startForegroundWithNotification(): Boolean {
        val notification = buildNotification(distanceText = null)
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                    PermissionManager.hasBluetoothPermissions(this)
                ) {
                    type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                }
                startForeground(Constants.FIND_NOTIFICATION_ID, notification, type)
            } else {
                startForeground(Constants.FIND_NOTIFICATION_ID, notification)
            }
            true
        } catch (se: SecurityException) {
            Log.e(TAG, "SecurityException starting FindLocationService", se)
            false
        } catch (ise: IllegalStateException) {
            Log.e(TAG, "IllegalStateException starting FindLocationService", ise)
            false
        }
    }

    private fun updateNotification(distanceText: String?) {
        if (!PermissionManager.hasNotificationPermission(this)) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(Constants.FIND_NOTIFICATION_ID, buildNotification(distanceText))
    }

    private fun buildNotification(distanceText: String?): Notification {
        val appProvider = application as? BlueLinkAppProvider
        val openIntent = appProvider?.launchActivityClass?.let { cls ->
            Intent(this, cls).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_FIND_TAB, true)
            }
        } ?: packageManager.getLaunchIntentForPackage(packageName)

        val openPendingIntent = PendingIntent.getActivity(
            this,
            201,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, FindLocationService::class.java).apply {
            action = ACTION_STOP_SHARING
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            202,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val content = if (!distanceText.isNullOrBlank() && distanceText != "--") {
            "Live sharing with $peerName • Distance: $distanceText"
        } else {
            "Live encrypted location sharing active with $peerName"
        }

        return NotificationCompat.Builder(this, Constants.FIND_NOTIFICATION_CHANNEL_ID)
            .setContentTitle("BlueLink Find Active")
            .setContentText(content)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentIntent(openPendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Stop Sharing",
                stopPendingIntent
            )
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                Constants.FIND_NOTIFICATION_CHANNEL_ID,
                "Find Friends & Family Location Sharing",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Visible indicator while live encrypted GPS sharing is active"
                setSound(null, null)
                enableVibration(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld != true) {
            wakeLock?.acquire(4 * 60 * 60 * 1000L) // 4h safety cap
        }
    }

    private fun releaseWakeLock() {
        if (wakeLock?.isHeld == true) {
            wakeLock?.release()
        }
    }

    private fun stopCleanly() {
        monitorJob?.cancel()
        monitorJob = null
        releaseWakeLock()
        (application as? BlueLinkAppProvider)?.findRepository?.onForegroundServiceStateChanged(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        monitorJob?.cancel()
        releaseWakeLock()
        (application as? BlueLinkAppProvider)?.findRepository?.onForegroundServiceStateChanged(false)
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "FindLocationService"
        const val ACTION_START_SHARING = "com.bluelink.voice.action.START_FIND_SHARING"
        const val ACTION_STOP_SHARING = "com.bluelink.voice.action.STOP_FIND_SHARING"
        const val EXTRA_PEER_NAME = "extra_find_peer_name"
        const val EXTRA_OPEN_FIND_TAB = "extra_open_find_tab"

        fun startIfAllowed(context: Context, peerName: String) {
            if (!PermissionManager.hasLocationPermissions(context) ||
                !PermissionManager.hasBluetoothPermissions(context)
            ) {
                return
            }
            val intent = Intent(context, FindLocationService::class.java).apply {
                action = ACTION_START_SHARING
                putExtra(EXTRA_PEER_NAME, peerName)
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                Log.w(TAG, "Could not start FindLocationService: ${e.message}")
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, FindLocationService::class.java))
            } catch (e: Exception) {
                Log.w(TAG, "Could not stop FindLocationService: ${e.message}")
            }
        }
    }
}
