package com.bluelink.voice.find

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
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
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.bluelink.voice.location.BearingCalculator
import com.bluelink.voice.location.DistanceCalculator
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

private val MapBg = Color(0xFF060B16)
private val MapCardBg = Color(0xFF0F172A)
private val MapCardBorder = Color(0xFF1E293B)
private val MapGridColor = Color(0xFF17253D)
private val MapAxisColor = Color(0xFF263B5E)
private val MapCyan = Color(0xFF38BDF8)
private val MapEmerald = Color(0xFF10B981)
private val MapAmber = Color(0xFFF59E0B)
private val MapRed = Color(0xFFEF4444)
private val MapTextPrimary = Color(0xFFF8FAFC)
private val MapTextSecondary = Color(0xFF94A3B8)

enum class MapRangePreset(val label: String, val radiusMeters: Float?) {
    AUTO("Auto", null),
    M50("50m", 50f),
    M250("250m", 250f),
    KM1("1km", 1000f),
    KM5("5km", 5000f)
}

enum class MapOrientationMode(val label: String) {
    NORTH_UP("North-Up"),
    HEADING_UP("Heading-Up")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OfflineFindMapCard(
    state: FindUiState,
    friendName: String,
    modifier: Modifier = Modifier,
    mapHeight: Dp = 290.dp,
    allowExpand: Boolean = true
) {
    var selectedRange by remember { mutableStateOf(MapRangePreset.AUTO) }
    var orientationMode by remember { mutableStateOf(MapOrientationMode.NORTH_UP) }
    var manualZoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var showFullscreen by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MapCardBg),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, MapCardBorder, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Map, contentDescription = null, tint = MapCyan, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "OFFLINE RADAR MAP",
                            color = MapCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        Text(
                            text = "WGS-84 Vector • Zero Internet",
                            color = MapTextSecondary,
                            fontSize = 10.sp
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    MapControlChip(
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
                    if (allowExpand) {
                        IconButton(
                            onClick = { showFullscreen = true },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(Icons.Default.Fullscreen, contentDescription = "Expand Map", tint = MapTextPrimary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            // Range presets
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MapRangePreset.entries.forEach { preset ->
                    MapControlChip(
                        label = preset.label,
                        active = selectedRange == preset,
                        onClick = {
                            selectedRange = preset
                            manualZoomScale = 1f
                            panOffset = Offset.Zero
                        }
                    )
                }
            }

            OfflineMapCanvasSurface(
                state = state,
                friendName = friendName,
                selectedRange = selectedRange,
                orientationMode = orientationMode,
                manualZoomScale = manualZoomScale,
                panOffset = panOffset,
                singleFingerPan = false,
                onZoomChange = { factor ->
                    manualZoomScale = (manualZoomScale * factor).coerceIn(0.25f, 8f)
                },
                onPanChange = { delta ->
                    panOffset += delta
                },
                onResetView = {
                    manualZoomScale = 1f
                    panOffset = Offset.Zero
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(mapHeight)
            )

            // Legend & Coordinates strip
            MapLegendFooter(state = state, friendName = friendName)
        }
    }

    if (showFullscreen) {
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
                        Column {
                            Text(
                                text = "OFFLINE RADAR MAP • $friendName",
                                color = MapTextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = "Drag to pan • Pinch or +/- to zoom",
                                color = MapTextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            MapControlChip(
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
                            MapControlChip(
                                label = "Close",
                                active = true,
                                onClick = { showFullscreen = false }
                            )
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MapRangePreset.entries.forEach { preset ->
                            MapControlChip(
                                label = preset.label,
                                active = selectedRange == preset,
                                onClick = {
                                    selectedRange = preset
                                    manualZoomScale = 1f
                                    panOffset = Offset.Zero
                                }
                            )
                        }
                    }

                    OfflineMapCanvasSurface(
                        state = state,
                        friendName = friendName,
                        selectedRange = selectedRange,
                        orientationMode = orientationMode,
                        manualZoomScale = manualZoomScale,
                        panOffset = panOffset,
                        singleFingerPan = true,
                        onZoomChange = { factor ->
                            manualZoomScale = (manualZoomScale * factor).coerceIn(0.25f, 8f)
                        },
                        onPanChange = { delta ->
                            panOffset += delta
                        },
                        onResetView = {
                            manualZoomScale = 1f
                            panOffset = Offset.Zero
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )

                    MapLegendFooter(state = state, friendName = friendName)
                }
            }
        }
    }
}

@Composable
private fun OfflineMapCanvasSurface(
    state: FindUiState,
    friendName: String,
    selectedRange: MapRangePreset,
    orientationMode: MapOrientationMode,
    manualZoomScale: Float,
    panOffset: Offset,
    singleFingerPan: Boolean,
    onZoomChange: (Float) -> Unit,
    onPanChange: (Offset) -> Unit,
    onResetView: () -> Unit,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    val pulseTransition = rememberInfiniteTransition(label = "MapPulse")
    val pulseFraction by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800),
            repeatMode = RepeatMode.Restart
        ),
        label = "FriendPulse"
    )

