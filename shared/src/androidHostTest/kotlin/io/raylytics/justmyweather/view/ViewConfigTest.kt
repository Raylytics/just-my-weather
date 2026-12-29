package io.raylytics.justmyweather.view

import io.raylytics.justmyweather.data.SunDay
import io.raylytics.justmyweather.data.WeatherSnapshot
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Instant

class ViewConfigTest {
    /** Shorthand: every reading module is `ModuleKey.Reading(field)`, and
     * spelling that out inline costs more width than it earns in clarity. */
    private fun reading(field: WeatherField) = ModuleKey.Reading(field)

    private val snapshot =
        WeatherSnapshot(
            locationLabel = "Test, ST",
            temperatureF = 71.6,
            conditions = "Mostly Clear",
            windMph = 0.4,
            precipitationIn = 0.0,
            pressureInHg = 29.92,
            observedAt = Instant.parse("2026-06-24T18:00:00Z"),
        )

    @Test
    fun `fields format their values, rounding and labelling sensibly`() {
        assertEquals("72°", WeatherField.TEMPERATURE.format(snapshot, Conventions.US))
        assertEquals("Mostly Clear", WeatherField.CONDITIONS.format(snapshot, Conventions.US))
        assertEquals("Calm", WeatherField.WIND.format(snapshot, Conventions.US)) // < 1 mph
        assertEquals("0.00 in", WeatherField.PRECIPITATION.format(snapshot, Conventions.US))
        assertEquals("29.92 inHg", WeatherField.PRESSURE.format(snapshot, Conventions.US))
    }

    @Test
    fun `a missing value formats as null, not a fabricated number`() {
        val empty = snapshot.copy(temperatureF = null, conditions = null)
        assertNull(WeatherField.TEMPERATURE.format(empty, Conventions.US))
        assertNull(WeatherField.CONDITIONS.format(empty, Conventions.US))
    }

    @Test
    fun `effective label falls back to the field default`() {
        assertEquals("Temperature", ModuleSetting(reading(WeatherField.TEMPERATURE), true).label)
        assertEquals("Temp", ModuleSetting(reading(WeatherField.TEMPERATURE), true, "Temp").label)
        // Blank custom label is treated as "use the default", not an empty label.
        assertEquals("Temperature", ModuleSetting(reading(WeatherField.TEMPERATURE), true, "  ").label)
    }

    @Test
    fun `default config reproduces the calm glance`() {
        val visible = ViewConfig.DEFAULT.visible.map { it.module }
        assertEquals(
            listOf(
                ModuleKey.Location,
                reading(WeatherField.TEMPERATURE),
                reading(WeatherField.CONDITIONS),
                ModuleKey.Forecast,
            ),
            visible,
        )
    }

    @Test
    fun `toggle flips visibility for one field only`() {
        val after = ViewConfig.DEFAULT.toggle(reading(WeatherField.WIND))
        assertTrue(after.items.first { it.module == reading(WeatherField.WIND) }.visible)
        // Temperature untouched.
        assertTrue(after.items.first { it.module == reading(WeatherField.TEMPERATURE) }.visible)
    }

    @Test
    fun `a hidden field steps one place in the list`() {
        // Catalog order opens location, temperature, feels-like; feels-like is hidden,
        // so ↑ swaps it with its list neighbor.
        val moved = ViewConfig.DEFAULT.stepUp(reading(WeatherField.FEELS_LIKE))
        assertEquals(reading(WeatherField.FEELS_LIKE), moved.items[1].module)
        assertEquals(reading(WeatherField.TEMPERATURE), moved.items[2].module)
    }

    @Test
    fun `a shown field steps past the next shown field, not a hidden one`() {
        // Hidden feels-like sits between temperature and conditions in the
        // list; stepping past it changed nothing on the glance.
        val moved = ViewConfig.DEFAULT.stepDown(reading(WeatherField.TEMPERATURE))
        assertEquals(
            listOf(
                ModuleKey.Location,
                reading(WeatherField.CONDITIONS),
                reading(WeatherField.TEMPERATURE),
                ModuleKey.Forecast,
            ),
            moved.visible.map { it.module },
        )
    }

