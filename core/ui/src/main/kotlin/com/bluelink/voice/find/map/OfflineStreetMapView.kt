package com.bluelink.voice.find.map

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.view.MotionEvent
import android.widget.FrameLayout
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.bluelink.voice.find.FindUiState
import com.bluelink.voice.find.MapOrientationMode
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
import org.maplibre.android.style.sources.VectorSource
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

private val StreetBg = Color(0xFF060B16)
private val StreetCardBg = Color(0xFF0F172A)
private val StreetCardBorder = Color(0xFF1E293B)
private val StreetCyan = Color(0xFF38BDF8)
private val StreetEmerald = Color(0xFF10B981)
private val StreetAmber = Color(0xFFF59E0B)
private val StreetRed = Color(0xFFEF4444)
private val StreetTextPrimary = Color(0xFFF8FAFC)
private val StreetTextSecondary = Color(0xFF94A3B8)

private const val SRC_OSM_VECTOR = "bl-osm-vector"
private const val SRC_OSM_RASTER = "bl-osm-raster"
private const val SRC_ACCURACY = "bl-accuracy-src"
private const val SRC_PROXIMITY = "bl-proximity-src"
private const val SRC_LINK = "bl-link-src"
private const val SRC_MARKERS = "bl-markers-src"

private const val IMG_USER_DOT = "bl-user-dot"
private const val IMG_HEADING_ARROW = "bl-heading-arrow"
private const val IMG_FRIEND_FRESH = "bl-friend-fresh"
private const val IMG_FRIEND_STALE = "bl-friend-stale"

