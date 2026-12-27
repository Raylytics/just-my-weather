package io.raylytics.justmyweather.alerts

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.raylytics.justmyweather.data.AlertRulesRepository
import io.raylytics.justmyweather.data.AlertSettingsRepository
import io.raylytics.justmyweather.data.DataStoreLastLocationStore
import io.raylytics.justmyweather.data.WeatherLocation
import io.raylytics.justmyweather.data.WeatherRepository
import io.raylytics.justmyweather.data.metno.MetNoClient
import io.raylytics.justmyweather.data.nws.ActiveAlert
import io.raylytics.justmyweather.data.nws.HttpResult
import io.raylytics.justmyweather.data.nws.HttpTransport
import io.raylytics.justmyweather.data.nws.NwsClient
import io.raylytics.justmyweather.location.LocationResolver
import io.raylytics.justmyweather.location.LocationSource
import io.raylytics.justmyweather.region.RegionRepository
import io.raylytics.justmyweather.region.RegionSignals
import io.raylytics.justmyweather.view.WeatherField
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import okio.IOException
import okio.Path.Companion.toOkioPath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * The background alert check, which both apps run on their own schedule
 * (WorkManager / BGAppRefreshTask). Real stores on a temp file; NWS faked at
 * the transport, so the whole path from rule to notification is exercised.
 */
class AlertCheckTest {
    @TempDir
    lateinit var dir: File

    private class Posted : AlertNotifications {
        val rules = mutableListOf<Pair<String, Boolean>>()
        val safety = mutableListOf<String>()

        /** Runs as each safety alert is posted: the instant between a check
         * deciding an alert is new and the check being over. */
        var onSafety: (() -> Unit)? = null

        override fun notify(rule: AlertRule, decision: FireDecision, silent: Boolean) {
            rules += rule.id to silent
        }

        override fun notifySafety(alert: ActiveAlert) {
            synchronized(safety) { safety += alert.id }
            onSafety?.invoke()
        }
    }

    /** NWS for one Brooklyn point: 20 °C (68 °F) observed, one tornado warning. */
    private class Nws(private val failing: Boolean = false) : HttpTransport {
        var calls = 0

        /** Runs once, while the observation is being fetched: what the user
         * does in the seconds a check spends on the network. */
        var duringFetch: (suspend () -> Unit)? = null

        override suspend fun get(url: String, headers: Map<String, String>): HttpResult {
            calls++
            if (failing) throw IOException("offline")
            if ("/observations/latest" in url) duringFetch?.also { duringFetch = null }?.invoke()
            val body =
                when {
                    "/observations/latest" in url -> OBSERVATION
                    "/alerts/active" in url -> ALERTS
                    url.endsWith("/stations") -> STATIONS
                    "/points/" in url -> POINTS
                    else -> error("unexpected url $url")
                }
            return HttpResult(200, body, null)
        }
    }

    private object Us : RegionSignals {
        override fun phoneNetwork(): String = "US"

        override suspend fun phoneLocation(): String? = null

        override suspend fun countryOf(place: WeatherLocation): String? = null

        override fun deviceSettings(): String? = null
    }

    private object NoFix : LocationSource {
        override fun hasPermission(): Boolean = false

        override fun lastKnownLocation(): WeatherLocation? = null
    }

    private val brooklyn = WeatherLocation(40.69, -73.99, "Brooklyn, NY")

    /** The clock every part of a test reads; a test moves it to let time pass. */
    private var now = Instant.parse("2026-06-24T15:00:00Z")

    private fun check(
        transport: Nws,
        posted: Posted,
        hour: Int = 15,
    ): Triple<AlertCheck, AlertRulesRepository, AlertSettingsRepository> {
        val store =
            PreferenceDataStoreFactory.createWithPath(
                produceFile = { File(dir, "settings.preferences_pb").toOkioPath() },
            )
        val rules = AlertRulesRepository(store)
        val settings = AlertSettingsRepository(store)
        now = Instant.parse("2026-06-24T%02d:00:00Z".format(hour))
        val check =
            AlertCheck(
                rules,
                settings,
                LocationResolver(
                    NoFix,
                    DataStoreLastLocationStore(store),
                    chosenPlace = { null },
                    fallback = { brooklyn },
                ),
                WeatherRepository(NwsClient(transport = transport), clock = { now }),
                RegionRepository(store, Us),
                posted,
                clock = { now },
                zone = { TimeZone.UTC },
            )
        return Triple(check, rules, settings)
    }

    private val warm =
        AlertRule("warm", AlertSubject.Field(WeatherField.TEMPERATURE), Comparison.ABOVE, threshold = 60.0)

    @Test
    fun `a quiet install fetches nothing and posts nothing`() =
        runTest {
            val nws = Nws()
            val posted = Posted()
            val (check, _, _) = check(nws, posted)
            assertEquals(AlertCheck.Outcome.DONE, check.run())
            assertEquals(0, nws.calls, "no rules and no safety alerts: no network at all")
            assertTrue(posted.rules.isEmpty() && posted.safety.isEmpty())
        }

