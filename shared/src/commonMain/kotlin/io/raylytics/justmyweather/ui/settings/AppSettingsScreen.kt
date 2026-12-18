package io.raylytics.justmyweather.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.raylytics.justmyweather.Platform
import io.raylytics.justmyweather.billing.RemoveAdsStatus
import io.raylytics.justmyweather.currentPlatform
import io.raylytics.justmyweather.data.RefreshInterval
import io.raylytics.justmyweather.resources.Res
import io.raylytics.justmyweather.resources.common_done
import io.raylytics.justmyweather.resources.common_places
import io.raylytics.justmyweather.resources.common_region
import io.raylytics.justmyweather.resources.common_region_units
import io.raylytics.justmyweather.resources.common_report_bug
import io.raylytics.justmyweather.resources.customize_show_times_in
import io.raylytics.justmyweather.resources.profiles_title
import io.raylytics.justmyweather.resources.settings_about
import io.raylytics.justmyweather.resources.settings_ads
import io.raylytics.justmyweather.resources.settings_ads_removed
import io.raylytics.justmyweather.resources.settings_ads_wait_until_app_checked
import io.raylytics.justmyweather.resources.settings_advanced
import io.raylytics.justmyweather.resources.settings_app_settings
import io.raylytics.justmyweather.resources.settings_banner_appears_once_app
import io.raylytics.justmyweather.resources.settings_change_what_agreed_about
import io.raylytics.justmyweather.resources.settings_checking_google_play
import io.raylytics.justmyweather.resources.settings_checking_google_play_ios
import io.raylytics.justmyweather.resources.settings_couldnt_reach_consent_service
import io.raylytics.justmyweather.resources.settings_gadgetbridge_last_sent
import io.raylytics.justmyweather.resources.settings_gadgetbridge_not_installed
import io.raylytics.justmyweather.resources.settings_gadgetbridge_nothing_sent
import io.raylytics.justmyweather.resources.settings_glance
import io.raylytics.justmyweather.resources.settings_hands_each_new_reading
import io.raylytics.justmyweather.resources.settings_help
import io.raylytics.justmyweather.resources.settings_if_has_earned_place
import io.raylytics.justmyweather.resources.settings_if_has_earned_place_ios
import io.raylytics.justmyweather.resources.settings_location
import io.raylytics.justmyweather.resources.settings_no_accounts_what_leaves
import io.raylytics.justmyweather.resources.settings_no_ads_now
import io.raylytics.justmyweather.resources.settings_no_purchase_found_google
import io.raylytics.justmyweather.resources.settings_no_purchase_found_google_ios
import io.raylytics.justmyweather.resources.settings_one_time_purchase_no
import io.raylytics.justmyweather.resources.settings_opening_google_play
import io.raylytics.justmyweather.resources.settings_opening_google_play_ios
import io.raylytics.justmyweather.resources.settings_privacy_choices
import io.raylytics.justmyweather.resources.settings_privacy_policy
import io.raylytics.justmyweather.resources.settings_purchase_pending_banner
import io.raylytics.justmyweather.resources.settings_purchase_pending_banner_ios
import io.raylytics.justmyweather.resources.settings_rate_just_my_weather
import io.raylytics.justmyweather.resources.settings_reading_time
import io.raylytics.justmyweather.resources.settings_reading_time_detail
import io.raylytics.justmyweather.resources.settings_remove_ads
import io.raylytics.justmyweather.resources.settings_remove_ads_2
import io.raylytics.justmyweather.resources.settings_restore_purchases
import io.raylytics.justmyweather.resources.settings_restore_purchases_detail
import io.raylytics.justmyweather.resources.settings_restore_purchases_detail_ios
import io.raylytics.justmyweather.resources.settings_send_gadgetbridge
import io.raylytics.justmyweather.resources.settings_something_wrong_email_developer
import io.raylytics.justmyweather.resources.settings_store_unavailable
import io.raylytics.justmyweather.resources.settings_store_unavailable_ios
import io.raylytics.justmyweather.resources.settings_store_unreachable
import io.raylytics.justmyweather.resources.settings_store_unreachable_ios
import io.raylytics.justmyweather.resources.settings_submit_idea_developer
import io.raylytics.justmyweather.resources.settings_thank_banner_gone
import io.raylytics.justmyweather.resources.settings_thank_banner_gone_ios
import io.raylytics.justmyweather.resources.settings_tile_alert_or
import io.raylytics.justmyweather.resources.settings_update_every
import io.raylytics.justmyweather.resources.settings_update_every_detail
import io.raylytics.justmyweather.resources.settings_updates
import io.raylytics.justmyweather.resources.settings_version
import io.raylytics.justmyweather.resources.settings_waiting_google_play_confirm
import io.raylytics.justmyweather.resources.settings_waiting_google_play_confirm_ios
import io.raylytics.justmyweather.resources.settings_weather_data_from_us
import io.raylytics.justmyweather.resources.settings_where_law_asks_first
import io.raylytics.justmyweather.ui.customize.AlertBannerPicker
import io.raylytics.justmyweather.ui.customize.CollapsibleSection
import io.raylytics.justmyweather.ui.customize.TapForDetailsPicker
import io.raylytics.justmyweather.ui.customize.TimesInPicker
import io.raylytics.justmyweather.ui.home.ObservationAge
import io.raylytics.justmyweather.ui.theme.LocalConventions
import io.raylytics.justmyweather.ui.theme.chipBorder
import io.raylytics.justmyweather.view.AlertBannerPosition
import io.raylytics.justmyweather.view.ReadingTime
import io.raylytics.justmyweather.view.TimesIn
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock

