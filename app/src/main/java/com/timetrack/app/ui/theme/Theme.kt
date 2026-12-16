package com.timetrack.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

private val Transparent = Color(0x00000000)

private val LightScheme = lightColorScheme(
    primary = LightAccent,
    onPrimary = LightSurface,
    primaryContainer = LightFill,
    onPrimaryContainer = LightInk,
    inversePrimary = LightInk,

    secondary = LightInkSecondary,
    onSecondary = LightSurface,
    secondaryContainer = LightAccentSurface,
    onSecondaryContainer = LightInk,

    tertiary = LightInk,
    onTertiary = LightSurface,
    tertiaryContainer = LightFill,
    onTertiaryContainer = LightInk,

    background = LightBg,
    onBackground = LightInk,

    surface = LightSurface,
    onSurface = LightInk,
    surfaceVariant = LightFill,
    onSurfaceVariant = LightInkSecondary,
    surfaceTint = Transparent,
    surfaceBright = LightSurface,
    surfaceDim = LightBg,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = LightSurface,
    surfaceContainer = LightSurface,
    surfaceContainerHigh = LightSurface,
    surfaceContainerHighest = LightFill,

    inverseSurface = LightInk,
    inverseOnSurface = LightSurface,

    error = LightDestructive,
    onError = LightSurface,
    errorContainer = LightErrorContainer,
    onErrorContainer = LightOnErrorContainer,

    outline = LightOutlineStrong,
    outlineVariant = LightOutline,
    scrim = Color(0xFF000000),
)

private val DarkScheme = darkColorScheme(
    primary = DarkAccent,
    onPrimary = Color(0xFF11224C),
    primaryContainer = DarkFill,
    onPrimaryContainer = DarkInk,
    inversePrimary = DarkInk,

    secondary = DarkInkSecondary,
    onSecondary = DarkBg,
    secondaryContainer = DarkAccentSurface,
    onSecondaryContainer = DarkInk,

    tertiary = DarkInk,
    onTertiary = DarkBg,
    tertiaryContainer = DarkFill,
    onTertiaryContainer = DarkInk,

    background = DarkBg,
    onBackground = DarkInk,

    surface = DarkSurface,
    onSurface = DarkInk,
    surfaceVariant = DarkFill,
    onSurfaceVariant = DarkInkSecondary,
    surfaceTint = Transparent,
    surfaceBright = DarkFill,
    surfaceDim = DarkBg,
    surfaceContainerLowest = DarkBg,
    surfaceContainerLow = DarkSurface,
    surfaceContainer = DarkSurface,
    surfaceContainerHigh = DarkSurface,
    surfaceContainerHighest = DarkFill,

    inverseSurface = DarkInk,
    inverseOnSurface = DarkBg,

    error = DarkDestructive,
    onError = DarkBg,
    errorContainer = DarkErrorContainer,
    onErrorContainer = DarkOnErrorContainer,

    outline = DarkOutlineStrong,
    outlineVariant = DarkOutline,
    scrim = Color(0xFF000000),
)


@Immutable
internal data class TimerPalette(
    val halo: Color,
    val lowerGlow: Color,
    val dial: Color,
    val dialTrack: Color,
    val gradientEnd: Color,
    val disabledInk: Color,
    val scrim: Color,
)

private val LightTimer = TimerPalette(
    Color(0xFFD8E5FF), Color(0xFFE9E6F8), Color(0xBEFCFDFF), Color(0xFFE0E7F6),
    Color(0xFF305CD3), Color(0xFF3F5590), Color(0x30465977),
)
private val DarkTimer = TimerPalette(
    Color(0xFF283D68), Color(0xFF292742), Color(0xDD242D48), Color(0xFF39445F),
    Color(0xFFC2CEFF), Color(0xFFC6D3F8), Color(0x8005091A),
)
internal val LocalTimerPalette = staticCompositionLocalOf { LightTimer }

@Composable
fun TimeTrackTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalTimerPalette provides if (darkTheme) DarkTimer else LightTimer) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkScheme else LightScheme,
            typography = TimeTrackTypography,
            content = content,
        )
    }
}
