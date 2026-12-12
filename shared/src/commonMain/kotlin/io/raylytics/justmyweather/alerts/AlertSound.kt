package io.raylytics.justmyweather.alerts

/**
 * The sound a personal alert makes, chosen per rule (the "Sound" line on its
 * row). Each platform plays it its own way: a notification channel per sound
 * on Android (app/…/alerts/AlertNotifier.kt), a sound on each notification on
 * iOS (iosApp/…/Platform/Notifier.swift).
 *
 * Quiet hours outrank the choice: during them every rule posts without a
 * sound, whatever it is set to. Safety alerts are not rules and keep their own
 * sound.
 *
 * [key] is what the rule stores: never rename or reuse one. A sound added
 * later is a new entry with a new key and, if it is a file, a new [file]; no
 * stored rule needs to change. Android also shows a bundled sound's key in
 * system settings, in its channel's name ("Personal alerts (chime)"), so keep
 * it one plain lowercase word.
 */
enum class AlertSound(
    val key: String,
    /** The bundled sound file, for a sound the app ships. Android keeps it in
     * res/raw under the same name, iOS in the app bundle (one file: the iOS
     * project points at Android's copy). Null for the phone's own sound and
     * for silence. */
    val file: String? = null,
) {
    /** The phone's notification sound. On Android it is the sound the user
     * set for the Personal alerts channel (the "Alert sound" row), so their
     * system choice keeps working. What every rule made before sounds
     * existed has, and what a new rule starts with. */
    SYSTEM_DEFAULT("default"),

    /** The notification arrives without a sound. */
    SILENT("silent"),

    /** A short two-note chime made for this app, so it is ours to ship:
     * scripts/sounds/make-chime.py synthesizes it, and it is CC0. */
    CHIME("chime", file = "alert_chime.wav"),
    ;

    /** True for a sound the app ships, which a preview can play. */
    val isBundled: Boolean
        get() = file != null

    companion object {
        fun byKey(key: String): AlertSound? = entries.firstOrNull { it.key == key }
    }
}
