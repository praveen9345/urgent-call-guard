package com.example.ui

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.domain.TestProtectionUiState
import com.example.i18n.LocaleHelper
import com.example.model.AppSettings
import com.example.model.DialerCandidate
import com.example.model.HistoryCategory
import com.example.model.HistoryEntry
import com.example.model.HistoryFilter
import com.example.model.HistorySeverity
import com.example.model.PermissionHealth
import com.example.model.PersistedAppState
import com.example.model.ProtectionState
import com.example.model.RingerModeState
import com.example.model.WarningBanner
import com.example.model.WarningType
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class MainViewModel(
    private val container: AppContainer
) : ViewModel() {

    private val permissionHealthFlow = MutableStateFlow(PermissionHealth())
    private val ringerModeFlow = MutableStateFlow(RingerModeState.UNKNOWN)
    private val candidateDialersFlow = MutableStateFlow<List<DialerCandidate>>(emptyList())
    private val historyFilterFlow = MutableStateFlow(HistoryFilter.ALL)
    private val historySearchFlow = MutableStateFlow("")

    private var testJob: Job? = null
    private var refreshJob: Job? = null
    private var candidatesCachedAtMillis: Long = 0L
    private var lastAutoTriggeredEmergencySessionId: String? = null
    private var lastAutoTriggeredCooldownEndAt: Long? = null
    private var autoPickedDefaultDialer = false

    private val countdownTickFlow = container.preferencesRepository.stateFlow
        .flatMapLatest { state ->
            val needsTicker = state.protectionState == ProtectionState.EmergencyRinging ||
                state.protectionState == ProtectionState.Cooldown
            if (needsTicker) {
                flow {
                    while (currentCoroutineContext().isActive) {
                        emit(container.timeProvider.nowMillis())
                        delay(1000L)
                    }
                }
            } else {
                flowOf(container.timeProvider.nowMillis())
            }
        }

    private data class CoreSnapshot(
        val settings: AppSettings,
        val appState: PersistedAppState,
        val health: PermissionHealth,
        val ringerMode: RingerModeState,
        val candidates: List<DialerCandidate>
    )

    private val coreFlow = combine(
        container.preferencesRepository.settingsFlow,
        container.preferencesRepository.stateFlow,
        permissionHealthFlow,
        ringerModeFlow,
        candidateDialersFlow
    ) { settings, appState, health, ringerMode, candidates ->
        CoreSnapshot(settings, appState, health, ringerMode, candidates)
    }

    private data class HistoryQueryState(
        val entries: List<HistoryEntry>,
        val filtered: List<HistoryEntry>,
        val filter: HistoryFilter,
        val search: String
    )

    // Filtering here (not in uiState combine) so the 1s countdown tick
    // during emergency/cooldown does not re-filter the whole history.
    private val historyQueryFlow = combine(
        container.historyRepository.entriesFlow,
        historyFilterFlow,
        historySearchFlow
    ) { entries, filter, search ->
        val query = search.trim().lowercase()
        val filtered = entries.filter { entry ->
            filter.matches(entry) && (
                query.isEmpty() ||
                    entry.message.lowercase().contains(query) ||
                    entry.eventType.lowercase().contains(query) ||
                    entry.reason?.lowercase()?.contains(query) == true ||
                    entry.sourcePackage?.lowercase()?.contains(query) == true ||
                    entry.result.lowercase().contains(query)
                )
        }
        HistoryQueryState(entries, filtered, filter, search)
    }

    val uiState: StateFlow<MainUiState> = combine(
        coreFlow,
        historyQueryFlow,
        container.testProtectionRunner.state,
        countdownTickFlow
    ) { core, historyQuery, testState, nowMillis ->
        val warnings = buildWarnings(core.settings, core.appState, core.health)

        val remainingEmergency = if (core.appState.protectionState == ProtectionState.EmergencyRinging) {
            core.appState.emergencySession?.plannedEndAtMillis?.let { endAt ->
                val rem = (endAt - nowMillis).coerceAtLeast(0L)
                if (rem == 0L && lastAutoTriggeredEmergencySessionId != core.appState.emergencySession!!.sessionId) {
                    lastAutoTriggeredEmergencySessionId = core.appState.emergencySession!!.sessionId
                    viewModelScope.launch {
                        container.escalationEngine.onEmergencyTimerExpired(core.appState.emergencySession!!.sessionId)
                    }
                }
                rem
            }
        } else null

        val remainingCooldown = if (core.appState.protectionState == ProtectionState.Cooldown) {
            core.appState.cooldownEndAtMillis?.let { endAt ->
                val rem = (endAt - nowMillis).coerceAtLeast(0L)
                if (rem == 0L && lastAutoTriggeredCooldownEndAt != endAt) {
                    lastAutoTriggeredCooldownEndAt = endAt
                    viewModelScope.launch {
                        container.escalationEngine.onCooldownTimerExpired()
                    }
                }
                rem
            }
        } else null

        val filtered = historyQuery.filtered

        MainUiState(
            isLoaded = true,
            settings = core.settings,
            appState = core.appState,
            permissionHealth = core.health,
            currentRingerMode = core.ringerMode,
            candidateDialers = core.candidates,
            warnings = warnings,
            historyEntries = historyQuery.entries,
            filteredHistoryEntries = filtered,
            historyFilter = historyQuery.filter,
            historySearchQuery = historyQuery.search,
            testState = testState,
            remainingEmergencyMillis = remainingEmergency,
            remainingCooldownMillis = remainingCooldown
        )
    }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = MainUiState()
        )

    private val ringerAndPolicyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            ringerModeFlow.value = container.ringerController.getCurrentRingerMode()
            refreshEnvironmentState()
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
        }
        runCatching {
            ContextCompat.registerReceiver(
                container.appContext,
                ringerAndPolicyReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
        }

        viewModelScope.launch {
            container.environmentChangedFlow.collect {
                refreshEnvironmentState()
            }
        }

        viewModelScope.launch {
            container.preferencesRepository.stateFlow.collect {
                ringerModeFlow.value = container.ringerController.getCurrentRingerMode()
            }
        }

        refreshEnvironmentState()
    }

    override fun onCleared() {
        super.onCleared()
        runCatching {
            container.appContext.unregisterReceiver(ringerAndPolicyReceiver)
        }
    }

    fun refreshEnvironmentState() {
        // PERF: this fires on every processed notification and every
        // ringer/DND change. Debounce bursts and keep PackageManager
        // IPC (candidate scan = ~30 binder calls) off the main thread;
        // candidate list is cached for a minute.
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            delay(com.example.domain.PerfPolicy.REFRESH_DEBOUNCE_MILLIS)
            val state = container.preferencesRepository.getState()
            val now = container.timeProvider.nowMillis()
            val candidates = if (com.example.domain.PerfPolicy.candidateCacheFresh(
                    candidateDialersFlow.value.size, candidatesCachedAtMillis, now
                )
            ) {
                candidateDialersFlow.value
            } else {
                candidatesCachedAtMillis = now
                withContext(Dispatchers.IO) {
                    container.dialerDetector.findCandidateDialers(state.observedCandidatePackages)
                }
            }
            candidateDialersFlow.value = candidates

            var currentSettings = container.preferencesRepository.getSettings()
            if (!autoPickedDefaultDialer && !currentSettings.setupCompleted && currentSettings.trustedPackages.isEmpty()) {
                autoPickedDefaultDialer = true
                val defaultPhone = candidates.firstOrNull {
                    it.isSuggestedDefault &&
                        !it.isVoipCallSource &&
                        it.packageName != com.example.notification.AndroidDialerCandidateDetector.TELECOM_FRAMEWORK_PACKAGE
                }
                if (defaultPhone != null) {
                    container.escalationEngine.selectDialer(
                        packageName = defaultPhone.packageName,
                        label = defaultPhone.label,
                        fromSetup = true
                    )
                    currentSettings = container.preferencesRepository.getSettings()
                }
            }

            val health = withContext(Dispatchers.IO) {
                container.escalationEngine.refreshPermissionAndDialerHealth()
            }
            permissionHealthFlow.value = health
            ringerModeFlow.value = container.ringerController.getCurrentRingerMode()

            val systemTag = LocaleHelper.readSystemLocaleManagerTag(container.appContext)
            if (systemTag != null && systemTag != currentSettings.appLanguageTag) {
                container.escalationEngine.updateSettings(
                    appLanguageTag = systemTag,
                    updateAppLanguage = true
                )
            }
        }
    }

    fun setMonitoringEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.escalationEngine.setMonitoringEnabled(enabled)
            refreshEnvironmentState()
        }
    }

    fun resetProgress() {
        viewModelScope.launch {
            container.escalationEngine.resetProgress()
        }
    }

    fun endEmergencyMode() {
        viewModelScope.launch {
            container.escalationEngine.endEmergencyModeManually()
            refreshEnvironmentState()
        }
    }

    fun endCooldownEarly() {
        viewModelScope.launch {
            container.escalationEngine.endCooldownEarly()
            refreshEnvironmentState()
        }
    }

    fun selectDialer(candidate: DialerCandidate, fromSetup: Boolean = false) {
        viewModelScope.launch {
            container.escalationEngine.selectDialer(
                packageName = candidate.packageName,
                label = candidate.label,
                fromSetup = fromSetup
            )
            refreshEnvironmentState()
        }
    }

    fun toggleDialerSource(candidate: DialerCandidate, fromSetup: Boolean = false) {
        viewModelScope.launch {
            container.escalationEngine.toggleDialerSource(
                packageName = candidate.packageName,
                label = candidate.label,
                fromSetup = fromSetup
            )
            refreshEnvironmentState()
        }
    }

    fun completeSetup(enableMonitoring: Boolean) {
        viewModelScope.launch {
            container.escalationEngine.completeSetup(enableMonitoring)
            refreshEnvironmentState()
        }
    }

    fun updateSettings(
        missedCallsRequired: Int? = null,
        detectionWindowMinutes: Int? = null,
        emergencyRingDurationMinutes: Int? = null,
        cooldownMinutes: Int? = null,
        restorePreviousMode: Boolean? = null,
        historyRetentionDays: Int? = null,
        updateHistoryRetention: Boolean = false,
        appLanguageTag: String? = null,
        updateAppLanguage: Boolean = false,
        escalationAlertEnabled: Boolean? = null,
        escalationGentleMode: Boolean? = null,
        healthAlertsEnabled: Boolean? = null
    ) {
        viewModelScope.launch {
            if (updateAppLanguage) {
                LocaleHelper.saveLanguageTag(container.appContext, appLanguageTag)
                container.emergencyNotifier.ensureChannels()
            }
            container.escalationEngine.updateSettings(
                missedCallsRequired = missedCallsRequired,
                detectionWindowMinutes = detectionWindowMinutes,
                emergencyRingDurationMinutes = emergencyRingDurationMinutes,
                cooldownMinutes = cooldownMinutes,
                restorePreviousMode = restorePreviousMode,
                historyRetentionDays = historyRetentionDays,
                updateHistoryRetention = updateHistoryRetention,
                appLanguageTag = appLanguageTag,
                updateAppLanguage = updateAppLanguage,
                escalationAlertEnabled = escalationAlertEnabled,
                escalationGentleMode = escalationGentleMode,
                healthAlertsEnabled = healthAlertsEnabled
            )
            if (updateHistoryRetention) {
                container.historyRepository.pruneExpiredEntries(
                    retentionDays = historyRetentionDays,
                    nowMillis = container.timeProvider.nowMillis()
                )
            }
        }
    }

    fun startTestProtection() {
        if (testJob?.isActive == true) return
        testJob = viewModelScope.launch(Dispatchers.IO) {
            container.testProtectionRunner.runTest()
            refreshEnvironmentState()
        }
    }

    fun cancelTestProtection() {
        testJob?.cancel()
        viewModelScope.launch {
            container.testProtectionRunner.cancelAndRestore()
            refreshEnvironmentState()
        }
    }

    fun resetTestResult() {
        container.testProtectionRunner.resetResult()
    }

    fun dismissTestWarning() {
        viewModelScope.launch {
            container.escalationEngine.clearTestFailureWarning()
        }
    }

    fun dismissRingerError() {
        viewModelScope.launch {
            container.escalationEngine.clearErrorState()
            refreshEnvironmentState()
        }
    }

    fun setHistoryFilter(filter: HistoryFilter) {
        historyFilterFlow.value = filter
    }

    fun setHistorySearchQuery(query: String) {
        historySearchFlow.value = query
    }

    fun clearHistory() {
        viewModelScope.launch {
            container.historyRepository.clearAllAndLog(container.timeProvider.nowMillis())
        }
    }

    suspend fun generateExportPayload(isJson: Boolean): String {
        val entries = container.historyRepository.getAllOnce().getOrDefault(emptyList())
        return if (isJson) {
            container.historyRepository.formatAsJson(entries)
        } else {
            container.historyRepository.formatAsCsv(entries)
        }
    }

    fun logExportOutcome(format: String, success: Boolean, errorReason: String? = null) {
        viewModelScope.launch {
            container.historyRepository.record(
                HistoryEntry(
                    timestampMillis = container.timeProvider.nowMillis(),
                    category = if (success) HistoryCategory.USER_ACTION else HistoryCategory.ERROR,
                    eventType = if (success) "HISTORY_EXPORTED" else "HISTORY_EXPORT_FAILED",
                    message = if (success) "History exported as $format" else "History export ($format) failed",
                    result = if (success) "Exported" else "Failed",
                    reason = errorReason,
                    severity = if (success) HistorySeverity.INFO else HistorySeverity.ERROR
                )
            )
        }
    }

    private fun buildWarnings(
        settings: AppSettings,
        appState: PersistedAppState,
        health: PermissionHealth
    ): List<WarningBanner> = buildList {
        if (!health.notificationAccessGranted) {
            add(WarningBanner(WarningType.NOTIFICATION_ACCESS_MISSING))
        }
        if (!health.dndAccessGranted) {
            add(WarningBanner(WarningType.DND_ACCESS_MISSING))
        }
        // Notifications off cannot warn by notification: in-app banner.
        if (!health.postNotificationsGranted) {
            add(WarningBanner(WarningType.NOTIFICATIONS_OFF))
        } else if (!health.urgentChannelEnabled) {
            add(WarningBanner(WarningType.URGENT_CHANNEL_OFF))
        }
        if (health.postNotificationsGranted && !health.statusChannelEnabled) {
            add(WarningBanner(WarningType.STATUS_CHANNEL_OFF))
        }
        if (settings.trustedPackages.isEmpty()) {
            add(WarningBanner(WarningType.CALL_SOURCE_MISSING))
        } else if (!health.selectedDialerInstalled) {
            add(
                WarningBanner(
                    WarningType.CALL_SOURCE_UNAVAILABLE,
                    health.unavailableTrustedPackages.firstOrNull() ?: settings.selectedDialerPackage
                )
            )
        }
        if (!appState.lastTestFailedReason.isNullOrBlank()) {
            add(WarningBanner(WarningType.TEST_FAILED, appState.lastTestFailedReason!!))
        }
        if (appState.protectionState == ProtectionState.Error && !appState.lastErrorMessage.isNullOrBlank()) {
            add(WarningBanner(WarningType.RINGER_CONTROL_FAILED, appState.lastErrorMessage!!))
        }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(container) as T
        }
    }
}
