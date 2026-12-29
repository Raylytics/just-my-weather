package io.raylytics.justmyweather.view

import io.raylytics.justmyweather.data.DayComparison
import io.raylytics.justmyweather.data.DayRange
import io.raylytics.justmyweather.data.SunDay
import io.raylytics.justmyweather.data.WeatherSnapshot
import io.raylytics.justmyweather.data.nws.DailyPeriod
import io.raylytics.justmyweather.data.nws.ForecastPoint
import io.raylytics.justmyweather.data.nws.Units
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.math.roundToInt

/*
 * What a tap on a tile opens: the whole of what is tracked for that data
 * point, as label/value rows and, where NWS wrote one, a paragraph. A tile
 * shows one reading; the sheet shows the observation it came from, or the
 * hour or day it belongs to, in full.
 *
 * Pure — data in, a Detail out — so the content of every sheet is decided
 * and tested on the JVM, and the composable that draws it only walks rows.
 * The glance tiles do not build these themselves because a module's tile
 * only has its own value; the observation the value came from lives with
 * the screen, which is why [Details.ofModule] takes the snapshot.
 */

/** One sheet: a title, a quieter line under it, rows, and an optional
 * paragraph below the rows. */
data class Detail(
    val title: String,
    val subtitle: String? = null,
    val rows: List<DetailRow> = emptyList(),
    val body: String? = null,
)

data class DetailRow(val label: String, val value: String)

object Details {
    /**
     * The tapped module's detail, or null for one that opens nothing at the
     * module level (the forecast: its hours and days open their own). [zone]
     * is the clock the reading's timestamp reads in — the phone's, or the
     * reading's own; see TimesIn.observedZone for why never the screen's
     * current place.
     *
     * A reading opens the whole OBSERVATION, its own field first: the other
     * readings are the context the number was taken in, and "Temperature 93°"
     * alone is what the tile already said.
     */
    fun ofModule(
        module: ModuleValue,
        snapshot: WeatherSnapshot,
        zone: TimeZone,
        conventions: Conventions,
        /** The vs. yesterday and vs. tomorrow modules' comparison, which
         * their tiles only show the formatted face of. */
        comparison: DayComparison? = null,
    ): Detail? =
        // Vs. yesterday and vs. tomorrow are not observation readings: each
        // opens its own comparison, whatever it is drawn as.
        when (module.module) {
            ModuleKey.VsYesterday -> ofVsYesterday(module.label, comparison, conventions)
            ModuleKey.VsTomorrow -> ofVsTomorrow(module.label, comparison, conventions)
            else ->
                when (val content = module.content) {
                    is ModuleContent.Reading -> ofObservation(module, snapshot, zone, conventions)
                    is ModuleContent.Sun -> ofSun(module.label, content.days, content.zone, conventions)
                    is ModuleContent.Table -> null
                    // A tap on the place opens Places (ModuleGrid).
                    is ModuleContent.Location -> null
                    is ModuleContent.Forecast -> null
                }
        }

