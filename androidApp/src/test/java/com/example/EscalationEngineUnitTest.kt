package com.example

import com.example.data.AppStateRepository
import com.example.data.HistoryRepository
import com.example.data.SettingsRepository
import com.example.domain.EscalationEngine
import com.example.domain.PermissionStatusChecker
import com.example.domain.RestorationScheduler
import com.example.domain.RingerController
import com.example.domain.RingerOperationResult
import com.example.domain.TestProtectionRunner
import com.example.domain.NoOpTestSoundPlayer
import com.example.domain.TestSoundPlayer
import com.example.domain.TestProtectionUiState
import com.example.domain.TimeProvider
import com.example.model.AppSettings
import com.example.model.DetectionResult
import com.example.model.DialerCandidate
import com.example.model.EmergencySession
import com.example.model.HistoryCategory
import com.example.model.HistoryEntry
import com.example.model.InterruptionFilterState
import com.example.model.PermissionHealth
import com.example.model.PersistedAppState
import com.example.model.ProtectionState
import com.example.model.RingerModeState
import com.example.notification.CallNotificationSnapshot
import com.example.notification.DialerDetector
import com.example.notification.EmergencyNotifier
import com.example.notification.NotificationCallClassifier
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.ZoneId

class EscalationEngineUnitTest {

    private lateinit var clock: FakeTimeProvider
    private lateinit var prefs: FakePreferencesRepository
    private lateinit var history: FakeHistoryRepository
    private lateinit var ringer: FakeRingerController
    private lateinit var permissions: FakePermissionChecker
    private lateinit var dialerDetector: FakeDialerDetector
    private lateinit var scheduler: FakeScheduler
    private lateinit var notifier: FakeNotifier
    private lateinit var engine: EscalationEngine
    private lateinit var testRunner: TestProtectionRunner

    private val trustedDialer = "com.google.android.dialer"

    @Before
    fun setup() = runTest {
        clock = FakeTimeProvider(1_700_000_000_000L)
        prefs = FakePreferencesRepository()
        history = FakeHistoryRepository()
        ringer = FakeRingerController(initialMode = RingerModeState.SILENT)
        permissions = FakePermissionChecker()
        dialerDetector = FakeDialerDetector(setOf(trustedDialer))
        scheduler = FakeScheduler()
        notifier = FakeNotifier()

        prefs.updateSettings {
            it.copy(
                selectedDialerPackage = trustedDialer,
                selectedDialerLabel = "Phone",
                setupCompleted = true
            )
        }
        prefs.updateState {
            it.copy(
                monitoringEnabled = true,
                protectionState = ProtectionState.Ready
            )
        }

        engine = EscalationEngine(
            settingsRepository = prefs,
            appStateRepository = prefs,
            historyRepository = history,
            ringerController = ringer,
            permissionStatusChecker = permissions,
            dialerDetector = dialerDetector,
            restorationScheduler = scheduler,
            emergencyNotifier = notifier,
            timeProvider = clock
        )

        testRunner = TestProtectionRunner(
            ringerController = ringer,
            escalationEngine = engine,
            durationSeconds = 2,
            tickDelayMillis = 1L
        )
    }

    private fun missedCallSnapshot(
        key: String,
        pkg: String = trustedDialer,
        postTime: Long = clock.nowMillis(),
        category: String? = NotificationCallClassifier.CATEGORY_CALL,
        isOngoing: Boolean = false,
        hasFullScreenIntent: Boolean = false,
        callType: Int? = null,
        channelId: String? = "phone_missed_call",
        title: String? = "Missed call",
        text: String? = "Caller",
        whenMillis: Long = 0L,
        notificationNumber: Int = 0,
        isGroupSummary: Boolean = false,
        hadRecentActiveCall: Boolean = false
    ) = CallNotificationSnapshot(
        notificationKey = key,
        packageName = pkg,
        postTimeMillis = postTime,
        category = category,
        isOngoing = isOngoing,
        isForegroundService = false,
        isGroupSummary = isGroupSummary,
        hasFullScreenIntent = hasFullScreenIntent,
        callType = callType,
        channelId = channelId,
        title = title,
        text = text,
        whenMillis = whenMillis,
        notificationNumber = notificationNumber,
        hadRecentActiveCall = hadRecentActiveCall
    )

    @Test
    fun `1 two valid missed calls inside 15 minutes trigger escalation`() = runTest {
        val r1 = engine.processNotification(missedCallSnapshot("k1"))
        assertTrue(r1 is DetectionResult.ProgressUpdated)

        clock.advanceMinutes(12)
        val r2 = engine.processNotification(missedCallSnapshot("k2"))
        assertTrue(r2 is DetectionResult.EmergencyStarted)
        assertEquals(ProtectionState.EmergencyRinging, prefs.getState().protectionState)
        assertEquals(RingerModeState.NORMAL, ringer.currentMode)
    }

    @Test
    fun `2 single missed call does not trigger escalation`() = runTest {
        val r1 = engine.processNotification(missedCallSnapshot("k1"))
        assertEquals(DetectionResult.ProgressUpdated(1, 2, trustedDialer), r1)
        assertEquals(ProtectionState.CallProgress, prefs.getState().protectionState)
        assertEquals(RingerModeState.SILENT, ringer.currentMode)
    }

    @Test
    fun `3 two calls more than 15 minutes apart do not trigger`() = runTest {
        engine.processNotification(missedCallSnapshot("k1"))
        clock.advanceMinutes(20)
        val r2 = engine.processNotification(missedCallSnapshot("k2"))
        assertEquals(DetectionResult.ProgressUpdated(1, 2, trustedDialer), r2)
        assertEquals(1, prefs.getState().activeEvents.size)
        assertEquals(RingerModeState.SILENT, ringer.currentMode)
    }

    @Test
    fun `4 expired event is removed from active progress`() = runTest {
        engine.processNotification(missedCallSnapshot("k1"))
        assertEquals(1, prefs.getState().activeEvents.size)

        clock.advanceMinutes(16)
        engine.refreshPermissionAndDialerHealth()

        assertEquals(0, prefs.getState().activeEvents.size)
        assertEquals(ProtectionState.Ready, prefs.getState().protectionState)
    }

    @Test
    fun `5 same notification key is counted only once`() = runTest {
        val r1 = engine.processNotification(missedCallSnapshot("same-key"))
        val r2 = engine.processNotification(missedCallSnapshot("same-key"))
        assertTrue(r1 is DetectionResult.ProgressUpdated)
        assertTrue(r2 is DetectionResult.DuplicateIgnored)
        assertEquals(1, prefs.getState().activeEvents.size)
    }

    @Test
    fun `5b repeat missed calls updating same notification still count`() = runTest {
        // Motorola/Google dialer updates ONE missed-call notification per
        // repeat call: same key + postTime, newer `when`, higher number.
        val t0 = clock.nowMillis()
        val r1 = engine.processNotification(
            missedCallSnapshot("dialer-key", postTime = t0, whenMillis = t0, notificationNumber = 1)
        )
        assertTrue(r1 is DetectionResult.ProgressUpdated)
        clock.advanceMinutes(2)
        val r2 = engine.processNotification(
            missedCallSnapshot(
                "dialer-key", postTime = t0,
                whenMillis = clock.nowMillis(), notificationNumber = 2
            )
        )
        assertTrue(r2 is DetectionResult.EmergencyStarted)
    }

    @Test
    fun `5e same key when number text repeat counts when a new call ended`() = runTest {
        // Exact user failure 2026-12-28: dialer updates ONE note, every
        // field identical, stuck at 1 of 2, no alarm. The listener's
        // active-call-ended signal must count the repeat.
        val t0 = clock.nowMillis()
        fun snap(active: Boolean) = missedCallSnapshot(
            "dialer-key", postTime = t0, whenMillis = t0, notificationNumber = 0,
            title = "+49 8442 9599275", text = "Missed call \u00b7 On silent mode",
            hadRecentActiveCall = active
        )
        assertTrue(engine.processNotification(snap(true)) is DetectionResult.ProgressUpdated)
        clock.advanceMinutes(1)
        val r2 = engine.processNotification(snap(true))
        assertTrue(r2 is DetectionResult.EmergencyStarted)
        assertEquals(RingerModeState.NORMAL, ringer.currentMode)
        assertEquals(1, notifier.escalationShown)
        // 3rd repeat during emergency: observed, no second popup.
        clock.advanceMinutes(1)
        engine.processNotification(snap(true))
        assertEquals(1, notifier.escalationShown)
    }

    @Test
    fun `5f identical update without new call signal stays duplicate`() = runTest {
        val t0 = clock.nowMillis()
        fun snap() = missedCallSnapshot(
            "dialer-key", postTime = t0, whenMillis = t0,
            title = "Caller", text = "Missed call"
        )
        assertTrue(engine.processNotification(snap()) is DetectionResult.ProgressUpdated)
        clock.advanceMinutes(1)
        assertTrue(engine.processNotification(snap()) is DetectionResult.DuplicateIgnored)
        assertEquals(1, prefs.getState().activeEvents.size)
    }

