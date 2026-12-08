package com.bluelink.voice.wear.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalScrollCaptureInProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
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
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TitleCard
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import androidx.wear.compose.ui.tooling.preview.WearPreviewFontScales
import com.bluelink.voice.calling.CallMode
import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.common.BluetoothDeviceModel
import com.bluelink.voice.compass.CompassAccuracy
import com.bluelink.voice.compass.CompassState
import com.bluelink.voice.find.FindUiState
import com.bluelink.voice.find.FindViewModel
import com.bluelink.voice.location.SharingConsentState
import com.bluelink.voice.permissions.PermissionManager
import com.bluelink.voice.proximity.ProximityAlertSettings
import com.bluelink.voice.proximity.ProximityState
import com.bluelink.voice.proximity.SignalQuality
import com.bluelink.voice.wear.theme.BlueLinkWearTheme
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun WearFindScreen(
    viewModel: FindViewModel
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissionsAndProviders()
    }

    DisposableEffect(viewModel) {
        viewModel.onScreenStarted()
        onDispose {
            viewModel.onScreenStopped()
        }
    }

    WearFindContent(
        uiState = uiState,
        onGrantLocation = { permissionLauncher.launch(PermissionManager.getFindPermissions()) },
        onSelectFriend = { viewModel.selectFriend(it) },
        onConnect = { viewModel.connectSelectedFriend() },
        onApprovePeer = { viewModel.approvePeerAuthorization() },
        onStartSharing = { viewModel.startLocationSharing() },
        onStopSharing = { viewModel.stopLocationSharing() },
        onAcceptIncomingShare = { viewModel.acceptIncomingShareRequest() },
        onDeclineIncomingShare = { viewModel.declineIncomingShareRequest() },
        onRefreshLocation = { viewModel.refreshLocation() },
        onPingFriend = { viewModel.pingTrustedPeerDevice() },
        onToggleSoundAlerts = { viewModel.toggleSoundAlerts() },
        onStartCall = { viewModel.startVoiceCallWithSelected(CallMode.FULL_DUPLEX) }
    )
}

