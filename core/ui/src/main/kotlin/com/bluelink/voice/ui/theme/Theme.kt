package com.bluelink.voice.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.bluelink.voice.pro.preferences.ProThemePreset

private val DarkColorScheme = darkColorScheme(
    primary = primaryDark,
    onPrimary = onPrimaryDark,
    primaryContainer = primaryContainerDark,
    onPrimaryContainer = onPrimaryContainerDark,
    secondary = secondaryDark,
    onSecondary = onSecondaryDark,
    secondaryContainer = secondaryContainerDark,
    onSecondaryContainer = onSecondaryContainerDark,
    tertiary = tertiaryDark,
    onTertiary = onTertiaryDark,
    tertiaryContainer = tertiaryContainerDark,
    onTertiaryContainer = onTertiaryContainerDark,
    error = errorDark,
    onError = onErrorDark,
    errorContainer = errorContainerDark,
    onErrorContainer = onErrorContainerDark,
    background = backgroundDark,
    onBackground = onBackgroundDark,
    surface = surfaceDark,
    onSurface = onSurfaceDark,
    surfaceVariant = surfaceVariantDark,
    onSurfaceVariant = onSurfaceVariantDark,
    surfaceContainerLowest = surfaceContainerLowestDark,
    surfaceContainerLow = surfaceContainerLowDark,
    surfaceContainer = surfaceContainerDark,
    surfaceContainerHigh = surfaceContainerHighDark,
    surfaceContainerHighest = surfaceContainerHighestDark,
    outline = outlineDark,
    outlineVariant = outlineVariantDark
)

private val LightColorScheme = lightColorScheme(
    primary = primaryLight,
    onPrimary = onPrimaryLight,
    primaryContainer = primaryContainerLight,
    onPrimaryContainer = onPrimaryContainerLight,
    secondary = secondaryLight,
    onSecondary = onSecondaryLight,
    secondaryContainer = secondaryContainerLight,
    onSecondaryContainer = onSecondaryContainerLight,
    tertiary = tertiaryLight,
    onTertiary = onTertiaryLight,
    tertiaryContainer = tertiaryContainerLight,
    onTertiaryContainer = onTertiaryContainerLight,
    error = errorLight,
    onError = onErrorLight,
    errorContainer = errorContainerLight,
    onErrorContainer = onErrorContainerLight,
    background = backgroundLight,
    onBackground = onBackgroundLight,
    surface = surfaceLight,
    onSurface = onSurfaceLight,
    surfaceVariant = surfaceVariantLight,
    onSurfaceVariant = onSurfaceVariantLight,
    surfaceContainerLowest = surfaceContainerLowestLight,
    surfaceContainerLow = surfaceContainerLowLight,
    surfaceContainer = surfaceContainerLight,
    surfaceContainerHigh = surfaceContainerHighLight,
    surfaceContainerHighest = surfaceContainerHighestLight,
    outline = outlineLight,
    outlineVariant = outlineVariantLight
)

// BlueLink Pro Theme: Obsidian Gold (OLED black + amber gold)
private val ObsidianGoldScheme = DarkColorScheme.copy(
    primary = Color(0xFFF59E0B),
    onPrimary = Color(0xFF271700),
    primaryContainer = Color(0xFF422A04),
    onPrimaryContainer = Color(0xFFFEF3C7),
    secondary = Color(0xFF34D399),
    background = Color(0xFF020203),
    surface = Color(0xFF08090C),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0D0F14),
    surfaceContainer = Color(0xFF14171F),
    surfaceContainerHigh = Color(0xFF1B1F29),
    surfaceContainerHighest = Color(0xFF232836),
    outlineVariant = Color(0xFF332A18)
)

// BlueLink Pro Theme: Emerald Tactical (Night-vision low-glare slate + emerald)
private val EmeraldTacticalScheme = DarkColorScheme.copy(
    primary = Color(0xFF10B981),
    onPrimary = Color(0xFF022C22),
    primaryContainer = Color(0xFF064E3B),
    onPrimaryContainer = Color(0xFFD1FAE5),
    secondary = Color(0xFF22D3EE),
    background = Color(0xFF040D0B),
    surface = Color(0xFF081613),
    surfaceContainerLow = Color(0xFF0C1E1A),
    surfaceContainer = Color(0xFF102621),
    surfaceContainerHigh = Color(0xFF16322C),
    surfaceContainerHighest = Color(0xFF1D3F38),
    outlineVariant = Color(0xFF1B433A)
)

// BlueLink Pro Theme: Crimson Stealth (Dark obsidian + crimson tactical highlights)
private val CrimsonStealthScheme = DarkColorScheme.copy(
    primary = Color(0xFFF43F5E),
    onPrimary = Color(0xFF3B030F),
    primaryContainer = Color(0xFF4C0D1A),
    onPrimaryContainer = Color(0xFFFFE4E6),
    secondary = Color(0xFFFB923C),
    background = Color(0xFF090508),
    surface = Color(0xFF120A0F),
    surfaceContainerLow = Color(0xFF180E14),
    surfaceContainer = Color(0xFF20131B),
    surfaceContainerHigh = Color(0xFF2A1923),
    surfaceContainerHighest = Color(0xFF34202C),
    outlineVariant = Color(0xFF472534)
)

@Composable
fun BlueLinkTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    themePreset: ProThemePreset = ProThemePreset.AURORA_DEFAULT,
    content: @Composable () -> Unit
) {
    val colorScheme = when (themePreset) {
        ProThemePreset.OBSIDIAN_GOLD -> ObsidianGoldScheme
        ProThemePreset.EMERALD_TACTICAL -> EmeraldTacticalScheme
        ProThemePreset.CRIMSON_STEALTH -> CrimsonStealthScheme
        ProThemePreset.ARCTIC_FROST -> LightColorScheme
        ProThemePreset.AURORA_DEFAULT -> when {
            dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                val context = LocalContext.current
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            }
            darkTheme -> DarkColorScheme
            else -> LightColorScheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