/**
 * Settings: everything but the look and the modules, which are Customize
 * Modules'. That includes the glance's set-once options (Glance), handing
 * readings to another app, getting in touch with the developer, and what the
 * app is. Named "App Settings" until 2026-12-03; the code keeps the name.
 */
@Composable
fun AppSettingsScreen(
    /** Whether a tap on a tile opens its detail sheet (Glance). */
    tapForDetails: Boolean,
    onSetTapForDetails: (Boolean) -> Unit,
    /** Which clock the glance's times read in (Glance). */
    timesIn: TimesIn,
    onSetTimesIn: (TimesIn) -> Unit,
    /** Where a safety-alert banner sits on the glance (Glance). */
    alertBannerPosition: AlertBannerPosition,
    onSetAlertBannerPosition: (AlertBannerPosition) -> Unit,
    /** Which time the line under the reading shows (Advanced). */
    readingTime: ReadingTime,
    onSetReadingTime: (ReadingTime) -> Unit,
    /** "2 saved": the Profiles row's second line (Advanced). */
    profilesSummary: String,
    onProfiles: () -> Unit,
    gadgetbridgeEnabled: Boolean,
    onSetGadgetbridgeEnabled: (Boolean) -> Unit,
    /** What the hand-off last did, shown under its switch while it is on. */
    gadgetbridgeStatus: GadgetbridgeStatus,
    /** "Update every", in minutes: one of RefreshInterval.CHOICES. */
    refreshMinutes: Int,
    onSetRefreshMinutes: (Int) -> Unit,
    adsRemoved: Boolean,
    /** Whether Google's consent SDK says ads may run here. When not, there is
     * no banner, so no purchase to offer. */
    canShowAds: Boolean,
    /** Where a consent form applies, the user must be able to reopen it. */
    privacyOptionsRequired: Boolean,
    /** This launch could not reach the consent platform, so there are no
     * ads until it can: the Ads section says that in so many words. */
    consentUnreachable: Boolean,
    onPrivacyChoices: () -> Unit,
    /** "Showing Louisville, KY · 3 saved" — the Places row's second line. */
    placesSummary: String,
    onPlaces: () -> Unit,
    /** "United Kingdom · °C, mph" — the Region & units row's second line. */
    regionSummary: String,
    onRegion: () -> Unit,
    /** Play's localised price ("$0.99"), or null while Play has not answered. */
    removeAdsPrice: String?,
    removeAdsStatus: RemoveAdsStatus,
    onBuyRemoveAds: () -> Unit,
    onRestorePurchases: () -> Unit,
    onReportBug: () -> Unit,
    onSubmitIdea: () -> Unit,
    /** Opens the Play listing, where the rating lives. */
    onRateApp: () -> Unit,
    /** "0.2.0 (build 2)" — the line a bug reply would otherwise ask for. */
    version: String,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(Res.string.settings_app_settings), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = onDone) { Text(stringResource(Res.string.common_done)) }
            }
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                // The glance's place name opens the same screen; this is the
                // entry for someone who looks for locations among the settings.
                Column(modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
                    Text(stringResource(Res.string.settings_location), style = MaterialTheme.typography.labelMedium)
                    AboutLink(
                        title = stringResource(Res.string.common_places),
                        detail = placesSummary,
                        onClick = onPlaces,
                    )
                }
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Column(modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
                    Text(stringResource(Res.string.common_region), style = MaterialTheme.typography.labelMedium)
                    AboutLink(
                        title = stringResource(Res.string.common_region_units),
                        detail = regionSummary,
                        onClick = onRegion,
                    )
                }
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
                UpdatesSection(selected = refreshMinutes, onSelect = onSetRefreshMinutes)
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.padding(top = 16.dp),
                )
                GlanceSection(
                    tapForDetails = tapForDetails,
                    onSetTapForDetails = onSetTapForDetails,
                    timesIn = timesIn,
                    onSetTimesIn = onSetTimesIn,
                    alertBannerPosition = alertBannerPosition,
                    onSetAlertBannerPosition = onSetAlertBannerPosition,
                )
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.padding(top = 16.dp),
                )
                AdsSection(
                    adsRemoved = adsRemoved,
                    canShowAds = canShowAds,
                    privacyOptionsRequired = privacyOptionsRequired,
                    consentUnreachable = consentUnreachable,
                    onPrivacyChoices = onPrivacyChoices,
                    price = removeAdsPrice,
                    status = removeAdsStatus,
                    onBuy = onBuyRemoveAds,
                    onRestore = onRestorePurchases,
                )
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.padding(top = 16.dp),
                )
                HelpSection(onReportBug = onReportBug, onSubmitIdea = onSubmitIdea, onRateApp = onRateApp)
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.padding(top = 16.dp),
                )
                AdvancedSection(
                    readingTime = readingTime,
                    onSetReadingTime = onSetReadingTime,
                    profilesSummary = profilesSummary,
                    onProfiles = onProfiles,
                    gadgetbridgeEnabled = gadgetbridgeEnabled,
                    onSetGadgetbridgeEnabled = onSetGadgetbridgeEnabled,
                    gadgetbridgeStatus = gadgetbridgeStatus,
                )
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.padding(top = 16.dp),
                )
                AboutSection(version = version)
            }
        }
    }
}

