package io.raylytics.justmyweather.alerts

import kotlinx.cinterop.ExperimentalForeignApi
import platform.AVFAudio.AVAudioPlayer
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryAmbient
import platform.Foundation.NSBundle

/**
 * Plays a bundled alert sound once, for the Play button in a rule's sound
 * picker: the iOS twin of Android's AlertSoundPreview
 * (app/…/alerts/AlertSoundPreview.kt). The file is the one the notification
 * itself names, from the app bundle (iosApp/project.yml bundles Android's
 * res/raw copy).
 */
class IosAlertSoundPreview {
    // Held while it plays: a player nothing references is freed, and stops.
    // It is also how the next tap stops this one, so taps in a row restart
    // the sound instead of layering it over itself.
    private var player: AVAudioPlayer? = null

    @OptIn(ExperimentalForeignApi::class)
    fun play(sound: AlertSound) {
        val file = sound.file ?: return
        val url =
            NSBundle.mainBundle.URLForResource(
                file.substringBeforeLast('.'),
                withExtension = file.substringAfterLast('.'),
            ) ?: return
        // Ambient, not the default category: the default silences whatever
        // the user is listening to the moment anything plays, and a preview
        // must not stop their music. Ambient mixes with it and stays quiet
        // with the ring switch off, as the notification's own sound does.
        AVAudioSession.sharedInstance().setCategory(AVAudioSessionCategoryAmbient, error = null)
        player?.stop()
        player = AVAudioPlayer(contentsOfURL = url, error = null).apply { play() }
    }
}
