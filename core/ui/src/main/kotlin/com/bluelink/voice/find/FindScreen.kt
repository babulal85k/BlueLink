package com.bluelink.voice.find

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsOff
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShareLocation
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Sos
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bluelink.voice.calling.CallMode
import com.bluelink.voice.common.BlueLinkAppProvider
import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.compass.CompassAccuracy
import com.bluelink.voice.compass.NavigationArrow
import com.bluelink.voice.find.map.OfflineMapManagerScreen
import com.bluelink.voice.find.map.OfflineMapRepository
import com.bluelink.voice.find.map.OfflineStreetMapCard
import com.bluelink.voice.location.LocationQuality
import com.bluelink.voice.location.SharingConsentState
import com.bluelink.voice.map.MapDisplayMode
import com.bluelink.voice.map.OfflineMapCoverageStatus
import com.bluelink.voice.map.OfflineMapMetadataParser
import com.bluelink.voice.permissions.PermissionManager
import com.bluelink.voice.proximity.ConnectionStability
import com.bluelink.voice.proximity.SignalQuality
import com.bluelink.voice.proximity.SignalTrend
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val FindBgTop = Color(0xFF060B16)
private val FindBgBottom = Color(0xFF020617)
private val FindCardBg = Color(0xFF0F172A)
private val FindCardBorder = Color(0xFF1E293B)
private val FindCyan = Color(0xFF38BDF8)
private val FindEmerald = Color(0xFF10B981)
private val FindAmber = Color(0xFFF59E0B)
private val FindRed = Color(0xFFEF4444)
private val FindTextPrimary = Color(0xFFF8FAFC)
private val FindTextSecondary = Color(0xFF94A3B8)

private enum class FindDisplayMode(val label: String) {
    BOTH("Compass + Map"),
    MAP("Map"),
    COMPASS("Compass")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FindScreen(
    onShowMessage: (String) -> Unit,
    onReturnToActiveCall: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val app = context.applicationContext as BlueLinkAppProvider
    val proUiHost = com.bluelink.voice.ui.LocalProUiHost.current
    val viewModel: FindViewModel = viewModel(factory = FindViewModelFactory(app))
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var showPermissionRationale by remember { mutableStateOf(false) }
    var showFriendSelector by remember { mutableStateOf(false) }
    var showAlertSettingsDialog by remember { mutableStateOf(false) }
    var showEmergencyDialog by remember { mutableStateOf(false) }
    var showMapManager by remember { mutableStateOf(false) }
    var displayMode by remember { mutableStateOf(FindDisplayMode.BOTH) }
    var selectedMapMode by remember { mutableStateOf<MapDisplayMode?>(null) }

    val mapRepository = remember(context) { OfflineMapRepository.getInstance(context) }
    val mapPackages by mapRepository.packages.collectAsStateWithLifecycle()
    val activePackageId by mapRepository.activePackageId.collectAsStateWithLifecycle()

    val activeMapPackage = remember(mapPackages, activePackageId) {
        mapPackages.firstOrNull { it.id == activePackageId && it.isValid }
            ?: mapPackages.firstOrNull { it.isValid }
    }

    val coverageStatus = remember(activeMapPackage, mapPackages, state.localLocation, state.remoteLocation) {
        OfflineMapMetadataParser.evaluateCoverage(
            activePackage = activeMapPackage,
            installedPackages = mapPackages,
            localLatLon = state.localLocation?.snapshot?.let { it.latitude to it.longitude },
            remoteLatLon = state.remoteLocation?.snapshot?.let { it.latitude to it.longitude }
        )
    }

    val isProOnlineDefault = remember(proUiHost, context) {
        proUiHost.supportsOnlineMaps && proUiHost.isOnlineForDefaultStreetMap(context)
    }

    val effectiveMapMode = remember(selectedMapMode, mapPackages, activeMapPackage, proUiHost, isProOnlineDefault) {
        if (proUiHost.supportsOnlineMaps) {
            when {
                selectedMapMode == null && isProOnlineDefault -> MapDisplayMode.STREET
                selectedMapMode == null -> OfflineMapMetadataParser.resolveDefaultMapMode(mapPackages, activeMapPackage)
                else -> selectedMapMode!!
            }
        } else {
            val defaultMode = OfflineMapMetadataParser.resolveDefaultMapMode(mapPackages, activeMapPackage)
            when {
                selectedMapMode == null -> defaultMode
                selectedMapMode == MapDisplayMode.HYBRID && activeMapPackage == null -> MapDisplayMode.RADAR
                else -> selectedMapMode!!
            }
        }
    }

    BackHandler(enabled = showMapManager) {
        showMapManager = false
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissionsAndProviders()
        viewModel.onScreenStarted()
    }

    val systemSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshPermissionsAndProviders()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshPermissionsAndProviders()
        viewModel.onScreenStarted()
    }

