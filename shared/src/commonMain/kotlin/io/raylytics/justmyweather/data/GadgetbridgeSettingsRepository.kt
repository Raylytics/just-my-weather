package io.raylytics.justmyweather.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.time.Instant

/**
 * Whether to hand each fresh reading to Gadgetbridge, which relays it to a
 * paired watch.
 *
 * Off by default, and deliberately so: this sends data to another app on the
 * phone, which a weather app has no business doing until asked. Most installs
 * have no watch, and for them the setting never turns on and no broadcast is
 * ever built.
 */
class GadgetbridgeSettingsRepository(
    private val dataStore: DataStore<Preferences>,
) {
    val enabled: Flow<Boolean> = dataStore.data.map { prefs -> prefs[KEY] ?: false }

    suspend fun setEnabled(value: Boolean) {
        dataStore.edit { prefs -> prefs[KEY] = value }
    }

    /**
     * When a payload last went to a Gadgetbridge build, or null if none ever
     * has. Kept because the hand-off is silent by nature: a broadcast has no
     * reply, so "is it working?" has no other answer on the phone. Stored,
     * not held in memory, because most sends happen in the background sync,
     * in a process that is gone by the time anyone looks.
     */
    val lastSent: Flow<Instant?> = dataStore.data.map { prefs -> prefs[LAST_SENT]?.let(Instant::fromEpochSeconds) }

    suspend fun recordSent(at: Instant) {
        dataStore.edit { prefs -> prefs[LAST_SENT] = at.epochSeconds }
    }

    private companion object {
        val KEY = booleanPreferencesKey("gadgetbridge_enabled")
        val LAST_SENT = longPreferencesKey("gadgetbridge_last_sent")
    }
}
