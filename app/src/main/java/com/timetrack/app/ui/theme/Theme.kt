package com.timetrack.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/* The app chrome uses neutral surfaces and a shared teal accent in both themes. */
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
    onPrimary = DarkBg,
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


@Composable
fun TimeTrackTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkScheme else LightScheme,
        typography = TimeTrackTypography,
        content = content,
    )
}
