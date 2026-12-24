package io.raylytics.justmyweather.view

import io.raylytics.justmyweather.data.DayComparison
import io.raylytics.justmyweather.data.DayRange
import io.raylytics.justmyweather.data.StaleStation
import io.raylytics.justmyweather.data.SunDay
import io.raylytics.justmyweather.data.WeatherSnapshot
import io.raylytics.justmyweather.data.nws.DailyPeriod
import io.raylytics.justmyweather.data.nws.ForecastPoint
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Instant

class DetailsTest {
    private val newYork = TimeZone.of("America/New_York")

    private val snapshot =
        WeatherSnapshot(
            locationLabel = "Louisville, KY",
            temperatureF = 93.2,
            conditions = "Mostly Clear",
            windMph = 12.4,
            precipitationIn = 0.0,
            pressureInHg = 29.92,
            observedAt = Instant.parse("2026-09-05T23:00:00Z"),
            relativeHumidityPercent = 58.0,
            windDirectionDegrees = 225.0,
            timeZone = "America/New_York",
            dewpointF = 70.3,
            visibilityMi = 10.0,
        )

    private fun module(field: WeatherField) =
        ModuleValue(ModuleKey.Reading(field), field.defaultLabel, field.defaultSize, ModuleContent.Reading("x"))

    @Test
    fun `a reading opens the whole observation, its own field first`() {
        val detail = Details.ofModule(module(WeatherField.WIND), snapshot, newYork, Conventions.US)!!
        assertEquals("Wind", detail.title)
        // Observed in the zone the SCREEN reads in — the caller's choice, the
        // place's here — not the snapshot's own.
        assertEquals("Observed 7:00 PM · Louisville, KY", detail.subtitle)
        assertEquals(
            "Observed 4:00 PM · Louisville, KY",
            Details
                .ofModule(module(WeatherField.WIND), snapshot, TimeZone.of("America/Los_Angeles"), Conventions.US)!!
                .subtitle,
        )
        assertEquals(
            listOf(
                "Wind", "Temperature", "Feels like", "Conditions", "Precip (last hr)", "Pressure",
                "Humidity", "Dew point", "Visibility",
            ),
            detail.rows.map { it.label },
        )
        // Wind gets the direction the tile has no room for; every other
        // catalog field reads as its tile would.
        assertEquals("12 mph SW", detail.rows.first().value)
        assertEquals("58%", detail.rows.first { it.label == "Humidity" }.value)
        assertEquals("70°", detail.rows.first { it.label == "Dew point" }.value)
        assertEquals("10 mi", detail.rows.first { it.label == "Visibility" }.value)
        assertEquals("93°", detail.rows.first { it.label == "Temperature" }.value)
    }

    @Test
    fun `a value lent by the forecast says so in its row, and in the reading-time sheet`() {
        val lent =
            snapshot.copy(
                conditions = "Rain Showers Likely",
                forecastFields = setOf(WeatherField.HUMIDITY, WeatherField.CONDITIONS),
            )
        val detail = Details.ofModule(module(WeatherField.CONDITIONS), lent, newYork, Conventions.US)!!
        assertEquals("Observed 7:00 PM · Louisville, KY", detail.subtitle, "the reading is still a measurement")
        assertEquals("Rain Showers Likely · forecast", detail.rows.first().value)
        assertEquals("58% · forecast", detail.rows.first { it.label == "Humidity" }.value)
        assertEquals("93°", detail.rows.first { it.label == "Temperature" }.value)

        val times = Details.ofReadingTime(lent.copy(stationId = "KLOU"), "7:00 PM", "25 min ago", "7:20 PM", null)
        assertEquals(
            listOf(
                DetailRow("Observed", "7:00 PM · 25 min ago"),
                DetailRow("Refreshed", "7:20 PM"),
                DetailRow("Station", "KLOU"),
                DetailRow("From the forecast", "Conditions, Humidity"),
                DetailRow("Source", "National Weather Service"),
            ),
            times.rows,
        )
        assertTrue("the forecast for the hour does" in times.body!!)
    }

