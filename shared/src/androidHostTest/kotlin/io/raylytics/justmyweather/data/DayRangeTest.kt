package io.raylytics.justmyweather.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.raylytics.justmyweather.data.nws.DailyPeriod
import io.raylytics.justmyweather.data.nws.ObservedTemperature
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import okio.Path.Companion.toOkioPath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.time.Instant

class DayRangeTest {
    private val louisville = TimeZone.of("America/Kentucky/Louisville")
    private val nov11 = LocalDate(2026, 11, 11)
    private val nov10 = LocalDate(2026, 11, 10)
    private val nov12 = LocalDate(2026, 11, 12)

    private fun period(start: String, day: Boolean, temperature: Double?) =
        DailyPeriod(
            name = "",
            startTime = Instant.parse(start),
            isDaytime = day,
            temperatureF = temperature,
            shortForecast = null,
        )

    @Test
    fun `a day period is its date's high and the night after it is its low`() {
        val days =
            DayRanges.fromPeriods(
                listOf(
                    // 6am and 6pm EST: Today and Tonight.
                    period("2026-11-11T11:00:00Z", day = true, 68.0),
                    period("2026-11-11T23:00:00Z", day = false, 41.0),
                    period("2026-11-12T11:00:00Z", day = true, 55.0),
                ),
                louisville,
            )
        assertEquals(listOf(DayRange(nov11, 68.0, 41.0), DayRange(nov12, highF = 55.0)), days)
    }

    @Test
    fun `an overnight period fetched after midnight is the night of the day before`() {
        val days = DayRanges.fromPeriods(listOf(period("2026-11-11T06:00:00Z", day = false, 39.0)), louisville)
        assertEquals(listOf(DayRange(nov10, lowF = 39.0)), days)
    }

    @Test
    fun `a period with no start or no temperature says nothing`() {
        val noStart = DailyPeriod(name = "", isDaytime = true, temperatureF = 70.0, shortForecast = null)
        assertEquals(
            emptyList<DayRange>(),
            DayRanges.fromPeriods(listOf(noStart, period("2026-11-11T11:00:00Z", true, null)), louisville),
        )
    }

    @Test
    fun `a newer forecast replaces values but never erases one with nothing`() {
        val morning = DayRange(nov11, 68.0, 41.0)
        // Evening: NWS no longer lists "Today", only "Tonight".
        assertEquals(DayRange(nov11, 68.0, 43.0), morning.updatedBy(DayRange(nov11, lowF = 43.0)))
    }

    @Test
    fun `the record keeps yesterday, a spare and the days ahead, and compares today with both sides`() {
        val stored = listOf(DayRange(LocalDate(2026, 11, 8), 50.0, 30.0), DayRange(nov10, 63.0, 44.0))
        val merged = DayRangeHistory.merge(stored, listOf(DayRange(nov11, 68.0, 41.0), DayRange(nov12, 55.0)), nov11)
        assertEquals(listOf(nov10, nov11, nov12), merged.map { it.date })
        assertEquals(
            DayComparison(DayRange(nov11, 68.0, 41.0), DayRange(nov10, 63.0, 44.0), tomorrow = DayRange(nov12, 55.0)),
            DayRangeHistory.compare(merged, nov11),
        )
        assertNull(DayRangeHistory.compare(merged, LocalDate(2026, 11, 13)))
        // The last day on record has a yesterday and no tomorrow.
        assertEquals(
            DayComparison(DayRange(nov12, 55.0), DayRange(nov11, 68.0, 41.0)),
            DayRangeHistory.compare(merged, nov12),
        )
    }

