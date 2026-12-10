package io.raylytics.justmyweather.data

import io.raylytics.justmyweather.data.metno.ExtendedDay
import io.raylytics.justmyweather.data.nws.DailyPeriod
import io.raylytics.justmyweather.data.nws.ObservedTemperature
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/**
 * One day's forecast high and low at a place, in °F (canonical, like every
 * stored temperature). Either may be unknown.
 *
 * The "vs. yesterday" and "vs. tomorrow" modules each compare two of these.
 * No free source gives yesterday's forecast after the fact, so the app keeps
 * its own: each day's range is recorded while that day is still in the
 * forecast ([DayRangeHistory]), and tomorrow it is yesterday's.
 */
data class DayRange(
    val date: LocalDate,
    val highF: Double? = null,
    val lowF: Double? = null,
    /** What the station actually measured, not a forecast. Past days only. */
    val observed: Boolean = false,
) {
    /** This range, with anything [newer] knows taking over. The latest
     * forecast for a day is the best one, but a forecast that no longer
     * carries a value (NWS drops "Today" once the evening comes) must not
     * erase the one recorded earlier. What was measured beats any forecast:
     * an "Overnight" period fetched after midnight is still yesterday's, and
     * must not reopen a day the station has already closed. */
    fun updatedBy(newer: DayRange): DayRange =
        when {
            newer.observed -> newer
            observed -> this
            else -> copy(highF = newer.highF ?: highF, lowF = newer.lowF ?: lowF)
        }
}

/**
 * Today's range beside yesterday's and tomorrow's. One value for both
 * modules, so the two tiles side by side cannot disagree about today.
 */
data class DayComparison(
    val today: DayRange,
    val yesterday: DayRange?,
    /** Today's high is the warmest the station has measured so far, not a
     * forecast ([withMeasured]). */
    val todayHighSoFar: Boolean = false,
    /** Today's low is the coolest the station has measured so far. */
    val todayLowSoFar: Boolean = false,
    /** Tomorrow's forecast, for the vs. tomorrow module. */
    val tomorrow: DayRange? = null,
) {
    /**
     * This comparison, with what the station has measured [soFar] today laid
     * over today's forecast.
     *
     * A forecast says what the hours still ahead should bring, not what the
     * day has already done. On a day that starts warm and cools (Louisville,
     * 7 Dec 2026: 55° just after midnight, 36° by the evening) NWS's daytime
     * high follows the falling afternoon down to about the temperature at
     * the time, and by the evening NWS lists no "Today" at all. So a
     * measured value beyond the forecast one takes its place, and fills in
     * for a forecast that has none.
     *
     * While the daytime is still ahead that only ever widens the range: a
     * forecast high the day has not reached yet still stands. Once the high
     * is in ([highIsIn]: the forecast lists no daytime for today any more,
     * and the station reported through enough of the day,
     * [MeasuredSoFar.covers]) the measured high is the day's, also when it
     * fell short of the forecast: a day forecast at 68 that peaked at 64
     * reads 64 that evening, not 68 until tomorrow. The low has no such
     * moment: tonight's forecast low is still ahead until the morning.
     *
     * Unchanged when [soFar] is null or of another day.
     */
    fun withMeasured(soFar: MeasuredSoFar?, highIsIn: Boolean = false): DayComparison {
        if (soFar == null || soFar.date != today.date) return this
        val measuredHigh = highIsIn || (today.highF?.let { soFar.highF > it } ?: true)
        val measuredLow = today.lowF?.let { soFar.lowF < it } ?: true
        return copy(
            today =
                today.copy(
                    highF = if (measuredHigh) soFar.highF else today.highF,
                    lowF = if (measuredLow) soFar.lowF else today.lowF,
                ),
            todayHighSoFar = measuredHigh,
            todayLowSoFar = measuredLow,
        )
    }
}

/**
 * The warmest and coolest a station has measured on [date] so far. Not a
 * [DayRange]: the day is not over, so this is never recorded, only laid over
 * today's forecast ([DayComparison.withMeasured]).
 *
 * [through] is the time of the latest report counted, so the next refresh
 * asks only for the reports since ([add]) and not the whole day again.
 */
