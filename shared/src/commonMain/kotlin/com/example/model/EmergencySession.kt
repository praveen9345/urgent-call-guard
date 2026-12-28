package com.example.model

/**
 * Mirror of NotificationManager interruption filters (Do Not Disturb state).
 * Captured before the app changes the ringer so the exact DND state can be
 * restored afterwards: on many devices setting RINGER_MODE_SILENT also
 * switches DND on, which must not leak into the user's settings.
 */
enum class InterruptionFilterState(val displayName: String) {
    UNKNOWN("Unknown"),
    ALL("Do Not Disturb off"),
    PRIORITY("Do Not Disturb (priority only)"),
    NONE("Do Not Disturb (no interruptions)"),
    ALARMS("Do Not Disturb (alarms only)");

    companion object {
        fun fromNameOrNull(value: String?): InterruptionFilterState? =
            entries.firstOrNull { it.name == value }
    }
}

data class EmergencySession(
    val sessionId: String,
    val previousRingerMode: RingerModeState,
    val startedAtMillis: Long,
    val plannedEndAtMillis: Long?, // null if "Until manually ended"
    val appChangedModeSuccessfully: Boolean,
    // DND state before the app switched the ringer to Normal, and the DND
    // state right after that switch (used to detect manual DND changes).
    val previousInterruptionFilter: InterruptionFilterState = InterruptionFilterState.UNKNOWN,
    val appliedInterruptionFilter: InterruptionFilterState = InterruptionFilterState.UNKNOWN,
    // User swiped/tapped/Stopped/Snoozed the urgent popup: it must never
    // come back for THIS session (timeout summary, recovery and watchdog
    // reposts included). Only a new emergency session may popup again.
    val alertDismissed: Boolean = false,
    // Ring/alarm stream volumes before the emergency and the loud volumes
    // applied for it (-1 = unknown, e.g. sessions from older versions).
    // Ringer NORMAL alone does not ring loud when the ring volume index
    // is low (user report 2026-12-28: 3rd call quiet, 4th loud), so the
    // exact previous volumes are restored afterwards.
    val previousRingVolume: Int = -1,
    val appliedRingVolume: Int = -1,
    val previousAlarmVolume: Int = -1,
    val appliedAlarmVolume: Int = -1
)
