package com.example.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.example.i18n.LocaleHelper
import com.example.model.AppSettings
import com.example.model.EmergencySession
import com.example.model.InterruptionFilterState
import com.example.model.MissedCallEvent
import com.example.model.PersistedAppState
import com.example.model.ProcessedNotificationRecord
import com.example.model.ProtectionState
import com.example.model.RingerModeState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

interface SettingsRepository {
    val settingsFlow: Flow<AppSettings>
    suspend fun getSettings(): AppSettings
    suspend fun updateSettings(transform: (AppSettings) -> AppSettings): Result<AppSettings>
}

interface ActiveEventRepository {
    suspend fun getActiveEvents(): List<MissedCallEvent>
    suspend fun saveActiveEvents(events: List<MissedCallEvent>): Result<Unit>
    suspend fun getProcessedNotifications(): List<ProcessedNotificationRecord>
    suspend fun saveProcessedNotifications(records: List<ProcessedNotificationRecord>): Result<Unit>
}

interface AppStateRepository {
    val stateFlow: Flow<PersistedAppState>
    suspend fun getState(): PersistedAppState
    suspend fun updateState(transform: (PersistedAppState) -> PersistedAppState): Result<PersistedAppState>
}

class DataStorePreferencesRepository(
    private val dataStore: DataStore<Preferences>
) : SettingsRepository, AppStateRepository, ActiveEventRepository {

    private object Keys {
        val MISSED_CALLS_REQUIRED = intPreferencesKey("missed_calls_required")
        val DETECTION_WINDOW_MINUTES = intPreferencesKey("detection_window_minutes")
        val EMERGENCY_DURATION_MINUTES = intPreferencesKey("emergency_duration_minutes")
        val COOLDOWN_MINUTES = intPreferencesKey("cooldown_minutes")
        val RESTORE_PREVIOUS_MODE = booleanPreferencesKey("restore_previous_mode")
        val SELECTED_DIALER_PACKAGE = stringPreferencesKey("selected_dialer_package")
        val SELECTED_DIALER_LABEL = stringPreferencesKey("selected_dialer_label")
        val ADDITIONAL_TRUSTED_PACKAGES = stringSetPreferencesKey("additional_trusted_packages")
        val ADDITIONAL_TRUSTED_LABELS = stringPreferencesKey("additional_trusted_labels")
        val HISTORY_RETENTION_DAYS = intPreferencesKey("history_retention_days")
        val SETUP_COMPLETED = booleanPreferencesKey("setup_completed")
        val APP_LANGUAGE_TAG = stringPreferencesKey("app_language_tag")
        val ESCALATION_ALERT_ENABLED = booleanPreferencesKey("escalation_alert_enabled")
        val ESCALATION_GENTLE_MODE = booleanPreferencesKey("escalation_gentle_mode")
        val HEALTH_ALERTS_ENABLED = booleanPreferencesKey("health_alerts_enabled")

        val MONITORING_ENABLED = booleanPreferencesKey("monitoring_enabled")
        val PROTECTION_STATE = stringPreferencesKey("protection_state")
        val ACTIVE_EVENTS_RAW = stringPreferencesKey("active_events_raw")
        val PROCESSED_NOTIFS_RAW = stringPreferencesKey("processed_notifs_raw")

        val EMERGENCY_SESSION_ID = stringPreferencesKey("emergency_session_id")
        val EMERGENCY_PREV_MODE = stringPreferencesKey("emergency_prev_mode")
        val EMERGENCY_STARTED_AT = longPreferencesKey("emergency_started_at")
        val EMERGENCY_PLANNED_END_AT = longPreferencesKey("emergency_planned_end_at")
        val EMERGENCY_APP_CHANGED_MODE = booleanPreferencesKey("emergency_app_changed_mode")
        val EMERGENCY_PREV_FILTER = stringPreferencesKey("emergency_prev_interruption_filter")
        val EMERGENCY_APPLIED_FILTER = stringPreferencesKey("emergency_applied_interruption_filter")
        val EMERGENCY_ALERT_DISMISSED = booleanPreferencesKey("emergency_alert_dismissed")
        val EMERGENCY_PREV_RING_VOL = intPreferencesKey("emergency_prev_ring_volume")
        val EMERGENCY_APPLIED_RING_VOL = intPreferencesKey("emergency_applied_ring_volume")
        val EMERGENCY_PREV_ALARM_VOL = intPreferencesKey("emergency_prev_alarm_volume")
        val EMERGENCY_APPLIED_ALARM_VOL = intPreferencesKey("emergency_applied_alarm_volume")

        val COOLDOWN_END_AT = longPreferencesKey("cooldown_end_at")
        val LAST_ERROR_MESSAGE = stringPreferencesKey("last_error_message")
        val LAST_TEST_FAILED_REASON = stringPreferencesKey("last_test_failed_reason")
        val OBSERVED_CANDIDATES = stringSetPreferencesKey("observed_candidates")
        val LAST_LOGGED_MISSING_HEALTH = stringPreferencesKey("last_logged_missing_health")
        val LAST_LOGGED_COOLDOWN_BLOCKED_AT = longPreferencesKey("last_logged_cooldown_blocked_at")
        val LAST_LOGGED_EXPIRED_CLEANUP_AT = longPreferencesKey("last_logged_expired_cleanup_at")
        val EXPECTED_FILTER_AFTER_RESTORE = stringPreferencesKey("expected_filter_after_restore")
        val LAST_RESTORE_DIAGNOSTIC = stringPreferencesKey("last_restore_diagnostic")
    }

    private val safePreferencesFlow: Flow<Preferences> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }

    override val settingsFlow: Flow<AppSettings> = safePreferencesFlow.map { prefs ->
        decodeSettings(prefs)
    }

    override val stateFlow: Flow<PersistedAppState> = safePreferencesFlow.map { prefs ->
        decodeState(prefs)
    }

    override suspend fun getSettings(): AppSettings = settingsFlow.first()

    override suspend fun updateSettings(
        transform: (AppSettings) -> AppSettings
    ): Result<AppSettings> = runCatching {
        var updated = AppSettings()
        dataStore.edit { prefs ->
            val current = decodeSettings(prefs)
            updated = sanitizeSettings(transform(current))
            prefs[Keys.MISSED_CALLS_REQUIRED] = updated.missedCallsRequired
            prefs[Keys.DETECTION_WINDOW_MINUTES] = updated.detectionWindowMinutes
            prefs[Keys.EMERGENCY_DURATION_MINUTES] = updated.emergencyRingDurationMinutes
            prefs[Keys.COOLDOWN_MINUTES] = updated.cooldownMinutes
            prefs[Keys.RESTORE_PREVIOUS_MODE] = updated.restorePreviousMode
            if (updated.selectedDialerPackage != null) {
                prefs[Keys.SELECTED_DIALER_PACKAGE] = updated.selectedDialerPackage!!
            } else {
                prefs.remove(Keys.SELECTED_DIALER_PACKAGE)
            }
            if (updated.selectedDialerLabel != null) {
                prefs[Keys.SELECTED_DIALER_LABEL] = updated.selectedDialerLabel!!
            } else {
                prefs.remove(Keys.SELECTED_DIALER_LABEL)
            }
            if (updated.additionalTrustedPackages.isNotEmpty()) {
                prefs[Keys.ADDITIONAL_TRUSTED_PACKAGES] = updated.additionalTrustedPackages
            } else {
                prefs.remove(Keys.ADDITIONAL_TRUSTED_PACKAGES)
            }
            if (updated.additionalTrustedLabels.isNotEmpty()) {
                prefs[Keys.ADDITIONAL_TRUSTED_LABELS] = encodeLabelMap(updated.additionalTrustedLabels)
            } else {
                prefs.remove(Keys.ADDITIONAL_TRUSTED_LABELS)
            }
            prefs[Keys.HISTORY_RETENTION_DAYS] = updated.historyRetentionDays ?: -1
            prefs[Keys.SETUP_COMPLETED] = updated.setupCompleted
            prefs[Keys.ESCALATION_ALERT_ENABLED] = updated.escalationAlertEnabled
            prefs[Keys.ESCALATION_GENTLE_MODE] = updated.escalationGentleMode
            prefs[Keys.HEALTH_ALERTS_ENABLED] = updated.healthAlertsEnabled
            if (updated.appLanguageTag != null) {
                prefs[Keys.APP_LANGUAGE_TAG] = updated.appLanguageTag!!
            } else {
                prefs.remove(Keys.APP_LANGUAGE_TAG)
            }
        }
        updated
    }

    override suspend fun getState(): PersistedAppState = stateFlow.first()

    override suspend fun updateState(
        transform: (PersistedAppState) -> PersistedAppState
    ): Result<PersistedAppState> = runCatching {
        var updated = PersistedAppState()
        dataStore.edit { prefs ->
            val current = decodeState(prefs)
            updated = transform(current)
            writeStateToPrefs(prefs, updated)
        }
        updated
    }

    override suspend fun getActiveEvents(): List<MissedCallEvent> = getState().activeEvents

    override suspend fun saveActiveEvents(events: List<MissedCallEvent>): Result<Unit> =
        updateState { it.copy(activeEvents = events) }.map { }

    override suspend fun getProcessedNotifications(): List<ProcessedNotificationRecord> =
        getState().processedNotifications

    override suspend fun saveProcessedNotifications(
        records: List<ProcessedNotificationRecord>
    ): Result<Unit> = updateState { it.copy(processedNotifications = records) }.map { }

    private fun decodeSettings(prefs: Preferences): AppSettings {
        val rawRetention = prefs[Keys.HISTORY_RETENTION_DAYS]
        val retentionDays = when {
            rawRetention == null -> AppSettings.DEFAULT_HISTORY_RETENTION_DAYS
            rawRetention < 0 -> null
            rawRetention in listOf(30, 90, 365) -> rawRetention
            else -> AppSettings.DEFAULT_HISTORY_RETENTION_DAYS
        }
        return sanitizeSettings(
            AppSettings(
                missedCallsRequired = prefs[Keys.MISSED_CALLS_REQUIRED]
                    ?: AppSettings.DEFAULT_MISSED_CALLS_REQUIRED,
                detectionWindowMinutes = prefs[Keys.DETECTION_WINDOW_MINUTES]
                    ?: AppSettings.DEFAULT_DETECTION_WINDOW_MINUTES,
                emergencyRingDurationMinutes = prefs[Keys.EMERGENCY_DURATION_MINUTES]
                    ?: AppSettings.DEFAULT_EMERGENCY_DURATION_MINUTES,
                cooldownMinutes = prefs[Keys.COOLDOWN_MINUTES]
                    ?: AppSettings.DEFAULT_COOLDOWN_MINUTES,
                restorePreviousMode = prefs[Keys.RESTORE_PREVIOUS_MODE] ?: true,
                selectedDialerPackage = prefs[Keys.SELECTED_DIALER_PACKAGE]?.takeIf { it.isNotBlank() },
                selectedDialerLabel = prefs[Keys.SELECTED_DIALER_LABEL]?.takeIf { it.isNotBlank() },
                additionalTrustedPackages = prefs[Keys.ADDITIONAL_TRUSTED_PACKAGES]
                    ?.filter { it.isNotBlank() }?.toSet() ?: emptySet(),
                additionalTrustedLabels = decodeLabelMap(prefs[Keys.ADDITIONAL_TRUSTED_LABELS]),
                historyRetentionDays = retentionDays,
                setupCompleted = prefs[Keys.SETUP_COMPLETED] ?: false,
                escalationAlertEnabled = prefs[Keys.ESCALATION_ALERT_ENABLED] ?: true,
                escalationGentleMode = prefs[Keys.ESCALATION_GENTLE_MODE] ?: false,
                healthAlertsEnabled = prefs[Keys.HEALTH_ALERTS_ENABLED] ?: true,
                appLanguageTag = LocaleHelper.sanitizeTag(prefs[Keys.APP_LANGUAGE_TAG])
            )
        )
    }

    private fun sanitizeSettings(settings: AppSettings): AppSettings {
        val count = if (settings.missedCallsRequired in AppSettings.ALLOWED_MISSED_CALL_COUNTS) {
            settings.missedCallsRequired
        } else AppSettings.DEFAULT_MISSED_CALLS_REQUIRED

        val window = if (settings.detectionWindowMinutes in AppSettings.ALLOWED_WINDOW_MINUTES) {
            settings.detectionWindowMinutes
        } else AppSettings.DEFAULT_DETECTION_WINDOW_MINUTES

        val duration = if (settings.emergencyRingDurationMinutes in AppSettings.ALLOWED_EMERGENCY_DURATIONS_MINUTES) {
            settings.emergencyRingDurationMinutes
        } else AppSettings.DEFAULT_EMERGENCY_DURATION_MINUTES

        val cooldown = if (settings.cooldownMinutes in AppSettings.ALLOWED_COOLDOWN_MINUTES) {
            settings.cooldownMinutes
        } else AppSettings.DEFAULT_COOLDOWN_MINUTES

        val retention = if (settings.historyRetentionDays in AppSettings.ALLOWED_RETENTION_DAYS) {
            settings.historyRetentionDays
        } else AppSettings.DEFAULT_HISTORY_RETENTION_DAYS

        return settings.copy(
            missedCallsRequired = count,
            detectionWindowMinutes = window,
            emergencyRingDurationMinutes = duration,
            cooldownMinutes = cooldown,
            historyRetentionDays = retention,
            appLanguageTag = LocaleHelper.sanitizeTag(settings.appLanguageTag)
        )
    }

    private fun decodeState(prefs: Preferences): PersistedAppState {
        val sessionId = prefs[Keys.EMERGENCY_SESSION_ID]
        val prevMode = RingerModeState.fromNameOrNull(prefs[Keys.EMERGENCY_PREV_MODE])
        val startedAt = prefs[Keys.EMERGENCY_STARTED_AT]
        val plannedEndAt = prefs[Keys.EMERGENCY_PLANNED_END_AT]
        val appChanged = prefs[Keys.EMERGENCY_APP_CHANGED_MODE] ?: false

        val session = if (!sessionId.isNullOrBlank() && prevMode != null && startedAt != null && startedAt > 0L) {
            EmergencySession(
                sessionId = sessionId,
                previousRingerMode = prevMode,
                startedAtMillis = startedAt,
                plannedEndAtMillis = plannedEndAt?.takeIf { it > 0L },
                appChangedModeSuccessfully = appChanged,
                previousInterruptionFilter = InterruptionFilterState.fromNameOrNull(
                    prefs[Keys.EMERGENCY_PREV_FILTER]
                ) ?: InterruptionFilterState.UNKNOWN,
                appliedInterruptionFilter = InterruptionFilterState.fromNameOrNull(
                    prefs[Keys.EMERGENCY_APPLIED_FILTER]
                ) ?: InterruptionFilterState.UNKNOWN,
                alertDismissed = prefs[Keys.EMERGENCY_ALERT_DISMISSED] ?: false,
                previousRingVolume = prefs[Keys.EMERGENCY_PREV_RING_VOL] ?: -1,
                appliedRingVolume = prefs[Keys.EMERGENCY_APPLIED_RING_VOL] ?: -1,
                previousAlarmVolume = prefs[Keys.EMERGENCY_PREV_ALARM_VOL] ?: -1,
                appliedAlarmVolume = prefs[Keys.EMERGENCY_APPLIED_ALARM_VOL] ?: -1
            )
        } else null

        return PersistedAppState(
            monitoringEnabled = prefs[Keys.MONITORING_ENABLED] ?: false,
            protectionState = ProtectionState.fromNameOrDefault(prefs[Keys.PROTECTION_STATE]),
            activeEvents = decodeActiveEvents(prefs[Keys.ACTIVE_EVENTS_RAW]),
            processedNotifications = decodeProcessed(prefs[Keys.PROCESSED_NOTIFS_RAW]),
            emergencySession = session,
            cooldownEndAtMillis = prefs[Keys.COOLDOWN_END_AT]?.takeIf { it > 0L },
            lastErrorMessage = prefs[Keys.LAST_ERROR_MESSAGE],
            lastTestFailedReason = prefs[Keys.LAST_TEST_FAILED_REASON],
            observedCandidatePackages = prefs[Keys.OBSERVED_CANDIDATES] ?: emptySet(),
            lastLoggedMissingHealthSignature = prefs[Keys.LAST_LOGGED_MISSING_HEALTH],
            lastLoggedCooldownBlockedAtMillis = prefs[Keys.LAST_LOGGED_COOLDOWN_BLOCKED_AT],
            lastLoggedExpiredCleanupAtMillis = prefs[Keys.LAST_LOGGED_EXPIRED_CLEANUP_AT],
            expectedInterruptionFilterAfterRestore =
                InterruptionFilterState.fromNameOrNull(prefs[Keys.EXPECTED_FILTER_AFTER_RESTORE])
                    ?: InterruptionFilterState.UNKNOWN,
            lastRestoreDiagnostic = prefs[Keys.LAST_RESTORE_DIAGNOSTIC]
        )
    }

    private fun writeStateToPrefs(
        prefs: androidx.datastore.preferences.core.MutablePreferences,
        state: PersistedAppState
    ) {
        prefs[Keys.MONITORING_ENABLED] = state.monitoringEnabled
        prefs[Keys.PROTECTION_STATE] = state.protectionState.name
        prefs[Keys.ACTIVE_EVENTS_RAW] = encodeActiveEvents(state.activeEvents)
        prefs[Keys.PROCESSED_NOTIFS_RAW] = encodeProcessed(state.processedNotifications)

        val session = state.emergencySession
        if (session != null) {
            prefs[Keys.EMERGENCY_SESSION_ID] = session.sessionId
            prefs[Keys.EMERGENCY_PREV_MODE] = session.previousRingerMode.name
            prefs[Keys.EMERGENCY_STARTED_AT] = session.startedAtMillis
            if (session.plannedEndAtMillis != null) {
                prefs[Keys.EMERGENCY_PLANNED_END_AT] = session.plannedEndAtMillis!!
            } else {
                prefs.remove(Keys.EMERGENCY_PLANNED_END_AT)
            }
            prefs[Keys.EMERGENCY_APP_CHANGED_MODE] = session.appChangedModeSuccessfully
            prefs[Keys.EMERGENCY_PREV_FILTER] = session.previousInterruptionFilter.name
            prefs[Keys.EMERGENCY_APPLIED_FILTER] = session.appliedInterruptionFilter.name
            prefs[Keys.EMERGENCY_ALERT_DISMISSED] = session.alertDismissed
            prefs[Keys.EMERGENCY_PREV_RING_VOL] = session.previousRingVolume
            prefs[Keys.EMERGENCY_APPLIED_RING_VOL] = session.appliedRingVolume
            prefs[Keys.EMERGENCY_PREV_ALARM_VOL] = session.previousAlarmVolume
            prefs[Keys.EMERGENCY_APPLIED_ALARM_VOL] = session.appliedAlarmVolume
        } else {
            prefs.remove(Keys.EMERGENCY_SESSION_ID)
            prefs.remove(Keys.EMERGENCY_PREV_MODE)
            prefs.remove(Keys.EMERGENCY_STARTED_AT)
            prefs.remove(Keys.EMERGENCY_PLANNED_END_AT)
            prefs.remove(Keys.EMERGENCY_APP_CHANGED_MODE)
            prefs.remove(Keys.EMERGENCY_PREV_FILTER)
            prefs.remove(Keys.EMERGENCY_APPLIED_FILTER)
            prefs.remove(Keys.EMERGENCY_ALERT_DISMISSED)
            prefs.remove(Keys.EMERGENCY_PREV_RING_VOL)
            prefs.remove(Keys.EMERGENCY_APPLIED_RING_VOL)
            prefs.remove(Keys.EMERGENCY_PREV_ALARM_VOL)
            prefs.remove(Keys.EMERGENCY_APPLIED_ALARM_VOL)
        }

        if (state.cooldownEndAtMillis != null) {
            prefs[Keys.COOLDOWN_END_AT] = state.cooldownEndAtMillis!!
        } else {
            prefs.remove(Keys.COOLDOWN_END_AT)
        }

        if (state.lastErrorMessage != null) {
            prefs[Keys.LAST_ERROR_MESSAGE] = state.lastErrorMessage!!
        } else {
            prefs.remove(Keys.LAST_ERROR_MESSAGE)
        }

        if (state.lastTestFailedReason != null) {
            prefs[Keys.LAST_TEST_FAILED_REASON] = state.lastTestFailedReason!!
        } else {
            prefs.remove(Keys.LAST_TEST_FAILED_REASON)
        }

        prefs[Keys.OBSERVED_CANDIDATES] = state.observedCandidatePackages

        if (state.lastLoggedMissingHealthSignature != null) {
            prefs[Keys.LAST_LOGGED_MISSING_HEALTH] = state.lastLoggedMissingHealthSignature!!
        } else {
            prefs.remove(Keys.LAST_LOGGED_MISSING_HEALTH)
        }

        if (state.lastLoggedCooldownBlockedAtMillis != null) {
            prefs[Keys.LAST_LOGGED_COOLDOWN_BLOCKED_AT] = state.lastLoggedCooldownBlockedAtMillis!!
        } else {
            prefs.remove(Keys.LAST_LOGGED_COOLDOWN_BLOCKED_AT)
        }

        if (state.lastLoggedExpiredCleanupAtMillis != null) {
            prefs[Keys.LAST_LOGGED_EXPIRED_CLEANUP_AT] = state.lastLoggedExpiredCleanupAtMillis!!
        } else {
            prefs.remove(Keys.LAST_LOGGED_EXPIRED_CLEANUP_AT)
        }
        prefs[Keys.EXPECTED_FILTER_AFTER_RESTORE] =
            state.expectedInterruptionFilterAfterRestore.name
        if (state.lastRestoreDiagnostic != null) {
            prefs[Keys.LAST_RESTORE_DIAGNOSTIC] = state.lastRestoreDiagnostic!!
        } else {
            prefs.remove(Keys.LAST_RESTORE_DIAGNOSTIC)
        }
    }

    private fun encodeActiveEvents(events: List<MissedCallEvent>): String =
        events.joinToString(separator = "\n") { event ->
            val safePkg = event.sourcePackage.replace("|", "_").replace("\n", "")
            val safeHash = event.dedupHash.replace("|", "_").replace("\n", "")
            "${event.timestampMillis}|$safeHash|$safePkg"
        }

    private fun decodeActiveEvents(raw: String?): List<MissedCallEvent> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lineSequence()
            .mapNotNull { line ->
                val parts = line.split("|")
                if (parts.size < 3) return@mapNotNull null
                val ts = parts[0].toLongOrNull()?.takeIf { it > 0L } ?: return@mapNotNull null
                val hash = parts[1].takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val pkg = parts[2].takeIf { it.isNotBlank() } ?: return@mapNotNull null
                MissedCallEvent(timestampMillis = ts, dedupHash = hash, sourcePackage = pkg)
            }
            .toList()
    }

    private fun encodeProcessed(records: List<ProcessedNotificationRecord>): String =
        records.joinToString(separator = "\n") { record ->
            fun safe(v: String) = v.replace("|", "_").replace("\n", "")
            listOf(
                safe(record.dedupHash), record.processedAtMillis.toString(),
                safe(record.keyHash), record.explicitMissedCount.toString(),
                safe(record.fingerprintHash), safe(record.sourcePackage),
                if (record.wasGroupSummary) "1" else "0"
            ).joinToString("|")
        }

    private fun decodeProcessed(raw: String?): List<ProcessedNotificationRecord> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lineSequence()
            .mapNotNull { line ->
                val parts = line.split("|")
                if (parts.size < 2) return@mapNotNull null
                val hash = parts[0].takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val ts = parts[1].toLongOrNull()?.takeIf { it > 0L } ?: return@mapNotNull null
                ProcessedNotificationRecord(
                    dedupHash = hash, processedAtMillis = ts,
                    keyHash = parts.getOrNull(2).orEmpty(),
                    explicitMissedCount = parts.getOrNull(3)?.toIntOrNull() ?: 0,
                    fingerprintHash = parts.getOrNull(4).orEmpty(),
                    sourcePackage = parts.getOrNull(5).orEmpty(),
                    wasGroupSummary = parts.getOrNull(6) == "1"
                )
            }
            .toList()
    }

    private fun encodeLabelMap(labels: Map<String, String>): String =
        labels.entries.joinToString(separator = "\n") { (pkg, label) ->
            val safePkg = pkg.replace("|", "_").replace("\n", "")
            val safeLabel = label.replace("|", " ").replace("\n", " ")
            "$safePkg|$safeLabel"
        }

    private fun decodeLabelMap(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return buildMap {
            raw.lineSequence().forEach { line ->
                val parts = line.split("|", limit = 2)
                if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                    put(parts[0], parts[1])
                }
            }
        }
    }
}