    @Test
    fun `5g summary total two counts second call, child not double counted`() = runTest {
        val t0 = clock.nowMillis()
        // Call 1: child counts 1.
        assertTrue(
            engine.processNotification(
                missedCallSnapshot("child-1", postTime = t0, whenMillis = t0)
            ) is DetectionResult.ProgressUpdated
        )
        clock.advanceMinutes(1)
        // Call 2: only the group summary updates, carrying the total.
        val r2 = engine.processNotification(
            missedCallSnapshot(
                "summary", postTime = t0, whenMillis = t0,
                title = "Missed calls", text = "2 missed calls",
                isGroupSummary = true
            )
        )
        assertTrue(r2 is DetectionResult.EmergencyStarted)
        assertEquals(RingerModeState.NORMAL, ringer.currentMode)
        assertEquals(1, notifier.escalationShown)
    }

    @Test
    fun `5h summary then child burst counts once per call`() = runTest {
        val t0 = clock.nowMillis()
        // Summary (total 2, fresh) arrives first: counts to threshold.
        val r = engine.processNotification(
            missedCallSnapshot(
                "summary", postTime = t0, whenMillis = t0,
                title = "Missed calls", text = "2 missed calls",
                isGroupSummary = true
            )
        )
        assertTrue(r is DetectionResult.EmergencyStarted)
        assertEquals(1, notifier.escalationShown)
    }

    @Test
    fun `5i content change on same key counts repeat`() = runTest {
        val t0 = clock.nowMillis()
        assertTrue(
            engine.processNotification(
                missedCallSnapshot(
                    "dialer-key", postTime = t0, whenMillis = t0,
                    title = "Caller A", text = "Missed call"
                )
            ) is DetectionResult.ProgressUpdated
        )
        clock.advanceMinutes(1)
        val r2 = engine.processNotification(
            missedCallSnapshot(
                "dialer-key", postTime = t0, whenMillis = t0,
                title = "Caller B", text = "Missed call"
            )
        )
        assertTrue(r2 is DetectionResult.EmergencyStarted)
    }

    @Test
    fun `5c missed call on do not disturb text is accepted`() = runTest {
        val r1 = engine.processNotification(
            missedCallSnapshot(
                "dnd-1", category = null, channelId = null,
                title = "+49 8442 9599275", text = "Missed call \u00b7 On Do Not Disturb"
            )
        )
        assertTrue(r1 is DetectionResult.ProgressUpdated)
    }

    @Test
    fun `5d non-call category with missed signal is accepted, without is rejected`() = runTest {
        val accepted = engine.processNotification(
            missedCallSnapshot("cat-1", category = "status", channelId = null)
        )
        assertTrue(accepted is DetectionResult.ProgressUpdated)
        val rejected = engine.processNotification(
            missedCallSnapshot(
                "cat-2", category = "status", channelId = null,
                title = "Hello", text = "General update"
            )
        )
        assertTrue(rejected is DetectionResult.Ignored)
    }

    @Test
    fun `6 simultaneous duplicate processing cannot increment twice`() = runTest {
        val results = (1..8).map {
            async { engine.processNotification(missedCallSnapshot("burst-key")) }
        }.awaitAll()

        val acceptedCount = results.count { it is DetectionResult.ProgressUpdated }
        val dupCount = results.count { it is DetectionResult.DuplicateIgnored }
        assertEquals(1, acceptedCount)
        assertEquals(7, dupCount)
        assertEquals(1, prefs.getState().activeEvents.size)
    }

    @Test
    fun `7 ongoing call notification is rejected`() = runTest {
        val res = engine.processNotification(
            missedCallSnapshot("ongoing-1", isOngoing = true, callType = 2, title = "Ongoing call")
        )
        assertTrue(res is DetectionResult.Ignored)
        assertEquals(0, prefs.getState().activeEvents.size)
    }

    @Test
    fun `8 incoming call notification is rejected`() = runTest {
        val res = engine.processNotification(
            missedCallSnapshot("incoming-1", hasFullScreenIntent = true, callType = 1, title = "Incoming call")
        )
        assertTrue(res is DetectionResult.Ignored)
        assertEquals(0, prefs.getState().activeEvents.size)
    }

    @Test
    fun `9 non-call notification containing missed is rejected`() = runTest {
        val res = engine.processNotification(
            missedCallSnapshot(
                key = "msg-1",
                category = "msg",
                channelId = "messages",
                title = "You missed a message",
                text = "Missed call text inside message"
            )
        )
        assertTrue(res is DetectionResult.Ignored)
        assertEquals(0, prefs.getState().activeEvents.size)
    }

    @Test
    fun `10 untrusted package is rejected`() = runTest {
        val res = engine.processNotification(
            missedCallSnapshot("other-app-1", pkg = "com.whatsapp")
        )
        assertTrue(res is DetectionResult.Ignored)
        assertEquals(0, prefs.getState().activeEvents.size)
    }

    @Test
    fun `11 approved dialer missed-call notification is accepted`() = runTest {
        val res = engine.processNotification(
            missedCallSnapshot("german-1", channelId = null, title = "Verpasster Anruf", text = null)
        )
        assertEquals(DetectionResult.ProgressUpdated(1, 2, trustedDialer), res)
    }

    @Test
    fun `12 emergency escalation is allowed in Silent mode`() = runTest {
        ringer.currentMode = RingerModeState.SILENT
        engine.processNotification(missedCallSnapshot("k1"))
        clock.advanceMinutes(1)
        val res = engine.processNotification(missedCallSnapshot("k2"))
        assertTrue(res is DetectionResult.EmergencyStarted)
        assertEquals(RingerModeState.NORMAL, ringer.currentMode)
    }

    @Test
    fun `13 emergency escalation is allowed in Vibrate mode`() = runTest {
        ringer.currentMode = RingerModeState.VIBRATE
        engine.processNotification(missedCallSnapshot("k1"))
        clock.advanceMinutes(1)
        val res = engine.processNotification(missedCallSnapshot("k2"))
        assertTrue(res is DetectionResult.EmergencyStarted)
        assertEquals(RingerModeState.NORMAL, ringer.currentMode)
    }

    @Test
    fun `14 emergency escalation does not change Normal mode`() = runTest {
        ringer.currentMode = RingerModeState.NORMAL
        engine.processNotification(missedCallSnapshot("k1"))
        clock.advanceMinutes(1)
        val res = engine.processNotification(missedCallSnapshot("k2"))
        assertTrue(res is DetectionResult.ThresholdReachedAlreadyNormal)
        assertEquals(ProtectionState.Ready, prefs.getState().protectionState)
        assertTrue(history.entries.any { it.message.contains("already ringing") })
    }

    @Test
    fun `15 missing DND access produces permission-required result`() = runTest {
        permissions.dndAccessGranted = false
        ringer.dndGranted = false
        engine.processNotification(missedCallSnapshot("k1"))
        clock.advanceMinutes(1)
        val res = engine.processNotification(missedCallSnapshot("k2"))
        assertTrue(res is DetectionResult.PermissionRequired)
        assertEquals(ProtectionState.SetupRequired, prefs.getState().protectionState)
    }

    @Test
    fun `16 successful mode change creates correct History records`() = runTest {
        ringer.currentMode = RingerModeState.VIBRATE
        engine.processNotification(missedCallSnapshot("k1"))
        clock.advanceMinutes(1)
        engine.processNotification(missedCallSnapshot("k2"))

        assertTrue(history.entries.any {
            it.category == HistoryCategory.RINGER_CHANGE && it.message == "Vibrate → Normal"
        })
        assertTrue(history.entries.any {
            it.category == HistoryCategory.EMERGENCY_MODE && it.eventType == "EMERGENCY_MODE_STARTED"
        })
    }

    @Test
    fun `17 failed mode change creates error History record`() = runTest {
        ringer.failNextChange = true
        engine.processNotification(missedCallSnapshot("k1"))
        clock.advanceMinutes(1)
        val res = engine.processNotification(missedCallSnapshot("k2"))

        assertTrue(res is DetectionResult.RingerControlFailed)
        assertEquals(ProtectionState.Error, prefs.getState().protectionState)
        assertTrue(history.entries.any { it.category == HistoryCategory.ERROR })
    }

    @Test
    fun `18 previous Silent mode is restored after emergency mode`() = runTest {
        ringer.currentMode = RingerModeState.SILENT
        engine.processNotification(missedCallSnapshot("k1"))
        clock.advanceMinutes(1)
        engine.processNotification(missedCallSnapshot("k2"))
        val sessionId = prefs.getState().emergencySession?.sessionId
        assertNotNull(sessionId)

        clock.advanceMinutes(10)
        engine.onEmergencyTimerExpired(sessionId)

        assertEquals(RingerModeState.SILENT, ringer.currentMode)
        assertEquals(ProtectionState.Cooldown, prefs.getState().protectionState)
        assertTrue(history.entries.any { it.message.startsWith("Normal → Silent") })
    }

    @Test
    fun `19 previous Vibrate mode is restored after emergency mode`() = runTest {
        ringer.currentMode = RingerModeState.VIBRATE
        engine.processNotification(missedCallSnapshot("k1"))
        clock.advanceMinutes(1)
        engine.processNotification(missedCallSnapshot("k2"))
        val sessionId = prefs.getState().emergencySession?.sessionId

        clock.advanceMinutes(10)
        engine.onEmergencyTimerExpired(sessionId)

        assertEquals(RingerModeState.VIBRATE, ringer.currentMode)
        assertTrue(history.entries.any { it.message.startsWith("Normal → Vibrate") })
    }

