# App Review: what was rejected, and the check before every submission

App Review has rejected this app four times. Each fix answered the letter
that came back and nothing else, and the next reviewer walked a path nobody
had tried. Three of the four were about consent and tracking, and all
three came from the ad stack the iPhone app ran from 0.4.2 to 0.5.0 (10);
it has since gone back to Google's (2026-12-17, below). This file is the wider check: every rejection and its real
cause, every path through the consent and tracking prompts with what must
happen on it, and the list to run **before any version is submitted**.

A submission is ready when the "Before every submission" list below is
done and written into the release's entry in `docs/RELEASES.md`. Like the
upload itself (CLAUDE.md "Release confirmation gate"), submitting is Evan's
call; this file is what makes that call an informed one.

## The rejections

| Reviewed | Build | Guideline | What the reviewer saw | Real cause | Fixed by |
|---|---|---|---|---|---|
| 2026-11-02 | 0.4.0 (3) | 3.1.1 | No "Restore purchases" once Remove ads was bought | The restore link was hidden for an owner | A Restore purchases row in every state (just-my-weather-i3b) |
| 2026-11-15 | 0.4.2 (4) | 5.1.1(iv) | Apple's tracking prompt (ATT), then the consent form 16 s later | A 15 s offline timeout started ATT before the consent platform had answered | ATT only after this launch's consent answer (build 6) |
| 2026-11-28 | 0.5.0 (6) | 2.1, 2.1(b) | Could not find the ATT request; could not find the purchase | The reviewer declined consent, after which the app (correctly) never asked, and hid Remove ads | Remove ads offered in every state; notes say how to reach ATT; a screen recording (build 7) |
| 2026-12-16 | 0.5.0 (7) | 5.1.1(iv) | ATT shown **after** the user had asked not to be tracked on the consent notice | Two causes, below | just-my-weather-i6h8 |

Three of the four reviews ran on an **iPad Air 11-inch (M3)**. The app is
iPhone-only, so it runs there in a window at iPhone size. Its first run on
an iPad by us was 2026-12-17, on the "JMW iPad (iOS 27)" simulator (the
same model). Google's forms, Apple's prompt and the banner all fit and
respond in that window, and every path behaves as on the iPhone.

### 2026-12-17: build 10 was never submitted, and the ad stack changed

Build 10 (0.5.0) carried the fix for the fourth rejection. Walking the
European paths on it before submitting found a fifth problem in waiting:
in the TCF regions, `Appodeal.initialize` showed **Appodeal's own consent
form** after the InMobi one, on top of the app, even after "Ask App Not to
Track", and answering it overwrote the first form's consent
(just-my-weather-gj5m). Appodeal documents no switch for it, as for its
tracking prompt below. Two of four rejections and this came from one
component doing things by itself.

Evan's decision that day, with the AdMob account reinstated: the iPhone
app goes back to **Google Mobile Ads behind Google's consent platform
(UMP)**, the stack 0.4.0 shipped with (that review's only finding was the
Restore purchases row). Everything below describes that stack. Android
followed on 2026-12-28, after the same second form was seen there in the EEA
(just-my-weather-5j95).

### 2026-12-16 in detail: two things asked the question (the Appodeal builds)

Reproduced on the simulator the same day, on a US network: on the "Do not
sell my data" notice, CHANGE PREFERENCES, turn the opt-outs on, SAVE &
CLOSE, OK. Apple's prompt followed.

1. **Our own gate was the wrong one.** `AdsService` asked ATT wherever
   `canRequestAds` held. Outside the EEA that is always true, opt-out or
   not, because the law lets ads run after a US opt-out. The reviewer notes
   even described it: "or make choices and save. The ATT request follows."
2. **Appodeal asks by itself.** With our gate fixed, the prompt still came,
   four seconds after `Appodeal.initialize`. A debugger breakpoint on
   `requestTrackingAuthorization` showed the caller: Appodeal's bundled
   Stack Consent Manager (`loadAndPresentIfNeeded` > `attStep`). Appodeal
   runs it on every initialization and documents no switch for it. Before
   this it had never fired, only because our own request always got there
   first.

A fix for the first cause alone would have been rejected again for the
second. The lesson outlived that SDK: **count every tracking request in
the system log, whoever makes it**, on every path, after every SDK or
console change.

## The rules

The decisions live in `iosApp/JustMyWeather/Platform/AdsRules.swift` (pure,
tested by `AdsRulesTests`); `AdsService.swift` applies them, in an order
`AdsServiceTests` walks with fakes for Google, Apple and the clock
(`AdsSeams.swift` has the protocols and the real calls behind them).

