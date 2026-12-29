package com.example

import com.example.domain.AlertPolicy
import com.example.domain.EmergencyVolumePolicy
import com.example.domain.RingerConvergencePolicy
import com.example.domain.AppSelectionPolicy
import com.example.domain.InitOnceGate
import com.example.domain.NotificationIds
import com.example.domain.PerfPolicy
import com.example.domain.ProtectionServicePolicy
import com.example.domain.StatusNotificationPolicy
import com.example.model.DialerCandidate
import com.example.model.PermissionHealth
import com.example.notification.AndroidDialerCandidateDetector
import com.example.notification.MissedCallTextRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Surety tests for HARD REQUIREMENTS (user 2026-12-28): no leak/hang/
 * slow, popup swipe permanent + one urgent notification, DND never
 * auto-on, alarm after threshold, visible background protection.
 * Engine-level behavior lives in EscalationEngineUnitTest; here the
 * pure policies behind background/perf/setup/app-selection.
 */
class HardRequirementSuretyTest {

    @Test
    fun `3rd call loud volume policy raises low and restores exact`() {
        assertEquals(6, EmergencyVolumePolicy.loudTarget(1, 7))
        assertEquals(6, EmergencyVolumePolicy.loudTarget(0, 7))
        assertEquals(7, EmergencyVolumePolicy.loudTarget(7, 7))
        assertTrue(EmergencyVolumePolicy.isLoud(6, 7))
        assertFalse(EmergencyVolumePolicy.isLoud(5, 7))
        assertEquals(1, EmergencyVolumePolicy.restoreTarget(6, 6, 1))
        assertEquals(null, EmergencyVolumePolicy.restoreTarget(3, 6, 1))
        assertEquals(null, EmergencyVolumePolicy.restoreTarget(6, -1, -1))
    }


    // ---- Background: FGS start/stop + boot restart ----

    @Test
    fun `background fgs runs exactly while protection on`() {
        assertTrue(ProtectionServicePolicy.shouldRunForegroundService(true, true))
        assertFalse(ProtectionServicePolicy.shouldRunForegroundService(true, false))
        assertFalse(ProtectionServicePolicy.shouldRunForegroundService(false, true))
        assertFalse(ProtectionServicePolicy.shouldRunForegroundService(false, false))
    }

    @Test
    fun `background boot and update restart only when protection on`() {
        val p = ProtectionServicePolicy
        assertTrue(p.shouldRestartOnSystemEvent(p.ACTION_BOOT_COMPLETED, true, true))
        assertTrue(p.shouldRestartOnSystemEvent(p.ACTION_MY_PACKAGE_REPLACED, true, true))
        assertFalse(p.shouldRestartOnSystemEvent(p.ACTION_BOOT_COMPLETED, true, false))
        assertFalse(p.shouldRestartOnSystemEvent(p.ACTION_BOOT_COMPLETED, false, true))
        assertFalse(p.shouldRestartOnSystemEvent(null, true, true))
        assertFalse(p.shouldRestartOnSystemEvent("android.intent.action.TIME_SET", true, true))
    }

    @Test
    fun `background init once start twice is one init no loop`() {
        val gate = InitOnceGate()
        assertTrue(gate.tryInitialize())
        assertFalse(gate.tryInitialize())
        assertFalse(gate.tryInitialize())
        assertTrue(gate.isInitialized)
        gate.reset()
        assertFalse(gate.isInitialized)
        assertTrue(gate.tryInitialize())
    }

    // ---- Performance guards ----

    @Test
    fun `perf listener rebind throttled five minutes`() {
        assertTrue(PerfPolicy.rebindDue(0L, 1_000L))
        assertFalse(PerfPolicy.rebindDue(1_000L, 1_000L + 60_000L))
        assertTrue(PerfPolicy.rebindDue(1_000L, 1_000L + PerfPolicy.REBIND_THROTTLE_MILLIS))
    }

    @Test
    fun `perf protection notification repost throttled`() {
        // 6h window: app-open/watchdog passes minutes later never due.
        assertEquals(6L * 60L * 60L * 1000L, PerfPolicy.STATUS_REPOST_THROTTLE_MILLIS)
        assertFalse(PerfPolicy.statusRepostDue(10_000L, 10_001L))
        assertFalse(PerfPolicy.statusRepostDue(10_000L, 10_000L + 30_000L))
        assertFalse(PerfPolicy.statusRepostDue(10_000L, 10_000L + 60L * 60L * 1000L))
        assertTrue(
            PerfPolicy.statusRepostDue(
                10_000L, 10_000L + PerfPolicy.STATUS_REPOST_THROTTLE_MILLIS
            )
        )
    }

