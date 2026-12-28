package io.raylytics.justmyweather.ads

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** InMobiConsentGateway's decisions with the CMP's answers handed in as
 * plain values: no InMobi CMP, no Appodeal, no device. Mirrors the iOS
 * AdsRulesTests case for case. */
class AdsRulesTest {
    @Test
    fun `an id is taken as is and trimmed`() {
        assertEquals("abc123", AdsRules.id("abc123"))
        assertEquals("p-abc", AdsRules.id("  p-abc  \n"))
    }

    @Test
    fun `a missing file or a placeholder is no id`() {
        assertEquals("", AdsRules.id(null))
        assertEquals("", AdsRules.id(""))
        assertEquals("", AdsRules.id("   "))
        assertEquals("", AdsRules.id("REPLACE_WITH_APPODEAL_APP_KEY"), "the committed example")
    }

    @Test
    fun `configured needs both ids and a p-code shape`() {
        assertTrue(AdsRules.configured("k", "p-abc"))
        assertFalse(AdsRules.configured("", "p-abc"))
        assertFalse(AdsRules.configured("k", ""))
        assertFalse(AdsRules.configured("k", "abc"), "an InMobi p-code starts with p-")
    }

    @Test
    fun `unconfigured never requests ads`() {
        assertFalse(AdsRules.canRequestAds(false, true, 0, false, "tc", "1"))
    }

    @Test
    fun `a stored yes counts only once the CMP has answered on this launch`() {
        assertFalse(AdsRules.canRequestAds(true, false, 0, false, null, null), "offline-timeout settle, CMP not loaded")
        assertFalse(AdsRules.canRequestAds(true, false, 1, null, "CP...", "1111"))
        assertTrue(AdsRules.canRequestAds(true, true, 0, null, null, null), "loaded, or errored with a stored answer")
    }

    @Test
    fun `before the CMP has said which regime applies there are no ads`() {
        assertFalse(AdsRules.canRequestAds(true, true, null, null, null, null))
    }

    @Test
    fun `outside the TCF ads may run`() {
        assertTrue(AdsRules.canRequestAds(true, true, 0, null, null, null), "stored answer")
        assertTrue(AdsRules.canRequestAds(true, true, null, false, null, null), "live answer when nothing is stored")
    }

    @Test
    fun `the stored answer wins over the live ping`() {
        assertFalse(AdsRules.canRequestAds(true, true, 1, false, "", ""), "stored says GDPR applies, no consent yet")
        assertTrue(AdsRules.canRequestAds(true, true, 0, true, "", ""), "stored says outside the TCF")
    }

    @Test
    fun `under the TCF purpose 1 consent is the floor`() {
        assertTrue(AdsRules.canRequestAds(true, true, 1, null, "CP...", "1011"))
        assertFalse(AdsRules.canRequestAds(true, true, 1, null, "CP...", "0111"), "purpose 1 refused")
        assertFalse(AdsRules.canRequestAds(true, true, 1, null, "", "1"), "no TC string yet")
        assertFalse(AdsRules.canRequestAds(true, true, 1, null, "CP...", null), "purposes never written")
    }

    @Test
    fun `under the TCF the form comes until a TC string is stored`() {
        assertTrue(AdsRules.formExpected(true, false, null, false))
        assertTrue(AdsRules.formExpected(true, false, "", true), "the US flag does not stand in for a TC string")
        assertFalse(AdsRules.formExpected(true, false, "CP...", false))
    }

    @Test
    fun `in a US state the notice comes until it has been shown`() {
        assertTrue(AdsRules.formExpected(false, true, null, false))
        assertTrue(AdsRules.formExpected(null, true, null, false))
        assertFalse(AdsRules.formExpected(false, true, null, true))
    }

    @Test
    fun `elsewhere no form is coming`() {
        assertFalse(AdsRules.formExpected(false, false, null, false))
        assertFalse(AdsRules.formExpected(null, false, null, false))
    }

    @Test
    fun `privacy choices are owed wherever a form applies`() {
        assertTrue(AdsRules.privacyOptionsRequired(true, true, false))
        assertTrue(AdsRules.privacyOptionsRequired(true, false, true))
        assertFalse(AdsRules.privacyOptionsRequired(true, false, false))
        assertFalse(AdsRules.privacyOptionsRequired(true, null, false))
        assertFalse(AdsRules.privacyOptionsRequired(false, true, true), "unconfigured owes nothing")
    }

    @Test
    fun `a hidden status closes a form that was up`() {
        assertEquals(AdsRules.HiddenStatus.FORM_CLOSED, AdsRules.hiddenStatus(true, false, true, true, false))
    }

    @Test
    fun `a hidden status answers where nothing was coming or none is shown`() {
        assertEquals(
            AdsRules.HiddenStatus.ANSWER,
            AdsRules.hiddenStatus(false, false, true, false, true),
            "relaunch: no need to show the notice",
        )
        assertEquals(
            AdsRules.HiddenStatus.ANSWER,
            AdsRules.hiddenStatus(false, true, true, true, false),
            "a privacy-options request the CMP declined to open",
        )
        assertEquals(
            AdsRules.HiddenStatus.ANSWER,
            AdsRules.hiddenStatus(false, false, true, true, true),
            "form expected, but the CMP says it shows no regulation (a suppressed notice)",
        )
    }

    @Test
    fun `a hidden status is never an answer before the load or ahead of an expected form`() {
        assertEquals(
            AdsRules.HiddenStatus.WAIT,
            AdsRules.hiddenStatus(false, false, false, false, true),
            "before the CMP has loaded nothing is known, whatever the status says",
        )
        assertEquals(
            AdsRules.HiddenStatus.WAIT,
            AdsRules.hiddenStatus(false, false, true, true, false),
            "first US launch: a status naming the regulation may come just before the notice",
        )
    }

    @Test
    fun `an error under an open form or about its logo is not an answer`() {
        assertFalse(AdsRules.errorIsAnswer(formVisible = true, logoOnly = true), "seen in the EEA")
        assertFalse(AdsRules.errorIsAnswer(formVisible = true, logoOnly = false), "its closing is the answer")
        assertFalse(AdsRules.errorIsAnswer(formVisible = false, logoOnly = true), "the form still comes")
        assertTrue(AdsRules.errorIsAnswer(formVisible = false, logoOnly = false), "no form will come")
    }
}
