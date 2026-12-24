package io.raylytics.justmyweather.data.nws

import kotlin.math.abs
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * The nearest station's reading, with what it does not report taken from the
 * stations behind it.
 *
 * The nearest station is often a backyard one (a CWOP station like
 * Mountain View's AW020): temperature, wind and humidity, but no sky
 * description, visibility or rain gauge, so those modules would read "—"
 * for good. The readings it has stay its own; only its gaps are filled, each
 * from the nearest [backups] station (nearest first) that reports it, and
 * only from a reading that is recent and taken near the same time. What no
 * station in reach reports is left for the forecast for the hour
 * (`StandIn.fillGaps`).
 *
 * Two values are then completed by NWS's own conventions rather than left
 * blank: a full station that describes the sky and reports nothing falling
 * leaves the hour's precipitation out when none fell, so that is 0; and a
 * station sends a heat index or wind chill only outside the range where
 * they apply, so with neither, it feels like the air temperature.
 */
object ObservationFill {
    /** A backup reading further than this from the nearest one's is not
     * the same moment's weather. */
    private val MAX_SKEW = 2.hours

    /**
     * A backup reading older than this, by the clock, lends nothing. A
     * borrowed value shows under the nearest station's time, so it has to
     * be weather from about now: an hourly station's latest report is at
     * most an hour old plus the minutes NWS takes to publish it, and one
     * older than this has missed a report. (Louisville, 2026-12-10: a
     * station last heard at 8:35 PM could lend its "Cloudy" to a 9:53 PM
     * reading fetched at 10:32 PM, while it rained.)
     */
    val MAX_AGE = 90.minutes

    /** Whether [observation] has a gap the stations behind it could fill. */
    fun hasGaps(observation: CurrentObservation): Boolean =
        observation.conditions == null ||
            observation.visibilityMi == null ||
            observation.pressureInHg == null ||
            observation.relativeHumidityPercent == null ||
            observation.dewpointF == null ||
            observation.windMph == null ||
            observation.temperatureF == null ||
            (observation.precipitationIn == null && !observation.reportsNoWeather)

    fun fill(primary: CurrentObservation, backups: List<CurrentObservation>, now: Instant): CurrentObservation {
        val usable =
            backups.filter { b ->
                val at = b.observedAt ?: return@filter false
                if (now - at > MAX_AGE) return@filter false
                val ref = primary.observedAt ?: return@filter true
                abs((at - ref).inWholeSeconds) <= MAX_SKEW.inWholeSeconds
            }

        fun <T> first(pick: (CurrentObservation) -> T?): T? = usable.firstNotNullOfOrNull(pick)
        // Temperature and feels-like travel together: NWS works a heat index
        // or wind chill out from a station's own temperature and wind, so
        // another station's would sit wrong beside this one's air. Only when
        // the nearest station has no temperature are both borrowed, from the
        // same station.
        val warmth = if (primary.temperatureF != null) primary else usable.firstOrNull { it.temperatureF != null }
        // Likewise precipitation, and "dry", are only believed from the
        // station whose sky is shown (or the nearest one): another station's
        // gauge or clear hour says nothing about rain this one's description
        // reports.
        val sky = if (primary.conditions != null) primary else usable.firstOrNull { it.conditions != null }
        // A wind's speed and direction are one measurement. A direction
        // borrowed for this station's own speed would point a wind it did
        // not report: a variable wind has a speed and no direction, a calm
        // one has neither. So both come from the station that has the speed.
        val wind = if (primary.windMph != null) primary else usable.firstOrNull { it.windMph != null }
        val filled =
            primary.copy(
                temperatureF = warmth?.temperatureF,
                feelsLikeF = warmth?.let { it.feelsLikeF ?: it.temperatureF },
                conditions = sky?.conditions,
                visibilityMi = primary.visibilityMi ?: first { it.visibilityMi },
                pressureInHg = primary.pressureInHg ?: first { it.pressureInHg },
                relativeHumidityPercent = primary.relativeHumidityPercent ?: first { it.relativeHumidityPercent },
                dewpointF = primary.dewpointF ?: first { it.dewpointF },
                windMph = wind?.windMph,
                windDirectionDegrees = wind?.windDirectionDegrees,
                // Rain, measured or inferred, comes from the same station as
                // the sky it sits beside, never a third one's gauge.
                precipitationIn = primary.precipitationIn ?: sky?.precipitationIn,
            )
        val dry = primary.reportsNoWeather || sky?.reportsNoWeather == true
        return filled.copy(precipitationIn = filled.precipitationIn ?: if (dry) 0.0 else null)
    }
}