    DisposableEffect(Unit) {
        viewModel.onScreenStarted()
        onDispose {
            viewModel.onScreenStopped()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.userEvents.collect { msg ->
            onShowMessage(msg)
        }
    }

    if (showMapManager) {
        OfflineMapManagerScreen(
            repository = mapRepository,
            coverageStatus = coverageStatus,
            onBack = { showMapManager = false },
            onShowMessage = onShowMessage,
            modifier = modifier
        )
        return
    }

    val isConnected = state.connectionState is BluetoothConnectionState.Connected
    val connectedDevice = (state.connectionState as? BluetoothConnectionState.Connected)?.device
    val activeFriendName = connectedDevice?.name ?: state.selectedFriend?.name ?: "No Friend Selected"

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(FindBgTop, FindBgBottom)))
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. HEADER
            item {
                FindHeaderCard(
                    state = state,
                    effectiveMapMode = effectiveMapMode,
                    coverageStatus = coverageStatus,
                    onMapsClick = { showMapManager = true },
                    onEmergencyClick = { showEmergencyDialog = true },
                    onSettingsClick = { showAlertSettingsDialog = true }
                )
            }

            // 2. PERMISSION RATIONALE BANNER
            if (!state.hasLocationPermission || !state.hasBluetoothPermissions) {
                item {
                    DarkAlertCard(
                        icon = Icons.Default.Security,
                        title = "Offline Location & Bluetooth Permissions",
                        message = "BlueLink needs Fine Location (satellite GPS) and Bluetooth permissions to measure bearing, exchange encrypted coordinates over RFCOMM, and read optional BLE proximity RSSI without internet.",
                        accent = FindAmber,
                        primaryButtonText = "Review & Grant",
                        onPrimaryClick = { showPermissionRationale = true }
                    )
                }
            }

            // 3. GPS DISABLED BANNER
            if (state.hasLocationPermission && !state.isGpsEnabled) {
                item {
                    DarkAlertCard(
                        icon = Icons.Default.GpsOff,
                        title = "GPS Provider Disabled",
                        message = "Satellite GPS is turned off. Enable Location in device settings for offline coordinate tracking.",
                        accent = FindRed,
                        primaryButtonText = "Location Settings",
                        onPrimaryClick = {
                            try {
                                context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                            } catch (_: Exception) {}
                        }
                    )
                }
            }

            // 4. INCOMING SHARE CONSENT PROMPT
            val incoming = state.sharingConsentState as? SharingConsentState.IncomingRequest
            if (incoming != null) {
                item {
                    DarkConsentCard(
                        peerName = incoming.device.name,
                        peerIdentity = incoming.peerIdentity,
                        onAccept = { viewModel.acceptIncomingShareRequest() },
                        onDecline = { viewModel.declineIncomingShareRequest() }
                    )
                }
            }

            // 5. DEVICE VERIFICATION / AUTHORIZATION PROMPT
            if (connectedDevice != null && !state.isPeerAuthorized) {
                item {
                    DarkAlertCard(
                        icon = Icons.Default.Lock,
                        title = "Verify & Trust ${connectedDevice.name}",
                        message = buildString {
                            append("Once both devices verify and trust each other, live GPS and device telemetry auto-share over AES-256-GCM. ")
                            state.verificationFingerprint?.let { fp ->
                                append("SAS Code: ${fp.numericCode}")
                            } ?: append("Verify device identity first.")
                        },
                        accent = FindCyan,
                        primaryButtonText = "Verify & Trust",
                        onPrimaryClick = { viewModel.approvePeerAuthorization() }
                    )
                }
            } else if (connectedDevice != null && !state.isMutuallyTrusted) {
                item {
                    DarkAlertCard(
                        icon = Icons.Default.VerifiedUser,
                        title = "Trusted by You • Waiting for ${connectedDevice.name}",
                        message = "You trust ${connectedDevice.name}. Ask them to tap \"Verify & Trust\" on their phone to enable mutual auto-sharing and device finder alerts.",
                        accent = FindAmber,
                        primaryButtonText = "Refresh Status",
                        onPrimaryClick = { viewModel.refreshPermissionsAndProviders() }
                    )
                }
            }

            // 6. VISIBLE ACTIVE SHARING INDICATOR
            if (state.isSharingActive) {
                item {
                    ActiveSharingBanner(
                        peerName = activeFriendName,
                        isMutuallyTrusted = state.isMutuallyTrusted,
                        isForegroundServiceRunning = state.isForegroundServiceRunning,
                        onStopSharing = { viewModel.stopLocationSharing() }
                    )
                }
            }

            // 7. VIEW MODE TOGGLE + COMPASS + OFFLINE MAP
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(FindCardBg)
                        .border(1.dp, FindCardBorder, RoundedCornerShape(14.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FindDisplayMode.entries.forEach { mode ->
                        val selected = displayMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) FindCyan.copy(alpha = 0.18f) else Color.Transparent)
                                .clickable { displayMode = mode }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = mode.label,
                                color = if (selected) FindCyan else FindTextSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }

            if (displayMode == FindDisplayMode.BOTH || displayMode == FindDisplayMode.COMPASS) {
                item {
                    MainCompassPanel(
                        state = state,
                        friendName = activeFriendName,
                        isConnected = isConnected
                    )
                }
            }

            if (displayMode == FindDisplayMode.BOTH || displayMode == FindDisplayMode.MAP) {
                item {
                    MapModeSelectorBar(
                        selectedMode = effectiveMapMode,
                        installedCount = mapPackages.count { it.isValid },
                        onSelectMode = { selectedMapMode = it },
                        onOpenMapManager = { showMapManager = true }
                    )
                }
                item {
                    val mapHeight = if (displayMode == FindDisplayMode.MAP) 380.dp else 300.dp
                    when (effectiveMapMode) {
                        MapDisplayMode.RADAR -> {
                            OfflineFindMapCard(
                                state = state,
                                friendName = activeFriendName,
                                mapHeight = mapHeight
                            )
                        }
                        MapDisplayMode.STREET,
                        MapDisplayMode.HYBRID -> {
                            if (proUiHost.supportsOnlineMaps) {
                                proUiHost.ProOnlineMapSection(
                                    state = state,
                                    friendName = activeFriendName,
                                    displayMode = effectiveMapMode,
                                    activeOfflinePackage = activeMapPackage,
                                    coverageStatus = coverageStatus,
                                    onSelectMapMode = { selectedMapMode = it },
                                    onOpenMapManager = { showMapManager = true },
                                    onSwitchToRadar = { selectedMapMode = MapDisplayMode.RADAR },
                                    onStopSharing = { viewModel.stopLocationSharing() },
                                    onRequestLocationPermission = { showPermissionRationale = true },
                                    mapHeight = mapHeight
                                )
                            } else {
                                OfflineStreetMapCard(
                                    state = state,
                                    friendName = activeFriendName,
                                    displayMode = effectiveMapMode,
                                    activePackage = activeMapPackage,
                                    coverageStatus = coverageStatus,
                                    onOpenMapManager = { showMapManager = true },
                                    onSwitchToRadar = { selectedMapMode = MapDisplayMode.RADAR },
                                    onStopSharing = { viewModel.stopLocationSharing() },
                                    mapHeight = mapHeight
                                )
                            }
                        }
                    }
                }
            }

            // 8. CONTROLS PANEL
            item {
                FindControlsPanel(
                    state = state,
                    isConnected = isConnected,
                    onSelectFriend = { showFriendSelector = true },
                    onConnectToggle = {
                        if (isConnected) viewModel.disconnectPeer() else viewModel.connectSelectedFriend()
                    },
                    onShareToggle = {
                        if (state.isSharingActive) viewModel.stopLocationSharing() else viewModel.startLocationSharing()
                    },
                    onToggleSound = { viewModel.toggleSoundAlerts() },
                    onRefreshLocation = { viewModel.refreshLocation() },
                    onEmergencyShortcut = {
                        if (state.emergencyContactNumber.isNotBlank()) {
                            dialEmergencyContact(context, state.emergencyContactNumber)
                        } else {
                            showEmergencyDialog = true
                        }
                    },
                    onVoiceCall = {
                        if (state.isInActiveVoiceCall) {
                            onReturnToActiveCall()
                        } else {
                            viewModel.startVoiceCallWithSelected(CallMode.FULL_DUPLEX)
                        }
                    },
                    onWalkieTalkie = {
                        if (state.isInActiveVoiceCall) {
                            onReturnToActiveCall()
                        } else {
                            viewModel.startVoiceCallWithSelected(CallMode.PUSH_TO_TALK)
                        }
                    }
                )
            }

            // 9. FRIEND DEVICE TELEMETRY & FINDER PING
            if (isConnected) {
                item {
                    FriendDeviceTelemetryCard(
                        state = state,
                        friendName = activeFriendName,
                        onPingDevice = { viewModel.pingTrustedPeerDevice() }
                    )
                }
            }

            // 10. SIGNAL & LINK HEALTH PANEL
            item {
                SignalHealthPanel(state = state)
            }

            // 11. LAST KNOWN POSITION / ACCURACY DETAILS
            item {
                CoordinatesAccuracyCard(state = state)
            }

            // 12. TRUST & SYSTEM PERMISSIONS CENTER
            item {
                PermissionsAndTrustPanel(
                    state = state,
                    onToggleTrustedAutoShare = { viewModel.setTrustedAutoShare(it) },
                    onRequestFullScreenCalls = {
                        try {
                            systemSettingsLauncher.launch(PermissionManager.createFullScreenIntentSettingsIntent(context))
                        } catch (_: Exception) {
                            try {
                                systemSettingsLauncher.launch(PermissionManager.createAppDetailsSettingsIntent(context))
                            } catch (_: Exception) {}
                        }
                    },
                    onOpenAppSettings = {
                        try {
                            systemSettingsLauncher.launch(PermissionManager.createAppDetailsSettingsIntent(context))
                        } catch (_: Exception) {}
                    },
                    onRequestFindPermissions = {
                        showPermissionRationale = true
                    }
                )
            }
        }
    }

    if (showPermissionRationale) {
        AlertDialog(
            onDismissRequest = { showPermissionRationale = false },
            containerColor = FindCardBg,
            titleContentColor = FindTextPrimary,
            textContentColor = FindTextSecondary,
            title = { Text("Why BlueLink Needs These Permissions", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("• Fine & Coarse Location: Reads satellite GPS coordinates offline to compute Haversine distance and true bearing.")
                    Text("• Bluetooth Scan, Connect & Advertise: Exchanges encrypted location packets over RFCOMM and measures optional BLE proximity RSSI.")
                    Text("• Notifications: Displays an ongoing foreground indicator whenever live location sharing is active.")
                    Text("Zero coordinates are ever sent to cloud servers or saved to history.")
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPermissionRationale = false
                        permissionLauncher.launch(PermissionManager.getFindPermissions())
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = FindCyan, contentColor = Color(0xFF020617))
                ) {
                    Text("Continue")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPermissionRationale = false }) {
                    Text("Cancel", color = FindTextSecondary)
                }
            }
        )
    }

    if (showFriendSelector) {
        FriendSelectorDialog(
            state = state,
            onSelect = { device ->
                viewModel.selectFriend(device)
                showFriendSelector = false
            },
            onDismiss = { showFriendSelector = false }
        )
    }

    if (showAlertSettingsDialog) {
        AlertSettingsDialog(
            state = state,
            onToggleSound = { viewModel.toggleSoundAlerts() },
            onToggleVibration = { viewModel.setVibrationEnabled(it) },
            onIntervalChange = { viewModel.setAlertIntervalSeconds(it) },
            onThresholdChange = { viewModel.setApproachThresholdMeters(it) },
            onBatterySaverChange = { viewModel.setBatterySaverMode(it) },
            onDismiss = { showAlertSettingsDialog = false }
        )
    }

    if (showEmergencyDialog) {
        EmergencyContactDialog(
            initialName = state.emergencyContactName,
            initialNumber = state.emergencyContactNumber,
            onSave = { name, number ->
                viewModel.saveEmergencyContact(name, number)
                showEmergencyDialog = false
            },
            onDialNow = { number ->
                showEmergencyDialog = false
                dialEmergencyContact(context, number)
            },
            onDismiss = { showEmergencyDialog = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MapModeSelectorBar(
    selectedMode: MapDisplayMode,
    installedCount: Int,
    onSelectMode: (MapDisplayMode) -> Unit,
    onOpenMapManager: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(FindCardBg)
            .border(1.dp, FindCardBorder, RoundedCornerShape(14.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MapDisplayMode.entries.forEach { mode ->
            val selected = selectedMode == mode
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) FindEmerald.copy(alpha = 0.20f) else Color.Transparent)
                    .clickable { onSelectMode(mode) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = mode.label,
                    color = if (selected) FindEmerald else FindTextSecondary,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(FindCyan.copy(alpha = 0.14f))
                .border(1.dp, FindCyan.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                .clickable(onClick = onOpenMapManager)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (installedCount > 0) "Maps ($installedCount)" else "Maps",
                color = FindCyan,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FindHeaderCard(
    state: FindUiState,
    effectiveMapMode: MapDisplayMode,
    coverageStatus: OfflineMapCoverageStatus,
    onMapsClick: () -> Unit,
    onEmergencyClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = FindCardBg),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, FindCardBorder, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(FindCyan.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Explore,
                            contentDescription = null,
                            tint = FindCyan,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "FIND FRIENDS & FAMILY",
                            color = FindTextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )
                        Text(
                            text = "100% Offline • Encrypted RFCOMM + GPS",
                            color = FindTextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
                Row {
                    IconButton(onClick = onMapsClick) {
                        Icon(Icons.Default.Map, contentDescription = "Offline Maps", tint = FindCyan)
                    }
                    IconButton(onClick = onEmergencyClick) {
                        Icon(Icons.Default.Sos, contentDescription = "Emergency Contact", tint = FindRed)
                    }
                    IconButton(onClick = onSettingsClick) {
                        Icon(Icons.Default.Settings, contentDescription = "Alert & Battery Settings", tint = FindTextSecondary)
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val (btText, btColor, btIcon) = when {
                    !state.isBluetoothEnabled -> Triple("BT Off", FindRed, Icons.Default.BluetoothDisabled)
                    state.connectionState is BluetoothConnectionState.Connected ->
                        Triple("BT Connected", FindEmerald, Icons.Default.BluetoothConnected)
                    state.connectionState is BluetoothConnectionState.Connecting ->
                        Triple("BT Connecting", FindAmber, Icons.Default.Bluetooth)
                    else -> Triple("BT Ready", FindCyan, Icons.Default.Bluetooth)
                }
                StatusChip(label = btText, color = btColor, icon = btIcon)

                val (gpsText, gpsColor, gpsIcon) = when {
                    !state.hasLocationPermission -> Triple("Location Perm Needed", FindAmber, Icons.Default.GpsOff)
                    state.isGpsEnabled -> Triple("GPS Active", FindEmerald, Icons.Default.GpsFixed)
                    else -> Triple("GPS Off", FindRed, Icons.Default.GpsOff)
                }
                StatusChip(label = gpsText, color = gpsColor, icon = gpsIcon)

                val (shareText, shareColor) = when (state.sharingConsentState) {
                    is SharingConsentState.Active -> "Sharing Live" to FindEmerald
                    is SharingConsentState.RequestingPeer -> "Awaiting Approval" to FindAmber
                    is SharingConsentState.IncomingRequest -> "Incoming Request" to FindCyan
                    is SharingConsentState.Declined -> "Declined" to FindAmber
                    is SharingConsentState.Idle -> "Sharing Off" to FindTextSecondary
                }
                StatusChip(label = shareText, color = shareColor, icon = Icons.Default.ShareLocation)

                val (mapChipText, mapChipColor) = when {
                    effectiveMapMode == MapDisplayMode.RADAR -> "Radar Map" to FindCyan
                    coverageStatus is OfflineMapCoverageStatus.Covered -> "${effectiveMapMode.label} • OSM" to FindEmerald
                    coverageStatus is OfflineMapCoverageStatus.PartialCoverage ||
                        coverageStatus is OfflineMapCoverageStatus.AreaNotCovered -> "${effectiveMapMode.label} • Out of Bounds" to FindAmber
                    else -> "${effectiveMapMode.label} • No Map" to FindAmber
                }
                StatusChip(label = mapChipText, color = mapChipColor, icon = Icons.Default.Layers)

                if (state.connectionState is BluetoothConnectionState.Connected) {
                    val (trustText, trustColor, trustIcon) = when {
                        state.isMutuallyTrusted -> Triple("Mutual Trust", FindEmerald, Icons.Default.VerifiedUser)
                        state.isPeerAuthorized -> Triple("Trusted by You", FindCyan, Icons.Default.Lock)
                        else -> Triple("Unverified", FindAmber, Icons.Default.Lock)
                    }
                    StatusChip(label = trustText, color = trustColor, icon = trustIcon)
                }
            }
        }
    }
}

@Composable
private fun StatusChip(label: String, color: Color, icon: ImageVector) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = color, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(5.dp))
        Text(text = label, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun DarkAlertCard(
    icon: ImageVector,
    title: String,
    message: String,
    accent: Color,
    primaryButtonText: String,
    onPrimaryClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = accent.copy(alpha = 0.10f)),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(title, color = FindTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
            Spacer(Modifier.height(6.dp))
            Text(message, color = FindTextSecondary, fontSize = 12.sp)
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onPrimaryClick,
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF020617))
            ) {
                Text(primaryButtonText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun DarkConsentCard(
    peerName: String,
    peerIdentity: String,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = FindCyan.copy(alpha = 0.12f)),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, FindCyan.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Location Sharing Request",
                color = FindCyan,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "$peerName ($peerIdentity) wants to exchange encrypted live GPS coordinates with you.",
                color = FindTextPrimary,
                fontSize = 13.sp
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onAccept,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = FindEmerald, contentColor = Color(0xFF020617))
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Allow & Share", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onDecline,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Close, contentDescription = null, tint = FindRed, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Decline", color = FindRed)
                }
            }
        }
    }
}

