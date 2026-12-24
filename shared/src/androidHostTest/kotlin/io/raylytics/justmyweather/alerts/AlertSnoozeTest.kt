package io.raylytics.justmyweather.alerts

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.raylytics.justmyweather.data.AlertRulesRepository
import io.raylytics.justmyweather.data.AlertSettingsRepository
import io.raylytics.justmyweather.view.WeatherField
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import okio.Path.Companion.toOkioPath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/**
 * Snooze from a notification: when it ends (pure), which notifications offer
 * it, and the write the action makes (real store on a temp file).
 */
class AlertSnoozeTest {
    @TempDir
    lateinit var dir: File

    // December in New York is EST, UTC-5: local 23:00 on the 11th is 04:00Z
    // on the 12th.
    private val newYork = TimeZone.of("America/New_York")
    private val quietOff = AlertSettings()

    private fun morningFrom(
        now: String,
        settings: AlertSettings = quietOff,
    ) = AlertSnooze.until(SnoozeChoice.MORNING, Instant.parse(now), newYork, settings)

    @Test
    fun `an hour is an hour`() {
        val now = Instant.parse("2026-12-12T15:20:00Z")
        assertEquals(now + 1.hours, AlertSnooze.until(SnoozeChoice.HOUR, now, newYork, quietOff))
    }

    @Test
    fun `tomorrow morning from the evening is seven the next day`() {
        // 23:00 EST on the 11th → 07:00 EST on the 12th.
        assertEquals(Instant.parse("2026-12-12T12:00:00Z"), morningFrom("2026-12-12T04:00:00Z"))
    }

    @Test
    fun `tomorrow morning in the small hours is the morning about to come`() {
        // 01:30 EST on the 12th: still tonight, so 07:00 the same date.
        assertEquals(Instant.parse("2026-12-12T12:00:00Z"), morningFrom("2026-12-12T06:30:00Z"))
    }

    @Test
    fun `tomorrow morning once the night is over is the next day`() {
        // 05:00 EST on the 12th → 07:00 on the 13th, not two hours from now.
        assertEquals(Instant.parse("2026-12-13T12:00:00Z"), morningFrom("2026-12-12T10:00:00Z"))
    }

    @Test
    fun `with quiet hours on, the morning is when they end`() {
        val quiet = AlertSettings(quietHoursEnabled = true, quietStartHour = 23, quietEndHour = 9)
        // 23:00 EST on the 11th → 09:00 EST on the 12th.
        assertEquals(Instant.parse("2026-12-12T14:00:00Z"), morningFrom("2026-12-12T04:00:00Z", quiet))
    }

    @Test
    fun `settings stored with a quiet hour off the clock still give a morning`() {
        // Hour 24 is no time of day: building one threw, in the notification
        // action's background work, where nothing catches it.
        val stored = AlertSettingsCodec.decode("""{"quietHoursEnabled":true,"quietStartHour":22,"quietEndHour":24}""")
        assertEquals(Instant.parse("2026-12-12T12:00:00Z"), morningFrom("2026-12-12T04:00:00Z", stored))
    }

    @Test
    fun `quiet hours that are off do not move the morning`() {
        val off = AlertSettings(quietHoursEnabled = false, quietEndHour = 9)
        assertEquals(AlertSnooze.MORNING_HOUR, AlertSnooze.morningHour(off))
    }

    @Test
    fun `the morning is local wall time across a daylight saving change`() {
        // New York springs forward at 02:00 on 2027-03-14. From 23:00 EST on
        // the 13th, 07:00 the next morning is EDT (UTC-4): 11:00Z, not 12:00Z.
        assertEquals(Instant.parse("2027-03-14T11:00:00Z"), morningFrom("2027-03-14T04:00:00Z"))
    }

    private val temp = AlertSubject.Field(WeatherField.TEMPERATURE)

    @Test
    fun `a notification offers snooze unless this firing is the rule's last`() {
        val rule = AlertRule("a", temp, Comparison.BELOW, 40.0)
        assertTrue(rule.offersSnooze) // unlimited
        assertFalse(rule.copy(limit = FireLimit.ONCE).offersSnooze)
        assertTrue(rule.copy(limit = FireLimit.times(3), firedCount = 1).offersSnooze)
        assertFalse(rule.copy(limit = FireLimit.times(3), firedCount = 2).offersSnooze)
    }

    @Test
    fun `a snooze holds until its instant and not after`() {
        val until = Instant.parse("2026-12-12T12:00:00Z")
        val rule = AlertRule("a", temp, Comparison.BELOW, 40.0, snoozedUntil = until)
        assertTrue(rule.isSnoozedAt(until - 1.hours))
        assertFalse(rule.isSnoozedAt(until))
        assertFalse(rule.copy(snoozedUntil = null).isSnoozedAt(until))
    }

    private fun stores(): Pair<AlertRulesRepository, AlertSettingsRepository> {
        val store =
            PreferenceDataStoreFactory.createWithPath(
                produceFile = { File(dir, "settings.preferences_pb").toOkioPath() },
            )
        return AlertRulesRepository(store) to AlertSettingsRepository(store)
    }

    @Test
    fun `snoozing writes the end beside that rule only`() = runTest {
        val (rules, settings) = stores()
        rules.save(listOf(AlertRule("a", temp, Comparison.BELOW, 40.0), AlertRule("b", temp, Comparison.ABOVE, 90.0)))
        val now = Instant.parse("2026-12-12T15:00:00Z")

        AlertSnoozer(rules, settings, clock = { now }, zone = { newYork }).snooze("a", SnoozeChoice.HOUR)

        val saved = rules.rules.first().associateBy { it.id }
        assertEquals(now + 1.hours, saved.getValue("a").snoozedUntil)
        assertNull(saved.getValue("b").snoozedUntil)
    }

    @Test
    fun `snoozing reads the saved quiet hours for the morning`() = runTest {
        val (rules, settings) = stores()
        rules.save(listOf(AlertRule("a", temp, Comparison.BELOW, 40.0)))
        settings.save(AlertSettings(quietHoursEnabled = true, quietStartHour = 23, quietEndHour = 9))
        val now = Instant.parse("2026-12-12T04:00:00Z") // 23:00 EST on the 11th

        AlertSnoozer(rules, settings, clock = { now }, zone = { newYork }).snooze("a", SnoozeChoice.MORNING)

        assertEquals(Instant.parse("2026-12-12T14:00:00Z"), rules.rules.first().single().snoozedUntil)
    }

    @Test
    fun `snoozing a rule deleted since its notification changes nothing`() = runTest {
        val (rules, settings) = stores()
        val kept = listOf(AlertRule("a", temp, Comparison.BELOW, 40.0))
        rules.save(kept)

        AlertSnoozer(rules, settings).snooze("gone", SnoozeChoice.HOUR)

        assertEquals(kept, rules.rules.first())
    }

    @Test
    fun `choice keys are stable`() {
        // They travel in Android PendingIntents and iOS action identifiers.
        assertEquals(listOf("hour", "morning"), SnoozeChoice.entries.map { it.key })
        assertEquals(SnoozeChoice.MORNING, SnoozeChoice.byKey("morning"))
        assertNull(SnoozeChoice.byKey("week"))
    }
}
