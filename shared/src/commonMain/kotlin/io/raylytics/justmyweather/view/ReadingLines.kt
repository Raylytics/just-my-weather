package io.raylytics.justmyweather.view

/**
 * Which lines go under the reading, and what they say: the observed one
 * ("Observed 12:40 PM · 12 min ago", or "Forecast for 1:00 PM · MET Norway"
 * for a forecast reading, named by its source), the refreshed one ("Refreshed 1:05 PM ·
 * 3 min ago"), or both, per the user's [ReadingTime]. Pure, so every
 * combination tests on the JVM; the glance only supplies the formatted times
 * and ages and decides when to re-ask.
 */
data class ReadingLines(
    val observed: Boolean,
    val refreshed: Boolean,
) {
    /**
     * The text of each line shown, top to bottom. Times and ages arrive
     * formatted; null means the reading carries none. [forecastSource] is
     * whose forecast the reading is (WeatherSnapshot.forecastSource), null
     * for a station's measurement.
     */
    fun render(
        forecastSource: String?,
        observedTime: String?,
        observedAge: String?,
        refreshedTime: String?,
        refreshedAge: String?,
    ): List<String> =
        buildList {
            if (observed) {
                // A forecast names its source where an observation shows its age.
                val trailer = forecastSource ?: observedAge
                add(
                    listOfNotNull(ReadingHeading.of(forecastSource != null, observedTime), trailer)
                        .joinToString(" · "),
                )
            }
            if (refreshed && refreshedTime != null) {
                add(listOfNotNull("Refreshed $refreshedTime", refreshedAge).joinToString(" · "))
            }
        }

    companion object {
        /**
         * [fetched] is whether the reading carries a fetch time: one built
         * outside the repository has only its observation to state, whatever
         * the choice.
         *
         * A forecast reading keeps its "Forecast for …" line under every
         * choice. Outside NWS territory the hero number is MET Norway's
         * forecast for the hour, and a lone "Refreshed" line would let it
         * pass as a measurement; that line also carries MET's attribution
         * (roborev 7950).
         *
         * So does a [stale] observation: one already too old when it was
         * fetched (data/StandIn.isStale) that nothing could stand in for.
         * "Refreshed 8:35 AM · just now" under a reading a station took
         * eight hours earlier says the number is current when only the
         * fetch is.
         */
        fun choose(
            readingTime: ReadingTime,
            fromForecast: Boolean,
            fetched: Boolean,
            stale: Boolean = false,
        ): ReadingLines {
            val refreshed = readingTime.showsRefreshed && fetched
            return ReadingLines(
                observed = readingTime.showsObserved || !refreshed || fromForecast || stale,
                refreshed = refreshed,
            )
        }
    }
}
