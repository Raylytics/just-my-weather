package io.raylytics.justmyweather

import android.app.Application
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import io.raylytics.justmyweather.ads.AdsConsent
import io.raylytics.justmyweather.ads.AdsRules
import io.raylytics.justmyweather.ads.GoogleAds
import io.raylytics.justmyweather.ads.NoConsentGateway
import io.raylytics.justmyweather.ads.UmpConsentGateway
import io.raylytics.justmyweather.alerts.AlertNotifier
import io.raylytics.justmyweather.alerts.AlertScheduling
import io.raylytics.justmyweather.alerts.AlertWorker
import io.raylytics.justmyweather.billing.PlayBillingGateway
import io.raylytics.justmyweather.data.RefreshInterval
import io.raylytics.justmyweather.data.WidgetConfigRepository
import io.raylytics.justmyweather.data.WidgetDataStore
import io.raylytics.justmyweather.data.gadgetbridge.GadgetbridgeBroadcaster
import io.raylytics.justmyweather.data.gadgetbridge.GadgetbridgeExporter
import io.raylytics.justmyweather.data.gadgetbridge.GadgetbridgeWorker
import io.raylytics.justmyweather.data.gadgetbridge.watchForecast
import io.raylytics.justmyweather.data.nws.OkHttpTransport
import io.raylytics.justmyweather.data.places.AssetPlaceSource
import io.raylytics.justmyweather.data.setAsideUnreadable
import io.raylytics.justmyweather.location.LocationProvider
import io.raylytics.justmyweather.region.AndroidRegionSignals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okio.Path.Companion.toOkioPath
import java.io.File

/**
 * App-wide DataStore for user settings (view config, alert rules), in
 * `files/datastore/settings.preferences_pb`: the file the
 * `preferencesDataStore("settings")` delegate named through 0.5.2. Built here
 * and not by that delegate so the store can be told its file's path, which
 * [setAsideUnreadable] needs. One per process, as the delegate kept it:
 * DataStore refuses a second store on a file.
 */
private val Context.dataStore: DataStore<Preferences>
    get() =
        settingsStore ?: synchronized(settingsLock) {
            settingsStore ?: run {
                val file = applicationContext.preferencesDataStoreFile("settings")
                PreferenceDataStoreFactory
                    .create(
                        corruptionHandler = setAsideUnreadable { file.toOkioPath() },
                        produceFile = { file },
                    ).also { settingsStore = it }
            }
        }

private val settingsLock = Any()

@Volatile
private var settingsStore: DataStore<Preferences>? = null

/**
 * The Android app's dependencies: the shared [AppGraph], built from Android's
 * pieces (OkHttp, the settings DataStore, the bundled gazetteer asset,
 * LocationManager, the telephony/locale region signals, Play Billing, the
 * notification channels), plus what only Android has — home screen widgets,
 * the Gadgetbridge hand-off and the ads consent gate.
 */
