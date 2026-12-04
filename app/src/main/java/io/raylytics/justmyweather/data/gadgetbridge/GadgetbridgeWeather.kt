package io.raylytics.justmyweather.data.gadgetbridge

import io.raylytics.justmyweather.data.WeatherSnapshot
import io.raylytics.justmyweather.data.nws.ForecastPoint
import io.raylytics.justmyweather.data.nws.Units
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlin.time.Instant

/*
 * Builds the JSON Gadgetbridge expects for a weather update, so it can reach a
 * paired watch (here: a Bangle.js 2, whose clock faces read temperature and
 * wind from it).
 *
 * Pure on purpose — snapshot in, string out, no Android types and no clock
 * reads beyond the injected `now`. The Intent side lives in
 * GadgetbridgeBroadcaster; this file is the part worth testing exhaustively,
 * because every field here is a bare number with no unit code attached and a
 * wrong one shows a plausible-looking wrong reading rather than failing.
 *
 * Field names and units are WeatherSpec's, verified 2026-08-02 against
 * WeatherSpec.java and gadgetbridge.org/internals/development/weather-support,
 * and again 2026-12-01 against GenericWeatherReceiver and WeatherSpec.kt:
 *
 *   currentTemp / todayMinTemp / todayMaxTemp  KELVIN (not C, not F)
 *   feelsLikeTemp / dewPoint                   KELVIN
 *   windSpeed                                  KM/H
 *   windDirection                              degrees clockwise from north
 *   currentHumidity / precipProbability        percent
 *   pressure                                   MILLIBARS
 *   visibility                                 METRES
 *   currentConditionCode                       OpenWeatherMap code (see ConditionCodes)
 *   timestamp                                  epoch SECONDS
 *   forecasts[]                                one per day FROM TOMORROW: minTemp, maxTemp
 *                                              (Kelvin), conditionCode, precipProbability,
 *                                              windSpeed, windDirection
 *   hourly[]                                   timestamp (seconds), temp (Kelvin), conditionCode,
 *                                              humidity, windSpeed, windDirection,
 *                                              precipProbability, dewPoint
 *
 * WHAT A MISSING NUMBER MEANS. Gadgetbridge's receiver reads every absent
 * number as zero and forwards it to the watch regardless. For humidity or a
 * chance of rain a zero is merely wrong; for a temperature it is 0 Kelvin,
 * which a watch face draws as about -460 F; for a condition code it is a
 * byte a Bangle.js cannot decode, which loses the whole reply. So a
 * temperature the watch will show and every condition code are never left
 * out: see the fallbacks in [payloadFor] and ConditionCodes.
 */
object GadgetbridgeWeather {
    /** Compact output: this rides in an Intent extra, not a log. */
    private val json = Json

