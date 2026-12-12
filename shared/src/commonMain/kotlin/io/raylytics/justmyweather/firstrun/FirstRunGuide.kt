package io.raylytics.justmyweather.firstrun

/*
 * Whether the one-time first-run guide shows, decided as pure data so every
 * case is settled on the JVM: what is stored in, one answer out.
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
 * An update records the guide as seen without showing it, so the question is
 * never asked again.
 *
 * That signal only holds for the first moment of a fresh install: within
 * seconds the glance's first fetch writes its caches, and from then on the
 * install looks like an update. So the fresh-install verdict is recorded
 * (pending) the moment it is made, and a pending guide keeps showing on every
 * later launch — a rotation, a dark-mode switch, a relaunch — until it is
 * dismissed, whatever the caches say by then.
 */

/** What to do at launch: whether to show the guide, and what to record now. */
data class FirstRunGuideDecision(
    val show: Boolean,
    /** Record that this install was judged fresh, so the verdict sticks. */
    val markPending: Boolean = false,
    /** Record that the guide is done with: an update never shows it. */
    val markSeen: Boolean = false,
) {
    companion object {
        val NOTHING = FirstRunGuideDecision(show = false)
    }
}

object FirstRunGuide {
    /**
     * @param guideSeen whether the guide has been dismissed (or silently
     *   recorded on an update).
     * @param guidePending whether an earlier launch judged this a fresh
     *   install and showed the guide, which has not been dismissed yet.
     * @param hadEarlierData whether an earlier run of the app left settings
     *   behind — the same signal [io.raylytics.justmyweather.whatsnew.WhatsNew]
     *   uses to tell a fresh install from an update.
     */
    fun decide(
        guideSeen: Boolean,
        guidePending: Boolean,
        hadEarlierData: Boolean,
    ): FirstRunGuideDecision =
        when {
            // Dismissed, or recorded on an update. Never ask again.
            guideSeen -> FirstRunGuideDecision.NOTHING
            // Judged fresh on an earlier launch and not dismissed yet: keep
            // showing it, even though the first fetch's caches now make the
            // install look like an update.
            guidePending -> FirstRunGuideDecision(show = true)
            // An update, not a fresh install: the user is not new. Don't show
            // it, and record it seen so it can never appear later.
            hadEarlierData -> FirstRunGuideDecision(show = false, markSeen = true)
            // A genuine fresh install: show it, and record the verdict now,
            // before the first fetch's caches can overturn it.
            else -> FirstRunGuideDecision(show = true, markPending = true)
        }
}
