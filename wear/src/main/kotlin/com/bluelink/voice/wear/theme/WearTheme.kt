package com.bluelink.voice.wear.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.dynamicColorScheme

private val BlueLinkFallbackColorScheme = ColorScheme(
    primary = Color(0xFF87CFF9),
    onPrimary = Color(0xFF00344A),
    primaryContainer = Color(0xFF005C7D),
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = Color(0xFFB0CADC),
    onSecondary = Color(0xFF193342),
    secondaryContainer = Color(0xFF294351),
    onSecondaryContainer = Color(0xFFBDD8EA),
    tertiary = Color(0xFF4ADE80),
    onTertiary = Color(0xFF052E16),
    tertiaryContainer = Color(0xFF14532D),
    onTertiaryContainer = Color(0xFFDCFCE7),
    background = Color.Black,
    onBackground = Color(0xFFE2E8F0),
    surfaceContainerLow = Color(0xFF0F172A),
    surfaceContainer = Color(0xFF172033),
    surfaceContainerHigh = Color(0xFF1E293B),
    onSurface = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF94A3B8),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2)
)

@Composable
fun BlueLinkWearTheme(
    content: @Composable () -> Unit
) {
    val dynamicScheme = dynamicColorScheme(LocalContext.current)
    MaterialTheme(
        colorScheme = dynamicScheme ?: BlueLinkFallbackColorScheme,
        content = content
    )
}
