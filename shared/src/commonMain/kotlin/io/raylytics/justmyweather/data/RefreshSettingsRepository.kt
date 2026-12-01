package io.raylytics.justmyweather.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * How often the app fetches the weather again by itself, in minutes: the
 * user's "Update every" choice in App Settings.
 *
 * One number for everything that refetches unasked. While the app is in
 * front, the glance fetches again once its last fetch is this old
 * (HomeViewModel.tick). On Android, with the Gadgetbridge hand-off on, the
 * background sync that keeps a watch current runs this often.
 *
 * Not covered, each for its own reason: the home screen widgets refresh on
 * their own quarter hour, and the alert check has its own "Check every" on
 * the Alerts screen, because how soon to hear about a threshold is a
 * different question from how fresh the glance should be.
 */
object RefreshInterval {
    /**
     * A quarter hour is WorkManager's floor for periodic work, so nothing
     * shorter can be promised in the background. An hour is the ceiling
     * because a Bangle.js discards weather it has held for two: an hourly
     * sync still leaves room for one run deferred by Doze.
     */
    val CHOICES = listOf(15, 30, 60)

    /** NWS stations report about hourly; half an hour catches each report
     * within thirty minutes for half the requests of a quarter hour. */
    const val DEFAULT = 30

    /** A stored value this build does not offer reads as the default, so a
     * choice a later build adds, or a damaged file, cannot stop the app. */
    fun clamp(minutes: Int?): Int = minutes?.takeIf { it in CHOICES } ?: DEFAULT

    /** "15m", "1h": the chip's label, the same wording as the alert cadence. */
    fun label(minutes: Int): String = if (minutes < 60) "${minutes}m" else "${minutes / 60}h"
}

class RefreshSettingsRepository(
    private val dataStore: DataStore<Preferences>,
) {
    val minutes: Flow<Int> = dataStore.data.map { prefs -> RefreshInterval.clamp(prefs[KEY]) }

    suspend fun setMinutes(value: Int) {
        dataStore.edit { prefs -> prefs[KEY] = RefreshInterval.clamp(value) }
    }

    private companion object {
        val KEY = intPreferencesKey("refresh_minutes")
    }
}