object MapLibreOfflineInitializer {
    @Volatile
    private var initialized = false

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val appContext = context.applicationContext
            MapLibre.getInstance(appContext)
            // Enforce offline-only behavior BEFORE any MapView starts:
            // Setting connected = false ensures ConnectivityReceiver.isNetworkActive()
            // (which calls ConnectivityManager.getActiveNetworkInfo()) is NEVER invoked,
            // allowing BlueLink Free to omit ACCESS_NETWORK_STATE without SecurityException.
            runCatching { ConnectivityReceiver.instance(appContext).setConnected(false) }
            runCatching { MapLibre.setConnected(false) }
            initialized = true
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OfflineStreetMapCard(
    state: FindUiState,
    friendName: String,
    displayMode: MapDisplayMode,
    activePackage: OfflineMapPackage?,
    coverageStatus: OfflineMapCoverageStatus,
    onOpenMapManager: () -> Unit,
    onSwitchToRadar: () -> Unit,
    onStopSharing: () -> Unit,
    modifier: Modifier = Modifier,
    mapHeight: Dp = 320.dp,
    allowExpand: Boolean = true
) {
    var orientationMode by remember { mutableStateOf(MapOrientationMode.NORTH_UP) }
    var followMe by remember { mutableStateOf(true) }
    var showFullscreen by remember { mutableStateOf(false) }
    var showAttributionDialog by remember { mutableStateOf(false) }
    var mapCommandNonce by remember { mutableStateOf(0 to MapCameraCommand.NONE) }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = StreetCardBg),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, StreetCardBorder, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = if (displayMode == MapDisplayMode.HYBRID) Icons.Default.Layers else Icons.Default.Map,
                        contentDescription = null,
                        tint = StreetCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = if (displayMode == MapDisplayMode.HYBRID) {
                                "OFFLINE HYBRID MAP"
                            } else {
                                "OFFLINE STREET MAP"
                            },
                            color = StreetCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        Text(
                            text = activePackage?.let { "${it.name} • ${it.format.label}" }
                                ?: "No offline map package installed",
                            color = StreetTextSecondary,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    StreetControlChip(
                        label = orientationMode.label,
                        active = orientationMode == MapOrientationMode.HEADING_UP,
                        onClick = {
                            orientationMode = if (orientationMode == MapOrientationMode.NORTH_UP) {
                                MapOrientationMode.HEADING_UP
                            } else {
                                MapOrientationMode.NORTH_UP
                            }
                        }
                    )
                    if (allowExpand && activePackage != null && activePackage.isValid) {
                        IconButton(
                            onClick = { showFullscreen = true },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                Icons.Default.Fullscreen,
                                contentDescription = "Expand Map",
                                tint = StreetTextPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Coverage warning banner
            when (coverageStatus) {
                is OfflineMapCoverageStatus.AreaNotCovered -> {
                    CoverageWarningStrip(
                        message = coverageStatus.message,
                        onOpenMapManager = onOpenMapManager
                    )
                }
                is OfflineMapCoverageStatus.PartialCoverage -> {
                    CoverageWarningStrip(
                        message = "${coverageStatus.uncoveredTarget} is outside \"${coverageStatus.activePackage.name}\" bounds.",
                        onOpenMapManager = onOpenMapManager
                    )
                }
                else -> Unit
            }

            if (activePackage == null || !activePackage.isValid) {
                NoOfflineMapPlaceholder(
                    onOpenMapManager = onOpenMapManager,
                    onSwitchToRadar = onSwitchToRadar,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(mapHeight)
                )
            } else {
                // Quick map actions strip
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StreetControlChip(
                        label = if (followMe) "Follow: ON" else "Follow: OFF",
                        active = followMe,
                        onClick = {
                            followMe = !followMe
                            if (followMe) {
                                mapCommandNonce = (mapCommandNonce.first + 1) to MapCameraCommand.RECENTER_ME
                            }
                        }
                    )
                    StreetControlChip(
                        label = "Fit Both",
                        active = false,
                        onClick = {
                            followMe = false
                            mapCommandNonce = (mapCommandNonce.first + 1) to MapCameraCommand.FIT_BOTH
                        }
                    )
                    StreetControlChip(
                        label = "Offline Maps",
                        active = false,
                        onClick = onOpenMapManager
                    )
                    if (state.isSharingActive) {
                        StreetControlChip(
                            label = "Stop Sharing",
                            active = true,
                            activeColor = StreetRed,
                            onClick = onStopSharing
                        )
                    }
                }

                OfflineMapLibreSurface(
                    state = state,
                    friendName = friendName,
                    displayMode = displayMode,
                    mapPackage = activePackage,
                    orientationMode = orientationMode,
                    followMe = followMe,
                    cameraCommand = mapCommandNonce,
                    onUserDraggedMap = { followMe = false },
                    onRequestRecenter = {
                        followMe = true
                        mapCommandNonce = (mapCommandNonce.first + 1) to MapCameraCommand.RECENTER_ME
                    },
                    onRequestFitBoth = {
                        followMe = false
                        mapCommandNonce = (mapCommandNonce.first + 1) to MapCameraCommand.FIT_BOTH
                    },
                    onRequestZoomIn = {
                        mapCommandNonce = (mapCommandNonce.first + 1) to MapCameraCommand.ZOOM_IN
                    },
                    onRequestZoomOut = {
                        mapCommandNonce = (mapCommandNonce.first + 1) to MapCameraCommand.ZOOM_OUT
                    },
                    onAttributionClick = { showAttributionDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(mapHeight)
                )

                StreetMapFooter(
                    state = state,
                    friendName = friendName,
                    displayMode = displayMode,
                    activePackage = activePackage,
                    onAttributionClick = { showAttributionDialog = true }
                )
            }
        }
    }

    if (showFullscreen && activePackage != null && activePackage.isValid) {
        Dialog(
            onDismissRequest = { showFullscreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF020617))
                    .padding(12.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${displayMode.label.uppercase()} MAP • $friendName",
                                color = StreetTextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${activePackage.name} • Pinch to zoom • Drag to pan",
                                color = StreetTextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (state.isSharingActive) {
                                StreetControlChip(
                                    label = "Stop Sharing",
                                    active = true,
                                    activeColor = StreetRed,
                                    onClick = onStopSharing
                                )
                            }
                            StreetControlChip(
                                label = orientationMode.label,
                                active = orientationMode == MapOrientationMode.HEADING_UP,
                                onClick = {
                                    orientationMode = if (orientationMode == MapOrientationMode.NORTH_UP) {
                                        MapOrientationMode.HEADING_UP
                                    } else {
                                        MapOrientationMode.NORTH_UP
                                    }
                                }
                            )
                            IconButton(onClick = { showFullscreen = false }) {
                                Icon(Icons.Default.Close, contentDescription = "Close Fullscreen", tint = StreetTextPrimary)
                            }
                        }
                    }

                    OfflineMapLibreSurface(
                        state = state,
                        friendName = friendName,
                        displayMode = displayMode,
                        mapPackage = activePackage,
                        orientationMode = orientationMode,
                        followMe = followMe,
                        cameraCommand = mapCommandNonce,
                        onUserDraggedMap = { followMe = false },
                        onRequestRecenter = {
                            followMe = true
                            mapCommandNonce = (mapCommandNonce.first + 1) to MapCameraCommand.RECENTER_ME
                        },
                        onRequestFitBoth = {
                            followMe = false
                            mapCommandNonce = (mapCommandNonce.first + 1) to MapCameraCommand.FIT_BOTH
                        },
                        onRequestZoomIn = {
                            mapCommandNonce = (mapCommandNonce.first + 1) to MapCameraCommand.ZOOM_IN
                        },
                        onRequestZoomOut = {
                            mapCommandNonce = (mapCommandNonce.first + 1) to MapCameraCommand.ZOOM_OUT
                        },
                        onAttributionClick = { showAttributionDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )

                    StreetMapFooter(
                        state = state,
                        friendName = friendName,
                        displayMode = displayMode,
                        activePackage = activePackage,
                        onAttributionClick = { showAttributionDialog = true }
                    )
                }
            }
        }
    }

    if (showAttributionDialog) {
        OsmAttributionDialog(
            activePackage = activePackage,
            onDismiss = { showAttributionDialog = false }
        )
    }
}

