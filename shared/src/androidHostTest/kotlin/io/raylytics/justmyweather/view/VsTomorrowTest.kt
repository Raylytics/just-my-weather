package io.raylytics.justmyweather.view

import io.raylytics.justmyweather.data.DayComparison
import io.raylytics.justmyweather.data.DayRange
import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class VsTomorrowTest {
    private val today = LocalDate(2026, 11, 11)
    private val tomorrow = LocalDate(2026, 11, 12)

    private fun comparison(today: DayRange, tomorrow: DayRange?) =
        DayComparison(today, yesterday = null, tomorrow = tomorrow)

    @Test
    fun `each line is tomorrow's value and its change from today`() {
        val c = comparison(DayRange(today, 68.0, 41.0), DayRange(tomorrow, 63.0, 44.0))
        assertEquals("High 63° ↓5°\nLow 44° ↑3°", VsTomorrow.format(c, Conventions.US))
    }

    @Test
    fun `it is the mirror of vs yesterday, a day on`() {
        // Tomorrow against today reads as today will against yesterday.
        val now = comparison(DayRange(today, 68.0, 41.0), DayRange(tomorrow, 63.0, 44.0))
        val aDayOn = DayComparison(DayRange(tomorrow, 63.0, 44.0), yesterday = DayRange(today, 68.0, 41.0))
        assertEquals(VsYesterday.rows(aDayOn, Conventions.US), VsTomorrow.rows(now, Conventions.US))
    }

    @Test
    fun `the change is between the displayed values, so it adds up in Celsius too`() {
        // 63°F = 17.2 -> 17°C and 68°F = 20°C: the change reads 3, not 2.8.
        val c = comparison(DayRange(today, 68.0, 41.4), DayRange(tomorrow, 63.0, 41.0))
        val celsius = Conventions.US.copy(units = Conventions.US.units.copy(temperature = TemperatureUnit.CELSIUS))
        assertEquals("High 17° ↓3°\nLow 5° 0°", VsTomorrow.format(c, celsius))
    }

    @Test
    fun `what is not known reads as a dash`() {
        assertEquals("—", VsTomorrow.format(null, Conventions.US))
        // Today is known and tomorrow is not in the forecast yet.
        assertEquals("High —\nLow —", VsTomorrow.format(comparison(DayRange(today, 68.0, 41.0), null), Conventions.US))
        // An evening forecast: today has no high left to compare with.
        assertEquals(
            "High 63° —\nLow 44° ↑3°",
            VsTomorrow.format(comparison(DayRange(today, lowF = 41.0), DayRange(tomorrow, 63.0, 44.0)), Conventions.US),
        )
    }

    @Test
    fun `the tile's rows are name, value and change, with a short name for each`() {
        val c = comparison(DayRange(today, 73.0, 49.0), DayRange(tomorrow, 73.0, 55.0))
        val rows = VsTomorrow.rows(c, Conventions.US)
        assertEquals(listOf(listOf("High", "73°", "0°"), listOf("Low", "55°", "↑6°")), rows)
        assertEquals(null, VsTomorrow.rows(null, Conventions.US))
        assertEquals(rows?.size, VsTomorrow.shortNames.size)
    }
}
