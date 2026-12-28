package com.example.domain

import com.example.model.DialerCandidate

/**
 * Pure performance guards (hard requirement 2026-12-28: no hang, no
 * phone slow, no memory leak). Extracted so every throttle/cache/
 * init-once rule is unit-tested, not just code-reviewed.
 */
object PerfPolicy {
    const val REBIND_THROTTLE_MILLIS = 5L * 60L * 1000L
    const val STATUS_REPOST_THROTTLE_MILLIS = 30_000L
    const val CANDIDATE_CACHE_TTL_MILLIS = 60_000L
    const val REFRESH_DEBOUNCE_MILLIS = 300L
    const val HISTORY_OBSERVE_LIMIT = 500

    /** True when a throttled action may run again. Never runs early. */
    fun throttleDue(lastRunAtMillis: Long, nowMillis: Long, throttleMillis: Long): Boolean =
        lastRunAtMillis <= 0L || nowMillis - lastRunAtMillis >= throttleMillis

    fun rebindDue(lastRebindAtMillis: Long, nowMillis: Long): Boolean =
        throttleDue(lastRebindAtMillis, nowMillis, REBIND_THROTTLE_MILLIS)

    fun statusRepostDue(lastPostAtMillis: Long, nowMillis: Long): Boolean =
        throttleDue(lastPostAtMillis, nowMillis, STATUS_REPOST_THROTTLE_MILLIS)

    /** Candidate scan cache: fresh only inside TTL and only if non-empty. */
    fun candidateCacheFresh(
        cachedCount: Int,
        cachedAtMillis: Long,
        nowMillis: Long
    ): Boolean =
        cachedCount > 0 && cachedAtMillis > 0L &&
            nowMillis - cachedAtMillis in 0 until CANDIDATE_CACHE_TTL_MILLIS

    /**
     * Active-call repeat updates (WhatsApp timer ticks ~1/s) are dropped
     * inside the suppress window; after it, a still-marked key must not
     * swallow the next incoming call.
     */
    fun dropActiveCallUpdate(
        wasPreviouslyActive: Boolean,
        firstSeenAtMillis: Long?,
        nowMillis: Long,
        suppressMillis: Long = 90_000L
    ): Boolean =
        wasPreviouslyActive && firstSeenAtMillis != null &&
            nowMillis - firstSeenAtMillis in 0 until suppressMillis
}

/**
 * Init-once gate: first start() initializes, repeats are no-ops.
 * Regression guard for the FGS infinite loop that slowed the whole
 * phone (2026-12-28).
 */
class InitOnceGate {
    private var initialized = false

    /** Returns true exactly once until [reset]. */
    fun tryInitialize(): Boolean {
        if (initialized) return false
        initialized = true
        return true
    }

    fun reset() {
        initialized = false
    }

    val isInitialized: Boolean get() = initialized
}

/**
 * App-selection defaults (user 2026-12-28): installed apps only;
 * Phone + WhatsApp/WhatsApp Business pre-ticked, every other calling
 * app (Viber, Telegram, ...) starts unticked for the user to choose.
 */
object AppSelectionPolicy {
    val PRE_TICKED_VOIP_PACKAGES = setOf("com.whatsapp", "com.whatsapp.w4b")
    const val TELECOM_FRAMEWORK_PACKAGE = "com.android.server.telecom"

    fun installedOnly(candidates: List<DialerCandidate>): List<DialerCandidate> =
        candidates.filter { it.isInstalled }

    /** Packages pre-ticked on first setup sighting. */
    fun defaultPreTickedPackages(candidates: List<DialerCandidate>): Set<String> {
        val installed = installedOnly(candidates)
        val phone = installed.firstOrNull { it.isSuggestedDefault && !it.isVoipCallSource }
            ?: installed.firstOrNull {
                !it.isVoipCallSource && it.packageName != TELECOM_FRAMEWORK_PACKAGE
            }
        val whatsApp = installed.filter {
            it.isVoipCallSource && it.packageName in PRE_TICKED_VOIP_PACKAGES
        }
        return buildSet {
            phone?.let { add(it.packageName) }
            whatsApp.forEach { add(it.packageName) }
        }
    }
}

/**
 * Notification IDs. Urgent popup and Protection status MUST stay
 * separate: posting/cancelling the quiet status note must never
 * cancel the urgent popup (and vice versa). One urgent popup only:
 * escalation alert and emergency-active share [URGENT].
 */
object NotificationIds {
    const val URGENT = 1001
    const val WARNING = 1002
    const val STATUS = 1004
}
