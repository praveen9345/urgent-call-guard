package com.example.ui

import android.Manifest
import android.app.Activity
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.DialerCandidate
import com.example.model.ProtectionState
import com.example.model.WarningType
import com.example.ui.components.CooldownCard
import com.example.ui.components.HowItWorksStrip
import com.example.ui.components.DialerPickerDialog
import com.example.ui.components.EmergencyModeCard
import com.example.ui.components.ProgressCard
import com.example.ui.components.QuickSetupSummaryCard
import com.example.ui.components.RestrictedSettingsHelperBox
import com.example.ui.components.StatusHeroCard
import com.example.ui.components.UiSkinLogic
import com.example.ui.components.WarningBannerCard
import com.example.ui.theme.BrandTealDark

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    uiState: MainUiState,
    onToggleProtection: (Boolean) -> Unit,
    onResetProgress: () -> Unit,
    onEndEmergencyMode: () -> Unit,
    onEndCooldownEarly: () -> Unit,
    onSelectDialer: (DialerCandidate) -> Unit,
    onToggleDialerSource: (DialerCandidate) -> Unit = onSelectDialer,
    onRefreshDialers: () -> Unit,
    loadDialerIcon: (String) -> android.graphics.drawable.Drawable?,
    onDismissTestWarning: () -> Unit,
    onDismissRingerError: () -> Unit,
    onOpenSetup: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTestProtection: () -> Unit,
    onOpenSetupStep: (Int) -> Unit = { onOpenSetup() }
) {
    val context = LocalContext.current
    var showCooldownDialog by remember { mutableStateOf(false) }
    var showDialerPicker by remember { mutableStateOf(false) }
    var showRestrictedHelp by rememberSaveable { mutableStateOf(false) }
    var notificationsDenied by rememberSaveable { mutableStateOf(false) }
    val postNotificationsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted -> if (!granted) notificationsDenied = true }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "⏰ " + stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = BrandTealDark,
                    titleContentColor = androidx.compose.ui.graphics.Color.White
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                StatusHeroCard(
                    protectionState = uiState.appState.protectionState,
                    monitoringEnabled = uiState.appState.monitoringEnabled,
                    activeCount = uiState.appState.activeEvents.size,
                    settings = uiState.settings,
                    onToggleProtection = onToggleProtection,
                    currentRingerMode = uiState.currentRingerMode,
                    setupCompleted = uiState.settings.setupCompleted,
                    onOpenSetup = onOpenSetup
                )

                HowItWorksStrip(
                    requiredCount = uiState.settings.missedCallsRequired,
                    activeCount = uiState.appState.activeEvents.size
                )

                if (!uiState.settings.setupCompleted) {
                    QuickSetupSummaryCard(
                        notificationAccessGranted = uiState.permissionHealth.notificationAccessGranted,
                        dndAccessGranted = uiState.permissionHealth.dndAccessGranted,
                        dialerSelected = uiState.settings.trustedPackages.isNotEmpty() &&
                            uiState.permissionHealth.selectedDialerInstalled,
                        onOpenSetup = onOpenSetup,
                        onOpenStep = onOpenSetupStep
                    )
                }

                val isAndroid13OrAbove = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                uiState.warnings.forEach { warning ->
                    WarningBannerCard(
                        warning = warning,
                        onAction = {
                            when (warning.type) {
                                WarningType.NOTIFICATION_ACCESS_MISSING -> {
                                    if (isAndroid13OrAbove) {
                                        showRestrictedHelp = true
                                    }
                                    SystemSettingsNavigator.openNotificationListenerSettings(context)
                                }
                                WarningType.DND_ACCESS_MISSING -> {
                                    SystemSettingsNavigator.openDndAccessSettings(context)
                                }
                                WarningType.NOTIFICATIONS_OFF -> {
                                    val activity = context as? Activity
                                    if (!isAndroid13OrAbove ||
                                        (notificationsDenied && activity != null &&
                                            !activity.shouldShowRequestPermissionRationale(
                                                Manifest.permission.POST_NOTIFICATIONS
                                            ))
                                    ) {
                                        SystemSettingsNavigator
                                            .openAppNotificationSettings(context)
                                    } else {
                                        postNotificationsLauncher.launch(
                                            Manifest.permission.POST_NOTIFICATIONS
                                        )
                                    }
                                }
                                WarningType.URGENT_CHANNEL_OFF -> {
                                    SystemSettingsNavigator.openChannelSettings(
                                        context, "escalation_alert"
                                    )
                                }
                                WarningType.STATUS_CHANNEL_OFF -> {
                                    SystemSettingsNavigator.openChannelSettings(
                                        context, com.example.domain.StatusNotificationPolicy.CHANNEL_ID
                                    )
                                }
                                WarningType.CALL_SOURCE_MISSING,
                                WarningType.CALL_SOURCE_UNAVAILABLE -> {
                                    onRefreshDialers()
                                    showDialerPicker = true
                                }
                                WarningType.TEST_FAILED,
                                WarningType.RINGER_CONTROL_FAILED -> {
                                    onOpenTestProtection()
                                }
                            }
                        },
                        onDismiss = when (warning.type) {
                            WarningType.TEST_FAILED -> onDismissTestWarning
                            WarningType.RINGER_CONTROL_FAILED -> onDismissRingerError
                            else -> null
                        },
                        helperContent = if (warning.type == WarningType.NOTIFICATION_ACCESS_MISSING && isAndroid13OrAbove) {
                            {
                                RestrictedSettingsHelperBox(
                                    expanded = showRestrictedHelp,
                                    onToggleExpanded = { showRestrictedHelp = !showRestrictedHelp },
                                    onOpenAppInfo = {
                                        SystemSettingsNavigator.openAppInfoSettings(context)
                                    },
                                    buttonTag = "warning_open_app_info_button"
                                )
                            }
                        } else {
                            null
                        }
                    )
                }

                val session = uiState.appState.emergencySession
                if ((uiState.appState.protectionState == ProtectionState.EmergencyRinging ||
                        uiState.appState.protectionState == ProtectionState.EmergencyStarting) &&
                    session != null
                ) {
                    EmergencyModeCard(
                        previousMode = session.previousRingerMode,
                        currentMode = uiState.currentRingerMode,
                        remainingMillis = uiState.remainingEmergencyMillis,
                        onEndEmergencyMode = onEndEmergencyMode
                    )
                } else if (uiState.appState.protectionState == ProtectionState.Cooldown) {
                    CooldownCard(
                        remainingMillis = uiState.remainingCooldownMillis,
                        cooldownEndAtMillis = uiState.appState.cooldownEndAtMillis,
                        onEndCooldownEarly = { showCooldownDialog = true }
                    )
                } else if (uiState.appState.activeEvents.isNotEmpty()) {
                    ProgressCard(
                        activeEvents = uiState.appState.activeEvents,
                        requiredCount = uiState.settings.missedCallsRequired,
                        windowMinutes = uiState.settings.detectionWindowMinutes,
                        currentRingerMode = uiState.currentRingerMode,
                        selectedDialerLabel = uiState.settings.trustedSourceSummary,
                        trustedSourceCount = uiState.settings.trustedPackages.size,
                        onResetProgress = onResetProgress
                    )
                }

                Button(
                    onClick = onOpenTestProtection,
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .testTag("home_test_button")
                ) {
                    Text(
                        text = "🔊 " + stringResource(R.string.settings_test_protection_title),
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenHistory,
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.secondary
                        ),
                        border = BorderStroke(
                            UiSkinLogic.CARD_BORDER_DP.dp,
                            MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier.weight(1f)
                            .heightIn(min = UiSkinLogic.ELDERLY_MIN_TARGET_DP.dp)
                            .testTag("nav_history_button")
                    ) {
                        Text(
                            text = "🕘 " + stringResource(R.string.nav_history_label),
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenSettings,
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.secondary
                        ),
                        border = BorderStroke(
                            UiSkinLogic.CARD_BORDER_DP.dp,
                            MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier.weight(1f)
                            .heightIn(min = UiSkinLogic.ELDERLY_MIN_TARGET_DP.dp)
                            .testTag("nav_settings_button")
                    ) {
                        Text(
                            text = "⚙️ " + stringResource(R.string.nav_settings_label),
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }
            }
        }
    }

    if (showCooldownDialog) {
        AlertDialog(
            onDismissRequest = { showCooldownDialog = false },
            title = { Text(stringResource(R.string.end_cooldown_dialog_title)) },
            text = { Text(stringResource(R.string.end_cooldown_dialog_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        showCooldownDialog = false
                        onEndCooldownEarly()
                    },
                    modifier = Modifier.testTag("confirm_end_cooldown_button")
                ) {
                    Text(stringResource(R.string.dialog_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showCooldownDialog = false }) {
                    Text(stringResource(R.string.dialog_cancel))
                }
            }
        )
    }

    if (showDialerPicker) {
        DialerPickerDialog(
            candidates = uiState.candidateDialers,
            selectedPackages = uiState.settings.trustedPackages,
            loadIcon = loadDialerIcon,
            onToggle = onToggleDialerSource,
            onRefresh = onRefreshDialers,
            onDismiss = { showDialerPicker = false }
        )
    }
}
