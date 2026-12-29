package com.example.domain

import com.example.data.AppStateRepository
import com.example.data.HistoryRepository
import com.example.data.SettingsRepository
import com.example.model.AppSettings
import com.example.model.DetectionResult
import com.example.model.EmergencySession
import com.example.model.HistoryCategory
import com.example.model.HistorySeverity
import com.example.model.InterruptionFilterState
import com.example.model.MissedCallEvent
import com.example.model.PermissionHealth
import com.example.model.PersistedAppState
import com.example.model.ProtectionState
import com.example.model.RingerModeState
import com.example.notification.AndroidDialerCandidateDetector
import com.example.notification.CallNotificationSnapshot
import com.example.notification.ClassificationOutcome
import com.example.notification.DialerDetector
import com.example.notification.EmergencyNotifier
import com.example.notification.MissedCallTextRules
import com.example.notification.NotificationCallClassifier
import com.example.notification.NotificationDeduplicator
import com.example.worker.NoOpProtectionServiceControl
import com.example.worker.ProtectionServiceControl
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

class EscalationEngine(
    private val settingsRepository: SettingsRepository,
    private val appStateRepository: AppStateRepository,
    private val historyRepository: HistoryRepository,
    private val ringerController: RingerController,
    private val permissionStatusChecker: PermissionStatusChecker,
    private val dialerDetector: DialerDetector,
    private val restorationScheduler: RestorationScheduler,
    private val emergencyNotifier: EmergencyNotifier,
    private val timeProvider: TimeProvider,
    private val classifier: NotificationCallClassifier = NotificationCallClassifier(),
    private val deduplicator: NotificationDeduplicator = NotificationDeduplicator(),
    private val protectionService: ProtectionServiceControl = NoOpProtectionServiceControl
) {
    private val mutex = Mutex()
    private val logger = HistoryLogger(historyRepository, timeProvider)

    @Volatile
    private var listenerConnected: Boolean = true

    fun setListenerConnected(connected: Boolean) {
        listenerConnected = connected
    }

    suspend fun observeCandidateCallPackage(packageName: String) {
        if (packageName.isBlank()) return
        mutex.withLock {
            val state = appStateRepository.getState()
            if (packageName !in state.observedCandidatePackages) {
                appStateRepository.updateState {
                    it.copy(observedCandidatePackages = it.observedCandidatePackages + packageName)
                }
                logger.log(
                    category = HistoryCategory.CALL_DETECTION,
                    eventType = "CANDIDATE_CALL_PACKAGE_OBSERVED",
                    message = "Observed call notification source",
                    result = "Observed",
                    sourcePackage = packageName,
                    severity = HistorySeverity.DIAGNOSTIC
                )
            }
        }
    }

    suspend fun onListenerDisconnected() {
        mutex.withLock {
            listenerConnected = false
            logger.log(
                category = HistoryCategory.PERMISSION,
                eventType = "LISTENER_DISCONNECTED",
                message = "Notification listener service disconnected by system",
                result = "Disconnected",
                severity = HistorySeverity.WARNING
            )
        }
    }

    suspend fun processNotification(snapshot: CallNotificationSnapshot): DetectionResult =
        mutex.withLock {
            val nowMillis = timeProvider.nowMillis()
            var state = appStateRepository.getState()
            val settings = autoCorrectTelecomSelectionIfNeeded(
                settings = settingsRepository.getSettings(),
                observedPackages = state.observedCandidatePackages,
                preferredPackage = snapshot.packageName
            )
            val health = permissionStatusChecker.checkHealth(
                selectedDialerPackage = settings.selectedDialerPackage,
                listenerConnected = listenerConnected,
                additionalTrustedPackages = settings.additionalTrustedPackages
            )

            // 1. Monitoring enabled check
            if (!state.monitoringEnabled) {
                if (isRelevantCallRelatedSnapshot(snapshot, settings.trustedPackages)) {
                    logger.log(
                        category = HistoryCategory.IGNORED_EVENT,
                        eventType = "MONITORING_OFF_IGNORED",
                        message = "Ignored call notification while protection is off",
                        result = "Ignored",
                        reason = "Protection is disabled",
                        sourcePackage = snapshot.packageName,
                        severity = HistorySeverity.DIAGNOSTIC
                    )
                }
                return@withLock DetectionResult.Ignored(
                    eventType = "MONITORING_OFF_IGNORED",
                    reason = "Protection is disabled.",
                    sourcePackage = snapshot.packageName
                )
            }

            // 2. Notification access & dialer check
            if (!health.notificationAccessGranted) {
                state = transitionToSetupRequiredIfNeeded(state, health)
                return@withLock DetectionResult.PermissionRequired(
                    missingPermission = "Notification Access",
                    sourcePackage = snapshot.packageName
                )
            }

            if (settings.trustedPackages.isEmpty() || !health.selectedDialerInstalled) {
                if (snapshot.category == NotificationCallClassifier.CATEGORY_CALL) {
                    state = transitionToSetupRequiredIfNeeded(state, health)
                    logger.log(
                        category = HistoryCategory.IGNORED_EVENT,
                        eventType = "UNTRUSTED_OR_MISSING_SOURCE",
                        message = "Ignored notification because trusted call source needs attention",
                        result = "Ignored",
                        reason = "Trusted dialer missing or unavailable",
                        sourcePackage = snapshot.packageName,
                        severity = HistorySeverity.WARNING
                    )
                }
                return@withLock DetectionResult.Ignored(
                    eventType = "CALL_SOURCE_NEEDS_ATTENTION",
                    reason = "Trusted call source is missing or unavailable.",
                    sourcePackage = snapshot.packageName
                )
            }

            // 3. Classify notification strictly
            when (val classification = classifier.classify(snapshot, settings.trustedPackages, nowMillis)) {
                is ClassificationOutcome.Rejected -> {
                    if (isRelevantCallRelatedSnapshot(snapshot, settings.trustedPackages)) {
                        logger.log(
                            category = classification.category,
                            eventType = classification.eventType,
                            message = "Ignored notification: ${classification.eventType.lowercase().replace('_', ' ')}",
                            result = "Rejected",
                            reason = classification.reason,
                            sourcePackage = snapshot.packageName,
                            severity = HistorySeverity.DIAGNOSTIC
                        )
                    }
                    return@withLock DetectionResult.Ignored(
                        eventType = classification.eventType,
                        reason = classification.reason,
                        sourcePackage = snapshot.packageName,
                        category = classification.category
                    )
                }
                is ClassificationOutcome.Accepted -> {
                    // Continue to deduplication
                }
            }

            // 4. Count genuine repeats, drop shade refreshes.
            // Dialers update ONE missed-call notification per repeat call;
            // on Motorola/Google Dialer the update can keep the same key,
            // same `when`, number 0 and identical text, so key+time dedup
            // alone stuck the user at "1 of 2" with no alarm (2026-12-28).
            // Independent repeat signals, any one counts:
            //  a) explicit total rose ("2 missed calls" summary / number)
            //  b) listener saw a real call end just before this update
            //  c) content fingerprint changed >=15s after last count
            //  d) new key / new time bucket (original dedup)
            val eventTimeMillis = if (snapshot.whenMillis > 0L) snapshot.whenMillis else snapshot.postTimeMillis
            val windowMillis = settings.detectionWindowMinutes * 60_000L
            val windowCutoff = nowMillis - windowMillis
            val (remainingEvents, expiredEvents) = state.activeEvents.partition { event ->
                event.timestampMillis >= windowCutoff && event.timestampMillis <= nowMillis + MAX_FUTURE_SKEW_MILLIS
            }
            val keyHash = deduplicator.hashNotificationKey(snapshot.notificationKey)
            val fingerprintHash = deduplicator.hashNotificationKey(
                "${snapshot.title.orEmpty()}|${snapshot.text.orEmpty()}|" +
                    "${snapshot.notificationNumber}|${snapshot.whenMillis}"
            )
            val explicitCount = MissedCallTextRules.parseExplicitMissedCount(
                snapshot.title, snapshot.text, snapshot.notificationNumber
            )
            val priorForKey = state.processedNotifications.filter { it.keyHash == keyHash }
            val lastCountedForKeyAt = priorForKey.maxOfOrNull { it.processedAtMillis }
            val priorExplicitForKey = priorForKey.maxOfOrNull { it.explicitMissedCount } ?: 0
            val dedupRawKey = "${snapshot.notificationKey}|${eventTimeMillis / DEDUP_TIME_BUCKET_MILLIS}|${snapshot.notificationNumber}"
            val dedupOutcome = deduplicator.checkAndRecord(
                existingRecords = state.processedNotifications,
                rawKey = dedupRawKey,
                nowMillis = nowMillis,
                keyHash = keyHash,
                explicitMissedCount = explicitCount ?: 0,
                fingerprintHash = fingerprintHash,
                sourcePackage = snapshot.packageName,
                wasGroupSummary = snapshot.isGroupSummary
            )
            state = state.copy(processedNotifications = dedupOutcome.updatedRecords)
            appStateRepository.updateState {
                it.copy(processedNotifications = dedupOutcome.updatedRecords)
            }

            val sinceLastCounted = if (lastCountedForKeyAt == null) Long.MAX_VALUE
                else nowMillis - lastCountedForKeyAt
            // Child already included in a summary counted moments ago:
            // summary+child arrive in one burst; counting both would
            // ring after a single missed call.
            val recentSummary = state.processedNotifications.lastOrNull {
                it.wasGroupSummary && it.sourcePackage == snapshot.packageName &&
                    nowMillis - it.processedAtMillis in 0..SUMMARY_CHILD_SUPPRESS_MILLIS &&
                    it.keyHash != keyHash
            }
            val countDelta: Int
            val countReason: String
            when {
                explicitCount != null && snapshot.isGroupSummary -> {
                    // Count only the rise above what is already counted.
                    // First sighting of a large old unread total counts 1
                    // (baseline), never an instant false emergency.
                    val alreadyCounted = maxOf(priorExplicitForKey, remainingEvents.size)
                    val rise = explicitCount - alreadyCounted
                    countDelta = when {
                        // Fresh summary already at/above threshold (both
                        // children throttled): count it, capped. Stale
                        // old unread total: baseline 1 only.
                        priorForKey.isEmpty() && remainingEvents.isEmpty() &&
                            nowMillis - eventTimeMillis <= windowMillis ->
                            explicitCount.coerceAtMost(settings.missedCallsRequired)
                        priorForKey.isEmpty() && remainingEvents.isEmpty() -> 1
                        rise > 0 -> rise.coerceAtMost(settings.missedCallsRequired)
                        else -> 0
                    }
                    countReason = "summary total $explicitCount"
                }
                explicitCount != null && priorForKey.isEmpty() &&
                    remainingEvents.isEmpty() &&
                    explicitCount >= settings.missedCallsRequired &&
                    nowMillis - eventTimeMillis <= windowMillis -> {
                    // Fresh child already saying "2 missed calls" while
                    // the summary was throttled: count it, capped.
                    countDelta = explicitCount.coerceAtMost(settings.missedCallsRequired)
                    countReason = "missed-call total $explicitCount"
                }
                explicitCount != null && explicitCount > priorExplicitForKey &&
                    priorForKey.isNotEmpty() -> {
                    countDelta = (explicitCount - maxOf(priorExplicitForKey, remainingEvents.size))
                        .coerceIn(1, settings.missedCallsRequired)
                    countReason = "missed-call total rose to $explicitCount"
                }
                !snapshot.isGroupSummary && recentSummary != null &&
                    recentSummary.explicitMissedCount >= remainingEvents.size &&
                    remainingEvents.isNotEmpty() && !snapshot.hadRecentActiveCall -> {
                    countDelta = 0
                    countReason = "already counted in missed-call summary"
                }
                // Listener consumes the call-ended signal once, so this
                // is proof of a NEW call even <5s after the last count
                // (fast repeat / emulator injection stuck at 1 of 2).
                snapshot.hadRecentActiveCall && priorForKey.isNotEmpty() -> {
                    countDelta = 1
                    countReason = "new call ended, same missed-call note updated"
                }
                priorForKey.isNotEmpty() &&
                    priorForKey.any { it.fingerprintHash.isNotBlank() } &&
                    priorForKey.none { it.fingerprintHash == fingerprintHash } &&
                    sinceLastCounted >= FINGERPRINT_REPEAT_INTERVAL_MILLIS -> {
                    countDelta = 1
                    countReason = "missed-call note changed"
                }
                dedupOutcome.isDuplicate -> {
                    countDelta = 0
                    countReason = "same missed-call note seen again, no new call signal"
                }
                else -> {
                    countDelta = 1
                    countReason = "new missed-call note"
                }
            }

            if (countDelta <= 0) {
                logger.log(
                    category = HistoryCategory.IGNORED_EVENT,
                    eventType = "DUPLICATE_NOTIFICATION_IGNORED",
                    message = "Missed-call note not counted again: $countReason",
                    result = "Ignored",
                    reason = countReason,
                    sourcePackage = snapshot.packageName,
                    activeProgressCount = remainingEvents.size,
                    severity = HistorySeverity.DIAGNOSTIC
                )
                return@withLock DetectionResult.DuplicateIgnored(
                    dedupHash = dedupOutcome.dedupHash,
                    sourcePackage = snapshot.packageName
                )
            }
            val newEvents = (0 until countDelta).map { i ->
                MissedCallEvent(
                    timestampMillis = nowMillis,
                    dedupHash = "${dedupOutcome.dedupHash}-$i",
                    sourcePackage = snapshot.packageName
                )
            }

            // 5. Log expired rolling-window events (pruned above)
            if (expiredEvents.isNotEmpty()) {
                val shouldLogExpired = state.lastLoggedExpiredCleanupAtMillis == null ||
                    nowMillis - state.lastLoggedExpiredCleanupAtMillis!! > DIAGNOSTIC_THROTTLE_MILLIS
                if (shouldLogExpired) {
                    logger.log(
                        category = HistoryCategory.CALL_DETECTION,
                        eventType = "EXPIRED_EVENTS_REMOVED",
                        message = "Removed ${expiredEvents.size} expired missed-call event(s) outside ${settings.detectionWindowMinutes}-minute window",
                        result = "Expired",
                        sourcePackage = snapshot.packageName,
                        activeProgressCount = remainingEvents.size,
                        severity = HistorySeverity.DIAGNOSTIC
                    )
                    state = state.copy(lastLoggedExpiredCleanupAtMillis = nowMillis)
                }
            }

            // 6. Cooldown: a FRESH repeat sequence during quiet time must
            // still ring (reliability first — never block a new urgent
            // sequence). Count fresh missed calls; at threshold, end
            // cooldown and fall through to emergency below.
            var cooldownOverrideEvents: List<MissedCallEvent>? = null
            if (state.protectionState == ProtectionState.Cooldown) {
                val cooldownEnd = state.cooldownEndAtMillis
                if (cooldownEnd != null && nowMillis < cooldownEnd) {
                    val freshEvents = remainingEvents + newEvents
                    if (freshEvents.size < settings.missedCallsRequired) {
                        appStateRepository.updateState {
                            it.copy(activeEvents = freshEvents)
                        }
                        logger.log(
                            category = HistoryCategory.COOLDOWN,
                            eventType = "COOLDOWN_FRESH_PROGRESS",
                            message = "Missed call during quiet time " +
                                "(${freshEvents.size} of " +
                                "${settings.missedCallsRequired}); one more " +
                                "repeat will ring loud",
                            result = "Counting",
                            sourcePackage = snapshot.packageName,
                            activeProgressCount = freshEvents.size,
                            severity = HistorySeverity.INFO
                        )
                        return@withLock DetectionResult.ProgressUpdated(
                            currentCount = freshEvents.size,
                            requiredCount = settings.missedCallsRequired,
                            sourcePackage = snapshot.packageName
                        )
                    }
                    logger.log(
                        category = HistoryCategory.COOLDOWN,
                        eventType = "COOLDOWN_OVERRIDDEN_FRESH_SEQUENCE",
                        message = "Fresh repeat sequence during quiet time; " +
                            "ringing loud again",
                        result = "Override",
                        sourcePackage = snapshot.packageName,
                        activeProgressCount = freshEvents.size,
                        severity = HistorySeverity.WARNING
                    )
                    cooldownOverrideEvents = freshEvents
                    state = completeCooldownInternal(state, nowMillis, settings, health)
                } else {
                    state = completeCooldownInternal(state, nowMillis, settings, health)
                }
            }

            // 7. Do not stack emergency sessions if already ringing/restoring
            if (state.protectionState == ProtectionState.EmergencyRinging ||
                state.protectionState == ProtectionState.EmergencyStarting ||
                state.protectionState == ProtectionState.Restoring
            ) {
                logger.log(
                    category = HistoryCategory.CALL_DETECTION,
                    eventType = "MISSED_CALL_DURING_EMERGENCY",
                    message = "Missed call observed while emergency ringing is already active",
                    result = "Observed",
                    sourcePackage = snapshot.packageName,
                    emergencySessionId = state.emergencySession?.sessionId,
                    severity = HistorySeverity.INFO
                )
                return@withLock DetectionResult.Ignored(
                    eventType = "EMERGENCY_ALREADY_ACTIVE",
                    reason = "Emergency ringing is already active.",
                    sourcePackage = snapshot.packageName,
                    category = HistoryCategory.CALL_DETECTION
                )
            }

            // 8. Register valid missed call(s) in rolling window
            val updatedEvents = cooldownOverrideEvents ?: (remainingEvents + newEvents)
            val progressCount = updatedEvents.size
            val requiredCount = settings.missedCallsRequired

            logger.log(
                category = HistoryCategory.CALL_DETECTION,
                eventType = "MISSED_CALL_ACCEPTED",
                message = "Missed call counted: $progressCount of $requiredCount ($countReason)",
                result = "Accepted",
                sourcePackage = snapshot.packageName,
                activeProgressCount = progressCount,
                severity = HistorySeverity.INFO
            )

            if (progressCount < requiredCount) {
                val targetState = if (state.protectionState.canTransitionTo(ProtectionState.CallProgress)) {
                    ProtectionState.CallProgress
                } else {
                    ProtectionState.CallProgress
                }
                appStateRepository.updateState {
                    it.copy(
                        protectionState = targetState,
                        activeEvents = updatedEvents,
                        lastErrorMessage = null,
                        lastLoggedExpiredCleanupAtMillis = state.lastLoggedExpiredCleanupAtMillis
                    )
                }
                return@withLock DetectionResult.ProgressUpdated(
                    currentCount = progressCount,
                    requiredCount = requiredCount,
                    sourcePackage = snapshot.packageName
                )
            }

            // 9. Threshold reached! Evaluate current ringer mode and DND access
            logger.log(
                category = HistoryCategory.EMERGENCY_MODE,
                eventType = "THRESHOLD_REACHED",
                message = "Emergency threshold reached ($progressCount of $requiredCount missed calls)",
                result = "Threshold Reached",
                sourcePackage = snapshot.packageName,
                activeProgressCount = progressCount,
                severity = HistorySeverity.INFO
            )

            val currentMode = ringerController.getCurrentRingerMode()
            // NORMAL alone is not enough: low ring volume or DND on still
            // silences the 3rd call. Only truly audible Normal skips the
            // emergency flip; otherwise fall through and raise it.
            if (currentMode == RingerModeState.NORMAL &&
                ringerController.isAudibleForEmergency()
            ) {
                appStateRepository.updateState {
                    it.copy(
                        protectionState = ProtectionState.Ready,
                        activeEvents = emptyList(),
                        lastErrorMessage = null
                    )
                }
                logger.log(
                    category = HistoryCategory.EMERGENCY_MODE,
                    eventType = "ALREADY_IN_NORMAL_MODE",
                    message = "Threshold reached, but phone was already ringing",
                    result = "No Change Needed",
                    reason = "Current ringer mode is already Normal; active progress cleared.",
                    sourcePackage = snapshot.packageName,
                    previousMode = RingerModeState.NORMAL,
                    resultingMode = RingerModeState.NORMAL,
                    activeProgressCount = 0,
                    severity = HistorySeverity.INFO
                )
                if (AlertPolicy.shouldShowEscalationAlert(settings)) {
                    emergencyNotifier.showEscalationAlert(
                        progressCount, AlertPolicy.escalationIsGentle(settings),
                        sessionId = "already-normal-$nowMillis"
                    )
                    logger.log(
                        category = HistoryCategory.EMERGENCY_MODE,
                        eventType = when (AlertPolicy.alertBlockReason(health)) {
                            AlertPolicy.AlertBlockReason.NONE -> "URGENT_ALERT_SHOWN"
                            AlertPolicy.AlertBlockReason.CHANNEL_OFF ->
                                "URGENT_ALERT_BLOCKED_CHANNEL_OFF"
                            else -> "URGENT_ALERT_BLOCKED_NOTIFICATIONS_OFF"
                        },
                        message = when (AlertPolicy.alertBlockReason(health)) {
                            AlertPolicy.AlertBlockReason.NONE ->
                                "Urgent alert shown, phone already ringing loud"
                            AlertPolicy.AlertBlockReason.CHANNEL_OFF ->
                                "Phone already ringing loud, but urgent alert " +
                                    "cannot show: urgent alerts channel is off"
                            else ->
                                "Phone already ringing loud, but urgent alert " +
                                    "cannot show: notifications are off for UrgentCall"
                        },
                        result = if (AlertPolicy.alertBlockReason(health) ==
                            AlertPolicy.AlertBlockReason.NONE
                        ) "Shown" else "Blocked",
                        sourcePackage = snapshot.packageName,
                        severity = if (AlertPolicy.alertBlockReason(health) ==
                            AlertPolicy.AlertBlockReason.NONE
                        ) {
                            HistorySeverity.INFO
                        } else {
                            HistorySeverity.WARNING
                        }
                    )
                }
                return@withLock DetectionResult.ThresholdReachedAlreadyNormal(snapshot.packageName)
            }

            if (!currentMode.isQuietMode && currentMode != RingerModeState.NORMAL) {
                val err = "Unable to read valid Silent or Vibrate mode (current: ${currentMode.displayName})."
                appStateRepository.updateState {
                    it.copy(
                        protectionState = ProtectionState.Error,
                        activeEvents = updatedEvents,
                        lastErrorMessage = err
                    )
                }
                logger.log(
                    category = HistoryCategory.ERROR,
                    eventType = "RINGER_MODE_UNAVAILABLE",
                    message = err,
                    result = "Failed",
                    sourcePackage = snapshot.packageName,
                    previousMode = currentMode,
                    severity = HistorySeverity.ERROR
                )
                return@withLock DetectionResult.RingerControlFailed(err, snapshot.packageName)
            }

            if (!health.dndAccessGranted || !ringerController.hasDndPolicyAccess()) {
                state = transitionToSetupRequiredIfNeeded(state, health.copy(dndAccessGranted = false))
                return@withLock DetectionResult.PermissionRequired("DND Access", snapshot.packageName)
            }

            // 10. Pre-persist EmergencyStarting BEFORE modifying ringer mode
            val sessionId = UUID.randomUUID().toString().take(8)
            val plannedEnd = if (settings.emergencyRingDurationMinutes > 0) {
                nowMillis + settings.emergencyRingDurationMinutes * 60_000L
            } else {
                null
            }
            val pendingSession = EmergencySession(
                sessionId = sessionId,
                previousRingerMode = currentMode,
                startedAtMillis = nowMillis,
                plannedEndAtMillis = plannedEnd,
                appChangedModeSuccessfully = false,
                previousInterruptionFilter = ringerController.getCurrentInterruptionFilter()
            )

            appStateRepository.updateState {
                it.copy(
                    protectionState = ProtectionState.EmergencyStarting,
                    emergencySession = pendingSession
                )
            }

            return@withLock when (val opResult = ringerController.setRingerModeNormal()) {
                is RingerOperationResult.Success -> {
                    val confirmedSession = pendingSession.copy(
                        appChangedModeSuccessfully = true,
                        previousInterruptionFilter = opResult.previousInterruptionFilter,
                        appliedInterruptionFilter = opResult.appliedInterruptionFilter,
                        previousRingVolume = opResult.previousRingVolume,
                        appliedRingVolume = opResult.appliedRingVolume,
                        previousAlarmVolume = opResult.previousAlarmVolume,
                        appliedAlarmVolume = opResult.appliedAlarmVolume
                    )
                    appStateRepository.updateState {
                        it.copy(
                            protectionState = ProtectionState.EmergencyRinging,
                            activeEvents = emptyList(),
                            emergencySession = confirmedSession,
                            lastErrorMessage = null
                        )
                    }
                    if (plannedEnd != null) {
                        restorationScheduler.scheduleEmergencyEnd(sessionId, plannedEnd)
                    }
                    emergencyNotifier.showEmergencyActiveNotification(confirmedSession, progressCount)
                    if (AlertPolicy.shouldShowEscalationAlert(settings)) {
                        emergencyNotifier.showEscalationAlert(
                            progressCount, AlertPolicy.escalationIsGentle(settings),
                            sessionId = sessionId
                        )
                        logger.log(
                            category = HistoryCategory.EMERGENCY_MODE,
                            eventType = when (AlertPolicy.alertBlockReason(health)) {
                                AlertPolicy.AlertBlockReason.NONE -> "URGENT_ALERT_SHOWN"
                                AlertPolicy.AlertBlockReason.CHANNEL_OFF ->
                                    "URGENT_ALERT_BLOCKED_CHANNEL_OFF"
                                else -> "URGENT_ALERT_BLOCKED_NOTIFICATIONS_OFF"
                            },
                            message = when (AlertPolicy.alertBlockReason(health)) {
                                AlertPolicy.AlertBlockReason.NONE ->
                                    "Urgent alert shown, phone ringing loud"
                                AlertPolicy.AlertBlockReason.CHANNEL_OFF ->
                                    "Phone ringing loud, but urgent alert cannot " +
                                        "show: urgent alerts channel is off"
                                else ->
                                    "Phone ringing loud, but urgent alert cannot " +
                                        "show: notifications are off for UrgentCall"
                            },
                            result = if (AlertPolicy.alertBlockReason(health) ==
                                AlertPolicy.AlertBlockReason.NONE
                            ) "Shown" else "Blocked",
                            sourcePackage = snapshot.packageName,
                            emergencySessionId = sessionId,
                            severity = if (AlertPolicy.alertBlockReason(health) ==
                                AlertPolicy.AlertBlockReason.NONE
                            ) {
                                HistorySeverity.INFO
                            } else {
                                HistorySeverity.WARNING
                            }
                        )
                    }

                    logger.log(
                        category = HistoryCategory.RINGER_CHANGE,
                        eventType = "RINGER_SWITCHED_TO_NORMAL",
                        message = "${currentMode.displayName} → Normal",
                        result = "Verified",
                        sourcePackage = snapshot.packageName,
                        previousMode = currentMode,
                        resultingMode = RingerModeState.NORMAL,
                        emergencySessionId = sessionId,
                        severity = HistorySeverity.SUCCESS
                    )
                    logger.log(
                        category = HistoryCategory.EMERGENCY_MODE,
                        eventType = "EMERGENCY_MODE_STARTED",
                        message = if (plannedEnd != null) {
                            "Emergency ringing started for ${settings.emergencyRingDurationMinutes} minutes"
                        } else {
                            "Emergency ringing started until manually ended"
                        },
                        result = "Active",
                        sourcePackage = snapshot.packageName,
                        previousMode = currentMode,
                        resultingMode = RingerModeState.NORMAL,
                        emergencySessionId = sessionId,
                        severity = HistorySeverity.SUCCESS
                    )
                    DetectionResult.EmergencyStarted(confirmedSession, snapshot.packageName)
                }

                is RingerOperationResult.PermissionDenied -> {
                    appStateRepository.updateState {
                        it.copy(
                            protectionState = ProtectionState.SetupRequired,
                            emergencySession = null,
                            lastErrorMessage = opResult.reason
                        )
                    }
                    logger.log(
                        category = HistoryCategory.ERROR,
                        eventType = "RINGER_CHANGE_PERMISSION_DENIED",
                        message = "Failed to switch ringer to Normal: DND permission denied",
                        result = "Failed",
                        reason = opResult.reason,
                        sourcePackage = snapshot.packageName,
                        previousMode = currentMode,
                        emergencySessionId = sessionId,
                        severity = HistorySeverity.ERROR
                    )
                    DetectionResult.PermissionRequired("DND Access", snapshot.packageName)
                }

                is RingerOperationResult.Failed -> {
                    appStateRepository.updateState {
                        it.copy(
                            protectionState = ProtectionState.Error,
                            emergencySession = null,
                            lastErrorMessage = opResult.reason
                        )
                    }
                    logger.log(
                        category = HistoryCategory.ERROR,
                        eventType = "RINGER_CHANGE_FAILED",
                        message = "Failed to switch ringer to Normal",
                        result = "Failed",
                        reason = opResult.reason,
                        sourcePackage = snapshot.packageName,
                        previousMode = currentMode,
                        emergencySessionId = sessionId,
                        severity = HistorySeverity.ERROR
                    )
                    DetectionResult.RingerControlFailed(opResult.reason, snapshot.packageName)
                }
            }
        }

    /**
     * User swiped/tapped/Stopped/Snoozed the urgent popup: dismiss it
     * and persist alertDismissed so timeout summary, recovery and
     * watchdog never repost it for this session. Only a NEW emergency
     * session may popup again. Ringer/restore timer are untouched
     * (Snooze semantics: phone stays loud).
     */
    suspend fun onAlertDismissed(sessionId: String?) {
        emergencyNotifier.dismissEscalationAlert(sessionId)
        emergencyNotifier.dismissEmergencyNotification()
        mutex.withLock {
            val state = appStateRepository.getState()
            val session = state.emergencySession ?: return@withLock
            if (sessionId != null && session.sessionId != sessionId) {
                return@withLock
            }
            if (!session.alertDismissed) {
                appStateRepository.updateState {
                    it.copy(
                        emergencySession = session.copy(alertDismissed = true)
                    )
                }
                logger.log(
                    category = HistoryCategory.USER_ACTION,
                    eventType = "ALERT_DISMISSED_PERMANENT",
                    message = "Urgent popup dismissed; will not show again " +
                        "for this emergency",
                    result = "Dismissed",
                    emergencySessionId = session.sessionId,
                    severity = HistorySeverity.INFO
                )
            }
        }
    }

    suspend fun onEmergencyTimerExpired(sessionId: String?) {
        mutex.withLock {
            performRestorationInternal(
                expectedSessionId = sessionId,
                isManualEnd = false
            )
        }
    }

    suspend fun endEmergencyModeManually() {
        emergencyNotifier.dismissEscalationAlert()
        mutex.withLock {
            val state = appStateRepository.getState()
            logger.log(
                category = HistoryCategory.USER_ACTION,
                eventType = "EMERGENCY_MANUAL_END",
                message = "User ended emergency mode manually",
                result = "Requested",
                emergencySessionId = state.emergencySession?.sessionId,
                severity = HistorySeverity.INFO
            )
            performRestorationInternal(
                expectedSessionId = state.emergencySession?.sessionId,
                isManualEnd = true
            )
        }
    }

    private suspend fun performRestorationInternal(
        expectedSessionId: String?,
        isManualEnd: Boolean
    ) {
        val nowMillis = timeProvider.nowMillis()
        val settings = settingsRepository.getSettings()
        val state = appStateRepository.getState()
        val session = state.emergencySession

        if ((state.protectionState != ProtectionState.EmergencyRinging &&
                state.protectionState != ProtectionState.Restoring) ||
            session == null
        ) {
            return
        }

        if (expectedSessionId != null && session.sessionId != expectedSessionId) {
            logger.log(
                category = HistoryCategory.RESTORATION,
                eventType = "RESTORATION_SESSION_MISMATCH",
                message = "Skipped restoration due to emergency session ID mismatch",
                result = "Skipped",
                reason = "Expected $expectedSessionId, current is ${session.sessionId}",
                emergencySessionId = session.sessionId,
                severity = HistorySeverity.WARNING
            )
            return
        }

        restorationScheduler.cancelEmergencyEnd()
        emergencyNotifier.dismissEmergencyNotification()
        emergencyNotifier.dismissEscalationAlert()

        if (!session.appChangedModeSuccessfully) {
            enterCooldownInternal(state, settings, nowMillis, clearSession = true)
            return
        }

        if (!settings.restorePreviousMode && !isManualEnd) {
            logger.log(
                category = HistoryCategory.RESTORATION,
                eventType = "RESTORATION_DISABLED_BY_SETTING",
                message = "Emergency period ended; previous mode kept because auto-restore is disabled",
                result = "Completed",
                emergencySessionId = session.sessionId,
                severity = HistorySeverity.INFO
            )
            enterCooldownInternal(state, settings, nowMillis, clearSession = true)
            return
        }

        val currentMode = ringerController.getCurrentRingerMode()
        if (currentMode != RingerModeState.NORMAL) {
            logger.log(
                category = HistoryCategory.RESTORATION,
                eventType = "RESTORATION_SKIPPED_MANUAL_CHANGE",
                message = "Automatic restoration skipped because the ringer mode was changed manually",
                result = "Skipped",
                reason = "Expected Normal mode, found ${currentMode.displayName}",
                previousMode = session.previousRingerMode,
                resultingMode = currentMode,
                emergencySessionId = session.sessionId,
                severity = HistorySeverity.WARNING
            )
            enterCooldownInternal(state, settings, nowMillis, clearSession = true)
            return
        }

        appStateRepository.updateState { it.copy(protectionState = ProtectionState.Restoring) }

        when (val result = ringerController.restoreRingerMode(
            targetMode = session.previousRingerMode,
            targetInterruptionFilter = session.previousInterruptionFilter,
            expectedCurrentInterruptionFilter = session.appliedInterruptionFilter,
            previousRingVolume = session.previousRingVolume,
            appliedRingVolume = session.appliedRingVolume,
            previousAlarmVolume = session.previousAlarmVolume,
            appliedAlarmVolume = session.appliedAlarmVolume
        )) {
            is RingerOperationResult.Success -> {
                logger.log(
                    category = HistoryCategory.RESTORATION,
                    eventType = "PREVIOUS_MODE_RESTORED",
                    message = "Normal → ${session.previousRingerMode.displayName}" + when {
                        result.interruptionFilterRestored ->
                            " (${session.previousInterruptionFilter.displayName} restored)"
                        result.interruptionFilterSkippedManualChange ->
                            " (Do Not Disturb left as you set it)"
                        else -> ""
                    },
                    result = "Restored",
                    reason = result.diagnostic,
                    previousMode = RingerModeState.NORMAL,
                    resultingMode = session.previousRingerMode,
                    emergencySessionId = session.sessionId,
                    severity = HistorySeverity.SUCCESS
                )
                appStateRepository.updateState {
                    it.copy(
                        expectedInterruptionFilterAfterRestore =
                            session.previousInterruptionFilter,
                        lastRestoreDiagnostic = result.diagnostic
                    )
                }
                logger.log(
                    category = HistoryCategory.EMERGENCY_MODE,
                    eventType = "EMERGENCY_MODE_ENDED",
                    message = "Emergency ringing session completed safely",
                    result = "Ended",
                    emergencySessionId = session.sessionId,
                    severity = HistorySeverity.INFO
                )
                enterCooldownInternal(state, settings, nowMillis, clearSession = true)
            }

            is RingerOperationResult.PermissionDenied -> {
                appStateRepository.updateState {
                    it.copy(
                        protectionState = ProtectionState.Error,
                        emergencySession = null,
                        lastErrorMessage = result.reason
                    )
                }
                logger.log(
                    category = HistoryCategory.ERROR,
                    eventType = "RESTORATION_FAILED_PERMISSION",
                    message = "Could not restore ${session.previousRingerMode.displayName}: DND access missing",
                    result = "Failed",
                    reason = result.reason,
                    previousMode = RingerModeState.NORMAL,
                    emergencySessionId = session.sessionId,
                    severity = HistorySeverity.ERROR
                )
            }

            is RingerOperationResult.Failed -> {
                appStateRepository.updateState {
                    it.copy(
                        protectionState = ProtectionState.Error,
                        emergencySession = null,
                        lastErrorMessage = result.reason,
                        expectedInterruptionFilterAfterRestore =
                            session.previousInterruptionFilter,
                        lastRestoreDiagnostic = result.reason
                    )
                }
                emergencyNotifier.showHealthAttentionNotification()
                logger.log(
                    category = HistoryCategory.ERROR,
                    eventType = "RESTORATION_FAILED",
                    message = "Failed to restore ${session.previousRingerMode.displayName}",
                    result = "Failed",
                    reason = result.reason,
                    previousMode = RingerModeState.NORMAL,
                    emergencySessionId = session.sessionId,
                    severity = HistorySeverity.ERROR
                )
            }
        }
    }

    private suspend fun enterCooldownInternal(
        state: PersistedAppState,
        settings: AppSettings,
        nowMillis: Long,
        clearSession: Boolean
    ) {
        if (!state.monitoringEnabled || settings.cooldownMinutes <= 0) {
            restorationScheduler.cancelCooldownEnd()
            val health = permissionStatusChecker.checkHealth(
                settings.selectedDialerPackage,
                listenerConnected,
                settings.additionalTrustedPackages
            )
            val nextState = resolveIdleState(state.monitoringEnabled, settings, health)
            appStateRepository.updateState {
                it.copy(
                    protectionState = nextState,
                    emergencySession = if (clearSession) null else it.emergencySession,
                    cooldownEndAtMillis = null,
                    lastErrorMessage = null,
                    lastLoggedCooldownBlockedAtMillis = null
                )
            }
            if (state.monitoringEnabled && settings.cooldownMinutes <= 0) {
                logger.log(
                    category = HistoryCategory.COOLDOWN,
                    eventType = "COOLDOWN_SKIPPED_DISABLED",
                    message = "Cooldown skipped (disabled in Settings); monitoring resumed",
                    result = "Resumed",
                    severity = HistorySeverity.INFO
                )
            }
            return
        }

        val cooldownEndAt = nowMillis + settings.cooldownMinutes * 60_000L
        appStateRepository.updateState {
            it.copy(
                protectionState = ProtectionState.Cooldown,
                emergencySession = if (clearSession) null else it.emergencySession,
                cooldownEndAtMillis = cooldownEndAt,
                lastErrorMessage = null,
                lastLoggedCooldownBlockedAtMillis = null
            )
        }
        restorationScheduler.scheduleCooldownEnd(cooldownEndAt)
        logger.log(
            category = HistoryCategory.COOLDOWN,
            eventType = "COOLDOWN_STARTED",
            message = "Cooldown started for ${settings.cooldownMinutes} minutes",
            result = "Active",
            severity = HistorySeverity.INFO
        )
    }

    suspend fun onCooldownTimerExpired() {
        mutex.withLock {
            val nowMillis = timeProvider.nowMillis()
            val settings = settingsRepository.getSettings()
            val state = appStateRepository.getState()
            if (state.protectionState != ProtectionState.Cooldown) return@withLock
            val cooldownEnd = state.cooldownEndAtMillis
            if (cooldownEnd != null && nowMillis < cooldownEnd) {
                restorationScheduler.scheduleCooldownEnd(cooldownEnd)
                return@withLock
            }
            val health = permissionStatusChecker.checkHealth(
                settings.selectedDialerPackage,
                listenerConnected,
                settings.additionalTrustedPackages
            )
            completeCooldownInternal(state, nowMillis, settings, health)
        }
    }

    suspend fun endCooldownEarly() {
        mutex.withLock {
            val nowMillis = timeProvider.nowMillis()
            val settings = settingsRepository.getSettings()
            val state = appStateRepository.getState()
            if (state.protectionState != ProtectionState.Cooldown) return@withLock
            restorationScheduler.cancelCooldownEnd()
            logger.log(
                category = HistoryCategory.USER_ACTION,
                eventType = "COOLDOWN_ENDED_EARLY",
                message = "Cooldown ended early by user",
                result = "Ended",
                severity = HistorySeverity.WARNING
            )
            val health = permissionStatusChecker.checkHealth(
                settings.selectedDialerPackage,
                listenerConnected,
                settings.additionalTrustedPackages
            )
            completeCooldownInternal(state, nowMillis, settings, health, logCompleted = false)
        }
    }

    private suspend fun completeCooldownInternal(
        state: PersistedAppState,
        nowMillis: Long,
        settings: AppSettings,
        health: PermissionHealth,
        logCompleted: Boolean = true
    ): PersistedAppState {
        restorationScheduler.cancelCooldownEnd()
        val nextState = resolveIdleState(state.monitoringEnabled, settings, health)
        val updated = appStateRepository.updateState {
            it.copy(
                protectionState = nextState,
                cooldownEndAtMillis = null,
                lastLoggedCooldownBlockedAtMillis = null
            )
        }.getOrDefault(state.copy(protectionState = nextState, cooldownEndAtMillis = null))

        if (logCompleted) {
            logger.log(
                category = HistoryCategory.COOLDOWN,
                eventType = "COOLDOWN_COMPLETED",
                message = "Cooldown completed",
                result = "Resumed",
                severity = HistorySeverity.INFO
            )
        }
        return updated
    }

    suspend fun resetProgress() {
        mutex.withLock {
            val settings = settingsRepository.getSettings()
            val state = appStateRepository.getState()
            val health = permissionStatusChecker.checkHealth(
                settings.selectedDialerPackage,
                listenerConnected,
                settings.additionalTrustedPackages
            )
            val nextState = if (state.protectionState == ProtectionState.CallProgress) {
                resolveIdleState(state.monitoringEnabled, settings, health)
            } else {
                state.protectionState
            }
            appStateRepository.updateState {
                it.copy(
                    protectionState = nextState,
                    activeEvents = emptyList()
                )
            }
            logger.log(
                category = HistoryCategory.USER_ACTION,
                eventType = "PROGRESS_RESET",
                message = "Missed-call progress manually reset",
                result = "Cleared",
                activeProgressCount = 0,
                severity = HistorySeverity.INFO
            )
        }
    }

    suspend fun setMonitoringEnabled(enabled: Boolean) {
        mutex.withLock {
            val settings = settingsRepository.getSettings()
            val state = appStateRepository.getState()
            val health = permissionStatusChecker.checkHealth(
                settings.selectedDialerPackage,
                listenerConnected,
                settings.additionalTrustedPackages
            )

            if (!enabled) {
                if (state.protectionState == ProtectionState.EmergencyRinging && state.emergencySession != null) {
                    performRestorationInternal(state.emergencySession!!.sessionId, isManualEnd = true)
                }
                restorationScheduler.cancelCooldownEnd()
                appStateRepository.updateState {
                    it.copy(
                        monitoringEnabled = false,
                        protectionState = ProtectionState.ProtectionOff,
                        activeEvents = emptyList(),
                        cooldownEndAtMillis = null
                    )
                }
                protectionService.stop()
                emergencyNotifier.dismissProtectionStatusNotification()
                logger.log(
                    category = HistoryCategory.USER_ACTION,
                    eventType = "PROTECTION_DISABLED",
                    message = "Protection turned off",
                    result = "Off",
                    severity = HistorySeverity.INFO
                )
            } else if (!settings.setupCompleted || !AlertPolicy.setupEssentialsReady(health)) {
                // Setup gating: never claim protection ON before essentials exist.
                appStateRepository.updateState {
                    it.copy(
                        monitoringEnabled = false,
                        protectionState = ProtectionState.SetupRequired
                    )
                }
                logger.log(
                    category = HistoryCategory.SETUP,
                    eventType = "PROTECTION_ENABLE_BLOCKED_SETUP",
                    message = "Protection could not turn on: setup is not finished",
                    result = "Setup Required",
                    severity = HistorySeverity.WARNING
                )
            } else {
                val targetState = resolveIdleState(true, settings, health)
                appStateRepository.updateState {
                    it.copy(
                        monitoringEnabled = true,
                        protectionState = targetState,
                        lastErrorMessage = null
                    )
                }
                protectionService.start()
                logger.log(
                    category = HistoryCategory.USER_ACTION,
                    eventType = "PROTECTION_ENABLED",
                    message = "Protection enabled",
                    result = targetState.name,
                    severity = HistorySeverity.SUCCESS
                )
            }
        }
    }

    suspend fun selectDialer(packageName: String, label: String, fromSetup: Boolean = false) {
        mutex.withLock {
            val previous = settingsRepository.getSettings()
            if (packageName in previous.trustedPackages) {
                refreshHealthInternal()
                return@withLock
            }
            settingsRepository.updateSettings { current ->
                if (current.selectedDialerPackage.isNullOrBlank()) {
                    current.copy(
                        selectedDialerPackage = packageName,
                        selectedDialerLabel = label
                    )
                } else {
                    current.copy(
                        additionalTrustedPackages = current.additionalTrustedPackages + packageName,
                        additionalTrustedLabels = current.additionalTrustedLabels + (packageName to label)
                    )
                }
            }
            logger.log(
                category = if (fromSetup) HistoryCategory.SETUP else HistoryCategory.SETTING,
                eventType = "CALL_SOURCE_SELECTED",
                message = "Call source selected: $label",
                result = "Selected",
                sourcePackage = packageName,
                severity = HistorySeverity.SUCCESS
            )
            refreshHealthInternal()
        }
    }

    suspend fun toggleDialerSource(packageName: String, label: String, fromSetup: Boolean = false) {
        mutex.withLock {
            val current = settingsRepository.getSettings()
            val isCurrentlySelected = packageName in current.trustedPackages
            if (!isCurrentlySelected) {
                settingsRepository.updateSettings { settings ->
                    if (settings.selectedDialerPackage.isNullOrBlank()) {
                        settings.copy(
                            selectedDialerPackage = packageName,
                            selectedDialerLabel = label
                        )
                    } else {
                        settings.copy(
                            additionalTrustedPackages = settings.additionalTrustedPackages + packageName,
                            additionalTrustedLabels = settings.additionalTrustedLabels + (packageName to label)
                        )
                    }
                }
                logger.log(
                    category = if (fromSetup) HistoryCategory.SETUP else HistoryCategory.SETTING,
                    eventType = "CALL_SOURCE_ADDED",
                    message = "Call source added: $label",
                    result = "Added",
                    sourcePackage = packageName,
                    severity = HistorySeverity.SUCCESS
                )
            } else {
                settingsRepository.updateSettings { settings ->
                    if (settings.selectedDialerPackage == packageName) {
                        val nextPrimaryPkg = settings.additionalTrustedPackages
                            .filter { it.isNotBlank() && it != packageName }
                            .sorted()
                            .firstOrNull()
                        val nextPrimaryLabel = nextPrimaryPkg?.let { settings.additionalTrustedLabels[it] ?: it }
                        settings.copy(
                            selectedDialerPackage = nextPrimaryPkg,
                            selectedDialerLabel = nextPrimaryLabel,
                            additionalTrustedPackages = settings.additionalTrustedPackages - packageName - setOfNotNull(nextPrimaryPkg),
                            additionalTrustedLabels = settings.additionalTrustedLabels - packageName - setOfNotNull(nextPrimaryPkg)
                        )
                    } else {
                        settings.copy(
                            additionalTrustedPackages = settings.additionalTrustedPackages - packageName,
                            additionalTrustedLabels = settings.additionalTrustedLabels - packageName
                        )
                    }
                }
                logger.log(
                    category = if (fromSetup) HistoryCategory.SETUP else HistoryCategory.SETTING,
                    eventType = "CALL_SOURCE_REMOVED",
                    message = "Call source removed: $label",
                    result = "Removed",
                    sourcePackage = packageName,
                    severity = HistorySeverity.INFO
                )
            }
            refreshHealthInternal()
        }
    }

    suspend fun completeSetup(enableMonitoring: Boolean) {
        mutex.withLock {
            val current = settingsRepository.getSettings()
            val health = permissionStatusChecker.checkHealth(
                current.selectedDialerPackage,
                listenerConnected,
                current.additionalTrustedPackages
            )
            if (!AlertPolicy.setupEssentialsReady(health)) {
                // Setup gating: do not mark setup complete or claim protection
                // while a required permission / phone app is missing.
                appStateRepository.updateState {
                    it.copy(
                        monitoringEnabled = false,
                        protectionState = ProtectionState.SetupRequired
                    )
                }
                logger.log(
                    category = HistoryCategory.SETUP,
                    eventType = "SETUP_INCOMPLETE_BLOCKED",
                    message = "Setup not finished: a required step is still missing",
                    result = "Setup Required",
                    severity = HistorySeverity.WARNING
                )
                return@withLock
            }
            val settings = settingsRepository.updateSettings {
                it.copy(setupCompleted = true)
            }.getOrDefault(current.copy(setupCompleted = true))
            val targetState = resolveIdleState(enableMonitoring, settings, health)
            appStateRepository.updateState {
                it.copy(
                    monitoringEnabled = enableMonitoring,
                    protectionState = targetState,
                    lastErrorMessage = null
                )
            }
            if (enableMonitoring) {
                protectionService.start()
            } else {
                protectionService.stop()
            }
            logger.log(
                category = HistoryCategory.SETUP,
                eventType = "SETUP_COMPLETED",
                message = "Setup completed (${settings.missedCallsRequired} missed calls in ${settings.detectionWindowMinutes}m)",
                result = targetState.name,
                sourcePackage = settings.selectedDialerPackage,
                severity = HistorySeverity.SUCCESS
            )
        }
    }

    suspend fun updateSettings(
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
        mutex.withLock {
            val prev = settingsRepository.getSettings()
            val updated = settingsRepository.updateSettings { current ->
                current.copy(
                    missedCallsRequired = missedCallsRequired ?: current.missedCallsRequired,
                    detectionWindowMinutes = detectionWindowMinutes ?: current.detectionWindowMinutes,
                    emergencyRingDurationMinutes = emergencyRingDurationMinutes ?: current.emergencyRingDurationMinutes,
                    cooldownMinutes = cooldownMinutes ?: current.cooldownMinutes,
                    restorePreviousMode = restorePreviousMode ?: current.restorePreviousMode,
                    historyRetentionDays = if (updateHistoryRetention) historyRetentionDays else current.historyRetentionDays,
                    appLanguageTag = if (updateAppLanguage) appLanguageTag else current.appLanguageTag,
                    escalationAlertEnabled = escalationAlertEnabled ?: current.escalationAlertEnabled,
                    escalationGentleMode = escalationGentleMode ?: current.escalationGentleMode,
                    healthAlertsEnabled = healthAlertsEnabled ?: current.healthAlertsEnabled
                )
            }.getOrDefault(prev)

            if (prev.missedCallsRequired != updated.missedCallsRequired) {
                logSettingChange("Missed calls required", "${prev.missedCallsRequired}", "${updated.missedCallsRequired}")
            }
            if (prev.detectionWindowMinutes != updated.detectionWindowMinutes) {
                logSettingChange("Detection window", "${prev.detectionWindowMinutes} min", "${updated.detectionWindowMinutes} min")
            }
            if (prev.emergencyRingDurationMinutes != updated.emergencyRingDurationMinutes) {
                val oldVal = if (prev.emergencyRingDurationMinutes == 0) "Until manually ended" else "${prev.emergencyRingDurationMinutes} min"
                val newVal = if (updated.emergencyRingDurationMinutes == 0) "Until manually ended" else "${updated.emergencyRingDurationMinutes} min"
                logSettingChange("Emergency ring duration", oldVal, newVal)
            }
            if (prev.cooldownMinutes != updated.cooldownMinutes) {
                val oldVal = if (prev.cooldownMinutes <= 0) "Off (No cooldown)" else "${prev.cooldownMinutes} min"
                val newVal = if (updated.cooldownMinutes <= 0) "Off (No cooldown)" else "${updated.cooldownMinutes} min"
                logSettingChange("Cooldown duration", oldVal, newVal)
            }
            if (prev.restorePreviousMode != updated.restorePreviousMode) {
                logSettingChange("Restore previous mode", "${prev.restorePreviousMode}", "${updated.restorePreviousMode}")
            }
            if (prev.historyRetentionDays != updated.historyRetentionDays) {
                val oldVal = prev.historyRetentionDays?.let { "$it days" } ?: "Forever"
                val newVal = updated.historyRetentionDays?.let { "$it days" } ?: "Forever"
                logSettingChange("History retention", oldVal, newVal)
            }
            if (prev.appLanguageTag != updated.appLanguageTag) {
                val oldVal = prev.appLanguageTag ?: "System default"
                val newVal = updated.appLanguageTag ?: "System default"
                logSettingChange("App language", oldVal, newVal)
            }

            val currentState = appStateRepository.getState()
            // Content changed: update the quiet Protection note once
            // (notifier policy blocks same-content reposts; LOW/silent
            // channel never pops up). No change = no post at all.
            if (currentState.monitoringEnabled &&
                (prev.missedCallsRequired != updated.missedCallsRequired ||
                    prev.detectionWindowMinutes != updated.detectionWindowMinutes)
            ) {
                emergencyNotifier.showProtectionStatusNotification(
                    updated.missedCallsRequired, updated.detectionWindowMinutes
                )
            }
            if (updated.cooldownMinutes <= 0 && currentState.protectionState == ProtectionState.Cooldown) {
                val health = permissionStatusChecker.checkHealth(
                    updated.selectedDialerPackage,
                    listenerConnected,
                    updated.additionalTrustedPackages
                )
                completeCooldownInternal(
                    state = currentState,
                    nowMillis = timeProvider.nowMillis(),
                    settings = updated,
                    health = health,
                    logCompleted = false
                )
            }
        }
    }

    private suspend fun logSettingChange(settingName: String, oldVal: String, newVal: String) {
        logger.log(
            category = HistoryCategory.SETTING,
            eventType = "SETTING_CHANGED",
            message = "Updated $settingName: $oldVal → $newVal",
            result = "Saved",
            reason = "$settingName changed from $oldVal to $newVal",
            severity = HistorySeverity.INFO
        )
    }

    suspend fun refreshPermissionAndDialerHealth(): PermissionHealth = mutex.withLock {
        refreshHealthInternal()
    }

    private suspend fun refreshHealthInternal(): PermissionHealth {
        val nowMillis = timeProvider.nowMillis()
        var state = appStateRepository.getState()
        val settings = autoCorrectTelecomSelectionIfNeeded(
            settings = settingsRepository.getSettings(),
            observedPackages = state.observedCandidatePackages
        )
        val health = permissionStatusChecker.checkHealth(
            settings.selectedDialerPackage,
            listenerConnected,
            settings.additionalTrustedPackages
        )

        // DND auto-correct: restore left DND on although it was off before
        // the emergency/test -> turn it back off and tell the user. Only
        // when no emergency is ringing (filter ALL is applied then anyway).
        val expectedFilter = state.expectedInterruptionFilterAfterRestore
        if (expectedFilter == InterruptionFilterState.ALL &&
            state.protectionState != ProtectionState.EmergencyRinging &&
            state.protectionState != ProtectionState.EmergencyStarting &&
            state.protectionState != ProtectionState.Restoring &&
            ringerController.hasDndPolicyAccess() &&
            ringerController.getCurrentInterruptionFilter() !=
            InterruptionFilterState.ALL &&
            ringerController.getCurrentInterruptionFilter() !=
            InterruptionFilterState.UNKNOWN
        ) {
            val corrected = ringerController.correctInterruptionFilter(
                InterruptionFilterState.ALL
            )
            logger.log(
                category = HistoryCategory.RESTORATION,
                eventType = if (corrected) "DND_AUTO_CORRECTED" else "DND_AUTO_CORRECT_FAILED",
                message = if (corrected) {
                    "Do Not Disturb was left on after ringing; turned it back off"
                } else {
                    "Do Not Disturb is on but was off before ringing; " +
                        "could not turn it off automatically"
                },
                result = if (corrected) "Corrected" else "Failed",
                reason = state.lastRestoreDiagnostic,
                severity = if (corrected) HistorySeverity.WARNING else HistorySeverity.ERROR
            )
            if (!corrected) {
                emergencyNotifier.showHealthAttentionNotification()
            }
        }

        val missingItems = buildList {
            if (!health.notificationAccessGranted) add("NOTIFICATION_ACCESS")
            if (!health.dndAccessGranted) add("DND_ACCESS")
            if (settings.selectedDialerPackage.isNullOrBlank()) {
                add("DIALER_MISSING")
            } else if (!health.selectedDialerInstalled) {
                add("DIALER_UNAVAILABLE:${settings.selectedDialerPackage}")
            }
            if (!health.postNotificationsGranted) add("NOTIFICATIONS_OFF")
            if (!health.urgentChannelEnabled) add("URGENT_CHANNEL_OFF")
            if (!health.batteryOptimizationIgnored) add("BATTERY_RESTRICTED")
        }
        // Watchdog: protection ON but listener unbound or battery revoked ->
        // try to heal (rebind + FGS restart); health notification below
        // warns the user if it stays broken.
        if (ProtectionServicePolicy.shouldRunForegroundService(
                settings.setupCompleted, state.monitoringEnabled
            ) && (!health.listenerConnected || !health.batteryOptimizationIgnored ||
                !health.postNotificationsGranted || !health.urgentChannelEnabled)
        ) {
            protectionService.requestListenerRebind()
            protectionService.start()
        }
        val healthIssues = AlertPolicy.healthIssues(health)
        val signature = AlertPolicy.signature(healthIssues)
        if (AlertPolicy.shouldNotifyHealth(
                settings, healthIssues, state.lastLoggedMissingHealthSignature
            )
        ) {
            emergencyNotifier.showHealthAttentionNotification()
        }

        if (missingItems.isNotEmpty()) {
            if (settings.setupCompleted && state.lastLoggedMissingHealthSignature != signature) {
                if (!health.notificationAccessGranted) {
                    logger.log(
                        category = HistoryCategory.PERMISSION,
                        eventType = "NOTIFICATION_ACCESS_REVOKED",
                        message = "Notification access is missing or revoked",
                        result = "Missing",
                        severity = HistorySeverity.WARNING
                    )
                }
                if (!health.postNotificationsGranted || !health.urgentChannelEnabled) {
                    logger.log(
                        category = HistoryCategory.PERMISSION,
                        eventType = if (!health.postNotificationsGranted) {
                            "NOTIFICATIONS_OFF"
                        } else {
                            "URGENT_CHANNEL_OFF"
                        },
                        message = if (!health.postNotificationsGranted) {
                            "Notifications are off for UrgentCall: urgent " +
                                "popup and Protection note cannot show"
                        } else {
                            "Urgent alerts channel is off: urgent popup " +
                                "cannot show"
                        },
                        result = "Missing",
                        severity = HistorySeverity.WARNING
                    )
                }
                if (!health.dndAccessGranted) {
                    logger.log(
                        category = HistoryCategory.PERMISSION,
                        eventType = "DND_ACCESS_REVOKED",
                        message = "Do Not Disturb access is missing or revoked",
                        result = "Missing",
                        severity = HistorySeverity.WARNING
                    )
                }
                if (!settings.selectedDialerPackage.isNullOrBlank() && !health.selectedDialerInstalled) {
                    logger.log(
                        category = HistoryCategory.PERMISSION,
                        eventType = "CALL_SOURCE_UNAVAILABLE",
                        message = "Call source needs attention (${settings.selectedDialerPackage})",
                        result = "Unavailable",
                        sourcePackage = settings.selectedDialerPackage,
                        severity = HistorySeverity.WARNING
                    )
                }
                appStateRepository.updateState {
                    it.copy(lastLoggedMissingHealthSignature = signature)
                }
            }

            if (state.protectionState != ProtectionState.EmergencyRinging &&
                state.protectionState != ProtectionState.Restoring &&
                state.protectionState != ProtectionState.ProtectionOff
            ) {
                appStateRepository.updateState {
                    it.copy(protectionState = ProtectionState.SetupRequired)
                }
            }
        } else if (healthIssues.isNotEmpty()) {
            // Essentials fine but battery restricted: warn once per change.
            if (state.lastLoggedMissingHealthSignature != AlertPolicy.signature(healthIssues)) {
                appStateRepository.updateState {
                    it.copy(lastLoggedMissingHealthSignature = AlertPolicy.signature(healthIssues))
                }
            }
        } else {
            emergencyNotifier.dismissPermissionAttentionNotification()
            if (!state.lastLoggedMissingHealthSignature.isNullOrBlank()) {
                logger.log(
                    category = HistoryCategory.PERMISSION,
                    eventType = "PERMISSIONS_HEALTHY",
                    message = "Required permissions and call source verified",
                    result = "Granted",
                    sourcePackage = settings.selectedDialerPackage,
                    severity = HistorySeverity.SUCCESS
                )
            }
            if (state.protectionState == ProtectionState.SetupRequired && settings.setupCompleted) {
                val targetState = resolveIdleState(state.monitoringEnabled, settings, health)
                appStateRepository.updateState {
                    it.copy(
                        protectionState = targetState,
                        lastLoggedMissingHealthSignature = null
                    )
                }
            } else if (state.lastLoggedMissingHealthSignature != null) {
                appStateRepository.updateState {
                    it.copy(lastLoggedMissingHealthSignature = null)
                }
            }
        }

        // Also resolve expired rolling events when UI refreshes
        val windowCutoff = nowMillis - settings.detectionWindowMinutes * 60_000L
        val validActive = state.activeEvents.filter {
            it.timestampMillis >= windowCutoff && it.timestampMillis <= nowMillis + MAX_FUTURE_SKEW_MILLIS
        }
        if (validActive.size != state.activeEvents.size) {
            state = appStateRepository.getState()
            val newState = if (validActive.isEmpty() && state.protectionState == ProtectionState.CallProgress) {
                resolveIdleState(state.monitoringEnabled, settings, health)
            } else state.protectionState
            appStateRepository.updateState {
                it.copy(activeEvents = validActive, protectionState = newState)
            }
        }

        return health
    }

    suspend fun onStateRecovery(source: String, startProtectionService: Boolean = true) {
        mutex.withLock {
            val nowMillis = timeProvider.nowMillis()
            var state = appStateRepository.getState()
            val settings = autoCorrectTelecomSelectionIfNeeded(
                settings = settingsRepository.getSettings(),
                observedPackages = state.observedCandidatePackages
            )
            val health = permissionStatusChecker.checkHealth(
                settings.selectedDialerPackage,
                listenerConnected,
                settings.additionalTrustedPackages
            )

            // PERF: the foreground service itself calls onStateRecovery;
            // starting it again from here looped forever (start ->
            // recovery -> start), spamming SystemUI/binder/CPU and
            // slowing the whole phone (2026-12-28). FGS passes false.
            if (startProtectionService &&
                ProtectionServicePolicy.shouldRunForegroundService(
                    settings.setupCompleted, state.monitoringEnabled
                )
            ) {
                protectionService.start()
                protectionService.requestListenerRebind()
            }
            // 1. Clean expired deduplication records & expired rolling-window events
            val prunedDedup = deduplicator.pruneOnly(state.processedNotifications, nowMillis)
            val windowCutoff = nowMillis - settings.detectionWindowMinutes * 60_000L
            val validEvents = state.activeEvents.filter {
                it.timestampMillis >= windowCutoff && it.timestampMillis <= nowMillis + MAX_FUTURE_SKEW_MILLIS
            }
            val cleanedAnything = prunedDedup.size != state.processedNotifications.size ||
                validEvents.size != state.activeEvents.size

            if (cleanedAnything) {
                state = appStateRepository.updateState {
                    it.copy(
                        processedNotifications = prunedDedup,
                        activeEvents = validEvents
                    )
                }.getOrDefault(state)
            }

            // 2. Check active emergency session
            val session = state.emergencySession
            if (state.protectionState == ProtectionState.EmergencyRinging ||
                state.protectionState == ProtectionState.EmergencyStarting ||
                state.protectionState == ProtectionState.Restoring
            ) {
                if (session == null) {
                    val fallbackState = resolveIdleState(state.monitoringEnabled, settings, health)
                    appStateRepository.updateState { it.copy(protectionState = fallbackState) }
                    logger.log(
                        category = HistoryCategory.RECOVERY,
                        eventType = "RECOVERY_ORPHANED_EMERGENCY",
                        message = "Cleared incomplete emergency state after $source",
                        result = fallbackState.name,
                        severity = HistorySeverity.WARNING
                    )
                    return@withLock
                }

                if (!session.appChangedModeSuccessfully) {
                    val fallbackState = resolveIdleState(state.monitoringEnabled, settings, health)
                    appStateRepository.updateState {
                        it.copy(protectionState = fallbackState, emergencySession = null)
                    }
                    logger.log(
                        category = HistoryCategory.RECOVERY,
                        eventType = "RECOVERY_INCOMPLETE_START",
                        message = "Cleared incomplete emergency start after $source",
                        result = fallbackState.name,
                        emergencySessionId = session.sessionId,
                        severity = HistorySeverity.WARNING
                    )
                    return@withLock
                }

                val plannedEnd = session.plannedEndAtMillis
                if (plannedEnd != null && nowMillis >= plannedEnd) {
                    logger.log(
                        category = HistoryCategory.RECOVERY,
                        eventType = "RECOVERY_EXPIRED_EMERGENCY",
                        message = "Expired emergency session detected during $source; evaluating safe restoration",
                        result = "Restoring",
                        emergencySessionId = session.sessionId,
                        severity = HistorySeverity.INFO
                    )
                    performRestorationInternal(session.sessionId, isManualEnd = false)
                    return@withLock
                } else {
                    if (plannedEnd != null) {
                        restorationScheduler.scheduleEmergencyEnd(session.sessionId, plannedEnd)
                    }
                    // Swipe = never again this session: recovery must
                    // not bring the urgent popup back.
                    if (!session.alertDismissed) {
                        emergencyNotifier.showEmergencyActiveNotification(
                            session, settings.missedCallsRequired
                        )
                    }
                    logger.log(
                        category = HistoryCategory.RECOVERY,
                        eventType = "RECOVERY_ACTIVE_EMERGENCY",
                        message = "Recovered active emergency ringing session ($source)",
                        result = "Active",
                        emergencySessionId = session.sessionId,
                        severity = HistorySeverity.INFO
                    )
                    return@withLock
                }
            }

            // 3. Check cooldown
            if (state.protectionState == ProtectionState.Cooldown) {
                val cooldownEnd = state.cooldownEndAtMillis
                if (settings.cooldownMinutes <= 0 || cooldownEnd == null || nowMillis >= cooldownEnd) {
                    completeCooldownInternal(state, nowMillis, settings, health)
                } else {
                    restorationScheduler.scheduleCooldownEnd(cooldownEnd)
                }
            }

            // 4. Refresh permission & dialer health
            refreshHealthInternal()

            // 5. Ensure CallProgress returns to Ready if all events expired
            val refreshed = appStateRepository.getState()
            if (refreshed.protectionState == ProtectionState.CallProgress && refreshed.activeEvents.isEmpty()) {
                val idleState = resolveIdleState(refreshed.monitoringEnabled, settings, health)
                appStateRepository.updateState { it.copy(protectionState = idleState) }
            }
        }
    }

    /** Remember DND state a test restore must leave behind (watchdog). */
    suspend fun recordExpectedFilterAfterRestore(
        filter: InterruptionFilterState,
        diagnostic: String?
    ) {
        mutex.withLock {
            appStateRepository.updateState {
                it.copy(
                    expectedInterruptionFilterAfterRestore = filter,
                    lastRestoreDiagnostic = diagnostic
                )
            }
        }
    }

    suspend fun recordTestStarted(): RingerModeState = mutex.withLock {
        val current = ringerController.getCurrentRingerMode()
        logger.log(
            category = HistoryCategory.TEST,
            eventType = "TEST_STARTED",
            message = "Protection test started (captured mode: ${current.displayName})",
            result = "Started",
            previousMode = current,
            severity = HistorySeverity.INFO
        )
        current
    }

    suspend fun recordTestStep(
        eventType: String,
        message: String,
        result: String,
        previousMode: RingerModeState? = null,
        resultingMode: RingerModeState? = null,
        reason: String? = null,
        severity: HistorySeverity = HistorySeverity.INFO,
        markTestFailed: Boolean = false
    ) {
        mutex.withLock {
            logger.log(
                category = HistoryCategory.TEST,
                eventType = eventType,
                message = message,
                result = result,
                reason = reason,
                previousMode = previousMode,
                resultingMode = resultingMode,
                severity = severity
            )
            if (markTestFailed) {
                appStateRepository.updateState {
                    it.copy(lastTestFailedReason = reason ?: message)
                }
            } else if (eventType == "TEST_PASSED") {
                appStateRepository.updateState {
                    it.copy(lastTestFailedReason = null)
                }
            }
        }
    }

    suspend fun clearTestFailureWarning() {
        mutex.withLock {
            appStateRepository.updateState { it.copy(lastTestFailedReason = null) }
        }
    }

    suspend fun clearErrorState() {
        mutex.withLock {
            val settings = settingsRepository.getSettings()
            val state = appStateRepository.getState()
            val health = permissionStatusChecker.checkHealth(
                settings.selectedDialerPackage,
                listenerConnected,
                settings.additionalTrustedPackages
            )
            val next = resolveIdleState(state.monitoringEnabled, settings, health)
            appStateRepository.updateState {
                it.copy(
                    protectionState = next,
                    lastErrorMessage = null
                )
            }
        }
    }

    private suspend fun transitionToSetupRequiredIfNeeded(
        state: PersistedAppState,
        health: PermissionHealth
    ): PersistedAppState {
        val sig = buildList {
            if (!health.notificationAccessGranted) add("NOTIFICATION_ACCESS")
            if (!health.dndAccessGranted) add("DND_ACCESS")
            if (health.selectedDialerPackage.isNullOrBlank()) add("DIALER_MISSING")
            else if (!health.selectedDialerInstalled) add("DIALER_UNAVAILABLE:${health.selectedDialerPackage}")
        }.joinToString(",")

        if (state.lastLoggedMissingHealthSignature != sig) {
            logger.log(
                category = HistoryCategory.PERMISSION,
                eventType = "SETUP_REQUIRED_PERMISSION_MISSING",
                message = "Protection paused: required access or call source missing ($sig)",
                result = "Setup Required",
                severity = HistorySeverity.WARNING
            )
            emergencyNotifier.showPermissionAttentionNotification()
        }

        return appStateRepository.updateState {
            it.copy(
                protectionState = ProtectionState.SetupRequired,
                lastLoggedMissingHealthSignature = sig
            )
        }.getOrDefault(state.copy(protectionState = ProtectionState.SetupRequired))
    }

    private fun resolveIdleState(
        monitoringEnabled: Boolean,
        settings: AppSettings,
        health: PermissionHealth
    ): ProtectionState {
        return when {
            !settings.setupCompleted || !health.isFullyConfigured -> ProtectionState.SetupRequired
            !monitoringEnabled -> ProtectionState.ProtectionOff
            else -> ProtectionState.Ready
        }
    }

    private suspend fun autoCorrectTelecomSelectionIfNeeded(
        settings: AppSettings,
        observedPackages: Set<String>,
        preferredPackage: String? = null
    ): AppSettings {
        val hasTelecomPrimary = settings.selectedDialerPackage == AndroidDialerCandidateDetector.TELECOM_FRAMEWORK_PACKAGE
        val hasTelecomExtra = AndroidDialerCandidateDetector.TELECOM_FRAMEWORK_PACKAGE in settings.additionalTrustedPackages
        if (!hasTelecomPrimary && !hasTelecomExtra) {
            return settings
        }
        val candidates = dialerDetector.findCandidateDialers(observedPackages)
            .filter {
                it.isInstalled &&
                    it.packageName != AndroidDialerCandidateDetector.TELECOM_FRAMEWORK_PACKAGE &&
                    !AndroidDialerCandidateDetector.isWhatsAppPackage(it.packageName)
            }
        val replacement = if (!preferredPackage.isNullOrBlank() &&
            !AndroidDialerCandidateDetector.isWhatsAppPackage(preferredPackage)
        ) {
            candidates.firstOrNull { it.packageName == preferredPackage } ?: candidates.firstOrNull()
        } else {
            candidates.firstOrNull()
        }

        if (hasTelecomPrimary && replacement == null) return settings

        val updated = settingsRepository.updateSettings { current ->
            val cleanedExtras = current.additionalTrustedPackages - AndroidDialerCandidateDetector.TELECOM_FRAMEWORK_PACKAGE
            val cleanedLabels = current.additionalTrustedLabels - AndroidDialerCandidateDetector.TELECOM_FRAMEWORK_PACKAGE
            if (hasTelecomPrimary && replacement != null) {
                current.copy(
                    selectedDialerPackage = replacement.packageName,
                    selectedDialerLabel = replacement.label,
                    additionalTrustedPackages = cleanedExtras - replacement.packageName,
                    additionalTrustedLabels = cleanedLabels - replacement.packageName
                )
            } else {
                current.copy(
                    additionalTrustedPackages = cleanedExtras,
                    additionalTrustedLabels = cleanedLabels
                )
            }
        }.getOrDefault(settings)

        if (hasTelecomPrimary && replacement != null) {
            logger.log(
                category = HistoryCategory.SETTING,
                eventType = "CALL_SOURCE_AUTO_CORRECTED",
                message = "Switched call source from Phone calls to ${replacement.label}",
                result = "Updated",
                reason = "Replaced system telecom framework package with the actual dialer app",
                sourcePackage = replacement.packageName,
                severity = HistorySeverity.INFO
            )
        }
        return updated
    }

    private fun isRelevantCallRelatedSnapshot(
        snapshot: CallNotificationSnapshot,
        trustedPackages: Set<String>
    ): Boolean {
        if (snapshot.category == NotificationCallClassifier.CATEGORY_CALL ||
            snapshot.category == NotificationCallClassifier.CATEGORY_MISSED_CALL
        ) return true
        if (snapshot.channelId?.lowercase()?.contains("missed") == true) return true
        if (snapshot.packageName in trustedPackages) {
            val lowerChannel = snapshot.channelId?.lowercase().orEmpty()
            if (lowerChannel.contains("chat") || lowerChannel.contains("message")) return false
            if (AndroidDialerCandidateDetector.isWhatsAppPackage(snapshot.packageName)) {
                val combined = "${snapshot.title.orEmpty()} ${snapshot.text.orEmpty()}".lowercase()
                return lowerChannel.contains("voip") ||
                    MissedCallTextRules.matchesMissedCall(combined) ||
                    MissedCallTextRules.matchesActiveCall(combined)
            }
            return true
        }
        val combined = "${snapshot.title.orEmpty()} ${snapshot.text.orEmpty()}".lowercase()
        return combined.contains("missed") || combined.contains("verpasst")
    }

    companion object {
        private const val DIAGNOSTIC_THROTTLE_MILLIS = 60_000L
        private const val MAX_FUTURE_SKEW_MILLIS = 5 * 60_000L
        private const val DEDUP_TIME_BUCKET_MILLIS = 2_000L
        private const val MIN_REPEAT_INTERVAL_MILLIS = 5_000L
        private const val FINGERPRINT_REPEAT_INTERVAL_MILLIS = 5_000L // was 15s: fast repeats stuck at 1
        private const val SUMMARY_CHILD_SUPPRESS_MILLIS = 15_000L
    }
}
