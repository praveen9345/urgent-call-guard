package com.example.notification

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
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
}

class AndroidEmergencyNotifier(
    private val context: Context
) : EmergencyNotifier {

    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    override fun ensureChannels() {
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

        notificationManager.createNotificationChannel(emergencyChannel)
        notificationManager.createNotificationChannel(alertChannel)
    }

    override fun showEmergencyActiveNotification(session: EmergencySession, missedCallCount: Int) {
        if (!canPostNotifications()) return
        ensureChannels()

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            context,
            REQ_OPEN_MAIN,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val endIntent = Intent(context, RestorationReceiver::class.java).apply {
            action = RestorationReceiver.ACTION_END_EMERGENCY_MANUAL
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
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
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
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(loc.getString(R.string.notif_permission_warning_title))
            .setContentText(loc.getString(R.string.notif_permission_warning_body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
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

    companion object {
        const val CHANNEL_EMERGENCY_ID = "emergency_ringing"
        const val CHANNEL_ALERTS_ID = "urgent_alerts"
        private const val NOTIF_ID_EMERGENCY = 1001
        private const val NOTIF_ID_WARNING = 1002
        private const val REQ_OPEN_MAIN = 2001
        private const val REQ_END_EMERGENCY = 2002
        private const val REQ_OPEN_ALERTS = 2003
    }
}
