package io.raylytics.justmyweather.firstrun

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class FirstRunGuideTest {
    @Test
    fun `a fresh install that has not seen it shows it, recording on dismissal`() {
        assertEquals(
            FirstRunGuideDecision(show = true, recordNow = false),
            FirstRunGuide.decide(guideSeen = false, hadEarlierData = false),
        )
    }

    @Test
    fun `an update does not show it, but records it seen so it never appears`() {
        assertEquals(
            FirstRunGuideDecision(show = false, recordNow = true),
            FirstRunGuide.decide(guideSeen = false, hadEarlierData = true),
        )
    }

    @Test
    fun `once seen it never shows again, on a fresh install or an update`() {
        assertEquals(FirstRunGuideDecision.NOTHING, FirstRunGuide.decide(guideSeen = true, hadEarlierData = false))
        assertEquals(FirstRunGuideDecision.NOTHING, FirstRunGuide.decide(guideSeen = true, hadEarlierData = true))
    }
}
