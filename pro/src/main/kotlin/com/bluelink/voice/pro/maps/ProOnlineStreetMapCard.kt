package com.bluelink.voice.pro.maps

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.view.MotionEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.LocationDisabled
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.SatelliteAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bluelink.voice.find.FindUiState
import com.bluelink.voice.find.map.OfflineStreetMapCard
import com.bluelink.voice.map.MapDisplayMode
import com.bluelink.voice.map.OfflineMapCoverageStatus
import com.bluelink.voice.map.OfflineMapPackage
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.net.ConnectivityReceiver
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.BackgroundLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.RasterLayer
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.sources.RasterSource
import org.maplibre.android.style.sources.TileSet
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon
import java.util.Locale
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

private val ProMapCardBg = Color(0xFF0F172A)
private val ProMapBorder = Color(0xFF1E293B)
private val ProMapCyan = Color(0xFF38BDF8)
private val ProMapEmerald = Color(0xFF10B981)
private val ProMapAmber = Color(0xFFF59E0B)
private val ProMapRed = Color(0xFFEF4444)
private val ProMapTextPrimary = Color(0xFFF8FAFC)
private val ProMapTextSecondary = Color(0xFF94A3B8)

private const val PRO_SRC_RASTER_BASE = "bl-pro-online-raster-base"
private const val PRO_SRC_RASTER_LABELS = "bl-pro-online-raster-labels"
private const val PRO_SRC_ACCURACY = "bl-pro-accuracy-src"
private const val PRO_SRC_LINK = "bl-pro-link-src"
private const val PRO_SRC_MARKERS = "bl-pro-markers-src"

private const val PRO_IMG_USER = "bl-pro-user-dot"
private const val PRO_IMG_HEADING = "bl-pro-heading-cone"
private const val PRO_IMG_FRIEND_FRESH = "bl-pro-friend-fresh"
private const val PRO_IMG_FRIEND_STALE = "bl-pro-friend-stale"

private enum class ProMapOrientationMode {
    NORTH_UP,
    HEADING_UP
}

