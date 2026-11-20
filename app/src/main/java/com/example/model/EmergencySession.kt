package com.example.model

data class EmergencySession(
    val sessionId: String,
    val previousRingerMode: RingerModeState,
    val startedAtMillis: Long,
    val plannedEndAtMillis: Long?, // null if "Until manually ended"
    val appChangedModeSuccessfully: Boolean
)
