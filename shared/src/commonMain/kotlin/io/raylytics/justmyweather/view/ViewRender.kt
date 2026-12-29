package io.raylytics.justmyweather.view

import io.raylytics.justmyweather.data.DayComparison
import io.raylytics.justmyweather.data.SunDay
import io.raylytics.justmyweather.data.WeatherSnapshot
import io.raylytics.justmyweather.data.metno.ExtendedDay
import io.raylytics.justmyweather.data.nws.DailyPeriod
import io.raylytics.justmyweather.data.nws.ForecastPoint
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.StringResource

/**
 * What a module actually has to draw.
 *
 * Most modules are one string, and were the only kind until sun times moved
 * onto the grid: sunrise and sunset are a small table, not a value, and
 * flattening them into "next sunrise / next sunset" would have thrown away the
 * reason day rows were chosen in the first place — between sunrise and sunset,
 * "the next sunrise" and "the next sunset" fall on different dates, and a row
 * carrying its own date says which is which without hanging a "tomorrow" off a
 * time.
 *
 * Exhaustive, so a new kind of module forces the tile to decide how it draws.
 */
sealed interface ModuleContent {
    /** A single reading, already formatted ("72°", "Calm", "—"). */
    data class Reading(val text: String) : ModuleContent

    /** The place the weather is for. Drawn with a caret, since a tap on it
     * opens Places rather than a detail sheet. */
    data class Location(val name: String) : ModuleContent

    /**
     * A few short readings in rows, drawn in columns so they line up: a
     * name, then values ("High | 73° | ↑5°"). [text] is the same as one
     * reading, for what speaks or prints it rather than draws it.
     */
    data class Table(
        val rows: List<List<String>>,
        val text: String,
        /** The column of signed changes ("↑5°", "↓3°"), drawn in the rise and
         * fall colours; null for a table with none. */
        val changeColumn: Int? = null,
        /** A short name per row ("H", "L") that stands in for the first
         * column in a one-cell tile; null for a table that drops its names
         * there. */
        val shortNames: List<StringResource>? = null,
    ) : ModuleContent

    /**
     * Sun times, today first, with the zone they are to be read in — the
     * PLACE's, not the device's. The zone travels with the days because they
     * are instants: the same sunrise formats as two different clock times
     * depending on where you ask from, and the answer the user wants is the
     * one local to the place they are looking at.
     *
     * The tile decides how much of this it can show at its width; the days
     * themselves are not the tile's to choose.
     */
    data class Sun(val days: List<SunDay>, val zone: TimeZone) : ModuleContent

    /**
     * The forecast, in the framing the session has chosen: hours and days
     * both travel, because switching the framing must not wait for a fetch,
     * and either list is null until its own first fetch lands. [error] is the
     * shown framing's failure, if any. The zone is the place's, for the same
     * reason as [Sun]: an hour label is a clock face.
     */
    data class Forecast(
        val hours: List<ForecastPoint>?,
        /** [hours] as the Hourly tiles show it: the in-progress hour hidden
         * and the first tile matched to the current reading. The tiles use
         * this; the date-sensitive Daily borrow uses [hours]. Null falls
         * back to [hours]. */
        val stripHours: List<ForecastPoint>? = null,
        val periods: List<DailyPeriod>?,
        val error: String?,
        val mode: ForecastMode,
        val dailyStyle: DailyStyle,
        /** How many of [hours] the Hourly framing shows — the user's setting. */
        val hourlyHours: Int,
        /** How many days the Daily framing shows — the user's setting. */
        val dailyDays: Int,
        /** What each tile shows beside its temperature — the user's setting. */
        val elements: Set<ForecastElement>,
        /** How each tile arranges its zones — the user's setting. */
        val layout: ForecastTileLayout,
        /** The clock the tile's times read in — the user's setting. */
        val zone: TimeZone,
        /** The place's own zone, for what depends on the place's calendar:
         * which hours are "the rest of today". */
        val placeZone: TimeZone,
        /** Days past NWS's reach, from the extended source. */
        val extended: List<ExtendedDay>? = null,
    ) : ModuleContent
}

/**
 * What the screen knows about the forecast, handed to [render] beside the
 * snapshot: the session's framing and each framing's data. Not part of the
 * snapshot because the forecast is a separate fetch with its own failure, and
 * not part of the config because the framing chosen by a tap is session
 * state, not a saved preference.
 */
data class ForecastData(
    val mode: ForecastMode = ForecastMode.DEFAULT,
    val hours: List<ForecastPoint>? = null,
    /** [hours] as the Hourly tiles show it: the in-progress hour hidden and
     * the first tile matched to the current reading. The tiles use this;
     * everything that reasons about dates (the Daily rest-of-today borrow)
     * uses [hours], which keeps the in-progress hour and the forecast's own
     * temperatures. Null falls back to [hours]. */
    val stripHours: List<ForecastPoint>? = null,
    val periods: List<DailyPeriod>? = null,
    val error: String? = null,
    /** The place's zone, whatever clock the screen reads in. */
    val placeZone: TimeZone = TimeZone.currentSystemDefault(),
    val extended: List<ExtendedDay>? = null,
    /** Today's range beside yesterday's and tomorrow's, for the vs.
     * yesterday and vs. tomorrow modules; null until loaded, or when today
     * has no range. */
    val dayComparison: DayComparison? = null,
)

