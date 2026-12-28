package com.example.model

data class DialerCandidate(
    val packageName: String,
    val label: String,
    val isSuggestedDefault: Boolean = false,
    val isObservedCallSource: Boolean = false,
    val isInstalled: Boolean = true,
    val isVoipCallSource: Boolean = false
)

data class PermissionHealth(
    val notificationAccessGranted: Boolean = false,
    val dndAccessGranted: Boolean = false,
    val postNotificationsGranted: Boolean = true,
    val selectedDialerInstalled: Boolean = false,
    val selectedDialerPackage: String? = null,
    val listenerConnected: Boolean = true,
    val unavailableTrustedPackages: Set<String> = emptySet(),
    val batteryOptimizationIgnored: Boolean = true,
    // Notification channels the user can switch off in system settings
    // even with POST_NOTIFICATIONS granted (importance NONE = every
    // notify() silently dropped). Default true: channel not created yet.
    val urgentChannelEnabled: Boolean = true,
    val statusChannelEnabled: Boolean = true
) {
    val hasRequiredSpecialAccess: Boolean
        get() = notificationAccessGranted && dndAccessGranted

    val isFullyConfigured: Boolean
        get() = notificationAccessGranted && dndAccessGranted &&
            postNotificationsGranted && urgentChannelEnabled &&
            !selectedDialerPackage.isNullOrBlank() && selectedDialerInstalled &&
            batteryOptimizationIgnored
}

enum class WarningType {
    NOTIFICATION_ACCESS_MISSING,
    DND_ACCESS_MISSING,
    NOTIFICATIONS_OFF,
    URGENT_CHANNEL_OFF,
    STATUS_CHANNEL_OFF,
    CALL_SOURCE_MISSING,
    CALL_SOURCE_UNAVAILABLE,
    TEST_FAILED,
    RINGER_CONTROL_FAILED
}

data class WarningBanner(
    val type: WarningType,
    val detail: String? = null
)

data class PersistedAppState(
    val monitoringEnabled: Boolean = false,
    val protectionState: ProtectionState = ProtectionState.SetupRequired,
    val activeEvents: List<MissedCallEvent> = emptyList(),
    val processedNotifications: List<ProcessedNotificationRecord> = emptyList(),
    val emergencySession: EmergencySession? = null,
    val cooldownEndAtMillis: Long? = null,
    val lastErrorMessage: String? = null,
    val lastTestFailedReason: String? = null,
    val observedCandidatePackages: Set<String> = emptySet(),
    val lastLoggedMissingHealthSignature: String? = null,
    val lastLoggedCooldownBlockedAtMillis: Long? = null,
    val lastLoggedExpiredCleanupAtMillis: Long? = null,
    // DND state that must hold after the last test/emergency restore.
    // Health watchdog auto-corrects if DND is on but was off before.
    val expectedInterruptionFilterAfterRestore: InterruptionFilterState =
        InterruptionFilterState.UNKNOWN,
    val lastRestoreDiagnostic: String? = null
)
