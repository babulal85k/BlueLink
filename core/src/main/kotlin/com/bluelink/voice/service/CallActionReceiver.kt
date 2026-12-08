package com.bluelink.voice.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.bluelink.voice.common.BlueLinkAppProvider

/**
 * Internal (non-exported) receiver for notification call actions so third-party apps
 * cannot spoof incoming-call rejection broadcasts.
 */
class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == VoiceCallService.ACTION_REJECT_CALL) {
            IncomingCallNotifier.cancelIncomingCall(context)
            (context.applicationContext as? BlueLinkAppProvider)?.callManager?.rejectIncomingCall()
        }
    }
}