private enum class MapCameraCommand {
    NONE,
    ZOOM_IN,
    ZOOM_OUT,
    RECENTER_ME,
    FIT_BOTH
}

@SuppressLint("ClickableViewAccessibility")
@Composable
private fun OfflineMapLibreSurface(
    state: FindUiState,
    friendName: String,
    displayMode: MapDisplayMode,
    mapPackage: OfflineMapPackage,
    orientationMode: MapOrientationMode,
    followMe: Boolean,
    cameraCommand: Pair<Int, MapCameraCommand>,
    onUserDraggedMap: () -> Unit,
    onRequestRecenter: () -> Unit,
    onRequestFitBoth: () -> Unit,
    onRequestZoomIn: () -> Unit,
    onRequestZoomOut: () -> Unit,
    onAttributionClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    remember(context) {
        MapLibreOfflineInitializer.ensureInitialized(context)
        true
    }

    val userDotBitmap = remember { createCircleMarkerBitmap(StreetCyan.toArgb(), android.graphics.Color.WHITE, 26) }
    val headingBitmap = remember { createHeadingArrowBitmap(StreetCyan.toArgb()) }
    val friendFreshBitmap = remember { createCircleMarkerBitmap(StreetEmerald.toArgb(), android.graphics.Color.WHITE, 28) }
    val friendStaleBitmap = remember { createCircleMarkerBitmap(StreetAmber.toArgb(), android.graphics.Color.WHITE, 28) }

    val mapView = remember(context) {
        MapView(context).apply {
            onCreate(null)
            // Prevent parent LazyColumn from stealing drag/pinch gestures on the map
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

    var mapLibreMap by remember { mutableStateOf<MapLibreMap?>(null) }
    var loadedStyle by remember { mutableStateOf<Style?>(null) }
    var metersPerPixel by remember { mutableDoubleStateOf(10.0) }
    var hasCenteredOnce by remember(mapPackage.id) { mutableStateOf(false) }

    // Lifecycle forwarding required by MapView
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

    // Bind MapLibreMap asynchronously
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

    // Load or reload style when active mapPackage changes
    LaunchedEffect(mapLibreMap, mapPackage.id, mapPackage.filePath) {
        val map = mapLibreMap ?: return@LaunchedEffect
        loadedStyle = null
        map.setMinZoomPreference(mapPackage.minZoom.toDouble())
        map.setMaxZoomPreference(mapPackage.maxZoom.coerceAtLeast(18).toDouble())

        val styleBuilder = buildOfflineStyleBuilder(
            mapPackage = mapPackage,
            userDotBitmap = userDotBitmap,
            headingBitmap = headingBitmap,
            friendFreshBitmap = friendFreshBitmap,
            friendStaleBitmap = friendStaleBitmap
        )
        map.setStyle(styleBuilder) { style ->
            loadedStyle = style
            if (!hasCenteredOnce) {
                val initialLatLng = when {
                    state.localLocation != null -> LatLng(
                        state.localLocation!!.snapshot.latitude,
                        state.localLocation!!.snapshot.longitude
                    )
                    state.remoteLocation != null -> LatLng(
                        state.remoteLocation!!.snapshot.latitude,
                        state.remoteLocation!!.snapshot.longitude
                    )
                    mapPackage.bounds != null -> {
                        val (lat, lon) = mapPackage.bounds!!.centerLatLon()
                        LatLng(lat, lon)
                    }
                    else -> LatLng(0.0, 0.0)
                }
                val initialZoom = if (state.localLocation != null || state.remoteLocation != null) {
                    15.0.coerceIn(mapPackage.minZoom.toDouble(), mapPackage.maxZoom.coerceAtLeast(16).toDouble())
                } else {
                    ((mapPackage.minZoom + mapPackage.maxZoom) / 2.0).coerceIn(2.0, 13.0)
                }
                map.moveCamera(CameraUpdateFactory.newLatLngZoom(initialLatLng, initialZoom))
                hasCenteredOnce = true
            }
        }
    }

    // Update live GeoJSON overlays cleanly without reloading the map style
    LaunchedEffect(
        loadedStyle,
        displayMode,
        state.localLocation,
        state.remoteLocation,
        state.isRemoteLocationStale,
        state.compassState.deviceHeadingDegrees,
        state.alertSettings.approachThresholdMeters
    ) {
        val style = loadedStyle ?: return@LaunchedEffect
        updateLiveFindOverlays(
            style = style,
            state = state,
            displayMode = displayMode
        )
    }

    // Follow-Me and Heading-Up camera tracking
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
            val target = state.localLocation?.let { LatLng(it.snapshot.latitude, it.snapshot.longitude) }
                ?: state.remoteLocation?.let { LatLng(it.snapshot.latitude, it.snapshot.longitude) }
            if (target != null) {
                val targetBearing = if (orientationMode == MapOrientationMode.HEADING_UP) {
                    state.compassState.deviceHeadingDegrees.toDouble()
                } else {
                    0.0
                }
                val updated = CameraPosition.Builder(currentPos)
                    .target(target)
                    .bearing(targetBearing)
                    .build()
                map.easeCamera(CameraUpdateFactory.newCameraPosition(updated), 350)
            }
        } else if (orientationMode == MapOrientationMode.NORTH_UP && currentPos.bearing != 0.0) {
            val updated = CameraPosition.Builder(currentPos)
                .bearing(0.0)
                .build()
            map.easeCamera(CameraUpdateFactory.newCameraPosition(updated), 250)
        }
    }

    // Explicit camera action commands (+, -, Recenter, Fit Both)
    LaunchedEffect(cameraCommand) {
        val map = mapLibreMap ?: return@LaunchedEffect
        when (cameraCommand.second) {
            MapCameraCommand.NONE -> Unit
            MapCameraCommand.ZOOM_IN -> map.easeCamera(CameraUpdateFactory.zoomIn(), 250)
            MapCameraCommand.ZOOM_OUT -> map.easeCamera(CameraUpdateFactory.zoomOut(), 250)
            MapCameraCommand.RECENTER_ME -> {
                val target = state.localLocation?.let { LatLng(it.snapshot.latitude, it.snapshot.longitude) }
                    ?: state.remoteLocation?.let { LatLng(it.snapshot.latitude, it.snapshot.longitude) }
                    ?: mapPackage.bounds?.centerLatLon()?.let { LatLng(it.first, it.second) }
                if (target != null) {
                    val zoom = map.cameraPosition.zoom.coerceAtLeast(15.0)
                    map.easeCamera(CameraUpdateFactory.newLatLngZoom(target, zoom), 400)
                }
            }
            MapCameraCommand.FIT_BOTH -> {
                val local = state.localLocation?.snapshot
                val remote = state.remoteLocation?.snapshot
                if (local != null && remote != null) {
                    val minLat = minOf(local.latitude, remote.latitude)
                    val maxLat = maxOf(local.latitude, remote.latitude)
                    val minLon = minOf(local.longitude, remote.longitude)
                    val maxLon = maxOf(local.longitude, remote.longitude)
                    if ((maxLat - minLat) < 0.0001 && (maxLon - minLon) < 0.0001) {
                        map.easeCamera(CameraUpdateFactory.newLatLngZoom(LatLng(local.latitude, local.longitude), 16.5), 400)
                    } else {
                        val bounds = LatLngBounds.Builder()
                            .include(LatLng(local.latitude, local.longitude))
                            .include(LatLng(remote.latitude, remote.longitude))
                            .build()
                        map.easeCamera(CameraUpdateFactory.newLatLngBounds(bounds, 120), 450)
                    }
                } else {
                    val target = local?.let { LatLng(it.latitude, it.longitude) }
                        ?: remote?.let { LatLng(it.latitude, it.longitude) }
                    if (target != null) {
                        map.easeCamera(CameraUpdateFactory.newLatLngZoom(target, 15.0), 400)
                    }
                }
            }
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(StreetBg)
            .border(1.dp, StreetCardBorder, RoundedCornerShape(14.dp))
    ) {
        AndroidView(
            factory = {
                FrameLayout(it).apply {
                    addView(
                        mapView,
                        FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.MATCH_PARENT
                        )
                    )
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Top-left scale & live distance badge
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ScaleBarBadge(metersPerPixel = metersPerPixel)
            if (displayMode == MapDisplayMode.HYBRID && state.remoteLocation != null) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xD9020617))
                        .border(1.dp, StreetCardBorder, RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (state.isRemoteLocationStale) StreetAmber else StreetEmerald)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = buildString {
                            append(friendName.take(12))
                            append(" • ")
                            append(state.distanceFormatted)
                            if (state.isRemoteLocationStale) append(" (STALE)")
                        },
                        color = StreetTextPrimary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }

        // Right-side map navigation controls
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            MapFloatingIconButton(
                icon = Icons.Default.Add,
                contentDescription = "Zoom In",
                onClick = onRequestZoomIn
            )
            MapFloatingIconButton(
                icon = Icons.Default.Remove,
                contentDescription = "Zoom Out",
                onClick = onRequestZoomOut
            )
            MapFloatingIconButton(
                icon = Icons.Default.MyLocation,
                contentDescription = "Recenter on Me",
                tint = if (followMe) StreetCyan else StreetTextPrimary,
                onClick = onRequestRecenter
            )
            MapFloatingIconButton(
                icon = Icons.Default.CenterFocusStrong,
                contentDescription = "Fit Both Devices",
                tint = StreetEmerald,
                onClick = onRequestFitBoth
            )
        }

        // Bottom-left OpenStreetMap attribution chip
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(8.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xCC020617))
                .border(1.dp, StreetCardBorder, RoundedCornerShape(8.dp))
                .clickable(onClick = onAttributionClick)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "© OpenStreetMap contributors",
                color = StreetTextSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

