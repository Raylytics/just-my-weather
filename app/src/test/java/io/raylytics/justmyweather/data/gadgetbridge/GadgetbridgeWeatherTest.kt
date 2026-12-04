package io.raylytics.justmyweather.data.gadgetbridge

import io.raylytics.justmyweather.data.WeatherSnapshot
import io.raylytics.justmyweather.data.nws.ForecastPoint
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Instant

/**
 * Every field in this payload is a bare number with no unit code attached, so
 * a wrong conversion shows a plausible-looking wrong reading on the watch
 * rather than failing. These tests assert the units explicitly.
 */
class GadgetbridgeWeatherTest {
    private val now = Instant.parse("2026-08-02T18:00:00Z")
    private val observed = Instant.parse("2026-08-02T17:45:00Z")

    private fun snapshot(
        temperatureF: Double? = 72.0,
        conditions: String? = "Mostly Cloudy",
        windMph: Double? = 10.0,
        humidity: Double? = 64.0,
        windDir: Double? = 210.0,
        observedAt: Instant? = observed,
    ) = WeatherSnapshot(
        locationLabel = "Louisville, KY",
        temperatureF = temperatureF,
        conditions = conditions,
        windMph = windMph,
        precipitationIn = null,
        pressureInHg = null,
        observedAt = observedAt,
        relativeHumidityPercent = humidity,
        windDirectionDegrees = windDir,
    )

    private fun fields(json: String?) = Json.parseToJsonElement(json!!).jsonObject

    @Test
    fun `temperature is Kelvin, not Fahrenheit or Celsius`() {
        val f = fields(GadgetbridgeWeather.payloadFor(snapshot(), now = now))
        // 72F = 22.2C = 295.4K. Guards against shipping 72 or 22.
        assertEquals(295, f["currentTemp"]!!.jsonPrimitive.content.toInt())
    }

    @Test
    fun `wind speed is km per hour, not mph`() {
        val f = fields(GadgetbridgeWeather.payloadFor(snapshot(windMph = 10.0), now = now))
        assertEquals(16.09344, f["windSpeed"]!!.jsonPrimitive.content.toDouble(), 1e-5)
    }

    @Test
    fun `timestamp is epoch seconds from the observation, not millis`() {
        val f = fields(GadgetbridgeWeather.payloadFor(snapshot(), now = now))
        assertEquals(observed.epochSeconds, f["timestamp"]!!.jsonPrimitive.content.toLong())
    }

    @Test
    fun `timestamp falls back to now when the station omitted one`() {
        // Deliberate exception to the app's "never substitute the clock" rule:
        // an absent field serialises to 0 and the watch renders 1970.
        val f = fields(GadgetbridgeWeather.payloadFor(snapshot(observedAt = null), now = now))
        assertEquals(now.epochSeconds, f["timestamp"]!!.jsonPrimitive.content.toLong())
    }

    @Test
    fun `condition text and mapped OWM code both travel`() {
        val f = fields(GadgetbridgeWeather.payloadFor(snapshot(), now = now))
        assertEquals("Mostly Cloudy", f["currentCondition"]!!.jsonPrimitive.content)
        assertEquals(803, f["currentConditionCode"]!!.jsonPrimitive.content.toInt())
    }

    @Test
    fun `humidity and wind direction are carried through`() {
        val f = fields(GadgetbridgeWeather.payloadFor(snapshot(), now = now))
        assertEquals(64, f["currentHumidity"]!!.jsonPrimitive.content.toInt())
        assertEquals(210, f["windDirection"]!!.jsonPrimitive.content.toInt())
    }

    @Test
    fun `unknown fields are omitted rather than sent as zero`() {
        // A watch reading 0% humidity or a 1970 timestamp would present
        // absence as a confident measurement.
        val json = GadgetbridgeWeather.payloadFor(snapshot(humidity = null, windDir = null, windMph = null), now = now)
        val f = fields(json)
        assertFalse(f.containsKey("currentHumidity"))
        assertFalse(f.containsKey("windDirection"))
        assertFalse(f.containsKey("windSpeed"))
        // The fields we do know are still present.
        assertTrue(f.containsKey("currentTemp"))
    }

    @Test
    fun `an unmapped condition keeps the text and still carries a code`() {
        // Gadgetbridge reads a missing code as 0 and its Bangle.js link then
        // sends byte 255, which the watch's weather library cannot look up:
        // the whole reply fails to decode. So a code always travels.
        val f = fields(GadgetbridgeWeather.payloadFor(snapshot(conditions = "Blowing Widgets"), now = now))
        assertEquals("Blowing Widgets", f["currentCondition"]!!.jsonPrimitive.content)
        assertEquals(UNKNOWN_CONDITION_CODE, int(f, "currentConditionCode"))
    }

    @Test
    fun `a station with no sky description borrows the code of the hour in progress`() {
        val ahead = WatchForecast(null, null, null, emptyList(), listOf(hour("Light Snow")))
        val f = fields(GadgetbridgeWeather.payloadFor(snapshot(conditions = null), ahead, now))
        assertFalse(f.containsKey("currentCondition"))
        assertEquals(600, int(f, "currentConditionCode"))
    }

    @Test
    fun `every hour and day carries a code, mapped or not`() {
        val ahead =
            WatchForecast(
                todayHighF = null,
                todayLowF = null,
                todayPrecipPercent = null,
                days =
                    listOf(
                        WatchDay(50.0, 30.0, "Blowing Widgets", null, null, null),
                        WatchDay(50.0, 30.0, null, null, null, null),
                    ),
                hours = listOf(hour("Blowing Widgets"), hour(null)),
            )
        val f = fields(GadgetbridgeWeather.payloadFor(snapshot(), ahead, now))
        f["hourly"]!!.jsonArray.forEach { assertEquals(UNKNOWN_CONDITION_CODE, int(it.jsonObject, "conditionCode")) }
        f["forecasts"]!!.jsonArray.forEach { assertEquals(UNKNOWN_CONDITION_CODE, int(it.jsonObject, "conditionCode")) }
    }

