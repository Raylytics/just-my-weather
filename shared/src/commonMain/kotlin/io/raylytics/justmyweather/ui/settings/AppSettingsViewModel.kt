package io.raylytics.justmyweather.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.raylytics.justmyweather.billing.ProductOffer
import io.raylytics.justmyweather.billing.PurchaseHost
import io.raylytics.justmyweather.billing.RemoveAdsManager
import io.raylytics.justmyweather.billing.RemoveAdsStatus
import io.raylytics.justmyweather.data.GadgetbridgeSettingsRepository
import io.raylytics.justmyweather.data.RefreshInterval
import io.raylytics.justmyweather.data.RefreshSettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.time.Instant

/**
 * Backs App Settings: the settings that are about the app rather than about
 * what the glance looks like. Customize edits the canvas (ViewConfig); this
 * holds everything else, each in its own store.
 */
class AppSettingsViewModel(
    private val gadgetbridgeSettings: GadgetbridgeSettingsRepository,
    private val removeAds: RemoveAdsManager,
    private val refreshSettings: RefreshSettingsRepository,
    /** Whether a Gadgetbridge build is on the phone. Android answers from
     * the package manager; nothing else has a Gadgetbridge to find. */
    private val gadgetbridgeInstalled: () -> Boolean = { false },
) : ViewModel() {
    /** "Update every": how often the app refetches the weather unasked. */
    val refreshMinutes: StateFlow<Int> =
        refreshSettings.minutes.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RefreshInterval.DEFAULT)

    fun setRefreshMinutes(value: Int) {
        viewModelScope.launch { refreshSettings.setMinutes(value) }
    }

    /** A hand-off to another app on the phone, not part of the glance — which
     * is why it lives here and not in ViewConfig. */
    val gadgetbridgeEnabled: StateFlow<Boolean> =
        gadgetbridgeSettings.enabled.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun setGadgetbridgeEnabled(value: Boolean) {
        viewModelScope.launch { gadgetbridgeSettings.setEnabled(value) }
    }

    /**
     * What the hand-off last did, for the line under its switch. A broadcast
     * has no reply, so this is the only place the phone can show whether
     * anything went out.
     */
    private val installed = MutableStateFlow(false)
    val gadgetbridgeStatus: StateFlow<GadgetbridgeStatus> =
        combine(installed, gadgetbridgeSettings.lastSent) { found, sentAt ->
            when {
                !found -> GadgetbridgeStatus.NotInstalled
                sentAt == null -> GadgetbridgeStatus.NothingSent
                else -> GadgetbridgeStatus.Sent(sentAt)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GadgetbridgeStatus.NothingSent)

    /** Ask again whether Gadgetbridge is installed: each time the screen
     * comes to the front, since installing it happens somewhere else. */
    fun checkGadgetbridge() {
        installed.value = gadgetbridgeInstalled()
    }

    /** True until the store says otherwise, so an owner's settings page
     * never offers them the purchase for a frame. */
    val adsRemoved: StateFlow<Boolean> =
        removeAds.adsRemoved.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)
    val removeAdsOffer: StateFlow<ProductOffer?> = removeAds.offer
    val removeAdsStatus: StateFlow<RemoveAdsStatus> = removeAds.status

    fun buyRemoveAds(activity: PurchaseHost) = removeAds.buy(activity)

    fun restorePurchases() = removeAds.restore()
}

/** What the Gadgetbridge hand-off last did, as App Settings shows it. */
sealed interface GadgetbridgeStatus {
    /** No Gadgetbridge build on the phone: nothing can receive. */
    data object NotInstalled : GadgetbridgeStatus

    /** Gadgetbridge is there and nothing has gone to it yet. */
    data object NothingSent : GadgetbridgeStatus

    data class Sent(val at: Instant) : GadgetbridgeStatus
}
