package io.raylytics.justmyweather.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferencesSerializer
import io.raylytics.justmyweather.alerts.AlertRulesCodec
import io.raylytics.justmyweather.alerts.AlertSettingsCodec
import io.raylytics.justmyweather.data.places.SavedPlacesCodec
import io.raylytics.justmyweather.data.places.SavedPlacesRepository
import io.raylytics.justmyweather.profiles.ProfilesCodec
import io.raylytics.justmyweather.region.RegionCodec
import io.raylytics.justmyweather.region.RegionRepository
import io.raylytics.justmyweather.region.RegionSettings
import io.raylytics.justmyweather.region.RegionSignals
import io.raylytics.justmyweather.view.AccentChoice
import io.raylytics.justmyweather.view.ModuleKey
import io.raylytics.justmyweather.view.ModuleSetting
import io.raylytics.justmyweather.view.TemperatureUnit
import io.raylytics.justmyweather.view.ThemeConfig
import io.raylytics.justmyweather.view.ThemeConfigCodec
import io.raylytics.justmyweather.view.ThemeMood
import io.raylytics.justmyweather.view.TypeChoice
import io.raylytics.justmyweather.view.ViewConfig
import io.raylytics.justmyweather.view.ViewConfigCodec
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okio.Buffer
import okio.Path.Companion.toOkioPath
import org.junit.jupiter.api.Assertions.assertAll
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.io.File

/**
 * Settings written by the app as it shipped still read, and still write back
 * byte for byte, now that the stores and codecs live in the shared module.
 *
 * The fixtures under resources/prefs are real `settings.preferences_pb` files
 * pulled from an emulator running the pre-port build (main at 0.3.1), each
 * after one Maestro flow that leaves its kind of state behind: a shown field
 * (01), the alerts screen's settings (02; its rule list is empty, as the
 * flow removes its rule), quiet hours (04), a saved place (08) — plus the
 * caches every launch writes. (05 was meant to hold the safety opt-in and
 * holds only those caches; none of these holds a theme either. The last
 * test below names every coded key that no fixture holds.) The
 * `0.4.1-` fixtures came the same way from production 0.4.1 (v0.4.1, debug
 * build) for the 0.5.0 cut: the glance layout with humidity, dew point and
 * visibility in it (01), the alerts screen's settings (02), a saved place
 * with its country (08), and `0.4.1-02-alert-rule`, the only fixture holding
 * a real alert rule: 02-alerts stopped before it removes the rule it made.
 * `0.5.1-upgrade-check` is production 0.5.1 (v0.5.1, debug build), for the
 * 0.5.2 cut that added the vs. tomorrow module: the file the 0.5.1 to 0.5.2
 * upgrade check wrote (docs/RELEASES.md, versionCode 25), with a saved place
 * shown, Wind and Vs. yesterday on the glance, the Vs. yesterday tile at one
 * cell, an alert rule, quiet hours and the record of each day's range.
 * `0.5.2-look-region-alert` is production 0.5.2 (v0.5.2, debug build), for
 * the 0.5.3 cut: the first fixture with a look (Dark, Sage, Serif) and a
 * region chosen by hand with a unit pinned (United Kingdom, °C), beside Vs.
 * tomorrow on the glance, an alert rule left on and a quiet window. No flow
 * of that tag changes the look or the region, so a scratch flow did, made
 * of 15-vs-tomorrow, 02-alerts and 04-quiet-hours plus taps on the Look
 * chips and on Region & units; the app wrote every byte.
 *
 * If this fails, an upgrade would lose or rewrite someone's settings. Don't
 * re-capture the fixtures to make it pass: they are the old app's output, and
 * the point is that the new code agrees with it. This test is a release gate
 * (CLAUDE.md "User settings must survive every update").
 *
 * ADDING FIXTURES FROM A NEWER PRODUCTION BUILD. Fixtures are added beside
 * the old ones, never in place of them, so every shipped schema stays
 * covered. On the API 35 emulator (CLAUDE.md "Devices"):
 *  1. Build the DEBUG APK of the production commit in a throwaway worktree
 *     (`git worktree add --detach <dir> <sha>`); a release build is not
 *     debuggable, so `run-as` cannot read its files.
 *  2. Install it and run one Maestro flow, without letting a later flow clear
 *     its state, e.g. `maestro --device <serial> test .maestro/01-customize.yaml`.
 *  3. Pull the file:
 *     `adb -s <serial> exec-out run-as io.raylytics.justmyweather cat
 *      files/datastore/settings.preferences_pb > resources/prefs/<ver>-01-customize.preferences_pb`
 *  4. Add the name to [FIXTURES] below, and say in the commit which build
 *     and flow wrote it. If it holds a key from [NOT_IN_ANY_FIXTURE], take
 *     that key off the list: the last test says so if you forget.
 *
 * A NEW STORED KEY. Every key of every fixture is looked at. One the test
 * has no codec for, and that [PLAIN_VALUES] does not name, fails it: a
 * store or codec that joins the app joins [codecs] in the same commit
 * (CLAUDE.md, rule 5), and this is what notices when it did not.
 *
 * No fixture holds saved profiles ("customize_profiles") yet: 0.5.3 is the
 * first build to write them, so its entry in [codecs] checks nothing until
 * a fixture captured from 0.5.3 or later with `.maestro/16-profiles.yaml`
 * joins the list. Until then ProfilesTest's "reads the stored format as
 * first shipped" stands in for it.
 */