/**
 * Options about the glance as a whole that are set once and left: whether a
 * tap opens a tile's details, which clock its times read in, and where a
 * safety banner sits. They lived at the foot of Customize until 2026-12-03,
 * when Customize became the page for the look and the modules alone. Stored
 * with the glance's layout (ViewConfig) all the same; the pickers are
 * Customize's own, so they read and behave as before.
 */
@Composable
private fun GlanceSection(
    tapForDetails: Boolean,
    onSetTapForDetails: (Boolean) -> Unit,
    timesIn: TimesIn,
    onSetTimesIn: (TimesIn) -> Unit,
    alertBannerPosition: AlertBannerPosition,
    onSetAlertBannerPosition: (AlertBannerPosition) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
        Text(stringResource(Res.string.settings_glance), style = MaterialTheme.typography.labelMedium)
        TapForDetailsPicker(enabled = tapForDetails, onSet = onSetTapForDetails)
        HorizontalDivider(
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.padding(top = 12.dp),
        )
        CollapsibleSection(
            title = stringResource(Res.string.customize_show_times_in),
            summary = timesIn.label,
            tag = "section_times",
        ) {
            TimesInPicker(timesIn = timesIn, onSet = onSetTimesIn, showTitle = false)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        AlertBannerPicker(position = alertBannerPosition, onSelect = onSetAlertBannerPosition)
    }
}

