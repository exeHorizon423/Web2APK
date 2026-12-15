package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

private val ForgeDarkColorScheme = darkColorScheme(
    primary = ForgeEmerald,
    onPrimary = ForgeOnEmerald,
    primaryContainer = ForgeEmeraldContainer,
    onPrimaryContainer = ForgeOnEmeraldContainer,
    secondary = ForgeCyan,
    onSecondary = ForgeOnCyan,
    secondaryContainer = ForgeCyanContainer,
    onSecondaryContainer = ForgeOnCyanContainer,
    tertiary = ForgeAmber,
    onTertiary = ForgeOnAmber,
    background = ForgeObsidian,
    onBackground = ForgeTextPrimary,
    surface = ForgeSurface,
    onSurface = ForgeTextPrimary,
    surfaceVariant = ForgeSurfaceVariant,
    onSurfaceVariant = ForgeTextSecondary,
    surfaceContainerLowest = ForgeObsidian,
    surfaceContainerLow = Color(0xFF10161D),
    surfaceContainer = ForgeSurface,
    surfaceContainerHigh = ForgeSurfaceVariant,
    surfaceContainerHighest = Color(0xFF222D3C),
    outline = ForgeOutline,
    outlineVariant = Color(0xFF1E293B),
    error = ForgeError,
    errorContainer = ForgeErrorContainer,
)

private val ForgeLightColorScheme = lightColorScheme(
    primary = LightEmerald,
    onPrimary = Color.White,
    primaryContainer = LightEmeraldContainer,
    onPrimaryContainer = LightOnEmeraldContainer,
    secondary = LightCyan,
    onSecondary = Color.White,
    secondaryContainer = LightCyanContainer,
    onSecondaryContainer = LightOnCyanContainer,
    tertiary = ForgeAmber,
    onTertiary = Color.White,
    background = LightCanvas,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightTextSecondary,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = LightSurface,
    surfaceContainerHigh = LightSurfaceVariant,
    surfaceContainerHighest = Color(0xFFDCE5EF),
    outline = LightOutline,
    outlineVariant = Color(0xFFE2E8F0),
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun Web2ApkTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) ForgeDarkColorScheme else ForgeLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
