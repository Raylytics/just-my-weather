package io.raylytics.justmyweather.data.gadgetbridge

import io.raylytics.justmyweather.data.metno.ExtendedDay
import io.raylytics.justmyweather.data.nws.DailyPeriod
import io.raylytics.justmyweather.data.nws.ForecastPoint
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import kotlin.time.Instant

/**
 * The watch's list of days is positional and starts at TOMORROW, so the
 * question in every case below is the same: which rows are today, and is the
 * first row after them really tomorrow. Times are Central (UTC-6 in December).
 */
class WatchForecastTest {
    private val zone = TimeZone.of("America/Chicago")

    private fun day(name: String, start: String, temp: Double, pop: Double? = null) =
        DailyPeriod(
            name = name,
            startTime = Instant.parse(start),
            isDaytime = true,
            temperatureF = temp,
            shortForecast = "Sunny",
            precipProbabilityPercent = pop,
        )

    private fun night(name: String, start: String, temp: Double, pop: Double? = null) =
        DailyPeriod(
            name = name,
            startTime = Instant.parse(start),
            isDaytime = false,
            temperatureF = temp,
            shortForecast = "Clear",
            precipProbabilityPercent = pop,
        )

    private fun hour(start: String, temp: Double?) = ForecastPoint(Instant.parse(start), temp, windMph = 5.0)

    @Test
    fun `by day, today is the first row and the list starts at tomorrow`() {
        val periods =
            listOf(
                day("Today", "2026-12-01T12:00:00Z", 58.0, pop = 20.0),
                night("Tonight", "2026-12-02T00:00:00Z", 41.0, pop = 40.0),
                day("Wednesday", "2026-12-02T12:00:00Z", 61.0),
                night("Wednesday Night", "2026-12-03T00:00:00Z", 44.0),
            )
        val f = watchForecast(periods, null, null, zone, Instant.parse("2026-12-01T17:30:00Z"))
        assertEquals(58.0, f.todayHighF)
        assertEquals(41.0, f.todayLowF)
        assertEquals(40.0, f.todayPrecipPercent, "the wetter half")
        assertEquals(listOf(61.0 to 44.0), f.days.map { it.highF to it.lowF })
    }

    @Test
    fun `in the evening, Tonight is still today and borrows its high from the hours left`() {
        val periods =
            listOf(
                night("Tonight", "2026-12-02T00:00:00Z", 41.0),
                day("Wednesday", "2026-12-02T12:00:00Z", 61.0),
                night("Wednesday Night", "2026-12-03T00:00:00Z", 44.0),
                // The evening forecast's last day: an afternoon with no night.
                day("Thursday", "2026-12-03T12:00:00Z", 63.0),
            )
        val hours = listOf(hour("2026-12-02T01:00:00Z", 50.0), hour("2026-12-02T02:00:00Z", 48.0))
        val f = watchForecast(periods, hours, null, zone, Instant.parse("2026-12-02T01:10:00Z")) // 7:10 pm on the 1st
        assertEquals(50.0, f.todayHighF)
        assertEquals(41.0, f.todayLowF)
        // Wednesday is whole; Thursday has no low, so the list ends before it
        // rather than sending a day whose low would draw as 0 Kelvin.
        assertEquals(listOf(61.0 to 44.0), f.days.map { it.highF to it.lowF })
    }

    @Test
    fun `after midnight, Overnight and today's own periods are one day`() {
        val periods =
            listOf(
                night("Overnight", "2026-12-02T07:00:00Z", 39.0), // 1 am on the 2nd
                day("Wednesday", "2026-12-02T12:00:00Z", 61.0),
                night("Wednesday Night", "2026-12-03T00:00:00Z", 44.0),
                day("Thursday", "2026-12-03T12:00:00Z", 63.0),
                night("Thursday Night", "2026-12-04T00:00:00Z", 46.0),
            )
        val f = watchForecast(periods, null, null, zone, Instant.parse("2026-12-02T07:30:00Z"))
        assertEquals(61.0, f.todayHighF)
        assertEquals(39.0, f.todayLowF, "the colder of the two lows that fall today")
        assertEquals(listOf(63.0 to 46.0), f.days.map { it.highF to it.lowF }, "tomorrow, not today again")
    }

    @Test
    fun `a gap in the dates ends the list`() {
        val periods =
            listOf(
                day("Today", "2026-12-01T12:00:00Z", 58.0),
                night("Tonight", "2026-12-02T00:00:00Z", 41.0),
                // Wednesday is missing.
                day("Thursday", "2026-12-03T12:00:00Z", 63.0),
                night("Thursday Night", "2026-12-04T00:00:00Z", 46.0),
            )
        val f = watchForecast(periods, null, null, zone, Instant.parse("2026-12-01T17:30:00Z"))
        assertEquals(emptyList<WatchDay>(), f.days)
    }

    @Test
    fun `abroad, the days are MET Norway's`() {
        val london = TimeZone.of("Europe/London")

        fun met(date: String, high: Double, low: Double) =
            ExtendedDay(
                date = LocalDate.parse(date),
                highF = high,
                lowF = low,
                precipChancePercent = 30.0,
                conditions = "Rain",
                windMph = 9.0,
                windDirection = "SW",
            )
        val f =
            watchForecast(
                periods = emptyList(),
                hours = null,
                extended = listOf(met("2026-12-01", 48.0, 40.0), met("2026-12-02", 50.0, 42.0)),
                zone = london,
                now = Instant.parse("2026-12-01T09:00:00Z"),
            )
        assertEquals(48.0, f.todayHighF)
        assertEquals(40.0, f.todayLowF)
        assertEquals(listOf(WatchDay(50.0, 42.0, "Rain", 30.0, 9.0, "SW")), f.days)
    }

    @Test
    fun `hours start at the one in progress and stop where the temperatures do`() {
        val hours =
            listOf(
                hour("2026-12-01T16:00:00Z", 50.0), // over by 17:30
                hour("2026-12-01T17:00:00Z", 52.0), // in progress
                hour("2026-12-01T18:00:00Z", 54.0),
                hour("2026-12-01T19:00:00Z", null),
                hour("2026-12-01T20:00:00Z", 55.0),
            )
        val f = watchForecast(null, hours, null, zone, Instant.parse("2026-12-01T17:30:00Z"))
        assertEquals(listOf(52.0, 54.0), f.hours.map { it.temperatureF })
    }

    @Test
    fun `with nothing fetched there is nothing to say, and that is not an error`() {
        val f = watchForecast(null, null, null, zone, Instant.parse("2026-12-01T17:30:00Z"))
        assertNull(f.todayHighF)
        assertNull(f.todayLowF)
        assertEquals(emptyList<WatchDay>(), f.days)
        assertEquals(emptyList<ForecastPoint>(), f.hours)
    }
}
