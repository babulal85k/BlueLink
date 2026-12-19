package com.bluelink.voice.wear.screens

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.BluetoothSearching
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalScrollCaptureInProgress
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListHeaderDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.OutlinedButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TitleCard
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import androidx.wear.compose.ui.tooling.preview.WearPreviewFontScales
import androidx.compose.ui.platform.LocalContext
import com.bluelink.voice.calling.CallMode
import com.bluelink.voice.common.BlueLinkAppProvider
import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.common.BluetoothDeviceModel
import com.bluelink.voice.find.FindViewModel
import com.bluelink.voice.pro.wear.WearProSyncPayload
import com.bluelink.voice.security.AuthorizedDevice
import com.bluelink.voice.ui.viewmodel.VoiceCallViewModel
import com.bluelink.voice.wear.WearEditionConfig
import com.bluelink.voice.wear.theme.BlueLinkWearTheme
import com.bluelink.voice.wear.viewmodel.WearChatViewModel
import com.bluelink.voice.wear.wearProQuickSection

@Composable
fun WearHomeScreen(
    viewModel: VoiceCallViewModel,
    findViewModel: FindViewModel,
    chatViewModel: WearChatViewModel,
    onRequestPermissions: () -> Unit,
    onMakeVisible: () -> Unit,
    onOpenNearby: () -> Unit,
    onOpenPaired: () -> Unit,
    onOpenFind: () -> Unit,
    onOpenChat: () -> Unit,
    onOpenSecurity: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val isBluetoothEnabled by viewModel.isBluetoothEnabled.collectAsStateWithLifecycle()
    val isDiscovering by viewModel.isDiscovering.collectAsStateWithLifecycle()
    val pairedDevices by viewModel.pairedDevices.collectAsStateWithLifecycle()
    val discoveredDevices by viewModel.discoveredDevices.collectAsStateWithLifecycle()
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val hasPermissions by viewModel.hasPermissions.collectAsStateWithLifecycle()
    val callMode by viewModel.callMode.collectAsStateWithLifecycle()
    val isVerified by viewModel.isDeviceVerified.collectAsStateWithLifecycle()
    val verifiedDevices by viewModel.authorizedDevices.collectAsStateWithLifecycle()
    val findState by findViewModel.uiState.collectAsStateWithLifecycle()
    val unreadChatCount by chatViewModel.totalUnreadCount.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val proServices = (context.applicationContext as? BlueLinkAppProvider)?.proServices
    val syncedPayload: WearProSyncPayload? = if (proServices != null) {
        val synced by proServices.syncedWearPayload.collectAsStateWithLifecycle()
        synced
    } else {
        null
    }

    WearHomeContent(
        isBluetoothEnabled = isBluetoothEnabled,
        isDiscovering = isDiscovering,
        pairedCount = pairedDevices.size,
        discoveredCount = discoveredDevices.size,
        connectionState = connectionState,
        hasPermissions = hasPermissions,
        callMode = callMode,
        isVerified = isVerified,
        isFindSharingActive = findState.isSharingActive,
        findDistanceFormatted = findState.distanceFormatted,
        unreadChatCount = unreadChatCount,
        verifiedDevices = verifiedDevices,
        syncedPayload = syncedPayload,
        onQuickCallConnected = {
            (connectionState as? BluetoothConnectionState.Connected)?.device?.let { viewModel.startCall(it) }
        },
        onQuickPingConnected = {
            findViewModel.pingTrustedPeerDevice()
        },
        onConnectShortcut = { address, name ->
            viewModel.connectDevice(BluetoothDeviceModel(name = name, address = address, isBonded = true))
        },
        onRequestPermissions = onRequestPermissions,
        onScanClick = {
            if (!hasPermissions) {
                onRequestPermissions()
            } else {
                if (!isDiscovering) viewModel.startDiscovery()
                onOpenNearby()
            }
        },
        onMakeVisible = onMakeVisible,
        onOpenNearby = onOpenNearby,
        onOpenPaired = onOpenPaired,
        onOpenFind = onOpenFind,
        onOpenChat = onOpenChat,
        onOpenSecurity = onOpenSecurity,
        onOpenSettings = onOpenSettings
    )
}

