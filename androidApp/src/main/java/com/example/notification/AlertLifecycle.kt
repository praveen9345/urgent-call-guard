package com.example.notification

/**
 * Pure lifecycle for the urgent alert popup (user bug 2026-12-28: popup
 * would not go away on tap/close, phone felt hung). Every way out of
 * [State.Alerting] must end dismissed + silent; only the 60s timeout
 * downgrades to a quiet, dismissible summary instead of vanishing.
 *
 * Swipe = permanent for that emergency session (user 2026-12-28:
 * "swipe of notification should close the pop up never come up
 * again"): once dismissed, timeout must not post the summary and
 * recovery/watchdog must not repost the urgent popup. Only a NEW
 * emergency session (new threshold sequence) may popup again.
 */
object AlertLifecycle {

    enum class State { Idle, Alerting, Summary, Dismissed }

    enum class Event { Start, Stop, Snooze, Tap, Swipe, Timeout }

    data class Outcome(
        val state: State,
        /** Notification must be cancelled now. */
        val dismissNotification: Boolean,
        /** Alarm/vibration/flash must stop now. */
        val silenceAlert: Boolean,
        /** Replace popup with quiet summary (timeout only). */
        val showSummary: Boolean = false
    )

    fun onEvent(state: State, event: Event): Outcome = when (event) {
        Event.Start -> Outcome(State.Alerting, dismissNotification = false, silenceAlert = false)
        Event.Stop, Event.Snooze, Event.Tap, Event.Swipe ->
            Outcome(State.Dismissed, dismissNotification = true, silenceAlert = true)
        Event.Timeout -> if (state == State.Alerting) {
            Outcome(
                State.Summary,
                dismissNotification = false,
                silenceAlert = true,
                showSummary = true
            )
        } else {
            Outcome(state, dismissNotification = false, silenceAlert = true)
        }
    }

    /**
     * May the urgent popup be posted for a session? Never after the
     * user dismissed it (swipe/tap/Stop/Snooze) in that session.
     */
    fun mayPostUrgentPopup(sessionAlertDismissed: Boolean): Boolean =
        !sessionAlertDismissed

    /** Max time the loud popup may stay up before downgrading. */
    const val ALERT_TIMEOUT_MILLIS = 60_000L
}