    @Test
    fun `20 restoration is skipped after a manual ringer change`() = runTest {
        ringer.currentMode = RingerModeState.VIBRATE
        engine.processNotification(missedCallSnapshot("k1"))
        clock.advanceMinutes(1)
        engine.processNotification(missedCallSnapshot("k2"))
        val sessionId = prefs.getState().emergencySession?.sessionId

        // User manually changes phone to Silent while emergency is active
        ringer.currentMode = RingerModeState.SILENT

        clock.advanceMinutes(10)
        engine.onEmergencyTimerExpired(sessionId)

        // Must NOT overwrite user's choice back to Vibrate
        assertEquals(RingerModeState.SILENT, ringer.currentMode)
        assertEquals(ProtectionState.Cooldown, prefs.getState().protectionState)
        assertTrue(history.entries.any {
            it.message.contains("Automatic restoration skipped because the ringer mode was changed manually")
        })
    }

    @Test
    fun `20b DND off plus Silent stays DND off after emergency restore`() = runTest {
        ringer.currentMode = RingerModeState.SILENT
        ringer.currentFilter = InterruptionFilterState.ALL // DND off
        engine.processNotification(missedCallSnapshot("k1"))
        clock.advanceMinutes(1)
        engine.processNotification(missedCallSnapshot("k2"))
        val sessionId = prefs.getState().emergencySession?.sessionId
        clock.advanceMinutes(10)
        engine.onEmergencyTimerExpired(sessionId)
        assertEquals(RingerModeState.SILENT, ringer.currentMode)
        assertEquals(InterruptionFilterState.ALL, ringer.currentFilter)
        assertTrue(history.entries.any { it.message.contains("Do Not Disturb off restored") })
    }

    @Test
    fun `20c DND priority before emergency is restored exactly`() = runTest {
        ringer.currentMode = RingerModeState.SILENT
        ringer.currentFilter = InterruptionFilterState.PRIORITY
        engine.processNotification(missedCallSnapshot("k1"))
        clock.advanceMinutes(1)
        engine.processNotification(missedCallSnapshot("k2"))
        val sessionId = prefs.getState().emergencySession?.sessionId
        assertEquals(InterruptionFilterState.ALL, ringer.currentFilter)
        clock.advanceMinutes(10)
        engine.onEmergencyTimerExpired(sessionId)
        assertEquals(RingerModeState.SILENT, ringer.currentMode)
        assertEquals(InterruptionFilterState.PRIORITY, ringer.currentFilter)
    }

    @Test
    fun `20d manual DND change during emergency is not overridden`() = runTest {
        ringer.currentMode = RingerModeState.SILENT
        ringer.currentFilter = InterruptionFilterState.ALL
        engine.processNotification(missedCallSnapshot("k1"))
        clock.advanceMinutes(1)
        engine.processNotification(missedCallSnapshot("k2"))
        val sessionId = prefs.getState().emergencySession?.sessionId
        // User turns DND on manually while emergency ringing is active
        ringer.currentFilter = InterruptionFilterState.NONE
        clock.advanceMinutes(10)
        engine.onEmergencyTimerExpired(sessionId)
        assertEquals(RingerModeState.SILENT, ringer.currentMode)
        assertEquals(InterruptionFilterState.NONE, ringer.currentFilter)
    }

    @Test
    fun `20e 3rd call must ring loud after 2 missed`() = runTest {
        // HARD REQUIREMENT (user 2026-12-28): "in 3rd call must ring loud".
        // Silent + DND priority + low ring/alarm volume: after 2 missed,
        // ringer Normal + volume loud + DND lifted IMMEDIATELY, so the
        // 3rd incoming call rings loud (not the 4th).
        ringer.currentMode = RingerModeState.SILENT
        ringer.currentFilter = InterruptionFilterState.PRIORITY
        ringer.ringVolume = 1
        ringer.alarmVolume = 1
        engine.processNotification(missedCallSnapshot("k1"))
        clock.advanceMinutes(1)
        val res = engine.processNotification(missedCallSnapshot("k2"))
        assertTrue(res is DetectionResult.EmergencyStarted)
        assertEquals(RingerModeState.NORMAL, ringer.currentMode)
        assertEquals(InterruptionFilterState.ALL, ringer.currentFilter)
        assertTrue("ring volume loud for 3rd call", ringer.ringVolume >= 6)
        assertTrue("alarm volume loud", ringer.alarmVolume >= 6)
        assertTrue("3rd incoming call rings loud", ringer.isAudibleForEmergency())
        val sessionId = prefs.getState().emergencySession?.sessionId
        clock.advanceMinutes(10)
        engine.onEmergencyTimerExpired(sessionId)
        assertEquals(RingerModeState.SILENT, ringer.currentMode)
        assertEquals(InterruptionFilterState.PRIORITY, ringer.currentFilter)
        assertEquals(1, ringer.ringVolume)
        assertEquals(1, ringer.alarmVolume)
    }

    @Test
    fun `20f already Normal but low volume is raised loud and restored`() = runTest {
        ringer.currentMode = RingerModeState.NORMAL
        ringer.currentFilter = InterruptionFilterState.ALL
        ringer.ringVolume = 1
        ringer.alarmVolume = 2
        engine.processNotification(missedCallSnapshot("k1"))
        clock.advanceMinutes(1)
        val res = engine.processNotification(missedCallSnapshot("k2"))
        assertTrue(res is DetectionResult.EmergencyStarted)
        assertTrue(ringer.isAudibleForEmergency())
        val sessionId = prefs.getState().emergencySession?.sessionId
        clock.advanceMinutes(10)
        engine.onEmergencyTimerExpired(sessionId)
        assertEquals(RingerModeState.NORMAL, ringer.currentMode)
        assertEquals(1, ringer.ringVolume)
        assertEquals(2, ringer.alarmVolume)
    }

    @Test
    fun `20g manual volume change during emergency is respected on restore`() = runTest {
        ringer.currentMode = RingerModeState.SILENT
        ringer.ringVolume = 1
        engine.processNotification(missedCallSnapshot("k1"))
        clock.advanceMinutes(1)
        engine.processNotification(missedCallSnapshot("k2"))
        val sessionId = prefs.getState().emergencySession?.sessionId
        ringer.ringVolume = 3 // user turns it down during emergency
        clock.advanceMinutes(10)
        engine.onEmergencyTimerExpired(sessionId)
        assertEquals(RingerModeState.SILENT, ringer.currentMode)
        assertEquals(3, ringer.ringVolume)
    }

    @Test
    fun `20e test protection keeps DND off when it was off`() = runTest {
        ringer.currentMode = RingerModeState.SILENT
        ringer.currentFilter = InterruptionFilterState.ALL
        val result = testRunner.runTest()
        assertTrue(result is TestProtectionUiState.Passed)
        assertEquals(RingerModeState.SILENT, ringer.currentMode)
        assertEquals(InterruptionFilterState.ALL, ringer.currentFilter)
        assertTrue(history.entries.any { it.message.contains("Do Not Disturb off restored") })
    }

    private class FakeTestSoundPlayer : TestSoundPlayer {
        var starts = 0; var stops = 0; var playing = false
        override fun start(): Boolean { starts++; playing = true; return true }
        override fun stop() { stops++; playing = false }
    }

    @Test
    fun `20h test protection plays sound and stops it`() = runTest {
        val sound = FakeTestSoundPlayer()
        val runner = TestProtectionRunner(
            ringer, engine, 2, 1L, sound, UnconfinedTestDispatcher(testScheduler)
        )
        val result = runner.runTest()
        assertTrue(result is TestProtectionUiState.Passed)
        assertEquals(1, sound.starts)
        assertTrue(sound.stops >= 1)
        assertFalse(sound.playing)
        assertTrue(history.entries.any { it.message.contains("Test sound playing") })
    }

    @Test
    fun `20i test cancel stops sound`() = runTest {
        val sound = FakeTestSoundPlayer()
        // Deterministic: runner on the test scheduler (production default is
        // Dispatchers.IO). Previously runTest's virtual delay(120) skipped
        // instantly while runTest() ran on a real IO thread, so cancel could
        // land before the IO thread ever started the sound (starts=0 race).
        val runner = TestProtectionRunner(
            ringer, engine, 30, 50L, sound, UnconfinedTestDispatcher(testScheduler)
        )
        val job = async(UnconfinedTestDispatcher(testScheduler)) { runner.runTest() }
        // Sound must actually be playing before cancel is meaningful.
        assertEquals(1, sound.starts)
        assertTrue(sound.playing)
        runner.cancelAndRestore()
        job.cancel()
        advanceUntilIdle()
        assertEquals(1, sound.starts)
        assertTrue(sound.stops >= 1)
        assertFalse(sound.playing)
    }

    @Test
    fun `20j noop sound player never plays and stop is idempotent`() {
        assertFalse(NoOpTestSoundPlayer.start())
        NoOpTestSoundPlayer.stop(); NoOpTestSoundPlayer.stop()
        assertFalse(NoOpTestSoundPlayer.start())
    }

    @Test
    fun `20k test sound failure is logged not silent`() = runTest {
        val sound = object : TestSoundPlayer {
            var stops = 0
            override fun start() = false
            override fun stop() { stops++ }
        }
        val runner = TestProtectionRunner(ringer, engine, 1, 1L, sound, UnconfinedTestDispatcher(testScheduler))
        assertTrue(runner.runTest() is TestProtectionUiState.Passed)
        assertTrue(history.entries.any { it.eventType == "TEST_SOUND_FAILED" })
        assertTrue(sound.stops >= 1)
    }