private enum class ProMapCameraCommand {
    NONE,
    ZOOM_IN,
    ZOOM_OUT,
    RECENTER_ME,
    FIT_BOTH
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProOnlineStreetMapCard(
    state: FindUiState,
    friendName: String,
    displayMode: MapDisplayMode,
    activeOfflinePackage: OfflineMapPackage?,
    coverageStatus: OfflineMapCoverageStatus,
    onSelectMapMode: (MapDisplayMode) -> Unit,
    onOpenMapManager: () -> Unit,
    onSwitchToRadar: () -> Unit,
    onStopSharing: () -> Unit,
    onRequestLocationPermission: () -> Unit,
    modifier: Modifier = Modifier,
    mapHeight: Dp = 320.dp
) {
    val context = LocalContext.current
    val connectivityMonitor = remember(context) { MapConnectivityMonitor(context) }
    val isOnline by connectivityMonitor.isOnline.collectAsStateWithLifecycle()

    DisposableEffect(connectivityMonitor) {
        connectivityMonitor.start()
        onDispose { connectivityMonitor.stop() }
    }

    val providerStore = remember(context) { ProMapProviderStore(context) }
    var streetProvider by remember(providerStore) { mutableStateOf(providerStore.loadStreetProvider()) }
    var hybridProvider by remember(providerStore) { mutableStateOf(providerStore.loadHybridProvider()) }

    var providerError by remember(displayMode, streetProvider.id, hybridProvider?.id, isOnline) {
        mutableStateOf<String?>(null)
    }
    var retryNonce by remember { mutableIntStateOf(0) }
    var orientationMode by remember { mutableStateOf(ProMapOrientationMode.NORTH_UP) }
    var followMe by remember { mutableStateOf(true) }
    var cameraCommand by remember { mutableStateOf(0 to ProMapCameraCommand.NONE) }
    var showProviderDialog by remember { mutableStateOf(false) }
    var showAttributionDialog by remember { mutableStateOf(false) }
    var showFullscreen by remember { mutableStateOf(false) }

    val hasValidOfflineMbtiles = activeOfflinePackage != null && activeOfflinePackage.isValid

    val resolvedState = remember(
        displayMode,
        isOnline,
        hasValidOfflineMbtiles,
        streetProvider,
        hybridProvider,
        providerError
    ) {
        MapModeResolutionEngine.resolve(
            requestedMode = displayMode,
            isOnline = isOnline,
            hasValidOfflineMbtiles = hasValidOfflineMbtiles,
            streetProvider = streetProvider,
            hybridProvider = hybridProvider,
            providerErrorMessage = providerError
        )
    }

    // Strictly gate MapLibre network connectivity:
    // NEVER allow MapLibre to silently fetch online tiles when offline!
    LaunchedEffect(resolvedState, context) {
        val appContext = context.applicationContext
        runCatching { MapLibre.getInstance(appContext) }
        val allowNetwork = resolvedState is ResolvedFindMapState.OnlineStreet ||
            resolvedState is ResolvedFindMapState.OnlineHybrid
        runCatching { ConnectivityReceiver.instance(appContext).setConnected(allowNetwork) }
    }

    when (val resolved = resolvedState) {
        is ResolvedFindMapState.OfflineMbtilesFallback -> {
            Column(
                modifier = modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ProOfflineStatusStrip(
                    icon = Icons.Default.CloudOff,
                    accent = ProMapAmber,
                    message = resolved.bannerMessage
                )
                OfflineStreetMapCard(
                    state = state,
                    friendName = friendName,
                    displayMode = MapDisplayMode.STREET,
                    activePackage = activeOfflinePackage,
                    coverageStatus = coverageStatus,
                    onOpenMapManager = onOpenMapManager,
                    onSwitchToRadar = onSwitchToRadar,
                    onStopSharing = onStopSharing,
                    mapHeight = mapHeight
                )
            }
        }

        is ResolvedFindMapState.OfflineNoMapsOfferRadar -> {
            ProMapFallbackCard(
                icon = Icons.Default.CloudOff,
                accent = ProMapAmber,
                title = resolved.title,
                message = resolved.explanation,
                primaryLabel = "Switch to Radar Mode",
                onPrimaryClick = onSwitchToRadar,
                secondaryLabel = "Import Offline Maps",
                onSecondaryClick = onOpenMapManager,
                modifier = modifier
            )
        }

        is ResolvedFindMapState.HybridProviderUnconfigured -> {
            ProMapFallbackCard(
                icon = Icons.Default.SatelliteAlt,
                accent = ProMapCyan,
                title = "Satellite Hybrid Provider Required",
                message = resolved.reason,
                primaryLabel = "Configure Satellite Provider",
                onPrimaryClick = { showProviderDialog = true },
                secondaryLabel = "Use Street Map",
                onSecondaryClick = { onSelectMapMode(MapDisplayMode.STREET) },
                tertiaryLabel = "Switch to Radar",
                onTertiaryClick = onSwitchToRadar,
                modifier = modifier
            )
        }

        is ResolvedFindMapState.OnlineProviderError -> {
            ProMapFallbackCard(
                icon = Icons.Default.ErrorOutline,
                accent = ProMapRed,
                title = "Map Provider Unavailable",
                message = "${resolved.provider.displayName}: ${resolved.errorMessage}",
                primaryLabel = "Retry Map",
                onPrimaryClick = {
                    providerError = null
                    retryNonce += 1
                },
                secondaryLabel = if (resolved.hasOfflineMbtilesFallback) "Manage Offline Maps" else "Switch to Radar",
                onSecondaryClick = if (resolved.hasOfflineMbtilesFallback) onOpenMapManager else onSwitchToRadar,
                tertiaryLabel = "Change Provider",
                onTertiaryClick = { showProviderDialog = true },
                modifier = modifier
            )
        }

        is ResolvedFindMapState.OnlineStreet,
        is ResolvedFindMapState.OnlineHybrid -> {
            val activeProvider = when (resolved) {
                is ResolvedFindMapState.OnlineStreet -> resolved.provider
                is ResolvedFindMapState.OnlineHybrid -> resolved.provider
            }
            val isHybrid = resolved is ResolvedFindMapState.OnlineHybrid

            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(ProMapCardBg)
                    .border(1.dp, ProMapBorder, RoundedCornerShape(18.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header with provider status, North-Up control, Provider Settings & Fullscreen
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (isHybrid) Icons.Default.SatelliteAlt else Icons.Default.Public,
                            contentDescription = null,
                            tint = ProMapCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = if (isHybrid) "ONLINE HYBRID MAP" else "ONLINE STREET MAP",
                                color = ProMapTextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.7.sp
                            )
                            Text(
                                text = activeProvider.displayName,
                                color = ProMapEmerald,
                                fontSize = 11.sp
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Preserved North-Up / Heading-Up orientation toggle
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF1E293B))
                                .clickable {
                                    orientationMode = if (orientationMode == ProMapOrientationMode.NORTH_UP) {
                                        ProMapOrientationMode.HEADING_UP
                                    } else {
                                        ProMapOrientationMode.NORTH_UP
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = if (orientationMode == ProMapOrientationMode.NORTH_UP) "North-Up" else "Heading-Up",
                                color = ProMapCyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        IconButton(
                            onClick = { showProviderDialog = true },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = "Map Provider Settings",
                                tint = ProMapTextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = { showFullscreen = true },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Fullscreen,
                                contentDescription = "Expand Map",
                                tint = ProMapTextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // Location permission notice (non-blocking: map still pans & zooms)
                if (!state.hasLocationPermission) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(ProMapAmber.copy(alpha = 0.14f))
                            .border(1.dp, ProMapAmber.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                            .clickable(onClick = onRequestLocationPermission)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.LocationDisabled,
                            contentDescription = null,
                            tint = ProMapAmber,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Location permission denied — tap to enable GPS dot & accuracy circle.",
                            color = ProMapAmber,
                            fontSize = 11.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Quick actions strip
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ProMapActionChip(
                        label = if (followMe) "Follow: ON" else "Follow: OFF",
                        active = followMe,
                        onClick = {
                            followMe = !followMe
                            if (followMe) {
                                cameraCommand = (cameraCommand.first + 1) to ProMapCameraCommand.RECENTER_ME
                            }
                        }
                    )
                    if (state.remoteLocation != null) {
                        ProMapActionChip(
                            label = "Fit Both",
                            active = false,
                            onClick = {
                                followMe = false
                                cameraCommand = (cameraCommand.first + 1) to ProMapCameraCommand.FIT_BOTH
                            }
                        )
                    }
                    ProMapActionChip(
                        label = "Providers",
                        active = false,
                        onClick = { showProviderDialog = true }
                    )
                    ProMapActionChip(
                        label = "Offline Maps",
                        active = false,
                        onClick = onOpenMapManager
                    )
                    if (state.isSharingActive) {
                        ProMapActionChip(
                            label = "Stop Sharing",
                            active = true,
                            activeColor = ProMapRed,
                            onClick = onStopSharing
                        )
                    }
                }

                ProOnlineMapLibreSurface(
                    state = state,
                    friendName = friendName,
                    provider = activeProvider,
                    retryNonce = retryNonce,
                    orientationMode = orientationMode,
                    followMe = followMe,
                    cameraCommand = cameraCommand,
                    onUserDraggedMap = { followMe = false },
                    onRequestRecenter = {
                        if (!state.hasLocationPermission) {
                            onRequestLocationPermission()
                        } else {
                            followMe = true
                            cameraCommand = (cameraCommand.first + 1) to ProMapCameraCommand.RECENTER_ME
                        }
                    },
                    onRequestFitBoth = {
                        followMe = false
                        cameraCommand = (cameraCommand.first + 1) to ProMapCameraCommand.FIT_BOTH
                    },
                    onRequestZoomIn = {
                        cameraCommand = (cameraCommand.first + 1) to ProMapCameraCommand.ZOOM_IN
                    },
                    onRequestZoomOut = {
                        cameraCommand = (cameraCommand.first + 1) to ProMapCameraCommand.ZOOM_OUT
                    },
                    onProviderLoadError = { err -> providerError = err },
                    onAttributionClick = { showAttributionDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(mapHeight)
                )

                // Footer showing live GPS / accuracy / compass heading & attribution link
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val accText = state.localLocation?.snapshot?.accuracyMeters
                        ?.takeIf { it > 0f }
                        ?.let { String.format(Locale.US, "±%.0fm", it) }
                        ?: if (state.hasLocationPermission) "Acquiring GPS…" else "GPS off"
                    val headingText = String.format(Locale.US, "%.0f°", state.compassState.deviceHeadingDegrees)
                    Text(
                        text = "GPS $accText • Heading $headingText",
                        color = ProMapTextSecondary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = activeProvider.attributionText,
                        color = ProMapCyan,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { showAttributionDialog = true }
                    )
                }
            }

            if (showFullscreen) {
                Dialog(
                    onDismissRequest = { showFullscreen = false },
                    properties = DialogProperties(usePlatformDefaultWidth = false)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF020617))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = activeProvider.displayName,
                                color = ProMapTextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            TextButton(onClick = { showFullscreen = false }) {
                                Text("Close", color = ProMapCyan)
                            }
                        }
                        ProOnlineMapLibreSurface(
                            state = state,
                            friendName = friendName,
                            provider = activeProvider,
                            retryNonce = retryNonce,
                            orientationMode = orientationMode,
                            followMe = followMe,
                            cameraCommand = cameraCommand,
                            onUserDraggedMap = { followMe = false },
                            onRequestRecenter = {
                                if (!state.hasLocationPermission) {
                                    onRequestLocationPermission()
                                } else {
                                    followMe = true
                                    cameraCommand = (cameraCommand.first + 1) to ProMapCameraCommand.RECENTER_ME
                                }
                            },
                            onRequestFitBoth = {
                                followMe = false
                                cameraCommand = (cameraCommand.first + 1) to ProMapCameraCommand.FIT_BOTH
                            },
                            onRequestZoomIn = {
                                cameraCommand = (cameraCommand.first + 1) to ProMapCameraCommand.ZOOM_IN
                            },
                            onRequestZoomOut = {
                                cameraCommand = (cameraCommand.first + 1) to ProMapCameraCommand.ZOOM_OUT
                            },
                            onProviderLoadError = { err -> providerError = err },
                            onAttributionClick = { showAttributionDialog = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                    }
                }
            }

            if (showAttributionDialog) {
                AlertDialog(
                    onDismissRequest = { showAttributionDialog = false },
                    title = { Text("Map Attribution & Policy", fontWeight = FontWeight.Bold) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = activeProvider.displayName,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Attribution: ${activeProvider.attributionText}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = activeProvider.termsSummary,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = "Offline Prefetching: ${if (CompliantMapHttpClient.isOfflinePrefetchAllowed(activeProvider)) "Allowed" else "Strictly Disabled"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = ProMapCyan
                            )
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showAttributionDialog = false }) {
                            Text("Close")
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = {
                                showAttributionDialog = false
                                showProviderDialog = true
                            }
                        ) {
                            Text("Configure Provider")
                        }
                    }
                )
            }
        }

        ResolvedFindMapState.Radar -> Unit
    }

    if (showProviderDialog) {
        ProMapProviderConfigDialog(
            currentStreetProvider = streetProvider,
            currentHybridProvider = hybridProvider,
            onSelectOsmTesting = {
                providerStore.selectOpenStreetMapTesting()
                streetProvider = OnlineMapProviderRegistry.OPEN_STREET_MAP_TESTING
                providerError = null
                retryNonce += 1
                showProviderDialog = false
            },
            onSaveCustomStreet = { configured ->
                providerStore.saveCustomStreetProvider(configured)
                streetProvider = configured
                providerError = null
                retryNonce += 1
                showProviderDialog = false
            },
            onSaveHybrid = { configured ->
                providerStore.saveHybridProvider(configured)
                hybridProvider = configured
                providerError = null
                retryNonce += 1
                showProviderDialog = false
            },
            onClearHybrid = {
                providerStore.clearHybridProvider()
                hybridProvider = null
                showProviderDialog = false
            },
            onDismiss = { showProviderDialog = false }
        )
    }
}

