package io.raylytics.justmyweather.firstrun

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class FirstRunGuideTest {
    @Test
    fun `a fresh install shows it and records the verdict at once`() {
        assertEquals(
            FirstRunGuideDecision(show = true, markPending = true),
            FirstRunGuide.decide(guideSeen = false, guidePending = false, hadEarlierData = false),
        )
    }

    @Test
    fun `a pending guide keeps showing even once the install looks like an update`() {
        // The first fetch's caches make hadEarlierData true within seconds of
        // a fresh install; the recorded verdict must win.
        assertEquals(
            FirstRunGuideDecision(show = true),
            FirstRunGuide.decide(guideSeen = false, guidePending = true, hadEarlierData = true),
        )
        assertEquals(
            FirstRunGuideDecision(show = true),
            FirstRunGuide.decide(guideSeen = false, guidePending = true, hadEarlierData = false),
        )
    }

    @Test
    fun `an update does not show it, but records it seen so it never appears`() {
        assertEquals(
            FirstRunGuideDecision(show = false, markSeen = true),
            FirstRunGuide.decide(guideSeen = false, guidePending = false, hadEarlierData = true),
        )
    }

    @Test
    fun `once seen it never shows again, whatever else is stored`() {
        for (pending in listOf(false, true)) {
            for (earlier in listOf(false, true)) {
                assertEquals(
                    FirstRunGuideDecision.NOTHING,
                    FirstRunGuide.decide(guideSeen = true, guidePending = pending, hadEarlierData = earlier),
                )
            }
        }
    }
}