private fun buildOfflineStyleBuilder(
    mapPackage: OfflineMapPackage,
    userDotBitmap: Bitmap,
    headingBitmap: Bitmap,
    friendFreshBitmap: Bitmap,
    friendStaleBitmap: Bitmap
): Style.Builder {
    val builder = Style.Builder()
        .withLayer(
            BackgroundLayer("bl-background")
                .withProperties(PropertyFactory.backgroundColor("#060B16"))
        )

    if (mapPackage.isVector) {
        val availableLayers = mapPackage.sourceLayers.map { it.lowercase() }.toSet()
        val hasLayerList = availableLayers.isNotEmpty()
        fun hasAny(vararg names: String): Boolean {
            if (!hasLayerList) return true
            return names.any { it.lowercase() in availableLayers }
        }

        builder.withSource(VectorSource(SRC_OSM_VECTOR, mapPackage.mapLibreUri()))

        // Water & Landuse base fills
        if (hasAny("landcover", "landuse")) {
            listOf("landcover", "landuse").filter { !hasLayerList || it in availableLayers }.forEach { srcLayer ->
                builder.withLayer(
                    FillLayer("bl-fill-$srcLayer", SRC_OSM_VECTOR)
                        .withSourceLayer(srcLayer)
                        .withProperties(
                            PropertyFactory.fillColor("#0B1424"),
                            PropertyFactory.fillOpacity(0.85f)
                        )
                )
            }
        }
        if (hasAny("park")) {
            builder.withLayer(
                FillLayer("bl-fill-park", SRC_OSM_VECTOR)
                    .withSourceLayer("park")
                    .withProperties(
                        PropertyFactory.fillColor("#0D241C"),
                        PropertyFactory.fillOpacity(0.9f)
                    )
            )
        }
        if (hasAny("water")) {
            builder.withLayer(
                FillLayer("bl-fill-water", SRC_OSM_VECTOR)
                    .withSourceLayer("water")
                    .withProperties(
                        PropertyFactory.fillColor("#082F49")
                    )
            )
        }
        if (hasAny("waterway")) {
            builder.withLayer(
                LineLayer("bl-line-waterway", SRC_OSM_VECTOR)
                    .withSourceLayer("waterway")
                    .withProperties(
                        PropertyFactory.lineColor("#0C4A6E"),
                        PropertyFactory.lineWidth(1.5f)
                    )
            )
        }
        if (hasAny("building", "buildings")) {
            val bLayer = if (!hasLayerList || "building" in availableLayers) "building" else "buildings"
            builder.withLayer(
                FillLayer("bl-fill-building", SRC_OSM_VECTOR)
                    .withSourceLayer(bLayer)
                    .withProperties(
                        PropertyFactory.fillColor("#172033"),
                        PropertyFactory.fillOutlineColor("#28354E")
                    )
            )
        }
        if (hasAny("boundary", "boundaries")) {
            val boundLayer = if (!hasLayerList || "boundary" in availableLayers) "boundary" else "boundaries"
            builder.withLayer(
                LineLayer("bl-line-boundary", SRC_OSM_VECTOR)
                    .withSourceLayer(boundLayer)
                    .withProperties(
                        PropertyFactory.lineColor("#334155"),
                        PropertyFactory.lineWidth(1.0f),
                        PropertyFactory.lineDasharray(arrayOf(3f, 2f))
                    )
            )
        }

        // Streets, highways & paths (supports OpenMapTiles 'transportation' + Protomaps 'roads')
        val roadSourceLayers = listOf("transportation", "roads", "road")
            .filter { !hasLayerList || it in availableLayers }
            .ifEmpty { if (!hasLayerList) listOf("transportation", "roads") else emptyList() }

        roadSourceLayers.forEach { roadLayer ->
            // Base minor/street roads
            builder.withLayer(
                LineLayer("bl-roads-minor-$roadLayer", SRC_OSM_VECTOR)
                    .withSourceLayer(roadLayer)
                    .withProperties(
                        PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                        PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                        PropertyFactory.lineColor(
                            Expression.match(
                                Expression.get("class"),
                                Expression.literal("#475569"),
                                Expression.stop("motorway", "#B45309"),
                                Expression.stop("trunk", "#D97706"),
                                Expression.stop("primary", "#0284C7"),
                                Expression.stop("secondary", "#38BDF8"),
                                Expression.stop("tertiary", "#64748B"),
                                Expression.stop("minor", "#475569"),
                                Expression.stop("service", "#334155"),
                                Expression.stop("track", "#334155"),
                                Expression.stop("path", "#3B4B64"),
                                Expression.stop("rail", "#1E293B")
                            )
                        ),
                        PropertyFactory.lineWidth(
                            Expression.interpolate(
                                Expression.linear(),
                                Expression.zoom(),
                                Expression.stop(8, 0.7f),
                                Expression.stop(12, 1.8f),
                                Expression.stop(15, 3.6f),
                                Expression.stop(18, 6.5f)
                            )
                        )
                    )
            )
        }
    } else {
        builder
            .withSource(RasterSource(SRC_OSM_RASTER, mapPackage.mapLibreUri(), 256))
            .withLayer(
                RasterLayer("bl-osm-raster-layer", SRC_OSM_RASTER)
                    .withProperties(PropertyFactory.rasterOpacity(0.95f))
            )
    }

    // Add local bitmap icons and GeoJSON overlay sources/layers
    builder
        .withImage(IMG_USER_DOT, userDotBitmap)
        .withImage(IMG_HEADING_ARROW, headingBitmap)
        .withImage(IMG_FRIEND_FRESH, friendFreshBitmap)
        .withImage(IMG_FRIEND_STALE, friendStaleBitmap)
        .withSource(GeoJsonSource(SRC_ACCURACY))
        .withSource(GeoJsonSource(SRC_PROXIMITY))
        .withSource(GeoJsonSource(SRC_LINK))
        .withSource(GeoJsonSource(SRC_MARKERS))
        .withLayer(
            FillLayer("bl-accuracy-fill", SRC_ACCURACY)
                .withProperties(
                    PropertyFactory.fillColor(Expression.get("fillColor")),
                    PropertyFactory.fillOpacity(0.14f)
                )
        )
        .withLayer(
            LineLayer("bl-accuracy-stroke", SRC_ACCURACY)
                .withProperties(
                    PropertyFactory.lineColor(Expression.get("strokeColor")),
                    PropertyFactory.lineWidth(1.2f),
                    PropertyFactory.lineOpacity(0.55f)
                )
        )
        .withLayer(
            LineLayer("bl-proximity-boundary", SRC_PROXIMITY)
                .withProperties(
                    PropertyFactory.lineColor("#10B981"),
                    PropertyFactory.lineWidth(1.4f),
                    PropertyFactory.lineDasharray(arrayOf(4f, 3f)),
                    PropertyFactory.lineOpacity(0.6f)
                )
        )
        .withLayer(
            LineLayer("bl-distance-link", SRC_LINK)
                .withProperties(
                    PropertyFactory.lineColor("#38BDF8"),
                    PropertyFactory.lineWidth(2.2f),
                    PropertyFactory.lineDasharray(arrayOf(3f, 2.5f)),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND)
                )
        )
        .withLayer(
            SymbolLayer("bl-markers-layer", SRC_MARKERS)
                .withProperties(
                    PropertyFactory.iconImage(Expression.get("icon")),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                    PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                    PropertyFactory.iconRotate(Expression.get("rotation")),
                    PropertyFactory.iconAnchor(Property.ICON_ANCHOR_CENTER)
                )
        )

    return builder
}

