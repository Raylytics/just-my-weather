package io.raylytics.justmyweather.firstrun

/*
 * Whether the one-time first-run guide shows, decided as pure data so every
 * case is settled on the JVM: two facts in, one answer out.
 *
 * The guide (just-my-weather-n61) points a brand-new user at Customize — the
 * whole point of the app — then gets out of the way. It is the fresh-install
 * sibling of the "What's new" sheet (whatsnew/WhatsNew): that one is for
 * updates and never shows on a fresh install; this one is for fresh installs
 * and never shows on an update.
 *
 * Telling the two apart is the same problem the sheet already solved, so the
 * same signal settles it: a phone that an earlier run of the app left
 * settings on (hadEarlierData) is an update, and an upgrading user is not
 * "new" — showing them a welcome would be wrong, and would land on top of the
 * "What's new" sheet. So the guide shows only when nothing was left behind.
 * An upgrade records the guide as seen without showing it, so the question is
 * never asked again.
 */

/** What to do at launch: whether to show the guide, and whether to record it
 * as seen right away. Recording waits for the dismissal when it is shown. */
data class FirstRunGuideDecision(val show: Boolean, val recordNow: Boolean) {
    companion object {
        val NOTHING = FirstRunGuideDecision(show = false, recordNow = false)
    }
}

object FirstRunGuide {
    /**
     * @param guideSeen whether the guide has already been shown and dismissed
     *   (or silently recorded on an upgrade).
     * @param hadEarlierData whether an earlier run of the app left settings
     *   behind — the same signal [io.raylytics.justmyweather.whatsnew.WhatsNew]
     *   uses to tell a fresh install from an update.
     */
    fun decide(guideSeen: Boolean, hadEarlierData: Boolean): FirstRunGuideDecision =
        when {
            // Already settled: shown and dismissed, or recorded on an earlier
            // upgrade launch. Never ask again.
            guideSeen -> FirstRunGuideDecision.NOTHING
            // An update, not a fresh install: the user is not new. Don't show
            // it, but record it seen so a fresh install this phone never had
            // can't make it appear later.
            hadEarlierData -> FirstRunGuideDecision(show = false, recordNow = true)
            // A genuine fresh install that hasn't seen it: show it, and wait
            // for the dismissal to record it (so an immediate relaunch that
            // has not been dismissed still shows it).
            else -> FirstRunGuideDecision(show = true, recordNow = false)
        }
}
