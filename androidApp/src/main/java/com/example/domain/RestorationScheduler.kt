package com.example.domain

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.worker.HealthCheckJobService
import com.example.worker.HistoryCleanupJobService
import com.example.worker.RestorationReceiver

interface RestorationScheduler {
    fun scheduleEmergencyEnd(sessionId: String, triggerAtMillis: Long)
    fun cancelEmergencyEnd()
    fun scheduleCooldownEnd(triggerAtMillis: Long)
    fun cancelCooldownEnd()
    fun schedulePeriodicHistoryCleanup()
    fun schedulePeriodicHealthCheck()
}

class AndroidRestorationScheduler(
    private val context: Context
) : RestorationScheduler {

    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    override fun scheduleEmergencyEnd(sessionId: String, triggerAtMillis: Long) {
        val intent = Intent(context, RestorationReceiver::class.java).apply {
            action = RestorationReceiver.ACTION_RESTORE_EMERGENCY
            putExtra(RestorationReceiver.EXTRA_SESSION_ID, sessionId)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            REQ_EMERGENCY_END,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        scheduleAllowWhileIdle(triggerAtMillis, pendingIntent)
    }

    override fun cancelEmergencyEnd() {
        val intent = Intent(context, RestorationReceiver::class.java).apply {
            action = RestorationReceiver.ACTION_RESTORE_EMERGENCY
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            REQ_EMERGENCY_END,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    override fun scheduleCooldownEnd(triggerAtMillis: Long) {
        val intent = Intent(context, RestorationReceiver::class.java).apply {
            action = RestorationReceiver.ACTION_COOLDOWN_END
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            REQ_COOLDOWN_END,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        scheduleAllowWhileIdle(triggerAtMillis, pendingIntent)
    }

    override fun cancelCooldownEnd() {
        val intent = Intent(context, RestorationReceiver::class.java).apply {
            action = RestorationReceiver.ACTION_COOLDOWN_END
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            REQ_COOLDOWN_END,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    override fun schedulePeriodicHistoryCleanup() {
        val jobScheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
        val existing = jobScheduler.getPendingJob(JOB_ID_HISTORY_CLEANUP)
        if (existing != null) return

        val component = ComponentName(context, HistoryCleanupJobService::class.java)
        val jobInfo = JobInfo.Builder(JOB_ID_HISTORY_CLEANUP, component)
            .setPeriodic(24L * 60L * 60L * 1000L)
            .setRequiresBatteryNotLow(true)
            .setPersisted(true)
            .build()
        runCatching { jobScheduler.schedule(jobInfo) }
    }

    override fun schedulePeriodicHealthCheck() {
        val jobScheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
        if (jobScheduler.getPendingJob(JOB_ID_HEALTH_CHECK) != null) return
        val component = ComponentName(context, HealthCheckJobService::class.java)
        val jobInfo = JobInfo.Builder(JOB_ID_HEALTH_CHECK, component)
            .setPeriodic(6L * 60L * 60L * 1000L)
            .setPersisted(true)
            .build()
        runCatching { jobScheduler.schedule(jobInfo) }
    }

    private fun scheduleAllowWhileIdle(triggerAtMillis: Long, pendingIntent: PendingIntent) {
        val safeTriggerAt = maxOf(triggerAtMillis, System.currentTimeMillis() + 500L)
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
        try {
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, safeTriggerAt, pendingIntent)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, safeTriggerAt, pendingIntent)
            }
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, safeTriggerAt, pendingIntent)
        }
    }

    companion object {
        private const val REQ_EMERGENCY_END = 3001
        private const val REQ_COOLDOWN_END = 3002
        private const val JOB_ID_HISTORY_CLEANUP = 4001
        private const val JOB_ID_HEALTH_CHECK = 4002
    }
}
