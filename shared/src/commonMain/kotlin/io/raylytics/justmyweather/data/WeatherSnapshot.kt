package io.raylytics.justmyweather.data

import io.raylytics.justmyweather.view.ReadingHeading
import io.raylytics.justmyweather.view.WeatherField
import kotlinx.datetime.TimeZone
import kotlin.time.Instant

/**
 * Everything the UI might show for one place at one moment, already in display
 * units. The home view reads only the fields the user has chosen to surface;
 * the rest are carried so the customization layer can promote them without a
 * re-fetch. This is the single domain object the UI layer depends on — the NWS
 * wire shapes never leak past the repository.
 */
data class WeatherSnapshot(
    val locationLabel: String,
    /** Whole-degree temperature is what people read at a glance. */
    val temperatureF: Double?,
    /** Plain-language conditions from the station ("Mostly Cloudy"). */
    val conditions: String?,
    val windMph: Double?,
    val precipitationIn: Double?,
    val pressureInHg: Double?,
    /** When the reading was taken; null when the station omitted it. */
    val observedAt: Instant?,
    /**
     * First carried for the Gadgetbridge export (WeatherSpec has a field for
     * it, and sending 0 for an unknown humidity would render as a confident
     * "0%" on the watch); a glance module since 0.4.1. Null when not reported.
     */
    val relativeHumidityPercent: Double? = null,
    /** Wind bearing in degrees clockwise from true north, 0–360. */
    val windDirectionDegrees: Double? = null,
    /** The station's apparent temperature — heat index or wind chill,
     * whichever it sent — or null when it feels like the temperature. */
    val feelsLikeF: Double? = null,
    val dewpointF: Double? = null,
    /** How far one can see, in statute miles. Null when not reported —
     * always, outside NWS territory: MET Norway's forecast has none. */
    val visibilityMi: Double? = null,
    /**
     * IANA id of the place this reading is FOR, from the NWS point lookup —
     * not the device's zone. Kept as a string so the data layer cannot fail on
     * an id it does not recognise; [zone] does the parsing, safely.
     *
     * Null when unknown (an older cached point, or a lookup that never
     * carried one), and the UI then falls back to the device's zone, which is
     * what the app always did.
     */
    val timeZone: String? = null,
    /**
     * True when no station reported this, and [observedAt] is the start of
     * the hour the reading is FOR: outside NWS territory it is MET Norway's
     * forecast for the current hour, and inside it NWS's own, standing in
     * while the stations near the place are stale ([staleStation]). The
     * glance words its age differently so a forecast never passes for a
     * measurement.
     */
    val fromForecast: Boolean = false,
    /**
     * The values of a station's reading that no station in reach reported,
     * and that are the forecast's for the current hour instead
     * ([StandIn.fillGaps]). The reading as a whole is still a measurement;
     * the detail sheets mark these. Empty for an ordinary reading, and for
     * a [fromForecast] one, which is the forecast throughout.
     */
    val forecastFields: Set<WeatherField> = emptySet(),
    /**
     * When the app fetched this reading, as opposed to [observedAt], when
     * the weather service took it. Set by the repository on every load, and
     * from the saved time for a reading remembered across a restart. Not
     * stored with the snapshot itself: the cache's own save time is it.
     * Null only for a snapshot built outside the repository.
     */
    val fetchedAt: Instant? = null,
    /**
     * The station the reading came from: its identifier ("KNUQ") and name
     * ("Mountain View, Moffett Field"), shown in the reading-time sheet.
     * Null for a forecast reading (no station) and for a reading cached by
     * a build before these existed.
     */
    val stationId: String? = null,
    val stationName: String? = null,
    /**
     * The place's nearest station, when this reading is not its own because
     * its last report had gone stale: the reading is then the next
     * station's ([stationId] names that one) or, with [fromForecast], the
     * forecast for the hour. Null for an ordinary reading. See [StandIn].
     */
    val staleStation: StaleStation? = null,
) {
    /**
     * Whose forecast a [fromForecast] reading is, as named beside it; null
     * for a station's measurement. In NWS territory a forecast only ever
     * stands in for a stale station, and it is NWS's own; everywhere else it
     * is MET Norway's, the only source there.
     */
    val forecastSource: String?
        get() =
            when {
                !fromForecast -> null
                staleStation != null -> ReadingHeading.NWS_SOURCE
                else -> ReadingHeading.FORECAST_SOURCE
            }

    /**
     * The place's zone, or null if unknown or unparseable.
     *
     * Parsed here rather than at construction so a garbage id — a corrupted
     * cache, a zone this JVM has never heard of — costs a fallback to the
     * device's zone instead of taking down the reading it is attached to.
     */
    val zone: TimeZone?
        get() = timeZone?.let { id -> runCatching { TimeZone.of(id) }.getOrNull() }
}
