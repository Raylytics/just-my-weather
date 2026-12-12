package io.raylytics.justmyweather.alerts

import android.content.Context
import android.media.Ringtone
import android.media.RingtoneManager

/**
 * Plays a bundled alert sound once, for the Play button in a rule's sound
 * picker, at notification volume as the alert itself would (so a silenced
 * phone plays nothing, as it would for the alert). The phone's sound and
 * silence have nothing to preview; the picker offers Play only for a sound
 * the app ships. iOS does the same with AVAudioPlayer
 * (shared/src/iosMain/…/alerts/IosAlertSoundPreview.kt).
 */
class AlertSoundPreview(
    private val context: Context,
) {
    // The preview that may still be playing, kept so the next tap can stop
    // it: taps in a row restart the sound instead of layering it over
    // itself, and each stop frees that player.
    private var playing: Ringtone? = null

    fun play(sound: AlertSound) {
        val uri = AlertNotifier.soundUri(context, sound) ?: return
        playing?.stop()
        playing =
            RingtoneManager.getRingtone(context, uri)?.apply {
                audioAttributes = AlertNotifier.notificationAudio
                play()
            }
    }
}
