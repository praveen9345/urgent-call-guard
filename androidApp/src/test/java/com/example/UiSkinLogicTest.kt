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
        assertEquals("✅", UiSkinLogic.emojiForState(ProtectionState.Ready)) // logo, no shield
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
        assertEquals(Color(0xFFCFE6EC), BrandLightColorScheme.background)
        assertEquals(SurfaceWhite, BrandLightColorScheme.surface)
        assertEquals(Color.White, BrandLightColorScheme.surface)
        // Cards are white on the teal-wash page; the 2dp teal border
        // (outline) carries the edge, fill alone is only ~1.3:1.
        assertEquals(Color.White, BrandLightColorScheme.surfaceContainerLow)
        assertTrue(UiSkinLogic.CARD_BORDER_DP >= 2)
        assertTrue(UiSkinLogic.CARD_ELEVATION_DP >= 4)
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
        assertTrue(UiSkinLogic.contrastRatio(OnSignalOrange, SignalOrange) >= 6.0) // v4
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

    @Test
    fun contrast_cardEdgeAndElderlyText() {
        // User 2026-12-31: white card on white/pale page invisible.
        // Border must clear WCAG 1.4.11 non-text 3:1 vs page AND card.
        val bg = BrandLightColorScheme.background
        val card = BrandLightColorScheme.surface
        assertTrue(UiSkinLogic.contrastRatio(BrandLightColorScheme.outline, bg) >= 3.0)
        assertTrue(UiSkinLogic.contrastRatio(BrandLightColorScheme.outline, card) >= 3.0)
        assertTrue(
            UiSkinLogic.contrastRatio(BrandLightColorScheme.outlineVariant, bg) >= 3.0
        )
        assertTrue(
            UiSkinLogic.contrastRatio(BrandLightColorScheme.outlineVariant, card) >= 3.0
        )
        // Highlight tile orange border vs page/card also >=3:1.
        assertTrue(UiSkinLogic.contrastRatio(SignalOrange, bg) >= 3.0)
        assertTrue(UiSkinLogic.contrastRatio(SignalOrange, card) >= 3.0)
        // Elderly body text target AAA 7:1 on page and card.
        assertTrue(
            UiSkinLogic.contrastRatio(BrandLightColorScheme.onBackground, bg) >= 7.0
        )
        assertTrue(
            UiSkinLogic.contrastRatio(BrandLightColorScheme.onSurface, card) >= 7.0
        )
        assertTrue(
            UiSkinLogic.contrastRatio(BrandLightColorScheme.secondary, card) >= 7.0
        )
        // Page is visibly tinted, not near-white (regression guard).
        assertTrue(UiSkinLogic.contrastRatio(card, bg) >= 1.25)
    }

    @Test
    fun emojiForSetting_everyRowHasPicture() {
        listOf(
            "missed_calls", "window", "apps", "language", "text_size",
            "loud", "gentle", "health", "autostart", "family", "duration",
            "cooldown", "restore", "test", "battery", "retention",
            "setup", "privacy", "rule", "more", "unknown-key"
        ).forEach { key ->
            assertTrue(key, UiSkinLogic.emojiForSetting(key).isNotBlank())
        }
        assertEquals("📞", UiSkinLogic.emojiForSetting("missed_calls"))
        assertEquals("🔒", UiSkinLogic.emojiForSetting("privacy"))
        // v4 concrete only: no abstract/shield emoji anywhere in Settings.
        listOf("health", "rule", "more", "autostart").forEach { key ->
            assertFalse(key, UiSkinLogic.emojiForSetting(key) in listOf("🛡️", "🎯", "🧰", "🚀"))
        }
        assertEquals("❤️", UiSkinLogic.emojiForSetting("health"))
        assertEquals("⚙️", UiSkinLogic.emojiForSetting("more"))
    }
}
