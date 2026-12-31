package com.example

import androidx.compose.ui.graphics.Color
import com.example.model.ProtectionState
import com.example.ui.components.UiSkinLogic
import com.example.ui.theme.AppTypography
import com.example.ui.theme.BackgroundPale
import com.example.ui.theme.BrandLightColorScheme
import com.example.ui.theme.BrandOrange
import com.example.ui.theme.BrandTealDark
import com.example.ui.theme.ErrorContainerPale
import com.example.ui.theme.OnErrorContainerPale
import com.example.ui.theme.OnSignalOrange
import com.example.ui.theme.OnSignalOrangeContainer
import com.example.ui.theme.OnTealSecondary
import com.example.ui.theme.OnTealSecondaryContainer
import com.example.ui.theme.SignalOrange
import com.example.ui.theme.SignalOrangeContainer
import com.example.ui.theme.SurfaceWhite
import com.example.ui.theme.TealSecondary
import com.example.ui.theme.TealSecondaryContainer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Engaging UI skin (Calm Teal + Signal Orange): pure logic, blueprint core untouched. */
class UiSkinLogicTest {

    @Test
    fun emojiForState_everyStateHasFriendlyEmoji() {
        ProtectionState.entries.forEach { state ->
            assertTrue("emoji for $state", UiSkinLogic.emojiForState(state).isNotBlank())
        }
        assertEquals("🛡️", UiSkinLogic.emojiForState(ProtectionState.Ready))
        assertEquals("🔔", UiSkinLogic.emojiForState(ProtectionState.EmergencyRinging))
        assertEquals("😴", UiSkinLogic.emojiForState(ProtectionState.ProtectionOff))
    }

    @Test
    fun emojiForSetupStep_clampsOutOfRange() {
        assertEquals("👋", UiSkinLogic.emojiForSetupStep(-3))
        assertEquals("👋", UiSkinLogic.emojiForSetupStep(0))
        assertEquals("🎉", UiSkinLogic.emojiForSetupStep(5))
        assertEquals("✅", UiSkinLogic.emojiForSetupStep(99))
    }

    @Test
    fun howHighlight_realProgressWinsOverIntro() {
        assertEquals(0, UiSkinLogic.howHighlight(activeCount = 0, requiredCount = 2, introFrame = 0))
        assertEquals(2, UiSkinLogic.howHighlight(activeCount = 0, requiredCount = 2, introFrame = 9))
        assertEquals(1, UiSkinLogic.howHighlight(activeCount = 1, requiredCount = 2, introFrame = 0))
        assertEquals(2, UiSkinLogic.howHighlight(activeCount = 2, requiredCount = 2, introFrame = 0))
        assertEquals(2, UiSkinLogic.howHighlight(activeCount = 5, requiredCount = 2, introFrame = 1))
    }

    @Test
    fun animationsEnabled_respectsReducedMotion() {
        assertFalse(UiSkinLogic.animationsEnabled(0f))
        assertTrue(UiSkinLogic.animationsEnabled(1f))
        assertTrue(UiSkinLogic.animationsEnabled(0.5f))
    }

    @Test
    fun emojiFontSize_staysInBadgeAtLargestFont() {
        // Rendered size = sp * fontScale must not exceed the 0.52 badge share.
        listOf(0.85f, 1f, 1.3f, 2f).forEach { scale ->
            val rendered = UiSkinLogic.emojiFontSizeSp(64, scale) * scale
            assertTrue("scale $scale rendered $rendered", rendered <= 64 * 0.52f + 0.01f)
        }
    }

    @Test
    fun testStartEnabled_gatedUntilDndGranted() {
        // Sauce UI/UX 2026-12-30: Start must not fail-after-tap without DND.
        assertFalse(UiSkinLogic.testStartEnabled(dndAccessGranted = false))
        assertTrue(UiSkinLogic.testStartEnabled(dndAccessGranted = true))
    }

    @Test
    fun elderlyFloors_typeAndTargets() {
        // Sauce elderly audit 2026-12-30: helper text was 11-12sp, nav link-like.
        assertTrue(UiSkinLogic.ELDERLY_MIN_TARGET_DP >= 64)
        assertTrue(AppTypography.bodySmall.fontSize.value >= 15f)
        assertTrue(AppTypography.bodyMedium.fontSize.value >= 17f)
        assertTrue(AppTypography.labelLarge.fontSize.value >= 16f)
        assertTrue(AppTypography.labelSmall.fontSize.value >= UiSkinLogic.ELDERLY_MIN_HELPER_SP)
    }

