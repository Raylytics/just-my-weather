package io.raylytics.justmyweather.ui.home

import io.raylytics.justmyweather.data.DayComparison
import io.raylytics.justmyweather.data.SunDay
import io.raylytics.justmyweather.data.WeatherSnapshot
import io.raylytics.justmyweather.data.metno.ExtendedDay
import io.raylytics.justmyweather.data.nws.ActiveAlert
import io.raylytics.justmyweather.data.nws.DailyPeriod
import io.raylytics.justmyweather.data.nws.ForecastPoint
import io.raylytics.justmyweather.view.ForecastMode
import io.raylytics.justmyweather.view.ModuleKey
import io.raylytics.justmyweather.view.ViewConfig
import kotlinx.datetime.TimeZone

/**
 * The complete state of the home screen as one value. A sealed hierarchy keeps
 * the screen honest: every state it can render is enumerated here, so a glance
 * at this file tells you exactly what the user can ever see.
 */
sealed interface HomeUiState {
    /** First paint, before any data. Stays visually quiet — no spinner storm. */
    data object Loading : HomeUiState

    /** The normal case: a snapshot to glance at, projected through the user's
     * [config] so the screen draws exactly the fields they chose, in order.
     * [forecastMode] picks the forecast module's framing; that module's data
     * is null until its first fetch lands (it shows a quiet placeholder), and
     * the module is absent altogether when the config has it hidden. */
    data class Ready(
        val snapshot: WeatherSnapshot,
        val config: ViewConfig,
        val refreshing: Boolean = false,
        val forecastMode: ForecastMode = ForecastMode.DEFAULT,
        /** The upcoming hours as the fetch returned them, moved with the
         * clock (the in-progress hour kept). The Daily rest-of-today borrow
         * reads this and keys "today" off its first hour, so it must keep
         * the in-progress hour and the forecast's own temperatures; the
         * Hourly tiles read [hourlyStrip] instead. */
        val hourly: List<ForecastPoint>? = null,
        /** [hourly] as the Hourly tiles show it: the in-progress hour hidden
         * so the strip starts at the next one, and its first tile matched to
         * the measured reading. Only the tiles use this — never a date
         * calculation, which would misread the dropped hour. */
        val hourlyStrip: List<ForecastPoint>? = null,
        val daily: List<DailyPeriod>? = null,
        /** Days past NWS's reach from the extended source; null until
         * fetched, and only fetched when the user asks for more than NWS
         * forecasts. */
        val extendedDaily: List<ExtendedDay>? = null,
        /** Short message when the selected framing's fetch failed; the Now
         * glance is unaffected. */
        val forecastError: String? = null,
        /**
         * Active safety alerts for this location, worst first, already
         * filtered by SafetyAlerts. Empty on the overwhelming majority of
         * days — the banner renders only when this isn't.
         */
        val safetyAlerts: List<ActiveAlert> = emptyList(),
        /**
         * Set when a refresh failed while this reading was already on screen.
         * The glance above it is the last reading we know to be true — which
         * is why the failure is a line beside it rather than the [Error] state
         * that replaces the whole screen. The "Observed" timestamp is what
         * tells the user how old that reading now is.
         */
        val refreshError: String? = null,
        /**
         * Sun times per day, today first — empty when the user hasn't switched
         * them on. A day rather than "the next of each" because those two fall
         * on different dates for most of the waking hours, and a row carrying
         * its own date needs no qualifier. Either time within a day can still
         * be null: above the Arctic circle the sun may not rise for months.
         */
        val sunDays: List<SunDay> = emptyList(),
        /** The sun rows whether or not the module is on the glance, for
         * Customize's preview of a module not yet switched on. */
        val previewSunDays: List<SunDay> = emptyList(),
        /** Each framing's own failure, so a preview in the other framing
         * never shows this framing's message. */
        val hourlyError: String? = null,
        val dailyError: String? = null,
        /**
         * The CURRENT place's zone, from the NWS point lookup, falling back to
         * the device's when unknown. A saved place can be hours away, and
         * "Sunset 10:48 PM" for somewhere the sun sets at 7:48 is wrong rather
         * than merely surprising.
         *
         * Formats both [sunDays] and the forecast, and is published in the
         * same value as the rows — so it is always the zone they were computed
         * in, not a second opinion that could differ for a frame.
         *
         * Deliberately NOT used for [snapshot]: during a place switch that
         * reading is still the previous place's, and it formats its own
         * observed time from its own zone.
         */
        val zone: TimeZone = TimeZone.currentSystemDefault(),
        /**
         * The collapsible modules the user has opened with a tap. Session
         * state like [forecastMode]: a fold is the module's resting form, so
         * the next launch finds it folded again.
         */
        val expanded: Set<ModuleKey> = emptySet(),
        /** Today's range beside yesterday's and tomorrow's, while the vs.
         * yesterday or the vs. tomorrow module is shown and its data has
         * loaded. */
        val dayComparison: DayComparison? = null,
        /** The comparison whether or not either module is on the glance, for
         * Customize's preview ([HomeViewModel.previewDayComparison] loads it). */
        val previewDayComparison: DayComparison? = null,
    ) : HomeUiState

    /** Network or NWS failure, with a short plain-language message. */
    data class Error(val message: String) : HomeUiState
}

/**
 * The state's name for a bug report. Spelled out rather than read off the
 * class: R8 renames the classes in a release build, and "Glance: n0" is
 * what a real phone's report said before this existed.
 */
fun HomeUiState.describe(): String =
    when (this) {
        is HomeUiState.Loading -> "Loading"
        is HomeUiState.Error -> "Error: $message"
        is HomeUiState.Ready -> if (refreshing) "Ready (refreshing)" else "Ready"
    }