    private fun hour(shortForecast: String?) =
        ForecastPoint(
            startTime = now,
            temperatureF = 30.0,
            windMph = null,
            precipProbabilityPercent = null,
            shortForecast = shortForecast,
        )

    @Test
    fun `no temperature means no payload at all`() {
        // Sending a templess payload would blank out a good previous reading
        // on the watch; refusing leaves the last known value in place.
        assertNull(GadgetbridgeWeather.payloadFor(snapshot(temperatureF = null), now = now))
    }

    @Test
    fun `location label travels verbatim`() {
        val f = fields(GadgetbridgeWeather.payloadFor(snapshot(), now = now))
        assertEquals("Louisville, KY", f["location"]!!.jsonPrimitive.content)
    }

    // --- What the forecast adds, and what stands in when there is none ---

    private fun int(f: JsonObject, name: String) = f[name]!!.jsonPrimitive.content.toInt()

    @Test
    fun `with no forecast, the reading stands in for today's range and for feels-like`() {
        // Gadgetbridge reads a missing temperature as 0 Kelvin and a watch
        // face draws that as about -460 F, so these three are never left out.
        val f = fields(GadgetbridgeWeather.payloadFor(snapshot(), now = now))
        assertEquals(295, int(f, "todayMaxTemp"))
        assertEquals(295, int(f, "todayMinTemp"))
        assertEquals(295, int(f, "feelsLikeTemp"))
        assertFalse(f.containsKey("forecasts"))
        assertFalse(f.containsKey("hourly"))
    }

    @Test
    fun `today's range is the forecast's, widened to hold the current reading`() {
        val range =
            WatchForecast(
                todayHighF = 80.0,
                todayLowF = 60.0,
                todayPrecipPercent = 35.4,
                days = emptyList(),
                hours = emptyList(),
            )
        val f = fields(GadgetbridgeWeather.payloadFor(snapshot(temperatureF = 72.0), range, now))
        assertEquals(300, int(f, "todayMaxTemp")) // 80F
        assertEquals(289, int(f, "todayMinTemp")) // 60F
        assertEquals(35, int(f, "precipProbability"))

        // An evening "rest of the day" high below the reading, and a morning
        // colder than tonight's forecast low: the reading is in today's range.
        val narrow = range.copy(todayHighF = 70.0, todayLowF = 75.0)
        val g = fields(GadgetbridgeWeather.payloadFor(snapshot(temperatureF = 72.0), narrow, now))
        assertEquals(295, int(g, "todayMaxTemp"))
        assertEquals(295, int(g, "todayMinTemp"))
    }

    @Test
    fun `the days and hours ahead travel in WeatherSpec's units`() {
        val ahead =
            WatchForecast(
                todayHighF = 80.0,
                todayLowF = 60.0,
                todayPrecipPercent = null,
                days =
                    listOf(
                        WatchDay(
                            highF = 86.0,
                            lowF = 68.0,
                            conditions = "Mostly Cloudy",
                            precipPercent = 20.0,
                            windMph = 10.0,
                            windDirection = "SW",
                        ),
                    ),
                hours =
                    listOf(
                        ForecastPoint(
                            startTime = Instant.parse("2026-08-02T18:00:00Z"),
                            temperatureF = 77.0,
                            windMph = 10.0,
                            precipProbabilityPercent = 15.0,
                            shortForecast = "Mostly Cloudy",
                            windDirection = "N",
                            relativeHumidityPercent = 55.0,
                            dewpointF = 59.0,
                        ),
                    ),
            )
        val f = fields(GadgetbridgeWeather.payloadFor(snapshot(), ahead, now))

        val day = f["forecasts"]!!.jsonArray.single().jsonObject
        assertEquals(303, int(day, "maxTemp")) // 86F
        assertEquals(293, int(day, "minTemp")) // 68F
        assertEquals(803, int(day, "conditionCode"))
        assertEquals(20, int(day, "precipProbability"))
        assertEquals(16.09344, day["windSpeed"]!!.jsonPrimitive.content.toDouble(), 1e-5)
        assertEquals(225, int(day, "windDirection"))

        val hour = f["hourly"]!!.jsonArray.single().jsonObject
        val start = Instant.parse("2026-08-02T18:00:00Z").epochSeconds
        assertEquals(start, hour["timestamp"]!!.jsonPrimitive.content.toLong())
        assertEquals(298, int(hour, "temp")) // 77F
        assertEquals(55, int(hour, "humidity"))
        assertEquals(0, int(hour, "windDirection"))
        assertEquals(15, int(hour, "precipProbability"))
        assertEquals(288, int(hour, "dewPoint")) // 59F
    }

    @Test
    fun `pressure is millibars and visibility metres`() {
        val reading = snapshot().copy(pressureInHg = 29.92, visibilityMi = 10.0, feelsLikeF = 75.0, dewpointF = 59.0)
        val f = fields(GadgetbridgeWeather.payloadFor(reading, now = now))
        assertEquals(1013.2, f["pressure"]!!.jsonPrimitive.content.toDouble(), 0.1)
        assertEquals(16093.44, f["visibility"]!!.jsonPrimitive.content.toDouble(), 0.01)
        assertEquals(297, int(f, "feelsLikeTemp")) // 75F
        assertEquals(288, int(f, "dewPoint"))
    }
}
