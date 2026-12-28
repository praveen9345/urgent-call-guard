package com.example.domain

/**
 * Pure decisions for strict background protection (user 2026-12-28:
 * "after set up it should not miss the feature if app closed or in
 * background"). Kept platform-free so the rules are unit-testable.
 */
object ProtectionServicePolicy {

    /** Foreground service runs exactly while protection is ON. */
    fun shouldRunForegroundService(
        setupCompleted: Boolean,
        monitoringEnabled: Boolean
    ): Boolean = setupCompleted && monitoringEnabled

    /**
     * Restart after reboot / app update (never after clock changes).
     * Action strings match android.content.Intent constants.
     */
    fun shouldRestartOnSystemEvent(
        action: String?,
        setupCompleted: Boolean,
        monitoringEnabled: Boolean
    ): Boolean {
        if (!shouldRunForegroundService(setupCompleted, monitoringEnabled)) return false
        return action == ACTION_BOOT_COMPLETED || action == ACTION_MY_PACKAGE_REPLACED
    }

    const val ACTION_BOOT_COMPLETED = "android.intent.action.BOOT_COMPLETED"
    const val ACTION_MY_PACKAGE_REPLACED = "android.intent.action.MY_PACKAGE_REPLACED"

    /**
     * OEMs known to kill background apps aggressively and hide an extra
     * "autostart" switch Android cannot verify. Warning only, never a
     * setup gate (the switch state is not readable).
     */
    private val AGGRESSIVE_OEMS = setOf(
        "xiaomi", "redmi", "poco", "oppo", "realme", "oneplus",
        "vivo", "iqoo", "huawei", "honor", "motorola", "asus", "samsung"
    )

    fun isAggressiveOem(manufacturer: String?): Boolean =
        manufacturer?.trim()?.lowercase() in AGGRESSIVE_OEMS

    fun needsAutostartWarning(
        manufacturer: String?,
        setupCompleted: Boolean,
        monitoringEnabled: Boolean
    ): Boolean =
        isAggressiveOem(manufacturer) &&
            shouldRunForegroundService(setupCompleted, monitoringEnabled)
}
