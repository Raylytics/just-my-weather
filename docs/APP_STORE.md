# App Store runbook

Detailed reference for iOS releases: the iOS twin of `docs/PLAY_STORE.md`.
CLAUDE.md "iOS app" has the day-to-day commands. This file has the
bootstrap, the release procedure, and the gotchas carried over from
open-frame (`../open-frame/docs/APP_STORE.md`), which uses the same scripts
and the same Apple account.

Store copy lives in `store-assets/app-store-listing.md` (every App Store
Connect field) and `store-assets/privacy-policy-ios.md`. Per-version notes go
in `docs/RELEASES.md` under "iOS".

Builds have gone to TestFlight since 2026-10-13 (build 2); `docs/RELEASES.md`
("iOS") has each one and where it stood with App Review. The steps below
marked with a bd id were human hand-offs when this file was first written
(2026-10-13); check the tracker before acting on one.

## Account

- Apple Developer team: confirmed 2026-10-13, Paid Apps agreement active.
- The same Raylytics account already publishes open-frame on the App Store.
  Its App Store Connect API key and Apple Distribution certificate can be
  reused for this app (just-my-weather-06n).
- Public contact: `evan@raylytics.io`, as on Android.

## Bootstrap (first time for this app)

Do these in order. Each one is a hand-off to Evan unless it says otherwise.

### 1. Bundle id — just-my-weather-r6d

Register the explicit App ID `io.raylytics.justmyweather` under
Certificates, Identifiers & Profiles. It matches Android's applicationId.
open-frame had to use a different id on iOS because `com.openframe` was
taken on Apple. Here the name was free on both stores, so one id serves both
apps and the one Maestro suite (`APP_ID` in `scripts/ios/common.sh`
and `scripts/e2e.sh`).

Capabilities: **In-App Purchase** and **Time Sensitive Notifications**.
Push Notifications is not needed: every notification is local.

Time Sensitive is there for safety alerts, which post with `.timeSensitive`
(`Platform/Notifier.swift`) so a tornado warning gets through Focus. The app
declares the entitlement in `iosApp/JustMyWeather/JustMyWeather.entitlements`
(`CODE_SIGN_ENTITLEMENTS` in `project.yml`). The App ID must have the
matching capability **before** `create-profile.sh` runs: a profile made
without it does not carry the entitlement, and signing fails. If the App ID
was registered first, tick the capability and run `create-profile.sh`
again. (The hand-off text in just-my-weather-r6d lists In-App Purchase only.)

### 2. App Store Connect record and Remove Ads — just-my-weather-k7j

- New App: iOS, name `Just My Weather`, English (U.S.), bundle id above,
  SKU `justmyweather-ios`.
- In-App Purchase: **Non-Consumable**, product id
  **`remove_ads_just_my_weather`**, **USD 0.99**. (App Store product ids
  are unique across the developer account and open-frame owns
  `remove_ads`; the shared code still says `remove_ads`, and
  `billing/AppStoreProducts.kt` translates at the iOS gateway.) display name
  "Remove ads", description "One purchase removes the banner for good."
  It shows "Missing Metadata" until a build is attached, which is expected.
  Review wants a screenshot of the purchase; take one from the simulator.
- Category **Weather**. Age rating: **Advertising: Yes** (see "Gotchas").
- Every field's value is in `store-assets/app-store-listing.md`.
- Copy the app's numeric **Apple ID** (App Information → Apple ID) into
  `JMWAppStoreID` in `iosApp/JustMyWeather/Info.plist`. Settings →
  Rate opens the App Store's write-review page with it; while it is empty
  the row falls back to Apple's rate-limited review prompt, which never
  shows in TestFlight.

### 3. AdMob ids

The iPhone app serves its banner through Google Mobile Ads (AdMob) and
takes its consent forms from Google's User Messaging Platform (UMP). It
did in 0.4.0, ran Appodeal behind the InMobi CMP from 0.4.2 to 0.5.0 (10),
and went back on 2026-12-17, the AdMob account reinstated (the story is
in "Gotchas" below). Android followed on 2026-12-28.

