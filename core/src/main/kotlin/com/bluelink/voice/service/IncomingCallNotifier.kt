package com.bluelink.voice.service

import android.app.ActivityOptions
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import com.bluelink.voice.common.BlueLinkAppProvider
import com.bluelink.voice.common.BluetoothDeviceModel
import com.bluelink.voice.common.Constants
import com.bluelink.voice.permissions.PermissionManager

object IncomingCallNotifier {
    private const val TAG = "IncomingCallNotifier"

    @Volatile
    var isAppInForeground: Boolean = false

    fun showIncomingCall(
        context: Context,
        device: BluetoothDeviceModel,
        isVideoCall: Boolean = false
    ) {
        val appContext = context.applicationContext
        createIncomingCallChannel(appContext)

        val callerName = device.name.ifBlank { "Bluetooth Caller" }
        val appProvider = appContext as? BlueLinkAppProvider
        val activityClass = appProvider?.launchActivityClass

        val launchIntent = if (activityClass != null) {
            Intent(appContext, activityClass)
        } else {
            appContext.packageManager.getLaunchIntentForPackage(appContext.packageName)
        }?.apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            putExtra(VoiceCallService.EXTRA_INCOMING_CALL, true)
        }

        if (launchIntent != null) {
            postIncomingCallNotification(appContext, callerName, isVideoCall, launchIntent, activityClass)

            if (!isAppInForeground) {
                try {
                    appContext.startActivity(launchIntent)
                } catch (e: Exception) {
                    Log.w(TAG, "Unable to launch incoming call UI directly from background: ${e.message}")
                }
            }
        }
    }

    private fun postIncomingCallNotification(
        context: Context,
        callerName: String,
        isVideoCall: Boolean,
        launchIntent: Intent,
        activityClass: Class<*>?
    ) {
        if (!PermissionManager.hasNotificationPermission(context)) {
            Log.w(TAG, "POST_NOTIFICATIONS not granted; cannot post incoming call notification")
            return
        }

        val optionsBundle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            ActivityOptions.makeBasic()
                .setPendingIntentCreatorBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE
                )
                .toBundle()
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            ActivityOptions.makeBasic()
                .setPendingIntentCreatorBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                )
                .toBundle()
        } else {
            null
        }

        val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        val fullScreenPendingIntent = PendingIntent.getActivity(
            context,
            101,
            launchIntent,
            pendingFlags,
            optionsBundle
        )

        val answerIntent = if (activityClass != null) {
            Intent(context, activityClass)
        } else {
            Intent(launchIntent)
        }.apply {
            action = VoiceCallService.ACTION_ANSWER_CALL
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            putExtra(VoiceCallService.EXTRA_INCOMING_CALL, true)
        }

        val answerPendingIntent = PendingIntent.getActivity(
            context,
            102,
            answerIntent,
            pendingFlags,
            optionsBundle
        )

        val declineIntent = Intent(context, CallActionReceiver::class.java).apply {
            action = VoiceCallService.ACTION_REJECT_CALL
        }
        val declinePendingIntent = PendingIntent.getBroadcast(
            context,
            103,
            declineIntent,
            pendingFlags
        )

        val caller = Person.Builder()
            .setName(callerName)
            .setImportant(true)
            .build()

        val notification = NotificationCompat.Builder(context, Constants.INCOMING_CALL_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_phone_call)
            .setContentTitle(if (isVideoCall) "Incoming BlueLink Video Call" else "Incoming BlueLink Call")
            .setContentText(callerName)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(fullScreenPendingIntent)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .setStyle(
                NotificationCompat.CallStyle.forIncomingCall(
                    caller,
                    declinePendingIntent,
                    answerPendingIntent
                )
            )
            .addPerson(caller)
            .build()

        try {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(Constants.INCOMING_CALL_NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            Log.e(TAG, "Failed to post incoming call notification", e)
        }
    }

    fun cancelIncomingCall(context: Context) {
        val manager = context.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        manager?.cancel(Constants.INCOMING_CALL_NOTIFICATION_ID)
    }

    private fun createIncomingCallChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(Constants.INCOMING_CALL_CHANNEL_ID) != null) return

            val ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val channel = NotificationChannel(
                Constants.INCOMING_CALL_CHANNEL_ID,
                "Incoming Voice Calls",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Full-screen alerts and ringtone for incoming BlueLink calls"
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                setSound(ringtoneUri, audioAttributes)
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 800, 400, 800, 400)
            }
            manager.createNotificationChannel(channel)
        }
    }
}
