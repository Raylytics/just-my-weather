# App Review: what was rejected, and the check before every submission

App Review has rejected this app four times. Each fix answered the letter
that came back and nothing else, and the next reviewer walked a path nobody
had tried. This file is the wider check: every rejection and its real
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
same model), with build 10's code: the notice, its switches and buttons,
Apple's prompt and the banner all fit and respond, and every US path
behaves as on the iPhone.

### 2026-12-16 in detail: two things asked the question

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
second. Hence the two rules now in the code.

## The two rules

Both live in `iosApp/JustMyWeather/Platform/AdsRules.swift` (pure, tested
by `AdsRulesTests`); `AdsService.swift` applies them.

1. **ATT is asked only after a yes** (`mayAskToTrack`). Under the EEA form:
   AGREE, or a choice that consents to purposes 1, 3 and 4. Under the US
   notice: closed with no opt-out left on (ACCEPT ALL). Where no form
   applies, ATT is the one question. An opt-out, a refusal, a notice swiped
   away, or a launch where the consent platform did not load or errored:
   no ATT. The US answer is kept on file (`JMW_UsTrackingChoice`: accepted,
   optedOut or unanswered), and every doubt about it falls towards "not a
   yes" (`usChoiceToKeep`): an opt-out is always kept, a yes only as a
   choice made on the notice now on screen.
2. **The ad SDK starts only once ATT has an answer** (`adsMayRun`, and the
   guard in `startAppodeal`). With the question still open, starting
   Appodeal would let it ask. So someone who said no on the notice gets no
   ad SDK and no banner, until they change the choice under Settings > Ads
   > Privacy choices.

The cost of rule 2 is real: a US user who opts out, or swipes the notice
away, sees no ads at all, where the law would have allowed untargeted ones.
That is the price of having no way to stop Appodeal's prompt. It can be
revisited if Appodeal ships a switch; it is not to be loosened to pass a
build.

## Consent paths

Every path a reviewer can take, and what must follow. "Script" is
`scripts/ios/check-consent-paths.sh`, which runs the path on the simulator
and judges it on the system log (every ATT request the app's process makes
is recorded there, whoever made it). "Unit" is `AdsRulesTests`.

The script runs on both of this project's simulators. On the iPad Maestro
cannot read the notice's buttons or the app's own screens (the app is in a
window there), so the flows in `.maestro/consent-paths/ipad` tap by
position, the script checks on the log that the notice closed, and its
step 3 (changing the answer from Settings) is skipped: walk it by hand. If the
consent platform changes the notice's layout, those positions move; the
run then fails on "the notice closed", not silently.

### US state with a privacy law (the "Do not sell my data" notice)

| # | Path | ATT prompt | Ad SDK / banner | Checked |
|---|---|---|---|---|
| U1 | ACCEPT ALL, OK | Yes, once, after the alert closes | Starts after the ATT answer, either answer | Script 7 |
| U2 | CHANGE PREFERENCES, opt-outs on, SAVE & CLOSE | **No** | No | Script 1 |
| U3 | CHANGE PREFERENCES, SAVE & CLOSE, nothing touched | **No** (the fourth switch is an opt-out that starts on) | No | Script 4 |
| U4 | Notice swiped away | **No** | No | Script 5 |
| U5 | Cold relaunch after U2, U3 or U4 | **No**, and no notice | No | Script 2, 6 |
| U6 | After U2 to U4: Settings > Ads > Privacy choices > ACCEPT ALL | Yes, when the form closes | Starts after the answer | Script 3 |
| U7 | After U1: Privacy choices, opt out | No (already answered) | Keeps running; the opt-out reaches the networks in the GPP string | By hand |
| U8 | After U2: Privacy choices, opt out again, or swipe it away | **No** | No | Unit (`usChoiceToKeep`); by hand |
| U9 | After U4, launched later from a place with no notice | **No** (the unanswered notice is on file) | No | Unit |

### EEA, UK, Switzerland (the TCF form)

| # | Path | ATT prompt | Ad SDK / banner | Checked |
|---|---|---|---|---|
| E1 | AGREE | Yes, when the form closes | Starts after the answer | Unit; **by hand over an EEA network** |
| E2 | DISAGREE | **No** | No | Unit; by hand |
| E3 | MORE OPTIONS, personalised ads (3 or 4) off, SAVE | **No** | No | Unit; by hand |
| E4 | Form swiped or closed unanswered | **No** | No | By hand |
| E5 | Cold relaunch after E2 to E4 | **No** | No | By hand |
| E6 | After E2: Privacy choices > AGREE | Yes, when the form closes | Starts after the answer | By hand |
| E7 | After AGREE: no second consent form from Appodeal | n/a | n/a | By hand |

