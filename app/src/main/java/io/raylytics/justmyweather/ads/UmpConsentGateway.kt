package io.raylytics.justmyweather.ads

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.android.ump.ConsentDebugSettings
import com.google.android.ump.ConsentDebugSettings.DebugGeography
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentInformation.ConsentStatus
import com.google.android.ump.ConsentInformation.PrivacyOptionsRequirementStatus
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform

/**
 * [ConsentGateway] over Google's User Messaging Platform (UMP). Whether
 * consent is needed is Google's call, made on its servers for each request.
 * The form is the one published for this app in the AdMob console (Privacy
 * & messaging); where consent is required and no form is published, there
 * is no answer and there are no ads.
 *
 * Someone who refuses is still an answer: Google then serves a limited ad,
 * without the advertising id, so [canRequestAds] is true.
 *
 * [debugGeography] is for walking the paths on an emulator: see
 * [debugSettings]. Null outside a debug build.
 */
class UmpConsentGateway(
    context: Context,
    private val debugGeography: ((Activity) -> String?)?,
) : ConsentGateway {
    private val info: ConsentInformation = UserMessagingPlatform.getConsentInformation(context.applicationContext)
    private val main = Handler(Looper.getMainLooper())
    private var onChange: () -> Unit = {}

    /** Google answered on this launch: the request succeeded and its form,
     * if one was due, has closed. Until then what UMP has stored is an
     * earlier launch's answer and may be stale (consent expired, the user
     * moved), so it may reserve the banner's slot but never start the SDK. */
    private var answered = false

    /** A request settled without an answer, and none has come since. */
    private var unreachable = false

    override fun canRequestAds(): Boolean = answered && info.canRequestAds()

    /** Not on a launch that could not reach Google: no ad will load, and
     * the slot would stay an empty strip. */
    override fun storedAnswerAllowsAds(): Boolean = !unreachable && info.canRequestAds()

    override fun privacyOptionsRequired(): Boolean =
        info.privacyOptionsRequirementStatus == PrivacyOptionsRequirementStatus.REQUIRED

    override fun unreachable(): Boolean = unreachable

    override fun setOnChange(listener: () -> Unit) {
        onChange = listener
    }

    override fun update(activity: Activity, onDone: () -> Unit) {
        Request(activity, onDone).start()
    }

    override fun showPrivacyOptions(activity: Activity, onDone: () -> Unit) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { error ->
            error?.let { Log.w(ADS_LOG, "privacy options: ${it.errorCode} ${it.message}") }
            Log.i(ADS_LOG, "privacy options: closed. ${summary()}")
            onDone()
        }
    }

    /** One consent request, with its form. Settles once ([onDone]); an
     * answer that comes after that still counts, through [onChange]. */
    private inner class Request(
        private val activity: Activity,
        private val onDone: () -> Unit,
    ) {
        private var settled = false
        private val requestTimeout = Runnable { giveUp("no answer after $REQUEST_TIMEOUT_MS ms") }
        private val formTimeout = Runnable { formOverdue() }

        fun start() {
            Log.i(ADS_LOG, "consent: asking")
            // With no network Google cannot answer, and what waits on this
            // (the location prompt) must not wait forever.
            main.postDelayed(requestTimeout, REQUEST_TIMEOUT_MS)
            if (debugOutOfReach(activity)) {
                main.post { finish(answeredNow = false) }
                return
            }
            val parameters = ConsentRequestParameters.Builder()
            debugSettings(activity)?.let(parameters::setConsentDebugSettings)
            info.requestConsentInfoUpdate(
                activity,
                parameters.build(),
                { updated() },
                { error ->
                    Log.w(ADS_LOG, "consent: request failed: ${error.errorCode} ${error.message}")
                    finish(answeredNow = false)
                },
            )
        }

        /** Google has said what applies here. A form that is due shows now. */
        private fun updated() {
            Log.i(ADS_LOG, "consent: updated. ${summary()}")
            main.removeCallbacks(requestTimeout)
            if (formDue()) {
                // Late, and something else has the screen (the location
                // prompt, another app): no form under it. The next return to
                // the app asks again.
                if (settled && !activity.hasWindowFocus()) return finish(answeredNow = false)
                main.postDelayed(formTimeout, FORM_TIMEOUT_MS)
            }
            UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { error ->
                error?.let { Log.w(ADS_LOG, "consent: form failed: ${it.errorCode} ${it.message}") }
                Log.i(ADS_LOG, "consent: form step done. ${summary()}")
                // Still due means no choice was made, with an error or without:
                // UMP reports none for a form that a second rotation closed.
                finish(answeredNow = !formDue())
            }
        }

        /** The user reads a form for as long as they like, so a minute is
         * only the limit for one that never appeared. A form takes the
         * window focus from the activity; while it has it, look again. */
        private fun formOverdue() {
            if (activity.hasWindowFocus() || activity.isDestroyed) {
                giveUp("the form has not shown after $FORM_TIMEOUT_MS ms")
            } else {
                main.postDelayed(formTimeout, FORM_TIMEOUT_MS)
            }
        }

        private fun giveUp(why: String) {
            Log.w(ADS_LOG, "consent: $why; going on without an answer")
            finish(answeredNow = false)
        }

        private fun finish(answeredNow: Boolean) {
            main.removeCallbacks(requestTimeout)
            main.removeCallbacks(formTimeout)
            // An older request's failure does not undo a newer one's answer.
            if (answeredNow) answered = true
            unreachable = !answered
            if (settled) return onChange()
            settled = true
            onDone()
        }
    }

    private fun formDue(): Boolean = info.consentStatus == ConsentStatus.REQUIRED

    private fun summary(): String =
        "status=${info.consentStatus} canRequestAds=${info.canRequestAds()} " +
            "privacyOptions=${info.privacyOptionsRequirementStatus}"

    /**
     * Walks a region's path without a VPN, in a debug build only:
     * `adb shell am start -n io.raylytics.justmyweather/.MainActivity
     * --es consentGeography eea` (or `us`, a US state with a privacy law, or
     * `other`). `unreachable` fails every request of the launch without
     * sending it, and `unreachable-eea` (or -us, -other) only the first: the
     * path a phone takes when its network comes back.
     */
    private fun debugSettings(activity: Activity): ConsentDebugSettings? {
        val geography =
            when (debugGeography?.invoke(activity)?.removePrefix("$OUT_OF_REACH-")) {
                "eea" -> DebugGeography.DEBUG_GEOGRAPHY_EEA
                "us" -> DebugGeography.DEBUG_GEOGRAPHY_REGULATED_US_STATE
                "other" -> DebugGeography.DEBUG_GEOGRAPHY_OTHER
                else -> return null
            }
        // Forced testing: this device counts as a test device without its
        // hashed id being registered.
        return ConsentDebugSettings
            .Builder(activity)
            .setDebugGeography(geography)
            .setForceTesting(true)
            .build()
    }

    private var debugFailedOnce = false

    private fun debugOutOfReach(activity: Activity): Boolean {
        val name = debugGeography?.invoke(activity) ?: return false
        if (!name.startsWith(OUT_OF_REACH) || (name != OUT_OF_REACH && debugFailedOnce)) return false
        debugFailedOnce = true
        Log.i(ADS_LOG, "consent: debug: out of reach")
        return true
    }

    private companion object {
        const val REQUEST_TIMEOUT_MS = 15_000L
        const val FORM_TIMEOUT_MS = 60_000L
        const val OUT_OF_REACH = "unreachable"
    }
}
