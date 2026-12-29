package io.raylytics.justmyweather.data

import io.raylytics.justmyweather.data.metno.MetNoClient
import io.raylytics.justmyweather.data.nws.HttpResult
import io.raylytics.justmyweather.data.nws.HttpTransport
import io.raylytics.justmyweather.data.nws.NwsClient
import io.raylytics.justmyweather.data.nws.NwsHttpException
import io.raylytics.justmyweather.data.places.Place
import io.raylytics.justmyweather.view.WeatherField
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Covers the repository's label-fallback and point-caching behaviour — the
 * logic most likely to regress — by driving a real [NwsClient] over a routing
 * fake transport (no network).
 */
class WeatherRepositoryTest {
    /** Routes by endpoint so the same instance serves a full load and records
     * every URL, letting tests assert on cache reuse across calls. */
    private class RoutingTransport(
        private val points: String = POINTS,
        /** What /points answers with; 404 + [NOT_NWS] is a place abroad. */
        private val pointsStatus: Int = 200,
        private val metNo: String = MET_NO,
        /** What /stations answers with, nearest first; null fails it. */
        var stations: String? = STATIONS,
        /** Each station's latest reading by id; a missing id gets
         * [OBSERVATION], a null fails that station. */
        private val readings: Map<String, String?> = emptyMap(),
        /** What the hourly forecast answers with; null fails it. */
        private val hourly: String? = null,
    ) : HttpTransport {
        val requested = mutableListOf<String>()

        override suspend fun get(url: String, headers: Map<String, String>): HttpResult {
            requested += url
            if ("/points/" in url && !url.endsWith("/stations") && pointsStatus != 200) {
                return HttpResult(pointsStatus, points, null)
            }
            val body =
                when {
                    "/observations/latest" in url -> {
                        val id = url.substringAfter("/stations/").substringBefore("/")
                        if (id in readings) readings[id] ?: return HttpResult(500, "boom", null) else OBSERVATION
                    }
                    url.endsWith("/forecast/hourly") -> hourly ?: return HttpResult(500, "boom", null)
                    "/alerts/active" in url -> ALERTS
                    url.endsWith("/stations") -> stations ?: return HttpResult(500, "boom", null)
                    "/points/" in url -> points
                    "api.met.no" in url -> metNo
                    else -> error("unexpected url $url")
                }
            return HttpResult(200, body, null)
        }

        fun pointsLookups() = requested.count { "/points/" in it && !it.endsWith("/stations") }
    }

    private val honolulu = WeatherLocation(21.3, -157.9, label = "Honolulu")

    private fun repo(
        transport: RoutingTransport,
        cache: PointCache = InMemoryPointCache(),
        snapshots: SnapshotCache = InMemorySnapshotCache(),
        now: Instant = Instant.parse("2026-06-24T18:05:00Z"),
        metNo: MetNoClient? = null,
        nearest: suspend (Double, Double) -> Place? = { _, _ -> null },
    ) = WeatherRepository(
        NwsClient(transport = transport),
        cache,
        snapshots,
        clock = { now },
        metNo = metNo,
        nearest = nearest,
    )

    @Test
    fun `a backyard station's gaps come from the next two stations, listed once a session`() = runTest {
        fun station(id: String) = """{"properties":{"stationIdentifier":"$id"}}"""
        val transport =
            RoutingTransport(
                stations = """{"features":[${listOf("AW020", "KNUQ", "KPAO", "KSJC").joinToString(",") {
                    station(it)
                }}]}""",
                readings =
                    mapOf(
                        "AW020" to """{"properties":{"timestamp":"2026-06-24T18:00:00Z",
                            "temperature":{"value":12.0,"unitCode":"wmoUnit:degC"}}}""",
                        "KNUQ" to null,
                        "KPAO" to """{"properties":{"timestamp":"2026-06-24T17:47:00Z","textDescription":"Clear",
                            "presentWeather":[],"visibility":{"value":16090,"unitCode":"wmoUnit:m"}}}""",
                    ),
            )
        val repository = repo(transport)
        val first = repository.load(WeatherLocation.DEFAULT)
        assertEquals(12.0 * 9 / 5 + 32, first.temperatureF!!, 0.01, "the nearest station's own reading")
        assertEquals("Clear", first.conditions, "KNUQ failed, so from KPAO")
        assertEquals(0.0, first.precipitationIn, "a full station's dry hour")
        assertTrue(transport.requested.none { "KSJC" in it }, "two backups at most")
        val lists = transport.requested.count { it.endsWith("/stations") }
        repository.load(WeatherLocation.DEFAULT)
        assertEquals(lists, transport.requested.count { it.endsWith("/stations") }, "the list is kept")

        // No list at all: the reading is still the nearest station's.
        val noList = RoutingTransport(readings = mapOf("KNYC" to OBSERVATION))
        val cached = InMemoryPointCache()
        repo(noList, cache = cached).load(WeatherLocation.DEFAULT)
        noList.stations = null
        assertEquals("Partly Cloudy", repo(noList, cache = cached).load(WeatherLocation.DEFAULT).conditions)
    }

