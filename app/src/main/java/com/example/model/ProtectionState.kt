package com.example.model

enum class ProtectionState {
    SetupRequired,
    ProtectionOff,
    Ready,
    CallProgress,
    EmergencyStarting,
    EmergencyRinging,
    Restoring,
    Cooldown,
    Error;

    fun canTransitionTo(target: ProtectionState): Boolean {
        if (this == target) return true
        return when (this) {
            SetupRequired -> target in setOf(Ready, ProtectionOff, Error, Restoring)
            ProtectionOff -> target in setOf(Ready, SetupRequired, Error)
            Ready -> target in setOf(
                CallProgress,
                EmergencyStarting,
                SetupRequired,
                ProtectionOff,
                Error
            )
            CallProgress -> target in setOf(
                Ready,
                CallProgress,
                EmergencyStarting,
                SetupRequired,
                ProtectionOff,
                Error
            )
            EmergencyStarting -> target in setOf(
                EmergencyRinging,
                Ready,
                Restoring,
                SetupRequired,
                Error
            )
            EmergencyRinging -> target in setOf(
                Restoring,
                Cooldown,
                Ready,
                SetupRequired,
                ProtectionOff,
                Error
            )
            Restoring -> target in setOf(
                Cooldown,
                Ready,
                SetupRequired,
                ProtectionOff,
                Error
            )
            Cooldown -> target in setOf(
                Ready,
                SetupRequired,
                ProtectionOff,
                Error
            )
            Error -> target in setOf(
                Ready,
                SetupRequired,
                ProtectionOff,
                Cooldown,
                Restoring
            )
        }
    }

    companion object {
        fun fromNameOrDefault(name: String?): ProtectionState =
            entries.firstOrNull { it.name == name } ?: SetupRequired
    }
}