    @Test
    fun `a fetch that no longer covers today still compares, from the day it was recorded ahead`(
        @TempDir dir: File,
    ) = runTest {
        // Abroad: MET's fold drops today after the morning, so a midday fetch
        // starts at tomorrow. Today was recorded yesterday, as a day ahead.
        val file = File(dir, "p.preferences_pb")
        val history = DayRangeHistory(PreferenceDataStoreFactory.createWithPath(produceFile = { file.toOkioPath() }))
        history.record("59.91,10.75", listOf(DayRange(nov10, 50.0, 40.0), DayRange(nov11, 47.0, 38.0)), nov10)
        val midday = history.record("59.91,10.75", listOf(DayRange(nov12, 45.0, 36.0)), nov11)
        assertEquals(
            DayComparison(
                today = DayRange(nov11, 47.0, 38.0),
                yesterday = DayRange(nov10, 50.0, 40.0),
                tomorrow = DayRange(nov12, 45.0, 36.0),
            ),
            midday,
        )
    }

    @Test
    fun `recorded days survive in the store and become tomorrow's yesterday`(
        @TempDir dir: File,
    ) = runTest {
        val file = File(dir, "p.preferences_pb")
        val store = PreferenceDataStoreFactory.createWithPath(produceFile = { file.toOkioPath() })
        val history = DayRangeHistory(store)
        val first = history.record("38.25,-85.76", listOf(DayRange(nov10, 63.0, 44.0)), nov10)
        assertEquals(DayComparison(DayRange(nov10, 63.0, 44.0), null), first)
        val next = history.record("38.25,-85.76", listOf(DayRange(nov11, 68.0, 41.0)), nov11)
        assertEquals(DayComparison(DayRange(nov11, 68.0, 41.0), DayRange(nov10, 63.0, 44.0)), next)
        // Another place has its own record.
        assertEquals(
            DayComparison(DayRange(nov11, 50.0), null),
            history.record("40.71,-74.01", listOf(DayRange(nov11, 50.0)), nov11),
        )
    }

    /** One reading an hour across [date] in Louisville, local hours [hours],
     * warmest at 3pm and coolest at 6am. */
    private fun hourly(date: LocalDate, hours: IntRange = 0..23): List<ObservedTemperature> =
        hours.map { hour ->
            val at = LocalDateTime(date, LocalTime(hour, 0)).toInstant(louisville)
            val f = when (hour) {
                15 -> 73.0
                6 -> 49.0
                else -> 60.0
            }
            ObservedTemperature(at, f)
        }

    @Test
    fun `a station's day is its warmest and coolest reading, in the place's calendar`() {
        // The evening before and the morning after, in UTC terms inside the
        // fetch, must not count: only Nov 11 local.
        val readings =
            hourly(nov11) +
                ObservedTemperature(Instant.parse("2026-11-11T04:30:00Z"), 99.0) +
                ObservedTemperature(Instant.parse("2026-11-12T05:30:00Z"), 10.0)
        assertEquals(
            DayRange(nov11, 73.0, 49.0, observed = true),
            DayRanges.fromObservations(readings, nov11, louisville),
        )
    }

    @Test
    fun `a station that covered too little of the day says nothing`() {
        assertNull(DayRanges.fromObservations(hourly(nov11, 6..20), nov11, louisville))
        assertNull(DayRanges.fromObservations(emptyList(), nov11, louisville))
    }

    @Test
    fun `what was measured outranks any forecast for the day, and only a measurement replaces it`() {
        val measured = DayRange(nov10, 73.0, 49.0, observed = true)
        val forecast = DayRange(nov10, 70.0, 45.0)
        assertEquals(measured, forecast.updatedBy(measured))
        assertEquals(measured, measured.updatedBy(DayRange(nov10, lowF = 44.0)))
        val remeasured = DayRange(nov10, 74.0, 48.0, observed = true)
        assertEquals(remeasured, measured.updatedBy(remeasured))
    }