    /** Louisville on 2026-12-07: KLOU nearest and silent since 05:30Z. */
    private val louisvilleStations =
        """{"features":[${listOf("KLOU", "KSDF", "KJVY", "KBRY").joinToString(",") {
            """{"properties":{"stationIdentifier":"$it"}}"""
        }}]}"""
    private val morning = Instant.parse("2026-12-07T13:35:00Z")

    /** A station's report with every value the forecast could otherwise
     * lend; [description] null is a report that left the sky out. */
    private fun report(at: String, celsius: Double, name: String? = null, description: String? = "Cloudy") =
        """{"properties":{"timestamp":"$at",${name?.let { "\"stationName\":\"$it\"," }.orEmpty()}
            "temperature":{"value":$celsius,"unitCode":"wmoUnit:degC"},
            "windSpeed":{"value":10.0,"unitCode":"wmoUnit:km_h-1"},
            "relativeHumidity":{"value":80.0,"unitCode":"wmoUnit:percent"},
            "dewpoint":{"value":3.0,"unitCode":"wmoUnit:degC"},
            "textDescription":"${description.orEmpty()}"}}"""

    private val silentKlou = report("2026-12-07T05:30:00Z", 11.0, name = "Louisville, Bowman Field")

    @Test
    fun `a station that has stopped reporting gives way to the next one that still is`() = runTest {
        val transport =
            RoutingTransport(
                stations = louisvilleStations,
                readings =
                    mapOf(
                        "KLOU" to silentKlou,
                        "KSDF" to report("2026-12-07T13:10:00Z", 6.0, name = "Louisville International Airport"),
                        "KJVY" to report("2026-12-07T13:15:00Z", 5.0),
                    ),
            )
        val reading = repo(transport, now = morning).load(WeatherLocation.DEFAULT)
        assertEquals(42.8, reading.temperatureF!!, 0.01, "KSDF's 6 °C, not KLOU's 11 from midnight")
        assertEquals(Instant.parse("2026-12-07T13:10:00Z"), reading.observedAt)
        assertEquals("KSDF", reading.stationId)
        assertEquals("Louisville International Airport", reading.stationName)
        assertEquals(
            StaleStation("KLOU", "Louisville, Bowman Field", Instant.parse("2026-12-07T05:30:00Z")),
            reading.staleStation,
        )
        assertTrue(!reading.fromForecast, "a measurement, from a station")
        assertTrue(transport.requested.none { it.endsWith("/forecast/hourly") }, "no forecast needed")
    }

