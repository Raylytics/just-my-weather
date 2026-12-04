package io.raylytics.justmyweather.billing

import io.raylytics.justmyweather.data.AdsEntitlementRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** The one product the app sells. The id is fixed in Play Console
 * (just-my-weather-6ii) and can never be changed or reused there. */
const val REMOVE_ADS_PRODUCT_ID = "remove_ads"

/** How long the consent platform and the ad SDK wait for the store's first
 * answer before going by the device's copy. Play and StoreKit answer well
 * inside it; it only runs out when the store can't be reached. */
val STORE_ANSWER_WAIT: Duration = 3.seconds

/** Where a purchase attempt stands, for the settings row to narrate. */
sealed interface RemoveAdsStatus {
    data object Idle : RemoveAdsStatus

    /** Play's sheet is open, or its answer is being processed. */
    data object Busy : RemoveAdsStatus

    /** Play is being asked what the account owns. */
    data object Restoring : RemoveAdsStatus

    /** Bought, but Play has not confirmed payment yet (cash at a store);
     * ownership arrives later through the purchase listener. */
    data object Pending : RemoveAdsStatus

    /** The store can't sell right now (no offer loaded). Typed, not text,
     * so each platform names its own store (App Settings words it). */
    data object Unavailable : RemoveAdsStatus

    /** The store couldn't be asked what the account owns. */
    data object Unreachable : RemoveAdsStatus

    /** The store's own failure, in the store's words. */
    data class Failed(val message: String) : RemoveAdsStatus

    /** A restore ran and Play reported no purchase on this account. */
    data object NothingToRestore : RemoveAdsStatus
}

/** Whether these purchases include an owned Remove Ads. Pure; the one rule
 * everything else here enforces. */
fun ownsRemoveAds(purchases: List<PurchaseRecord>): Boolean =
    purchases.any { REMOVE_ADS_PRODUCT_ID in it.products && it.purchased }

/**
 * Keeps [AdsEntitlementRepository] in step with Google Play. On every start
 * it asks Play what this account owns and writes the answer down: a purchase
 * grants Remove Ads, an answer with no purchase (a refund) takes it away, and
 * no answer at all (Play unreachable) changes nothing — the device's copy
 * stands until Play can be asked. Also acknowledges every owned purchase,
 * because Play refunds the unacknowledged after three days.
 *
 * Decision logic only; the Play library lives behind [BillingGateway].
 */
