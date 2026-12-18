package com.example.ui.theme

import android.media.AudioManager
import android.media.ToneGenerator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Lightweight acoustic feedback linked to visual messaging/call events.
 * Respects the user's top-bar mute toggle and system ringer mode.
 */
object NexoraSoundEffects {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    var isMuted: Boolean = false

    fun playSend() = playTone(ToneGenerator.TONE_PROP_ACK, 70)
    fun playReceive() = playTone(ToneGenerator.TONE_PROP_BEEP2, 85)
    fun playCallRing() = playTone(ToneGenerator.TONE_SUP_RINGTONE, 250)
    fun playError() = playTone(ToneGenerator.TONE_PROP_NACK, 90)

    private fun playTone(tone: Int, durationMs: Int) {
        if (isMuted) return
        scope.launch {
            runCatching {
                val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 35)
                tg.startTone(tone, durationMs)
                Thread.sleep(durationMs.toLong() + 30L)
                tg.release()
            }
        }
    }
}
