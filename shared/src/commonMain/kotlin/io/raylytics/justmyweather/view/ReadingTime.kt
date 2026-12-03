package io.raylytics.justmyweather.view

/**
 * Which time the line under the reading shows: when the weather service took
 * it, when the app last fetched it, or both.
 *
 * The two answer different questions. "Observed 12:40 PM" says how current
 * the weather itself is, and stations report on their own cadence (many
 * hourly), so it often sits still across several refreshes. "Refreshed
 * 1:05 PM" says the app is working: it moves on every fetch, at the "Update
 * every" interval. Refreshed is the default, because it is the one that
 * answers "is the app keeping up?" at a glance.
 *
 * [key] is the stable persistence token — never rename it. [label] is the
 * chip text on the customize screen.
 */
enum class ReadingTime(val key: String, val label: String) {
    OBSERVED("observed", "Observed"),
    REFRESHED("refreshed", "Refreshed"),
    BOTH("both", "Both"),
    ;

    val showsObserved: Boolean get() = this != REFRESHED
    val showsRefreshed: Boolean get() = this != OBSERVED

    companion object {
        val DEFAULT = REFRESHED

        fun byKey(key: String): ReadingTime? = entries.firstOrNull { it.key == key }
    }
}