    @Test
    fun `20l test sound throw is caught logged and stopped`() = runTest {
        val sound = object : TestSoundPlayer {
            var stops = 0
            override fun start(): Boolean = throw IllegalStateException("no audio")
            override fun stop() { stops++ }
        }
        val runner = TestProtectionRunner(ringer, engine, 1, 1L, sound, UnconfinedTestDispatcher(testScheduler))
        assertTrue(runner.runTest() is TestProtectionUiState.Passed)
        assertTrue(history.entries.any { it.eventType == "TEST_SOUND_FAILED" })
        assertTrue(sound.stops >= 1)
    }

    @Test
    fun `20m cancel when idle stops sound without restore`() = runTest {
        val sound = FakeTestSoundPlayer()
        val runner = TestProtectionRunner(ringer, engine, 1, 1L, sound, UnconfinedTestDispatcher(testScheduler))
        runner.cancelAndRestore()
        assertEquals(1, sound.stops)
        assertTrue(runner.state.value is TestProtectionUiState.Idle)
    }

    @Test
    fun `21 fresh repeat sequence during cooldown rings loud again`() = runTest {
        engine.processNotification(missedCallSnapshot("k1"))
        clock.advanceMinutes(1)
        engine.processNotification(missedCallSnapshot("k2"))
        val sessionId = prefs.getState().emergencySession?.sessionId
        clock.advanceMinutes(10)
        engine.onEmergencyTimerExpired(sessionId)
        assertEquals(ProtectionState.Cooldown, prefs.getState().protectionState)

        clock.advanceMinutes(5)
        val fresh1 = engine.processNotification(missedCallSnapshot("k3"))
        assertTrue(fresh1 is DetectionResult.ProgressUpdated)
        assertEquals(RingerModeState.SILENT, ringer.currentMode)
        val fresh2 = engine.processNotification(missedCallSnapshot("k4"))
        assertTrue(fresh2 is DetectionResult.EmergencyStarted)
        assertEquals(RingerModeState.NORMAL, ringer.currentMode)
        assertEquals(ProtectionState.EmergencyRinging, prefs.getState().protectionState)
        assertTrue(history.entries.any {
            it.eventType == "COOLDOWN_OVERRIDDEN_FRESH_SEQUENCE"
        })
    }

    @Test
    fun `21a swipe dismiss never reposts popup for same session`() = runTest {
        engine.processNotification(missedCallSnapshot("k1"))
        clock.advanceMinutes(1)
        engine.processNotification(missedCallSnapshot("k2"))
        val sessionId = prefs.getState().emergencySession!!.sessionId
        assertEquals(sessionId, notifier.lastEscalationSessionId)
        val emergencyPosts = notifier.emergencyShownCount
        val escalationPosts = notifier.escalationShown

        // Swipe: permanent for this session, persisted.
        engine.onAlertDismissed(sessionId)
        assertTrue(prefs.getState().emergencySession!!.alertDismissed)
        // Ringer stays loud (snooze semantics), session still active.
        assertEquals(RingerModeState.NORMAL, ringer.currentMode)
        assertEquals(
            ProtectionState.EmergencyRinging, prefs.getState().protectionState
        )

        // Recovery/watchdog must not bring the popup back.
        engine.onStateRecovery("Process restart")
        engine.refreshPermissionAndDialerHealth()
        assertEquals(emergencyPosts, notifier.emergencyShownCount)
        assertEquals(escalationPosts, notifier.escalationShown)
    }

    @Test
    fun `21a2 new emergency session may popup again after swipe`() = runTest {
        engine.processNotification(missedCallSnapshot("k1"))
        clock.advanceMinutes(1)
        engine.processNotification(missedCallSnapshot("k2"))
        val firstSessionId = prefs.getState().emergencySession!!.sessionId
        engine.onAlertDismissed(firstSessionId)
        val escalationPosts = notifier.escalationShown

        clock.advanceMinutes(10)
        engine.onEmergencyTimerExpired(firstSessionId)
        assertEquals(ProtectionState.Cooldown, prefs.getState().protectionState)

        // Fresh repeat sequence = NEW session: popup allowed again.
        clock.advanceMinutes(5)
        engine.processNotification(missedCallSnapshot("k3"))
        val result = engine.processNotification(missedCallSnapshot("k4"))
        assertTrue(result is DetectionResult.EmergencyStarted)
        val secondSessionId = prefs.getState().emergencySession!!.sessionId
        assertTrue(secondSessionId != firstSessionId)
        assertFalse(prefs.getState().emergencySession!!.alertDismissed)
        assertEquals(escalationPosts + 1, notifier.escalationShown)
        assertEquals(secondSessionId, notifier.lastEscalationSessionId)
    }

    @Test
    fun `21b voip missed call notifications accepted for selected apps`() = runTest {
        val classifier = NotificationCallClassifier()
        val cases = listOf(
            Triple("com.viber.voip", "Missed call", "Mama"),
            Triple("org.telegram.messenger", "Mama", "Missed voice call"),
            Triple("org.thoughtcrime.securesms", "Signal", "Missed call from Mama"),
            Triple("com.facebook.orca", "Messenger", "You missed a call")
        )
        for ((pkg, title, text) in cases) {
            val outcome = classifier.classify(
                missedCallSnapshot(
                    "voip-$pkg", pkg = pkg, channelId = "calls",
                    title = title, text = text
                ),
                trustedPackages = setOf(pkg),
                nowMillis = clock.nowMillis()
            )
            assertTrue("$pkg rejected: $outcome",
                outcome is com.example.notification.ClassificationOutcome.Accepted)
        }
        // Chat message from same app must not count.
        val chat = classifier.classify(
            missedCallSnapshot(
                "voip-chat", pkg = "com.viber.voip", channelId = "messages",
                title = "Mama", text = "hello"
            ),
            trustedPackages = setOf("com.viber.voip"),
            nowMillis = clock.nowMillis()
        )
        assertTrue(chat is com.example.notification.ClassificationOutcome.Rejected)
    }

    @Test
    fun `21b2 system telecom missed call accepted when dialer selected`() = runTest {
        // AOSP/emulator: missed-call notification posted by telecom
        // framework, not dialer app (deep-test run 52508453255).
        val classifier = NotificationCallClassifier()
        val outcome = classifier.classify(
            missedCallSnapshot(
                "telecom-1",
                pkg = NotificationCallClassifier.TELECOM_FRAMEWORK_PACKAGE,
                category = NotificationCallClassifier.CATEGORY_MISSED_CALL
            ),
            trustedPackages = setOf(trustedDialer),
            nowMillis = clock.nowMillis()
        )
        assertTrue("telecom rejected: $outcome",
            outcome is com.example.notification.ClassificationOutcome.Accepted)
        // No call source selected -> still rejected (no silent trust).
        val noSource = classifier.classify(
            missedCallSnapshot(
                "telecom-2",
                pkg = NotificationCallClassifier.TELECOM_FRAMEWORK_PACKAGE,
                category = NotificationCallClassifier.CATEGORY_MISSED_CALL
            ),
            trustedPackages = emptySet(),
            nowMillis = clock.nowMillis()
        )
        assertTrue(noSource is com.example.notification.ClassificationOutcome.Rejected)
        // Random untrusted app still rejected.
        val random = classifier.classify(
            missedCallSnapshot("random-1", pkg = "com.evil.app"),
            trustedPackages = setOf(trustedDialer),
            nowMillis = clock.nowMillis()
        )
        assertTrue(random is com.example.notification.ClassificationOutcome.Rejected)
        // WhatsApp-only selection: phone telecom must NOT count.
        val voipOnly = classifier.classify(
            missedCallSnapshot(
                "telecom-3",
                pkg = NotificationCallClassifier.TELECOM_FRAMEWORK_PACKAGE,
                category = NotificationCallClassifier.CATEGORY_MISSED_CALL
            ),
            trustedPackages = setOf("com.whatsapp"),
            nowMillis = clock.nowMillis()
        )
        assertTrue(voipOnly is com.example.notification.ClassificationOutcome.Rejected)
    }

    @Test
    fun `21c health watchdog auto-corrects DND left on after restore`() = runTest {
        prefs.updateState {
            it.copy(
                expectedInterruptionFilterAfterRestore =
                    InterruptionFilterState.ALL
            )
        }
        ringer.currentFilter = InterruptionFilterState.PRIORITY
        engine.refreshPermissionAndDialerHealth()
        assertEquals(InterruptionFilterState.ALL, ringer.currentFilter)
        assertTrue(history.entries.any { it.eventType == "DND_AUTO_CORRECTED" })
    }

    @Test
    fun `22 monitoring resumes after cooldown`() = runTest {
        engine.processNotification(missedCallSnapshot("k1"))
        clock.advanceMinutes(1)
        engine.processNotification(missedCallSnapshot("k2"))
        val sessionId = prefs.getState().emergencySession?.sessionId
        clock.advanceMinutes(10)
        engine.onEmergencyTimerExpired(sessionId)

        clock.advanceMinutes(31)
        engine.onCooldownTimerExpired()
        assertEquals(ProtectionState.Ready, prefs.getState().protectionState)

        val next = engine.processNotification(missedCallSnapshot("k3"))
        assertTrue(next is DetectionResult.ProgressUpdated)
    }

