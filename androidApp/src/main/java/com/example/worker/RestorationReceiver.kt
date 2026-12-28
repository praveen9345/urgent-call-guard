package com.example.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.MainActivity
import com.example.UrgentCallGuardApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class RestorationReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val app = context.applicationContext as? UrgentCallGuardApp ?: return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (action) {
                    ACTION_RESTORE_EMERGENCY -> {
                        val sessionId = intent.getStringExtra(EXTRA_SESSION_ID)
                        app.container.escalationEngine.onEmergencyTimerExpired(sessionId)
                    }
                    ACTION_COOLDOWN_END -> {
                        app.container.escalationEngine.onCooldownTimerExpired()
                    }
                    ACTION_END_EMERGENCY_MANUAL -> {
                        app.container.escalationEngine.endEmergencyModeManually()
                    }
                    ACTION_STOP_ESCALATION -> {
                        app.container.emergencyNotifier.dismissEscalationAlert()
                        app.container.escalationEngine.endEmergencyModeManually()
                    }
                    ACTION_TAP_ESCALATION -> {
                        // Tap popup: stop alert, dismiss, open app.
                        app.container.emergencyNotifier.dismissEscalationAlert()
                        runCatching {
                            context.startActivity(
                                Intent(context, MainActivity::class.java).apply {
                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                                }
                            )
                        }
                    }
                    ACTION_SNOOZE_ESCALATION -> {
                        // Silence the alert only; phone stays loud, restore timer keeps running.
                        app.container.emergencyNotifier.dismissEscalationAlert()
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_RESTORE_EMERGENCY = "com.example.action.RESTORE_EMERGENCY"
        const val ACTION_COOLDOWN_END = "com.example.action.COOLDOWN_END"
        const val ACTION_END_EMERGENCY_MANUAL = "com.example.action.END_EMERGENCY_MANUAL"
        const val ACTION_STOP_ESCALATION = "com.example.action.STOP_ESCALATION"
        const val ACTION_SNOOZE_ESCALATION = "com.example.action.SNOOZE_ESCALATION"
        const val ACTION_TAP_ESCALATION = "com.example.action.TAP_ESCALATION"
        const val EXTRA_SESSION_ID = "extra_session_id"
    }
}