/**
 * How often the app refetches the weather unasked (RefreshInterval): the
 * glance while the app is open, and on Android the watch hand-off's
 * background sync. Chips, like the alert cadence on the Alerts screen, since
 * it is the same kind of choice.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UpdatesSection(
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(Res.string.settings_updates), style = MaterialTheme.typography.labelMedium)
        Text(stringResource(Res.string.settings_update_every), style = MaterialTheme.typography.bodyLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RefreshInterval.CHOICES.forEach { minutes ->
                FilterChip(
                    selected = minutes == selected,
                    border = chipBorder(minutes == selected),
                    onClick = { onSelect(minutes) },
                    label = { Text(RefreshInterval.label(minutes)) },
                    // A stable handle for the UI flow, which reads the
                    // chosen chip back after leaving the screen.
                    modifier = Modifier.testTag("refresh-$minutes"),
                )
            }
        }
        Text(
            text = stringResource(Res.string.settings_update_every_detail),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * The banner and the one-time purchase that removes it. The price is Play's
 * own, in the user's currency, never typed here; until Play answers the row
 * says so rather than guessing.
 *
 * Remove ads is offered in every state until it is bought, also while no
 * banner can show (no choice in the consent form yet, a choice that declines
 * ads, the consent platform not reached). App Review has to be able to find
 * the purchase whatever it chose in the consent form: 0.5.0 (6) was rejected
 * under guideline 2.1(b), "we cannot locate the In-App Purchases", because
 * this section then showed "No ads for now" in its place (docs/APP_STORE.md).
 * It is also fair to the user: the choice in the form can change, and the
 * purchase holds either way. The "No ads for now" note stays above the offer
 * so nobody buys without knowing there is no banner today.
 *
 * Restore purchases is its own row, and it is there in every state of the
 * section — bought or for sale — because App Review requires a distinct
 * Restore button that makes the store's restore call (guideline 3.1.1; the
 * 0.4.0 rejection, docs/APP_STORE.md). It is for a new phone or a
 * reinstall, and after a refund it is what takes "Ads removed" away again.
 */
@Composable
private fun AdsSection(
    adsRemoved: Boolean,
    canShowAds: Boolean,
    privacyOptionsRequired: Boolean,
    consentUnreachable: Boolean,
    onPrivacyChoices: () -> Unit,
    price: String?,
    status: RemoveAdsStatus,
    onBuy: () -> Unit,
    onRestore: () -> Unit,
) {
    val busy = status == RemoveAdsStatus.Busy || status == RemoveAdsStatus.Restoring
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(Res.string.settings_ads), style = MaterialTheme.typography.labelMedium)
        if (adsRemoved) {
            AdsRemovedRow()
        } else {
            PrivacyChoicesLink(privacyOptionsRequired, onPrivacyChoices)
            // Unreachable comes first: an earlier launch's stored answer
            // can still say ads may run, and there are none all the same.
            when {
                consentUnreachable -> ConsentUnreachableNote()
                !canShowAds -> NoAdsNote(privacyOptionsRequired)
            }
            BuyRemoveAdsRow(price, busy, onBuy)
        }
        StoreNote(status)
        AboutLink(
            title = stringResource(Res.string.settings_restore_purchases),
            detail =
                stringResource(
                    onStore(
                        Res.string.settings_restore_purchases_detail,
                        Res.string.settings_restore_purchases_detail_ios,
                    ),
                ),
            onClick = onRestore,
            enabled = !busy,
            modifier = Modifier.testTag("restore-purchase"),
        )
    }
}

