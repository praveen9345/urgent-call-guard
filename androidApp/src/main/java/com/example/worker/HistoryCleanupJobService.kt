package com.example.worker

import android.app.job.JobParameters
import android.app.job.JobService
import com.example.UrgentCallGuardApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Battery-efficient periodic JobService (runs at most once every 24h when battery is not low)
 * to prune expired Room History records according to the user's retention setting.
 */
class HistoryCleanupJobService : JobService() {

    private var cleanupJob: Job? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        val app = application as? UrgentCallGuardApp ?: return false
        cleanupJob = CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = app.container.preferencesRepository.getSettings()
                val nowMillis = app.container.timeProvider.nowMillis()
                app.container.historyRepository.pruneExpiredEntries(
                    retentionDays = settings.historyRetentionDays,
                    nowMillis = nowMillis
                )
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        cleanupJob?.cancel()
        return true
    }
}
