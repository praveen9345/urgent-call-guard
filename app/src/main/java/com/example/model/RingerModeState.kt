package com.example.model

enum class RingerModeState(val displayName: String) {
    SILENT("Silent"),
    VIBRATE("Vibrate"),
    NORMAL("Normal"),
    UNKNOWN("Unknown");

    val isQuietMode: Boolean
        get() = this == SILENT || this == VIBRATE

    companion object {
        fun fromNameOrNull(value: String?): RingerModeState? =
            entries.firstOrNull { it.name == value }
    }
}
