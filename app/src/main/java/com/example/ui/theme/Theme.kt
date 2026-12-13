package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val SectorDarkColorScheme = darkColorScheme(
    primary = TacticalAmber,
    onPrimary = TacticalObsidian,
    primaryContainer = TacticalSurfaceHigh,
    onPrimaryContainer = TacticalAmberBright,
    secondary = TacticalCyan,
    onSecondary = TacticalObsidian,
    secondaryContainer = TacticalSlate,
    onSecondaryContainer = TextPrimary,
    tertiary = TacticalEmerald,
    onTertiary = TacticalObsidian,
    background = TacticalObsidian,
    onBackground = TextPrimary,
    surface = TacticalSlate,
    onSurface = TextPrimary,
    surfaceVariant = TacticalSurfaceHigh,
    onSurfaceVariant = TextSecondary,
    outline = TacticalBorder,
    error = TacticalCrimson,
    onError = TextPrimary
)

private val SectorShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp)
)

@Composable
fun Sector5Theme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = SectorDarkColorScheme,
        typography = SectorTypography,
        shapes = SectorShapes,
        content = content
    )
}
