package com.example.ui

import com.example.domain.TestProtectionUiState
import com.example.model.AppSettings
import com.example.model.DialerCandidate
import com.example.model.HistoryEntry
import com.example.model.HistoryFilter
import com.example.model.PermissionHealth
import com.example.model.PersistedAppState
import com.example.model.RingerModeState
import com.example.model.WarningBanner

data class MainUiState(
    val isLoaded: Boolean = false,
    val settings: AppSettings = AppSettings(),
    val appState: PersistedAppState = PersistedAppState(),
    val permissionHealth: PermissionHealth = PermissionHealth(),
    val currentRingerMode: RingerModeState = RingerModeState.UNKNOWN,
    val candidateDialers: List<DialerCandidate> = emptyList(),
    val warnings: List<WarningBanner> = emptyList(),
    val historyEntries: List<HistoryEntry> = emptyList(),
    val filteredHistoryEntries: List<HistoryEntry> = emptyList(),
    val historyFilter: HistoryFilter = HistoryFilter.ALL,
    val historySearchQuery: String = "",
    val testState: TestProtectionUiState = TestProtectionUiState.Idle,
    val remainingEmergencyMillis: Long? = null,
    val remainingCooldownMillis: Long? = null
)
