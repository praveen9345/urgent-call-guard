package com.example.ui

import android.Manifest
import android.app.Activity
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.TestProtectionUiState
import com.example.i18n.LocaleHelper
import com.example.model.DialerCandidate
import com.example.ui.components.AnimatedEmojiBadge
import com.example.ui.components.DialerRow
import com.example.ui.components.HowItWorksStrip
import com.example.ui.components.UiSkinLogic
import com.example.ui.theme.BrandTealDark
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
    onUpdateLanguageTag: (String?) -> Unit = {},
    initialStep: Int? = null
) {
    val context = LocalContext.current
    val dialerSelected = uiState.settings.trustedPackages.isNotEmpty() &&
        uiState.permissionHealth.selectedDialerInstalled
    val testPassed = uiState.testState is TestProtectionUiState.Passed
    val computedInitialStep = initialStep?.coerceIn(0, 6) ?: when {
        !uiState.settings.setupCompleted -> 0
        else -> 1
    }
    var step by rememberSaveable { mutableIntStateOf(computedInitialStep) }
    var showRestrictedHelp by rememberSaveable { mutableStateOf(false) }
    var autoTickedApps by rememberSaveable { mutableStateOf(false) }
    var autoEnabled by rememberSaveable { mutableStateOf(false) }
    var showLanguagePicker by rememberSaveable { mutableStateOf(false) }
    var notificationsDenied by rememberSaveable { mutableStateOf(false) }
    // Direct system dialog for POST_NOTIFICATIONS (strict gate step 3).
    val postNotificationsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) notificationsDenied = true
        onRefreshEnvironment()
    }
    // Reaching Ready with essentials granted turns protection ON automatically:
    // abandoning the final screen must not leave a set-up app switched off.
    LaunchedEffect(step, uiState.permissionHealth.notificationAccessGranted,
        uiState.permissionHealth.dndAccessGranted, dialerSelected,
        uiState.permissionHealth.postNotificationsGranted,
        uiState.permissionHealth.urgentChannelEnabled,
        uiState.permissionHealth.batteryOptimizationIgnored) {
        if (step == 6 && !autoEnabled && !uiState.settings.setupCompleted &&
            uiState.permissionHealth.notificationAccessGranted &&
            uiState.permissionHealth.dndAccessGranted && dialerSelected &&
            uiState.permissionHealth.postNotificationsGranted &&
            uiState.permissionHealth.urgentChannelEnabled &&
            uiState.permissionHealth.batteryOptimizationIgnored
        ) {
            autoEnabled = true
            onCompleteSetup(true)
        }
    }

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
    var prevPostGranted by remember {
        mutableStateOf(uiState.permissionHealth.postNotificationsGranted)
    }
    LaunchedEffect(uiState.permissionHealth.postNotificationsGranted) {
        val granted = uiState.permissionHealth.postNotificationsGranted
        if (granted && !prevPostGranted && step == 3) step = 4
        prevPostGranted = granted
    }
    // Pre-tick Phone + WhatsApp (if installed) once during setup.
    LaunchedEffect(uiState.candidateDialers) {
        if (!autoTickedApps && uiState.candidateDialers.isNotEmpty() &&
            !uiState.settings.setupCompleted
        ) {
            autoTickedApps = true
            // Only Phone + WhatsApp/W4B pre-tick; other calling apps
            // (Viber, Telegram, ...) start unticked (AppSelectionPolicy).
            val preTicked = com.example.domain.AppSelectionPolicy
                .defaultPreTickedPackages(uiState.candidateDialers)
            uiState.candidateDialers
                .filter {
                    it.packageName in preTicked &&
                        it.packageName !in uiState.settings.trustedPackages
                }
                .forEach { candidate ->
                    if (candidate.isVoipCallSource) {
                        onToggleDialerSource(candidate)
                    } else {
                        onSelectDialer(candidate)
                    }
                }
        }
    }

    // Granted permissions need no screen. Step 3 (which apps count) is
    // NEVER skipped: the user always sees and confirms the ticked apps.
    // Only auto-skip moving forward, so Back never bounces the user ahead.
    var prevStep by remember { mutableIntStateOf(step) }
    LaunchedEffect(step, uiState.permissionHealth.notificationAccessGranted,
        uiState.permissionHealth.dndAccessGranted,
        uiState.permissionHealth.postNotificationsGranted,
        uiState.permissionHealth.urgentChannelEnabled, dialerSelected) {
        val movingForward = step >= prevStep
        prevStep = step
        if (movingForward) {
            when {
                step == 1 && uiState.permissionHealth.notificationAccessGranted -> step = 2
                step == 2 && uiState.permissionHealth.dndAccessGranted -> step = 3
                step == 3 && uiState.permissionHealth.postNotificationsGranted &&
                    uiState.permissionHealth.urgentChannelEnabled -> step = 4
            }
        }
    }

    BackHandler(enabled = step > 0) {
        step -= 1
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("⏰ " + stringResource(R.string.setup_title)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = BrandTealDark,
                    titleContentColor = androidx.compose.ui.graphics.Color.White,
                    navigationIconContentColor = androidx.compose.ui.graphics.Color.White
                ),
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
                        text = UiSkinLogic.emojiForSetupStep(step) + " " +
                            stringResource(R.string.setup_step_indicator, step, 6),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                LinearProgressIndicator(
                    progress = { step / 6f },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                )
                }

                when (step) {
                    0 -> {
                        // Concept Welcome: dark-teal panel, white words,
                        // numbered white tiles, orange Start.
                        Surface(
                            shape = RoundedCornerShape(28.dp),
                            color = BrandTealDark,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(20.dp)
                        ) {
                            AnimatedEmojiBadge(emoji = "🛡️", badgeSize = 88)
                            Text(
                                text = stringResource(R.string.setup_welcome_title),
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = stringResource(
                                    R.string.setup_welcome_body,
                                    uiState.settings.missedCallsRequired,
                                    uiState.settings.detectionWindowMinutes
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                textAlign = TextAlign.Center
                            )
                            HowItWorksStrip(
                                requiredCount = uiState.settings.missedCallsRequired
                            )
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color.White.copy(alpha = 0.12f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "🔒 " + stringResource(R.string.setup_privacy_line),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = Color.White,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                            OutlinedButton(
                                onClick = { showLanguagePicker = true },
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = Color.White
                                ),
                                border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.7f)),
                                modifier = Modifier.fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .testTag("setup_language_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_language_title) + ": " +
                                        (LocaleHelper.nativeNameFor(uiState.settings.appLanguageTag)
                                            ?: stringResource(R.string.settings_language_system)),
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            Button(
                                onClick = { step = 1 },
                                modifier = Modifier.fillMaxWidth()
                                    .heightIn(min = 64.dp)
                                    .testTag("setup_welcome_button")
                            ) {
                                Text(
                                    text = "🚀 " + stringResource(R.string.setup_welcome_button),
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                        }
                        }
                    }

                    1 -> {
                        val isAndroid13OrAbove = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                        SetupPermissionStep(
                            emoji = UiSkinLogic.emojiForSetupStep(1),
                            title = stringResource(R.string.setup_step1_title),
                            explanation = stringResource(R.string.setup_step1_body),
                            isGranted = uiState.permissionHealth.notificationAccessGranted,
                            grantedNote = stringResource(R.string.setup_step1_granted_note),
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
                        emoji = UiSkinLogic.emojiForSetupStep(2),
                        title = stringResource(R.string.setup_step2_title),
                        explanation = stringResource(R.string.setup_step2_body),
                        isGranted = uiState.permissionHealth.dndAccessGranted,
                        grantedNote = stringResource(R.string.setup_step2_granted_note)
                    )

                    3 -> SetupPermissionStep(
                        emoji = UiSkinLogic.emojiForSetupStep(3),
                        title = stringResource(R.string.setup_notifications_title),
                        explanation = stringResource(R.string.setup_notifications_body),
                        isGranted = uiState.permissionHealth.postNotificationsGranted &&
                            uiState.permissionHealth.urgentChannelEnabled,
                        grantedNote = stringResource(R.string.setup_notifications_granted)
                    )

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
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Phone,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary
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
                                if (uiState.candidateDialers.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.setup_step3_no_dialers),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    OutlinedButton(
                                        onClick = onRefreshEnvironment,
                                        modifier = Modifier.fillMaxWidth()
                                            .heightIn(min = 56.dp)
                                    ) {
                                        Text(stringResource(R.string.setup_step3_refresh))
                                    }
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
                                    if (!dialerSelected) {
                                        Text(
                                            text = stringResource(R.string.setup_step3_pick_one),
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }

                    5 -> {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            when (val ts = uiState.testState) {
                                is TestProtectionUiState.Running -> {
                                    Text(
                                        text = stringResource(
                                            R.string.test_countdown_format,
                                            ts.remainingSeconds
                                        ),
                                        style = MaterialTheme.typography.headlineMedium
                                    )
                                    OutlinedButton(
                                        onClick = onCancelTest,
                                        modifier = Modifier.fillMaxWidth()
                                            .heightIn(min = 64.dp)
                                    ) {
                                        Text(stringResource(R.string.test_cancel_button))
                                    }
                                }
                                else -> {
                                    Text(
                                        text = stringResource(R.string.setup_step4_title),
                                        style = MaterialTheme.typography.headlineMedium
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
                                        Text(
                                            text = stringResource(R.string.setup_step4_dnd_required_note),
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                        Button(
                                            onClick = {
                                                SystemSettingsNavigator.openDndAccessSettings(context)
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                                .heightIn(min = 64.dp)
                                        ) {
                                            Text(stringResource(R.string.setup_step2_button))
                                        }
                                    } else if (ts is TestProtectionUiState.Failed) {
                                        Text(
                                            text = ts.reason,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                        Button(
                                            onClick = onStartTest,
                                            modifier = Modifier.fillMaxWidth()
                                                .heightIn(min = 64.dp)
                                                .testTag("setup_run_test_button")
                                        ) {
                                            Text(stringResource(R.string.retry_test_button))
                                        }
                                    } else {
                                        Button(
                                            onClick = onStartTest,
                                            modifier = Modifier.fillMaxWidth()
                                                .heightIn(min = 64.dp)
                                                .testTag("setup_run_test_button")
                                        ) {
                                            Text(stringResource(R.string.setup_step4_title))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    6 -> {
                        val allEssentialsReady = uiState.permissionHealth.notificationAccessGranted &&
                            uiState.permissionHealth.dndAccessGranted &&
                            uiState.permissionHealth.postNotificationsGranted &&
                            uiState.permissionHealth.urgentChannelEnabled &&
                            dialerSelected &&
                            uiState.permissionHealth.batteryOptimizationIgnored
                        val onlyBackgroundMissing =
                            uiState.permissionHealth.notificationAccessGranted &&
                                uiState.permissionHealth.dndAccessGranted &&
                                uiState.permissionHealth.postNotificationsGranted &&
                                uiState.permissionHealth.urgentChannelEnabled &&
                                dialerSelected &&
                                !uiState.permissionHealth.batteryOptimizationIgnored
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            Icon(
                                imageVector = if (allEssentialsReady) {
                                    Icons.Filled.CheckCircle
                                } else {
                                    Icons.Filled.Warning
                                },
                                contentDescription = null,
                                tint = if (allEssentialsReady) {
                                    MaterialTheme.colorScheme.tertiary
                                } else {
                                    MaterialTheme.colorScheme.error
                                },
                                modifier = Modifier.size(64.dp)
                            )
                            Text(
                                text = stringResource(
                                    if (allEssentialsReady) R.string.setup_step5_title
                                    else R.string.setup_not_protected_yet
                                ),
                                style = MaterialTheme.typography.headlineMedium
                            )
                            if (allEssentialsReady) {
                                Text(
                                    text = stringResource(
                                        R.string.setup_step5_summary_timed,
                                        uiState.settings.missedCallsRequired,
                                        uiState.settings.detectionWindowMinutes,
                                        uiState.settings.emergencyRingDurationMinutes
                                    ),
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                Text(
                                    text = stringResource(R.string.setup_step5_all_ready),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                                Text(
                                    text = stringResource(R.string.setup_force_stop_note),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else if (onlyBackgroundMissing) {
                                // Strict gate: no Turn ON until background
                                // work is allowed — closed app must not miss.
                                // One big button only: the bottom CTA below
                                // is "Allow background" (no duplicate here).
                                Text(
                                    text = stringResource(R.string.setup_background_line),
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            } else {
                                Text(
                                    text = stringResource(R.string.setup_missing_line),
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            }
                        }
                    }

                }

                Spacer(modifier = Modifier.height(8.dp))
                if (step in 1..6) {
                    val notificationsReady =
                        uiState.permissionHealth.postNotificationsGranted &&
                            uiState.permissionHealth.urgentChannelEnabled
                    val essentialsReady = uiState.permissionHealth.notificationAccessGranted &&
                        uiState.permissionHealth.dndAccessGranted && notificationsReady &&
                        dialerSelected &&
                        uiState.permissionHealth.batteryOptimizationIgnored
                    val onlyBackgroundMissing =
                        uiState.permissionHealth.notificationAccessGranted &&
                            uiState.permissionHealth.dndAccessGranted && notificationsReady &&
                            dialerSelected &&
                            !uiState.permissionHealth.batteryOptimizationIgnored
                    Button(
                        onClick = {
                            when {
                                step == 1 && !uiState.permissionHealth.notificationAccessGranted ->
                                    SystemSettingsNavigator.openNotificationListenerSettings(context)
                                step == 2 && !uiState.permissionHealth.dndAccessGranted ->
                                    SystemSettingsNavigator.openDndAccessSettings(context)
                                step == 3 && !notificationsReady -> {
                                    // One button, direct dialog. Permanently
                                    // denied / channel off / pre-Android-13:
                                    // straight to the right settings page.
                                    val activity = context as? Activity
                                    when {
                                        !uiState.permissionHealth.urgentChannelEnabled &&
                                            uiState.permissionHealth.postNotificationsGranted ->
                                            SystemSettingsNavigator.openChannelSettings(
                                                context, "escalation_alert"
                                            )
                                        Build.VERSION.SDK_INT <
                                            Build.VERSION_CODES.TIRAMISU ->
                                            SystemSettingsNavigator
                                                .openAppNotificationSettings(context)
                                        notificationsDenied && activity != null &&
                                            !activity.shouldShowRequestPermissionRationale(
                                                Manifest.permission.POST_NOTIFICATIONS
                                            ) ->
                                            SystemSettingsNavigator
                                                .openAppNotificationSettings(context)
                                        else -> postNotificationsLauncher.launch(
                                            Manifest.permission.POST_NOTIFICATIONS
                                        )
                                    }
                                }
                                step == 4 && !dialerSelected -> Unit // tick one app first (hint shown)
                                step < 6 -> step += 1
                                essentialsReady -> onCompleteSetup(true)
                                onlyBackgroundMissing ->
                                    SystemSettingsNavigator
                                        .requestIgnoreBatteryOptimizations(context)
                                else -> step = when {
                                    !uiState.permissionHealth.notificationAccessGranted -> 1
                                    !uiState.permissionHealth.dndAccessGranted -> 2
                                    !notificationsReady -> 3
                                    else -> 4
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                            .heightIn(min = 64.dp)
                            .testTag(
                                when {
                                    step == 1 &&
                                        !uiState.permissionHealth.notificationAccessGranted ->
                                        "setup_open_notification_access"
                                    step == 2 &&
                                        !uiState.permissionHealth.dndAccessGranted ->
                                        "setup_open_dnd_access"
                                    step == 3 && !notificationsReady ->
                                        "setup_allow_notifications"
                                    step < 6 -> "setup_continue_button"
                                    onlyBackgroundMissing -> "setup_open_battery_settings"
                                    else -> "setup_enable_protection"
                                }
                            )
                    ) {
                        Text(
                            stringResource(
                                when {
                                    step == 1 && !uiState.permissionHealth.notificationAccessGranted ->
                                        R.string.setup_step1_button
                                    step == 2 && !uiState.permissionHealth.dndAccessGranted ->
                                        R.string.setup_step2_button
                                    step == 3 && !notificationsReady ->
                                        R.string.setup_notifications_button
                                    step < 6 -> R.string.setup_next_button
                                    essentialsReady -> R.string.setup_step5_enable_button
                                    onlyBackgroundMissing -> R.string.setup_step5_battery_button
                                    else -> R.string.setup_finish_missing_button
                                }
                            ),
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        TextButton(
                            onClick = { step -= 1 },
                            modifier = Modifier.heightIn(min = 56.dp)
                        ) {
                            Text(stringResource(R.string.setup_back_button))
                        }
                        if (step == 5) {
                            TextButton(
                                onClick = { step = 6 },
                                modifier = Modifier.heightIn(min = 56.dp)
                            ) {
                                Text(stringResource(R.string.setup_step4_skip))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showLanguagePicker) {
        SingleChoiceSettingDialog(
            title = stringResource(R.string.settings_language_title),
            options = LocaleHelper.SUPPORTED_LANGUAGES.map { it.tag },
            selected = LocaleHelper.sanitizeTag(uiState.settings.appLanguageTag),
            labelFor = { tag ->
                LocaleHelper.nativeNameFor(tag) ?: stringResource(R.string.settings_language_system)
            },
            onSelect = { tag ->
                LocaleHelper.saveLanguageTag(context, tag)
                onUpdateLanguageTag(tag)
                showLanguagePicker = false
                (context as? Activity)?.recreate()
            },
            onDismiss = { showLanguagePicker = false }
        )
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
// No button here: the single big bottom CTA carries the action
// ("Allow ..." when not granted, "Continue" once granted).
private fun SetupPermissionStep(
    emoji: String,
    title: String,
    explanation: String,
    isGranted: Boolean,
    grantedNote: String,
    extraContent: (@Composable () -> Unit)? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        AnimatedEmojiBadge(emoji = emoji, badgeSize = 88)
        Text(text = title, style = MaterialTheme.typography.headlineMedium)
        Text(
            text = explanation,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (isGranted) {
            StepGrantedBanner(text = grantedNote)
        } else if (extraContent != null) {
            extraContent()
        }
    }
}
