package com.example.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.model.HistoryCategory
import com.example.model.HistoryEntry

@Composable
fun historyCategoryLabel(category: HistoryCategory): String = when (category) {
    HistoryCategory.CALL_DETECTION -> stringResource(R.string.history_cat_call_detection)
    HistoryCategory.EMERGENCY_MODE -> stringResource(R.string.history_cat_emergency_mode)
    HistoryCategory.RINGER_CHANGE -> stringResource(R.string.history_cat_ringer_change)
    HistoryCategory.RESTORATION -> stringResource(R.string.history_cat_restoration)
    HistoryCategory.COOLDOWN -> stringResource(R.string.history_cat_cooldown)
    HistoryCategory.PERMISSION -> stringResource(R.string.history_cat_permission)
    HistoryCategory.SETUP -> stringResource(R.string.history_cat_setup)
    HistoryCategory.SETTING -> stringResource(R.string.history_cat_setting)
    HistoryCategory.TEST -> stringResource(R.string.history_cat_test)
    HistoryCategory.RECOVERY -> stringResource(R.string.history_cat_recovery)
    HistoryCategory.IGNORED_EVENT -> stringResource(R.string.history_cat_ignored_event)
    HistoryCategory.ERROR -> stringResource(R.string.history_cat_error)
    HistoryCategory.USER_ACTION -> stringResource(R.string.history_cat_user_action)
}

@Composable
fun localizedHistoryMessage(entry: HistoryEntry): String = when (entry.eventType) {
    "MISSED_CALL_ACCEPTED" -> {
        val count = entry.activeProgressCount
        if (count != null) stringResource(R.string.history_msg_missed_call_accepted, count) else entry.message
    }
    "THRESHOLD_REACHED" -> {
        val count = entry.activeProgressCount
        if (count != null) stringResource(R.string.history_msg_threshold_reached, count) else entry.message
    }
    "EMERGENCY_MODE_STARTED" -> stringResource(R.string.history_msg_emergency_started)
    "EMERGENCY_MODE_ENDED" -> stringResource(R.string.history_msg_emergency_ended)
    "EMERGENCY_MANUAL_END" -> stringResource(R.string.history_msg_emergency_manual_end)
    "PREVIOUS_MODE_RESTORED" -> stringResource(R.string.history_msg_mode_restored)
    "COOLDOWN_STARTED" -> stringResource(R.string.history_msg_cooldown_started)
    "COOLDOWN_COMPLETED" -> stringResource(R.string.history_msg_cooldown_completed)
    "COOLDOWN_ENDED_EARLY" -> stringResource(R.string.history_msg_cooldown_ended_early)
    "COOLDOWN_SKIPPED_DISABLED" -> stringResource(R.string.history_msg_cooldown_skipped_disabled)
    "PROGRESS_RESET" -> stringResource(R.string.history_msg_progress_reset)
    "PROTECTION_ENABLED" -> stringResource(R.string.history_msg_protection_enabled)
    "PROTECTION_DISABLED" -> stringResource(R.string.history_msg_protection_disabled)
    "TEST_STARTED" -> stringResource(R.string.history_msg_test_started)
    "TEST_PASSED" -> stringResource(R.string.history_msg_test_passed)
    "TEST_CANCELLED" -> stringResource(R.string.history_msg_test_cancelled)
    "HISTORY_CLEARED" -> stringResource(R.string.history_msg_history_cleared)
    else -> entry.message
}
