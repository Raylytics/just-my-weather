package io.raylytics.justmyweather.data.gadgetbridge

import io.raylytics.justmyweather.data.WeatherLocation
import io.raylytics.justmyweather.data.WeatherRepository
import io.raylytics.justmyweather.data.WeatherSnapshot
import io.raylytics.justmyweather.data.metno.MetNoHttpException
import io.raylytics.justmyweather.data.nws.NwsHttpException
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.TimeZone
import okio.IOException
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * The one entry point the rest of the app uses to reach the watch, and the
 * only place that knows the order: check the setting, gather the forecast,
 * build the payload, broadcast.
 *
 * Two ways in, for the two moments a reading exists:
 *
 * - [export], when the glance has just fetched one with the app open.
 * - [sync], when nothing has: from the background worker, whose first run is
 *   the moment the switch is turned on. It fetches the reading itself.
 *
 * Until 0.5.1 only the first existed, so a watch heard from the app only
 * while the app was open, and a Bangle.js discards weather it has held for
 * two hours. A watch is the one consumer that is looked at precisely when the
 * phone is not.
 *
 * The setting is read per call rather than cached, so switching it off takes
 * effect on the very next one. The collaborators are plain functions so the
 * order can be tested without Android or a network.
 */
class GadgetbridgeExporter(
    /** The user's switch, asked on every call. */
    private val enabled: suspend () -> Boolean,
    /**
     * Whether a Gadgetbridge build is installed to receive anything. Asked
     * BEFORE any fetch: the switch promises it does nothing without one, and
     * a fetch sends the place's coordinates to the weather services.
     */
    private val hasReceiver: () -> Boolean,
    /** Where the app is showing weather for. */
    private val locate: suspend () -> WeatherLocation,
    private val loadReading: suspend (WeatherLocation) -> WeatherSnapshot,
    /** Today's range and what is ahead, for the same place as the reading. */
    private val loadForecast: suspend (WeatherLocation, WeatherSnapshot) -> WatchForecast,
    /** Broadcasts a payload; returns the packages it went to. */
    private val send: (String) -> List<String>,
    /** Told each time a payload reached at least one Gadgetbridge build, so
     * App Settings can say when that last happened. */
    private val recordSent: suspend (Instant) -> Unit = {},
    private val clock: () -> Instant = Clock.System::now,
) {
    /** Whether a background [sync] is finished or should be tried again. */
    enum class Outcome { DONE, RETRY }

    /**
     * Hand on a reading the app has just fetched. Every refresh is sent, so
     * the watch follows the user's "Update every" choice exactly: that
     * setting is the one control over how often the watch hears from the
     * app.
     */
    suspend fun export(snapshot: WeatherSnapshot) {
        if (!enabled() || !hasReceiver()) return
        deliver(snapshot, locate())
    }

    /** Fetch the current reading and hand it on. */
    suspend fun sync(): Outcome {
        if (!enabled() || !hasReceiver()) return Outcome.DONE
        val location = locate()
        val snapshot =
            try {
                loadReading(location)
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                return Outcome.RETRY // transient network: the worker backs off and returns
            } catch (e: NwsHttpException) {
                // An NWS outage passes too. Waiting a whole period for it can
                // outlast the two hours a watch keeps its weather.
                return if (e.isTransient) Outcome.RETRY else Outcome.DONE
            } catch (e: MetNoHttpException) {
                // The same abroad, where the reading is MET Norway's.
                return if (e.isTransient) Outcome.RETRY else Outcome.DONE
            } catch (_: Exception) {
                return Outcome.DONE // not transient: wait for the next period
            }
        deliver(snapshot, location)
        return Outcome.DONE
    }

    private suspend fun deliver(snapshot: WeatherSnapshot, location: WeatherLocation) {
        // The forecast is the lesser half: a failure there still sends the
        // reading, with the fallbacks payloadFor documents.
        val forecast =
            try {
                loadForecast(location, snapshot)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        val now = clock()
        val payload = GadgetbridgeWeather.payloadFor(snapshot, forecast, now) ?: return
        if (send(payload).isEmpty()) return
        // Best-effort: a store that will not write must not undo a send.
        try {
            recordSent(now)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }
}

/**
 * [GadgetbridgeExporter.loadForecast] over the app's repository: the same
 * three fetches the Daily and Hourly views make, each failing on its own, so
 * a dead hourly endpoint still leaves the days. MET Norway is asked only
 * where NWS has no days at all (a place abroad).
 */
suspend fun WeatherRepository.watchForecast(
    location: WeatherLocation,
    snapshot: WeatherSnapshot,
    now: Instant = Clock.System.now(),
): WatchForecast {
    val hours = attempt { loadForecast(location) }
    val periods = attempt { loadDailyForecast(location) }
    val extended = if (periods?.isEmpty() == true) attempt { loadExtendedDaily(location) } else null
    return watchForecast(periods, hours, extended, snapshot.zone ?: TimeZone.currentSystemDefault(), now)
}

private suspend fun <T> attempt(block: suspend () -> T): T? =
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
