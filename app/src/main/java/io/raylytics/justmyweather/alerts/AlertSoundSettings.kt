package io.raylytics.justmyweather.alerts

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.annotation.RequiresApi

/**
 * Opens Android's own page for the "Personal alerts" notification channel,
 * for the "Alert sound" row on the Alerts screen.
 *
 * The sound belongs to the channel, and from Android 8 the channel belongs to
 * the user: an app sets a sound when it creates the channel and cannot change
 * it afterwards. So the app sends the user to the system's page, where every
 * tone on the phone is on offer, instead of keeping a picker of its own that
 * the system would ignore.
 *
 * The link goes to the channel itself, not the app's notification page,
 * because some phones (Samsung's One UI) hide the list of channels there
 * unless a setting is switched on, which leaves no way to find the sound by
 * hand. The app's page is the fallback for a phone that won't open a channel
 * directly.
 *
 * Channels exist from API 26; below that there is nothing to open, and the
 * host does not offer the row.
 */
@RequiresApi(Build.VERSION_CODES.O)
fun Context.openAlertSoundSettings() {
    val channel =
        Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, AlertNotifier.CHANNEL_ID)
    val app =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
    for (intent in listOf(channel, app)) {
        try {
            startActivity(intent)
            return
        } catch (_: ActivityNotFoundException) {
            // Try the next one.
        }
    }
}
