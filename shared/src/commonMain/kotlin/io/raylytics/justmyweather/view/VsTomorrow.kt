package io.raylytics.justmyweather.view

import io.raylytics.justmyweather.data.DayComparison
import org.jetbrains.compose.resources.StringResource

/**
 * The vs. tomorrow module's text: tomorrow's forecast high and low, each
 * with how far it is from today's.
 *
 *     High 63° ↓5°
 *     Low 44° ↑3°
 *
 * The mirror of [VsYesterday], drawn the same way ([DayChange]). It shows
 * TOMORROW's values, not today's again: an arrow then points the way the
 * temperature is going, as it does in vs. yesterday, and "↓5°" under "Vs.
 * tomorrow" reads as "tomorrow is five cooler" whichever way it is taken.
 * Today is the same today vs. yesterday shows, measured so far included.
 */
object VsTomorrow {
    /** Which column of [rows] holds the change. */
    const val CHANGE_COLUMN = DayChange.CHANGE_COLUMN

    /** A letter for each of [rows], for a tile too narrow for the names. */
    val shortNames: List<StringResource> get() = DayChange.shortNames

    fun format(comparison: DayComparison?, conventions: Conventions): String =
        DayChange.format(rows(comparison, conventions))

    /**
     * The same, as a table the tile draws in columns: name, tomorrow's
     * value, its change from today's ("" when tomorrow has no value). Null
     * when there is no comparison at all, which the tile draws as a single
     * dash.
     */
    fun rows(comparison: DayComparison?, conventions: Conventions): List<List<String>>? =
        comparison?.let { DayChange.rows(shown = it.tomorrow, against = it.today, conventions) }
}
