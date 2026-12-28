package com.example

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.model.AppSettings
import com.example.model.DialerCandidate
import com.example.model.EmergencySession
import com.example.model.HistoryCategory
import com.example.model.HistoryEntry
import com.example.model.HistoryFilter
import com.example.model.MissedCallEvent
import com.example.model.PermissionHealth
import com.example.model.PersistedAppState
import com.example.model.ProtectionState
import com.example.model.RingerModeState
import com.example.model.WarningBanner
import com.example.model.WarningType
import com.example.ui.HistoryScreen
import com.example.ui.MainScreen
import com.example.ui.MainUiState
import com.example.ui.SettingsScreen
import com.example.ui.SetupScreen
import com.example.ui.theme.UrgentCallGuardTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class UrgentCallGuardUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun setupFlow_navigatesStepsAndEnablesProtection() {
        var setupCompletedWithEnable: Boolean? = null
        composeRule.setContent {
            UrgentCallGuardTheme {
                SetupScreen(
                    uiState = MainUiState(
                        settings = AppSettings(
                            selectedDialerPackage = "com.google.android.dialer",
                            selectedDialerLabel = "Phone"
                        ),
                        permissionHealth = PermissionHealth(
                            notificationAccessGranted = true,
                            dndAccessGranted = true,
                            selectedDialerInstalled = true,
                            selectedDialerPackage = "com.google.android.dialer"
                        ),
                        candidateDialers = listOf(
                            DialerCandidate("com.google.android.dialer", "Phone", isSuggestedDefault = true)
                        )
                    ),
                    loadDialerIcon = { null },
                    onSelectDialer = {},
                    onRefreshEnvironment = {},
                    onOpenTestProtection = {},
                    onCompleteSetup = { setupCompletedWithEnable = it },
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Urgent calls ring loud").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("setup_welcome_button").performScrollTo().performClick()
        // Permissions granted: auto-advance to apps step, which is NEVER
        // skipped — user sees/confirms ticked apps, then Continue.
        composeRule.onNodeWithTag("dialer_option_com.google.android.dialer")
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("setup_continue_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("setup_run_test_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("setup_continue_button").performScrollTo().performClick()
        // Ready auto-enables protection; no final Turn ON tap to abandon.
        composeRule.waitForIdle()
        assertEquals(true, setupCompletedWithEnable)
    }

    @Test
    fun mainScreen_showsMissingPermissionWarning() {
        composeRule.setContent {
            UrgentCallGuardTheme {
                MainScreen(
                    uiState = MainUiState(
                        appState = PersistedAppState(protectionState = ProtectionState.SetupRequired),
                        warnings = listOf(WarningBanner(WarningType.NOTIFICATION_ACCESS_MISSING))
                    ),
                    onToggleProtection = {},
                    onResetProgress = {},
                    onEndEmergencyMode = {},
                    onEndCooldownEarly = {},
                    onSelectDialer = {},
                    onRefreshDialers = {},
                    loadDialerIcon = { null },
                    onDismissTestWarning = {},
                    onDismissRingerError = {},
                    onOpenSetup = {},
                    onOpenHistory = {},
                    onOpenSettings = {},
                    onOpenTestProtection = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("warning_card_notification_access_missing").assertIsDisplayed()
        composeRule.onNodeWithText("Allow seeing missed calls").assertIsDisplayed()
    }

    @Test
    fun mainScreen_showsReadyStateAndRuleSummary() {
        composeRule.setContent {
            UrgentCallGuardTheme {
                MainScreen(
                    uiState = MainUiState(
                        settings = AppSettings(
                            selectedDialerPackage = "com.google.android.dialer",
                            selectedDialerLabel = "Phone",
                            setupCompleted = true
                        ),
                        appState = PersistedAppState(
                            monitoringEnabled = true,
                            protectionState = ProtectionState.Ready
                        ),
                        permissionHealth = PermissionHealth(
                            notificationAccessGranted = true,
                            dndAccessGranted = true,
                            selectedDialerInstalled = true,
                            selectedDialerPackage = "com.google.android.dialer"
                        ),
                        currentRingerMode = RingerModeState.VIBRATE
                    ),
                    onToggleProtection = {},
                    onResetProgress = {},
                    onEndEmergencyMode = {},
                    onEndCooldownEarly = {},
                    onSelectDialer = {},
                    onRefreshDialers = {},
                    loadDialerIcon = { null },
                    onDismissTestWarning = {},
                    onDismissRingerError = {},
                    onOpenSetup = {},
                    onOpenHistory = {},
                    onOpenSettings = {},
                    onOpenTestProtection = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Protected").assertIsDisplayed()
        composeRule.onNodeWithText("Phone is Vibrate. 2 missed calls in 15 min → rings loud.").assertIsDisplayed()
        composeRule.onNodeWithTag("home_plain_answer").assertIsDisplayed()
        composeRule.onNodeWithText("ON").assertIsDisplayed()
    }

    @Test
    fun mainScreen_showsOneOfTwoProgress() {
        val now = 1_700_000_000_000L
        composeRule.setContent {
            UrgentCallGuardTheme {
                MainScreen(
                    uiState = MainUiState(
                        settings = AppSettings(
                            selectedDialerPackage = "com.google.android.dialer",
                            selectedDialerLabel = "Phone",
                            setupCompleted = true
                        ),
                        appState = PersistedAppState(
                            monitoringEnabled = true,
                            protectionState = ProtectionState.CallProgress,
                            activeEvents = listOf(
                                MissedCallEvent(now, "abc", "com.google.android.dialer")
                            )
                        ),
                        currentRingerMode = RingerModeState.SILENT
                    ),
                    onToggleProtection = {},
                    onResetProgress = {},
                    onEndEmergencyMode = {},
                    onEndCooldownEarly = {},
                    onSelectDialer = {},
                    onRefreshDialers = {},
                    loadDialerIcon = { null },
                    onDismissTestWarning = {},
                    onDismissRingerError = {},
                    onOpenSetup = {},
                    onOpenHistory = {},
                    onOpenSettings = {},
                    onOpenTestProtection = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_plain_answer").assertIsDisplayed()
        composeRule.onNodeWithTag("reset_progress_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun mainScreen_showsEmergencyModeCardAndEndAction() {
        var ended = false
        composeRule.setContent {
            UrgentCallGuardTheme {
                MainScreen(
                    uiState = MainUiState(
                        settings = AppSettings(setupCompleted = true),
                        appState = PersistedAppState(
                            monitoringEnabled = true,
                            protectionState = ProtectionState.EmergencyRinging,
                            emergencySession = EmergencySession(
                                sessionId = "s1",
                                previousRingerMode = RingerModeState.VIBRATE,
                                startedAtMillis = 1_000L,
                                plannedEndAtMillis = 601_000L,
                                appChangedModeSuccessfully = true
                            )
                        ),
                        currentRingerMode = RingerModeState.NORMAL,
                        remainingEmergencyMillis = 590_000L
                    ),
                    onToggleProtection = {},
                    onResetProgress = {},
                    onEndEmergencyMode = { ended = true },
                    onEndCooldownEarly = {},
                    onSelectDialer = {},
                    onRefreshDialers = {},
                    loadDialerIcon = { null },
                    onDismissTestWarning = {},
                    onDismissRingerError = {},
                    onOpenSetup = {},
                    onOpenHistory = {},
                    onOpenSettings = {},
                    onOpenTestProtection = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("emergency_mode_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Ringing loud now").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("end_emergency_button").performScrollTo().performClick()
        assertTrue(ended)
    }

    @Test
    fun mainScreen_showsCooldownCardAndConfirmationDialog() {
        var endedEarly = false
        composeRule.setContent {
            UrgentCallGuardTheme {
                MainScreen(
                    uiState = MainUiState(
                        settings = AppSettings(setupCompleted = true),
                        appState = PersistedAppState(
                            monitoringEnabled = true,
                            protectionState = ProtectionState.Cooldown,
                            cooldownEndAtMillis = 1_800_000L
                        ),
                        remainingCooldownMillis = 1_500_000L
                    ),
                    onToggleProtection = {},
                    onResetProgress = {},
                    onEndEmergencyMode = {},
                    onEndCooldownEarly = { endedEarly = true },
                    onSelectDialer = {},
                    onRefreshDialers = {},
                    loadDialerIcon = { null },
                    onDismissTestWarning = {},
                    onDismissRingerError = {},
                    onOpenSetup = {},
                    onOpenHistory = {},
                    onOpenSettings = {},
                    onOpenTestProtection = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("cooldown_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("end_cooldown_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("confirm_end_cooldown_button").performClick()
        assertTrue(endedEarly)
    }

    @Test
    fun historyScreen_filtersAndClearConfirmation() {
        var selectedFilter: HistoryFilter? = null
        var cleared = false
        val sampleEntries = listOf(
            HistoryEntry(
                id = 1L,
                timestampMillis = 1_700_000_000_000L,
                category = HistoryCategory.CALL_DETECTION,
                eventType = "MISSED_CALL_ACCEPTED",
                message = "Missed call registered (1 of 2)",
                result = "Accepted"
            )
        )
        composeRule.setContent {
            UrgentCallGuardTheme {
                HistoryScreen(
                    uiState = MainUiState(
                        historyEntries = sampleEntries,
                        filteredHistoryEntries = sampleEntries
                    ),
                    onFilterSelected = { selectedFilter = it },
                    onSearchQueryChange = {},
                    onClearHistory = { cleared = true },
                    generateExportPayload = { "" },
                    onLogExportOutcome = { _, _, _ -> },
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("history_details_button").performClick()
        composeRule.onNodeWithTag("history_filter_calls").performClick()
        assertEquals(HistoryFilter.CALLS, selectedFilter)

        composeRule.onNodeWithTag("history_clear_button").performClick()
        composeRule.onNodeWithText("Delete all saved activity history? This cannot be undone.").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_clear_history_button").performClick()
        assertTrue(cleared)
    }

    @Test
    fun settingsScreen_updatesMissedCallsSetting() {
        var updatedCount: Int? = null
        composeRule.setContent {
            UrgentCallGuardTheme {
                SettingsScreen(
                    uiState = MainUiState(),
                    onUpdateMissedCalls = { updatedCount = it },
                    onUpdateWindowMinutes = {},
                    onUpdateDurationMinutes = {},
                    onUpdateCooldownMinutes = {},
                    onUpdateRestorePreviousMode = {},
                    onUpdateHistoryRetention = {},
                    onSelectDialer = {},
                    onRefreshDialers = {},
                    loadDialerIcon = { null },
                    onOpenTestProtection = {},
                    onOpenSetup = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("setting_missed_calls").performClick()
        composeRule.onNodeWithTag("setting_option_3 calls").performClick()
        assertEquals(3, updatedCount)
    }

    @Test
    fun mainScreen_showsQuickSetupAndExpandsRestrictedSettingsHelp() {
        composeRule.setContent {
            UrgentCallGuardTheme {
                MainScreen(
                    uiState = MainUiState(
                        settings = AppSettings(setupCompleted = false),
                        warnings = listOf(WarningBanner(WarningType.NOTIFICATION_ACCESS_MISSING))
                    ),
                    onToggleProtection = {},
                    onResetProgress = {},
                    onEndEmergencyMode = {},
                    onEndCooldownEarly = {},
                    onSelectDialer = {},
                    onRefreshDialers = {},
                    loadDialerIcon = { null },
                    onDismissTestWarning = {},
                    onDismissRingerError = {},
                    onOpenSetup = {},
                    onOpenHistory = {},
                    onOpenSettings = {},
                    onOpenTestProtection = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_setup_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Switch greyed out or blocked? (Android 13+)").performScrollTo().performClick()
        composeRule.onNodeWithTag("warning_open_app_info_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun setupScreen_singlePermissionButtonAndSimpleReadyScreen() {
        var selected: DialerCandidate? = null
        composeRule.setContent {
            UrgentCallGuardTheme {
                SetupScreen(
                    uiState = MainUiState(
                        candidateDialers = listOf(
                            DialerCandidate("com.google.android.dialer", "Phone", isSuggestedDefault = true)
                        )
                    ),
                    loadDialerIcon = { null },
                    onSelectDialer = { selected = it },
                    onRefreshEnvironment = {},
                    onOpenTestProtection = {},
                    onCompleteSetup = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("setup_welcome_button").performClick()
        composeRule.onNodeWithText("Switch greyed out or blocked? (Android 13+)").performScrollTo().performClick()
        composeRule.onNodeWithTag("setup_open_app_info").performScrollTo().assertIsDisplayed()

        // Exactly ONE big button on the permission step (bottom CTA, no
        // duplicate inner button); it cannot skip an ungranted permission:
        // it re-opens Settings and stays on step 1.
        composeRule.onAllNodesWithTag("setup_open_notification_access").assertCountEquals(1)
        composeRule.onNodeWithTag("setup_continue_button").assertDoesNotExist()
        composeRule.onNodeWithTag("setup_open_notification_access").performScrollTo().performClick()
        composeRule.onNodeWithText("See missed calls").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("setup_enable_protection").assertDoesNotExist()
    }

    @Test
    fun setupScreen_autoTicksWhatsappOnlyAndShowsAppsStep() {
        val toggled = mutableListOf<String>()
        composeRule.setContent {
            UrgentCallGuardTheme {
                SetupScreen(
                    uiState = MainUiState(
                        settings = AppSettings(
                            selectedDialerPackage = "com.google.android.dialer",
                            selectedDialerLabel = "Phone"
                        ),
                        permissionHealth = PermissionHealth(
                            notificationAccessGranted = true,
                            dndAccessGranted = true,
                            selectedDialerInstalled = true,
                            selectedDialerPackage = "com.google.android.dialer"
                        ),
                        candidateDialers = listOf(
                            DialerCandidate("com.google.android.dialer", "Phone", isSuggestedDefault = true),
                            DialerCandidate("com.whatsapp", "WhatsApp", isVoipCallSource = true),
                            DialerCandidate("com.viber.voip", "Viber", isVoipCallSource = true)
                        )
                    ),
                    loadDialerIcon = { null },
                    onSelectDialer = {},
                    onToggleDialerSource = { toggled.add(it.packageName) },
                    onRefreshEnvironment = {},
                    onOpenTestProtection = {},
                    onCompleteSetup = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("setup_welcome_button").performClick()
        // Apps step always shown with big tick rows; only WhatsApp (not
        // other calling apps like Viber) is pre-ticked.
        composeRule.onNodeWithTag("dialer_option_com.whatsapp")
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("dialer_option_com.viber.voip")
            .performScrollTo().assertIsDisplayed()
        assertTrue(toggled.contains("com.whatsapp"))
        assertFalse(toggled.contains("com.viber.voip"))
        composeRule.onNodeWithTag("setup_continue_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("setup_run_test_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun settingsScreen_allowsDisablingCooldown() {
        var updatedCooldown: Int? = null
        composeRule.setContent {
            UrgentCallGuardTheme {
                SettingsScreen(
                    uiState = MainUiState(),
                    onUpdateMissedCalls = {},
                    onUpdateWindowMinutes = {},
                    onUpdateDurationMinutes = {},
                    onUpdateCooldownMinutes = { updatedCooldown = it },
                    onUpdateRestorePreviousMode = {},
                    onUpdateHistoryRetention = {},
                    onSelectDialer = {},
                    onRefreshDialers = {},
                    loadDialerIcon = { null },
                    onOpenTestProtection = {},
                    onOpenSetup = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_more_toggle").performScrollTo().performClick()
        composeRule.onNodeWithTag("setting_cooldown").performScrollTo().performClick()
        composeRule.onNodeWithTag("setting_option_Off (no quiet time)").performClick()
        assertEquals(0, updatedCooldown)
    }

    @Test
    fun mainScreen_showsNormalModeHintWhenRingerIsNormal() {
        composeRule.setContent {
            UrgentCallGuardTheme {
                MainScreen(
                    uiState = MainUiState(
                        settings = AppSettings(
                            selectedDialerPackage = "com.google.android.dialer",
                            selectedDialerLabel = "Phone",
                            setupCompleted = true
                        ),
                        appState = PersistedAppState(
                            monitoringEnabled = true,
                            protectionState = ProtectionState.Ready
                        ),
                        permissionHealth = PermissionHealth(
                            notificationAccessGranted = true,
                            dndAccessGranted = true,
                            selectedDialerInstalled = true,
                            selectedDialerPackage = "com.google.android.dialer"
                        ),
                        currentRingerMode = RingerModeState.NORMAL
                    ),
                    onToggleProtection = {},
                    onResetProgress = {},
                    onEndEmergencyMode = {},
                    onEndCooldownEarly = {},
                    onSelectDialer = {},
                    onRefreshDialers = {},
                    loadDialerIcon = { null },
                    onDismissTestWarning = {},
                    onDismissRingerError = {},
                    onOpenSetup = {},
                    onOpenHistory = {},
                    onOpenSettings = {},
                    onOpenTestProtection = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(
            "Phone is already loud — protection not needed right now."
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("open_debug_panel_button").assertDoesNotExist()
    }

    @Test
    fun settingsScreen_allowsSelectingAppLanguage() {
        var selectedLanguageTag: String? = "unset"
        composeRule.setContent {
            UrgentCallGuardTheme {
                SettingsScreen(
                    uiState = MainUiState(),
                    onUpdateMissedCalls = {},
                    onUpdateWindowMinutes = {},
                    onUpdateDurationMinutes = {},
                    onUpdateCooldownMinutes = {},
                    onUpdateRestorePreviousMode = {},
                    onUpdateHistoryRetention = {},
                    onSelectDialer = {},
                    onRefreshDialers = {},
                    loadDialerIcon = { null },
                    onOpenTestProtection = {},
                    onOpenSetup = {},
                    onBack = {},
                    onUpdateLanguageTag = { selectedLanguageTag = it }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("setting_language").performScrollTo().performClick()
        composeRule.onNodeWithTag("setting_option_Deutsch").performScrollTo().performClick()
        assertEquals("de", selectedLanguageTag)
    }

    @Test
    fun settingsScreen_allowsSelectingNepaliLanguage() {
        var selectedLanguageTag: String? = "unset"
        composeRule.setContent {
            UrgentCallGuardTheme {
                SettingsScreen(
                    uiState = MainUiState(),
                    onUpdateMissedCalls = {},
                    onUpdateWindowMinutes = {},
                    onUpdateDurationMinutes = {},
                    onUpdateCooldownMinutes = {},
                    onUpdateRestorePreviousMode = {},
                    onUpdateHistoryRetention = {},
                    onSelectDialer = {},
                    onRefreshDialers = {},
                    loadDialerIcon = { null },
                    onOpenTestProtection = {},
                    onOpenSetup = {},
                    onBack = {},
                    onUpdateLanguageTag = { selectedLanguageTag = it }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("setting_language").performScrollTo().performClick()
        composeRule.onNodeWithTag("setting_option_नेपाली").performScrollTo().performClick()
        assertEquals("ne", selectedLanguageTag)
    }

    @Test
    @Config(sdk = [32], qualifiers = "w411dp-h915dp-xxhdpi")
    fun android12_hidesAndroid13RestrictedSettingsHelper() {
        composeRule.setContent {
            UrgentCallGuardTheme {
                MainScreen(
                    uiState = MainUiState(
                        appState = PersistedAppState(protectionState = ProtectionState.SetupRequired),
                        warnings = listOf(WarningBanner(WarningType.NOTIFICATION_ACCESS_MISSING))
                    ),
                    onToggleProtection = {},
                    onResetProgress = {},
                    onEndEmergencyMode = {},
                    onEndCooldownEarly = {},
                    onSelectDialer = {},
                    onRefreshDialers = {},
                    loadDialerIcon = { null },
                    onDismissTestWarning = {},
                    onDismissRingerError = {},
                    onOpenSetup = {},
                    onOpenHistory = {},
                    onOpenSettings = {},
                    onOpenTestProtection = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("warning_card_notification_access_missing").assertIsDisplayed()
        composeRule.onNodeWithText("Switch greyed out or blocked? (Android 13+)").assertDoesNotExist()
    }

    @Test
    fun setupScreen_batteryGateBlocksReadyWhenOptimized() {
        var setupCompletedWithEnable: Boolean? = null
        composeRule.setContent {
            UrgentCallGuardTheme {
                SetupScreen(
                    uiState = MainUiState(
                        settings = AppSettings(
                            selectedDialerPackage = "com.google.android.dialer",
                            selectedDialerLabel = "Phone"
                        ),
                        permissionHealth = PermissionHealth(
                            notificationAccessGranted = true,
                            dndAccessGranted = true,
                            selectedDialerInstalled = true,
                            selectedDialerPackage = "com.google.android.dialer",
                            batteryOptimizationIgnored = false
                        ),
                        candidateDialers = listOf(
                            DialerCandidate("com.google.android.dialer", "Phone", isSuggestedDefault = true)
                        )
                    ),
                    loadDialerIcon = { null },
                    onSelectDialer = {},
                    onRefreshEnvironment = {},
                    onOpenTestProtection = {},
                    onCompleteSetup = { setupCompletedWithEnable = it },
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("setup_welcome_button").performClick()
        composeRule.onNodeWithTag("dialer_option_com.google.android.dialer")
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("setup_continue_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("setup_run_test_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("setup_continue_button").performScrollTo().performClick()
        // Strict gate: exactly ONE "Allow background" button (bottom CTA),
        // protection NOT auto-enabled.
        composeRule.onAllNodesWithTag("setup_open_battery_settings").assertCountEquals(1)
        composeRule.onNodeWithTag("setup_open_battery_settings").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Not ready yet").performScrollTo().assertIsDisplayed()
        assertEquals(null, setupCompletedWithEnable)
    }

    @Test
    fun settingsScreen_callSourceVisibleWithoutMore() {
        composeRule.setContent {
            UrgentCallGuardTheme {
                SettingsScreen(
                    uiState = MainUiState(),
                    onUpdateMissedCalls = {},
                    onUpdateWindowMinutes = {},
                    onUpdateDurationMinutes = {},
                    onUpdateCooldownMinutes = {},
                    onUpdateRestorePreviousMode = {},
                    onUpdateHistoryRetention = {},
                    onSelectDialer = {},
                    onRefreshDialers = {},
                    loadDialerIcon = { null },
                    onOpenTestProtection = {},
                    onOpenSetup = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        // First card, no "More" tap needed.
        composeRule.onNodeWithTag("setting_call_source").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun settingsScreen_displaysBatteryOptimizationStatusRow() {
        composeRule.setContent {
            UrgentCallGuardTheme {
                SettingsScreen(
                    uiState = MainUiState(
                        permissionHealth = PermissionHealth(batteryOptimizationIgnored = false)
                    ),
                    onUpdateMissedCalls = {},
                    onUpdateWindowMinutes = {},
                    onUpdateDurationMinutes = {},
                    onUpdateCooldownMinutes = {},
                    onUpdateRestorePreviousMode = {},
                    onUpdateHistoryRetention = {},
                    onSelectDialer = {},
                    onRefreshDialers = {},
                    loadDialerIcon = { null },
                    onOpenTestProtection = {},
                    onOpenSetup = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_more_toggle").performScrollTo().performClick()
        composeRule.onNodeWithTag("setting_battery_optimization").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Battery may stop it — tap to allow")
            .performScrollTo()
            .assertIsDisplayed()
    }
    @Test
    fun setupWelcome_languageSelectorVisibleExactlyOnce() {
        composeRule.setContent {
            UrgentCallGuardTheme {
                SetupScreen(
                    uiState = MainUiState(),
                    loadDialerIcon = { null },
                    onSelectDialer = {},
                    onRefreshEnvironment = {},
                    onOpenTestProtection = {},
                    onCompleteSetup = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("setup_language_button").assertCountEquals(1)
        composeRule.onNodeWithTag("setup_language_button")
            .performScrollTo().assertIsDisplayed()
    }

}
