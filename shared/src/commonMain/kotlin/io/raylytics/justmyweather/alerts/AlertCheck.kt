package io.raylytics.justmyweather.alerts

import io.raylytics.justmyweather.data.AlertRulesRepository
import io.raylytics.justmyweather.data.AlertSettingsRepository
import io.raylytics.justmyweather.data.WeatherRepository
import io.raylytics.justmyweather.data.metno.MetNoHttpException
import io.raylytics.justmyweather.data.nws.NwsHttpException
import io.raylytics.justmyweather.location.LocationResolver
import io.raylytics.justmyweather.region.RegionRepository
import kotlinx.coroutines.flow.first
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import okio.IOException
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * One background alert check, the same on both platforms: evaluate every
 * enabled rule against fresh weather and notify only the rules that just
 * *entered* their fired state (transition dedup via the persisted firing set),
 * then any official safety alert that is new. A quiet install has no rules, so
 * this returns immediately — nothing nags.
 *
 * When it runs is the platform's business — WorkManager on Android
 * (alerts/AlertWorker.kt), BGAppRefreshTask on iOS — and so is how a
 * notification is posted ([AlertNotifications]). Pure decisions live in
 * [AlertEvaluator] and [AlertTransitions]; this is the I/O shell around them.
 */
class AlertCheck(
    private val repository: AlertRulesRepository,
    private val settingsRepository: AlertSettingsRepository,
    private val locationResolver: LocationResolver,
    private val weatherRepository: WeatherRepository,
    private val regionRepository: RegionRepository,
    private val notifications: AlertNotifications,
    /** Read at the edge and handed to the pure path; injectable for tests. */
    private val clock: () -> Instant = { Clock.System.now() },
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    /** What the scheduler should do next: nothing special, or try again soon
     * (a transient network failure — WorkManager's retry with backoff). */
    enum class Outcome { DONE, RETRY }

    suspend fun run(): Outcome {
        val rules = repository.rules.first()
        val settings = settingsRepository.current()
        // Safety alerts are independent of personal rules: someone can want
        // tornado warnings and no rules at all. The old early return here
        // would have skipped them entirely.
        if (rules.none { it.enabled }) {
            repository.setFiringIds(emptySet())
            if (settings.safetyNotifications) notifySafetyAlerts()
            return Outcome.DONE
        }

        // Through the resolver, never a bare fallback: this check runs in the
        // background, where the platform hands a foreground-only app no
        // location at all, and the old `?: DEFAULT` here quietly evaluated
        // every rule against New York. remember=false still, because the
        // reading the home screen opens on belongs to the foreground — a poll
        // working from a remembered location should not overwrite it.
        val location = locationResolver.resolve()
        val snapshot =
            try {
                weatherRepository.load(location, remember = false)
            } catch (_: IOException) {
                return Outcome.RETRY // transient network — try again next backoff
            } catch (e: NwsHttpException) {
                // An NWS outage is as transient as a dropped connection, and
                // "done" would leave every rule unchecked until the next
                // period, up to six hours away.
                return if (e.isTransient) Outcome.RETRY else Outcome.DONE
            } catch (e: MetNoHttpException) {
                // The same for a place abroad, whose whole reading is MET
                // Norway's.
                return if (e.isTransient) Outcome.RETRY else Outcome.DONE
            } catch (_: Exception) {
                return Outcome.DONE // don't hammer on a non-transient failure
            }

        // The forecast is only fetched when a rule actually needs it, and is
        // best-effort: if it fails, current-conditions rules still evaluate and
        // forecast-window rules simply hold until the next tick.
        val forecast =
            if (rules.any { it.enabled && it.window.isForecast }) {
                runCatching { weatherRepository.loadForecast(location) }.getOrDefault(emptyList())
            } else {
                emptyList()
            }

        // Pure transition-dedup: notify only rules that just entered fired. The
        // clock and zone are read here at the edge and handed to the pure path.
        val zone = zone()
        val now = clock()
        // The notification reads in the user's units; the comparison never
        // depends on them (thresholds are stored canonical).
        runCatching { regionRepository.refresh(locationResolver.resolveKnown()) }
        val conventions = runCatching { regionRepository.currentConventions() }.getOrNull()
        val context =
            if (conventions != null) {
                WeatherContext(snapshot, now, forecast, zone, conventions)
            } else {
                WeatherContext(snapshot, now, forecast, zone)
            }
        // Quiet hours hush the delivery (silent channel), they don't drop alerts.
        val silent = settings.isQuietAt(now.toLocalDateTime(zone).hour)
        // Decided from the rules as they are now, not the list read at the
        // top: that read is seconds stale after the fetch, and the user may
        // have snoozed, switched off, deleted or added a rule meanwhile (a
        // snooze button starts the process, and the process starts a check,
        // so "meanwhile" is the usual case there). The decision and its
        // saving are one edit: the firing set, the fire counts, and a rule
        // that just reached its limit switching itself off. That rule is not
        // re-synced with WorkManager from in here (cancelling the periodic
        // work from inside its own run is not worth the subtlety); the next
        // launch or edit re-syncs, and until then a poll with nothing enabled
        // returns at the top of run().
        //
        // The notifications are posted from inside the edit, before it is
        // saved, on purpose. A check stopped between the two then says a
        // thing twice at worst. Saved first, a rule would be on record as
        // told when nothing was posted, and one limited to once would switch
        // itself off unheard.
        repository.transition { current, firing ->
            AlertTransitions.compute(current, context, firing).also { decided ->
                decided.toNotify.forEach { notifications.notify(it.rule, it.decision, silent) }
            }
        }
        if (settings.safetyNotifications) notifySafetyAlerts()
        return Outcome.DONE
    }

    /**
     * Notify official safety alerts that are NEW since the last tick.
     *
     * Same transition idea as personal rules: a tornado warning standing for
     * six hours should interrupt once, not at every poll. Ids that are no
     * longer active drop out of the set, so a warning that clears and is
     * re-issued notifies again — which is correct, that is a new warning.
     *
     * Best-effort throughout: a failed fetch leaves the stored set untouched
     * rather than clearing it, because clearing would make every standing
     * alert look new on the next successful poll and fire a burst of
     * notifications for hazards the user was already told about.
     */
    private suspend fun notifySafetyAlerts() {
        val location = locationResolver.resolve()
        val active =
            runCatching { SafetyAlerts.filter(weatherRepository.loadActiveAlerts(location)) }
                .getOrNull() ?: return
        // Which are new is decided, posted and saved in one edit, as a rule's
        // firing is in run(): two checks that overlap cannot then both find
        // the same warning new.
        repository.noteSafetyAlerts(active.map { it.id }.toSet()) { fresh ->
            active.filter { it.id in fresh }.forEach { notifications.notifySafety(it) }
        }
    }
}