    @Test
    fun `the record knows a measured day once it holds one`(
        @TempDir dir: File,
    ) = runTest {
        val store = PreferenceDataStoreFactory.createWithPath(produceFile = {
            File(dir, "o.preferences_pb").toOkioPath()
        })
        val history = DayRangeHistory(store)
        assertFalse(history.hasObserved("k", nov10))
        history.record("k", listOf(DayRange(nov10, 70.0, 45.0)), nov11)
        assertFalse(history.hasObserved("k", nov10), "a forecast is not a measurement")
        val measured = DayRange(nov10, 73.0, 49.0, observed = true)
        val compared = history.record("k", listOf(DayRange(nov11, 68.0, 41.0), measured), nov11)
        assertTrue(history.hasObserved("k", nov10))
        assertEquals(measured, compared?.yesterday)
    }

    private fun at(time: String, temperature: Double) = ObservedTemperature(Instant.parse(time), temperature)

    @Test
    fun `what the station measured so far is the warmest and coolest report, and the latest time`() {
        // Louisville is five hours behind UTC in November: 09:00Z is 4am.
        val soFar =
            MeasuredSoFar.of(
                nov11,
                listOf(at("2026-11-11T09:00:00Z", 48.0), at("2026-11-11T05:00:00Z", 55.0)),
                louisville,
            )
        assertEquals(
            MeasuredSoFar(
                nov11,
                highF = 55.0,
                lowF = 48.0,
                through = Instant.parse("2026-11-11T09:00:00Z"),
                hours = setOf(0, 4),
            ),
            soFar,
        )
        assertNull(MeasuredSoFar.of(nov11, emptyList(), louisville), "no reports, nothing measured")
        // Later reports only ever stretch it, and none leaves it as it was.
        assertEquals(
            MeasuredSoFar(
                nov11,
                highF = 55.0,
                lowF = 41.0,
                through = Instant.parse("2026-11-11T15:00:00Z"),
                hours = setOf(0, 3, 4, 10),
            ),
            soFar!!.add(listOf(at("2026-11-11T08:00:00Z", 50.0), at("2026-11-11T15:00:00Z", 41.0)), louisville),
        )
        assertEquals(soFar, soFar.add(emptyList(), louisville))
    }

    @Test
    fun `a high the day has already passed outranks the forecast for the hours left`() {
        // A day that started at 55 and cools: by the afternoon the forecast
        // high is about the temperature at the time.
        val falling = DayComparison(DayRange(nov11, 38.0, 28.0), DayRange(nov10, 67.0, 52.0, observed = true))
        val soFar = MeasuredSoFar(nov11, highF = 55.4, lowF = 36.0, through = Instant.parse("2026-11-11T21:00:00Z"))
        val measured = falling.withMeasured(soFar)
        assertEquals(DayRange(nov11, 55.4, 28.0), measured.today)
        assertTrue(measured.todayHighSoFar)
        assertFalse(measured.todayLowSoFar, "tonight's forecast low is still colder than anything measured")
        assertEquals(falling.yesterday, measured.yesterday)
    }

    @Test
    fun `a low the day has already dipped to outranks tonight's forecast`() {
        val morning = DayComparison(DayRange(nov11, 60.0, 41.0), null)
        val soFar = MeasuredSoFar(nov11, highF = 44.0, lowF = 33.0, through = Instant.parse("2026-11-11T13:00:00Z"))
        val measured = morning.withMeasured(soFar)
        assertEquals(DayRange(nov11, 60.0, 33.0), measured.today, "the forecast high is still ahead and stands")
        assertFalse(measured.todayHighSoFar)
        assertTrue(measured.todayLowSoFar)
    }

    @Test
    fun `a forecast with no value takes the measured one, and nothing measured changes nothing`() {
        val evening = DayComparison(DayRange(nov11, lowF = 41.0), null)
        val soFar = MeasuredSoFar(nov11, highF = 70.0, lowF = 50.0, through = Instant.parse("2026-11-12T01:00:00Z"))
        assertEquals(DayRange(nov11, 70.0, 41.0), evening.withMeasured(soFar).today)
        assertTrue(evening.withMeasured(soFar).todayHighSoFar)
        assertEquals(evening, evening.withMeasured(null))
        assertEquals(evening, evening.withMeasured(soFar.copy(date = nov10)), "another day's readings say nothing")
    }