    @Test
    fun `23 process recovery restores a valid emergency state`() = runTest {
        val futureEnd = clock.nowMillis() + 5 * 60_000L
        prefs.updateState {
            it.copy(
                protectionState = ProtectionState.EmergencyRinging,
                emergencySession = EmergencySession(
                    sessionId = "rec-1",
                    previousRingerMode = RingerModeState.VIBRATE,
                    startedAtMillis = clock.nowMillis() - 5 * 60_000L,
                    plannedEndAtMillis = futureEnd,
                    appChangedModeSuccessfully = true
                )
            )
        }
        ringer.currentMode = RingerModeState.NORMAL

        engine.onStateRecovery("Process restart")

        assertEquals(ProtectionState.EmergencyRinging, prefs.getState().protectionState)
        assertEquals(futureEnd, scheduler.lastScheduledEmergencyEnd)
        assertTrue(notifier.emergencyShown)
    }

    @Test
    fun `24 expired emergency state is safely resolved after restart`() = runTest {
        prefs.updateState {
            it.copy(
                protectionState = ProtectionState.EmergencyRinging,
                emergencySession = EmergencySession(
                    sessionId = "exp-1",
                    previousRingerMode = RingerModeState.VIBRATE,
                    startedAtMillis = clock.nowMillis() - 20 * 60_000L,
                    plannedEndAtMillis = clock.nowMillis() - 10 * 60_000L,
                    appChangedModeSuccessfully = true
                )
            )
        }
        ringer.currentMode = RingerModeState.NORMAL

        engine.onStateRecovery("Reboot recovery")

        assertEquals(RingerModeState.VIBRATE, ringer.currentMode)
        assertEquals(ProtectionState.Cooldown, prefs.getState().protectionState)
        assertNull(prefs.getState().emergencySession)
    }

    @Test
    fun `25 history retention removes only expired entries`() = runTest {
        val now = clock.nowMillis()
        val ninetyOneDaysAgo = now - 91L * 86_400_000L
        val tenDaysAgo = now - 10L * 86_400_000L

        history.record(
            HistoryEntry(
                timestampMillis = ninetyOneDaysAgo,
                category = HistoryCategory.CALL_DETECTION,
                eventType = "OLD",
                message = "Old entry",
                result = "Accepted"
            )
        )
        history.record(
            HistoryEntry(
                timestampMillis = tenDaysAgo,
                category = HistoryCategory.CALL_DETECTION,
                eventType = "RECENT",
                message = "Recent entry",
                result = "Accepted"
            )
        )

        val pruned = history.pruneExpiredEntries(90, now).getOrThrow()
        assertEquals(1, pruned)
        assertTrue(history.entries.any { it.eventType == "RECENT" })
        assertFalse(history.entries.any { it.eventType == "OLD" })
    }

    @Test
    fun `26 active progress remains independent of History`() = runTest {
        engine.processNotification(missedCallSnapshot("k1"))
        assertEquals(1, prefs.getState().activeEvents.size)

        history.clearAllAndLog(clock.nowMillis())
        assertEquals(1, prefs.getState().activeEvents.size)
        assertEquals(ProtectionState.CallProgress, prefs.getState().protectionState)
    }

    @Test
    fun `27 reset progress does not delete History`() = runTest {
        engine.processNotification(missedCallSnapshot("k1"))
        val countBefore = history.entries.size
        assertTrue(countBefore > 0)

        engine.resetProgress()
        assertEquals(0, prefs.getState().activeEvents.size)
        assertEquals(ProtectionState.Ready, prefs.getState().protectionState)
        assertTrue(history.entries.size > countBefore)
        assertTrue(history.entries.any { it.eventType == "PROGRESS_RESET" })
    }

    @Test
    fun `28 clearing History does not change protection settings`() = runTest {
        engine.updateSettings(missedCallsRequired = 3, cooldownMinutes = 60)
        history.clearAllAndLog(clock.nowMillis())

        val settings = prefs.getSettings()
        assertEquals(3, settings.missedCallsRequired)
        assertEquals(60, settings.cooldownMinutes)
        assertEquals(trustedDialer, settings.selectedDialerPackage)
        assertTrue(prefs.getState().monitoringEnabled)
    }

    @Test
    fun `29 test protection does not alter missed-call progress`() = runTest {
        engine.processNotification(missedCallSnapshot("k1"))
        assertEquals(1, prefs.getState().activeEvents.size)

        val result = testRunner.runTest()
        assertTrue(result is TestProtectionUiState.Passed)
        assertEquals(1, prefs.getState().activeEvents.size)
        assertEquals(ProtectionState.CallProgress, prefs.getState().protectionState)
        assertNull(prefs.getState().cooldownEndAtMillis)
    }

    @Test
    fun `30 test protection safely restores the original mode`() = runTest {
        ringer.currentMode = RingerModeState.VIBRATE
        val result = testRunner.runTest()
        assertTrue(result is TestProtectionUiState.Passed)
        assertEquals(RingerModeState.VIBRATE, ringer.currentMode)
        assertTrue(history.entries.any { it.eventType == "TEST_PASSED" })
    }

    @Test
    fun `31 missed call with null or missed_call category from trusted dialer triggers escalation`() = runTest {
        ringer.currentMode = RingerModeState.SILENT
        val r1 = engine.processNotification(
            missedCallSnapshot(
                key = "gphone-1",
                category = null,
                channelId = "phone_missed_call",
                title = "+49 8442 9599275",
                text = "Missed call • On silent mode"
            )
        )
        assertTrue(r1 is DetectionResult.ProgressUpdated)

        clock.advanceMinutes(1)
        val r2 = engine.processNotification(
            missedCallSnapshot(
                key = "gphone-2",
                category = NotificationCallClassifier.CATEGORY_MISSED_CALL,
                channelId = "phone_missed_call",
                title = "+49 8442 9599275",
                text = "Missed call • On silent mode"
            )
        )
        assertTrue(r2 is DetectionResult.EmergencyStarted)
        assertEquals(RingerModeState.NORMAL, ringer.currentMode)
    }

    @Test
    fun `32 repeated missed call updating same notification key at later timestamp counts`() = runTest {
        ringer.currentMode = RingerModeState.SILENT
        val r1 = engine.processNotification(
            missedCallSnapshot(key = "shared-key", postTime = clock.nowMillis())
        )
        assertTrue(r1 is DetectionResult.ProgressUpdated)

        clock.advanceMinutes(1)
        val r2 = engine.processNotification(
            missedCallSnapshot(key = "shared-key", postTime = clock.nowMillis(), title = "2 missed calls")
        )
        assertTrue(r2 is DetectionResult.EmergencyStarted)
        assertEquals(RingerModeState.NORMAL, ringer.currentMode)
    }

    @Test
    fun `33 telecom framework package auto-corrects to real dialer and escalates`() = runTest {
        ringer.currentMode = RingerModeState.SILENT
        prefs.updateSettings {
            it.copy(
                selectedDialerPackage = "com.android.server.telecom",
                selectedDialerLabel = "Phone calls"
            )
        }

        val r1 = engine.processNotification(
            missedCallSnapshot(key = "real-1", pkg = trustedDialer, category = null)
        )
        assertTrue(r1 is DetectionResult.ProgressUpdated)
        assertEquals(trustedDialer, prefs.getSettings().selectedDialerPackage)

        clock.advanceMinutes(1)
        val r2 = engine.processNotification(
            missedCallSnapshot(key = "real-2", pkg = trustedDialer, category = null)
        )
        assertTrue(r2 is DetectionResult.EmergencyStarted)
        assertEquals(RingerModeState.NORMAL, ringer.currentMode)
    }

    @Test
    fun `34 whatsapp missed voice and video calls trigger escalation when added alongside phone`() = runTest {
        ringer.currentMode = RingerModeState.SILENT
        val whatsappPkg = "com.whatsapp"
        dialerDetector = FakeDialerDetector(setOf(trustedDialer, whatsappPkg))
        engine = EscalationEngine(
            settingsRepository = prefs,
            appStateRepository = prefs,
            historyRepository = history,
            ringerController = ringer,
            permissionStatusChecker = permissions,
            dialerDetector = dialerDetector,
            restorationScheduler = scheduler,
            emergencyNotifier = notifier,
            timeProvider = clock
        )

        engine.toggleDialerSource(whatsappPkg, "WhatsApp", fromSetup = true)
        assertEquals(setOf(trustedDialer, whatsappPkg), prefs.getSettings().trustedPackages)

        // Regular WhatsApp chat message must never be counted
        val chatResult = engine.processNotification(
            missedCallSnapshot(
                key = "wa-chat-1",
                pkg = whatsappPkg,
                category = "msg",
                channelId = "individual_chat_defaults",
                title = "Alex",
                text = "Missed voice call?"
            )
        )
        assertTrue(chatResult is DetectionResult.Ignored)
        assertEquals(0, prefs.getState().activeEvents.size)

        // Real WhatsApp missed voice call + regular Phone missed call combine across trusted sources
        val waCall1 = engine.processNotification(
            missedCallSnapshot(
                key = "wa-call-1",
                pkg = whatsappPkg,
                category = NotificationCallClassifier.CATEGORY_CALL,
                channelId = "voip_notification_1",
                title = "Alex",
                text = "Missed voice call"
            )
        )
        assertTrue(waCall1 is DetectionResult.ProgressUpdated)

        clock.advanceMinutes(1)
        val waCall2 = engine.processNotification(
            missedCallSnapshot(
                key = "wa-call-2",
                pkg = whatsappPkg,
                category = null,
                channelId = "voip_notification_1",
                title = "Alex",
                text = "Verpasster Videoanruf"
            )
        )
        assertTrue(waCall2 is DetectionResult.EmergencyStarted)
        assertEquals(RingerModeState.NORMAL, ringer.currentMode)
    }

