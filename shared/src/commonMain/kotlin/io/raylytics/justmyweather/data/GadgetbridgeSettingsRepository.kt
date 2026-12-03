package io.raylytics.justmyweather.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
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

    /**
     * Turning the switch on forgets which reading went out last, so the
     * first sync sends at once even if the station has not reported since:
     * the watch may have been reset or re-paired while the switch was off.
     */
    suspend fun setEnabled(value: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY] = value
            if (value) {
                prefs.remove(LAST_OBSERVED)
                prefs.remove(LAST_PLACE)
            }
        }
    }

    /**
     * When a payload last went to a Gadgetbridge build, or null if none ever
     * has. Kept because the hand-off is silent by nature: a broadcast has no
     * reply, so "is it working?" has no other answer on the phone. Stored,
     * not held in memory, because most sends happen in the background sync,
     * in a process that is gone by the time anyone looks.
     */
    val lastSent: Flow<Instant?> = dataStore.data.map { prefs -> prefs[LAST_SENT]?.let(Instant::fromEpochSeconds) }

    /**
     * Which reading last went out, or null if none is known. The hand-off
     * sends only a reading the watch does not have yet, and most sends
     * happen in a background process that is gone by the next one, so this
     * is stored rather than held in memory.
     */
    suspend fun lastReading(): SentReading? {
        val prefs = dataStore.data.first()
        val observed = prefs[LAST_OBSERVED] ?: return null
        val place = prefs[LAST_PLACE] ?: return null
        return SentReading(Instant.fromEpochSeconds(observed), place)
    }

    /** One write for the time and the reading, so they never disagree. */
    suspend fun recordSent(
        at: Instant,
        reading: SentReading? = null,
    ) {
        dataStore.edit { prefs ->
            prefs[LAST_SENT] = at.epochSeconds
            if (reading == null) {
                prefs.remove(LAST_OBSERVED)
                prefs.remove(LAST_PLACE)
            } else {
                prefs[LAST_OBSERVED] = reading.observedAt.epochSeconds
                prefs[LAST_PLACE] = reading.place
            }
        }
    }

    private companion object {
        val KEY = booleanPreferencesKey("gadgetbridge_enabled")
        val LAST_SENT = longPreferencesKey("gadgetbridge_last_sent")
        val LAST_OBSERVED = longPreferencesKey("gadgetbridge_last_observed")
        val LAST_PLACE = stringPreferencesKey("gadgetbridge_last_place")
    }
}

/**
 * A reading as the watch knows it: the station's observation time and the
 * place it was for. Two places can share a station, and stations often
 * report on the same minute, so the time alone does not identify one
 * (roborev 7929). Kept to the second, as stored.
 */
data class SentReading(
    val observedAt: Instant,
    val place: String,
) {
    companion object {
        /** Null for a reading with no observation time: it cannot be told
         * from the next one, so it is always sent. */
        fun of(snapshot: WeatherSnapshot): SentReading? =
            snapshot.observedAt?.let { SentReading(Instant.fromEpochSeconds(it.epochSeconds), snapshot.locationLabel) }
    }
}
