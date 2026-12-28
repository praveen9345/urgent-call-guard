package com.example.domain

import com.example.model.AppSettings
import com.example.model.PermissionHealth

/** Pure decisions for the notification feature + setup gating. Unit-tested. */
object AlertPolicy {

    enum class HealthIssue {
        NOTIFICATION_ACCESS,
        RINGER_ACCESS,
        PHONE_APP_MISSING,
        PHONE_APP_UNAVAILABLE,
        NOTIFICATIONS_OFF,
        URGENT_CHANNEL_OFF,
        STATUS_CHANNEL_OFF,
        BATTERY_RESTRICTED,
        LISTENER_DISCONNECTED
    }

    /**
     * Essentials without which protection cannot work at all. Battery
     * exemption is STRICT (user 2026-12-28): without it Android/OEM battery
     * savers kill the app when closed and urgent calls are missed, so setup
     * must not finish and protection must not claim ON.
     */
    // POST_NOTIFICATIONS is STRICT too (user 2026-12-28 "everything
    // works except no notification"): without it Android 13+ silently
    // blocks the urgent popup AND the Protection notification, so
    // setup must not finish and protection must not claim ON. Same
    // for the urgent channel switched off in system settings.
    fun setupEssentialsReady(health: PermissionHealth): Boolean =
        health.notificationAccessGranted &&
            health.dndAccessGranted &&
            health.postNotificationsGranted &&
            health.urgentChannelEnabled &&
            !health.selectedDialerPackage.isNullOrBlank() &&
            health.selectedDialerInstalled &&
            health.batteryOptimizationIgnored

    /** First setup step that still needs fixing (1-based), or null when ready. */
    // Steps: 1 see calls, 2 ring loud, 3 allow notifications,
    // 4 which apps, 5 try it, 6 ready/background.
    fun firstMissingSetupStep(health: PermissionHealth): Int? = when {
        !health.notificationAccessGranted -> 1
        !health.dndAccessGranted -> 2
        !health.postNotificationsGranted || !health.urgentChannelEnabled -> 3
        health.selectedDialerPackage.isNullOrBlank() || !health.selectedDialerInstalled -> 4
        !health.batteryOptimizationIgnored -> 6
        else -> null
    }

    /** Why the urgent popup cannot show, for plain History diagnostics. */
    enum class AlertBlockReason { NONE, PERMISSION_OFF, CHANNEL_OFF, DISMISSED }

    fun alertBlockReason(
        health: PermissionHealth,
        alertDismissed: Boolean = false
    ): AlertBlockReason = when {
        alertDismissed -> AlertBlockReason.DISMISSED
        !health.postNotificationsGranted -> AlertBlockReason.PERMISSION_OFF
        !health.urgentChannelEnabled -> AlertBlockReason.CHANNEL_OFF
        else -> AlertBlockReason.NONE
    }

    fun healthIssues(health: PermissionHealth): List<HealthIssue> = buildList {
        if (!health.notificationAccessGranted) add(HealthIssue.NOTIFICATION_ACCESS)
        if (!health.dndAccessGranted) add(HealthIssue.RINGER_ACCESS)
        if (health.selectedDialerPackage.isNullOrBlank()) {
            add(HealthIssue.PHONE_APP_MISSING)
        } else if (!health.selectedDialerInstalled) {
            add(HealthIssue.PHONE_APP_UNAVAILABLE)
        }
        if (!health.postNotificationsGranted) add(HealthIssue.NOTIFICATIONS_OFF)
        if (!health.urgentChannelEnabled) add(HealthIssue.URGENT_CHANNEL_OFF)
        if (!health.statusChannelEnabled) add(HealthIssue.STATUS_CHANNEL_OFF)
        if (!health.batteryOptimizationIgnored) add(HealthIssue.BATTERY_RESTRICTED)
        if (!health.listenerConnected) add(HealthIssue.LISTENER_DISCONNECTED)
    }

    /**
     * Health notification only after setup finished, only when the user kept
     * health alerts on, and only when the set of problems changed (no spam).
     */
    fun shouldNotifyHealth(
        settings: AppSettings,
        issues: List<HealthIssue>,
        previousSignature: String?
    ): Boolean {
        if (!settings.setupCompleted || !settings.healthAlertsEnabled) return false
        if (issues.isEmpty()) return false
        // Notifications off: a health notification cannot warn about
        // itself. The in-app Home banner is the surface for this.
        if (HealthIssue.NOTIFICATIONS_OFF in issues) return false
        return signature(issues) != previousSignature
    }

    fun signature(issues: List<HealthIssue>): String =
        issues.joinToString(",") { it.name }

    /** Threshold escalation alert: loud by default, gentle when user chose it. */
    fun shouldShowEscalationAlert(settings: AppSettings): Boolean =
        settings.escalationAlertEnabled

    fun escalationIsGentle(settings: AppSettings): Boolean =
        settings.escalationAlertEnabled && settings.escalationGentleMode
}
