package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.ui.components.TextSizePreference

/**
 * The ONE UrgentCall scheme: concept light look on every phone.
 * Deliberately no dark/dynamic variant — following the system dark theme
 * repainted the app near-black with pale-cyan buttons (Sauce 2026-12-30),
 * which is not the approved concept and hurts elderly readability.
 * Primary = signal orange (main Buttons), secondary = calm teal.
 */
val BrandLightColorScheme = lightColorScheme(
    primary = SignalOrange,
    onPrimary = OnSignalOrange,
    primaryContainer = SignalOrangeContainer,
    onPrimaryContainer = OnSignalOrangeContainer,
    secondary = TealSecondary,
    onSecondary = OnTealSecondary,
    secondaryContainer = TealSecondaryContainer,
    onSecondaryContainer = OnTealSecondaryContainer,
    tertiary = EmeraldTertiary,
    onTertiary = OnEmeraldTertiary,
    tertiaryContainer = EmeraldTertiaryContainer,
    onTertiaryContainer = OnEmeraldTertiaryContainer,
    error = ErrorRed,
    onError = OnErrorRed,
    errorContainer = ErrorContainerPale,
    onErrorContainer = OnErrorContainerPale,
    background = BackgroundPale,
    onBackground = OnBackgroundDark,
    surface = SurfaceWhite,
    onSurface = OnSurfaceDark,
    surfaceVariant = SurfaceVariantPale,
    onSurfaceVariant = OnSurfaceVariantDark,
    surfaceTint = TealSecondary,
    inverseSurface = BrandTealDark,
    inverseOnSurface = Color.White,
    inversePrimary = Color(0xFFFFB25E),
    outline = OutlineTealGrey,
    outlineVariant = OutlineVariantPale,
    scrim = BrandTealDark,
    surfaceBright = SurfaceWhite,
    surfaceDim = SurfaceContainerHighestPale,
    surfaceContainerLowest = SurfaceContainerLowestWhite,
    surfaceContainerLow = SurfaceContainerLowWhite,
    surfaceContainer = SurfaceContainerPale,
    surfaceContainerHigh = SurfaceContainerHighPale,
    surfaceContainerHighest = SurfaceContainerHighestPale
)

private val BrandShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun UrgentCallGuardTheme(content: @Composable () -> Unit) {
    // Settings-only text size (default Large) multiplies system font scale.
    val density = LocalDensity.current
    val textScale = TextSizePreference.load(LocalContext.current).scale
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, density.fontScale * textScale)
    ) {
        MaterialTheme(
            colorScheme = BrandLightColorScheme,
            typography = AppTypography,
            shapes = BrandShapes,
            content = content
        )
    }
}
