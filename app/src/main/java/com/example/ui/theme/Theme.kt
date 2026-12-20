package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val CapDarkColorScheme = darkColorScheme(
    primary = CapTextPrimary,
    onPrimary = CapBackground,
    primaryContainer = CapActiveSegment,
    onPrimaryContainer = CapTextPrimary,
    secondary = CapSelectionYellow,
    onSecondary = CapBackground,
    secondaryContainer = CapChip,
    onSecondaryContainer = CapTextPrimary,
    tertiary = CapSelectionYellow,
    onTertiary = CapBackground,
    background = CapBackground,
    onBackground = CapTextPrimary,
    surface = CapSheet,
    onSurface = CapTextPrimary,
    surfaceVariant = CapChip,
    onSurfaceVariant = CapTextSecondary,
    surfaceContainerLowest = CapBackground,
    surfaceContainerLow = CapSheet,
    surfaceContainer = CapSurfaceElevated,
    surfaceContainerHigh = CapChip,
    surfaceContainerHighest = CapActiveSegment,
    outline = CapDivider,
    outlineVariant = CapHandle,
    error = CapDanger,
    onError = CapTextPrimary
)

private val CapShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun CapEditTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CapDarkColorScheme,
        typography = CapEditTypography,
        shapes = CapShapes,
        content = content
    )
}
