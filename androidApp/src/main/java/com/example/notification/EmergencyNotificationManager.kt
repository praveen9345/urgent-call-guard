package com.example.notification

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.domain.NotificationIds
import com.example.domain.StatusNotificationPolicy
import com.example.R
import com.example.i18n.LocaleHelper
import com.example.model.EmergencySession
import com.example.model.RingerModeState
import com.example.worker.RestorationReceiver
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

interface EmergencyNotifier {
    fun ensureChannels()
    fun showEmergencyActiveNotification(session: EmergencySession, missedCallCount: Int)
    fun dismissEmergencyNotification()
    fun showPermissionAttentionNotification()
    fun dismissPermissionAttentionNotification()
    fun showEscalationAlert(missedCallCount: Int, gentle: Boolean, sessionId: String? = null)
    /** Dismiss + permanently suppress repost for [sessionId] (swipe/tap/Stop/Snooze). */
    fun dismissEscalationAlert(sessionId: String? = null)
    fun showHealthAttentionNotification()
    // Visible proof protection is ON (user: "no notification of app").
    fun showProtectionStatusNotification(missedCallsRequired: Int, windowMinutes: Int) {}
    fun dismissProtectionStatusNotification() {}
}

class AndroidEmergencyNotifier(
    private val context: Context
) : EmergencyNotifier {

    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    // Full-colour logo beside the notification text; the status-bar small
    // icon is the white shield outline (ic_stat_urgentcall).
    private val largeIconBitmap by lazy {
        BitmapFactory.decodeResource(context.resources, R.drawable.ic_notification_large)
    }

    @Volatile private var channelsReady = false

    // Swipe = never again for that session (user 2026-12-28). The
    // persisted EmergencySession.alertDismissed is the durable record;
    // these guard the in-process repost paths (timeout summary,
    // recovery) even before/without a session row (already-normal).
    // Protection-status dedup: same content inside 6h never reposts
    // (frequent popup with no missed call, user 2026-12-29).
    @Volatile private var lastStatusContentKey: String? = null
    @Volatile private var lastStatusPostedAtMillis: Long = 0L

    @Volatile private var activeAlertSessionId: String? = null
    @Volatile private var dismissedAlertSessionId: String? = null

    private fun alertSuppressed(sessionId: String?): Boolean =
        sessionId != null && sessionId == dismissedAlertSessionId

    override fun ensureChannels() {
        // Was: 5 createNotificationChannel binder calls + localized
        // context on EVERY notification post. Once per process is
        // enough (channel names refresh on next process start).
        if (channelsReady) return
        synchronized(this) {
            if (channelsReady) return
            createChannels()
            channelsReady = true
        }
    }

    private fun createChannels() {
        val loc = LocaleHelper.localizedContext(context)
        val emergencyChannel = NotificationChannel(
            CHANNEL_EMERGENCY_ID,
            loc.getString(R.string.channel_emergency_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = loc.getString(R.string.channel_emergency_desc)
            setShowBadge(true)
        }

        val alertChannel = NotificationChannel(
            CHANNEL_ALERTS_ID,
            loc.getString(R.string.channel_alerts_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = loc.getString(R.string.channel_alerts_desc)
        }

        val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        val alarmAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val escalationChannel = NotificationChannel(
            CHANNEL_ESCALATION_ID,
            loc.getString(R.string.channel_escalation_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = loc.getString(R.string.channel_escalation_desc)
            setSound(alarmSound, alarmAttributes)
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 400, 200, 600, 200, 900)
            setBypassDnd(true)
        }
        val gentleChannel = NotificationChannel(
            CHANNEL_GENTLE_ID,
            loc.getString(R.string.channel_gentle_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = loc.getString(R.string.channel_gentle_desc)
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 200, 300, 200)
        }

        notificationManager.createNotificationChannel(emergencyChannel)
        notificationManager.createNotificationChannel(alertChannel)
        notificationManager.createNotificationChannel(escalationChannel)
        notificationManager.createNotificationChannel(gentleChannel)
        // LOW + silent (v3): visible in the shade, never heads-up.
        // v2 DEFAULT kept popping up on Motorola whenever the note
        // was reposted (user 2026-12-29, no missed call). Importance
        // is locked per channel ID, hence the new v3 ID.
        val statusChannel = NotificationChannel(
            CHANNEL_STATUS_ID,
            loc.getString(R.string.channel_status_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = loc.getString(R.string.channel_status_desc)
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }
        notificationManager.createNotificationChannel(statusChannel)
        runCatching { notificationManager.deleteNotificationChannel("protection_status") }
        runCatching { notificationManager.deleteNotificationChannel("protection_status_v2") }
    }

    override fun showProtectionStatusNotification(missedCallsRequired: Int, windowMinutes: Int) {
        if (!canPostNotifications()) return
        ensureChannels()
        if (!channelEnabled(CHANNEL_STATUS_ID)) return
        // Same content inside 6h: no repost, no re-alert. Watchdog /
        // health refresh / app open must never popup this note.
        val key = StatusNotificationPolicy.contentKey(missedCallsRequired, windowMinutes)
        val now = System.currentTimeMillis()
        if (!StatusNotificationPolicy.shouldPost(
                lastStatusContentKey, key, lastStatusPostedAtMillis, now
            )
        ) return
        val posted = runCatching {
            NotificationManagerCompat.from(context)
                .notify(NOTIF_ID_STATUS, buildProtectionStatusNotification(missedCallsRequired, windowMinutes))
        }.isSuccess
        if (posted) markProtectionStatusPosted(missedCallsRequired, windowMinutes)
    }

    /** FGS startForeground posted it: record so notify() won't repeat. */
    fun markProtectionStatusPosted(missedCallsRequired: Int, windowMinutes: Int) {
        lastStatusContentKey =
            StatusNotificationPolicy.contentKey(missedCallsRequired, windowMinutes)
        lastStatusPostedAtMillis = System.currentTimeMillis()
    }

    /** Same quiet status notification, built for the foreground service. */
    fun buildProtectionStatusNotification(
        missedCallsRequired: Int,
        windowMinutes: Int
    ): android.app.Notification {
        ensureChannels()
        val loc = LocaleHelper.localizedContext(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            context, REQ_OPEN_MAIN, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val body = loc.getString(R.string.notif_protection_on_body, missedCallsRequired, windowMinutes)
        return NotificationCompat.Builder(context, CHANNEL_STATUS_ID)
            .setSmallIcon(R.drawable.ic_stat_urgentcall)
            .setLargeIcon(largeIconBitmap)
            .setContentTitle(loc.getString(R.string.notif_protection_on_title))
            .setContentText(body)
            // Visible FGS status: LOW channel + silent + onlyAlertOnce
            // + no defaults = seen in shade, never heads-up/popup,
            // no sound, no vibration, on any repost.
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setDefaults(0)
            .setVibrate(null)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setContentIntent(pending)
            .build()
    }

    override fun dismissProtectionStatusNotification() {
        lastStatusContentKey = null
        lastStatusPostedAtMillis = 0L
        runCatching { NotificationManagerCompat.from(context).cancel(NOTIF_ID_STATUS) }
    }

    override fun showEmergencyActiveNotification(session: EmergencySession, missedCallCount: Int) {
        // Dismissed once = never repost for this session, recovery and
        // watchdog included. Only a new session may popup again.
        if (!AlertLifecycle.mayPostUrgentPopup(session.alertDismissed)) return
        if (alertSuppressed(session.sessionId)) return
        if (!canPostNotifications()) return
        ensureChannels()
        if (!channelEnabled(CHANNEL_EMERGENCY_ID)) return

        // Tap = open app + dismiss permanently for this session;
        // swipe (deleteIntent) = dismiss permanently, never repost.
        val tapIntent = Intent(context, RestorationReceiver::class.java).apply {
            action = RestorationReceiver.ACTION_TAP_ESCALATION
            putExtra(RestorationReceiver.EXTRA_SESSION_ID, session.sessionId)
        }
        val openPendingIntent = PendingIntent.getBroadcast(
            context,
            REQ_TAP_ESCALATION,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val swipeIntent = Intent(context, RestorationReceiver::class.java).apply {
            action = RestorationReceiver.ACTION_SWIPE_ESCALATION
            putExtra(RestorationReceiver.EXTRA_SESSION_ID, session.sessionId)
        }
        val swipePendingIntent = PendingIntent.getBroadcast(
            context,
            REQ_SWIPE_ESCALATION,
            swipeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val endIntent = Intent(context, RestorationReceiver::class.java).apply {
            action = RestorationReceiver.ACTION_END_EMERGENCY_MANUAL
            putExtra(RestorationReceiver.EXTRA_SESSION_ID, session.sessionId)
        }
        val endPendingIntent = PendingIntent.getBroadcast(
            context,
            REQ_END_EMERGENCY,
            endIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val loc = LocaleHelper.localizedContext(context)
        val title = loc.getString(R.string.notif_emergency_title, missedCallCount)
        val prevModeName = localizedModeName(loc, session.previousRingerMode)
        val body = if (session.plannedEndAtMillis != null) {
            val endText = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
                .withLocale(Locale.getDefault())
                .withZone(ZoneId.systemDefault())
                .format(Instant.ofEpochMilli(session.plannedEndAtMillis!!))
            loc.getString(R.string.notif_emergency_body_timed, prevModeName, endText)
        } else {
            loc.getString(R.string.notif_emergency_body_manual, prevModeName)
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_EMERGENCY_ID)
            .setSmallIcon(R.drawable.ic_stat_urgentcall)
            .setLargeIcon(largeIconBitmap)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            // Never ongoing: user must always be able to swipe/tap it away
            // (stuck-popup bug 2026-12-28). Restore timer keeps running.
            .setOngoing(false)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setDeleteIntent(swipePendingIntent)
            .setContentIntent(openPendingIntent)
            .addAction(
                0,
                loc.getString(R.string.notif_end_emergency_action),
                endPendingIntent
            )
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIF_ID_EMERGENCY, notification)
        }
    }

    override fun dismissEmergencyNotification() {
        runCatching {
            NotificationManagerCompat.from(context).cancel(NOTIF_ID_EMERGENCY)
        }
    }

    override fun showPermissionAttentionNotification() {
        if (!canPostNotifications()) return
        ensureChannels()

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            context,
            REQ_OPEN_ALERTS,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val loc = LocaleHelper.localizedContext(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS_ID)
            .setSmallIcon(R.drawable.ic_stat_urgentcall)
            .setLargeIcon(largeIconBitmap)
            .setContentTitle(loc.getString(R.string.notif_permission_warning_title))
            .setContentText(loc.getString(R.string.notif_permission_warning_body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPendingIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIF_ID_WARNING, notification)
        }
    }

    override fun dismissPermissionAttentionNotification() {
        runCatching {
            NotificationManagerCompat.from(context).cancel(NOTIF_ID_WARNING)
        }
    }


    override fun showEscalationAlert(missedCallCount: Int, gentle: Boolean, sessionId: String?) {
        if (alertSuppressed(sessionId)) return
        if (!canPostNotifications()) return
        ensureChannels()
        if (!channelEnabled(if (gentle) CHANNEL_GENTLE_ID else CHANNEL_ESCALATION_ID)) return
        activeAlertSessionId = sessionId
        val loc = LocaleHelper.localizedContext(context)
        // Tap = open app + stop alert + dismiss (AlertLifecycle.Tap).
        fun actionPending(action: String, requestCode: Int): PendingIntent {
            val intent = Intent(context, RestorationReceiver::class.java).apply {
                this.action = action
                putExtra(RestorationReceiver.EXTRA_SESSION_ID, sessionId)
            }
            return PendingIntent.getBroadcast(
                context, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
        val openPending = actionPending(
            RestorationReceiver.ACTION_TAP_ESCALATION, REQ_TAP_ESCALATION
        )
        val stopPending = actionPending(
            RestorationReceiver.ACTION_STOP_ESCALATION, REQ_STOP_ESCALATION
        )
        val snoozePending = actionPending(
            RestorationReceiver.ACTION_SNOOZE_ESCALATION, REQ_SNOOZE_ESCALATION
        )
        // Swipe is its own action: permanent dismiss for this session.
        val swipePending = actionPending(
            RestorationReceiver.ACTION_SWIPE_ESCALATION, REQ_SWIPE_ESCALATION
        )
        val title = loc.getString(R.string.notif_escalation_title, missedCallCount)
        val body = loc.getString(
            if (gentle) R.string.notif_escalation_body_gentle
            else R.string.notif_escalation_body
        )
        val notification = NotificationCompat.Builder(
            context, if (gentle) CHANNEL_GENTLE_ID else CHANNEL_ESCALATION_ID
        )
            .setSmallIcon(R.drawable.ic_stat_urgentcall)
            .setLargeIcon(largeIconBitmap)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(
                if (gentle) NotificationCompat.PRIORITY_DEFAULT
                else NotificationCompat.PRIORITY_MAX
            )
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            // Dismissible always: swipe/tap/Stop/Snooze all end it.
            // No FLAG_INSISTENT: alarm sound must not loop forever
            // (phone-hang + stuck popup bug 2026-12-28).
            .setOngoing(false)
            .setAutoCancel(true)
            .setTimeoutAfter(AlertLifecycle.ALERT_TIMEOUT_MILLIS)
            .setOnlyAlertOnce(true)
            .setDeleteIntent(swipePending)
            .setContentIntent(openPending)
            .addAction(0, loc.getString(R.string.notif_escalation_stop), stopPending)
            .addAction(0, loc.getString(R.string.notif_escalation_snooze), snoozePending)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIF_ID_ESCALATION, notification)
        }
        if (!gentle) {
            startEscalatingVibration()
            startFlashBlink()
        }
        scheduleAlertTimeout(missedCallCount, sessionId)
    }

    private val alertHandler = Handler(Looper.getMainLooper())
    @Volatile private var alertGeneration = 0

    /**
     * After 60s: silence + replace loud popup with quiet summary.
     * Never if the user already swiped/tapped/Stopped/Snoozed:
     * dismissed means the popup never comes up again this session.
     */
    private fun scheduleAlertTimeout(missedCallCount: Int, sessionId: String?) {
        val generation = ++alertGeneration
        alertHandler.postDelayed({
            if (generation != alertGeneration) return@postDelayed
            if (alertSuppressed(sessionId)) return@postDelayed
            stopFlashBlink()
            runCatching { vibrator()?.cancel() }
            val loc = LocaleHelper.localizedContext(context)
            val tapIntent = Intent(context, RestorationReceiver::class.java).apply {
                action = RestorationReceiver.ACTION_TAP_ESCALATION
                putExtra(RestorationReceiver.EXTRA_SESSION_ID, sessionId)
            }
            val tapPending = PendingIntent.getBroadcast(
                context, REQ_TAP_ESCALATION, tapIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val swipeIntent = Intent(context, RestorationReceiver::class.java).apply {
                action = RestorationReceiver.ACTION_SWIPE_ESCALATION
                putExtra(RestorationReceiver.EXTRA_SESSION_ID, sessionId)
            }
            val swipePending = PendingIntent.getBroadcast(
                context, REQ_SWIPE_ESCALATION, swipeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val summary = NotificationCompat.Builder(context, CHANNEL_GENTLE_ID)
                .setSmallIcon(R.drawable.ic_stat_urgentcall)
                .setLargeIcon(largeIconBitmap)
                .setContentTitle(loc.getString(R.string.notif_escalation_title, missedCallCount))
                .setContentText(loc.getString(R.string.notif_escalation_body_gentle))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setOngoing(false)
                .setAutoCancel(true)
                .setSilent(true)
                .setOnlyAlertOnce(true)
                .setDeleteIntent(swipePending)
                .setContentIntent(tapPending)
                .build()
            runCatching {
                NotificationManagerCompat.from(context).notify(NOTIF_ID_ESCALATION, summary)
            }
        }, AlertLifecycle.ALERT_TIMEOUT_MILLIS)
    }

    override fun dismissEscalationAlert(sessionId: String?) {
        // Permanent for this session: timeout summary, recovery and
        // watchdog reposts are all suppressed from here on.
        dismissedAlertSessionId = sessionId ?: activeAlertSessionId
        alertGeneration++
        alertHandler.removeCallbacksAndMessages(null)
        stopFlashBlink()
        runCatching { vibrator()?.cancel() }
        runCatching { NotificationManagerCompat.from(context).cancel(NOTIF_ID_ESCALATION) }
    }

    override fun showHealthAttentionNotification() {
        // Same surface as permission attention, plain-words copy.
        if (!canPostNotifications()) return
        ensureChannels()
        val loc = LocaleHelper.localizedContext(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context, REQ_OPEN_ALERTS, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS_ID)
            .setSmallIcon(R.drawable.ic_stat_urgentcall)
            .setLargeIcon(largeIconBitmap)
            .setContentTitle(loc.getString(R.string.notif_health_title))
            .setContentText(loc.getString(R.string.notif_health_body))
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(loc.getString(R.string.notif_health_body))
            )
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIF_ID_WARNING, notification)
        }
    }

    private fun vibrator(): Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)
                ?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }.getOrNull()

    private fun startEscalatingVibration() {
        runCatching {
            val timings = longArrayOf(0, 300, 200, 500, 200, 800, 300, 800)
            val amplitudes = intArrayOf(0, 120, 0, 180, 0, 255, 0, 255)
            vibrator()?.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
        }
    }

    private val flashHandler = Handler(Looper.getMainLooper())
    @Volatile private var flashBlinking = false

    private fun startFlashBlink() {
        stopFlashBlink()
        val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return
        val cameraId = runCatching {
            cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull() ?: return
        flashBlinking = true
        var on = false
        var count = 0
        val runnable = object : Runnable {
            override fun run() {
                if (!flashBlinking || count >= 12) {
                    runCatching { cameraManager.setTorchMode(cameraId, false) }
                    flashBlinking = false
                    return
                }
                on = !on
                count++
                runCatching { cameraManager.setTorchMode(cameraId, on) }
                flashHandler.postDelayed(this, 350L)
            }
        }
        flashHandler.post(runnable)
    }

    private fun stopFlashBlink() {
        flashBlinking = false
        flashHandler.removeCallbacksAndMessages(null)
        runCatching {
            val cameraManager =
                context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            cameraManager?.cameraIdList?.forEach { id ->
                runCatching { cameraManager.setTorchMode(id, false) }
            }
        }
    }

    private fun localizedModeName(loc: Context, mode: RingerModeState): String = when (mode) {
        RingerModeState.SILENT -> loc.getString(R.string.ringer_mode_silent)
        RingerModeState.VIBRATE -> loc.getString(R.string.ringer_mode_vibrate)
        RingerModeState.NORMAL -> loc.getString(R.string.ringer_mode_normal)
        RingerModeState.UNKNOWN -> loc.getString(R.string.ringer_mode_unknown)
    }

    private fun canPostNotifications(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    /** False when the user switched this channel off (importance NONE). */
    private fun channelEnabled(id: String): Boolean = runCatching {
        val channel = notificationManager.getNotificationChannel(id)
        channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
    }.getOrDefault(true)

    companion object {
        const val CHANNEL_EMERGENCY_ID = "emergency_ringing"
        const val CHANNEL_ALERTS_ID = "urgent_alerts"
        const val CHANNEL_ESCALATION_ID = "escalation_alert"
        const val CHANNEL_GENTLE_ID = "escalation_gentle"
        const val CHANNEL_STATUS_ID = StatusNotificationPolicy.CHANNEL_ID
        private const val NOTIF_ID_EMERGENCY = NotificationIds.URGENT
        private const val NOTIF_ID_WARNING = NotificationIds.WARNING
        // Same ID as emergency-active: ONE urgent popup, never stacked.
        // Status (Protection) is a different ID: posting/cancelling it
        // can never cancel the urgent popup.
        private const val NOTIF_ID_ESCALATION = NotificationIds.URGENT
        const val NOTIF_ID_STATUS = NotificationIds.STATUS
        private const val REQ_OPEN_MAIN = 2001
        private const val REQ_END_EMERGENCY = 2002
        private const val REQ_OPEN_ALERTS = 2003
        private const val REQ_STOP_ESCALATION = 2004
        private const val REQ_SNOOZE_ESCALATION = 2005
        private const val REQ_TAP_ESCALATION = 2006
        private const val REQ_SWIPE_ESCALATION = 2007
    }
}