@Composable
fun WearHomeContent(
    isBluetoothEnabled: Boolean,
    isDiscovering: Boolean,
    pairedCount: Int,
    discoveredCount: Int,
    connectionState: BluetoothConnectionState,
    hasPermissions: Boolean,
    callMode: CallMode,
    isVerified: Boolean,
    isFindSharingActive: Boolean,
    findDistanceFormatted: String,
    unreadChatCount: Int,
    verifiedDevices: List<AuthorizedDevice> = emptyList(),
    syncedPayload: WearProSyncPayload? = null,
    onQuickCallConnected: () -> Unit = {},
    onQuickPingConnected: () -> Unit = {},
    onConnectShortcut: (address: String, name: String) -> Unit = { _, _ -> },
    onRequestPermissions: () -> Unit,
    onScanClick: () -> Unit,
    onMakeVisible: () -> Unit,
    onOpenNearby: () -> Unit,
    onOpenPaired: () -> Unit,
    onOpenFind: () -> Unit,
    onOpenChat: () -> Unit,
    onOpenSecurity: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    ScreenScaffold(
        scrollState = listState,
        scrollIndicator = {
            if (!LocalScrollCaptureInProgress.current) {
                ScrollIndicator(state = listState)
            }
        },
        edgeButton = {
            EdgeButton(
                onClick = onScanClick,
                modifier = Modifier.scrollable(
                    listState,
                    orientation = Orientation.Vertical,
                    reverseDirection = true,
                    overscrollEffect = rememberOverscrollEffect()
                )
            ) {
                Text(
                    text = if (isDiscovering) "Scanning..." else "Scan Nearby",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    ) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                        .minimumVerticalContentPadding(ListHeaderDefaults.minimumTopListContentPadding),
                    transformation = SurfaceTransformation(transformationSpec)
                ) {
                    Text(
                        text = WearEditionConfig.DISPLAY_NAME,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            wearProQuickSection(
                transformationSpec = transformationSpec,
                connectionState = connectionState,
                isVerified = isVerified,
                verifiedDevices = verifiedDevices,
                syncedPayload = syncedPayload,
                onQuickCallConnected = onQuickCallConnected,
                onQuickPingConnected = onQuickPingConnected,
                onConnectShortcut = onConnectShortcut
            )

            if (!hasPermissions) {
                item {
                    Button(
                        onClick = onRequestPermissions,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        ),
                        icon = {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize)
                            )
                        },
                        label = {
                            Text(
                                text = "Grant Permissions",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        secondaryLabel = {
                            Text(
                                text = "Bluetooth & Mic needed",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(transformationSpec)
                    )
                }
            }

            if (!isBluetoothEnabled) {
                item {
                    TitleCard(
                        title = {
                            Text(
                                text = "Bluetooth Off",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        subtitle = {
                            Text(
                                text = "Turn on Bluetooth in watch settings",
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            titleColor = MaterialTheme.colorScheme.onErrorContainer,
                            subtitleColor = MaterialTheme.colorScheme.onErrorContainer
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                            .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(transformationSpec)
                    )
                }
            }

            item {
                val (statusTitle, statusSubtitle) = when (connectionState) {
                    is BluetoothConnectionState.Connected ->
                        "Connected" to connectionState.device.name.ifBlank { connectionState.device.address }
                    is BluetoothConnectionState.Connecting ->
                        "Connecting" to connectionState.deviceName.ifBlank { connectionState.address }
                    is BluetoothConnectionState.Listening ->
                        "Listening" to "Ready for voice, video & chat"
                    is BluetoothConnectionState.Disconnected ->
                        (if (isBluetoothEnabled) "Ready" else "Offline") to "Direct RFCOMM Offline"
                }

                TitleCard(
                    onClick = onOpenPaired,
                    title = {
                        Text(
                            text = statusTitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    subtitle = {
                        Text(
                            text = statusSubtitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    time = {
                        Icon(
                            imageVector = when {
                                !isBluetoothEnabled -> Icons.Default.BluetoothDisabled
                                connectionState is BluetoothConnectionState.Connected -> Icons.Default.BluetoothConnected
                                else -> Icons.Default.Bluetooth
                            },
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                        .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(transformationSpec)
                )
            }

            item {
                Button(
                    onClick = onOpenFind,
                    colors = if (isFindSharingActive) {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.tertiary,
                            contentColor = MaterialTheme.colorScheme.onTertiary
                        )
                    } else {
                        ButtonDefaults.buttonColors()
                    },
                    icon = {
                        Icon(
                            imageVector = Icons.Default.MyLocation,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize)
                        )
                    },
                    label = {
                        Text(
                            text = "Find Friends",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    secondaryLabel = {
                        val subtitle = when {
                            isFindSharingActive && findDistanceFormatted != "--" -> "Live • $findDistanceFormatted"
                            isFindSharingActive -> "GPS sharing active"
                            else -> "Compass & proximity"
                        }
                        Text(
                            text = subtitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                        .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(transformationSpec)
                )
            }

            item {
                FilledTonalButton(
                    onClick = onOpenChat,
                    colors = if (unreadChatCount > 0) {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    } else {
                        ButtonDefaults.filledTonalButtonColors()
                    },
                    icon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Chat,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize)
                        )
                    },
                    label = {
                        Text(
                            text = "Encrypted Chat",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    secondaryLabel = {
                        Text(
                            text = if (unreadChatCount > 0) "$unreadChatCount unread" else "Offline messages",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                        .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(transformationSpec)
                )
            }

            item {
                Button(
                    onClick = onOpenNearby,
                    icon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.BluetoothSearching,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize)
                        )
                    },
                    label = {
                        Text(
                            text = "Nearby Devices",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    secondaryLabel = {
                        Text(
                            text = if (isDiscovering) "Scanning ($discoveredCount)" else "$discoveredCount found",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                        .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(transformationSpec)
                )
            }

            item {
                FilledTonalButton(
                    onClick = onOpenPaired,
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Devices,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize)
                        )
                    },
                    label = {
                        Text(
                            text = "Paired Devices",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    secondaryLabel = {
                        Text(
                            text = "$pairedCount paired",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                        .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(transformationSpec)
                )
            }

            item {
                OutlinedButton(
                    onClick = onMakeVisible,
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Visibility,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize)
                        )
                    },
                    label = {
                        Text(
                            text = "Make Visible",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    secondaryLabel = {
                        Text(
                            text = "Allow peers to find watch",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                        .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(transformationSpec)
                )
            }

            item {
                FilledTonalButton(
                    onClick = onOpenSecurity,
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize)
                        )
                    },
                    label = {
                        Text(
                            text = "Security",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    secondaryLabel = {
                        Text(
                            text = if (isVerified) "Peer Verified" else "SAS Fingerprint",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                        .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(transformationSpec)
                )
            }

            item {
                FilledTonalButton(
                    onClick = onOpenSettings,
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize)
                        )
                    },
                    label = {
                        Text(
                            text = "Settings",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    secondaryLabel = {
                        Text(
                            text = if (callMode == CallMode.PUSH_TO_TALK) "Push-to-Talk" else "Full-Duplex",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                        .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(transformationSpec)
                )
            }
        }
    }
}

@WearPreviewDevices
@WearPreviewFontScales
@Composable
private fun WearHomePreview() {
    BlueLinkWearTheme {
        AppScaffold {
            WearHomeContent(
                isBluetoothEnabled = true,
                isDiscovering = false,
                pairedCount = 2,
                discoveredCount = 1,
                connectionState = BluetoothConnectionState.Listening,
                hasPermissions = true,
                callMode = CallMode.FULL_DUPLEX,
                isVerified = false,
                isFindSharingActive = true,
                findDistanceFormatted = "42 m",
                unreadChatCount = 2,
                onRequestPermissions = {},
                onScanClick = {},
                onMakeVisible = {},
                onOpenNearby = {},
                onOpenPaired = {},
                onOpenFind = {},
                onOpenChat = {},
                onOpenSecurity = {},
                onOpenSettings = {}
            )
        }
    }
}