private fun updateLiveFindOverlays(
    style: Style,
    state: FindUiState,
    displayMode: MapDisplayMode
) {
    val accuracyFeatures = mutableListOf<Feature>()
    val proximityFeatures = mutableListOf<Feature>()
    val linkFeatures = mutableListOf<Feature>()
    val markerFeatures = mutableListOf<Feature>()

    val local = state.localLocation?.snapshot
    val remote = state.remoteLocation?.snapshot
    val isHybrid = displayMode == MapDisplayMode.HYBRID

    if (local != null) {
        if (isHybrid) {
            if (local.accuracyMeters > 0f) {
                val poly = geodesicCirclePolygon(local.latitude, local.longitude, local.accuracyMeters.toDouble())
                val f = Feature.fromGeometry(poly).apply {
                    addStringProperty("fillColor", "#38BDF8")
                    addStringProperty("strokeColor", "#38BDF8")
                }
                accuracyFeatures += f
            }

            if (state.alertSettings.approachThresholdMeters > 0f) {
                val ring = geodesicCircleRing(
                    local.latitude,
                    local.longitude,
                    state.alertSettings.approachThresholdMeters.toDouble()
                )
                proximityFeatures += Feature.fromGeometry(ring)
            }

            markerFeatures += Feature.fromGeometry(Point.fromLngLat(local.longitude, local.latitude)).apply {
                addStringProperty("icon", IMG_HEADING_ARROW)
                addNumberProperty("rotation", state.compassState.deviceHeadingDegrees.toDouble())
            }
        }

        markerFeatures += Feature.fromGeometry(Point.fromLngLat(local.longitude, local.latitude)).apply {
            addStringProperty("icon", IMG_USER_DOT)
            addNumberProperty("rotation", 0.0)
        }
    }

    if (remote != null) {
        if (isHybrid && remote.accuracyMeters > 0f) {
            val friendColor = if (state.isRemoteLocationStale) "#F59E0B" else "#10B981"
            val poly = geodesicCirclePolygon(remote.latitude, remote.longitude, remote.accuracyMeters.toDouble())
            accuracyFeatures += Feature.fromGeometry(poly).apply {
                addStringProperty("fillColor", friendColor)
                addStringProperty("strokeColor", friendColor)
            }
        }

        if (isHybrid && local != null) {
            linkFeatures += Feature.fromGeometry(
                LineString.fromLngLats(
                    listOf(
                        Point.fromLngLat(local.longitude, local.latitude),
                        Point.fromLngLat(remote.longitude, remote.latitude)
                    )
                )
            )
        }

        if (isHybrid) {
            markerFeatures += Feature.fromGeometry(Point.fromLngLat(remote.longitude, remote.latitude)).apply {
                addStringProperty("icon", if (state.isRemoteLocationStale) IMG_FRIEND_STALE else IMG_FRIEND_FRESH)
                addNumberProperty("rotation", 0.0)
            }
        }
    }

    (style.getSource(SRC_ACCURACY) as? GeoJsonSource)?.setGeoJson(FeatureCollection.fromFeatures(accuracyFeatures))
    (style.getSource(SRC_PROXIMITY) as? GeoJsonSource)?.setGeoJson(FeatureCollection.fromFeatures(proximityFeatures))
    (style.getSource(SRC_LINK) as? GeoJsonSource)?.setGeoJson(FeatureCollection.fromFeatures(linkFeatures))
    (style.getSource(SRC_MARKERS) as? GeoJsonSource)?.setGeoJson(FeatureCollection.fromFeatures(markerFeatures))
}