@Composable
private fun ActiveSharingBanner(
    peerName: String,
    isMutuallyTrusted: Boolean,
    isForegroundServiceRunning: Boolean,
    onStopSharing: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = FindEmerald.copy(alpha = 0.12f)),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, FindEmerald.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(FindEmerald)
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = if (isMutuallyTrusted) {
                            "Mutually Trusted • Live GPS with $peerName"
                        } else {
                            "Live Sharing Active • $peerName"
                        },
                        color = FindTextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Text(
                        text = if (isForegroundServiceRunning) {
                            "Encrypted RFCOMM • Foreground service running"
                        } else {
                            "Encrypted RFCOMM session active"
                        },
                        color = FindEmerald,
                        fontSize = 11.sp
                    )
                }
            }
            TextButton(onClick = onStopSharing) {
                Text("STOP", color = FindRed, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun MainCompassPanel(
    state: FindUiState,
    friendName: String,
    isConnected: Boolean
) {
    val bearingText = state.targetBearingDegrees?.let {
        String.format(Locale.US, "%03.0f° %s", it, state.bearingCardinal)
    } ?: "--"

    val hasTargetFix = state.localLocation != null && state.remoteLocation != null

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = FindCardBg),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, FindCardBorder, RoundedCornerShape(22.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = friendName,
                        color = FindTextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (state.isEncryptedSessionReady) Icons.Default.Lock else Icons.Default.Bluetooth,
                            contentDescription = null,
                            tint = if (isConnected) FindEmerald else FindTextSecondary,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = when (val c = state.connectionState) {
                                is BluetoothConnectionState.Connected ->
                                    if (state.isEncryptedSessionReady) "Connected • AES-256-GCM" else "Connected • Handshaking"
                                is BluetoothConnectionState.Connecting -> "Connecting to ${c.deviceName}..."
                                is BluetoothConnectionState.Listening -> "Listening for peer"
                                is BluetoothConnectionState.Disconnected -> "Disconnected"
                            },
                            color = if (isConnected) FindEmerald else FindTextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }

                // Compass accuracy badge
                val accColor = when (state.compassAccuracy) {
                    CompassAccuracy.HIGH -> FindEmerald
                    CompassAccuracy.MEDIUM -> FindCyan
                    CompassAccuracy.LOW, CompassAccuracy.UNRELIABLE -> FindAmber
                    CompassAccuracy.UNAVAILABLE -> FindRed
                }
                StatusChip(
                    label = "Compass: ${state.compassAccuracy.name}",
                    color = accColor,
                    icon = Icons.Default.Explore
                )
            }

            Spacer(Modifier.height(16.dp))

            NavigationArrow(
                deviceHeadingDegrees = state.compassState.deviceHeadingDegrees,
                relativeArrowAngleDegrees = state.relativeAngleDegrees,
                hasTargetFix = hasTargetFix,
                isStale = state.isLocalLocationStale || state.isRemoteLocationStale,
                compassAccuracy = state.compassAccuracy,
                distanceLabel = state.distanceFormatted,
                bearingLabel = bearingText
            )

            if (state.compassState.needsCalibration && state.compassState.calibrationMessage != null) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(FindAmber.copy(alpha = 0.12f))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = FindAmber, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = state.compassState.calibrationMessage ?: "",
                        color = FindAmber,
                        fontSize = 11.sp
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = FindCardBorder)
            Spacer(Modifier.height(12.dp))

            // Primary Telemetry Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TelemetryMetric(
                    label = "DISTANCE",
                    value = state.distanceFormatted,
                    sub = state.combinedAccuracyMeters?.let { "±${it.roundToInt()} m est." } ?: "GPS offline",
                    modifier = Modifier.weight(1f)
                )
                TelemetryMetric(
                    label = "BEARING",
                    value = bearingText,
                    sub = state.destinationDirectionDegrees?.let {
                        String.format(Locale.US, "Final %03.0f°", it)
                    } ?: "Hdg ${state.compassState.deviceHeadingDegrees.roundToInt()}°",
                    modifier = Modifier.weight(1f)
                )
                val remoteTime = state.remoteLocation?.let { formatAgeAndTime(it.receivedAtMs, state.nowMs) } ?: "--"
                TelemetryMetric(
                    label = "LAST UPDATE",
                    value = remoteTime,
                    sub = if (state.isRemoteLocationStale && state.remoteLocation != null) {
                        "STALE POSITION"
                    } else if (state.remoteLocation != null) {
                        "Fresh (${state.remoteQuality.name})"
                    } else {
                        "Waiting for fix"
                    },
                    valueColor = if (state.isRemoteLocationStale) FindAmber else FindTextPrimary,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun TelemetryMetric(
    label: String,
    value: String,
    sub: String,
    modifier: Modifier = Modifier,
    valueColor: Color = FindTextPrimary
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = FindTextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
        Spacer(Modifier.height(3.dp))
        Text(value, color = valueColor, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Text(sub, color = FindTextSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun FindControlsPanel(
    state: FindUiState,
    isConnected: Boolean,
    onSelectFriend: () -> Unit,
    onConnectToggle: () -> Unit,
    onShareToggle: () -> Unit,
    onToggleSound: () -> Unit,
    onRefreshLocation: () -> Unit,
    onEmergencyShortcut: () -> Unit,
    onVoiceCall: () -> Unit,
    onWalkieTalkie: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = FindCardBg),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, FindCardBorder, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "CONTROLS",
                color = FindCyan,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )

            // Row 1: Select Friend + Connect/Disconnect
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onSelectFriend,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.PersonSearch, contentDescription = null, tint = FindCyan, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Select Friend", color = FindTextPrimary, fontSize = 12.sp, maxLines = 1)
                }

                Button(
                    onClick = onConnectToggle,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isConnected) Color(0xFF334155) else FindCyan,
                        contentColor = if (isConnected) FindTextPrimary else Color(0xFF020617)
                    )
                ) {
                    Icon(
                        imageVector = if (isConnected) Icons.Default.BluetoothConnected else Icons.Default.Bluetooth,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (isConnected) "Disconnect" else "Connect", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }

            // Row 2: Start / Stop Location Sharing
            Button(
                onClick = onShareToggle,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (state.isSharingActive) FindRed else FindEmerald,
                    contentColor = if (state.isSharingActive) Color.White else Color(0xFF020617)
                )
            ) {
                Icon(
                    imageVector = if (state.isSharingActive) Icons.Default.StopCircle else Icons.Default.ShareLocation,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (state.isSharingActive) "Stop Location Sharing" else "Start Location Sharing",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }

            // Row 3: Sound Alerts, Refresh Location, Emergency Contact
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val soundOn = state.alertSettings.soundEnabled
                OutlinedButton(
                    onClick = onToggleSound,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = if (soundOn) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
                        contentDescription = null,
                        tint = if (soundOn) FindEmerald else FindTextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (soundOn) "Alerts On" else "Muted", color = FindTextPrimary, fontSize = 11.sp, maxLines = 1)
                }

                OutlinedButton(
                    onClick = onRefreshLocation,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, tint = FindCyan, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Refresh", color = FindTextPrimary, fontSize = 11.sp, maxLines = 1)
                }

                OutlinedButton(
                    onClick = onEmergencyShortcut,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Sos, contentDescription = null, tint = FindRed, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Emergency", color = FindRed, fontSize = 11.sp, maxLines = 1)
                }
            }

            // Row 4: Seamless Switch between Voice Calling, Walkie-Talkie & Find
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onVoiceCall,
                    enabled = state.selectedFriend != null || isConnected,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = if (state.isInActiveVoiceCall) Icons.Default.PhoneInTalk else Icons.Default.Call,
                        contentDescription = null,
                        tint = FindEmerald,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (state.isInActiveVoiceCall) "Open Active Call" else "Voice Call",
                        color = FindTextPrimary,
                        fontSize = 12.sp
                    )
                }

                OutlinedButton(
                    onClick = onWalkieTalkie,
                    enabled = (state.selectedFriend != null || isConnected) && !state.isInActiveVoiceCall,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Radio, contentDescription = null, tint = FindCyan, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Walkie-Talkie", color = FindTextPrimary, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun SignalHealthPanel(state: FindUiState) {
    val prox = state.proximityState
    val rssiText = prox.rssiDbm?.let { "$it dBm (${prox.rssiSourceLabel})" } ?: "Unavailable (No BLE RSSI)"
    val lastCommText = prox.lastSuccessfulCommMs?.let { formatAgeAndTime(it, state.nowMs) } ?: "--"

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = FindCardBg),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, FindCardBorder, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.SignalCellularAlt, contentDescription = null, tint = FindCyan, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "SIGNAL & LINK HEALTH",
                    color = FindCyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
            }

            SignalRow("Bluetooth RSSI", rssiText, when (prox.signalQuality) {
                SignalQuality.EXCELLENT, SignalQuality.GOOD -> FindEmerald
                SignalQuality.FAIR -> FindAmber
                SignalQuality.WEAK -> FindRed
                SignalQuality.UNAVAILABLE -> FindTextSecondary
            })
            SignalRow("Signal Quality", prox.signalQuality.label, FindTextPrimary)
            SignalRow("Signal Trend", prox.signalTrend.label, when (prox.signalTrend) {
                SignalTrend.APPROACHING -> FindEmerald
                SignalTrend.MOVING_AWAY -> FindAmber
                else -> FindTextPrimary
            })
            SignalRow("Connection Stability", prox.connectionStability.label, when (prox.connectionStability) {
                ConnectionStability.STABLE -> FindEmerald
                ConnectionStability.MODERATE -> FindAmber
                ConnectionStability.UNSTABLE, ConnectionStability.DISCONNECTED -> FindRed
            })
            SignalRow("Last Communication", lastCommText, FindTextPrimary)

            if (prox.bleStatusNote != null) {
                Text(
                    text = "BLE Note: ${prox.bleStatusNote}",
                    color = FindAmber,
                    fontSize = 11.sp
                )
            }
            Text(
                text = "Note: RSSI reflects radio signal strength only and does not represent exact physical distance.",
                color = FindTextSecondary,
                fontSize = 10.sp
            )
        }
    }
}

