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
    // PERF: diagnostic rows (duplicate/monitoring-off/rejected) can
    // arrive per notification update; each is a Room insert + a full
    // history-flow re-emission to the UI. Same type+package at most
    // once a minute; real events (INFO+) are never throttled.
    private val lastDiagnosticAt = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private fun diagnosticThrottled(eventType: String, sourcePackage: String?): Boolean {
        val key = "$eventType|${sourcePackage.orEmpty()}"
        val now = timeProvider.nowMillis()
        val last = lastDiagnosticAt[key]
        if (last != null && now - last < DIAGNOSTIC_THROTTLE_MILLIS) return true
        lastDiagnosticAt[key] = now
        if (lastDiagnosticAt.size > 64) lastDiagnosticAt.clear()
        return false
    }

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
        if (severity == HistorySeverity.DIAGNOSTIC &&
            diagnosticThrottled(eventType, sourcePackage)
        ) return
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

private const val DIAGNOSTIC_THROTTLE_MILLIS = 60_000L
