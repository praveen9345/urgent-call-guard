package com.example.domain

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build

/**
 * Audible proof during Test Protection. The test used to only flip
 * ringer mode + volume and play NOTHING, so users heard silence and
 * concluded the app does not work (user 2026-12-29).
 */
interface TestSoundPlayer {
    /** Start loud test sound. Returns true if something is playing. */
    fun start(): Boolean
    /** Stop + release. Idempotent, safe to call repeatedly. */
    fun stop()
}

object NoOpTestSoundPlayer : TestSoundPlayer {
    override fun start(): Boolean = false
    override fun stop() = Unit
}

class AndroidTestSoundPlayer(context: Context) : TestSoundPlayer {
    private val appContext = context.applicationContext
    private var ringtone: Ringtone? = null
    private var toneGenerator: ToneGenerator? = null

    @Synchronized
    override fun start(): Boolean {
        stopLocked()
        // USAGE_ALARM: alarm volume was raised to >=80% by
        // setRingerModeNormal, and alarm stream is not silenced by
        // ringer mode. Ringtone sound, alarm loudness.
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val uris = listOf(
            RingtoneManager.TYPE_RINGTONE,
            RingtoneManager.TYPE_ALARM,
            RingtoneManager.TYPE_NOTIFICATION
        ).mapNotNull { runCatching { RingtoneManager.getDefaultUri(it) }.getOrNull() }
        for (uri in uris) {
            val rt = runCatching {
                RingtoneManager.getRingtone(appContext, uri)?.apply {
                    audioAttributes = attrs
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) isLooping = true
                    play()
                }
            }.getOrNull()
            if (rt != null && runCatching { rt.isPlaying }.getOrDefault(false)) {
                ringtone = rt
                return true
            }
            runCatching { rt?.stop() }
        }
        // Last resort: generated tone on alarm stream, max volume.
        return runCatching {
            val tg = ToneGenerator(AudioManager.STREAM_ALARM, ToneGenerator.MAX_VOLUME)
            val ok = tg.startTone(ToneGenerator.TONE_PROP_BEEP, TONE_FALLBACK_MILLIS)
            if (ok) toneGenerator = tg else tg.release()
            ok
        }.getOrDefault(false)
    }

    @Synchronized
    override fun stop() = stopLocked()

    private fun stopLocked() {
        runCatching { ringtone?.stop() }
        ringtone = null
        runCatching { toneGenerator?.stopTone() }
        runCatching { toneGenerator?.release() }
        toneGenerator = null
    }

    companion object {
        const val TONE_FALLBACK_MILLIS = 10_000
    }
}
