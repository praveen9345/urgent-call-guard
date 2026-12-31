package com.example

import android.content.Context
import android.telecom.TelecomManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.ui.components.TextSizePreference
import kotlinx.coroutines.runBlocking
import com.example.ui.components.UiSkinLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Elderly UI deep check (user rules 2026-12-30): text size lives in
 * Settings ONLY (setup stays easy), default Large, nav + setting rows
 * are >=64dp targets, selecting Extra large saves + applies.
 * Runs on fresh install BEFORE AudibleCoreInstrumentedTest (harness
 * order in tools/deep_test/deep_test_logic.py), so first launch is
 * the setup flow; completes setup itself like the audible test.
 */
@RunWith(AndroidJUnit4::class)
class ElderlyUiInstrumentedTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun assertMinTargetDp(tag: String) {
        val node = composeRule.onNodeWithTag(tag)
        node.performScrollTo()
        node.assertIsDisplayed()
        val heightDp = with(composeRule.density) {
            node.fetchSemanticsNode().boundsInRoot.height.toDp().value
        }
        assertTrue(
            "$tag height ${heightDp}dp < ${UiSkinLogic.ELDERLY_MIN_TARGET_DP}dp",
            heightDp >= UiSkinLogic.ELDERLY_MIN_TARGET_DP - 0.5f
        )
    }

    @Test
    fun elderlyTextSizeSettingsOnlyAndNavTargets() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext

        // Default Large before any choice (fresh install).
        assertEquals(
            UiSkinLogic.DEFAULT_TEXT_SIZE, TextSizePreference.load(ctx)
        )

        // Setup flow first: NO text-size control here (Settings only).
        composeRule.waitForIdle()
        Thread.sleep(2000)
        composeRule.onNodeWithTag("setting_text_size").assertDoesNotExist()

        // Grant special accesses ourselves (same as AudibleCore):
        // completeSetup is gated by setupEssentialsReady, and relying
        // on DeepPermission's earlier grants + listener rebind timing
        // left setup incomplete -> recreate re-routed to Setup and
        // nav_settings_button never appeared (deep #16 timeout).
        val pkg = ctx.packageName
        val listener = "$pkg/com.example.notification.MissedCallNotificationListener"
        fun shell(cmd: String) {
            val pfd = InstrumentationRegistry.getInstrumentation()
                .uiAutomation.executeShellCommand(cmd)
            java.io.FileInputStream(pfd.fileDescriptor).bufferedReader().readText()
        }
        shell("pm grant $pkg android.permission.POST_NOTIFICATIONS")
        shell("cmd notification allow_listener $listener")
        shell("settings put secure enabled_notification_listeners $listener")
        shell("cmd notification allow_dnd $pkg")
        shell("dumpsys deviceidle whitelist +$pkg")
        Thread.sleep(1500)

        // Complete setup the same way AudibleCore does.
        val container = AppContainer(ctx)
        val telecom = ctx.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
        val pm = ctx.packageManager
        fun installed(pkg: String?) = pkg != null && runCatching {
            pm.getPackageInfo(pkg, 0); true
        }.getOrDefault(false)
        val dialer = listOf(
            telecom.defaultDialerPackage, "com.google.android.dialer",
            "com.android.dialer", "com.samsung.android.dialer"
        ).firstOrNull { installed(it) }
            ?: error("no installed dialer found for deep test")
        // Suspend engine calls (same pattern as AudibleCore test).
        runBlocking {
            container.escalationEngine.selectDialer(dialer, "Phone", fromSetup = true)
            container.escalationEngine.completeSetup(enableMonitoring = true)
        }
        // Fail HERE with reason if the setup gate blocked completion,
        // not as a nav timeout later (same guard as AudibleCore).
        val settings = kotlinx.coroutines.runBlocking {
            container.preferencesRepository.getSettings()
        }
        println("ELDERLY_SETUP completed=${settings.setupCompleted} trusted=${settings.trustedPackages}")
        assertTrue("setup must complete (gate blocked?)", settings.setupCompleted)
        assertTrue("dialer must be trusted", dialer in settings.trustedPackages)

        // Back from Setup to Main (pushed over it on first run).
        // recreate() retains the ViewModel and resets firstRunRouted,
        // re-routing to Setup before fresh settings emit.
        // Espresso.pressBack waits for window focus; on the emulator a
        // system window can steal focus for >10s (deep 52970264101,
        // RootViewWithoutFocus, app itself fine). Dispatch the same
        // back event through the activity — nav assertion below unchanged.
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()

        // Home nav: History + Settings are big elderly targets.
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodes(
                androidx.compose.ui.test.hasTestTag("nav_settings_button")
            ).fetchSemanticsNodes().isNotEmpty()
        }
        assertMinTargetDp("nav_history_button")
        assertMinTargetDp("nav_settings_button")

        // Settings: text-size row exists, big target, opens choices.
        composeRule.onNodeWithTag("nav_settings_button").performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodes(
                androidx.compose.ui.test.hasTestTag("setting_text_size")
            ).fetchSemanticsNodes().isNotEmpty()
        }
        assertMinTargetDp("setting_text_size")
        composeRule.onNodeWithTag("setting_text_size").performClick()

        // All three choices with live-preview label; pick Extra large.
        composeRule.onNodeWithText("Normal — Urgent calls ring loud", substring = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("Large — Urgent calls ring loud", substring = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("Extra large — Urgent calls ring loud", substring = true)
            .assertIsDisplayed()
            .performClick()

        // Saved immediately (activity recreates to apply everywhere).
        composeRule.waitForIdle()
        assertEquals(
            UiSkinLogic.TextSize.EXTRA_LARGE, TextSizePreference.load(ctx)
        )

        // Restore default Large for the audible/call stages after us.
        TextSizePreference.save(ctx, UiSkinLogic.DEFAULT_TEXT_SIZE)
        assertEquals(
            UiSkinLogic.DEFAULT_TEXT_SIZE, TextSizePreference.load(ctx)
        )
    }
}
