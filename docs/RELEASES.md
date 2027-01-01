# Release notes

Per-version log of what shipped where. Two audiences:

- **Store-facing** copy is what goes in Play Console "What's new in this
  release" (≤500 chars), or App Store Connect "What's New in This Version".
  User language: what they will notice, no issue ids.
- **Internal notes** capture the changeset for bisecting later. Issue ids
  (`just-my-weather-xxx`) and roborev review numbers are fine here.
- **Settings survive the update** (every cut): `PreferencesCompatibilityTest`
  green, a fixture from the previous production build if this release
  changes persisted state, and the upgrade check on the emulator before a
  production promote (CLAUDE.md "User settings must survive every update").
  The upgrade check is one command on your own emulator,
  `scripts/android/upgrade-check.sh <tag in production> <emulator-serial>`
  (for example `v0.5.2 emulator-5554`): it installs that version, gives it
  settings, installs this checkout over it, and passes only when every
  setting is still on screen and byte-identical on disk. Say in the entry
  that it was done, and on which commit.
- **In-app "What's new"** (since 0.4.1) is the sheet an updating user sees
  once over the glance: `whatsnew/ReleaseNotes.kt` plus its strings. Decide
  per version whether it gets one; most patch releases should not. Write it
  before the cut, since the build carries it (docs/extending.md "Add release
  notes to the What's new sheet").

The two apps share one version name but ship on their own schedules (plan
decision 8), so each platform has its own section: iOS first, then Android.
A version that reaches both stores gets an entry in each.

## Conventions

- `VERSION` (repo root) is the version for both apps;
  `scripts/sync-version.sh` copies it into Android's `versionName`
  (`app/build.gradle.kts`) and iOS's `MARKETING_VERSION`
  (`iosApp/project.yml`). Entries before 2026-10-13 predate `VERSION` and
  name `versionName` directly.
- The upload counters are per platform: `versionCode` on Android,
  `CURRENT_PROJECT_VERSION` ("build N") on iOS (CLAUDE.md "Versioning").
- Group internal notes under **Added / Changed / Fixed / Internal**; skip
  empty groups.
- Date a version when it ships (absolute dates, YYYY-MM-DD), and say where:
  GitHub release (sideload APK), Play internal, Play production, TestFlight
  internal, App Store.
- An iOS entry also names the shared commit it was cut from, the same sha
  recorded in docs/PARITY.md "Last iOS build".
- Carry "Known issues" forward until resolved.

---

# iOS (App Store)

## 0.5.0 — build 11, App Store Connect 2026-12-17 (supersedes 10)

Delivery 1b1b9304-a16c-47b4-991e-067fa695bd61, cut from 5a5e410 on
`release/0.5.0-admob` with Evan's go-ahead (asked "may I push
release/0.5.0-admob to origin, and cut and upload build 11 (0.5.0) from it
to App Store Connect?", answered "yes"). Build 10 was never submitted:
walking the European paths on it found Appodeal showing its own consent
form after the InMobi one in the TCF regions, also after "Ask App Not to
Track" (just-my-weather-gj5m). Evan's decision that day, with the AdMob
account reinstated: the iPhone app goes back to Google. This is build
10's code with the ad stack replaced and nothing else; main gets the
same change through its own PR (just-my-weather-kqkt).

### Changed
- Ads: Google Mobile Ads 13.13.0 behind Google's consent platform (UMP
  3.1.0) replace Appodeal and the InMobi CMP on the iPhone (a0854e1).
  Android is unchanged.
- Someone who refuses consent now sees the banner, served without the
  advertising identifier. Builds 7 to 10 showed them no ads.
- Apple's tracking prompt still follows only a yes on the consent form,
  or comes alone where no form applies; nothing is asked and no ad SDK
  starts before Google has answered on that launch.

### Internal
- Gates in the cut: verify.sh (603), `:shared:allTests`, App Store
  Connect validation.
- Before it, on the same code, with the real AdMob app id:
  AdsRulesTests + StoreKit 27/27; `scripts/ios/check-consent-paths.sh`
  passed all nine steps on JMW iPhone (iOS 27) and the seven it drives
  on JMW iPad (iOS 27), its steps 7 and 9 walked by hand there; one
  fresh install of the Release configuration on the simulator (one
  tracking request, the ad SDK after the answer, the banner unit fills).
