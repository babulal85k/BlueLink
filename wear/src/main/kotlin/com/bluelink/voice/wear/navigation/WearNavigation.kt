package com.bluelink.voice.wear.navigation

import android.app.Activity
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.ConfirmationDialog
import androidx.wear.compose.material3.ConfirmationDialogDefaults
import androidx.wear.compose.material3.Text
import androidx.wear.compose.navigation3.rememberSwipeDismissableSceneStrategy
import com.bluelink.voice.common.BlueLinkAppProvider
import com.bluelink.voice.common.CallState
import com.bluelink.voice.find.FindViewModel
import com.bluelink.voice.find.FindViewModelFactory
import com.bluelink.voice.permissions.PermissionManager
import com.bluelink.voice.ui.viewmodel.VoiceCallViewModel
import com.bluelink.voice.ui.viewmodel.VoiceCallViewModelFactory
import com.bluelink.voice.wear.WearMainActivity
import com.bluelink.voice.wear.screens.WearActiveCallScreen
import com.bluelink.voice.wear.screens.WearChatScreen
import com.bluelink.voice.wear.screens.WearFindScreen
import com.bluelink.voice.wear.screens.WearHomeScreen
import com.bluelink.voice.wear.screens.WearIncomingCallScreen
import com.bluelink.voice.wear.screens.WearNearbyDevicesScreen
import com.bluelink.voice.wear.screens.WearOnboardingScreen
import com.bluelink.voice.wear.screens.WearOutgoingCallScreen
import com.bluelink.voice.wear.screens.WearPairedDevicesScreen
import com.bluelink.voice.wear.screens.WearSecurityScreen
import com.bluelink.voice.wear.screens.WearSettingsScreen
import com.bluelink.voice.wear.viewmodel.WearChatViewModel
import com.bluelink.voice.wear.viewmodel.WearChatViewModelFactory
import kotlinx.coroutines.delay

