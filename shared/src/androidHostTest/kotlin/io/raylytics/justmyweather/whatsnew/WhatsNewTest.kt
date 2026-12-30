package io.raylytics.justmyweather.whatsnew

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WhatsNewTest {
    private fun v(text: String) = checkNotNull(AppVersion.parse(text))

    private val notes = listOf(v("0.4.1"), v("0.5.0"), v("0.6.0"), v("0.7.0"))

    @Test
    fun `a version reads from the host's label and orders by number`() {
        assertEquals(AppVersion(0, 4, 1), AppVersion.parse("0.4.1 (build 12)"))
        assertEquals(AppVersion(1, 10, 0), AppVersion.parse("1.10.0-debug"))
        assertNull(AppVersion.parse("dev"))
        assertNull(AppVersion.parse(null))
        assertTrue(v("0.10.0") > v("0.9.9"), "numbers, not text")
    }

    @Test
    fun `a fresh install sees nothing and is recorded at once`() {
        val d = WhatsNew.decide("0.4.1 (build 12)", lastSeen = null, hadEarlierData = false, withNotes = notes)
        assertEquals(emptyList<AppVersion>(), d.show)
        assertTrue(d.recordNow)
    }

    @Test
    fun `an update from 0_4_0, which recorded nothing, sees this release's notes`() {
        val d = WhatsNew.decide("0.4.1 (build 12)", lastSeen = null, hadEarlierData = true, withNotes = notes)
        assertEquals(listOf(v("0.4.1")), d.show)
        assertFalse(d.recordNow, "recorded when the sheet is dismissed, not before")
    }

    @Test
    fun `once seen, the same release shows nothing again`() {
        val d = WhatsNew.decide("0.4.1 (build 13)", lastSeen = "0.4.1", hadEarlierData = true, withNotes = notes)
        assertEquals(emptyList<AppVersion>(), d.show)
        assertFalse(d.recordNow, "already current")
    }

    @Test
    fun `skipped releases all show, newest first`() {
        // Evan, 2026-12-03: someone who jumped several releases sees every
        // note they missed, not only the latest few.
        val d = WhatsNew.decide("0.7.0", lastSeen = "0.4.0", hadEarlierData = true, withNotes = notes)
        assertEquals(listOf(v("0.7.0"), v("0.6.0"), v("0.5.0"), v("0.4.1")), d.show)
    }

    @Test
    fun `the 0_5_1 update from production 0_4_1 shows every release since`() {
        // Production was 0.4.1 when 0.5.1 shipped; 0.4.2 and 0.5.0 never
        // reached Android production, so those users read all three.
        val d = WhatsNew.decide("0.5.1 (build 20)", "0.4.1", hadEarlierData = true, withNotes = ReleaseNotes.versions)
        assertEquals(listOf(v("0.5.1"), v("0.5.0"), v("0.4.2")), d.show)
    }

    @Test
    fun `the 0_5_2 update from production 0_5_1 shows its own note and no older one`() {
        val d = WhatsNew.decide("0.5.2 (build 26)", "0.5.1", hadEarlierData = true, withNotes = ReleaseNotes.versions)
        assertEquals(listOf(v("0.5.2")), d.show)
        // A tester already on an earlier 0.5.2 build has seen this version.
        assertEquals(emptyList<AppVersion>(), WhatsNew.decide("0.5.2", "0.5.2", true, ReleaseNotes.versions).show)
    }

    @Test
    fun `the 0_5_4 update from production 0_5_2 shows 0_5_3's notes too`() {
        // 0.5.3 stopped at the internal track, so production users read both.
        val d = WhatsNew.decide("0.5.4 (build 34)", "0.5.2", hadEarlierData = true, withNotes = ReleaseNotes.versions)
        assertEquals(listOf(v("0.5.4"), v("0.5.3")), d.show)
        // A tester on a 0.5.3 build has seen 0.5.3's.
        assertEquals(listOf(v("0.5.4")), WhatsNew.decide("0.5.4", "0.5.3", true, ReleaseNotes.versions).show)
    }

    @Test
    fun `a release without notes updates quietly and keeps the record current`() {
        val d = WhatsNew.decide("0.4.2", lastSeen = "0.4.1", hadEarlierData = true, withNotes = notes)
        assertEquals(emptyList<AppVersion>(), d.show)
        assertTrue(d.recordNow)
        // Notes written ahead for an unreleased version never show early.
        assertEquals(emptyList<AppVersion>(), WhatsNew.decide("0.4.2", "0.4.2", true, notes).show)
    }

    @Test
    fun `an unreadable version shows and records nothing`() {
        assertEquals(WhatsNewDecision.NOTHING, WhatsNew.decide("dev", null, hadEarlierData = true, withNotes = notes))
    }

    @Test
    fun `every release in the catalog is distinct and says something`() {
        val versions = ReleaseNotes.versions
        assertEquals(versions.toSet().size, versions.size)
        assertTrue(ReleaseNotes.all.all { it.highlights.isNotEmpty() })
        assertTrue(AppVersion(0, 4, 1) in versions)
        assertTrue(AppVersion(0, 4, 2) in versions)
        assertTrue(AppVersion(0, 5, 0) in versions)
        assertTrue(AppVersion(0, 5, 2) in versions)
    }
}
