package io.raylytics.justmyweather.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import io.raylytics.justmyweather.alerts.AlertOutcome
import io.raylytics.justmyweather.alerts.AlertRule
import io.raylytics.justmyweather.alerts.AlertSubject
import io.raylytics.justmyweather.alerts.Comparison
import io.raylytics.justmyweather.alerts.FireDecision
import io.raylytics.justmyweather.alerts.FireLimit
import io.raylytics.justmyweather.alerts.FiredAlert
import io.raylytics.justmyweather.view.WeatherField
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

/**
 * The rule list has two writers — the Alerts screen and the background
 * worker — and [AlertRulesRepository.update] is what keeps them from
 * overwriting each other. These tests play out the interleavings that a
 * read-then-save would get wrong.
 */
class AlertRulesRepositoryTest {
    private class FakePreferencesDataStore(
        initial: Preferences = emptyPreferences(),
    ) : DataStore<Preferences> {
        private val flow = MutableStateFlow(initial)
        override val data: Flow<Preferences> = flow

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(flow.value).also { flow.value = it }
    }

    private val temp = AlertSubject.Field(WeatherField.TEMPERATURE)
    private val once = AlertRule("once", temp, Comparison.BELOW, 40.0, limit = FireLimit.ONCE)
    private val other = AlertRule("other", temp, Comparison.ABOVE, 90.0)

    /** A firing counted as a delta on whatever the list holds at that
     * instant, never a write-back of a list read earlier. */
    private fun fired(ids: Set<String>): (List<AlertRule>) -> List<AlertRule> =
        { current -> current.map { if (it.id in ids && it.enabled && !it.isSpent) it.afterFiring() else it } }

    @Test
    fun `a rule that reaches its limit is saved switched off`() = runTest {
        val repository = AlertRulesRepository(FakePreferencesDataStore())
        repository.save(listOf(once, other))

        repository.update(transform = fired(setOf("once")))

        val saved = repository.rules.first().associateBy { it.id }
        assertFalse(saved.getValue("once").enabled)
        assertEquals(1, saved.getValue("once").firedCount)
        assertEquals(other, saved.getValue("other"))
    }

    @Test
    fun `a rule the user deleted mid-fetch stays deleted, and the fired rule still updates`() = runTest {
        val repository = AlertRulesRepository(FakePreferencesDataStore())
        repository.save(listOf(once, other))
        // The worker read [once, other] here and went off to fetch weather…
        // …meanwhile the user deletes "other" and adds a new rule.
        val added = AlertRule("new", temp, Comparison.BELOW, 20.0)
        repository.update { current -> current.filterNot { it.id == "other" } + added }
        // …and the worker comes back with "once" having fired.
        repository.update(transform = fired(setOf("once")))

        val saved = repository.rules.first()
        assertEquals(listOf("once", "new"), saved.map { it.id }) // no resurrection, no loss
        assertFalse(saved.first { it.id == "once" }.enabled)
        assertEquals(added, saved.first { it.id == "new" })
    }

    @Test
    fun `a fired rule the user removed or switched off mid-fetch is left alone`() = runTest {
        val repository = AlertRulesRepository(FakePreferencesDataStore())
        repository.save(listOf(once, other))
        repository.update { current -> current.map { if (it.id == "once") it.copy(enabled = false) else it } }

        repository.update(transform = fired(setOf("once", "other")))

        val saved = repository.rules.first().associateBy { it.id }
        assertEquals(0, saved.getValue("once").firedCount) // off before it could count
        assertEquals(1, saved.getValue("other").firedCount)
    }

    @Test
    fun `an edit can take a rule out of the firing set in the same write`() = runTest {
        val repository = AlertRulesRepository(FakePreferencesDataStore())
        repository.save(listOf(once, other))
        repository.setFiringIds(setOf("once", "other"))

        repository.update(leaveFiring = setOf("other")) { current ->
            current.map { if (it.id == "other") it.copy(enabled = false) else it }
        }

        assertEquals(setOf("once"), repository.firingIds())
        assertFalse(repository.rules.first().first { it.id == "other" }.enabled)
    }

    @Test
    fun `an edit that names no rule leaves the firing set alone`() = runTest {
        val repository = AlertRulesRepository(FakePreferencesDataStore())
        repository.save(listOf(once, other))
        repository.setFiringIds(setOf("once"))

        repository.update { current -> current.filterNot { it.id == "other" } }

        assertEquals(setOf("once"), repository.firingIds())
    }

    @Test
    fun `a transition decides from what is on disk and saves its outcome whole`() = runTest {
        val repository = AlertRulesRepository(FakePreferencesDataStore())
        repository.save(listOf(once, other))
        repository.setFiringIds(setOf("other"))

        var seen: Pair<List<AlertRule>, Set<String>>? = null
        val outcome =
            repository.transition { rules, firing ->
                seen = rules to firing
                val spent = rules.first { it.id == "once" }
                AlertOutcome(
                    toNotify = listOf(FiredAlert(spent, FireDecision(fired = true, reason = "cold", value = 35.0))),
                    nowFiring = setOf("other"),
                    rules = rules.map { if (it.id == "once") it.afterFiring() else it },
                )
            }

        assertEquals(listOf(once, other) to setOf("other"), seen)
        assertEquals(setOf("other"), repository.firingIds())
        assertEquals(outcome.rules, repository.rules.first())
        assertFalse(repository.rules.first().first { it.id == "once" }.enabled) // reached its limit
    }

    @Test
    fun `update returns the list as saved`() = runTest {
        val repository = AlertRulesRepository(FakePreferencesDataStore())
        val result = repository.update { it + once }
        assertEquals(listOf(once), result)
        assertEquals(result, repository.rules.first())
    }

    @Test
    fun `a safety alert is new once, and again only after it has cleared`() = runTest {
        val repo = AlertRulesRepository(FakePreferencesDataStore())
        val told = mutableListOf<Set<String>>()

        repo.noteSafetyAlerts(setOf("tornado", "flood")) { told += it }
        repo.noteSafetyAlerts(setOf("flood", "wind")) { told += it }
        repo.noteSafetyAlerts(setOf("wind")) { told += it }
        // Cleared two checks ago and out again: a new warning.
        repo.noteSafetyAlerts(setOf("wind", "tornado")) { told += it }

        assertEquals(listOf(setOf("tornado", "flood"), setOf("wind"), emptySet(), setOf("tornado")), told)
        assertEquals(setOf("wind", "tornado"), repo.notifiedSafetyIds())
    }
}
