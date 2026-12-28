package io.raylytics.justmyweather.ads

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AdsRulesTest {
    private val app = "ca-app-pub-1234567890123456~1234567890"
    private val unit = "ca-app-pub-1234567890123456/1234567890"

    @Test
    fun `ads need both ids, and a placeholder or a swapped pair is not one`() {
        assertTrue(AdsRules.configured(app, unit))
        assertFalse(AdsRules.configured("", ""), "a clone without app/admob.properties")
        assertFalse(AdsRules.configured(app, ""))
        assertFalse(AdsRules.configured("", unit))
        assertFalse(AdsRules.configured(unit, app))
        assertFalse(
            AdsRules.configured("ca-app-pub-XXXXXXXXXXXXXXXX~NNNNNNNNNN", "ca-app-pub-XXXXXXXXXXXXXXXX/NNNNNNNNNN"),
        )
    }

    @Test
    fun `a debug build never serves the real banner unit`() {
        assertEquals(AdsRules.SAMPLE_BANNER_UNIT_ID, AdsRules.bannerUnitId(debugBuild = true, configured = unit))
        assertEquals(unit, AdsRules.bannerUnitId(debugBuild = false, configured = unit))
    }
}