@Composable
private fun SignalRow(label: String, value: String, valueColor: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = FindTextSecondary, fontSize = 12.sp)
        Text(value, color = valueColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun CoordinatesAccuracyCard(state: FindUiState) {
    val local = state.localLocation
    val remote = state.remoteLocation

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = FindCardBg),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, FindCardBorder, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.MyLocation, contentDescription = null, tint = FindEmerald, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "GPS ACCURACY & TELEMETRY (VOLATILE ONLY)",
                    color = FindEmerald,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
            }

            if (local != null) {
                val localAccWarn = if (local.quality == LocationQuality.POOR) " • Low Accuracy" else ""
                Text(
                    text = String.format(
                        Locale.US,
                        "Your GPS: %.5f, %.5f (±%.0f m%s)",
                        local.snapshot.latitude,
                        local.snapshot.longitude,
                        local.snapshot.accuracyMeters,
                        localAccWarn
                    ),
                    color = FindTextPrimary,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                )
            } else {
                Text("Your GPS: Acquiring offline satellite fix...", color = FindTextSecondary, fontSize = 12.sp)
            }

            if (remote != null) {
                val stalePrefix = if (state.isRemoteLocationStale) "[STALE] Last Known " else ""
                Text(
                    text = String.format(
                        Locale.US,
                        "${stalePrefix}Friend GPS: %.5f, %.5f (±%.0f m)",
                        remote.snapshot.latitude,
                        remote.snapshot.longitude,
                        remote.snapshot.accuracyMeters
                    ),
                    color = if (state.isRemoteLocationStale) FindAmber else FindTextPrimary,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                )
                val extras = buildList {
                    remote.snapshot.altitudeMeters?.let { add(String.format(Locale.US, "Alt %.0fm", it)) }
                    remote.snapshot.speedMps?.let { add(String.format(Locale.US, "%.1f m/s", it)) }
                    add("Time ${formatClock(remote.snapshot.timestampMs)}")
                }.joinToString(" • ")
                Text(extras, color = FindTextSecondary, fontSize = 11.sp)
            } else {
                Text(
                    text = "Friend GPS: Waiting for encrypted location sharing",
                    color = FindTextSecondary,
                    fontSize = 12.sp
                )
            }

            state.locationStatusMessage?.let { msg ->
                Text(msg, color = FindAmber, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun FriendSelectorDialog(
    state: FindUiState,
    onSelect: (com.bluelink.voice.common.BluetoothDeviceModel) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FindCardBg,
        titleContentColor = FindTextPrimary,
        textContentColor = FindTextSecondary,
        title = { Text("Select Paired Friend", fontWeight = FontWeight.Bold) },
        text = {
            if (state.pairedDevices.isEmpty()) {
                Text("No paired Bluetooth devices found. Pair with your friend's phone in the Paired or Nearby tab first.")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.pairedDevices.forEach { device ->
                        val isSelected = state.selectedFriend?.address == device.address
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isSelected) FindCyan.copy(alpha = 0.16f) else Color(0xFF1E293B))
                                .clickable { onSelect(device) }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(device.name, color = FindTextPrimary, fontWeight = FontWeight.SemiBold)
                                Text(device.address, color = FindTextSecondary, fontSize = 11.sp)
                            }
                            if (isSelected) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = FindCyan)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = FindCyan) }
        }
    )
}