1. **ATT is asked only after a yes, or where nothing was asked before it**
   (`mayAskToTrack`). Under the European consent form: Consent, or a
   choice that consents to purposes 1, 3 and 4. Where no form applies,
   ATT is the one question. A refusal, a partial choice without
   personalised ads, or a US opt-out on file: no ATT, on that launch or
   any later one. That holds wherever the later launch is: a refusal given
   on the form stays stored when Google next says no form applies (the
   user travelled, or Google places them elsewhere), and a stored answer
   that is not a yes closes the question there too. Nothing stored, which
   is everyone who never saw a form, leaves it open.
2. **Nothing is asked before Google has answered on this launch**
   (`answered` in `AdsService`). A stored answer cannot say whether a form
   is about to show; the 0.4.2 (4) rejection was a prompt that beat the
   form by 16 seconds. A launch that is offline, or where the request
   fails, asks nothing and starts no ad SDK.
3. **Only two things can ask at all**: this app (`askToTrack`), and
   Google's consent SDK, which asks only through an **IDFA explainer
   message** published in AdMob > Privacy & messaging (its "Continue"
   screen, then Apple's prompt). Google Mobile Ads never asks. **That
   message stays unpublished** (since 2026-12-18), so this app's rule is
   the only one that decides. With it published, Google's SDK asks by
   its own, looser rule: seen 2026-12-18 on build 11's code, Manage
   options with only "Store and/or access information on a device"
   switched on, then Confirm choices, brought Apple's prompt although
   every advertising purpose was off and `mayAskToTrack` was false. The
   script's two form paths (Consent, and every switch off) had both
   passed with the message published; only a partial choice shows it.

Someone who refuses still gets the banner: Google serves it without the
advertising identifier. (The Appodeal builds had to keep the ad SDK down
for them, because that SDK asked the question itself.)

**The AdMob console is part of the build.** Which forms exist, their
buttons and their wording are set in AdMob > Privacy & messaging and can
change without a new build. Since 2026-12-18 the iOS app has: a European
regulations message (first screen: Consent, Manage options; no "Do not
consent" there), no IDFA explainer message (unpublished that day by
Evan, for the reason in rule 3; it was published from 2026-12-17), and no
US states message. Any change there is a reason to rerun the script and
re-read the reviewer notes.

## Consent paths

Every path a reviewer can take, and what must follow. "Script" is
`scripts/ios/check-consent-paths.sh`, which runs the path on the simulator
and judges it on the system log (every ATT request the app's process makes
is recorded there, whoever made it). "Unit" is `AdsRulesTests`. The script
needs no VPN: a Debug build takes Google's debug geography
(`-JMWConsentGeography eea|us|other`), and it prints what the network it
runs on really gets.

The script runs on both of this project's simulators. On the iPad Maestro
cannot read Google's forms or the app's own screens (the app is in a
window there), so the flows in `.maestro/consent-paths/ipad` tap by
position and the script checks on the log that the taps did what they
should. Since 2026-12-18 that includes steps 7 and 9 (changing the answer
from Settings): the Settings button sits higher once the banner shows, so
the script waits for the banner first. If Google changes a form's layout,
or the app's Settings screen changes, those positions move; the run then
fails by name ("the form stored a refusal", "the form stored the
consent"), not silently.

The window itself moves too, and the simulator keeps its place between
installs. On 2026-12-23 it sat at x = 227 until step 10 took the app off
the front and brought it back, and at 242 from then on; the Settings tap,
ten points inside the button's left edge, then fell between two buttons
and steps 7 and 9 failed on every build (just-my-weather-4akw). The tap
now aims at the part of the button both places share. If those two steps
fail on a build whose ad code did not change, look at where the window is
in the screenshots Maestro keeps (`~/.maestro/tests`) before suspecting
the app.

### Where no consent form applies (the United States, and everywhere outside the next table)

| # | Path | ATT prompt | Banner | Checked |
|---|---|---|---|---|
| N1 | First launch: location, then Apple's prompt, asked by this app | Yes, once | After the answer, either answer | Script 1, 3, 4 |
| N2 | Cold relaunch after N1 | **No** | Yes | Script 2 |
| N3 | "Allow Apps to Request to Track" off in iOS Settings | iOS never shows it | Yes | By hand |
| N4 | A US states message published in AdMob, and an opt-out made from Privacy choices | No (already answered at first launch; `usOptedOut` keeps it closed if it was not) | Yes, restricted by Google | Unit. **Never seen**: the account has no such message |

### EEA, UK, Switzerland (Google's consent form)

| # | Path | ATT prompt | Banner | Checked |
|---|---|---|---|---|
| E1 | Consent | Yes, once, when the form closes | After the answer | Script 8 |
| E2 | Manage options > Confirm choices, switches off (the refusal) | **No** | Yes, without the advertising id | Script 5 |
| E3 | Manage options, personalised ads (3 or 4) left off, Confirm | **No** | Yes | Unit; by hand 2026-12-18 with only purpose 1 on (no request in the log, banner loaded). With the IDFA explainer published this path DID ask (rule 3) |
| E4 | Cold relaunch after E2 or E3 | **No**, and no form | Yes | Script 6 |
| E5 | After E2: Settings > Ads > Privacy choices > Consent | Yes, once, when the form closes (asked by this app) | Yes | Script 7 |
| E9 | After E2: Privacy choices, refused again, with Apple's question never answered | **No** | Yes | Script 6b; unit (`AdsServiceTests`) |
| E6 | After E1: Privacy choices, refused | **No** (answered long ago) | Yes | Script 9 |
| E7 | No second form or screen from anything after the first | n/a | n/a | Script (the flows assert the glance is back); by hand |
| E8 | After E2 or E3: a launch where no form applies (a traveller; a VPN switched off) | **No**: the refusal is still stored | Yes | Script 12 (EEA then US debug geography on one install; it also checks that Google kept the refusal); unit (`AdsRulesTests`, `AdsServiceTests`) |

The form has no close button and cannot be swiped away, so there is no
"dismissed unanswered" path.

### Any region

| # | Path | ATT prompt | Ad SDK / banner | Checked |
|---|---|---|---|---|
| A1 | Owner of Remove ads | **No**, and no consent form | No | By hand, with a sandbox account that owns it (`IosApp.gatherConsent` skips the whole flow) |
| A8 | Remove ads bought or restored after the sequence started, or the store answering late for a reinstalled owner | **No** from that moment: a request that failed is not tried again, an answer that arrives late shows no form, a prompt parked until the app is in front is dropped. A form already on screen is the user's to close, and nothing follows it | Not started if it had not; no banner | Unit (`AdsServiceTests`, "Remove Ads bought after the sequence started"). Not on the script: a build launched outside Xcode's scheme has no StoreKit test store to buy from |
| A2 | First launch offline, or Google's consent servers blocked (VPN, DNS filter) | **No** | No | Script 10 (the debug switch `unreachable` fails every request of the launch); unit (`AdsServiceTests`; `answeredThisLaunch` in `AdsRulesTests`) |
| A3 | Google slower than 15 s | Only after it answers, by its region's rules | After the answer | Unit (`AdsServiceTests`, an answer after the timeout) |
| A4 | App sent to the background while a form is up | Asked on return, if still owed | After the answer | Unit (`AdsServiceTests`, an inactive app); by hand |
| A5 | iOS returns from the ATT request with the question still open | Asked again on the next activation | Starts meanwhile, without the id | Unit (`AdsServiceTests`); not reproduced on a device |
| A6 | The prompt order on first launch: location, consent form, ATT. Never two at once | | | Script, on the iPhone and the iPad |
| A7 | After A2, the app becomes active again (a return from another app, or a system alert closing) | Google is asked again, once per activation while there is no answer; then by its region's rules, as on a launch | After the answer | Script 11 (`unreachable-us`: the first request fails, the next is sent); unit (`AdsServiceTests`). Settings > Ads says "Couldn't reach the consent service" meanwhile (script 10, on the iPhone) |
| A9 | A consent form that is due and fails to load, or has not shown after 60 s | **No**: nobody answered. Google is asked again on the next activation, form included, as in A7. If the late form is on screen by then, that activation asks nothing | No, until the form is answered | Unit (`AdsServiceTests`); not reproduced on a device |

## Before every submission

Do these on the build that will be submitted, and say so in its
`docs/RELEASES.md` entry.

**Consent and tracking (5.1.1(iv), 5.1.2)**

1. `scripts/ios/check-consent-paths.sh <udid>` passes, once on "JMW iPhone
   (iOS 27)" and once on "JMW iPad (iOS 27)", on a Debug build of the
   commit being cut. Its step 0 prints what the AdMob account serves;
   compare it with "The AdMob console is part of the build" above.
2. On the **iPad** the script's taps go by position, on every step. A
   step that fails there can be a moved button and not the app: look at
   the simulator (`xcrun simctl io <udid> screenshot`) before reading the
   failure as the app's, and correct the position in
   `.maestro/consent-paths/ipad` if that is what it was.
3. One fresh install of the **Release** configuration on the simulator
   (no debug geography there): what this network gets, with one tracking
   request in the log.
4. The reviewer notes (item 5 in `store-assets/app-store-listing.md`) match
   what the build and the AdMob account do, path by path, button name by
   button name. A note that promises a prompt the build does not show is
   its own rejection (2.1).
5. No recording goes with the notes (Evan's decision, 2026-12-17). App
   Review asked for one on 2026-11-28 and may again; if it does, record
   from the build under review on a physical iPhone, fresh install, once
   consenting and once refusing.
6. Nothing new asks for tracking: `strings` over the app binary for
   `requestTrackingAuthorization`, after any SDK version change, and the
   script's counts (they catch what `strings` only hints at).

**Purchases (3.1.1, 2.1(b))**

7. Settings > Ads shows "Remove ads" in every state until bought, and
   "Restore purchases" in every state including after: with a banner,
   after an opt-out, with no network. Maestro `12-remove-ads`.
8. The purchase's review screenshot and review notes in App Store Connect
   are the current ones.

**What the reviewer is told (2.1, 2.3)**

9. Notes say where each thing is, in the app's current labels. Every
   regional difference is written down (Apple asks for that in so many
   words). Nothing is promised that is not attached.
10. The description, screenshots and "What's New" describe this build, on
    iOS (no Android wording, no feature iOS lacks: docs/PARITY.md).
11. Privacy policy and support URLs answer (they did on 2026-12-16).

**Privacy labels (5.1.1, 5.1.2)**

12. App Privacy labels re-read against the privacy report of the archive
    being submitted, after any SDK change (docs/APP_STORE.md, step 7).

**Other things a reviewer meets**

13. Google's forms read as this app's (its name, no "this website"), in
    AdMob > Privacy & messaging.
14. The ad content settings in AdMob (Blocking controls > ad content
    rating) match the 4+ age rating.
15. The Maestro suite on the simulator on the commit being cut, and the
    first-run walk by hand from a deleted app: location, consent, ATT,
    the first-run guide, a glance with weather on it.
16. The Swift tests pass on the commit being cut (`xcodebuild test`, the
    command is in CLAUDE.md "iOS app"; boot the simulator first). No
    script, hook or CI job runs them, and the path tables above cite them.

## What is not covered

- `AdsService`'s order of events (Google's callbacks, the two timeouts,
  the app going inactive, an ask iOS could not show) is unit-tested since
  2026-12-18 by `AdsServiceTests`, with fakes behind the protocols in
  `AdsSeams.swift`. What the fakes stand in for is not: the real calls
  into Google's SDKs and Apple's prompt (`GoogleConsentPlatform`,
  `AppleTrackingPrompt`, `GoogleAdNetwork`, `UIKitAppActivity`) are
  checked only by the script, on a simulator.
- A launch with Google out of reach (script 10 and 11) is made by a debug
  switch that fails the request before it is sent. A phone that is really
  offline, or behind a VPN that blocks Google, has not been walked since
  the retry was added (2026-12-18).
- The European and US-state paths run on Google's **debug geography**, not
  on a network in those places. It is Google's own switch for this, but a
  real EEA network was not used with this stack.
- A US states message has never been published for this app, so Google's
  opt-out form, the Privacy choices row in the US, and the GPP string
  `usOptedOut` reads have never been seen. The decoder follows the IAB's
  layout and counts anything it cannot read as an opt-out.
- The script has no partial-choice step (Manage options with some
  switches on); that path was walked by hand on the iPhone simulator on
  2026-12-18 and is otherwise the unit tests' (just-my-weather-9vy7).
- A refusal on the European form followed by a launch in a region with
  no form (E8) is closed in the code since 2026-12-23, but only by what
  Google leaves stored: the rule reads the refusal from the TCF keys, and
  that Google keeps them when the region changes was seen with the debug
  geography only (script 12 fails by name if it stops). A real move
  between regions is unchecked. Build 11 does not have the rule.
- On the iPad the taps go by position; a real iPad is unchecked.
- A physical iPhone, and a live (non-test) ad, are unchecked until a
  TestFlight build is on a phone.

## Keeping the review small

Each new feature in a resubmission is new ground for a reviewer. When a
version is in a rejection loop, the next build should differ from the
reviewed one by the fix and as little else as can be managed, and what
else it carries should be checked against this list as if it were being
reviewed for the first time.

## When a rejection comes

1. Reproduce it before changing anything, on the reviewer's device class
   and from a deleted app. If it cannot be reproduced, ask in the
   Resolution Center which choices the reviewer made; the letter invites
   that.
2. Find every cause, not the first one. Fix the first, run the path again,
   and look at the log, not only the screen.
3. Add the path to the tables above and to the script or the unit tests.
4. Add the row to "The rejections".