@Composable
fun WearBlueLinkApp() {
    val context = LocalContext.current
    val activity = context as? Activity
    val app = context.applicationContext as BlueLinkAppProvider
    val viewModel: VoiceCallViewModel = viewModel(factory = VoiceCallViewModelFactory(app))
    val findViewModel: FindViewModel = viewModel(factory = FindViewModelFactory(app))
    val chatViewModel: WearChatViewModel = viewModel(factory = WearChatViewModelFactory(app))

    val callState by viewModel.callState.collectAsStateWithLifecycle()
    val callStats by viewModel.callStatistics.collectAsStateWithLifecycle()
    val callMode by viewModel.callMode.collectAsStateWithLifecycle()
    val pttState by viewModel.pttState.collectAsStateWithLifecycle()
    val hasCompletedOnboarding by viewModel.hasCompletedOnboarding.collectAsStateWithLifecycle()

    var statusNotice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        viewModel.userMessage.collect { msg ->
            statusNotice = msg
        }
    }

    LaunchedEffect(Unit) {
        findViewModel.userEvents.collect { msg ->
            statusNotice = msg
        }
    }

    LaunchedEffect(Unit) {
        chatViewModel.events.collect { msg ->
            statusNotice = msg
        }
    }

    LaunchedEffect(statusNotice) {
        if (statusNotice != null) {
            delay(2600L)
            statusNotice = null
        }
    }

    var showInitialLocationDisclosure by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.updatePermissionStatus(context)
        findViewModel.refreshPermissionsAndProviders()
    }

    val requestAppPermissions: () -> Unit = {
        if (PermissionManager.requiresLocationForInitialPermissions() &&
            !PermissionManager.hasLocationPermissions(context)
        ) {
            showInitialLocationDisclosure = true
        } else {
            permissionLauncher.launch(PermissionManager.getRequiredPermissions())
        }
    }

    LaunchedEffect(hasCompletedOnboarding) {
        viewModel.updatePermissionStatus(context)
        findViewModel.refreshPermissionsAndProviders()
        if (hasCompletedOnboarding && !PermissionManager.hasAllPermissions(context)) {
            requestAppPermissions()
        }
    }

    LaunchedEffect(callState) {
        val wearActivity = activity as? WearMainActivity
        wearActivity?.updateLockScreenVisibility(callState is CallState.Incoming || callState is CallState.InCall)
    }

    // Declare a single AppScaffold at the root so TimeText and transitions remain consistent.
    AppScaffold(modifier = Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = callState,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "WearCallStateTransition",
            modifier = Modifier.fillMaxSize()
        ) { state ->
            when (state) {
                is CallState.InCall -> {
                    WearActiveCallScreen(
                        callState = state,
                        callStatistics = callStats,
                        callMode = callMode,
                        pttState = pttState,
                        onMuteToggle = { viewModel.toggleMute() },
                        onSpeakerToggle = { viewModel.toggleSpeaker() },
                        onEndCall = { viewModel.endCall() },
                        onPttPress = { viewModel.startPttTalking() },
                        onPttRelease = { viewModel.stopPttTalking() },
                        incomingVideoFrames = viewModel.incomingVideoFrames
                    )
                }

                is CallState.Incoming -> {
                    WearIncomingCallScreen(
                        callState = state,
                        onAccept = { viewModel.acceptCall() },
                        onReject = { viewModel.rejectCall() }
                    )
                }

                is CallState.Outgoing -> {
                    WearOutgoingCallScreen(
                        callState = state,
                        onCancel = { viewModel.endCall() }
                    )
                }

                is CallState.Idle,
                is CallState.Ended -> {
                    if (!hasCompletedOnboarding) {
                        WearOnboardingScreen(
                            onFinish = { viewModel.completeOnboarding() }
                        )
                    } else {
                        val backStack = rememberNavBackStack(WearHomeRoute)
                        NavDisplay(
                            backStack = backStack,
                            onBack = { backStack.removeLastOrNull() },
                            sceneStrategy = rememberSwipeDismissableSceneStrategy(),
                            entryProvider = entryProvider {
                                entry<WearHomeRoute> {
                                    WearHomeScreen(
                                        viewModel = viewModel,
                                        findViewModel = findViewModel,
                                        chatViewModel = chatViewModel,
                                        onRequestPermissions = requestAppPermissions,
                                        onMakeVisible = {
                                            activity?.let { viewModel.requestDiscoverable(it) }
                                        },
                                        onOpenNearby = { backStack.add(WearNearbyDevicesRoute) },
                                        onOpenPaired = { backStack.add(WearPairedDevicesRoute) },
                                        onOpenFind = { backStack.add(WearFindRoute) },
                                        onOpenChat = { backStack.add(WearChatRoute) },
                                        onOpenSecurity = { backStack.add(WearSecurityRoute) },
                                        onOpenSettings = { backStack.add(WearSettingsRoute) }
                                    )
                                }

                                entry<WearNearbyDevicesRoute> {
                                    WearNearbyDevicesScreen(
                                        viewModel = viewModel,
                                        onRequestPermissions = requestAppPermissions,
                                        onOpenContactChat = { device ->
                                            chatViewModel.selectPeer(device)
                                            backStack.add(WearChatRoute)
                                        }
                                    )
                                }

                                entry<WearPairedDevicesRoute> {
                                    WearPairedDevicesScreen(
                                        viewModel = viewModel,
                                        chatViewModel = chatViewModel,
                                        onOpenContactChat = { device ->
                                            chatViewModel.selectPeer(device)
                                            backStack.add(WearChatRoute)
                                        }
                                    )
                                }

                                entry<WearFindRoute> {
                                    WearFindScreen(
                                        viewModel = findViewModel
                                    )
                                }

                                entry<WearChatRoute> {
                                    WearChatScreen(
                                        viewModel = chatViewModel
                                    )
                                }

                                entry<WearSecurityRoute> {
                                    WearSecurityScreen(
                                        viewModel = viewModel
                                    )
                                }

                                entry<WearSettingsRoute> {
                                    WearSettingsScreen(
                                        viewModel = viewModel
                                    )
                                }
                            }
                        )
                    }
                }
            }
        }

        val currentNotice = statusNotice
        ConfirmationDialog(
            visible = currentNotice != null,
            onDismissRequest = { statusNotice = null },
            text = { Text(currentNotice.orEmpty()) }
        ) {
            ConfirmationDialogDefaults.GenericFailureIcon()
        }

        AlertDialog(
            visible = showInitialLocationDisclosure,
            onDismissRequest = { showInitialLocationDisclosure = false },
            title = { Text("Permissions Info") },
            text = {
                Text(
                    "BlueLink uses Mic and Bluetooth for offline calls. Android 10–11 also requires Location permission to scan nearby Bluetooth devices. Zero data leaves your watch."
                )
            },
            confirmButton = {
                AlertDialogDefaults.ConfirmButton(
                    onClick = {
                        showInitialLocationDisclosure = false
                        permissionLauncher.launch(PermissionManager.getRequiredPermissions())
                    }
                )
            },
            dismissButton = {
                AlertDialogDefaults.DismissButton(
                    onClick = { showInitialLocationDisclosure = false }
                )
            }
        )
    }
}
