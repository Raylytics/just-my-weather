package io.raylytics.justmyweather.data.gadgetbridge

import io.raylytics.justmyweather.data.RefreshInterval
import io.raylytics.justmyweather.data.WeatherLocation
import io.raylytics.justmyweather.data.WeatherRepository
import io.raylytics.justmyweather.data.WeatherSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.TimeZone
import okio.IOException
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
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
    // What the last hand-off carried and when, for [export]'s "already sent"
    // check. In memory on purpose: a new process sends once and learns it.
    // The place is part of it: two places can share a station, and stations
    // often report on the same minute (roborev 7929).
    private var lastPlace: String? = null
    private var lastObservedAt: Instant? = null
    private var lastSentAt: Instant? = null

    /** Whether a background [sync] is finished or should be tried again. */
    enum class Outcome { DONE, RETRY }

    /**
     * Hand on a reading the app has just fetched, unless the watch already
     * has it: the same observation for the same place is not sent again
     * within [RESEND_AFTER].
     *
     * With "Update every" at a minute the glance fetches sixty times an hour
     * and the station reports once or twice. Each hand-off costs the watch a
     * Bluetooth exchange and three writes to its flash, so the repeats are
     * skipped; the quarter hour keeps a watch that expires its weather fed.
     */
    suspend fun export(snapshot: WeatherSnapshot) {
        if (!enabled() || !hasReceiver()) return
        val observedAt = snapshot.observedAt
        val sentAt = lastSentAt
        val alreadySent =
            observedAt != null &&
                observedAt == lastObservedAt &&
                snapshot.locationLabel == lastPlace &&
                sentAt != null &&
                clock() - sentAt < RESEND_AFTER
        if (alreadySent) return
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
        lastPlace = snapshot.locationLabel
        lastObservedAt = snapshot.observedAt
        lastSentAt = now
        // Best-effort: a store that will not write must not undo a send.
        try {
            recordSent(now)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    companion object {
        /** How long an unchanged reading waits before it is handed on again:
         * the same quarter hour background work is held to. */
        val RESEND_AFTER = RefreshInterval.BACKGROUND_FLOOR.minutes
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