    @Test
    fun `35 toggling off primary phone promotes whatsapp cleanly`() = runTest {
        engine.toggleDialerSource("com.whatsapp", "WhatsApp", fromSetup = false)
        assertEquals(setOf(trustedDialer, "com.whatsapp"), prefs.getSettings().trustedPackages)

        engine.toggleDialerSource(trustedDialer, "Phone", fromSetup = false)
        assertEquals(setOf("com.whatsapp"), prefs.getSettings().trustedPackages)
        assertEquals("com.whatsapp", prefs.getSettings().selectedDialerPackage)
        assertEquals("WhatsApp", prefs.getSettings().selectedDialerLabel)
    }

    @Test
    fun `36 cooldown set to 0 skips cooldown directly to Ready and allows immediate re-trigger`() = runTest {
        engine.updateSettings(cooldownMinutes = 0)
        ringer.currentMode = RingerModeState.SILENT

        engine.processNotification(missedCallSnapshot("c0-1"))
        clock.advanceMinutes(1)
        val started = engine.processNotification(missedCallSnapshot("c0-2"))
        assertTrue(started is DetectionResult.EmergencyStarted)
        assertEquals(RingerModeState.NORMAL, ringer.currentMode)

        clock.advanceMinutes(11)
        engine.onEmergencyTimerExpired(prefs.getState().emergencySession!!.sessionId)

        val postRestoreState = prefs.getState()
        assertEquals(ProtectionState.Ready, postRestoreState.protectionState)
        assertNull(postRestoreState.cooldownEndAtMillis)
        assertNull(scheduler.lastScheduledCooldownEnd)
        assertEquals(RingerModeState.SILENT, ringer.currentMode)
        assertTrue(history.entries.any { it.eventType == "COOLDOWN_SKIPPED_DISABLED" })

        clock.advanceMinutes(1)
        val nextCall = engine.processNotification(missedCallSnapshot("c0-3"))
        assertTrue(nextCall is DetectionResult.ProgressUpdated)
        assertEquals(ProtectionState.CallProgress, prefs.getState().protectionState)
    }

    @Test
    fun `37 disabling cooldown in Settings during active cooldown immediately returns to Ready`() = runTest {
        ringer.currentMode = RingerModeState.SILENT
        engine.processNotification(missedCallSnapshot("c-off-1"))
        clock.advanceMinutes(1)
        engine.processNotification(missedCallSnapshot("c-off-2"))

        clock.advanceMinutes(11)
        engine.onEmergencyTimerExpired(prefs.getState().emergencySession!!.sessionId)
        assertEquals(ProtectionState.Cooldown, prefs.getState().protectionState)

        engine.updateSettings(cooldownMinutes = 0)
        val stateAfter = prefs.getState()
        assertEquals(ProtectionState.Ready, stateAfter.protectionState)
        assertNull(stateAfter.cooldownEndAtMillis)
        assertNull(scheduler.lastScheduledCooldownEnd)
    }

    @Test
    fun `38 multilingual missed-call notifications across scripts are detected accurately`() = runTest {
        val phrases = listOf(
            "मिस कॉल", // Hindi
            "छुटेको कल", // Nepali
            "مكالمة فائتة", // Arabic
            "不在着信", // Japanese
            "Cevapsız arama", // Turkish
            "Nieodebrane połączenie", // Polish
            "Пропущенный вызов", // Russian
            "Missed voice call" // English VoIP
        )
        phrases.forEachIndexed { idx, label ->
            ringer.currentMode = RingerModeState.SILENT
            engine.resetProgress()
            val r1 = engine.processNotification(
                missedCallSnapshot(
                    key = "lang-$idx-1",
                    category = null,
                    channelId = null,
                    title = "Caller",
                    text = label
                )
            )
            assertTrue("Expected first call accepted for '$label'", r1 is DetectionResult.ProgressUpdated)

            clock.advanceMinutes(1)
            val r2 = engine.processNotification(
                missedCallSnapshot(
                    key = "lang-$idx-2",
                    category = null,
                    channelId = null,
                    title = label,
                    text = null
                )
            )
            assertTrue("Expected emergency triggered for '$label'", r2 is DetectionResult.EmergencyStarted)
            engine.endEmergencyModeManually()
            engine.endCooldownEarly()
            clock.advanceMinutes(1)
        }
    }

    @Test
    fun `39 appLanguageTag setting can be updated and cleared back to system default`() = runTest {
        engine.updateSettings(appLanguageTag = "de", updateAppLanguage = true)
        assertEquals("de", prefs.getSettings().appLanguageTag)

        engine.updateSettings(appLanguageTag = null, updateAppLanguage = true)
        assertNull(prefs.getSettings().appLanguageTag)
    }

    @Test
    fun `40 threshold shows loud escalation alert by default`() = runTest {
        engine.processNotification(missedCallSnapshot("a1"))
        clock.advanceMinutes(2)
        engine.processNotification(missedCallSnapshot("a2"))
        assertEquals(1, notifier.escalationShown)
        assertEquals(false, notifier.escalationGentle)
    }

    @Test
    fun `41 gentle mode and disabled alert are respected`() = runTest {
        prefs.updateSettings { it.copy(escalationGentleMode = true) }
        engine.processNotification(missedCallSnapshot("g1"))
        clock.advanceMinutes(2)
        engine.processNotification(missedCallSnapshot("g2"))
        assertEquals(true, notifier.escalationGentle)

        // Disabled: no further alert on a fresh threshold after cooldown end.
        prefs.updateSettings { it.copy(escalationAlertEnabled = false, cooldownMinutes = 0) }
        engine.endEmergencyModeManually()
        val before = notifier.escalationShown
        ringer.currentMode = RingerModeState.SILENT
        engine.processNotification(missedCallSnapshot("g3"))
        clock.advanceMinutes(2)
        engine.processNotification(missedCallSnapshot("g4"))
        assertEquals(before, notifier.escalationShown)
    }

    @Test
    fun `42 setup cannot complete or enable while permission missing`() = runTest {
        prefs.updateSettings { it.copy(setupCompleted = false) }
        prefs.updateState { it.copy(monitoringEnabled = false, protectionState = ProtectionState.SetupRequired) }
        permissions.notificationAccessGranted = false
        engine.completeSetup(enableMonitoring = true)
        assertEquals(false, prefs.getSettings().setupCompleted)
        assertEquals(false, prefs.getState().monitoringEnabled)
        engine.setMonitoringEnabled(true)
        assertEquals(false, prefs.getState().monitoringEnabled)
        assertEquals(ProtectionState.SetupRequired, prefs.getState().protectionState)
    }

    @Test
    fun `43 health break notifies once per change only`() = runTest {
        permissions.dndAccessGranted = false
        engine.refreshPermissionAndDialerHealth()
        engine.refreshPermissionAndDialerHealth()
        assertEquals(1, notifier.healthShown)
        permissions.dndAccessGranted = true
        engine.refreshPermissionAndDialerHealth()
        permissions.dndAccessGranted = false
        engine.refreshPermissionAndDialerHealth()
        assertEquals(2, notifier.healthShown)
    }

    @Test
    fun `44 alert policy gating decisions`() {
        val ready = com.example.model.PermissionHealth(
            notificationAccessGranted = true, dndAccessGranted = true,
            selectedDialerInstalled = true, selectedDialerPackage = trustedDialer
        )
        assertTrue(com.example.domain.AlertPolicy.setupEssentialsReady(ready))
        assertEquals(null, com.example.domain.AlertPolicy.firstMissingSetupStep(ready))
        val missing = ready.copy(notificationAccessGranted = false)
        assertEquals(1, com.example.domain.AlertPolicy.firstMissingSetupStep(missing))
        val issues = com.example.domain.AlertPolicy.healthIssues(
            ready.copy(batteryOptimizationIgnored = false)
        )
        assertEquals(
            listOf(com.example.domain.AlertPolicy.HealthIssue.BATTERY_RESTRICTED), issues
        )
        // Strict background gate: battery restricted = setup NOT ready.
        assertEquals(
            false,
            com.example.domain.AlertPolicy.setupEssentialsReady(
                ready.copy(batteryOptimizationIgnored = false)
            )
        )
        assertEquals(
            6,
            com.example.domain.AlertPolicy.firstMissingSetupStep(
                ready.copy(batteryOptimizationIgnored = false)
            )
        )
        // Strict notifications gate: off = step 3, setup not ready.
        assertEquals(
            false,
            com.example.domain.AlertPolicy.setupEssentialsReady(
                ready.copy(postNotificationsGranted = false)
            )
        )
        assertEquals(
            3,
            com.example.domain.AlertPolicy.firstMissingSetupStep(
                ready.copy(postNotificationsGranted = false)
            )
        )
    }

    @Test
    fun `45 setup cannot complete while battery restricted`() = runTest {
        prefs.updateSettings { it.copy(setupCompleted = false) }
        prefs.updateState { it.copy(monitoringEnabled = false) }
        permissions.batteryOptimizationIgnored = false
        engine.completeSetup(enableMonitoring = true)
        assertEquals(false, prefs.getSettings().setupCompleted)
        assertEquals(false, prefs.getState().monitoringEnabled)
        permissions.batteryOptimizationIgnored = true
        engine.completeSetup(enableMonitoring = true)
        assertEquals(true, prefs.getSettings().setupCompleted)
        assertEquals(true, prefs.getState().monitoringEnabled)
    }