@SuppressLint("ClickableViewAccessibility")
@Composable
private fun ProOnlineMapLibreSurface(
    state: FindUiState,
    friendName: String,
    provider: OnlineMapProviderConfig,
    retryNonce: Int,
    orientationMode: ProMapOrientationMode,
    followMe: Boolean,
    cameraCommand: Pair<Int, ProMapCameraCommand>,
    onUserDraggedMap: () -> Unit,
    onRequestRecenter: () -> Unit,
    onRequestFitBoth: () -> Unit,
    onRequestZoomIn: () -> Unit,
    onRequestZoomOut: () -> Unit,
    onProviderLoadError: (String) -> Unit,
    onAttributionClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    remember(context, provider.id, provider.resolvedTileUrl(), provider.resolvedStyleJsonUrl()) {
        runCatching { MapLibre.getInstance(context.applicationContext) }
        CompliantMapHttpClient.configureForMapLibre(context, provider)
        runCatching { ConnectivityReceiver.instance(context.applicationContext).setConnected(true) }
        true
    }

    val userDotBitmap = remember { createProCircleBitmap(ProMapCyan.toArgb(), android.graphics.Color.WHITE, 26) }
    val headingBitmap = remember { createProHeadingBitmap(ProMapCyan.toArgb()) }
    val friendFreshBitmap = remember { createProCircleBitmap(ProMapEmerald.toArgb(), android.graphics.Color.WHITE, 28) }
    val friendStaleBitmap = remember { createProCircleBitmap(ProMapAmber.toArgb(), android.graphics.Color.WHITE, 28) }

    var isLoadingTiles by remember(provider.id, retryNonce) { mutableStateOf(true) }
    var mapLibreMap by remember { mutableStateOf<MapLibreMap?>(null) }
    var loadedStyle by remember { mutableStateOf<Style?>(null) }
    var metersPerPixel by remember { mutableDoubleStateOf(15.0) }
    var hasCenteredOnce by remember(provider.id) { mutableStateOf(false) }

    val mapView = remember(context) {
        MapView(context).apply {
            onCreate(null)
            addOnDidFailLoadingMapListener { errorMsg ->
                isLoadingTiles = false
                onProviderLoadError(errorMsg.ifBlank { "Unable to load map tiles from ${provider.displayName}." })
            }
            addOnDidFinishLoadingStyleListener {
                isLoadingTiles = false
            }
            addOnDidFinishRenderingMapListener {
                isLoadingTiles = false
            }
            setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN,
                    MotionEvent.ACTION_MOVE -> v.parent?.requestDisallowInterceptTouchEvent(true)
                    MotionEvent.ACTION_UP,
                    MotionEvent.ACTION_CANCEL -> v.parent?.requestDisallowInterceptTouchEvent(false)
                }
                false
            }
        }
    }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    LaunchedEffect(mapView) {
        mapView.getMapAsync { map ->
            mapLibreMap = map
            map.uiSettings.apply {
                isLogoEnabled = false
                isAttributionEnabled = false
                isCompassEnabled = false
                isZoomGesturesEnabled = true
                isScrollGesturesEnabled = true
                isRotateGesturesEnabled = true
                isDoubleTapGesturesEnabled = true
                isQuickZoomGesturesEnabled = true
            }
            map.addOnCameraMoveStartedListener { reason ->
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                    onUserDraggedMap()
                }
            }
            map.addOnCameraIdleListener {
                val center = map.cameraPosition.target ?: return@addOnCameraIdleListener
                metersPerPixel = map.projection.getMetersPerPixelAtLatitude(center.latitude).coerceAtLeast(0.05)
            }
        }
    }

    // Load or reload online provider style
    LaunchedEffect(mapLibreMap, provider, retryNonce) {
        val map = mapLibreMap ?: return@LaunchedEffect
        isLoadingTiles = true
        loadedStyle = null
        CompliantMapHttpClient.configureForMapLibre(context, provider)
        map.setMinZoomPreference(provider.minZoom.toDouble())
        map.setMaxZoomPreference(provider.maxZoom.toDouble())

        val styleBuilder = buildOnlineProviderStyleBuilder(provider)
        if (styleBuilder == null) {
            isLoadingTiles = false
            onProviderLoadError("Invalid tile or style URL configured for ${provider.displayName}.")
            return@LaunchedEffect
        }

        map.setStyle(styleBuilder) { style ->
            attachProOverlaysToStyle(
                style = style,
                userDotBitmap = userDotBitmap,
                headingBitmap = headingBitmap,
                friendFreshBitmap = friendFreshBitmap,
                friendStaleBitmap = friendStaleBitmap
            )
            loadedStyle = style
            isLoadingTiles = false

            if (!hasCenteredOnce) {
                val local = state.localLocation?.snapshot
                val remote = state.remoteLocation?.snapshot
                val target = when {
                    local != null -> LatLng(local.latitude, local.longitude)
                    remote != null -> LatLng(remote.latitude, remote.longitude)
                    else -> LatLng(20.0, 0.0)
                }
                val zoom = if (local != null || remote != null) 15.0 else 2.2
                map.moveCamera(CameraUpdateFactory.newLatLngZoom(target, zoom))
                hasCenteredOnce = true
            }
        }
    }

    // Update user dot, accuracy circle, compass heading cone, and friend marker live
    LaunchedEffect(
        loadedStyle,
        state.localLocation,
        state.remoteLocation,
        state.isRemoteLocationStale,
        state.compassState.deviceHeadingDegrees
    ) {
        val style = loadedStyle ?: return@LaunchedEffect
        updateProLiveOverlays(style = style, state = state)
    }

    // Follow-Me & North-Up / Heading-Up tracking
    LaunchedEffect(
        mapLibreMap,
        loadedStyle,
        followMe,
        orientationMode,
        state.localLocation,
        state.compassState.deviceHeadingDegrees
    ) {
        val map = mapLibreMap ?: return@LaunchedEffect
        if (loadedStyle == null) return@LaunchedEffect
        val currentPos = map.cameraPosition
        if (followMe) {
            val target = state.localLocation?.snapshot?.let { LatLng(it.latitude, it.longitude) }
                ?: state.remoteLocation?.snapshot?.let { LatLng(it.latitude, it.longitude) }
            if (target != null) {
                val targetBearing = if (orientationMode == ProMapOrientationMode.HEADING_UP) {
                    state.compassState.deviceHeadingDegrees.toDouble()
                } else {
                    0.0
                }
                val updated = CameraPosition.Builder(currentPos)
                    .target(target)
                    .zoom(if (currentPos.zoom < 4.0) 15.0 else currentPos.zoom)
                    .bearing(targetBearing)
                    .build()
                map.easeCamera(CameraUpdateFactory.newCameraPosition(updated), 350)
            }
        } else if (orientationMode == ProMapOrientationMode.NORTH_UP && currentPos.bearing != 0.0) {
            val updated = CameraPosition.Builder(currentPos).bearing(0.0).build()
            map.easeCamera(CameraUpdateFactory.newCameraPosition(updated), 250)
        }
    }

    // Explicit button commands (Zoom In, Zoom Out, Current Location, Fit Both)
    LaunchedEffect(cameraCommand, mapLibreMap) {
        val map = mapLibreMap ?: return@LaunchedEffect
        val (_, cmd) = cameraCommand
        when (cmd) {
            ProMapCameraCommand.NONE -> Unit
            ProMapCameraCommand.ZOOM_IN -> map.easeCamera(CameraUpdateFactory.zoomIn(), 220)
            ProMapCameraCommand.ZOOM_OUT -> map.easeCamera(CameraUpdateFactory.zoomOut(), 220)
            ProMapCameraCommand.RECENTER_ME -> {
                val loc = state.localLocation?.snapshot ?: return@LaunchedEffect
                map.easeCamera(
                    CameraUpdateFactory.newLatLngZoom(
                        LatLng(loc.latitude, loc.longitude),
                        map.cameraPosition.zoom.coerceAtLeast(15.0)
                    ),
                    350
                )
            }
            ProMapCameraCommand.FIT_BOTH -> {
                val local = state.localLocation?.snapshot
                val remote = state.remoteLocation?.snapshot
                if (local != null && remote != null) {
                    val bounds = LatLngBounds.Builder()
                        .include(LatLng(local.latitude, local.longitude))
                        .include(LatLng(remote.latitude, remote.longitude))
                        .build()
                    map.easeCamera(CameraUpdateFactory.newLatLngBounds(bounds, 96), 400)
                }
            }
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF060B16))
            .border(1.dp, ProMapBorder, RoundedCornerShape(14.dp))
    ) {
        AndroidView(
            factory = { mapView },
            modifier = Modifier.fillMaxSize()
        )

        // Top-left scale + compass bearing + friend distance pill
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ProScaleAndHeadingBadge(
                metersPerPixel = metersPerPixel,
                headingDegrees = state.compassState.deviceHeadingDegrees
            )
            if (state.remoteLocation != null) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xD9020617))
                        .border(1.dp, ProMapBorder, RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (state.isRemoteLocationStale) ProMapAmber else ProMapEmerald)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "${friendName.take(12)} • ${state.distanceFormatted}",
                        color = ProMapTextPrimary,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }

        // Loading indicator overlay while tiles/style load
        if (isLoadingTiles) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xDD020617))
                    .border(1.dp, ProMapCyan.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = ProMapCyan
                )
                Text(
                    text = "Loading map…",
                    color = ProMapTextPrimary,
                    fontSize = 11.sp
                )
            }
        }

        // Right-side map navigation controls (Zoom In / Zoom Out / Current Location / Fit Both)
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ProFloatingMapButton(
                icon = Icons.Default.Add,
                contentDescription = "Zoom In",
                onClick = onRequestZoomIn
            )
            ProFloatingMapButton(
                icon = Icons.Default.Remove,
                contentDescription = "Zoom Out",
                onClick = onRequestZoomOut
            )
            ProFloatingMapButton(
                icon = Icons.Default.MyLocation,
                contentDescription = "Current Location",
                tint = if (followMe && state.hasLocationPermission) ProMapCyan else ProMapTextPrimary,
                onClick = onRequestRecenter
            )
            if (state.remoteLocation != null) {
                ProFloatingMapButton(
                    icon = Icons.Default.CenterFocusStrong,
                    contentDescription = "Fit Both Devices",
                    tint = ProMapEmerald,
                    onClick = onRequestFitBoth
                )
            }
        }

        // Mandatory always-visible provider attribution badge (e.g. "© OpenStreetMap contributors")
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(8.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xD9020617))
                .border(1.dp, ProMapBorder, RoundedCornerShape(8.dp))
                .clickable(onClick = onAttributionClick)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = provider.attributionText,
                color = ProMapTextPrimary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