    @Test
    fun `a value no station in reach reports comes from the forecast for the hour`() = runTest {
        // Louisville, 2026-12-10, 10:32 PM: Bowman Field's 9:53 PM report and
        // the airport's 9:56 PM one had no description, and Clark Regional
        // had last reported, "Cloudy", at 8:35 PM. It was raining.
        val night = Instant.parse("2026-12-11T03:32:00Z")
        val hourly =
            """{"properties":{"periods":[{"startTime":"2026-12-10T22:00:00-05:00","temperature":42,
              "temperatureUnit":"F","windSpeed":"14 mph","windDirection":"NW",
              "shortForecast":"Rain Showers Likely"}]}}"""
        val readings =
            mapOf(
                "KLOU" to report("2026-12-11T02:53:00Z", 6.7, name = "Louisville, Bowman Field", description = null),
                "KSDF" to report("2026-12-11T02:56:00Z", 6.7, description = null),
                "KJVY" to report("2026-12-11T01:35:00Z", 7.8),
            )
        val transport = RoutingTransport(stations = louisvilleStations, readings = readings, hourly = hourly)
        val snapshots = InMemorySnapshotCache()
        val reading = repo(transport, snapshots = snapshots, now = night).load(WeatherLocation.DEFAULT)
        assertEquals("Rain Showers Likely", reading.conditions, "not Clark Regional's two-hour-old sky")
        assertEquals(setOf(WeatherField.CONDITIONS), reading.forecastFields)
        // Everything else is Bowman Field's own measurement, at its own time.
        assertTrue(!reading.fromForecast)
        assertEquals("KLOU", reading.stationId)
        assertEquals(Instant.parse("2026-12-11T02:53:00Z"), reading.observedAt)
        assertEquals(44.06, reading.temperatureF!!, 0.01)
        assertEquals(6.2, reading.windMph!!, 0.05, "the station's 10 km/h, not the forecast's 14 mph")
        assertNull(reading.staleStation)
        // A cold start still knows which value was the forecast's.
        val remembered = repo(transport, snapshots = snapshots, now = night).lastReading(WeatherLocation.DEFAULT)
        assertEquals(setOf(WeatherField.CONDITIONS), remembered?.forecastFields)

        // With no forecast to be had, the value stays blank and the reading stands.
        val noForecast = RoutingTransport(stations = louisvilleStations, readings = readings)
        val bare = repo(noForecast, now = night).load(WeatherLocation.DEFAULT)
        assertNull(bare.conditions)
        assertEquals("KLOU", bare.stationId)
        assertEquals(emptySet<WeatherField>(), bare.forecastFields)
    }

    @Test
    fun `a station that takes over has its own gaps filled from the forecast too`() = runTest {
        val transport =
            RoutingTransport(
                stations = louisvilleStations,
                readings =
                    mapOf(
                        "KLOU" to silentKlou,
                        "KSDF" to report("2026-12-07T13:10:00Z", 6.0, description = null),
                        "KJVY" to null,
                    ),
                hourly = LOUISVILLE_HOURLY,
            )
        val reading = repo(transport, now = morning).load(WeatherLocation.DEFAULT)
        assertEquals("KSDF", reading.stationId)
        assertEquals("KLOU", reading.staleStation?.id)
        assertEquals("Mostly Sunny", reading.conditions)
        assertEquals(setOf(WeatherField.CONDITIONS), reading.forecastFields)
        assertEquals(42.8, reading.temperatureF!!, 0.01, "KSDF's own 6 °C")
        assertTrue(!reading.fromForecast)
    }

    @Test
    fun `a reading with nothing missing never asks for the forecast`() = runTest {
        val transport =
            RoutingTransport(
                stations = louisvilleStations,
                readings = mapOf("KLOU" to report("2026-12-07T13:10:00Z", 6.0)),
                hourly = LOUISVILLE_HOURLY,
            )
        val reading = repo(transport, now = morning).load(WeatherLocation.DEFAULT)
        assertEquals("Cloudy", reading.conditions)
        assertEquals(emptySet<WeatherField>(), reading.forecastFields)
        assertTrue(transport.requested.none { it.endsWith("/forecast/hourly") })
    }

    @Test
    fun `with no station in reach reporting, the reading is NWS's forecast for the hour`() = runTest {
        val transport =
            RoutingTransport(
                stations = louisvilleStations,
                readings =
                    mapOf(
                        "KLOU" to silentKlou,
                        "KSDF" to report("2026-12-07T04:56:00Z", 12.0),
                        "KJVY" to null,
                    ),
                hourly = LOUISVILLE_HOURLY,
            )
        val snapshots = InMemorySnapshotCache()
        val reading = repo(transport, snapshots = snapshots, now = morning).load(WeatherLocation.DEFAULT)
        assertTrue(reading.fromForecast)
        assertEquals("NWS", reading.forecastSource)
        assertEquals(38.0, reading.temperatureF)
        assertEquals("Mostly Sunny", reading.conditions)
        assertEquals(Instant.parse("2026-12-07T13:00:00Z"), reading.observedAt, "8 AM in Louisville")
        assertNull(reading.pressureInHg, "nothing from midnight rides along")
        assertEquals("KLOU", reading.staleStation?.id)
        assertEquals(Instant.parse("2026-12-07T05:30:00Z"), reading.staleStation?.lastReportAt)
        // And it is what a cold start paints, still marked as NWS's forecast.
        val remembered = repo(transport, snapshots = snapshots, now = morning).lastReading(WeatherLocation.DEFAULT)
        assertEquals("NWS", remembered?.forecastSource)
    }

