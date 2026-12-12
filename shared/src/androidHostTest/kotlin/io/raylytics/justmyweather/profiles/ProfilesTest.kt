package io.raylytics.justmyweather.profiles

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.raylytics.justmyweather.data.ProfilesRepository
import io.raylytics.justmyweather.data.ProfilesState
import io.raylytics.justmyweather.data.ThemeConfigRepository
import io.raylytics.justmyweather.data.ViewConfigRepository
import io.raylytics.justmyweather.view.AccentChoice
import io.raylytics.justmyweather.view.ModuleKey
import io.raylytics.justmyweather.view.ThemeConfig
import io.raylytics.justmyweather.view.ThemeMood
import io.raylytics.justmyweather.view.ViewConfig
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okio.Path.Companion.toOkioPath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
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
    fun `showing is the profile that holds both the layout and the look`() {
        val list = listOf(profile("a", "Calm"), profile("b", "Sunny dark", sunny, dark))
        assertEquals("b", CustomizeProfiles.showing(list, sunny, dark)?.id)
        assertNull(CustomizeProfiles.showing(list, sunny, ThemeConfig.DEFAULT)) // layout alone isn't enough
    }

    // ── The codec ────────────────────────────────────────────────────────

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
        val encoded = ProfilesCodec.encode(listOf(profile("a", "Calm")))
        assertTrue(encoded.contains("\"view\":{"), encoded)
        assertTrue(encoded.contains("\"theme\":{"), encoded)
    }

    @Test
    fun `a module added to the catalog since a profile was saved arrives in it hidden`() {
        // As for the live layout: a profile from an older build lacks the
        // newer module, and reading it must neither drop the profile nor show
        // the module unasked.
        val newest = ViewConfig.DEFAULT.items.last().module
        val entry = Json.parseToJsonElement(ProfilesCodec.encode(listOf(profile("a", "Calm")))).jsonArray.single()
        val view = entry.jsonObject.getValue("view").jsonObject
        val items = view.getValue("items").jsonArray
        val olderItems = JsonArray(items.filterNot { it.jsonObject["key"]?.jsonPrimitive?.content == newest.key })
        val olderView = JsonObject(view + ("items" to olderItems))
        val stored = JsonArray(listOf(JsonObject(entry.jsonObject + ("view" to olderView)))).toString()
        assertFalse(stored.contains("\"key\":\"${newest.key}\""), stored)
        val decoded = ProfilesCodec.decode(stored).single()
        assertFalse(decoded.view.shows(newest))
        assertTrue(decoded.view.items.any { it.module == newest })
    }

    @Test
    fun `no more than the most profiles are read`() {
        val many = (1..CustomizeProfiles.MAX + 3).map { profile("id$it", "P$it") }
        assertEquals(CustomizeProfiles.MAX, ProfilesCodec.decode(ProfilesCodec.encode(many)).size)
    }

    // ── The repository ───────────────────────────────────────────────────

    private class Stores(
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
            assertEquals("p1", s.profiles.state.first().showingId)

            s.view.save(calm)
            s.theme.save(ThemeConfig.DEFAULT)
            assertNull(s.profiles.state.first().showingId) // unsaved now: switching would lose it

            assertTrue(s.profiles.use("p1"))
            assertEquals(sunny, s.view.config.first())
            assertEquals(dark, s.theme.config.first())
            assertEquals("p1", s.profiles.state.first().showingId)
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
        }
}