    @Test
    fun `once the high is in, a forecast the day never reached gives way to what was measured`() {
        // Forecast 68, and the day peaked at 64.
        val evening = DayComparison(DayRange(nov11, 68.0, 41.0), DayRange(nov10, 63.0, 44.0))
        val soFar = MeasuredSoFar(nov11, highF = 64.0, lowF = 47.0, through = Instant.parse("2026-11-11T23:00:00Z"))
        assertEquals(DayRange(nov11, 68.0, 41.0), evening.withMeasured(soFar).today, "still ahead: the forecast stands")
        val settled = evening.copy(tomorrow = DayRange(nov12, 60.0, 40.0)).withMeasured(soFar, highIsIn = true)
        assertEquals(DayRange(nov11, 64.0, 41.0), settled.today, "tonight's low is still ahead and stands")
        assertTrue(settled.todayHighSoFar)
        assertFalse(settled.todayLowSoFar)
        assertEquals(DayRange(nov12, 60.0, 40.0), settled.tomorrow, "tomorrow is a forecast and is left alone")
        assertEquals(evening, evening.withMeasured(null, highIsIn = true), "nothing measured, nothing to go by")
    }

    @Test
    fun `the measured high stands only when the station reported through most of the hours so far`() {
        fun reportedIn(hours: Iterable<Int>) =
            MeasuredSoFar(nov11, 64.0, 47.0, Instant.parse("2026-11-11T23:00:00Z"), hours.toSet())
        // 7pm: nineteen hours are over, and three quarters of them is 14.25.
        assertTrue(reportedIn(0..18).covers(hoursOver = 19))
        assertTrue(reportedIn(0..14).covers(hoursOver = 19), "fifteen of nineteen")
        assertFalse(reportedIn(0..13).covers(hoursOver = 19), "fourteen of nineteen: silent since 2pm")
        assertFalse(reportedIn(12..18).covers(hoursOver = 19), "a station that came up at noon")
        // The hour in progress has no report yet, and is not asked for one.
        assertTrue(reportedIn((0..14) + 19).covers(hoursOver = 19))
        assertFalse(reportedIn((0..13) + 19).covers(hoursOver = 19), "a report in the hour under way is not coverage")
        assertFalse(reportedIn(emptyList()).covers(hoursOver = 0), "just after midnight nothing is over")
    }

    @Test
    fun `the codec round-trips and survives garbage`() {
        val history = mapOf("38.25,-85.76" to listOf(DayRange(nov10, 63.0, null), DayRange(nov11, 68.0, 41.0)))
        assertEquals(history, DayRangeHistoryCodec.decode(DayRangeHistoryCodec.encode(history)))
        // A forecast day writes no `observed` field, so a record written
        // before the field existed reads and writes back the same bytes.
        assertFalse("observed" in DayRangeHistoryCodec.encode(history))
        val measured = mapOf("k" to listOf(DayRange(nov10, 73.0, 49.0, observed = true)))
        assertEquals(measured, DayRangeHistoryCodec.decode(DayRangeHistoryCodec.encode(measured)))
        assertEquals(emptyMap<String, List<DayRange>>(), DayRangeHistoryCodec.decode("{not json"))
        assertEquals(emptyMap<String, List<DayRange>>(), DayRangeHistoryCodec.decode(null))
        // A day with an unreadable date is dropped; its neighbours stay.
        assertEquals(
            mapOf("k" to listOf(DayRange(nov11, highF = 68.0))),
            DayRangeHistoryCodec.decode(
                """{"k":[{"date":"yesterday"},{"date":"2026-11-11","highF":68.0,"extra":1}]}""",
            ),
        )
    }
}
