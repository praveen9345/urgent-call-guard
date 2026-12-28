package com.example

import com.example.notification.AlertLifecycle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertLifecycleTest {

    @Test
    fun `stop snooze tap swipe all end dismissed and silent`() {
        for (event in listOf(
            AlertLifecycle.Event.Stop,
            AlertLifecycle.Event.Snooze,
            AlertLifecycle.Event.Tap,
            AlertLifecycle.Event.Swipe
        )) {
            val outcome = AlertLifecycle.onEvent(AlertLifecycle.State.Alerting, event)
            assertEquals(event.name, AlertLifecycle.State.Dismissed, outcome.state)
            assertTrue(event.name, outcome.dismissNotification)
            assertTrue(event.name, outcome.silenceAlert)
            assertFalse(event.name, outcome.showSummary)
        }
    }

    @Test
    fun `timeout downgrades to quiet summary and silences alert`() {
        val outcome = AlertLifecycle.onEvent(
            AlertLifecycle.State.Alerting, AlertLifecycle.Event.Timeout
        )
        assertEquals(AlertLifecycle.State.Summary, outcome.state)
        assertTrue(outcome.silenceAlert)
        assertTrue(outcome.showSummary)
        assertFalse(outcome.dismissNotification)
    }

    @Test
    fun `summary is dismissible by tap and swipe`() {
        for (event in listOf(AlertLifecycle.Event.Tap, AlertLifecycle.Event.Swipe)) {
            val outcome = AlertLifecycle.onEvent(AlertLifecycle.State.Summary, event)
            assertEquals(AlertLifecycle.State.Dismissed, outcome.state)
            assertTrue(outcome.dismissNotification)
        }
    }

    @Test
    fun `start enters alerting without dismissing`() {
        val outcome = AlertLifecycle.onEvent(
            AlertLifecycle.State.Idle, AlertLifecycle.Event.Start
        )
        assertEquals(AlertLifecycle.State.Alerting, outcome.state)
        assertFalse(outcome.dismissNotification)
    }
}
