package com.example.model

enum class HistoryCategory(val label: String) {
    CALL_DETECTION("Call Detection"),
    EMERGENCY_MODE("Emergency Mode"),
    RINGER_CHANGE("Ringer Change"),
    RESTORATION("Restoration"),
    COOLDOWN("Cooldown"),
    PERMISSION("Permission"),
    SETUP("Setup"),
    SETTING("Setting"),
    TEST("Test"),
    RECOVERY("Recovery"),
    IGNORED_EVENT("Ignored Event"),
    ERROR("Error"),
    USER_ACTION("User Action")
}

enum class HistorySeverity(val label: String) {
    INFO("Info"),
    SUCCESS("Success"),
    WARNING("Warning"),
    ERROR("Error"),
    DIAGNOSTIC("Diagnostic")
}

enum class HistoryFilter {
    ALL,
    CALLS,
    EMERGENCY,
    PERMISSIONS,
    IGNORED,
    ERRORS,
    TESTS,
    SETTINGS;

    fun matches(entry: HistoryEntry): Boolean = when (this) {
        ALL -> true
        CALLS -> entry.category == HistoryCategory.CALL_DETECTION
        EMERGENCY -> entry.category in setOf(
            HistoryCategory.EMERGENCY_MODE,
            HistoryCategory.RINGER_CHANGE,
            HistoryCategory.RESTORATION,
            HistoryCategory.COOLDOWN
        )
        PERMISSIONS -> entry.category in setOf(
            HistoryCategory.PERMISSION,
            HistoryCategory.SETUP
        )
        IGNORED -> entry.category == HistoryCategory.IGNORED_EVENT
        ERRORS -> entry.category == HistoryCategory.ERROR || entry.severity == HistorySeverity.ERROR
        TESTS -> entry.category == HistoryCategory.TEST
        SETTINGS -> entry.category in setOf(
            HistoryCategory.SETTING,
            HistoryCategory.USER_ACTION
        )
    }
}

data class HistoryEntry(
    val id: Long = 0,
    val timestampMillis: Long,
    val category: HistoryCategory,
    val eventType: String,
    val message: String,
    val result: String,
    val reason: String? = null,
    val sourcePackage: String? = null,
    val previousMode: RingerModeState? = null,
    val resultingMode: RingerModeState? = null,
    val activeProgressCount: Int? = null,
    val emergencySessionId: String? = null,
    val severity: HistorySeverity = HistorySeverity.INFO
)
