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
import io.raylytics.justmyweather.view.ThemeConfigCodec
import io.raylytics.justmyweather.view.ViewConfigCodec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

/** The profile list, and which one holds what is showing now (null: none
 * does, so switching away would lose it). */
data class ProfilesState(
    val profiles: List<CustomizeProfile> = emptyList(),
    val showingId: String? = null,
)

/**
 * Saved Customize profiles (just-my-weather-juj.1), one value under
 * "customize_profiles". Absent means none saved, which is every install
 * until someone saves one: nothing is migrated.
 *
 * Every change is one DataStore edit, reading the list and the live setup
 * as they are on disk at that instant. Using a profile writes the live
 * view_config and theme_config together, so the glance never draws one
 * profile's modules in another's look.
 */
class ProfilesRepository(
    private val dataStore: DataStore<Preferences>,
    private val newId: () -> String = { Uuid.random().toString() },
) {
    val state: Flow<ProfilesState> =
        dataStore.data.map { prefs ->
            val profiles = ProfilesCodec.decode(prefs[KEY])
            val showing =
                CustomizeProfiles.showing(
                    profiles,
                    ViewConfigCodec.decode(prefs[ViewConfigRepository.KEY]),
                    ThemeConfigCodec.decode(prefs[ThemeConfigRepository.KEY]),
                )
            ProfilesState(profiles, showing?.id)
        }

    /** Save the setup showing now as [name] (CustomizeProfiles.saveAs). */
    suspend fun saveCurrentAs(name: String): SaveResult {
        var result = SaveResult.BLANK_NAME
        dataStore.edit { prefs ->
            val (next, outcome) =
                CustomizeProfiles.saveAs(
                    ProfilesCodec.decode(prefs[KEY]),
                    name,
                    ViewConfigCodec.decode(prefs[ViewConfigRepository.KEY]),
                    ThemeConfigCodec.decode(prefs[ThemeConfigRepository.KEY]),
                    newId,
                )
            result = outcome
            if (outcome == SaveResult.SAVED || outcome == SaveResult.REPLACED) prefs[KEY] = ProfilesCodec.encode(next)
        }
        return result
    }

    /** Make profile [id] the setup showing now. False if it is gone. */
    suspend fun use(id: String): Boolean {
        var found = false
        dataStore.edit { prefs ->
            val profile = ProfilesCodec.decode(prefs[KEY]).firstOrNull { it.id == id } ?: return@edit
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
            if (outcome == RenameResult.RENAMED) prefs[KEY] = ProfilesCodec.encode(next)
        }
        return result
    }

    /** Remove profile [id]. The setup showing now is left as it is. */
    suspend fun delete(id: String) {
        dataStore.edit { prefs ->
            val profiles = ProfilesCodec.decode(prefs[KEY])
            if (profiles.none { it.id == id }) return@edit
            val rest = profiles.filterNot { it.id == id }
            // The last one gone leaves the key absent, as on a fresh install.
            if (rest.isEmpty()) prefs.remove(KEY) else prefs[KEY] = ProfilesCodec.encode(rest)
        }
    }

    internal companion object {
        val KEY = stringPreferencesKey("customize_profiles")
    }
}