    val local = state.localLocation
    val remote = state.remoteLocation

    val baseRadiusMeters = selectedRange.radiusMeters ?: run {
        val dist = state.distanceMeters?.toFloat() ?: 0f
        val alertDist = state.alertSettings.approachThresholdMeters
        val target = max(dist * 1.4f, max(alertDist * 1.35f, 60f))
        snapNiceRadius(target)
    }
    val visibleRadiusMeters = (baseRadiusMeters / manualZoomScale).coerceIn(10f, 50_000f)

    val mapRotationDeg = if (orientationMode == MapOrientationMode.HEADING_UP) {
        -state.compassState.deviceHeadingDegrees
    } else {
        0f
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MapBg)
            .border(1.dp, MapCardBorder, RoundedCornerShape(14.dp))
            .clipToBounds()
            .pointerInput(singleFingerPan) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pointerCount = event.changes.count { it.pressed }
                        if (pointerCount >= 2 || singleFingerPan) {
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            if (zoom != 1f) {
                                onZoomChange(zoom)
                            }
                            if (pan != Offset.Zero) {
                                onPanChange(pan)
                            }
                            if (pointerCount >= 2 || pan != Offset.Zero || zoom != 1f) {
                                event.changes.forEach { it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val origin = Offset(w / 2f + panOffset.x, h / 2f + panOffset.y)
            val usableRadiusPx = (minOf(w, h) * 0.43f).coerceAtLeast(40f)
            val pxPerMeter = usableRadiusPx / visibleRadiusMeters

            // 1. Subtle radial ambient backdrop
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF0C182E), MapBg),
                    center = origin,
                    radius = usableRadiusPx * 1.45f
                )
            )

            // 2. Metric grid & cardinal axes rotated by mapRotationDeg
            rotate(degrees = mapRotationDeg, pivot = origin) {
                val ringSteps = 3
                val ringStepPx = usableRadiusPx / ringSteps
                val gridLimit = max(w, h) * 1.5f
                var gx = -gridLimit
                while (gx <= gridLimit) {
                    drawLine(
                        color = MapGridColor,
                        start = Offset(origin.x + gx, origin.y - gridLimit),
                        end = Offset(origin.x + gx, origin.y + gridLimit),
                        strokeWidth = 1.dp.toPx()
                    )
                    drawLine(
                        color = MapGridColor,
                        start = Offset(origin.x - gridLimit, origin.y + gx),
                        end = Offset(origin.x + gridLimit, origin.y + gx),
                        strokeWidth = 1.dp.toPx()
                    )
                    gx += ringStepPx
                }

                // N-S / E-W crosshairs
                drawLine(
                    color = MapAxisColor,
                    start = Offset(origin.x, origin.y - usableRadiusPx * 1.2f),
                    end = Offset(origin.x, origin.y + usableRadiusPx * 1.2f),
                    strokeWidth = 1.2.dp.toPx()
                )
                drawLine(
                    color = MapAxisColor,
                    start = Offset(origin.x - usableRadiusPx * 1.2f, origin.y),
                    end = Offset(origin.x + usableRadiusPx * 1.2f, origin.y),
                    strokeWidth = 1.2.dp.toPx()
                )

                // Concentric range circles
                for (i in 1..ringSteps) {
                    val rPx = ringStepPx * i
                    drawCircle(
                        color = MapAxisColor.copy(alpha = if (i == ringSteps) 0.85f else 0.5f),
                        radius = rPx,
                        center = origin,
                        style = Stroke(width = 1.dp.toPx())
                    )
                }
            }

            // Ring distance labels (unrotated for readability)
            for (i in 1..3) {
                val rMeters = visibleRadiusMeters * (i / 3f)
                val rPx = usableRadiusPx * (i / 3f)
                val labelPos = rotateOffset(Offset(0f, -rPx), mapRotationDeg) + origin
                drawMapTag(
                    textMeasurer = textMeasurer,
                    text = DistanceCalculator.formatDistance(rMeters.toDouble()),
                    center = Offset(labelPos.x + 18.dp.toPx(), labelPos.y),
                    textColor = MapTextSecondary,
                    bgColor = MapBg.copy(alpha = 0.78f)
                )
            }

            // 3. Proximity alert zone circle around local user (if local fix exists)
            if (local != null) {
                val alertPx = state.alertSettings.approachThresholdMeters * pxPerMeter
                if (alertPx in 12f..(max(w, h) * 1.3f)) {
                    drawCircle(
                        color = MapEmerald.copy(alpha = 0.45f),
                        radius = alertPx,
                        center = origin,
                        style = Stroke(
                            width = 1.5.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                        )
                    )
                }
            }

            // 4. Plot Local & Remote markers
            if (local != null && remote != null) {
                val (eastM, northM) = BearingCalculator.toEastNorthMeters(
                    originLat = local.snapshot.latitude,
                    originLon = local.snapshot.longitude,
                    targetLat = remote.snapshot.latitude,
                    targetLon = remote.snapshot.longitude
                )
                val rawFriendOffset = Offset(
                    x = (eastM * pxPerMeter).toFloat(),
                    y = (-northM * pxPerMeter).toFloat()
                )
                val friendScreenOffset = origin + rotateOffset(rawFriendOffset, mapRotationDeg)

                // Connecting dashed vector line
                val lineColor = if (state.isRemoteLocationStale) MapAmber else MapEmerald
                drawLine(
                    color = lineColor.copy(alpha = 0.8f),
                    start = origin,
                    end = friendScreenOffset,
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 8f), 0f)
                )

                // Midpoint distance badge
                val mid = Offset(
                    (origin.x + friendScreenOffset.x) / 2f,
                    (origin.y + friendScreenOffset.y) / 2f
                )
                val bearingStr = state.targetBearingDegrees?.let {
                    String.format(Locale.US, "%03.0f°", it)
                } ?: ""
                val vectorTag = if (bearingStr.isNotEmpty()) {
                    "${state.distanceFormatted} • $bearingStr"
                } else {
                    state.distanceFormatted
                }
                drawMapTag(
                    textMeasurer = textMeasurer,
                    text = vectorTag,
                    center = mid,
                    textColor = lineColor,
                    bgColor = MapBg.copy(alpha = 0.90f),
                    borderColor = lineColor.copy(alpha = 0.45f)
                )

                // Friend marker
                drawFriendMarker(
                    center = friendScreenOffset,
                    accuracyPx = (remote.snapshot.accuracyMeters * pxPerMeter).coerceIn(8f, usableRadiusPx),
                    isStale = state.isRemoteLocationStale,
                    courseDegrees = remote.snapshot.bearingDegrees?.let { it + mapRotationDeg },
                    pulseFraction = pulseFraction,
                    label = if (state.isRemoteLocationStale) "$friendName (Stale)" else friendName,
                    textMeasurer = textMeasurer
                )

                // Local marker
                drawLocalMarker(
                    center = origin,
                    accuracyPx = (local.snapshot.accuracyMeters * pxPerMeter).coerceIn(8f, usableRadiusPx),
                    headingScreenDegrees = state.compassState.deviceHeadingDegrees + mapRotationDeg,
                    textMeasurer = textMeasurer
                )
            } else if (local != null) {
                drawLocalMarker(
                    center = origin,
                    accuracyPx = (local.snapshot.accuracyMeters * pxPerMeter).coerceIn(8f, usableRadiusPx),
                    headingScreenDegrees = state.compassState.deviceHeadingDegrees + mapRotationDeg,
                    textMeasurer = textMeasurer
                )
            } else if (remote != null) {
                drawFriendMarker(
                    center = origin,
                    accuracyPx = (remote.snapshot.accuracyMeters * pxPerMeter).coerceIn(8f, usableRadiusPx),
                    isStale = state.isRemoteLocationStale,
                    courseDegrees = remote.snapshot.bearingDegrees?.let { it + mapRotationDeg },
                    pulseFraction = pulseFraction,
                    label = friendName,
                    textMeasurer = textMeasurer
                )
            }

            // 5. Bottom-left Scale Bar
            val scaleBarMeters = snapNiceRadius(visibleRadiusMeters * 0.45f)
            val scaleBarPx = (scaleBarMeters * pxPerMeter).coerceIn(28f, w * 0.35f)
            val barStart = Offset(14.dp.toPx(), h - 16.dp.toPx())
            val barEnd = Offset(barStart.x + scaleBarPx, barStart.y)
            drawLine(MapTextPrimary, barStart, barEnd, strokeWidth = 2.dp.toPx())
            drawLine(MapTextPrimary, Offset(barStart.x, barStart.y - 4.dp.toPx()), Offset(barStart.x, barStart.y + 4.dp.toPx()), strokeWidth = 2.dp.toPx())
            drawLine(MapTextPrimary, Offset(barEnd.x, barEnd.y - 4.dp.toPx()), Offset(barEnd.x, barEnd.y + 4.dp.toPx()), strokeWidth = 2.dp.toPx())
            drawMapTag(
                textMeasurer = textMeasurer,
                text = DistanceCalculator.formatDistance(scaleBarMeters.toDouble()),
                center = Offset(barStart.x + scaleBarPx / 2f, barStart.y - 14.dp.toPx()),
                textColor = MapTextPrimary,
                bgColor = MapBg.copy(alpha = 0.75f)
            )

            // 6. Top-right North Compass Indicator
            val northCenter = Offset(w - 24.dp.toPx(), 24.dp.toPx())
            drawCircle(
                color = MapCardBg.copy(alpha = 0.9f),
                radius = 15.dp.toPx(),
                center = northCenter
            )
            drawCircle(
                color = MapCardBorder,
                radius = 15.dp.toPx(),
                center = northCenter,
                style = Stroke(width = 1.dp.toPx())
            )
            rotate(degrees = mapRotationDeg, pivot = northCenter) {
                val nTip = Path().apply {
                    moveTo(northCenter.x, northCenter.y - 10.dp.toPx())
                    lineTo(northCenter.x + 4.dp.toPx(), northCenter.y)
                    lineTo(northCenter.x - 4.dp.toPx(), northCenter.y)
                    close()
                }
                drawPath(nTip, color = MapRed)
                val sTip = Path().apply {
                    moveTo(northCenter.x, northCenter.y + 10.dp.toPx())
                    lineTo(northCenter.x + 4.dp.toPx(), northCenter.y)
                    lineTo(northCenter.x - 4.dp.toPx(), northCenter.y)
                    close()
                }
                drawPath(sTip, color = MapTextSecondary)
            }
        }

        // Status overlay when missing either GPS fix
        val statusOverlayText = when {
            local == null && remote == null -> "Acquiring offline satellite GPS..."
            local != null && remote == null -> "Showing your GPS • Waiting for friend's coordinates"
            local == null && remote != null -> "Showing friend's GPS • Waiting for local fix"
            else -> null
        }
        if (statusOverlayText != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MapCardBg.copy(alpha = 0.88f))
                    .border(1.dp, MapCardBorder, RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(statusOverlayText, color = MapAmber, fontSize = 10.sp, fontWeight = FontWeight.Medium)
            }
        }

        // Zoom + Recenter buttons (bottom-right)
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (panOffset != Offset.Zero || manualZoomScale != 1f) {
                SmallMapIconButton(
                    icon = Icons.Default.CenterFocusStrong,
                    contentDescription = "Recenter",
                    onClick = onResetView
                )
            }
            SmallMapIconButton(
                icon = Icons.Default.Remove,
                contentDescription = "Zoom Out",
                onClick = { onZoomChange(0.75f) }
            )
            SmallMapIconButton(
                icon = Icons.Default.Add,
                contentDescription = "Zoom In",
                onClick = { onZoomChange(1.33f) }
            )
        }
    }
}

