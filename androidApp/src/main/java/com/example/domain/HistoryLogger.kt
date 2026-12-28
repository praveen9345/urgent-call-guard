package com.example.domain

import com.example.data.HistoryRepository
import com.example.model.HistoryCategory
import com.example.model.HistoryEntry
import com.example.model.HistorySeverity
import com.example.model.RingerModeState

class HistoryLogger(
    private val historyRepository: HistoryRepository,
    private val timeProvider: TimeProvider
) {
    suspend fun log(
        category: HistoryCategory,
        eventType: String,
        message: String,
        result: String,
        reason: String? = null,
        sourcePackage: String? = null,
        previousMode: RingerModeState? = null,
        resultingMode: RingerModeState? = null,
        activeProgressCount: Int? = null,
        emergencySessionId: String? = null,
        severity: HistorySeverity = HistorySeverity.INFO
    ) {
        historyRepository.record(
            HistoryEntry(
                timestampMillis = timeProvider.nowMillis(),
                category = category,
                eventType = eventType,
                message = message,
                result = result,
                reason = reason,
                sourcePackage = sourcePackage,
                previousMode = previousMode,
                resultingMode = resultingMode,
                activeProgressCount = activeProgressCount,
                emergencySessionId = emergencySessionId,
                severity = severity
            )
        )
    }
}
