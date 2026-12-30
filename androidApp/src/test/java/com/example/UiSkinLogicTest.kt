package com.example

import androidx.compose.ui.graphics.Color
import com.example.model.ProtectionState
import com.example.ui.components.UiSkinLogic
import com.example.ui.theme.AmberSecondaryLight
import com.example.ui.theme.BrandTealDark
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
    fun contrast_brandPairsPassWcagAa() {
        // White word on dark-teal hero/header.
        assertTrue(UiSkinLogic.contrastRatio(Color.White, BrandTealDark) >= 4.5)
        // White word on signal-orange action button.
        assertTrue(UiSkinLogic.contrastRatio(Color.White, AmberSecondaryLight) >= 4.5)
        // Sanity: identical colours = 1.0, black/white = 21.
        assertEquals(1.0, UiSkinLogic.contrastRatio(Color.White, Color.White), 0.01)
        assertEquals(21.0, UiSkinLogic.contrastRatio(Color.Black, Color.White), 0.1)
    }
}