    @Test
    fun `a station that cannot be read is passed over the same way`() = runTest {
        // NWS answering 500 for one station used to fail the whole load.
        val next =
            RoutingTransport(
                stations = louisvilleStations,
                readings = mapOf("KLOU" to null, "KSDF" to report("2026-12-07T13:10:00Z", 6.0)),
            )
        val fromNext = repo(next, now = morning).load(WeatherLocation.DEFAULT)
        assertEquals("KSDF", fromNext.stationId)
        assertEquals(StaleStation("KLOU"), fromNext.staleStation)

        val none =
            RoutingTransport(
                stations = louisvilleStations,
                readings = mapOf("KLOU" to null, "KSDF" to null, "KJVY" to null),
                hourly = LOUISVILLE_HOURLY,
            )
        val forecast = repo(none, now = morning).load(WeatherLocation.DEFAULT)
        assertTrue(forecast.fromForecast)
        assertEquals(38.0, forecast.temperatureF)
        assertEquals(WeatherLocation.DEFAULT.label, forecast.locationLabel)
        assertEquals(StaleStation("KLOU"), forecast.staleStation)
    }

    @Test
    fun `a stale reading nothing can replace is still shown, as the station's own`() = runTest {
        // The forecast fails too (or has no hour for now): the old reading
        // stands, and states its own age.
        for (hourly in listOf(null, """{"properties":{"periods":[]}}""")) {
            val transport =
                RoutingTransport(
                    stations = louisvilleStations,
                    readings = mapOf("KLOU" to silentKlou, "KSDF" to null, "KJVY" to null),
                    hourly = hourly,
                )
            val reading = repo(transport, now = morning).load(WeatherLocation.DEFAULT)
            assertEquals(51.8, reading.temperatureF!!, 0.01)
            assertEquals(Instant.parse("2026-12-07T05:30:00Z"), reading.observedAt)
            assertEquals("KLOU", reading.stationId)
            assertNull(reading.staleStation, "it IS the nearest station's reading")
            assertTrue(!reading.fromForecast)
            assertTrue(transport.requested.any { it.endsWith("/forecast/hourly") }, "the forecast was asked")
        }
    }

    @Test
    fun `with nothing reached at all, the load fails with the station's own error`() = runTest {
        val transport =
            RoutingTransport(
                stations = louisvilleStations,
                readings = mapOf("KLOU" to null, "KSDF" to null, "KJVY" to null),
            )
        val failure = runCatching { repo(transport, now = morning).load(WeatherLocation.DEFAULT) }.exceptionOrNull()
        assertTrue(failure is NwsHttpException, "$failure")
        assertTrue("KLOU" in (failure as NwsHttpException).path, failure.path)
    }

    @Test
    fun `extended days are cut in the place's calendar, which the NWS point knows`() = runTest {
        // Honolulu is UTC-10: the fixture's eight six-hour blocks (Oct 11 00Z
        // to Oct 12 18Z) make one full Honolulu day, Oct 11 (2 am, 8 am,
        // 2 pm, 8 pm); Oct 10 and Oct 12 are partial and dropped.
        val transport =
            RoutingTransport(points = POINTS.replace("\"gridId\"", "\"timeZone\":\"Pacific/Honolulu\",\"gridId\""))
        val days =
            repo(transport, metNo = MetNoClient(transport = transport))
                .loadExtendedDaily(honolulu)
        assertEquals(listOf(LocalDate(2026, 10, 11)), days.map { it.date })
        assertEquals(
            MetNoClient(transport = transport).getDailyForecast(21.3, -157.9, TimeZone.of("Pacific/Honolulu")),
            days,
        )
    }

