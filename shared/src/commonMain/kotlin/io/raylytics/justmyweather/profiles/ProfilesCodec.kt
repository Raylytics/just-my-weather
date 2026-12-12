package io.raylytics.justmyweather.profiles

import io.raylytics.justmyweather.view.ThemeConfigCodec
import io.raylytics.justmyweather.view.ViewConfigCodec
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

/**
 * Pure JSON (de)serialisation for the saved profiles, one value under the
 * key "customize_profiles":
 *
 *     [{"id":"…","name":"Winter","view":{…},"theme":{…}}, …]
 *
 * "view" and "theme" are exactly what [ViewConfigCodec] and
 * [ThemeConfigCodec] write for the live settings, nested as objects rather
 * than as strings, so a profile ages the way the live layout does: a module
 * added to the catalog later arrives in it hidden, and a module removed is
 * dropped, by the same codec.
 *
 * Never throws, and damage stays local: a whole value that won't parse is
 * no profiles; one entry without an id, a name or a view is dropped and the
 * rest kept; a missing theme is the default look.
 */
object ProfilesCodec {
    @Serializable
    private data class StoredProfile(
        val id: String = "",
        val name: String = "",
        val view: JsonElement? = null,
        val theme: JsonElement? = null,
    )

    private val json = Json { ignoreUnknownKeys = true }

    fun encode(profiles: List<CustomizeProfile>): String =
        json.encodeToString(
            profiles.map {
                StoredProfile(
                    id = it.id,
                    name = it.name,
                    view = json.parseToJsonElement(ViewConfigCodec.encode(it.view)),
                    theme = json.parseToJsonElement(ThemeConfigCodec.encode(it.theme)),
                )
            },
        )

    fun decode(raw: String?): List<CustomizeProfile> {
        if (raw.isNullOrBlank()) return emptyList()
        val entries = runCatching { json.decodeFromString<List<JsonElement>>(raw) }.getOrNull() ?: return emptyList()
        return entries
            .mapNotNull { entry ->
                val stored = runCatching { json.decodeFromJsonElement<StoredProfile>(entry) }.getOrNull()
                val view = stored?.view as? JsonObject
                if (stored == null || stored.id.isBlank() || stored.name.isBlank() || view == null) {
                    return@mapNotNull null
                }
                CustomizeProfile(
                    id = stored.id,
                    name = stored.name,
                    view = ViewConfigCodec.decode(view.toString()),
                    theme = ThemeConfigCodec.decode(stored.theme?.toString()),
                )
            }.distinctBy { it.id }
            .take(CustomizeProfiles.MAX)
    }
}
