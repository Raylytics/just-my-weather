package io.raylytics.justmyweather.view

import io.raylytics.justmyweather.data.DayRange
import io.raylytics.justmyweather.resources.Res
import io.raylytics.justmyweather.resources.home_vs_yesterday_high_short
import io.raylytics.justmyweather.resources.home_vs_yesterday_low_short
import org.jetbrains.compose.resources.StringResource
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * One day's high and low, each with how far it is from another day's: what
 * the vs. yesterday and vs. tomorrow modules both draw, so the two read the
 * same way side by side.
 *
 *     High 68° ↑5°
 *     Low 41° ↓3°
 *
 * The difference is taken between the two values as DISPLAYED — each
 * converted to the user's unit and rounded first — so the arithmetic on
 * screen always checks out (68 against 63 reads 5, never a rounded 4.6), and
 * a difference in °C is a °C difference without a separate delta conversion.
 * No change reads a plain 0°, with no arrow. A side with no value reads "—".
 * The tile draws [rows] in columns so the values and changes line up. One
 * cell wide it has no room for the names and draws [shortNames] instead:
 *
 *     H 68° ↑5°
 *     L 41° ↓3°
 */
internal object DayChange {
    /** Which column of [rows] holds the change. */
    const val CHANGE_COLUMN = 2

    /**
     * A letter for each of [rows], in the same order, for a tile too narrow
     * for the names. From the string catalog, so a translation supplies its
     * own letters.
     */
    val shortNames: List<StringResource> =
        listOf(Res.string.home_vs_yesterday_high_short, Res.string.home_vs_yesterday_low_short)

    /**
     * The table the tile draws in columns: name, the [shown] day's value,
     * its change from the [against] day's ("" when [shown] has no value).
     */
    fun rows(shown: DayRange?, against: DayRange?, conventions: Conventions): List<List<String>> =
        listOf(
            row("High", shown?.highF, against?.highF, conventions),
            row("Low", shown?.lowF, against?.lowF, conventions),
        )

    /** [rows] as text, a line each, for what speaks or prints the module;
     * a single dash for no rows at all. */
    fun format(rows: List<List<String>>?): String =
        rows?.joinToString("\n") { row -> row.filter(String::isNotEmpty).joinToString(" ") } ?: "—"

    private fun row(name: String, shownF: Double?, againstF: Double?, conventions: Conventions): List<String> {
        val shown = shownF?.let { shown(it, conventions) } ?: return listOf(name, "—", "")
        val change = againstF?.let { shown(it, conventions) }?.let { shown - it }
        return listOf(name, "$shown°", difference(change))
    }

    private fun difference(change: Int?): String =
        when {
            change == null -> "—"
            change == 0 -> "0°"
            change > 0 -> "↑$change°"
            else -> "↓${abs(change)}°"
        }

    private fun shown(fahrenheit: Double, conventions: Conventions): Int =
        conventions.units.temperature.fromFahrenheit(fahrenheit).roundToInt()
}
