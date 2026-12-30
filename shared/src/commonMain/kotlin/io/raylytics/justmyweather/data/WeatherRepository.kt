package io.raylytics.justmyweather.data

import io.raylytics.justmyweather.data.metno.ExtendedDay
import io.raylytics.justmyweather.data.metno.MetNoClient
import io.raylytics.justmyweather.data.nws.ActiveAlert
import io.raylytics.justmyweather.data.nws.CurrentObservation
import io.raylytics.justmyweather.data.nws.DailyPeriod
import io.raylytics.justmyweather.data.nws.ForecastPoint
import io.raylytics.justmyweather.data.nws.NwsClient
import io.raylytics.justmyweather.data.nws.NwsHttpException
import io.raylytics.justmyweather.data.nws.ObservationFill
import io.raylytics.justmyweather.data.nws.PointsLookup
import io.raylytics.justmyweather.data.places.Place
import io.raylytics.justmyweather.data.places.everydayCityName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/** How many stations behind the nearest one may fill its gaps, or take its
 * place when it has stopped reporting: enough to reach an airport past a
 * backyard station or two, few enough that a reading costs at most two more
 * requests. */
private const val MAX_BACKUP_STATIONS = 2

/**
 * How far back of the last report counted a top-up of today's measured range
 * asks again ([WeatherRepository.loadMeasuredSoFar]). NWS publishes a report
 * some minutes after its own timestamp, and now and then out of order, so
 * one that arrived late would otherwise fall before the next request.
 */
private val LATE_REPORTS = 2.hours

/** A place to show weather for: a coordinate plus a human label. */
data class WeatherLocation(
    val latitude: Double,
    val longitude: Double,
    val label: String,
    /**
     * IANA zone of the place, when the place itself says so — a gazetteer
     * place abroad does. In NWS territory the point lookup supplies the zone
     * and this stays null; for a raw GPS fix it is null and the device's zone
     * applies, which is right, since the device is where the fix is.
     */
    val timeZone: String? = null,
    /** ISO 3166-1 alpha-2 country of the place, when known (a gazetteer
     * place). One input to the app's region; see docs/REGIONS.md. */
    val country: String? = null,
) {
    companion object {
        /** Until the user grants location or picks a place, fall back to
         * somewhere real so a fresh install (and the alert worker) is never
         * blank. Shared by the home view and the background worker. */
        val DEFAULT = WeatherLocation(latitude = 40.7128, longitude = -74.0060, label = "New York, NY")
    }
}

/**
 * The one seam between the weather backend and the rest of the app. The UI and
 * the alert workers both go through here, so swapping NWS for another source —
 * or adding a cache — happens in exactly one file.
 *
 * Two sources, chosen per place. NWS covers the United States and is the
 * richer of the two — station observations and official alerts — so it is
 * always asked first. Where NWS says a point is not its own (a 404 on
 * /points), every load for that place goes to MET Norway instead: its
 * forecast for the current hour stands in for an observation, its hourly
 * and daily for NWS's, and there are no official alerts. Each public load
 * below is one `when` over that verdict, so the routing reads in one place.
 *
 * Resolution (lat/lon → NWS grid + station, or "not NWS") is cached per
 * coordinate because it never changes for a fixed point, while observations
 * are always fetched fresh. A station that has stopped reporting gives way
 * to the next one, and then to the forecast for the hour ([stationReading]).
 * The last successful reading is *remembered* too ([lastReading]) — not to skip
 * a fetch, which still always happens, but so the first paint of a cold start
 * isn't blank. Only readings for a location the caller actually knows are
 * remembered; see the `remember` parameter on [load].
 */
