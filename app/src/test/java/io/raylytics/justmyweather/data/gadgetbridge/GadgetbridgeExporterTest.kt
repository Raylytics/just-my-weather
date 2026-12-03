package io.raylytics.justmyweather.data.gadgetbridge

import io.raylytics.justmyweather.data.SentReading
import io.raylytics.justmyweather.data.WeatherLocation
import io.raylytics.justmyweather.data.WeatherSnapshot
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okio.IOException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * The order of the hand-off: the switch first, then the reading, then the
 * forecast, then the broadcast. Each rule here is one a watch user would
 * notice: nothing leaves with the switch off, a reading is not held back by
 * a forecast that failed, and a dead network asks to be tried again.
 */
class GadgetbridgeExporterTest {
    private val now = Instant.parse("2026-12-01T18:00:00Z")
    private val place = WeatherLocation(33.02, -96.7, "Plano, TX")

    private fun reading(tempF: Double) =
        WeatherSnapshot(
            locationLabel = "Plano, TX",
            temperatureF = tempF,
            conditions = "Clear",
            windMph = null,
            precipitationIn = null,
            pressureInHg = null,
            observedAt = now,
        )

    private val forecast =
        WatchForecast(
            todayHighF = 60.0,
            todayLowF = 40.0,
            todayPrecipPercent = null,
            days = emptyList(),
            hours = emptyList(),
        )

    private class Calls {
        var readings = 0
        var forecasts = 0
        val sent = mutableListOf<String>()
        val recorded = mutableListOf<Instant>()
        var clock = Instant.parse("2026-12-01T18:00:00Z")

        // What storage holds, shared by every exporter built on these calls:
        // a second exporter is a later process.
        var stored: SentReading? = null
        var storageBroken = false
    }

    private fun exporter(
        calls: Calls,
        enabled: Boolean = true,
        installed: Boolean = true,
        loadReading: suspend () -> WeatherSnapshot = { reading(55.0) },
        loadForecast: suspend () -> WatchForecast = { forecast },
    ) = GadgetbridgeExporter(
        enabled = { enabled },
        hasReceiver = { installed },
        locate = { place },
        loadReading = {
            calls.readings++
            loadReading()
        },
        loadForecast = { _, _ ->
            calls.forecasts++
            loadForecast()
        },
        send = { payload ->
            calls.sent += payload
            listOf("nodomain.freeyourgadget.gadgetbridge")
        },
        lastReading = {
            check(!calls.storageBroken) { "disk" }
            calls.stored
        },
        recordSent = { at, reading ->
            calls.recorded += at
            check(!calls.storageBroken) { "disk" }
            calls.stored = reading
        },
        clock = { calls.clock },
    )

    private fun kelvin(payload: String, field: String) =
        Json.parseToJsonElement(payload).jsonObject[field]!!.jsonPrimitive.content.toInt()

    @Test
    fun `switched off, nothing is fetched and nothing is sent`() = runTest {
        val calls = Calls()
        val off = exporter(calls, enabled = false)
        off.export(reading(55.0))
        assertEquals(GadgetbridgeExporter.Outcome.DONE, off.sync())
        assertEquals(0, calls.readings)
        assertEquals(0, calls.forecasts)
        assertTrue(calls.sent.isEmpty())
    }

    @Test
    fun `a reading the glance fetched goes out with the forecast, without a second reading fetch`() = runTest {
        val calls = Calls()
        exporter(calls).export(reading(55.0))
        assertEquals(0, calls.readings)
        assertEquals(1, calls.sent.size)
        // 55F is 286K; the forecast's 60F high is 289K.
        assertEquals(286, kelvin(calls.sent.single(), "currentTemp"))
        assertEquals(289, kelvin(calls.sent.single(), "todayMaxTemp"))
    }

    @Test
    fun `the background sync fetches the reading itself`() = runTest {
        val calls = Calls()
        assertEquals(GadgetbridgeExporter.Outcome.DONE, exporter(calls).sync())
        assertEquals(1, calls.readings)
        assertEquals(286, kelvin(calls.sent.single(), "currentTemp"))
    }

    @Test
    fun `a forecast that fails does not hold the reading back`() = runTest {
        val calls = Calls()
        exporter(calls, loadForecast = { throw IOException("hourly is down") }).sync()
        // The reading stands in for both ends of today's range.
        assertEquals(286, kelvin(calls.sent.single(), "currentTemp"))
        assertEquals(286, kelvin(calls.sent.single(), "todayMaxTemp"))
        assertEquals(286, kelvin(calls.sent.single(), "todayMinTemp"))
    }