    @Test
    fun `45b setup and turn on blocked while notifications off`() = runTest {
        prefs.updateSettings { it.copy(setupCompleted = false) }
        prefs.updateState { it.copy(monitoringEnabled = false) }
        permissions.postNotificationsGranted = false
        engine.completeSetup(enableMonitoring = true)
        assertEquals(false, prefs.getSettings().setupCompleted)
        assertEquals(false, prefs.getState().monitoringEnabled)
        permissions.postNotificationsGranted = true
        engine.completeSetup(enableMonitoring = true)
        assertEquals(true, prefs.getSettings().setupCompleted)
        assertEquals(true, prefs.getState().monitoringEnabled)
        // Revoked later: turning ON again is blocked until fixed.
        engine.setMonitoringEnabled(false)
        permissions.postNotificationsGranted = false
        engine.setMonitoringEnabled(true)
        assertEquals(false, prefs.getState().monitoringEnabled)
    }

    @Test
    fun `46 protection cannot turn on while battery restricted`() = runTest {
        prefs.updateState { it.copy(monitoringEnabled = false) }
        permissions.batteryOptimizationIgnored = false
        engine.setMonitoringEnabled(true)
        assertEquals(false, prefs.getState().monitoringEnabled)
        permissions.batteryOptimizationIgnored = true
        engine.setMonitoringEnabled(true)
        assertEquals(true, prefs.getState().monitoringEnabled)
    }

    @Test
    fun `47 foreground service and boot restart policy`() {
        val policy = com.example.domain.ProtectionServicePolicy
        assertEquals(true, policy.shouldRunForegroundService(true, true))
        assertEquals(false, policy.shouldRunForegroundService(true, false))
        assertEquals(false, policy.shouldRunForegroundService(false, true))
        assertEquals(
            true,
            policy.shouldRestartOnSystemEvent(policy.ACTION_BOOT_COMPLETED, true, true)
        )
        assertEquals(
            true,
            policy.shouldRestartOnSystemEvent(policy.ACTION_MY_PACKAGE_REPLACED, true, true)
        )
        assertEquals(
            false,
            policy.shouldRestartOnSystemEvent("android.intent.action.TIME_SET", true, true)
        )
        assertEquals(
            false,
            policy.shouldRestartOnSystemEvent(policy.ACTION_BOOT_COMPLETED, true, false)
        )
        assertEquals(true, policy.isAggressiveOem("Xiaomi"))
        assertEquals(true, policy.isAggressiveOem("motorola"))
        assertEquals(false, policy.isAggressiveOem("Google"))
        assertEquals(true, policy.needsAutostartWarning("OPPO", true, true))
        assertEquals(false, policy.needsAutostartWarning("OPPO", true, false))
    }


    // ---- Surety batch 2026-12-28: hard requirements ----

    @Test
    fun `48 threshold exactly two third call no double alert`() = runTest {
        engine.processNotification(missedCallSnapshot("t1"))
        assertEquals(0, notifier.escalationShown)
        clock.advanceMinutes(1)
        engine.processNotification(missedCallSnapshot("t2"))
        assertEquals(1, notifier.escalationShown)
        assertEquals(RingerModeState.NORMAL, ringer.currentMode)
        clock.advanceMinutes(1)
        engine.processNotification(missedCallSnapshot("t3"))
        assertEquals("3rd call must not re-alert", 1, notifier.escalationShown)
    }

    @Test
    fun `49 whatsapp identical repeat update counts when call ended`() = runTest {
        prefs.updateSettings {
            it.copy(additionalTrustedPackages = setOf("com.whatsapp"))
        }
        val wa = { ended: Boolean ->
            missedCallSnapshot(
                "wa-key", pkg = "com.whatsapp", channelId = "voip_missed",
                title = "Mama", text = "Missed voice call",
                hadRecentActiveCall = ended
            )
        }
        engine.processNotification(wa(false))
        assertEquals(0, notifier.escalationShown)
        clock.advanceMinutes(2)
        engine.processNotification(wa(true))
        assertEquals(1, notifier.escalationShown)
        assertEquals(RingerModeState.NORMAL, ringer.currentMode)
    }

    @Test
    fun `50 clear count resets progress next call starts at one`() = runTest {
        engine.processNotification(missedCallSnapshot("c1"))
        engine.resetProgress()
        assertEquals(0, prefs.getState().activeEvents.size)
        clock.advanceMinutes(1)
        val r = engine.processNotification(missedCallSnapshot("c2"))
        assertTrue(r is DetectionResult.ProgressUpdated)
        assertEquals(1, (r as DetectionResult.ProgressUpdated).currentCount)
        assertEquals(0, notifier.escalationShown)
    }

    @Test
    fun `51 window expiry old call does not combine with new`() = runTest {
        engine.processNotification(missedCallSnapshot("w1"))
        clock.advanceMinutes(16)
        val r = engine.processNotification(missedCallSnapshot("w2"))
        assertTrue(r is DetectionResult.ProgressUpdated)
        assertEquals(1, (r as DetectionResult.ProgressUpdated).currentCount)
        assertEquals(0, notifier.escalationShown)
    }

    @Test
    fun `52 notifications off threshold logs blocked diagnostic`() = runTest {
        permissions.postNotificationsGranted = false
        engine.processNotification(missedCallSnapshot("n1"))
        clock.advanceMinutes(1)
        engine.processNotification(missedCallSnapshot("n2"))
        assertEquals(RingerModeState.NORMAL, ringer.currentMode)
        assertTrue(history.entries.any {
            it.eventType == "URGENT_ALERT_BLOCKED_NOTIFICATIONS_OFF"
        })
    }

    @Test
    fun `53 dnd access missing blocks setup complete and turn on`() = runTest {
        prefs.updateSettings { it.copy(setupCompleted = false) }
        prefs.updateState { it.copy(monitoringEnabled = false) }
        permissions.dndAccessGranted = false
        engine.completeSetup(enableMonitoring = true)
        assertEquals(false, prefs.getSettings().setupCompleted)
        assertEquals(false, prefs.getState().monitoringEnabled)
        engine.setMonitoringEnabled(true)
        assertEquals(false, prefs.getState().monitoringEnabled)
        permissions.dndAccessGranted = true
        engine.completeSetup(enableMonitoring = true)
        assertEquals(true, prefs.getSettings().setupCompleted)
        assertEquals(true, prefs.getState().monitoringEnabled)
    }

    @Test
    fun `54 fresh child saying two missed calls counts capped`() = runTest {
        val r = engine.processNotification(
            missedCallSnapshot(
                "x1", title = "2 missed calls", text = "Caller",
                whenMillis = clock.nowMillis()
            )
        )
        assertTrue(r is DetectionResult.EmergencyStarted)
        assertEquals(1, notifier.escalationShown)
    }

    @Test
    fun `55 stale child saying two missed calls counts one only`() = runTest {
        val r = engine.processNotification(
            missedCallSnapshot(
                "x2", title = "2 missed calls", text = "Caller",
                whenMillis = clock.nowMillis() - 60 * 60_000L
            )
        )
        assertTrue(r is DetectionResult.ProgressUpdated)
        assertEquals(0, notifier.escalationShown)
    }

    @Test
    fun `56 fast repeat same key call-ended proof counts under 5s`() = runTest {
        engine.processNotification(missedCallSnapshot("fast1"))
        clock.advanceMillis(2_000)
        val r = engine.processNotification(
            missedCallSnapshot("fast1", hadRecentActiveCall = true)
        )
        assertTrue(r is DetectionResult.EmergencyStarted)
        assertEquals(RingerModeState.NORMAL, ringer.currentMode)
    }

    @Test
    fun `57 repeat fingerprint changed at 6s counts`() = runTest {
        engine.processNotification(
            missedCallSnapshot("fp1", whenMillis = clock.nowMillis())
        )
        clock.advanceMillis(6_000)
        val r = engine.processNotification(
            missedCallSnapshot("fp1", whenMillis = clock.nowMillis())
        )
        assertTrue(r is DetectionResult.EmergencyStarted)
    }

    private class FakeTimeProvider(private var current: Long) : TimeProvider {
        override fun nowMillis(): Long = current
        fun advanceMinutes(minutes: Int) {
            current += minutes * 60_000L
        }
        fun advanceMillis(millis: Long) { current += millis }
    }

    private class FakePreferencesRepository : SettingsRepository, AppStateRepository {
        private val settings = MutableStateFlow(AppSettings())
        private val state = MutableStateFlow(PersistedAppState())

        override val settingsFlow: Flow<AppSettings> = settings
        override val stateFlow: Flow<PersistedAppState> = state

        override suspend fun getSettings(): AppSettings = settings.value
        override suspend fun updateSettings(transform: (AppSettings) -> AppSettings): Result<AppSettings> {
            settings.update(transform)
            return Result.success(settings.value)
        }

        override suspend fun getState(): PersistedAppState = state.value
        override suspend fun updateState(transform: (PersistedAppState) -> PersistedAppState): Result<PersistedAppState> {
            state.update(transform)
            return Result.success(state.value)
        }
    }

    private class FakeHistoryRepository : HistoryRepository {
        val entries = mutableListOf<HistoryEntry>()
        private val flow = MutableStateFlow<List<HistoryEntry>>(emptyList())
        private var seq = 1L

        override val entriesFlow: Flow<List<HistoryEntry>> = flow

        override suspend fun record(entry: HistoryEntry): Result<Long> {
            val id = seq++
            entries.add(0, entry.copy(id = id))
            flow.value = entries.toList()
            return Result.success(id)
        }

