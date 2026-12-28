package com.example.ui.components

import android.graphics.drawable.Drawable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PhoneCallback
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PhoneCallback
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SettingsSuggest
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.example.R
import com.example.model.AppSettings
import com.example.model.DialerCandidate
import com.example.model.MissedCallEvent
import com.example.model.ProtectionState
import com.example.model.RingerModeState
import com.example.model.WarningBanner
import com.example.model.WarningType
import com.example.ui.theme.MonoFontFamily
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
fun ringerModeLabel(mode: RingerModeState): String = when (mode) {
    RingerModeState.SILENT -> stringResource(R.string.ringer_mode_silent)
    RingerModeState.VIBRATE -> stringResource(R.string.ringer_mode_vibrate)
    RingerModeState.NORMAL -> stringResource(R.string.ringer_mode_normal)
    RingerModeState.UNKNOWN -> stringResource(R.string.ringer_mode_unknown)
}

fun formatTimeShort(millis: Long): String =
    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
        .withLocale(Locale.getDefault())
        .withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli(millis))

fun formatCountdownMillis(millis: Long): String {
    val totalSec = (millis / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}

@Composable
fun StatusHeroCard(
    protectionState: ProtectionState,
    monitoringEnabled: Boolean,
    activeCount: Int,
    settings: AppSettings,
    onToggleProtection: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    currentRingerMode: RingerModeState = RingerModeState.UNKNOWN,
    setupCompleted: Boolean = true,
    onOpenSetup: () -> Unit = {}
) {
    val (statusTitle, statusIcon, containerStart, containerEnd, contentTint) = when (protectionState) {
        ProtectionState.Ready -> StatusVisual(
            title = stringResource(R.string.status_ready),
            icon = Icons.Filled.CheckCircle,
            start = MaterialTheme.colorScheme.primaryContainer,
            end = MaterialTheme.colorScheme.tertiaryContainer,
            tint = MaterialTheme.colorScheme.onPrimaryContainer
        )
        ProtectionState.ProtectionOff -> StatusVisual(
            title = stringResource(R.string.status_protection_off),
            icon = Icons.Filled.PauseCircle,
            start = MaterialTheme.colorScheme.surfaceVariant,
            end = MaterialTheme.colorScheme.surfaceVariant,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        ProtectionState.SetupRequired -> StatusVisual(
            title = stringResource(R.string.status_setup_required),
            icon = Icons.Filled.SettingsSuggest,
            start = MaterialTheme.colorScheme.secondaryContainer,
            end = MaterialTheme.colorScheme.surfaceVariant,
            tint = MaterialTheme.colorScheme.onSecondaryContainer
        )
        ProtectionState.CallProgress -> StatusVisual(
            title = stringResource(R.string.status_calls_detected, activeCount, settings.missedCallsRequired),
            icon = Icons.AutoMirrored.Filled.PhoneCallback,
            start = MaterialTheme.colorScheme.secondaryContainer,
            end = MaterialTheme.colorScheme.primaryContainer,
            tint = MaterialTheme.colorScheme.onSecondaryContainer
        )
        ProtectionState.EmergencyStarting -> StatusVisual(
            title = stringResource(R.string.status_emergency_starting),
            icon = Icons.Filled.NotificationsActive,
            start = MaterialTheme.colorScheme.errorContainer,
            end = MaterialTheme.colorScheme.secondaryContainer,
            tint = MaterialTheme.colorScheme.onErrorContainer
        )
        ProtectionState.EmergencyRinging -> StatusVisual(
            title = stringResource(R.string.status_emergency_ringing),
            icon = Icons.Filled.PhoneInTalk,
            start = MaterialTheme.colorScheme.errorContainer,
            end = MaterialTheme.colorScheme.tertiaryContainer,
            tint = MaterialTheme.colorScheme.onErrorContainer
        )
        ProtectionState.Restoring -> StatusVisual(
            title = stringResource(R.string.status_restoring),
            icon = Icons.Filled.Refresh,
            start = MaterialTheme.colorScheme.primaryContainer,
            end = MaterialTheme.colorScheme.surfaceVariant,
            tint = MaterialTheme.colorScheme.onPrimaryContainer
        )
        ProtectionState.Cooldown -> StatusVisual(
            title = stringResource(R.string.status_cooldown),
            icon = Icons.Filled.HourglassBottom,
            start = MaterialTheme.colorScheme.surfaceVariant,
            end = MaterialTheme.colorScheme.secondaryContainer,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        ProtectionState.Error -> StatusVisual(
            title = stringResource(R.string.status_error),
            icon = Icons.Filled.Error,
            start = MaterialTheme.colorScheme.errorContainer,
            end = MaterialTheme.colorScheme.errorContainer,
            tint = MaterialTheme.colorScheme.onErrorContainer
        )
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("status_hero_card"),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = containerStart)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(containerStart, containerEnd)
                    )
                )
                .padding(20.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(contentTint.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = statusIcon,
                                contentDescription = stringResource(R.string.cd_status_icon),
                                tint = contentTint,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Column {
                            Text(
                                text = statusTitle,
                                style = MaterialTheme.typography.headlineSmall,
                                color = contentTint,
                                modifier = Modifier
                                    .semantics { heading() }
                                    .testTag("status_text")
                            )
                            Text(
                                text = when {
                                    !setupCompleted ->
                                        stringResource(R.string.home_answer_setup)
                                    !monitoringEnabled ->
                                        stringResource(R.string.home_answer_off)
                                    currentRingerMode == RingerModeState.NORMAL ->
                                        stringResource(R.string.home_answer_loud)
                                    else -> stringResource(
                                        R.string.home_answer_silent,
                                        ringerModeLabel(currentRingerMode),
                                        settings.missedCallsRequired,
                                        settings.detectionWindowMinutes
                                    )
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = contentTint.copy(alpha = 0.9f),
                                modifier = Modifier.testTag("home_plain_answer")
                            )
                        }
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = stringResource(
                                if (monitoringEnabled) R.string.home_on_text
                                else R.string.home_off_text
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = contentTint
                        )
                        Switch(
                            checked = monitoringEnabled,
                            onCheckedChange = { checked ->
                                if (!setupCompleted && checked) onOpenSetup()
                                else onToggleProtection(checked)
                            },
                            enabled = setupCompleted || monitoringEnabled,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("protection_switch")
                        )
                        if (!setupCompleted) {
                            Text(
                                text = stringResource(R.string.home_finish_setup_first),
                                style = MaterialTheme.typography.labelSmall,
                                color = contentTint
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.configured_rule_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = stringResource(
                                R.string.configured_rule_format,
                                settings.missedCallsRequired,
                                settings.detectionWindowMinutes
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (settings.isUntilManuallyEnded) {
                                stringResource(R.string.resulting_action_until_manual)
                            } else {
                                stringResource(R.string.resulting_action_timed, settings.emergencyRingDurationMinutes)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

private data class StatusVisual(
    val title: String,
    val icon: ImageVector,
    val start: androidx.compose.ui.graphics.Color,
    val end: androidx.compose.ui.graphics.Color,
    val tint: androidx.compose.ui.graphics.Color
)

@Composable
fun ProgressCard(
    activeEvents: List<MissedCallEvent>,
    requiredCount: Int,
    windowMinutes: Int,
    currentRingerMode: RingerModeState,
    selectedDialerLabel: String?,
    onResetProgress: () -> Unit,
    modifier: Modifier = Modifier,
    trustedSourceCount: Int = 1
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("progress_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Security,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = stringResource(R.string.progress_card_title),
                    style = MaterialTheme.typography.titleMedium
                )
            }

            if (activeEvents.isEmpty()) {
                Text(
                    text = stringResource(R.string.progress_waiting),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("progress_waiting_text")
                )
            } else {
                Text(
                    text = stringResource(
                        R.string.progress_count_format,
                        activeEvents.size,
                        requiredCount
                    ),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("progress_count_text")
                )
                val latest = activeEvents.maxByOrNull { it.timestampMillis }
                val earliest = activeEvents.minByOrNull { it.timestampMillis }
                if (latest != null) {
                    Text(
                        text = stringResource(
                            R.string.progress_last_event_time,
                            formatTimeShort(latest.timestampMillis)
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (earliest != null) {
                    val expiresAt = earliest.timestampMillis + windowMinutes * 60_000L
                    Text(
                        text = stringResource(
                            R.string.progress_expires_at,
                            formatTimeShort(expiresAt)
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.progress_current_mode, ringerModeLabel(currentRingerMode)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (currentRingerMode == RingerModeState.NORMAL && activeEvents.isEmpty()) {
                Text(
                    text = stringResource(R.string.progress_normal_mode_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = stringResource(
                    if (trustedSourceCount > 1) R.string.progress_trusted_sources else R.string.progress_trusted_source,
                    selectedDialerLabel ?: stringResource(R.string.progress_no_source)
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (activeEvents.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    OutlinedButton(
                        onClick = onResetProgress,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("reset_progress_button")
                    ) {
                        Text(stringResource(R.string.reset_progress_button))
                    }
                }
            }
        }
    }
}

@Composable
fun EmergencyModeCard(
    previousMode: RingerModeState,
    currentMode: RingerModeState,
    remainingMillis: Long?,
    onEndEmergencyMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("emergency_mode_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.PhoneInTalk,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    text = stringResource(R.string.emergency_card_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }

            if (remainingMillis != null) {
                Text(
                    text = stringResource(
                        R.string.emergency_countdown_format,
                        formatCountdownMillis(remainingMillis)
                    ),
                    style = MaterialTheme.typography.headlineSmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.testTag("emergency_countdown_text")
                )
            } else {
                Text(
                    text = stringResource(R.string.emergency_until_manual_note),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }

            Text(
                text = stringResource(R.string.emergency_previous_mode, ringerModeLabel(previousMode)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Text(
                text = stringResource(R.string.emergency_current_mode, ringerModeLabel(currentMode)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer
            )

            Button(
                onClick = onEndEmergencyMode,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("end_emergency_button")
            ) {
                Text(stringResource(R.string.end_emergency_button))
            }
        }
    }
}

@Composable
fun CooldownCard(
    remainingMillis: Long?,
    onEndCooldownEarly: () -> Unit,
    modifier: Modifier = Modifier,
    cooldownEndAtMillis: Long? = null
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("cooldown_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.HourglassBottom,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Text(
                    text = stringResource(R.string.cooldown_card_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }

            if (remainingMillis != null) {
                Text(
                    text = stringResource(
                        R.string.cooldown_remaining_format,
                        formatCountdownMillis(remainingMillis)
                    ),
                    style = MaterialTheme.typography.headlineSmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.testTag("cooldown_countdown_text")
                )
            }

            if (cooldownEndAtMillis != null && cooldownEndAtMillis > 0L) {
                Text(
                    text = stringResource(
                        R.string.cooldown_resumes_at,
                        formatTimeShort(cooldownEndAtMillis)
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }

            Text(
                text = stringResource(R.string.cooldown_explanation),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )

            OutlinedButton(
                onClick = onEndCooldownEarly,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("end_cooldown_button")
            ) {
                Text(stringResource(R.string.end_cooldown_early_button))
            }
        }
    }
}

@Composable
fun QuickSetupSummaryCard(
    notificationAccessGranted: Boolean,
    dndAccessGranted: Boolean,
    dialerSelected: Boolean,
    onOpenSetup: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenStep: ((Int) -> Unit)? = null
) {
    val completedCount = listOf(
        notificationAccessGranted,
        dndAccessGranted,
        dialerSelected
    ).count { it }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("quick_setup_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.quick_setup_card_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.quick_setup_card_progress, completedCount),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                QuickChecklistLine(
                    label = stringResource(R.string.quick_setup_item_notifications),
                    done = notificationAccessGranted,
                    onClick = if (!notificationAccessGranted && onOpenStep != null) {
                        { onOpenStep(1) }
                    } else {
                        null
                    }
                )
                QuickChecklistLine(
                    label = stringResource(R.string.quick_setup_item_dnd),
                    done = dndAccessGranted,
                    onClick = if (!dndAccessGranted && onOpenStep != null) {
                        { onOpenStep(2) }
                    } else {
                        null
                    }
                )
                QuickChecklistLine(
                    label = stringResource(R.string.quick_setup_item_dialer),
                    done = dialerSelected,
                    onClick = if (!dialerSelected && onOpenStep != null) {
                        { onOpenStep(3) }
                    } else {
                        null
                    }
                )
            }

            Button(
                onClick = onOpenSetup,
                contentPadding = PaddingValues(vertical = 12.dp, horizontal = 20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("complete_setup_button")
            ) {
                Text(stringResource(R.string.finish_setup_button))
            }
        }
    }
}

@Composable
private fun QuickChecklistLine(
    label: String,
    done: Boolean,
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier = if (onClick != null) {
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onClick)
                .minimumInteractiveComponentSize()
                .padding(horizontal = 6.dp, vertical = 4.dp)
        } else {
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp)
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (done) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (done) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (done) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (onClick != null) {
            Text(
                text = stringResource(R.string.setup_step5_tap_to_fix),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
fun RestrictedSettingsHelperBox(
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onOpenAppInfo: () -> Unit,
    buttonTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpanded)
                    .minimumInteractiveComponentSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.warning_restricted_toggle_prompt),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = stringResource(R.string.cd_expand_details),
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.warning_restricted_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.warning_restricted_steps),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = onOpenAppInfo,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag(buttonTag)
                    ) {
                        Text(stringResource(R.string.open_app_info_button))
                    }
                }
            }
        }
    }
}

@Composable
fun WarningBannerCard(
    warning: WarningBanner,
    onAction: () -> Unit,
    onDismiss: (() -> Unit)? = null,
    helperContent: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val title: String
    val body: String
    val actionLabel: String
    when (warning.type) {
        WarningType.NOTIFICATION_ACCESS_MISSING -> {
            title = stringResource(R.string.warning_notification_access_title)
            body = stringResource(R.string.warning_notification_access_body)
            actionLabel = stringResource(R.string.fix_button)
        }
        WarningType.DND_ACCESS_MISSING -> {
            title = stringResource(R.string.warning_dnd_access_title)
            body = stringResource(R.string.warning_dnd_access_body)
            actionLabel = stringResource(R.string.fix_button)
        }
        WarningType.CALL_SOURCE_MISSING -> {
            title = stringResource(R.string.warning_call_source_missing_title)
            body = stringResource(R.string.warning_call_source_missing_body)
            actionLabel = stringResource(R.string.select_source_button)
        }
        WarningType.CALL_SOURCE_UNAVAILABLE -> {
            title = stringResource(R.string.warning_call_source_unavailable_title)
            body = stringResource(
                R.string.warning_call_source_unavailable_body,
                warning.detail.orEmpty()
            )
            actionLabel = stringResource(R.string.select_source_button)
        }
        WarningType.TEST_FAILED -> {
            title = stringResource(R.string.warning_test_failed_title)
            body = warning.detail.orEmpty()
            actionLabel = stringResource(R.string.retry_test_button)
        }
        WarningType.RINGER_CONTROL_FAILED -> {
            title = stringResource(R.string.warning_ringer_failed_title)
            body = warning.detail.orEmpty()
            actionLabel = stringResource(R.string.retry_test_button)
        }
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("warning_card_${warning.type.name.lowercase()}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            if (body.isNotBlank()) {
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            if (helperContent != null) {
                helperContent()
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onDismiss != null) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.dismiss_button))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Button(
                    onClick = onAction,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("warning_action_${warning.type.name.lowercase()}")
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
fun DialerRow(
    candidate: DialerCandidate,
    selected: Boolean,
    iconDrawable: Drawable?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val iconBitmap = remember(iconDrawable) {
        runCatching { iconDrawable?.toBitmap(width = 72, height = 72)?.asImageBitmap() }.getOrNull()
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .minimumInteractiveComponentSize()
            .testTag("dialer_option_${candidate.packageName}"),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (iconBitmap != null) {
                Image(
                    bitmap = iconBitmap,
                    contentDescription = candidate.label,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Phone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = candidate.label,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = candidate.packageName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (candidate.isSuggestedDefault || candidate.isObservedCallSource || candidate.isVoipCallSource) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (candidate.isSuggestedDefault) {
                            AssistChip(
                                onClick = onClick,
                                label = { Text(stringResource(R.string.setup_step3_suggested_badge)) }
                            )
                        }
                        if (candidate.isVoipCallSource) {
                            AssistChip(
                                onClick = onClick,
                                label = { Text(stringResource(R.string.setup_step3_voip_badge)) }
                            )
                        }
                        if (candidate.isObservedCallSource) {
                            AssistChip(
                                onClick = onClick,
                                label = { Text(stringResource(R.string.setup_step3_observed_badge)) }
                            )
                        }
                    }
                }
            }

            Checkbox(
                checked = selected,
                onCheckedChange = { onClick() }
            )
        }
    }
}

@Composable
fun DialerPickerDialog(
    candidates: List<DialerCandidate>,
    selectedPackages: Set<String>,
    loadIcon: (String) -> Drawable?,
    onToggle: (DialerCandidate) -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialer_picker_title)) },
        text = {
            if (candidates.isEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(R.string.setup_step3_no_dialers),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedButton(onClick = onRefresh) {
                        Text(stringResource(R.string.setup_step3_refresh))
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.dialer_picker_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(candidates, key = { it.packageName }) { candidate ->
                            val icon = remember(candidate.packageName) { loadIcon(candidate.packageName) }
                            DialerRow(
                                candidate = candidate,
                                selected = candidate.packageName in selectedPackages,
                                iconDrawable = icon,
                                onClick = { onToggle(candidate) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier.testTag("dialer_picker_done_button")
            ) {
                Text(stringResource(R.string.dialer_picker_done))
            }
        },
        dismissButton = {
            TextButton(onClick = onRefresh) {
                Text(stringResource(R.string.setup_step3_refresh))
            }
        }
    )
}
