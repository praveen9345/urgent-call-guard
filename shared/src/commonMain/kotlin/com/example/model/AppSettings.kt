package com.example.model

data class AppSettings(
    val missedCallsRequired: Int = DEFAULT_MISSED_CALLS_REQUIRED,
    val detectionWindowMinutes: Int = DEFAULT_DETECTION_WINDOW_MINUTES,
    val emergencyRingDurationMinutes: Int = DEFAULT_EMERGENCY_DURATION_MINUTES, // 0 = Until manually ended
    val cooldownMinutes: Int = DEFAULT_COOLDOWN_MINUTES,
    val restorePreviousMode: Boolean = true,
    val selectedDialerPackage: String? = null,
    val selectedDialerLabel: String? = null,
    val additionalTrustedPackages: Set<String> = emptySet(),
    val additionalTrustedLabels: Map<String, String> = emptyMap(),
    val historyRetentionDays: Int? = DEFAULT_HISTORY_RETENTION_DAYS, // null = Forever
    val setupCompleted: Boolean = false,
    val escalationAlertEnabled: Boolean = true,
    val escalationGentleMode: Boolean = false,
    val healthAlertsEnabled: Boolean = true,
    val appLanguageTag: String? = null // null = Follow system language
) {
    val trustedPackages: Set<String>
        get() = buildSet {
            selectedDialerPackage?.takeIf { it.isNotBlank() }?.let(::add)
            additionalTrustedPackages.filter { it.isNotBlank() }.forEach(::add)
        }

    val trustedSourceSummary: String?
        get() {
            val labels = buildList {
                selectedDialerPackage?.takeIf { it.isNotBlank() }?.let { pkg ->
                    add(selectedDialerLabel ?: pkg)
                }
                additionalTrustedPackages
                    .filter { it.isNotBlank() && it != selectedDialerPackage }
                    .sorted()
                    .forEach { pkg ->
                        add(additionalTrustedLabels[pkg] ?: pkg)
                    }
            }
            return labels.takeIf { it.isNotEmpty() }?.joinToString(", ")
        }

    val isUntilManuallyEnded: Boolean
        get() = emergencyRingDurationMinutes == 0

    companion object {
        const val DEFAULT_MISSED_CALLS_REQUIRED = 2
        const val DEFAULT_DETECTION_WINDOW_MINUTES = 15
        const val DEFAULT_EMERGENCY_DURATION_MINUTES = 10
        const val DEFAULT_COOLDOWN_MINUTES = 15
        const val DEFAULT_HISTORY_RETENTION_DAYS = 90

        val ALLOWED_MISSED_CALL_COUNTS = listOf(2, 3, 4, 5)
        val ALLOWED_WINDOW_MINUTES = listOf(5, 10, 15, 20, 30)
        val ALLOWED_EMERGENCY_DURATIONS_MINUTES = listOf(5, 10, 15, 0)
        val ALLOWED_COOLDOWN_MINUTES = listOf(0, 5, 15, 30, 60)
        val ALLOWED_RETENTION_DAYS: List<Int?> = listOf(30, 90, 365, null)
    }
}
