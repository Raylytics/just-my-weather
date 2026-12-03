package io.raylytics.justmyweather.data.gadgetbridge

import io.raylytics.justmyweather.data.SentReading
import io.raylytics.justmyweather.data.WeatherLocation
import io.raylytics.justmyweather.data.WeatherRepository
import io.raylytics.justmyweather.data.WeatherSnapshot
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
    /** Which reading went out last, from storage: most sends happen in a
     * background process that is gone by the next one. */
    private val lastReading: suspend () -> SentReading? = { null },
    /** Told each time a payload reached at least one Gadgetbridge build,
     * with the reading it carried, so the next call can tell whether there
     * is anything new and App Settings can say when it last happened. */
    private val recordSent: suspend (Instant, SentReading?) -> Unit = { _, _ -> },
    private val clock: () -> Instant = Clock.System::now,
) {
    // The last reading this process handed on, for when storage will not
    // answer. Storage is asked first: turning the switch on clears it there.
    private var lastSent: SentReading? = null

    /** Whether a background [sync] is finished or should be tried again. */
    enum class Outcome { DONE, RETRY }

    /**
     * Hand on a reading the app has just fetched, unless the watch already
     * has it.
     *
     * With "Update every" at a minute the glance fetches sixty times an hour
     * and the station reports once or twice. Each hand-off costs the watch a
     * Bluetooth exchange and three writes to its flash, so only a new
     * observation, or a different place, goes out. Nothing is lost by
     * waiting: Gadgetbridge keeps the last payload, and a Bangle.js asks it
     * for that again on the refresh schedule set in its Weather app, which
     * is what keeps the watch from expiring it.
     */
    suspend fun export(snapshot: WeatherSnapshot) {
        if (!enabled() || !hasReceiver()) return
        if (alreadySent(snapshot)) return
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
            } catch (_: Exception) {
                return Outcome.DONE // not transient: wait for the next period
            }
        // The same check as [export], before the forecast is fetched: the
        // background sync runs every quarter hour and most stations report
        // hourly.
        if (!alreadySent(snapshot)) deliver(snapshot, location)
        return Outcome.DONE
    }

    private suspend fun alreadySent(snapshot: WeatherSnapshot): Boolean {
        val reading = SentReading.of(snapshot) ?: return false
        val last =
            try {
                lastReading()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                lastSent
            }
        return reading == last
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
        val reading = SentReading.of(snapshot)
        lastSent = reading
        // Best-effort: a store that will not write must not undo a send.
        try {
            recordSent(now, reading)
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
