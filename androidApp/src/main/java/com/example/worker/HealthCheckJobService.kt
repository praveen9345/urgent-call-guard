package com.example.worker

import android.app.job.JobParameters
import android.app.job.JobService
import com.example.UrgentCallGuardApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Periodic protection health check (every ~6h, persisted). If a required
 * permission or battery setting broke, the engine posts one plain-words
 * notification with a fix path. No new permissions, fully offline.
 */
class HealthCheckJobService : JobService() {

    private var checkJob: Job? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        val app = application as? UrgentCallGuardApp ?: return false
        checkJob = CoroutineScope(Dispatchers.IO).launch {
            try {
                app.container.escalationEngine.refreshPermissionAndDialerHealth()
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        checkJob?.cancel()
        return true
    }
}
