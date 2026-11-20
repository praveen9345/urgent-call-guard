package com.example.domain

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import com.example.model.RingerModeState

sealed interface RingerOperationResult {
    data class Success(
        val previousMode: RingerModeState,
        val appliedMode: RingerModeState
    ) : RingerOperationResult

    data class PermissionDenied(val reason: String) : RingerOperationResult

    data class Failed(val reason: String) : RingerOperationResult
}

interface RingerController {
    fun getCurrentRingerMode(): RingerModeState
    fun hasDndPolicyAccess(): Boolean
    fun setRingerModeNormal(): RingerOperationResult
    fun restoreRingerMode(targetMode: RingerModeState): RingerOperationResult
}

class AndroidRingerController(
    context: Context
) : RingerController {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    override fun getCurrentRingerMode(): RingerModeState {
        return runCatching {
            when (audioManager.ringerMode) {
                AudioManager.RINGER_MODE_SILENT -> RingerModeState.SILENT
                AudioManager.RINGER_MODE_VIBRATE -> RingerModeState.VIBRATE
                AudioManager.RINGER_MODE_NORMAL -> RingerModeState.NORMAL
                else -> RingerModeState.UNKNOWN
            }
        }.getOrDefault(RingerModeState.UNKNOWN)
    }

    override fun hasDndPolicyAccess(): Boolean {
        return runCatching { notificationManager.isNotificationPolicyAccessGranted }
            .getOrDefault(false)
    }

    override fun setRingerModeNormal(): RingerOperationResult {
        if (!hasDndPolicyAccess()) {
            return RingerOperationResult.PermissionDenied(
                "Notification Policy (DND) access is not granted."
            )
        }
        val previous = getCurrentRingerMode()
        return try {
            // Only perform the minimal ringerMode change; never overwrite full DND rules.
            audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
            val verified = getCurrentRingerMode()
            if (verified == RingerModeState.NORMAL) {
                RingerOperationResult.Success(
                    previousMode = previous,
                    appliedMode = RingerModeState.NORMAL
                )
            } else {
                RingerOperationResult.Failed(
                    "Device or manufacturer policy refused switching ringer to Normal (current: ${verified.displayName})."
                )
            }
        } catch (se: SecurityException) {
            RingerOperationResult.PermissionDenied(
                se.message ?: "SecurityException while switching ringer to Normal."
            )
        } catch (ex: Exception) {
            RingerOperationResult.Failed(
                ex.message ?: "Unexpected error while switching ringer to Normal."
            )
        }
    }

    override fun restoreRingerMode(targetMode: RingerModeState): RingerOperationResult {
        if (!hasDndPolicyAccess()) {
            return RingerOperationResult.PermissionDenied(
                "Notification Policy (DND) access was revoked before restoration."
            )
        }
        val targetAndroidMode = when (targetMode) {
            RingerModeState.SILENT -> AudioManager.RINGER_MODE_SILENT
            RingerModeState.VIBRATE -> AudioManager.RINGER_MODE_VIBRATE
            RingerModeState.NORMAL -> AudioManager.RINGER_MODE_NORMAL
            RingerModeState.UNKNOWN -> {
                return RingerOperationResult.Failed("Cannot restore unknown previous ringer mode.")
            }
        }
        val current = getCurrentRingerMode()
        return try {
            audioManager.ringerMode = targetAndroidMode
            val verified = getCurrentRingerMode()
            if (verified == targetMode) {
                RingerOperationResult.Success(
                    previousMode = current,
                    appliedMode = targetMode
                )
            } else {
                RingerOperationResult.Failed(
                    "Device or manufacturer policy refused restoring ${targetMode.displayName} (current: ${verified.displayName})."
                )
            }
        } catch (se: SecurityException) {
            RingerOperationResult.PermissionDenied(
                se.message ?: "SecurityException while restoring ${targetMode.displayName}."
            )
        } catch (ex: Exception) {
            RingerOperationResult.Failed(
                ex.message ?: "Unexpected error while restoring ${targetMode.displayName}."
            )
        }
    }
}