/**
 * A module resolved to what the screen shows: its label, its content, and
 * its footprint on the grid.
 *
 * [collapsed] is the folded form of a [collapsible] module: [size] is then
 * the single cell it rests in, and the tile draws only [label] with a hint to
 * tap. [content] still travels, so opening the tile has nothing to fetch. An
 * open collapsible module carries the control that folds it back.
 */
data class ModuleValue(
    val module: ModuleKey,
    val label: String,
    val size: ModuleSize,
    val content: ModuleContent,
    val collapsible: Boolean = false,
    val collapsed: Boolean = false,
)

/**
 * The glance reduced to render-ready data: the visible modules, in the user's
 * order. Pure, so the mapping from "user's config + latest weather" to "what's
 * on screen" is testable without Compose. There is no special hero slot — a
 * module's prominence is its size, which is the whole idea of the grid.
 */
data class RenderedView(
    val modules: List<ModuleValue>,
)

/**
 * Project a snapshot through the user's config. Missing data renders as "—"
 * rather than vanishing, so an enabled-but-empty module reads as honest
 * absence instead of a layout that silently dropped it.
 *
 * [sunDays] comes in separately because it is not measured at a station: it is
 * worked out on the device from the date and where you are, which is why the
 * sun module keeps working with no signal.
 */
fun ViewConfig.render(
    snapshot: WeatherSnapshot,
    sunDays: List<SunDay> = emptyList(),
    /** Which zone the sun times and forecast hours read in. Defaults to the
     * device's, which is the honest fallback while the place's own zone is
     * unknown. */
    zone: TimeZone = TimeZone.currentSystemDefault(),
    forecast: ForecastData = ForecastData(),
    /** How the readings read: units and all (view/Conventions). */
    conventions: Conventions,
    /** The collapsible modules the user has opened this session. A
     * collapsible module not named here draws folded, at one cell. */
    expanded: Set<ModuleKey> = emptySet(),
): RenderedView =
    RenderedView(
        visible.map { setting ->
            val collapsed = setting.collapsible && setting.module !in expanded
            moduleValue(setting, collapsed, snapshot, sunDays, zone, forecast, conventions)
        },
    )

/**
 * One module as the glance would draw it under this config, whether or not it
 * is shown — Customize's preview, which draws a module while its settings are
 * being chosen, including before it is switched on. Drawn open: the preview is
 * of what the module shows, and a folded module shows only its name.
 *
 * The same mapping [render] uses, so the preview cannot drift from the glance.
 * Null for a module this config does not list.
 */
fun ViewConfig.renderModule(
    module: ModuleKey,
    snapshot: WeatherSnapshot,
    sunDays: List<SunDay> = emptyList(),
    zone: TimeZone = TimeZone.currentSystemDefault(),
    forecast: ForecastData = ForecastData(),
    conventions: Conventions,
): ModuleValue? =
    items.firstOrNull { it.module == module }
        ?.let { moduleValue(it, collapsed = false, snapshot, sunDays, zone, forecast, conventions) }

private fun ViewConfig.moduleValue(
    setting: ModuleSetting,
    collapsed: Boolean,
    snapshot: WeatherSnapshot,
    sunDays: List<SunDay>,
    zone: TimeZone,
    forecast: ForecastData,
    conventions: Conventions,
): ModuleValue =
    ModuleValue(
        module = setting.module,
        label = setting.label,
        size = if (collapsed) ModuleSize.CELL else setting.size,
        collapsible = setting.collapsible,
        collapsed = collapsed,
        content =
            when (val module = setting.module) {
                ModuleKey.Location -> ModuleContent.Location(snapshot.locationLabel)
                is ModuleKey.Reading ->
                    ModuleContent.Reading(module.field.format(snapshot, conventions) ?: "—")
                // The rows were computed to the horizon (SunDays.MAX);
                // the user's setting says how many of them the tile
                // draws, so changing it never recomputes anything.
                ModuleKey.Sun -> ModuleContent.Sun(sunDays.take(this.sunDays), zone)
                ModuleKey.Forecast ->
                    ModuleContent.Forecast(
                        hours = forecast.hours,
                        stripHours = forecast.stripHours,
                        periods = forecast.periods,
                        error = forecast.error,
                        mode = forecast.mode,
                        dailyStyle = dailyStyle,
                        hourlyHours = hourlyHours,
                        dailyDays = dailyDays,
                        elements = forecastElements,
                        layout = forecastTileLayout,
                        zone = zone,
                        placeZone = forecast.placeZone,
                        extended = forecast.extended,
                    )
                ModuleKey.VsYesterday ->
                    dayChangeTable(
                        VsYesterday.rows(forecast.dayComparison, conventions),
                        VsYesterday.format(forecast.dayComparison, conventions),
                    )
                ModuleKey.VsTomorrow ->
                    dayChangeTable(
                        VsTomorrow.rows(forecast.dayComparison, conventions),
                        VsTomorrow.format(forecast.dayComparison, conventions),
                    )
            },
    )

/** The vs. yesterday and vs. tomorrow modules' content: their [rows] as a
 * table, or a single dash while there is no comparison to draw. */
private fun dayChangeTable(rows: List<List<String>>?, text: String): ModuleContent =
    rows?.let {
        ModuleContent.Table(
            rows = it,
            text = text,
            changeColumn = DayChange.CHANGE_COLUMN,
            shortNames = DayChange.shortNames,
        )
    } ?: ModuleContent.Reading("—")