    @Test
    fun `perf candidate cache ttl and empty cache never fresh`() {
        assertTrue(PerfPolicy.candidateCacheFresh(3, 1_000L, 30_000L))
        assertFalse(
            PerfPolicy.candidateCacheFresh(
                3, 1_000L, 1_000L + PerfPolicy.CANDIDATE_CACHE_TTL_MILLIS
            )
        )
        assertFalse(PerfPolicy.candidateCacheFresh(0, 1_000L, 2_000L))
        assertFalse(PerfPolicy.candidateCacheFresh(3, 0L, 2_000L))
    }

    @Test
    fun `perf active call updates dropped then next call not swallowed`() {
        // WhatsApp timer tick 1s after first sighting: dropped.
        assertTrue(PerfPolicy.dropActiveCallUpdate(true, 1_000L, 2_000L))
        // Same key 2 minutes later: new incoming call, must pass.
        assertFalse(PerfPolicy.dropActiveCallUpdate(true, 1_000L, 121_000L))
        // First sighting / unknown key: never dropped.
        assertFalse(PerfPolicy.dropActiveCallUpdate(false, 1_000L, 2_000L))
        assertFalse(PerfPolicy.dropActiveCallUpdate(true, null, 2_000L))
    }

    @Test
    fun `perf history observe limit bounded`() {
        assertEquals(500, PerfPolicy.HISTORY_OBSERVE_LIMIT)
        assertEquals(300L, PerfPolicy.REFRESH_DEBOUNCE_MILLIS)
    }

    // ---- Setup gates: each missing permission blocks ----

    private fun readyHealth() = PermissionHealth(
        notificationAccessGranted = true,
        dndAccessGranted = true,
        selectedDialerInstalled = true,
        selectedDialerPackage = "com.google.android.dialer",
        batteryOptimizationIgnored = true,
        listenerConnected = true
    )

    @Test
    fun `setup all granted is ready`() {
        assertTrue(AlertPolicy.setupEssentialsReady(readyHealth()))
        assertEquals(null, AlertPolicy.firstMissingSetupStep(readyHealth()))
    }

    @Test
    fun `setup each missing permission blocks turn on`() {
        val cases = listOf(
            readyHealth().copy(notificationAccessGranted = false) to 1,
            readyHealth().copy(dndAccessGranted = false) to 2,
            readyHealth().copy(postNotificationsGranted = false) to 3,
            readyHealth().copy(urgentChannelEnabled = false) to 3,
            readyHealth().copy(selectedDialerPackage = null) to 4,
            readyHealth().copy(selectedDialerInstalled = false) to 4,
            readyHealth().copy(batteryOptimizationIgnored = false) to 6
        )
        for ((health, step) in cases) {
            assertFalse("step $step must block", AlertPolicy.setupEssentialsReady(health))
            assertEquals(step, AlertPolicy.firstMissingSetupStep(health))
        }
    }

    @Test
    fun `notifications off blocks setup and alert reason is plain`() {
        val off = readyHealth().copy(postNotificationsGranted = false)
        assertFalse(AlertPolicy.setupEssentialsReady(off))
        assertFalse(off.isFullyConfigured)
        assertEquals(
            AlertPolicy.AlertBlockReason.PERMISSION_OFF,
            AlertPolicy.alertBlockReason(off)
        )
        assertEquals(
            listOf(AlertPolicy.HealthIssue.NOTIFICATIONS_OFF),
            AlertPolicy.healthIssues(off)
        )
        // Health notification cannot warn about itself when off.
        assertFalse(
            AlertPolicy.shouldNotifyHealth(
                com.example.model.AppSettings(
                    setupCompleted = true, healthAlertsEnabled = true
                ),
                AlertPolicy.healthIssues(off), null
            )
        )
    }

    @Test
    fun `urgent channel off blocks setup status channel only warns`() {
        val channelOff = readyHealth().copy(urgentChannelEnabled = false)
        assertFalse(AlertPolicy.setupEssentialsReady(channelOff))
        assertEquals(
            AlertPolicy.AlertBlockReason.CHANNEL_OFF,
            AlertPolicy.alertBlockReason(channelOff)
        )
        val statusOff = readyHealth().copy(statusChannelEnabled = false)
        assertTrue(AlertPolicy.setupEssentialsReady(statusOff))
        assertEquals(
            listOf(AlertPolicy.HealthIssue.STATUS_CHANNEL_OFF),
            AlertPolicy.healthIssues(statusOff)
        )
        assertEquals(
            AlertPolicy.AlertBlockReason.NONE,
            AlertPolicy.alertBlockReason(readyHealth())
        )
        assertEquals(
            AlertPolicy.AlertBlockReason.DISMISSED,
            AlertPolicy.alertBlockReason(readyHealth(), alertDismissed = true)
        )
    }