class WeatherRepository(
    private val nws: NwsClient,
    private val pointCache: PointCache = InMemoryPointCache(),
    private val snapshotCache: SnapshotCache = InMemorySnapshotCache(),
    /** Injected so the freshness rule is testable without waiting three hours. */
    private val clock: () -> Instant = Clock.System::now,
    /** Days eight and nine, which NWS does not forecast, and everything for
     * a place outside NWS territory. Null means no second source: the Daily
     * view stops where NWS does, and a place abroad fails to load. */
    private val metNo: MetNoClient? = null,
    /** The bundled place nearest a coordinate (data/places/PlaceLookup).
     * Abroad it stands in for what NWS's point gives at home: a name for a
     * GPS fix and the place's time zone. Null-returning by default, which
     * leaves a fix abroad as "Current location" in the device's zone. */
    private val nearest: suspend (latitude: Double, longitude: Double) -> Place? = { _, _ -> null },
) {
    // Serialises point resolution so two refreshes fired close together (VM
    // init + the location-permission grant) don't both hit the network for the
    // same coordinate — the second awaits the lock and finds the cached value.
    private val resolveMutex = Mutex()

    /**
     * The current conditions for [location].
     *
     * [remember] controls whether the result becomes the reading a cold start
     * paints ([lastReading]). It defaults to true for the foreground, whose
     * fallback is self-consistent — the home screen shows the default location
     * and next launch looks the entry up under that same default. The
     * background alert poll must pass false when it is guessing: it resolves
     * its own location, and a poll that finds no fix (foreground-only location
     * permission gives background work nothing on Android 10+, and a fix can
     * simply be missing after a reboot) falls back to the default and would
     * otherwise overwrite the user's real entry with a reading from a city they
     * are nowhere near — which the distance gate then rejects, leaving them
     * with the blank first paint this cache exists to prevent.
     */
    suspend fun load(location: WeatherLocation, remember: Boolean = true): WeatherSnapshot {
        val built =
            when (val resolved = resolve(location)) {
                is ResolvedPoint.Nws -> {
                    val point = resolved.point
                    // A GPS fix arrives without a name; reuse the city/state the
                    // point lookup already carried rather than fetching /points
                    // again.
                    val label =
                        location.label.ifBlank {
                            point.relativeLocation?.let { "${everydayCityName(it.city)}, ${it.state}" }
                                ?: "Current location"
                        }
                    stationReading(location, point, label, clock())
                }
                ResolvedPoint.OutsideNws -> {
                    val now = metOrFail().getNow(location.latitude, location.longitude, clock())
                    // Asked whenever the place lacks a name OR a zone: a
                    // coordinate entered by hand has a name but no zone, and
                    // must not read in the phone's while its Daily days are
                    // cut in the town's (loadExtendedDaily; roborev 5398).
                    val near =
                        if (location.label.isBlank() || location.timeZone == null) nearestTo(location) else null
                    WeatherSnapshot(
                        // MET names no place, so a GPS fix borrows the
                        // nearest bundled town — what NWS's relativeLocation
                        // does at home.
                        locationLabel = location.label.ifBlank { near?.label ?: "Current location" },
                        temperatureF = now.temperatureF,
                        conditions = now.conditions,
                        windMph = now.windMph,
                        precipitationIn = now.precipitationIn,
                        pressureInHg = now.pressureInHg,
                        observedAt = now.observedAt,
                        relativeHumidityPercent = now.relativeHumidityPercent,
                        windDirectionDegrees = now.windDirectionDegrees,
                        feelsLikeF = now.feelsLikeF,
                        dewpointF = now.dewpointF,
                        visibilityMi = now.visibilityMi,
                        // MET does not say. A gazetteer place carries its
                        // own; a GPS fix takes its nearest town's, and failing
                        // that the device's zone applies — where the fix is.
                        timeZone = location.timeZone ?: near?.timeZone,
                        fromForecast = true,
                    )
                }
            }
        val fetchedAt = clock()
        val snapshot = built.copy(fetchedAt = fetchedAt)
        // Remember it for the next cold start. A failure to persist must never
        // cost the caller its reading — the worst case is one blank first paint.
        if (remember) {
            runCatching {
                snapshotCache.put(
                    CachedSnapshot(
                        snapshot = snapshot,
                        latitude = location.latitude,
                        longitude = location.longitude,
                        savedAt = fetchedAt,
                    ),
                )
            }
        }
        return snapshot
    }

    /**
     * The last reading we stored, if it is still worth showing for [location] —
     * see [CachedSnapshot.isUsableFor] for what "worth showing" means. Null
     * whenever there is nothing remembered, it is too old, or it was taken
     * somewhere else; callers then have nothing to paint until [load] returns,
     * which is the pre-existing behaviour.
     */
    suspend fun lastReading(location: WeatherLocation): WeatherSnapshot? =
        runCatching { snapshotCache.get() }
            .getOrNull()
            ?.takeIf { it.isUsableFor(location, clock()) }
            ?.let { it.snapshot.copy(fetchedAt = it.savedAt) }

    /**
     * The hourly forecast for a location, for forecast-window alerts. Goes
     * through the same cached point resolution as [load], so a poll that needs
     * both current and forecast data resolves the grid only once.
     */
    suspend fun loadForecast(location: WeatherLocation): List<ForecastPoint> =
        when (val resolved = resolve(location)) {
            is ResolvedPoint.Nws -> resolved.point.let { nws.getHourlyForecast(it.gridId, it.gridX, it.gridY) }
            ResolvedPoint.OutsideNws -> metOrFail().getHourlyForecast(location.latitude, location.longitude)
        }

    /**
     * Whether official NWS alerts exist for [location]: true in NWS territory,
     * false outside it, null when the place hasn't been resolved yet. Cache-
     * only, like [cachedZone] — a settings screen asking must never become a
     * fetch. Every refresh of the glance resolves the place first, so by the
     * time anyone opens Alerts the answer is nearly always known.
     */
    suspend fun officialAlertsAvailable(location: WeatherLocation): Boolean? =
        when (runCatching { pointCache.get(PointCacheKey.of(location)) }.getOrNull()) {
            is ResolvedPoint.Nws -> true
            ResolvedPoint.OutsideNws -> false
            null -> null
        }

    /**
     * Active NWS alerts for the location's forecast zone, unfiltered.
     *
     * Raw on purpose: which of these count as a safety concern is a product
     * policy that lives in [io.raylytics.justmyweather.alerts.SafetyAlerts],
     * not a property of the feed. Keeping the judgement out of the data seam
     * means the rule can change without touching the layer that fetches.
     *
     * Queried by coordinate rather than by the cached grid's zone, so
     * county/polygon warnings (tornado, severe thunderstorm) are not missed.
     *
     * Outside NWS territory there are no official alerts to show (NWS
     * answers a foreign point with a 400), and an empty list says exactly
     * that — but only when the point cache ALREADY knows the place is abroad.
     * This never resolves a point itself: the alert worker's safety-only
     * poll calls it without loading a reading first, and making a tornado
     * warning wait on /points and /stations succeeding — for every new
     * kilometre a moving phone covers — would let any hiccup in either drop
     * the warning (found in review, roborev 5393). Unknown means "ask NWS".
     */

    suspend fun loadActiveAlerts(location: WeatherLocation): List<ActiveAlert> {
        val known = runCatching { pointCache.get(PointCacheKey.of(location)) }.getOrNull()
        if (known == ResolvedPoint.OutsideNws) return emptyList()
        return nws.getActiveAlertsAt(location.latitude, location.longitude)
    }

    /** The daily (half-day period) forecast for the home screen's Daily mode.
     * Same cached point resolution as everything else. Empty outside NWS
     * territory: MET has no half-day periods, and its whole days come from
     * [loadExtendedDaily] instead. */
    suspend fun loadDailyForecast(location: WeatherLocation): List<DailyPeriod> =
        when (val resolved = resolve(location)) {
            is ResolvedPoint.Nws -> resolved.point.let { nws.getDailyForecast(it.gridId, it.gridX, it.gridY) }
            ResolvedPoint.OutsideNws -> emptyList()
        }

    /**
     * The forecast high and low for each day ahead at [location], today
     * first, for the vs. yesterday module. From the same source as the rest
     * of the forecast there: NWS's periods in its territory, cut into days in
     * the place's zone, and MET Norway's days outside it. Empty when neither
     * has anything to say.
     */
    suspend fun loadDayRanges(location: WeatherLocation, zone: TimeZone): List<DayRange> =
        when (val resolved = resolve(location)) {
            is ResolvedPoint.Nws ->
                resolved.point.let { DayRanges.fromPeriods(nws.getDailyForecast(it.gridId, it.gridX, it.gridY), zone) }
            ResolvedPoint.OutsideNws -> DayRanges.fromExtended(loadExtendedDaily(location))
        }

    /**
     * What the place's station actually measured on [date], in [zone]'s
     * calendar — the vs. yesterday module's preferred yesterday. Null abroad
     * (MET Norway serves no history) and when the station covered too little
     * of the day ([DayRanges.fromObservations]); a failed fetch throws.
     */
    suspend fun loadObservedDay(location: WeatherLocation, date: LocalDate, zone: TimeZone): DayRange? {
        val resolved = resolve(location) as? ResolvedPoint.Nws ?: return null
        val start = date.atStartOfDayIn(zone)
        val end = date.plus(DatePeriod(days = 1)).atStartOfDayIn(zone)
        val readings = nws.getObservedTemperatures(resolved.point.observationStationId, start, end)
        return DayRanges.fromObservations(readings, date, zone)
    }

    /**
     * The warmest and coolest the place's station has measured on [date] up
     * to [now], in [zone]'s calendar: what is laid over today's forecast
     * range ([DayComparison.withMeasured]). Null abroad or with no reports; a
     * failed fetch throws.
     *
     * [known] is what an earlier call gave for this place and day. With it,
     * only the reports since are asked for (a busy station posts one every
     * five minutes, and a day of them is a few hundred kilobytes), reaching
     * [LATE_REPORTS] back for any that NWS published late.
     */
    suspend fun loadMeasuredSoFar(
        location: WeatherLocation,
        date: LocalDate,
        zone: TimeZone,
        now: Instant,
        known: MeasuredSoFar? = null,
    ): MeasuredSoFar? {
        val resolved = resolve(location) as? ResolvedPoint.Nws ?: return null
        val dayStart = date.atStartOfDayIn(zone)
        if (now <= dayStart) return null
        val earlier = known?.takeIf { it.date == date }
        val since = earlier?.let { maxOf(dayStart, it.through - LATE_REPORTS) } ?: dayStart
        val readings = nws.getObservedTemperatures(resolved.point.observationStationId, since, now)
        return earlier?.add(readings, zone) ?: MeasuredSoFar.of(date, readings, zone)
    }

    /** MET Norway's daily forecast for [location], or empty with no extended
     * source configured. The caller decides which of these days NWS already
     * covers. The days are cut in the place's calendar, which the (cached)
     * NWS point knows; the device's zone is the fallback — including when
     * resolving the point fails, so an NWS outage costs the NWS days and not
     * MET's too. */
    suspend fun loadExtendedDaily(location: WeatherLocation): List<ExtendedDay> {
        val client = metNo ?: return emptyList()
        val resolved = runCatching { resolve(location) }.getOrNull()
        val id =
            when (resolved) {
                is ResolvedPoint.Nws -> resolved.point.timeZone
                ResolvedPoint.OutsideNws -> location.timeZone ?: nearestTo(location)?.timeZone
                null -> location.timeZone
            }
        val zone = id?.let { runCatching { TimeZone.of(it) }.getOrNull() } ?: TimeZone.currentSystemDefault()
        return client.getDailyForecast(location.latitude, location.longitude, zone)
    }

    /**
     * The place's timezone if we already know it, WITHOUT going to the network.
     *
     * Cache-only on purpose. The caller is the sun-times computation, which is
     * pure arithmetic that must keep working on a dead network — asking here
     * must never become a fetch, and "not known yet" is a perfectly good answer
     * that falls back to the device's zone until a reading lands.
     */

    suspend fun cachedZone(location: WeatherLocation): String? =
        (runCatching { pointCache.get(PointCacheKey.of(location)) }.getOrNull() as? ResolvedPoint.Nws)
            ?.point?.timeZone
            // A place abroad knows its own zone; no lookup needed.
            ?: location.timeZone

    private suspend fun resolve(location: WeatherLocation): ResolvedPoint {
        // Rounded, not raw: a coarse fix jitters by metres between launches
        // and every point inside a 2.5km grid cell resolves the same anyway.
        // See PointCacheKey.
        val key = PointCacheKey.of(location)
        return resolveMutex.withLock {
            pointCache.get(key)
                ?: askNws(location).also { pointCache.put(key, it) }
        }
    }

    /**
     * NWS's verdict on a coordinate. Only its explicit "no data for this
     * point" counts as abroad — a 404 whose problem type is InvalidPoint,
     * which is what /points returns for London, Toronto and open ocean alike
     * (checked against the live API, 2026-10-06). The verdict is cached
     * forever, so anything less certain — a 500, a timeout, a 404 of some
     * other kind — propagates as a failure and is asked again next time,
     * rather than pinning a US point to the second source for good.
     */
    private suspend fun askNws(location: WeatherLocation): ResolvedPoint =
        try {
            ResolvedPoint.Nws(nws.resolveLocation(location.latitude, location.longitude))
        } catch (e: NwsHttpException) {
            val noSuchPoint = e.status == 404 && !e.path.endsWith("/stations") && "InvalidPoint" in e.body
            if (noSuchPoint) ResolvedPoint.OutsideNws else throw e
        }

    /**
     * The reading for a place in NWS territory, from the first of these that
     * has one ([StandIn] has the why):
     *
     *  1. the nearest station, while its latest report is current, with its
     *     gaps filled from the next two ([ObservationFill]);
     *  2. the nearest of those two that is still reporting, when the nearest
     *     has gone stale or its request failed;
     *  3. NWS's hourly forecast for the current hour, marked as a forecast;
     *  4. the nearest station's stale report after all, which at least
     *     states its own age.
     *
     * 2 and 3 name the station they stand in for
     * ([WeatherSnapshot.staleStation]). With nothing at all to show, the
     * nearest station's own failure is what the caller sees.
     *
     * A single value follows the same order: what a current reading (1 or
     * 2) still lacks after the stations behind it comes from the forecast
     * for the hour, and is named as the forecast's ([forecastFilled]).
     */
    private suspend fun stationReading(
        location: WeatherLocation,
        point: PointsLookup,
        label: String,
        now: Instant,
    ): WeatherSnapshot {
        val nearestId = point.observationStationId
        var failure: Exception? = null
        val nearest =
            try {
                nws.getObservation(nearestId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = e
                null
            }
        if (nearest != null && !StandIn.isStale(nearest.observedAt, now)) {
            val backups = if (ObservationFill.hasGaps(nearest)) backups(location, nearestId) else emptyList()
            return forecastFilled(snapshotOf(ObservationFill.fill(nearest, backups, now), label, point), point, now)
        }
        val stale = StaleStation(nearestId, nearest?.stationName, nearest?.observedAt)
        val backups = backups(location, nearestId)
        StandIn.liveStation(backups, now)?.let { live ->
            // Only the stations still reporting may fill its gaps.
            val others = backups.filter { it !== live && !StandIn.isStale(it.observedAt, now) }
            val reading = snapshotOf(ObservationFill.fill(live, others, now), label, point)
            return forecastFilled(reading.copy(staleStation = stale), point, now)
        }
        val staleReading = nearest?.let { snapshotOf(ObservationFill.fill(it, backups, now), label, point) }
        StandIn.currentHour(hourlyOrNull(point), now)?.let { hour ->
            // Laid over the stale reading, for its place and zone; over a
            // blank one when the station gave nothing at all.
            val place =
                staleReading
                    ?: WeatherSnapshot(
                        locationLabel = label,
                        temperatureF = null,
                        conditions = null,
                        windMph = null,
                        precipitationIn = null,
                        pressureInHg = null,
                        observedAt = null,
                        timeZone = point.timeZone,
                    )
            return StandIn.ofHour(place, hour, stale)
        }
        // No forecast for the hour either. A stale reading still states its
        // own age; with no reading at all, the station's failure is the story.
        return staleReading ?: throw failure ?: IllegalStateException("no reading for $nearestId")
    }

    /**
     * A current station [reading] with the values no station in reach
     * reported taken from the forecast for the hour ([StandIn.fillGaps]).
     * The forecast is only asked for when something is missing, and a
     * forecast that fails, or has no hour for now, leaves the reading as it
     * was.
     */
    private suspend fun forecastFilled(reading: WeatherSnapshot, point: PointsLookup, now: Instant): WeatherSnapshot {
        if (!StandIn.hasGaps(reading)) return reading
        val hour = StandIn.currentHour(hourlyOrNull(point), now) ?: return reading
        return StandIn.fillGaps(reading, hour)
    }

    /** The hourly forecast for [point], or null when it cannot be had: a
     * stand-in is best effort, and never what fails a reading. */
    private suspend fun hourlyOrNull(point: PointsLookup): List<ForecastPoint>? =
        try {
            nws.getHourlyForecast(point.gridId, point.gridX, point.gridY)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }

    private fun snapshotOf(obs: CurrentObservation, label: String, point: PointsLookup) =
        WeatherSnapshot(
            locationLabel = label,
            temperatureF = obs.temperatureF,
            conditions = obs.conditions,
            windMph = obs.windMph,
            precipitationIn = obs.precipitationIn,
            pressureInHg = obs.pressureInHg,
            observedAt = obs.observedAt,
            relativeHumidityPercent = obs.relativeHumidityPercent,
            windDirectionDegrees = obs.windDirectionDegrees,
            feelsLikeF = obs.feelsLikeF,
            dewpointF = obs.dewpointF,
            visibilityMi = obs.visibilityMi,
            timeZone = point.timeZone,
            stationId = obs.stationId,
            stationName = obs.stationName,
        )

    /** The stations NWS lists near each place, nearest first, for filling a
     * reading's gaps. Kept for the session only: the list barely changes,
     * and it is asked again after a restart rather than persisted. */
    private val nearby = mutableMapOf<String, List<String>>()
    private val nearbyMutex = Mutex()

    /**
     * The latest reading of each of the next two stations behind
     * [primaryId], nearest first: what fills the nearest station's gaps,
     * and what takes its place when it has gone stale. Best effort: a
     * station list or reading that fails is only left out.
     */
    private suspend fun backups(location: WeatherLocation, primaryId: String): List<CurrentObservation> {
        val key = PointCacheKey.of(location)
        val stations =
            nearbyMutex.withLock { nearby[key] }
                ?: runCatching { nws.nearbyStations(location.latitude, location.longitude) }.getOrNull()
                    ?.also { list -> nearbyMutex.withLock { nearby[key] = list } }
                ?: emptyList()
        // Side by side: each is a round trip the glance is waiting on.
        return coroutineScope {
            stations.filter { it != primaryId }.take(MAX_BACKUP_STATIONS)
                .map { id -> async { runCatching { nws.getObservation(id) }.getOrNull() } }
                .awaitAll()
                .filterNotNull()
        }
    }

    private suspend fun nearestTo(location: WeatherLocation): Place? =
        runCatching { nearest(location.latitude, location.longitude) }.getOrNull()

    private fun metOrFail(): MetNoClient =
        metNo ?: error("No forecast source covers this place")
}
