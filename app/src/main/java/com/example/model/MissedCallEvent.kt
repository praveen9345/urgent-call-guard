package com.example.model

data class MissedCallEvent(
    val timestampMillis: Long,
    val dedupHash: String,
    val sourcePackage: String
)

data class ProcessedNotificationRecord(
    val dedupHash: String,
    val processedAtMillis: Long
)
