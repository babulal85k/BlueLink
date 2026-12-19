package com.bluelink.voice.compass

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bluelink.voice.location.BearingCalculator
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/**
 * Large animated dark-mode directional compass with rotating North bezel and
 * target-tracking navigation arrow using shortest-angle continuous interpolation.
 */
@Composable
fun NavigationArrow(
    deviceHeadingDegrees: Float,
    relativeArrowAngleDegrees: Float,
    hasTargetFix: Boolean,
    isStale: Boolean,
    compassAccuracy: CompassAccuracy,
    distanceLabel: String,
    bearingLabel: String,
    modifier: Modifier = Modifier,
    size: Dp = 248.dp
) {
    // Track continuous unwrapped angles so 359° -> 1° animates cleanly by +2° instead of -358°
    var continuousHeading by remember { mutableFloatStateOf(deviceHeadingDegrees) }
    var continuousArrow by remember { mutableFloatStateOf(relativeArrowAngleDegrees) }

    LaunchedEffect(deviceHeadingDegrees) {
        continuousHeading += BearingCalculator.shortestAngleDelta(continuousHeading, deviceHeadingDegrees)
    }

    LaunchedEffect(relativeArrowAngleDegrees) {
        continuousArrow += BearingCalculator.shortestAngleDelta(continuousArrow, relativeArrowAngleDegrees)
    }

    val animatedHeading by animateFloatAsState(
        targetValue = continuousHeading,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy),
        label = "CompassHeading"
    )
    val animatedArrow by animateFloatAsState(
        targetValue = continuousArrow,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy),
        label = "TargetArrow"
    )

    val textMeasurer = rememberTextMeasurer()

    val accentColor = when {
        !hasTargetFix -> Color(0xFF475569)
        isStale -> Color(0xFFF59E0B)
        compassAccuracy == CompassAccuracy.UNRELIABLE -> Color(0xFFF59E0B)
        else -> Color(0xFF38BDF8)
    }
    val arrowPrimary = when {
        !hasTargetFix -> Color(0xFF64748B)
        isStale -> Color(0xFFF59E0B)
        else -> Color(0xFF10B981)
    }

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val radius = this.size.minDimension / 2f - 10.dp.toPx()

            // Outer ambient glow ring
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentColor.copy(alpha = 0.16f),
                        Color(0xFF0B1120).copy(alpha = 0.9f),
                        Color(0xFF020617)
                    ),
                    center = center,
                    radius = radius + 8.dp.toPx()
                ),
                radius = radius + 6.dp.toPx(),
                center = center
            )

            // Outer compass ring
            drawCircle(
                color = accentColor.copy(alpha = 0.35f),
                radius = radius,
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )
            drawCircle(
                color = Color(0xFF1E293B),
                radius = radius * 0.72f,
                center = center,
                style = Stroke(width = 1.dp.toPx())
            )

            // Fixed phone forward lubber line at top (12 o'clock)
            drawLine(
                color = Color(0xFF94A3B8),
                start = Offset(center.x, center.y - radius - 6.dp.toPx()),
                end = Offset(center.x, center.y - radius + 6.dp.toPx()),
                strokeWidth = 2.5.dp.toPx(),
                cap = StrokeCap.Round
            )

            // Rotating compass rose (rotates -animatedHeading so North aligns with real North)
            rotate(degrees = -animatedHeading, pivot = center) {
                for (deg in 0 until 360 step 10) {
                    val isMajor = deg % 30 == 0
                    val tickOuter = radius - 3.dp.toPx()
                    val tickInner = if (isMajor) radius - 13.dp.toPx() else radius - 8.dp.toPx()
                    val rad = Math.toRadians(deg.toDouble() - 90.0)
                    val start = Offset(
                        center.x + (tickInner * cos(rad)).toFloat(),
                        center.y + (tickInner * sin(rad)).toFloat()
                    )
                    val end = Offset(
                        center.x + (tickOuter * cos(rad)).toFloat(),
                        center.y + (tickOuter * sin(rad)).toFloat()
                    )
                    drawLine(
                        color = when {
                            deg == 0 -> Color(0xFFEF4444)
                            isMajor -> Color(0xFF94A3B8)
                            else -> Color(0xFF334155)
                        },
                        start = start,
                        end = end,
                        strokeWidth = if (isMajor) 2.dp.toPx() else 1.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                val cardinals = listOf(
                    0 to ("N" to Color(0xFFEF4444)),
                    90 to ("E" to Color(0xFFCBD5E1)),
                    180 to ("S" to Color(0xFFCBD5E1)),
                    270 to ("W" to Color(0xFFCBD5E1))
                )
                cardinals.forEach { (deg, pair) ->
                    val (label, color) = pair
                    val rad = Math.toRadians(deg.toDouble() - 90.0)
                    val labelRadius = radius - 26.dp.toPx()
                    val measured = textMeasurer.measure(
                        text = label,
                        style = TextStyle(
                            color = color,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    val x = center.x + (labelRadius * cos(rad)).toFloat() - measured.size.width / 2f
                    val y = center.y + (labelRadius * sin(rad)).toFloat() - measured.size.height / 2f
                    drawText(
                        textLayoutResult = measured,
                        topLeft = Offset(x, y)
                    )
                }
            }

            // Directional beacon cone & arrow pointing toward friend
            if (hasTargetFix) {
                rotate(degrees = animatedArrow, pivot = center) {
                    drawArc(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                arrowPrimary.copy(alpha = 0.25f),
                                Color.Transparent
                            ),
                            center = center,
                            radius = radius * 0.85f
                        ),
                        startAngle = -112f,
                        sweepAngle = 44f,
                        useCenter = true,
                        topLeft = Offset(center.x - radius * 0.85f, center.y - radius * 0.85f),
                        size = androidx.compose.ui.geometry.Size(radius * 1.7f, radius * 1.7f)
                    )

                    val tipY = center.y - radius * 0.68f
                    val wingY = center.y - radius * 0.16f
                    val tailY = center.y + radius * 0.30f
                    val halfWidth = 15.dp.toPx()

                    val arrowPath = Path().apply {
                        moveTo(center.x, tipY)
                        lineTo(center.x + halfWidth, wingY)
                        lineTo(center.x + 5.dp.toPx(), wingY - 4.dp.toPx())
                        lineTo(center.x + 4.dp.toPx(), tailY)
                        lineTo(center.x - 4.dp.toPx(), tailY)
                        lineTo(center.x - 5.dp.toPx(), wingY - 4.dp.toPx())
                        lineTo(center.x - halfWidth, wingY)
                        close()
                    }
                    drawPath(
                        path = arrowPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(arrowPrimary, accentColor),
                            startY = tipY,
                            endY = tailY
                        )
                    )
                }
            }

            // Center hub backing
            drawCircle(
                color = Color(0xFF0B1120),
                radius = radius * 0.34f,
                center = center
            )
            drawCircle(
                color = accentColor.copy(alpha = 0.5f),
                radius = radius * 0.34f,
                center = center,
                style = Stroke(width = 1.5.dp.toPx())
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = if (hasTargetFix) distanceLabel else "NO FIX",
                color = if (hasTargetFix) Color.White else Color(0xFF94A3B8),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (hasTargetFix) bearingLabel else String.format(Locale.US, "HDG %.0f°", deviceHeadingDegrees),
                color = if (hasTargetFix) arrowPrimary else Color(0xFF64748B),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