@Composable
private fun SmallMapIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(MapCardBg.copy(alpha = 0.92f))
            .border(1.dp, MapCardBorder, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = contentDescription, tint = MapTextPrimary, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun MapControlChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (active) MapCyan.copy(alpha = 0.20f) else Color(0xFF1E293B))
            .border(
                width = 1.dp,
                color = if (active) MapCyan.copy(alpha = 0.6f) else Color(0xFF334155),
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            color = if (active) MapCyan else MapTextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MapLegendFooter(state: FindUiState, friendName: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            LegendDot(color = MapCyan, label = "You")
            LegendDot(
                color = if (state.isRemoteLocationStale) MapAmber else MapEmerald,
                label = if (state.isRemoteLocationStale) "$friendName (Stale)" else friendName
            )
            LegendDot(color = MapEmerald.copy(alpha = 0.55f), label = "Alert ${state.alertSettings.approachThresholdMeters.toInt()}m")
        }

        val local = state.localLocation
        val remote = state.remoteLocation
        if (local != null || remote != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = local?.let {
                        String.format(Locale.US, "You: %.5f, %.5f", it.snapshot.latitude, it.snapshot.longitude)
                    } ?: "You: --",
                    color = MapTextSecondary,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = remote?.let {
                        String.format(Locale.US, "Peer: %.5f, %.5f", it.snapshot.latitude, it.snapshot.longitude)
                    } ?: "Peer: --",
                    color = MapTextSecondary,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(5.dp))
        Text(label, color = MapTextSecondary, fontSize = 10.sp)
    }
}

