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
        val interruptionFilterSkippedManualChange: Boolean = false,
        // Ringer/filter/mute snapshot for on-device diagnosis.
        val diagnostic: String = ""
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

    /** True when ring stream is muted (silent-equivalent without zen). */
    fun isRingStreamMuted(): Boolean = false

    /**
     * Health auto-correct: force DND filter back to [target] (used when a
     * restore left DND on although it was off before the emergency).
     * Returns true only when verified after settling.
     */
    fun correctInterruptionFilter(target: InterruptionFilterState): Boolean = false
}

class AndroidRingerController(
    context: Context
) : RingerController {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    override fun isRingStreamMuted(): Boolean = runCatching {
        audioManager.isStreamMute(AudioManager.STREAM_RING)
    }.getOrDefault(false)

    override fun correctInterruptionFilter(target: InterruptionFilterState): Boolean {
        if (!hasDndPolicyAccess()) return false
        val androidFilter = when (target) {
            InterruptionFilterState.ALL -> NotificationManager.INTERRUPTION_FILTER_ALL
            InterruptionFilterState.PRIORITY -> NotificationManager.INTERRUPTION_FILTER_PRIORITY
            InterruptionFilterState.NONE -> NotificationManager.INTERRUPTION_FILTER_NONE
            InterruptionFilterState.ALARMS -> NotificationManager.INTERRUPTION_FILTER_ALARMS
            InterruptionFilterState.UNKNOWN -> return false
        }
        return runCatching {
            notificationManager.setInterruptionFilter(androidFilter)
            settleLong()
            getCurrentInterruptionFilter() == target
        }.getOrDefault(false)
    }

    override fun getCurrentRingerMode(): RingerModeState {
        return runCatching {
            when (audioManager.ringerMode) {
                AudioManager.RINGER_MODE_SILENT -> RingerModeState.SILENT
                AudioManager.RINGER_MODE_VIBRATE -> RingerModeState.VIBRATE
                AudioManager.RINGER_MODE_NORMAL ->
                    // Stream-muted Normal is our silent-without-DND restore:
                    // report Silent so repeat detection still escalates.
                    if (isRingStreamMuted()) RingerModeState.SILENT
                    else RingerModeState.NORMAL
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

    // Bounded settle for async OEM zen/ringer linkage. Callers run on IO
    // (listener/receiver/test/health); NEVER sleep the main thread —
    // that froze the phone during Try-it-now (2026-12-28). On main,
    // skip the sleep rather than hang the UI.
    private fun settle() = settleFor(SETTLE_MILLIS)

    private fun settleLong() = settleFor(SETTLE_LONG_MILLIS)

    private fun settleFor(millis: Long) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return
        runCatching { SystemClock.sleep(millis) }
    }

    private fun diagnostic(): String =
        "ringer=${getCurrentRingerMode()} filter=${getCurrentInterruptionFilter()} " +
            "ringMuted=${isRingStreamMuted()} ringVol=" +
            runCatching { audioManager.getStreamVolume(AudioManager.STREAM_RING) }
                .getOrDefault(-1)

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
            // Undo any stream-mute silent restore and ensure audible ring.
            runCatching {
                audioManager.adjustStreamVolume(
                    AudioManager.STREAM_RING, AudioManager.ADJUST_UNMUTE, 0
                )
                audioManager.adjustStreamVolume(
                    AudioManager.STREAM_NOTIFICATION, AudioManager.ADJUST_UNMUTE, 0
                )
                if (audioManager.getStreamVolume(AudioManager.STREAM_RING) == 0) {
                    val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_RING)
                    audioManager.setStreamVolume(
                        AudioManager.STREAM_RING, (max / 2).coerceAtLeast(1), 0
                    )
                }
            }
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
                    appliedInterruptionFilter = getCurrentInterruptionFilter(),
                    diagnostic = diagnostic()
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
        // Manual DND change while we held the ringer at Normal: respect it,
        // EXCEPT restoring DND-off (ALL): leaving DND on blocks the next
        // urgent call, which is the reliability failure users reported.
        val manualFilterChange = targetAndroidFilter != null &&
            targetInterruptionFilter != InterruptionFilterState.ALL &&
            expectedCurrentInterruptionFilter != InterruptionFilterState.UNKNOWN &&
            currentFilter != expectedCurrentInterruptionFilter &&
            currentFilter != targetInterruptionFilter
        return try {
            // Research (Android CTS behaviour since N): public-API
            // RINGER_MODE_SILENT == zen/DND on; setInterruptionFilter(ALL)
            // afterwards flips ringer to Vibrate on some OEMs. A converge
            // LOOP therefore fights itself and can end Silent+DND-on while
            // reporting success. Use ONE sequence, long settle, verify
            // BOTH values; success requires the filter to match too.
            if (targetMode == RingerModeState.SILENT &&
                targetInterruptionFilter == InterruptionFilterState.ALL &&
                !manualFilterChange
            ) {
                // Sequence A (documented workaround): Normal -> Silent -> ALL.
                audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
                settle()
                audioManager.ringerMode = AudioManager.RINGER_MODE_SILENT
                settleLong()
                notificationManager.setInterruptionFilter(
                    NotificationManager.INTERRUPTION_FILTER_ALL
                )
                settleLong()
                if (getCurrentRingerMode() == RingerModeState.SILENT &&
                    getCurrentInterruptionFilter() == InterruptionFilterState.ALL
                ) {
                    return RingerOperationResult.Success(
                        previousMode = current,
                        appliedMode = targetMode,
                        previousInterruptionFilter = currentFilter,
                        appliedInterruptionFilter = InterruptionFilterState.ALL,
                        interruptionFilterRestored = true,
                        diagnostic = "seqA " + diagnostic()
                    )
                }
                // Sequence B: silent-equivalent without zen. DND off first,
                // ringer Normal, then mute ring+notification streams
                // (ADJUST_MUTE, no FLAG_ALLOW_RINGER_MODES). Notifications
                // still arrive, next repeat sequence still escalates
                // (muted Normal reads as Silent), DND stays off.
                notificationManager.setInterruptionFilter(
                    NotificationManager.INTERRUPTION_FILTER_ALL
                )
                settle()
                audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
                settle()
                runCatching {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_RING, AudioManager.ADJUST_MUTE, 0
                    )
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_NOTIFICATION, AudioManager.ADJUST_MUTE, 0
                    )
                }
                settleLong()
                val filterOk =
                    getCurrentInterruptionFilter() == InterruptionFilterState.ALL
                if (filterOk && isRingStreamMuted()) {
                    return RingerOperationResult.Success(
                        previousMode = current,
                        appliedMode = RingerModeState.SILENT,
                        previousInterruptionFilter = currentFilter,
                        appliedInterruptionFilter = InterruptionFilterState.ALL,
                        interruptionFilterRestored = true,
                        diagnostic = "seqB-stream-mute " + diagnostic()
                    )
                }
                return RingerOperationResult.Failed(
                    "Could not restore Silent with Do Not Disturb off (" +
                        diagnostic() + ")."
                )
            }

            // General restore: one ringer set, then filter, verify both.
            var verifiedMode = getCurrentRingerMode()
            var verifiedFilter = getCurrentInterruptionFilter()
            repeat(2) { attempt ->
                if (getCurrentRingerMode() != targetMode) {
                    audioManager.ringerMode = targetAndroidMode
                    settleLong()
                }
                if (targetAndroidFilter != null && !manualFilterChange &&
                    getCurrentInterruptionFilter() != targetInterruptionFilter
                ) {
                    notificationManager.setInterruptionFilter(targetAndroidFilter)
                    settleLong()
                }
                verifiedMode = getCurrentRingerMode()
                verifiedFilter = getCurrentInterruptionFilter()
                val done = verifiedMode == targetMode &&
                    (targetAndroidFilter == null || manualFilterChange ||
                        verifiedFilter == targetInterruptionFilter)
                if (done) {
                    return RingerOperationResult.Success(
                        previousMode = current,
                        appliedMode = targetMode,
                        previousInterruptionFilter = currentFilter,
                        appliedInterruptionFilter = verifiedFilter,
                        interruptionFilterRestored = targetAndroidFilter != null &&
                            !manualFilterChange &&
                            verifiedFilter == targetInterruptionFilter,
                        interruptionFilterSkippedManualChange = manualFilterChange,
                        diagnostic = "attempt${attempt + 1} " + diagnostic()
                    )
                }
            }
            RingerOperationResult.Failed(
                "Device refused restoring ${targetMode.displayName} with " +
                    "${targetInterruptionFilter.displayName} (" + diagnostic() + ")."
            )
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
private const val SETTLE_LONG_MILLIS = 700L
