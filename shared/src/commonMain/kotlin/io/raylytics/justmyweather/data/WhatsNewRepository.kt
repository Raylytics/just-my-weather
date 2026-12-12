package io.raylytics.justmyweather.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.raylytics.justmyweather.whatsnew.AppVersion
import io.raylytics.justmyweather.whatsnew.ReleaseNote
import io.raylytics.justmyweather.whatsnew.ReleaseNotes
import io.raylytics.justmyweather.whatsnew.WhatsNew
import kotlinx.coroutines.flow.first

/**
 * Which release's "What's new" the user has seen. The decision itself is
 * [WhatsNew.decide]; this reads what it needs from the settings file and
 * writes the answer back.
 */
class WhatsNewRepository(
    private val dataStore: DataStore<Preferences>,
) {
    /**
     * The notes to show for [current] (the host's version label), newest
     * first, or none. Called once at launch. A fresh install is recorded
     * here, before any of this launch's own writes can make it look like an
     * update — see [EarlierAppData].
     */
    suspend fun pending(current: String): List<ReleaseNote> {
        val prefs = dataStore.data.first()
        val decision =
            WhatsNew.decide(
                current = current,
                lastSeen = prefs[SEEN],
                hadEarlierData = EarlierAppData.present(prefs),
                withNotes = ReleaseNotes.versions,
            )
        if (decision.recordNow) markSeen(current)
        return ReleaseNotes.of(decision.show)
    }

    /** The sheet was dismissed: don't show these notes again. */
    suspend fun markSeen(current: String) {
        val version = AppVersion.parse(current) ?: return
        dataStore.edit { it[SEEN] = version.toString() }
    }

    private companion object {
        val SEEN = stringPreferencesKey("whats_new_seen")
    }
}