    @Test
    fun textSize_defaultLargeAndSanitized() {
        assertEquals(UiSkinLogic.TextSize.LARGE, UiSkinLogic.DEFAULT_TEXT_SIZE)
        assertEquals(UiSkinLogic.TextSize.LARGE, UiSkinLogic.textSizeFromName(null))
        assertEquals(UiSkinLogic.TextSize.LARGE, UiSkinLogic.textSizeFromName("junk"))
        assertEquals(UiSkinLogic.TextSize.NORMAL, UiSkinLogic.textSizeFromName("NORMAL"))
        assertTrue(UiSkinLogic.TextSize.EXTRA_LARGE.scale > UiSkinLogic.TextSize.LARGE.scale)
        assertTrue(UiSkinLogic.TextSize.LARGE.scale > UiSkinLogic.TextSize.NORMAL.scale)
    }

    @Test
    fun scheme_isForcedConceptLight_orangePrimaryTealSecondary() {
        // Concept board1 always, even on a dark-mode phone (Sauce
        // 2026-12-30: near-black bg + pale-cyan buttons was the bug).
        // There is no dark scheme to fall back to; these tokens ARE it.
        assertEquals(SignalOrange, BrandLightColorScheme.primary)
        assertEquals(OnSignalOrange, BrandLightColorScheme.onPrimary)
        assertEquals(TealSecondary, BrandLightColorScheme.secondary)
        assertEquals(BackgroundPale, BrandLightColorScheme.background)
        assertEquals(Color(0xFFF4F8F9), BrandLightColorScheme.background)
        assertEquals(SurfaceWhite, BrandLightColorScheme.surface)
        assertEquals(Color.White, BrandLightColorScheme.surface)
        // Cards (surfaceContainerLow) are white on the pale background.
        assertEquals(Color.White, BrandLightColorScheme.surfaceContainerLow)
        // Error cards pale pink, never dark red.
        assertEquals(ErrorContainerPale, BrandLightColorScheme.errorContainer)
        assertEquals(OnErrorContainerPale, BrandLightColorScheme.onErrorContainer)
        // Calm chips/badges pale cyan, warning/private cards pale peach.
        assertEquals(TealSecondaryContainer, BrandLightColorScheme.secondaryContainer)
        assertEquals(SignalOrangeContainer, BrandLightColorScheme.primaryContainer)
    }

    @Test
    fun contrast_conceptPairsPassWcagAa() {
        // White word on saturated orange action button (the one action).
        assertTrue(UiSkinLogic.contrastRatio(OnSignalOrange, SignalOrange) >= 4.5)
        // Concept #E07B00 with white text is only ~3.0:1, so it stays a
        // large-graphic colour; primary must remain the AA orange above.
        assertTrue(UiSkinLogic.contrastRatio(Color.White, BrandOrange) < 4.5)
        assertTrue(UiSkinLogic.contrastRatio(SignalOrange, Color.White) >= 4.5)
        // White word on dark-teal header/welcome/urgent + teal secondary.
        assertTrue(UiSkinLogic.contrastRatio(Color.White, BrandTealDark) >= 4.5)
        assertTrue(UiSkinLogic.contrastRatio(OnTealSecondary, TealSecondary) >= 4.5)
        assertTrue(UiSkinLogic.contrastRatio(TealSecondary, Color.White) >= 4.5)
        // Container pairs: peach warning, pale-cyan calm, pale-pink error.
        assertTrue(
            UiSkinLogic.contrastRatio(OnSignalOrangeContainer, SignalOrangeContainer) >= 4.5
        )
        assertTrue(
            UiSkinLogic.contrastRatio(OnTealSecondaryContainer, TealSecondaryContainer) >= 4.5
        )
        assertTrue(
            UiSkinLogic.contrastRatio(OnErrorContainerPale, ErrorContainerPale) >= 4.5
        )
        // Body/helper text on pale background and white cards.
        assertTrue(
            UiSkinLogic.contrastRatio(
                BrandLightColorScheme.onBackground, BrandLightColorScheme.background
            ) >= 4.5
        )
        assertTrue(
            UiSkinLogic.contrastRatio(
                BrandLightColorScheme.onSurfaceVariant, BrandLightColorScheme.background
            ) >= 4.5
        )
        assertTrue(
            UiSkinLogic.contrastRatio(
                BrandLightColorScheme.onSurface, BrandLightColorScheme.surface
            ) >= 4.5
        )
        // Sanity: identical colours = 1.0, black/white = 21.
        assertEquals(1.0, UiSkinLogic.contrastRatio(Color.White, Color.White), 0.01)
        assertEquals(21.0, UiSkinLogic.contrastRatio(Color.Black, Color.White), 0.1)
    }
}
