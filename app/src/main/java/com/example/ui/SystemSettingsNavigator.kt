package com.example.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.example.notification.MissedCallNotificationListener

object SystemSettingsNavigator {

    fun openNotificationListenerSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val detailIntent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).apply {
                putExtra(
                    Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    ComponentName(context, MissedCallNotificationListener::class.java).flattenToString()
                )
            }
            if (tryStartActivity(context, detailIntent)) return
        }
        if (tryStartActivity(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))) return
        tryStartActivity(context, Intent(Settings.ACTION_SETTINGS))
    }

    fun openDndAccessSettings(context: Context) {
        if (tryStartActivity(context, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))) return
        tryStartActivity(context, Intent(Settings.ACTION_SETTINGS))
    }

    fun openAppInfoSettings(context: Context) {
        val appDetailsIntent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        )
        if (tryStartActivity(context, appDetailsIntent)) return
        tryStartActivity(context, Intent(Settings.ACTION_SETTINGS))
    }

    fun openBatteryOptimizationSettings(context: Context) {
        if (tryStartActivity(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))) return
        openAppInfoSettings(context)
    }

    private fun tryStartActivity(context: Context, intent: Intent): Boolean {
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