data class MeasuredSoFar(
    val date: LocalDate,
    val highF: Double,
    val lowF: Double,
    val through: Instant,
    /** The hours of the day (0 to 23, on the place's clock) the station has
     * a report in: what [covers] goes by. */
    val hours: Set<Int> = emptySet(),
) {
    /** This, with more of the same day's [readings] counted in; [zone] is
     * the place's, for which hour each was taken in. */
    fun add(readings: List<ObservedTemperature>, zone: TimeZone): MeasuredSoFar =
        if (readings.isEmpty()) {
            this
        } else {
            copy(
                highF = maxOf(highF, readings.maxOf { it.temperatureF }),
                lowF = minOf(lowF, readings.minOf { it.temperatureF }),
                through = maxOf(through, readings.maxOf { it.at }),
                hours = hours + hoursOf(readings, zone),
            )
        }

    /**
     * Whether the station reported in enough of the day's first [hoursOver]
     * hours for its warmest report to stand as the day's high so far: the
     * share a finished day needs ([DayRanges.fromObservations], 18 of 24),
     * of the hours that are over. A station that was silent through the
     * afternoon would otherwise give the morning's high as the day's.
     */
    fun covers(hoursOver: Int): Boolean =
        hoursOver > 0 &&
            hours.count { it < hoursOver } * DayRanges.HOURS_IN_DAY >= hoursOver * DayRanges.MIN_OBSERVED_HOURS

    companion object {
        /** From [date]'s [readings] so far, or null when there are none;
         * [zone] is the place's. */
        fun of(date: LocalDate, readings: List<ObservedTemperature>, zone: TimeZone): MeasuredSoFar? =
            if (readings.isEmpty()) {
                null
            } else {
                MeasuredSoFar(
                    date,
                    highF = readings.maxOf { it.temperatureF },
                    lowF = readings.minOf { it.temperatureF },
                    through = readings.maxOf { it.at },
                    hours = hoursOf(readings, zone),
                )
            }

        private fun hoursOf(readings: List<ObservedTemperature>, zone: TimeZone): Set<Int> =
            readings.map { it.at.toLocalDateTime(zone).hour }.toSet()
    }
}

object DayRanges {
    /**
     * Before this hour, a night period belongs to the day before: NWS's
     * "Overnight" period, fetched after midnight, is the tail of the night
     * that "Tonight" named the evening before.
     */
    private const val NIGHT_ROLLOVER_HOUR = 6

    /**
     * NWS's half-day periods as whole days, in the place's [zone]: a daytime
     * period's temperature is its day's high, and a night period's is the
     * low of the day whose evening it starts (the way NWS words them: "Today,
     * high 68 / Tonight, low 41"). A period with no start time is skipped,
     * since its day cannot be known.
     */
    fun fromPeriods(periods: List<DailyPeriod>, zone: TimeZone): List<DayRange> {
        val days = linkedMapOf<LocalDate, DayRange>()
        for (period in periods) {
            val start = period.startTime?.toLocalDateTime(zone) ?: continue
            val temperature = period.temperatureF ?: continue
            val date =
                if (!period.isDaytime && start.hour < NIGHT_ROLLOVER_HOUR) {
                    start.date.minus(DatePeriod(days = 1))
                } else {
                    start.date
                }
            val day = days[date] ?: DayRange(date)
            // First wins within one fetch: NWS lists one day period and one
            // night period per date, in order.
            days[date] =
                if (period.isDaytime) {
                    day.copy(highF = day.highF ?: temperature)
                } else {
                    day.copy(lowF = day.lowF ?: temperature)
                }
        }
        return days.values.toList()
    }

    /**
     * A station must have reported in at least this many of a day's hours
     * for its readings to stand as that day's high and low. A station that
     * was down half the day would otherwise give half a day's extremes as
     * the whole day's, which is worse than falling back to the forecast.
     */
    internal const val MIN_OBSERVED_HOURS = 18

    internal const val HOURS_IN_DAY = 24

    /**
     * [date]'s actual high and low from what a station reported, in the
     * place's [zone]: the warmest and coolest reading of that calendar day.
     * Null when the station covered too little of the day to say.
     */
    fun fromObservations(readings: List<ObservedTemperature>, date: LocalDate, zone: TimeZone): DayRange? {
        val ofDay = readings.filter { it.at.toLocalDateTime(zone).date == date }
        val hours = ofDay.map { it.at.toLocalDateTime(zone).hour }.toSet()
        if (hours.size < MIN_OBSERVED_HOURS) return null
        return DayRange(
            date,
            highF = ofDay.maxOf { it.temperatureF },
            lowF = ofDay.minOf { it.temperatureF },
            observed = true,
        )
    }

    /** MET Norway's whole days, already cut in the place's calendar. */
    fun fromExtended(days: List<ExtendedDay>): List<DayRange> =
        days.map { DayRange(it.date, highF = it.highF, lowF = it.lowF) }
}