    @Test
    fun `without a usable place zone, or a point at all, the device's calendar cuts the days`() = runTest {
        // Pinned, so the outcome is the same on a UTC CI runner as on a desk
        // in Kentucky; restored after, since the default is JVM-wide.
        val before = java.util.TimeZone.getDefault()
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("America/Denver"))
        try {
            deviceZoneCutsTheDays()
        } finally {
            java.util.TimeZone.setDefault(before)
        }
    }

    private suspend fun deviceZoneCutsTheDays() {
        // No timeZone on the point (older cache entries have none).
        val plain = RoutingTransport()
        val expected = MetNoClient(transport = plain).getDailyForecast(21.3, -157.9, TimeZone.currentSystemDefault())
        assertTrue(expected.isNotEmpty())
        assertEquals(
            expected,
            repo(plain, metNo = MetNoClient(transport = plain)).loadExtendedDaily(honolulu),
        )
        // /points fails outright: the NWS days are lost, MET's must not be.
        val broken = RoutingTransport(points = "{}")
        assertEquals(
            expected,
            repo(broken, metNo = MetNoClient(transport = broken)).loadExtendedDaily(honolulu),
        )
    }

    private val london = WeatherLocation(51.51, -0.13, label = "London")

    private fun abroad() = RoutingTransport(points = NOT_NWS, pointsStatus = 404, metNo = MET_NO_HOURLY)

    @Test
    fun `a place NWS does not cover is read from MET, and its reading says it is a forecast`() = runTest {
        val transport = abroad()
        val repository = repo(transport, now = Instant.parse("2026-10-06T20:20:00Z"), metNo = MetNoClient(transport))

        val now = repository.load(london)
        assertEquals("London", now.locationLabel)
        assertTrue(now.fromForecast, "a forecast hour, not a station's observation")
        // The hour that has begun (20Z, 17.4 °C), not the one coming (21Z).
        assertEquals(63.32, now.temperatureF!!, 0.01)
        assertEquals(Instant.parse("2026-10-06T20:00:00Z"), now.observedAt)
        assertEquals("Partly Cloudy", now.conditions)

        assertEquals(2, repository.loadForecast(london).size)
        // MET has no half-day periods: the Daily view takes MET's whole days.
        assertEquals(emptyList<Any>(), repository.loadDailyForecast(london))
        // No official alerts abroad, and NWS is not even asked (it answers a
        // foreign point with a 400).
        assertEquals(emptyList<Any>(), repository.loadActiveAlerts(london))
        assertTrue(transport.requested.none { "/alerts/" in it || "/stations" in it || "/gridpoints/" in it })
        // NWS said no once, and the verdict is cached like a grid point.
        assertEquals(1, transport.pointsLookups())
    }

    @Test
    fun `a GPS fix abroad borrows the nearest bundled town's name and zone, as NWS's point does at home`() =
        runTest {
            val transport = abroad()
            val westminster = Place("London", "", 51.51, -0.13, "GB", "Europe/London")
            val asked = mutableListOf<Pair<Double, Double>>()
            val snapshot =
                repo(transport, metNo = MetNoClient(transport), nearest = { lat, lon ->
                    asked += lat to lon
                    westminster
                }).load(london.copy(label = ""))
            assertEquals("London, United Kingdom", snapshot.locationLabel)
            assertEquals("Europe/London", snapshot.timeZone)
            assertEquals(listOf(51.51 to -0.13), asked)

            // With no town in reach (or no lookup), it is the current location
            // in the device's zone.
            val nowhere = repo(abroad(), metNo = MetNoClient(abroad())).load(london.copy(label = ""))
            assertEquals("Current location", nowhere.locationLabel)
            assertNull(nowhere.timeZone)
        }

    @Test
    fun `a named coordinate place abroad takes its nearest town's zone, so its hours and days agree`() = runTest {
        val transport = abroad()
        val westminster = Place("London", "", 51.51, -0.13, "GB", "Europe/London")
        val repository =
            repo(transport, metNo = MetNoClient(transport), nearest = { _, _ -> westminster })
        // The coordinate form always names a place, but gives it no zone.
        val typed = london.copy(label = "Flat")
        val snapshot = repository.load(typed)
        assertEquals("Flat", snapshot.locationLabel, "the user's name stands")
        assertEquals("Europe/London", snapshot.timeZone)
        assertEquals(
            MetNoClient(transport).getDailyForecast(51.51, -0.13, TimeZone.of("Europe/London")),
            repository.loadExtendedDaily(typed),
            "Daily is cut in the same zone the hours read in",
        )
    }

    @Test
    fun `safety alerts never wait on resolving the point, and skip NWS only when it is known abroad`() =
        runTest {
            // /points is down. Before, the alert query waited on it and was
            // silently dropped; a tornado warning must not depend on it.
            val down = RoutingTransport(points = """{"status":500}""", pointsStatus = 500)
            val alerts = repo(down).loadActiveAlerts(WeatherLocation(38.25, -85.76, "Home"))
            assertEquals(listOf("Tornado Warning"), alerts.map { it.event })
            assertEquals(0, down.pointsLookups(), "no resolution was attempted")

            // Once a load has learned the place is abroad, NWS isn't asked.
            val cache = InMemoryPointCache()
            cache.put(PointCacheKey.of(london), ResolvedPoint.OutsideNws)
            val away = abroad()
            assertEquals(emptyList<Any>(), repo(away, cache = cache).loadActiveAlerts(london))
            assertTrue(away.requested.none { "/alerts/" in it })
        }

    @Test
    fun `whether official alerts exist is answered from the cache, never a fetch`() = runTest {
        val transport = abroad()
        val repository = repo(transport, metNo = MetNoClient(transport))
        assertNull(repository.officialAlertsAvailable(london), "unknown before the place is resolved")
        assertTrue(transport.requested.isEmpty(), "and asking did not fetch")
        repository.load(london)
        assertEquals(false, repository.officialAlertsAvailable(london))

        val home = repo(RoutingTransport())
        home.load(WeatherLocation(40.71, -74.0, "Home"))
        assertEquals(true, home.officialAlertsAvailable(WeatherLocation(40.71, -74.0, "Home")))
    }

    @Test
    fun `a saved place abroad keeps its own label and zone, and nothing is looked up`() = runTest {
        val transport = abroad()
        val place = london.copy(timeZone = "Europe/London", country = "GB")
        val snapshot =
            repo(transport, metNo = MetNoClient(transport), nearest = { _, _ -> error("not needed") }).load(place)
        assertEquals("London", snapshot.locationLabel)
        assertEquals("Europe/London", snapshot.timeZone)
    }

    @Test
    fun `only NWS's explicit no counts as abroad, and any other failure is asked again`() = runTest {
        // A 500 (or a 404 of some other kind) could be a passing outage at a US
        // point; caching it as "abroad" would pin that place to MET forever.
        val transport = RoutingTransport(points = """{"status":500}""", pointsStatus = 500)
        val repository = repo(transport, metNo = MetNoClient(transport))
        repeat(2) { assertTrue(runCatching { repository.load(london) }.isFailure) }
        assertEquals(2, transport.pointsLookups(), "not cached: asked again")
        assertTrue(transport.requested.none { "api.met.no" in it }, "and not routed to MET")
    }

    @Test
    fun `abroad with no second source configured, a load fails rather than showing nothing`() = runTest {
        assertTrue(runCatching { repo(abroad()).load(london) }.isFailure)
    }

    @Test
    fun `a fix in a merged city-county is named for the city`() = runTest {
        val points =
            POINTS
                .replace("Brooklyn", "Louisville/Jefferson County metro government (balance)")
                .replace("\"state\":\"NY\"", "\"state\":\"KY\"")
        val snapshot = repo(RoutingTransport(points = points)).load(WeatherLocation(38.17, -85.65, label = ""))
        assertEquals("Louisville, KY", snapshot.locationLabel)
    }

    @Test
    fun `blank label is filled from the points relativeLocation`() = runTest {
        val snapshot =
            repo(RoutingTransport()).load(WeatherLocation(40.71, -74.0, label = ""))
        assertEquals("Brooklyn, NY", snapshot.locationLabel)
        assertEquals(68.0, snapshot.temperatureF!!, 1e-6)
    }

    @Test
    fun `a provided label is kept verbatim`() = runTest {
        val snapshot =
            repo(RoutingTransport()).load(WeatherLocation(40.71, -74.0, label = "Home"))
        assertEquals("Home", snapshot.locationLabel)
    }

    @Test
    fun `point resolution is cached across repeated loads of the same coordinate`() = runTest {
        val transport = RoutingTransport()
        val repository = repo(transport)
        val location = WeatherLocation(40.71, -74.0, label = "Home")
        repository.load(location)
        repository.load(location)
        // Two loads, but /points (and /stations) resolved only once; the second
        // load only re-fetches the observation.
        assertEquals(1, transport.pointsLookups())
    }

    @Test
    fun `a jittering coarse fix resolves the point once, not once per launch`() = runTest {
        // The defect this cache was failing at. Coarse location keeps latitude
        // steady and puts a fresh random offset on longitude about every hour,
        // so a phone sitting on one doorstep produced a new key — and a new
        // /points AND /stations round trip — on nearly every launch. These are
        // real coordinates from Evan's device.
        val transport = RoutingTransport()
        val cache = InMemoryPointCache()
        val jittered =
            listOf(
                -85.6806540212635,
                -85.68068173281894,
                -85.6804653663773,
                -85.68013327780797,
                -85.68098307942641,
            )
        jittered.forEach { lon ->
            repo(transport, cache).load(WeatherLocation(38.252252252252255, lon, label = "Home"))
        }
        assertEquals(1, transport.pointsLookups(), "five launches, one grid resolution")
    }

    @Test
    fun `a point from a shared cache is reused by a fresh repository without re-resolving`() = runTest {
        // Covers the repository→cache seam: a second repository sharing the cache
        // reuses the resolved point instead of re-fetching. (The durable
        // encode/decode path itself is covered by DataStorePointCacheTest.)
        val cache = InMemoryPointCache()
        val location = WeatherLocation(40.71, -74.0, label = "Home")
        repo(RoutingTransport(), cache).load(location)

        val secondStart = RoutingTransport()
        repo(secondStart, cache).load(location)
        assertEquals(0, secondStart.pointsLookups())
    }

    @Test
    fun `a successful load is remembered, and a later start reads it back`() = runTest {
        val snapshots = InMemorySnapshotCache()
        val location = WeatherLocation(40.71, -74.0, label = "Home")
        val loaded = repo(RoutingTransport(), snapshots = snapshots).load(location)

        // A fresh repository (a new process) sharing the store paints this
        // before its own fetch returns.
        val remembered = repo(RoutingTransport(), snapshots = snapshots).lastReading(location)
        assertEquals(loaded, remembered)
    }

    @Test
    fun `a reading carries when it was fetched, and a remembered one keeps that time`() = runTest {
        // The glance's "Refreshed" line: a reading painted from memory on a
        // later start must say when it was fetched, not when it was painted.
        val snapshots = InMemorySnapshotCache()
        val location = WeatherLocation(40.71, -74.0, label = "Home")
        val fetched = Instant.parse("2026-06-24T18:05:00Z")
        assertEquals(fetched, repo(RoutingTransport(), snapshots = snapshots, now = fetched).load(location).fetchedAt)

        val later = repo(RoutingTransport(), snapshots = snapshots, now = fetched + 3.hours)
        assertEquals(fetched, later.lastReading(location)?.fetchedAt)
    }

    @Test
    fun `nothing remembered means nothing to paint`() = runTest {
        assertNull(repo(RoutingTransport()).lastReading(WeatherLocation(40.71, -74.0, label = "Home")))
    }

    @Test
    fun `a remembered reading is withheld once it is too old or too far`() = runTest {
        val snapshots = InMemorySnapshotCache()
        val location = WeatherLocation(40.71, -74.0, label = "Home")
        val savedAt = Instant.parse("2026-06-24T18:05:00Z")
        repo(RoutingTransport(), snapshots = snapshots, now = savedAt).load(location)

        // Past the cap. Overnight is deliberately INSIDE it — see
        // CachedSnapshot.MAX_AGE — so this has to reach beyond a full day.
        val muchLater =
            repo(
                RoutingTransport(),
                snapshots = snapshots,
                now = savedAt.plus(CachedSnapshot.MAX_AGE) + 1.seconds,
            )
        assertNull(muchLater.lastReading(location))

        val sameMoment = repo(RoutingTransport(), snapshots = snapshots, now = savedAt)
        assertNull(sameMoment.lastReading(WeatherLocation(38.25, -85.76, label = "Away")))
    }

    @Test
    fun `a load that opts out leaves an existing entry intact`() = runTest {
        // The background alert poll's case: it falls back to the default
        // location when it has no fix, and must not overwrite the reading the
        // user's own launch stored for where they actually are.
        val snapshots = InMemorySnapshotCache()
        val home = WeatherLocation(38.25, -85.76, label = "Louisville, KY")
        val mine = repo(RoutingTransport(), snapshots = snapshots).load(home)

        repo(RoutingTransport(), snapshots = snapshots)
            .load(WeatherLocation.DEFAULT, remember = false)

        assertEquals(mine, repo(RoutingTransport(), snapshots = snapshots).lastReading(home))
    }

    @Test
    fun `a cache that cannot be read or written never costs the caller its reading`() = runTest {
        // The store is best-effort: DataStore can throw on a corrupt file, and
        // a launch-path crash would be a far worse bug than a blank first paint.
        val broken =
            object : SnapshotCache {
                override suspend fun get(): CachedSnapshot? = error("unreadable")

                override suspend fun put(entry: CachedSnapshot) = error("unwritable")
            }
        val location = WeatherLocation(40.71, -74.0, label = "Home")
        val repository = repo(RoutingTransport(), snapshots = broken)
        assertEquals(68.0, repository.load(location).temperatureF!!, 1e-6)
        assertNull(repository.lastReading(location))
    }

    private companion object {
        const val POINTS =
            """
            {"properties":{
              "gridId":"OKX","gridX":33,"gridY":35,
              "forecastZone":"https://api.weather.gov/zones/forecast/NYZ072",
              "relativeLocation":{"properties":{"city":"Brooklyn","state":"NY"}}
            }}
            """

        /** NWS's answer for a point outside its territory, as the live API
         * gives it for London (2026-10-06). */
        const val NOT_NWS =
            """{"title":"Data Unavailable For Requested Point",
            "type":"https://api.weather.gov/problems/InvalidPoint","status":404}"""

        /** MET's hourly head for London: two hours, each with its own block. */
        const val MET_NO_HOURLY =
            """{"properties":{"timeseries":[
            {"time":"2026-10-06T20:00:00Z","data":{"instant":{"details":{"air_temperature":17.4,
              "apparent_air_temperature":17.4,"wind_speed":2.1,"wind_from_direction":87.2}},
              "next_1_hours":{"summary":{"symbol_code":"partlycloudy_night"},"details":{"precipitation_amount":0.0}}}},
            {"time":"2026-10-06T21:00:00Z","data":{"instant":{"details":{"air_temperature":16.9}},
              "next_1_hours":{"summary":{"symbol_code":"cloudy"},"details":{"precipitation_amount":0.2}}}}
            ]}}"""

        const val ALERTS =
            """{"features":[{"properties":{"id":"urn:1","event":"Tornado Warning",
              "severity":"Extreme","headline":"Tornado Warning until 5 PM"}}]}"""

        const val STATIONS = """{"features":[{"properties":{"stationIdentifier":"KNYC"}}]}"""

        /** 7, 8 and 9 AM in Louisville (UTC-5) on 2026-12-07. */
        const val LOUISVILLE_HOURLY =
            """{"properties":{"periods":[
            {"startTime":"2026-12-07T07:00:00-05:00","temperature":37,"temperatureUnit":"F","windSpeed":"5 mph",
              "windDirection":"NW","shortForecast":"Mostly Sunny"},
            {"startTime":"2026-12-07T08:00:00-05:00","temperature":38,"temperatureUnit":"F","windSpeed":"5 mph",
              "windDirection":"NW","shortForecast":"Mostly Sunny"},
            {"startTime":"2026-12-07T09:00:00-05:00","temperature":39,"temperatureUnit":"F","windSpeed":"5 mph",
              "windDirection":"NW","shortForecast":"Mostly Sunny"}]}}"""

        /** Eight six-hour blocks, Oct 11 00Z through Oct 12 18Z. */
        val MET_NO =
            (0 until 8).joinToString(",", prefix = """{"properties":{"timeseries":[""", postfix = "]}}") { i ->
                val time = Instant.parse("2026-10-11T00:00:00Z") + (i * 6L * 3600).seconds
                """{"time":"$time","data":{"instant":{"details":{"air_temperature":20.0}},
                  "next_6_hours":{"summary":{"symbol_code":"cloudy"},
                  "details":{"air_temperature_max":22.0,"air_temperature_min":18.0,"precipitation_amount":0.0}}}}"""
            }

        const val OBSERVATION =
            """
            {"properties":{
              "timestamp":"2026-06-24T18:00:00Z",
              "temperature":{"value":20.0,"unitCode":"wmoUnit:degC"},
              "textDescription":"Partly Cloudy"
            }}
            """
    }
}