    @Test
    fun `no network asks for a retry, any other failure waits for the next period`() = runTest {
        val calls = Calls()
        val offline = exporter(calls, loadReading = { throw IOException("no route") })
        assertEquals(GadgetbridgeExporter.Outcome.RETRY, offline.sync())
        val broken = exporter(calls, loadReading = { throw IllegalStateException("bad json") })
        assertEquals(GadgetbridgeExporter.Outcome.DONE, broken.sync())
        assertTrue(calls.sent.isEmpty())
    }

    @Test
    fun `with no Gadgetbridge installed, nothing is fetched`() = runTest {
        // The switch's own text promises it does nothing then, and a fetch
        // sends the place's coordinates to the weather services (roborev 7801).
        val calls = Calls()
        val none = exporter(calls, installed = false)
        assertEquals(GadgetbridgeExporter.Outcome.DONE, none.sync())
        none.export(reading(55.0))
        assertEquals(0, calls.readings)
        assertEquals(0, calls.forecasts)
        assertTrue(calls.sent.isEmpty())
    }

    @Test
    fun `each hand-off that reaches Gadgetbridge is recorded, for App Settings to show`() = runTest {
        val calls = Calls()
        exporter(calls).sync()
        assertEquals(listOf(now), calls.recorded)

        // Nothing went anywhere, so nothing is claimed.
        val none = Calls()
        exporter(none, installed = false).sync()
        exporter(none, enabled = false).sync()
        assertTrue(none.recorded.isEmpty())
    }

    @Test
    fun `the same observation is never handed on twice`() = runTest {
        // "Update every" at a minute: the glance fetches each minute and the
        // station has not reported again. The watch already has this one,
        // and its own refresh re-reads Gadgetbridge's copy.
        val calls = Calls()
        val watch = exporter(calls)
        watch.export(reading(55.0))
        calls.clock += 1.minutes
        watch.export(reading(55.0))
        calls.clock += 45.minutes
        watch.export(reading(55.0))
        assertEquals(GadgetbridgeExporter.Outcome.DONE, watch.sync())
        assertEquals(1, calls.sent.size)
        assertEquals(1, calls.forecasts)
    }

    @Test
    fun `the background sync remembers what went out in an earlier process`() = runTest {
        // Each quarter-hour run is usually a fresh process: without the
        // stored reading every run would send.
        val calls = Calls()
        exporter(calls).sync()
        calls.clock += 15.minutes
        exporter(calls).sync()
        assertEquals(2, calls.readings)
        assertEquals(1, calls.sent.size)
        assertEquals(1, calls.forecasts)

        // The station reports: the next run sends it.
        calls.clock += 15.minutes
        exporter(calls, loadReading = { reading(57.0).copy(observedAt = now + 20.minutes) }).sync()
        assertEquals(2, calls.sent.size)
    }

    @Test
    fun `with storage broken, the process still remembers what it sent`() = runTest {
        val calls = Calls()
        calls.storageBroken = true
        val watch = exporter(calls)
        watch.sync()
        calls.clock += 15.minutes
        watch.sync()
        assertEquals(1, calls.sent.size)
    }

    @Test
    fun `a reading with no observation time is always handed on`() = runTest {
        // It cannot be told from the next one.
        val calls = Calls()
        val watch = exporter(calls, loadReading = { reading(55.0).copy(observedAt = null) })
        watch.sync()
        watch.sync()
        assertEquals(2, calls.sent.size)
    }

    @Test
    fun `a new observation is handed on at once`() = runTest {
        val calls = Calls()
        val watch = exporter(calls)
        watch.export(reading(55.0))
        calls.clock += 1.minutes
        watch.export(reading(57.0).copy(observedAt = now + 1.minutes))
        assertEquals(2, calls.sent.size)
        assertEquals(287, kelvin(calls.sent.last(), "currentTemp"))
    }

    @Test
    fun `a different place is handed on at once, even with the same observation time`() = runTest {
        // Two saved places near one station, or two stations reporting on the
        // same minute: the watch must not keep the last place's name and
        // forecast until the station reports again (roborev 7929).
        val calls = Calls()
        val watch = exporter(calls)
        watch.export(reading(55.0))
        calls.clock += 1.minutes
        watch.export(reading(55.0).copy(locationLabel = "Frisco, TX"))
        assertEquals(2, calls.sent.size)
    }
}
