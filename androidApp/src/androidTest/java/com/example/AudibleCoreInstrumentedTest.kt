package com.example

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import android.telecom.TelecomManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.domain.TestProtectionUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Closest free audible-core proof (emulator/Firebase physical):
 * grants special accesses, completes setup, monitoring ON, Silent + low
 * volume, runs Test Protection and asserts during playback: ringer Normal,
 * ring+alarm volume >=80%. Leaves monitoring ON + Silent so
 * tools/deep_test/emulator_call_test.sh can inject 2 missed + 3rd call.
 * No ear: audible = sound player started (history) + loud audio state.
 */
@RunWith(AndroidJUnit4::class)
class AudibleCoreInstrumentedTest {

    private fun shell(cmd: String): String {
        val pfd = InstrumentationRegistry.getInstrumentation()
            .uiAutomation.executeShellCommand(cmd)
        return java.io.FileInputStream(pfd.fileDescriptor).bufferedReader().readText()
    }

    @Test
    fun testSoundLoudAndLeaveProtectedSilent() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val pkg = ctx.packageName
        val listener = "$pkg/com.example.notification.MissedCallNotificationListener"
        shell("pm grant $pkg android.permission.POST_NOTIFICATIONS")
        shell("cmd notification allow_listener $listener")
        shell("settings put secure enabled_notification_listeners $listener")
        shell("cmd notification allow_dnd $pkg")
        shell("dumpsys deviceidle whitelist +$pkg")
        SystemClock.sleep(1500)

        val container = AppContainer(ctx)
        val telecom = ctx.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
        // defaultDialerPackage can be null/telecom on emulator; pick first
        // INSTALLED known dialer so setup gate (selectedDialerInstalled)
        // cannot silently block monitoring (run 52508453255).
        val pm0 = ctx.packageManager
        fun installed(pkg: String?) = pkg != null && runCatching {
            pm0.getPackageInfo(pkg, 0); true
        }.getOrDefault(false)
        val dialer = listOf(
            telecom.defaultDialerPackage, "com.google.android.dialer",
            "com.android.dialer", "com.samsung.android.dialer"
        ).firstOrNull { installed(it) }
            ?: error("no installed dialer found for deep test")
        println("DIALER=$dialer")
        container.escalationEngine.selectDialer(dialer, "Phone", fromSetup = true)
        container.escalationEngine.completeSetup(enableMonitoring = true)
        // Fail HERE with reason, not later in call injection: setup must
        // really complete + monitoring ON, else missed calls are ignored.
        val settings = container.preferencesRepository.getSettings()
        val state = container.preferencesRepository.getState()
        println("SETUP completed=${settings.setupCompleted} trusted=${settings.trustedPackages} monitoring=${state.monitoringEnabled} protection=${state.protectionState}")
        assertTrue("setup must complete (gate blocked?)", settings.setupCompleted)
        assertTrue("monitoring must be ON", state.monitoringEnabled)
        assertTrue("dialer must be trusted", dialer in settings.trustedPackages)

        val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.ringerMode = AudioManager.RINGER_MODE_SILENT
        audio.setStreamVolume(AudioManager.STREAM_RING, 1, 0)
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 1, 0)
        SystemClock.sleep(500)

        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE)
            as android.app.NotificationManager
        assertTrue("DND policy access must be granted before test",
            nm.isNotificationPolicyAccessGranted)
        // Default dispatcher: async on runBlocking thread + blocking
        // sleep can starve scheduling; poll instead of fixed sleep
        // (async flip + zen linkage settle is timing-dependent).
        val deferred = async(Dispatchers.Default) {
            container.testProtectionRunner.runTest()
        }
        val deadline = SystemClock.elapsedRealtime() + 8000
        while (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL &&
            SystemClock.elapsedRealtime() < deadline && !deferred.isCompleted
        ) {
            SystemClock.sleep(200)
        }
        println("POLLED ringer=${audio.ringerMode} completed=${deferred.isCompleted} state=${container.testProtectionRunner.state.value}")
        println("DURING ringer=${audio.ringerMode} ringVol=${audio.getStreamVolume(AudioManager.STREAM_RING)}/${audio.getStreamMaxVolume(AudioManager.STREAM_RING)} alarmVol=${audio.getStreamVolume(AudioManager.STREAM_ALARM)}/${audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)}")
        println(shell("dumpsys audio | grep -iE 'ringer mode|playback|STREAM_ALARM' | head -30"))
        assertEquals("ringer must be Normal during test", AudioManager.RINGER_MODE_NORMAL, audio.ringerMode)
        assertTrue(
            "ring volume loud",
            audio.getStreamVolume(AudioManager.STREAM_RING) * 5 >=
                audio.getStreamMaxVolume(AudioManager.STREAM_RING) * 4
        )
        assertTrue(
            "alarm volume loud",
            audio.getStreamVolume(AudioManager.STREAM_ALARM) * 5 >=
                audio.getStreamMaxVolume(AudioManager.STREAM_ALARM) * 4
        )
        val result = deferred.await()
        println("TEST_RESULT=$result")
        assertTrue("test must pass", result is TestProtectionUiState.Passed)

        // Leave protected + Silent for emulator_call_test.sh
        container.escalationEngine.setMonitoringEnabled(true)
        assertTrue("monitoring still ON at leave",
            container.preferencesRepository.getState().monitoringEnabled)
        audio.ringerMode = AudioManager.RINGER_MODE_SILENT
        SystemClock.sleep(500)
        println("LEFT ringer=${audio.ringerMode} monitoring=ON")
    }
}
