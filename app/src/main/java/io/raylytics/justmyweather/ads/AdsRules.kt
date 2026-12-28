package io.raylytics.justmyweather.ads

/**
 * The decisions [InMobiConsentGateway] and the app make from plain values:
 * which ids count, whether the consent platform's stored answer allows ads,
 * whether its form is still to come, and whether a "Privacy choices" entry
 * is owed. Nothing here touches the InMobi CMP or Appodeal, so
 * AdsRulesTest runs them on the JVM; the gateway reads the SDK and the
 * SharedPreferences and hands the values in. The iOS twin is
 * iosApp/JustMyWeather/Platform/AdsRules.swift; keep the two in step.
 */
object AdsRules {
    /** An id from BuildConfig (filled in from app/ads.properties), or empty:
     * the committed example carries placeholders, and a placeholder is not
     * an id. */
    fun id(value: String?): String {
        val s = value.orEmpty().trim()
        return if (s.isEmpty() || s.startsWith("REPLACE_WITH")) "" else s
    }

    /** Both ids present, and the p-code shaped like one (the release gate,
     * scripts/android/common.sh require_ads_configured, checks the same). */
    fun configured(
        appKey: String,
        pcode: String,
    ): Boolean = appKey.isNotEmpty() && pcode.startsWith("p-")

    /**
     * What the CMP last said, persisted by it across launches in the IAB keys
     * (so a stored choice holds offline, or while the CMP is failing to load
     * this time): under the TCF (GDPR applies) a TC string with purpose 1
     * (store and/or access information on a device) consented is the floor
     * every ad request needs; outside the TCF ads may run, with the US
     * opt-out riding on the GPP string the networks read; before the CMP has
     * said which applies, no ads.
     *
     * [storedGdprApplies] is `IABTCF_gdprApplies` (1 or 0), or null when the
     * CMP has not written it; [pingGdprApplies] is then the CMP's live answer
     * from its last load, itself null before the CMP has loaded.
     *
     * [answeredThisLaunch]: the CMP has loaded (or failed) on this launch.
     * Before that the stored keys are an earlier launch's answer and may be
     * stale (consent expired, a new vendor list, the user moved), and the
     * runbook forbids starting Appodeal before the CMP resolves — so no ads,
     * even when a request settled early on the offline timeout (roborev
     * 6989). After an error the stored answer stands: the CMP cannot say
     * otherwise this launch.
     */
    fun canRequestAds(
        configured: Boolean,
        answeredThisLaunch: Boolean,
        storedGdprApplies: Int?,
        pingGdprApplies: Boolean?,
        tcString: String?,
        purposeConsents: String?,
    ): Boolean {
        if (!configured || !answeredThisLaunch) return false
        val gdprApplies = storedGdprApplies?.let { it == 1 } ?: pingGdprApplies ?: return false
        if (!gdprApplies) return true
        return !tcString.isNullOrEmpty() && purposeConsents.orEmpty().startsWith("1")
    }

    /**
     * Once the CMP has loaded, whether a form is still coming: under the TCF,
     * no TC string yet means the form; under US state law, a notice not yet
     * shown means the notice ([usNoticeShown] is the CMP's `MSPAShown`, the
     * twin of iOS's `INMOBI_MSPA_Shown`; not the GPP string, which the
     * Android CMP writes at load, before the notice is up); elsewhere, or
     * with a choice on file, nothing.
     */
    fun formExpected(
        gdprApplies: Boolean?,
        usRegulationApplies: Boolean,
        tcString: String?,
        usNoticeShown: Boolean,
    ): Boolean =
        when {
            gdprApplies == true -> tcString.isNullOrEmpty()
            usRegulationApplies -> !usNoticeShown
            else -> false
        }

    /** What a non-visible CMP UI status means (Android, where the CMP's
     * statuses arrive out of step with its screens). */
    enum class HiddenStatus {
        /** A form was up: it has closed. */
        FORM_CLOSED,

        /** The CMP has answered: nothing was coming, or it says it is
         * showing no regulation's screen. */
        ANSWER,

        /** Not an answer: before the CMP has loaded, or while the form it is
         * expected to show may still be on its way. The CMP Activity watch,
         * a later status, or the backstop decides. */
        WAIT,
    }

    /**
     * Never an answer before the CMP has loaded on this launch (the stored
     * keys are an earlier launch's and may be stale). Where a form is
     * expected, only a status saying no regulation's screen is shown
     * ([noRegulationShown], the CMP's `Regulations.NA`, as on a relaunch:
     * "MSPA is applicable but no need to re-trigger the screen") answers;
     * any other may come just before the notice, so it waits rather than
     * letting ads and the location prompt start under it. Timers cannot
     * tell a slow notice from a suppressed one; the CMP's own status can
     * (roborev 7029, 7031, 7032).
     */
    fun hiddenStatus(
        formVisible: Boolean,
        privacyOptionsPending: Boolean,
        loaded: Boolean,
        formExpected: Boolean,
        noRegulationShown: Boolean,
    ): HiddenStatus =
        when {
            formVisible -> HiddenStatus.FORM_CLOSED
            privacyOptionsPending -> HiddenStatus.ANSWER
            !loaded -> HiddenStatus.WAIT
            !formExpected || noRegulationShown -> HiddenStatus.ANSWER
            else -> HiddenStatus.WAIT
        }

    /**
     * Whether an error from the CMP ends the wait for its form. Not while a
     * form is on screen: the user is still answering it, and its closing is
     * the answer. And never a logo that failed to download ([logoOnly]): the
     * form shows without it. Taking that for an answer opened the location
     * prompt on top of the form (just-my-weather-08u5).
     */
    fun errorIsAnswer(
        formVisible: Boolean,
        logoOnly: Boolean,
    ): Boolean = !formVisible && !logoOnly

    /** A "Privacy choices" entry is owed wherever a form applies: the TCF
     * regions and the US states with an opt-out notice. */
    fun privacyOptionsRequired(
        configured: Boolean,
        gdprApplies: Boolean?,
        usRegulationApplies: Boolean,
    ): Boolean = configured && (gdprApplies == true || usRegulationApplies)
}