@Composable
private fun AlertSettingsDialog(
    state: FindUiState,
    onToggleSound: () -> Unit,
    onToggleVibration: (Boolean) -> Unit,
    onIntervalChange: (Int) -> Unit,
    onThresholdChange: (Float) -> Unit,
    onBatterySaverChange: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val settings = state.alertSettings
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FindCardBg,
        titleContentColor = FindTextPrimary,
        textContentColor = FindTextSecondary,
        title = { Text("Proximity Alerts & Battery", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Audible Alerts", color = FindTextPrimary)
                    Switch(checked = settings.soundEnabled, onCheckedChange = { onToggleSound() })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Vibration", color = FindTextPrimary)
                    Switch(checked = settings.vibrationEnabled, onCheckedChange = onToggleVibration)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Battery Saver GPS (8s)", color = FindTextPrimary)
                    Switch(checked = state.batterySaverMode, onCheckedChange = onBatterySaverChange)
                }
                Text("Approach Threshold: ${settings.approachThresholdMeters.roundToInt()} m", color = FindTextPrimary, fontSize = 12.sp)
                Slider(
                    value = settings.approachThresholdMeters,
                    onValueChange = onThresholdChange,
                    valueRange = 10f..250f,
                    colors = SliderDefaults.colors(thumbColor = FindCyan, activeTrackColor = FindCyan)
                )
                Text("Alert Cooldown: ${settings.alertIntervalSeconds} s", color = FindTextPrimary, fontSize = 12.sp)
                Slider(
                    value = settings.alertIntervalSeconds.toFloat(),
                    onValueChange = { onIntervalChange(it.roundToInt()) },
                    valueRange = 5f..30f,
                    colors = SliderDefaults.colors(thumbColor = FindEmerald, activeTrackColor = FindEmerald)
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done", color = FindCyan) }
        }
    )
}