private fun buildOnlineProviderStyleBuilder(provider: OnlineMapProviderConfig): Style.Builder? {
    if (!provider.isValidForFormat()) return null
    return when (provider.format) {
        MapProviderTileFormat.VECTOR_STYLE_JSON -> {
            val styleUrl = provider.resolvedStyleJsonUrl() ?: return null
            Style.Builder().fromUri(styleUrl)
        }
        MapProviderTileFormat.RASTER_XYZ -> {
            val tileUrl = provider.resolvedTileUrl() ?: return null
            val tileSet = TileSet("2.2.0", tileUrl).apply {
                minZoom = provider.minZoom.toFloat()
                maxZoom = provider.maxZoom.toFloat()
                attribution = provider.attributionText
            }
            Style.Builder()
                .withLayer(
                    BackgroundLayer("bl-pro-bg")
                        .withProperties(PropertyFactory.backgroundColor("#060B16"))
                )
                .withSource(RasterSource(PRO_SRC_RASTER_BASE, tileSet, provider.tileSize))
                .withLayer(
                    RasterLayer("bl-pro-raster-layer", PRO_SRC_RASTER_BASE)
                        .withProperties(PropertyFactory.rasterOpacity(1.0f))
                )
        }
        MapProviderTileFormat.SATELLITE_HYBRID_RASTER -> {
            val satUrl = provider.resolvedTileUrl() ?: return null
            val satTileSet = TileSet("2.2.0", satUrl).apply {
                minZoom = provider.minZoom.toFloat()
                maxZoom = provider.maxZoom.toFloat()
                attribution = provider.attributionText
            }
            val builder = Style.Builder()
                .withLayer(
                    BackgroundLayer("bl-pro-bg")
                        .withProperties(PropertyFactory.backgroundColor("#020617"))
                )
                .withSource(RasterSource(PRO_SRC_RASTER_BASE, satTileSet, provider.tileSize))
                .withLayer(
                    RasterLayer("bl-pro-sat-layer", PRO_SRC_RASTER_BASE)
                        .withProperties(PropertyFactory.rasterOpacity(1.0f))
                )
            val labelsUrl = provider.resolvedLabelOverlayUrl()
            if (!labelsUrl.isNullOrBlank()) {
                val labelsTileSet = TileSet("2.2.0", labelsUrl).apply {
                    minZoom = provider.minZoom.toFloat()
                    maxZoom = provider.maxZoom.toFloat()
                }
                builder
                    .withSource(RasterSource(PRO_SRC_RASTER_LABELS, labelsTileSet, provider.tileSize))
                    .withLayer(
                        RasterLayer("bl-pro-labels-layer", PRO_SRC_RASTER_LABELS)
                            .withProperties(PropertyFactory.rasterOpacity(0.95f))
                    )
            }
            builder
        }
    }
}