private fun geodesicCircleRing(lat: Double, lon: Double, radiusMeters: Double, steps: Int = 48): LineString {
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
    return LineString.fromLngLats(points)
}

private fun geodesicCirclePolygon(lat: Double, lon: Double, radiusMeters: Double, steps: Int = 48): Polygon {
    val ring = geodesicCircleRing(lat, lon, radiusMeters, steps)
    return Polygon.fromOuterInner(ring)
}

private fun createCircleMarkerBitmap(fillColor: Int, strokeColor: Int, diameterPx: Int): Bitmap {
    val bmp = Bitmap.createBitmap(diameterPx, diameterPx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val center = diameterPx / 2f
    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = strokeColor
        style = Paint.Style.FILL
    }
    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = fillColor
        style = Paint.Style.FILL
    }
    canvas.drawCircle(center, center, center - 1f, strokePaint)
    canvas.drawCircle(center, center, center - 4.5f, fillPaint)
    return bmp
}

private fun createHeadingArrowBitmap(color: Int): Bitmap {
    val size = 76
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val cx = size / 2f
    val cy = size / 2f

    // Translucent directional cone pointing UP (0 deg north)
    val conePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = android.graphics.Color.argb(
            85,
            android.graphics.Color.red(color),
            android.graphics.Color.green(color),
            android.graphics.Color.blue(color)
        )
        style = Paint.Style.FILL
    }
    val conePath = AndroidPath().apply {
        moveTo(cx, cy)
        lineTo(cx - 18f, 6f)
        lineTo(cx + 18f, 6f)
        close()
    }
    canvas.drawPath(conePath, conePaint)

    val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.FILL
    }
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

