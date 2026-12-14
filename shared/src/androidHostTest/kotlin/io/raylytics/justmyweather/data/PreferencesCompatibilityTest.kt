package io.raylytics.justmyweather.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferencesSerializer
import androidx.datastore.preferences.core.stringPreferencesKey
import io.raylytics.justmyweather.alerts.AlertRulesCodec
import io.raylytics.justmyweather.alerts.AlertSettingsCodec
import io.raylytics.justmyweather.data.places.SavedPlacesCodec
import io.raylytics.justmyweather.data.places.SavedPlacesRepository
import io.raylytics.justmyweather.profiles.ProfilesCodec
import io.raylytics.justmyweather.region.RegionCodec
import io.raylytics.justmyweather.view.ThemeConfigCodec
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
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.io.File

/**
 * Settings written by the app as it shipped still read, and still write back
 * byte for byte, now that the stores and codecs live in the shared module.
 *
 * The fixtures under resources/prefs are real `settings.preferences_pb` files
 * pulled from an emulator running the pre-port build (main at 0.3.1), each
 * after one Maestro flow that leaves its kind of state behind: a shown field
 * and a theme (01), the alerts screen's settings (02; its rule list is
 * empty, as the flow removes its rule), quiet hours (04), the safety opt-in
 * (05), a saved place (08) — plus the caches every launch writes. The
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
 *  4. Add the name to both @ValueSource lists below, and say in the commit
 *     which build and flow wrote it.
 *
 * No fixture holds saved profiles ("customize_profiles") yet: 0.5.3 is the
 * first build to write them, so its map entry below checks nothing until a
 * fixture captured from 0.5.3 or later with `.maestro/16-profiles.yaml`
 * joins the lists. Until then ProfilesTest's "reads the stored format as
 * first shipped" stands in for it.
 */
class PreferencesCompatibilityTest {
    /**
     * A module added to the catalog since [stored] was written is added on
     * read, hidden, at its default size (ViewConfigCodec): the one change an
     * upgrade may make to a layout. Everything the old app wrote must still
     * write back as it was, so the additions are set aside.
     */
    private fun ViewConfig.withoutModulesAddedSince(stored: String): ViewConfig {
        val written = Regex("\"key\":\"([a-z_]+)\"").findAll(stored).map { it.groupValues[1] }.toSet()
        val (kept, added) = items.partition { it.module.key in written }
        assertTrue(added.none { it.visible }, "a module added since must arrive hidden: $added")
        return copy(items = kept)
    }

    private fun bytes(name: String): ByteArray =
        checkNotNull(javaClass.getResourceAsStream("/prefs/$name.preferences_pb")) { "missing fixture $name" }
            .use { it.readBytes() }

    private suspend fun read(raw: ByteArray): Preferences = PreferencesSerializer.readFrom(Buffer().write(raw))

    @ParameterizedTest
    @ValueSource(
        strings = [
            "01-customize", "02-alerts", "04-quiet-hours", "05-safety-alerts", "08-places",
            "0.4.1-01-customize", "0.4.1-02-alerts", "0.4.1-02-alert-rule", "0.4.1-08-places",
            "0.5.1-upgrade-check",
        ],
    )
    fun `the file re-serialises to the same bytes`(name: String) =
        runTest {
            val raw = bytes(name)
            val out = Buffer()
            PreferencesSerializer.writeTo(read(raw), out)
            assertArrayEquals(raw, out.readByteArray())
        }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "01-customize", "02-alerts", "04-quiet-hours", "05-safety-alerts", "08-places",
            "0.4.1-01-customize", "0.4.1-02-alerts", "0.4.1-02-alert-rule", "0.4.1-08-places",
            "0.5.1-upgrade-check",
        ],
    )
    fun `every stored value decodes and re-encodes unchanged`(name: String) =
        runTest {
            val prefs = read(bytes(name))
            val codecs: Map<String, (String) -> String> =
                mapOf(
                    "view_config" to { stored ->
                        ViewConfigCodec.encode(ViewConfigCodec.decode(stored).withoutModulesAddedSince(stored))
                    },
                    // Each profile holds a whole layout, written by the same
                    // codec as view_config, so the same one change applies.
                    "customize_profiles" to { stored ->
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
                    "theme_config" to { ThemeConfigCodec.encode(ThemeConfigCodec.decode(it)) },
                    "alert_rules" to { AlertRulesCodec.encode(AlertRulesCodec.decode(it)) },
                    "alert_settings" to { AlertSettingsCodec.encode(AlertSettingsCodec.decode(it)) },
                    "saved_places" to { SavedPlacesCodec.encode(SavedPlacesCodec.decode(it)) },
                    "point_cache" to { PointCacheCodec.encode(PointCacheCodec.decode(it)) },
                    "last_snapshot" to { SnapshotCodec.encode(checkNotNull(SnapshotCodec.decode(it))) },
                    "region_settings" to { RegionCodec.encodeSettings(RegionCodec.decodeSettings(it)) },
                    "region_clues" to { RegionCodec.encodeClues(checkNotNull(RegionCodec.decodeClues(it))) },
                    "day_ranges" to { DayRangeHistoryCodec.encode(DayRangeHistoryCodec.decode(it)) },
                )
            var checked = 0
            for ((key, roundTrip) in codecs) {
                val stored = prefs[stringPreferencesKey(key)] ?: continue
                assertEquals(stored, roundTrip(stored), "$key in $name")
                checked++
            }
            assertTrue(checked >= 3, "only $checked coded values found in $name — wrong fixture?")
        }

    @org.junit.jupiter.api.Test
    fun `a shipped saved place opens through the shared repository`(
        @TempDir dir: File,
    ) = runTest {
        val file = File(dir, "settings.preferences_pb").apply { writeBytes(bytes("08-places")) }
        val store = PreferenceDataStoreFactory.createWithPath(produceFile = { file.toOkioPath() })
        val saved = SavedPlacesRepository(store).saved.first()
        assertEquals(listOf("Louisville, KY"), saved.places.map { it.label })
    }
}
