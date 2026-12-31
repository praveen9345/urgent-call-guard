package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.graphics.drawable.Drawable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.i18n.LocaleHelper
import com.example.model.AppSettings
import com.example.model.DialerCandidate
import com.example.ui.components.AnimatedEmojiBadge
import com.example.ui.components.DialerPickerDialog
import com.example.ui.components.EngagingCard
import com.example.ui.components.TextSizePreference
import com.example.ui.components.UiSkinLogic
import com.example.ui.theme.BrandTealDark

private enum class ActiveSettingsDialog {
    MISSED_CALLS,
    WINDOW,
    DURATION,
    COOLDOWN,
    RETENTION,
    DIALER,
    LANGUAGE,
    TEXT_SIZE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    uiState: MainUiState,
    onUpdateMissedCalls: (Int) -> Unit,
    onUpdateWindowMinutes: (Int) -> Unit,
    onUpdateDurationMinutes: (Int) -> Unit,
    onUpdateCooldownMinutes: (Int) -> Unit,
    onUpdateRestorePreviousMode: (Boolean) -> Unit,
    onUpdateHistoryRetention: (Int?) -> Unit,
    onSelectDialer: (DialerCandidate) -> Unit,
    onRefreshDialers: () -> Unit,
    loadDialerIcon: (String) -> Drawable?,
    onOpenTestProtection: () -> Unit,
    onOpenSetup: () -> Unit,
    onBack: () -> Unit,
    onToggleDialerSource: (DialerCandidate) -> Unit = onSelectDialer,
    onUpdateLanguageTag: (String?) -> Unit = {},
    onUpdateEscalationAlert: (Boolean) -> Unit = {},
    onUpdateGentleMode: (Boolean) -> Unit = {},
    onUpdateHealthAlerts: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    var activeDialog by remember { mutableStateOf<ActiveSettingsDialog?>(null) }
    var showMore by remember { mutableStateOf(false) }
    val postNotificationsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("⚙️ " + stringResource(R.string.settings_title)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = BrandTealDark,
                    titleContentColor = androidx.compose.ui.graphics.Color.White,
                    navigationIconContentColor = androidx.compose.ui.graphics.Color.White
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back_action)
                        )
                    }
                }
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
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                SectionHeader(stringResource(R.string.settings_section_rule), "rule")
                EngagingCard {
                    Column {
                        SettingItemRow(
                            title = stringResource(R.string.settings_missed_calls_title),
                            value = stringResource(
                                R.string.settings_missed_calls_value,
                                uiState.settings.missedCallsRequired
                            ),
                            onClick = { activeDialog = ActiveSettingsDialog.MISSED_CALLS },
                            modifier = Modifier.testTag("setting_missed_calls"),
                            emojiKey = "missed_calls"
                        )
                        HorizontalDivider()
                        SettingItemRow(
                            title = stringResource(R.string.settings_window_title),
                            value = stringResource(
                                R.string.settings_minutes_value,
                                uiState.settings.detectionWindowMinutes
                            ),
                            onClick = { activeDialog = ActiveSettingsDialog.WINDOW },
                            modifier = Modifier.testTag("setting_detection_window"),
                            emojiKey = "window"
                        )
                        HorizontalDivider()
                        SettingItemRow(
                            title = stringResource(R.string.settings_call_source_title),
                            value = uiState.settings.trustedSourceSummary
                                ?: stringResource(R.string.settings_call_source_none),
                            onClick = {
                                onRefreshDialers()
                                activeDialog = ActiveSettingsDialog.DIALER
                            },
                            modifier = Modifier.testTag("setting_call_source"),
                            emojiKey = "apps"
                        )
                        HorizontalDivider()
                        SettingItemRow(
                            title = stringResource(R.string.settings_language_title),
                            value = LocaleHelper.nativeNameFor(uiState.settings.appLanguageTag)
                                ?: stringResource(R.string.settings_language_system),
                            onClick = { activeDialog = ActiveSettingsDialog.LANGUAGE },
                            modifier = Modifier.testTag("setting_language"),
                            emojiKey = "language"
                        )
                        HorizontalDivider()
                        SettingItemRow(
                            title = "🔠 " + stringResource(R.string.settings_text_size_title),
                            value = stringResource(when (TextSizePreference.load(context)) {
                                UiSkinLogic.TextSize.NORMAL -> R.string.settings_text_size_normal
                                UiSkinLogic.TextSize.LARGE -> R.string.settings_text_size_large
                                UiSkinLogic.TextSize.EXTRA_LARGE -> R.string.settings_text_size_extra
                            }),
                            onClick = { activeDialog = ActiveSettingsDialog.TEXT_SIZE },
                            modifier = Modifier.testTag("setting_text_size"),
                            emojiKey = "text_size"
                        )
                    }
                }

                SectionHeader(stringResource(R.string.settings_section_alerts), "alerts")
                EngagingCard {
                    Column {
                        SwitchSettingRow(
                            title = stringResource(R.string.settings_escalation_title),
                            subtitle = stringResource(R.string.settings_escalation_subtitle),
                            checked = uiState.settings.escalationAlertEnabled,
                            onCheckedChange = onUpdateEscalationAlert,
                            testTag = "setting_escalation_alert",
                            emojiKey = "loud"
                        )
                        HorizontalDivider()
                        SwitchSettingRow(
                            title = stringResource(R.string.settings_gentle_title),
                            subtitle = stringResource(R.string.settings_gentle_subtitle),
                            checked = uiState.settings.escalationGentleMode,
                            onCheckedChange = onUpdateGentleMode,
                            testTag = "setting_gentle_mode",
                            emojiKey = "gentle"
                        )
                        HorizontalDivider()
                        SwitchSettingRow(
                            title = stringResource(R.string.settings_health_title),
                            subtitle = stringResource(R.string.settings_health_subtitle),
                            checked = uiState.settings.healthAlertsEnabled,
                            onCheckedChange = onUpdateHealthAlerts,
                            testTag = "setting_health_alerts",
                            emojiKey = "health"
                        )
                        if (!uiState.permissionHealth.postNotificationsGranted) {
                            HorizontalDivider()
                            SettingItemRow(
                                title = stringResource(R.string.setup_step5_allow_notifications),
                                value = "",
                                onClick = {
                                    if (Build.VERSION.SDK_INT >=
                                        Build.VERSION_CODES.TIRAMISU
                                    ) {
                                        postNotificationsLauncher.launch(
                                            Manifest.permission.POST_NOTIFICATIONS
                                        )
                                    } else {
                                        SystemSettingsNavigator
                                            .openAppNotificationSettings(context)
                                    }
                                },
                                modifier = Modifier.testTag("setting_allow_alerts"),
                            emojiKey = "alerts"
                            )
                        }
                    }
                }

                if (com.example.domain.ProtectionServicePolicy.needsAutostartWarning(
                        android.os.Build.MANUFACTURER,
                        uiState.settings.setupCompleted,
                        uiState.appState.monitoringEnabled
                    )
                ) {
                    EngagingCard {
                        SettingItemRow(
                            title = stringResource(R.string.settings_autostart_title),
                            value = stringResource(R.string.settings_autostart_value),
                            onClick = {
                                SystemSettingsNavigator.openAutostartSettings(context)
                            },
                            modifier = Modifier.testTag("setting_autostart_warning"),
                            emojiKey = "autostart"
                        )
                    }
                }

                SectionHeader(stringResource(R.string.nav_share_label), "family")
                Button(
                    onClick = {
                        val shareText = context.getString(
                            R.string.share_family_text,
                            uiState.settings.detectionWindowMinutes
                        )
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, shareText)
                        }
                        context.startActivity(
                            Intent.createChooser(
                                sendIntent,
                                context.getString(R.string.share_family_title)
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .testTag("setting_share_family")
                ) {
                    Text(
                        text = UiSkinLogic.emojiForSetting("family") + " " +
                            stringResource(R.string.setup_share_family_button),
                        style = MaterialTheme.typography.titleMedium
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clickable { showMore = !showMore }
                        .heightIn(min = 56.dp)
                        .testTag("settings_more_toggle"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = UiSkinLogic.emojiForSetting("more") + " " +
                            stringResource(R.string.settings_more_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Icon(
                        imageVector = if (showMore) Icons.Filled.ExpandLess
                        else Icons.Filled.ExpandMore,
                        contentDescription = stringResource(R.string.cd_expand_details),
                        tint = MaterialTheme.colorScheme.secondary
                    )
                }

                if (showMore) {
                    EngagingCard {
                        Column {
                            SettingItemRow(
                                title = stringResource(R.string.settings_duration_title),
                                value = if (uiState.settings.isUntilManuallyEnded) {
                                    stringResource(R.string.settings_duration_manual)
                                } else {
                                    stringResource(
                                        R.string.settings_minutes_value,
                                        uiState.settings.emergencyRingDurationMinutes
                                    )
                                },
                                onClick = { activeDialog = ActiveSettingsDialog.DURATION },
                                modifier = Modifier.testTag("setting_emergency_duration"),
                            emojiKey = "duration"
                            )
                            HorizontalDivider()
                            SettingItemRow(
                                title = stringResource(R.string.settings_cooldown_title),
                                value = cooldownLabel(uiState.settings.cooldownMinutes),
                                onClick = { activeDialog = ActiveSettingsDialog.COOLDOWN },
                                modifier = Modifier.testTag("setting_cooldown"),
                            emojiKey = "cooldown"
                            )
                            HorizontalDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                AnimatedEmojiBadge(
                                    emoji = UiSkinLogic.emojiForSetting("restore"),
                                    badgeSize = 48
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                    Text(
                                        text = stringResource(R.string.settings_restore_title),
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                    Text(
                                        text = stringResource(R.string.settings_restore_subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = uiState.settings.restorePreviousMode,
                                    onCheckedChange = onUpdateRestorePreviousMode,
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                        .testTag("setting_restore_switch")
                                )
                            }
                            HorizontalDivider()
                            SettingItemRow(
                                title = stringResource(R.string.settings_test_protection_title),
                                value = stringResource(R.string.settings_test_protection_subtitle),
                                onClick = onOpenTestProtection,
                                modifier = Modifier.testTag("setting_test_protection"),
                            emojiKey = "test"
                            )
                            HorizontalDivider()
                            SettingItemRow(
                                title = stringResource(R.string.settings_battery_title),
                                value = if (uiState.permissionHealth.batteryOptimizationIgnored) {
                                    stringResource(R.string.settings_battery_unrestricted)
                                } else {
                                    stringResource(R.string.settings_battery_optimized)
                                },
                                onClick = {
                                    if (uiState.permissionHealth.batteryOptimizationIgnored) {
                                        SystemSettingsNavigator.openBatteryOptimizationSettings(context)
                                    } else {
                                        SystemSettingsNavigator.requestIgnoreBatteryOptimizations(context)
                                    }
                                },
                                modifier = Modifier.testTag("setting_battery_optimization"),
                            emojiKey = "battery"
                            )
                            HorizontalDivider()
                            SettingItemRow(
                                title = stringResource(R.string.settings_retention_title),
                                value = retentionLabel(uiState.settings.historyRetentionDays),
                                onClick = { activeDialog = ActiveSettingsDialog.RETENTION },
                                modifier = Modifier.testTag("setting_retention"),
                            emojiKey = "retention"
                            )
                            HorizontalDivider()
                            SettingItemRow(
                                title = stringResource(R.string.settings_rerun_setup),
                                value = "",
                                onClick = onOpenSetup,
                                modifier = Modifier.testTag("setting_rerun_setup"),
                            emojiKey = "setup"
                            )
                        }
                    }

                    EngagingCard(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        borderColor = MaterialTheme.colorScheme.primary
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary
                                )
                                Text(
                                    text = stringResource(R.string.settings_section_privacy),
                                    style = MaterialTheme.typography.titleSmall
                                )
                            }
                            Text(
                                text = stringResource(R.string.privacy_statement),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = stringResource(R.string.privacy_details),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Text(
                        text = stringResource(
                            R.string.settings_version_format,
                            BuildConfig.VERSION_NAME,
                            BuildConfig.VERSION_CODE
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                            .padding(top = 4.dp, bottom = 12.dp)
                            .testTag("settings_app_version")
                    )
                }
            }
        }
    }

    when (activeDialog) {
        ActiveSettingsDialog.MISSED_CALLS -> SingleChoiceSettingDialog(
            title = stringResource(R.string.settings_missed_calls_title),
            options = AppSettings.ALLOWED_MISSED_CALL_COUNTS,
            selected = uiState.settings.missedCallsRequired,
            labelFor = { stringResource(R.string.settings_missed_calls_value, it) },
            onSelect = {
                onUpdateMissedCalls(it)
                activeDialog = null
            },
            onDismiss = { activeDialog = null },
            recommended = AppSettings.DEFAULT_MISSED_CALLS_REQUIRED
        )

        ActiveSettingsDialog.WINDOW -> SingleChoiceSettingDialog(
            title = stringResource(R.string.settings_window_title),
            options = AppSettings.ALLOWED_WINDOW_MINUTES,
            selected = uiState.settings.detectionWindowMinutes,
            labelFor = { stringResource(R.string.settings_minutes_value, it) },
            onSelect = {
                onUpdateWindowMinutes(it)
                activeDialog = null
            },
            onDismiss = { activeDialog = null },
            recommended = AppSettings.DEFAULT_DETECTION_WINDOW_MINUTES
        )

        ActiveSettingsDialog.DURATION -> SingleChoiceSettingDialog(
            title = stringResource(R.string.settings_duration_title),
            options = AppSettings.ALLOWED_EMERGENCY_DURATIONS_MINUTES,
            selected = uiState.settings.emergencyRingDurationMinutes,
            labelFor = {
                if (it == 0) stringResource(R.string.settings_duration_manual)
                else stringResource(R.string.settings_minutes_value, it)
            },
            onSelect = {
                onUpdateDurationMinutes(it)
                activeDialog = null
            },
            onDismiss = { activeDialog = null },
            recommended = AppSettings.DEFAULT_EMERGENCY_DURATION_MINUTES,
            warningFor = { if (it == 0) stringResource(R.string.settings_danger_manual) else null }
        )

        ActiveSettingsDialog.COOLDOWN -> SingleChoiceSettingDialog(
            title = stringResource(R.string.settings_cooldown_title),
            options = AppSettings.ALLOWED_COOLDOWN_MINUTES,
            selected = uiState.settings.cooldownMinutes,
            labelFor = { cooldownLabel(it) },
            onSelect = {
                onUpdateCooldownMinutes(it)
                activeDialog = null
            },
            onDismiss = { activeDialog = null },
            recommended = AppSettings.DEFAULT_COOLDOWN_MINUTES,
            warningFor = { if (it <= 0) stringResource(R.string.settings_danger_cooldown_off) else null }
        )

        ActiveSettingsDialog.RETENTION -> SingleChoiceSettingDialog(
            title = stringResource(R.string.settings_retention_title),
            options = AppSettings.ALLOWED_RETENTION_DAYS,
            selected = uiState.settings.historyRetentionDays,
            labelFor = { retentionLabel(it) },
            onSelect = {
                onUpdateHistoryRetention(it)
                activeDialog = null
            },
            onDismiss = { activeDialog = null },
            recommended = AppSettings.DEFAULT_HISTORY_RETENTION_DAYS,
            warningFor = { if (it == null) stringResource(R.string.settings_danger_retention_forever) else null }
        )

        ActiveSettingsDialog.DIALER -> DialerPickerDialog(
            candidates = uiState.candidateDialers,
            selectedPackages = uiState.settings.trustedPackages,
            loadIcon = loadDialerIcon,
            onToggle = onToggleDialerSource,
            onRefresh = onRefreshDialers,
            onDismiss = { activeDialog = null }
        )

        ActiveSettingsDialog.LANGUAGE -> SingleChoiceSettingDialog(
            title = stringResource(R.string.settings_language_title),
            options = LocaleHelper.SUPPORTED_LANGUAGES.map { it.tag },
            selected = LocaleHelper.sanitizeTag(uiState.settings.appLanguageTag),
            labelFor = { tag ->
                LocaleHelper.nativeNameFor(tag) ?: stringResource(R.string.settings_language_system)
            },
            onSelect = { tag ->
                LocaleHelper.saveLanguageTag(context, tag)
                onUpdateLanguageTag(tag)
                activeDialog = null
                (context as? Activity)?.recreate()
            },
            onDismiss = { activeDialog = null }
        )

        ActiveSettingsDialog.TEXT_SIZE -> SingleChoiceSettingDialog(
            title = stringResource(R.string.settings_text_size_title),
            options = UiSkinLogic.TextSize.entries,
            selected = TextSizePreference.load(context),
            labelFor = { size ->
                // Live preview: label rendered at that size's scale.
                stringResource(when (size) {
                    UiSkinLogic.TextSize.NORMAL -> R.string.settings_text_size_normal
                    UiSkinLogic.TextSize.LARGE -> R.string.settings_text_size_large
                    UiSkinLogic.TextSize.EXTRA_LARGE -> R.string.settings_text_size_extra
                }) + " — " + stringResource(R.string.settings_text_size_preview)
            },
            onSelect = { size ->
                TextSizePreference.save(context, size)
                activeDialog = null
                (context as? Activity)?.recreate() // apply everywhere immediately
            },
            onDismiss = { activeDialog = null },
            recommended = UiSkinLogic.DEFAULT_TEXT_SIZE
        )

        null -> Unit
    }
}

@Composable
private fun SwitchSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    emojiKey: String = "alerts"
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        AnimatedEmojiBadge(
            emoji = UiSkinLogic.emojiForSetting(emojiKey),
            badgeSize = 48,
            background = if (checked) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.secondaryContainer
            }
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = stringResource(
                    if (checked) R.string.home_on_text else R.string.home_off_text
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.minimumInteractiveComponentSize().testTag(testTag)
        )
    }
}

@Composable
private fun cooldownLabel(minutes: Int): String = if (minutes <= 0) {
    stringResource(R.string.settings_cooldown_off)
} else {
    stringResource(R.string.settings_minutes_value, minutes)
}

@Composable
private fun retentionLabel(days: Int?): String = when (days) {
    30, 90 -> stringResource(R.string.settings_retention_days, days)
    365 -> stringResource(R.string.settings_retention_year)
    null -> stringResource(R.string.settings_retention_forever)
    else -> stringResource(R.string.settings_retention_days, days)
}

@Composable
private fun SectionHeader(title: String, emojiKey: String = "more") {
    Row(verticalAlignment = Alignment.CenterVertically) {
        AnimatedEmojiBadge(
            emoji = UiSkinLogic.emojiForSetting(emojiKey),
            badgeSize = 40
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.secondary
        )
    }
}

@Composable
private fun SettingItemRow(
    title: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emojiKey: String = "more"
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = UiSkinLogic.ELDERLY_MIN_TARGET_DP.dp)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        AnimatedEmojiBadge(
            emoji = UiSkinLogic.emojiForSetting(emojiKey),
            badgeSize = 48
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium
            )
            if (value.isNotEmpty()) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary
        )
    }
}

@Composable
internal fun <T> SingleChoiceSettingDialog(
    title: String,
    options: List<T>,
    selected: T,
    labelFor: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    recommended: T? = null,
    warningFor: @Composable (T) -> String? = { null }
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                options.forEach { option ->
                    val label = labelFor(option)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(option) }
                            .heightIn(min = UiSkinLogic.ELDERLY_MIN_TARGET_DP.dp)
                            .padding(vertical = 6.dp)
                            .testTag("setting_option_$label"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = option == selected,
                            onClick = { onSelect(option) }
                        )
                        Column(modifier = Modifier.padding(start = 8.dp)) {
                            Text(
                                text = if (option == recommended) {
                                    label + "  " + stringResource(R.string.settings_recommended)
                                } else label,
                                // Live preview for text-size options.
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = if (option is UiSkinLogic.TextSize)
                                        (18f * option.scale).sp
                                    else MaterialTheme.typography.bodyLarge.fontSize
                                )
                            )
                            warningFor(option)?.let { warning ->
                                Text(
                                    text = warning,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.dialog_cancel))
            }
        }
    )
}
