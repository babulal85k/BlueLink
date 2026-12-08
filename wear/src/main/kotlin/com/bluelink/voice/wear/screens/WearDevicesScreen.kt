package com.bluelink.voice.wear.screens

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalScrollCaptureInProgress
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListHeaderDefaults
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TitleCard
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.bluelink.voice.common.BluetoothDeviceModel
import com.bluelink.voice.ui.viewmodel.VoiceCallViewModel

@Composable
fun WearNearbyDevicesScreen(
    viewModel: VoiceCallViewModel,
    onRequestPermissions: () -> Unit
) {
    val isDiscovering by viewModel.isDiscovering.collectAsStateWithLifecycle()
    val discoveredDevices by viewModel.discoveredDevices.collectAsStateWithLifecycle()
    val hasPermissions by viewModel.hasPermissions.collectAsStateWithLifecycle()

    WearDeviceListContent(
        header = "Nearby",
        emptyTitle = if (isDiscovering) "Scanning..." else "No devices yet",
        emptySubtitle = "Tap Scan to search nearby Bluetooth devices",
        devices = discoveredDevices,
        edgeLabel = if (isDiscovering) "Stop" else "Scan",
        onEdgeClick = {
            if (!hasPermissions) {
                onRequestPermissions()
            } else if (isDiscovering) {
                viewModel.stopDiscovery()
            } else {
                viewModel.startDiscovery()
            }
        },
        onCallDevice = { viewModel.startCall(it) },
        onVideoCallDevice = { viewModel.startVideoCall(it) },
        onConnectDevice = { viewModel.connectDevice(it) },
        onPairDevice = { viewModel.pairDevice(it) }
    )
}

@Composable
fun WearPairedDevicesScreen(
    viewModel: VoiceCallViewModel
) {
    val pairedDevices by viewModel.pairedDevices.collectAsStateWithLifecycle()

    WearDeviceListContent(
        header = "Paired",
        emptyTitle = "No paired devices",
        emptySubtitle = "Pair via Nearby or watch Bluetooth settings",
        devices = pairedDevices,
        edgeLabel = "Refresh",
        onEdgeClick = { viewModel.refreshPairedDevices() },
        onCallDevice = { viewModel.startCall(it) },
        onVideoCallDevice = { viewModel.startVideoCall(it) },
        onConnectDevice = { viewModel.connectDevice(it) },
        onPairDevice = { viewModel.pairDevice(it) }
    )
}

@Composable
private fun WearDeviceListContent(
    header: String,
    emptyTitle: String,
    emptySubtitle: String,
    devices: List<BluetoothDeviceModel>,
    edgeLabel: String,
    onEdgeClick: () -> Unit,
    onCallDevice: (BluetoothDeviceModel) -> Unit,
    onVideoCallDevice: (BluetoothDeviceModel) -> Unit,
    onConnectDevice: (BluetoothDeviceModel) -> Unit,
    onPairDevice: (BluetoothDeviceModel) -> Unit
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    var selectedDevice by remember { mutableStateOf<BluetoothDeviceModel?>(null) }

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
                        text = "$header (${devices.size})",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (devices.isEmpty()) {
                item {
                    TitleCard(
                        title = {
                            Text(
                                text = emptyTitle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        subtitle = {
                            Text(
                                text = emptySubtitle,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                            .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(transformationSpec)
                    )
                }
            } else {
                items(devices, key = { it.address }) { device ->
                    Button(
                        onClick = { selectedDevice = device },
                        icon = {
                            Icon(
                                imageVector = if (device.isConnected) {
                                    Icons.Default.BluetoothConnected
                                } else {
                                    Icons.Default.Bluetooth
                                },
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize)
                            )
                        },
                        label = {
                            Text(
                                text = device.name.ifBlank { "Bluetooth Device" },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        secondaryLabel = {
                            val status = when {
                                device.isConnected -> "Connected"
                                device.isBonded -> "Paired • Tap to call"
                                else -> "Tap to pair"
                            }
                            Text(
                                text = status,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = if (device.isBonded) {
                            ButtonDefaults.filledTonalButtonColors()
                        } else {
                            ButtonDefaults.outlinedButtonColors()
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

    val activeDevice = selectedDevice
    AlertDialog(
        visible = activeDevice != null,
        onDismissRequest = { selectedDevice = null },
        title = {
            Text(
                text = activeDevice?.name?.ifBlank { "Bluetooth Device" }.orEmpty(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Text(
                text = activeDevice?.address.orEmpty(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        edgeButton = {
            AlertDialogDefaults.EdgeButton(
                onClick = { selectedDevice = null }
            ) {
                Text("Close")
            }
        }
    ) {
        if (activeDevice != null) {
            if (activeDevice.isBonded) {
                item {
                    Button(
                        onClick = {
                            onCallDevice(activeDevice)
                            selectedDevice = null
                        },
                        icon = {
                            Icon(
                                imageVector = Icons.Default.Call,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize)
                            )
                        },
                        label = { Text("Start Voice Call") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    FilledTonalButton(
                        onClick = {
                            onVideoCallDevice(activeDevice)
                            selectedDevice = null
                        },
                        icon = {
                            Icon(
                                imageVector = Icons.Default.Videocam,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize)
                            )
                        },
                        label = { Text("Start Video Call") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    FilledTonalButton(
                        onClick = {
                            onConnectDevice(activeDevice)
                            selectedDevice = null
                        },
                        icon = {
                            Icon(
                                imageVector = Icons.Default.Link,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize)
                            )
                        },
                        label = { Text("Connect Only") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                item {
                    Button(
                        onClick = {
                            onPairDevice(activeDevice)
                            selectedDevice = null
                        },
                        icon = {
                            Icon(
                                imageVector = Icons.Default.Bluetooth,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize)
                            )
                        },
                        label = { Text("Pair Device") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