    @Test
    fun `a reading with nothing behind it still opens, with dashes`() {
        val empty = WeatherSnapshot("Nowhere", null, null, null, null, null, observedAt = null)
        val detail = Details.ofModule(module(WeatherField.TEMPERATURE), empty, newYork, Conventions.US)!!
        assertEquals("Nowhere", detail.subtitle)
        // Precipitation is the one row with words for its absence: a station
        // that does not measure it is the ordinary case, not missing data.
        assertEquals("Not reported", detail.rows.first { it.label == "Precip (last hr)" }.value)
        assertEquals(setOf("—"), detail.rows.filterNot { it.label == "Precip (last hr)" }.map { it.value }.toSet())
    }

    @Test
    fun `the sun opens both days with their daylight`() {
        val days =
            listOf(
                SunDay(
                    LocalDate(2026, 9, 5),
                    Instant.parse("2026-09-05T11:16:00Z"),
                    Instant.parse("2026-09-06T00:06:00Z"),
                ),
                SunDay(LocalDate(2026, 9, 6), null, null),
            )
        val sun = ModuleValue(ModuleKey.Sun, "Sun", ModuleKey.Sun.defaultSize, ModuleContent.Sun(days, newYork))
        val detail = Details.ofModule(sun, snapshot, newYork, Conventions.US)!!
        assertEquals(
            listOf(
                "Sunrise · Sep 5", "Sunset · Sep 5", "Daylight · Sep 5",
                "Sunrise · Sep 6", "Sunset · Sep 6", "Daylight · Sep 6",
            ),
            detail.rows.map { it.label },
        )
        assertEquals(listOf("7:16 AM", "8:06 PM", "12 h 50 min", "—", "—", "—"), detail.rows.map { it.value })
    }

    @Test
    fun `the forecast module itself opens nothing — its hours and days do`() {
        val forecast =
            ModuleValue(
                ModuleKey.Forecast,
                "Forecast",
                ModuleKey.Forecast.defaultSize,
                ModuleContent.Forecast(
                    hours = null,
                    periods = null,
                    error = null,
                    mode = ForecastMode.DEFAULT,
                    dailyStyle = DailyStyle.DEFAULT,
                    hourlyHours = 24,
                    dailyDays = 7,
                    elements = ForecastElement.DEFAULT,
                    layout = ForecastTileLayout.DEFAULT,
                    zone = newYork,
                    placeZone = newYork,
                ),
            )
        assertNull(Details.ofModule(forecast, snapshot, newYork, Conventions.US))
    }

    @Test
    fun `an hour opens every field it carries, in the place's clock`() {
        val hour =
            ForecastPoint(
                startTime = Instant.parse("2026-09-05T22:00:00Z"),
                temperatureF = 93.6,
                windMph = 12.0,
                precipProbabilityPercent = 28.0,
                shortForecast = "Chance Showers And Thunderstorms",
                windDirection = "SW",
                relativeHumidityPercent = 60.0,
                dewpointF = 70.3,
            )
        val detail = Details.ofHour(hour, newYork, Conventions.US)
        assertEquals("6 pm", detail.title)
        assertEquals("Saturday, September 5 · Forecast", detail.subtitle)
        assertEquals(
            listOf(
                "Temperature" to "94°",
                "Chance of precipitation" to "28%",
                "Wind" to "12 mph SW",
                "Humidity" to "60%",
                "Dew point" to "70°",
                "Conditions" to "Chance Showers And Thunderstorms",
            ),
            detail.rows.map { it.label to it.value },
        )
        assertNull(detail.body)
    }

    @Test
    fun `an hour whose tile showed the measured reading keeps the forecast's temperature and names the reading`() {
        // The strip's first tile at 11:20 am: the station read 43 and the
        // forecast for noon says 41. The sheet is the forecast for noon.
        val noon = ForecastPoint(startTime = Instant.parse("2026-12-01T17:00:00Z"), temperatureF = 41.0, windMph = 6.0)
        val detail = Details.ofHour(noon, newYork, Conventions.US, measuredNowF = 43.0)
        assertEquals("Tuesday, December 1 · Forecast", detail.subtitle)
        assertEquals(
            listOf("Temperature" to "41°", "Measured now" to "43°"),
            detail.rows.take(2).map { it.label to it.value },
        )
        // No reading lent to the tile: no such row.
        assertEquals(
            null,
            Details.ofHour(noon, newYork, Conventions.US).rows.firstOrNull { it.label == "Measured now" },
        )
    }

