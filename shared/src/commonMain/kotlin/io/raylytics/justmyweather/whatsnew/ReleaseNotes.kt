package io.raylytics.justmyweather.whatsnew

import io.raylytics.justmyweather.resources.Res
import io.raylytics.justmyweather.resources.whats_new_0_4_1_modules_body
import io.raylytics.justmyweather.resources.whats_new_0_4_1_modules_title
import io.raylytics.justmyweather.resources.whats_new_0_4_1_units_body
import io.raylytics.justmyweather.resources.whats_new_0_4_1_units_title
import io.raylytics.justmyweather.resources.whats_new_0_4_2_caret_body
import io.raylytics.justmyweather.resources.whats_new_0_4_2_caret_title
import io.raylytics.justmyweather.resources.whats_new_0_4_2_restore_body
import io.raylytics.justmyweather.resources.whats_new_0_4_2_restore_title
import io.raylytics.justmyweather.resources.whats_new_0_5_0_preview_body
import io.raylytics.justmyweather.resources.whats_new_0_5_0_preview_title
import io.raylytics.justmyweather.resources.whats_new_0_5_0_yesterday_body
import io.raylytics.justmyweather.resources.whats_new_0_5_0_yesterday_title
import io.raylytics.justmyweather.resources.whats_new_0_5_1_reading_time_body
import io.raylytics.justmyweather.resources.whats_new_0_5_1_reading_time_title
import io.raylytics.justmyweather.resources.whats_new_0_5_1_updates_body
import io.raylytics.justmyweather.resources.whats_new_0_5_1_updates_title
import io.raylytics.justmyweather.resources.whats_new_0_5_2_tomorrow_body
import io.raylytics.justmyweather.resources.whats_new_0_5_2_tomorrow_title
import io.raylytics.justmyweather.resources.whats_new_0_5_3_profiles_body
import io.raylytics.justmyweather.resources.whats_new_0_5_3_profiles_title
import io.raylytics.justmyweather.resources.whats_new_0_5_3_snooze_body
import io.raylytics.justmyweather.resources.whats_new_0_5_3_snooze_title
import io.raylytics.justmyweather.resources.whats_new_0_5_3_sound_body
import io.raylytics.justmyweather.resources.whats_new_0_5_3_sound_title
import io.raylytics.justmyweather.resources.whats_new_0_5_4_location_body
import io.raylytics.justmyweather.resources.whats_new_0_5_4_location_title
import org.jetbrains.compose.resources.StringResource

/*
 * The notes the "What's new" sheet shows, one entry per release that has
 * something worth a user's attention. Not every release needs one: a
 * release with no entry updates silently (WhatsNew.decide).
 *
 * TO ADD A RELEASE'S NOTES: add the strings to composeResources/values/
 * strings.xml as whats_new_<version>_<topic>_title / _body, then one entry
 * at the TOP of [ReleaseNotes.all]. Keep it to what a user would notice or
 * want to try, two or three highlights at most, in the app's plain voice.
 * Fixes and internals belong in docs/RELEASES.md, not here.
 */

/** Where a highlight's button goes. Kept to screens the glance can open. */
enum class HighlightAction { CUSTOMIZE, }

data class Highlight(
    val title: StringResource,
    val body: StringResource,
    /** A button that takes the user to try it, or null for none. */
    val action: HighlightAction? = null,
)

data class ReleaseNote(val version: AppVersion, val highlights: List<Highlight>)

object ReleaseNotes {
    val all: List<ReleaseNote> =
        listOf(
            // One highlight: the module. The plain city names and the Advanced
            // drop-down are fixes. 0.5.3 stopped at the internal track, so
            // someone coming from 0.5.2 reads its entry below as well.
            ReleaseNote(
                AppVersion(0, 5, 4),
                listOf(
                    Highlight(
                        Res.string.whats_new_0_5_4_location_title,
                        Res.string.whats_new_0_5_4_location_body,
                        HighlightAction.CUSTOMIZE,
                    ),
                ),
            ),
            // Written ahead of the cut (notes for a version past VERSION
            // never show early). Snooze, sounds and profiles are the same on both
            // platforms.
            ReleaseNote(
                AppVersion(0, 5, 3),
                listOf(
                    Highlight(Res.string.whats_new_0_5_3_snooze_title, Res.string.whats_new_0_5_3_snooze_body),
                    Highlight(Res.string.whats_new_0_5_3_sound_title, Res.string.whats_new_0_5_3_sound_body),
                    Highlight(Res.string.whats_new_0_5_3_profiles_title, Res.string.whats_new_0_5_3_profiles_body),
                ),
            ),
            // One highlight: the new module. The rest of 0.5.2 is fixes to
            // Vs. yesterday, which docs/RELEASES.md records.
            ReleaseNote(
                AppVersion(0, 5, 2),
                listOf(
                    Highlight(
                        Res.string.whats_new_0_5_2_tomorrow_title,
                        Res.string.whats_new_0_5_2_tomorrow_body,
                        HighlightAction.CUSTOMIZE,
                    ),
                ),
            ),
            // Both highlights exist on both platforms; the alert sound row and
            // the Gadgetbridge sync are Android-only, so they are not here.
            ReleaseNote(
                AppVersion(0, 5, 1),
                listOf(
                    Highlight(Res.string.whats_new_0_5_1_updates_title, Res.string.whats_new_0_5_1_updates_body),
                    Highlight(
                        Res.string.whats_new_0_5_1_reading_time_title,
                        Res.string.whats_new_0_5_1_reading_time_body,
                    ),
                ),
            ),
            // Two entries, not one: iOS shipped 0.4.2 (App Review asked for
            // the Restore purchases row), Android never did. WhatsNew shows
            // every release newer than the one a user last saw, so an Android
            // user coming from 0.4.1 reads both, and an iPhone already on
            // 0.4.2 is not told about Restore purchases twice.
            ReleaseNote(
                AppVersion(0, 5, 0),
                listOf(
                    Highlight(
                        Res.string.whats_new_0_5_0_preview_title,
                        Res.string.whats_new_0_5_0_preview_body,
                        HighlightAction.CUSTOMIZE,
                    ),
                    Highlight(Res.string.whats_new_0_5_0_yesterday_title, Res.string.whats_new_0_5_0_yesterday_body),
                ),
            ),
            ReleaseNote(
                AppVersion(0, 4, 2),
                listOf(
                    Highlight(Res.string.whats_new_0_4_2_restore_title, Res.string.whats_new_0_4_2_restore_body),
                    Highlight(Res.string.whats_new_0_4_2_caret_title, Res.string.whats_new_0_4_2_caret_body),
                ),
            ),
            ReleaseNote(
                AppVersion(0, 4, 1),
                listOf(
                    Highlight(
                        Res.string.whats_new_0_4_1_modules_title,
                        Res.string.whats_new_0_4_1_modules_body,
                        HighlightAction.CUSTOMIZE,
                    ),
                    Highlight(Res.string.whats_new_0_4_1_units_title, Res.string.whats_new_0_4_1_units_body),
                ),
            ),
        )

    val versions: List<AppVersion> get() = all.map { it.version }

    fun of(versions: List<AppVersion>): List<ReleaseNote> =
        versions.mapNotNull { v -> all.firstOrNull { it.version == v } }
}
