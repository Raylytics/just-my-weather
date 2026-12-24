package io.raylytics.justmyweather.data.gadgetbridge

import io.raylytics.justmyweather.data.WeatherLocation
import io.raylytics.justmyweather.data.WeatherSnapshot
import io.raylytics.justmyweather.data.metno.MetNoHttpException
import io.raylytics.justmyweather.data.nws.NwsHttpException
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
        recordSent = { calls.recorded += it },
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
    fun `a server error from NWS asks for a retry, a refused request does not`() = runTest {
        val calls = Calls()
        // NWS's own trouble passes, as a dropped connection does. Waiting a
        // whole period for it can outlast the two hours a watch keeps its
        // weather.
        val down = exporter(calls, loadReading = { throw NwsHttpException(500, "/points/38.25,-85.76", "") })
        assertEquals(GadgetbridgeExporter.Outcome.RETRY, down.sync())
        val busy = exporter(calls, loadReading = { throw NwsHttpException(429, "/points/38.25,-85.76", "") })
        assertEquals(GadgetbridgeExporter.Outcome.RETRY, busy.sync())
        // A request NWS will not serve is the same request next minute.
        val refused = exporter(calls, loadReading = { throw NwsHttpException(400, "/points/0,0", "") })
        assertEquals(GadgetbridgeExporter.Outcome.DONE, refused.sync())
        assertTrue(calls.sent.isEmpty())
    }

    @Test
    fun `abroad, a server error from MET Norway asks for a retry, a refused request does not`() = runTest {
        val calls = Calls()
        // A place outside NWS territory takes its reading from MET Norway.
        val down = exporter(calls, loadReading = { throw MetNoHttpException(503) })
        assertEquals(GadgetbridgeExporter.Outcome.RETRY, down.sync())
        val busy = exporter(calls, loadReading = { throw MetNoHttpException(429) })
        assertEquals(GadgetbridgeExporter.Outcome.RETRY, busy.sync())
        val refused = exporter(calls, loadReading = { throw MetNoHttpException(403) })
        assertEquals(GadgetbridgeExporter.Outcome.DONE, refused.sync())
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
    fun `every refresh is handed on, even with nothing new from the station`() = runTest {
        // The watch follows "Update every": each glance refresh and each
        // background run sends, whatever the station reported.
        val calls = Calls()
        val watch = exporter(calls)
        watch.export(reading(55.0))
        calls.clock += 1.minutes
        watch.export(reading(55.0))
        watch.sync()
        assertEquals(3, calls.sent.size)
    }
}
