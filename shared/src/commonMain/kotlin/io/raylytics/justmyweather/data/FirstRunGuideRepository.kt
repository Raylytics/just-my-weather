package io.raylytics.justmyweather.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import io.raylytics.justmyweather.firstrun.FirstRunGuide
import kotlinx.coroutines.flow.first

/**
 * Whether the once-only first-run guide still needs showing. The decision
 * itself is [FirstRunGuide.decide]; this reads what it needs from the
 * settings file and writes the answer back.
 *
 * Modelled on [GadgetbridgeSettingsRepository]: one boolean key in the same
 * DataStore. The key is only ever added, never renamed or repurposed (the
 * settings-survival gate, CLAUDE.md), and defaults to "not seen" so an older
 * file that never had it reads cleanly.
 */
class FirstRunGuideRepository(
    private val dataStore: DataStore<Preferences>,
) {
    /**
     * Whether to show the guide this launch. Called once at launch, before
     * any of this launch's own writes can make a fresh install look like an
     * update ([EarlierAppData]). Records the answer right away on an update,
     * so an existing user never sees it; a fresh install records on dismissal
     * ([markSeen]) so it survives a relaunch that has not dismissed it.
     */
    suspend fun pending(): Boolean {
        val prefs = dataStore.data.first()
        val decision =
            FirstRunGuide.decide(
                guideSeen = prefs[SEEN] ?: false,
                hadEarlierData = EarlierAppData.present(prefs),
            )
        if (decision.recordNow) markSeen()
        return decision.show
    }

    /** The guide was dismissed (any way out of it): don't show it again. */
    suspend fun markSeen() {
        dataStore.edit { it[SEEN] = true }
    }

    private companion object {
        val SEEN = booleanPreferencesKey("first_run_guide_seen")
    }
}
