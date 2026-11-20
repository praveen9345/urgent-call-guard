package com.example.model

sealed interface DetectionResult {
    data class Ignored(
        val eventType: String,
        val reason: String,
        val sourcePackage: String?,
        val category: HistoryCategory = HistoryCategory.IGNORED_EVENT
    ) : DetectionResult

    data class DuplicateIgnored(
        val dedupHash: String,
        val sourcePackage: String
    ) : DetectionResult

    data class BlockedByCooldown(
        val remainingMillis: Long,
        val sourcePackage: String
    ) : DetectionResult

    data class ProgressUpdated(
        val currentCount: Int,
        val requiredCount: Int,
        val sourcePackage: String
    ) : DetectionResult

    data class ThresholdReachedAlreadyNormal(
        val sourcePackage: String
    ) : DetectionResult

    data class EmergencyStarted(
        val session: EmergencySession,
        val sourcePackage: String
    ) : DetectionResult

    data class PermissionRequired(
        val missingPermission: String,
        val sourcePackage: String
    ) : DetectionResult

    data class RingerControlFailed(
        val reason: String,
        val sourcePackage: String
    ) : DetectionResult
}
