package io.raylytics.justmyweather.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.raylytics.justmyweather.profiles.CustomizeProfile
import io.raylytics.justmyweather.profiles.CustomizeProfiles
import io.raylytics.justmyweather.profiles.ProfilesCodec
import io.raylytics.justmyweather.profiles.RenameResult
import io.raylytics.justmyweather.profiles.SaveResult
import io.raylytics.justmyweather.view.ThemeConfig
import io.raylytics.justmyweather.view.ThemeConfigCodec
import io.raylytics.justmyweather.view.ViewConfig
import io.raylytics.justmyweather.view.ViewConfigCodec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

/** The profile list, and which profiles hold what is showing now: every
 * one that does, since two can hold the same setup. Empty means none does,
 * so switching away would lose it. */
data class ProfilesState(
    val profiles: List<CustomizeProfile> = emptyList(),
    val showingIds: Set<String> = emptySet(),
) {
    /** Whether what is showing now is saved in some profile. */
    val showingIsSaved: Boolean get() = showingIds.isNotEmpty()
}

/**
 * Saved Customize profiles (just-my-weather-juj.1), one value under
 * "customize_profiles". Absent means none saved, which is every install
 * until someone saves one: nothing is migrated.
 *
 * Every change is one DataStore edit, reading the list and the live setup
 * as they are on disk at that instant. Using a profile writes the live
 * view_config and theme_config together, so the glance never draws one
 * profile's modules in another's look.
 *
 * A change rewrites only what it is about (ProfilesCodec.update): the
 * profile named, and, when a save or a use writes the live keys, every
 * profile holding that setup ([holding]). The others stay as stored, an
 * entry this build cannot read included: it is not shown, and it is not
 * erased by the next save either.
 */
class ProfilesRepository(
    private val dataStore: DataStore<Preferences>,
    private val newId: () -> String = { Uuid.random().toString() },
) {
    val state: Flow<ProfilesState> =
        dataStore.data.map { prefs ->
            val profiles = ProfilesCodec.decode(prefs[KEY])
            val view = ViewConfigCodec.decode(prefs[ViewConfigRepository.KEY])
            val theme = ThemeConfigCodec.decode(prefs[ThemeConfigRepository.KEY])
            ProfilesState(profiles, holding(profiles, view, theme))
        }

    /**
     * Save the setup showing now as [name] (CustomizeProfiles.saveAs).
     *
     * The live keys are written back in the same edit, as this build reads
     * them, and so is every saved copy of that setup, this one and any under
     * another name: the live setup and its copies are the same bytes and age
     * alike. Without that they drift apart on a later update while nobody
     * changes anything: an install that never customized has no live keys,
     * and an absent key reads as each build's own default, where the copy
     * gains a newer module at the end; a live layout from an older build
     * gains its missing modules in another order than the copy does. The
     * profile would then stop reading "Showing now", and switching would ask
     * about a setup that is saved.
     */
    suspend fun saveCurrentAs(name: String): SaveResult {
        var result = SaveResult.BLANK_NAME
        dataStore.edit { prefs ->
            val view = ViewConfigCodec.decode(prefs[ViewConfigRepository.KEY])
            val theme = ThemeConfigCodec.decode(prefs[ThemeConfigRepository.KEY])
            val (next, outcome) = CustomizeProfiles.saveAs(ProfilesCodec.decode(prefs[KEY]), name, view, theme, newId)
            result = outcome
            if (outcome == SaveResult.SAVED || outcome == SaveResult.REPLACED) {
                ProfilesCodec.update(prefs[KEY], next, fresh = holding(next, view, theme))?.let { prefs[KEY] = it }
                prefs[ViewConfigRepository.KEY] = ViewConfigCodec.encode(view)
                prefs[ThemeConfigRepository.KEY] = ThemeConfigCodec.encode(theme)
            }
        }
        return result
    }

    /**
     * Make profile [id] the setup showing now. False if it is gone.
     *
     * Its stored copy is written again in the same edit, as this build
     * encodes it, and so is any other profile's copy of the same setup, for
     * the reason [saveCurrentAs] gives: a copy left as an older build stored
     * it and a live setup written by this one would be two encodings of one
     * setup, free to drift apart on a later update.
     */
    suspend fun use(id: String): Boolean {
        var found = false
        dataStore.edit { prefs ->
            val profiles = ProfilesCodec.decode(prefs[KEY])
            val profile = profiles.firstOrNull { it.id == id } ?: return@edit
            val fresh = holding(profiles, profile.view, profile.theme)
            ProfilesCodec.update(prefs[KEY], profiles, fresh = fresh)?.let { prefs[KEY] = it }
            prefs[ViewConfigRepository.KEY] = ViewConfigCodec.encode(profile.view)
            prefs[ThemeConfigRepository.KEY] = ThemeConfigCodec.encode(profile.theme)
            found = true
        }
        return found
    }

    suspend fun rename(
        id: String,
        name: String,
    ): RenameResult {
        var result = RenameResult.NOT_FOUND
        dataStore.edit { prefs ->
            val (next, outcome) = CustomizeProfiles.rename(ProfilesCodec.decode(prefs[KEY]), id, name)
            result = outcome
            if (outcome == RenameResult.RENAMED) ProfilesCodec.update(prefs[KEY], next)?.let { prefs[KEY] = it }
        }
        return result
    }

    /** Remove profile [id]. The setup showing now is left as it is. */
    suspend fun delete(id: String) {
        dataStore.edit { prefs ->
            val profiles = ProfilesCodec.decode(prefs[KEY])
            if (profiles.none { it.id == id }) return@edit
            val rest = ProfilesCodec.update(prefs[KEY], profiles.filterNot { it.id == id })
            // Nothing left to store leaves the key absent, as on a fresh
            // install. An entry this build cannot read is something left.
            if (rest == null) prefs.remove(KEY) else prefs[KEY] = rest
        }
    }

    /** The ids of the profiles holding [view] and [theme]: more than one
     * when the same setup is saved under two names. */
    private fun holding(
        profiles: List<CustomizeProfile>,
        view: ViewConfig,
        theme: ThemeConfig,
    ): Set<String> = CustomizeProfiles.showing(profiles, view, theme).mapTo(mutableSetOf()) { it.id }

    internal companion object {
        val KEY = stringPreferencesKey("customize_profiles")
    }
}