    @Test
    fun `notification ids status never cancels urgent`() {
        assertTrue(NotificationIds.STATUS != NotificationIds.URGENT)
        assertTrue(NotificationIds.WARNING != NotificationIds.URGENT)
        assertTrue(NotificationIds.WARNING != NotificationIds.STATUS)
    }

    // ---- App selection ----

    private fun candidate(
        pkg: String,
        voip: Boolean = false,
        suggested: Boolean = false,
        installed: Boolean = true
    ) = DialerCandidate(
        packageName = pkg, label = pkg, isSuggestedDefault = suggested,
        isInstalled = installed, isVoipCallSource = voip
    )

    @Test
    fun `apps installed only filter`() {
        val list = listOf(
            candidate("com.google.android.dialer", suggested = true),
            candidate("com.viber.voip", voip = true, installed = false)
        )
        assertEquals(
            listOf("com.google.android.dialer"),
            AppSelectionPolicy.installedOnly(list).map { it.packageName }
        )
    }

    @Test
    fun `apps phone and whatsapp pre ticked viber telegram unticked`() {
        val list = listOf(
            candidate("com.google.android.dialer", suggested = true),
            candidate("com.whatsapp", voip = true),
            candidate("com.whatsapp.w4b", voip = true),
            candidate("com.viber.voip", voip = true),
            candidate("org.telegram.messenger", voip = true)
        )
        assertEquals(
            setOf("com.google.android.dialer", "com.whatsapp", "com.whatsapp.w4b"),
            AppSelectionPolicy.defaultPreTickedPackages(list)
        )
    }

    @Test
    fun `apps not installed whatsapp never pre ticked`() {
        val list = listOf(
            candidate("com.google.android.dialer", suggested = true),
            candidate("com.whatsapp", voip = true, installed = false)
        )
        assertEquals(
            setOf("com.google.android.dialer"),
            AppSelectionPolicy.defaultPreTickedPackages(list)
        )
    }

    @Test
    fun `apps viber known voip package accepted in list`() {
        assertTrue(AndroidDialerCandidateDetector.isKnownVoipPackage("com.viber.voip"))
        assertTrue(AndroidDialerCandidateDetector.isKnownVoipPackage("com.whatsapp"))
        assertFalse(AndroidDialerCandidateDetector.isKnownVoipPackage("com.example.chat"))
        assertFalse(AndroidDialerCandidateDetector.isKnownVoipPackage(null))
    }

    // ---- Counting: explicit missed-call total regex ----

    @Test
    fun `counting explicit missed total parsed from summary text`() {
        assertEquals(2, MissedCallTextRules.parseExplicitMissedCount("2 missed calls", null, 0))
        assertEquals(3, MissedCallTextRules.parseExplicitMissedCount(null, "3 missed calls", 0))
        assertEquals(2, MissedCallTextRules.parseExplicitMissedCount("2 verpasste Anrufe", null, 0))
        assertEquals(null, MissedCallTextRules.parseExplicitMissedCount("Missed call", null, 0))
        assertEquals(null, MissedCallTextRules.parseExplicitMissedCount("1 missed call", null, 0))
        assertEquals(4, MissedCallTextRules.parseExplicitMissedCount("Missed calls", null, 4))
    }

    // ---- Protection status note: no frequent popup (2026-12-29) ----

    @Test
    fun `status note same content never reposts inside six hours`() {
        val key = StatusNotificationPolicy.contentKey(2, 15)
        val t0 = 1_000_000L
        // First sighting posts.
        assertTrue(StatusNotificationPolicy.shouldPost(null, key, 0L, t0))
        // App open / watchdog / health refresh minutes later: no post.
        assertFalse(StatusNotificationPolicy.shouldPost(key, key, t0, t0 + 30_000L))
        assertFalse(StatusNotificationPolicy.shouldPost(key, key, t0, t0 + 5L * 60L * 1000L))
        assertFalse(StatusNotificationPolicy.shouldPost(key, key, t0, t0 + 60L * 60L * 1000L))
        // Long window elapsed (swiped-away note may return silently).
        assertTrue(
            StatusNotificationPolicy.shouldPost(
                key, key, t0, t0 + PerfPolicy.STATUS_REPOST_THROTTLE_MILLIS
            )
        )
    }