class PreferencesCompatibilityTest {
    /**
     * A module added to the catalog since [stored] was written is added on
     * read, hidden, at its default size (ViewConfigCodec): the one change an
     * upgrade may make to a layout. Everything the old app wrote must still
     * write back as it was, so the additions are set aside.
     *
     * The place's name is the exception, and is held to the opposite. Every
     * build before it was a module drew it above the grid, so arriving
     * hidden would take it off the screen: it must arrive shown, and first.
     */
    private fun ViewConfig.withoutModulesAddedSince(stored: String): ViewConfig {
        val written = Regex("\"key\":\"([a-z_]+)\"").findAll(stored).map { it.groupValues[1] }.toSet()
        val (kept, added) = items.partition { it.module.key in written }
        val (place, others) = added.partition { it.module == ModuleKey.Location }
        if (place.isNotEmpty()) {
            assertEquals(
                ModuleSetting(ModuleKey.Location, visible = true),
                items.first(),
                "the place's name was always on screen and must stay there, on top",
            )
        }
        assertTrue(others.none { it.visible }, "a module added since must arrive hidden: $others")
        return copy(items = kept)
    }

    private fun bytes(name: String): ByteArray =
        checkNotNull(javaClass.getResourceAsStream("/prefs/$name.preferences_pb")) { "missing fixture $name" }
            .use { it.readBytes() }

    private suspend fun read(raw: ByteArray): Preferences = PreferencesSerializer.readFrom(Buffer().write(raw))

    @ParameterizedTest
    @MethodSource("fixtures")
    fun `the file re-serialises to the same bytes`(name: String) =
        runTest {
            val raw = bytes(name)
            val out = Buffer()
            PreferencesSerializer.writeTo(read(raw), out)
            assertArrayEquals(raw, out.readByteArray())
        }

