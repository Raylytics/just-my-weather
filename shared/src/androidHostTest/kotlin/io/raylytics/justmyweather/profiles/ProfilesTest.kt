package io.raylytics.justmyweather.profiles

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import io.raylytics.justmyweather.data.ProfilesRepository
import io.raylytics.justmyweather.data.ProfilesState
import io.raylytics.justmyweather.data.ThemeConfigRepository
import io.raylytics.justmyweather.data.ViewConfigRepository
import io.raylytics.justmyweather.view.AccentChoice
import io.raylytics.justmyweather.view.Density
import io.raylytics.justmyweather.view.ModuleKey
import io.raylytics.justmyweather.view.ThemeConfig
import io.raylytics.justmyweather.view.ThemeConfigCodec
import io.raylytics.justmyweather.view.ThemeMood
import io.raylytics.justmyweather.view.ViewConfig
import io.raylytics.justmyweather.view.ViewConfigCodec
import io.raylytics.justmyweather.view.WeatherField
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okio.Path.Companion.toOkioPath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * Saved Customize profiles: the list's rules (pure), the stored value's
 * codec, and the repository on a real store, where using a profile has to
 * land on the live keys the glance reads.
 */
class ProfilesTest {
    @TempDir
    lateinit var dir: File

    private val calm = ViewConfig.DEFAULT
    private val sunny = ViewConfig.DEFAULT.toggle(ModuleKey.Sun)
    private val dark = ThemeConfig(mood = ThemeMood.DARK, accent = AccentChoice.SKY)

    private var ids = 0

    private fun nextId() = "p${++ids}"

    private fun profile(
        id: String,
        name: String,
        view: ViewConfig = calm,
        theme: ThemeConfig = ThemeConfig.DEFAULT,
    ) = CustomizeProfile(id, name, view, theme)

    // ── The rules ────────────────────────────────────────────────────────

    @Test
    fun `save adds a profile with a trimmed name`() {
        val (list, result) = CustomizeProfiles.saveAs(emptyList(), "  Winter  ", sunny, dark, ::nextId)
        assertEquals(SaveResult.SAVED, result)
        assertEquals(listOf(profile("p1", "Winter", sunny, dark)), list)
    }

    @Test
    fun `saving under a name in use replaces that profile in place`() {
        val before = listOf(profile("a", "Home"), profile("b", "Travel"))
        val (list, result) = CustomizeProfiles.saveAs(before, "home", sunny, dark, ::nextId)
        assertEquals(SaveResult.REPLACED, result)
        assertEquals(listOf(profile("a", "home", sunny, dark), profile("b", "Travel")), list)
    }

    @Test
    fun `a blank name saves nothing`() {
        val (list, result) = CustomizeProfiles.saveAs(emptyList(), "   ", sunny, dark, ::nextId)
        assertEquals(SaveResult.BLANK_NAME, result)
        assertTrue(list.isEmpty())
    }

    @Test
    fun `a full list takes no new name but can still replace one`() {
        val full = (1..CustomizeProfiles.MAX).map { profile("id$it", "P$it") }
        assertEquals(SaveResult.FULL, CustomizeProfiles.saveAs(full, "New", sunny, dark, ::nextId).second)
        assertEquals(SaveResult.REPLACED, CustomizeProfiles.saveAs(full, "P3", sunny, dark, ::nextId).second)
    }

    @Test
    fun `a name is cut to the most a row can hold`() {
        val (list, _) = CustomizeProfiles.saveAs(emptyList(), "x".repeat(100), calm, dark, ::nextId)
        assertEquals(CustomizeProfiles.MAX_NAME_LENGTH, list.single().name.length)
    }

    @Test
    fun `rename refuses a name another profile has, but not a change of case`() {
        val list = listOf(profile("a", "Home"), profile("b", "Travel"))
        assertEquals(RenameResult.TAKEN, CustomizeProfiles.rename(list, "b", "HOME").second)
        val (renamed, result) = CustomizeProfiles.rename(list, "a", "HOME")
        assertEquals(RenameResult.RENAMED, result)
        assertEquals("HOME", renamed.first().name)
        assertEquals(RenameResult.BLANK_NAME, CustomizeProfiles.rename(list, "a", " ").second)
        assertEquals(RenameResult.NOT_FOUND, CustomizeProfiles.rename(list, "zz", "New").second)
    }