@Composable
private fun FriendDeviceTelemetryCard(
    state: FindUiState,
    friendName: String,
    onPingDevice: () -> Unit
) {
    val info = state.peerDeviceInfo
    val trustBadgeColor = when {
        state.isMutuallyTrusted -> FindEmerald
        state.isPeerAuthorized -> FindCyan
        else -> FindAmber
    }
    val trustBadgeLabel = when {
        state.isMutuallyTrusted -> "Mutually Verified & Trusted"
        state.isPeerAuthorized -> "Waiting Peer Trust"
        else -> "Verify Device First"
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = FindCardBg),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, FindCardBorder, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = trustBadgeColor, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "FRIEND DEVICE STATUS",
                        color = FindCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                }
                StatusChip(label = trustBadgeLabel, color = trustBadgeColor, icon = Icons.Default.Lock)
            }

            if (info == null) {
                Text(
                    text = "Awaiting encrypted device status snapshot from $friendName...",
                    color = FindTextSecondary,
                    fontSize = 12.sp
                )
            } else {
                val batteryText = if (info.batteryPercent >= 0) {
                    if (info.isCharging) "${info.batteryPercent}% • Charging" else "${info.batteryPercent}%"
                } else {
                    "Unavailable"
                }
                val batteryColor = when {
                    info.batteryPercent < 0 -> FindTextSecondary
                    info.isCharging || info.batteryPercent >= 30 -> FindEmerald
                    info.batteryPercent >= 15 -> FindAmber
                    else -> FindRed
                }

                SignalRow("Device Model / ID", "${info.deviceName} (${info.deviceIdentity})", FindTextPrimary)
                SignalRow("Battery Level", batteryText, batteryColor)
                SignalRow(
                    "Friend GPS",
                    if (info.gpsEnabled) "Enabled" else "Off",
                    if (info.gpsEnabled) FindEmerald else FindRed
                )
                SignalRow(
                    "Location Permission",
                    if (info.hasLocationPermission) "Granted" else "Missing",
                    if (info.hasLocationPermission) FindEmerald else FindAmber
                )
                SignalRow(
                    "Compass Sensor",
                    if (info.hasCompass) "Available" else "Unavailable",
                    if (info.hasCompass) FindEmerald else FindTextSecondary
                )
                SignalRow(
                    "Trusts This Device",
                    if (info.peerTrustsUs) "Yes (Auto-Share ${if (info.autoShareEnabled) "On" else "Off"})" else "Pending",
                    if (info.peerTrustsUs) FindEmerald else FindAmber
                )
            }

            Button(
                onClick = onPingDevice,
                enabled = state.isEncryptedSessionReady && state.isPeerAuthorized,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = FindCyan,
                    contentColor = Color(0xFF020617),
                    disabledContainerColor = Color(0xFF1E293B),
                    disabledContentColor = FindTextSecondary
                )
            ) {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Ring / Ping $friendName Device",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }

            state.lastRingAlertSentMs?.let { sentAt ->
                Text(
                    text = "Last finder ring alert sent ${formatAgeAndTime(sentAt, state.nowMs)}",
                    color = FindTextSecondary,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun PermissionsAndTrustPanel(
    state: FindUiState,
    onToggleTrustedAutoShare: (Boolean) -> Unit,
    onRequestFullScreenCalls: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onRequestFindPermissions: () -> Unit
) {
    val allCoreGranted = state.hasLocationPermission &&
        state.hasBluetoothPermissions &&
        state.hasNotificationPermission

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = FindCardBg),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, FindCardBorder, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Security, contentDescription = null, tint = FindCyan, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "TRUST & PERMISSIONS",
                        color = FindCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                }
                StatusChip(
                    label = if (allCoreGranted) "All Ready" else "Setup Needed",
                    color = if (allCoreGranted) FindEmerald else FindAmber,
                    icon = Icons.Default.Shield
                )
            }

            // Auto-Share toggle for trusted devices
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "Auto-Share with Trusted Devices",
                        color = FindTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Automatically share GPS & device info once both devices verify & trust each other.",
                        color = FindTextSecondary,
                        fontSize = 11.sp
                    )
                }
                Switch(
                    checked = state.findAutoShareEnabled,
                    onCheckedChange = onToggleTrustedAutoShare
                )
            }

            HorizontalDivider(color = FindCardBorder)

            AdminPermissionActionRow(
                icon = Icons.Default.LocationOn,
                title = "GPS Location & Bluetooth",
                subtitle = if (state.hasLocationPermission && state.hasBluetoothPermissions) {
                    "Fine GPS, Bluetooth Scan/Connect & Alerts granted"
                } else {
                    "Grant Fine Location and Bluetooth permissions"
                },
                isGranted = state.hasLocationPermission && state.hasBluetoothPermissions,
                actionLabel = if (state.hasLocationPermission && state.hasBluetoothPermissions) "Granted" else "Grant",
                actionEnabled = !(state.hasLocationPermission && state.hasBluetoothPermissions),
                onAction = onRequestFindPermissions
            )

            AdminPermissionActionRow(
                icon = if (state.hasNotificationPermission) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
                title = "Live Sharing Notifications",
                subtitle = if (state.hasNotificationPermission) {
                    "Allowed • Displays live sharing indicator & quick Stop control"
                } else {
                    "Allow notifications for active Find & Call status"
                },
                isGranted = state.hasNotificationPermission,
                actionLabel = if (state.hasNotificationPermission) "Allowed" else "Allow",
                actionEnabled = !state.hasNotificationPermission,
                onAction = onOpenAppSettings
            )

            AdminPermissionActionRow(
                icon = Icons.Default.PhoneInTalk,
                title = "Full-Screen Call Alerts",
                subtitle = if (state.canUseFullScreenIntent) {
                    "Allowed • Incoming calls can appear on lock screen"
                } else {
                    "Enable full-screen call notifications in Settings"
                },
                isGranted = state.canUseFullScreenIntent,
                actionLabel = if (state.canUseFullScreenIntent) "Allowed" else "Enable",
                actionEnabled = !state.canUseFullScreenIntent,
                onAction = onRequestFullScreenCalls
            )
        }
    }
}

