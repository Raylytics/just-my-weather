package io.raylytics.justmyweather.data

import io.raylytics.justmyweather.data.nws.CurrentObservation
import io.raylytics.justmyweather.data.nws.ForecastPoint
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * What stands in for a reading that has gone stale. The morning this exists
 * for: Louisville, 8:35 AM, the nearest station silent since 12:30 AM, its
 * 52° on the glance against a forecast of 38°.
 */
class StandInTest {
    private val now = Instant.parse("2026-12-07T13:35:00Z")
    private val midnightReport = Instant.parse("2026-12-07T05:30:00Z")

    private val stale =
        WeatherSnapshot(
            locationLabel = "Louisville, KY",
            temperatureF = 51.8,
            conditions = "Cloudy",
            windMph = 6.0,
            precipitationIn = 0.02,
            pressureInHg = 29.8,
            observedAt = midnightReport,
            relativeHumidityPercent = 90.0,
            windDirectionDegrees = 180.0,
            feelsLikeF = 51.8,
            dewpointF = 49.0,
            visibilityMi = 10.0,
            timeZone = "America/Kentucky/Louisville",
            stationId = "KLOU",
            stationName = "Louisville, Bowman Field",
        )

    private fun hour(start: String, temperatureF: Double? = 38.0) =
        ForecastPoint(
            startTime = Instant.parse(start),
            temperatureF = temperatureF,
            windMph = 5.0,
            shortForecast = "Mostly Sunny",
            windDirection = "NW",
            relativeHumidityPercent = 70.0,
            dewpointF = 29.0,
        )

    private val hours =
        listOf(hour("2026-12-07T12:00:00Z", 37.0), hour("2026-12-07T13:00:00Z"), hour("2026-12-07T14:00:00Z", 39.0))

    private fun station(id: String, at: Instant?, temperatureF: Double? = 40.0) =
        CurrentObservation(
            observedAt = at,
            temperatureF = temperatureF,
            precipitationIn = null,
            windMph = null,
            pressureInHg = null,
            conditions = null,
            stationId = id,
        )

    @Test
    fun `a reading is stale once it has missed a report, and one with no time is not judged`() {
        assertFalse(StandIn.isStale(now - 80.minutes, now), "an hourly station, just before its next report")
        assertFalse(StandIn.isStale(now - 2.hours, now))
        assertTrue(StandIn.isStale(now - 2.hours - 1.minutes, now))
        assertTrue(StandIn.isStale(midnightReport, now))
        assertFalse(StandIn.isStale(null, now))
        assertFalse(StandIn.isStale(now + 5.minutes, now), "a clock that disagrees is not staleness")
    }

    @Test
    fun `the station that takes over is the nearest one still reporting a temperature`() {
        val silent = station("KLOU", midnightReport)
        val noTemperature = station("AW020", now - 5.minutes, temperatureF = null)
        val noTime = station("KJVY", null)
        val live = station("KSDF", now - 25.minutes)
        val further = station("KBRY", now - 10.minutes)
        assertSame(live, StandIn.liveStation(listOf(silent, noTemperature, noTime, live, further), now))
        assertNull(StandIn.liveStation(listOf(silent, noTemperature, noTime), now))
    }

    @Test
    fun `a stale reading gives way to the forecast for the hour, and says what it stands in for`() {
        val shown = StandIn.forHour(stale, hours, now)
        assertTrue(shown.fromForecast)
        assertEquals(38.0, shown.temperatureF)
        assertEquals("Mostly Sunny", shown.conditions)
        assertEquals(5.0, shown.windMph)
        assertEquals(315.0, shown.windDirectionDegrees)
        assertEquals(70.0, shown.relativeHumidityPercent)
        assertEquals(29.0, shown.dewpointF)
        assertEquals(Instant.parse("2026-12-07T13:00:00Z"), shown.observedAt, "the hour it is FOR")
        assertEquals("NWS", shown.forecastSource)
        assertEquals(StaleStation("KLOU", "Louisville, Bowman Field", midnightReport), shown.staleStation)
        assertNull(shown.stationId, "no station took this reading")
        // The place and its zone are the reading's own.
        assertEquals("Louisville, KY", shown.locationLabel)
        assertEquals("America/Kentucky/Louisville", shown.timeZone)
    }

    @Test
    fun `nothing measured hours ago rides along with the forecast`() {
        val shown = StandIn.forHour(stale, hours, now)
        assertNull(shown.pressureInHg)
        assertNull(shown.visibilityMi)
        assertNull(shown.precipitationIn)
        assertNull(shown.feelsLikeF)
    }

    @Test
    fun `a current reading, and a stale one with no forecast for this hour, are left as they are`() {
        val current = stale.copy(observedAt = now - 20.minutes)
        assertSame(current, StandIn.forHour(current, hours, now))
        assertSame(stale, StandIn.forHour(stale, null, now))
        assertSame(stale, StandIn.forHour(stale, emptyList(), now))
        assertSame(stale, StandIn.forHour(stale, listOf(hour("2026-12-07T11:00:00Z")), now), "that hour is over")
        assertSame(stale, StandIn.forHour(stale, listOf(hour("2026-12-07T14:00:00Z")), now), "not begun yet")
        assertSame(stale, StandIn.forHour(stale, listOf(hour("2026-12-07T13:00:00Z", temperatureF = null)), now))
    }

    @Test
    fun `a forecast reading left standing rolls on to the current hour and keeps its source`() {
        // Abroad the reading is MET Norway's forecast already; offline for a
        // morning, it moves to the hour it now is, still MET's.
        val abroad = stale.copy(fromForecast = true, stationId = null, stationName = null)
        val rolled = StandIn.forHour(abroad, hours, now)
        assertEquals(38.0, rolled.temperatureF)
        assertNull(rolled.staleStation)
        assertEquals("MET Norway", rolled.forecastSource)

        // At home a stand-in rolls on the same way, still naming its station.
        val earlier = StandIn.forHour(stale, hours, now - 30.minutes - 1.hours)
        assertEquals(37.0, earlier.temperatureF)
        val later = StandIn.forHour(earlier, hours, now + 3.hours)
        assertSame(earlier, later, "no hour held for then")
        val next = StandIn.forHour(earlier, hours, now + 45.minutes)
        assertEquals(39.0, next.temperatureF)
        assertEquals("KLOU", next.staleStation?.id)
        assertEquals("NWS", next.forecastSource)
    }
}