private fun DrawScope.drawLocalMarker(
    center: Offset,
    accuracyPx: Float,
    headingScreenDegrees: Float,
    textMeasurer: TextMeasurer
) {
    // Accuracy circle
    drawCircle(
        color = MapCyan.copy(alpha = 0.14f),
        radius = accuracyPx,
        center = center
    )
    drawCircle(
        color = MapCyan.copy(alpha = 0.4f),
        radius = accuracyPx,
        center = center,
        style = Stroke(width = 1.dp.toPx())
    )

    // Heading FOV cone
    val coneRadius = 38.dp.toPx()
    rotate(degrees = headingScreenDegrees, pivot = center) {
        drawArc(
            brush = Brush.radialGradient(
                colors = listOf(MapCyan.copy(alpha = 0.42f), Color.Transparent),
                center = center,
                radius = coneRadius
            ),
            startAngle = -115f,
            sweepAngle = 50f,
            useCenter = true,
            topLeft = Offset(center.x - coneRadius, center.y - coneRadius),
            size = Size(coneRadius * 2f, coneRadius * 2f)
        )
    }

    // Center dot
    drawCircle(color = Color.White, radius = 7.dp.toPx(), center = center)
    drawCircle(color = MapCyan, radius = 5.dp.toPx(), center = center)

    drawMapTag(
        textMeasurer = textMeasurer,
        text = "You",
        center = Offset(center.x, center.y + 16.dp.toPx()),
        textColor = MapCyan,
        bgColor = MapBg.copy(alpha = 0.85f)
    )
}

