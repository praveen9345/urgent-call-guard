package com.example.model

data class MissedCallEvent(
    val timestampMillis: Long,
    val dedupHash: String,
    val sourcePackage: String
)

data class ProcessedNotificationRecord(
    val dedupHash: String,
    val processedAtMillis: Long,
    // Repeat-update counting (2026-12-28): dialers update ONE missed-call
    // notification per repeat call, sometimes with identical when/number/
    // text. These hashed fields let the engine tell a genuine repeat
    // (explicit count rose, content changed, new call ended) from a shade
    // refresh. Hashes only - never a phone number.
    val keyHash: String = "",
    val explicitMissedCount: Int = 0,
    val fingerprintHash: String = "",
    val sourcePackage: String = "",
    val wasGroupSummary: Boolean = false
)