    /**
     * The WeatherJson payload for [snapshot], or null when there is nothing
     * worth sending.
     *
     * Null when the temperature is unknown: temperature is the one field every
     * watch face reads, and a payload without it would replace a good previous
     * reading on the watch with an empty one. Refusing to send leaves the last
     * known value in place, which is the better failure.
     *
     * [now] is injected for deterministic tests and is used only as the
     * timestamp fallback described below.
     */
    fun payloadFor(
        snapshot: WeatherSnapshot,
        /** Today's range and the days and hours ahead; null when the
         * forecast could not be fetched, and the reading goes alone. */
        forecast: WatchForecast? = null,
        now: Instant = Clock.System.now(),
    ): String? {
        val tempF = snapshot.temperatureF ?: return null

        val obj =
            buildJsonObject {
                // Seconds, not millis. Falling back to `now` when the station
                // omitted its timestamp is a deliberate exception to this
                // project's "never substitute the clock for a missing
                // observation time" rule: that rule protects the UI from
                // showing stale data as fresh, whereas here an absent field
                // serialises to 0 and the watch renders 1970 — strictly worse
                // than "about now" for a consumer that keys freshness off it.
                put("timestamp", (snapshot.observedAt ?: now).epochSeconds)
                put("location", snapshot.locationLabel)
                put("currentTemp", kelvin(tempF))

                snapshot.conditions?.takeIf { it.isNotBlank() }?.let { put("currentCondition", it) }
                // Always sent: a missing code breaks the reply on a
                // Bangle.js (ConditionCodes, choice 2). A station with no
                // sky sensor reports no description at all, and then the
                // forecast for the hour in progress is the best account of
                // the sky there is.
                put(
                    "currentConditionCode",
                    openWeatherMapCodeFor(snapshot.conditions)
                        ?: conditionCodeFor(forecast?.hours?.firstOrNull()?.shortForecast),
                )

                snapshot.relativeHumidityPercent?.let { put("currentHumidity", it.roundToInt()) }
                snapshot.windMph?.let { put("windSpeed", Units.mphToKmh(it)) }
                snapshot.windDirectionDegrees?.let { put("windDirection", it.roundToInt()) }
                snapshot.pressureInHg?.let { put("pressure", Units.inchesOfMercuryToMillibars(it)) }
                snapshot.visibilityMi?.let { put("visibility", Units.milesToMeters(it)) }

                // Temperatures a watch draws are always sent (see the file
                // comment). Today's range is the forecast's, widened to hold
                // the current reading: a "rest of the day" high can sit below
                // what the station just reported, and a high under the
                // current temperature reads as a fault. With no forecast the
                // reading stands in for both ends, which is at least true.
                put("todayMaxTemp", kelvin(maxOf(forecast?.todayHighF ?: tempF, tempF)))
                put("todayMinTemp", kelvin(minOf(forecast?.todayLowF ?: tempF, tempF)))
                // Null from the station means it feels like the temperature.
                put("feelsLikeTemp", kelvin(snapshot.feelsLikeF ?: tempF))
                snapshot.dewpointF?.let { put("dewPoint", kelvin(it)) }
                forecast?.todayPrecipPercent?.let { put("precipProbability", it.roundToInt()) }

                forecast?.days?.takeIf { it.isNotEmpty() }?.let { days ->
                    putJsonArray("forecasts") { days.forEach { add(daily(it)) } }
                }
                forecast?.hours?.takeIf { it.isNotEmpty() }?.let { hours ->
                    putJsonArray("hourly") { hours.forEach { add(hourly(it)) } }
                }
            }
        return json.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), obj)
    }

    private fun kelvin(fahrenheit: Double): Int = Units.fahrenheitToKelvin(fahrenheit).roundToInt()

    private fun daily(day: WatchDay) =
        buildJsonObject {
            put("maxTemp", kelvin(day.highF))
            put("minTemp", kelvin(day.lowF))
            put("conditionCode", conditionCodeFor(day.conditions))
            day.precipPercent?.let { put("precipProbability", it.roundToInt()) }
            day.windMph?.let { put("windSpeed", Units.mphToKmh(it)) }
            Units.compassDegrees(day.windDirection)?.let { put("windDirection", it) }
        }

    /** [watchForecast] keeps only hours that carry a temperature. */
    private fun hourly(hour: ForecastPoint) =
        buildJsonObject {
            put("timestamp", hour.startTime.epochSeconds)
            hour.temperatureF?.let { put("temp", kelvin(it)) }
            put("conditionCode", conditionCodeFor(hour.shortForecast))
            hour.relativeHumidityPercent?.let { put("humidity", it.roundToInt()) }
            hour.windMph?.let { put("windSpeed", Units.mphToKmh(it)) }
            Units.compassDegrees(hour.windDirection)?.let { put("windDirection", it) }
            hour.precipProbabilityPercent?.let { put("precipProbability", it.roundToInt()) }
            hour.dewpointF?.let { put("dewPoint", kelvin(it)) }
        }
}