        override suspend fun getAllOnce(): Result<List<HistoryEntry>> = Result.success(entries.toList())

        override suspend fun clearAllAndLog(nowMillis: Long): Result<Unit> {
            entries.clear()
            record(
                HistoryEntry(
                    timestampMillis = nowMillis,
                    category = HistoryCategory.USER_ACTION,
                    eventType = "HISTORY_CLEARED",
                    message = "History cleared by user",
                    result = "Cleared"
                )
            )
            return Result.success(Unit)
        }

        override suspend fun pruneExpiredEntries(retentionDays: Int?, nowMillis: Long): Result<Int> {
            if (retentionDays == null) return Result.success(0)
            val cutoff = nowMillis - retentionDays * 86_400_000L
            val before = entries.size
            entries.removeAll { it.timestampMillis < cutoff }
            val removed = before - entries.size
            if (removed > 0) {
                record(
                    HistoryEntry(
                        timestampMillis = nowMillis,
                        category = HistoryCategory.RECOVERY,
                        eventType = "RETENTION_CLEANUP",
                        message = "Removed $removed History entries older than $retentionDays days.",
                        result = "Cleaned"
                    )
                )
            }
            flow.value = entries.toList()
            return Result.success(removed)
        }

        override fun formatAsCsv(entries: List<HistoryEntry>, zoneId: ZoneId): String = ""
        override fun formatAsJson(entries: List<HistoryEntry>, zoneId: ZoneId): String = "[]"
    }

    private class FakeRingerController(initialMode: RingerModeState) : RingerController {
        var currentMode: RingerModeState = initialMode
        // Simulates Motorola/Android linkage: Silent switches DND on,
        // Normal switches DND off, unless the exact filter is re-applied.
        var currentFilter: InterruptionFilterState = InterruptionFilterState.ALL
        var dndGranted: Boolean = true
        var failNextChange: Boolean = false
        var ringVolume: Int = 6
        var alarmVolume: Int = 6
        val maxVolume: Int = 7

        override fun getCurrentRingerMode(): RingerModeState = currentMode
        override fun getCurrentInterruptionFilter(): InterruptionFilterState = currentFilter
        override fun correctInterruptionFilter(
            target: InterruptionFilterState
        ): Boolean {
            if (!dndGranted) return false
            currentFilter = target
            return true
        }
        override fun hasDndPolicyAccess(): Boolean = dndGranted
        override fun isAudibleForEmergency(): Boolean =
            currentMode == RingerModeState.NORMAL &&
                com.example.domain.EmergencyVolumePolicy.isLoud(ringVolume, maxVolume) &&
                (currentFilter == InterruptionFilterState.ALL ||
                    currentFilter == InterruptionFilterState.UNKNOWN)
        override fun setRingerModeNormal(): RingerOperationResult {
            if (!dndGranted) return RingerOperationResult.PermissionDenied("DND denied")
            if (failNextChange) return RingerOperationResult.Failed("OEM refused")
            val prev = currentMode
            val prevFilter = currentFilter
            val prevRing = ringVolume
            val prevAlarm = alarmVolume
            currentMode = RingerModeState.NORMAL
            currentFilter = InterruptionFilterState.ALL
            ringVolume = com.example.domain.EmergencyVolumePolicy.loudTarget(ringVolume, maxVolume)
            alarmVolume = com.example.domain.EmergencyVolumePolicy.loudTarget(alarmVolume, maxVolume)
            return RingerOperationResult.Success(
                prev, RingerModeState.NORMAL,
                previousInterruptionFilter = prevFilter,
                appliedInterruptionFilter = currentFilter,
                previousRingVolume = prevRing,
                appliedRingVolume = ringVolume,
                previousAlarmVolume = prevAlarm,
                appliedAlarmVolume = alarmVolume
            )
        }

        override fun restoreRingerMode(
            targetMode: RingerModeState,
            targetInterruptionFilter: InterruptionFilterState,
            expectedCurrentInterruptionFilter: InterruptionFilterState,
            previousRingVolume: Int,
            appliedRingVolume: Int,
            previousAlarmVolume: Int,
            appliedAlarmVolume: Int
        ): RingerOperationResult {
            if (!dndGranted) return RingerOperationResult.PermissionDenied("DND denied")
            if (failNextChange) return RingerOperationResult.Failed("OEM refused")
            val prev = currentMode
            val prevFilter = currentFilter
            val manual = targetInterruptionFilter != InterruptionFilterState.UNKNOWN &&
                expectedCurrentInterruptionFilter != InterruptionFilterState.UNKNOWN &&
                currentFilter != expectedCurrentInterruptionFilter &&
                currentFilter != targetInterruptionFilter
            currentMode = targetMode
            if (targetMode == RingerModeState.SILENT &&
                currentFilter == InterruptionFilterState.ALL
            ) {
                // System side effect only flips DND on from off; a manual
                // DND state (e.g. NONE) is left exactly as the user set it.
                currentFilter = InterruptionFilterState.PRIORITY
            }
            if (!manual && targetInterruptionFilter != InterruptionFilterState.UNKNOWN) {
                currentFilter = targetInterruptionFilter
            }
            var volumesRestored = false
            var volumesSkipped = false
            com.example.domain.EmergencyVolumePolicy.restoreTarget(
                ringVolume, appliedRingVolume, previousRingVolume
            )?.let { ringVolume = it; volumesRestored = true }
                ?: run { if (previousRingVolume >= 0) volumesSkipped = true }
            com.example.domain.EmergencyVolumePolicy.restoreTarget(
                alarmVolume, appliedAlarmVolume, previousAlarmVolume
            )?.let { alarmVolume = it; volumesRestored = true }
                ?: run { if (previousAlarmVolume >= 0) volumesSkipped = true }
            return RingerOperationResult.Success(
                prev, targetMode,
                previousInterruptionFilter = prevFilter,
                appliedInterruptionFilter = currentFilter,
                interruptionFilterRestored = !manual &&
                    targetInterruptionFilter != InterruptionFilterState.UNKNOWN &&
                    currentFilter == targetInterruptionFilter,
                interruptionFilterSkippedManualChange = manual,
                volumesRestored = volumesRestored,
                volumesSkippedManualChange = volumesSkipped
            )
        }
    }

    private class FakePermissionChecker : PermissionStatusChecker {
        var notificationAccessGranted = true
        var dndAccessGranted = true
        var batteryOptimizationIgnored = true
        var postNotificationsGranted = true
        var listenerConnectedOverride: Boolean? = null
        override fun checkHealth(
            selectedDialerPackage: String?,
            listenerConnected: Boolean,
            additionalTrustedPackages: Set<String>
        ) = PermissionHealth(
            notificationAccessGranted = notificationAccessGranted,
            dndAccessGranted = dndAccessGranted,
            postNotificationsGranted = postNotificationsGranted,
            selectedDialerInstalled = !selectedDialerPackage.isNullOrBlank() || additionalTrustedPackages.isNotEmpty(),
            selectedDialerPackage = selectedDialerPackage ?: additionalTrustedPackages.firstOrNull(),
            listenerConnected = listenerConnectedOverride ?: listenerConnected,
            batteryOptimizationIgnored = batteryOptimizationIgnored
        )
    }

    private class FakeDialerDetector(private val installed: Set<String>) : DialerDetector {
        override fun findCandidateDialers(observedPackages: Set<String>) =
            installed.map { DialerCandidate(it, "Phone", isSuggestedDefault = true) }

        override fun isPackageAvailable(packageName: String?) = packageName in installed
        override fun loadAppIcon(packageName: String) = null
        override fun getAppLabel(packageName: String) = "Phone"
    }

    private class FakeScheduler : RestorationScheduler {
        var lastScheduledEmergencyEnd: Long? = null
        var lastScheduledCooldownEnd: Long? = null
        override fun scheduleEmergencyEnd(sessionId: String, triggerAtMillis: Long) {
            lastScheduledEmergencyEnd = triggerAtMillis
        }

        override fun cancelEmergencyEnd() {
            lastScheduledEmergencyEnd = null
        }

        override fun scheduleCooldownEnd(triggerAtMillis: Long) {
            lastScheduledCooldownEnd = triggerAtMillis
        }

        override fun cancelCooldownEnd() {
            lastScheduledCooldownEnd = null
        }

        override fun schedulePeriodicHistoryCleanup() = Unit
        override fun schedulePeriodicHealthCheck() = Unit
    }

    private class FakeNotifier : EmergencyNotifier {
        var emergencyShown = false
        var emergencyShownCount = 0
        var escalationShown = 0
        var escalationGentle: Boolean? = null
        var lastEscalationSessionId: String? = null
        var healthShown = 0
        override fun ensureChannels() = Unit
        override fun showEmergencyActiveNotification(session: EmergencySession, missedCallCount: Int) {
            emergencyShown = true
            emergencyShownCount++
        }

        override fun dismissEmergencyNotification() {
            emergencyShown = false
        }

        override fun showPermissionAttentionNotification() = Unit
        override fun dismissPermissionAttentionNotification() = Unit
        override fun showEscalationAlert(
            missedCallCount: Int, gentle: Boolean, sessionId: String?
        ) {
            escalationShown++
            escalationGentle = gentle
            lastEscalationSessionId = sessionId
        }
        override fun dismissEscalationAlert(sessionId: String?) = Unit
        override fun showHealthAttentionNotification() { healthShown++ }
    }
}
