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
        // Ring/alarm volumes before / applied by this operation (-1 unknown).
        val previousRingVolume: Int = -1,
        val appliedRingVolume: Int = -1,
        val previousAlarmVolume: Int = -1,
        val appliedAlarmVolume: Int = -1,
        // Restore only: exact previous volumes put back / left alone
        // because the user changed volume manually during the emergency.
        val volumesRestored: Boolean = false,
        val volumesSkippedManualChange: Boolean = false,
        // Ringer/filter/mute snapshot for on-device diagnosis.
        val diagnostic: String = ""
    ) : RingerOperationResult

    data class PermissionDenied(val reason: String) : RingerOperationResult

    data class Failed(val reason: String) : RingerOperationResult
}

/** Pure volume decisions for the emergency flip (unit-tested). */
object EmergencyVolumePolicy {
    /** Loud = at least 80% of max; never lower a louder user volume. */
    fun loudTarget(current: Int, max: Int): Int {
        if (max <= 0) return current.coerceAtLeast(0)
        val loud = (max * 4 + 4) / 5 // ceil(80%)
        return maxOf(current, loud).coerceIn(0, max)
    }

    fun isLoud(current: Int, max: Int): Boolean =
        max > 0 && current >= loudTarget(current, max)

    /** Restore exact previous unless user changed it during emergency. */
    fun restoreTarget(current: Int, applied: Int, previous: Int): Int? = when {
        previous < 0 || applied < 0 -> null
        current != applied -> null // manual change: respect it
        else -> previous
    }
}

/**
 * Pure convergence decision for the Normal flip (unit-tested).
 * Zen/DND linkage is asynchronous: setInterruptionFilter(ALL) can flip
 * the ringer back to Silent/Vibrate a moment later (emulator deep test
 * 52506119036: ringer expected Normal(2) was Silent(0) seconds after a
 * verified flip), and setting ringer Normal can re-enable DND. One
 * immediate verify is therefore not proof; re-assert whichever side
 * flipped, bounded, until both hold.
 */
object RingerConvergencePolicy {
    const val MAX_ATTEMPTS = 60
    const val SETTLE_MILLIS = 150L
    // Instant DONE was the e73c578 deep failure: both held at first
    // check, then async zen linkage flipped ringer back to Silent
    // seconds later (urgent shown, ringer Silent, Audible passed
    // because it asserts DURING playback). DONE only after both
    // hold continuously ~3s; any flip resets stability + re-asserts.
    const val REQUIRED_STABLE_CHECKS = 20

    enum class Action { DONE, HOLD, REASSERT_RINGER, REASSERT_FILTER, GIVE_UP }

