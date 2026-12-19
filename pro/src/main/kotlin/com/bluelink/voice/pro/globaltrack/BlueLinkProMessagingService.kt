package com.bluelink.voice.pro.globaltrack

import android.util.Log
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * BlueLink Pro-only FCM receiver for Global Track high-priority alerts (Lost Device ping,
 * Pro-to-Pro tracking invitations, and geofence alerts).
 * Strictly absent from BlueLink Free.
 */
class BlueLinkProMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.i(TAG, "BlueLink Pro FCM token refreshed")
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val alertType = message.data["type"] ?: return
        Log.i(TAG, "Received BlueLink Pro Global Track alert: $alertType")
    }

    companion object {
        private const val TAG = "BlueLinkProFCM"
    }
}
