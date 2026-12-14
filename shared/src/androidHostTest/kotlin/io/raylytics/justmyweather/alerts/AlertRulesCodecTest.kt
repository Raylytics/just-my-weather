package io.raylytics.justmyweather.alerts

import io.raylytics.justmyweather.view.WeatherField
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import kotlin.time.Instant

class AlertRulesCodecTest {
    private val temp = AlertSubject.Field(WeatherField.TEMPERATURE)
    private val wind = AlertSubject.Field(WeatherField.WIND)

    @Test
    fun `round-trips a rule list including window and precip-chance subjects`() {
        val rules =
            listOf(
                AlertRule("a", temp, Comparison.BELOW, 32.0, enabled = true),
                AlertRule("b", wind, Comparison.ABOVE, 20.0, enabled = false),
                AlertRule("c", temp, Comparison.BELOW, 35.0, window = AlertWindow.OVERNIGHT),
                AlertRule("d", AlertSubject.PrecipChance, Comparison.ABOVE, 50.0, window = AlertWindow.NEXT_12H),
                AlertRule("e", temp, Comparison.BELOW, 32.0, limit = FireLimit.ONCE, firedCount = 1, enabled = false),
                AlertRule("f", temp, Comparison.BELOW, 32.0, limit = FireLimit.times(5), firedCount = 2),
                AlertRule("g", temp, Comparison.BELOW, 32.0, snoozedUntil = Instant.parse("2026-12-13T12:00:00Z")),
                AlertRule("h", temp, Comparison.BELOW, 32.0, sound = AlertSound.CHIME),
                AlertRule("i", wind, Comparison.ABOVE, 20.0, sound = AlertSound.SILENT),
            )
        assertEquals(rules, AlertRulesCodec.decode(AlertRulesCodec.encode(rules)))
    }

    @Test
    fun `a rule stored before snooze existed decodes as not snoozed`() {
        val raw = """[{"id":"a","field":"temperature","comparison":"below","threshold":32.0,"window":"now"}]"""
        assertNull(AlertRulesCodec.decode(raw).single().snoozedUntil)
    }

    @Test
    fun `a rule never snoozed encodes exactly as it did before snooze existed`() {
        // What PreferencesCompatibilityTest relies on: no new key appears in a
        // blob until the user actually snoozes something.
        val encoded = AlertRulesCodec.encode(listOf(AlertRule("a", temp, Comparison.BELOW, 32.0)))
        assertFalse("snoozed" in encoded, encoded)
    }

    @Test
    fun `a rule stored before sounds existed decodes to the phone's sound`() {
        val raw = """[{"id":"a","field":"temperature","comparison":"below","threshold":32.0,"window":"now"}]"""
        assertEquals(AlertSound.SYSTEM_DEFAULT, AlertRulesCodec.decode(raw).single().sound)
    }

    @Test
    fun `a rule on the phone's sound encodes exactly as it did before sounds existed`() {
        val encoded = AlertRulesCodec.encode(listOf(AlertRule("a", temp, Comparison.BELOW, 32.0)))
        assertFalse("sound" in encoded, encoded)
    }

    @Test
    fun `a sound this build does not know falls back to the phone's sound, keeping the rule`() {
        // A later build's sound, read by this one (a downgrade, or a backup
        // restored onto an older install): the alert still sounds.
        val raw = """[{"id":"a","field":"temperature","comparison":"below","threshold":32.0,"sound":"harp"}]"""
        val rule = AlertRulesCodec.decode(raw).single()
        assertEquals(AlertSound.SYSTEM_DEFAULT, rule.sound)
        assertEquals(32.0, rule.threshold)
    }

    @Test
    fun `sound keys are stable`() {
        // Stored in users' rules: renaming one would silently reset theirs.
        assertEquals(listOf("default", "silent", "chime"), AlertSound.entries.map { it.key })
        assertEquals(AlertSound.CHIME, AlertSound.byKey("chime"))
    }

    @Test
    fun `a rule stored before windows existed decodes as a NOW rule`() {
        // No "window" key — the old on-disk shape. It must keep working.
        val raw = """[{"id":"a","field":"temperature","comparison":"below","threshold":32.0,"enabled":true}]"""
        val rules = AlertRulesCodec.decode(raw)
        assertEquals(AlertWindow.NOW, rules.single().window)
    }

    @Test
    fun `a rule stored before fire limits existed decodes as unlimited with no firings`() {
        val raw = """[{"id":"a","field":"temperature","comparison":"below","threshold":32.0,"window":"now"}]"""
        val rule = AlertRulesCodec.decode(raw).single()
        assertEquals(FireLimit.UNLIMITED, rule.limit)
        assertEquals(0, rule.firedCount)
    }

    @Test
    fun `an out-of-range stored limit reads as unlimited rather than dropping the rule`() {
        val raw = """[{"id":"a","field":"temperature","comparison":"below","threshold":32.0,"limit":250,"fired":-4}]"""
        val rule = AlertRulesCodec.decode(raw).single()
        assertEquals(FireLimit.UNLIMITED, rule.limit)
        assertEquals(0, rule.firedCount)
    }

    @Test
    fun `an unknown window key falls back to NOW rather than dropping the rule`() {
        val raw =
            """[{"id":"a","field":"temperature","comparison":"below","threshold":32.0,"window":"next_century"}]"""
        val rules = AlertRulesCodec.decode(raw)
        assertEquals(AlertWindow.NOW, rules.single().window)
    }

    @Test
    fun `absent or corrupt data decodes to an empty list`() {
        assertEquals(emptyList<AlertRule>(), AlertRulesCodec.decode(null))
        assertEquals(emptyList<AlertRule>(), AlertRulesCodec.decode(""))
        assertEquals(emptyList<AlertRule>(), AlertRulesCodec.decode("{garbage"))
    }

    @Test
    fun `a rule with an unknown field or comparison key is dropped, not crashed`() {
        val raw =
            """
            [{"id":"a","field":"uv_index","comparison":"below","threshold":50.0,"enabled":true},
             {"id":"b","field":"wind","comparison":"sideways","threshold":20.0,"enabled":true},
             {"id":"c","field":"temperature","comparison":"below","threshold":32.0,"enabled":true}]
            """.trimIndent()
        val rules = AlertRulesCodec.decode(raw)
        assertEquals(listOf("c"), rules.map { it.id })
    }
}
