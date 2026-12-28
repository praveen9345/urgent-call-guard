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

    /** App notification settings (permission permanently denied path). */
    fun openAppNotificationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
        if (tryStartActivity(context, intent)) return
        openAppInfoSettings(context)
    }

    /** One channel's settings, to switch a turned-off channel back on. */
    fun openChannelSettings(context: Context, channelId: String) {
        val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
        }
        if (tryStartActivity(context, intent)) return
        openAppNotificationSettings(context)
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

    /**
     * Direct system dialog: "Allow UrgentCall to run in background?"
     * Strict setup gate (user 2026-12-28) — one tap, no list hunting.
     */
    fun requestIgnoreBatteryOptimizations(context: Context) {
        val direct = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:" + context.packageName)
        )
        if (tryStartActivity(context, direct)) return
        openBatteryOptimizationSettings(context)
    }

    /**
     * OEM autostart screens (Xiaomi/Oppo/Vivo/Huawei/...). Android cannot
     * read this switch, so it is a warning + deep link, never a gate.
     * Falls back to app info (Motorola/Samsung: battery setting lives there).
     */
    fun openAutostartSettings(context: Context) {
        val candidates = listOf(
            "com.miui.securitycenter" to
                "com.miui.permcenter.autostart.AutoStartManagementActivity",
            "com.coloros.safecenter" to
                "com.coloros.safecenter.permission.startup.StartupAppListActivity",
            "com.oppo.safe" to
                "com.oppo.safe.permission.startup.StartupAppListActivity",
            "com.vivo.permissionmanager" to
                "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
            "com.huawei.systemmanager" to
                "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            "com.hihonor.systemmanager" to
                "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            "com.oneplus.security" to
                "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity",
            "com.asus.mobilemanager" to
                "com.asus.mobilemanager.autostart.AutoStartActivity",
            "com.samsung.android.lool" to
                "com.samsung.android.sm.ui.battery.BatteryActivity"
        )
        for ((pkg, cls) in candidates) {
            val intent = Intent().setComponent(ComponentName(pkg, cls))
            if (tryStartActivity(context, intent)) return
        }
        openAppInfoSettings(context)
    }

    private fun tryStartActivity(context: Context, intent: Intent): Boolean {
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