@Composable
private fun AdminPermissionActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isGranted: Boolean,
    actionLabel: String,
    actionEnabled: Boolean = true,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background((if (isGranted) FindEmerald else FindAmber).copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isGranted) FindEmerald else FindAmber,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(title, color = FindTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = FindTextSecondary, fontSize = 11.sp)
            }
        }
        OutlinedButton(
            onClick = onAction,
            enabled = actionEnabled,
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text(
                text = actionLabel,
                color = if (actionEnabled) FindCyan else FindEmerald,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun EmergencyContactDialog(
    initialName: String,
    initialNumber: String,
    onSave: (String, String) -> Unit,
    onDialNow: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var number by remember { mutableStateOf(initialNumber) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FindCardBg,
        titleContentColor = FindTextPrimary,
        textContentColor = FindTextSecondary,
        title = { Text("Emergency Contact Shortcut", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Save a trusted contact for one-tap emergency dialing from the Find screen.")
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Contact Name") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = number,
                    onValueChange = { number = it },
                    label = { Text("Phone Number") },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (number.isNotBlank()) {
                    Button(
                        onClick = { onDialNow(number) },
                        colors = ButtonDefaults.buttonColors(containerColor = FindRed, contentColor = Color.White)
                    ) {
                        Text("Dial Now")
                    }
                }
                Button(
                    onClick = { onSave(name, number) },
                    colors = ButtonDefaults.buttonColors(containerColor = FindCyan, contentColor = Color(0xFF020617))
                ) {
                    Text("Save")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = FindTextSecondary) }
        }
    )
}

private fun dialEmergencyContact(context: android.content.Context, phoneNumber: String) {
    try {
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${phoneNumber.trim()}"))
        context.startActivity(intent)
    } catch (_: Exception) {}
}

private fun formatAgeAndTime(timestampMs: Long, nowMs: Long): String {
    val ageSec = ((nowMs - timestampMs) / 1000L).coerceAtLeast(0L)
    return when {
        ageSec < 60L -> "${ageSec}s ago"
        ageSec < 3600L -> "${ageSec / 60L}m ago"
        else -> formatClock(timestampMs)
    }
}

private fun formatClock(timestampMs: Long): String {
    val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
    return fmt.format(Date(timestampMs))
}