    @Test
    fun `stepping off either end of the glance changes nothing`() {
        assertEquals(ViewConfig.DEFAULT, ViewConfig.DEFAULT.stepUp(ModuleKey.Location))
        assertEquals(ViewConfig.DEFAULT, ViewConfig.DEFAULT.stepDown(ModuleKey.Forecast))
    }

    /** The place, then temperature (both full width), then conditions and wind sharing a row, then the forecast. */
    private val banded =
        ViewConfig.DEFAULT
            .toggle(reading(WeatherField.WIND))
            .resize(reading(WeatherField.WIND), ModuleSize(2, 1))
            .moveVisible(reading(WeatherField.WIND), 3)

    @Test
    fun `a full-width field crosses a whole row of smaller tiles`() {
        val down = banded.stepDown(reading(WeatherField.TEMPERATURE))
        assertEquals(
            listOf(
                ModuleKey.Location,
                reading(WeatherField.CONDITIONS),
                reading(WeatherField.WIND),
                reading(WeatherField.TEMPERATURE),
                ModuleKey.Forecast,
            ),
            down.visible.map { it.module },
        )
        // And ↑ carries it straight back over the same row.
        assertEquals(banded.visible, down.stepUp(reading(WeatherField.TEMPERATURE)).visible)
    }

    @Test
    fun `a narrower field steps one tile at a time`() {
        val moved = banded.stepDown(reading(WeatherField.CONDITIONS))
        assertEquals(
            listOf(
                ModuleKey.Location,
                reading(WeatherField.TEMPERATURE),
                reading(WeatherField.WIND),
                reading(WeatherField.CONDITIONS),
                ModuleKey.Forecast,
            ),
            moved.visible.map { it.module },
        )
    }

    @Test
    fun `a folded full-width field counts as the one cell it rests at`() {
        val moved = banded.setCollapsible(ModuleKey.Forecast, true).stepUp(ModuleKey.Forecast)
        assertEquals(
            listOf(
                ModuleKey.Location,
                reading(WeatherField.TEMPERATURE),
                reading(WeatherField.CONDITIONS),
                ModuleKey.Forecast,
                reading(WeatherField.WIND),
            ),
            moved.visible.map { it.module },
        )
    }

    @Test
    fun `normalized appends missing fields as hidden and drops duplicates`() {
        val partial = listOf(ModuleSetting(reading(WeatherField.WIND), visible = true))
        val config = ViewConfig.normalized(partial)
        assertEquals(ModuleKey.catalog.size, config.items.size)
        assertEquals(reading(WeatherField.WIND), config.items.first().module)
        assertTrue(config.items.first().visible)
        // Everything else present and hidden.
        assertFalse(config.items.first { it.module == reading(WeatherField.TEMPERATURE) }.visible)
    }

    @Test
    fun `normalized puts a missing module directly after the partner it names`() {
        // Humidity moved to the top by the user, in a list from before dew
        // point existed.
        val stored =
            listOf(
                ModuleSetting(reading(WeatherField.HUMIDITY), visible = true),
                ModuleSetting(reading(WeatherField.TEMPERATURE), visible = true),
                ModuleSetting(ModuleKey.Forecast, visible = true),
            )
        val config = ViewConfig.normalized(stored)
        val modules = config.items.map { it.module }
        assertEquals(
            listOf(
                reading(WeatherField.HUMIDITY),
                reading(WeatherField.DEW_POINT),
                reading(WeatherField.TEMPERATURE),
                reading(WeatherField.FEELS_LIKE),
                ModuleKey.Forecast,
            ),
            modules.take(5),
        )
        // A module with no partner still goes to the end, and a pair that is
        // new together arrives together.
        assertEquals(listOf(ModuleKey.Sun, ModuleKey.VsYesterday, ModuleKey.VsTomorrow), modules.takeLast(3))
        // What was stored keeps its order, and the glance with it.
        assertEquals(stored, config.items.filter { it.visible })
    }

    @Test
    fun `a module's partner comes before it in the catalog`() {
        // normalized places a module after its partner in one pass over the
        // catalog, so the partner has to be in the list by then.
        ModuleKey.catalog.forEachIndexed { index, module ->
            val partner = module.placedAfter ?: return@forEachIndexed
            assertTrue(ModuleKey.catalog.indexOf(partner) in 0 until index, "$partner must precede $module")
        }
        assertEquals(ModuleKey.VsYesterday, ModuleKey.VsTomorrow.placedAfter)
    }

