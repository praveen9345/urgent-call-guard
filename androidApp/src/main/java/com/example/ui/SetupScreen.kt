package com.example.ui

import android.Manifest
import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.TestProtectionUiState
import com.example.model.DialerCandidate
import com.example.ui.components.DialerRow
import com.example.ui.components.RestrictedSettingsHelperBox

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupScreen(
    uiState: MainUiState,
    loadDialerIcon: (String) -> Drawable?,
    onSelectDialer: (DialerCandidate) -> Unit,
    onRefreshEnvironment: () -> Unit,
    onOpenTestProtection: () -> Unit,
    onCompleteSetup: (Boolean) -> Unit,
    onBack: () -> Unit,
    onStartTest: () -> Unit = {},
    onCancelTest: () -> Unit = {},
    onToggleDialerSource: (DialerCandidate) -> Unit = onSelectDialer,
    initialStep: Int? = null
) {
    val context = LocalContext.current
    val dialerSelected = uiState.settings.trustedPackages.isNotEmpty() &&
        uiState.permissionHealth.selectedDialerInstalled
    val testPassed = uiState.testState is TestProtectionUiState.Passed
    val computedInitialStep = initialStep?.coerceIn(0, 5) ?: when {
        !uiState.settings.setupCompleted -> 0
        uiState.settings.setupCompleted -> 1
        !uiState.permissionHealth.notificationAccessGranted -> 1
        !uiState.permissionHealth.dndAccessGranted -> 2
        !dialerSelected -> 3
        else -> 5
    }
    var step by rememberSaveable { mutableIntStateOf(computedInitialStep) }
    var showRestrictedHelp by rememberSaveable { mutableStateOf(false) }
    var showChangeApps by rememberSaveable { mutableStateOf(false) }
    var autoTickedApps by rememberSaveable { mutableStateOf(false) }

    // Auto-advance when a permission is newly granted on return from Settings.
    var prevNotifGranted by remember { mutableStateOf(uiState.permissionHealth.notificationAccessGranted) }
    var prevDndGranted by remember { mutableStateOf(uiState.permissionHealth.dndAccessGranted) }
    LaunchedEffect(uiState.permissionHealth.notificationAccessGranted) {
        val granted = uiState.permissionHealth.notificationAccessGranted
        if (granted && !prevNotifGranted && step == 1) step = 2
        prevNotifGranted = granted
    }
    LaunchedEffect(uiState.permissionHealth.dndAccessGranted) {
        val granted = uiState.permissionHealth.dndAccessGranted
        if (granted && !prevDndGranted && step == 2) step = 3
        prevDndGranted = granted
    }
    // Pre-tick Phone + WhatsApp (if installed) once during setup.
    LaunchedEffect(uiState.candidateDialers) {
        if (!autoTickedApps && uiState.candidateDialers.isNotEmpty() &&
            !uiState.settings.setupCompleted
        ) {
            autoTickedApps = true
            val suggested = uiState.candidateDialers.firstOrNull { it.isSuggestedDefault && !it.isVoipCallSource }
                ?: uiState.candidateDialers.firstOrNull { !it.isVoipCallSource }
            if (suggested != null && suggested.packageName !in uiState.settings.trustedPackages) {
                onSelectDialer(suggested)
            }
            uiState.candidateDialers.filter { it.isVoipCallSource }
                .filter { it.packageName !in uiState.settings.trustedPackages }
                .forEach { onToggleDialerSource(it) }
        }
    }

    BackHandler(enabled = step > 0) {
        step -= 1
    }

    val postNotificationsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        onRefreshEnvironment()
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.setup_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (step > 0) step -= 1 else onBack()
                        },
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
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .testTag("setup_screen"),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (step > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.setup_step_indicator, step, 5),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                LinearProgressIndicator(
                    progress = { step / 5f },
                    modifier = Modifier.fillMaxWidth()
                )

                val stepItems = listOf(
                    Triple(1, stringResource(R.string.setup_nav_step1), uiState.permissionHealth.notificationAccessGranted),
                    Triple(2, stringResource(R.string.setup_nav_step2), uiState.permissionHealth.dndAccessGranted),
                    Triple(3, stringResource(R.string.setup_nav_step3), dialerSelected),
                    Triple(4, stringResource(R.string.setup_nav_step4), testPassed),
                    Triple(5, stringResource(R.string.setup_nav_step5), uiState.settings.setupCompleted)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    stepItems.forEach { (stepNumber, label, isDone) ->
                        FilterChip(
                            selected = step == stepNumber,
                            onClick = { step = stepNumber },
                            label = { Text(label) },
                            leadingIcon = if (isDone) {
                                {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.tertiary
                                    )
                                }
                            } else {
                                null
                            },
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("setup_step_chip_$stepNumber")
                        )
                    }
                }

                }

                when (step) {
                    0 -> {
                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            )
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Security,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(40.dp)
                                )
                                Text(
                                    text = stringResource(R.string.setup_welcome_title),
                                    style = MaterialTheme.typography.headlineSmall
                                )
                                Text(
                                    text = stringResource(
                                        R.string.setup_welcome_body,
                                        uiState.settings.missedCallsRequired,
                                        uiState.settings.detectionWindowMinutes
                                    ),
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                Text(
                                    text = stringResource(R.string.setup_privacy_line),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(
                                    onClick = { step = 1 },
                                    modifier = Modifier.fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("setup_welcome_button")
                                ) {
                                    Text(stringResource(R.string.setup_welcome_button))
                                }
                            }
                        }
                    }

                    1 -> {
                        val isAndroid13OrAbove = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                        SetupPermissionStep(
                            icon = Icons.Filled.Notifications,
                            title = stringResource(R.string.setup_step1_title),
                            explanation = stringResource(R.string.setup_step1_body),
                            buttonText = stringResource(R.string.setup_step1_button),
                            buttonTag = "setup_open_notification_access",
                            isGranted = uiState.permissionHealth.notificationAccessGranted,
                            grantedNote = stringResource(R.string.setup_step1_granted_note),
                            onOpenSettings = {
                                if (isAndroid13OrAbove) {
                                    showRestrictedHelp = true
                                }
                                SystemSettingsNavigator.openNotificationListenerSettings(context)
                            },
                            extraContent = if (!uiState.permissionHealth.notificationAccessGranted && isAndroid13OrAbove) {
                                {
                                    RestrictedSettingsHelperBox(
                                        expanded = showRestrictedHelp,
                                        onToggleExpanded = { showRestrictedHelp = !showRestrictedHelp },
                                        onOpenAppInfo = {
                                            SystemSettingsNavigator.openAppInfoSettings(context)
                                        },
                                        buttonTag = "setup_open_app_info"
                                    )
                                }
                            } else {
                                null
                            }
                        )
                    }

                    2 -> SetupPermissionStep(
                        icon = Icons.AutoMirrored.Filled.VolumeUp,
                        title = stringResource(R.string.setup_step2_title),
                        explanation = stringResource(R.string.setup_step2_body),
                        buttonText = stringResource(R.string.setup_step2_button),
                        buttonTag = "setup_open_dnd_access",
                        isGranted = uiState.permissionHealth.dndAccessGranted,
                        grantedNote = stringResource(R.string.setup_step2_granted_note),
                        onOpenSettings = {
                            SystemSettingsNavigator.openDndAccessSettings(context)
                        }
                    )

                    3 -> {
                        val suggestedCandidate = remember(uiState.candidateDialers) {
                            uiState.candidateDialers.firstOrNull { it.isSuggestedDefault }
                                ?: uiState.candidateDialers.firstOrNull { !it.isVoipCallSource }
                                ?: uiState.candidateDialers.firstOrNull()
                        }
                        val whatsappCandidate = remember(uiState.candidateDialers, uiState.settings.trustedPackages) {
                            uiState.candidateDialers.firstOrNull {
                                it.isVoipCallSource && it.packageName !in uiState.settings.trustedPackages
                            }
                        }
                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Phone,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = stringResource(R.string.setup_step3_title),
                                    style = MaterialTheme.typography.headlineSmall
                                )
                                Text(
                                    text = stringResource(R.string.setup_step3_body),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                if (dialerSelected) {
                                    val selectedSummary = uiState.settings.trustedSourceSummary.orEmpty()
                                    StepGrantedBanner(
                                        text = stringResource(
                                            R.string.setup_step3_selected_banner,
                                            selectedSummary
                                        )
                                    )
                                } else if (suggestedCandidate != null) {
                                    Button(
                                        onClick = { onSelectDialer(suggestedCandidate) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .minimumInteractiveComponentSize()
                                            .testTag("setup_quick_pick_dialer")
                                    ) {
                                        Text(
                                            stringResource(
                                                R.string.setup_step3_quick_pick,
                                                suggestedCandidate.label
                                            )
                                        )
                                    }
                                }

                                if (whatsappCandidate != null) {
                                    OutlinedButton(
                                        onClick = { onToggleDialerSource(whatsappCandidate) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .minimumInteractiveComponentSize()
                                            .testTag("setup_quick_add_whatsapp")
                                    ) {
                                        Text(
                                            stringResource(
                                                R.string.setup_step3_also_add_whatsapp,
                                                whatsappCandidate.label
                                            )
                                        )
                                    }
                                }

                                if (dialerSelected && !showChangeApps) {
                                    OutlinedButton(
                                        onClick = { showChangeApps = true },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                            .testTag("setup_change_apps")
                                    ) {
                                        Text(stringResource(R.string.setup_change_apps))
                                    }
                                } else if (uiState.candidateDialers.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.setup_step3_no_dialers),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        uiState.candidateDialers.forEach { candidate ->
                                            val icon = remember(candidate.packageName) {
                                                loadDialerIcon(candidate.packageName)
                                            }
                                            DialerRow(
                                                candidate = candidate,
                                                selected = candidate.packageName in uiState.settings.trustedPackages,
                                                iconDrawable = icon,
                                                onClick = { onToggleDialerSource(candidate) }
                                            )
                                        }
                                    }
                                }

                                OutlinedButton(
                                    onClick = onRefreshEnvironment,
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Text(stringResource(R.string.setup_step3_refresh))
                                }
                            }
                        }
                    }

                    4 -> {
                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = stringResource(R.string.setup_step4_title),
                                    style = MaterialTheme.typography.headlineSmall
                                )
                                Text(
                                    text = stringResource(R.string.setup_step4_body),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                if (testPassed) {
                                    StepGrantedBanner(
                                        text = stringResource(R.string.setup_step4_passed_note)
                                    )
                                } else if (!uiState.permissionHealth.dndAccessGranted) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = stringResource(R.string.setup_step4_dnd_required_note),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onErrorContainer
                                            )
                                            OutlinedButton(
                                                onClick = {
                                                    SystemSettingsNavigator.openDndAccessSettings(context)
                                                },
                                                modifier = Modifier.minimumInteractiveComponentSize()
                                            ) {
                                                Text(stringResource(R.string.setup_step2_button))
                                            }
                                        }
                                    }
                                }

                                when (val ts = uiState.testState) {
                                    is TestProtectionUiState.Running -> {
                                        Text(
                                            text = stringResource(
                                                R.string.test_countdown_format,
                                                ts.remainingSeconds
                                            ),
                                            style = MaterialTheme.typography.titleLarge
                                        )
                                        OutlinedButton(
                                            onClick = onCancelTest,
                                            modifier = Modifier.fillMaxWidth()
                                                .minimumInteractiveComponentSize()
                                        ) {
                                            Text(stringResource(R.string.test_cancel_button))
                                        }
                                    }
                                    is TestProtectionUiState.Failed -> {
                                        Text(
                                            text = ts.reason,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                        Button(
                                            onClick = onStartTest,
                                            modifier = Modifier.fillMaxWidth()
                                                .minimumInteractiveComponentSize()
                                                .testTag("setup_run_test_button")
                                        ) {
                                            Text(stringResource(R.string.retry_test_button))
                                        }
                                    }
                                    else -> {
                                        Button(
                                            onClick = onStartTest,
                                            modifier = Modifier.fillMaxWidth()
                                                .minimumInteractiveComponentSize()
                                                .testTag("setup_run_test_button")
                                        ) {
                                            Text(stringResource(R.string.settings_test_protection_title))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    5 -> {
                        val allEssentialsReady = uiState.permissionHealth.notificationAccessGranted &&
                            uiState.permissionHealth.dndAccessGranted &&
                            dialerSelected

                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Security,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = stringResource(
                                        if (uiState.permissionHealth.notificationAccessGranted &&
                                            uiState.permissionHealth.dndAccessGranted &&
                                            uiState.permissionHealth.selectedDialerInstalled
                                        ) R.string.setup_step5_title
                                        else R.string.setup_not_protected_yet
                                    ),
                                    style = MaterialTheme.typography.headlineSmall
                                )
                                val summary = if (uiState.settings.isUntilManuallyEnded) {
                                    stringResource(
                                        R.string.setup_step5_summary_manual,
                                        uiState.settings.missedCallsRequired,
                                        uiState.settings.detectionWindowMinutes
                                    )
                                } else {
                                    stringResource(
                                        R.string.setup_step5_summary_timed,
                                        uiState.settings.missedCallsRequired,
                                        uiState.settings.detectionWindowMinutes,
                                        uiState.settings.emergencyRingDurationMinutes
                                    )
                                }
                                Text(
                                    text = summary,
                                    style = MaterialTheme.typography.bodyLarge
                                )

                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.setup_step5_checklist_title),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        ReadinessItemRow(
                                            label = stringResource(R.string.quick_setup_item_notifications),
                                            ready = uiState.permissionHealth.notificationAccessGranted,
                                            onFix = { step = 1 }
                                        )
                                        ReadinessItemRow(
                                            label = stringResource(R.string.quick_setup_item_dnd),
                                            ready = uiState.permissionHealth.dndAccessGranted,
                                            onFix = { step = 2 }
                                        )
                                        ReadinessItemRow(
                                            label = if (dialerSelected) {
                                                "${stringResource(R.string.quick_setup_item_dialer)}: ${uiState.settings.trustedSourceSummary.orEmpty()}"
                                            } else {
                                                stringResource(R.string.quick_setup_item_dialer)
                                            },
                                            ready = dialerSelected,
                                            onFix = { step = 3 }
                                        )
                                        if (allEssentialsReady) {
                                            Text(
                                                text = stringResource(R.string.setup_step5_all_ready),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.tertiary
                                            )
                                        }
                                    }
                                }

                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    Text(
                                        text = stringResource(R.string.setup_step5_notification_note),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (uiState.permissionHealth.postNotificationsGranted) {
                                        AssistChip(
                                            onClick = {},
                                            leadingIcon = {
                                                Icon(Icons.Filled.CheckCircle, contentDescription = null)
                                            },
                                            label = {
                                                Text(stringResource(R.string.setup_step5_notifications_granted))
                                            }
                                        )
                                    } else {
                                        OutlinedButton(
                                            onClick = {
                                                postNotificationsLauncher.launch(
                                                    Manifest.permission.POST_NOTIFICATIONS
                                                )
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .minimumInteractiveComponentSize()
                                                .testTag("setup_request_post_notifications")
                                        ) {
                                            Text(stringResource(R.string.setup_step5_allow_notifications))
                                        }
                                    }
                                }

                                OutlinedButton(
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
                                        .minimumInteractiveComponentSize()
                                        .testTag("setup_share_family")
                                ) {
                                    Text(stringResource(R.string.setup_share_family_button))
                                }

                                if (!uiState.permissionHealth.batteryOptimizationIgnored) {
                                    Text(
                                        text = stringResource(R.string.setup_step5_battery_tip),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            SystemSettingsNavigator.openBatteryOptimizationSettings(context)
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .minimumInteractiveComponentSize()
                                            .testTag("setup_open_battery_settings")
                                    ) {
                                        Text(stringResource(R.string.setup_step5_battery_button))
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (step > 0) {
                        OutlinedButton(
                            onClick = { step -= 1 },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text(stringResource(R.string.setup_back_button))
                        }
                    } else {
                        Spacer(modifier = Modifier)
                    }

                    if (step == 0) {
                        Spacer(modifier = Modifier)
                    } else if (step < 5) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (step == 4) {
                                TextButton(
                                    onClick = { step = 5 },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Text(stringResource(R.string.setup_step4_skip))
                                }
                            }
                            Button(
                                onClick = { step += 1 },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("setup_continue_button")
                            ) {
                                Text(stringResource(R.string.setup_next_button))
                            }
                        }
                    } else {
                        val essentialsReady = uiState.permissionHealth.notificationAccessGranted &&
                            uiState.permissionHealth.dndAccessGranted && dialerSelected
                        Button(
                            onClick = {
                                if (essentialsReady) {
                                    onCompleteSetup(true)
                                } else {
                                    step = when {
                                        !uiState.permissionHealth.notificationAccessGranted -> 1
                                        !uiState.permissionHealth.dndAccessGranted -> 2
                                        else -> 3
                                    }
                                }
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("setup_enable_protection")
                        ) {
                            Text(
                                stringResource(
                                    if (essentialsReady) R.string.setup_step5_enable_button
                                    else R.string.setup_finish_missing_button
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepGrantedBanner(text: String) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onTertiaryContainer
            )
        }
    }
}

@Composable
private fun ReadinessItemRow(
    label: String,
    ready: Boolean,
    onFix: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (ready) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (ready) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = stringResource(
                    if (ready) R.string.setup_done_text else R.string.setup_missing_text
                ),
                style = MaterialTheme.typography.labelMedium,
                color = if (ready) MaterialTheme.colorScheme.tertiary
                else MaterialTheme.colorScheme.error
            )
        }
        if (!ready) {
            TextButton(onClick = onFix) {
                Text(stringResource(R.string.setup_step5_tap_to_fix))
            }
        }
    }
}

@Composable
private fun SetupPermissionStep(
    icon: ImageVector,
    title: String,
    explanation: String,
    buttonText: String,
    buttonTag: String,
    isGranted: Boolean,
    grantedNote: String,
    onOpenSettings: () -> Unit,
    extraContent: (@Composable () -> Unit)? = null
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                AssistChip(
                    onClick = {},
                    leadingIcon = {
                        Icon(
                            imageVector = if (isGranted) {
                                Icons.Filled.CheckCircle
                            } else {
                                Icons.Filled.RadioButtonUnchecked
                            },
                            contentDescription = null,
                            tint = if (isGranted) {
                                MaterialTheme.colorScheme.tertiary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    },
                    label = {
                        Text(
                            if (isGranted) {
                                stringResource(R.string.setup_granted_badge)
                            } else {
                                stringResource(R.string.setup_missing_badge)
                            }
                        )
                    }
                )
            }

            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = explanation,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (isGranted) {
                StepGrantedBanner(text = grantedNote)
                OutlinedButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag(buttonTag)
                ) {
                    Text(buttonText)
                }
            } else {
                Button(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag(buttonTag)
                ) {
                    Text(buttonText)
                }
            }

            if (extraContent != null) {
                extraContent()
            }
        }
    }
}
