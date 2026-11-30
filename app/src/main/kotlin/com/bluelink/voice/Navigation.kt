package com.bluelink.voice

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bluelink.voice.common.CallState
import com.bluelink.voice.permissions.PermissionManager
import com.bluelink.voice.ui.screens.ActiveCallScreen
import com.bluelink.voice.ui.screens.HomeScreen
import com.bluelink.voice.ui.screens.IncomingCallDialog
import com.bluelink.voice.ui.screens.OutgoingCallScreen
import com.bluelink.voice.ui.viewmodel.VoiceCallViewModel
import com.bluelink.voice.ui.viewmodel.VoiceCallViewModelFactory

@Composable
fun MainNavigation() {
    val context = LocalContext.current
    val app = context.applicationContext as BlueLinkApp
    val viewModel: VoiceCallViewModel = viewModel(factory = VoiceCallViewModelFactory(app))

    val callState by viewModel.callState.collectAsStateWithLifecycle()
    val callStats by viewModel.callStatistics.collectAsStateWithLifecycle()
    val callMode by viewModel.callMode.collectAsStateWithLifecycle()
    val pttState by viewModel.pttState.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.updatePermissionStatus(context)
    }

    LaunchedEffect(Unit) {
        viewModel.updatePermissionStatus(context)
        if (!PermissionManager.hasAllPermissions(context)) {
            permissionLauncher.launch(PermissionManager.getRequiredPermissions())
        }
    }

    AnimatedContent(
        targetState = callState,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "CallStateNavigation",
        modifier = Modifier.fillMaxSize()
    ) { state ->
        when (state) {
            is CallState.InCall -> {
                ActiveCallScreen(
                    callState = state,
                    callStatistics = callStats,
                    callMode = callMode,
                    pttState = pttState,
                    onMuteToggle = { viewModel.toggleMute() },
                    onSpeakerToggle = { viewModel.toggleSpeaker() },
                    onEndCall = { viewModel.endCall() },
                    onPttPress = { viewModel.startPttTalking() },
                    onPttRelease = { viewModel.stopPttTalking() }
                )
            }
            is CallState.Incoming -> {
                IncomingCallDialog(
                    callState = state,
                    onAccept = { viewModel.acceptCall() },
                    onReject = { viewModel.rejectCall() }
                )
            }
            is CallState.Outgoing -> {
                OutgoingCallScreen(
                    callState = state,
                    onCancel = { viewModel.endCall() }
                )
            }
            is CallState.Idle,
            is CallState.Ended -> {
                HomeScreen(
                    viewModel = viewModel,
                    onRequestPermissions = {
                        permissionLauncher.launch(PermissionManager.getRequiredPermissions())
                    }
                )
            }
        }
    }
}