    @Test
    fun `render projects the visible modules, in order, with their sizes`() {
        // location, temp, conditions, wind and the forecast visible, in catalog order
        val config = ViewConfig.DEFAULT.toggle(reading(WeatherField.WIND))
        val rendered = config.render(snapshot, conventions = Conventions.US)
        assertEquals(ModuleContent.Location(snapshot.locationLabel), rendered.modules.first().content)
        assertEquals(
            listOf("72°", "Mostly Clear", "Calm"),
            rendered.modules.mapNotNull { (it.content as? ModuleContent.Reading)?.text },
        )
        assertEquals(
            listOf(ModuleSize(4, 1), ModuleSize(4, 2), ModuleSize(2, 1), ModuleSize(1, 1), ModuleSize(4, 4)),
            rendered.modules.map { it.size },
        )
        // The forecast is a module like the others: last in a fresh config,
        // carrying the framing and data it was handed rather than a string.
        val forecast = rendered.modules.last()
        assertEquals(ModuleKey.Forecast, forecast.module)
        assertEquals(ForecastMode.DEFAULT, (forecast.content as ModuleContent.Forecast).mode)
    }

    @Test
    fun `render shows an em-dash for an enabled but empty module`() {
        val rendered = ViewConfig.DEFAULT.render(snapshot.copy(temperatureF = null), conventions = Conventions.US)
        val temperature = rendered.modules.first { it.module == reading(WeatherField.TEMPERATURE) }
        assertEquals("—", (temperature.content as ModuleContent.Reading).text)
    }

    @Test
    fun `sun days ship at two and clamp to one through fourteen`() {
        assertEquals(2, ViewConfig.DEFAULT.sunDays)
        assertEquals(14, ViewConfig.DEFAULT.setSunDays(14).sunDays)
        assertEquals(14, ViewConfig.DEFAULT.setSunDays(40).sunDays)
        assertEquals(1, ViewConfig.DEFAULT.setSunDays(0).sunDays)
        // The render hands the tile only as many rows as the setting says,
        // from however many were computed: the slider never recomputes.
        val computed = (0 until 14).map { SunDay(LocalDate(2026, 6, 24).plus(it, DateTimeUnit.DAY), null, null) }
        val five =
            ViewConfig.DEFAULT.toggle(ModuleKey.Sun).setSunDays(5)
                .render(snapshot, computed, TimeZone.of("UTC"), conventions = Conventions.US)
        val sun = five.modules.first { it.module == ModuleKey.Sun }.content as ModuleContent.Sun
        assertEquals(computed.take(5), sun.days)
    }

    @Test
    fun `the sun module carries the days rather than a formatted string`() {
        // The tile decides how much of the table it can draw at its width, so
        // the projection hands it the days themselves — flattening here is
        // exactly what would lose the two-day distinction.
        val days = listOf(SunDay(LocalDate(2026, 6, 24), null, null))
        val config = ViewConfig.DEFAULT.toggle(ModuleKey.Sun)
        val zone = TimeZone.of("America/New_York")
        val sun =
            config
                .render(snapshot, days, zone, conventions = Conventions.US)
                .modules
                .first { it.module == ModuleKey.Sun }
        // The zone travels WITH the days: they are instants, and the same
        // sunrise formats as a different clock time depending where you ask.
        assertEquals(ModuleContent.Sun(days, zone), sun.content)
        // Full width and two rows by default: that is the size the table needs.
        assertEquals(ModuleSize(4, 2), sun.size)
    }

    @Test
    fun `fields ship at their default sizes and resize changes one field only`() {
        assertEquals(
            ModuleSize(4, 2),
            ViewConfig.DEFAULT.items.first {
                it.module == reading(WeatherField.TEMPERATURE)
            }.size,
        )
        // The hero down to a single cell: the ask that started the lattice.
        val resized = ViewConfig.DEFAULT.resize(reading(WeatherField.TEMPERATURE), ModuleSize.CELL)
        assertEquals(
            ModuleSize.CELL,
            resized.items.first { it.module == reading(WeatherField.TEMPERATURE) }.size,
        )
        assertEquals(
            ModuleSize(2, 1),
            resized.items.first { it.module == reading(WeatherField.CONDITIONS) }.size,
        )
    }

