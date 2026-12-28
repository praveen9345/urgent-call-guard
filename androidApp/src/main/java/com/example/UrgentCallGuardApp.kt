package com.example

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class UrgentCallGuardApp : Application() {

    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.emergencyNotifier.ensureChannels()
        container.restorationScheduler.schedulePeriodicHistoryCleanup()
        container.restorationScheduler.schedulePeriodicHealthCheck()

        appScope.launch {
            container.escalationEngine.onStateRecovery(source = "Application startup")
            val settings = container.preferencesRepository.getSettings()
            container.historyRepository.pruneExpiredEntries(
                retentionDays = settings.historyRetentionDays,
                nowMillis = container.timeProvider.nowMillis()
            )
        }
    }
}