class AppContainer private constructor(
    private val appContext: Context,
    scope: CoroutineScope,
    /** The gazetteer is opened only when the places screen asks; nothing here
     * holds its rows for the life of the process. */
    val placeSource: AssetPlaceSource,
    val locationProvider: LocationProvider,
    val alertNotifier: AlertNotifier,
) : AppGraph(
        dataStore = appContext.dataStore,
        nwsTransport = OkHttpTransport(),
        // Its OWN OkHttp client, with a small disk cache: MET's terms ask that
        // a client honour Expires and revalidate with If-Modified-Since, which
        // OkHttp does by itself once it has somewhere to keep the response.
        metNoTransport =
            OkHttpTransport(
                OkHttpTransport.defaultClient
                    .newBuilder()
                    .cache(Cache(File(appContext.cacheDir, "metno-http"), MET_NO_CACHE_BYTES))
                    .build(),
            ),
        loadPlaces = placeSource::load,
        locationSource = locationProvider,
        regionSignals = { lookup -> AndroidRegionSignals(appContext, locationProvider, lookup) },
        billingGateway = PlayBillingGateway(appContext),
        alertNotifications = alertNotifier,
        scope = scope,
    ) {
    constructor(context: Context, scope: CoroutineScope) : this(
        context.applicationContext,
        scope,
        AssetPlaceSource(context.applicationContext),
        LocationProvider(context.applicationContext),
        AlertNotifier(context.applicationContext),
    )

    // Home screen widgets: each one's settings, and the one fetched dataset
    // they all draw from. Both are read by the launcher-driven draw and the
    // refresh worker, which is why they live here and not in an Activity.
    val widgetConfigRepository = WidgetConfigRepository(appContext.dataStore)
    val widgetDataStore = WidgetDataStore(appContext.dataStore)

    // Optional hand-off of the weather to Gadgetbridge, which relays it to a
    // paired watch. Constructed unconditionally but inert until switched on:
    // the exporter reads the setting before fetching or building anything.
    private val gadgetbridgeBroadcaster = GadgetbridgeBroadcaster(appContext)
    val gadgetbridgeExporter =
        GadgetbridgeExporter(
            enabled = { gadgetbridgeSettingsRepository.enabled.first() },
            hasReceiver = gadgetbridgeBroadcaster::hasReceiver,
            // Through the resolver, as the alert check does: in the background
            // the platform hands a foreground-only app no fix, and the place
            // last shown is the one the watch should match.
            locate = locationResolver::resolve,
            // remember=false: a background poll must not overwrite the
            // reading the glance opens on.
            loadReading = { weatherRepository.load(it, remember = false) },
            loadForecast = { location, snapshot -> weatherRepository.watchForecast(location, snapshot) },
            send = gadgetbridgeBroadcaster::send,
            recordSent = gadgetbridgeSettingsRepository::recordSent,
        )

    /** Whether a Gadgetbridge build is installed, for App Settings to say
     * so when the switch is on and nothing can receive. */
    fun gadgetbridgeInstalled(): Boolean = gadgetbridgeBroadcaster.hasReceiver()

    // Google Mobile Ads, started by the consent gate below. AdBanner draws
    // from it.
    val googleAds =
        GoogleAds(
            appContext,
            AdsRules.bannerUnitId(BuildConfig.DEBUG, BuildConfig.ADMOB_BANNER_UNIT_ID),
            scope,
        )

    // Whether ads may run at all is the consent platform's call (ads/ConsentGateway):
    // Google's asks the user where the law requires it and says "not required"
    // elsewhere.
    // The ads SDK starts once, only after that — and never for an owner of
    // Remove Ads, who has nothing to show. Without ids (a clone with
    // no app/admob.properties) there is no consent request and no SDK
    // (NoConsentGateway never allows ads).
    val adsConsent =
        AdsConsent(
            if (AdsRules.configured(BuildConfig.ADMOB_APP_ID, BuildConfig.ADMOB_BANNER_UNIT_ID)) {
                UmpConsentGateway(
                    appContext,
                    debugGeography =
                        if (BuildConfig.DEBUG) {
                            { it.intent?.getStringExtra("consentGeography") }
                        } else {
                            null
                        },
                )
            } else {
                NoConsentGateway()
            },
        ) {
            scope.launch {
                if (!removeAdsManager.ownsRemoveAdsNow()) {
                    withContext(Dispatchers.Main) { googleAds.start() }
                }
            }
        }
}

class JustMyWeatherApp : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this, appScope)
        container.alertNotifier.ensureChannel()
        // Schedule the hourly check only when rules are live, so a quiet install
        // does no background work; a launch check gives any standing rule timely
        // feedback. Reading the rule list is suspending, hence the scope.
        appScope.launch {
            val rules = container.alertRulesRepository.rules.first()
            val settings = container.alertSettingsRepository.current()
            // Same predicate the ViewModel uses, not a second copy of the `||`.
            val hasWork = AlertScheduling.hasWork(rules, settings)
            AlertWorker.sync(this@JustMyWeatherApp, hasWork, settings.pollMinutes)
            if (hasWork) AlertWorker.runOnce(this@JustMyWeatherApp)
        }
        appScope.launch {
            // The watch hand-off's background sync follows its switch: on at
            // launch means the schedule is (re)asserted, and a change while
            // the app runs takes effect at once. Turning it ON sends straight
            // away, with nothing more to do here: a newly enqueued periodic
            // job runs its first period immediately. The period is the
            // user's "Update every", so changing that reschedules too. It is
            // held to what background work can keep BEFORE the comparison,
            // so moving between two choices under a quarter hour does not
            // reschedule a job whose period did not change. The stored flow,
            // not refreshMinutes: that state starts at the default before its
            // read lands, which would schedule 30 min for a beat and could
            // run an overdue period at once.
            combine(
                container.gadgetbridgeSettingsRepository.enabled,
                container.refreshSettingsRepository.minutes,
            ) { enabled, minutes ->
                enabled to RefreshInterval.background(minutes)
            }.distinctUntilChanged()
                .collect { (enabled, minutes) -> GadgetbridgeWorker.sync(this@JustMyWeatherApp, enabled, minutes) }
        }
        appScope.launch {
            // Play is asked what the account owns, which is what turns a
            // reinstall back into an owner. The ads SDK is NOT started here:
            // the consent platform decides when it may be (AdsConsent, from
            // MainActivity), so it never starts before consent where the law
            // asks for it.
            container.removeAdsManager.start()
        }
    }
}

/** One megabyte: a MET response is ~40 KB and a user watches a handful of places. */
private const val MET_NO_CACHE_BYTES = 1L shl 20