    @Test
    fun `a rule that holds notifies once, then stays quiet while it keeps holding`() =
        runTest {
            val posted = Posted()
            val (check, rules, _) = check(Nws(), posted)
            rules.save(listOf(warm))
            assertEquals(AlertCheck.Outcome.DONE, check.run())
            assertEquals(listOf("warm" to false), posted.rules)
            assertEquals(setOf("warm"), rules.firingIds())
            check.run()
            assertEquals(1, posted.rules.size, "transition dedup: still firing is not news")
        }

    @Test
    fun `quiet hours deliver silently rather than dropping the alert`() =
        runTest {
            val posted = Posted()
            val (check, rules, settings) = check(Nws(), posted, hour = 23)
            rules.save(listOf(warm))
            settings.save(settings.current().copy(quietHoursEnabled = true))
            check.run()
            assertEquals(listOf("warm" to true), posted.rules)
        }

    @Test
    fun `a new safety alert is posted once, even with no rules`() =
        runTest {
            val posted = Posted()
            val (check, _, settings) = check(Nws(), posted)
            settings.save(settings.current().copy(safetyNotifications = true))
            check.run()
            check.run()
            assertEquals(listOf("urn:1"), posted.safety)
        }

    @Test
    fun `two checks that overlap post a new safety alert once`() =
        runTest {
            val posted = Posted()
            val (check, _, settings) = check(Nws(), posted)
            settings.save(settings.current().copy(safetyNotifications = true))

            // The periodic check and the one the app starts with, both
            // finding the same new warning. The second starts while the
            // first is posting, and the first then waits to see whether the
            // second posts too. It waits a second and no longer: a second
            // check that is rightly held until the first has saved never
            // will, and posts nothing once it is let through.
            val firstIsPosting = AtomicBoolean(false)
            val secondPosted = CountDownLatch(1)
            var second: Deferred<AlertCheck.Outcome>? = null
            posted.onSafety = {
                if (firstIsPosting.compareAndSet(false, true)) {
                    second = CoroutineScope(Dispatchers.Default).async { check.run() }
                    secondPosted.await(1, TimeUnit.SECONDS)
                } else {
                    secondPosted.countDown()
                }
            }
            check.run()
            second?.await()
            assertEquals(listOf("urn:1"), posted.safety)
        }

    private fun snoozer(
        rules: AlertRulesRepository,
        settings: AlertSettingsRepository,
    ) = AlertSnoozer(rules, settings, clock = { now }, zone = { TimeZone.UTC })

    @Test
    fun `a snoozed rule reminds once the snooze is over, with no check during it`() =
        runTest {
            val posted = Posted()
            val (check, rules, settings) = check(Nws(), posted)
            rules.save(listOf(warm))
            check.run()
            assertEquals(1, posted.rules.size)

            // Snoozed for an hour from the notification. The next check comes
            // after the hour is up, as it does at a three-hour cadence or on
            // an iPhone, where the system picks the moment.
            snoozer(rules, settings).snooze("warm", SnoozeChoice.HOUR)
            now += 65.minutes
            check.run()

            assertEquals(2, posted.rules.size, "still warm when the snooze ended: say so again")
        }

    @Test
    fun `a check during the snooze stays quiet, and the next one after it reminds`() =
        runTest {
            val posted = Posted()
            val (check, rules, settings) = check(Nws(), posted)
            rules.save(listOf(warm))
            check.run()
            snoozer(rules, settings).snooze("warm", SnoozeChoice.HOUR)

            now += 30.minutes
            check.run()
            assertEquals(1, posted.rules.size, "snoozed: nothing new")

            now += 35.minutes
            check.run()
            assertEquals(2, posted.rules.size)
        }

    @Test
    fun `a snooze that lands while a check is fetching is not answered with a notification`() =
        runTest {
            val posted = Posted()
            val nws = Nws()
            val (check, rules, settings) = check(nws, posted)
            rules.save(listOf(warm))
            check.run()

            // The snooze button starts the app's process, and the process
            // starts a check of its own: the tap lands mid-fetch.
            nws.duringFetch = { snoozer(rules, settings).snooze("warm", SnoozeChoice.HOUR) }
            check.run()
            assertEquals(1, posted.rules.size, "the check must see the snooze made during its fetch")
            assertEquals(emptySet<String>(), rules.firingIds(), "and must not put the rule back in the firing set")

            now += 65.minutes
            check.run()
            assertEquals(2, posted.rules.size)
        }