    @Test
    fun `resize stops at the module's own minimum and at the lattice`() {
        // Conditions and Vs. yesterday reach a single cell.
        val conditions = ViewConfig.DEFAULT.resize(reading(WeatherField.CONDITIONS), ModuleSize(1, 1))
        assertEquals(ModuleSize.CELL, conditions.items.first { it.module == reading(WeatherField.CONDITIONS) }.size)
        val vs = ViewConfig.DEFAULT.resize(ModuleKey.VsYesterday, ModuleSize(1, 1))
        assertEquals(ModuleSize.CELL, vs.items.first { it.module == ModuleKey.VsYesterday }.size)
        // Sun needs its pair side by side.
        val sun = ViewConfig.DEFAULT.resize(ModuleKey.Sun, ModuleSize(1, 3))
        assertEquals(ModuleSize(2, 3), sun.items.first { it.module == ModuleKey.Sun }.size)
        // And nothing outgrows the grid.
        val huge = ViewConfig.DEFAULT.resize(reading(WeatherField.WIND), ModuleSize(9, 9))
        assertEquals(
            ModuleSize(ModuleSize.COLUMNS, ModuleSize.MAX_ROWS),
            huge.items.first { it.module == reading(WeatherField.WIND) }.size,
        )
    }

    @Test
    fun `every module ships at or above its own minimum`() {
        // A default below the floor would be a tile the codec clamps the
        // moment it is written back — a config that cannot round-trip.
        ModuleKey.catalog.forEach { module ->
            assertTrue(module.defaultSize.fits(module.minSize)) {
                "${module.key} default ${module.defaultSize} vs min ${module.minSize}"
            }
        }
    }

    @Test
    fun `the place's name moves and resizes like any other module`() {
        val config =
            ViewConfig.DEFAULT
                .resize(ModuleKey.Location, ModuleSize(2, 1))
                .moveVisible(ModuleKey.Location, 2)
        assertEquals(
            listOf(
                reading(WeatherField.TEMPERATURE),
                reading(WeatherField.CONDITIONS),
                ModuleKey.Location,
                ModuleKey.Forecast,
            ),
            config.visible.map { it.module },
        )
        assertEquals(ModuleSize(2, 1), config.items.first { it.module == ModuleKey.Location }.size)
        // Down to a cell, and no further.
        val cell = config.resize(ModuleKey.Location, ModuleSize(0, 0))
        assertEquals(ModuleSize.CELL, cell.items.first { it.module == ModuleKey.Location }.size)
        assertEquals(cell, ViewConfigCodec.decode(ViewConfigCodec.encode(cell)))
    }

    @Test
    fun `moveVisible lands a field at the requested visible slot`() {
        // location, temp, conditions, wind, forecast visible; precipitation, pressure
        // and sun hidden between them.
        val config = ViewConfig.DEFAULT.toggle(reading(WeatherField.WIND))
        val moved = config.moveVisible(reading(WeatherField.TEMPERATURE), 3)
        assertEquals(
            listOf(
                ModuleKey.Location,
                reading(WeatherField.CONDITIONS),
                reading(WeatherField.WIND),
                reading(WeatherField.TEMPERATURE),
                ModuleKey.Forecast,
            ),
            moved.visible.map { it.module },
        )
        // Hidden fields are still present exactly once each.
        assertEquals(ModuleKey.catalog.size, moved.items.size)
    }

    @Test
    fun `moveVisible clamps out-of-range targets and ignores hidden fields`() {
        val config = ViewConfig.DEFAULT // location, temp, conditions, forecast visible
        // Past the end clamps to the last slot.
        val toEnd = config.moveVisible(reading(WeatherField.TEMPERATURE), 99)
        assertEquals(
            listOf(
                ModuleKey.Location,
                reading(WeatherField.CONDITIONS),
                ModuleKey.Forecast,
                reading(WeatherField.TEMPERATURE),
            ),
            toEnd.visible.map { it.module },
        )
        // A hidden field has no slot on the grid to move to.
        assertEquals(config, config.moveVisible(reading(WeatherField.PRESSURE), 0))
        // Same slot is a no-op.
        assertEquals(config, config.moveVisible(reading(WeatherField.TEMPERATURE), 1))
    }

