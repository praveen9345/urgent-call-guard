package com.example.domain

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import com.example.model.InterruptionFilterState
import com.example.model.RingerModeState
import android.os.SystemClock

sealed interface RingerOperationResult {
    data class Success(
        val previousMode: RingerModeState,
        val appliedMode: RingerModeState,
        // DND (interruption filter) before / after this operation.
        val previousInterruptionFilter: InterruptionFilterState = InterruptionFilterState.UNKNOWN,
        val appliedInterruptionFilter: InterruptionFilterState = InterruptionFilterState.UNKNOWN,
        // Restore only: true when the exact previous DND state is back in place.
        val interruptionFilterRestored: Boolean = false,
        // Restore only: true when DND was left alone because the user changed
        // it manually while the app had switched the ringer to Normal.
        val interruptionFilterSkippedManualChange: Boolean = false
    ) : RingerOperationResult

    data class PermissionDenied(val reason: String) : RingerOperationResult

    data class Failed(val reason: String) : RingerOperationResult
}

interface RingerController {
    fun getCurrentRingerMode(): RingerModeState
    fun getCurrentInterruptionFilter(): InterruptionFilterState
    fun hasDndPolicyAccess(): Boolean
    fun setRingerModeNormal(): RingerOperationResult

    /**
     * Restore [targetMode] and, when known, the exact previous DND state
     * [targetInterruptionFilter]. Setting RINGER_MODE_SILENT switches DND on
     * on many devices (Motorola included), so the filter is re-applied after
     * the ringer change. If the current filter differs from
     * [expectedCurrentInterruptionFilter] (the state right after the app
     * switched to Normal) and is not already the target, the user changed
     * DND manually and it is left untouched.
     */
    fun restoreRingerMode(
        targetMode: RingerModeState,
        targetInterruptionFilter: InterruptionFilterState = InterruptionFilterState.UNKNOWN,
        expectedCurrentInterruptionFilter: InterruptionFilterState = InterruptionFilterState.UNKNOWN
    ): RingerOperationResult
}

