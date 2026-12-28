package com.example.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.UrgentCallGuardApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Minimal recovery receiver for device reboot, app update, system clock change, and timezone change.
 * Required only to re-evaluate whether an active emergency ringing period expired while the device
 * was powered off (or reschedule its restoration alarm) and re-arm periodic history cleanup.
 */
class SystemEventRecoveryReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action !in ALLOWED_ACTIONS) return
        val app = context.applicationContext as? UrgentCallGuardApp ?: return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.container.restorationScheduler.schedulePeriodicHistoryCleanup()
                app.container.escalationEngine.onStateRecovery(source = action.substringAfterLast('.'))
                // Strict background: protection ON before reboot/update must
                // come back by itself, app closed or not.
                val settings = app.container.preferencesRepository.getSettings()
                val state = app.container.preferencesRepository.getState()
                if (com.example.domain.ProtectionServicePolicy.shouldRestartOnSystemEvent(
                        action, settings.setupCompleted, state.monitoringEnabled
                    )
                ) {
                    ProtectionForegroundService.start(context)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private val ALLOWED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED
        )
    }
}
