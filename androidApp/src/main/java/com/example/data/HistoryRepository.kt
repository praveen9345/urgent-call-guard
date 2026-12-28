package com.example.data

import com.example.database.HistoryDao
import com.example.database.HistoryEntity
import com.example.model.HistoryCategory
import com.example.model.HistoryEntry
import com.example.model.HistorySeverity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

interface HistoryRepository {
    val entriesFlow: Flow<List<HistoryEntry>>
    suspend fun record(entry: HistoryEntry): Result<Long>
    suspend fun getAllOnce(): Result<List<HistoryEntry>>
    suspend fun clearAllAndLog(nowMillis: Long): Result<Unit>
    suspend fun pruneExpiredEntries(retentionDays: Int?, nowMillis: Long): Result<Int>
    fun formatAsCsv(entries: List<HistoryEntry>, zoneId: ZoneId = ZoneId.systemDefault()): String
    fun formatAsJson(entries: List<HistoryEntry>, zoneId: ZoneId = ZoneId.systemDefault()): String
}

class RoomHistoryRepository(
    private val historyDao: HistoryDao
) : HistoryRepository {

    override val entriesFlow: Flow<List<HistoryEntry>> = historyDao.observeAll()
        .map { list -> list.map { it.toDomain() } }
        .catch { emit(emptyList()) }

    override suspend fun record(entry: HistoryEntry): Result<Long> = runCatching {
        historyDao.insert(HistoryEntity.fromDomain(entry))
    }

    override suspend fun getAllOnce(): Result<List<HistoryEntry>> = runCatching {
        historyDao.getAllOnce().map { it.toDomain() }
    }

    override suspend fun clearAllAndLog(nowMillis: Long): Result<Unit> = runCatching {
        historyDao.deleteAll()
        historyDao.insert(
            HistoryEntity.fromDomain(
                HistoryEntry(
                    timestampMillis = nowMillis,
                    category = HistoryCategory.USER_ACTION,
                    eventType = "HISTORY_CLEARED",
                    message = "History cleared by user",
                    result = "Cleared",
                    severity = HistorySeverity.INFO
                )
            )
        )
        Unit
    }

    override suspend fun pruneExpiredEntries(retentionDays: Int?, nowMillis: Long): Result<Int> =
        runCatching {
            if (retentionDays == null || retentionDays <= 0) return@runCatching 0
            val retentionMillis = retentionDays.toLong() * MILLIS_PER_DAY
            val cutoffMillis = nowMillis - retentionMillis
            if (cutoffMillis <= 0L) return@runCatching 0
            val deleted = historyDao.deleteOlderThan(cutoffMillis)
            if (deleted > 0) {
                val periodLabel = if (retentionDays == 365) "1 year" else "$retentionDays days"
                historyDao.insert(
                    HistoryEntity.fromDomain(
                        HistoryEntry(
                            timestampMillis = nowMillis,
                            category = HistoryCategory.RECOVERY,
                            eventType = "RETENTION_CLEANUP",
                            message = "Removed $deleted History entries older than $periodLabel.",
                            result = "Cleaned",
                            reason = "Retention policy ($periodLabel)",
                            severity = HistorySeverity.DIAGNOSTIC
                        )
                    )
                )
            }
            deleted
        }

    override fun formatAsCsv(entries: List<HistoryEntry>, zoneId: ZoneId): String {
        val formatter = DateTimeFormatter.ISO_OFFSET_DATE_TIME.withZone(zoneId)
        val sb = StringBuilder()
        sb.appendLine("timestamp,category,event_type,message,result,reason,source_package,previous_mode,resulting_mode,progress_count,session_id")
        for (entry in entries) {
            val ts = formatter.format(Instant.ofEpochMilli(entry.timestampMillis))
            val cols = listOf(
                ts,
                entry.category.label,
                entry.eventType,
                entry.message,
                entry.result,
                entry.reason.orEmpty(),
                entry.sourcePackage.orEmpty(),
                entry.previousMode?.displayName.orEmpty(),
                entry.resultingMode?.displayName.orEmpty(),
                entry.activeProgressCount?.toString().orEmpty(),
                entry.emergencySessionId.orEmpty()
            )
            sb.appendLine(cols.joinToString(",") { escapeCsv(it) })
        }
        return sb.toString()
    }

    override fun formatAsJson(entries: List<HistoryEntry>, zoneId: ZoneId): String {
        val formatter = DateTimeFormatter.ISO_OFFSET_DATE_TIME.withZone(zoneId)
        val sb = StringBuilder()
        sb.append("[\n")
        entries.forEachIndexed { index, entry ->
            val ts = formatter.format(Instant.ofEpochMilli(entry.timestampMillis))
            sb.append("  {\n")
            sb.append("    \"timestamp\": ").append(jsonString(ts)).append(",\n")
            sb.append("    \"category\": ").append(jsonString(entry.category.label)).append(",\n")
            sb.append("    \"eventType\": ").append(jsonString(entry.eventType)).append(",\n")
            sb.append("    \"message\": ").append(jsonString(entry.message)).append(",\n")
            sb.append("    \"result\": ").append(jsonString(entry.result)).append(",\n")
            sb.append("    \"reason\": ").append(jsonNullableString(entry.reason)).append(",\n")
            sb.append("    \"sourcePackage\": ").append(jsonNullableString(entry.sourcePackage)).append(",\n")
            sb.append("    \"previousMode\": ").append(jsonNullableString(entry.previousMode?.displayName)).append(",\n")
            sb.append("    \"resultingMode\": ").append(jsonNullableString(entry.resultingMode?.displayName)).append(",\n")
            sb.append("    \"progressCount\": ").append(entry.activeProgressCount?.toString() ?: "null").append(",\n")
            sb.append("    \"sessionId\": ").append(jsonNullableString(entry.emergencySessionId)).append(",\n")
            sb.append("    \"severity\": ").append(jsonString(entry.severity.label)).append("\n")
            sb.append("  }")
            if (index < entries.lastIndex) sb.append(",")
            sb.append("\n")
        }
        sb.append("]")
        return sb.toString()
    }

    private fun escapeCsv(value: String): String {
        val clean = value.replace("\r", " ").replace("\n", " ")
        return if (clean.contains(",") || clean.contains("\"") || clean.contains(" ")) {
            "\"${clean.replace("\"", "\"\"")}\""
        } else {
            clean
        }
    }

    private fun jsonNullableString(value: String?): String =
        if (value == null) "null" else jsonString(value)

    private fun jsonString(value: String): String {
        val escaped = buildString(value.length + 8) {
            append('"')
            for (ch in value) {
                when (ch) {
                    '"' -> append("\\\"")
                    '\\' -> append("\\\\")
                    '\b' -> append("\\b")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> if (ch.code < 0x20) {
                        append("\\u%04x".format(ch.code))
                    } else {
                        append(ch)
                    }
                }
            }
            append('"')
        }
        return escaped
    }

    companion object {
        private const val MILLIS_PER_DAY = 86_400_000L
    }
}
