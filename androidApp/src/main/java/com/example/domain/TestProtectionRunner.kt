package com.example.domain

import com.example.model.HistorySeverity
import com.example.model.InterruptionFilterState
import com.example.model.RingerModeState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface TestProtectionUiState {
    data object Idle : TestProtectionUiState
    data class Running(
        val originalMode: RingerModeState,
        val remainingSeconds: Int,
        val originalInterruptionFilter: InterruptionFilterState = InterruptionFilterState.UNKNOWN,
        val appliedInterruptionFilter: InterruptionFilterState = InterruptionFilterState.UNKNOWN,
        val previousRingVolume: Int = -1,
        val appliedRingVolume: Int = -1,
        val previousAlarmVolume: Int = -1,
        val appliedAlarmVolume: Int = -1
    ) : TestProtectionUiState

    data class Passed(
        val originalMode: RingerModeState,
        val detail: String
    ) : TestProtectionUiState

    data class Failed(
        val reason: String
    ) : TestProtectionUiState
}

class TestProtectionRunner(
    private val ringerController: RingerController,
    private val escalationEngine: EscalationEngine,
    private val durationSeconds: Int = 10,
    private val tickDelayMillis: Long = 1000L,
    private val soundPlayer: TestSoundPlayer = NoOpTestSoundPlayer,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val _state = MutableStateFlow<TestProtectionUiState>(TestProtectionUiState.Idle)
    val state: StateFlow<TestProtectionUiState> = _state.asStateFlow()

    // IO: ringer/DND restore settles with sleeps — never on main thread
    // (phone-hang bug 2026-12-28).
    suspend fun runTest(): TestProtectionUiState = withContext(ioDispatcher) { runTestInternal() }

    private suspend fun runTestInternal(): TestProtectionUiState {
        val originalMode = escalationEngine.recordTestStarted()
        var originalFilter = ringerController.getCurrentInterruptionFilter()
        var appliedFilter = InterruptionFilterState.UNKNOWN
        var previousRingVolume = -1
        var appliedRingVolume = -1
        var previousAlarmVolume = -1
        var appliedAlarmVolume = -1

        if (!ringerController.hasDndPolicyAccess()) {
            val reason = "Do Not Disturb access is not granted."
            escalationEngine.recordTestStep(
                eventType = "TEST_FAILED",
                message = "Protection test failed: DND access missing",
                result = "Failed",
                reason = reason,
                previousMode = originalMode,
                severity = HistorySeverity.ERROR,
                markTestFailed = true
            )
            val failed = TestProtectionUiState.Failed(reason)
            _state.value = failed
            return failed
        }

        when (val setNormalResult = ringerController.setRingerModeNormal()) {
            is RingerOperationResult.PermissionDenied -> {
                escalationEngine.recordTestStep(
                    eventType = "TEST_FAILED",
                    message = "Protection test failed: DND permission denied",
                    result = "Failed",
                    reason = setNormalResult.reason,
                    previousMode = originalMode,
                    severity = HistorySeverity.ERROR,
                    markTestFailed = true
                )
                val failed = TestProtectionUiState.Failed(setNormalResult.reason)
                _state.value = failed
                return failed
            }
            is RingerOperationResult.Failed -> {
                escalationEngine.recordTestStep(
                    eventType = "TEST_FAILED",
                    message = "Protection test failed: could not switch to Normal",
                    result = "Failed",
                    reason = setNormalResult.reason,
                    previousMode = originalMode,
                    severity = HistorySeverity.ERROR,
                    markTestFailed = true
                )
                val failed = TestProtectionUiState.Failed(setNormalResult.reason)
                _state.value = failed
                return failed
            }
            is RingerOperationResult.Success -> {
                originalFilter = setNormalResult.previousInterruptionFilter
                appliedFilter = setNormalResult.appliedInterruptionFilter
                previousRingVolume = setNormalResult.previousRingVolume
                appliedRingVolume = setNormalResult.appliedRingVolume
                previousAlarmVolume = setNormalResult.previousAlarmVolume
                appliedAlarmVolume = setNormalResult.appliedAlarmVolume
                escalationEngine.recordTestStep(
                    eventType = "TEST_NORMAL_APPLIED",
                    message = "Test switched ${originalMode.displayName} → Normal (verified)",
                    result = "Verified",
                    previousMode = originalMode,
                    resultingMode = RingerModeState.NORMAL,
                    severity = HistorySeverity.INFO
                )
            }
        }

        // Audible proof: flipping mode/volume alone makes NO sound.
        val soundStarted = runCatching { soundPlayer.start() }.getOrDefault(false)
        escalationEngine.recordTestStep(
            eventType = if (soundStarted) "TEST_SOUND_STARTED" else "TEST_SOUND_FAILED",
            message = if (soundStarted) "Test sound playing loud" else "Test sound could not start",
            result = if (soundStarted) "Playing" else "Failed",
            severity = if (soundStarted) HistorySeverity.INFO else HistorySeverity.WARNING
        )
        try {
            for (sec in durationSeconds downTo 1) {
                _state.value = TestProtectionUiState.Running(
                    originalMode = originalMode,
                    remainingSeconds = sec,
                    originalInterruptionFilter = originalFilter,
                    appliedInterruptionFilter = appliedFilter,
                    previousRingVolume = previousRingVolume,
                    appliedRingVolume = appliedRingVolume,
                    previousAlarmVolume = previousAlarmVolume,
                    appliedAlarmVolume = appliedAlarmVolume
                )
                delay(tickDelayMillis)
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            runCatching { soundPlayer.stop() }
            safelyRestoreAfterCancel(originalMode, originalFilter, appliedFilter, previousRingVolume, appliedRingVolume, previousAlarmVolume, appliedAlarmVolume)
            _state.value = TestProtectionUiState.Idle
            throw ce
        }

        runCatching { soundPlayer.stop() }
        return completeRestoration(originalMode, originalFilter, appliedFilter, previousRingVolume, appliedRingVolume, previousAlarmVolume, appliedAlarmVolume)
    }

    suspend fun cancelAndRestore() = withContext(ioDispatcher) { cancelAndRestoreInternal() }

    private suspend fun cancelAndRestoreInternal() {
        runCatching { soundPlayer.stop() }
        val current = _state.value
        if (current is TestProtectionUiState.Running) {
            safelyRestoreAfterCancel(
                current.originalMode,
                current.originalInterruptionFilter,
                current.appliedInterruptionFilter,
                current.previousRingVolume,
                current.appliedRingVolume,
                current.previousAlarmVolume,
                current.appliedAlarmVolume
            )
            _state.value = TestProtectionUiState.Idle
        }
    }

    fun resetResult() {
        _state.value = TestProtectionUiState.Idle
    }

    private suspend fun safelyRestoreAfterCancel(
        originalMode: RingerModeState,
        originalFilter: InterruptionFilterState,
        appliedFilter: InterruptionFilterState,
        previousRingVolume: Int = -1,
        appliedRingVolume: Int = -1,
        previousAlarmVolume: Int = -1,
        appliedAlarmVolume: Int = -1
    ) {
        val currentMode = ringerController.getCurrentRingerMode()
        if (currentMode == RingerModeState.NORMAL) {
            // Restore ringer + exact previous DND state (also when the phone
            // was already Normal but DND was on before the test).
            val r = ringerController.restoreRingerMode(
                targetMode = originalMode,
                targetInterruptionFilter = originalFilter,
                expectedCurrentInterruptionFilter = appliedFilter,
                previousRingVolume = previousRingVolume,
                appliedRingVolume = appliedRingVolume,
                previousAlarmVolume = previousAlarmVolume,
                appliedAlarmVolume = appliedAlarmVolume
            )
            escalationEngine.recordExpectedFilterAfterRestore(
                originalFilter,
                (r as? RingerOperationResult.Success)?.diagnostic
            )
        }
        escalationEngine.recordTestStep(
            eventType = "TEST_CANCELLED",
            message = "Protection test cancelled by user",
            result = "Cancelled",
            previousMode = RingerModeState.NORMAL,
            resultingMode = ringerController.getCurrentRingerMode(),
            severity = HistorySeverity.INFO
        )
    }

    private suspend fun completeRestoration(
        originalMode: RingerModeState,
        originalFilter: InterruptionFilterState,
        appliedFilter: InterruptionFilterState,
        previousRingVolume: Int = -1,
        appliedRingVolume: Int = -1,
        previousAlarmVolume: Int = -1,
        appliedAlarmVolume: Int = -1
    ): TestProtectionUiState {
        val modeBeforeRestore = ringerController.getCurrentRingerMode()
        if (modeBeforeRestore != RingerModeState.NORMAL) {
            val detail = "Original mode was ${originalMode.displayName}. Restoration was skipped because you changed the ringer mode manually during the test."
            escalationEngine.recordTestStep(
                eventType = "TEST_RESTORE_SKIPPED_MANUAL",
                message = "Test restoration skipped because ringer mode was changed manually",
                result = "Preserved",
                previousMode = originalMode,
                resultingMode = modeBeforeRestore,
                severity = HistorySeverity.WARNING
            )
            escalationEngine.recordTestStep(
                eventType = "TEST_PASSED",
                message = "Protection test passed (manual ringer change respected)",
                result = "Passed",
                severity = HistorySeverity.SUCCESS
            )
            val passed = TestProtectionUiState.Passed(originalMode, detail)
            _state.value = passed
            return passed
        }

        if (!originalMode.isQuietMode) {
            // Phone was already Normal, but switching may have turned DND
            // off; put the exact previous DND state back.
            val r = ringerController.restoreRingerMode(
                targetMode = originalMode,
                targetInterruptionFilter = originalFilter,
                expectedCurrentInterruptionFilter = appliedFilter,
                previousRingVolume = previousRingVolume,
                appliedRingVolume = appliedRingVolume,
                previousAlarmVolume = previousAlarmVolume,
                appliedAlarmVolume = appliedAlarmVolume
            )
            escalationEngine.recordExpectedFilterAfterRestore(
                originalFilter,
                (r as? RingerOperationResult.Success)?.diagnostic
            )
            val detail = "Phone was already in ${originalMode.displayName} mode. DND access and Normal mode verification succeeded."
            escalationEngine.recordTestStep(
                eventType = "TEST_PASSED",
                message = "Protection test passed (phone remained in Normal mode)",
                result = "Passed",
                previousMode = originalMode,
                resultingMode = RingerModeState.NORMAL,
                severity = HistorySeverity.SUCCESS
            )
            val passed = TestProtectionUiState.Passed(originalMode, detail)
            _state.value = passed
            return passed
        }

        return when (val restoreResult = ringerController.restoreRingerMode(
            targetMode = originalMode,
            targetInterruptionFilter = originalFilter,
            expectedCurrentInterruptionFilter = appliedFilter
        )) {
            is RingerOperationResult.Success -> {
                escalationEngine.recordExpectedFilterAfterRestore(
                    originalFilter, restoreResult.diagnostic
                )
                escalationEngine.recordTestStep(
                    eventType = "TEST_RESTORED",
                    message = "Test restored Normal → ${originalMode.displayName} (verified)" + when {
                        restoreResult.interruptionFilterRestored ->
                            " (${originalFilter.displayName} restored)"
                        restoreResult.interruptionFilterSkippedManualChange ->
                            " (Do Not Disturb left as you set it)"
                        else -> ""
                    },
                    result = "Restored",
                    reason = restoreResult.diagnostic,
                    previousMode = RingerModeState.NORMAL,
                    resultingMode = originalMode,
                    severity = HistorySeverity.SUCCESS
                )
                escalationEngine.recordTestStep(
                    eventType = "TEST_PASSED",
                    message = "Protection test passed",
                    result = "Passed",
                    previousMode = originalMode,
                    resultingMode = originalMode,
                    severity = HistorySeverity.SUCCESS
                )
                val passed = TestProtectionUiState.Passed(
                    originalMode = originalMode,
                    detail = "Switched ${originalMode.displayName} → Normal and safely restored ${originalMode.displayName}."
                )
                _state.value = passed
                passed
            }

            is RingerOperationResult.PermissionDenied -> {
                escalationEngine.recordTestStep(
                    eventType = "TEST_FAILED",
                    message = "Protection test failed during restoration",
                    result = "Failed",
                    reason = restoreResult.reason,
                    previousMode = RingerModeState.NORMAL,
                    severity = HistorySeverity.ERROR,
                    markTestFailed = true
                )
                val failed = TestProtectionUiState.Failed(restoreResult.reason)
                _state.value = failed
                failed
            }

            is RingerOperationResult.Failed -> {
                escalationEngine.recordExpectedFilterAfterRestore(
                    originalFilter, restoreResult.reason
                )
                escalationEngine.recordTestStep(
                    eventType = "TEST_FAILED",
                    message = "Protection test failed during restoration",
                    result = "Failed",
                    reason = restoreResult.reason,
                    previousMode = RingerModeState.NORMAL,
                    severity = HistorySeverity.ERROR,
                    markTestFailed = true
                )
                val failed = TestProtectionUiState.Failed(restoreResult.reason)
                _state.value = failed
                failed
            }
        }
    }
}