class AndroidRingerController(
    context: Context
) : RingerController {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    override fun getCurrentRingerMode(): RingerModeState {
        return runCatching {
            when (audioManager.ringerMode) {
                AudioManager.RINGER_MODE_SILENT -> RingerModeState.SILENT
                AudioManager.RINGER_MODE_VIBRATE -> RingerModeState.VIBRATE
                AudioManager.RINGER_MODE_NORMAL -> RingerModeState.NORMAL
                else -> RingerModeState.UNKNOWN
            }
        }.getOrDefault(RingerModeState.UNKNOWN)
    }

    override fun getCurrentInterruptionFilter(): InterruptionFilterState {
        return runCatching {
            when (notificationManager.currentInterruptionFilter) {
                NotificationManager.INTERRUPTION_FILTER_ALL -> InterruptionFilterState.ALL
                NotificationManager.INTERRUPTION_FILTER_PRIORITY -> InterruptionFilterState.PRIORITY
                NotificationManager.INTERRUPTION_FILTER_NONE -> InterruptionFilterState.NONE
                NotificationManager.INTERRUPTION_FILTER_ALARMS -> InterruptionFilterState.ALARMS
                else -> InterruptionFilterState.UNKNOWN
            }
        }.getOrDefault(InterruptionFilterState.UNKNOWN)
    }

    private fun settle() {
        runCatching { SystemClock.sleep(SETTLE_MILLIS) }
    }

    override fun hasDndPolicyAccess(): Boolean {
        return runCatching { notificationManager.isNotificationPolicyAccessGranted }
            .getOrDefault(false)
    }

    override fun setRingerModeNormal(): RingerOperationResult {
        if (!hasDndPolicyAccess()) {
            return RingerOperationResult.PermissionDenied(
                "Notification Policy (DND) access is not granted."
            )
        }
        val previous = getCurrentRingerMode()
        val previousFilter = getCurrentInterruptionFilter()
        return try {
            audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
            // DND left on would still silence the next call: lift it too.
            // Previous filter is captured above and restored afterwards.
            if (previousFilter != InterruptionFilterState.ALL &&
                previousFilter != InterruptionFilterState.UNKNOWN
            ) {
                runCatching {
                    notificationManager.setInterruptionFilter(
                        NotificationManager.INTERRUPTION_FILTER_ALL
                    )
                }
            }
            settle()
            val verified = getCurrentRingerMode()
            if (verified == RingerModeState.NORMAL) {
                RingerOperationResult.Success(
                    previousMode = previous,
                    appliedMode = RingerModeState.NORMAL,
                    previousInterruptionFilter = previousFilter,
                    appliedInterruptionFilter = getCurrentInterruptionFilter()
                )
            } else {
                RingerOperationResult.Failed(
                    "Device or manufacturer policy refused switching ringer to Normal (current: ${verified.displayName})."
                )
            }
        } catch (se: SecurityException) {
            RingerOperationResult.PermissionDenied(
                se.message ?: "SecurityException while switching ringer to Normal."
            )
        } catch (ex: Exception) {
            RingerOperationResult.Failed(
                ex.message ?: "Unexpected error while switching ringer to Normal."
            )
        }
    }

    override fun restoreRingerMode(
        targetMode: RingerModeState,
        targetInterruptionFilter: InterruptionFilterState,
        expectedCurrentInterruptionFilter: InterruptionFilterState
    ): RingerOperationResult {
        if (!hasDndPolicyAccess()) {
            return RingerOperationResult.PermissionDenied(
                "Notification Policy (DND) access was revoked before restoration."
            )
        }
        val targetAndroidMode = when (targetMode) {
            RingerModeState.SILENT -> AudioManager.RINGER_MODE_SILENT
            RingerModeState.VIBRATE -> AudioManager.RINGER_MODE_VIBRATE
            RingerModeState.NORMAL -> AudioManager.RINGER_MODE_NORMAL
            RingerModeState.UNKNOWN -> {
                return RingerOperationResult.Failed("Cannot restore unknown previous ringer mode.")
            }
        }
        val targetAndroidFilter = when (targetInterruptionFilter) {
            InterruptionFilterState.ALL -> NotificationManager.INTERRUPTION_FILTER_ALL
            InterruptionFilterState.PRIORITY -> NotificationManager.INTERRUPTION_FILTER_PRIORITY
            InterruptionFilterState.NONE -> NotificationManager.INTERRUPTION_FILTER_NONE
            InterruptionFilterState.ALARMS -> NotificationManager.INTERRUPTION_FILTER_ALARMS
            InterruptionFilterState.UNKNOWN -> null
        }
        val current = getCurrentRingerMode()
        val currentFilter = getCurrentInterruptionFilter()
        // Manual DND change while we held the ringer at Normal: respect it.
        val manualFilterChange = targetAndroidFilter != null &&
            targetInterruptionFilter != InterruptionFilterState.ALL &&
            expectedCurrentInterruptionFilter != InterruptionFilterState.UNKNOWN &&
            currentFilter != expectedCurrentInterruptionFilter &&
            currentFilter != targetInterruptionFilter
        return try {
            // Ringer and DND are linked on Android: setting Silent can switch
            // DND on, setting filter ALL can flip the ringer back. Converge
            // with a bounded loop, filter applied after the ringer change.
            // Zen/ringer linkage applies ASYNCHRONOUSLY on Motorola: an
            // immediate read-back shows the old filter, the loop exited,
            // then DND switched itself on. Settle between attempts and
            // verify both values after the system has applied them.
            var converged = false
            repeat(6) {
                if (converged) return@repeat
                if (getCurrentRingerMode() != targetMode) {
                    audioManager.ringerMode = targetAndroidMode
                }
                settle()
                if (targetAndroidFilter != null && !manualFilterChange &&
                    getCurrentInterruptionFilter() != targetInterruptionFilter
                ) {
                    notificationManager.setInterruptionFilter(targetAndroidFilter)
                    settle()
                }
                converged = getCurrentRingerMode() == targetMode &&
                    (targetAndroidFilter == null || manualFilterChange ||
                        getCurrentInterruptionFilter() == targetInterruptionFilter)
            }
            if (!converged && targetMode == RingerModeState.SILENT &&
                targetInterruptionFilter == InterruptionFilterState.ALL && !manualFilterChange
            ) {
                // Last resort for Silent-without-DND: mute the ring stream
                // (volume-key path) instead of ringerMode, which is what
                // triggers zen mode on some OEMs.
                runCatching {
                    notificationManager.setInterruptionFilter(
                        NotificationManager.INTERRUPTION_FILTER_ALL
                    )
                    settle()
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_RING, AudioManager.ADJUST_MUTE, 0
                    )
                    settle()
                }
            }
            val verified = getCurrentRingerMode()
            if (verified == targetMode) {
                val finalFilter = getCurrentInterruptionFilter()
                RingerOperationResult.Success(
                    previousMode = current,
                    appliedMode = targetMode,
                    previousInterruptionFilter = currentFilter,
                    appliedInterruptionFilter = finalFilter,
                    interruptionFilterRestored = targetAndroidFilter != null &&
                        !manualFilterChange && finalFilter == targetInterruptionFilter,
                    interruptionFilterSkippedManualChange = manualFilterChange
                )
            } else {
                RingerOperationResult.Failed(
                    "Device or manufacturer policy refused restoring ${targetMode.displayName} (current: ${verified.displayName})."
                )
            }
        } catch (se: SecurityException) {
            RingerOperationResult.PermissionDenied(
                se.message ?: "SecurityException while restoring ${targetMode.displayName}."
            )
        } catch (ex: Exception) {
            RingerOperationResult.Failed(
                ex.message ?: "Unexpected error while restoring ${targetMode.displayName}."
            )
        }
    }
}

private const val SETTLE_MILLIS = 250L
