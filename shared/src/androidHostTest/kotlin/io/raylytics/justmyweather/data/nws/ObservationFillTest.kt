package io.raylytics.justmyweather.data.nws

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Instant

class ObservationFillTest {
    private val at = Instant.parse("2026-11-12T16:10:00Z")

    /** When the app fetched: a few minutes after the reports. */
    private val now = Instant.parse("2026-11-12T16:20:00Z")

    private fun obs(
        temperatureF: Double? = null,
        conditions: String? = null,
        visibilityMi: Double? = null,
        precipitationIn: Double? = null,
        feelsLikeF: Double? = null,
        observedAt: Instant? = at,
        reportsNoWeather: Boolean = false,
    ) = CurrentObservation(
        observedAt = observedAt,
        temperatureF = temperatureF,
        precipitationIn = precipitationIn,
        windMph = 0.0,
        pressureInHg = 29.9,
        conditions = conditions,
        relativeHumidityPercent = 90.0,
        dewpointF = 51.0,
        visibilityMi = visibilityMi,
        feelsLikeF = feelsLikeF,
        reportsNoWeather = reportsNoWeather,
    )

    /** Mountain View on 2026-11-12: a backyard station, then two airports. */
    private val backyard = obs(temperatureF = 54.0)
    private val moffett = obs(conditions = "Clear", visibilityMi = 9.0, reportsNoWeather = true)
    private val paloAlto = obs(temperatureF = 52.0, conditions = "Mostly Clear", visibilityMi = 10.0)

    @Test
    fun `the nearest station's readings stay, and its gaps come from the nearest station that has them`() {
        val filled = ObservationFill.fill(backyard, listOf(moffett, paloAlto), now)
        assertEquals(54.0, filled.temperatureF, "the nearest station's own reading, not Palo Alto's")
        assertEquals("Clear", filled.conditions)
        assertEquals(9.0, filled.visibilityMi)
    }

    @Test
    fun `a backup reading from another time is not used`() {
        val stale = moffett.copy(observedAt = Instant.parse("2026-11-12T12:00:00Z"))
        assertNull(ObservationFill.fill(backyard, listOf(stale), now).conditions)
        assertNull(ObservationFill.fill(backyard, listOf(moffett.copy(observedAt = null)), now).conditions)
    }

    @Test
    fun `a dry hour at a full station is 0 of rain, and unknown otherwise`() {
        assertEquals(0.0, ObservationFill.fill(backyard, listOf(moffett), now).precipitationIn)
        assertNull(ObservationFill.fill(backyard, listOf(paloAlto), now).precipitationIn, "no station said it was dry")
        val raining = obs(precipitationIn = 0.04, conditions = "Light Rain")
        assertEquals(0.04, ObservationFill.fill(backyard, listOf(raining, moffett), now).precipitationIn)
    }

    @Test
    fun `with no heat index or wind chill it feels like the air temperature`() {
        assertEquals(54.0, ObservationFill.fill(backyard, emptyList(), now).feelsLikeF)
        assertEquals(30.0, ObservationFill.fill(backyard.copy(feelsLikeF = 30.0), emptyList(), now).feelsLikeF)
        assertNull(ObservationFill.fill(obs(), emptyList(), now).feelsLikeF, "no temperature, nothing to feel")
    }

    @Test
    fun `another station's wind chill never sits beside this station's air`() {
        val windyAirport = obs(temperatureF = 48.0, feelsLikeF = 44.0, conditions = "Clear")
        assertEquals(54.0, ObservationFill.fill(backyard, listOf(windyAirport), now).feelsLikeF)
        // With no temperature of its own, both come from the same station.
        val filled = ObservationFill.fill(obs(), listOf(windyAirport), now)
        assertEquals(48.0, filled.temperatureF)
        assertEquals(44.0, filled.feelsLikeF)
    }

    @Test
    fun `a dry hour is only believed from the station whose sky is shown`() {
        val showering = obs(conditions = "Light Rain")
        val cloudyDry = obs(conditions = "Cloudy", reportsNoWeather = true)
        val filled = ObservationFill.fill(backyard, listOf(showering, cloudyDry), now)
        assertEquals("Light Rain", filled.conditions)
        assertNull(filled.precipitationIn, "not 0 beside Light Rain")
    }

    @Test
    fun `a measured 0 from another station never sits beside a borrowed rain`() {
        val showering = obs(conditions = "Light Rain")
        val gaugedDry = obs(precipitationIn = 0.0)
        assertNull(ObservationFill.fill(backyard, listOf(showering, gaugedDry), now).precipitationIn)
    }

    @Test
    fun `a wind's direction comes with its speed, never from another station`() {
        // The nearest station reports 8 mph and no direction (a variable
        // wind); the airport behind it has 12 mph from the north-west.
        val variable = backyard.copy(windMph = 8.0, windDirectionDegrees = null)
        val airport = moffett.copy(windMph = 12.0, windDirectionDegrees = 300.0)
        val kept = ObservationFill.fill(variable, listOf(airport), now)
        assertEquals(8.0, kept.windMph)
        assertNull(kept.windDirectionDegrees, "8 mph from nowhere in particular is what was reported")

        // No wind reported at all: both come from the one station that has it.
        val silent = backyard.copy(windMph = null, windDirectionDegrees = null)
        val borrowed = ObservationFill.fill(silent, listOf(airport), now)
        assertEquals(12.0 to 300.0, borrowed.windMph to borrowed.windDirectionDegrees)
    }

    @Test
    fun `a complete reading has no gaps to fill`() {
        assertTrue(ObservationFill.hasGaps(backyard))
        assertFalse(ObservationFill.hasGaps(paloAlto.copy(precipitationIn = 0.0)))
    }

    @Test
    fun `a backup that has gone quiet lends nothing, however near its report is to the nearest station's`() {
        // Louisville, 2026-12-10, 10:32 PM: Bowman Field's 9:53 PM report had
        // no description, and Clark Regional had last reported at 8:35 PM.
        val fetched = Instant.parse("2026-12-11T03:32:00Z")
        val bowman = obs(temperatureF = 44.0, observedAt = Instant.parse("2026-12-11T02:53:00Z"))
        val clark = obs(conditions = "Cloudy", observedAt = Instant.parse("2026-12-11T01:35:00Z"))
        assertNull(ObservationFill.fill(bowman, listOf(clark), fetched).conditions, "nearly two hours old")
        // Its next hourly report would have been 57 minutes old, and lent.
        val reporting = clark.copy(observedAt = Instant.parse("2026-12-11T02:35:00Z"))
        assertEquals("Cloudy", ObservationFill.fill(bowman, listOf(reporting), fetched).conditions)
        // An hourly station just before its next report is still current.
        val limit = clark.copy(observedAt = fetched - ObservationFill.MAX_AGE)
        assertEquals("Cloudy", ObservationFill.fill(bowman, listOf(limit), fetched).conditions)
    }
}
