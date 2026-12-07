package io.raylytics.justmyweather.data

import io.raylytics.justmyweather.data.nws.CurrentObservation
import io.raylytics.justmyweather.data.nws.ForecastPoint
import io.raylytics.justmyweather.data.nws.Units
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
            stationId = null,
            stationName = null,
            staleStation = standsInFor,
        )

    /** The forecast hour [now] falls in, when it carries a temperature. */
    fun currentHour(hours: List<ForecastPoint>?, now: Instant): ForecastPoint? =
        hours
            ?.filter { it.startTime <= now }
            ?.maxByOrNull { it.startTime }
            ?.takeIf { now - it.startTime < 1.hours && it.temperatureF != null }
}