    @Test
    fun `the shipped default shows an hourly forecast, and hiding it keeps the framing`() {
        assertTrue(ViewConfig.DEFAULT.shows(ModuleKey.Forecast))
        assertEquals(ForecastMode.HOURLY, ViewConfig.DEFAULT.defaultForecastMode)
        // Turning the module off is not the same as forgetting the choice: it
        // must reopen the way the user left it.
        val hidden = ViewConfig.DEFAULT.setDefaultForecastMode(ForecastMode.DAILY).toggle(ModuleKey.Forecast)
        assertFalse(hidden.shows(ModuleKey.Forecast))
        assertEquals(ForecastMode.DAILY, hidden.defaultForecastMode)
    }

    @Test
    fun `the forecast is movable and resizable like any module, down to two by two`() {
        // The ask: every tile carries the same interaction. So the forecast
        // moves in the visible order and resizes, floored where a forecast
        // stops being one (two hour tiles under a header).
        val moved = ViewConfig.DEFAULT.moveVisible(ModuleKey.Forecast, 0)
        assertEquals(ModuleKey.Forecast, moved.visible.first().module)
        val squeezed = ViewConfig.DEFAULT.resize(ModuleKey.Forecast, ModuleSize.CELL)
        assertEquals(ModuleSize(2, 2), squeezed.items.first { it.module == ModuleKey.Forecast }.size)
    }

    @Test
    fun `hourly hours ship at a day and clamp to the range`() {
        assertEquals(24, ViewConfig.DEFAULT.hourlyHours)
        assertEquals(168, ViewConfig.DEFAULT.setHourlyHours(999).hourlyHours)
        assertEquals(4, ViewConfig.DEFAULT.setHourlyHours(0).hourlyHours)
        assertEquals(48, ViewConfig.DEFAULT.setHourlyHours(48).hourlyHours)
        // …and the rendered forecast carries the setting to the tile.
        val rendered = ViewConfig.DEFAULT.setHourlyHours(48).render(snapshot, conventions = Conventions.US)
        val forecast = rendered.modules.last().content as ModuleContent.Forecast
        assertEquals(48, forecast.hourlyHours)
    }

    @Test
    fun `forecast elements ship as chance and conditions, toggle one at a time, and reach the tile`() {
        assertEquals(
            setOf(ForecastElement.PRECIP_CHANCE, ForecastElement.CONDITIONS),
            ViewConfig.DEFAULT.forecastElements,
        )
        val bare =
            ViewConfig.DEFAULT
                .toggleForecastElement(ForecastElement.CONDITIONS)
                .toggleForecastElement(ForecastElement.PRECIP_CHANCE)
        assertEquals(emptySet<ForecastElement>(), bare.forecastElements)
        val windy = bare.toggleForecastElement(ForecastElement.WIND)
        assertEquals(setOf(ForecastElement.WIND), windy.forecastElements)
        val forecast =
            windy.render(snapshot, conventions = Conventions.US).modules.last().content as ModuleContent.Forecast
        assertEquals(setOf(ForecastElement.WIND), forecast.elements)
    }

    @Test
    fun `times read in the phone's clock by default, and the place's on request`() {
        assertEquals(TimesIn.DEVICE, ViewConfig.DEFAULT.timesIn)
        assertEquals(TimesIn.PLACE, ViewConfig.DEFAULT.setTimesIn(TimesIn.PLACE).timesIn)
    }

    @Test
    fun `daily days ship at a week and clamp to one through nine`() {
        assertEquals(7, ViewConfig.DEFAULT.dailyDays)
        // Up to nine: NWS's seven, then MET Norway's two. A fourteen stored
        // before the cap came down clamps too.
        assertEquals(9, ViewConfig.DEFAULT.setDailyDays(9).dailyDays)
        assertEquals(9, ViewConfig.DEFAULT.setDailyDays(14).dailyDays)
        assertEquals(9, ViewConfig.DEFAULT.setDailyDays(40).dailyDays)
        assertEquals(1, ViewConfig.DEFAULT.setDailyDays(0).dailyDays)
        val rendered = ViewConfig.DEFAULT.setDailyDays(3).render(snapshot, conventions = Conventions.US)
        val forecast = rendered.modules.last().content as ModuleContent.Forecast
        assertEquals(3, forecast.dailyDays)
    }

