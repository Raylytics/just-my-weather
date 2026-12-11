package io.raylytics.justmyweather.ui.home

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import io.raylytics.justmyweather.data.CachedSnapshot
import io.raylytics.justmyweather.data.DayComparison
import io.raylytics.justmyweather.data.DayRange
import io.raylytics.justmyweather.data.DayRangeHistory
import io.raylytics.justmyweather.data.InMemoryLastLocationStore
import io.raylytics.justmyweather.data.InMemorySnapshotCache
import io.raylytics.justmyweather.data.PointCacheKey
import io.raylytics.justmyweather.data.SnapshotCache
import io.raylytics.justmyweather.data.ViewConfigRepository
import io.raylytics.justmyweather.data.WeatherLocation
import io.raylytics.justmyweather.data.WeatherRepository
import io.raylytics.justmyweather.data.WeatherSnapshot
import io.raylytics.justmyweather.data.metno.MetNoClient
import io.raylytics.justmyweather.data.nws.HttpResult
import io.raylytics.justmyweather.data.nws.HttpTransport
import io.raylytics.justmyweather.data.nws.NwsClient
import io.raylytics.justmyweather.location.LocationResolver
import io.raylytics.justmyweather.location.LocationSource
import io.raylytics.justmyweather.view.Conventions
import io.raylytics.justmyweather.view.DailyStyle
import io.raylytics.justmyweather.view.Density
import io.raylytics.justmyweather.view.ForecastMode
import io.raylytics.justmyweather.view.ModuleKey
import io.raylytics.justmyweather.view.ModuleSize
import io.raylytics.justmyweather.view.ViewConfig
import io.raylytics.justmyweather.view.VsTomorrow
import io.raylytics.justmyweather.view.WeatherField
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Locks in the view-mode contract: forecasts fetch lazily once per framing,
 * Refresh invalidates everything, one framing's failure never leaks into
 * another's data, and the config's default drives the opening mode until the
 * user's session choice overrides it. Uses a real repository over a routing
 * fake transport (house style) so the fetch counting is honest.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    /** Shorthand: every reading module is `ModuleKey.Reading(field)`, and
     * spelling that out inline costs more width than it earns in clarity. */
    private fun reading(field: WeatherField) = ModuleKey.Reading(field)

    private val dispatcher = StandardTestDispatcher()

    @BeforeEach
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    /** Minimal DataStore<Preferences> so a real ViewConfigRepository runs on the JVM.
     * [gate], when set, parks every write until it completes — how the arrange-edit
     * test holds two edits in flight at once to prove they compose. */
    private class FakePreferencesDataStore(
        initial: Preferences = emptyPreferences(),
    ) : DataStore<Preferences> {
        private val flow = MutableStateFlow(initial)
        override val data: Flow<Preferences> = flow
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            gate?.await()
            return transform(flow.value).also { flow.value = it }
        }
    }

    /** Routes by endpoint, counts fetches per forecast framing, and can fail
     * the daily endpoint on demand or park one daily (or observation) response
     * on a gate so a test can act while that fetch is genuinely in flight. */
    private class RoutingTransport(private val points: String = POINTS) : HttpTransport {
        /** Coordinates that resolve to the WEST point instead of the default
         * one — how a test gets two places in two different zones. */
        var westLatPrefix: String? = null

        var observationFetches = 0
        var hourlyFetches = 0
        var dailyFetches = 0
        var extendedFetches = 0
        var failDaily = false
        var failHourly = false

        /** What NWS answers for the daily forecast: a whole day by default. */
        var daily = DAILY

        /** What NWS answers for the hourly forecast: one hour by default. */
        var hourly = HOURLY
        var failObservation = false

        /** Nothing answers: the dead network, or NWS down altogether. A
         * station failing alone no longer fails a reading (the next station
         * or the forecast stands in), so "the fetch fails" means this. */
        var offline = false

        /** Fail this many hourly requests, then answer again. */
        var failHourlyTimes = 0

        /** NWS answers /points with "not my territory": the place is abroad. */
        var abroad = false
        var failMet = false
        var gateDaily: CompletableDeferred<Unit>? = null
        var gateObservation: CompletableDeferred<Unit>? = null

        /** The station's reports over a range, for vs. yesterday: all of
         * yesterday's, and today's so far. One body whatever the range asked
         * for; the client keeps only the reports inside it. */
        var observedRange = """{"features":[]}"""

        /** The `start` of each range asked for, in order. */
        val observedRangeStarts = mutableListOf<String>()
        var failObservedRange = false

        /** How often the whole of July 30 in New York was asked for. */
        val yesterdayFetches get() = observedRangeStarts.count { it == YESTERDAY_START }

        override suspend fun get(url: String, headers: Map<String, String>): HttpResult {
            if (offline) {
                if ("/observations/latest" in url) observationFetches++
                return HttpResult(500, "boom", null)
            }
            val body =
                when {
                    "/observations/latest" in url -> {
                        observationFetches++
                        gateObservation?.let { gate ->
                            gateObservation = null
                            gate.await()
                        }
                        if (failObservation) return HttpResult(500, "boom", null)
                        OBSERVATION
                    }
                    "/observations?" in url -> {
                        observedRangeStarts += url.substringAfter("start=").substringBefore("&")
                        if (failObservedRange) return HttpResult(500, "boom", null)
                        observedRange
                    }
                    url.endsWith("/stations") -> STATIONS
                    "/points/" in url -> {
                        if (abroad) return HttpResult(404, NOT_NWS, null)
                        if (westLatPrefix?.let { url.contains(it) } == true) POINTS_WEST else points
                    }
                    "api.met.no" in url -> {
                        extendedFetches++
                        if (failMet) return HttpResult(503, "busy", null)
                        MET_NO
                    }
                    url.endsWith("/forecast/hourly") -> {
                        hourlyFetches++
                        if (failHourly || failHourlyTimes-- > 0) return HttpResult(500, "boom", null)
                        hourly
                    }
                    url.endsWith("/forecast") -> {
                        dailyFetches++
                        // Park exactly one response, then let later ones flow.
                        gateDaily?.let { gate ->
                            gateDaily = null
                            gate.await()
                        }
                        if (failDaily) return HttpResult(500, "boom", null)
                        daily
                    }
                    else -> error("unexpected url $url")
                }
            return HttpResult(200, body, null)
        }
    }

    private class Harness(
        val transport: RoutingTransport,
        val vm: HomeViewModel,
        val configStore: FakePreferencesDataStore,
        val configRepository: ViewConfigRepository,
    )

    /** Builds the ViewModel over real repositories; collects [HomeViewModel.state]
     * for the test body so the WhileSubscribed combine actually runs. */
    private fun TestScope.harness(
        config: ViewConfig? = null,
        points: String = POINTS,
        /** The saved place the resolver should answer with, read on every
         * resolve so a test can switch places mid-flight. */
        place: () -> WeatherLocation? = { null },
        snapshots: SnapshotCache = InMemorySnapshotCache(),
        onSnapshotLoaded: suspend (WeatherSnapshot) -> Unit = {},
        // A lambda, not an Instant: a test that steps time needs the clock to
        // keep reading its variable, not a copy taken at construction.
        clock: () -> Instant = { NOW },
        zone: () -> TimeZone = { TimeZone.of("America/New_York") },
        dayHistory: DayRangeHistory? = null,
        staleAfter: () -> Duration = { STALE_AFTER },
    ): Harness {
        val transport = RoutingTransport(points)
        val configStore = FakePreferencesDataStore()
        val configRepository = ViewConfigRepository(configStore)
        config?.let { c -> launch { configRepository.save(c) } }
        val vm =
            HomeViewModel(
                repository =
                    WeatherRepository(
                        nws = NwsClient(transport = transport),
                        snapshotCache = snapshots,
                        clock = { NOW },
                        metNo = MetNoClient(transport = transport),
                    ),
                // No fix and nothing remembered, so this resolves to
                // WeatherLocation.DEFAULT — which the fixtures answer for.
                locationResolver =
                    LocationResolver(
                        mock<LocationSource> { on { lastKnownLocation() } doReturn null },
                        InMemoryLastLocationStore(),
                        chosenPlace = { place() },
                    ),
                configRepository = configRepository,
                onSnapshotLoaded = onSnapshotLoaded,
                clock = clock,
                zone = zone,
                dayHistory = dayHistory,
                staleAfter = staleAfter,
            )
        backgroundScope.launch { vm.state.collect {} }
        return Harness(transport, vm, configStore, configRepository)
    }

    private fun HomeViewModel.ready(): HomeUiState.Ready = state.value as HomeUiState.Ready

    @Test
    fun `coming back after a while fetches again, coming back at once does not`() = runTest(dispatcher) {
        // The app reopened from recents is the same ViewModel: nothing used
        // to fetch then, so the morning's reading stood all day and the
        // hand-off (the watch) heard nothing new.
        var now = NOW
        val handed = mutableListOf<WeatherSnapshot>()
        val h = harness(clock = { now }, onSnapshotLoaded = { handed += it })
        advanceUntilIdle()
        assertEquals(1, h.transport.observationFetches)
        assertEquals(1, handed.size)

        now = NOW + STALE_AFTER - 1.seconds
        h.vm.tick()
        advanceUntilIdle()
        assertEquals(1, h.transport.observationFetches, "still fresh")

        now = NOW + STALE_AFTER
        h.vm.tick()
        advanceUntilIdle()
        assertEquals(2, h.transport.observationFetches, "stale: fetched")
        assertEquals(2, handed.size, "and handed on")

        // The next tick a minute later finds a fresh fetch and leaves it.
        now += 1.minutes
        h.vm.tick()
        advanceUntilIdle()
        assertEquals(2, h.transport.observationFetches)
    }

    @Test
    fun `the user's Update every decides when a fetch is due, and a change applies at once`() = runTest(dispatcher) {
        var now = NOW
        var every = 60.minutes
        val h = harness(clock = { now }, staleAfter = { every })
        advanceUntilIdle()

        now = NOW + 59.minutes
        h.vm.tick()
        advanceUntilIdle()
        assertEquals(1, h.transport.observationFetches, "an hour was asked for: not yet")

        // Changed to a quarter hour in App Settings: the very next tick fetches.
        every = 15.minutes
        h.vm.tick()
        advanceUntilIdle()
        assertEquals(2, h.transport.observationFetches)
    }

    @Test
    fun `a failed fetch is not retried on every tick`() = runTest(dispatcher) {
        var now = NOW
        val h = harness(clock = { now })
        advanceUntilIdle()
        h.transport.offline = true
        now = NOW + STALE_AFTER
        h.vm.tick()
        advanceUntilIdle()
        assertEquals(2, h.transport.observationFetches)

        now += 1.minutes
        h.vm.tick()
        advanceUntilIdle()
        assertEquals(2, h.transport.observationFetches, "waits out the window before asking again")
    }

    @Test
    fun `a slow hand-off does not hold up what the refresh fetches after it`() = runTest(dispatcher) {
        // The hand-off (the watch) makes network calls of its own. Awaited, it
        // sat between the reading and the safety alerts and forecast behind
        // it: here it never returns at all (roborev 7801).
        val parked = CompletableDeferred<Unit>()
        val h = harness(onSnapshotLoaded = { parked.await() })
        advanceUntilIdle()
        h.vm.setForecastMode(ForecastMode.HOURLY)
        advanceUntilIdle()
        assertEquals(1, h.transport.hourlyFetches)

        h.vm.refresh()
        advanceUntilIdle()
        assertEquals(2, h.transport.hourlyFetches, "the refresh went on to the forecast")
        assertNotNull(h.vm.ready().hourly)
        parked.complete(Unit)
    }

    @Test
    fun `a stale refetch keeps the forecast on screen until its replacement lands`() = runTest(dispatcher) {
        // Nobody pressed Refresh: blanking the grid under someone reading it,
        // and losing their place in it, is not the app's to do (roborev 7797).
        var now = NOW
        val h = harness(clock = { now })
        advanceUntilIdle()
        h.vm.setForecastMode(ForecastMode.HOURLY)
        advanceUntilIdle()
        assertNotNull(h.vm.ready().hourly)

        val gate = CompletableDeferred<Unit>()
        h.transport.gateObservation = gate
        h.transport.hourly = HOURLY_THREE
        now = NOW + STALE_AFTER
        h.vm.tick()
        advanceUntilIdle()
        assertNotNull(h.vm.ready().hourly, "still there while the refetch is in flight")

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(2, h.transport.hourlyFetches, "and it was refetched, not merely kept")
        // The fresh fixture landed: the in-progress noon hour is hidden, so
        // the strip is its 1 and 2 o'clock — hours the old one-hour fixture
        // did not have.
        assertEquals(
            listOf(Instant.parse("2026-07-31T13:00:00Z"), Instant.parse("2026-07-31T14:00:00Z")),
            h.vm.ready().hourly?.map { it.startTime },
        )
    }

    @Test
    fun `a stale refetch that fails leaves the forecast it had, with no error over it`() = runTest(dispatcher) {
        var now = NOW
        val h = harness(clock = { now })
        advanceUntilIdle()
        h.vm.setForecastMode(ForecastMode.HOURLY)
        advanceUntilIdle()
        val before = h.vm.ready().hourly
        assertNotNull(before)

        h.transport.failHourly = true
        now = NOW + STALE_AFTER
        h.vm.tick()
        advanceUntilIdle()
        assertEquals(2, h.transport.hourlyFetches)
        assertEquals(before, h.vm.ready().hourly)
        assertNull(h.vm.ready().forecastError)
    }

    @Test
    fun `the strip's first hour takes the measured current temperature when they differ`() = runTest(dispatcher) {
        // Noon is in progress and the station reads 68; the strip's next
        // hour forecasts 73. The first tile shows the measured 68 so the
        // hero and the strip agree, and the rest keep the forecast's own.
        val h = harness(clock = { NOW })
        h.transport.hourly = HOURLY_THREE
        advanceUntilIdle()
        h.vm.setForecastMode(ForecastMode.HOURLY)
        advanceUntilIdle()
        val strip = h.vm.ready().hourly!!
        assertEquals(Instant.parse("2026-07-31T13:00:00Z"), strip.first().startTime, "noon hidden, one o'clock leads")
        assertEquals(68.0, strip.first().temperatureF, "the measured 68 in place of the forecast 73")
        assertEquals(68.0, h.vm.ready().snapshot.temperatureF, "the same number as the hero")
        assertEquals(74.0, strip[1].temperatureF, "the rest are the forecast's own")
        assertFalse(h.vm.ready().snapshot.fromForecast, "and the reading is still a measurement")
    }

    @Test
    fun `a forecast reading never overwrites the strip's first hour`() = runTest(dispatcher) {
        // Offline until the reading itself is the forecast for the hour:
        // there is no measurement to prefer, so the strip keeps its own.
        var now = NOW
        val h = harness(clock = { now })
        h.transport.hourly = HOURLY_FOUR
        advanceUntilIdle()
        h.vm.setForecastMode(ForecastMode.HOURLY)
        advanceUntilIdle()

        h.transport.offline = true
        now = NOW + 2.hours + 10.minutes // 2:15: the noon reading has gone stale
        h.vm.tick()
        advanceUntilIdle()
        assertTrue(h.vm.ready().snapshot.fromForecast, "the hero is the two o'clock forecast now")
        assertEquals(74.0, h.vm.ready().snapshot.temperatureF)
        // Two o'clock is in progress, so three o'clock leads — and it keeps
        // its own 80, not the forecast hero's 74.
        assertEquals(
            listOf(Instant.parse("2026-07-31T15:00:00Z")),
            h.vm.ready().hourly?.map { it.startTime },
        )
        assertEquals(listOf(80.0), h.vm.ready().hourly?.map { it.temperatureF })
    }

    @Test
    fun `a reading gone stale while refreshes fail gives way to the forecast for the hour`() = runTest(dispatcher) {
        // Offline since noon with the app open: at 2:15 the noon reading is
        // no longer the weather, and the hours already held say what is.
        var now = NOW
        val h = harness(clock = { now })
        h.transport.hourly = HOURLY_THREE
        advanceUntilIdle()
        assertEquals(68.0, h.vm.ready().snapshot.temperatureF, "the station's reading while it is current")

        h.transport.offline = true
        now = NOW + 1.hours
        h.vm.tick()
        advanceUntilIdle()
        assertNotNull(h.vm.ready().refreshError, "the failure is said")
        assertEquals(68.0, h.vm.ready().snapshot.temperatureF, "an hour old is still the reading")
        assertFalse(h.vm.ready().snapshot.fromForecast)

        now = NOW + 2.hours + 10.minutes
        h.vm.tick()
        advanceUntilIdle()
        val shown = h.vm.ready().snapshot
        assertTrue(shown.fromForecast, "now a forecast, and worded as one")
        assertEquals(74.0, shown.temperatureF, "the 2 PM hour")
        assertEquals("NWS", shown.forecastSource)
        assertEquals(Instant.parse("2026-07-31T12:00:00Z"), shown.staleStation?.lastReportAt)
        assertNotNull(h.vm.ready().refreshError)
    }

    @Test
    fun `another place's forecast never stands in for the reading on screen`() = runTest(dispatcher) {
        // The device has moved and the new place's reading fails while its
        // forecast loads: the reading still on screen is the old place's,
        // and the new place's hours must not become its temperature.
        var now = NOW
        var place: WeatherLocation? = null
        val h = harness(clock = { now }, place = { place })
        h.transport.hourly = HOURLY_THREE
        advanceUntilIdle()

        h.transport.westLatPrefix = "47.6"
        place = WeatherLocation(47.6, -122.3, "Seattle, WA")
        h.transport.failObservation = true
        h.transport.failHourlyTimes = 1 // the reading's own ask for the hour
        now = NOW + 2.hours + 10.minutes
        h.vm.tick()
        advanceUntilIdle()
        assertNotNull(h.vm.ready().hourly, "Seattle's hours did load")
        assertNotNull(h.vm.ready().refreshError)
        assertFalse(h.vm.ready().snapshot.fromForecast, "and did not replace New York's reading")
        assertEquals(68.0, h.vm.ready().snapshot.temperatureF)
    }

    @Test
    fun `a stale refetch for a new place does not keep the old place's forecast`() = runTest(dispatcher) {
        // Keeping the forecast is right for the same place only. Someone who
        // travels and reopens the app gets a new fix; if its forecast fetch
        // then fails, the old place's hours must not sit under the new
        // place's reading with nothing said (roborev 7802).
        var now = NOW
        var place: WeatherLocation? = null
        val h = harness(clock = { now }, place = { place })
        advanceUntilIdle()
        h.vm.setForecastMode(ForecastMode.HOURLY)
        advanceUntilIdle()
        assertNotNull(h.vm.ready().hourly)

        h.transport.westLatPrefix = "47.6"
        place = WeatherLocation(47.6, -122.3, "Seattle, WA")
        h.transport.failHourly = true
        now = NOW + STALE_AFTER
        h.vm.tick()
        advanceUntilIdle()
        assertNull(h.vm.ready().hourly, "the other place's hours are gone")
        assertNotNull(h.vm.ready().forecastError, "and the failure is said")
    }

    @Test
    fun `a stale refetch of the Daily framing keeps its days, and MET's, when the fetches fail`() =
        runTest(dispatcher) {
            var now = NOW
            val h =
                harness(
                    config = ViewConfig.DEFAULT.setDefaultForecastMode(ForecastMode.DAILY).setDailyDays(9),
                    clock = { now },
                )
            advanceUntilIdle()
            val daily = h.vm.ready().daily
            val extended = h.vm.ready().extendedDaily
            assertNotNull(daily)
            assertEquals(2, extended?.size)

            // A refetch that works asks for both again.
            now += STALE_AFTER
            h.vm.tick()
            advanceUntilIdle()
            assertEquals(2, h.transport.dailyFetches)
            assertEquals(2, h.transport.extendedFetches)

            // One that fails leaves both as they were, with no error over them.
            h.transport.failDaily = true
            h.transport.failMet = true
            now += STALE_AFTER
            h.vm.tick()
            advanceUntilIdle()
            assertEquals(3, h.transport.dailyFetches)
            assertEquals(daily, h.vm.ready().daily)
            assertEquals(extended, h.vm.ready().extendedDaily)
            assertNull(h.vm.ready().forecastError)
        }

    @Test
    fun `a stale refetch drops the framing nobody is looking at, so entering it fetches fresh`() = runTest(dispatcher) {
        var now = NOW
        val h = harness(clock = { now })
        advanceUntilIdle()
        h.vm.setForecastMode(ForecastMode.DAILY)
        advanceUntilIdle()
        h.vm.setForecastMode(ForecastMode.HOURLY)
        advanceUntilIdle()
        assertEquals(1, h.transport.dailyFetches)

        now = NOW + STALE_AFTER
        h.vm.tick()
        advanceUntilIdle()
        assertEquals(1, h.transport.dailyFetches, "not fetched for a framing that is off screen")

        h.vm.setForecastMode(ForecastMode.DAILY)
        advanceUntilIdle()
        assertEquals(2, h.transport.dailyFetches, "but not left stale either")
    }

    @Test
    fun `forecast hours that are over leave the glance with the clock, not with a fetch`() = runTest(dispatcher) {
        // Five to one: the noon hour is in progress, so the strip starts at
        // one o'clock (the in-progress hour is hidden).
        var now = Instant.parse("2026-07-31T12:55:00Z")
        val h = harness(clock = { now })
        h.transport.hourly = HOURLY_THREE
        advanceUntilIdle()
        h.vm.setForecastMode(ForecastMode.HOURLY)
        advanceUntilIdle()
        assertEquals(
            listOf(Instant.parse("2026-07-31T13:00:00Z"), Instant.parse("2026-07-31T14:00:00Z")),
            h.vm.ready().hourly?.map { it.startTime },
        )

        // Ten minutes on, into the next hour: too soon to fetch, and now one
        // o'clock is in progress and drops out too — the clock advances the
        // strip, no refetch.
        now = Instant.parse("2026-07-31T13:05:00Z")
        h.vm.tick()
        advanceUntilIdle()
        assertEquals(1, h.transport.hourlyFetches)
        assertEquals(
            listOf(Instant.parse("2026-07-31T14:00:00Z")),
            h.vm.ready().hourly?.map { it.startTime },
        )
    }

    @Test
    fun `entering a framing fetches once and re-entering does not refetch`() = runTest(dispatcher) {
        val h = harness()
        advanceUntilIdle()

        h.vm.setForecastMode(ForecastMode.HOURLY)
        advanceUntilIdle()
        assertEquals(1, h.transport.hourlyFetches)
        assertNotNull(h.vm.ready().hourly)

        h.vm.setForecastMode(ForecastMode.HOURLY)
        h.vm.setForecastMode(ForecastMode.HOURLY)
        advanceUntilIdle()
        assertEquals(1, h.transport.hourlyFetches)
    }

    @Test
    fun `a Daily default fetches the hours too, so Tonight can borrow today's high`() = runTest(dispatcher) {
        // Found in review: the combined day borrows from the hourly forecast,
        // which used to be fetched only when Hourly was viewed — a user who
        // opens on Daily would never have had hours to borrow from.
        val h = harness(config = ViewConfig.DEFAULT.setDefaultForecastMode(ForecastMode.DAILY))
        advanceUntilIdle()
        assertEquals(1, h.transport.dailyFetches)
        assertEquals(1, h.transport.hourlyFetches)
        assertNotNull(h.vm.ready().hourly)
        assertNotNull(h.vm.ready().daily)
        // And an hourly failure must not cost Daily its periods.
        val failing = harness(config = ViewConfig.DEFAULT.setDefaultForecastMode(ForecastMode.DAILY))
        failing.transport.failHourly = true
        advanceUntilIdle()
        assertNotNull(failing.vm.ready().daily)
        assertNull(failing.vm.ready().forecastError, "the shown framing loaded; the other's failure is not its error")
    }

    @Test
    fun `the extended source is asked only when the user wants more days than NWS forecasts`() = runTest(dispatcher) {
        // Seven days is NWS's reach: Daily needs no second request.
        val week = harness(config = ViewConfig.DEFAULT.setDefaultForecastMode(ForecastMode.DAILY))
        advanceUntilIdle()
        assertEquals(0, week.transport.extendedFetches)
        assertNull(week.vm.ready().extendedDaily)
        // Nine: MET Norway is fetched once and its days reach the state.
        val fortnight =
            harness(config = ViewConfig.DEFAULT.setDefaultForecastMode(ForecastMode.DAILY).setDailyDays(9))
        advanceUntilIdle()
        assertEquals(1, fortnight.transport.extendedFetches)
        assertEquals(2, fortnight.vm.ready().extendedDaily?.size)
        // Hourly never needs it, whatever the setting.
        val hourly = harness(config = ViewConfig.DEFAULT.setDailyDays(9))
        advanceUntilIdle()
        assertEquals(0, hourly.transport.extendedFetches)
    }

    @Test
    fun `inside NWS's week the extended source is asked for the night an evening forecast lacks`() =
        runTest(dispatcher) {
            // Seven days, high and low: the last row is an afternoon with no
            // night, and MET has the low it lacks.
            val evening = harness(config = ViewConfig.DEFAULT.setDefaultForecastMode(ForecastMode.DAILY))
            evening.transport.daily = DAILY_EVENING
            advanceUntilIdle()
            assertEquals(1, evening.transport.extendedFetches)
            assertNotNull(evening.vm.ready().extendedDaily)
            // Cut to one day, the lone afternoon is still the last row shown.
            // Day and night tiles have no low to fill: nothing is asked.
            val halfDay =
                harness(
                    config =
                        ViewConfig.DEFAULT
                            .setDefaultForecastMode(ForecastMode.DAILY)
                            .setDailyStyle(DailyStyle.HALF_DAY),
                )
            halfDay.transport.daily = DAILY_EVENING
            advanceUntilIdle()
            assertEquals(0, halfDay.transport.extendedFetches)
        }

    @Test
    fun `abroad a failed MET fetch is the Daily view's error, and tapping Daily retries it`() =
        runTest(dispatcher) {
            val h = harness()
            h.transport.abroad = true
            advanceUntilIdle()
            assertTrue(h.vm.ready().snapshot.fromForecast, "the reading itself came from MET")

            // MET goes down; Daily has nothing of NWS's to fall back on.
            h.transport.failMet = true
            h.vm.setForecastMode(ForecastMode.DAILY)
            advanceUntilIdle()
            assertNotNull(h.vm.ready().forecastError, "an error, not a false 'No forecast'")
            assertNull(h.vm.ready().extendedDaily)

            // Same-chip tap retries — the days stayed null, so they are refetched.
            h.transport.failMet = false
            h.vm.setForecastMode(ForecastMode.DAILY)
            advanceUntilIdle()
            assertEquals(2, h.vm.ready().extendedDaily?.size)
            assertNull(h.vm.ready().forecastError)
        }

    @Test
    fun `refresh clears forecasts and refetches the active framing`() = runTest(dispatcher) {
        val h = harness()
        advanceUntilIdle()
        h.vm.setForecastMode(ForecastMode.DAILY)
        advanceUntilIdle()
        assertEquals(1, h.transport.dailyFetches)

        h.vm.refresh()
        advanceUntilIdle()
        assertEquals(2, h.transport.dailyFetches)
        assertNotNull(h.vm.ready().daily)
    }

    @Test
    fun `a failed framing keeps its error to itself and retries on re-entry`() = runTest(dispatcher) {
        val h = harness()
        advanceUntilIdle()
        h.vm.setForecastMode(ForecastMode.HOURLY)
        advanceUntilIdle()

        h.transport.failDaily = true
        h.vm.setForecastMode(ForecastMode.DAILY)
        advanceUntilIdle()
        assertNotNull(h.vm.ready().forecastError)
        assertNull(h.vm.ready().daily)

        // Back on Hourly the loaded strip shows — Daily's error stays Daily's.
        h.vm.setForecastMode(ForecastMode.HOURLY)
        advanceUntilIdle()
        assertNull(h.vm.ready().forecastError)
        assertNotNull(h.vm.ready().hourly)

        // A failed framing stayed null, so re-entering retries — and succeeds.
        h.transport.failDaily = false
        h.vm.setForecastMode(ForecastMode.DAILY)
        advanceUntilIdle()
        assertEquals(2, h.transport.dailyFetches)
        assertNotNull(h.vm.ready().daily)
        assertNull(h.vm.ready().forecastError)
    }

    @Test
    fun `tapping the already-selected chip retries a failed framing`() = runTest(dispatcher) {
        val h = harness()
        advanceUntilIdle()

        h.transport.failDaily = true
        h.vm.setForecastMode(ForecastMode.DAILY)
        advanceUntilIdle()
        assertNotNull(h.vm.ready().forecastError)

        // Same-chip tap: the mode doesn't change, so this is the retry path.
        h.transport.failDaily = false
        h.vm.setForecastMode(ForecastMode.DAILY)
        advanceUntilIdle()
        assertEquals(2, h.transport.dailyFetches)
        assertNotNull(h.vm.ready().daily)
        assertNull(h.vm.ready().forecastError)

        // The other half of the same-chip contract: once data is loaded,
        // tapping the selected chip again must NOT re-hit the API.
        h.vm.setForecastMode(ForecastMode.DAILY)
        advanceUntilIdle()
        assertEquals(2, h.transport.dailyFetches)
    }

    @Test
    fun `refresh discards the result of a fetch that was in flight when it cleared`() = runTest(dispatcher) {
        val h = harness()
        advanceUntilIdle()

        // Park the daily fetch mid-flight, then refresh while it's suspended.
        val gate = CompletableDeferred<Unit>()
        h.transport.gateDaily = gate
        h.vm.setForecastMode(ForecastMode.DAILY)
        runCurrent()
        assertEquals(1, h.transport.dailyFetches)

        h.vm.refresh()
        runCurrent()

        // The parked fetch completes with pre-refresh data; the clear (queued
        // behind the mutex) must wipe it, and the post-refresh ensure must
        // fetch fresh — the stale result never survives as "current".
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(2, h.transport.dailyFetches)
        assertNotNull(h.vm.ready().daily)
    }

    @Test
    fun `opening a folded module is session state the ready state carries, and folds back`() = runTest(dispatcher) {
        val h = harness(config = ViewConfig.DEFAULT.setCollapsible(ModuleKey.Forecast, true))
        advanceUntilIdle()
        assertEquals(emptySet<ModuleKey>(), h.vm.ready().expanded)

        h.vm.setExpanded(ModuleKey.Forecast, true)
        advanceUntilIdle()
        assertEquals(setOf(ModuleKey.Forecast), h.vm.ready().expanded)
        // Nothing was written: the fold is the module's resting form, so the
        // stored config still says collapsible and nothing else.
        assertTrue(h.vm.ready().config.items.first { it.module == ModuleKey.Forecast }.collapsible)

        h.vm.setExpanded(ModuleKey.Forecast, false)
        advanceUntilIdle()
        assertEquals(emptySet<ModuleKey>(), h.vm.ready().expanded)
    }

    @Test
    fun `the config default drives the opening framing until setMode overrides it`() = runTest(dispatcher) {
        val h = harness(config = ViewConfig.DEFAULT.setDefaultForecastMode(ForecastMode.DAILY))
        advanceUntilIdle()

        // The persisted default opened Daily — and fetched it, unprompted.
        assertEquals(ForecastMode.DAILY, h.vm.ready().forecastMode)
        assertEquals(1, h.transport.dailyFetches)

        h.vm.setForecastMode(ForecastMode.HOURLY)
        advanceUntilIdle()
        assertEquals(ForecastMode.HOURLY, h.vm.ready().forecastMode)
    }

    @Test
    fun `the remembered reading fills the first paint until the live one lands`() = runTest(dispatcher) {
        val snapshots = InMemorySnapshotCache()
        snapshots.put(remembered)

        val h = harness(snapshots = snapshots)
        // Park the observation so we're looking at the app exactly as the user
        // does on launch: the fetch has started and has not come back.
        h.transport.gateObservation = CompletableDeferred()
        val gate = h.transport.gateObservation!!
        advanceUntilIdle()

        // Not "…": the last reading, shown as refreshing because it is.
        assertEquals(64.0, h.vm.ready().snapshot.temperatureF)
        assertTrue(h.vm.ready().refreshing)

        gate.complete(Unit)
        advanceUntilIdle()
        // The live reading (20°C = 68°F) has taken over, refresh done.
        assertEquals(68.0, h.vm.ready().snapshot.temperatureF)
        assertFalse(h.vm.ready().refreshing)
    }

    @Test
    fun `a slow cache read never replaces a live reading that already arrived`() = runTest(dispatcher) {
        // The seed races the fetch it was started alongside, and on a warm
        // point cache the fetch can win. Force that order: the cache read only
        // returns after the live reading is already on screen.
        val gate = CompletableDeferred<Unit>()
        val slow =
            object : SnapshotCache {
                override suspend fun get(): CachedSnapshot? {
                    gate.await()
                    return remembered
                }

                override suspend fun put(entry: CachedSnapshot) = Unit
            }

        val h = harness(snapshots = slow)
        advanceUntilIdle()
        assertEquals(68.0, h.vm.ready().snapshot.temperatureF)

        gate.complete(Unit)
        advanceUntilIdle()
        // Still the live reading — the stale one arrived late and was dropped.
        assertEquals(68.0, h.vm.ready().snapshot.temperatureF)
        assertFalse(h.vm.ready().refreshing)
    }

    @Test
    fun `a failed fetch keeps the reading on screen rather than replacing it with an error`() =
        runTest(dispatcher) {
            val snapshots = InMemorySnapshotCache()
            snapshots.put(remembered)
            var exports = 0

            // The offline cold start: the remembered reading is all we have,
            // and the fetch that would have replaced it fails.
            val h = harness(snapshots = snapshots, onSnapshotLoaded = { exports++ })
            h.transport.offline = true
            advanceUntilIdle()

            assertEquals(64.0, h.vm.ready().snapshot.temperatureF)
            assertNotNull(h.vm.ready().refreshError)
            assertFalse(h.vm.ready().refreshing)
            // Nothing new was fetched, so nothing was handed to the watch —
            // re-exporting the retained reading would look like a new one.
            assertEquals(0, exports)

            // Retrying clears the message and takes the live reading.
            h.transport.offline = false
            h.vm.refresh()
            advanceUntilIdle()
            assertEquals(68.0, h.vm.ready().snapshot.temperatureF)
            assertNull(h.vm.ready().refreshError)
            assertEquals(1, exports)
        }

    @Test
    fun `a fetch that fails before the seed lands still keeps the reading`() = runTest(dispatcher) {
        // The offline cold start's real ordering: a DNS failure with no
        // connectivity returns in a millisecond or two, while the first read
        // of the store is still opening and parsing a file. The remembered
        // reading must survive that, or it survives only when it wasn't
        // needed. Parks the seed's read; later reads run at speed.
        val gate = CompletableDeferred<Unit>()
        val slowFirstRead =
            object : SnapshotCache {
                private var parked = false

                override suspend fun get(): CachedSnapshot? {
                    if (!parked) {
                        parked = true
                        gate.await()
                    }
                    return remembered
                }

                override suspend fun put(entry: CachedSnapshot) = Unit
            }

        val h = harness(snapshots = slowFirstRead)
        h.transport.offline = true
        advanceUntilIdle()

        // The seed is still parked, and the fetch has already failed.
        assertEquals(64.0, h.vm.ready().snapshot.temperatureF)
        assertNotNull(h.vm.ready().refreshError)

        // The seed arriving late changes nothing — it declines to write over
        // a state that is no longer Loading.
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(64.0, h.vm.ready().snapshot.temperatureF)
        assertNotNull(h.vm.ready().refreshError)
    }

    @Test
    fun `a reading that appears after the seed ran is still found by a later failure`() = runTest(dispatcher) {
        // The seed runs once, in init — so a reading that only becomes
        // available later (the background poll stored one between attempts)
        // is reachable only if every failure looks for itself. Otherwise one
        // empty read at startup hides it for the rest of the session.
        val store =
            object : SnapshotCache {
                var available = false

                override suspend fun get(): CachedSnapshot? = remembered.takeIf { available }

                override suspend fun put(entry: CachedSnapshot) = Unit
            }

        val h = harness(snapshots = store)
        h.transport.offline = true
        advanceUntilIdle()
        assertTrue(h.vm.state.value is HomeUiState.Error) // nothing to show yet

        store.available = true
        h.vm.refresh()
        advanceUntilIdle()
        assertEquals(64.0, h.vm.ready().snapshot.temperatureF)
        assertNotNull(h.vm.ready().refreshError)
    }

    @Test
    fun `with nothing on screen a failed fetch still shows the error, as before`() = runTest(dispatcher) {
        val h = harness()
        h.transport.offline = true
        advanceUntilIdle()

        // No remembered reading to protect, so the error screen is the only
        // honest thing to show — the pre-existing behaviour, unchanged.
        assertTrue(h.vm.state.value is HomeUiState.Error)
    }

    @Test
    fun `nothing worth remembering means the quiet placeholder, as before`() = runTest(dispatcher) {
        val h = harness()
        h.transport.gateObservation = CompletableDeferred()
        val gate = h.transport.gateObservation!!
        advanceUntilIdle()

        assertEquals(HomeUiState.Loading, h.vm.state.value)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(68.0, h.vm.ready().snapshot.temperatureF)
    }

    @Test
    fun `sun times are off until the config asks for them`() = runTest(dispatcher) {
        val off = harness()
        advanceUntilIdle()
        assertTrue(off.vm.ready().sunDays.isEmpty(), "the opt-in ships off")

        val on = harness(config = ViewConfig.DEFAULT.toggle(ModuleKey.Sun))
        advanceUntilIdle()
        assertTrue(on.vm.ready().sunDays.isNotEmpty(), "switched on, the glance carries them")
    }

    /** A record already holding NOW's day and the day before, at the
     * default location — as if the app had been opened yesterday. */
    private suspend fun recordedHistory(store: FakePreferencesDataStore = FakePreferencesDataStore()): DayRangeHistory {
        val history = DayRangeHistory(store)
        val key = PointCacheKey.of(WeatherLocation.DEFAULT)
        history.record(key, listOf(DayRange(LocalDate(2026, 7, 30), 84.0, 66.0)), LocalDate(2026, 7, 30))
        history.record(key, listOf(DayRange(LocalDate(2026, 7, 31), 81.0, 70.0)), LocalDate(2026, 7, 30))
        return history
    }

    @Test
    fun `vs yesterday is published once its module is switched on, and only then`() = runTest(dispatcher) {
        val h = harness(dayHistory = recordedHistory())
        advanceUntilIdle()
        assertNull(h.vm.ready().dayComparison, "hidden: nothing")
        h.configRepository.update { it.toggle(ModuleKey.VsYesterday) }
        advanceUntilIdle()
        assertEquals(
            DayComparison(DayRange(LocalDate(2026, 7, 31), 81.0, 70.0), DayRange(LocalDate(2026, 7, 30), 84.0, 66.0)),
            h.vm.ready().dayComparison,
        )
    }

    /** A record holding only today, at the default location: as if the app
     * were first opened this morning, with no yesterday of its own. */
    private suspend fun todayOnlyHistory(): DayRangeHistory {
        val history = DayRangeHistory(FakePreferencesDataStore())
        history.record(
            PointCacheKey.of(WeatherLocation.DEFAULT),
            listOf(DayRange(LocalDate(2026, 7, 31), 81.0, 70.0)),
            LocalDate(2026, 7, 31),
        )
        return history
    }

    @Test
    fun `yesterday comes from what the station measured, even on the first day`() = runTest(dispatcher) {
        val h = harness(config = ViewConfig.DEFAULT.toggle(ModuleKey.VsYesterday), dayHistory = todayOnlyHistory())
        h.transport.observedRange = YESTERDAY_OBSERVED
        h.vm.refresh()
        advanceUntilIdle()
        assertEquals(
            DayRange(LocalDate(2026, 7, 30), 86.0, 68.0, observed = true),
            h.vm.ready().dayComparison?.yesterday,
        )
        assertFalse(h.vm.ready().dayComparison!!.todayHighSoFar, "the forecast had a high; nothing borrowed")
    }

    @Test
    fun `a measured yesterday outranks the recorded forecast, and is fetched once`() = runTest(dispatcher) {
        val h = harness(dayHistory = recordedHistory())
        h.transport.observedRange = YESTERDAY_OBSERVED
        advanceUntilIdle()
        h.configRepository.update { it.toggle(ModuleKey.VsYesterday) }
        advanceUntilIdle()
        assertEquals(
            DayRange(LocalDate(2026, 7, 30), 86.0, 68.0, observed = true),
            h.vm.ready().dayComparison?.yesterday,
        )
        assertEquals(1, h.transport.yesterdayFetches)
        h.vm.refresh()
        advanceUntilIdle()
        assertEquals(1, h.transport.yesterdayFetches, "a finished day is not fetched again")
    }

    @Test
    fun `no measured day is recorded while the place's own zone is unknown`() = runTest(dispatcher) {
        // No zone from NWS and none on the place: the device's zone would cut
        // the wrong calendar day, and a measured day is never corrected.
        val h =
            harness(
                config = ViewConfig.DEFAULT.toggle(ModuleKey.VsYesterday),
                points = POINTS_NO_ZONE,
                zone = { TimeZone.of("Pacific/Honolulu") },
                dayHistory = todayOnlyHistory(),
            )
        h.transport.observedRange = YESTERDAY_OBSERVED
        h.vm.refresh()
        advanceUntilIdle()
        assertEquals(emptyList<String>(), h.transport.observedRangeStarts)
    }

    @Test
    fun `yesterday is not measured until its last reports have had time to arrive`() = runTest(dispatcher) {
        // 1am in New York: the 11pm report may not be in the API yet.
        var now = Instant.parse("2026-07-31T05:00:00Z")
        val h =
            harness(
                config = ViewConfig.DEFAULT.toggle(ModuleKey.VsYesterday),
                clock = { now },
                dayHistory = todayOnlyHistory(),
            )
        h.transport.observedRange = YESTERDAY_OBSERVED
        h.vm.refresh()
        advanceUntilIdle()
        assertEquals(0, h.transport.yesterdayFetches, "too early")
        now = Instant.parse("2026-07-31T07:00:00Z")
        h.vm.refresh()
        advanceUntilIdle()
        assertEquals(
            DayRange(LocalDate(2026, 7, 30), 86.0, 68.0, observed = true),
            h.vm.ready().dayComparison?.yesterday,
        )
    }

    @Test
    fun `with no measurement the record's own yesterday stands in`() = runTest(dispatcher) {
        val failing = harness(config = ViewConfig.DEFAULT.toggle(ModuleKey.VsYesterday), dayHistory = recordedHistory())
        failing.transport.failObservedRange = true
        failing.vm.refresh()
        advanceUntilIdle()
        assertEquals(DayRange(LocalDate(2026, 7, 30), 84.0, 66.0), failing.vm.ready().dayComparison?.yesterday)

        // A station that reported only part of the day is no better.
        val partial = harness(config = ViewConfig.DEFAULT.toggle(ModuleKey.VsYesterday), dayHistory = recordedHistory())
        partial.transport.observedRange = observedFor(hours = 8..20)
        partial.vm.refresh()
        advanceUntilIdle()
        assertEquals(DayRange(LocalDate(2026, 7, 30), 84.0, 66.0), partial.vm.ready().dayComparison?.yesterday)
    }

    @Test
    fun `Customize's preview loads the comparison with the module still hidden`() = runTest(dispatcher) {
        val h = harness(dayHistory = recordedHistory())
        advanceUntilIdle()
        assertNull(h.vm.ready().previewDayComparison, "nothing loaded for a hidden module")
        h.vm.previewDayComparison()
        advanceUntilIdle()
        assertEquals(DayRange(LocalDate(2026, 7, 31), 81.0, 70.0), h.vm.ready().previewDayComparison?.today)
        assertNull(h.vm.ready().dayComparison, "the glance still does not show it")
    }

    @Test
    fun `with no forecast high for today, it is the warmest the station has measured so far`() = runTest(dispatcher) {
        // As if first opened in the evening: the record has tonight's low
        // but no high for today.
        val history = DayRangeHistory(FakePreferencesDataStore())
        history.record(
            PointCacheKey.of(WeatherLocation.DEFAULT),
            listOf(DayRange(LocalDate(2026, 7, 31), lowF = 70.0)),
            LocalDate(2026, 7, 31),
        )
        val h = harness(config = ViewConfig.DEFAULT.toggle(ModuleKey.VsYesterday), dayHistory = history)
        // Two reports so far today (6am and 7am in New York); now is 8:05am.
        h.transport.observedRange =
            """{"features":[
                {"properties":{"timestamp":"2026-07-31T10:00:00Z","temperature":{"value":28.0,"unitCode":"wmoUnit:degC"}}},
                {"properties":{"timestamp":"2026-07-31T11:00:00Z","temperature":{"value":30.0,"unitCode":"wmoUnit:degC"}}}
            ]}"""
        h.vm.refresh()
        advanceUntilIdle()
        val compared = h.vm.ready().dayComparison!!
        assertEquals(86.0, compared.today.highF!!, 0.01)
        assertTrue(compared.todayHighSoFar)
    }

    @Test
    fun `a high the day has already passed is shown, not the forecast for the hours left`() = runTest(dispatcher) {
        // The record says 81 for the day and 70 tonight. The station read
        // 35 °C (95 °F) at 1am and 15 °C (59 °F) at 7am; now is 8:05am.
        val h = harness(config = ViewConfig.DEFAULT.toggle(ModuleKey.VsYesterday), dayHistory = todayOnlyHistory())
        h.transport.observedRange =
            """{"features":[
                {"properties":{"timestamp":"2026-07-31T05:00:00Z","temperature":{"value":35.0,"unitCode":"wmoUnit:degC"}}},
                {"properties":{"timestamp":"2026-07-31T11:00:00Z","temperature":{"value":15.0,"unitCode":"wmoUnit:degC"}}}
            ]}"""
        h.vm.refresh()
        advanceUntilIdle()
        val compared = h.vm.ready().dayComparison!!
        assertEquals(95.0, compared.today.highF!!, 0.01)
        assertEquals(59.0, compared.today.lowF!!, 0.01)
        assertTrue(compared.todayHighSoFar)
        assertTrue(compared.todayLowSoFar)
    }

    @Test
    fun `a forecast the day has not reached yet stands`() = runTest(dispatcher) {
        val h = harness(config = ViewConfig.DEFAULT.toggle(ModuleKey.VsYesterday), dayHistory = todayOnlyHistory())
        // 25 °C (77 °F) at 7am: under the day's 81, over tonight's 70.
        h.transport.observedRange =
            """{"features":[
                {"properties":{"timestamp":"2026-07-31T11:00:00Z","temperature":{"value":25.0,"unitCode":"wmoUnit:degC"}}}
            ]}"""
        h.vm.refresh()
        advanceUntilIdle()
        val compared = h.vm.ready().dayComparison!!
        assertEquals(DayRange(LocalDate(2026, 7, 31), 81.0, 70.0), compared.today)
        assertFalse(compared.todayHighSoFar)
        assertFalse(compared.todayLowSoFar)
    }

    @Test
    fun `in the evening a forecast high the day never reached gives way to the measured one`() = runTest(dispatcher) {
        // 7:05pm in New York. The record says 81 for the day; NWS now lists
        // "Tonight" and no "Today"; the station reported every hour and
        // peaked at 25 °C (77 °F).
        val h =
            harness(
                config = ViewConfig.DEFAULT.toggle(ModuleKey.VsYesterday),
                clock = { EVENING },
                dayHistory = todayOnlyHistory(),
            )
        h.transport.daily = DAILY_EVENING_TIMED
        h.transport.observedRange = observedToday(hours = 0..18)
        h.vm.refresh()
        advanceUntilIdle()
        val compared = h.vm.ready().dayComparison!!
        assertEquals(DayRange(LocalDate(2026, 7, 31), 77.0, 64.0), compared.today)
        assertTrue(compared.todayHighSoFar)
        assertFalse(compared.todayLowSoFar, "tonight's low is still ahead")
    }

    @Test
    fun `the forecast high stands in the evening when the station missed too much of the day`() = runTest(dispatcher) {
        val h =
            harness(
                config = ViewConfig.DEFAULT.toggle(ModuleKey.VsYesterday),
                clock = { EVENING },
                dayHistory = todayOnlyHistory(),
            )
        h.transport.daily = DAILY_EVENING_TIMED
        // Silent until noon: its 77 may not be the day's warmest.
        h.transport.observedRange = observedToday(hours = 12..18)
        h.vm.refresh()
        advanceUntilIdle()
        val compared = h.vm.ready().dayComparison!!
        assertEquals(DayRange(LocalDate(2026, 7, 31), 81.0, 64.0), compared.today)
        assertFalse(compared.todayHighSoFar)
    }

    @Test
    fun `a forecast fetch that fails in the evening does not settle the high`() = runTest(dispatcher) {
        val h =
            harness(
                config = ViewConfig.DEFAULT.toggle(ModuleKey.VsYesterday),
                clock = { EVENING },
                dayHistory = todayOnlyHistory(),
            )
        h.transport.failDaily = true
        h.transport.observedRange = observedToday(hours = 0..18)
        h.vm.refresh()
        advanceUntilIdle()
        val compared = h.vm.ready().dayComparison!!
        assertEquals(81.0, compared.today.highF!!, 0.01)
        assertFalse(compared.todayHighSoFar, "no forecast to say the daytime is over")
    }

    @Test
    fun `vs tomorrow alone loads the comparison, with tomorrow's forecast in it`() = runTest(dispatcher) {
        val h = harness(clock = { EVENING }, dayHistory = todayOnlyHistory())
        h.transport.daily = DAILY_EVENING_TIMED
        advanceUntilIdle()
        assertNull(h.vm.ready().dayComparison, "neither module shown: nothing")
        h.configRepository.update { it.toggle(ModuleKey.VsTomorrow) }
        advanceUntilIdle()
        val compared = h.vm.ready().dayComparison!!
        assertEquals(DayRange(LocalDate(2026, 8, 1), 83.0, 66.0), compared.tomorrow)
        assertEquals(DayRange(LocalDate(2026, 7, 31), 81.0, 64.0), compared.today)
        // Switching it off again, with vs. yesterday off too, clears it.
        h.configRepository.update { it.toggle(ModuleKey.VsTomorrow) }
        advanceUntilIdle()
        assertNull(h.vm.ready().dayComparison)
    }

    @Test
    fun `tomorrow is compared with the same today vs yesterday shows, measured high included`() = runTest(dispatcher) {
        val h =
            harness(
                config = ViewConfig.DEFAULT.toggle(ModuleKey.VsYesterday).toggle(ModuleKey.VsTomorrow),
                clock = { EVENING },
                dayHistory = todayOnlyHistory(),
            )
        h.transport.daily = DAILY_EVENING_TIMED
        h.transport.observedRange = observedToday(hours = 0..18)
        h.vm.refresh()
        advanceUntilIdle()
        val compared = h.vm.ready().dayComparison!!
        assertEquals(77.0, compared.today.highF!!, 0.01)
        assertEquals("High 83° ↑6°\nLow 66° ↑2°", VsTomorrow.format(compared, Conventions.US))
    }

    @Test
    fun `today's reports are asked for once, then only the ones since`() = runTest(dispatcher) {
        var now = NOW
        val h =
            harness(
                config = ViewConfig.DEFAULT.toggle(ModuleKey.VsYesterday),
                clock = { now },
                dayHistory = todayOnlyHistory(),
            )
        h.transport.observedRange =
            """{"features":[
                {"properties":{"timestamp":"2026-07-31T05:00:00Z","temperature":{"value":35.0,"unitCode":"wmoUnit:degC"}}},
                {"properties":{"timestamp":"2026-07-31T11:00:00Z","temperature":{"value":15.0,"unitCode":"wmoUnit:degC"}}}
            ]}"""
        h.vm.refresh()
        advanceUntilIdle()
        val today = { h.transport.observedRangeStarts.filter { it != YESTERDAY_START } }
        assertEquals(listOf("2026-07-31T04:00:00Z"), today(), "the whole day so far, from midnight in New York")

        // An hour on, the station has one more report and the 1am one is no
        // longer in what is asked for. The day's high is still the 1am 95.
        now = NOW + 1.hours
        h.transport.observedRange =
            """{"features":[
                {"properties":{"timestamp":"2026-07-31T12:00:00Z","temperature":{"value":10.0,"unitCode":"wmoUnit:degC"}}}
            ]}"""
        h.vm.refresh()
        advanceUntilIdle()
        assertEquals("2026-07-31T09:00:00Z", today().last(), "two hours back of the last report counted")
        val compared = h.vm.ready().dayComparison!!
        assertEquals(95.0, compared.today.highF!!, 0.01)
        assertEquals(50.0, compared.today.lowF!!, 0.01)

        // A fetch that fails keeps what the earlier ones found.
        h.transport.failObservedRange = true
        h.vm.refresh()
        advanceUntilIdle()
        assertEquals(95.0, h.vm.ready().dayComparison!!.today.highF!!, 0.01)
    }

    @Test
    fun `a refresh of the same place keeps the comparison on screen`() = runTest(dispatcher) {
        val h = harness(config = ViewConfig.DEFAULT.toggle(ModuleKey.VsYesterday), dayHistory = recordedHistory())
        advanceUntilIdle()
        val shown = h.vm.ready().dayComparison
        assertTrue(shown != null)
        val seen = mutableListOf<DayComparison?>()
        backgroundScope.launch {
            h.vm.state.collect {
                (it as? HomeUiState.Ready)?.let { r ->
                    seen += r.dayComparison
                }
            }
        }
        h.vm.refresh()
        advanceUntilIdle()
        assertTrue(seen.none { it == null }, "never blanked: $seen")
        assertEquals(shown, h.vm.ready().dayComparison)
    }

    @Test
    fun `a load cut short by a newer one does not blank the comparison`() = runTest(dispatcher) {
        val store = FakePreferencesDataStore()
        val h = harness(config = ViewConfig.DEFAULT.toggle(ModuleKey.VsYesterday), dayHistory = recordedHistory(store))
        advanceUntilIdle()
        val shown = h.vm.ready().dayComparison
        assertTrue(shown != null)
        val seen = mutableListOf<DayComparison?>()
        backgroundScope.launch {
            h.vm.state.collect {
                (it as? HomeUiState.Ready)?.let { r ->
                    seen += r.dayComparison
                }
            }
        }
        // The first refresh's load parks on its write to the record (a real
        // DataStore suspends there too); the second refresh cancels it while
        // it is genuinely in flight.
        val gate = CompletableDeferred<Unit>()
        store.gate = gate
        h.vm.refresh()
        advanceUntilIdle()
        h.vm.refresh()
        advanceUntilIdle()
        gate.complete(Unit)
        advanceUntilIdle()
        assertTrue(seen.none { it == null }, "never blanked: $seen")
        assertEquals(shown, h.vm.ready().dayComparison)
    }

    @Test
    fun `a hidden sun module still has rows for Customize's preview`() = runTest(dispatcher) {
        val h = harness()
        advanceUntilIdle()
        assertTrue(h.vm.ready().sunDays.isEmpty(), "the glance does not carry them")
        assertTrue(h.vm.ready().previewSunDays.isNotEmpty(), "the preview does")
    }

    @Test
    fun `a forecast preview fetches its framing even with the grid hidden`() = runTest(dispatcher) {
        val h = harness(config = ViewConfig.DEFAULT.toggle(ModuleKey.Forecast))
        advanceUntilIdle()
        assertEquals(0, h.transport.dailyFetches, "hidden: nothing fetched for the glance")
        h.vm.previewForecast(ForecastMode.DAILY)
        advanceUntilIdle()
        assertEquals(1, h.transport.dailyFetches)
        assertTrue(h.vm.ready().daily != null, "the preview's framing has its days")
    }

    @Test
    fun `each framing's failure is its own, for a preview in the other framing`() = runTest(dispatcher) {
        val h = harness()
        h.transport.failDaily = true
        advanceUntilIdle()
        h.vm.previewForecast(ForecastMode.DAILY)
        advanceUntilIdle()
        assertTrue(h.vm.ready().dailyError != null)
        assertEquals(null, h.vm.ready().hourlyError, "the glance's hourly loaded fine")
    }

    @Test
    fun `sun times survive a failed fetch, because they were never fetched`() = runTest(dispatcher) {
        // The claim the feature is sold on: computed on device, so a dead
        // network cannot take them away. Seed a reading so the glance still
        // renders, then fail the observation.
        val snapshots = InMemorySnapshotCache()
        snapshots.put(remembered)
        val h = harness(config = ViewConfig.DEFAULT.toggle(ModuleKey.Sun), snapshots = snapshots)
        h.transport.offline = true
        advanceUntilIdle()

        assertNotNull(h.vm.ready().refreshError, "the fetch really did fail")
        assertTrue(h.vm.ready().sunDays.isNotEmpty(), "sun times do not depend on the fetch")
    }

    @Test
    fun `the location resolves before the fetch, so sun times need no successful load`() =
        runTest(dispatcher) {
            // Ordering guard: SunTimes.next must run before the fetch that can
            // throw. Park the observation and assert the events are already
            // there while it is still in flight.
            val snapshots = InMemorySnapshotCache()
            snapshots.put(remembered)
            val h = harness(config = ViewConfig.DEFAULT.toggle(ModuleKey.Sun), snapshots = snapshots)
            h.transport.gateObservation = CompletableDeferred()
            val gate = h.transport.gateObservation!!
            advanceUntilIdle()

            assertTrue(h.vm.ready().sunDays.isNotEmpty(), "computed before the fetch returned")
            gate.complete(Unit)
            advanceUntilIdle()
        }

    @Test
    fun `the rows roll over at local midnight`() = runTest(dispatcher) {
        // Which day is "today" decays with the clock, and nothing else in the
        // ViewModel would notice. This is the whole defence against the glance
        // still heading its first row with yesterday's date.
        val zone = TimeZone.of("America/New_York")
        var now = Instant.parse("2026-08-14T03:59:00Z") // 11:59 PM on the 13th
        val h =
            harness(
                config = ViewConfig.DEFAULT.toggle(ModuleKey.Sun),
                clock = { now },
                zone = { zone },
            )
        advanceUntilIdle()
        assertEquals(LocalDate(2026, 8, 13), h.vm.ready().sunDays.first().date, "before midnight")
        assertEquals(LocalDate(2026, 8, 14), h.vm.ready().sunDays[1].date, "tomorrow follows today")

        now = Instant.parse("2026-08-14T04:05:00Z") // 12:05 AM on the 14th
        h.vm.refreshSunTimes()
        advanceUntilIdle()
        assertEquals(LocalDate(2026, 8, 14), h.vm.ready().sunDays.first().date, "after midnight")
    }

    @Test
    fun `each row's times belong to that row's date`() = runTest(dispatcher) {
        // The reason day rows replaced "the next of each": a row carrying a
        // date must not carry another day's times.
        val zone = TimeZone.of("America/New_York")
        val h =
            harness(
                config = ViewConfig.DEFAULT.toggle(ModuleKey.Sun),
                clock = { Instant.parse("2026-08-14T17:00:00Z") },
                zone = { zone },
            )
        advanceUntilIdle()
        h.vm.ready().sunDays.forEach { day ->
            assertEquals(day.date, day.sunrise!!.toLocalDateTime(zone).date, "sunrise on its own date")
            assertEquals(day.date, day.sunset!!.toLocalDateTime(zone).date, "sunset on its own date")
        }
    }

    @Test
    fun `a hidden forecast grid fetches nothing at all`() = runTest(dispatcher) {
        // The reason "off" is worth having: a view nobody is looking at should
        // not cost a round trip. The old NOW mode already skipped the fetch;
        // that must survive the move from screen mode to module visibility.
        val h = harness(config = ViewConfig.DEFAULT.setVisible(ModuleKey.Forecast, false))
        advanceUntilIdle()
        assertEquals(0, h.transport.hourlyFetches)
        assertEquals(0, h.transport.dailyFetches)
        // …and switching it back on fetches for the framing it opens in.
        h.configRepository.update { it.setVisible(ModuleKey.Forecast, true) }
        advanceUntilIdle()
        assertEquals(1, h.transport.hourlyFetches)
    }

    @Test
    fun `a hidden forecast reports no error even when a fetch failed earlier`() = runTest(dispatcher) {
        // A stale message about a grid that is not on screen is a message with
        // nothing to point at.
        val h = harness(config = ViewConfig.DEFAULT.setDefaultForecastMode(ForecastMode.DAILY))
        h.transport.failDaily = true
        advanceUntilIdle()
        assertNotNull(h.vm.ready().forecastError)
        h.configRepository.update { it.setVisible(ModuleKey.Forecast, false) }
        advanceUntilIdle()
        assertNull(h.vm.ready().forecastError)
    }

    @Test
    fun `times read in the place's zone, not the device's`() = runTest(dispatcher) {
        // The bug saved places made reachable: the fixture point is in New
        // York, so a device sitting in Los Angeles must still be told New York
        // time — a saved place hours away is arguably the main reason to save
        // one, and "Sunset 10:48 PM" for somewhere the sun sets at 7:48 is
        // wrong rather than merely surprising.
        val h = harness(zone = { TimeZone.of("America/Los_Angeles") })
        advanceUntilIdle()
        assertEquals(TimeZone.of("America/New_York"), h.vm.ready().zone)
    }

    @Test
    fun `sun rows and the zone they read in never disagree, even mid-switch`() = runTest(dispatcher) {
        // The frame this guards: switching places keeps the PREVIOUS place's
        // reading on screen while the new fetch is in flight, but republishes
        // sun rows for the new place immediately. If the zone were re-derived
        // downstream — from the stale snapshot, or from a separately-published
        // flow — that frame would format the new place's instants at the old
        // place's offset, which is the very bug the zone work removes.
        //
        // Asserted as an invariant rather than a sequence: whatever the state
        // is, the rows and their zone came from one value.
        val h = harness(config = ViewConfig.DEFAULT.toggle(ModuleKey.Sun))
        advanceUntilIdle()
        val ready = h.vm.ready()
        assertEquals(TimeZone.of("America/New_York"), ready.zone)
        // Every row's date is a date IN that zone — the check that fails if
        // the two are ever sourced independently.
        ready.sunDays.forEach { day ->
            val sunrise = day.sunrise
            if (sunrise != null) {
                assertEquals(day.date, sunrise.toLocalDateTime(ready.zone).date, "sunrise on its own date")
            }
        }
    }

    @Test
    fun `switching places never shows the new place's sun rows at the old place's offset`() =
        runTest(dispatcher) {
            // The reviewed frame: `refresh` deliberately keeps the PREVIOUS
            // place's reading on screen while the new fetch is in flight, but
            // republishes sun rows for the new place straight away. If the sun
            // zone were re-derived from that stale snapshot, the new place's
            // instants would be formatted at the old place's offset for a full
            // network round trip.
            var place: WeatherLocation? = null
            val h =
                harness(
                    config = ViewConfig.DEFAULT.toggle(ModuleKey.Sun),
                    place = { place },
                    zone = { TimeZone.of("Asia/Tokyo") },
                )
            advanceUntilIdle()
            assertEquals(TimeZone.of("America/New_York"), h.vm.ready().zone, "settled on the first place")

            // Switch, and hold the fetch open so the old reading stays up.
            val gate = CompletableDeferred<Unit>()
            h.transport.gateObservation = gate
            h.transport.westLatPrefix = "47.6"
            place = WeatherLocation(47.6, -122.3, "Seattle, WA")
            h.vm.refresh()
            runCurrent()

            // Mid-switch: the reading on screen is still the old place's, and
            // the new place's zone is not known yet (nothing cached for it), so
            // the rows were computed in the DEVICE's zone — and must be
            // reported in it. The stale snapshot's New York must not leak in.
            val midSwitch = h.vm.ready()
            assertTrue(midSwitch.refreshing, "the old reading is still on screen")
            assertEquals(TimeZone.of("Asia/Tokyo"), midSwitch.zone, "rows and zone agree mid-switch")

            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(TimeZone.of("America/Los_Angeles"), h.vm.ready().zone, "settles on the new place")
        }

    @Test
    fun `the observed time is formatted in the reading's own zone`() = runTest(dispatcher) {
        // Not the screen's zone: during a place switch the reading on screen is
        // still the previous place's, and formatting it at the new place's
        // offset would put a time on it that never happened.
        val h = harness(zone = { TimeZone.of("Asia/Tokyo") })
        advanceUntilIdle()
        assertEquals("America/New_York", h.vm.ready().snapshot.timeZone)
        assertEquals(TimeZone.of("America/New_York"), h.vm.ready().snapshot.zone)
    }

    @Test
    fun `a device zone that changes later cannot re-format rows already computed`() = runTest(dispatcher) {
        // The place's zone is unknown here (this point carries none), so the
        // rows are worked out in the DEVICE's zone. That resolved zone has to
        // be stored with them: if only the "unknown" were kept, the screen
        // would resolve the device zone AGAIN at render time — a second
        // reading of a value that really can change in between (travel, a DST
        // boundary, a settings change), leaving the rows computed at one
        // offset and labelled at another.
        //
        // Unlike two writes inside one function body, these two readings are
        // separated by real time and by unrelated flow emissions, so nothing
        // conflates the gap away.
        var deviceZone = TimeZone.of("America/Los_Angeles")
        val h =
            harness(
                config = ViewConfig.DEFAULT.toggle(ModuleKey.Sun),
                points = POINTS_NO_ZONE,
                zone = { deviceZone },
            )
        advanceUntilIdle()
        assertEquals(TimeZone.of("America/Los_Angeles"), h.vm.ready().zone, "rows were computed in the device zone")
        val rows = h.vm.ready().sunDays
        assertTrue(rows.isNotEmpty())

        // The phone moves. Nothing republishes the rows — but an unrelated
        // config edit makes the state re-emit, which is where a re-resolved
        // fallback would leak in.
        deviceZone = TimeZone.of("Asia/Tokyo")
        h.configRepository.update { it.setDensity(Density.COMPACT) }
        advanceUntilIdle()

        val after = h.vm.ready()
        assertEquals(Density.COMPACT, after.config.density, "the unrelated edit did land")
        assertEquals(
            TimeZone.of("America/Los_Angeles"),
            after.zone,
            "the rows still read in the zone they were computed in",
        )
        assertEquals(rows, after.sunDays, "and they are the same rows")
    }

    @Test
    fun `an unknown zone falls back to the device's rather than failing`() = runTest(dispatcher) {
        // A point that carries no zone (an older cached lookup) must leave the
        // app exactly as it always behaved.
        val h = harness(zone = { TimeZone.of("America/Los_Angeles") }, points = POINTS_NO_ZONE)
        advanceUntilIdle()
        assertEquals(TimeZone.of("America/Los_Angeles"), h.vm.ready().zone)
    }

    @Test
    fun `sun rows are worked out for the place's day, not the device's`() = runTest(dispatcher) {
        // 02:00 UTC on the 15th is 22:00 on the 14th in New York (the fixture
        // point) but 11:00 on the 15th in Tokyo (the device). With the sun
        // module on, the first row must be the PLACE's today — the day rows
        // exist to say which date a time belongs to, so taking the date from
        // the wrong zone defeats them.
        //
        // Not 04:00Z: that is exactly midnight in New York, so the two zones
        // would agree on the date and the test would pass either way.
        val h =
            harness(
                config = ViewConfig.DEFAULT.toggle(ModuleKey.Sun),
                clock = { Instant.parse("2026-08-15T02:00:00Z") },
                zone = { TimeZone.of("Asia/Tokyo") },
            )
        advanceUntilIdle()
        assertEquals(LocalDate(2026, 8, 14), h.vm.ready().sunDays.first().date)
    }

    @Test
    fun `resizeModule persists the new footprint for that field only`() = runTest(dispatcher) {
        val h = harness()
        advanceUntilIdle()
        h.vm.resizeModule(reading(WeatherField.CONDITIONS), ModuleSize(4, 1))
        advanceUntilIdle()
        val saved = h.configRepository.config.first()
        assertEquals(ModuleSize(4, 1), saved.items.first { it.module == reading(WeatherField.CONDITIONS) }.size)
        // The neighbours keep their sizes — the transform touches one field.
        assertEquals(ModuleSize(4, 2), saved.items.first { it.module == reading(WeatherField.TEMPERATURE) }.size)
        assertEquals(ModuleSize.CELL, saved.items.first { it.module == reading(WeatherField.WIND) }.size)
    }

    @Test
    fun `moveModule persists the dropped order`() = runTest(dispatcher) {
        val h = harness()
        advanceUntilIdle()
        h.vm.moveModule(reading(WeatherField.TEMPERATURE), 1)
        advanceUntilIdle()
        assertEquals(
            listOf(reading(WeatherField.CONDITIONS), reading(WeatherField.TEMPERATURE), ModuleKey.Forecast),
            h.configRepository.config.first().visible.map { it.module },
        )
    }

    @Test
    fun `overlapping arrange edits compose rather than the stale one winning`() = runTest(dispatcher) {
        // A drag emits edits faster than DataStore writes them. Park the store
        // so BOTH edits are in flight at once, then release: each transform
        // must apply to the state the previous one produced. The read-then-save
        // pattern this guards against computed both transforms from the same
        // original config, so whichever wrote last silently erased the other.
        val h = harness()
        advanceUntilIdle()
        val gate = CompletableDeferred<Unit>()
        h.configStore.gate = gate
        h.vm.moveModule(reading(WeatherField.TEMPERATURE), 1)
        h.vm.resizeModule(reading(WeatherField.CONDITIONS), ModuleSize(4, 1))
        runCurrent()
        h.configStore.gate = null
        gate.complete(Unit)
        advanceUntilIdle()
        val saved = h.configRepository.config.first()
        assertEquals(
            listOf(reading(WeatherField.CONDITIONS), reading(WeatherField.TEMPERATURE), ModuleKey.Forecast),
            saved.visible.map { it.module },
            "the move survived",
        )
        assertEquals(
            ModuleSize(4, 1),
            saved.items.first { it.module == reading(WeatherField.CONDITIONS) }.size,
            "the resize survived",
        )
    }

    private companion object {
        /** Fixed "now" for the repository's freshness rule; [remembered] is
         * stored at the same instant, so it is unambiguously fresh. */
        val NOW: Instant = Instant.parse("2026-07-31T12:05:00Z")

        /** A reading for the default location (no permission → DEFAULT), at a
         * temperature the live fixture never returns, so the assertions can
         * tell the two apart. */
        val remembered =
            CachedSnapshot(
                snapshot =
                    WeatherSnapshot(
                        locationLabel = "Brooklyn, NY",
                        temperatureF = 64.0,
                        conditions = "Cloudy",
                        windMph = null,
                        precipitationIn = null,
                        pressureInHg = null,
                        observedAt = Instant.parse("2026-07-31T11:40:00Z"),
                    ),
                latitude = WeatherLocation.DEFAULT.latitude,
                longitude = WeatherLocation.DEFAULT.longitude,
                savedAt = NOW,
            )

        const val POINTS =
            """{"properties":{"gridId":"OKX","gridX":33,"gridY":35,
                "forecastZone":"https://api.weather.gov/zones/forecast/NYZ072",
                "timeZone":"America/New_York",
                "relativeLocation":{"properties":{"city":"Brooklyn","state":"NY"}}}}"""

        /** A point in another zone, for testing a switch between places. */
        const val POINTS_WEST =
            """{"properties":{"gridId":"SEW","gridX":124,"gridY":67,
                "forecastZone":"https://api.weather.gov/zones/forecast/WAZ558",
                "timeZone":"America/Los_Angeles",
                "relativeLocation":{"properties":{"city":"Seattle","state":"WA"}}}}"""

        /** The same point with no timeZone — an older cached lookup, or a
         * response that simply omits it. */
        const val POINTS_NO_ZONE =
            """{"properties":{"gridId":"OKX","gridX":33,"gridY":35,
                "forecastZone":"https://api.weather.gov/zones/forecast/NYZ072",
                "relativeLocation":{"properties":{"city":"Brooklyn","state":"NY"}}}}"""
        const val STATIONS = """{"features":[{"properties":{"stationIdentifier":"KNYC"}}]}"""

        /** A report with every value the hourly forecast could otherwise
         * lend it (StandIn.fillGaps), so a load asks for the hours only
         * when a test means it to. */
        const val OBSERVATION =
            """{"properties":{"timestamp":"2026-07-31T12:00:00+00:00",
                "temperature":{"value":20.0,"unitCode":"wmoUnit:degC"},"textDescription":"Sunny",
                "windSpeed":{"value":10.0,"unitCode":"wmoUnit:km_h-1"},
                "relativeHumidity":{"value":50.0,"unitCode":"wmoUnit:percent"},
                "dewpoint":{"value":9.0,"unitCode":"wmoUnit:degC"}}}"""
        const val HOURLY =
            """{"properties":{"periods":[{"startTime":"2026-07-31T12:00:00+00:00",
                "temperature":72,"temperatureUnit":"F","windSpeed":"5 mph"}]}}"""

        /** Noon, 1 pm and 2 pm UTC, for watching hours go by. */
        const val HOURLY_THREE =
            """{"properties":{"periods":[
                {"startTime":"2026-07-31T12:00:00+00:00","temperature":72,"temperatureUnit":"F","windSpeed":"5 mph"},
                {"startTime":"2026-07-31T13:00:00+00:00","temperature":73,"temperatureUnit":"F","windSpeed":"5 mph"},
                {"startTime":"2026-07-31T14:00:00+00:00","temperature":74,"temperatureUnit":"F","windSpeed":"5 mph"}]}}"""

        /** Noon through 3 pm UTC, each a different temperature, for telling a
         * forecast-derived hero (the 2 pm hour) from the strip's leading
         * tile (3 pm). */
        const val HOURLY_FOUR =
            """{"properties":{"periods":[
                {"startTime":"2026-07-31T12:00:00+00:00","temperature":72,"temperatureUnit":"F","windSpeed":"5 mph"},
                {"startTime":"2026-07-31T13:00:00+00:00","temperature":73,"temperatureUnit":"F","windSpeed":"5 mph"},
                {"startTime":"2026-07-31T14:00:00+00:00","temperature":74,"temperatureUnit":"F","windSpeed":"5 mph"},
                {"startTime":"2026-07-31T15:00:00+00:00","temperature":80,"temperatureUnit":"F","windSpeed":"5 mph"}]}}"""

        /** Eight six-hour blocks, Sep 29 00Z through Sep 30 18Z. In New
         * York (the points fixture's zone) that is a full Sep 29 and a Sep 30
         * covered to the evening — two days — plus a lone Sep 28 block that
         * is rightly dropped. */
        val MET_NO =
            (0 until 8).joinToString(",", prefix = """{"properties":{"timeseries":[""", postfix = "]}}") { i ->
                val time = Instant.parse("2026-09-29T00:00:00Z") + (i * 6L * 3600).seconds
                """{"time":"$time","data":{"instant":{"details":{"air_temperature":20.0}},
                  "next_6_hours":{"summary":{"symbol_code":"cloudy"},
                  "details":{"air_temperature_max":22.0,"air_temperature_min":18.0,"precipitation_amount":0.0}}}}"""
            }

        /** What NWS answers for a point outside its territory. */
        const val NOT_NWS =
            """{"type":"https://api.weather.gov/problems/InvalidPoint","status":404}"""

        /** KNYC's reports for July 30 in New York (UTC-4): one an hour over
         * the local [hours], 30 °C (86 °F) at 3pm, 20 °C (68 °F) at 5am, 25 °C
         * otherwise. */
        fun observedFor(hours: IntRange = 0..23): String =
            hours.joinToString(",", prefix = """{"features":[""", postfix = "]}") { hour ->
                val at = Instant.parse("2026-07-30T04:00:00Z") + hour.hours
                val c = when (hour) {
                    15 -> 30.0
                    5 -> 20.0
                    else -> 25.0
                }
                """{"properties":{"timestamp":"$at","temperature":{"value":$c,"unitCode":"wmoUnit:degC"}}}"""
            }

        val YESTERDAY_OBSERVED = observedFor()

        /** 7:05pm on July 31 in New York: NWS's daytime period is over. */
        val EVENING: Instant = Instant.parse("2026-07-31T23:05:00Z")

        /** One report in each of these [hours] of July 31 in New York:
         * 20 °C (68 °F), but for 25 °C (77 °F) at 3pm. */
        fun observedToday(hours: IntRange): String =
            hours.joinToString(",", prefix = """{"features":[""", postfix = "]}") { hour ->
                val at = Instant.parse("2026-07-31T04:00:00Z") + hour.hours
                val c = if (hour == 15) 25.0 else 20.0
                """{"properties":{"timestamp":"$at","temperature":{"value":$c,"unitCode":"wmoUnit:degC"}}}"""
            }

        /** Midnight of July 30 in New York: where a fetch of the whole of
         * yesterday starts. */
        const val YESTERDAY_START = "2026-07-30T04:00:00Z"

        /** A morning forecast: it ends on a night, so every day has a low. */
        const val DAILY =
            """{"properties":{"periods":[{"name":"Today","isDaytime":true,
                "temperature":81,"temperatureUnit":"F","shortForecast":"Sunny"},
                {"name":"Tonight","isDaytime":false,
                "temperature":64,"temperatureUnit":"F","shortForecast":"Clear"}]}}"""

        /** The forecast as NWS gives it on the evening of July 31 in New
         * York, with its start times: "Tonight" first, and no "Today". */
        const val DAILY_EVENING_TIMED =
            """{"properties":{"periods":[{"name":"Tonight","isDaytime":false,
                "startTime":"2026-07-31T18:00:00-04:00",
                "temperature":64,"temperatureUnit":"F","shortForecast":"Clear"},
                {"name":"Saturday","isDaytime":true,
                "startTime":"2026-08-01T06:00:00-04:00",
                "temperature":83,"temperatureUnit":"F","shortForecast":"Sunny"},
                {"name":"Saturday Night","isDaytime":false,
                "startTime":"2026-08-01T18:00:00-04:00",
                "temperature":66,"temperatureUnit":"F","shortForecast":"Clear"}]}}"""

        /** An evening forecast: it ends on an afternoon NWS has given no
         * night for, as its fourteen half-days from "Tonight" always do. */
        const val DAILY_EVENING =
            """{"properties":{"periods":[{"name":"Tonight","isDaytime":false,
                "temperature":64,"temperatureUnit":"F","shortForecast":"Clear"},
                {"name":"Tuesday","isDaytime":true,
                "temperature":81,"temperatureUnit":"F","shortForecast":"Sunny"}]}}"""
    }
}
