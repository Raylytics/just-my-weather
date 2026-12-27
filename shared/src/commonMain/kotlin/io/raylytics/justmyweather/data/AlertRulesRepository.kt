package io.raylytics.justmyweather.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import io.raylytics.justmyweather.alerts.AlertOutcome
import io.raylytics.justmyweather.alerts.AlertRule
import io.raylytics.justmyweather.alerts.AlertRulesCodec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Persists the user's alert rules (one JSON blob) plus the set of rule ids
 * currently in a fired state. That firing set is the dedup memory: the worker
 * notifies only when a rule *enters* the set, so an ongoing condition (cold all
 * night) pings once, not every poll. Quiet by default — no rules, no set.
 */
class AlertRulesRepository(
    private val dataStore: DataStore<Preferences>,
) {
    val rules: Flow<List<AlertRule>> =
        dataStore.data.map { prefs -> AlertRulesCodec.decode(prefs[RULES]) }

    suspend fun save(rules: List<AlertRule>) {
        dataStore.edit { prefs -> prefs[RULES] = AlertRulesCodec.encode(rules) }
    }

    /**
     * Change the rule list atomically: decode, transform, and encode inside one
     * DataStore edit, so the transform always sees the list as it is on disk at
     * that instant. Both writers go through this — the Alerts screen and the
     * background worker (fire counts, a rule switching itself off) — because a
     * read-then-[save] from either side would let one overwrite the other: the
     * worker's read-to-write window spans a network fetch, long enough for a
     * rule deleted meanwhile to come back. Returns the list as saved.
     *
     * [leaveFiring] names rules this edit takes out of the firing set, in the
     * same write: a rule being snoozed, resumed or switched on or off. The
     * set is the "already told you" memory, and such a rule starts over. Left
     * in, the next check would find it still firing and stay quiet, which is
     * how a snooze once swallowed its own reminder: only a check that
     * happened to run during the snooze took the rule out.
     */
    suspend fun update(
        leaveFiring: Set<String> = emptySet(),
        transform: (List<AlertRule>) -> List<AlertRule>,
    ): List<AlertRule> {
        var result: List<AlertRule> = emptyList()
        dataStore.edit { prefs ->
            result = transform(AlertRulesCodec.decode(prefs[RULES]))
            prefs[RULES] = AlertRulesCodec.encode(result)
            prefs[FIRING]?.let { firing -> if (leaveFiring.isNotEmpty()) prefs[FIRING] = firing - leaveFiring }
        }
        return result
    }

    /**
     * One check's decision, made and saved in a single edit: [decide] gets
     * the rules and the firing set as they are on disk at that instant, and
     * its outcome's firing set and rule list are what is written. The check
     * calls this once its fetch is over. Deciding from a list read before the
     * fetch would miss what the user did in those seconds: a rule snoozed or
     * switched off meanwhile would be notified anyway and put back in the
     * firing set.
     *
     * [decide] runs once, before the write, so the check posts its
     * notifications from inside it (AlertCheck says why).
     */
    suspend fun transition(decide: (rules: List<AlertRule>, firing: Set<String>) -> AlertOutcome): AlertOutcome {
        var outcome = AlertOutcome(emptyList(), emptySet(), emptyList())
        dataStore.edit { prefs ->
            outcome = decide(AlertRulesCodec.decode(prefs[RULES]), prefs[FIRING].orEmpty())
            prefs[FIRING] = outcome.nowFiring
            // Only a firing changes a rule (its count, or switching itself
            // off), so the list is rewritten only then.
            if (outcome.toNotify.isNotEmpty()) prefs[RULES] = AlertRulesCodec.encode(outcome.rules)
        }
        return outcome
    }

    suspend fun firingIds(): Set<String> = dataStore.data.first()[FIRING].orEmpty()

    /**
     * Safety-alert ids already notified, so a warning standing for six hours
     * notifies once rather than at every poll. Same transition idea as
     * [firingIds]; kept separate because official alerts and personal rules
     * come and go independently.
     */
    suspend fun notifiedSafetyIds(): Set<String> = dataStore.data.first()[SAFETY_NOTIFIED].orEmpty()

    /**
     * One check's safety-alert bookkeeping, in a single edit: [active] is
     * what is out now, [tell] gets the ids in it the user has not been told
     * about, and [active] is then what is stored. The same shape as
     * [transition], for the same reason. Read, post and save as three steps
     * let two checks that overlap (the periodic one and the one the app
     * starts with) both find a new warning new and post it twice.
     *
     * [tell] runs once, before the write, so the check posts from inside it.
     * A check stopped between the two then says a warning twice at worst;
     * saved first, a warning could be on record as told and never posted.
     */
    suspend fun noteSafetyAlerts(
        active: Set<String>,
        tell: (fresh: Set<String>) -> Unit,
    ) {
        dataStore.edit { prefs ->
            tell(active - prefs[SAFETY_NOTIFIED].orEmpty())
            prefs[SAFETY_NOTIFIED] = active
        }
    }

    suspend fun setFiringIds(ids: Set<String>) {
        dataStore.edit { prefs -> prefs[FIRING] = ids }
    }

    private companion object {
        val RULES = stringPreferencesKey("alert_rules")
        val FIRING = stringSetPreferencesKey("alert_firing_ids")
        val SAFETY_NOTIFIED = stringSetPreferencesKey("safety_notified_ids")
    }
}