@Composable
fun WearFindContent(
    uiState: FindUiState,
    onGrantLocation: () -> Unit,
    onSelectFriend: (BluetoothDeviceModel) -> Unit,
    onConnect: () -> Unit,
    onApprovePeer: () -> Unit,
    onStartSharing: () -> Unit,
    onStopSharing: () -> Unit,
    onAcceptIncomingShare: () -> Unit,
    onDeclineIncomingShare: () -> Unit,
    onRefreshLocation: () -> Unit,
    onPingFriend: () -> Unit,
    onToggleSoundAlerts: () -> Unit,
    onStartCall: () -> Unit
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    var showPeerPicker by remember { mutableStateOf(false) }
    var showLocationDisclosure by remember { mutableStateOf(false) }

    val isConnected = uiState.connectionState is BluetoothConnectionState.Connected
    val edgeLabel = when {
        !uiState.hasLocationPermission -> "Grant GPS"
        !isConnected -> "Connect"
        uiState.isSharingActive -> "Stop Share"
        else -> "Share GPS"
    }
    val onEdgeClick: () -> Unit = when {
        !uiState.hasLocationPermission -> {
            { showLocationDisclosure = true }
        }
        !isConnected -> onConnect
        uiState.isSharingActive -> onStopSharing
        else -> onStartSharing
    }

    ScreenScaffold(
        scrollState = listState,
        scrollIndicator = {
            if (!LocalScrollCaptureInProgress.current) {
                ScrollIndicator(state = listState)
            }
        },
        edgeButton = {
            EdgeButton(
                onClick = onEdgeClick,
                colors = if (uiState.isSharingActive) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                } else {
                    ButtonDefaults.buttonColors()
                },
                modifier = Modifier.scrollable(
                    listState,
                    orientation = Orientation.Vertical,
                    reverseDirection = true,
                    overscrollEffect = rememberOverscrollEffect()
                )
            ) {
                Text(
                    text = edgeLabel,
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
                        text = "Find Peer",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (!uiState.hasLocationPermission || !uiState.isGpsEnabled) {
                item {
                    val title = if (!uiState.hasLocationPermission) "GPS Permission" else "GPS Disabled"
                    val subtitle = if (!uiState.hasLocationPermission) {
                        "Tap to grant location access"
                    } else {
                        "Enable watch location in system settings"
                    }
                    Button(
                        onClick = {
                            if (!uiState.hasLocationPermission) {
                                showLocationDisclosure = true
                            } else {
                                onGrantLocation()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        ),
                        icon = {
                            Icon(
                                imageVector = Icons.Default.GpsFixed,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize)
                            )
                        },
                        label = {
                            Text(
                                text = title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        secondaryLabel = {
                            Text(
                                text = subtitle,
                                maxLines = 2,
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

            val consent = uiState.sharingConsentState
            if (consent is SharingConsentState.IncomingRequest) {
                item {
                    TitleCard(
                        title = {
                            Text(
                                text = "Location Request",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        subtitle = {
                            Text(
                                text = "${consent.device.name.ifBlank { "Peer" }} wants to share GPS",
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            titleColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            subtitleColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                            .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(transformationSpec)
                    )
                }
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDeclineIncomingShare,
                            modifier = Modifier.weight(1f),
                            icon = {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Decline",
                                    modifier = Modifier.size(ButtonDefaults.IconSize)
                                )
                            },
                            label = { Text("No", maxLines = 1) }
                        )
                        Button(
                            onClick = onAcceptIncomingShare,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.tertiary,
                                contentColor = MaterialTheme.colorScheme.onTertiary
                            ),
                            icon = {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Accept",
                                    modifier = Modifier.size(ButtonDefaults.IconSize)
                                )
                            },
                            label = { Text("Share", maxLines = 1) }
                        )
                    }
                }
            }

            // Compass & Distance Card
            item {
                Card(
                    onClick = onRefreshLocation,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                        .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(transformationSpec)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        WearCompassDial(
                            relativeAngleDegrees = uiState.relativeAngleDegrees,
                            hasTarget = uiState.remoteLocation != null,
                            isStale = uiState.isRemoteLocationStale
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = uiState.distanceFormatted,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (uiState.isRemoteLocationStale) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.tertiary
                            }
                        )
                        val bearingText = uiState.targetBearingDegrees?.let {
                            "${it.roundToInt()}° ${uiState.bearingCardinal}"
                        } ?: "Waiting for GPS"
                        val ageSuffix = uiState.remoteLocation?.let { loc ->
                            val ageSec = ((uiState.nowMs - loc.receivedAtMs) / 1000L).coerceAtLeast(0L)
                            if (uiState.isRemoteLocationStale) " • Stale (${ageSec}s)" else " • ${ageSec}s ago"
                        } ?: ""
                        Text(
                            text = bearingText + ageSuffix,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (uiState.compassState.needsCalibration) {
                item {
                    TitleCard(
                        title = {
                            Text(
                                text = "Calibrate Compass",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        subtitle = {
                            Text(
                                text = uiState.compassState.calibrationMessage
                                    ?: "Move watch in a figure-8 pattern",
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        time = {
                            Icon(
                                imageVector = Icons.Default.Explore,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                            .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(transformationSpec)
                    )
                }
            }

            // Friend selector
            item {
                FilledTonalButton(
                    onClick = { showPeerPicker = true },
                    icon = {
                        Icon(
                            imageVector = Icons.Default.People,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize)
                        )
                    },
                    label = {
                        Text(
                            text = uiState.selectedFriend?.name?.ifBlank { "Select Friend" } ?: "Select Friend",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    secondaryLabel = {
                        val status = when {
                            isConnected && uiState.isEncryptedSessionReady -> "Connected • E2EE"
                            isConnected -> "Connected"
                            uiState.selectedFriend != null -> "Tap to switch friend"
                            else -> "No paired friends"
                        }
                        Text(
                            text = status,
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

            if (isConnected && !uiState.isPeerAuthorized) {
                item {
                    Button(
                        onClick = onApprovePeer,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.tertiary,
                            contentColor = MaterialTheme.colorScheme.onTertiary
                        ),
                        icon = {
                            Icon(
                                imageVector = Icons.Default.Shield,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize)
                            )
                        },
                        label = { Text("Authorize Peer", maxLines = 1) },
                        secondaryLabel = { Text("Allow encrypted GPS share", maxLines = 1) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(transformationSpec)
                    )
                }
            }

            if (isConnected) {
                item {
                    Button(
                        onClick = onPingFriend,
                        icon = {
                            Icon(
                                imageVector = Icons.Default.NotificationsActive,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize)
                            )
                        },
                        label = { Text("Ring Friend", maxLines = 1) },
                        secondaryLabel = { Text("Sound remote alert", maxLines = 1) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(transformationSpec)
                    )
                }
            }

            item {
                FilledTonalButton(
                    onClick = onRefreshLocation,
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize)
                        )
                    },
                    label = { Text("Refresh GPS", maxLines = 1) },
                    secondaryLabel = {
                        val acc = uiState.combinedAccuracyMeters?.let { "±${it.roundToInt()}m accuracy" }
                            ?: "Request latest fix"
                        Text(acc, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                        .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(transformationSpec)
                )
            }

            if (uiState.selectedFriend != null) {
                item {
                    FilledTonalButton(
                        onClick = onStartCall,
                        icon = {
                            Icon(
                                imageVector = Icons.Default.Call,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize)
                            )
                        },
                        label = { Text("Voice Call", maxLines = 1) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(transformationSpec)
                    )
                }
            }

            item {
                SwitchButton(
                    checked = uiState.alertSettings.soundEnabled,
                    onCheckedChange = { onToggleSoundAlerts() },
                    icon = {
                        Icon(
                            imageVector = if (uiState.alertSettings.soundEnabled) {
                                Icons.AutoMirrored.Filled.VolumeUp
                            } else {
                                Icons.AutoMirrored.Filled.VolumeOff
                            },
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize)
                        )
                    },
                    label = { Text("Sound Alerts", maxLines = 1) },
                    secondaryLabel = {
                        Text(
                            text = if (uiState.alertSettings.soundEnabled) "Proximity beeps on" else "Muted",
                            maxLines = 1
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
                val prox = uiState.proximityState
                val rssiLabel = prox.rssiDbm?.let { "$it dBm" } ?: "--"
                TitleCard(
                    title = { Text("Signal & BT", maxLines = 1) },
                    subtitle = {
                        Text(
                            text = "${prox.signalQuality.label} ($rssiLabel) • ${prox.signalTrend.label}",
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    time = {
                        Icon(
                            imageVector = if (isConnected) Icons.Default.BluetoothConnected else Icons.Default.MyLocation,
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
        }
    }

    AlertDialog(
        visible = showPeerPicker,
        onDismissRequest = { showPeerPicker = false },
        title = { Text("Select Friend", maxLines = 1) },
        edgeButton = {
            AlertDialogDefaults.EdgeButton(onClick = { showPeerPicker = false }) {
                Text("Close")
            }
        }
    ) {
        if (uiState.pairedDevices.isEmpty()) {
            item {
                Text(
                    text = "Pair a BlueLink device first",
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            items(uiState.pairedDevices, key = { it.address }) { dev ->
                Button(
                    onClick = {
                        onSelectFriend(dev)
                        showPeerPicker = false
                    },
                    label = {
                        Text(
                            text = dev.name.ifBlank { dev.address },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    secondaryLabel = {
                        Text(
                            text = if (dev.isConnected) "Connected" else dev.address,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    AlertDialog(
        visible = showLocationDisclosure,
        onDismissRequest = { showLocationDisclosure = false },
        title = { Text("Location & BT Disclosure") },
        text = {
            Text(
                text = "BlueLink reads offline GPS to compute distance & bearing and shares coordinates only over encrypted Bluetooth with verified friends. No history is saved or uploaded.",
                textAlign = TextAlign.Center
            )
        },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(
                onClick = {
                    showLocationDisclosure = false
                    onGrantLocation()
                }
            )
        },
        dismissButton = {
            AlertDialogDefaults.DismissButton(
                onClick = { showLocationDisclosure = false }
            )
        }
    )
}

@Composable
private fun WearCompassDial(
    relativeAngleDegrees: Float,
    hasTarget: Boolean,
    isStale: Boolean
) {
    val animatedAngle by animateFloatAsState(
        targetValue = relativeAngleDegrees,
        animationSpec = tween(durationMillis = 250),
        label = "WearCompassArrow"
    )

    val ringColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    val accentColor = when {
        !hasTarget -> MaterialTheme.colorScheme.primary
        isStale -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.tertiary
    }

    Box(
        modifier = Modifier.size(80.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2f - 4.dp.toPx()
            val center = Offset(size.width / 2f, size.height / 2f)

            drawCircle(
                color = ringColor,
                radius = radius,
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )
            drawCircle(
                color = ringColor.copy(alpha = 0.2f),
                radius = radius * 0.6f,
                center = center,
                style = Stroke(width = 1.dp.toPx())
            )

            // Cardinal tick marks
            for (deg in 0 until 360 step 45) {
                val rad = Math.toRadians(deg.toDouble())
                val inner = if (deg % 90 == 0) radius - 7.dp.toPx() else radius - 4.dp.toPx()
                val start = Offset(
                    x = center.x + (inner * sin(rad)).toFloat(),
                    y = center.y - (inner * cos(rad)).toFloat()
                )
                val end = Offset(
                    x = center.x + (radius * sin(rad)).toFloat(),
                    y = center.y - (radius * cos(rad)).toFloat()
                )
                drawLine(
                    color = if (deg == 0) accentColor else ringColor,
                    start = start,
                    end = end,
                    strokeWidth = if (deg % 90 == 0) 2.dp.toPx() else 1.dp.toPx()
                )
            }

            if (hasTarget) {
                rotate(degrees = animatedAngle, pivot = center) {
                    val arrowPath = Path().apply {
                        moveTo(center.x, center.y - radius * 0.72f)
                        lineTo(center.x + 11.dp.toPx(), center.y + radius * 0.35f)
                        lineTo(center.x, center.y + radius * 0.14f)
                        lineTo(center.x - 11.dp.toPx(), center.y + radius * 0.35f)
                        close()
                    }
                    drawPath(path = arrowPath, color = accentColor)
                }
            } else {
                drawCircle(
                    color = accentColor.copy(alpha = 0.45f),
                    radius = 8.dp.toPx(),
                    center = center
                )
            }
        }
    }
}

@WearPreviewDevices
@WearPreviewFontScales
@Composable
private fun WearFindPreview() {
    BlueLinkWearTheme {
        AppScaffold {
            WearFindContent(
                uiState = FindUiState(
                    isBluetoothEnabled = true,
                    isGpsEnabled = true,
                    hasLocationPermission = true,
                    selectedFriend = BluetoothDeviceModel("Pixel 9 Pro", "AA:BB:CC:DD:EE:FF", isBonded = true),
                    connectionState = BluetoothConnectionState.Connected(
                        BluetoothDeviceModel("Pixel 9 Pro", "AA:BB:CC:DD:EE:FF", isBonded = true)
                    ),
                    distanceMeters = 42.0,
                    distanceFormatted = "42 m",
                    remoteLocation = com.bluelink.voice.location.TrackedLocation(
                        snapshot = com.bluelink.voice.location.LocationSnapshot(
                            latitude = 37.422,
                            longitude = -122.084,
                            altitudeMeters = null,
                            accuracyMeters = 6f,
                            bearingDegrees = null,
                            speedMps = null,
                            timestampMs = 0L,
                            provider = "gps",
                            elapsedRealtimeNanos = 0L
                        ),
                        quality = com.bluelink.voice.location.LocationQuality.HIGH,
                        receivedAtMs = 7_000L
                    ),
                    nowMs = 10_000L,
                    targetBearingDegrees = 58.0,
                    bearingCardinal = "NE",
                    relativeAngleDegrees = 35f,
                    compassState = CompassState(accuracy = CompassAccuracy.HIGH),
                    proximityState = ProximityState(rssiDbm = -58, signalQuality = SignalQuality.GOOD),
                    alertSettings = ProximityAlertSettings(soundEnabled = true)
                ),
                onGrantLocation = {},
                onSelectFriend = {},
                onConnect = {},
                onApprovePeer = {},
                onStartSharing = {},
                onStopSharing = {},
                onAcceptIncomingShare = {},
                onDeclineIncomingShare = {},
                onRefreshLocation = {},
                onPingFriend = {},
                onToggleSoundAlerts = {},
                onStartCall = {}
            )
        }
    }
}