    @Test
    fun `showing is every profile that holds both the layout and the look`() {
        val list = listOf(profile("a", "Calm"), profile("b", "Sunny dark", sunny, dark), profile("c", "Trip"))
        assertEquals(listOf("b"), CustomizeProfiles.showing(list, sunny, dark).map { it.id })
        assertTrue(CustomizeProfiles.showing(list, sunny, ThemeConfig.DEFAULT).isEmpty()) // layout alone isn't enough
        // The same setup under two names: both are showing, so neither offers
        // a Use that would change nothing.
        assertEquals(listOf("a", "c"), CustomizeProfiles.showing(list, calm, ThemeConfig.DEFAULT).map { it.id })
    }

    // ── The codec ────────────────────────────────────────────────────────

    /**
     * The stored format, written out by hand: what 0.5.3, the first build
     * with profiles, writes under "customize_profiles". The round trip below
     * cannot catch a renamed field or a changed nesting, since it encodes and
     * decodes with the same code; this can. Until a settings fixture holds
     * profiles (PreferencesCompatibilityTest), this is what stands for it.
     */
    @Test
    fun `reads the stored format as first shipped`() {
        val stored =
            """[{"id":"7f3c","name":"Winter","view":{"items":[{"key":"temperature","visible":true},""" +
                """{"key":"sun","visible":true},{"key":"forecast","visible":false}]},""" +
                """"theme":{"mood":"dark","accent":"sky"}}]"""
        val winter = ProfilesCodec.decode(stored).single()
        assertEquals("7f3c", winter.id)
        assertEquals("Winter", winter.name)
        assertTrue(winter.view.shows(ModuleKey.Sun))
        assertFalse(winter.view.shows(ModuleKey.Forecast))
        assertEquals(dark, winter.theme)
        assertEquals("customize_profiles", ProfilesRepository.KEY.name)
        // And it is still written that way: the same four fields, in order.
        val entry = Json.parseToJsonElement(ProfilesCodec.encode(listOf(winter))).jsonArray.single().jsonObject
        assertEquals(listOf("id", "name", "view", "theme"), entry.keys.toList())
    }

    @Test
    fun `round-trips a profile list`() {
        val list = listOf(profile("a", "Calm"), profile("b", "Sunny dark", sunny, dark))
        assertEquals(list, ProfilesCodec.decode(ProfilesCodec.encode(list)))
    }

    @Test
    fun `nothing stored, or nothing readable, is no profiles`() {
        assertTrue(ProfilesCodec.decode(null).isEmpty())
        assertTrue(ProfilesCodec.decode("").isEmpty())
        assertTrue(ProfilesCodec.decode("not json").isEmpty())
        assertTrue(ProfilesCodec.decode("""{"id":"a"}""").isEmpty())
    }

    @Test
    fun `a damaged entry is dropped and the rest kept`() {
        val good = ProfilesCodec.encode(listOf(profile("a", "Calm")))
        val raw =
            good.removeSuffix("]") +
                """,{"name":"No id","view":{}},{"id":"b","view":{}},{"id":"c","name":"No view"},"junk",""" +
                """{"id":"d","name":"View not an object","view":"[]"}]"""
        assertEquals(listOf(profile("a", "Calm")), ProfilesCodec.decode(raw))
    }

    @Test
    fun `a view the layout codec cannot read drops the entry, rather than passing the default off as it`() {
        val good = ProfilesCodec.encode(listOf(profile("a", "Calm")))
        val raw =
            good.removeSuffix("]") +
                """,{"id":"e","name":"Empty","view":{}},{"id":"f","name":"Wrong type","view":{"items":"x"}},""" +
                """{"id":"g","name":"Unknown modules","view":{"items":[{"key":"radar","visible":true}]}}]"""
        assertEquals(listOf(profile("a", "Calm")), ProfilesCodec.decode(raw))
    }

