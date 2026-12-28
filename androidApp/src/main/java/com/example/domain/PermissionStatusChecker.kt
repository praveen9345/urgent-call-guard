package com.example.domain

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.model.PermissionHealth
import com.example.notification.AndroidEmergencyNotifier
import com.example.notification.DialerDetector

interface PermissionStatusChecker {
    fun checkHealth(
        selectedDialerPackage: String?,
        listenerConnected: Boolean,
        additionalTrustedPackages: Set<String> = emptySet()
    ): PermissionHealth
}

class AndroidPermissionStatusChecker(
    private val context: Context,
    private val dialerDetector: DialerDetector
) : PermissionStatusChecker {

    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    override fun checkHealth(
        selectedDialerPackage: String?,
        listenerConnected: Boolean,
        additionalTrustedPackages: Set<String>
    ): PermissionHealth {
        val notifAccess = runCatching {
            NotificationManagerCompat.getEnabledListenerPackages(context)
                .contains(context.packageName)
        }.getOrDefault(false)

        val dndAccess = runCatching {
            notificationManager.isNotificationPolicyAccessGranted
        }.getOrDefault(false)

        val postNotificationsGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }

        // Channel switched off by user (importance NONE) silently
        // drops every notify() even with permission granted.
        // Null channel = not created yet = will be created enabled.
        fun channelEnabled(id: String): Boolean = runCatching {
            val channel = notificationManager.getNotificationChannel(id)
            channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
        }.getOrDefault(true)
        val urgentChannelEnabled =
            channelEnabled(AndroidEmergencyNotifier.CHANNEL_ESCALATION_ID) &&
                channelEnabled(AndroidEmergencyNotifier.CHANNEL_EMERGENCY_ID)
        val statusChannelEnabled =
            channelEnabled(AndroidEmergencyNotifier.CHANNEL_STATUS_ID)

        val batteryOptimizationIgnored = runCatching {
            val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: true
        }.getOrDefault(true)

        val allTrusted = buildSet {
            selectedDialerPackage?.takeIf { it.isNotBlank() }?.let(::add)
            additionalTrustedPackages.filter { it.isNotBlank() }.forEach(::add)
        }
        val unavailable = allTrusted.filterNot { dialerDetector.isPackageAvailable(it) }.toSet()
        val dialerAvailable = allTrusted.any { dialerDetector.isPackageAvailable(it) }

        return PermissionHealth(
            notificationAccessGranted = notifAccess,
            dndAccessGranted = dndAccess,
            postNotificationsGranted = postNotificationsGranted,
            selectedDialerInstalled = dialerAvailable,
            selectedDialerPackage = selectedDialerPackage ?: allTrusted.firstOrNull(),
            listenerConnected = listenerConnected,
            unavailableTrustedPackages = unavailable,
            batteryOptimizationIgnored = batteryOptimizationIgnored,
            urgentChannelEnabled = urgentChannelEnabled,
            statusChannelEnabled = statusChannelEnabled
        )
    }
}
