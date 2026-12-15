package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape

private val StudioDarkColorScheme = darkColorScheme(
    primary = SignalAmber,
    onPrimary = OnSignalAmber,
    primaryContainer = SignalAmberContainer,
    onPrimaryContainer = OnSignalAmberContainer,
    secondary = TelemetryCyan,
    onSecondary = OnTelemetryCyan,
    secondaryContainer = TelemetryCyanContainer,
    onSecondaryContainer = OnTelemetryCyanContainer,
    tertiary = OnAirEmerald,
    onTertiary = Color(0xFF022C22),
    tertiaryContainer = OnAirEmeraldContainer,
    onTertiaryContainer = Color(0xFFA7F3D0),
    error = StopCoral,
    onError = Color(0xFF2E0707),
    errorContainer = StopCoralContainer,
    onErrorContainer = Color(0xFFFECACA),
    background = ObsidianBg,
    onBackground = StudioTextPrimary,
    surface = ObsidianSurface,
    onSurface = StudioTextPrimary,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = StudioTextSecondary,
    surfaceContainerHigh = ObsidianSurfaceHigh,
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineVariant
)

private val StudioLightColorScheme = lightColorScheme(
    primary = SignalAmberDark,
    onPrimary = Color.White,
    primaryContainer = DaylightAmberContainer,
    onPrimaryContainer = DaylightOnAmberContainer,
    secondary = TelemetryCyanDark,
    onSecondary = Color.White,
    secondaryContainer = DaylightCyanContainer,
    onSecondaryContainer = DaylightOnCyanContainer,
    tertiary = OnAirEmeraldLight,
    onTertiary = Color.White,
    tertiaryContainer = OnAirEmeraldLightContainer,
    onTertiaryContainer = Color(0xFF064E3B),
    error = StopRedLight,
    onError = Color.White,
    errorContainer = StopRedLightContainer,
    onErrorContainer = Color(0xFF7F1D1D),
    background = DaylightBg,
    onBackground = DaylightTextPrimary,
    surface = DaylightSurface,
    onSurface = DaylightTextPrimary,
    surfaceVariant = DaylightSurfaceVariant,
    onSurfaceVariant = DaylightTextSecondary,
    surfaceContainerHigh = DaylightSurfaceHigh,
    outline = DaylightOutline,
    outlineVariant = DaylightOutlineVariant
)

val StudioShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun UnCuteMediaNotiRepostTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) StudioDarkColorScheme else StudioLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = StudioTypography,
        shapes = StudioShapes,
        content = content
    )
}