    @Test
    fun `a rule switched off while a check is fetching does not notify`() =
        runTest {
            val posted = Posted()
            val nws = Nws()
            val (check, rules, _) = check(nws, posted)
            rules.save(listOf(warm, warm.copy(id = "also")))

            nws.duringFetch =
                { rules.update { all -> all.map { if (it.id == "warm") it.copy(enabled = false) else it } } }
            check.run()

            assertEquals(listOf("also" to false), posted.rules)
            assertEquals(0, rules.rules.first().first { it.id == "warm" }.firedCount)
        }

    @Test
    fun `a network failure asks the scheduler to retry and changes nothing`() =
        runTest {
            val posted = Posted()
            val (check, rules, _) = check(Nws(failing = true), posted)
            rules.save(listOf(warm))
            assertEquals(AlertCheck.Outcome.RETRY, check.run())
            assertTrue(posted.rules.isEmpty())
            assertEquals(listOf(warm), rules.rules.first())
        }

    @Test
    fun `a server error from NWS asks for a retry, as a dropped connection does`() =
        runTest {
            // Every request answered 500: NWS's own trouble, which passes.
            val down =
                object : HttpTransport {
                    override suspend fun get(url: String, headers: Map<String, String>) = HttpResult(500, "", null)
                }
            val store =
                PreferenceDataStoreFactory.createWithPath(
                    produceFile = { File(dir, "server-error.preferences_pb").toOkioPath() },
                )
            val rules = AlertRulesRepository(store)
            val at = Instant.parse("2026-06-24T15:00:00Z")
            val posted = Posted()
            val check =
                AlertCheck(
                    rules,
                    AlertSettingsRepository(store),
                    LocationResolver(NoFix, DataStoreLastLocationStore(store), chosenPlace = {
                        null
                    }, fallback = { brooklyn }),
                    WeatherRepository(NwsClient(transport = down), clock = { at }),
                    RegionRepository(store, Us),
                    posted,
                    clock = { at },
                    zone = { TimeZone.UTC },
                )
            rules.save(listOf(warm))

            assertEquals(AlertCheck.Outcome.RETRY, check.run(), "an hour's wait for the next period is too long")
            assertTrue(posted.rules.isEmpty())
        }

    @Test
    fun `abroad, a server error from MET Norway asks for a retry, and a refusal does not`() =
        runTest {
            // A place outside NWS territory takes its whole reading from MET
            // Norway: NWS says the point is not its own, and MET answers.
            fun abroad(metStatus: Int) =
                object : HttpTransport {
                    override suspend fun get(url: String, headers: Map<String, String>) =
                        if ("api.met.no" in url) HttpResult(metStatus, "", null) else HttpResult(404, NOT_NWS, null)
                }
            val oslo = WeatherLocation(59.91, 10.75, "Oslo")
            val at = Instant.parse("2026-06-24T15:00:00Z")
            val posted = Posted()

            suspend fun check(metStatus: Int): AlertCheck {
                val store =
                    PreferenceDataStoreFactory.createWithPath(
                        produceFile = { File(dir, "met-$metStatus.preferences_pb").toOkioPath() },
                    )
                val transport = abroad(metStatus)
                return AlertCheck(
                    AlertRulesRepository(store).also { it.save(listOf(warm)) },
                    AlertSettingsRepository(store),
                    LocationResolver(NoFix, DataStoreLastLocationStore(store), chosenPlace = {
                        null
                    }, fallback = { oslo }),
                    WeatherRepository(
                        NwsClient(transport = transport),
                        clock = { at },
                        metNo = MetNoClient(transport = transport),
                    ),
                    RegionRepository(store, Us),
                    posted,
                    clock = { at },
                    zone = { TimeZone.UTC },
                )
            }

            assertEquals(AlertCheck.Outcome.RETRY, check(503).run(), "MET's outage passes, as NWS's does")
            assertEquals(AlertCheck.Outcome.RETRY, check(429).run())
            // MET refusing the request is the same refusal next minute.
            assertEquals(AlertCheck.Outcome.DONE, check(403).run())
            assertTrue(posted.rules.isEmpty())
        }

    private companion object {
        /** NWS's answer for a point outside its territory. */
        const val NOT_NWS =
            """{"type":"https://api.weather.gov/problems/InvalidPoint","status":404}"""

        const val POINTS =
            """{"properties":{"gridId":"OKX","gridX":33,"gridY":35,
            "forecastZone":"https://api.weather.gov/zones/forecast/NYZ072",
            "relativeLocation":{"properties":{"city":"Brooklyn","state":"NY"}}}}"""
        const val STATIONS = """{"features":[{"properties":{"stationIdentifier":"KNYC"}}]}"""
        const val OBSERVATION =
            """{"properties":{"timestamp":"2026-06-24T14:55:00Z",
            "temperature":{"value":20.0,"unitCode":"wmoUnit:degC"},"textDescription":"Clear"}}"""
        const val ALERTS =
            """{"features":[{"properties":{"id":"urn:1","event":"Tornado Warning",
              "severity":"Extreme","headline":"Tornado Warning until 5 PM"}}]}"""
    }
}
