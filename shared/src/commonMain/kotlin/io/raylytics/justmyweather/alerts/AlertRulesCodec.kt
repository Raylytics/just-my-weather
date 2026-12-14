package io.raylytics.justmyweather.alerts

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.time.Instant

/**
 * Pure JSON (de)serialisation for the alert rule list, split from the DataStore
 * repository so it tests on the JVM. Like the view config, rules persist by
 * subject/comparison string keys (not enum ordinal), and a rule referencing a
 * key this build no longer knows is dropped on read rather than crashing.
 */
object AlertRulesCodec {
    @Serializable
    private data class StoredRule(
        val id: String,
        // The subject's stable key. Persisted under the legacy name "field" so
        // rules written before precip-chance (when the subject was always a
        // WeatherField) decode unchanged; a field subject reuses the field key.
        @SerialName("field") val subject: String,
        val comparison: String,
        val threshold: Double,
        val enabled: Boolean = true,
        // Defaulted so rules written before forecast windows existed decode as
        // NOW rules rather than being dropped.
        val window: String = AlertWindow.NOW.key,
        // 0 = unlimited. Defaulted so rules saved before fire limits existed
        // keep firing every time, which is what they always did.
        val limit: Int = 0,
        val fired: Int = 0,
        // Epoch milliseconds the rule is snoozed until, or absent. Null by
        // default, and a default is never written, so a rule that was never
        // snoozed stores exactly the bytes it did before snooze existed.
        @SerialName("snoozed") val snoozedUntil: Long? = null,
        // The AlertSound key. Defaulted to the phone's sound, which is never
        // written, so a rule on it stores the bytes it did before sounds
        // existed, and an older rule reads as what it always did.
        val sound: String = AlertSound.SYSTEM_DEFAULT.key,
    )

    private val json = Json { ignoreUnknownKeys = true }

    fun encode(rules: List<AlertRule>): String =
        json.encodeToString(
            rules.map {
                StoredRule(
                    it.id,
                    it.subject.key,
                    it.comparison.key,
                    it.threshold,
                    it.enabled,
                    it.window.key,
                    it.limit.stored,
                    it.firedCount,
                    it.snoozedUntil?.toEpochMilliseconds(),
                    it.sound.key,
                )
            },
        )

    fun decode(raw: String?): List<AlertRule> {
        if (raw.isNullOrBlank()) return emptyList()
        val stored =
            runCatching { json.decodeFromString<List<StoredRule>>(raw) }.getOrNull() ?: return emptyList()
        return stored.mapNotNull { s ->
            val subject = AlertSubject.byKey(s.subject) ?: return@mapNotNull null
            val comparison = Comparison.byKey(s.comparison) ?: return@mapNotNull null
            // An unknown window key falls back to NOW rather than dropping the
            // rule, and an unknown sound (one a later build added) to the
            // phone's sound: an alert that still sounds beats a lost rule.
            val window = AlertWindow.byKey(s.window) ?: AlertWindow.NOW
            AlertRule(
                s.id,
                subject,
                comparison,
                s.threshold,
                s.enabled,
                window,
                FireLimit.fromStored(s.limit),
                s.fired.coerceAtLeast(0),
                s.snoozedUntil?.let(Instant::fromEpochMilliseconds),
                AlertSound.byKey(s.sound) ?: AlertSound.SYSTEM_DEFAULT,
            )
        }
    }
}