- The AdMob account as it was at the cut: a European regulations message
  (first screen Consent / Manage options), an IDFA explainer message
  (Continue, then Apple's prompt), no US states message. A change there
  changes what a reviewer sees without a new build: rerun the check and
  re-read reviewer notes item 5.
- Not checked: a physical device, a live ad, a real EEA network (Google's
  debug geography stood in), first launch with the explainer unpublished.
- 2026-12-18, before the resubmission, with no new build: a
  pre-submission check found Apple's prompt after a partial choice on the
  European form (Manage options with only "Store and/or access
  information on a device" switched on, then Confirm choices). Google's
  SDK asked it, because the IDFA explainer message was published; this
  app's rule had said no. Evan unpublished that message the same day.
  After that, on this build's code with the real AdMob app id: the
  partial choice brings no request and the banner loads; a US first
  launch gets Apple's prompt from this app, with no screen from Google
  before it; `scripts/ios/check-consent-paths.sh` passes all nine steps
  on JMW iPhone (iOS 27) and the seven it drives on JMW iPad (iOS 27),
  its steps 7 and 9 walked by hand there again. Reviewer notes item 5
  was changed to match (3935 characters). Also checked that day: a
  rebuilt archive of this branch has no Appodeal code and its three
  privacy manifests merge to the seven-type App Privacy table.
- 2026-12-19, phone check: this build's code (Release configuration,
  development-signed) on an iPhone 8 (iOS 16.7.16), installed by cable
  with `ideviceinstaller` (`devicectl` needs iOS 17). First launch on a
  US network: location prompt, then Apple's prompt once, asked by this
  app (one request in the phone's log, no screen from Google before
  it); second launch: no prompt. The banner request was answered "No ad
  to show" both times: AdMob lists the iOS app as "Requires review",
  with limited ad serving until a store listing is linked to it.
- **Resubmitted 2026-12-19** (just-my-weather-ujs1), in the submission
  of 2026-11-29: build 11 attached in place of build 7, the description
  and reviewer notes from `store-assets/app-store-listing.md`, App
  Privacy published with the seven-type table, a reply posted in the
  Resolution Center. Not replaced: the purchase's review screenshot
  (the upload is disabled while the purchase is an item of an open
  submission; the capture on file is from 0.4.0 (2)). AdMob's ad
  content rating was Mature Audiences for the whole account; it was set
  to G that day, because the app is rated 4+.

## 0.5.0 — build 10, App Store Connect 2026-12-16

Delivery d9cd0ed1-7f1e-4d93-9e8e-036adda5640b, cut from 5b97a7c on
`release/0.5.0-att-fix` (not from main) with Evan's go-ahead (asked "cut
and upload build 10 (0.5.0) ... and push that branch", answered "yes").
The build for the resubmission after App Review rejected 0.5.0 (7) on
2026-12-16 under 5.1.1(iv): Apple's tracking prompt (ATT) appeared after
an opt-out on the consent notice. By Evan's decision that day it is build
7's code (20dd513) plus the fix and nothing else, so the reviewer meets
nothing new; it carries none of main's work since 0.5.0. Main gets the
same fix through PR #56.

That branch's `docs/RELEASES.md` has the full entry, and its
`store-assets/app-store-listing.md` the reviewer notes for this
submission ("App Settings", the 0.5.0 label; main's say "Settings").
Gates: verify.sh (603), `:shared:allTests`, App Store Connect validation;
AdsRulesTests 29/29 and `scripts/ios/check-consent-paths.sh` 7/7 on JMW
iPhone (iOS 27). Not checked: the EEA form, an iPad, a physical device.
Owner actions: just-my-weather-ujs1.

Main's build counter moves to 10 with this entry, so the next cut from
main is 11. `docs/PARITY.md` "Last iOS build" stays at build 9's commit:
that is still the newest shared code any iOS build carries.

## 0.5.1 — build 9, TestFlight 2026-12-07

Delivery 1aa98d4c-e417-428e-a53e-bbad0b0f07c5, cut from main at c71e5c6
with Evan's go-ahead ("Cut and upload build 9", after he had checked
Android build 23), for internal TestFlight testing only; nothing submitted
for review. The same code as Android build 23. verify.sh passed in the cut
(691 tests), with :shared:allTests; App Store Connect validation passed
before the upload.

Before the cut, on the iOS 27 simulator (iPhone 16): the Maestro suite ran
at 8e5d375, 13 of 14 passing; 09-support failed once on "Submit an idea"
and passed when rerun alone (not investigated). After 85fba5c, 06-arrange
ran clean and a real-touch check confirmed that a drag from inside a
tile's corner moves it and a drag from the dot resizes it. The full suite
was not rerun on c71e5c6.

Over build 8: a reading older than two hours gives way to the next
station still reporting or the forecast for the hour (#33); the Vs.
yesterday rows sit on one baseline and the resize handle is kept to its
dot (#35).

## 0.5.1 — build 8, TestFlight 2026-12-04

Delivery 358f0423-0c2d-464f-b462-53ef3b83fa63, cut from main at 7ead909
with Evan's go-ahead ("get this build on ios for some additional internal
testing"), for internal TestFlight testing only; nothing submitted for
review. The same 0.5.1 code as Android build 20 plus 7ead909, the action
bar fix. verify.sh passed in the cut (662 tests), with :shared:allTests.

Before the cut the iOS Maestro suite ran on the iOS 27 simulator (iPhone
16): 5 of 14 flows failed on main at f82256f because the 0.5.1 bar labels
wrapped to two rows there and pushed the reading line below the fold
(fixed in #31, 7ead909), and 01-customize assumed the Wind width row was
on screen. After the fix 14/14 passed.

Over build 7 (0.5.0): Appodeal behind the InMobi CMP unchanged; adds the
"Update every" choice, the reading-time line and sheet, one-cell
Conditions and Vs. yesterday tiles, the Settings / Customize Modules
reshuffle, and the wait for the store before consent for a Remove Ads
owner.

## 0.5.0 — build 7, App Store Connect 2026-11-29

Delivery 58eadc76-83cf-4634-bb61-b66fac3d88ab, cut from 1f415bd on
`fix/app-review-info-needed` with Evan's go-ahead ("upload build 7"). The
build for the resubmission after App Review rejected 0.5.0 (6) on
2026-11-28 under 2.1 (could not find the ATT request; asked for a screen
recording) and 2.1(b) (could not find the Remove ads purchase). Over
build 6:

### Fixed
- Remove ads is offered in App Settings in every state until it is
  bought, also while no banner can show (33cbf71): build 6 hid it after a
  consent decline, which is all a reviewer could reach.
- The weather error view links to App Settings (9badd73), so a failed
  first load no longer leaves the purchase unreachable.
- The TCF form's first-layer AGREE works (bd1917b): the CMP's nib sends
  the action up the responder chain from Compose's focused input view,
  which never reached the CMP; the app resigns that focus while the form
  is up. ATT requested while the app is inactive now waits for it to be
  active instead of being dropped.
- The location prompt no longer promises the location never reaches the ad.

### Internal
- Gates: verify.sh (603), `:shared:allTests`, App Store Connect
  validation; US consent flow (accept and swipe-away) and App Settings >
  Ads checked on JMW iPhone (iOS 27).
- Owner actions before resubmitting: just-my-weather-0m0 (screen
  recording, IAP review screenshot, App Privacy labels, Paid Apps
  Agreement).

Open: the AGREE fix is unverified over an EEA network (just-my-weather-2c8);
the screen recording on a real iPhone (just-my-weather-d3u) checks it.

## 0.5.0 — build 6, App Store Connect 2026-11-15

Delivery d972cbbf-0e39-4e4c-9c74-72535b928dff, cut from c328611 on
`release/0.5.0` with Evan's go-ahead ("upload build 6"). The build for
the resubmission after App Review rejected 0.4.2 (4) on 2026-11-15 under
5.1.1(iv) (submission b4b3ba3e): the GDPR form appeared after the ATT
request. Build 5 does not carry the fix. Over build 5:

### Fixed
- ATT and Appodeal start only after this launch's CMP answer, never on
  the 15 s offline timeout (f54be1c, 239df2c, 37884bd): the cause of the
  rejection, on build 4's slow first load.
- A first launch asks for location before the consent flow (1904176):
  the CMP's page asked WebKit for geolocation itself and put the system
  prompt over its form. Order now: location, consent form, ATT, ad SDK.

### Internal
- Reviewer notes item 5 states the order and the regional variations
  (EEA: TCF form; US privacy states: opt-out notice; elsewhere: ATT only).
- Gates: verify.sh (603), `:shared:allTests`, App Store Connect
  validation; consent flow checked on JMW iPhone (iOS 27) on a US network
  with the CMP delayed past the timeout, and over a German VPN (agree,
  reject, location granted and denied).

Open: the TCF form's first-layer AGREE did not respond to Maestro taps on
the simulator (just-my-weather-2c8); check by hand on this build over an
EEA VPN before submitting. The InMobi consent region is a Premium trial
feature until 2027-01-31 (just-my-weather-57r).

## 0.5.0 — build 5, TestFlight 2026-11-12

Delivery b4769e9a-1875-40c4-b715-bb986462a784, cut from f928095 with Evan's
go-ahead. Over build 4 (0.4.2) it adds the Customize preview and the vs.
yesterday module; What's new lists 0.5.0 alone for a user already on 0.4.2.
Gates: `:shared:allTests`, StoreKit XCTests 17/17 (second run after boot,
as documented), Maestro on JMW iPhone (iOS 27) 10/11 with 07-forecast a
missed toggle tap that passed 2/2 alone.

## 0.4.2 — build 4, App Store Connect 2026-11-04

Cut from cf2b5f7 on `main` with Evan's go-ahead ("upload build 4"), by
the agent via `scripts/ios/release-testflight.sh --confirm-upload`;
validated by App Store Connect before the upload; UPLOAD SUCCEEDED,
delivery f578489c-4450-4e29-ae03-1850072b5a9e. An earlier attempt the
same afternoon, from 2664c07 on `feat/applovin-max`, was rejected at
upload with 19 errors, all in Appodeal's frameworks: four-part
`CFBundleShortVersionString` values (ITMS-90060), `CFBundleSupportedPlatforms`
listing iPhoneOS and iPhoneSimulator together (ITMS-91177), and
`MinimumOSVersion` 12.0 under a binary linked for 15.1 (ITMS-90208, which
Apple reports after accepting an upload). Nothing reached Apple then, so
the number was reused; the fix (PR #11) is `scripts/ios/fix-framework-plists.sh`,
run by `archive.sh` on every archive, and `scripts/ios/validate-ipa.sh`,
run before any upload.

The resubmission after build 3's 3.1.1
rejection, and the first build of the Google ads exit on iOS: AdMob and
UMP are gone, the InMobi CMP gates consent, Apple's tracking prompt
follows only where ads may run, Appodeal mediation serves the one banner
(raylytics-98a; the Android half is still to come and is not a gate for
this release, Evan's decision 2026-11-04). Also in it over build 3: the
"Restore purchases" row in every state of App Settings > Ads with
`AppStore.sync()` (just-my-weather-i3b), the collapse caret on the label
line, humidity, dew point and visibility modules, the What's new sheet
(0.4.2's notes name the two fixes), the iOS location prompt waiting for
the consent flow. Gates: verify.sh (529), check-no-google-ads clean,
`:shared:allTests`, 17/17 iOS unit tests, the rehearsal's archive
inspected (no Google Mobile Ads SDK; UMP transitive only; InMobiCMP
signed; 230 SKAdNetwork + 7 AdAttributionKit ids), simulator smoke of
the consent, ATT and banner sequence. The archive's privacy report
(build/release-prep/privacy-report.md) is what the App Privacy labels
are re-entered from before submission. The step list is
`docs/ad-migration/IOS_RELEASE_CHECKLIST.md`.

Unverified: the EEA/TCF consent path on a device.

## 0.4.0 — build 3, TestFlight 2026-10-15

Cut from fce707e with Evan's go-ahead (he ran the upload himself);
delivery 6d43f101-dc33-4889-a4c3-b1ed59ae6aec. The build for the first App
Store submission. Over build 2 it adds everything in Android's 0.4.0 that
lives in shared/: collapsible Customize modules and the regrouped page,
full-width tiles moving a whole row at a time (and not bouncing back), the
faint outline on in-content buttons, and the iOS keyboard fix (n52: tap
outside, after Add, after picking a place). Gates: verify.sh,
`:shared:allTests`; Maestro 02-alerts and 08-places on the iOS 27 simulator.

Submitted for App Store review 2026-10-15 14:38 by Evan, with the Remove
ads in-app purchase (submission b4b3ba3e-460e-452e-8dd9-f42ff8cb9a6a).
Release: automatic on approval. Before submitting, the published App
Privacy label was missing Device ID's "used for tracking: Yes" (Apple
flags it because the build carries NSUserTrackingUsageDescription); fixed
and republished.

**Rejected 2026-11-02** under guideline 3.1.1: no distinct "Restore
Purchases" feature (reviewed on iPhone 17 Pro Max and iPad Air 11-inch;
the reviewer bought Remove ads, after which the old restore link was
gone). Fixed on release/0.4.2 (just-my-weather-i3b): a Restore purchases
row in every state of App Settings > Ads, calling `AppStore.sync()`. The
resubmission is a new build, as 0.4.2 (docs/APP_STORE.md "Gotchas").

## 0.3.1 — build 2, TestFlight 2026-10-13

The first iOS build (just-my-weather-nyt.10), cut from 4003b7f with Evan's
go-ahead; delivery 1222a8ff-e1ab-4736-a6a6-5c5fd0dc08dc. Internal testers
only. Build 1 was never uploaded (the rehearsal's number). Includes the
arrange-bar fix (nyt.13), the App Store product id
`remove_ads_just_my_weather`, and the real AdMob ids. Gates: verify.sh,
`:shared:allTests`, Maestro 9/9 on the iOS 27 simulator.

---

# Android (Google Play)

## 0.5.4 — versionCode 34, Play production 2027-01-01 (internal the same day)

Cut with Evan's go-ahead for this upload. Built from b8f7ebd, the commit
tagged v0.5.4 (versionCode 33 there; the upload script raised it to 34, and
33 was never uploaded). CI, Maestro included, was green on that commit, and
verify.sh passed in the cut. Uploaded bundle 12,029,636 bytes. This is the build
meant for production; 0.5.3 stopped at the internal track.

The same app code as 0.5.3 (32), plus the What's new entry for the movable
place name. Since 0.5.2, the version in production, it also carries all of
0.5.3: CHANGELOG.md has both lists.

Settings survive the update: `scripts/android/upgrade-check.sh v0.5.2`
passed on Pixel_7_API_35 on 2026-12-30 at 0ca9aa1, which #113 merged
unchanged; the release commit after it touched only CHANGELOG.md and
versionCode. The What's new sheet showed the 0.5.4 and 0.5.3 notes.

Promoted internal -> production 2027-01-01 at 100% with Evan's go-ahead
("release 100%"), replacing 0.5.2 (28), which was at 100%. In Play review
from that date. The first production build without Appodeal and the InMobi
consent platform; the privacy policy describing that went live on
raylytics.io the same day, before the promote. Store "What's new" text:
"New in this version: • Move the place name: touch and hold it, then drag
or resize it. • Snooze an alert from its notification, for an hour or until
tomorrow morning. • Give each alert its own sound. • Profiles: save more
than one setup and switch between them. • Places show the everyday city
name. Also fixes to the hourly forecast, wind and alerts."

Tester notes: "0.5.4. The place name is now a module: touch and hold it to
drag or resize it, or hide it in Customize Modules. It shows the everyday
city name. Advanced in Settings is a drop-down. Also new since 0.5.2:
snooze an alert from its notification, a sound for each alert, and
profiles."

## 0.5.3 — versionCode 32, Play internal 2026-12-29

Cut with Evan's go-ahead for this upload. Supersedes build 31 for testing.
Built from d9ca9a0 on `fix/advanced-drop-down` (#112, which includes #111),
before those PRs were merged; the upload script raised versionCode from 31.
CI, Maestro included, was green on that commit. verify.sh passed in the
cut. Uploaded bundle 12,029,026 bytes.

Two changes from build 31:

- The place name is the everyday city name, in normal case ("Louisville,
  KY"), not the legal Census name in capitals. Places saved earlier keep
  the name they were saved under.
- Advanced in Settings is a drop-down, not a switch.

Neither changes a stored key or shape; the upgrade check was not run again
for this build. The version-number note under build 31 still applies.

Tester notes: "0.5.3 test build. The place name now shows the everyday
city name in normal case (Louisville, KY). Advanced in Settings is a
drop-down instead of a switch. Places you saved earlier keep the name they
were saved under."

## 0.5.3 — versionCode 31, Play internal 2026-12-29

Cut with Evan's go-ahead for this upload ("is the fixed version on the
internal track? if not, get it there"). Supersedes build 30 for testing.
Built from 4421794 on `feat/place-module` (#110), before that PR was
merged; the upload script raised versionCode from 30. CI, Maestro
included, was green on that commit. verify.sh passed in the cut. Uploaded
bundle 12,026,610 bytes.

One change from build 30: the place name is a module (Location) that
moves, resizes, relabels and hides like the others.

The v0.5.3 tag and GitHub release were made before this change and do not
contain it. Settle the version number before promoting this build.

Settings survive the update: `scripts/android/upgrade-check.sh v0.5.2`
passed on Pixel_7_API_35 on 2026-12-29, on the code committed as 4421794.
A stored layout gains Location, shown and first: the one approved
exception to "added modules arrive hidden".

Tester notes: "0.5.3 test build. The place name at the top is now a
module: drag it, resize it, relabel it or hide it like the others. A tap
still opens your places. Please check that the rest of your layout is just
as you left it after updating."

## 0.5.3 — versionCode 30, Play internal 2026-12-28

Cut with Evan's go-ahead for this upload. Built from 448e8eb, the commit
tagged v0.5.3 (versionCode 29 there; the upload script raised it to 30, and
29 was never uploaded). CI, Maestro included, was green on that commit.
verify.sh passed in the cut (825 tests). Uploaded bundle 12,023,393 bytes,
down from 33.6 MB for build 28.

The first Android build back on Google Mobile Ads, behind Google's UMP
(#102). AdMob has an Android-only European message with "Do not consent" on
its first page, and a US opt-out message for Connecticut only, reached from
Settings, Privacy choices. The full list of changes is CHANGELOG.md's 0.5.3
section.

Settings survive the update: `scripts/android/upgrade-check.sh v0.5.2`
passed on Pixel_7_API_35 on 2026-12-28, on 49b93c6. Only release scripts,
docs and the versionCode changed between that and this build.
`PreferencesCompatibilityTest` is green, with the 0.5.2 fixture among its
files.

What's new sheet: snooze, a sound for each alert, profiles.

Tester notes: "0.5.3 test build. New: snooze an alert from its
notification, give each alert its own sound, and save your setup as a
profile (in Settings). Ads now come from Google. In Europe and the UK
you'll be asked for consent again, and "Do not consent" is on the first
page. Please check that your layout, alerts and widgets are just as you
left them after updating."

## 0.5.2 — versionCode 28, Play production 2026-12-11 (internal the same day)

Cut with Evan's go-ahead ("go. cut build 28 also approved if 1 and 2 +
automated testing passes"), internal track first. Built from main at
ad5723a: build 27 (#46, the versionCode-27 record) plus the fix below
(#47). CI, Maestro included, was green on both PRs; #47 was re-run green
after `gh pr update-branch` so its checks ran against the merge of main.
verify.sh passed in the cut (730 tests); `:shared:allTests` passed on the
JVM and the iOS 27 simulator. Uploaded bundle 33,598,869 bytes. It
supersedes build 27, which never left internal.

Promoted internal -> production 2026-12-11 at 20% (staged rollout) with
Evan's go-ahead ("promote and text approved"). In Play review from that
date. The other 80% stay on 0.5.1 vc23 until the rollout is raised; the
leftover vc23 draft that had sat on the production track was cleared by
the promote. The first production release since 0.5.1 (versionCode 23):
it carries the whole 0.5.2 changeset — the Vs. tomorrow module, the Vs.
yesterday measured-high fix, the placement fix (#43) and the
missing-value forecast fallback below. Store "What's new" text (416
chars): "New: a Vs. tomorrow module shows tomorrow's forecast high and
low, and how far each is from today's. Turn it on in Customize Modules.
Vs. yesterday is more accurate through the day: today's high and low now
count what the nearest station has already measured, so an early high
still shows after it cools off, and from the evening on the high is the
measured one. At its smallest size the tile marks its rows H and L."

Settings: #47 adds `forecastFields` to the remembered reading
(`SnapshotCodec`), a list of field keys that defaults to empty and is not
written for an ordinary reading; no stored key is renamed or repurposed.
`PreferencesCompatibilityTest` is green on the 0.3.1, 0.4.1 and 0.5.1
fixtures with its assertions untouched. No new fixture (the change is to
the snapshot cache, not the settings store, and both share the codecs the
test covers).

Settings survive the update: the upgrade check (CLAUDE.md rule 6) was run
on 2026-12-11 on Pixel_7_API_35. A build of v0.5.1 was installed fresh and
used (Louisville saved and showing, Wind and Vs. yesterday switched on,
Vs. yesterday moved above the forecast, an alert "Temperature below 40",
quiet hours on with a 23:00–06:00 window), then a build of b6343d7 — the
same app code as this bundle, merged as #47 — was installed over it with
`adb install -r`. The What's new sheet showed once ("Version 0.5.2", "How
tomorrow compares with today"), its button opened Customize Modules, and
it did not show on the second launch. Vs. tomorrow arrived hidden, after
Vs. yesterday; the alert rule, quiet hours and its window were intact. No
FATAL in logcat.

What's new note: the one build 26 carries; none added.

Tester notes: "0.5.2 test build 28: the same as build 27, plus one fix.
On the glance, a current value the nearest station doesn't report (often
Conditions) now falls back to the forecast for the hour, instead of a
reading an older nearby station sent up to two hours ago. The reading is
still a measurement; a value that came from the forecast is marked
'· forecast' when you tap the tile, and listed under 'From the forecast'
in the reading-time sheet."

### Fixed
- A current value the nearest station left out was borrowed from a backup
  station whose report could be up to two hours older than the nearest
  one's, shown under the nearest station's own time, and never from the
  forecast. On a night the nearest station's conditions were blank, the
  glance could show "Cloudy" from a station last heard two hours earlier
  while it was raining. A borrowed value now has to come from a report
  under 90 minutes old (`ObservationFill.MAX_AGE`), and a value no station
  in reach reports comes from the forecast for the hour
  (`StandIn.fillGaps`: temperature, conditions, wind, humidity, dew
  point). The reading stays a measurement; the lent values are recorded on
  the snapshot (`WeatherSnapshot.forecastFields`) and marked in the detail
  sheets (just-my-weather-mtbn, #47).

## 0.5.2 — versionCode 27, Play internal 2026-12-10

Cut with Evan's go-ahead ("merge approved. complete all standard tests
and the cut build 27"), internal track only. Built from main at e2b1bd6:
build 26 plus #43, below. CI, Maestro included, was green on #44 at
d4a0a6c, the same tree as e2b1bd6. verify.sh passed in the cut (720
tests); `:shared:allTests` passed on the JVM and the iOS 27 simulator.
Uploaded bundle 33,587,842 bytes. This is the build meant for production.

Settings: #43 changes where a module added on read lands, not what is
stored. `PreferencesCompatibilityTest` is green on the 0.3.1, 0.4.1 and
0.5.1 fixtures with its assertions untouched. No new fixture.

Settings survive the update: the upgrade check (CLAUDE.md rule 6) was run
on 2026-12-10 on Pixel_7_API_35. A debug build of v0.5.1 was installed
fresh and used (Louisville saved and showing, Wind and Vs. yesterday
switched on, Vs. yesterday moved above the forecast, an alert
"Temperature below 40", quiet hours on with a 23:00–06:00 window), then a
debug build of 8913bb7, the same code as this bundle, was installed over
it with `adb install -r`. The What's new sheet showed once ("Version
0.5.2", "How tomorrow compares with today"), its button opened Customize
Modules, and it did not show on the second launch. Vs. tomorrow arrived
hidden, directly after Vs. yesterday and before the forecast; switched
on, the two tiles sat side by side. The place, the layout, the alert
rule, quiet hours and its window were intact. Of the 13 stored keys, 10
were byte-identical before and after; the three that changed are
`last_snapshot` (a new reading), `view_config` (vs_tomorrow added, and
switched on by the check) and `whats_new_seen` (0.5.1 to 0.5.2). No crash
in logcat.

What's new note: the one build 26 carries; none added.

Tester notes: "0.5.2 test build 27: the same as build 26, plus one fix.
When an update adds the new Vs. tomorrow module, it now lands directly
after Vs. yesterday in Customize Modules, wherever you had moved Vs.
yesterday, and not at the foot of the list. A phone that already saved
its layout under build 26 keeps the order it has."

### Fixed
- An update put a new module at the end of the saved view, so Vs.
  tomorrow landed away from Vs. yesterday on a phone where that tile had
  been moved. A module can now name the one it belongs beside
  (`ModuleKey.placedAfter`) and is added directly after it, hidden. Vs.
  tomorrow names Vs. yesterday, Feels like names Temperature, Dew point
  names Humidity. Saved layouts are not regrouped
  (just-my-weather-9ze5, #43).

## 0.5.2 — versionCode 26, Play internal 2026-12-10

Cut with Evan's go-ahead ("get the internal track to the current
version"), internal track only. Built from main at 2f9b59d: build 25 plus
#41 and #42, below. CI, Maestro included, was green on 2f9b59d.
verify.sh passed in the cut (718 tests). Uploaded bundle 33,586,246
bytes.

Settings: #42 appends one module, Vs. tomorrow, to the catalog. A stored
glance from before it gains the module on read, hidden and last, which is
the one change `PreferencesCompatibilityTest` allows. A fixture from
0.5.1 (`0.5.1-upgrade-check`: Vs. yesterday at one cell, an alert rule,
quiet hours, the day-range record) was added with it and is green beside
the 0.3.1 and 0.4.1 ones. #41 changes no persisted state.

The upgrade check (CLAUDE.md rule 6) has NOT been run on this build. The
one logged under build 25 predates #41 and #42. Run it again before a
production promote, and expect the What's new sheet this time.

What's new note: "How tomorrow compares with today", with a button to
Customize Modules. A phone that already ran a 0.5.2 test build has
0.5.2 stored as seen and will not get the sheet; an update from 0.5.1
will.

Tester notes: "0.5.2 test build 26: a new Vs. tomorrow module shows
tomorrow's forecast high and low, and how far each is from today's. It
starts switched off: turn it on in Customize Modules. Also: from the
evening on, today's High is what the nearest station measured, not a
forecast high the day never reached."

### Added
- Vs. tomorrow, a module in the same form as Vs. yesterday: tomorrow's
  forecast high and low, each with its change from today. Hidden by
  default, last in Customize Modules, not offered as a widget. Tapping it
  opens the details sheet with both days' figures
  (just-my-weather-kgf8, #42).

### Fixed
- Today's high no longer stays at a forecast figure the day never
  reached. Once the forecast has dropped today's daytime period, the high
  is what the nearest station measured, provided the station reported in
  at least three quarters of the hours that are over. Places with no
  station, which is everywhere outside NWS territory, are unchanged
  (just-my-weather-6xzv, #41).

## 0.5.2 — versionCode 25, Play internal 2026-12-08

Cut with Evan's go-ahead ("build and push", then "Merge and upload 25"
when asked), internal track only. Built from main at 656b5b5: build 24
plus #39, the letters below. CI, Maestro included, was green on #38 at
8072612, the same tree as 656b5b5. verify.sh passed in the cut (701
tests). Uploaded bundle 33,599,660 bytes.

Settings: #39 changes no persisted state; `PreferencesCompatibilityTest`
is green on the 0.3.1 and 0.4.1 fixtures. No new fixture.

Settings survive the update: the upgrade check (CLAUDE.md rule 6) was run
on 2026-12-08 on Pixel_7_API_35. A debug build of v0.5.1 was installed
fresh and used (Louisville saved and showing, Wind and Vs. yesterday
switched on, the Vs. yesterday tile shrunk to one cell, an alert
"Temperature below 40", quiet hours on with a 23:00–06:00 window), then a
debug build of d533eec, the same code as this bundle, was installed over
it with `adb install -r`. The place, the layout, the alert rule, quiet
hours and its window were intact, and the one-cell tile showed its H and
L. Of the 13 stored keys, 11 were byte-identical before and after; the
two that changed are `last_snapshot` (a new reading) and
`whats_new_seen` (0.5.1 to 0.5.2). No What's new sheet showed, as 0.5.2
has no notes; no crash in logcat.

No What's new note: a small change to one tile.

Tester notes: "0.5.2 test build 25: at its smallest size, the Vs.
yesterday tile now marks its two rows H (high) and L (low). Also in
0.5.2: today's High and Low count what the nearest station has already
measured today, so a high from earlier in the day still shows after it
has cooled off."

### Changed
- One cell wide, the Vs. yesterday tile draws a letter before each row,
  "H" and "L", where it used to drop the names and leave the order to
  say which was which. The letters are in the string catalog
  (`home_vs_yesterday_high_short`, `home_vs_yesterday_low_short`) and sit
  6 dp from their values (just-my-weather-80e0, #39).

### Known issues
- The widening never narrows: a forecast high the day never reached
  still shows through the evening (just-my-weather-6xzv).

## 0.5.2 — versionCode 24, Play internal 2026-12-08

Cut at Evan's request ("get the android test build to internal"),
internal track only. Built from main at ff8feac: 0.5.1 build 23 plus #37,
the Vs. yesterday fix below. 0.5.1 is in production and frozen, so this
build opens 0.5.2. CI, Maestro included, was green on ff8feac. verify.sh
passed in the cut (698 tests). Uploaded bundle 33,660,498 bytes.

Settings: #37 changes no persisted state (what the station has measured
today is kept in memory only); `PreferencesCompatibilityTest` is green on
the 0.3.1 and 0.4.1 fixtures. No new fixture and no upgrade check for
this cut: the upgrade check over 0.5.1 is due before a production
promote.

No What's new note: a bug fix.

Tester notes: "0.5.2 test build 24: in the Vs. yesterday tile, today's
High and Low now count what the nearest station has already measured
today. A high from earlier in the day still shows after it has cooled
off, and a low the morning already reached shows instead of a milder
forecast."

### Fixed
- The Vs. yesterday tile's High for today was the NWS daytime forecast,
  which on a day that cools from midnight on is close to the current
  temperature (Louisville, 2026-12-07: 55°F just after midnight, the
  tile showing the afternoon's forecast). Today's range is now the
  forecast widened by what the nearest station has measured so far
  today, high and low; the details sheet says "measured so far" for a
  value that came from the station (just-my-weather-cnpq, #37).

### Known issues
- The widening never narrows: a forecast high the day never reached
  still shows through the evening (just-my-weather-6xzv).

## 0.5.1 — versionCode 23, Play production 2026-12-07 (internal the same day)

Cut at Evan's request ("get the android build 23 for me to verify all
good before ios test cut"), internal track only. Built from the head of
#35 at 85fba5c: build 22 plus the two glance fixes below. CI, Maestro
included, was green on 85fba5c. verify.sh passed in the cut (691 tests).
Uploaded bundle 33,574,561 bytes.

Promoted internal -> production 2026-12-07 (full rollout) with Evan's
go-ahead ("everything looks good. lets push to prod", then "Promote with
this text" and "Full, 100%") after he tested build 23 on his phone. In
Play review from that date. The first production release since 0.4.1
(versionCode 12): it carries everything in the 0.5.0 and 0.5.1 entries
below, the move from AdMob to Appodeal behind the InMobi consent form
included. Data safety was updated for it on 2026-12-03
(just-my-weather-761).

Settings survive the update: the upgrade check (CLAUDE.md rule 6) was run
before the promote on Pixel_7_API_35. A debug build of v0.4.1 was used
(Louisville saved and showing, Wind switched on, an alert "Temperature
below 40", quiet hours on), then a debug build of 848f24e, the same code
as this bundle, was installed over it with `adb install -r`. The place,
the layout, the alert rule and quiet hours were intact; the What's new
sheet showed once, with the 0.5.1, 0.5.0 and 0.4.2 notes, and not on the
second launch; no crash in logcat. No persisted state changed since
build 22.

In-app What's new: the 0.5.1 and 0.5.0 notes already in the build; none
added for builds 22 and 23, which are bug fixes.

### Store-facing (≤500 chars)

> Choose how often the app updates (Settings → Update every), and see when
> it last refreshed under the temperature. New: a Vs. yesterday module, a
> live Preview of each module in Customize Modules, and Restore purchases
> in Settings. If the nearest weather station stops reporting, the reading
> now comes from the next one, or the forecast, instead of an hours-old
> temperature. The banner ad now comes through a new ad provider, with its
> own privacy choices form.

Tester notes: "0.5.1 test build 23: in the Vs. yesterday tile the change
values now line up with today's temperatures. While arranging, only the
dot on a tile's corner (and a thumb's width around it) resizes the tile;
the rest of the tile moves it."

### Fixed
- The Vs. yesterday tile's change values sat a few pixels under the
  temperatures beside them, their rows further apart (Pixel 9). The
  table's cells are now set by row on one baseline (`TableGeometry`,
  just-my-weather-7gp4).
- While arranging, a press well inside a tile's bottom-right corner
  resized it instead of moving it: the handle took 40 dp of the corner.
  A drag is now judged by where the finger landed and the handle is a
  40 dp square centred on its dot (just-my-weather-0r3f).

## 0.5.1 — versionCode 22, Play internal 2026-12-07

Cut with Evan's go-ahead ("merge and go ahead on the version cut"),
internal track only. Built from main at f309c00: build 21 plus #33, the
stale-station fix (just-my-weather-02ee). CI, Maestro included, was green
on #33 at 8326afb, the same tree as f309c00. verify.sh passed in the cut
(682 tests). Uploaded bundle 33,568,680 bytes.

Settings: #33 adds three defaulted fields (`staleStation*`) to the
remembered reading and the widget data, unwritten for an ordinary
reading; `PreferencesCompatibilityTest` is green on the 0.3.1 and 0.4.1
fixtures. No new fixture and no upgrade check for this cut: the upgrade
check over 0.4.1 is due again before a production promote.

No What's new note: a bug fix.

Tester notes: "0.5.1 test build 22: when the nearest weather station
stops reporting, the reading now comes from the next station that is
still reporting, or from the forecast for the hour (shown as a forecast),
instead of an hours-old temperature. Tap the line under the temperature
to see which station was used."

### Fixed
- The glance, widgets, alerts and the Gadgetbridge hand-off showed the
  nearest station's latest observation however old it was (Louisville,
  2026-12-07: KLOU silent since 12:30 AM, 52°F on the glance at 8:35 AM
  against a forecast of 38°F). A reading over two hours old now gives way
  to the next of two stations still reporting, else to NWS's forecast for
  the hour, worded "Forecast for … · NWS" (`data/StandIn`, #33). A station
  whose request fails is passed over the same way. The reading-time sheet
  names the station stood in for.

## 0.5.1 — versionCode 21, Play internal 2026-12-04

Cut with Evan's go-ahead ("apply the build 21 fix and get that to
internal as well"), internal track only. Built from main at 4509478:
build 20 plus #31 (7ead909), the action bar keeping one row on a phone
narrower than a Pixel 7, found by the iOS Maestro run for iOS build 8.
CI, Maestro included, was green on #31 and #32. verify.sh passed in the
cut (662 tests). Uploaded bundle 33,559,369 bytes. Settings code is
unchanged since build 20, whose 0.4.1 upgrade check passed.

Tester notes: "0.5.1 test build 21: same as build 20, plus the bottom bar
keeps Refresh, Customize Modules, Settings and Alerts on one row on
narrower phones."

## 0.5.1 — versionCode 20, Play internal 2026-12-04

Cut with Evan's go-ahead ("proceed on cut"), internal track only. Built
from main at 0ec2584 (#26, #28, #29), on which CI, Maestro included, was
green. verify.sh passed in the cut (662 tests). Uploaded bundle
33,559,022 bytes.

Upgrade check passed 2026-12-04 on the API 35 emulator: 0.4.1 (vc12)
set up with Wind on at two cells, a "below 40" alert rule and a resized
hero, then vc20's tree (debug, a3da31f) installed over it with
`adb install -r`. Every stored key but the weather cache read back
byte-identical (view_config, alert_rules, region and place included);
whats_new_seen moved 0.4.1 → 0.5.1 once the sheet (0.5.1, 0.5.0, 0.4.2)
was closed. First launch shows the InMobi US notice once, since 0.4.1's
consent answer was Google's; after it the Appodeal banner loads. Not
checked: a fresh install by an account that owns Remove Ads (needs a
real Play account, not the emulator).

Tester notes: "0.5.1 test build 20: one-cell Conditions and Vs. yesterday
tiles (with change colours); tap the line under the temperature for the
reading time; Customize Modules now starts with the look, and the glance
options moved to Settings; Remove Ads owners skip the consent form after
a reinstall."

## 0.5.1 — versionCode 19, Play internal 2026-12-03

Cut with Evan's go-ahead ("push and cut"), internal track only. Built from
02d1185 on `feat/refresh-choices-watch-status`, pushed to PR #23 just
before the cut; CI had not finished on it at upload. verify.sh passed in
the cut (654 tests). Before the push, on a462b29: Maestro
`14-reading-time` and `00-smoke` passed on the API 35 emulator; the iOS
target compiled, iOS Maestro not run. Uploaded bundle 33,606,590 bytes.

Tester notes: "0.5.1 test build 19: new Customize > Reading time choice
for the line under the temperature: Refreshed (when the app last fetched,
the default), Observed (when the weather station took the reading), or
both. Outside the US a forecast reading still says it is a forecast."

### Added
- Customize → Reading time: Refreshed (default), Observed, or Both under
  the reading (a462b29). New defaulted view-config field `readingTime`; a
  layout saved earlier reads as Refreshed. The fetch time is
  `WeatherSnapshot.fetchedAt`; a remembered reading takes the cache's save
  time.

### Fixed
- A forecast reading (outside NWS territory) keeps "Forecast for … ·
  MET Norway" under every choice (02d1185, roborev 7950).

## 0.5.1 — versionCode 18, Play internal 2026-12-03

Cut with Evan's go-ahead ("push and cut"), internal track only. Built from
db77896 on `feat/refresh-choices-watch-status`, pushed to PR #23 just
before the cut; CI had not finished on it at upload. verify.sh passed in
the cut (648 tests). Uploaded bundle 33,569,431 bytes.

Tester notes: "0.5.1 test build 18: the watch now gets the weather on every
app refresh, at your "Update every" setting (with the app closed, Android
allows at most every 15 minutes). Build 17's once-an-hour sending is gone."

### Changed
- Build 17's send-only-on-a-new-observation rule is reverted: Evan wants
  the watch to follow "Update every". Every glance refresh and every
  background run now sends; the glance's old 15-minute hold on an
  unchanged reading is gone too (db77896). Build 17's two keys
  (`gadgetbridge_last_observed`, `gadgetbridge_last_place`) are no longer
  read.

## 0.5.1 — versionCode 17, Play internal 2026-12-03

Cut with Evan's go-ahead ("push and cut"), internal track only. Built from
59cebb6 on `feat/refresh-choices-watch-status`, pushed to PR #23 just
before the cut; CI had not finished on it at upload. verify.sh passed in
the cut (654 tests). Uploaded bundle 33,583,966 bytes.

Tester notes: "0.5.1 test build 17: the watch hand-off now sends only when
the weather station has a new reading (about hourly) instead of every 15
minutes; the watch keeps itself current from Gadgetbridge's copy in
between. Turning Send to Gadgetbridge on still sends at once."

### Changed
- The Gadgetbridge hand-off sends only a new observation or a different
  place, from the glance and the background sync alike. The reading last
  sent is stored (new keys `gadgetbridge_last_observed`,
  `gadgetbridge_last_place`); turning the switch on clears it (59cebb6).

## 0.5.1 — versionCode 16, Play internal 2026-12-03

Cut with Evan's go-ahead ("cutting hte new build is approved"), internal
track only. Built from 2ceab2d on `feat/refresh-choices-watch-status`,
which is NOT pushed, so CI has not run on it. In its place, on that commit:
verify.sh 650 tests; `scripts/e2e.sh android` (CI's ui path) on the API 35
emulator, 14/14 flows passed. The instrumented tests in that path were
skipped, because Evan's phone was also attached over USB and the task
cannot be pinned to one device; they compile in the pre-commit gate.
Uploaded bundle 33,569,575 bytes.

Tester notes: "0.5.1 test build 16: "Update every" now offers 1, 5, 10,
15, 30 min or 1 hour (the watch sync in the background stays at 15 min or
longer); a line under Send to Gadgetbridge shows when weather was last
sent, or that Gadgetbridge isn't installed; every reading and forecast hour
sent to a watch now carries a weather code a Bangle.js can read."

Measured on Evan's Pixel 9 over adb before the cut, on versionCode 15:
the background sync ran on its 15-minute schedule and logged "sent weather
to nodomain.freeyourgadget.gadgetbridge"; Gadgetbridge's receiver and
service were up and the watch connected. Evan reports the watch within
2 F of the app. Gadgetbridge carries whole kelvin, so the watch cannot
match every whole F (rounding on the watch: my-bangle-2oi).

### Added
- "Update every" offers 1, 5 and 10 minutes as well. The Gadgetbridge
  background sync keeps the choice or 15 minutes, whichever is longer.
- A line under Send to Gadgetbridge: when weather last went out, nothing
  sent yet, or Gadgetbridge not installed (new key `gadgetbridge_last_sent`).

### Fixed
- Every slot sent to Gadgetbridge carries an OpenWeatherMap code its
  Bangle.js link can encode. A missing code became byte 255, which breaks
  the watch's forecast decode (313e737).
- The glance does not re-send an unchanged observation within 15 minutes,
  and a new place goes out at once (2ceab2d, roborev 7929).

## 0.5.1 — versionCode 15, Play internal 2026-12-01

Cut with Evan's go-ahead ("approved to upload to internal test track"),
internal track only. Built from 2e9c2cd on `feat/refresh-interval`, the
commit CI ran on (run 46736877705: build, test, pre-commit and the Maestro
UI flows all green). Local gate in the cut: verify.sh 639 tests.

The commit and the bundle: PR #22 was squash-merged (5996a60) and this
checkout was switched to `fix/stale-refresh-keeps-forecast` by another
session while the bundle was still building. 5996a60 has the same tree as
2e9c2cd, the release Kotlin compile had finished before the switch, and the
uploaded bundle was checked afterwards: `RefreshSettingsRepository` is in
the R8 mapping, `refresh_minutes` is in the dex, the "Update every" strings
are in the resources, and the size matches what Play received (33,548,627
bytes). The version bump is committed on `fix/stale-refresh-keeps-forecast`.

Tester notes: "0.5.1 test build: a new "Update every" setting in App
Settings (15 min, 30 min, 1 hour); the glance refreshes itself when
reopened and no longer shows past hours; Send to Gadgetbridge now runs in
the background and sends the forecast and today's high and low; an Alert
sound row on Alerts; the last forecast day shows its low."

No What's new note for 0.5.1 (a patch release; an updating user from 0.4.1
still gets 0.5.0's). Decide before a production promote whether it needs
one: a promote moves this build, so a note means a new cut.

### Added
- "Update every" in App Settings: 15 minutes, 30 minutes or 1 hour, default
  30 minutes. While the app is open the glance refetches once the reading
  is that old; the Gadgetbridge background sync follows the same setting.
  Widgets keep their own 15 minutes and alerts their own schedule (#22).
- An "Alert sound" row on Alerts that opens Android's page for the personal
  alerts channel (#16). Checked on two One UI 9.0 / Android 17 phones in
  Samsung's Remote Test Lab (just-my-weather-cedq).

### Fixed
- The glance refetches when it is reopened with a stale reading, and the
  hourly row drops hours that have passed (#19).
- The last day of an evening forecast shows a low, borrowed from MET Norway
  when NWS has none yet (#19).
- Send to Gadgetbridge runs in the background while the switch is on, sends
  once when it is turned on, and carries today's range, the chance of rain,
  the daily forecast and the coming hours, so a watch no longer shows zeros
  or goes stale (#20; just-my-weather-ky28, just-my-weather-5t9k). Not yet
  confirmed on a real watch: the emulator has no Gadgetbridge.
- An automatic refetch keeps the forecast on screen, and only for the same
  place; the watch hand-off no longer delays the safety-alert check
  (roborev 7797, 7801, 7802).
- From the iOS review fixes on the same line, shared code: Remove ads is
  offered in every state until it is bought (33cbf71), and the weather
  error view links to App Settings (9badd73).

### Settings gate
- One new stored value, the integer key `refresh_minutes`; absent or
  unknown reads as 30. No existing key changed. PreferencesCompatibilityTest
  green on the 0.3.1 and 0.4.1 fixtures (production is 0.4.1).
- Rule 6, the upgrade check over production 0.4.1, has NOT been run for this
  build. Run it before a production promote.

### Known
- The hand-off sends to whichever Gadgetbridge package is installed without
  checking its signer. Evan accepted this on 2026-12-01
  (just-my-weather-l5cv, closed).

## 0.5.0 — versionCode 14, Play internal 2026-11-12 (supersedes 13)

versionCode 14 cut from cac2b21 with Evan's go-ahead, internal track only.
Over 13: vs. yesterday from station observations with a detail sheet and
the evening high-so-far fallback, gaps filled from nearby stations, the
aligned table, the roborev fixes, and the Appodeal Android merge (cac2b21)
from the google-ads-exit session. Gate on cac2b21: Maestro 12/12 on
Pixel_7_API_35 (first pass, no retry) with instrumented tests, verify.sh
603 tests, Android Lint clean. Not pushed, so CI has not run. Evan's
Stage C phone checks (just-my-weather-b6p.3) run on this build. The
What's new / release text about the ad change still needs his approval
before production.

### versionCode 13 (superseded)


Opened 2026-11-11. Absorbs 0.4.2, which never reached Play (iOS 0.4.2
build 4 went to App Review 2026-11-04). Cut from b79c8b6
on `release/0.5.0` with Evan's go-ahead ("get into test tracks"), after
origin/main was merged in (826ef26), so it carries main's ad work:
google-ads-exit Stage A, so no banner on Android in this build. Not
pushed, so CI's `ui` job has not seen it; the same suite ran locally
instead: Android 12/12 flows + instrumented tests (Pixel_7_API_35), unit
tests 556, Android Lint clean.

Tester notes: "0.5.0 test build: a live Preview of each module in
Customize; a new Vs. yesterday module (fills in from the second day); a
Restore purchases row in App Settings; the collapse caret no longer
overlaps wide values. No banner ad on Android in this build while the ad
network change finishes."

Known (fixed after this cut): vs. yesterday read "High —" when a day was
first seen after NWS dropped "Today" (just-my-weather-292).

### Added
- Customize: a Preview switch in each module's fold draws the module as the
  glance would, with the current weather, redrawn on every edit
  (just-my-weather-8g8).
- Vs. yesterday module: today's forecast high and low, each with its change
  from yesterday's. In NWS territory yesterday is what the place's station
  measured (its observations for that local day, if they cover at least 18
  hours), fetched once and kept in the app's record (new store `day_ranges`,
  in PreferencesCompatibilityTest's codec map). Abroad, or without a usable
  station day, it is the forecast the record kept while yesterday was ahead,
  so it fills in from the second day. When the forecast no longer lists
  today (the evening), today's high is the warmest the station has
  measured so far (just-my-weather-292). Drawn as aligned columns; a tap
  opens a sheet saying which side was forecast and which measured
  (just-my-weather-61q). Hidden from widget pickers (just-my-weather-ala).

### Fixed
- The glance fills what the nearest station does not report (a backyard
  station has no sky description, visibility or rain gauge) from the next
  two stations NWS lists, read at the same time; a full station's dry hour
  is 0 in of rain, and with no heat index or wind chill it feels like the
  air temperature (just-my-weather-rvl). Customize's previews show these
  values too, and vs. yesterday's preview loads while the module is hidden.

### Fixed (from 0.4.2)
- A distinct Restore purchases row (iOS App Review).
- The collapse caret shares the label line.

### Settings gate
- Rule 4: fixtures `0.4.1-01-customize`, `0.4.1-02-alerts` and
  `0.4.1-08-places` from production 0.4.1 (v0.4.1 debug build, API 35
  emulator, that build's own Maestro flows) are in
  PreferencesCompatibilityTest (just-my-weather-5tr).
- Rule 6, 2026-11-12: 0.4.1 with a saved place, then 0.5.0 installed over it
  with `adb install -r`. The `saved_places` value read back byte for byte,
  the glance opened on the same place, and What's new 0.5.0 showed.

## 0.4.1 — versionCode 12, Play internal 2026-10-18

Cut from 13d2095 on `release/0.4.1` (PR #3) with Evan's go-ahead; CI green
on PR #3 at 78233da (unit + ktlint + build, Maestro), and the only commit
after it is a beads export. First release with an in-app What's new sheet.

Promoted internal -> production 2026-10-18 (full rollout) with Evan's
go-ahead after he tested it on Android; the same notes as below went to
Play. In Play review from that date.
Prompted by a user asking where humidity and dew point were: the store
listing named them, and visibility, but the glance had none of the three.

### Store-facing (≤500 chars)

> Humidity, dew point and visibility are now modules of their own: switch
> them on in Customize and each gets a tile on your glance, a line in its
> detail sheet, and can carry an alert. Visibility reads in miles or
> kilometres, set by your region or under Region & units; outside the US it
> shows a dash, as MET Norway does not report it. After this update a short
> What's new sheet says so, once.

### In-app What's new

"New modules: humidity, dew point and visibility" (button: Open Customize)
and "Visibility in miles or kilometres" (`whatsnew/ReleaseNotes.kt`).

### Internal

- Added: `WeatherField` HUMIDITY, DEW_POINT, VISIBILITY (one cell, hidden
  by default, alertable; the first two forecastable). NWS observation
  parses `dewpoint` and `visibility`; MET maps dew point. A distance unit
  dimension (`DistanceUnit`, mi in US/UK, km elsewhere) with its Region row.
  just-my-weather-bs0.
- Added: the What's new sheet (`whatsnew/`, `ui/whatsnew/`,
  `WhatsNewRepository`, key `whats_new_seen`). An update from 0.4.0 is told
  from a fresh install by settings the old app left. just-my-weather-7lz.
- Changed: `isForecastable` reads off `forecastValue` (`ForecastPoint.PROBE`);
  the observation sheet's ad hoc Humidity row is now the catalog's.
- Internal: `PreferencesCompatibilityTest` sets aside modules appended on
  read and checks they arrive hidden.
- Pre-tests: verify.sh green (530 tests); shared module compiles for the
  iOS simulator; on Pixel_7_API_35, the three tiles, detail sheet and
  Region row, and the What's new sheet across a real 0.4.0 to 0.4.1 update
  (shown once, Open Customize works, nothing on relaunch or fresh install).

## 0.4.0 — versionCode 11, Play internal 2026-10-14 (supersedes 10)

Same version, a respin for internal testers with collapsible modules and
the regrouped Customize page (4750cc7, just-my-weather-9pz). Cut from
22c5892 with Evan's go-ahead; CI green on PR #1 at that commit (unit +
ktlint + build, Maestro). 0.4.0 has not reached production, so the version
name stays; only the counter ticks.

Submitted for production review 2026-10-15 by Evan, from the Play Console.
The review restarted the same day when the new full description (no "FREE,
WITH ONE SMALL BANNER" section, 5244273) was saved alongside it.

### Store-facing (≤500 chars)

> Conditions, Sun and the Forecast can now be collapsible: switch it on in
> Customize and the tile rests as a small cell with its name. Tap it to open,
> tap the arrow to fold it back. Customize lists your modules first, with the
> view's other options underneath; Density now sits under Look, with its
> preview. "Show times in" is a choice between your phone's location and the
> weather's.

### Internal

- Added: `ModuleSetting.collapsible` + `ModuleKey.canCollapse` (persisted,
  codec-clamped, cleared by `showingOnly` for widgets); `ModuleValue
  .collapsed` and the session set `HomeUiState.expanded`; the folded tile
  and its ▴ control in `ui/home/CollapsedModule.kt` (the forecast draws
  the control in its header). A folded tile has no handle, size actions or
  detail; "Expand"/"Collapse" are screen-reader actions.
- Changed: Customize is two groups, Modules then Options; Density inside
  the Look fold; `TimesInPicker` is a chip row (`TimesIn.label`: Phone
  location / Weather location) in a "Show times in" fold. Test tags:
  `section_density` and `times-in-toggle` are gone; `group_modules`,
  `group_options`, `section_times`, `times_in_<key>`, `collapsible_<key>`,
  `collapse_<key>` are new.
- Pre-tests: verify.sh 508; shared module compiles for the iOS simulator;
  ModuleGridTest 23/23 (2 new) on API 35; Maestro 01-customize and
  05-safety-alerts on API 35; screenshots of each state.

## 0.4.0 — versionCode 10, Play internal 2026-10-14 (supersedes 9)

Same version, a respin for internal testers with the whole-row move. Cut
from 3f8df5f with Evan's go-ahead; CI green on PR #1 at that commit
(unit + ktlint + build, Maestro). The optional API 36 device pass was
skipped: an unclaimed Pixel_7_API_35 emulator was running (not this
session's) and only one device may run at a time.

### Store-facing (≤500 chars)

> Customize is easier to read: every setting folds to one line until you tap
> it, and Density shows a preview of how the glance will look. Buttons now
> have a light outline. Your place name is boxed on the glance: tap it to
> switch places. Long forecasts show a scrollbar. Moving a full-width tile in
> arrange mode now carries it past the whole row it lands on. Ads are
> personalized only if you agree in Google's consent form.

### Internal

- Added: `view/wholeRowTarget`, a full-width tile dragged (or moved with the
  screen reader's Move up/down) crosses a whole lattice band (3a6bd4c).
- Fixed: the drag no longer bounces back over the band it just crossed;
  settle step pure in `ui/home/MovePlan.kt` (3d57a56, roborev 5942).
- Pre-tests: verify.sh 503; instrumented 28/28 and Maestro 10/10 on API 35;
  Maestro 9/9 on the iOS 27 simulator (3a6bd4c); emulator drag checks down,
  up and off-centre (3d57a56).

## 0.4.0 — versionCode 9, Play internal 2026-10-13

Cut from 64877b5 on `ios-port` with Evan's go-ahead (CI green on PR #1, which
is not merged). Internal testers only; promoting to production is Evan's.

### Store-facing (≤500 chars)

> Customize is easier to read: every setting folds to one line until you tap
> it, and Density shows a preview of how the glance will look. Buttons now
> have a light outline, so they look like buttons. Your place name is boxed
> on the glance: tap it to switch places, which are also in App Settings.
> Long forecasts show a scrollbar. Ads are personalized only if you agree in
> Google's consent form.

### Internal

- Added: collapsible Customize (`ui/customize/CollapsibleSection.kt`),
  forecast/sun options inside their module's fold, live
  `ui/home/DensityPreview.kt` (a191165, just-my-weather-v55); boxed place
  name + App Settings → Location (abe25d0); quiet scrollbar (d943e64).
- Changed: the consent SDK decides ad personalization; requests no longer
  force npa=1 (da74242, plan decision 4; privacy policy live on
  raylytics-site, Data safety already declared it, vg0); `subtleBorder`
  outline on in-content buttons (e017a3f); the UI's strings move to one
  shared catalog (3a7419b). Phase 1 KMP restructure (`shared/`) with no
  intended behaviour change.
- Fixed: the arrange bar replaces the action bar while arranging (afc8061,
  nyt.13).
- Pre-tests: verify.sh 494 tests; instrumented 28/28 on API 35 and API 36;
  Maestro 10/10 on API 35 and API 36; signed release AAB builds locally
  with the real AdMob ids; preflight-play OK. Play before the cut:
  production = versionCode 8 (0.3.1), internal = 8.

## 0.3.1 — versionCode 8, Play internal 2026-10-07

Google's consent form (UMP) decides when ads may run, so the UK, Ireland
(and any EEA/Swiss users) can see the banner after consenting, and a US
phone with no SIM and no location gets ads again. Plus a shorter hold to
leave arrange mode.

### Store-facing (≤500 chars)

> Where the law asks first — the UK, the EEA and Switzerland — the app now
> shows Google's consent form before any ad, and you can change your choice
> any time in App settings → Privacy choices. Rearranging the glance is
> quicker to leave: a half-second hold on a tile is enough.

### Internal

- Added: ads/AdsConsent + UmpConsentGateway (UMP 4.0.0); Privacy choices
  in App settings; -PumpGeography debug switch (just-my-weather-5fm.14).
- Changed: region code no longer gates ads (AdConsent/AdEligibility
  removed); arrange-mode exit hold 1s → 500ms (7c283af); the location
  prompt waits for the consent form; Remove Ads owners skip consent.
- Changed: the consent request survives a rotation with the form up (it
  is asked again on the new activity; UMP's "Activity is destroyed" is not
  a choice), emulator-verified.
- Fixed: roborev 5436, 5437, 5439, 5441, 5444.
- Cut from 482bc90 (CI green: unit + ktlint + build, Maestro UI flows).

## 0.3.0 — versionCode 7, Play production 2026-10-07 (internal 2026-10-06; supersedes 6)

Live in production in 15 countries (US + wave 1 + wave 2);
scripts/check-regions.sh agrees with the registry. Store description and
privacy policy (raylytics-site #45, #46) updated the same day.


versionCode 7 cut from bb35f1f (CI green incl. Maestro). It replaces 6,
which must NOT be promoted: 6 still started the AdMob SDK in the EEA, UK
and Switzerland (roborev 5416, 5421, 5424, 5425 + security review — ad
eligibility now from this session's mobile network or location fix only,
fail closed). Store-facing text unchanged.

### versionCode 6 (superseded) — Play internal 2026-10-06

Home screen widgets, and the app outside the US. Cut from main at
4555bec+chore (code identical to 456f3e6, CI green incl. Maestro).
Production opened in 14 more countries the same day (wave 1: CA, AU, NZ,
GB, IE; wave 2: IN, PK, NG, PH, ZA, KE, GH, MY, SG — docs/REGIONS.md).

### Store-facing (≤500 chars)

> Now outside the US: forecasts from MET Norway wherever the National
> Weather Service doesn't reach, a worldwide place search, and units, dates
> and the clock that follow your region (App settings → Region & units).
> And widgets: put a tile of your glance on the home screen and set it up
> the way you set up the glance. They refresh every 15 minutes.

### Internal — regions (epic just-my-weather-5fm)

- Added: MET Norway as the sole source outside NWS territory (cached
  `ResolvedPoint.OutsideNws`), worldwide GeoNames gazetteer, `region/`
  (registry, resolver: manual > phone network > fix > place > language),
  `view/Conventions.kt` (all unit/date formatting), Region & units screen.
- Changed: alert thresholds typed in the user's unit, stored canonical;
  ads withheld where a certified CMP is required (EEA, UK, CH).
- Fixed: roborev 5393, 5394, 5398, 5400, 5402, 5408, 5409.

### Previous store-facing draft (widgets only, superseded)

> Widgets. Put a tile of your glance on the home screen — the temperature,
> feels-like, conditions, wind, pressure, sunrise and sunset, or the forecast
> — and set it up the way you set up the glance: label, density, light or
> dark, accent, typeface, hourly or daily, how far ahead. Resize it like any
> widget; it fits what it shows. New widgets start from your glance's
> settings, and refresh every 15 minutes.

### Internal

- Added: `widget/` — one Glance `GlanceAppWidget` whose config is a
  `ViewConfig` with one visible module plus a `ThemeConfig`
  (`WidgetConfig`, per-widget in `WidgetConfigRepository`); a 15-minute
  `WidgetRefreshWorker` (WorkManager's floor) fetches once for every widget
  into one `WidgetData`; `WidgetContent` draws readings, the sun and the
  forecast in Glance, reusing `ViewConfig.render` and the forecast's day
  grouping. Config and data are mirrored into Glance's per-widget state
  (`WidgetState`) because a live session recomposes without re-running
  `provideGlance`. `ui/widget/WidgetConfigureActivity` is the launcher's
  configure step and the long-press reconfigure (epic just-my-weather-aqd).
- Changed: the Customize screen's pickers moved to `ui/customize/Pickers.kt`
  (internal) so the widget's configure screen uses the same controls.
- Verified on Pixel_7_API_35 (Pixel launcher): placed from the picker (the
  launcher skips the configure step and offers a pencil; the widget seeds
  itself from the glance), reconfigured to Forecast and to Sun/Dark/Serif,
  resized 2×1 → 3×4; hourly grid scrolls and reflows to the width.
- Known: the Pixel launcher places a `reconfigurable` widget without
  opening the configure activity (it offers "Tap to change widget
  settings"); other launchers open it on drop. Both paths are handled.

## 0.2.1 — Play INTERNAL, versionCode 5 — 2026-10-05 (next upload: versionCode 6)

0.2.0 is live in production; everything since goes here. versionCode 5 went
to the internal track on 2026-10-05 via scripts/android/release-internal.sh.

### Store-facing (≤500 chars)

> Sunrise and sunset can show up to two weeks of days — pick how many on
> Customize, and the tile scrolls. Chips, sliders and switches now take the
> accent you chose. The banner no longer nudges the glance when it loads.
> A Rate link in App settings, for when it has earned a place on your phone.

### Internal

- Added: App settings → Help → "Rate Just My Weather", opening the Play
  listing (the Play Store app, else the web page) (just-my-weather-9uu).
- Added: the sun module's day count is a setting (SunDays, 1–14, default
  2) with a "Sun shows N days" slider under Customize → Sun times; the table
  scrolls inside the tile past its height, except while arranging
  (just-my-weather-eia).
- Fixed: every accent-carrying colour role follows the chosen accent
  (selected chips, slider tracks, switch thumbs were Material's purple);
  Customize's intro mentions height (6lf.5).
- Fixed: the banner reserves its height before the ad loads, so the glance
  no longer jumps a second after launch (dm2's flake, and a visible jump).
- Internal: Maestro flows assert bottom-sheet content rather than a tag in
  another window, wait for destination screens, and scroll to the forecast
  switch; 10/10 locally (dm2, p6t).

## 0.2.0 — Play PRODUCTION, versionCode 4 — LIVE 2026-10-05 (submitted 2026-10-04; internal: 4 on 2026-10-04, 3 on 2026-10-03, 2 on 2026-10-02)

The first Play Store build. Internal testing track, manual upload from the
console (the Developer API needs a prior console upload). Production follows
once the privacy policy is live and the listing is complete (epic
just-my-weather-zi8). versionCode 3 is the launch candidate: the ads build with
the real AdMob ids, cut by scripts/android/release-internal.sh --status draft
(the API only accepts drafts before the first production release) and rolled
out from the console. versionCode 4 is the production release: versionCode 3 plus the fixes listed
below. It was attached to the Production track as a DRAFT through the API on
2026-10-04 (an app that has never been published only accepts drafts, on any
track; `promote-play.sh` cannot do this step because it also requires the
build to have been rolled out on internal first) — the "Send for review"
click is console-only: Evan sent it for review on 2026-10-04, after rolling
versionCode 4 out on the closed (alpha) track to retire versionCode 2 — the
pre-ads build without AD_ID — which Play's pre-review check flagged as an
active artifact contradicting the Advertising ID declaration. Approved and
live on 2026-10-05. versionCodes 2–4 are burned: the next upload is 5, and
from here the API accepts rolled-out releases (release-internal.sh without
--status draft; promote-play.sh for production).

### Store-facing (≤500 chars)

> The first release on Google Play. Build your own glance from a grid of
> weather modules: pick which show, size them, drag to arrange, rename, and
> theme them. Tap a tile for details. Hourly and daily forecasts as tiles, up
> to nine days out. Save places from an offline list of US towns or by
> coordinates. Personal alerts on current conditions and the forecast, quiet
> by default. Free with one small banner ad; a one-time purchase removes it.
> No account needed.

### Internal

- Added: modular lattice with corner-drag resize and long-press arrange;
  forecast tiles (hourly, daily 1–7 days from NWS, 8–9 from MET Norway);
  saved places with the bundled Census gazetteer; tap-for-details; sun
  module; Gadgetbridge hand-off; safety-alert opt-in; configurable alert
  cadence and quiet hours; per-rule fire limit (once, up to 99 times, or
  every time) — a rule that reaches its limit switches itself off and the
  toggle re-arms it (just-my-weather-8di).
- Fixed (after versionCode 3): the bug report named the glance state by its
  R8-renamed class ("Glance: n0"); feels like falls back to the air
  temperature when no heat index / wind chill applies; an unreported
  last-hour precipitation says "Not reported" rather than "—".
- Changed (after versionCode 3): About no longer carries a Source code row;
  the privacy policy no longer describes the app as open source.
- Added: one AdMob banner at the foot of the glance (non-personalized) and
  a one-time Remove Ads purchase (`remove_ads`, $0.99) in App settings, with
  restore; the entitlement is kept on the device and re-checked against Play
  on every start (epic just-my-weather-zi8.3).
- Changed: the extended daily forecast comes from MET Norway (CC BY 4.0,
  commercial use allowed) instead of Open-Meteo, whose free tier is
  non-commercial and the Play build carries ads; the cap drops from fourteen
  days to the nine MET reaches, and a saved fourteen reads back as nine.
- Internal: targetSdk/compileSdk 36 on AGP 8.13.2 (Play requires API 36 for
  new apps since 2026-08-31); Play release tooling under `scripts/android/`,
  `store-assets/`, this file.

## 0.1.1 — GitHub release, 2026-07-31 (versionCode 2)

- Fixed: edge-to-edge insets on Android 15+ (status bar overlapped the
  glance; shipped because UI had only been checked on API 34).

## 0.1.0 — GitHub release, 2026-07-31 (versionCode 1)

First testable release: the glance, view customization, and personal alerts
over the NWS data layer.