    /**
     * Each coded value, by the key its store reads it under: decode, then
     * encode. The three keys a repository exposes are taken from it, so a
     * renamed key no longer matches what the fixtures hold and fails the
     * walk below; the rest are private to their stores and spelled out.
     */
    private val codecs: Map<String, (String) -> String> =
        mapOf(
            ViewConfigRepository.KEY.name to { stored ->
                ViewConfigCodec.encode(ViewConfigCodec.decode(stored).withoutModulesAddedSince(stored))
            },
            // Each profile holds a whole layout, written by the same
            // codec as view_config, so the same one change applies.
            ProfilesRepository.KEY.name to { stored ->
                val storedViews =
                    Json.parseToJsonElement(stored).jsonArray.associate {
                        it.jsonObject.getValue("id").jsonPrimitive.content to
                            it.jsonObject.getValue("view").toString()
                    }
                ProfilesCodec.encode(
                    ProfilesCodec.decode(stored).map {
                        it.copy(view = it.view.withoutModulesAddedSince(storedViews.getValue(it.id)))
                    },
                )
            },
            ThemeConfigRepository.KEY.name to { ThemeConfigCodec.encode(ThemeConfigCodec.decode(it)) },
            "alert_rules" to { AlertRulesCodec.encode(AlertRulesCodec.decode(it)) },
            "alert_settings" to { AlertSettingsCodec.encode(AlertSettingsCodec.decode(it)) },
            "saved_places" to { SavedPlacesCodec.encode(SavedPlacesCodec.decode(it)) },
            "point_cache" to { PointCacheCodec.encode(PointCacheCodec.decode(it)) },
            "last_snapshot" to { SnapshotCodec.encode(checkNotNull(SnapshotCodec.decode(it))) },
            "region_settings" to { RegionCodec.encodeSettings(RegionCodec.decodeSettings(it)) },
            "region_clues" to { RegionCodec.encodeClues(checkNotNull(RegionCodec.decodeClues(it))) },
            "day_ranges" to { DayRangeHistoryCodec.encode(DayRangeHistoryCodec.decode(it)) },
        )

    @ParameterizedTest
    @MethodSource("fixtures")
    fun `every stored value decodes and re-encodes unchanged`(name: String) =
        runTest {
            var checked = 0
            for ((key, value) in read(bytes(name)).asMap()) {
                val roundTrip = codecs[key.name]
                if (roundTrip == null) {
                    assertTrue(
                        key.name in PLAIN_VALUES,
                        "${key.name} in $name: a shipped build stored this key and nothing here checks it. " +
                            "Give it a codec in `codecs`, or name it in PLAIN_VALUES if it is stored as it is.",
                    )
                    continue
                }
                val stored = value as String
                assertEquals(stored, roundTrip(stored), "${key.name} in $name")
                checked++
            }
            assertTrue(checked >= 3, "only $checked coded values found in $name — wrong fixture?")
        }

    /**
     * The file itself, opened by the stores the app opens it with. The
     * round trips above hand each value to its codec by a key this test
     * names; this is the app's own code finding what 0.5.1 wrote under the
     * keys it looks for today. A default coming back means a store reads
     * another key than the one shipped builds wrote, and every user's
     * setting of that kind would be gone after the update.
     */
    @Test
    fun `the stores read what 0_5_1 wrote, each under its own key`(
        @TempDir dir: File,
    ) = runTest {
        val file = File(dir, "settings.preferences_pb").apply { writeBytes(bytes("0.5.1-upgrade-check")) }
        val store = PreferenceDataStoreFactory.createWithPath(produceFile = { file.toOkioPath() })

        val glance = ViewConfigRepository(store).config.first()
        val rules = AlertRulesRepository(store).rules.first()
        val alerts = AlertSettingsRepository(store).current()
        val places = SavedPlacesRepository(store).saved.first().places
        val lastPlace = DataStoreLastLocationStore(store).load()
        // All of them, so one renamed key does not hide the next.
        assertAll(
            { assertTrue(glance != ViewConfig.DEFAULT, "the glance layout") },
            { assertEquals(1, rules.size, "the alert rule") },
            {
                assertEquals(
                    Triple(true, 23, 6),
                    Triple(alerts.quietHoursEnabled, alerts.quietStartHour, alerts.quietEndHour),
                    "quiet hours",
                )
            },
            { assertEquals(1, places.size, "the saved place") },
            { assertTrue(lastPlace != null, "the last place shown") },
        )
    }