    /**
     * Each side of the comparison with where it came from, and the change.
     * The tile can only fit the numbers; the sheet says which are forecast
     * and which were measured, since that decides how far to trust them.
     */
    fun ofVsYesterday(label: String, comparison: DayComparison?, conventions: Conventions): Detail {
        val today = comparison?.today
        val yesterday = comparison?.yesterday
        val changes = VsYesterday.rows(comparison, conventions)
        return Detail(
            title = label,
            subtitle =
                if (today == null) {
                    "Not available yet"
                } else {
                    "${today.date.format(conventions.monthDay)} against " +
                        (yesterday?.date?.format(conventions.monthDay) ?: "the day before")
                },
            rows =
                listOf(
                    DetailRow(
                        "High today${source(today, soFar = comparison?.todayHighSoFar == true)}",
                        conventions.degrees(today?.highF),
                    ),
                    DetailRow("High yesterday${source(yesterday)}", conventions.degrees(yesterday?.highF)),
                    DetailRow("High change", changes?.getOrNull(0)?.getOrNull(2)?.ifEmpty { "—" } ?: "—"),
                    DetailRow(
                        "Low today${source(today, soFar = comparison?.todayLowSoFar == true)}",
                        conventions.degrees(today?.lowF),
                    ),
                    DetailRow("Low yesterday${source(yesterday)}", conventions.degrees(yesterday?.lowF)),
                    DetailRow("Low change", changes?.getOrNull(1)?.getOrNull(2)?.ifEmpty { "—" } ?: "—"),
                ),
            body =
                "Today is the National Weather Service forecast for this place, widened by what the nearest " +
                    "station has measured so far today: a high the day has already passed, or a low it has " +
                    "already dipped to, counts even when the forecast for the hours left says otherwise. " +
                    "From the evening on, the high is what that station measured, when it reported through " +
                    "most of the day. " +
                    "Yesterday is what that station measured, or, where it has no record, the forecast the " +
                    "app kept for it. Outside the US both days are forecasts.",
        )
    }

    /**
     * The vs. tomorrow sheet: tomorrow's forecast beside the today it is
     * measured against, which is the same today the vs. yesterday sheet
     * shows.
     */
    fun ofVsTomorrow(label: String, comparison: DayComparison?, conventions: Conventions): Detail {
        val today = comparison?.today
        val tomorrow = comparison?.tomorrow
        val changes = VsTomorrow.rows(comparison, conventions)
        return Detail(
            title = label,
            subtitle =
                if (today == null) {
                    "Not available yet"
                } else {
                    (tomorrow?.date?.format(conventions.monthDay) ?: "The day after") +
                        " against ${today.date.format(conventions.monthDay)}"
                },
            rows =
                listOf(
                    DetailRow("High tomorrow${source(tomorrow)}", conventions.degrees(tomorrow?.highF)),
                    DetailRow(
                        "High today${source(today, soFar = comparison?.todayHighSoFar == true)}",
                        conventions.degrees(today?.highF),
                    ),
                    DetailRow("High change", changes?.getOrNull(0)?.getOrNull(2)?.ifEmpty { "—" } ?: "—"),
                    DetailRow("Low tomorrow${source(tomorrow)}", conventions.degrees(tomorrow?.lowF)),
                    DetailRow(
                        "Low today${source(today, soFar = comparison?.todayLowSoFar == true)}",
                        conventions.degrees(today?.lowF),
                    ),
                    DetailRow("Low change", changes?.getOrNull(1)?.getOrNull(2)?.ifEmpty { "—" } ?: "—"),
                ),
            body =
                "Tomorrow is the forecast for this place: the National Weather Service's in the US, MET " +
                    "Norway's elsewhere. Each change is how far tomorrow is from today. Today is the same " +
                    "high and low the Vs. yesterday module shows: the forecast, with what the nearest " +
                    "station has measured so far today counted in.",
        )
    }

    /** Where one side of a day comparison came from, for its row's label. */
    private fun source(range: DayRange?, soFar: Boolean = false): String =
        when {
            range == null -> ""
            range.observed -> " · measured"
            soFar -> " · measured so far"
            else -> " · forecast"
        }