    @Test
    fun `a period opens its fields and NWS's prose`() {
        val night =
            DailyPeriod(
                name = "Friday Night",
                isDaytime = false,
                temperatureF = 70.0,
                shortForecast = "Partly Cloudy",
                precipProbabilityPercent = null,
                windMph = 5.0,
                windDirection = "S",
                detailedForecast = "Partly cloudy, with a low around 70.",
            )
        val detail = Details.ofPeriod(night, Conventions.US)
        assertEquals("Friday Night", detail.title)
        assertEquals("Forecast · night", detail.subtitle)
        assertEquals("Low", detail.rows.first().label)
        assertEquals("—", detail.rows[1].value)
        assertEquals("5 mph S", detail.rows[2].value)
        assertEquals("Partly cloudy, with a low around 70.", detail.body)
    }

    @Test
    fun `wind reads the same way everywhere`() {
        assertEquals("—", Conventions.US.wind(null, "SW"))
        assertEquals("Calm", Conventions.US.wind(0.4, "SW"))
        assertEquals("12 mph", Conventions.US.wind(12.4, null))
        assertEquals("12 mph SW", Conventions.US.wind(12.4, "SW"))
    }

    @Test
    fun `vs yesterday opens its comparison, saying which side was measured`() {
        val comparison =
            DayComparison(
                today = DayRange(LocalDate(2026, 11, 12), 73.0, 55.0),
                yesterday = DayRange(LocalDate(2026, 11, 11), 73.0, 49.0, observed = true),
            )
        val detail = Details.ofVsYesterday("Vs. yesterday", comparison, Conventions.US)
        assertEquals("Nov 12 against Nov 11", detail.subtitle)
        assertEquals(
            listOf(
                DetailRow("High today · forecast", "73°"),
                DetailRow("High yesterday · measured", "73°"),
                DetailRow("High change", "0°"),
                DetailRow("Low today · forecast", "55°"),
                DetailRow("Low yesterday · measured", "49°"),
                DetailRow("Low change", "↑6°"),
            ),
            detail.rows,
        )
        val evening = comparison.copy(today = comparison.today.copy(highF = 70.0), todayHighSoFar = true)
        assertEquals(
            DetailRow("High today · measured so far", "70°"),
            Details.ofVsYesterday("Vs. yesterday", evening, Conventions.US).rows.first(),
        )
        val dipped = comparison.copy(today = comparison.today.copy(lowF = 50.0), todayLowSoFar = true)
        assertEquals(
            DetailRow("Low today · measured so far", "50°"),
            Details.ofVsYesterday("Vs. yesterday", dipped, Conventions.US).rows[3],
        )
        assertEquals("Not available yet", Details.ofVsYesterday("Vs. yesterday", null, Conventions.US).subtitle)
    }

    @Test
    fun `vs tomorrow opens its comparison, tomorrow's forecast against the today on the glance`() {
        val comparison =
            DayComparison(
                today = DayRange(LocalDate(2026, 11, 12), 73.0, 55.0),
                yesterday = null,
                todayHighSoFar = true,
                tomorrow = DayRange(LocalDate(2026, 11, 13), 68.0, 58.0),
            )
        val detail = Details.ofVsTomorrow("Vs. tomorrow", comparison, Conventions.US)
        assertEquals("Nov 13 against Nov 12", detail.subtitle)
        assertEquals(
            listOf(
                DetailRow("High tomorrow · forecast", "68°"),
                DetailRow("High today · measured so far", "73°"),
                DetailRow("High change", "↓5°"),
                DetailRow("Low tomorrow · forecast", "58°"),
                DetailRow("Low today · forecast", "55°"),
                DetailRow("Low change", "↑3°"),
            ),
            detail.rows,
        )
        // No forecast for tomorrow yet: dashes, and still a sheet.
        val none = Details.ofVsTomorrow("Vs. tomorrow", comparison.copy(tomorrow = null), Conventions.US)
        assertEquals("The day after against Nov 12", none.subtitle)
        assertEquals(DetailRow("High tomorrow", "—"), none.rows.first())
        assertEquals(DetailRow("High change", "—"), none.rows[2])
        assertEquals("Not available yet", Details.ofVsTomorrow("Vs. tomorrow", null, Conventions.US).subtitle)
    }