    @Test
    fun `status note content change posts once immediately`() {
        val t0 = 1_000_000L
        assertTrue(
            StatusNotificationPolicy.shouldPost(
                StatusNotificationPolicy.contentKey(2, 15),
                StatusNotificationPolicy.contentKey(3, 15), t0, t0 + 1_000L
            )
        )
        assertTrue(
            StatusNotificationPolicy.shouldPost(
                StatusNotificationPolicy.contentKey(2, 15),
                StatusNotificationPolicy.contentKey(2, 30), t0, t0 + 1_000L
            )
        )
    }

    @Test
    fun `status channel low importance visible in shade never heads up`() {
        // New ID: v2 DEFAULT importance is locked on installed phones.
        assertEquals("protection_status_v3", StatusNotificationPolicy.CHANNEL_ID)
        // LOW: above NONE (visible in shade), below DEFAULT (no heads-up).
        assertTrue(StatusNotificationPolicy.CHANNEL_IMPORTANCE > StatusNotificationPolicy.IMPORTANCE_NONE)
        assertTrue(StatusNotificationPolicy.CHANNEL_IMPORTANCE < StatusNotificationPolicy.IMPORTANCE_DEFAULT)
        assertEquals(2, StatusNotificationPolicy.CHANNEL_IMPORTANCE)
    }

    @Test
    fun `service start idempotent while running forwards when stopped`() {
        val t0 = 1_000_000L
        // Running: repeated start() (app open/watchdog/recovery) no-op.
        assertFalse(PerfPolicy.shouldForwardServiceStart(true, t0, t0 + 30_000L))
        assertFalse(PerfPolicy.shouldForwardServiceStart(true, t0, t0 + 60L * 60L * 1000L))
        // Running + 6h: one forward so a swiped note can return.
        assertTrue(
            PerfPolicy.shouldForwardServiceStart(
                true, t0, t0 + PerfPolicy.STATUS_REPOST_THROTTLE_MILLIS
            )
        )
        // Stopped/killed/fresh process: always forwards immediately.
        assertTrue(PerfPolicy.shouldForwardServiceStart(false, t0, t0 + 1_000L))
        assertTrue(PerfPolicy.shouldForwardServiceStart(false, 0L, t0))
    }

    @Test
    fun `status note boundary and clock backwards never reposts early`() {
        val key = StatusNotificationPolicy.contentKey(2, 15)
        val t0 = 10_000_000L
        assertFalse(StatusNotificationPolicy.shouldPost(key, key, t0, t0 + PerfPolicy.STATUS_REPOST_THROTTLE_MILLIS - 1))
        assertFalse(StatusNotificationPolicy.shouldPost(key, key, t0, t0 - 60_000L))
        assertEquals("2/15", key)
        assertTrue(StatusNotificationPolicy.contentKey(2, 15) != StatusNotificationPolicy.contentKey(15, 2))
    }

    @Test
    fun `ringer convergence reasserts flipped side bounded`() {
        val a = RingerConvergencePolicy.Action.DONE
        // Instant both-hold is NOT done (e73c578 async flip-back):
        // must hold continuously for REQUIRED_STABLE_CHECKS.
        assertEquals(RingerConvergencePolicy.Action.HOLD,
            RingerConvergencePolicy.nextAction(true, true, 0, 1))
        assertEquals(RingerConvergencePolicy.Action.HOLD,
            RingerConvergencePolicy.nextAction(true, true, 5,
                RingerConvergencePolicy.REQUIRED_STABLE_CHECKS - 1))
        assertEquals(a, RingerConvergencePolicy.nextAction(true, true, 5,
            RingerConvergencePolicy.REQUIRED_STABLE_CHECKS))
        assertEquals(RingerConvergencePolicy.Action.REASSERT_RINGER,
            RingerConvergencePolicy.nextAction(false, true, 0))
        assertEquals(RingerConvergencePolicy.Action.REASSERT_FILTER,
            RingerConvergencePolicy.nextAction(true, false, 0))
        // Both flipped: ringer first.
        assertEquals(RingerConvergencePolicy.Action.REASSERT_RINGER,
            RingerConvergencePolicy.nextAction(false, false, 3))
        // Bounded: never loops forever, done still wins at limit.
        assertEquals(RingerConvergencePolicy.Action.GIVE_UP,
            RingerConvergencePolicy.nextAction(false, true,
                RingerConvergencePolicy.MAX_ATTEMPTS))
        assertEquals(a, RingerConvergencePolicy.nextAction(true, true,
            RingerConvergencePolicy.MAX_ATTEMPTS,
            RingerConvergencePolicy.REQUIRED_STABLE_CHECKS))
    }
}
