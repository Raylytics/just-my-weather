package io.raylytics.justmyweather.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferencesSerializer
import io.raylytics.justmyweather.view.AccentChoice
import io.raylytics.justmyweather.view.Density
import io.raylytics.justmyweather.view.ThemeConfig
import io.raylytics.justmyweather.view.ThemeMood
import io.raylytics.justmyweather.view.TypeChoice
import io.raylytics.justmyweather.widget.WidgetConfig
import io.raylytics.justmyweather.widget.WidgetConfigCodec
import io.raylytics.justmyweather.widget.WidgetDataCodec
import kotlinx.coroutines.test.runTest
import okio.Buffer
import org.junit.jupiter.api.Assertions.assertAll
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assertions.fail
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * Home screen widgets set up in a shipped build still read, and still write
 * back byte for byte. This is the widgets' share of the settings gate
 * (CLAUDE.md "User settings must survive every update"). The rest of it is
 * the shared module's PreferencesCompatibilityTest, which cannot see the
 * widget codecs: they are Android only and live in this module.
 *
 * A widget's settings are in the app's one settings file, beside everything
 * else: a `widget_config_<id>` per widget ([WidgetConfigRepository]) and one
 * `widget_data`, the reading they all draw ([WidgetDataStore]). Glance keeps
 * a copy of both for each widget in files of its own (WidgetState). Those
 * are mirrors, written by the same two codecs and pushed again at every
 * refresh, so the settings file is the one an update must not lose.
 *
 * The fixture, `0.5.2-widgets`, is that file from production 0.5.2 (v0.5.2,
 * debug build) on the API 35 emulator, 2026-12-27. After
 * `.maestro/upgrade/write-settings.yaml` (a look of Dark, Sage, Serif, and
 * Vs. tomorrow on the glance) two widgets were added from the launcher's own
 * widget list and set up on the app's own screen. Widget 2 shows Wind and
 * keeps the look it started with; widget 3 shows Humidity, Compact, in the
 * Light look. The app wrote every byte.
 *
 * If this fails, an update would lose or rewrite someone's widgets. Don't
 * capture the fixture again to make it pass: it is what the old app wrote. A
 * production build that changes what a widget stores gets a fixture beside
 * this one, captured as PreferencesCompatibilityTest's KDoc describes, with
 * the widgets placed by hand (no Maestro flow drives the launcher).
 */
class WidgetPreferencesCompatibilityTest {
    private fun bytes(): ByteArray =
        checkNotNull(javaClass.getResourceAsStream("/prefs/$FIXTURE.preferences_pb")) { "missing fixture $FIXTURE" }
            .use { it.readBytes() }

    private suspend fun read(raw: ByteArray): Preferences = PreferencesSerializer.readFrom(Buffer().write(raw))

    @Test
    fun `the file re-serialises to the same bytes`() =
        runTest {
            val raw = bytes()
            val out = Buffer()
            PreferencesSerializer.writeTo(read(raw), out)
            assertArrayEquals(raw, out.readByteArray())
        }

    /**
     * A module added to the catalog since [stored] was written is added on
     * read, hidden: the one change an update may make to a layout
     * (ViewConfigCodec, and so a widget's too). Everything the old app wrote
     * must still write back as it was, so the additions are set aside.
     */
    private fun WidgetConfig.withoutModulesAddedSince(stored: String): WidgetConfig {
        val written = Regex("\"key\":\"([a-z_]+)\"").findAll(stored).map { it.groupValues[1] }.toSet()
        val (kept, added) = view.items.partition { it.module.key in written }
        assertTrue(added.none { it.visible }, "a module added since must arrive hidden: $added")
        return copy(view = view.copy(items = kept))
    }

    /**
     * Every key a widget store wrote, through the codec that reads it. A
     * `widget_` key this test does not know fails it, so a widget store or
     * codec added later has to join here in the same commit (rule 5).
     */
    @Test
    fun `every stored widget value decodes and re-encodes unchanged`() =
        runTest {
            var configs = 0
            var data = 0
            for ((key, value) in read(bytes()).asMap()) {
                if (!key.name.startsWith("widget_")) continue
                val stored = value as String
                when {
                    key.name.removePrefix(CONFIG_PREFIX).toIntOrNull() != null -> {
                        val config = checkNotNull(WidgetConfigCodec.decode(stored)) { "${key.name} did not decode" }
                        val written = WidgetConfigCodec.encode(config.withoutModulesAddedSince(stored))
                        assertEquals(stored, written, key.name)
                        configs++
                    }
                    key.name == DATA_KEY -> {
                        val decoded = checkNotNull(WidgetDataCodec.decode(stored)) { "${key.name} did not decode" }
                        assertEquals(stored, WidgetDataCodec.encode(decoded), key.name)
                        data++
                    }
                    else ->
                        fail(
                            "${key.name}: a shipped build stored this widget key and nothing here checks it. " +
                                "Send it through its codec above.",
                        )
                }
            }
            assertEquals(2 to 1, configs to data, "widget configs and widget data found in $FIXTURE")
        }

    /**
     * The file itself, opened by the stores the app opens it with: the
     * app's own code finding what 0.5.2 wrote under the keys it looks for
     * today. A widget missing here means a store reads another key than the
     * one shipped builds wrote, and that widget would fall back to a copy of
     * the glance after the update.
     */
    @Test
    fun `the widget stores read what 0_5_2 wrote`(
        @TempDir dir: File,
    ) = runTest {
        val file = File(dir, "settings.preferences_pb").apply { writeBytes(bytes()) }
        val store = PreferenceDataStoreFactory.create(produceFile = { file })

        val widgets = WidgetConfigRepository(store).all()
        val wind = widgets[2]
        val humidity = widgets[3]
        val windById = WidgetConfigRepository(store).get(2)
        val reading = WidgetDataStore(store).get()
        // All of them, so one renamed key does not hide the next.
        assertAll(
            { assertEquals(setOf(2, 3), widgets.keys, "the two widgets, by the launcher's ids") },
            { assertEquals("wind", wind?.module?.key, "widget 2's module") },
            {
                assertEquals(
                    ThemeConfig(ThemeMood.DARK, AccentChoice.SAGE, TypeChoice.SERIF),
                    wind?.theme,
                    "widget 2's look, the glance's when it was added",
                )
            },
            { assertEquals("humidity", humidity?.module?.key, "widget 3's module") },
            { assertEquals(Density.COMPACT, humidity?.view?.density, "widget 3's density") },
            {
                assertEquals(
                    ThemeConfig(ThemeMood.LIGHT, AccentChoice.SAGE, TypeChoice.SERIF),
                    humidity?.theme,
                    "widget 3's look, changed on its own screen",
                )
            },
            { assertEquals(wind, windById, "one widget, asked for by id") },
            { assertTrue(reading?.snapshot != null, "the reading the widgets draw") },
        )
    }

    private companion object {
        const val FIXTURE = "0.5.2-widgets"
        const val CONFIG_PREFIX = "widget_config_"
        const val DATA_KEY = "widget_data"
    }
}
