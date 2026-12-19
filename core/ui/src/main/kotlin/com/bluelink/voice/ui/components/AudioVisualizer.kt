package com.bluelink.voice.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.random.Random

@Composable
fun AudioVisualizer(
    level: Float,
    modifier: Modifier = Modifier,
    barCount: Int = 18,
    maxHeight: Dp = 60.dp,
    barColor: Color = MaterialTheme.colorScheme.primary
) {
    val effectiveLevel = level.coerceIn(0.05f, 1f)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(maxHeight),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until barCount) {
            val animatable = remember { Animatable(0.1f) }

            // Center bars are taller than edge bars
            val centerFactor = 1f - (Math.abs(i - barCount / 2f) / (barCount / 2f)) * 0.5f

            LaunchedEffect(effectiveLevel) {
                val target = (effectiveLevel * centerFactor * (0.6f + Random.nextFloat() * 0.4f)).coerceIn(0.1f, 1f)
                animatable.animateTo(
                    targetValue = target,
                    animationSpec = tween(durationMillis = 80, easing = LinearEasing)
                )
            }

            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight(animatable.value)
                    .background(
                        color = barColor.copy(alpha = 0.4f + animatable.value * 0.6f),
                        shape = RoundedCornerShape(2.dp)
                    )
            )
        }
    }
}
