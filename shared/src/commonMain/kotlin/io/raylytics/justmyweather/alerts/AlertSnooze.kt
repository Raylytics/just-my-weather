package io.raylytics.justmyweather.alerts

import io.raylytics.justmyweather.data.AlertRulesRepository
import io.raylytics.justmyweather.data.AlertSettingsRepository
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/**
 * The two snooze actions a personal alert's notification offers. [key] is
 * stable: it travels in Android's PendingIntent and in iOS's action
 * identifier, so never rename one. [label] is the button text, the same on
 * both platforms.
 */
enum class SnoozeChoice(val key: String, val label: String) {
    HOUR("hour", "Snooze 1 hour"),
    MORNING("morning", "Until tomorrow morning"),
    ;

    companion object {
        fun byKey(key: String?): SnoozeChoice? = entries.firstOrNull { it.key == key }
    }
}

/**
 * When a snooze ends. Pure: the clock, the zone and the settings come in.
 *
 * "Until tomorrow morning" ends at the hour quiet hours end, when they are
 * on, since that is already the user's word for when their morning starts;
 * otherwise at [MORNING_HOUR]. Tapped in the small hours (before
 * [NIGHT_ENDS_HOUR]) it means the morning about to come, not the one after:
 * at 1am "tomorrow morning" is 7am today, as people say it.
 *
 * A snooze ends at the first background check after it runs out, not to the
 * minute: checks run at the user's poll cadence (AlertSettings.pollMinutes),
 * and on an iPhone when the system allows one.
 */
object AlertSnooze {
    /** "Morning" when quiet hours are off. */
    const val MORNING_HOUR = 7

    /** Before this local hour, the night is still under way. */
    const val NIGHT_ENDS_HOUR = 4

    fun until(
        choice: SnoozeChoice,
        now: Instant,
        zone: TimeZone,
        settings: AlertSettings,
    ): Instant =
        when (choice) {
            SnoozeChoice.HOUR -> now + 1.hours
            SnoozeChoice.MORNING -> nextMorning(now, zone, morningHour(settings))
        }

    fun morningHour(settings: AlertSettings): Int =
        if (settings.quietHoursEnabled) settings.quietEndHour else MORNING_HOUR

    private fun nextMorning(
        now: Instant,
        zone: TimeZone,
        hour: Int,
    ): Instant {
        val local = now.toLocalDateTime(zone)
        val stillTonight = local.hour < NIGHT_ENDS_HOUR && local.hour < hour
        val day = if (stillTonight) local.date else local.date.plus(1, DateTimeUnit.DAY)
        // toInstant resolves a daylight-saving gap or overlap at that hour
        // the way the zone rules say; either way it is that morning.
        return LocalDateTime(day, LocalTime(hour, 0)).toInstant(zone)
    }
}

/**
 * Applies a snooze chosen on a notification. Both platforms call this from
 * their notification action handler (Android's AlertSnoozeReceiver, iOS's
 * notification delegate), so the rule is written the one atomic way: inside
 * [AlertRulesRepository.update], never read-then-save, because the
 * background check may be writing fire counts at the same moment.
 */
class AlertSnoozer(
    private val repository: AlertRulesRepository,
    private val settingsRepository: AlertSettingsRepository,
    private val clock: () -> Instant = { Clock.System.now() },
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    /** Snooze rule [ruleId]. A rule deleted since its notification was
     * posted is simply not there to snooze. */
    suspend fun snooze(
        ruleId: String,
        choice: SnoozeChoice,
    ) {
        val until = AlertSnooze.until(choice, clock(), zone(), settingsRepository.current())
        // Out of the firing set in the same write, so the first check after
        // the snooze finds the rule entering fired again and reminds. No
        // check need run while the snooze lasts.
        repository.update(leaveFiring = setOf(ruleId)) { rules ->
            rules.map { if (it.id == ruleId) it.copy(snoozedUntil = until) else it }
        }
    }
}
