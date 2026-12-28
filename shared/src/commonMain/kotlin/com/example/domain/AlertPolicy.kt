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
        BATTERY_RESTRICTED,
        LISTENER_DISCONNECTED
    }

    /**
     * Essentials without which protection cannot work at all. Battery
     * exemption is STRICT (user 2026-12-28): without it Android/OEM battery
     * savers kill the app when closed and urgent calls are missed, so setup
     * must not finish and protection must not claim ON.
     */
    fun setupEssentialsReady(health: PermissionHealth): Boolean =
        health.notificationAccessGranted &&
            health.dndAccessGranted &&
            !health.selectedDialerPackage.isNullOrBlank() &&
            health.selectedDialerInstalled &&
            health.batteryOptimizationIgnored

    /** First setup step that still needs fixing (1-based), or null when ready. */
    fun firstMissingSetupStep(health: PermissionHealth): Int? = when {
        !health.notificationAccessGranted -> 1
        !health.dndAccessGranted -> 2
        health.selectedDialerPackage.isNullOrBlank() || !health.selectedDialerInstalled -> 3
        !health.batteryOptimizationIgnored -> 5
        else -> null
    }

    fun healthIssues(health: PermissionHealth): List<HealthIssue> = buildList {
        if (!health.notificationAccessGranted) add(HealthIssue.NOTIFICATION_ACCESS)
        if (!health.dndAccessGranted) add(HealthIssue.RINGER_ACCESS)
        if (health.selectedDialerPackage.isNullOrBlank()) {
            add(HealthIssue.PHONE_APP_MISSING)
        } else if (!health.selectedDialerInstalled) {
            add(HealthIssue.PHONE_APP_UNAVAILABLE)
        }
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
