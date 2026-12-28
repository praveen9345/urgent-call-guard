package com.example.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.model.HistoryCategory
import com.example.model.HistoryEntry
import com.example.model.HistorySeverity
import com.example.model.RingerModeState

@Entity(
    tableName = "history_entries",
    indices = [
        Index(value = ["timestampMillis"]),
        Index(value = ["category"])
    ]
)
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMillis: Long,
    val category: String,
    val eventType: String,
    val message: String,
    val result: String,
    val reason: String?,
    val sourcePackage: String?,
    val previousMode: String?,
    val resultingMode: String?,
    val activeProgressCount: Int?,
    val emergencySessionId: String?,
    val severity: String
) {
    fun toDomain(): HistoryEntry = HistoryEntry(
        id = id,
        timestampMillis = timestampMillis,
        category = HistoryCategory.entries.firstOrNull { it.name == category }
            ?: HistoryCategory.ERROR,
        eventType = eventType,
        message = message,
        result = result,
        reason = reason,
        sourcePackage = sourcePackage,
        previousMode = RingerModeState.fromNameOrNull(previousMode),
        resultingMode = RingerModeState.fromNameOrNull(resultingMode),
        activeProgressCount = activeProgressCount,
        emergencySessionId = emergencySessionId,
        severity = HistorySeverity.entries.firstOrNull { it.name == severity }
            ?: HistorySeverity.INFO
    )

    companion object {
        fun fromDomain(entry: HistoryEntry): HistoryEntity = HistoryEntity(
            id = entry.id,
            timestampMillis = entry.timestampMillis,
            category = entry.category.name,
            eventType = entry.eventType,
            message = entry.message,
            result = entry.result,
            reason = entry.reason,
            sourcePackage = entry.sourcePackage,
            previousMode = entry.previousMode?.name,
            resultingMode = entry.resultingMode?.name,
            activeProgressCount = entry.activeProgressCount,
            emergencySessionId = entry.emergencySessionId,
            severity = entry.severity.name
        )
    }
}
