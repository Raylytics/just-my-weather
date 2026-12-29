# Android ↔ iOS parity

Where the two apps match, where they differ, and why. Tracked under the iOS
port epic, `just-my-weather-nyt`.

The rule this file enforces: **a shared feature is done when it has a row
here.** A row says what each platform does, whether that is parity, and
which bd issue owns any gap. A feature with no row has not been looked at
on the other platform, so it is not done.

Audited 2026-10-13 against branch `ios-port` at `3eb62ba`. iOS had not
shipped a build then, so "iOS" below means what the code does on the iOS 27
simulator. It does not mean what users have. Since then iOS builds have gone
to TestFlight and App Store review; the app is not released on the App Store
yet (see "Last iOS build" below).

Four parts:

1. [Feature matrix](#1-feature-matrix): every feature, on each platform.
2. [Divergence ledger](#2-divergence-ledger): every `expect`/`actual` and
   every Swift twin, each marked justified or open.
3. [Deferred](#3-deferred): absent from iOS for now, may come back.
4. [Dropped](#4-dropped): absent from iOS for good.

The last section, [Last iOS build](#last-ios-build), records the shared
commit the last iOS build was cut from. `scripts/release-drift.sh` reads it.

---

## 1. Feature matrix

Status values:

- **parity**: same behaviour on both platforms.
- **parity, platform-shaped**: same result for the user, through each
  platform's own mechanism.
- **best effort**: present on iOS, but the OS limits it (see the note).
- **open bug**: a known defect, with a bd id.
- **deferred** / **dropped**: see parts 3 and 4.

The Maestro column names the flow in `.maestro/` that covers the feature.
`scripts/e2e.sh` runs the same suite on both platforms. Last iOS run
(2026-11-30, commit `aa67e4c`): iPhone 16 simulator, iOS 27, 11/12 passed;
`07-forecast` failed at a tap on the forecast switch and then passed 3/3
alone (just-my-weather-iy06). Last Android run (same day, same commit):
Pixel 7, API 35, 13/13 passed on the first pass.

| Feature | Android | iOS | Status | bd | Maestro |
|---|---|---|---|---|---|
| Glance: modules on the lattice, tap for details | shared Compose UI (`ui/home/`) | same code | parity | — | `00-smoke` |
| Arrange mode: drag to move, corner-drag to resize | shared `ui/home/ModuleGrid` | same code; the arrange bar replaces the action bar at the foot while arranging | parity | — | `06-arrange` (both) |
| Location: the place's name as a module that moves and resizes, a tap opens Places | shared `ModuleKey.Location`, `ui/home/LocationModule`; shown first in a layout saved before it was a module; not a widget | same code; the corner-drag point in `06-arrange` is worked out, not yet run on the iPhone | parity | just-my-weather-ygl3 | `06-arrange`, `08-places` |
| Forecast module: Hourly / Daily toggle, up to nine days | shared `ui/home/ForecastModule`; NWS plus MET Norway | same code | parity | — | `07-forecast` |
| Customize Modules: the look + density (at the top), which modules, sizes, collapsible modules | shared `ui/customize/` | same code | parity | — | `01-customize` |
| Settings → Glance: tap for details, which clock, where a safety banner sits (moved from Customize's Options, 2026-12-03) | shared `ui/settings/AppSettingsScreen` `GlanceSection`, reusing Customize's pickers | same code | parity | — | `05-safety-alerts` |
| Customize Modules: live module preview (a Preview switch in each module's fold draws it with the current weather) | shared `ui/customize/`, `ui/home/ModuleGrid.kt` `ModulePreview` | same code | parity | — | `10-module-preview` |
| Reading time (Settings → Advanced: the line under the reading shows Refreshed, Observed, or both; Refreshed by default. A tap on the line opens a sheet with both times, the station and what each means) | shared `view/ReadingTime`, stored in the view config, `ui/home/HomeScreen` `ObservedLine`; the fetch time is `WeatherSnapshot.fetchedAt`; the sheet is `Details.ofReadingTime`, the station from NWS's observation (`stationId`/`stationName`) | same code | parity | — | `14-reading-time` |
| Profiles (Settings → Advanced → Profiles: save the current modules, Glance options and look under a name, switch, rename, delete; at most 10; switching away from a setup saved nowhere asks first) | shared `profiles/` (rules and codec), `data/ProfilesRepository`, `ui/profiles/`; stored under `customize_profiles`, and using one copies it into the live `view_config` and `theme_config` | same code | parity | — | `16-profiles` |
| A stale station gives way (a nearest station silent for over two hours, or unreadable, is replaced by the next station still reporting, else by the NWS forecast for the hour, shown as "Forecast for … · NWS"; the reading-time sheet names the station stood in for) | shared `data/StandIn`, `WeatherRepository.stationReading`, `HomeViewModel` for a reading gone stale on screen; widgets and the Gadgetbridge hand-off read the same snapshot | same code (no widgets or hand-off on iOS) | parity | — | none: needs a silent station, covered by `StandInTest` and `WeatherRepositoryTest` |
| A missing value takes the same path (what the nearest station leaves out comes from the next two, from a report under 90 minutes old, else from the NWS forecast for the hour; the module's detail sheet marks it "· forecast" and the reading-time sheet lists it under "From the forecast") | shared `data/nws/ObservationFill`, `data/StandIn.fillGaps`, `WeatherRepository.stationReading`; widgets and the Gadgetbridge hand-off read the same snapshot, unmarked | same code (no widgets or hand-off on iOS) | parity | — | none: needs a station that leaves a value out, covered by `ObservationFillTest`, `StandInTest`, `WeatherRepositoryTest` and `DetailsTest` |
| Vs. yesterday module (today's high/low, the forecast widened by what the NWS station has measured so far, and from the evening on the measured high in place of the forecast one, against yesterday's: what the station measured, else the app's own record `data/DayRangeHistory`; abroad always the record) | shared `data/DayRange*.kt`, `view/VsYesterday.kt` | same code | parity; not offered as a widget | — | `11-vs-yesterday` |
| Vs. tomorrow module (tomorrow's forecast high/low, each with its change from today's; today is the same today Vs. yesterday shows, measured so far included; drawn like Vs. yesterday, with H and L at one cell) | shared `data/DayRange*.kt` (`DayComparison.tomorrow`), `view/VsTomorrow.kt`, `view/DayChange.kt` | same code | parity; not offered as a widget | — | `15-vs-tomorrow` |
| Themes: light/dark/system, accent, typeface | shared `ui/theme/` | same code, but the "system sans" typeface is bundled Roboto on iOS (ledger: `sansFamily`) | parity | — | `01-customize` |
| Places: offline gazetteer search, saved places | shared `ui/places/`; `places.tsv` from assets (`AssetPlaceSource`) | same code; the same `places.tsv` bundled (`BundlePlaceSource`) | parity | — | `08-places` |
| Region & units | shared `region/`; clues from `AndroidRegionSignals` | shared `region/`; clues from `IosRegionSignals` (storefront, fix, place, Region setting, time zone) | parity, platform-shaped (see docs/REGIONS.md "On iOS") | — | — (unit-tested: `RegionResolverTest`, `StorefrontsTest`) |
| Personal alerts: rules, evaluation, notify-once | shared `AlertCheck`, run by WorkManager (`AlertWorker`) on the user's schedule | shared `AlertCheck`, run by `BGAppRefreshTask` (`AlertRefresh.swift`) when iOS allows | **best effort** on iOS (plan decision 2). The Alerts screen says so, and says it more firmly when Background App Refresh is off (`BackgroundAlerts`). | — | `02-alerts` |
| Safety alerts (official NWS warnings) | `HIGH`-importance channel; ignores quiet hours | `.timeSensitive` interruption level (needs the Time Sensitive entitlement); ignores quiet hours | parity, platform-shaped | — | `05-safety-alerts` |
| Quiet hours | low-importance "quiet" channel | `.passive` interruption level (no sound, no banner) | parity, platform-shaped | — | `04-quiet-hours` |
| Snooze a personal alert (1 hour / until tomorrow morning) | two notification actions (`AlertNotifier`), a `PendingIntent` each to `AlertSnoozeReceiver`, which calls the shared `AlertSnoozer` | a `UNNotificationCategory` with two background actions (`Notifier.swift`), handled in the app delegate's `didReceive`, which calls `IosApp.snoozeAlert` → the shared `AlertSnoozer` | parity, platform-shaped | — | none: Maestro can't press a notification's action buttons dependably. The rule row's "Snoozed until … · Resume" appears only after one. Unit tests (`AlertSnoozeTest`, `AlertTransitionsTest`, `AlertsViewModelTest`, and `AlertCheckTest` for the reminder after the snooze) and a manual emulator check cover it |
| Notifications: permission and posting | `AlertNotifier`; Android 13+ asks. A tap opens the app (a content intent on both kinds of notification) | `Notifier.swift`; asked when the user opens Alerts. A tap opens the app (iOS does that itself) | parity, platform-shaped | — | `02-alerts`; the tap: `AlertNotifierTest` (instrumented) |
| Alert sound for all personal alerts (what a rule on "Default" plays) | an "Alert sound" row on the Alerts screen opens the system's page for the `personal_alerts` channel (`alerts/AlertSoundSettings.kt`), where any tone on the phone can be chosen; Android 8+ (channels start there) | none: iOS has no per-app sound page to open, so the host passes no `onChooseAlertSound` and the row is not drawn. "Default" is the phone's notification sound | **justified**, Android only: the system page is Android's | — | `02-alerts` (the step is in a `when: platform: Android` block) |
| A sound per alert (Default, Silent or Chime: the "Sound" line on a rule's row opens the picker, with Play for the chime; quiet hours stay silent) | shared picker and `AlertSound` on the rule. `AlertNotifier` posts on a channel per sound, because a channel's sound is fixed once created: Default on `personal_alerts`, Silent on `personal_alerts_quiet` (low importance, as when a channel is set to Silent in system settings), a bundled sound on its own channel (`personal_alerts_chime`), created the first time such a rule fires. `res/raw/keep.xml` keeps the file through release shrinking. Android 7 has no channels, so there the sound goes on the notification. Play is `alerts/AlertSoundPreview.kt` | same picker. `Notifier.swift` sets the sound on each notification: the default, none (the banner still shows), or the bundled file by name (`iosApp/project.yml` bundles Android's `res/raw` copy). Play is `IosAlertSoundPreview` | parity, platform-shaped | — | `17-alert-sound` covers choosing. Hearing it cannot be a flow; on 2026-12-12 each system's own log showed a fired Chime alert play the whole file (emulator and simulator), a Silent one post with no sound (emulator), and Play play it (emulator; on the simulator it was seen to start) |
| Banner ad and consent | `ads/UmpConsentGateway` (Google's UMP: the consent form in the TCF regions) gates `AdsConsent`, which starts `ads/GoogleAds` (Google Mobile Ads) only after this launch's answer; `AdBanner` draws one anchored adaptive banner at the foot of the glance. Someone who refused still gets the banner, without the advertising id. No ATT twin (Android needs no prompt for the advertising id) | `AdsService.swift`: Google's UMP (the consent form in the TCF regions; no US opt-out message in the AdMob account as of 2026-12-17), then ATT only after a yes on the form or where no form applies, then Google Mobile Ads; one anchored adaptive banner at the foot of the glance. Someone who refused still gets the banner, without the advertising id | **same**, but for Apple's ATT prompt: Google on both since 2026-12-28 (just-my-weather-5j95). The shared UI sees the same flags on both | `just-my-weather-b6p.2`, `b6p.3` | — |
| Consent platform out of reach (no network, a VPN that blocks it) | The same: `AdsConsent.retryIfUnreachable`, from `MainActivity.onResume`; Settings > Ads shows the same note | `AdsService` asks Google again each time the app comes back to the front after a failed request, and the answer follows the launch's order (form, ATT where allowed, SDK); Settings > Ads says "Couldn't reach the consent service" (shared `ConsentUnreachableNote`, fed by `AdsBridge.consentUnreachable`) | **same** | just-my-weather-m3ba | none (needs a launch with no network); `AdsConsentTest` on Android, `AdsServiceTests` on iOS |
| Remove Ads ($0.99, `remove_ads`) | Play Billing (`PlayBillingGateway`); shared `RemoveAdsManager` decides | StoreKit 2 (`StoreService.swift`, `StoreKitGateway` in `IosApp.kt`) under the App Store id `remove_ads_just_my_weather` (`AppStoreProducts`); shared `RemoveAdsManager` decides. Offered in App Settings until bought, also while no banner can show (docs/APP_STORE.md, the 0.5.0 (6) rejection) | parity, platform-shaped | — | `12-remove-ads` (iOS also: `StoreServiceTests`, 5 XCTests over `Products.storekit`, restore included) |
| Support mail: bug report and idea | shared `SupportMail`; `SupportIntents` reads `Build` and the app's own logcat, hands off via `ACTION_SENDTO` | shared `SupportMail`; `SupportService.swift` reads the app's own `OSLogStore`, hands off to Mail (`mailto:` fallback) | parity, platform-shaped | just-my-weather-nyt.12 (copy built outside composition, both platforms) | `09-support` |
| Rate the app | opens the Play listing (`StoreListing`) | opens the App Store's write-review page (`JMWAppStoreID` 6822450301) | parity, platform-shaped | — | — |
| UI strings | shared catalog `shared/src/commonMain/composeResources/values/strings.xml` | same catalog; the Settings lines that name the store have an `_ios` variant (App Store, Apple Account) | parity | just-my-weather-nyt.12 | all |
| Readings: humidity, dew point, visibility (0.4.1) | shared `WeatherField` modules, hidden by default; alertable, and in the hourly forecast for the first two; visibility reads in the region's distance unit (Region → Units) | same code; MET Norway reports no visibility, so that tile reads "—" abroad on both | parity | just-my-weather-bs0 | `01-customize` (module switches are catalog-driven) |
| What's new sheet (once per update with notes) | shared `whatsnew/`, `ui/whatsnew/WhatsNewSheet`, over the glance; version from `BuildConfig.VERSION_NAME` | same code; version from `IosPlatform.versionLabel` | parity | just-my-weather-7lz | — (JVM: `WhatsNewTest`, `WhatsNewRepositoryTest`; Maestro flows start from `clearState`, a fresh install, so they never see it) |
| Home screen widgets | Glance widgets (`widget/`, `ui/widget/`) | none | **deferred** (part 3) | — | — |
| Update every (refresh rate) | Settings → Weather updates: 1m / 5m / 10m / 15m / 30m / 1h (`RefreshSettingsRepository`). Decides when the glance refetches while the app is in front, and how often the Gadgetbridge background sync runs (never more often than every 15 minutes, WorkManager's floor) | the same setting and screen section; it decides when the glance refetches while the app is in front. There is no watch hand-off for it to drive | **same** for the glance; the background half is Android-only with Gadgetbridge | — | `13-refresh-interval` |
| Gadgetbridge hand-off | `data/gadgetbridge/`, behind Settings → Advanced: the reading and forecast go to Gadgetbridge when the glance fetches a new observation, every refresh at the "Update every" interval, and in the background at the "Update every" interval while the switch is on, starting the moment it is turned on (`GadgetbridgeWorker`). A line under the switch says when a payload last went out, or that Gadgetbridge is not installed | none; the Advanced section shows only Reading time | **dropped** (part 4) | — | `03-gadgetbridge` (tagged `android-only`) |
| A settings file that cannot be read at all is set aside (`settings.preferences_pb.unreadable`, beside it) and the app starts from empty settings, where it used to close at every launch | shared `data/UnreadableSettings`, given to the store built in `JustMyWeatherApp.kt` (`files/datastore/`) | the same handler, given to the store built in `IosApp` (`Documents/`) | parity | — | none: needs a damaged file, covered by `UnreadableSettingsTest`; checked by hand on the API 35 emulator and the iPhone simulator, 2026-12-27 |

Toolchain follow-up that touches both platforms: just-my-weather-nyt.11
(AGP 9.1 and compileSdk 37, then Compose Multiplatform 1.12).

---

## 2. Divergence ledger

Every place the platforms run different code. Each entry is **justified**
(the difference is inherent to the platform, or chosen on purpose) or
**open** (a gap someone still owes).

### Re-derive the list

The `expect` declarations live in `shared/src/commonMain`, and each one has
an `actual` in `androidMain` and in `iosMain`. This lists all three (run
from the repo root):

```bash
git grep -nE '^(internal )?(expect|actual) ' -- shared/src
```

On 2026-10-13 that printed 36 lines: 12 `expect` declarations in 7
`commonMain` files, plus 12 `actual`s on each platform. Each file appears
in the table below.

The Swift twins are one file per Android service, named after the service
they mirror:

```bash
ls iosApp/JustMyWeather/Platform
```

On 2026-10-13: `AdsService.swift`, `AlertRefresh.swift`,
`IosPlatformImpl.swift`, `LocationService.swift`, `Notifier.swift`,
`StoreService.swift`, `SupportService.swift`. Added 2026-11-04:
`AdsRules.swift`, the decisions `AdsService` makes from plain values (id
parsing, which consent regime applies, whether Apple's tracking prompt may
follow, whether a US opt-out is on file), kept SDK-free so
`AdsRulesTests` covers them without Google's SDKs. Added 2026-12-18:
`AdsSeams.swift`, the protocols `AdsService` reaches Google's two SDKs,
Apple's tracking prompt, the app's active state and the clock through,
with the real calls behind each, so `AdsServiceTests` covers the order of
events with fakes.

The Kotlin twins in `iosMain` that are not `actual`s (they implement a
common interface instead):

```bash
git grep -lE '^(class|object|interface|fun) ' -- shared/src/iosMain
```

If a re-run shows a file or declaration with no row below, it is an
unaudited divergence. Add a row, justified or open.

The one value-level fork in common code is `currentPlatform`
(`Platform.kt`). Find its uses with
`git grep -n 'currentPlatform ==' -- shared/src/commonMain`. On 2026-10-13
it is used three times, all in `ui/settings/AppSettingsScreen.kt`: hide the
Gadgetbridge section on iOS, choose the iOS privacy-policy URL, and choose
the App Store wording (`onStore`).

### `expect` / `actual` (Kotlin)

| Declaration (commonMain) | Android `actual` | iOS `actual` | Verdict |
|---|---|---|---|
| `Platform.kt`: `currentPlatform` | `Platform.ANDROID` | `Platform.IOS` | **Justified.** This is the one place a platform name is spelled. Its three uses are listed above. |
| `billing/PurchaseHost.kt`: `expect open class PurchaseHost` | `typealias` to `android.app.Activity` (Play Billing needs one) | `typealias` to `UIViewController` | **Justified.** The shared code only passes it from the host to the gateway. |
| `data/places/TextFold.kt`: `decomposeCanonically` | `java.text.Normalizer` NFD | `NSString.decomposedStringWithCanonicalMapping` | **Justified.** Same Unicode operation, pinned by `FormattingParityTest`, which passes on the JVM and the iOS simulator. |
| `region/CountryLocale.kt`: `isoCountryCodes`, `englishCountryName`, `countryDateTimePatterns` | `java.util.Locale` + `java.time` | `NSLocale` + `NSDateFormatter` | **Justified, with a known difference.** For a country *not* in the registry's prepared list, the date order and clock are derived from each platform's CLDR data, and Java and Apple ship different CLDR versions, so a few unprepared countries may read differently. Prepared regions (every region we ship to) write their date order and clock down in `Regions.kt`, so they are unaffected. |
| `ui/TestTags.kt`: `Modifier.exposeTestTags()` | `testTagsAsResourceId = true`, so Maestro and Espresso see test tags as resource ids | no-op: Compose on iOS already maps `testTag` to the accessibility identifier | **Justified.** |
| `ui/theme/SansFamily.kt`: `sansFamily()` | `FontFamily.SansSerif` (the system's Roboto) | bundled Roboto, four weights (`shared/src/iosMain/composeResources/font/`, SIL OFL in `ROBOTO-OFL.txt`) | **Justified.** SF Pro sets wider than Roboto, and the glance, sized and tested against Roboto, truncated and wrapped. |
| `view/TimeFormat.kt`: `LocalDate/LocalTime/LocalDateTime.format(TimePattern)`, `fixedDecimals` | `DateTimeFormatter.ofPattern(p, Locale.ENGLISH)`; `String.format(Locale.US)` | `en_US_POSIX` `NSDateFormatter`; half-up `NSNumberFormatter` | **Justified.** Android's side is the shipped code, unchanged. `FormattingParityTest` pins clock, date and number output on both. `fixedDecimals` also builds MET Norway request URLs and point-cache keys, so both must stay byte-identical. |

### Kotlin twins in `iosMain` (common interface, iOS implementation)

| iOS file | Android twin | Common contract | Verdict |
|---|---|---|---|
| `IosApp.kt` | `MainActivity` + `AppContainer` (`JustMyWeatherApp.kt`) | `AppGraph`, `AppRoot`, `AppViewModels` | **Justified.** Each host builds the same graph from its own parts. iOS builds ViewModels once for the app's life (no configuration changes to survive). |
| `IosApp.kt`: `StoreKitGateway` | `PlayBillingGateway` | `BillingGateway` | **Justified.** StoreKit 2 has no acknowledge step and no purchase tokens: a verified transaction is the entitlement, so every owned product reads as purchased and acknowledged, and `acknowledge` returns true. |
| `IosBridges.kt`: `StoreBridge`, `AdsBridge`, `IosPlatform` | — | — | **Justified.** Callback-shaped protocols the Swift twins implement, so Swift needs no Kotlin coroutines. `IosApp` adapts them to the common contracts. |
| `data/nws/UrlSessionTransport.kt` | `OkHttpTransport` | `HttpTransport` | **Justified.** The plan named Ktor's Darwin engine. Ktor 3.5 needs kotlinx-coroutines 1.11 and the app is on 1.9, so about fifty lines of `NSURLSession` avoid the version skew. Same 10 s timeout; NWS uncached, MET Norway with a small URL cache; failures are okio's `IOException`, which on Android is `java.io.IOException`. |
| `data/places/BundlePlaceSource.kt` | `AssetPlaceSource` | `suspend () -> PlaceCatalog` | **Justified.** The same `places.tsv`; `iosApp/project.yml` copies it from `app/src/main/assets`, so there is one file. |
| `alerts/IosAlertSoundPreview.kt` | `alerts/AlertSoundPreview.kt` | `AppRoot`'s `onPreviewAlertSound` | **Justified.** Playing a file is each platform's own: a `Ringtone` at notification volume on Android, an `AVAudioPlayer` on iOS, on an ambient audio session so a preview mixes with what the user is listening to and does not stop it. Both stop the preview still playing before starting another, and both stay quiet on a silenced phone, as the alert would. One `alert_chime.wav`; `BundledAlertSoundsTest` holds its three homes together (res/raw, the keep entry, the iOS bundle). |
| `region/IosRegionSignals.kt` | `AndroidRegionSignals` | `RegionSignals` | **Justified.** An iPhone app cannot read a mobile-network country, so iOS uses the App Store storefront and the device time zone instead. Android returns null for both, so its order and answers are unchanged. See docs/REGIONS.md "On iOS". |

### Swift twins (`iosApp/JustMyWeather/Platform/`)

| Swift file | Android twin | Common contract | Verdict |
|---|---|---|---|
| `LocationService.swift` | `location/LocationProvider` | `LocationSource` | **Justified.** CoreLocation, when-in-use, reduced accuracy, last fix only. **Order differs from Android, justified:** on a first launch iOS asks for location first, then the consent flow (`JustMyWeatherApp.swift`, `LocationService.start(then:)`); Android asks after consent. The InMobi CMP's page (the iPhone's consent platform until 2026-12-17) asked WebKit for geolocation itself, so an unanswered location question put the system prompt over the consent form (seen over an EEA VPN 2026-11-15, after App Review's 5.1.1(iv) rejection of 0.4.2 (4) for a confusing prompt order). Answered first, nothing can land on the form; Apple's ATT prompt still comes only after consent. |
| `Notifier.swift` | `alerts/AlertNotifier` | `AlertNotifications` | **Justified.** Same titles and bodies; quiet hours `.passive`, safety alerts `.timeSensitive`. A rule's sound is set on each notification here and by the channel on Android, which has to keep one channel per sound. Apple honours `.timeSensitive` only with the Time Sensitive Notifications entitlement, which `iosApp/JustMyWeather/JustMyWeather.entitlements` declares; the App ID must carry the matching capability (docs/APP_STORE.md, step 1). |
| `AlertRefresh.swift` | `alerts/AlertWorker` (scheduling only) | `IosPlatform.scheduleAlertRefresh`, shared `AlertCheck` | **Justified (plan decision 2).** WorkManager runs on schedule. `BGAppRefreshTask` only takes "not before N minutes" (at least 15) and iOS decides the rest; with Background App Refresh off it never runs. The check itself is the shared `AlertCheck`, not a Swift copy. |
| `StoreService.swift` | `billing/PlayBillingGateway` | `StoreBridge` → `BillingGateway` | **Justified.** StoreKit 2; `RemoveAdsManager` makes every decision. Transactions that change outside the purchase sheet (`Transaction.updates`: an Ask to Buy approved later, a refund) are finished and forwarded through `StoreBridge.onTransactionUpdate`, as Play Billing's purchase listener does on Android. Restore purchases calls `AppStore.sync()` (StoreKit 2's restore, which may ask the user to sign in) and then re-reads `Transaction.currentEntitlements`; Android's `restorePurchases` is `queryPurchasesAsync`, the only restore Play has. App Review does expect the sync behind a distinct Restore button: 0.4.0 (3) was rejected under 3.1.1 on 2026-11-02 for the old text link that read the entitlements only (just-my-weather-i3b). |
| `AdsService.swift` | `ads/AdsConsent` + `ads/ConsentGateway` (`UmpConsentGateway`) + `ads/GoogleAds` + `ads/AdBanner` + `ads/AdsRules` | `AdsBridge` (iOS only) | **Justified.** Ads consent stays a per-platform twin with no common class: iOS adds Apple's ATT prompt after the consent platform, only where ads may run, and the two flows are shaped too differently for one class to fit both. Requests carry no personalization flag on either platform (decision 4). On iOS Google's UMP gates, ATT follows only a yes on its form (or comes alone where no form applies), then Google Mobile Ads starts and the banners load. Android is the same without ATT. Consent reaches the SDK through the stored IAB strings on both. `AdsRules.kt` and `AdsRules.swift` each hold their own platform's decisions (`AdsRulesTest`, `AdsRulesTests`). |
| `SupportService.swift` | `support/SupportIntents` | `SupportHost` | **Justified.** OSLogStore (the app's own process, last 50 lines) in place of the app's own logcat; Mail with a `mailto:` fallback in place of `ACTION_SENDTO`. |
| `IosPlatformImpl.swift`: `openStoreListing()` | `support/StoreListing` | `IosPlatform.openStoreListing` | **Justified.** Android opens the Play listing. iOS opens `https://apps.apple.com/app/id<id>?action=write-review`, with the id read from `JMWAppStoreID` in `Info.plist` (6822450301, set 2026-10-13, just-my-weather-k7j). Should the key ever be empty, the row falls back to `SKStoreReviewController.requestReview`, which Apple rate-limits and never shows in TestFlight. The page only resolves once the app is live on the store. |
| `IosPlatformImpl.swift`: the rest | `MainActivity` (permissions, version line) | `IosPlatform` | **Justified.** Notification permission, the version line, Background App Refresh status, the presenting view controller. |

### Outside the code

| Where | Divergence | Verdict |
|---|---|---|
| `.maestro/*.yaml` | `checked:` assertions on switches and `hideKeyboard` run on Android only (`when: platform: Android`): iOS reports no switch state to Maestro, and its number pad has no dismiss key (the Add button beside the field is tapped instead — justified). On iOS, 01-customize and 07-forecast still check their switch's visible effect, but the switch taps in 02-alerts (rule on/off, quiet hours) and 05-safety-alerts (the opt-in default) go **unchecked**. | **Open** — just-my-weather-nyt.14. |
| `.maestro/07-forecast.yaml` | Back closes a sheet on Android; on iPhone a tap on the scrim above it does. | **Justified.** |
| `.maestro/03-gadgetbridge.yaml` | Tagged `android-only`; `scripts/e2e.sh ios` excludes the tag. | **Justified** (part 4). |
| Store wording | The Settings strings that name the store have an `_ios` variant (App Store, Apple Account), chosen by `onStore`. The privacy policy URL differs: `/justmyweather/privacy` vs `/justmyweather/privacy-ios`. | **Justified.** |
| `RegionSource.DEVICE_SETTINGS` copy | The Region & units screen says "from your phone's language settings". On iOS the clue is the Region setting (`NSLocale.currentLocale.countryCode`), not the language. | **Open, minor copy.** |

---

## 3. Deferred

### Home screen widgets (decision B3)

Not in the first iOS release. They may return through WidgetKit. Android's
Glance widgets are unchanged.

The two platforms build widgets on different models, so a port is a
redesign of the refresh and storage, not a copy:

| | Android (today) | iOS (WidgetKit) |
|---|---|---|
| Drawing | Jetpack Glance, rendered to RemoteViews | SwiftUI views in a widget extension. Compose does not run there, so the tile drawing would be written again in SwiftUI. |
| Refresh | `WidgetRefreshWorker` fetches every 15 minutes for all widgets into one `WidgetData` | The app hands WidgetKit a timeline of entries. iOS decides when to reload, against a daily budget, so 15-minute freshness is not guaranteed. |
| Data | DataStore in the app's own storage, mirrored into Glance's per-widget state (`WidgetState`) | The widget is a separate process, so config and data need an App Group container both can read. Today the settings file lives in the app's own Documents directory (`IosApp.settingsFile`). |
| Configuration | `WidgetConfigureActivity`, reusing Customize's pickers | App Intents-based configuration, in Swift. |

## 4. Dropped

### Gadgetbridge hand-off (decision B2)

Gadgetbridge is an Android app that relays data to watches. There is
nothing on iOS to hand off to, so the feature stays Android-only behind its
existing seam (`app/…/data/gadgetbridge/`). The setting is a common stored
value (`GadgetbridgeSettingsRepository`) because Settings reads it on
both platforms; iOS never shows it. `IosApp` passes a no-op where Android
passes the exporter.

---

## Last iOS build

The shared commit the most recent iOS build (TestFlight or App Store) was
cut from. Update it after every iOS cut; `scripts/ios/release-testflight.sh
--confirm-upload` prints the line to paste. `scripts/release-drift.sh` reads
the first `shared-commit:` line in this section and lists the `shared/`
commits since then, which is the shared code iOS has not shipped yet.

shared-commit: c71e5c6