private fun DrawScope.drawFriendMarker(
    center: Offset,
    accuracyPx: Float,
    isStale: Boolean,
    courseDegrees: Float?,
    pulseFraction: Float,
    label: String,
    textMeasurer: TextMeasurer
) {
    val primary = if (isStale) MapAmber else MapEmerald

    // Accuracy ring
    drawCircle(color = primary.copy(alpha = 0.14f), radius = accuracyPx, center = center)
    drawCircle(
        color = primary.copy(alpha = 0.42f),
        radius = accuracyPx,
        center = center,
        style = Stroke(width = 1.dp.toPx())
    )

    // Animated pulse ring
    val pulseRadius = 8.dp.toPx() + 18.dp.toPx() * pulseFraction
    drawCircle(
        color = primary.copy(alpha = (1f - pulseFraction) * 0.55f),
        radius = pulseRadius,
        center = center,
        style = Stroke(width = 2.dp.toPx())
    )

    // Friend movement course arrow if available
    if (courseDegrees != null && courseDegrees.isFinite()) {
        rotate(degrees = courseDegrees, pivot = center) {
            val arrowPath = Path().apply {
                moveTo(center.x, center.y - 16.dp.toPx())
                lineTo(center.x + 5.dp.toPx(), center.y - 6.dp.toPx())
                lineTo(center.x - 5.dp.toPx(), center.y - 6.dp.toPx())
                close()
            }
            drawPath(arrowPath, color = primary)
        }
    }

    // Target pin
    drawCircle(color = Color.White, radius = 7.5.dp.toPx(), center = center)
    drawCircle(color = primary, radius = 5.5.dp.toPx(), center = center)

    drawMapTag(
        textMeasurer = textMeasurer,
        text = label,
        center = Offset(center.x, center.y - 18.dp.toPx()),
        textColor = primary,
        bgColor = MapBg.copy(alpha = 0.90f),
        borderColor = primary.copy(alpha = 0.5f)
    )
}