    /**
     * What a tap on the line under the reading opens: both times, whichever
     * the line shows, what each means, and where the reading came from. The
     * times arrive formatted, the same strings the line draws, so the sheet
     * and the line cannot disagree. A null time is one the reading lacks.
     */
    fun ofReadingTime(
        snapshot: WeatherSnapshot,
        observedTime: String?,
        observedAge: String?,
        refreshedTime: String?,
        refreshedAge: String?,
        /** When [WeatherSnapshot.staleStation] last reported, formatted
         * ("12:30 AM · 8 hr ago"); null when unknown. */
        staleStationLastReport: String? = null,
    ): Detail {
        fun timeAndAge(time: String?, age: String?) = listOfNotNull(time, age).joinToString(" · ").ifEmpty { "—" }
        val refreshed = DetailRow("Refreshed", timeAndAge(refreshedTime, refreshedAge))
        val refreshedMeaning =
            "Refreshed is when the app last fetched the weather, at your “Update every” interval. " +
                "Settings → Advanced → Reading time chooses which of the two the glance shows."
        // The nearest station, when the reading is not its own (StandIn).
        val stale = snapshot.staleStation
        val nearest =
            stale?.let {
                listOf(
                    DetailRow("Nearest station", stationLabel(it.name, it.id) ?: it.id),
                    DetailRow("Its last report", staleStationLastReport ?: "none received"),
                )
            }.orEmpty()
        if (snapshot.fromForecast && stale != null) {
            return Detail(
                title = "Reading time",
                subtitle = snapshot.locationLabel,
                rows =
                    listOf(DetailRow("Forecast for", observedTime ?: "—"), refreshed) +
                        nearest +
                        DetailRow("Source", "National Weather Service forecast"),
                body =
                    "The weather stations near this place have no recent report, so the reading is the " +
                        "National Weather Service forecast for the hour, not a measurement. A station's " +
                        "reading returns as soon as one reports again. " + refreshedMeaning,
            )
        }
        if (snapshot.fromForecast) {
            return Detail(
                title = "Reading time",
                subtitle = snapshot.locationLabel,
                rows =
                    listOf(
                        DetailRow("Forecast for", observedTime ?: "—"),
                        refreshed,
                        DetailRow("Source", "MET Norway forecast"),
                    ),
                body =
                    "No weather station reports here, so the reading is MET Norway's forecast for the hour, " +
                        "not a measurement. " + refreshedMeaning,
            )
        }
        val station = stationLabel(snapshot.stationName, snapshot.stationId)
        val whose =
            if (stale == null) {
                "Observed is when the weather station nearest this place took the reading. "
            } else {
                "The station nearest this place has no recent report, so the reading is from the next " +
                    "nearest one that is reporting. Observed is when that station took it. "
            }
        return Detail(
            title = "Reading time",
            subtitle = snapshot.locationLabel,
            rows =
                listOfNotNull(
                    DetailRow("Observed", timeAndAge(observedTime, observedAge)),
                    refreshed,
                    station?.let { DetailRow("Station", it) },
                    // The values no station reported (StandIn.fillGaps).
                    WeatherField.entries.filter { it in snapshot.forecastFields }
                        .takeIf { it.isNotEmpty() }
                        ?.let { lent -> DetailRow("From the forecast", lent.joinToString(", ") { it.defaultLabel }) },
                ) + nearest + DetailRow("Source", "National Weather Service"),
            body =
                whose + "Stations report " +
                    "on their own schedule, often hourly, so this time can stay put across several refreshes. " +
                    "When the station leaves a value out, the next nearest stations fill it in, and when " +
                    "none of them has a recent one, the forecast for the hour does. " +
                    refreshedMeaning,
        )
    }

    /** "Louisville, Bowman Field (KLOU)", or whichever half is known. */
    private fun stationLabel(name: String?, id: String?): String? =
        if (name != null && id != null) "$name ($id)" else name ?: id