    @Test
    fun `a profile with one unreadable module entry is kept, less that entry`() {
        val raw =
            """[{"id":"h","name":"Mostly fine","view":{"density":"compact","items":[""" +
                """{"key":"wind","visible":true},{"key":"humidity"}]}}]"""
        val kept = ProfilesCodec.decode(raw).single()
        assertEquals("Mostly fine", kept.name)
        assertEquals(Density.COMPACT, kept.view.density)
        assertEquals(ModuleKey.Reading(WeatherField.WIND), kept.view.items.first().module)
    }

    @Test
    fun `a repeated id keeps the first profile`() {
        val raw = ProfilesCodec.encode(listOf(profile("a", "Calm"), profile("a", "Copy", sunny, dark)))
        assertEquals(listOf(profile("a", "Calm")), ProfilesCodec.decode(raw))
    }

    @Test
    fun `unknown keys are ignored and a missing theme is the default look`() {
        val encoded = ProfilesCodec.encode(listOf(profile("a", "Calm", sunny, dark)))
        val raw =
            encoded
                .replace(Regex(""","theme":\{[^}]*\}"""), "")
                .replace("""{"id":"a"""", """{"color":"teal","pinned":true,"id":"a"""")
        assertEquals(listOf(profile("a", "Calm", sunny, ThemeConfig.DEFAULT)), ProfilesCodec.decode(raw))
    }

    @Test
    fun `layout and look are stored as the live codecs write them`() {
        // Nested objects, not strings: what the settings-survival test leans
        // on to set aside modules added to the catalog since.
        val entry =
            Json
                .parseToJsonElement(ProfilesCodec.encode(listOf(profile("a", "Sunny dark", sunny, dark))))
                .jsonArray
                .single()
                .jsonObject
        assertEquals(Json.parseToJsonElement(ViewConfigCodec.encode(sunny)), entry["view"])
        assertEquals(Json.parseToJsonElement(ThemeConfigCodec.encode(dark)), entry["theme"])
    }

    @Test
    fun `a module added to the catalog since a profile was saved arrives in it hidden`() {
        // As for the live layout: a profile from an older build lacks the
        // newer module, and reading it must neither drop the profile nor show
        // the module unasked.
        // Not the default layout: that is also what an unreadable view used to
        // become, so only a profile of the user's own can tell the two apart.
        val saved = profile("a", "Sunny dark", sunny, dark)
        val newest = ViewConfig.DEFAULT.items.last().module
        val entry = Json.parseToJsonElement(ProfilesCodec.encode(listOf(saved))).jsonArray.single()
        val view = entry.jsonObject.getValue("view").jsonObject
        val items = view.getValue("items").jsonArray
        val olderItems = JsonArray(items.filterNot { it.jsonObject["key"]?.jsonPrimitive?.content == newest.key })
        val olderView = JsonObject(view + ("items" to olderItems))
        val stored = JsonArray(listOf(JsonObject(entry.jsonObject + ("view" to olderView)))).toString()
        assertFalse(stored.contains("\"key\":\"${newest.key}\""), stored)
        val decoded = ProfilesCodec.decode(stored).single()
        assertFalse(decoded.view.shows(newest))
        // Back hidden in its place, so the profile is exactly what was saved.
        assertEquals(saved, decoded)
    }

    @Test
    fun `no more than the most profiles are read`() {
        val many = (1..CustomizeProfiles.MAX + 3).map { profile("id$it", "P$it") }
        assertEquals(CustomizeProfiles.MAX, ProfilesCodec.decode(ProfilesCodec.encode(many)).size)
    }

    @Test
    fun `a list written entry by entry is the list written whole`() {
        // One stored format, whichever way it was written: update is what
        // the repository uses, encode what a fresh list is.
        val list = listOf(profile("a", "Calm"), profile("b", "Sunny dark", sunny, dark))
        val whole = ProfilesCodec.encode(list)
        assertEquals(whole, ProfilesCodec.update(null, list))
        assertEquals(whole, ProfilesCodec.update(ProfilesCodec.encode(list.take(1)), list))
        assertEquals(whole, ProfilesCodec.update(whole, list, fresh = setOf("a", "b")))
        assertEquals(null, ProfilesCodec.update(whole, emptyList()))
    }

    @Test
    fun `a write keeps the profiles past the most a list shows`() {
        // Not shown is not erased, here too: delete one that is shown and
        // the next one stored takes its place.
        val many = (1..CustomizeProfiles.MAX + 3).map { profile("id$it", "P$it") }
        val raw = ProfilesCodec.encode(many)
        val (renamed, _) = CustomizeProfiles.rename(ProfilesCodec.decode(raw), "id1", "First")
        val written = ProfilesCodec.update(raw, renamed)
        assertEquals(many.size, Json.parseToJsonElement(written!!).jsonArray.size)
        assertEquals("First", ProfilesCodec.decode(written).first().name)
        val oneFewer = ProfilesCodec.update(written, ProfilesCodec.decode(written).drop(1))
        assertEquals("P${CustomizeProfiles.MAX + 1}", ProfilesCodec.decode(oneFewer).last().name)
    }

    // ── The repository ───────────────────────────────────────────────────

    private class Stores(
        val store: DataStore<Preferences>,
        val profiles: ProfilesRepository,
        val view: ViewConfigRepository,
        val theme: ThemeConfigRepository,
    )

    private fun stores(): Stores {
        val store =
            PreferenceDataStoreFactory.createWithPath(
                produceFile = { File(dir, "settings.preferences_pb").toOkioPath() },
            )
        return Stores(
            store,
            ProfilesRepository(store, newId = ::nextId),
            ViewConfigRepository(store),
            ThemeConfigRepository(store),
        )
    }

    @Test
    fun `an install that never saved a profile has none and shows none`() =
        runTest {
            val s = stores()
            assertEquals(ProfilesState(), s.profiles.state.first())
        }

    @Test
    fun `saving, changing and using a profile brings the saved setup back live`() =
        runTest {
            val s = stores()
            s.view.save(sunny)
            s.theme.save(dark)
            assertEquals(SaveResult.SAVED, s.profiles.saveCurrentAs("Sunny dark"))
            assertEquals(setOf("p1"), s.profiles.state.first().showingIds)

            s.view.save(calm)
            s.theme.save(ThemeConfig.DEFAULT)
            assertFalse(s.profiles.state.first().showingIsSaved) // unsaved now: switching would lose it

            assertTrue(s.profiles.use("p1"))
            assertEquals(sunny, s.view.config.first())
            assertEquals(dark, s.theme.config.first())
            assertEquals(setOf("p1"), s.profiles.state.first().showingIds)
        }

    @Test
    fun `using a profile that is gone changes nothing`() =
        runTest {
            val s = stores()
            s.view.save(sunny)
            assertFalse(s.profiles.use("nope"))
            assertEquals(sunny, s.view.config.first())
        }

    @Test
    fun `rename and delete touch only the profile list`() =
        runTest {
            val s = stores()
            s.view.save(sunny)
            s.profiles.saveCurrentAs("Old")
            assertEquals(RenameResult.RENAMED, s.profiles.rename("p1", "New"))
            assertEquals("New", s.profiles.state.first().profiles.single().name)

            s.profiles.delete("p1")
            assertEquals(ProfilesState(), s.profiles.state.first())
            assertEquals(sunny, s.view.config.first()) // what was showing stays
            // The last one gone leaves no key behind, as on a fresh install.
            assertFalse(s.store.data.first().contains(ProfilesRepository.KEY))
        }

    @Test
    fun `saving under a name in use brings that profile up to date in the store`() =
        runTest {
            val s = stores()
            s.profiles.saveCurrentAs("Home")
            s.view.save(sunny)
            s.theme.save(dark)
            assertEquals(SaveResult.REPLACED, s.profiles.saveCurrentAs("home"))
            assertEquals(listOf(profile("p1", "home", sunny, dark)), s.profiles.state.first().profiles)
        }

    @Test
    fun `saving the same setup under a second name shows both as showing`() =
        runTest {
            val s = stores()
            s.profiles.saveCurrentAs("Home")
            s.profiles.saveCurrentAs("Trip")
            assertEquals(setOf("p1", "p2"), s.profiles.state.first().showingIds)
        }

    @Test
    fun `saving on an install that never customized writes the live setup too`() =
        runTest {
            // No live keys: the glance draws the defaults. Written with the
            // profile, so the two are read alike by every later build.
            val s = stores()
            s.profiles.saveCurrentAs("Calm")
            val prefs = s.store.data.first()
            assertEquals(ViewConfigCodec.encode(calm), prefs[ViewConfigRepository.KEY])
            assertEquals(ThemeConfigCodec.encode(ThemeConfig.DEFAULT), prefs[ThemeConfigRepository.KEY])
            assertEquals(setOf("p1"), s.profiles.state.first().showingIds)
        }

    @Test
    fun `a refused save writes nothing at all`() =
        runTest {
            val s = stores()
            assertEquals(SaveResult.BLANK_NAME, s.profiles.saveCurrentAs("  "))
            assertTrue(s.store.data.first().asMap().isEmpty())
        }

    // ── What a write leaves as it was stored ─────────────────────────────

    /** [profile] as a build from before the catalog's newest module stored
     * it: the same entry, without that module. */
    private fun storedByAnOlderBuild(profile: CustomizeProfile): JsonObject {
        val newest = ViewConfig.DEFAULT.items.last().module
        val entry = Json.parseToJsonElement(ProfilesCodec.encode(listOf(profile))).jsonArray.single().jsonObject
        val view = entry.getValue("view").jsonObject
        val items = view.getValue("items").jsonArray
        val olderItems = JsonArray(items.filterNot { it.jsonObject["key"]?.jsonPrimitive?.content == newest.key })
        return JsonObject(entry + ("view" to JsonObject(view + ("items" to olderItems))))
    }

    private suspend fun Stores.put(entries: List<JsonElement>) {
        store.edit { it[ProfilesRepository.KEY] = JsonArray(entries).toString() }
    }

    private suspend fun Stores.stored(): String? = store.data.first()[ProfilesRepository.KEY]

    @Test
    fun `an entry this build cannot read is still stored after every kind of write`() =
        runTest {
            // Not shown, since its layout cannot be read; not erased either. A
            // later build may read it, and it is the user's.
            val s = stores()
            val unread = Json.parseToJsonElement("""{"id":"x","name":"From elsewhere","view":{"items":"x"}}""")
            val calm = ProfilesCodec.encode(listOf(profile("a", "Calm")))
            val calmEntry = Json.parseToJsonElement(calm).jsonArray.single()
            s.put(listOf(unread, calmEntry))
            assertEquals(listOf("Calm"), s.profiles.state.first().profiles.map { it.name })

            assertEquals(SaveResult.SAVED, s.profiles.saveCurrentAs("Second"))
            assertEquals(RenameResult.RENAMED, s.profiles.rename("a", "Quiet"))
            assertTrue(s.profiles.use("a"))
            s.profiles.delete("p1")
            assertEquals(listOf("Quiet"), s.profiles.state.first().profiles.map { it.name })
            assertEquals(unread, Json.parseToJsonElement(s.stored()!!).jsonArray.first())

            // Also when the last profile it can read goes: the key stays, for
            // the one it cannot.
            s.profiles.delete("a")
            assertEquals(JsonArray(listOf(unread)).toString(), s.stored())
            assertEquals(ProfilesState(), s.profiles.state.first())
        }

    @Test
    fun `using a profile an older build stored writes its copy as it writes the live setup`() =
        runTest {
            // Left as the older build wrote it, the copy and the live layout
            // would be from two builds, and could gain a later module in two
            // different places: the profile would stop reading as showing.
            val s = stores()
            s.put(listOf(storedByAnOlderBuild(profile("a", "Sunny dark", sunny, dark))))
            assertTrue(s.profiles.use("a"))
            val prefs = s.store.data.first()
            val copy = Json.parseToJsonElement(s.stored()!!).jsonArray.single().jsonObject
            assertEquals(Json.parseToJsonElement(prefs[ViewConfigRepository.KEY]!!), copy["view"])
            assertEquals(Json.parseToJsonElement(prefs[ThemeConfigRepository.KEY]!!), copy["theme"])
            assertEquals(setOf("a"), s.profiles.state.first().showingIds)
        }

    /** Whether the stored entry [copy] holds the live setup as the same JSON. */
    private fun assertSameJsonAsLive(
        prefs: Preferences,
        copy: JsonElement,
    ) {
        assertEquals(Json.parseToJsonElement(prefs[ViewConfigRepository.KEY]!!), copy.jsonObject["view"])
        assertEquals(Json.parseToJsonElement(prefs[ThemeConfigRepository.KEY]!!), copy.jsonObject["theme"])
    }

    @Test
    fun `using a profile writes every copy of its setup as it writes the live one`() =
        runTest {
            // Two names for one setup, both as an older build stored them.
            // Using one writes the live keys; its twin holds that setup too,
            // and left as stored it would be the copy that drifts.
            val s = stores()
            val calmAsStored = storedByAnOlderBuild(profile("c", "Calm"))
            s.put(
                listOf(
                    storedByAnOlderBuild(profile("a", "Sunny dark", sunny, dark)),
                    storedByAnOlderBuild(profile("b", "Its twin", sunny, dark)),
                    calmAsStored,
                ),
            )
            assertTrue(s.profiles.use("a"))
            val prefs = s.store.data.first()
            val copies = Json.parseToJsonElement(s.stored()!!).jsonArray
            assertSameJsonAsLive(prefs, copies[0])
            assertSameJsonAsLive(prefs, copies[1])
            // A profile holding another setup is still as it was stored.
            assertEquals(calmAsStored, copies[2])
            assertEquals(setOf("a", "b"), s.profiles.state.first().showingIds)
        }

    @Test
    fun `saving what is showing under a second name writes its first copy too`() =
        runTest {
            // "Save current as" writes the live keys as this build encodes
            // them. A profile an older build stored that holds the same setup
            // is written with them, or it and the live setup are two builds'.
            val s = stores()
            s.view.save(sunny)
            s.theme.save(dark)
            val calmAsStored = storedByAnOlderBuild(profile("c", "Calm"))
            s.put(listOf(storedByAnOlderBuild(profile("a", "Sunny dark", sunny, dark)), calmAsStored))
            assertEquals(SaveResult.SAVED, s.profiles.saveCurrentAs("Second"))
            val prefs = s.store.data.first()
            val copies = Json.parseToJsonElement(s.stored()!!).jsonArray
            assertSameJsonAsLive(prefs, copies[0])
            assertEquals(calmAsStored, copies[1])
            assertSameJsonAsLive(prefs, copies[2])
            assertEquals(setOf("a", "p1"), s.profiles.state.first().showingIds)
        }

    @Test
    fun `renaming or deleting a profile changes nothing else that is stored`() =
        runTest {
            // The other profiles stay as whichever build wrote them, and so
            // does the renamed one's layout and anything in its entry this
            // build does not know.
            val s = stores()
            val older = storedByAnOlderBuild(profile("a", "Sunny dark", sunny, dark))
            val tagged = JsonObject(storedByAnOlderBuild(profile("b", "Calm")) + ("pinned" to JsonPrimitive(true)))
            val third = storedByAnOlderBuild(profile("c", "Third"))
            s.put(listOf(older, tagged, third))

            assertEquals(RenameResult.RENAMED, s.profiles.rename("b", "Quiet"))
            s.profiles.delete("c")
            val renamed = JsonObject(tagged + ("name" to JsonPrimitive("Quiet")))
            assertEquals(JsonArray(listOf(older, renamed)).toString(), s.stored())
        }

    @Test
    fun `deleting a profile removes a hidden repeat of its id too`() =
        runTest {
            // Or the repeat would take its place in the list the moment the
            // first was deleted.
            val s = stores()
            val twice = ProfilesCodec.encode(listOf(profile("a", "Calm"), profile("a", "Copy", sunny, dark)))
            val other = ProfilesCodec.encode(listOf(profile("b", "Other")))
            s.put(Json.parseToJsonElement(twice).jsonArray + Json.parseToJsonElement(other).jsonArray)
            s.profiles.delete("a")
            assertEquals(listOf("Other"), s.profiles.state.first().profiles.map { it.name })
            assertEquals(1, Json.parseToJsonElement(s.stored()!!).jsonArray.size)
        }
}
