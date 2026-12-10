package io.raylytics.justmyweather.view

import io.raylytics.justmyweather.data.DayComparison
import org.jetbrains.compose.resources.StringResource

/**
 * The vs. yesterday module's text: today's high and low (the forecast, with
 * what the station has measured so far laid over it), each with how far it
 * is from yesterday's.
 *
 *     High 68° ↑5°
 *     Low 41° ↓3°
 *
 * How the rows read, and the one-cell form, are [DayChange]'s, shared with
 * [VsTomorrow].
 */
object VsYesterday {
    /** Which column of [rows] holds the change. */
    const val CHANGE_COLUMN = DayChange.CHANGE_COLUMN

    /** A letter for each of [rows], for a tile too narrow for the names. */
    val shortNames: List<StringResource> get() = DayChange.shortNames

    fun format(comparison: DayComparison?, conventions: Conventions): String =
        DayChange.format(rows(comparison, conventions))

    /**
     * The same, as a table the tile draws in columns: name, today's value,
     * its change ("" when today has no value). Null when there is no
     * comparison at all, which the tile draws as a single dash.
     */
    fun rows(comparison: DayComparison?, conventions: Conventions): List<List<String>>? =
        comparison?.let { DayChange.rows(shown = it.today, against = it.yesterday, conventions) }
}