    @Test
    fun `tap-for-details ships on and is a plain switch`() {
        assertTrue(ViewConfig.DEFAULT.tapForDetails)
        assertFalse(ViewConfig.DEFAULT.setTapForDetails(false).tapForDetails)
    }

    @Test
    fun `the default config ships at the comfortable density`() {
        assertEquals(Density.COMFORTABLE, ViewConfig.DEFAULT.density)
    }

    @Test
    fun `field edits preserve the chosen density`() {
        // Density and field layout are independent axes — editing one must not
        // reset the other.
        val config =
            ViewConfig.DEFAULT
                .setDensity(Density.SPACIOUS)
                .toggle(reading(WeatherField.WIND))
                .stepUp(reading(WeatherField.WIND))
        assertEquals(Density.SPACIOUS, config.density)
    }

    @Test
    fun `showingOnly leaves one module visible and keeps every other setting`() {
        val config =
            ViewConfig.DEFAULT.relabel(ModuleKey.Reading(WeatherField.WIND), "Breeze").setDensity(Density.COMPACT)
        val only = config.showingOnly(ModuleKey.Sun)
        assertEquals(listOf(ModuleKey.Sun), only.visible.map { it.module })
        assertEquals(ModuleKey.catalog.size, only.items.size)
        assertEquals("Breeze", only.items.first { it.module == ModuleKey.Reading(WeatherField.WIND) }.label)
        assertEquals(Density.COMPACT, only.density)
    }

    @Test
    fun `only a non-numeric module can be made collapsible`() {
        // Every module but a numeric reading folds: the phrase, the table,
        // the forecast grid and the two comparisons. Conditions, Vs.
        // yesterday and Vs. tomorrow reach one cell and stay foldable all
        // the same; a number is made small by resizing it.
        assertEquals(
            listOf(
                reading(WeatherField.CONDITIONS),
                ModuleKey.Sun,
                ModuleKey.Forecast,
                ModuleKey.VsYesterday,
                ModuleKey.VsTomorrow,
            ),
            ModuleKey.catalog.filter { it.canCollapse },
        )
        val folded = ViewConfig.DEFAULT.setCollapsible(reading(WeatherField.CONDITIONS), true)
        assertTrue(folded.items.first { it.module == reading(WeatherField.CONDITIONS) }.collapsible)
        assertFalse(folded.setCollapsible(reading(WeatherField.CONDITIONS), false).items.any { it.collapsible })
        // A number is made small by resizing it; the flag is refused, not
        // stored and ignored.
        val wind = ViewConfig.DEFAULT.setCollapsible(reading(WeatherField.WIND), true)
        assertFalse(wind.items.first { it.module == reading(WeatherField.WIND) }.collapsible)
    }

    @Test
    fun `a collapsible module renders as one cell until it is opened`() {
        val config = ViewConfig.DEFAULT.setCollapsible(ModuleKey.Forecast, true)
        val folded = config.render(snapshot, conventions = Conventions.US).modules.last()
        assertEquals(ModuleKey.Forecast, folded.module)
        assertTrue(folded.collapsed)
        assertTrue(folded.collapsible)
        assertEquals(ModuleSize.CELL, folded.size)
        // The content still travels: opening the tile has nothing to fetch.
        assertTrue(folded.content is ModuleContent.Forecast)
        // Opened for the session, it is its configured self again — and still
        // collapsible, so the tile offers the way back.
        val open =
            config.render(snapshot, conventions = Conventions.US, expanded = setOf(ModuleKey.Forecast)).modules.last()
        assertFalse(open.collapsed)
        assertTrue(open.collapsible)
        assertEquals(ModuleSize(4, 4), open.size)
        // A module that is not collapsible is never collapsed, named or not.
        val temperature = config.render(snapshot, conventions = Conventions.US).modules.first()
        assertFalse(temperature.collapsed)
        assertFalse(temperature.collapsible)
    }

    @Test
    fun `showingOnly never leaves a module collapsible, since a widget has no tap to open it`() {
        val only = ViewConfig.DEFAULT.setCollapsible(ModuleKey.Sun, true).showingOnly(ModuleKey.Sun)
        assertFalse(only.items.any { it.collapsible })
    }
}
