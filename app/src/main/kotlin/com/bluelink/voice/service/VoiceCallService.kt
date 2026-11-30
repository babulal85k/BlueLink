package com.bluelink.voice.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.bluelink.voice.BlueLinkApp
import com.bluelink.voice.MainActivity
import com.bluelink.voice.R
import com.bluelink.voice.common.Constants

class VoiceCallService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var currentDeviceName: String = "Remote Device"

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BlueLink::VoiceCallWakeLock")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_CALL -> {
                currentDeviceName = intent.getStringExtra(EXTRA_DEVICE_NAME) ?: "Remote Device"
                acquireWakeLock()
                startForegroundWithNotification()
            }
            ACTION_STOP_CALL -> {
                releaseWakeLock()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            ACTION_END_CALL -> {
                (application as? BlueLinkApp)?.callManager?.endCall("Hung up from notification")
                releaseWakeLock()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            ACTION_TOGGLE_MUTE -> {
                (application as? BlueLinkApp)?.callManager?.toggleMute()
                updateNotification()
            }
            ACTION_TOGGLE_SPEAKER -> {
                (application as? BlueLinkApp)?.callManager?.toggleSpeaker()
                updateNotification()
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundWithNotification() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            startForeground(Constants.NOTIFICATION_ID, notification, type)
        } else {
            startForeground(Constants.NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification() {
        val notification = buildNotification()
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(Constants.NOTIFICATION_ID, notification)
    }

    private fun buildNotification(): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this, 0, openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val endCallIntent = Intent(this, VoiceCallService::class.java).apply {
            action = ACTION_END_CALL
        }
        val endCallPendingIntent = PendingIntent.getService(
            this, 1, endCallIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleMuteIntent = Intent(this, VoiceCallService::class.java).apply {
            action = ACTION_TOGGLE_MUTE
        }
        val toggleMutePendingIntent = PendingIntent.getService(
            this, 2, toggleMuteIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val callState = (application as? BlueLinkApp)?.callManager?.callState?.value
        val isMuted = (callState as? com.bluelink.voice.common.CallState.InCall)?.isMuted == true

        return NotificationCompat.Builder(this, Constants.NOTIFICATION_CHANNEL_ID)
            .setContentTitle("BlueLink Voice Call")
            .setContentText("Connected with $currentDeviceName")
            .setSmallIcon(android.R.drawable.stat_sys_phone_call)
            .setContentIntent(openPendingIntent)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                if (isMuted) "Unmute" else "Mute",
                toggleMutePendingIntent
            )
            .addAction(
                android.R.drawable.ic_menu_call,
                "End Call",
                endCallPendingIntent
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
                description = "Shows ongoing voice call status and actions"
                setSound(null, null)
                enableVibration(false)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld != true) {
            wakeLock?.acquire(2 * 60 * 60 * 1000L) // 2 hours max
        }
    }

    private fun releaseWakeLock() {
        if (wakeLock?.isHeld == true) {
            wakeLock?.release()
        }
    }

    override fun onDestroy() {
        releaseWakeLock()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START_CALL = "com.bluelink.voice.action.START_CALL"
        const val ACTION_STOP_CALL = "com.bluelink.voice.action.STOP_CALL"
        const val ACTION_END_CALL = "com.bluelink.voice.action.END_CALL"
        const val ACTION_TOGGLE_MUTE = "com.bluelink.voice.action.TOGGLE_MUTE"
        const val ACTION_TOGGLE_SPEAKER = "com.bluelink.voice.action.TOGGLE_SPEAKER"
        const val EXTRA_DEVICE_NAME = "extra_device_name"
    }
}
