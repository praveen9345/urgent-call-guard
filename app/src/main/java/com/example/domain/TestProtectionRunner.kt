package com.example.domain

import com.example.model.HistorySeverity
import com.example.model.RingerModeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface TestProtectionUiState {
    data object Idle : TestProtectionUiState
    data class Running(
        val originalMode: RingerModeState,
        val remainingSeconds: Int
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
    private val tickDelayMillis: Long = 1000L
) {
    private val _state = MutableStateFlow<TestProtectionUiState>(TestProtectionUiState.Idle)
    val state: StateFlow<TestProtectionUiState> = _state.asStateFlow()

    suspend fun runTest(): TestProtectionUiState {
        val originalMode = escalationEngine.recordTestStarted()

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

        try {
            for (sec in durationSeconds downTo 1) {
                _state.value = TestProtectionUiState.Running(
                    originalMode = originalMode,
                    remainingSeconds = sec
                )
                delay(tickDelayMillis)
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            safelyRestoreAfterCancel(originalMode)
            _state.value = TestProtectionUiState.Idle
            throw ce
        }

        return completeRestoration(originalMode)
    }

    suspend fun cancelAndRestore() {
        val current = _state.value
        if (current is TestProtectionUiState.Running) {
            safelyRestoreAfterCancel(current.originalMode)
            _state.value = TestProtectionUiState.Idle
        }
    }

    fun resetResult() {
        _state.value = TestProtectionUiState.Idle
    }

    private suspend fun safelyRestoreAfterCancel(originalMode: RingerModeState) {
        val currentMode = ringerController.getCurrentRingerMode()
        if (currentMode == RingerModeState.NORMAL && originalMode.isQuietMode) {
            ringerController.restoreRingerMode(originalMode)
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

    private suspend fun completeRestoration(originalMode: RingerModeState): TestProtectionUiState {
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

        return when (val restoreResult = ringerController.restoreRingerMode(originalMode)) {
            is RingerOperationResult.Success -> {
                escalationEngine.recordTestStep(
                    eventType = "TEST_RESTORED",
                    message = "Test restored Normal → ${originalMode.displayName} (verified)",
                    result = "Restored",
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
