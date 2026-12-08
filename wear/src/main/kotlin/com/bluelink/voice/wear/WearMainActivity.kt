package com.bluelink.voice.wear

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.wear.compose.foundation.LocalAmbientModeManager
import androidx.wear.compose.foundation.rememberAmbientModeManager
import com.bluelink.voice.common.BlueLinkAppProvider
import com.bluelink.voice.service.BluetoothServerService
import com.bluelink.voice.service.IncomingCallNotifier
import com.bluelink.voice.service.VoiceCallService
import com.bluelink.voice.wear.navigation.WearBlueLinkApp
import com.bluelink.voice.wear.theme.BlueLinkWearTheme

class WearMainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIncomingCallIntent(intent)

        setContent {
            val ambientModeManager = rememberAmbientModeManager()
            CompositionLocalProvider(LocalAmbientModeManager provides ambientModeManager) {
                BlueLinkWearTheme {
                    WearBlueLinkApp()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingCallIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        IncomingCallNotifier.isAppInForeground = true
        BluetoothServerService.startIfAllowed(this)
    }

    override fun onStop() {
        IncomingCallNotifier.isAppInForeground = false
        super.onStop()
    }

    private fun handleIncomingCallIntent(intent: Intent?) {
        if (intent == null) return
        val appProvider = application as? BlueLinkAppProvider
        when (intent.action) {
            VoiceCallService.ACTION_ANSWER_CALL -> {
                appProvider?.callManager?.acceptIncomingCall()
            }
            VoiceCallService.ACTION_REJECT_CALL -> {
                appProvider?.callManager?.rejectIncomingCall()
            }
        }
        if (intent.getBooleanExtra(VoiceCallService.EXTRA_INCOMING_CALL, false)) {
            updateLockScreenVisibility(true)
        }
    }

    fun updateLockScreenVisibility(showOverLockScreen: Boolean) {
        setShowWhenLocked(showOverLockScreen)
        setTurnScreenOn(showOverLockScreen)
    }
}
