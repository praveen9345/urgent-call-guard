package com.example.worker

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.example.UrgentCallGuardApp
import com.example.domain.ProtectionServicePolicy
import com.example.notification.AndroidEmergencyNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Engine-facing control so unit tests can fake start/stop decisions. */
interface ProtectionServiceControl {
    fun start()
    fun stop()
    /** Ask Android to rebind the notification listener (swipe-away survival). */
    fun requestListenerRebind() = Unit
}

object NoOpProtectionServiceControl : ProtectionServiceControl {
    override fun start() = Unit
    override fun stop() = Unit
}

class AndroidProtectionServiceControl(
    private val context: Context
) : ProtectionServiceControl {
    @Volatile private var lastRebindAtMillis: Long = 0L

    override fun start() = ProtectionForegroundService.start(context)
    override fun stop() = ProtectionForegroundService.stop(context)
    override fun requestListenerRebind() {
        // Throttle: rebind is a system binder round-trip; health
        // refreshes must not spam it (perf, 2026-12-28).
        val now = System.currentTimeMillis()
        if (now - lastRebindAtMillis < REBIND_THROTTLE_MILLIS) return
        lastRebindAtMillis = now
        runCatching {
            android.service.notification.NotificationListenerService.requestRebind(
                android.content.ComponentName(
                    context,
                    com.example.notification.MissedCallNotificationListener::class.java
                )
            )
        }
    }
}

/**
 * Keeps the process (and therefore the notification listener) alive while
 * protection is ON, so repeated missed calls are never missed when the
 * app is closed or in the background (user 2026-12-28, strict).
 *
 * FGS type: specialUse. phoneCall type requires the telecom default-dialer
 * role, which UrgentCall must not take; connectedDevice does not fit.
 * Play Console declaration at release: specialUse subtype in the manifest
 * explains the missed-call protection use case.
 */
class ProtectionForegroundService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var initialized = false
    @Volatile private var lastStatusPostAtMillis = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        expectedRunning = true
        // Already running: re-starting must be a no-op. Re-running init
        // (notification repost, DataStore reads, recovery) on every
        // start() call was half of an infinite loop slowing the phone.
        if (initialized) {
            // Android 14+ lets the user swipe the FGS notification away
            // while the service keeps running; a later start() (app
            // open / watchdog) must bring the visible Protection note
            // back. Throttled so this can never become the old loop.
            val now = System.currentTimeMillis()
            if (now - lastStatusPostAtMillis >= STATUS_REPOST_THROTTLE_MILLIS) {
                lastStatusPostAtMillis = now
                scope.launch {
                    val app2 = application as? UrgentCallGuardApp ?: return@launch
                    val settings = app2.container.preferencesRepository.getSettings()
                    app2.container.emergencyNotifier.showProtectionStatusNotification(
                        settings.missedCallsRequired, settings.detectionWindowMinutes
                    )
                }
            }
            return START_STICKY
        }
        initialized = true
        lastStatusPostAtMillis = System.currentTimeMillis()
        // Foreground immediately (system deadline), real numbers below.
        startForegroundWith(missedCallsRequired = 2, windowMinutes = 15)
        val app = application as? UrgentCallGuardApp
        if (app == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        scope.launch {
            val settings = app.container.preferencesRepository.getSettings()
            val state = app.container.preferencesRepository.getState()
            if (!ProtectionServicePolicy.shouldRunForegroundService(
                    settings.setupCompleted, state.monitoringEnabled
                )
            ) {
                expectedRunning = false
                stopSelf()
                return@launch
            }
            startForegroundWith(settings.missedCallsRequired, settings.detectionWindowMinutes)
            // Listener may have been unbound while the process was dead.
            app.container.escalationEngine.onStateRecovery(
                "Protection service start", startProtectionService = false
            )
        }
        return START_STICKY
    }

    private fun startForegroundWith(missedCallsRequired: Int, windowMinutes: Int) {
        // Reuse the container notifier: a fresh one re-decoded the
        // large-icon bitmap on every call.
        val notifier = (application as? UrgentCallGuardApp)
            ?.container?.emergencyNotifier as? AndroidEmergencyNotifier
            ?: AndroidEmergencyNotifier(this)
        val notification =
            notifier.buildProtectionStatusNotification(missedCallsRequired, windowMinutes)
        val promoted = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    AndroidEmergencyNotifier.NOTIF_ID_STATUS,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(AndroidEmergencyNotifier.NOTIF_ID_STATUS, notification)
            }
        }.isSuccess
        if (!promoted) {
            // Never silent failure: keep a visible Protection note and
            // warn; health job / next app open retries the service.
            val app = application as? UrgentCallGuardApp
            runCatching {
                app?.container?.emergencyNotifier?.showProtectionStatusNotification(
                    missedCallsRequired, windowMinutes
                )
            }
            runCatching { app?.container?.emergencyNotifier?.showHealthAttentionNotification() }
        }
    }

    override fun onDestroy() {
        initialized = false
        scope.cancel()
        if (expectedRunning) {
            // Killed while protection ON: warn the user with a fix path and
            // let the health job / next app open restart the service.
            val app = application as? UrgentCallGuardApp
            runCatching { app?.container?.emergencyNotifier?.showHealthAttentionNotification() }
            runCatching { app?.container?.restorationScheduler?.schedulePeriodicHealthCheck() }
        }
        super.onDestroy()
    }

    companion object {
        @Volatile
        var expectedRunning: Boolean = false
            private set

        fun start(context: Context) {
            expectedRunning = true
            runCatching {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, ProtectionForegroundService::class.java)
                )
            }
        }

        fun stop(context: Context) {
            expectedRunning = false
            runCatching {
                context.stopService(Intent(context, ProtectionForegroundService::class.java))
            }
        }
    }
}

private const val REBIND_THROTTLE_MILLIS = 5L * 60L * 1000L
private const val STATUS_REPOST_THROTTLE_MILLIS = 30_000L
