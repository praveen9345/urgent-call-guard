package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Calm Teal + Signal Orange — concept board1 (2026-12-30), same tokens as
// urgentcall.pages.dev. The concept look is ALWAYS light: pale background,
// white cards, dark-teal header/welcome/urgent, saturated orange actions.
// System dark mode must never repaint it near-black (Sauce 2026-12-30).
val BrandTealDark = Color(0xFF0A3D4D)
val BrandTeal = Color(0xFF14657C)
/** Concept orange for large graphics only: white text on it is 3.0:1 (fails AA). */
val BrandOrange = Color(0xFFE07B00)

// Primary = signal orange, darkened just enough that white button text
// passes WCAG AA (4.53:1) while staying saturated — never pale peach.
val SignalOrange = Color(0xFFB85E00)
val OnSignalOrange = Color(0xFFFFFFFF)
val SignalOrangeContainer = Color(0xFFFFE3C2)
val OnSignalOrangeContainer = Color(0xFF3D2400)

// Secondary = calm teal for headers, icons and calm accents.
val TealSecondary = Color(0xFF0E556B)
val OnTealSecondary = Color(0xFFFFFFFF)
val TealSecondaryContainer = Color(0xFFD9EEF3)
val OnTealSecondaryContainer = Color(0xFF0A3D4D)

val EmeraldTertiary = Color(0xFF146C53)
val OnEmeraldTertiary = Color(0xFFFFFFFF)
val EmeraldTertiaryContainer = Color(0xFFCDEEDD)
val OnEmeraldTertiaryContainer = Color(0xFF002117)

val ErrorRed = Color(0xFFBA1A1A)
val OnErrorRed = Color(0xFFFFFFFF)
/** Pale pink, never the dark-red container dark mode used to produce. */
val ErrorContainerPale = Color(0xFFFFDAD6)
val OnErrorContainerPale = Color(0xFF410002)

val BackgroundPale = Color(0xFFF4F8F9)
val OnBackgroundDark = Color(0xFF12262D)
val SurfaceWhite = Color(0xFFFFFFFF)
val OnSurfaceDark = Color(0xFF12262D)
val SurfaceVariantPale = Color(0xFFE1ECEF)
val OnSurfaceVariantDark = Color(0xFF40565E)
val OutlineTealGrey = Color(0xFF7E97A0)
val OutlineVariantPale = Color(0xFFC9D8DD)
val SurfaceContainerLowestWhite = Color(0xFFFFFFFF)
val SurfaceContainerLowWhite = Color(0xFFFFFFFF)
val SurfaceContainerPale = Color(0xFFEFF5F6)
val SurfaceContainerHighPale = Color(0xFFE6EFF1)
val SurfaceContainerHighestPale = Color(0xFFDCE8EB)
