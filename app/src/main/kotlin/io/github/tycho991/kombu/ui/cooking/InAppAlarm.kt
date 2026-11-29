package io.github.tycho991.kombu.ui.cooking

import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager

/**
 * Rings for an ended timer while cooking mode is open and Kombu may not show notifications (spec "Notification
 * permission for timers", design D5).
 */
interface InAppAlarm {
    /** Starts ringing; nothing happens if it already rings. */
    fun start()

    /** Stops ringing. */
    fun stop()
}

/** Plays the default alarm tone at alarm volume. */
class RingtoneAlarm(private val context: Context) : InAppAlarm {
    private var ringtone: Ringtone? = null

    override fun start() {
        if (ringtone?.isPlaying == true) return
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        ringtone = RingtoneManager.getRingtone(context, uri)?.apply {
            audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            isLooping = true
            play()
        }
    }

    override fun stop() {
        ringtone?.stop()
        ringtone = null
    }
}
