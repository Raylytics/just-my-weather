package io.raylytics.justmyweather.ads

/**
 * The decisions the ad code makes from plain values: which ids count and
 * which banner unit a build serves. Nothing here touches Google's SDKs, so AdsRulesTest runs
 * them on the JVM. The iPhone's are in
 * iosApp/JustMyWeather/Platform/AdsRules.swift.
 */
object AdsRules {
    /** Google's sample anchored-adaptive-banner unit: labelled test ads. */
    const val SAMPLE_BANNER_UNIT_ID = "ca-app-pub-3940256099942544/9214589741"

    private val APP_ID = Regex("""ca-app-pub-\d+~\d+""")
    private val UNIT_ID = Regex("""ca-app-pub-\d+/\d+""")

    /** Both AdMob ids are present and shaped like ids; the committed
     * example's placeholders are not. The release gate
     * (scripts/android/common.sh, require_ads_configured) checks the same,
     * and refuses Google's samples too. */
    fun configured(
        appId: String,
        bannerUnitId: String,
    ): Boolean = APP_ID.matches(appId) && UNIT_ID.matches(bannerUnitId)

    /** The unit this build serves. A debug build never serves the real one:
     * clicking one's own live ads is how AdMob accounts get suspended. */
    fun bannerUnitId(
        debugBuild: Boolean,
        configured: String,
    ): String = if (debugBuild) SAMPLE_BANNER_UNIT_ID else configured
}