private fun attachProOverlaysToStyle(
    style: Style,
    userDotBitmap: Bitmap,
    headingBitmap: Bitmap,
    friendFreshBitmap: Bitmap,
    friendStaleBitmap: Bitmap
) {
    runCatching { style.addImage(PRO_IMG_USER, userDotBitmap) }
    runCatching { style.addImage(PRO_IMG_HEADING, headingBitmap) }
    runCatching { style.addImage(PRO_IMG_FRIEND_FRESH, friendFreshBitmap) }
    runCatching { style.addImage(PRO_IMG_FRIEND_STALE, friendStaleBitmap) }

    if (style.getSource(PRO_SRC_ACCURACY) == null) {
        style.addSource(GeoJsonSource(PRO_SRC_ACCURACY))
        style.addLayer(
            FillLayer("bl-pro-accuracy-fill", PRO_SRC_ACCURACY)
                .withProperties(
                    PropertyFactory.fillColor(Expression.get("fillColor")),
                    PropertyFactory.fillOpacity(0.18f)
                )
        )
        style.addLayer(
            LineLayer("bl-pro-accuracy-stroke", PRO_SRC_ACCURACY)
                .withProperties(
                    PropertyFactory.lineColor(Expression.get("strokeColor")),
                    PropertyFactory.lineWidth(1.4f),
                    PropertyFactory.lineOpacity(0.65f)
                )
        )
    }

    if (style.getSource(PRO_SRC_LINK) == null) {
        style.addSource(GeoJsonSource(PRO_SRC_LINK))
        style.addLayer(
            LineLayer("bl-pro-link-layer", PRO_SRC_LINK)
                .withProperties(
                    PropertyFactory.lineColor("#38BDF8"),
                    PropertyFactory.lineWidth(2.4f),
                    PropertyFactory.lineDasharray(arrayOf(3f, 2.5f)),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND)
                )
        )
    }

    if (style.getSource(PRO_SRC_MARKERS) == null) {
        style.addSource(GeoJsonSource(PRO_SRC_MARKERS))
        style.addLayer(
            SymbolLayer("bl-pro-markers-layer", PRO_SRC_MARKERS)
                .withProperties(
                    PropertyFactory.iconImage(Expression.get("icon")),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                    PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                    PropertyFactory.iconRotate(Expression.get("rotation")),
                    PropertyFactory.iconAnchor(Property.ICON_ANCHOR_CENTER)
                )
        )
    }
}

