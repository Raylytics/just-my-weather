package io.raylytics.justmyweather.data

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey

/**
 * Telling a fresh install from an update, by whether an earlier run of the
 * app left settings behind. Shared by [WhatsNewRepository] (an update shows
 * the "What's new" sheet) and [FirstRunGuideRepository] (a fresh install
 * shows the first-run guide), so the two always agree on what "fresh" means:
 * if they disagreed, a phone could see both or neither.
 */
internal object EarlierAppData {
    /**
     * Keys only an earlier run of the app can have written by the time a
     * launch first reads the file: things the user set, and caches that need
     * a location and a network round trip. Left out on purpose are the ones a
     * fresh install writes in its first second (the region's clues, the last
     * location, the ads entitlement), which would make every new user look
     * like an upgrading one.
     */
    private val KEYS =
        listOf(
            "view_config",
            "theme_config",
            "alert_rules",
            "alert_settings",
            "saved_places",
            "last_snapshot",
            "point_cache",
        ).map(::stringPreferencesKey)

    /** Whether any earlier-app key is present — i.e. this launch is an update. */
    fun present(prefs: Preferences): Boolean = KEYS.any { prefs.contains(it) }
}
