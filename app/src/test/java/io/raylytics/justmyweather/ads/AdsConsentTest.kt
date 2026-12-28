package io.raylytics.justmyweather.ads

import android.app.Activity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

/** Ads run only after the consent platform allows them, and the ads SDK
 * starts exactly once — never before that answer. */
class AdsConsentTest {
    /** Answers the way a CMP gateway does; [settleWith] is what the next update says. */
    private class FakeGateway(
        var can: Boolean = false,
        var options: Boolean = false,
        var stored: Boolean? = null,
        var unreachable: Boolean = false,
    ) : ConsentGateway {
        var settleWith: (() -> Unit)? = null
        var pending: (() -> Unit)? = null

        override fun canRequestAds() = can

        override fun storedAnswerAllowsAds() = stored ?: can

        override fun privacyOptionsRequired() = options

        override fun unreachable() = unreachable

        override fun update(activity: Activity, onDone: () -> Unit) {
            pending = {
                settleWith?.invoke()
                onDone()
            }
        }

        override fun showPrivacyOptions(activity: Activity, onDone: () -> Unit) = onDone()

        var changed: () -> Unit = {}

        override fun setOnChange(listener: () -> Unit) {
            changed = listener
        }
    }

    private val activity: Activity = mock()

    @Test
    fun `a form that closes after the request settled can still start ads`() {
        // First launch, no network: the request settles on the offline
        // timeout with no answer, then the form loads and the user accepts.
        val gateway = FakeGateway(can = false, options = true)
        var starts = 0
        val consent = AdsConsent(gateway) { starts++ }
        consent.gather(activity)
        gateway.pending!!()
        assertFalse(consent.canShowAds.value)
        assertEquals(0, starts)

        gateway.can = true
        gateway.changed()
        assertTrue(consent.canShowAds.value)
        assertEquals(1, starts)

        gateway.changed()
        assertEquals(1, starts, "the SDK starts once per process")
    }

    @Test
    fun `in a consent region nothing starts until the user has chosen`() {
        val gateway = FakeGateway(can = false, options = true)
        var starts = 0
        val consent = AdsConsent(gateway) { starts++ }
        consent.gather(activity)
        assertFalse(consent.canShowAds.value, "no banner while the form is open")
        assertEquals(0, starts, "and the ads SDK is not started")
        // The user chooses in the consent form.
        gateway.settleWith = { gateway.can = true }
        gateway.pending!!()
        assertTrue(consent.canShowAds.value)
        assertTrue(consent.privacyOptionsRequired.value, "Privacy choices is offered")
        assertEquals(1, starts)
    }

    @Test
    fun `a returning user's stored choice shows the slot, but the SDK waits for this launch's answer`() {
        val gateway = FakeGateway(can = true)
        var starts = 0
        val consent = AdsConsent(gateway) { starts++ }
        consent.gather(activity)
        // The platform's last answer (persisted) is read before the network
        // replies, so the slot is there; the SDK is not started on it.
        assertTrue(consent.canShowAds.value)
        assertEquals(0, starts, "no SDK before the platform has answered on this launch")
        gateway.pending!!()
        assertEquals(1, starts)
        consent.gather(activity)
        gateway.pending!!()
        assertEquals(1, starts, "never started twice")
        assertFalse(consent.privacyOptionsRequired.value)
    }

    @Test
    fun `a stored yes that the platform withdraws on this launch never starts the SDK`() {
        val gateway = FakeGateway(can = true)
        var starts = 0
        val consent = AdsConsent(gateway) { starts++ }
        consent.gather(activity)
        gateway.settleWith = { gateway.can = false } // consent expired; the form is owed
        gateway.pending!!()
        assertFalse(consent.canShowAds.value)
        assertEquals(0, starts)
    }

    @Test
    fun `the slot follows the stored answer before the platform has answered, the SDK does not`() {
        // The platform before it answers: no answer this launch, a stored yes on file.
        val gateway = FakeGateway(can = false, stored = true)
        var starts = 0
        val consent = AdsConsent(gateway) { starts++ }
        consent.gather(activity)
        assertTrue(consent.canShowAds.value, "slot reserved from the stored answer")
        assertEquals(0, starts)
        gateway.pending!!() // the offline timeout: still no answer
        assertTrue(consent.canShowAds.value, "the slot does not collapse on a timeout settle")
        assertEquals(0, starts, "a timeout settle starts nothing")
        gateway.can = true
        gateway.changed() // the answer comes late and allows ads
        assertTrue(consent.canShowAds.value)
        assertEquals(1, starts)
    }

    @Test
    fun `a gateway that throws means no ads, not a crash`() {
        val broken =
            object : ConsentGateway {
                override fun canRequestAds(): Boolean = error("broken")

                override fun privacyOptionsRequired(): Boolean = error("broken")

                override fun update(activity: Activity, onDone: () -> Unit) = onDone()

                override fun showPrivacyOptions(activity: Activity, onDone: () -> Unit) = onDone()
            }
        var starts = 0
        val consent = AdsConsent(broken) { starts++ }
        consent.gather(activity)
        assertFalse(consent.canShowAds.value)
        assertEquals(0, starts)
    }