    /** The look and the region, which only the 0.5.2 fixture holds. */
    @Test
    fun `the look and the region read what 0_5_2 wrote`(
        @TempDir dir: File,
    ) = runTest {
        val file = File(dir, "settings.preferences_pb").apply { writeBytes(bytes("0.5.2-look-region-alert")) }
        val store = PreferenceDataStoreFactory.createWithPath(produceFile = { file.toOkioPath() })

        val look = ThemeConfigRepository(store).config.first()
        val region = RegionRepository(store, NoSignals).settings.first()
        val glance = ViewConfigRepository(store).config.first()
        val rules = AlertRulesRepository(store).rules.first()
        assertAll(
            { assertEquals(ThemeConfig(ThemeMood.DARK, AccentChoice.SAGE, TypeChoice.SERIF), look, "the look") },
            {
                assertEquals(
                    RegionSettings(manualRegion = "GB", temperature = TemperatureUnit.CELSIUS),
                    region,
                    "the region and the pinned unit",
                )
            },
            { assertTrue(glance.visible.any { it.module.key == "vs_tomorrow" }, "Vs. tomorrow on the glance") },
            { assertTrue(rules.single().enabled, "the alert rule, still on") },
        )
    }

    /** The phone says nothing about where it is: only what is stored is read. */
    private object NoSignals : RegionSignals {
        override fun phoneNetwork(): String? = null

        override suspend fun phoneLocation(): String? = null

        override suspend fun countryOf(place: WeatherLocation): String? = null

        override fun deviceSettings(): String? = null
    }

    @Test
    fun `a shipped saved place opens through the shared repository`(
        @TempDir dir: File,
    ) = runTest {
        val file = File(dir, "settings.preferences_pb").apply { writeBytes(bytes("08-places")) }
        val store = PreferenceDataStoreFactory.createWithPath(produceFile = { file.toOkioPath() })
        val saved = SavedPlacesRepository(store).saved.first()
        assertEquals(listOf("Louisville, KY"), saved.places.map { it.label })
    }

    /**
     * A codec whose key no fixture holds is checked by nothing above, and
     * that must be something the file says, not something a reader has to
     * work out. Capture a fixture that holds one of these, take it off the
     * list; add a codec with no fixture, and it has to go on.
     */
    @Test
    fun `a coded key that no fixture holds is a gap named here`() =
        runTest {
            val held = FIXTURES.flatMap { name -> read(bytes(name)).asMap().keys.map { it.name } }.toSet()
            assertEquals(NOT_IN_ANY_FIXTURE, codecs.keys - held)
        }

    private companion object {
        /** Every fixture under resources/prefs, oldest build first. */
        val FIXTURES =
            listOf(
                "01-customize", "02-alerts", "04-quiet-hours", "05-safety-alerts", "08-places",
                "0.4.1-01-customize", "0.4.1-02-alerts", "0.4.1-02-alert-rule", "0.4.1-08-places",
                "0.5.1-upgrade-check",
                "0.5.2-look-region-alert",
            )

        @JvmStatic
        fun fixtures(): List<String> = FIXTURES

        /**
         * Stored keys whose value is kept as it is, with no codec to agree
         * with: the bytes test above is their whole check.
         */
        val PLAIN_VALUES =
            setOf(
                // The last place shown: two doubles and its label.
                "last_location_lat",
                "last_location_lon",
                "last_location_label",
                // Rule ids already notified. A set of strings.
                "alert_firing_ids",
                // The version whose What's new was last seen, as text.
                "whats_new_seen",
            )

        /**
         * Coded keys no fixture holds yet, so their codecs are checked only
         * by their own tests:
         *  - customize_profiles: first written by 0.5.3.
         */
        val NOT_IN_ANY_FIXTURE = setOf("customize_profiles")
    }
}
