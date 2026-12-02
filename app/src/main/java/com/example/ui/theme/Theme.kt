package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val SabAmoledColorScheme = darkColorScheme(
    primary = ElectricBlue,
    onPrimary = AmoledBlack,
    primaryContainer = ElectricBlueContainer,
    onPrimaryContainer = ElectricBlueBright,
    secondary = ElectricBlueBright,
    onSecondary = AmoledBlack,
    secondaryContainer = SurfaceElevated,
    onSecondaryContainer = TextPrimary,
    tertiary = StatusActiveColor,
    onTertiary = AmoledBlack,
    tertiaryContainer = StatusActiveContainer,
    onTertiaryContainer = StatusActiveColor,
    background = AmoledBlack,
    onBackground = TextPrimary,
    surface = SurfaceObsidian,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceCard,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = AmoledBlack,
    surfaceContainerLow = SurfaceObsidian,
    surfaceContainer = SurfaceCard,
    surfaceContainerHigh = SurfaceElevated,
    surfaceContainerHighest = SurfaceHighest,
    outline = OutlineIndustrial,
    outlineVariant = OutlineSubtle,
    error = StatusTerminatedColor,
    onError = TextPrimary,
    errorContainer = StatusTerminatedContainer,
    onErrorContainer = StatusTerminatedColor
)

val SabShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun SabElectroplatersTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = SabAmoledColorScheme,
        typography = SabTypography,
        shapes = SabShapes,
        content = content
    )
}
