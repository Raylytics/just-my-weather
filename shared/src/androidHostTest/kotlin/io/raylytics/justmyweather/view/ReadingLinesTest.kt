package io.raylytics.justmyweather.view

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * The line under the reading for every Reading time choice. The rule a user
 * would notice first: a forecast never passes for a measurement, whichever
 * time they chose to see.
 */
class ReadingLinesTest {
    private fun lines(
        choice: ReadingTime,
        fromForecast: Boolean = false,
        fetched: Boolean = true,
    ) = ReadingLines.choose(choice, fromForecast, fetched).render(
        fromForecast = fromForecast,
        observedTime = if (fromForecast) "1:00 PM" else "12:40 PM",
        observedAge = "25 min ago",
        refreshedTime = if (fetched) "1:05 PM" else null,
        refreshedAge = if (fetched) "3 min ago" else null,
    )

    @Test
    fun `the default shows when the app last refreshed`() {
        assertEquals(listOf("Refreshed 1:05 PM · 3 min ago"), lines(ReadingTime.DEFAULT))
    }

    @Test
    fun `observed shows the station's time, both shows the two in that order`() {
        assertEquals(listOf("Observed 12:40 PM · 25 min ago"), lines(ReadingTime.OBSERVED))
        assertEquals(
            listOf("Observed 12:40 PM · 25 min ago", "Refreshed 1:05 PM · 3 min ago"),
            lines(ReadingTime.BOTH),
        )
    }

    @Test
    fun `a reading with no fetch time falls back to the observed line`() {
        assertEquals(listOf("Observed 12:40 PM · 25 min ago"), lines(ReadingTime.REFRESHED, fetched = false))
        assertEquals(listOf("Observed 12:40 PM · 25 min ago"), lines(ReadingTime.BOTH, fetched = false))
    }

    @Test
    fun `a forecast reading is called a forecast and credits MET Norway, whatever the choice`() {
        // Outside NWS territory the hero number is MET Norway's forecast for
        // the hour: a bare "Refreshed" line would let it pass as measured
        // (roborev 7950).
        val forecast = listOf("Forecast for 1:00 PM · MET Norway", "Refreshed 1:05 PM · 3 min ago")
        assertEquals(forecast, lines(ReadingTime.REFRESHED, fromForecast = true))
        assertEquals(forecast, lines(ReadingTime.BOTH, fromForecast = true))
        assertEquals(listOf("Forecast for 1:00 PM · MET Norway"), lines(ReadingTime.OBSERVED, fromForecast = true))
    }
}
