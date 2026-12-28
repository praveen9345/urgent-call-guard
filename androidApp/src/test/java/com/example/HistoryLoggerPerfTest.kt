package com.example

import com.example.data.HistoryRepository
import com.example.domain.HistoryLogger
import com.example.domain.TimeProvider
import com.example.model.HistoryCategory
import com.example.model.HistoryEntry
import com.example.model.HistorySeverity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId

/** Perf guard: diagnostic rows throttled, real events never dropped. */
class HistoryLoggerPerfTest {

    private class FakeRepo : HistoryRepository {
        val entries = mutableListOf<HistoryEntry>()
        override val entriesFlow: Flow<List<HistoryEntry>> =
            MutableStateFlow(emptyList())
        override suspend fun record(entry: HistoryEntry): Result<Long> {
            entries.add(entry)
            return Result.success(entries.size.toLong())
        }
        override suspend fun getAllOnce(): Result<List<HistoryEntry>> =
            Result.success(entries.toList())
        override suspend fun clearAllAndLog(nowMillis: Long): Result<Unit> =
            Result.success(Unit)
        override suspend fun pruneExpiredEntries(
            retentionDays: Int?,
            nowMillis: Long
        ): Result<Int> = Result.success(0)
        override fun formatAsCsv(entries: List<HistoryEntry>, zoneId: ZoneId): String = ""
        override fun formatAsJson(entries: List<HistoryEntry>, zoneId: ZoneId): String = ""
    }

    @Test
    fun diagnosticSpamThrottledInfoNeverDropped() = runBlocking {
        val repo = FakeRepo()
        var now = 1_000_000L
        val logger = HistoryLogger(repo, object : TimeProvider {
            override fun nowMillis(): Long = now
        })
        repeat(20) {
            logger.log(
                HistoryCategory.IGNORED_EVENT, "DUPLICATE_NOTIFICATION_IGNORED",
                "dup", "Ignored", sourcePackage = "com.whatsapp",
                severity = HistorySeverity.DIAGNOSTIC
            )
        }
        assertEquals(1, repo.entries.size)
        repeat(3) {
            logger.log(
                HistoryCategory.CALL_DETECTION, "MISSED_CALL_COUNTED",
                "counted", "Counting", severity = HistorySeverity.INFO
            )
        }
        assertEquals(4, repo.entries.size)
        now += 61_000L
        logger.log(
            HistoryCategory.IGNORED_EVENT, "DUPLICATE_NOTIFICATION_IGNORED",
            "dup", "Ignored", sourcePackage = "com.whatsapp",
            severity = HistorySeverity.DIAGNOSTIC
        )
        assertEquals(5, repo.entries.size)
    }
}
