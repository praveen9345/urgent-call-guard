package com.example

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationManagerCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Deep permission test for CI emulator / Firebase Test Lab / any device where
 * adb shell is available. Grants the special accesses Sauce free live
 * sessions cannot reach, then asserts the app itself sees them granted.
 * Audible sound and real missed calls still need a physical phone.
 */
@RunWith(AndroidJUnit4::class)
class DeepPermissionInstrumentedTest {

    private fun shell(cmd: String): String {
        val pfd = InstrumentationRegistry.getInstrumentation()
            .uiAutomation.executeShellCommand(cmd)
        return java.io.FileInputStream(pfd.fileDescriptor).bufferedReader().readText()
    }

    @Test
    fun specialAccessesGrantAndAppSeesThem() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val pkg = ctx.packageName
        val listener = "$pkg/com.example.notification.MissedCallNotificationListener"

        shell("pm grant $pkg android.permission.POST_NOTIFICATIONS")
        shell("cmd notification allow_listener $listener")
        shell("settings put secure enabled_notification_listeners $listener")
        shell("cmd notification allow_dnd $pkg")
        shell("dumpsys deviceidle whitelist +$pkg")
        SystemClock.sleep(1500)

        assertTrue(
            "notification listener not enabled",
            NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(pkg)
        )
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        assertTrue("DND policy access not granted", nm.isNotificationPolicyAccessGranted)
        assertTrue(
            "POST_NOTIFICATIONS not granted",
            ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        )
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        assertTrue("battery exemption not granted", pm.isIgnoringBatteryOptimizations(pkg))

        // Launch must not hang/crash with all accesses granted.
        val intent = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
        SystemClock.sleep(3000)
        val mem = shell("dumpsys meminfo $pkg | head -20")
        println("MEMINFO:\n$mem")
        val notifs = shell("dumpsys notification --noredact | grep -A2 $pkg | head -40")
        println("NOTIFICATIONS:\n$notifs")
    }
}