private fun DrawScope.drawMapTag(
    textMeasurer: TextMeasurer,
    text: String,
    center: Offset,
    textColor: Color,
    bgColor: Color,
    borderColor: Color? = null
) {
    val layout = textMeasurer.measure(
        text = text,
        style = TextStyle(
            color = textColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold
        )
    )
    val padH = 5.dp.toPx()
    val padV = 2.dp.toPx()
    val boxW = layout.size.width + padH * 2f
    val boxH = layout.size.height + padV * 2f
    val topLeft = Offset(center.x - boxW / 2f, center.y - boxH / 2f)

    drawRoundRect(
        color = bgColor,
        topLeft = topLeft,
        size = Size(boxW, boxH),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx(), 6.dp.toPx())
    )
    if (borderColor != null) {
        drawRoundRect(
            color = borderColor,
            topLeft = topLeft,
            size = Size(boxW, boxH),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx(), 6.dp.toPx()),
            style = Stroke(width = 1.dp.toPx())
        )
    }
    drawText(
        textLayoutResult = layout,
        topLeft = Offset(topLeft.x + padH, topLeft.y + padV)
    )
}

private fun rotateOffset(offset: Offset, degrees: Float): Offset {
    if (degrees == 0f) return offset
    val rad = Math.toRadians(degrees.toDouble())
    val c = cos(rad).toFloat()
    val s = sin(rad).toFloat()
    return Offset(
        x = offset.x * c - offset.y * s,
        y = offset.x * s + offset.y * c
    )
}

private fun snapNiceRadius(rawMeters: Float): Float {
    val steps = floatArrayOf(
        25f, 50f, 100f, 150f, 250f, 500f,
        1000f, 2000f, 5000f, 10000f, 25000f, 50000f
    )
    return steps.firstOrNull { it >= rawMeters } ?: 50000f
}