class RemoveAdsManager(
    private val gateway: BillingGateway,
    private val entitlement: AdsEntitlementRepository,
    private val scope: CoroutineScope,
    /** Play's purchase sheet must be launched on the main thread; injected
     * so the JVM tests need no Android main looper. */
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main,
) {
    val adsRemoved: Flow<Boolean> = entitlement.adsRemoved

    private val _offer = MutableStateFlow<ProductOffer?>(null)

    /** The price to show, once Play has been asked; null until then. */
    val offer: StateFlow<ProductOffer?> = _offer

    private val _status = MutableStateFlow<RemoveAdsStatus>(RemoveAdsStatus.Idle)
    val status: StateFlow<RemoveAdsStatus> = _status

    /** Completed once [start]'s first ask of the store has an answer, or
     * has failed: the device's copy is then as good as it will get. */
    private val storeAnswered = CompletableDeferred<Unit>()

    /** Call once, at app start. */
    fun start() {
        scope.launch {
            syncWithPlay()
            storeAnswered.complete(Unit)
        }
        scope.launch { loadOffer() }
        scope.launch { gateway.events.collect(::onEvent) }
    }

    /**
     * Whether this account owns Remove Ads, for the two things that must
     * never run for an owner: the consent platform's form and the ad SDK.
     * The device's copy alone is not enough: after a reinstall, or on a new
     * phone without a backup restore, it says "not owned" until the store
     * answers, and the form would greet a paying user. So a "not owned"
     * waits for [start]'s answer, up to [timeout]; an owner on record goes
     * at once.
     */
    suspend fun ownsRemoveAdsNow(timeout: Duration = STORE_ANSWER_WAIT): Boolean {
        if (entitlement.adsRemoved.first()) return true
        withTimeoutOrNull(timeout) { storeAnswered.await() }
        return entitlement.adsRemoved.first()
    }

    /** Opens the purchase sheet. The result lands on [status] and, when it is
     * a purchase, on [adsRemoved]. */
    fun buy(activity: PurchaseHost) {
        _status.value = RemoveAdsStatus.Busy
        scope.launch {
            if (_offer.value == null) loadOffer()
            if (_offer.value == null) {
                _status.value = RemoveAdsStatus.Unavailable
                return@launch
            }
            withContext(mainDispatcher) { gateway.launchPurchase(activity, REMOVE_ADS_PRODUCT_ID) }
        }
    }

    /** The Restore purchases button: asks the store again, for a new device
     * or a reinstall. Unlike [start]'s quiet sync this is the store's own
     * restore call, which on iOS may ask the user to sign in. */
    fun restore() {
        _status.value = RemoveAdsStatus.Restoring
        scope.launch { _status.value = restoreStatus() }
    }

    /** Asks the store once, on the user's behalf, and says what it found:
     * owned (and recorded), a purchase still pending, nothing, or no answer. */
    private suspend fun restoreStatus(): RemoveAdsStatus {
        val purchases =
            runCatching { gateway.restorePurchases() }.getOrNull()
                ?: return RemoveAdsStatus.Unreachable
        return when {
            record(purchases) -> RemoveAdsStatus.Idle
            purchases.any { REMOVE_ADS_PRODUCT_ID in it.products && !it.purchased } -> RemoveAdsStatus.Pending
            else -> RemoveAdsStatus.NothingToRestore
        }
    }

    private suspend fun loadOffer() {
        _offer.value = runCatching { gateway.queryOffer(REMOVE_ADS_PRODUCT_ID) }.getOrNull()
    }

    /** True: owned (and now recorded). False: Play says not owned. Null: Play
     * could not be asked, nothing changed. */
    private suspend fun syncWithPlay(): Boolean? {
        val purchases = runCatching { gateway.ownedPurchases() }.getOrNull() ?: return null
        return record(purchases)
    }

    private suspend fun record(purchases: List<PurchaseRecord>): Boolean {
        val owned = ownsRemoveAds(purchases)
        if (owned) {
            purchases
                .filter { REMOVE_ADS_PRODUCT_ID in it.products && it.purchased && !it.acknowledged }
                .forEach { runCatching { gateway.acknowledge(it.token) } }
        }
        entitlement.setAdsRemoved(owned)
        return owned
    }

    private suspend fun onEvent(event: BillingEvent) {
        when (event) {
            is BillingEvent.Purchases -> {
                // Only ever widens: a purchase sheet's answer says what was
                // just bought, not what the account owns, so a pending or
                // unrelated purchase here must not revoke anything.
                if (ownsRemoveAds(event.purchases)) record(event.purchases)
                val pending = event.purchases.any { REMOVE_ADS_PRODUCT_ID in it.products && !it.purchased }
                _status.value = if (pending) RemoveAdsStatus.Pending else RemoveAdsStatus.Idle
            }
            BillingEvent.Cancelled -> _status.value = RemoveAdsStatus.Idle
            // The sheet refused because the account owns it already (or a
            // purchase of it is pending): the device's copy is stale, and
            // Play — not the event — says which.
            BillingEvent.AlreadyOwned -> {
                _status.value = RemoveAdsStatus.Restoring
                _status.value = restoreStatus()
            }
            // A quiet re-read: the entitlement follows the store, and the
            // status — perhaps a sheet the user is in — is left alone.
            BillingEvent.EntitlementChanged -> syncWithPlay()
            is BillingEvent.Failed -> _status.value = RemoveAdsStatus.Failed(event.message)
        }
    }
}
