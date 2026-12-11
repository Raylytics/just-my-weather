package io.raylytics.justmyweather.data

import io.raylytics.justmyweather.data.nws.CurrentObservation
import io.raylytics.justmyweather.data.nws.ForecastPoint
import io.raylytics.justmyweather.data.nws.Units
import io.raylytics.justmyweather.view.WeatherField
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/**
 * The nearest station, when the reading shown is not its own: its last
 * report was too old to pass for the weather now, or it could not be read at
 * all. The reading then comes from the next station still reporting, or from
 * the forecast for the hour ([StandIn]); this is what lets the app say so.
 */
data class StaleStation(
    /** The station's identifier ("KLOU"). */
    val id: String,
    /** Its name, when NWS gave one. */
    val name: String? = null,
    /** When it last reported, as far as the app knows; null when it could
     * not be read or sent no time. */
    val lastReportAt: Instant? = null,
)

/**
 * What stands in for a reading that has gone stale.
 *
 * A station's latest observation is only "now" while the station keeps
 * reporting. One that goes quiet (an outage: Louisville's Bowman Field
 * stopped at 12:30 one night and the glance still showed its 52° at 8:30
 * the next morning, against a forecast of 38°) leaves a number that looks
 * current and is not. So a reading older than [STALE_AFTER] gives way: to
 * the next station that is still reporting, and failing that to the forecast
 * for the current hour, marked as a forecast so it never passes for a
 * measurement.
 *
 * Pure: the repository and the glance both ask here, with their own clock.
 */
object StandIn {
    /**
     * How old a station's last report may be before it stops counting as
     * the weather now. Most stations report hourly and NWS publishes each
     * report some minutes late, so a healthy station's latest reading can be
     * well over an hour old; two hours means it has missed a report.
     */
    val STALE_AFTER: Duration = 2.hours

    /**
     * Whether a reading taken at [at] is too old at [now] to show as
     * current. A reading with no time is not judged: there is nothing to
     * measure its age by, and it reads as a bare "Observed".
     */
    fun isStale(at: Instant?, now: Instant): Boolean = at != null && now - at > STALE_AFTER

    /**
     * The first of [stations] (nearest first) that can take a stale
     * station's place: reporting recently, with a time and a temperature.
     */
    fun liveStation(stations: List<CurrentObservation>, now: Instant): CurrentObservation? =
        stations.firstOrNull { it.observedAt != null && !isStale(it.observedAt, now) && it.temperatureF != null }

    /**
     * [snapshot], or, when it has gone stale, the forecast for the hour
     * [now] falls in ([ofHour]), standing in for the station that took it.
     *
     * Unchanged when the reading is still current, when [hours] holds no
     * temperature for the current hour, and when [hours] is null. A forecast
     * reading left standing rolls on to the current hour the same way.
     */
    fun forHour(snapshot: WeatherSnapshot, hours: List<ForecastPoint>?, now: Instant): WeatherSnapshot {
        if (!isStale(snapshot.observedAt, now)) return snapshot
        val hour = currentHour(hours, now) ?: return snapshot
        val station =
            snapshot.staleStation
                ?: snapshot.stationId?.takeIf { !snapshot.fromForecast }
                    ?.let { StaleStation(it, snapshot.stationName, snapshot.observedAt) }
        return ofHour(snapshot, hour, station)
    }

