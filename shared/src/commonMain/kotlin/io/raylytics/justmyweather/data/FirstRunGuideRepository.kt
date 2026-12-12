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
 * Modelled on [GadgetbridgeSettingsRepository]: boolean keys in the same
 * DataStore. The keys are only ever added, never renamed or repurposed (the
 * settings-survival gate, CLAUDE.md), and default to false so an older file
 * that never had them reads cleanly.
 */
class FirstRunGuideRepository(
    private val dataStore: DataStore<Preferences>,
) {
    /**
     * Whether to show the guide this launch. Called once per composition of
     * the app root (a launch, or an Activity recreated by a rotation or a
     * dark-mode switch). The first call on a fresh install reads the file
     * before that launch's own writes ([EarlierAppData]) and records the
     * verdict (pending), so later calls keep showing it until [markSeen] even
     * after the first fetch's caches land. On an update it records the guide
     * as seen right away, so an existing user never sees it.
     */
    suspend fun pending(): Boolean {
        val prefs = dataStore.data.first()
        val decision =
            FirstRunGuide.decide(
                guideSeen = prefs[SEEN] ?: false,
                guidePending = prefs[PENDING] ?: false,
                hadEarlierData = EarlierAppData.present(prefs),
            )
        if (decision.markSeen) markSeen()
        if (decision.markPending) dataStore.edit { it[PENDING] = true }
        return decision.show
    }

    /** The guide was dismissed (any way out of it): don't show it again. */
    suspend fun markSeen() {
        dataStore.edit {
            it[SEEN] = true
            it.remove(PENDING)
        }
    }

    private companion object {
        val SEEN = booleanPreferencesKey("first_run_guide_seen")

        /** Judged a fresh install and shown, not dismissed yet. */
        val PENDING = booleanPreferencesKey("first_run_guide_pending")
    }
}