    fun nextAction(
        ringerNormal: Boolean,
        filterAllOrUnknown: Boolean,
        attempt: Int,
        stableChecks: Int = 0
    ): Action = when {
        ringerNormal && filterAllOrUnknown &&
            stableChecks >= REQUIRED_STABLE_CHECKS -> Action.DONE
        attempt >= MAX_ATTEMPTS -> Action.GIVE_UP
        !ringerNormal -> Action.REASSERT_RINGER
        !filterAllOrUnknown -> Action.REASSERT_FILTER
        else -> Action.HOLD
    }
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
        expectedCurrentInterruptionFilter: InterruptionFilterState = InterruptionFilterState.UNKNOWN,
        previousRingVolume: Int = -1,
        appliedRingVolume: Int = -1,
        previousAlarmVolume: Int = -1,
        appliedAlarmVolume: Int = -1
    ): RingerOperationResult

    /**
     * True only when an incoming call would actually ring LOUD right now:
     * ringer Normal, ring stream unmuted at an audible volume, DND not
     * blocking. NORMAL with a low ring-volume index is not audible —
     * threshold must still raise it so the 3rd call rings loud.
     */
    fun isAudibleForEmergency(): Boolean = getCurrentRingerMode() == RingerModeState.NORMAL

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
                .getOrDefault(-1) +
            "/" + runCatching { audioManager.getStreamMaxVolume(AudioManager.STREAM_RING) }
                .getOrDefault(-1) +
            " alarmVol=" +
            runCatching { audioManager.getStreamVolume(AudioManager.STREAM_ALARM) }
                .getOrDefault(-1)

    override fun hasDndPolicyAccess(): Boolean {
        return runCatching { notificationManager.isNotificationPolicyAccessGranted }
            .getOrDefault(false)
    }

    override fun isAudibleForEmergency(): Boolean = runCatching {
        val filter = getCurrentInterruptionFilter()
        getCurrentRingerMode() == RingerModeState.NORMAL &&
            !isRingStreamMuted() &&
            EmergencyVolumePolicy.isLoud(
                audioManager.getStreamVolume(AudioManager.STREAM_RING),
                audioManager.getStreamMaxVolume(AudioManager.STREAM_RING)
            ) &&
            (filter == InterruptionFilterState.ALL ||
                filter == InterruptionFilterState.UNKNOWN)
    }.getOrDefault(false)

    private fun streamVolume(stream: Int): Int =
        runCatching { audioManager.getStreamVolume(stream) }.getOrDefault(-1)

    /** Unmute + raise one stream to loud; returns applied volume. */
    private fun raiseStreamLoud(stream: Int): Int {
        runCatching {
            audioManager.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, 0)
        }
        val max = runCatching { audioManager.getStreamMaxVolume(stream) }
            .getOrDefault(0)
        val target = EmergencyVolumePolicy.loudTarget(streamVolume(stream), max)
        runCatching { audioManager.setStreamVolume(stream, target, 0) }
        return streamVolume(stream)
    }

    override fun setRingerModeNormal(): RingerOperationResult {
        if (!hasDndPolicyAccess()) {
            return RingerOperationResult.PermissionDenied(
                "Notification Policy (DND) access is not granted."
            )
        }
        val previous = getCurrentRingerMode()
        val previousFilter = getCurrentInterruptionFilter()
        val previousRingVolume = streamVolume(AudioManager.STREAM_RING)
        val previousAlarmVolume = streamVolume(AudioManager.STREAM_ALARM)
        return try {
            // HARD REQUIREMENT: 2 missed -> 3rd call rings LOUD.
            // Immediate flip, NO settle sleep on this path (settle is
            // restore-only): ringer Normal + DND lifted + ring/alarm
            // volume loud, in that order. Raising volume BEFORE Normal
            // (old code, and only when volume was exactly 0, to half)
            // left a low-but-nonzero ring volume inaudible on the 3rd
            // call (user report 2026-12-28).
            // ORDER MATTERS (AOSP ZenModeHelper): lifting zen restores
            // the ringer mode from BEFORE zen (Silent), asynchronously.
            // Ringer-first then filter therefore flips back to Silent
            // after verify (deep 945b489: urgent shown, ringer Silent;
            // Audible test passed only because pre-zen mode was Normal).
            // Lift DND FIRST, then set ringer Normal on top.
            if (previousFilter != InterruptionFilterState.ALL &&
                previousFilter != InterruptionFilterState.UNKNOWN
            ) {
                runCatching {
                    notificationManager.setInterruptionFilter(
                        NotificationManager.INTERRUPTION_FILTER_ALL
                    )
                }
            }
            audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
            var appliedRingVolume = raiseStreamLoud(AudioManager.STREAM_RING)
            val appliedAlarmVolume = raiseStreamLoud(AudioManager.STREAM_ALARM)
            runCatching {
                audioManager.adjustStreamVolume(
                    AudioManager.STREAM_NOTIFICATION, AudioManager.ADJUST_UNMUTE, 0
                )
            }
            // OEM linkage can re-mute/re-lower right after the mode flip;
            // one immediate re-raise (no sleep) if it did.
            if (isRingStreamMuted() ||
                !EmergencyVolumePolicy.isLoud(
                    appliedRingVolume,
                    runCatching {
                        audioManager.getStreamMaxVolume(AudioManager.STREAM_RING)
                    }.getOrDefault(0)
                )
            ) {
                appliedRingVolume = raiseStreamLoud(AudioManager.STREAM_RING)
            }
            // Converge ringer+filter: zen linkage flips one side back
            // asynchronously (see RingerConvergencePolicy). Bounded
            // re-assert; sleep only while not converged, never on the
            // happy path. Runs on IO/emergency caller thread already
            // off main for test; emergency flip itself stays immediate.
            var attempt = 0
            var stableChecks = 0
            val onMain = android.os.Looper.myLooper() ==
                android.os.Looper.getMainLooper()
            while (true) {
                val filter = getCurrentInterruptionFilter()
                val ringerNormal =
                    getCurrentRingerMode() == RingerModeState.NORMAL
                val filterOk = filter == InterruptionFilterState.ALL ||
                    filter == InterruptionFilterState.UNKNOWN
                stableChecks = if (ringerNormal && filterOk) {
                    stableChecks + 1
                } else {
                    0
                }
                // Never sleep main (hang hard requirement): flip is
                // already applied; stability window is IO-only.
                if (onMain) break
                when (RingerConvergencePolicy.nextAction(
                    ringerNormal = ringerNormal,
                    filterAllOrUnknown = filterOk,
                    attempt = attempt,
                    stableChecks = stableChecks
                )) {
                    RingerConvergencePolicy.Action.DONE,
                    RingerConvergencePolicy.Action.GIVE_UP -> break
                    RingerConvergencePolicy.Action.HOLD -> Unit
                    RingerConvergencePolicy.Action.REASSERT_RINGER -> {
                        runCatching {
                            audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
                        }
                        if (isRingStreamMuted()) {
                            appliedRingVolume = raiseStreamLoud(AudioManager.STREAM_RING)
                        }
                    }
                    RingerConvergencePolicy.Action.REASSERT_FILTER -> runCatching {
                        notificationManager.setInterruptionFilter(
                            NotificationManager.INTERRUPTION_FILTER_ALL
                        )
                    }
                }
                attempt++
                SystemClock.sleep(RingerConvergencePolicy.SETTLE_MILLIS)
            }
            val verified = getCurrentRingerMode()
            if (verified == RingerModeState.NORMAL) {
                RingerOperationResult.Success(
                    previousMode = previous,
                    appliedMode = RingerModeState.NORMAL,
                    previousInterruptionFilter = previousFilter,
                    appliedInterruptionFilter = getCurrentInterruptionFilter(),
                    previousRingVolume = previousRingVolume,
                    appliedRingVolume = appliedRingVolume,
                    previousAlarmVolume = previousAlarmVolume,
                    appliedAlarmVolume = appliedAlarmVolume,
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
        expectedCurrentInterruptionFilter: InterruptionFilterState,
        previousRingVolume: Int,
        appliedRingVolume: Int,
        previousAlarmVolume: Int,
        appliedAlarmVolume: Int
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
        // Exact previous ring/alarm volumes back first (still Normal, so
        // setting the index cannot un-silence anything; the Silent
        // sequences below then apply mode/filter/mute on top). A volume
        // the user changed manually during the emergency is respected.
        var volumesRestored = false
        var volumesSkippedManualChange = false
        fun restoreStream(stream: Int, previous: Int, applied: Int) {
            if (previous < 0 || applied < 0) return
            val target = EmergencyVolumePolicy.restoreTarget(
                streamVolume(stream), applied, previous
            )
            if (target == null) {
                volumesSkippedManualChange = true
            } else {
                runCatching { audioManager.setStreamVolume(stream, target, 0) }
                if (streamVolume(stream) == target) volumesRestored = true
            }
        }
        restoreStream(AudioManager.STREAM_RING, previousRingVolume, appliedRingVolume)
        restoreStream(AudioManager.STREAM_ALARM, previousAlarmVolume, appliedAlarmVolume)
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
                        volumesRestored = volumesRestored,
                        volumesSkippedManualChange = volumesSkippedManualChange,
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
                        volumesRestored = volumesRestored,
                        volumesSkippedManualChange = volumesSkippedManualChange,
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
                        volumesRestored = volumesRestored,
                        volumesSkippedManualChange = volumesSkippedManualChange,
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