@Composable
private fun ScaleBarBadge(metersPerPixel: Double) {
    val targetMeters = metersPerPixel * 72.0
    val niceDistances = listOf(10.0, 20.0, 50.0, 100.0, 200.0, 500.0, 1000.0, 2000.0, 5000.0, 10_000.0, 20_000.0, 50_000.0)
    val selected = niceDistances.firstOrNull { it >= targetMeters } ?: niceDistances.last()
    val widthDp = ((selected / metersPerPixel) / 2.2).toFloat().coerceIn(36f, 96f).dp
    val label = if (selected >= 1000.0) {
        String.format(Locale.US, "%.0f km", selected / 1000.0)
    } else {
        String.format(Locale.US, "%.0f m", selected)
    }

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xCC020617))
            .border(1.dp, StreetCardBorder, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            color = StreetTextPrimary,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(2.dp))
        Box(
            modifier = Modifier
                .width(widthDp)
                .height(3.dp)
                .background(StreetCyan, RoundedCornerShape(2.dp))
        )
    }
}

@Composable
private fun MapFloatingIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color = StreetTextPrimary,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(Color(0xD90F172A))
            .border(1.dp, StreetCardBorder, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(imageVector = icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun CoverageWarningStrip(
    message: String,
    onOpenMapManager: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(StreetAmber.copy(alpha = 0.14f))
            .border(1.dp, StreetAmber.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(Icons.Default.Warning, contentDescription = null, tint = StreetAmber, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = message,
                color = StreetTextPrimary,
                fontSize = 11.sp,
                lineHeight = 14.sp
            )
        }
        Spacer(Modifier.width(8.dp))
        TextButton(onClick = onOpenMapManager) {
            Text("Maps", color = StreetAmber, fontWeight = FontWeight.Bold, fontSize = 11.sp)
        }
    }
}

@Composable
private fun NoOfflineMapPlaceholder(
    onOpenMapManager: () -> Unit,
    onSwitchToRadar: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(StreetBg)
            .border(1.dp, StreetCardBorder, RoundedCornerShape(14.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Default.Explore, contentDescription = null, tint = StreetCyan, modifier = Modifier.size(36.dp))
        Spacer(Modifier.height(10.dp))
        Text(
            text = "No Offline Street Map Installed",
            color = StreetTextPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Import an OpenStreetMap .mbtiles or .pmtiles package from device storage to use Street or Hybrid mode offline.",
            color = StreetTextSecondary,
            fontSize = 12.sp
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onOpenMapManager,
                colors = ButtonDefaults.buttonColors(containerColor = StreetCyan, contentColor = Color(0xFF020617))
            ) {
                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Import / Manage Maps", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
            OutlinedButton(onClick = onSwitchToRadar) {
                Text("Use Radar", color = StreetTextPrimary, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun StreetMapFooter(
    state: FindUiState,
    friendName: String,
    displayMode: MapDisplayMode,
    activePackage: OfflineMapPackage,
    onAttributionClick: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(StreetCyan))
                Spacer(Modifier.width(5.dp))
                Text(
                    text = state.localLocation?.let { "You (±${it.snapshot.accuracyMeters.toInt()}m)" } ?: "You (No GPS)",
                    color = StreetTextPrimary,
                    fontSize = 11.sp
                )
            }
            if (displayMode == MapDisplayMode.HYBRID) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val friendColor = if (state.isRemoteLocationStale) StreetAmber else StreetEmerald
                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(friendColor))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = when {
                            state.remoteLocation == null -> "$friendName (Waiting)"
                            state.isRemoteLocationStale -> "$friendName (Stale)"
                            else -> "$friendName (±${state.remoteLocation!!.snapshot.accuracyMeters.toInt()}m)"
                        },
                        color = if (state.isRemoteLocationStale) StreetAmber else StreetTextPrimary,
                        fontSize = 11.sp
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = buildString {
                    append("Zoom ${activePackage.minZoom}–${activePackage.maxZoom}")
                    if (displayMode == MapDisplayMode.HYBRID && state.targetBearingDegrees != null) {
                        append(" • Bearing ${state.targetBearingDegrees!!.toInt()}° ${state.bearingCardinal}")
                    }
                },
                color = StreetTextSecondary,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = "Attribution",
                color = StreetCyan,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(onClick = onAttributionClick)
            )
        }
    }
}

@Composable
private fun StreetControlChip(
    label: String,
    active: Boolean,
    activeColor: Color = StreetCyan,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) activeColor.copy(alpha = 0.22f) else StreetBg)
            .border(1.dp, if (active) activeColor else StreetCardBorder, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            color = if (active) activeColor else StreetTextSecondary,
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun OsmAttributionDialog(
    activePackage: OfflineMapPackage?,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StreetCardBg,
        titleContentColor = StreetTextPrimary,
        textContentColor = StreetTextSecondary,
        title = { Text("Map Data & OpenStreetMap Attribution", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Map data © OpenStreetMap contributors, licensed under the Open Data Commons Open Database License (ODbL).")
                if (activePackage != null) {
                    Text("Active package: ${activePackage.name} (${activePackage.format.label})")
                    Text("Package attribution: ${activePackage.attribution}")
                }
                Text("Rendering engine: MapLibre Native (OpenGL ES), operating strictly offline with zero internet tile requests and zero location history stored.")
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = StreetCyan)
            }
        }
    )
}
