package com.bluelink.voice

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bluelink.voice.common.BlueLinkAppProvider
import com.bluelink.voice.common.CallState
import com.bluelink.voice.permissions.PermissionManager
import com.bluelink.voice.ui.screens.ActiveCallScreen
import com.bluelink.voice.ui.screens.HomeScreen
import com.bluelink.voice.ui.screens.IncomingCallDialog
import com.bluelink.voice.ui.screens.OnboardingTutorialScreen
import com.bluelink.voice.ui.screens.OutgoingCallScreen
import com.bluelink.voice.ui.viewmodel.VoiceCallViewModel
import com.bluelink.voice.ui.viewmodel.VoiceCallViewModelFactory

@Composable
fun MainNavigation(
    openFindOnLaunch: Boolean = false,
    onFindLaunchConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    val app = context.applicationContext as BlueLinkAppProvider
    val viewModel: VoiceCallViewModel = viewModel(factory = VoiceCallViewModelFactory(app))

    val callState by viewModel.callState.collectAsStateWithLifecycle()
    val callStats by viewModel.callStatistics.collectAsStateWithLifecycle()
    val callMode by viewModel.callMode.collectAsStateWithLifecycle()
    val pttState by viewModel.pttState.collectAsStateWithLifecycle()
    val hasCompletedOnboarding by viewModel.hasCompletedOnboarding.collectAsStateWithLifecycle()

    var showFindDuringCall by remember { mutableStateOf(false) }
    var requestedTab by remember { mutableStateOf<Int?>(null) }
    var openChatRequested by remember { mutableStateOf(false) }
    var showLocationDisclosure by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.updatePermissionStatus(context)
    }

    val requestAppPermissions: () -> Unit = {
        if (PermissionManager.requiresLocationForInitialPermissions() &&
            !PermissionManager.hasLocationPermissions(context)
        ) {
            showLocationDisclosure = true
        } else {
            permissionLauncher.launch(PermissionManager.getRequiredPermissions())
        }
    }

    LaunchedEffect(hasCompletedOnboarding) {
        viewModel.updatePermissionStatus(context)
        if (hasCompletedOnboarding && !PermissionManager.hasAllPermissions(context)) {
            requestAppPermissions()
        }
    }

    LaunchedEffect(openFindOnLaunch) {
        if (openFindOnLaunch) {
            requestedTab = 1
            if (callState is CallState.InCall) {
                showFindDuringCall = true
            }
            onFindLaunchConsumed()
        }
    }

    LaunchedEffect(callState) {
        val activity = context as? android.app.Activity
        val showOverLockScreen = callState is CallState.Incoming || callState is CallState.InCall
        activity?.setShowWhenLocked(showOverLockScreen)
        activity?.setTurnScreenOn(showOverLockScreen)
        if (callState !is CallState.InCall) {
            showFindDuringCall = false
            openChatRequested = false
        }
    }

    AnimatedContent(
        targetState = callState to showFindDuringCall,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "CallStateNavigation",
        modifier = Modifier.fillMaxSize()
    ) { (state, findOverlayDuringCall) ->
        when (state) {
            is CallState.InCall -> {
                if (findOverlayDuringCall) {
                    HomeScreen(
                        viewModel = viewModel,
                        onRequestPermissions = requestAppPermissions,
                        requestedTab = requestedTab ?: 1,
                        onConsumeRequestedTab = { requestedTab = null },
                        openChatRequested = openChatRequested,
                        onConsumeOpenChat = { openChatRequested = false },
                        activeCallState = state,
                        onReturnToActiveCall = { showFindDuringCall = false }
                    )
                } else {
                    ActiveCallScreen(
                        callState = state,
                        callStatistics = callStats,
                        callMode = callMode,
                        pttState = pttState,
                        onMuteToggle = { viewModel.toggleMute() },
                        onSpeakerToggle = { viewModel.toggleSpeaker() },
                        onEndCall = { viewModel.endCall() },
                        onPttPress = { viewModel.startPttTalking() },
                        onPttRelease = { viewModel.stopPttTalking() },
                        onOpenFind = {
                            requestedTab = 1
                            showFindDuringCall = true
                        },
                        onOpenChat = {
                            openChatRequested = true
                            showFindDuringCall = true
                        },
                        onToggleVideo = { viewModel.toggleLocalVideo() },
                        onSwitchCamera = { viewModel.toggleCameraFacing() },
                        incomingVideoFrames = viewModel.incomingVideoFrames,
                        onSendVideoFrame = { w, h, rot, bytes ->
                            viewModel.sendVideoFrame(w, h, rot, bytes)
                        },
                        isVideoBackpressured = { viewModel.isVideoBackpressured() }
                    )
                }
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
                if (!hasCompletedOnboarding) {
                    OnboardingTutorialScreen(
                        onFinish = {
                            viewModel.completeOnboarding()
                        }
                    )
                } else {
                    HomeScreen(
                        viewModel = viewModel,
                        onRequestPermissions = requestAppPermissions,
                        requestedTab = requestedTab,
                        onConsumeRequestedTab = { requestedTab = null }
                    )
                }
            }
        }
    }

    if (showLocationDisclosure) {
        AlertDialog(
            onDismissRequest = { showLocationDisclosure = false },
            title = { Text("Permissions Disclosure", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("BlueLink requests the following permissions to enable offline peer-to-peer calling:")
                    Text("• Microphone: Captures live voice audio during calls.")
                    Text("• Bluetooth & Location (Android 10–11): Android requires Location access on this OS version to scan for nearby Bluetooth devices, and Find Friends uses GPS offline only when you start location sharing.")
                    Text("BlueLink works 100% offline. No location, audio, or personal data is ever uploaded to servers.")
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showLocationDisclosure = false
                        permissionLauncher.launch(PermissionManager.getRequiredPermissions())
                    }
                ) {
                    Text("Continue")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLocationDisclosure = false }) {
                    Text("Not Now")
                }
            }
        )
    }
}