`iosApp/Config/AdMob.xcconfig` (gitignored, example committed) carries
`ADMOB_APP_ID` and `ADMOB_BANNER_UNIT_ID`; Info.plist reads them as
`GADApplicationIdentifier` and `JMWBannerUnitID`. Neither is a secret
(both ship in the binary). Without the file both fall back to Google's
sample ids, and `archive.sh` (so every cut) refuses a build that carries
the samples or the example's placeholders. A Debug build takes the real
app id, because the consent messages belong to the app id and the consent
paths have to be checked on the messages users get, and always Google's
sample banner unit, so it never requests a live ad.

The consent messages are set up in **AdMob > Privacy & messaging**, not in
this repo, and the build's behaviour follows them. As of 2026-12-18 the
iOS app there has a European regulations message (the consent form), no
IDFA explainer message (unpublished that day: `docs/APP_REVIEW.md`, rule
3) and no US states message.
`scripts/ios/check-consent-paths.sh` prints what a network gets and walks
every path; rerun it after any change in that console.

Info.plist also carries Google's 50 SKAdNetwork ids and
`NSUserTrackingUsageDescription`.

### 4. team.properties and the API key

```bash
cp iosApp/team.properties.example iosApp/team.properties   # gitignored
```

Fill in the 10-character team id, then the App Store Connect API key:
App Store Connect → Users and Access → Integrations → Keys → **+**, role
**App Manager** (or reuse open-frame's key). Apple lets you download the
`.p8` file once. Keep it in `~/.appstoreconnect/private_keys/` (one of the
paths altool searches) and never commit it. `.gitignore` blocks
`**/AuthKey_*.p8` as a backstop. Environment variables `IOS_TEAM_ID`,
`IOS_ASC_KEY_ID`, `IOS_ASC_ISSUER_ID` and `IOS_ASC_KEY_PATH` override the
file.

### 5. Signing — just-my-weather-06n (with an agent)

```bash
scripts/ios/setup-team.sh                  # team id into the gitignored Team.xcconfig
scripts/ios/register-device.sh <UDID>      # at least one device on the team
# Xcode → Settings → Accounts → team → Manage Certificates → + → Apple Distribution
scripts/ios/create-profile.sh              # App Store profile "Just My Weather App Store"
```

- **`setup-team.sh`** writes `iosApp/Config/Team.xcconfig` (gitignored,
  `DEVELOPMENT_TEAM = <id>`) and touches nothing tracked: `Debug.xcconfig`
  and `Release.xcconfig` already `#include? "Team.xcconfig"` (the `?` makes
  it a no-op on a clone without one), and the committed
  `iosApp/ExportOptions.plist` keeps its `REPLACE_WITH_TEAM_ID` placeholder —
  `export-ipa.sh` writes the team into the temporary copy it exports with.
  So a release tree stays clean and no developer's team id is committed.
  The team does not go in `project.yml` either: XcodeGen writes
  `project.yml` settings over the xcconfigs, so even `DEVELOPMENT_TEAM: ""`
  there blanks the team. `archive.sh` checks this by name before it builds.
- **`register-device.sh`** registers a UDID through the App Store Connect
  API. A fresh team needs one registered device before automatic Development
  signing (which `archive.sh` uses) can make a profile. `idevice_id -l`
  (`brew install libimobiledevice`) reads a connected iPhone's UDID.
- **The Apple Distribution certificate** is installed by hand in Xcode.
  Skip this if open-frame's is already in this keychain.
- **`create-profile.sh`** creates the App Store provisioning profile through
  the API and installs the `.mobileprovision` locally. It is idempotent: when
  the profile already exists, it downloads it again.

After this, every release is one command with no GUI.

### 6. Availability — just-my-weather-aoi

Pricing and Availability → Availability: select **only the 15 live
regions** (US, CA, AU, NZ, GB, IE, IN, PH, NG, ZA, PK, KE, GH, SG, MY) and
leave "make available in new countries automatically" **off**. This mirrors
Play, where regions are opened deliberately (docs/REGIONS.md, "On iOS").
Every storefront opened here also needs a row in `region/Storefronts.kt`.

### 7. Privacy labels and the policy — just-my-weather-kvr

The policy source is `store-assets/privacy-policy-ios.md`, to be hosted at
`https://raylytics.io/justmyweather/privacy-ios` from the `raylytics-site`
repo. The app already links that URL from Settings → About
(`PRIVACY_POLICY_URL_IOS` in `ui/settings/AppSettingsScreen.kt`), so the
page must be live before review.

The labels are entered in App Store Connect → App Privacy. Do not answer from
memory or from this file. Take the answers from the **archive's privacy
report** (Xcode Organizer → the archive → Generate Privacy Report). That
report merges the privacy manifests of the ad SDKs (Google Mobile Ads and
Google's User Messaging Platform) into the app's own.
Without Xcode's UI, the same merge is a script over every
`PrivacyInfo.xcprivacy` in the `.xcarchive`; the 2026-11-04 rehearsal's
result is `build/release-prep/privacy-report.md` (not tracked; regenerate
from the archive that is uploaded).

- The app itself collects nothing. It sends only forecast coordinates to NWS
  and MET Norway.
- The ad SDKs collect data, so the answer to "Do you or your third-party
  partners collect data?" is **Yes**.
- For reference, open-frame (same SDKs) entered, after correcting an earlier
  "No data collected": Device ID (tracking: yes), Coarse Location, Product
  Interaction, Advertising Data, Crash Data, Performance Data, Other
  Diagnostic Data (`../open-frame/store-assets/app-store-listing.md`, "App
  Privacy").
- Settled 2026-10-13 from the first (AdMob) archive: the merged manifests
  matched open-frame's table (Device ID, Coarse Location, Product
  Interaction and Advertising Data linked; the three diagnostics types not
  linked; only Device ID used for tracking). Those answers, still in
  `store-assets/app-store-listing.md` "App Privacy", are AdMob's and are
  **superseded** by the Appodeal archive: its merged report declares 13
  data types and marks most of them as used for tracking (Device ID, User
  ID, Purchase History, Product Interaction, Advertising Data, Coarse and
  Precise Location, Performance and Crash Data among them), with one
  tracking domain (myTarget's). Entered from build 7's archive and
  published 2026-11-29; `store-assets/app-store-listing.md` "App Privacy"
  has the table.
- **Back to the AdMob answers with the AdMob build (2026-12-17).** Google's
  two manifests declare seven data types, with only Device ID used for
  tracking and no tracking domain: the 2026-10-13 table again. The labels
  published 2026-11-29 are the Appodeal archive's and overstate this
  build; re-enter them from the archive that is submitted
  (`store-assets/app-store-listing.md` "App Privacy" has both tables).

## Releasing (day-to-day)

```bash
scripts/ios/release-testflight.sh                   # rehearsal: gates, archive, export, validation; no bump, no upload
scripts/ios/release-testflight.sh --confirm-upload  # the real cut, with Evan's go-ahead for THIS upload
```

**Release confirmation gate.** Uploading any build to App Store Connect
(TestFlight internal included) and submitting any version for review each
need Evan's explicit go-ahead for that specific upload or submission, given
in the current exchange. An earlier go-ahead does not carry forward to a
respin. `--confirm-upload` is how that go-ahead is spelled; an agent never
passes it on its own initiative. Running `upload-testflight.sh` directly
also uploads, under the same rule. See CLAUDE.md "Release confirmation gate".

The orchestrator runs, and stops at the first failure:

0. `scripts/release-drift.sh`: an advisory report of the `shared/` commits
   iOS has not shipped. It never blocks.
1. Refuses a tree with uncommitted changes to tracked files, or with
   untracked files under `app/src`, `shared/src` or `iosApp/JustMyWeather`
   (they would be built in).
2. Refuses a build that would carry Google's sample AdMob ids, the
   example's placeholders, or no `iosApp/Config/AdMob.xcconfig`
   (`require_ads_configured`).
3. `scripts/verify.sh` (the JVM gate), then `./gradlew :shared:allTests`
   (the shared module's iOS tests, which need a Mac).
4. `scripts/sync-version.sh --check`: `VERSION`, Android `versionName` and
   iOS `MARKETING_VERSION` agree.
5. `bump-build-number.sh`: `CURRENT_PROJECT_VERSION` + 1 in
   `iosApp/project.yml`. Real cut only.
6. `archive.sh`: `xcodegen generate`, then a Release archive at
   `build/ios/JustMyWeather.xcarchive`. The target's pre-build phase runs
   `./gradlew :shared:embedAndSignAppleFrameworkForXcode`, so the first
   Release archive is slow (Kotlin/Native release linking), not stuck.
7. `export-ipa.sh --method app-store-connect`: the IPA, signed manually.
8. `upload-testflight.sh`: `xcrun altool`. It greps altool's output,
   because altool can exit 0 on a validation failure. It refuses an IPA
   whose build number is not the one in `iosApp/project.yml`. Real cut only.
   The uploaded build's archive is then kept as
   `build/ios/archives/<version>-<build>.xcarchive`; that is the one to
   make the privacy report from.

The rehearsal leaves the tree clean. It archives with the *next* build
number, the one the cut will bump to (`archive.sh --build-number`, an
xcodebuild setting, nothing written to `project.yml`), and then asks App
Store Connect to validate the IPA. So a rehearsal that passes has shown
that the cut's upload would be accepted. With the current number the
validation failed on "bundle version must be higher" once that number was
on App Store Connect, and that error hid any other (seen 2026-12-17). The
rehearsal's IPA and archive are moved to `build/ios/rehearsal/`, where
`upload-testflight.sh` and `export-ipa.sh` do not look: they carry a number
no commit records, and are not for uploading.

After a real cut:

```bash
git commit iosApp/project.yml -m "chore(release): iOS build N to TestFlight"
```

Then log the cut under "iOS" in `docs/RELEASES.md`, and set
`shared-commit:` in docs/PARITY.md "Last iOS build" to the commit the build
was cut from. The script prints both lines. If the run fails after the bump,
it says whether the number is burned (Apple saw the upload) or can be undone
with `git checkout iosApp/project.yml`.

The Maestro suite is not run by the orchestrator. Run it on the simulator
against the commit being cut first (`scripts/e2e.sh ios <udid>`; CLAUDE.md
"iOS app").

**A build headed for review, not only TestFlight, also goes through
`docs/APP_REVIEW.md` "Before every submission"**: the consent and tracking
paths (`scripts/ios/check-consent-paths.sh <udid>`, on the iPhone
simulator and the iPad one; it walks the EEA form too, on Google's debug
geography) and the reviewer notes read against the build. Four rejections
came from paths nobody had walked.

### Versioning

- `VERSION` (repo root) is the one semver for both apps.
  `scripts/sync-version.sh` writes it into Android's `versionName` and iOS's
  `MARKETING_VERSION` (`iosApp/project.yml`); `--check` only verifies.
  Plain `MAJOR.MINOR.PATCH`: App Store Connect rejects a suffix in
  `CFBundleShortVersionString`.
- `CURRENT_PROJECT_VERSION` (`CFBundleVersion`) is iOS's own build counter.
  It must increase on every upload, failed ones included, and is
  independent of Android's `versionCode`.
- A version that reached production on either store is frozen (CLAUDE.md
  "Versioning"). Bump `VERSION` first when behaviour changed.
- The platforms ship on their own schedules (plan decision 8). Drift is
  allowed and reported, not blocked.
- Never edit versions in the generated `.xcodeproj`; it is regenerated
  from `project.yml` and not committed.

### TestFlight: internal, not external

To test on our own devices, attach the build to an **Internal Testing**
group. Internal has no Beta App Review and is available within minutes of
processing. External testing needs Apple's review (a day or more). If a
build shows "Ready to Submit" with a "Remove from Review" button, it went to
External by mistake: pull it back and attach it to Internal.

### Local StoreKit testing

No App Store Connect record is needed to test Remove Ads:

- `iosApp/JustMyWeather/Products.storekit` defines `remove_ads_just_my_weather` as a
  non-consumable at 0.99, US storefront.
- The scheme's Run action uses it (`storeKitConfiguration` in
  `project.yml`), so on a simulator the product can be bought and restored
  with no sandbox account. It is excluded from the shipped app.
- `iosApp/JustMyWeatherTests/StoreServiceTests.swift` drives
  `StoreService` through `SKTestSession` over the same file. Its four tests
  cover the $0.99 offer, a bought product being owned, nothing bought
  meaning nothing owned, and an unknown product having no offer. Run them
  with `xcodebuild test` (CLAUDE.md "iOS app").
- A sandbox purchase on a real device from a TestFlight build is a separate
  step of the first release (just-my-weather-nyt.10).

## Gotchas (from open-frame, and where they apply here)

- **Embedded frameworks can fail App Store Connect's plist checks.**
  Appodeal 4.4.0 and its nine adapters did (four-part
  `CFBundleShortVersionString`, two `CFBundleSupportedPlatforms`, a
  `MinimumOSVersion` under the binary's; ITMS-90060, 91177, 90208; build
  4's upload was rejected 2026-11-04). `archive.sh` still runs
  `scripts/ios/fix-framework-plists.sh` on the archived app, which repairs
  such values and re-signs; with Google's two frameworks it finds nothing
  to do. `scripts/ios/validate-ipa.sh` (altool `--validate-app`, no
  upload) runs after every export, in the rehearsal and before the real
  upload, so a rejection never spends a build number.
- **Age Rating: "Advertising" must be Yes.** Apple's automated scan finds
  the ad SDK (Google Mobile Ads). open-frame's 1.5.1 review was halted on
  2026-10-10 because the descriptor was unset. The fix is metadata only.
  Never answer that there are no ads.
- **Export uses manual signing.** `signingStyle: automatic` sends export
  through Apple's cloud signing, which an App Manager-role API key may not
  drive ("Cloud signing permission error", "No profiles for X were found").
  `export-ipa.sh` writes a temporary ExportOptions with `signingStyle=manual`
  and the profile pinned by name (`IOS_APP_STORE_PROFILE_NAME` in
  `scripts/ios/common.sh`, "Just My Weather App Store"). The committed
  `ExportOptions.plist` stays as it is. Rename the profile in the portal
  only together with that constant.
- **Archive needs a registered device.** The archive is development-signed
  with `-allowProvisioningUpdates`, and automatic Development signing fails
  on a team with no devices. Run `register-device.sh` first.
- **A regenerated Distribution certificate makes the profile stale.** The
  certificate expires yearly. After a new one, export fails with
  "Provisioning profile … doesn't include signing certificate". Fix:
  ```bash
  rm ~/Library/Developer/Xcode/UserData/'Provisioning Profiles'/*.mobileprovision
  rm ~/Library/MobileDevice/'Provisioning Profiles'/*.mobileprovision
  scripts/ios/create-profile.sh
  ```
  The first command deletes every cached profile on the machine, open-frame's
  included. `create-profile.sh` restores this app's; run open-frame's for its
  own.
- **Export compliance** is answered in `Info.plist`:
  `ITSAppUsesNonExemptEncryption = false` (HTTPS only).
- **Privacy manifest.** `iosApp/JustMyWeather/PrivacyInfo.xcprivacy`
  declares the required-reason APIs (SystemBootTime 35F9.1, UserDefaults
  CA92.1, DiskSpace E174.1 / 85F4.1, FileTimestamp 3B52.1 / C617.1 /
  0A2A.1), taken from open-frame's reviewed manifest. It collects no data
  types. App Store Connect emails a warning within minutes of an upload if
  the manifest is missing or malformed. Update it when a dependency adds a
  required-reason API.
- **`NSPrivacyTracking` is false at the app level**, as in open-frame. The
  app's own code does no tracking. The ad SDKs declare their own tracking
  in their own manifests (Google Mobile Ads marks Device ID as used for
  tracking), and the archive's privacy report merges them. **Re-check this at review.** If Apple reads the app-level `false` as
  contradicting the "Data Used to Track You" label, the fix is a manifest
  change and a new build. open-frame ships the same arrangement (its
  roborev #5443); whether a review has examined it there is unverified.
- **"The build you uploaded was not valid"** usually means a duplicate
  `CFBundleVersion`. Bump, rebuild, upload again. The number is burned.
- **A stuck submission blocks everything else.** A submission left in
  `UNRESOLVED_ISSUES` still holds the app version, and a new submission then
  reports "add an app version" even though one exists. Resolve or withdraw
  the old submission. The App Store Connect API shows the conflict
  (`GET /v1/reviewSubmissions?filter[app]=<appId>`); the web UI does not.
- **Restore purchases is a review requirement (3.1.1), not a nicety.**
  0.4.0 (3) was rejected on 2026-11-02 (submission b4b3ba3e): "the app
  offers In-App Purchases that can be restored but does not include a
  'Restore Purchases' feature". The build had "Already bought it? Restore
  purchase" as a text link, shown only while the product was still for
  sale, and it re-read `Transaction.currentEntitlements` without
  `AppStore.sync()`. Apple's note: "automatically restoring purchases on
  launch will not resolve this issue". What satisfies it, and what the app
  does since just-my-weather-i3b: a distinct **Restore purchases** row in
  Settings > Ads, present in every state of the section (bought, no ads
  for now, for sale), whose tap calls `AppStore.sync()` and then re-reads
  the entitlements (`StoreService.restore`). Keep it visible after the
  purchase: the reviewer buys first, then looks for Restore.
- **The purchase must be findable whatever the reviewer chose in the
  consent form (2.1(b)).** 0.5.0 (6) was rejected on 2026-11-28 (submission
  b4b3ba3e, iPhone 17 Pro Max, iOS 27.2.1) on two "Information Needed"
  items: "we are unable to locate the App Tracking Transparency permission
  request" and "we cannot locate the In-App Purchases, such as Remove ads".
  Both fit one state: the consent platform had not allowed ads on the
  review device (the form declined or left unanswered, or the CMP not
  reached). There the app asks for no tracking, which is right, and App
  Settings > Ads showed "No ads for now" in place of the purchase, which
  left the reviewer nothing to find. Since build 7 Remove ads is offered
  until it is bought, with the "No ads for now" note above it where no
  banner can show (`AdsSection` in `AppSettingsScreen.kt`;
  `.maestro/12-remove-ads.yaml` guards it). The tracking prompt stays
  behind consent (decided 2026-11-28: asking to track someone who has just
  declined consent would be wrong), so the reviewer notes give the taps
  that lead to it, and a recording from a physical iPhone goes with the
  submission.
- **Why the iPhone app left Appodeal and the InMobi CMP (2026-12-17).**
  Four rejections in a row, the last two from things that stack did by
  itself: `Appodeal.initialize` runs Appodeal's bundled consent manager,
  which asked Apple's tracking question on its own after an opt-out
  (0.5.0 (7), 5.1.1(iv)) and, in the TCF regions, showed a second consent
  form after the InMobi one, even after "Ask App Not to Track"
  (just-my-weather-gj5m, found on build 10 before it was submitted).
  Appodeal documents no switch for either. With Google's two SDKs the
  only things that ask are this app's own rule and, where the AdMob
  account has an IDFA explainer message published, UMP after its
  explainer; `scripts/ios/check-consent-paths.sh` counts every request
  in the system log on every path. `docs/APP_REVIEW.md` has the history.
- **Google's consent form has no "Do not consent" on its first showing.**
  As configured in AdMob on 2026-12-17 the first-launch form offers
  Consent and Manage options; refusing is Manage options > Confirm
  choices (every switch starts off, also after an earlier Consent). The
  form opened from Privacy choices in a later launch adds a Do not
  consent button. The reviewer notes spell the refusal out that way.
- **Maestro reads Google's form as visible when it is not.** UMP keeps the
  form loaded off screen, so `assertNotVisible: 'Manage options'` fails on
  a plain glance. The consent-path script checks on the log instead.
- **(History, the InMobi CMP.) The TCF form's first-layer AGREE did nothing in this app (fixed for
  build 7, just-my-weather-2c8).** The InMobi CMP (2.4.2) loads that
  screen's nib without an owner, so AGREE's action has no target and UIKit
  sends it along the responder chain from the window's first responder.
  Compose Multiplatform keeps its own input view first responder, under the
  form, and the tap never reached the CMP. DISAGREE and More options have
  real targets, which is why they worked and AGREE alone was dead: a
  European reviewer could only decline, and then there is no ATT request.
  `AdsService.releaseFocusUnderForm` resigns that first responder every
  half second while a form is up (a CMP field of its own is left alone).
  Gone with the InMobi CMP: Google's form is a web dialog presented by its
  own view controller, and its buttons were all live on 2026-12-17.
- **ATT asked from an inactive app is lost.** iOS answers at once without
  showing it; `askToTrack` now waits for the next activation instead.
- **iPhone only.** `TARGETED_DEVICE_FAMILY = 1` (plan decision 5). iPads
  install it in iPhone compatibility mode. A universal build needs iPad icons
  and iPad screenshots. Layouts are width-adaptive, so the switch is mostly
  configuration.

### Demo video for review: when to make one

open-frame needs a demo video on *every* submission, because App Review
cannot test it without a Samsung TV (Guideline 2.1, "Information Needed").
This app needs no hardware. A reviewer can use the glance, forecast,
Customize, Places, Region & units and Remove Ads directly.

Two features a reviewer cannot make happen on demand:

- **A personal alert firing.** It depends on the weather crossing the rule's
  threshold, and on iOS choosing to run the background check.
- **A safety alert.** It needs an active NWS warning at the place, which
  only exists in the US and only during severe weather.

So the plan (just-my-weather-nyt.10) includes a short video, attached to the
first submission: on a **physical iPhone, not a simulator, and not an
Android phone** (both apps draw the same UI, so an Android recording is easy
to submit by mistake, and Apple rejects it). Show a rule set with a
threshold that holds right now, its notification arriving, the
notification-permission prompt, the location prompt, and the consent and
tracking prompts. Put the link in App Review Information → **Notes**; a file
attached to a Resolution Center reply does not count. If review later asks
for a video again, Apple's wording means it will ask every time after that.

## Info.plist and permissions

- `NSLocationWhenInUseUsageDescription`: approximate location for the
  weather where you are. When-in-use only, reduced accuracy.
- `NSUserTrackingUsageDescription`: the ATT prompt's text. Asked only
  after a yes on Google's consent form or where no form applies, never on
  top of the form and never after a refusal (`AdsRules.mayAskToTrack`).
- `UIBackgroundModes: fetch` and `BGTaskSchedulerPermittedIdentifiers:
  io.raylytics.justmyweather.alerts`: the background alert check.
- `SKAdNetworkItems` (50): Google's list
  (developers.google.com/admob/ios/3p-skadnetworks), as shipped in 0.4.0.
  Compare it with that page when bumping the Google Mobile Ads pin.
- `GADApplicationIdentifier` and `JMWBannerUnitID` come from
  `Config/AdMob.xcconfig` (step 3).
- `JMWAppStoreID`: the app's numeric App Store id, for the Rate row
  (step 2): `6822450301`.
- Entitlements (`JustMyWeather.entitlements`): Time Sensitive Notifications
  only (step 1).
- Notifications need no plist key. Permission is asked when the user opens
  Alerts.
- Scene lifecycle (`UIApplicationSceneManifest`) from the start, as
  open-frame learned to (its BUG-026).

## Store listing assets

- `store-assets/app-store-listing.md`: every App Store Connect field. Edit
  it first, then paste into App Store Connect.
- `store-assets/privacy-policy-ios.md`: the iOS policy source.
- `store-assets/screenshots/ios/README.md`: sizes and how to capture.
- App icon: `iosApp/JustMyWeather/Assets.xcassets/AppIcon.appiconset/AppIcon-1024.png`,
  rendered opaque at 1024 px from `store-assets/icon-512.svg`, the same art
  as the Android launcher.