    @Test
    fun `what waits on consent runs once it has settled, not before`() {
        val gateway = FakeGateway(can = false, options = true)
        var prompted = 0
        AdsConsent(gateway) {}.gather(activity) { prompted++ }
        assertEquals(0, prompted, "the consent form is still open")
        gateway.pending!!()
        assertEquals(1, prompted)
    }

    @Test
    fun `a recreated activity does not ask Google again, but its follow-up still runs`() {
        val gateway = FakeGateway(can = true)
        var updates = 0
        val counting =
            object : ConsentGateway by gateway {
                override fun update(activity: Activity, onDone: () -> Unit) {
                    updates++
                    onDone()
                }
            }
        val consent = AdsConsent(counting) {}
        var then = 0
        consent.gather(activity) { then++ }
        consent.gather(activity) { then++ } // a rotation
        assertEquals(1, updates)
        assertEquals(2, then)
    }

    @Test
    fun `a rotation mid-request waits for consent, asked again on the new activity`() {
        val gateway = FakeGateway(can = false, options = true)
        var asks = 0
        val counting =
            object : ConsentGateway by gateway {
                override fun update(activity: Activity, onDone: () -> Unit) {
                    asks++
                    gateway.update(activity, onDone)
                }
            }
        val consent = AdsConsent(counting) {}
        val first: Activity = mock()
        val second: Activity = mock()
        var thens = 0
        consent.gather(first) { thens++ }
        val firstAnswer = gateway.pending!!
        // Rotated with the form up: Android destroys the first activity
        // before the second asks, and the first's callback may never come.
        whenever(first.isDestroyed).thenReturn(true)
        consent.gather(second) { thens++ }
        assertEquals(2, asks, "asked again where a form can show")
        assertEquals(0, thens, "nothing runs before consent has settled")
        // The user chooses on the live activity; both follow-ups now run.
        gateway.settleWith = { gateway.can = true }
        gateway.pending!!()
        assertEquals(2, thens)
        assertTrue(consent.canShowAds.value)
        // A late answer from the first request changes nothing.
        firstAnswer()
        assertEquals(2, thens)
    }

    @Test
    fun `a second gather from the same live activity waits rather than asking again`() {
        val gateway = FakeGateway(can = false, options = true)
        var asks = 0
        val counting =
            object : ConsentGateway by gateway {
                override fun update(activity: Activity, onDone: () -> Unit) {
                    asks++
                    gateway.update(activity, onDone)
                }
            }
        val consent = AdsConsent(counting) {}
        var thens = 0
        consent.gather(activity) { thens++ }
        consent.gather(activity) { thens++ }
        assertEquals(1, asks)
        gateway.pending!!()
        assertEquals(2, thens)
    }

    @Test
    fun `a form torn down with its activity is not a choice - the next activity asks again`() {
        val gateway = FakeGateway(can = false, options = true)
        var asks = 0
        val counting =
            object : ConsentGateway by gateway {
                override fun update(activity: Activity, onDone: () -> Unit) {
                    asks++
                    gateway.update(activity, onDone)
                }
            }
        val consent = AdsConsent(counting) {}
        val first: Activity = mock()
        val second: Activity = mock()
        var thens = 0
        consent.gather(first) { thens++ }
        // Rotated with the form up: the SDK reports an error while tearing
        // the first activity down, before the second exists.
        whenever(first.isDestroyed).thenReturn(true)
        gateway.pending!!()
        assertEquals(0, thens, "no choice was made, so nothing waiting runs")
        consent.gather(second) { thens++ }
        assertEquals(2, asks, "the recreated activity shows the form again")
        gateway.settleWith = { gateway.can = true }
        gateway.pending!!()
        assertEquals(2, thens)
        assertTrue(consent.canShowAds.value)
    }

    @Test
    fun `a launch with no answer asks again when the app comes back, until one comes`() {
        val gateway = FakeGateway(can = false, unreachable = true)
        var starts = 0
        val consent = AdsConsent(gateway) { starts++ }
        var thens = 0
        consent.gather(activity) { thens++ }
        val first = gateway.pending!!
        consent.retryIfUnreachable(activity)
        assertSame(first, gateway.pending, "one request at a time")
        first()
        assertTrue(consent.consentUnreachable.value, "Settings says why there is no ad")
        assertEquals(1, thens, "the launch goes on")

        consent.retryIfUnreachable(activity)
        gateway.settleWith = {
            gateway.can = true
            gateway.unreachable = false
        }
        gateway.pending!!()
        assertFalse(consent.consentUnreachable.value)
        assertTrue(consent.canShowAds.value)
        assertEquals(1, starts)
        assertEquals(1, thens, "the launch's follow-up does not run twice")

        val answered = gateway.pending
        consent.retryIfUnreachable(activity)
        assertSame(answered, gateway.pending, "answered: nothing left to ask")
    }

    @Test
    fun `coming to the front before the launch has asked makes no request`() {
        // An owner of Remove Ads never gathers, so there is nothing to retry.
        val gateway = FakeGateway(unreachable = true)
        AdsConsent(gateway) {}.retryIfUnreachable(activity)
        assertNull(gateway.pending)
    }
}
