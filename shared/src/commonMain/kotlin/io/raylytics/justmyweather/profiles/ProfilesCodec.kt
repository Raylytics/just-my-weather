package io.raylytics.justmyweather.profiles

import io.raylytics.justmyweather.view.ThemeConfigCodec
import io.raylytics.justmyweather.view.ViewConfigCodec
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement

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
 * no profiles; one entry without an id, a name or a readable view is not
 * shown and the rest are; a missing theme is the default look. A view is
 * unreadable where the live codec would fall back to the default layout
 * ([ViewConfigCodec.decodeOrNull]): shown, that default would pass for the
 * layout the user saved under the name, and the next save would make it so.
 *
 * Not shown is not erased. A change is written with [update], which edits
 * the stored value and leaves alone whatever the change is not about: an
 * entry this build cannot read stays where it was, for a build that can,
 * and so does every other profile, as whichever build wrote it.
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

    /** A whole list, written from nothing. A change to a stored list goes
     * through [update]. */
    fun encode(profiles: List<CustomizeProfile>): String = json.encodeToString(profiles.map(::entryOf))

    fun decode(raw: String?): List<CustomizeProfile> =
        entries(raw)
            .mapNotNull(::read)
            .distinctBy { it.id }
            .take(CustomizeProfiles.MAX)

    /**
     * The stored value once the profiles read from [raw] have become [next]:
     * what the repository writes after a save, a use, a rename or a delete.
     * Null when nothing is left to store.
     *
     * Only what changed is rewritten. A profile in [next] keeps its stored
     * entry, with its name, layout and look replaced where they differ from
     * what the entry reads as; one that is new is added at the end; one
     * that is gone is removed, along with any other entry carrying its id.
     * Everything else stays as stored: the entries this build cannot read,
     * the ones it does not show (a repeated id, more than
     * [CustomizeProfiles.MAX]) and any field of an entry it does not know.
     *
     * A profile named in [fresh] has its layout and look written as this
     * build encodes them even when they read the same. That is for each one
     * holding the setup written to the live keys in the same edit, so they
     * are all the same JSON and age alike (ProfilesRepository.saveCurrentAs
     * says what goes wrong otherwise).
     */
    fun update(
        raw: String?,
        next: List<CustomizeProfile>,
        fresh: Set<String> = emptySet(),
    ): String? {
        val shown = decode(raw).mapTo(mutableSetOf()) { it.id }
        val wanted = next.associateBy { it.id }
        val gone = shown - wanted.keys
        val written = mutableSetOf<String>()
        val out = mutableListOf<JsonElement>()
        for (entry in entries(raw)) {
            if (idOf(entry) in gone) continue
            val fields = entry as? JsonObject
            val was = fields?.let(::read)
            val now = was?.let { wanted[it.id] }
            if (fields == null || was == null || now == null || !written.add(now.id)) {
                // Not one decode shows (unreadable, a repeat of an id, past
                // the most a list holds): as stored.
                out += entry
            } else {
                out += merged(fields, was, now, now.id in fresh)
            }
        }
        next.filterNot { it.id in written }.forEach { out += json.encodeToJsonElement(entryOf(it)) }
        return if (out.isEmpty()) null else JsonArray(out).toString()
    }

    private fun entryOf(profile: CustomizeProfile) =
        StoredProfile(id = profile.id, name = profile.name, view = viewOf(profile), theme = themeOf(profile))

    private fun viewOf(profile: CustomizeProfile) = json.parseToJsonElement(ViewConfigCodec.encode(profile.view))

    private fun themeOf(profile: CustomizeProfile) = json.parseToJsonElement(ThemeConfigCodec.encode(profile.theme))

    /** The entries of the stored list, readable or not; none when the value
     * as a whole is not a list. */
    private fun entries(raw: String?): List<JsonElement> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<JsonElement>>(raw) }.getOrNull().orEmpty()
    }

    /** One entry as a profile, or null when this build cannot show it. */
    private fun read(entry: JsonElement): CustomizeProfile? {
        val fields = runCatching { json.decodeFromJsonElement<StoredProfile>(entry) }.getOrNull() ?: return null
        val view = (fields.view as? JsonObject)?.let { ViewConfigCodec.decodeOrNull(it.toString()) }
        if (fields.id.isBlank() || fields.name.isBlank() || view == null) return null
        return CustomizeProfile(
            id = fields.id,
            name = fields.name,
            view = view,
            theme = ThemeConfigCodec.decode(fields.theme?.toString()),
        )
    }

    /** An entry's id when it has one, readable entry or not. */
    private fun idOf(entry: JsonElement): String? =
        ((entry as? JsonObject)?.get("id") as? JsonPrimitive)?.takeIf { it.isString }?.content

    /** [entry], which reads as [was], changed into [now]: a field is
     * replaced only when it differs (or [fresh] asks), and keeps its place. */
    private fun merged(
        entry: JsonObject,
        was: CustomizeProfile,
        now: CustomizeProfile,
        fresh: Boolean,
    ): JsonObject {
        val changes = mutableMapOf<String, JsonElement>()
        if (was.name != now.name) changes["name"] = JsonPrimitive(now.name)
        if (fresh || was.view != now.view) changes["view"] = viewOf(now)
        if (fresh || was.theme != now.theme) changes["theme"] = themeOf(now)
        return JsonObject(entry + changes)
    }
}