    /**
     * [hour]'s forecast as the reading for [snapshot]'s place, in place of
     * the station [standsInFor].
     *
     * It carries only what the hourly forecast states. Pressure, visibility,
     * the hour's rain and feels-like are left out, never kept from the
     * reading it replaces: a measurement from hours ago beside a forecast
     * for this hour would pass as part of it. Its time is the start of the
     * hour it is FOR. The place, its zone and the fetch time stay.
     */
    fun ofHour(snapshot: WeatherSnapshot, hour: ForecastPoint, standsInFor: StaleStation?): WeatherSnapshot =
        snapshot.copy(
            temperatureF = hour.temperatureF,
            conditions = hour.shortForecast,
            windMph = hour.windMph,
            windDirectionDegrees = Units.compassDegrees(hour.windDirection)?.toDouble(),
            relativeHumidityPercent = hour.relativeHumidityPercent,
            dewpointF = hour.dewpointF,
            feelsLikeF = null,
            precipitationIn = null,
            pressureInHg = null,
            visibilityMi = null,
            observedAt = hour.startTime,
            fromForecast = true,
            forecastFields = emptySet(),
            stationId = null,
            stationName = null,
            staleStation = standsInFor,
        )

    /**
     * Whether a station's reading lacks a value the hourly forecast could
     * lend it ([fillGaps]). A forecast reading has no such gaps: it already
     * is the forecast.
     */
    fun hasGaps(snapshot: WeatherSnapshot): Boolean =
        !snapshot.fromForecast &&
            (
                snapshot.temperatureF == null ||
                    snapshot.conditions == null ||
                    snapshot.windMph == null ||
                    snapshot.relativeHumidityPercent == null ||
                    snapshot.dewpointF == null
            )

    /**
     * [snapshot], a station's reading, with each value no station in reach
     * reported taken from [hour]'s forecast: the last step of the same path
     * a whole reading takes (nearest station, the stations behind it, the
     * forecast). Every value the station reading has stays its own.
     *
     * The hourly forecast carries temperature, conditions, wind, humidity
     * and dew point; pressure, visibility and the hour's rain are measured
     * or nothing. The reading stays a measurement, with its own time and
     * station, so what was lent is named in
     * [WeatherSnapshot.forecastFields] and the detail sheets say so.
     */
    fun fillGaps(snapshot: WeatherSnapshot, hour: ForecastPoint): WeatherSnapshot {
        if (snapshot.fromForecast) return snapshot
        val conditions = hour.shortForecast?.takeIf { it.isNotBlank() }
        val lent =
            buildSet {
                if (snapshot.temperatureF == null && hour.temperatureF != null) {
                    add(WeatherField.TEMPERATURE)
                    // With no heat index or wind chill, feels-like shows the
                    // temperature, which is then the forecast's too.
                    if (snapshot.feelsLikeF == null) add(WeatherField.FEELS_LIKE)
                }
                if (snapshot.conditions == null && conditions != null) add(WeatherField.CONDITIONS)
                if (snapshot.windMph == null && hour.windMph != null) add(WeatherField.WIND)
                if (snapshot.relativeHumidityPercent == null && hour.relativeHumidityPercent != null) {
                    add(WeatherField.HUMIDITY)
                }
                if (snapshot.dewpointF == null && hour.dewpointF != null) add(WeatherField.DEW_POINT)
            }
        if (lent.isEmpty()) return snapshot
        val wind = WeatherField.WIND in lent
        return snapshot.copy(
            temperatureF = snapshot.temperatureF ?: hour.temperatureF,
            conditions = snapshot.conditions ?: conditions,
            windMph = snapshot.windMph ?: hour.windMph,
            // The direction belongs to the speed it came with.
            windDirectionDegrees =
                if (wind) Units.compassDegrees(hour.windDirection)?.toDouble() else snapshot.windDirectionDegrees,
            relativeHumidityPercent = snapshot.relativeHumidityPercent ?: hour.relativeHumidityPercent,
            dewpointF = snapshot.dewpointF ?: hour.dewpointF,
            forecastFields = lent,
        )
    }

    /** The forecast hour [now] falls in, when it carries a temperature. */
    fun currentHour(hours: List<ForecastPoint>?, now: Instant): ForecastPoint? =
        hours
            ?.filter { it.startTime <= now }
            ?.maxByOrNull { it.startTime }
            ?.takeIf { now - it.startTime < 1.hours && it.temperatureF != null }
}