    private fun ofObservation(
        module: ModuleValue,
        snapshot: WeatherSnapshot,
        zone: TimeZone,
        conventions: Conventions,
    ): Detail {
        val tapped = module.module.field
        val fields = WeatherField.entries.sortedBy { if (it == tapped) 0 else 1 }
        val observed =
            snapshot.observedAt?.let { ReadingHeading.of(snapshot.fromForecast, conventions.clock(it, zone)) }
        val source = snapshot.forecastSource
        return Detail(
            title = module.label,
            subtitle = listOfNotNull(observed, source, snapshot.locationLabel).joinToString(" · "),
            rows =
                buildList {
                    fields.forEach { field ->
                        val value =
                            when (field) {
                                // Wind gets its direction here, which the
                                // tile has no room for.
                                WeatherField.WIND ->
                                    conventions.wind(
                                        snapshot.windMph,
                                        Units.compassPoint(snapshot.windDirectionDegrees),
                                    )
                                else -> field.format(snapshot, conventions) ?: "—"
                            }
                        // A value no station reported is the forecast's for
                        // the hour (StandIn.fillGaps), and says so.
                        val lent = if (field in snapshot.forecastFields) " · forecast" else ""
                        add(DetailRow(field.defaultLabel, value + lent))
                    }
                },
        )
    }

    private fun ofSun(label: String, days: List<SunDay>, zone: TimeZone, conventions: Conventions): Detail =
        Detail(
            title = label,
            subtitle = "Computed for this place",
            rows =
                days.flatMap { day ->
                    val date = day.date.format(conventions.monthDay)
                    listOf(
                        DetailRow("Sunrise · $date", day.sunrise?.let { conventions.clock(it, zone) } ?: "—"),
                        DetailRow("Sunset · $date", day.sunset?.let { conventions.clock(it, zone) } ?: "—"),
                        DetailRow("Daylight · $date", daylight(day)),
                    )
                },
        )

    /**
     * Every field an hour of the forecast carries, in the place's clock.
     *
     * [measuredNowF] is the station's reading, for the one tile of the
     * hourly strip that shows it in place of the forecast's temperature
     * (hourlyStrip). The sheet is headed Forecast, so its Temperature stays
     * the forecast's and the reading gets a row that says what it is: a
     * measurement shown as the forecast for a later hour would be neither.
     */
    fun ofHour(
        hour: ForecastPoint,
        zone: TimeZone,
        conventions: Conventions,
        measuredNowF: Double? = null,
    ): Detail {
        val at = hour.startTime.toLocalDateTime(zone)
        return Detail(
            title = at.format(conventions.hour).lowercase(),
            subtitle = "${at.format(conventions.longDate)} · Forecast",
            rows =
                listOfNotNull(
                    DetailRow("Temperature", conventions.degrees(hour.temperatureF)),
                    measuredNowF?.let { DetailRow("Measured now", conventions.degrees(it)) },
                    DetailRow("Chance of precipitation", hour.precipProbabilityPercent.percent()),
                    DetailRow("Wind", conventions.wind(hour.windMph, hour.windDirection)),
                    DetailRow("Humidity", hour.relativeHumidityPercent.percent()),
                    DetailRow("Dew point", conventions.degrees(hour.dewpointF)),
                    DetailRow("Conditions", hour.shortForecast ?: "—"),
                ),
        )
    }

    /** Every field a half-day period carries, with NWS's prose beneath. */
    fun ofPeriod(period: DailyPeriod, conventions: Conventions): Detail =
        Detail(
            title = period.name,
            subtitle = if (period.isDaytime) "Forecast · day" else "Forecast · night",
            rows =
                listOf(
                    DetailRow(if (period.isDaytime) "High" else "Low", conventions.degrees(period.temperatureF)),
                    DetailRow("Chance of precipitation", period.precipProbabilityPercent.percent()),
                    DetailRow("Wind", conventions.wind(period.windMph, period.windDirection)),
                    DetailRow("Conditions", period.shortForecast ?: "—"),
                ),
            body = period.detailedForecast,
        )

    private fun daylight(day: SunDay): String {
        val rise = day.sunrise ?: return "—"
        val set = day.sunset ?: return "—"
        val minutes = (set - rise).inWholeMinutes
        if (minutes < 0) return "—"
        return "${minutes / 60} h ${minutes % 60} min"
    }
}

/** "28%", or an em-dash. */
fun Double?.percent(): String = this?.let { "${it.roundToInt()}%" } ?: "—"