private fun updateProLiveOverlays(
    style: Style,
    state: FindUiState
) {
    val accuracyFeatures = mutableListOf<Feature>()
    val linkFeatures = mutableListOf<Feature>()
    val markerFeatures = mutableListOf<Feature>()

    val local = state.localLocation?.snapshot
    val remote = state.remoteLocation?.snapshot

    if (local != null) {
        if (local.accuracyMeters > 0f) {
            val circle = proGeodesicCirclePolygon(local.latitude, local.longitude, local.accuracyMeters.toDouble())
            accuracyFeatures += Feature.fromGeometry(circle).apply {
                addStringProperty("fillColor", "#38BDF8")
                addStringProperty("strokeColor", "#0284C7")
            }
        }
        markerFeatures += Feature.fromGeometry(Point.fromLngLat(local.longitude, local.latitude)).apply {
            addStringProperty("icon", PRO_IMG_HEADING)
            addNumberProperty("rotation", state.compassState.deviceHeadingDegrees.toDouble())
        }
        markerFeatures += Feature.fromGeometry(Point.fromLngLat(local.longitude, local.latitude)).apply {
            addStringProperty("icon", PRO_IMG_USER)
            addNumberProperty("rotation", 0.0)
        }
    }

    if (remote != null) {
        if (remote.accuracyMeters > 0f) {
            val friendColor = if (state.isRemoteLocationStale) "#F59E0B" else "#10B981"
            val circle = proGeodesicCirclePolygon(remote.latitude, remote.longitude, remote.accuracyMeters.toDouble())
            accuracyFeatures += Feature.fromGeometry(circle).apply {
                addStringProperty("fillColor", friendColor)
                addStringProperty("strokeColor", friendColor)
            }
        }
        if (local != null) {
            linkFeatures += Feature.fromGeometry(
                LineString.fromLngLats(
                    listOf(
                        Point.fromLngLat(local.longitude, local.latitude),
                        Point.fromLngLat(remote.longitude, remote.latitude)
                    )
                )
            )
        }
        markerFeatures += Feature.fromGeometry(Point.fromLngLat(remote.longitude, remote.latitude)).apply {
            addStringProperty("icon", if (state.isRemoteLocationStale) PRO_IMG_FRIEND_STALE else PRO_IMG_FRIEND_FRESH)
            addNumberProperty("rotation", 0.0)
        }
    }

    (style.getSource(PRO_SRC_ACCURACY) as? GeoJsonSource)?.setGeoJson(FeatureCollection.fromFeatures(accuracyFeatures))
    (style.getSource(PRO_SRC_LINK) as? GeoJsonSource)?.setGeoJson(FeatureCollection.fromFeatures(linkFeatures))
    (style.getSource(PRO_SRC_MARKERS) as? GeoJsonSource)?.setGeoJson(FeatureCollection.fromFeatures(markerFeatures))
}