@Composable
private fun AdsRemovedRow() {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(stringResource(Res.string.settings_ads_removed), style = MaterialTheme.typography.bodyLarge)
        Text(
            text =
                stringResource(
                    onStore(Res.string.settings_thank_banner_gone, Res.string.settings_thank_banner_gone_ios),
                ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Why there is no banner right now, above the offer to remove it for good. */
@Composable
private fun NoAdsNote(privacyOptionsRequired: Boolean) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(stringResource(Res.string.settings_no_ads_now), style = MaterialTheme.typography.bodyLarge)
        Text(
            // Consent wording only where a form applies; a first launch
            // offline, anywhere, just hasn't reached the consent platform yet
            // (roborev 5436). No store or ad company named: the consent
            // platform differs per store (InMobi's on Android, Google's on
            // the iPhone).
            text =
                if (privacyOptionsRequired) {
                    stringResource(Res.string.settings_where_law_asks_first)
                } else {
                    stringResource(Res.string.settings_banner_appears_once_app)
                },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** No banner because this launch got no answer from the consent platform:
 * offline, or its service out of reach (a VPN did that on 2026-11-29, and
 * the general note left the user guessing). No store or ad company named,
 * as in [NoAdsNote]. */
@Composable
private fun ConsentUnreachableNote() {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("consent-unreachable")) {
        Text(
            stringResource(Res.string.settings_couldnt_reach_consent_service),
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            text = stringResource(Res.string.settings_ads_wait_until_app_checked),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun BuyRemoveAdsRow(
    price: String?,
    busy: Boolean,
    onBuy: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(enabled = !busy, onClick = onBuy)
                .padding(vertical = 8.dp)
                .testTag("remove-ads"),
    ) {
        Text(
            text =
                if (price != null) {
                    stringResource(Res.string.settings_remove_ads, price)
                } else {
                    stringResource(Res.string.settings_remove_ads_2)
                },
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            text =
                if (price != null) {
                    stringResource(Res.string.settings_one_time_purchase_no)
                } else {
                    stringResource(
                        onStore(
                            Res.string.settings_waiting_google_play_confirm,
                            Res.string.settings_waiting_google_play_confirm_ios,
                        ),
                    )
                },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Wherever a consent form applies, the choice can be changed here — Google
 * requires the entry, and it belongs beside the ads it governs. */
@Composable
private fun PrivacyChoicesLink(
    privacyOptionsRequired: Boolean,
    onPrivacyChoices: () -> Unit,
) {
    if (!privacyOptionsRequired) return
    AboutLink(
        title = stringResource(Res.string.settings_privacy_choices),
        detail = stringResource(Res.string.settings_change_what_agreed_about),
        onClick = onPrivacyChoices,
    )
}

/** What the store said to the last buy or restore, in one line under the
 * rows; nothing while there is nothing to say. */
@Composable
private fun StoreNote(status: RemoveAdsStatus) {
    val note =
        when (status) {
            RemoveAdsStatus.Idle -> null
            RemoveAdsStatus.Busy ->
                stringResource(
                    onStore(Res.string.settings_opening_google_play, Res.string.settings_opening_google_play_ios),
                )
            RemoveAdsStatus.Restoring ->
                stringResource(
                    onStore(Res.string.settings_checking_google_play, Res.string.settings_checking_google_play_ios),
                )
            RemoveAdsStatus.Pending ->
                stringResource(
                    onStore(
                        Res.string.settings_purchase_pending_banner,
                        Res.string.settings_purchase_pending_banner_ios,
                    ),
                )
            RemoveAdsStatus.Unavailable ->
                stringResource(
                    onStore(Res.string.settings_store_unavailable, Res.string.settings_store_unavailable_ios),
                )
            RemoveAdsStatus.Unreachable ->
                stringResource(
                    onStore(Res.string.settings_store_unreachable, Res.string.settings_store_unreachable_ios),
                )
            is RemoveAdsStatus.Failed -> status.message
            RemoveAdsStatus.NothingToRestore ->
                stringResource(
                    onStore(
                        Res.string.settings_no_purchase_found_google,
                        Res.string.settings_no_purchase_found_google_ios,
                    ),
                )
        } ?: return
    Text(
        text = note,
        style = MaterialTheme.typography.bodySmall,
        color =
            if (status is RemoveAdsStatus.Failed ||
                status == RemoveAdsStatus.Unavailable ||
                status == RemoveAdsStatus.Unreachable
            ) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
    )
}

/**
 * Settings most people never need, folded away behind a switch so the page
 * stays short. The switch only shows or hides them — it changes nothing on
 * its own. It opens itself whenever something inside is on, so a setting
 * that is doing something is never hidden.
 */
@Composable
private fun AdvancedSection(
    readingTime: ReadingTime,
    onSetReadingTime: (ReadingTime) -> Unit,
    profilesSummary: String,
    onProfiles: () -> Unit,
    gadgetbridgeEnabled: Boolean,
    onSetGadgetbridgeEnabled: (Boolean) -> Unit,
    gadgetbridgeStatus: GadgetbridgeStatus,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    // Keyed on the values, not read once: the stored settings arrive a frame
    // after the screen does, so an initial value would always read "off". A
    // Reading time other than the default counts as something switched on.
    LaunchedEffect(gadgetbridgeEnabled, readingTime) {
        if (gadgetbridgeEnabled || readingTime != ReadingTime.DEFAULT) expanded = true
    }
    Column(modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(Res.string.settings_advanced), style = MaterialTheme.typography.labelMedium)
            Switch(
                checked = expanded,
                onCheckedChange = { expanded = it },
                modifier = Modifier.testTag("advanced-toggle"),
            )
        }
        if (expanded) {
            ReadingTimeChoice(selected = readingTime, onSelect = onSetReadingTime)
            // Saved Customize setups: here rather than in Customize because
            // few people keep more than one (just-my-weather-juj).
            AboutLink(
                title = stringResource(Res.string.profiles_title),
                detail = profilesSummary,
                onClick = onProfiles,
                modifier = Modifier.padding(top = 8.dp).testTag("profiles-row"),
            )
            // Gadgetbridge is an Android app; the hand-off has no iOS
            // counterpart (docs/PARITY.md, "Dropped").
            if (currentPlatform == Platform.ANDROID) {
                GadgetbridgeToggle(
                    enabled = gadgetbridgeEnabled,
                    onChange = onSetGadgetbridgeEnabled,
                    status = gadgetbridgeStatus,
                )
            }
        }
    }
}

/**
 * Which time the line under the reading shows: when the app last refreshed
 * (the default), when the station observed, or both (ReadingTime). Chips,
 * like "Update every", with the two times explained underneath, since
 * "observed" and "refreshed" sound alike until they disagree.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReadingTimeChoice(
    selected: ReadingTime,
    onSelect: (ReadingTime) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stringResource(Res.string.settings_reading_time), style = MaterialTheme.typography.bodyLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReadingTime.entries.forEach { choice ->
                FilterChip(
                    selected = choice == selected,
                    border = chipBorder(choice == selected),
                    onClick = { onSelect(choice) },
                    label = { Text(choice.label) },
                    modifier = Modifier.testTag("reading_time_${choice.key}"),
                )
            }
        }
        Text(
            text = stringResource(Res.string.settings_reading_time_detail),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Opt-in hand-off of each reading to Gadgetbridge, which relays it to a paired
 * watch. Off by default: it sends data to another app, so it stays something
 * you go and switch on rather than something you discover already running.
 */
@Composable
private fun GadgetbridgeToggle(
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
    status: GadgetbridgeStatus,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(Res.string.settings_send_gadgetbridge), style = MaterialTheme.typography.bodyLarge)
            Switch(
                checked = enabled,
                onCheckedChange = onChange,
                modifier = Modifier.testTag("gadgetbridge-toggle"),
            )
        }
        Text(
            text = stringResource(Res.string.settings_hands_each_new_reading),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (enabled) GadgetbridgeStatusLine(status)
    }
}

/**
 * What the hand-off last did, shown only while it is on. A broadcast gets no
 * reply, so without this line "is my watch being sent anything?" could only
 * be answered from a computer. Gadgetbridge missing is the one state that
 * needs the user to do something, so it alone takes the error colour.
 */
@Composable
private fun GadgetbridgeStatusLine(status: GadgetbridgeStatus) {
    val conventions = LocalConventions.current
    val text =
        when (status) {
            GadgetbridgeStatus.NotInstalled -> stringResource(Res.string.settings_gadgetbridge_not_installed)
            GadgetbridgeStatus.NothingSent -> stringResource(Res.string.settings_gadgetbridge_nothing_sent)
            is GadgetbridgeStatus.Sent -> {
                val at = conventions.clock(status.at, TimeZone.currentSystemDefault())
                val age = ObservationAge.label(status.at, Clock.System.now())
                listOfNotNull(stringResource(Res.string.settings_gadgetbridge_last_sent, at), age).joinToString(" · ")
            }
        }
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color =
            if (status == GadgetbridgeStatus.NotInstalled) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        modifier = Modifier.testTag("gadgetbridge-status"),
    )
}

/** The ways to reach the developer — the bug-report form and the idea form —
 * and the way to the store page for a rating. The idea form is also offered
 * at the bottom of Customize, where someone notices the option they wanted
 * is missing; here is where someone comes looking for it on purpose. The
 * rating row asks once and plainly, here where someone has come looking,
 * rather than interrupting the glance with a pop-up. */
@Composable
private fun HelpSection(
    onReportBug: () -> Unit,
    onSubmitIdea: () -> Unit,
    onRateApp: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(Res.string.settings_help), style = MaterialTheme.typography.labelMedium)
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onReportBug)
                    .padding(vertical = 8.dp),
        ) {
            Text(stringResource(Res.string.common_report_bug), style = MaterialTheme.typography.bodyLarge)
            Text(
                text = stringResource(Res.string.settings_something_wrong_email_developer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onSubmitIdea)
                    .padding(vertical = 8.dp)
                    .testTag("submit-idea"),
        ) {
            Text(stringResource(Res.string.settings_submit_idea_developer), style = MaterialTheme.typography.bodyLarge)
            Text(
                text = stringResource(Res.string.settings_tile_alert_or),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onRateApp)
                    .padding(vertical = 8.dp)
                    .testTag("rate-app"),
        ) {
            Text(stringResource(Res.string.settings_rate_just_my_weather), style = MaterialTheme.typography.bodyLarge)
            Text(
                text =
                    stringResource(
                        onStore(Res.string.settings_if_has_earned_place, Res.string.settings_if_has_earned_place_ios),
                    ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Where the policy lives. It is also the URL in the Play listing
 * (store-assets/play-store-listing.md); change both together. */
const val PRIVACY_POLICY_URL = "https://raylytics.io/justmyweather/privacy"

/** The iOS app's own policy (store-assets/privacy-policy-ios.md): App Store,
 * Apple Account and Apple's tracking prompt where Android's says Google. */
const val PRIVACY_POLICY_URL_IOS = "https://raylytics.io/justmyweather/privacy-ios"

/**
 * What the app is and whose data it shows. The attribution is not a courtesy:
 * MET Norway's and GeoNames' CC BY 4.0 licences ask for it wherever their data
 * appears, and a store build is the place a user would look for it.
 */
@Composable
private fun AboutSection(version: String) {
    val uriHandler = LocalUriHandler.current
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(Res.string.settings_about), style = MaterialTheme.typography.labelMedium)
        Text(
            // The screen already says which app this is; the line names what
            // a bug reply would ask for.
            text = stringResource(Res.string.settings_version, version),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(vertical = 8.dp).testTag("about-version"),
        )
        AboutLink(
            title = stringResource(Res.string.settings_privacy_policy),
            detail = stringResource(Res.string.settings_no_accounts_what_leaves),
            onClick = {
                uriHandler.openUri(if (currentPlatform == Platform.IOS) PRIVACY_POLICY_URL_IOS else PRIVACY_POLICY_URL)
            },
        )
        Text(
            text = stringResource(Res.string.settings_weather_data_from_us),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun AboutLink(
    title: String,
    detail: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** False while a tap would be a second request of the same thing. */
    enabled: Boolean = true,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clickable(enabled = enabled, onClick = onClick)
                .padding(vertical = 8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(
            text = detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The store's own name in a sentence: Google Play on Android, the App Store
 * on iOS — each wording is its own catalog entry. */
private fun onStore(play: StringResource, appStore: StringResource): StringResource =
    if (currentPlatform == Platform.IOS) appStore else play
