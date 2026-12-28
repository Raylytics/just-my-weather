package io.raylytics.justmyweather.ads

import android.content.Context
import android.util.Log
import com.google.android.gms.ads.MobileAds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Google Mobile Ads, started by the consent gate ([AdsConsent]) and by
 * nothing else. [AdBanner] loads its ad only once [started] is true.
 *
 * Consent needs no code here: the SDK reads the choice Google's consent
 * form stored on the device, and serves personalized, non-personalized or
 * limited ads to match.
 */
class GoogleAds(
    private val context: Context,
    /** The banner unit this build serves (AdsRules.bannerUnitId). */
    val bannerUnitId: String,
    private val scope: CoroutineScope,
) {
    private val _started = MutableStateFlow(false)
    val started: StateFlow<Boolean> = _started.asStateFlow()

    /** Called at most once per process (AdsConsent keeps count). */
    fun start() {
        Log.i(ADS_LOG, "ad SDK: starting")
        // Google asks for this off the main thread: it reads from disk.
        scope.launch(Dispatchers.IO) {
            MobileAds.initialize(context) {
                Log.i(ADS_LOG, "ad SDK: started")
                _started.value = true
            }
        }
    }
}

/** The log tag of the whole consent and ad sequence, as on the iPhone:
 * `adb logcat -s ads`. */
internal const val ADS_LOG = "ads"