The script cannot run these: the form shows only on an EEA network, and
the VPN must not filter ad or tracking domains (NordVPN blocked the consent
platform outright, just-my-weather-d3u). Watch the log while doing it
(Console.app, subsystem `io.raylytics.justmyweather`, category `ads`): the
`ads:` and `att:` lines say what was decided and why.

### Everywhere else (no form)

| # | Path | ATT prompt | Ad SDK / banner | Checked |
|---|---|---|---|---|
| N1 | First launch | Yes, a few seconds after the location prompt | Starts after the answer | Unit; by hand on a network outside both |

### Any region

| # | Path | ATT prompt | Ad SDK / banner | Checked |
|---|---|---|---|---|
| A1 | Owner of Remove ads | **No**, and no consent form | No | By hand, with a sandbox account that owns it (`IosApp.gatherConsent` skips the whole flow) |
| A2 | First launch offline, or the consent platform blocked (VPN, DNS filter) | **No** | No | Unit (`cmpLoaded`) |
| A3 | Consent platform slower than 15 s | Only after it answers, by its region's rules | After the answer | By hand (delay `startChoice`) |
| A4 | ATT "Allow Apps to Request to Track" off in iOS Settings | iOS never shows it (status is denied) | Starts | By hand |
| A5 | App sent to the background while a form is up | Asked on return, if still owed | After the answer | By hand |
| A7 | iOS returns from the ATT request with the question still open | Asked again on the next activation | Not before an answer; no empty banner strip meanwhile | Not reproduced; by reading the code |
| A8 | The consent platform errors after it loaded | **No** on that launch | Only if ATT was answered on an earlier launch | By reading the code |
| A6 | The prompt order on first launch: location, consent form, ATT. Never two at once | | | Script, on the iPhone and the iPad |

## Before every submission

Do these on the build that will be submitted, and say so in its
`docs/RELEASES.md` entry.

**Consent and tracking (5.1.1(iv), 5.1.2)**

1. `scripts/ios/check-consent-paths.sh <udid>` passes on a US network,
   once on "JMW iPhone (iOS 27)" and once on "JMW iPad (iOS 27)".
2. Paths E1 to E7 walked by hand over an EEA network; N1 once on a network
   outside both, if one is to hand.
3. On the **iPad**, what its script run skips, by hand: after an opt-out,
   Settings > Ads > Privacy choices > ACCEPT ALL brings Apple's prompt
   once and the banner after it. Over an EEA network, the form is usable
   there too.
4. The reviewer notes (item 5 in `store-assets/app-store-listing.md`) match
   what the build does, path by path. A note that promises a prompt the
   build does not show is its own rejection (2.1).
5. A screen recording from a **physical iPhone**, fresh install, linked in
   the notes: once accepting (the prompt follows) and once opting out (it
   does not). App Review asked for a recording on 2026-11-28, which means
   it expects one from then on.
6. Nothing new asks for tracking: `strings` over the app's frameworks for
   `requestTrackingAuthorization` lists only the binaries it listed last
   time (2026-12-16: the app, AppLovinSDK, InMobiCMP), after any ad SDK or
   adapter version change.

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

13. The US notice's own wording is app wording, not "this website"
    (just-my-weather-31ez, in the InMobi portal).
14. The ad content filters in the Appodeal dashboard match the 4+ rating
    (just-my-weather-k0ro).
15. The Maestro suite on the simulator on the commit being cut, and the
    first-run walk by hand from a deleted app: location, consent, ATT,
    the first-run guide, a glance with weather on it.

## What is not covered

- `AdsService` (the order of events: the consent platform's callbacks,
  timeouts, the app going inactive) has no unit tests and no seam to fake
  the CMP, ATT or Appodeal. Its decisions are in `AdsRules` and tested; its
  sequencing is checked by the script on the US paths and otherwise by
  hand. An independent read of it on 2026-12-16 found no sequence that
  starts the SDK with the question open.
- On the iPad the taps go by position and only the US notice has been
  seen there. The EEA form on an iPad, and a real iPad, are unchecked.
- The script has run on one network, so one state's notice (Kentucky, the
  national section). Another state's notice may show other switches; the
  log line `cmp us regulations consent:` prints every field it reports.
- The EEA rows rest on the form's AGREE storing purposes 3 and 4. If it
  does not, EEA users are never asked and see no ads: row E1 by hand is the
  only check.
- Which choice the reviewer made on 2026-12-16 is an inference (the US
  notice, opted out). The letter does not say.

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