    @Test
    fun `the reading-time sheet gives both times, the station and what each means`() {
        val reading = snapshot.copy(stationId = "KSDF", stationName = "Louisville International Airport")
        val detail = Details.ofReadingTime(reading, "7:00 PM", "25 min ago", "7:20 PM", "5 min ago")
        assertEquals("Reading time", detail.title)
        assertEquals(
            listOf(
                DetailRow("Observed", "7:00 PM · 25 min ago"),
                DetailRow("Refreshed", "7:20 PM · 5 min ago"),
                DetailRow("Station", "Louisville International Airport (KSDF)"),
                DetailRow("Source", "National Weather Service"),
            ),
            detail.rows,
        )
        assertTrue(detail.body!!.startsWith("Observed is when"))
        assertTrue("Refreshed is when" in detail.body!!)
    }

    @Test
    fun `a reading with no station drops the row, and a forecast reading says it is one`() {
        val unnamed = Details.ofReadingTime(snapshot, "7:00 PM", null, null, null)
        assertEquals(listOf("Observed", "Refreshed", "Source"), unnamed.rows.map { it.label })
        assertEquals("—", unnamed.rows[1].value)

        val forecast = snapshot.copy(fromForecast = true)
        val detail = Details.ofReadingTime(forecast, "7:00 PM", null, "7:20 PM", "5 min ago")
        assertEquals(
            listOf(
                DetailRow("Forecast for", "7:00 PM"),
                DetailRow("Refreshed", "7:20 PM · 5 min ago"),
                DetailRow("Source", "MET Norway forecast"),
            ),
            detail.rows,
        )
        assertTrue(detail.body!!.startsWith("No weather station reports here"))
    }

    @Test
    fun `a reading from the next station names the stale nearest one and says why`() {
        val stale = StaleStation("KLOU", "Louisville, Bowman Field", Instant.parse("2026-12-07T05:30:00Z"))
        val reading =
            snapshot.copy(stationId = "KSDF", stationName = "Louisville International Airport", staleStation = stale)
        val detail =
            Details.ofReadingTime(
                reading,
                "9:10 AM",
                "25 min ago",
                "9:35 AM",
                "just now",
                staleStationLastReport = "12:30 AM · 9 hr ago",
            )
        assertEquals(
            listOf(
                DetailRow("Observed", "9:10 AM · 25 min ago"),
                DetailRow("Refreshed", "9:35 AM · just now"),
                DetailRow("Station", "Louisville International Airport (KSDF)"),
                DetailRow("Nearest station", "Louisville, Bowman Field (KLOU)"),
                DetailRow("Its last report", "12:30 AM · 9 hr ago"),
                DetailRow("Source", "National Weather Service"),
            ),
            detail.rows,
        )
        assertTrue(detail.body!!.startsWith("The station nearest this place has no recent report"))
    }

    @Test
    fun `NWS's forecast standing in is called a forecast, with the station it stands in for`() {
        // The station could not be read at all: an id, no name, no time.
        val reading = snapshot.copy(fromForecast = true, staleStation = StaleStation("KLOU"))
        val detail = Details.ofReadingTime(reading, "9:00 AM", null, "9:35 AM", "just now")
        assertEquals(
            listOf(
                DetailRow("Forecast for", "9:00 AM"),
                DetailRow("Refreshed", "9:35 AM · just now"),
                DetailRow("Nearest station", "KLOU"),
                DetailRow("Its last report", "none received"),
                DetailRow("Source", "National Weather Service forecast"),
            ),
            detail.rows,
        )
        assertTrue("not a measurement" in detail.body!!)
        assertFalse("MET Norway" in detail.body!!)
    }
}
