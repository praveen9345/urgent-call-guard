package com.example.notification

import com.example.model.ProcessedNotificationRecord

data class DeduplicationOutcome(
    val isDuplicate: Boolean,
    val dedupHash: String,
    val updatedRecords: List<ProcessedNotificationRecord>,
    val prunedExpiredCount: Int
)

class NotificationDeduplicator {

    fun hashNotificationKey(rawKey: String): String = sha256HexPrefix(rawKey)

    fun checkAndRecord(
        existingRecords: List<ProcessedNotificationRecord>,
        rawKey: String,
        nowMillis: Long,
        keyHash: String = "",
        explicitMissedCount: Int = 0,
        fingerprintHash: String = "",
        sourcePackage: String = "",
        wasGroupSummary: Boolean = false
    ): DeduplicationOutcome {
        val hash = hashNotificationKey(rawKey)
        val cutoffMillis = nowMillis - RETENTION_MILLIS
        val validRecords = existingRecords.filter { record ->
            record.processedAtMillis in cutoffMillis..(nowMillis + MAX_CLOCK_SKEW_MILLIS)
        }
        val prunedCount = existingRecords.size - validRecords.size

        val alreadySeen = validRecords.any { it.dedupHash == hash }
        if (alreadySeen) {
            val observed = if (keyHash.isNotBlank()) {
                validRecords + ProcessedNotificationRecord(
                    dedupHash = hash,
                    processedAtMillis = nowMillis,
                    keyHash = keyHash,
                    explicitMissedCount = explicitMissedCount,
                    fingerprintHash = fingerprintHash,
                    sourcePackage = sourcePackage,
                    wasGroupSummary = wasGroupSummary
                )
            } else validRecords
            return DeduplicationOutcome(
                isDuplicate = true,
                dedupHash = hash,
                updatedRecords = observed.takeLast(MAX_ENTRIES),
                prunedExpiredCount = prunedCount
            )
        }

        val appended = (validRecords + ProcessedNotificationRecord(
            dedupHash = hash,
            processedAtMillis = nowMillis,
            keyHash = keyHash,
            explicitMissedCount = explicitMissedCount,
            fingerprintHash = fingerprintHash,
            sourcePackage = sourcePackage,
            wasGroupSummary = wasGroupSummary
        )).takeLast(MAX_ENTRIES)

        return DeduplicationOutcome(
            isDuplicate = false,
            dedupHash = hash,
            updatedRecords = appended,
            prunedExpiredCount = prunedCount
        )
    }

    fun pruneOnly(
        existingRecords: List<ProcessedNotificationRecord>,
        nowMillis: Long
    ): List<ProcessedNotificationRecord> {
        val cutoffMillis = nowMillis - RETENTION_MILLIS
        return existingRecords
            .filter { it.processedAtMillis in cutoffMillis..(nowMillis + MAX_CLOCK_SKEW_MILLIS) }
            .takeLast(MAX_ENTRIES)
    }

    companion object {
        const val RETENTION_MILLIS = 24L * 60L * 60L * 1000L
        const val MAX_ENTRIES = 200
        private const val MAX_CLOCK_SKEW_MILLIS = 5 * 60_000L
    }
}
