package com.bluelink.voice

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import com.bluelink.voice.common.BlueLinkAppProvider
import com.bluelink.voice.service.BluetoothServerService
import com.bluelink.voice.service.FindLocationService
import com.bluelink.voice.service.IncomingCallNotifier
import com.bluelink.voice.service.VoiceCallService
import com.bluelink.voice.ui.theme.BlueLinkTheme

class MainActivity : ComponentActivity() {
  private val openFindOnLaunch = mutableStateOf(false)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    handleIncomingCallIntent(intent)

    enableEdgeToEdge()
    setContent {
      BlueLinkTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
          MainNavigation(
            openFindOnLaunch = openFindOnLaunch.value,
            onFindLaunchConsumed = { openFindOnLaunch.value = false }
          )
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
    if (intent.getBooleanExtra(FindLocationService.EXTRA_OPEN_FIND_TAB, false)) {
      openFindOnLaunch.value = true
    }
  }

  fun updateLockScreenVisibility(showOverLockScreen: Boolean) {
    setShowWhenLocked(showOverLockScreen)
    setTurnScreenOn(showOverLockScreen)
  }
}
