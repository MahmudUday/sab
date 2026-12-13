package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

enum class ThemeMode(val label: String) {
    SYSTEM("System Default"),
    DARK("AMOLED Black"),
    LIGHT("Clean Silver Light");

    companion object {
        fun fromString(value: String?): ThemeMode {
            return entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: DARK
        }
    }
}

@Immutable
data class SabSemanticColors(
    val isDark: Boolean,
    val accent: Color,
    val accentSoft: Color,
    val accentContainer: Color,
    val silver: Color,
    val glassTop: Color,
    val glassBottom: Color,
    val glassElevatedTop: Color,
    val glassElevatedBottom: Color,
    val glassBorderHighlight: Color,
    val glassBorderEdge: Color,
    val glassSheen: Color,
    val ambientPrimaryOrb: Color,
    val ambientSecondaryOrb: Color,
    val statusActive: Color,
    val statusActiveContainer: Color,
    val statusResigned: Color,
    val statusResignedContainer: Color,
    val statusTerminated: Color,
    val statusTerminatedContainer: Color,
    val verificationAmber: Color,
    val verificationAmberContainer: Color
)

private val DarkSemanticColors = SabSemanticColors(
    isDark = true,
    accent = ElectricBlue,
    accentSoft = ElectricPurple,
    accentContainer = DarkAccentContainer,
    silver = DarkSilverText,
    glassTop = DarkGlassTop,
    glassBottom = DarkGlassBottom,
    glassElevatedTop = DarkGlassElevatedTop,
    glassElevatedBottom = DarkGlassElevatedBottom,
    glassBorderHighlight = DarkGlassBorderHighlight,
    glassBorderEdge = DarkGlassBorderEdge,
    glassSheen = DarkGlassSheen,
    ambientPrimaryOrb = DarkAmbientPrimaryOrb,
    ambientSecondaryOrb = DarkAmbientSecondaryOrb,
    statusActive = DarkStatusActive,
    statusActiveContainer = DarkStatusActiveContainer,
    statusResigned = DarkStatusResigned,
    statusResignedContainer = DarkStatusResignedContainer,
    statusTerminated = DarkStatusTerminated,
    statusTerminatedContainer = DarkStatusTerminatedContainer,
    verificationAmber = DarkVerificationAmber,
    verificationAmberContainer = DarkVerificationAmberContainer
)

private val LightSemanticColors = SabSemanticColors(
    isDark = false,
    accent = Color(0xFF2563EB),
    accentSoft = Color(0xFF7C3AED),
    accentContainer = LightAccentContainer,
    silver = LightSilverText,
    glassTop = LightGlassTop,
    glassBottom = LightGlassBottom,
    glassElevatedTop = LightGlassElevatedTop,
    glassElevatedBottom = LightGlassElevatedBottom,
    glassBorderHighlight = LightGlassBorderHighlight,
    glassBorderEdge = LightGlassBorderEdge,
    glassSheen = LightGlassSheen,
    ambientPrimaryOrb = LightAmbientPrimaryOrb,
    ambientSecondaryOrb = LightAmbientSecondaryOrb,
    statusActive = LightStatusActive,
    statusActiveContainer = LightStatusActiveContainer,
    statusResigned = LightStatusResigned,
    statusResignedContainer = LightStatusResignedContainer,
    statusTerminated = LightStatusTerminated,
    statusTerminatedContainer = LightStatusTerminatedContainer,
    verificationAmber = LightVerificationAmber,
    verificationAmberContainer = LightVerificationAmberContainer
)

val LocalSabColors = staticCompositionLocalOf { DarkSemanticColors }

object SabTheme {
    val colors: SabSemanticColors
        @Composable
        @ReadOnlyComposable
        get() = LocalSabColors.current
}

private val SabAmoledColorScheme = darkColorScheme(
    primary = ElectricBlue,
    onPrimary = Color(0xFF07111F),
    primaryContainer = DarkAccentContainer,
    onPrimaryContainer = PlatinumWhite,
    secondary = ElectricPurple,
    onSecondary = AmoledBlack,
    secondaryContainer = DarkSurfaceElevated,
    onSecondaryContainer = DarkTextPrimary,
    tertiary = DarkStatusActive,
    onTertiary = AmoledBlack,
    tertiaryContainer = DarkStatusActiveContainer,
    onTertiaryContainer = DarkStatusActive,
    background = AmoledBlack,
    onBackground = DarkTextPrimary,
    surface = DarkSurfaceObsidian,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceCard,
    onSurfaceVariant = DarkTextSecondary,
    surfaceContainerLowest = AmoledBlack,
    surfaceContainerLow = DarkSurfaceObsidian,
    surfaceContainer = DarkSurfaceCard,
    surfaceContainerHigh = DarkSurfaceElevated,
    surfaceContainerHighest = DarkSurfaceHighest,
    outline = DarkOutlineIndustrial,
    outlineVariant = DarkOutlineSubtle,
    error = DarkStatusTerminated,
    onError = Color(0xFF09090B),
    errorContainer = DarkStatusTerminatedContainer,
    onErrorContainer = DarkStatusTerminated
)

private val SabLightColorScheme = lightColorScheme(
    primary = Color(0xFF2563EB),
    onPrimary = Color.White,
    primaryContainer = LightAccentContainer,
    onPrimaryContainer = ObsidianInk,
    secondary = Color(0xFF7C3AED),
    onSecondary = Color.White,
    secondaryContainer = LightSurfaceElevated,
    onSecondaryContainer = LightTextPrimary,
    tertiary = LightStatusActive,
    onTertiary = Color.White,
    tertiaryContainer = LightStatusActiveContainer,
    onTertiaryContainer = LightStatusActive,
    background = LightBackground,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceCard,
    onSurfaceVariant = LightTextSecondary,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = LightSurface,
    surfaceContainer = LightSurfaceCard,
    surfaceContainerHigh = LightSurfaceElevated,
    surfaceContainerHighest = LightSurfaceHighest,
    outline = LightOutlineIndustrial,
    outlineVariant = LightOutlineSubtle,
    error = LightStatusTerminated,
    onError = Color.White,
    errorContainer = LightStatusTerminatedContainer,
    onErrorContainer = LightStatusTerminated
)

val SabShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun isResolvedDarkTheme(themeMode: ThemeMode): Boolean {
    return when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
}

@Composable
fun SabElectroplatersTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val useDark = isResolvedDarkTheme(themeMode)
    val colorScheme = if (useDark) SabAmoledColorScheme else SabLightColorScheme
    val semanticColors = if (useDark) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(LocalSabColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SabTypography,
            shapes = SabShapes,
            content = content
        )
    }
}
