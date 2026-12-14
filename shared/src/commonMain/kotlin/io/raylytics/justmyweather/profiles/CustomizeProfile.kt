package io.raylytics.justmyweather.profiles

import io.raylytics.justmyweather.view.ThemeConfig
import io.raylytics.justmyweather.view.ViewConfig

/**
 * A saved Customize setup: a name, the glance's layout ([ViewConfig]: the
 * modules, their order and sizes, and the Glance options stored with them)
 * and its look ([ThemeConfig]).
 *
 * A profile is a copy, never a pointer. The setup showing now stays in its
 * own keys (view_config, theme_config), which everything else reads as
 * before; using a profile copies its two configs into those keys, and
 * "Save current as" copies them out. So nothing that draws the glance knows
 * profiles exist, and a user who never opens Profiles sees no change at all.
 */
data class CustomizeProfile(
    /** Stable, never shown: rename and delete find a profile by it. */
    val id: String,
    val name: String,
    val view: ViewConfig,
    val theme: ThemeConfig,
) {
    /** Whether this profile holds exactly [view] and [theme]. */
    fun holds(
        view: ViewConfig,
        theme: ThemeConfig,
    ): Boolean = this.view == view && this.theme == theme
}

/** What "Save current as" did. */
enum class SaveResult {
    /** A new profile. */
    SAVED,

    /** A profile already had that name, and now holds the current setup. */
    REPLACED,

    /** Already [CustomizeProfiles.MAX] profiles: nothing was saved. */
    FULL,

    /** The name was empty once trimmed: nothing was saved. */
    BLANK_NAME,
}

/** What renaming did. */
enum class RenameResult { RENAMED, BLANK_NAME, TAKEN, NOT_FOUND }

/**
 * The rules for the profile list, pure so they test without a store. The
 * repository applies them inside one DataStore edit.
 */
object CustomizeProfiles {
    /** Enough for "home / travel / winter" and then some; keeps the stored
     * value small, since each profile holds a whole layout. */
    const val MAX = 10

    /** Names are labels on a row, not documents. */
    const val MAX_NAME_LENGTH = 40

    fun cleanName(raw: String): String = raw.trim().take(MAX_NAME_LENGTH).trim()

    /** The profile called [name], ignoring case and surrounding spaces. */
    fun named(
        profiles: List<CustomizeProfile>,
        name: String,
    ): CustomizeProfile? {
        val clean = cleanName(name)
        return profiles.firstOrNull { it.name.equals(clean, ignoreCase = true) }
    }

    /** The profiles that hold the setup showing now: none when it is saved
     * nowhere, and more than one when the same setup was saved under two
     * names (as it is right after "Save current as" a second name). */
    fun showing(
        profiles: List<CustomizeProfile>,
        view: ViewConfig,
        theme: ThemeConfig,
    ): List<CustomizeProfile> = profiles.filter { it.holds(view, theme) }

    /**
     * Save [view] and [theme] as [name]. A name already in use is replaced in
     * place (same id, same spot in the list), which is how a profile is
     * brought up to date; the dialog says so before the user confirms.
     */
    fun saveAs(
        profiles: List<CustomizeProfile>,
        name: String,
        view: ViewConfig,
        theme: ThemeConfig,
        newId: () -> String,
    ): Pair<List<CustomizeProfile>, SaveResult> {
        val clean = cleanName(name)
        if (clean.isEmpty()) return profiles to SaveResult.BLANK_NAME
        val existing = named(profiles, clean)
        if (existing != null) {
            val replaced =
                profiles.map {
                    if (it.id == existing.id) it.copy(name = clean, view = view, theme = theme) else it
                }
            return replaced to SaveResult.REPLACED
        }
        if (profiles.size >= MAX) return profiles to SaveResult.FULL
        return profiles + CustomizeProfile(newId(), clean, view, theme) to SaveResult.SAVED
    }

    /** Rename profile [id]. A name another profile has is refused, so two
     * rows can never read the same. */
    fun rename(
        profiles: List<CustomizeProfile>,
        id: String,
        name: String,
    ): Pair<List<CustomizeProfile>, RenameResult> {
        val clean = cleanName(name)
        if (profiles.none { it.id == id }) return profiles to RenameResult.NOT_FOUND
        if (clean.isEmpty()) return profiles to RenameResult.BLANK_NAME
        val holder = named(profiles, clean)
        if (holder != null && holder.id != id) return profiles to RenameResult.TAKEN
        return profiles.map { if (it.id == id) it.copy(name = clean) else it } to RenameResult.RENAMED
    }
}
