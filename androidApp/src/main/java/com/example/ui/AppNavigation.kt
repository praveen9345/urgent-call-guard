package com.example.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.AppContainer

object AppRoutes {
    const val ROUTE_MAIN = "main"
    const val ROUTE_SETUP = "setup"
    const val ROUTE_HISTORY = "history"
    const val ROUTE_SETTINGS = "settings"
    const val ROUTE_TEST = "test"
}

@Composable
fun UrgentCallGuardAppNav(
    container: AppContainer
) {
    val navController = rememberNavController()
    val viewModel: MainViewModel = viewModel(factory = MainViewModel.Factory(container))
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START || event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshEnvironmentState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // First run: go straight to setup (once), never land on dashboard switch.
    var firstRunRouted by remember { mutableStateOf(false) }
    LaunchedEffect(uiState.isLoaded, uiState.settings.setupCompleted) {
        if (!firstRunRouted && uiState.isLoaded && !uiState.settings.setupCompleted) {
            firstRunRouted = true
            navController.navigate("${AppRoutes.ROUTE_SETUP}?step=0") {
                popUpTo(AppRoutes.ROUTE_MAIN) { inclusive = false }
                launchSingleTop = true
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = AppRoutes.ROUTE_MAIN
    ) {
        composable(AppRoutes.ROUTE_MAIN) {
            MainScreen(
                uiState = uiState,
                onToggleProtection = { viewModel.setMonitoringEnabled(it) },
                onResetProgress = { viewModel.resetProgress() },
                onEndEmergencyMode = { viewModel.endEmergencyMode() },
                onEndCooldownEarly = { viewModel.endCooldownEarly() },
                onSelectDialer = { viewModel.selectDialer(it, fromSetup = false) },
                onToggleDialerSource = { viewModel.toggleDialerSource(it, fromSetup = false) },
                onRefreshDialers = { viewModel.refreshEnvironmentState() },
                loadDialerIcon = { container.dialerDetector.loadAppIcon(it) },
                onDismissTestWarning = { viewModel.dismissTestWarning() },
                onDismissRingerError = { viewModel.dismissRingerError() },
                onOpenSetup = { navController.navigate("${AppRoutes.ROUTE_SETUP}?step=-1") },
                onOpenSetupStep = { step -> navController.navigate("${AppRoutes.ROUTE_SETUP}?step=$step") },
                onOpenHistory = { navController.navigate(AppRoutes.ROUTE_HISTORY) },
                onOpenSettings = { navController.navigate(AppRoutes.ROUTE_SETTINGS) },
                onOpenTestProtection = { navController.navigate(AppRoutes.ROUTE_TEST) }
            )
        }

        composable(
            route = "${AppRoutes.ROUTE_SETUP}?step={step}",
            arguments = listOf(
                navArgument("step") {
                    type = NavType.IntType
                    defaultValue = -1
                }
            )
        ) { backStackEntry ->
            val requestedStep = backStackEntry.arguments?.getInt("step")?.takeIf { it in 0..5 }
            SetupScreen(
                uiState = uiState,
                loadDialerIcon = { container.dialerDetector.loadAppIcon(it) },
                onSelectDialer = { viewModel.selectDialer(it, fromSetup = true) },
                onToggleDialerSource = { viewModel.toggleDialerSource(it, fromSetup = true) },
                onRefreshEnvironment = { viewModel.refreshEnvironmentState() },
                onOpenTestProtection = { navController.navigate(AppRoutes.ROUTE_TEST) },
                onStartTest = { viewModel.startTestProtection() },
                onCancelTest = { viewModel.cancelTestProtection() },
                onCompleteSetup = { enable ->
                    viewModel.completeSetup(enable)
                    navController.popBackStack(AppRoutes.ROUTE_MAIN, inclusive = false)
                },
                onUpdateLanguageTag = {
                    viewModel.updateSettings(appLanguageTag = it, updateAppLanguage = true)
                },
                onBack = { navController.popBackStack() },
                initialStep = requestedStep
            )
        }

        composable(AppRoutes.ROUTE_HISTORY) {
            HistoryScreen(
                uiState = uiState,
                onFilterSelected = { viewModel.setHistoryFilter(it) },
                onSearchQueryChange = { viewModel.setHistorySearchQuery(it) },
                onClearHistory = { viewModel.clearHistory() },
                generateExportPayload = { isJson -> viewModel.generateExportPayload(isJson) },
                onLogExportOutcome = { format, success, error ->
                    viewModel.logExportOutcome(format, success, error)
                },
                onBack = { navController.popBackStack() }
            )
        }

        composable(AppRoutes.ROUTE_SETTINGS) {
            SettingsScreen(
                uiState = uiState,
                onUpdateMissedCalls = { viewModel.updateSettings(missedCallsRequired = it) },
                onUpdateWindowMinutes = { viewModel.updateSettings(detectionWindowMinutes = it) },
                onUpdateDurationMinutes = { viewModel.updateSettings(emergencyRingDurationMinutes = it) },
                onUpdateCooldownMinutes = { viewModel.updateSettings(cooldownMinutes = it) },
                onUpdateRestorePreviousMode = { viewModel.updateSettings(restorePreviousMode = it) },
                onUpdateHistoryRetention = {
                    viewModel.updateSettings(historyRetentionDays = it, updateHistoryRetention = true)
                },
                onUpdateLanguageTag = {
                    viewModel.updateSettings(appLanguageTag = it, updateAppLanguage = true)
                },
                onUpdateEscalationAlert = {
                    viewModel.updateSettings(escalationAlertEnabled = it)
                },
                onUpdateGentleMode = {
                    viewModel.updateSettings(escalationGentleMode = it)
                },
                onUpdateHealthAlerts = {
                    viewModel.updateSettings(healthAlertsEnabled = it)
                },
                onSelectDialer = { viewModel.selectDialer(it, fromSetup = false) },
                onToggleDialerSource = { viewModel.toggleDialerSource(it, fromSetup = false) },
                onRefreshDialers = { viewModel.refreshEnvironmentState() },
                loadDialerIcon = { container.dialerDetector.loadAppIcon(it) },
                onOpenTestProtection = { navController.navigate(AppRoutes.ROUTE_TEST) },
                onOpenSetup = { navController.navigate("${AppRoutes.ROUTE_SETUP}?step=1") },
                onBack = { navController.popBackStack() }
            )
        }

        composable(AppRoutes.ROUTE_TEST) {
            TestProtectionScreen(
                testState = uiState.testState,
                dndAccessGranted = uiState.permissionHealth.dndAccessGranted,
                onStartTest = { viewModel.startTestProtection() },
                onCancelTest = { viewModel.cancelTestProtection() },
                onResetResult = { viewModel.resetTestResult() },
                onBack = { navController.popBackStack() }
            )
        }
    }
}
