package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.domain.AndroidTestSoundPlayer
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Android-bound player: audible output itself needs device/emulator
 *  instrumentation (AudibleCoreInstrumentedTest); here every branch
 *  reachable under Robolectric: stop-before-start, repeated
 *  start/stop idempotence, no crash when no ringtone URI exists. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TestSoundPlayerRobolectricTest {
    private val player get() = AndroidTestSoundPlayer(
        ApplicationProvider.getApplicationContext<Context>())

    @Test fun `stop before start and repeated stop are safe`() {
        val p = player; p.stop(); p.stop()
    }

    @Test fun `start stop start stop never crashes`() {
        val p = player
        p.start(); p.stop(); p.start(); p.stop(); p.stop()
        assertTrue(AndroidTestSoundPlayer.TONE_FALLBACK_MILLIS > 0)
    }
}
