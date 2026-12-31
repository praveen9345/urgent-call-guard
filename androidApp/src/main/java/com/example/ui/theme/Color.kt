package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Calm Teal + Signal Orange — concept board1 (2026-12-30), same tokens as
// urgentcall.pages.dev. The concept look is ALWAYS light: pale background,
// white cards on a visible teal-wash page, dark-teal header/welcome/
// urgent, saturated orange actions. White-on-pale was 1.07:1 (invisible
// card edge, user 2026-12-31): elderly need luminance separation +
// a >=3:1 border + shadow (WCAG 1.4.11), text target AAA 7:1.
// System dark mode must never repaint it near-black (Sauce 2026-12-30).
val BrandTealDark = Color(0xFF0A3D4D)
val BrandTeal = Color(0xFF14657C)
/** Concept orange for large graphics only: white text on it is 3.0:1 (fails AA). */
val BrandOrange = Color(0xFFE07B00)

// Primary = signal orange (website #c2410c family), darkened so white
// button text is 6.06:1 — elderly AAA-leaning, never pale peach (v4).
val SignalOrange = Color(0xFF9A4E00)
val OnSignalOrange = Color(0xFFFFFFFF)
val SignalOrangeContainer = Color(0xFFFFE3C2)
val OnSignalOrangeContainer = Color(0xFF3D2400)

// Secondary = calm teal for headers, icons and calm accents.
val TealSecondary = Color(0xFF0E556B)
val OnTealSecondary = Color(0xFFFFFFFF)
val TealSecondaryContainer = Color(0xFFBFE0E8)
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

val BackgroundPale = Color(0xFFCFE6EC)
val OnBackgroundDark = Color(0xFF12262D)
val SurfaceWhite = Color(0xFFFFFFFF)
val OnSurfaceDark = Color(0xFF12262D)
val SurfaceVariantPale = Color(0xFFB9D6DE)
val OnSurfaceVariantDark = Color(0xFF334E57)
val OutlineTealGrey = Color(0xFF14657C)
val OutlineVariantPale = Color(0xFF4A7282)
val SurfaceContainerLowestWhite = Color(0xFFFFFFFF)
val SurfaceContainerLowWhite = Color(0xFFFFFFFF)
val SurfaceContainerPale = Color(0xFFDCEEF2)
val SurfaceContainerHighPale = Color(0xFFCFE6EC)
val SurfaceContainerHighestPale = Color(0xFFB9D6DE)
/** 1-2-3 tile progression tints (v4): cyan -> light peach -> peach. */
val TilePeachLight = Color(0xFFFFF0DD)