@Composable
private fun ProMapProviderConfigDialog(
    currentStreetProvider: OnlineMapProviderConfig,
    currentHybridProvider: OnlineMapProviderConfig?,
    onSelectOsmTesting: () -> Unit,
    onSaveCustomStreet: (OnlineMapProviderConfig) -> Unit,
    onSaveHybrid: (OnlineMapProviderConfig) -> Unit,
    onClearHybrid: () -> Unit,
    onDismiss: () -> Unit
) {
    var modeTab by remember { mutableIntStateOf(0) } // 0 = Street, 1 = Satellite Hybrid
    var streetFormat by remember {
        mutableStateOf(
            if (currentStreetProvider.format == MapProviderTileFormat.VECTOR_STYLE_JSON) {
                MapProviderTileFormat.VECTOR_STYLE_JSON
            } else {
                MapProviderTileFormat.RASTER_XYZ
            }
        )
    }
    var streetName by remember { mutableStateOf(if (currentStreetProvider.id == OnlineMapProviderRegistry.CUSTOM_STREET_ID) currentStreetProvider.displayName else "") }
    var streetUrl by remember {
        mutableStateOf(
            if (currentStreetProvider.id == OnlineMapProviderRegistry.CUSTOM_STREET_ID) {
                currentStreetProvider.styleJsonUrl ?: currentStreetProvider.tileUrlTemplate.orEmpty()
            } else ""
        )
    }
    var streetAttr by remember { mutableStateOf(if (currentStreetProvider.id == OnlineMapProviderRegistry.CUSTOM_STREET_ID) currentStreetProvider.attributionText else "") }
    var streetApiParam by remember { mutableStateOf((currentStreetProvider.auth as? MapProviderAuth.QueryParam)?.paramName ?: "key") }
    var streetApiKey by remember { mutableStateOf((currentStreetProvider.auth as? MapProviderAuth.QueryParam)?.apiKey.orEmpty()) }

    var hybridName by remember { mutableStateOf(currentHybridProvider?.displayName.orEmpty()) }
    var hybridSatUrl by remember { mutableStateOf(currentHybridProvider?.tileUrlTemplate.orEmpty()) }
    var hybridLabelsUrl by remember { mutableStateOf(currentHybridProvider?.labelOverlayUrlTemplate.orEmpty()) }
    var hybridAttr by remember { mutableStateOf(currentHybridProvider?.attributionText.orEmpty()) }
    var hybridApiParam by remember { mutableStateOf((currentHybridProvider?.auth as? MapProviderAuth.QueryParam)?.paramName ?: "key") }
    var hybridApiKey by remember { mutableStateOf((currentHybridProvider?.auth as? MapProviderAuth.QueryParam)?.apiKey.orEmpty()) }

    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Online Map Providers", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = modeTab == 0,
                        onClick = { modeTab = 0; validationError = null },
                        label = { Text("Street Provider") }
                    )
                    FilterChip(
                        selected = modeTab == 1,
                        onClick = { modeTab = 1; validationError = null },
                        label = { Text("Satellite Hybrid") }
                    )
                }

                validationError?.let { err ->
                    Text(err, color = ProMapRed, style = MaterialTheme.typography.bodySmall)
                }

                if (modeTab == 0) {
                    Text(
                        text = "Default testing provider: OpenStreetMap Standard (community tile server, OSM Tile Usage Policy, no offline prefetch). Switch to a hosted/self-hosted provider for production.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = onSelectOsmTesting,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Use OpenStreetMap Standard (Testing)")
                    }
                    HorizontalDivider()
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = streetFormat == MapProviderTileFormat.RASTER_XYZ,
                            onClick = { streetFormat = MapProviderTileFormat.RASTER_XYZ },
                            label = { Text("Raster XYZ") }
                        )
                        FilterChip(
                            selected = streetFormat == MapProviderTileFormat.VECTOR_STYLE_JSON,
                            onClick = { streetFormat = MapProviderTileFormat.VECTOR_STYLE_JSON },
                            label = { Text("Vector Style JSON") }
                        )
                    }
                    OutlinedTextField(
                        value = streetName,
                        onValueChange = { streetName = it },
                        label = { Text("Provider Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = streetUrl,
                        onValueChange = { streetUrl = it },
                        label = {
                            Text(
                                if (streetFormat == MapProviderTileFormat.RASTER_XYZ) {
                                    "HTTPS Tile URL ({z}/{x}/{y})"
                                } else {
                                    "HTTPS Vector style.json URL"
                                }
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = streetAttr,
                        onValueChange = { streetAttr = it },
                        label = { Text("Required Attribution") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = streetApiParam,
                        onValueChange = { streetApiParam = it },
                        label = { Text("API Key Query Param (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = streetApiKey,
                        onValueChange = { streetApiKey = it },
                        label = { Text("API Key (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            val auth = if (streetApiKey.isNotBlank() && streetApiParam.isNotBlank()) {
                                MapProviderAuth.QueryParam(streetApiParam.trim(), streetApiKey.trim())
                            } else {
                                MapProviderAuth.None
                            }
                            OnlineMapProviderRegistry.createHostedStreetProvider(
                                displayName = streetName,
                                format = streetFormat,
                                endpointUrl = streetUrl,
                                attributionText = streetAttr,
                                auth = auth
                            ).fold(
                                onSuccess = onSaveCustomStreet,
                                onFailure = { validationError = it.message }
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Save Hosted Street Provider")
                    }
                } else {
                    Text(
                        text = "Configure a genuine satellite imagery provider plus optional street labels overlay. Standard street tiles cannot be used as satellite imagery.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = hybridName,
                        onValueChange = { hybridName = it },
                        label = { Text("Satellite Provider Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = hybridSatUrl,
                        onValueChange = { hybridSatUrl = it },
                        label = { Text("HTTPS Satellite Imagery URL ({z}/{x}/{y})") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = hybridLabelsUrl,
                        onValueChange = { hybridLabelsUrl = it },
                        label = { Text("HTTPS Street Labels Overlay URL (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = hybridAttr,
                        onValueChange = { hybridAttr = it },
                        label = { Text("Satellite Imagery Attribution") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = hybridApiParam,
                        onValueChange = { hybridApiParam = it },
                        label = { Text("API Key Query Param (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = hybridApiKey,
                        onValueChange = { hybridApiKey = it },
                        label = { Text("API Key (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            val auth = if (hybridApiKey.isNotBlank() && hybridApiParam.isNotBlank()) {
                                MapProviderAuth.QueryParam(hybridApiParam.trim(), hybridApiKey.trim())
                            } else {
                                MapProviderAuth.None
                            }
                            OnlineMapProviderRegistry.createGenuineHybridProvider(
                                displayName = hybridName,
                                satelliteTileUrl = hybridSatUrl,
                                streetLabelsOverlayUrl = hybridLabelsUrl,
                                attributionText = hybridAttr,
                                auth = auth
                            ).fold(
                                onSuccess = onSaveHybrid,
                                onFailure = { validationError = it.message }
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Save Satellite Hybrid Provider")
                    }
                    if (currentHybridProvider != null) {
                        TextButton(
                            onClick = onClearHybrid,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Remove Satellite Provider", color = ProMapRed)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun ProOfflineStatusStrip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    message: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
        Text(text = message, color = accent, fontSize = 11.sp)
    }
}

@Composable
private fun ProMapFallbackCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    title: String,
    message: String,
    primaryLabel: String,
    onPrimaryClick: () -> Unit,
    secondaryLabel: String? = null,
    onSecondaryClick: (() -> Unit)? = null,
    tertiaryLabel: String? = null,
    onTertiaryClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(ProMapCardBg)
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(24.dp))
        }
        Text(
            text = title,
            color = ProMapTextPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = message,
            color = ProMapTextSecondary,
            fontSize = 12.sp
        )
        Button(
            onClick = onPrimaryClick,
            colors = ButtonDefaults.buttonColors(containerColor = accent),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(primaryLabel, color = Color.Black, fontWeight = FontWeight.Bold)
        }
        if (secondaryLabel != null && onSecondaryClick != null) {
            OutlinedButton(
                onClick = onSecondaryClick,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(secondaryLabel, color = ProMapTextPrimary)
            }
        }
        if (tertiaryLabel != null && onTertiaryClick != null) {
            TextButton(onClick = onTertiaryClick) {
                Text(tertiaryLabel, color = ProMapCyan)
            }
        }
    }
}

@Composable
private fun ProMapActionChip(
    label: String,
    active: Boolean,
    activeColor: Color = ProMapCyan,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (active) activeColor.copy(alpha = 0.18f) else Color(0xFF1E293B),
        border = BorderStroke(1.dp, if (active) activeColor.copy(alpha = 0.5f) else ProMapBorder)
    ) {
        Text(
            text = label,
            color = if (active) activeColor else ProMapTextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun ProFloatingMapButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color = ProMapTextPrimary,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xD9020617))
            .border(1.dp, ProMapBorder, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun ProScaleAndHeadingBadge(
    metersPerPixel: Double,
    headingDegrees: Float
) {
    val targetMeters = metersPerPixel * 64.0
    val niceDistances = listOf(10.0, 20.0, 50.0, 100.0, 200.0, 500.0, 1000.0, 2000.0, 5000.0, 10_000.0, 20_000.0, 50_000.0)
    val selected = niceDistances.firstOrNull { it >= targetMeters } ?: niceDistances.last()
    val label = if (selected >= 1000.0) {
        String.format(Locale.US, "%.0f km", selected / 1000.0)
    } else {
        String.format(Locale.US, "%.0f m", selected)
    }

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xD9020617))
            .border(1.dp, ProMapBorder, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Explore,
            contentDescription = "Compass orientation",
            tint = ProMapCyan,
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = String.format(Locale.US, "%s • %.0f°", label, headingDegrees),
            color = ProMapTextPrimary,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}

private fun proGeodesicCirclePolygon(lat: Double, lon: Double, radiusMeters: Double, steps: Int = 48): Polygon {
    val points = ArrayList<Point>(steps + 1)
    val earthRadius = 6_371_000.0
    val angularDist = (radiusMeters.coerceAtLeast(1.0)) / earthRadius
    val latRad = lat * PI / 180.0
    val lonRad = lon * PI / 180.0

    for (i in 0..steps) {
        val bearing = 2.0 * PI * i / steps
        val destLat = asin(
            sin(latRad) * cos(angularDist) + cos(latRad) * sin(angularDist) * cos(bearing)
        )
        val destLon = lonRad + atan2(
            sin(bearing) * sin(angularDist) * cos(latRad),
            cos(angularDist) - sin(latRad) * sin(destLat)
        )
        points.add(Point.fromLngLat(destLon * 180.0 / PI, destLat * 180.0 / PI))
    }
    return Polygon.fromOuterInner(LineString.fromLngLats(points))
}

private fun createProCircleBitmap(fillColor: Int, strokeColor: Int, diameterPx: Int): Bitmap {
    val bmp = Bitmap.createBitmap(diameterPx, diameterPx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val center = diameterPx / 2f
    canvas.drawCircle(center, center, center - 1f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = strokeColor })
    canvas.drawCircle(center, center, center - 4.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillColor })
    return bmp
}

private fun createProHeadingBitmap(color: Int): Bitmap {
    val size = 76
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val cx = size / 2f
    val cy = size / 2f
    val conePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = android.graphics.Color.argb(
            90,
            android.graphics.Color.red(color),
            android.graphics.Color.green(color),
            android.graphics.Color.blue(color)
        )
    }
    val conePath = AndroidPath().apply {
        moveTo(cx, cy)
        lineTo(cx - 18f, 6f)
        lineTo(cx + 18f, 6f)
        close()
    }
    canvas.drawPath(conePath, conePaint)
    val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    val arrowPath = AndroidPath().apply {
        moveTo(cx, 6f)
        lineTo(cx - 8f, 22f)
        lineTo(cx, 18f)
        lineTo(cx + 8f, 22f)
        close()
    }
    canvas.drawPath(arrowPath, arrowPaint)
    return bmp
}
