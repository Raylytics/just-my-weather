package io.raylytics.justmyweather.ads

import android.content.Context
import android.util.Log
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError

/*
 * The only file that draws an ad. The glance puts this at its foot when the
 * user has not bought Remove Ads and the consent gate says ads may run, and
 * nowhere else: a settings page or a sheet carries no banner. Everything
 * network-specific lives in here and in GoogleAds, so swapping the network,
 * or removing ads altogether, touches two files and one call site.
 */

/**
 * One anchored adaptive banner, as wide as the space it is given. Google
 * picks the height for that width (50 to 60dp on a phone), and it is
 * reserved as soon as the composable is placed, before the SDK has started
 * or the ad has loaded: the glance above must not jump when the ad lands a
 * second after launch (it did once, and a tap aimed at the action bar in
 * that second missed).
 *
 * The request is a bare one: nothing about the place, the weather or the
 * alert rules goes with it.
 */
@Composable
fun AdBanner(
    ads: GoogleAds,
    modifier: Modifier = Modifier,
) {
    val started by ads.started.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    BoxWithConstraints(modifier = modifier.fillMaxWidth().testTag("ad-banner")) {
        val widthDp = maxWidth.value.toInt()
        val size = remember(widthDp) { bannerSize(context, widthDp) }
        val banner =
            remember(size, ads.bannerUnitId) {
                AdView(context).apply {
                    setAdSize(size)
                    adUnitId = ads.bannerUnitId
                    adListener = BannerLog
                }
            }
        LaunchedEffect(banner, started) {
            if (started) banner.loadAd(AdRequest.Builder().build())
        }
        // Pauses and resumes with the screen, and goes when the banner does.
        DisposableEffect(banner, lifecycle) {
            val observer =
                LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_PAUSE -> banner.pause()
                        Lifecycle.Event.ON_RESUME -> banner.resume()
                        else -> Unit
                    }
                }
            lifecycle.addObserver(observer)
            onDispose {
                lifecycle.removeObserver(observer)
                banner.destroy()
            }
        }
        // Keyed: a new width (a fold, a split screen) makes a new banner, and
        // AndroidView keeps the view its factory first gave it.
        key(banner) {
            AndroidView(factory = { banner }, modifier = Modifier.fillMaxWidth().height(size.height.dp))
        }
    }
}

/** The standard anchored banner. Google now steers to its "large" anchored
 * size, which may take up to a fifth of the screen; this app is a glance, so
 * it keeps the small one for as long as the SDK has it (as on the iPhone). */
@Suppress("DEPRECATION")
private fun bannerSize(
    context: Context,
    widthDp: Int,
): AdSize = AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, widthDp)

private object BannerLog : AdListener() {
    override fun onAdLoaded() {
        Log.i(ADS_LOG, "banner: loaded")
    }

    override fun onAdFailedToLoad(error: LoadAdError) {
        Log.w(ADS_LOG, "banner: failed: ${error.code} ${error.message}")
    }
}
