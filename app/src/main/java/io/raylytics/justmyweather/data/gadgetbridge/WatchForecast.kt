package io.raylytics.justmyweather.data.gadgetbridge

import io.raylytics.justmyweather.data.metno.ExtendedDay
import io.raylytics.justmyweather.data.nws.DailyPeriod
import io.raylytics.justmyweather.data.nws.ForecastPoint
import io.raylytics.justmyweather.ui.home.DayForecast
import io.raylytics.justmyweather.ui.home.dailyView
import io.raylytics.justmyweather.view.Conventions
import io.raylytics.justmyweather.view.DailyDays
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/**
 * The forecast half of a weather hand-off, in the shape Gadgetbridge's
 * WeatherSpec asks for: today's range beside the current reading, then one
 * entry per day FROM TOMORROW, then the coming hours.
 *
 * Why it exists at all: WeatherSpec has no way to say "unknown". Gadgetbridge
 * reads every missing number as zero and forwards it, and a zero high or low
 * is 0 Kelvin, which a watch face draws as about -460 degrees F. A hand-off
 * that sends only the current reading therefore puts nonsense beside it.
 */
data class WatchForecast(
    /** Null when the forecast has nothing for today; the payload then falls
     * back to the current reading, which is inside today's range by definition. */
    val todayHighF: Double?,
    val todayLowF: Double?,
    /** Today's chance of precipitation, 0-100. */
    val todayPrecipPercent: Double?,
    /** Tomorrow first, consecutive dates, each with both a high and a low. */
    val days: List<WatchDay>,
    /** The hour in progress first, each with a temperature. */
    val hours: List<ForecastPoint>,
)

data class WatchDay(
    val highF: Double,
    val lowF: Double,
    val conditions: String?,
    val precipPercent: Double?,
    val windMph: Double?,
    /** Compass point the wind blows from ("SW"). */
    val windDirection: String?,
)

/** As many days as a Bangle.js is sent (Gadgetbridge's own cap). */
private const val MAX_DAYS = 7

/** As many hours as a Bangle.js is sent. */
private const val MAX_HOURS = 25

/**
 * Fold what the app's own Daily and Hourly views are built from into a
 * [WatchForecast]. Pure: the fetched lists in, the watch's shape out.
 *
 * The days come through [dailyView], the same fold the Daily view draws, so
 * the watch and the app agree: the evening's "Tonight" borrows its high from
 * the hours left, and a place outside NWS gets MET Norway's days.
 *
 * Each day is placed by its DATE in the place's [zone], not by its position.
 * After midnight NWS opens on "Overnight" and then today's own periods, two
 * rows for one date: they are merged into today, and the list after them
 * starts at tomorrow whatever the hour.
 *
 * The days stop at the first gap or the first day missing a high or a low
 * (an evening forecast's last day has no night yet): the list is positional
 * on the watch, so a hole would shift every later day or draw as 0 Kelvin.
 */
fun watchForecast(
    periods: List<DailyPeriod>?,
    hours: List<ForecastPoint>?,
    extended: List<ExtendedDay>?,
    zone: TimeZone,
    now: Instant,
): WatchForecast {
    val today = now.toLocalDateTime(zone).date
    val dated =
        dailyView(periods, hours, extended, DailyDays.NWS_REACH, zone, Conventions.US)
            .orEmpty()
            .mapNotNull { day -> day.date(zone)?.let { it to day } }
    val todays = dated.filter { it.first == today }.map { it.second }

    val days = mutableListOf<WatchDay>()
    var expected = today.plus(1, DateTimeUnit.DAY)
    for ((date, day) in dated.filter { it.first > today }) {
        val high = day.highF
        val low = day.lowF
        if (date != expected || high == null || low == null || days.size == MAX_DAYS) break
        days += WatchDay(high, low, day.shortForecast, day.precipChance, day.windMph, day.windDirection)
        expected = expected.plus(1, DateTimeUnit.DAY)
    }

    return WatchForecast(
        todayHighF = todays.mapNotNull { it.highF }.maxOrNull(),
        todayLowF = todays.mapNotNull { it.lowF }.minOrNull(),
        todayPrecipPercent = todays.mapNotNull { it.precipChance }.maxOrNull(),
        days = days,
        hours =
            hours.orEmpty()
                // An hour is over once the next one has begun.
                .dropWhile { it.startTime + 1.hours <= now }
                .takeWhile { it.temperatureF != null }
                .take(MAX_HOURS),
    )
}

/** The calendar date a day row belongs to in [zone]: MET's own, or the date
 * its first NWS period starts on. Null when NWS left the start time out. */
private fun DayForecast.date(zone: TimeZone): LocalDate? =
    extended?.date ?: (day ?: night)?.startTime?.toLocalDateTime(zone)?.date
