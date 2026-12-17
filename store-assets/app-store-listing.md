# App Store Connect listing — Just My Weather (iOS)

Living reference for every field of the App Store listing. **Edit it here
first, then paste into App Store Connect**, in the same change that alters
the app. Mirror for Android: `play-store-listing.md`. The bootstrap and the
release procedure are in `docs/APP_STORE.md`.

Status 2026-10-13: draft. The App Store Connect record does not exist yet
(just-my-weather-k7j), so nothing here has been entered. Fields marked
**TBD** need a decision or a live URL before the first submission.

Everything below is documentation except the fenced copy blocks, which are
what gets pasted. App Store Connect fields take plain text: no Markdown.

## How the fields behave

- **App-level, set once** (App Information, Age Rating, App Privacy,
  Pricing and Availability): rarely change. Re-confirm when App Store Connect
  asks during a release.
- **Listing copy** (name, subtitle, promotional text, description,
  keywords, URLs): the name and subtitle change only with a new version;
  promotional text can change at any time without one.
- **Per release** (What's New, build, screenshots): see "Per-release
  fields".

## Differences from the Play listing, on purpose

- The store and the account are Apple's: "App Store", "Apple Account".
- No Gadgetbridge and no widgets: neither exists on iOS (docs/PARITY.md).
- Alerts are described as best effort in the background, because iOS
  decides when the check runs (plan decision 2). The app says the same on the
  Alerts screen.
- The ads line describes consent and Apple's tracking prompt. It does not
  say ads are "requested as non-personalized": that stopped being true on
  both platforms with commit da74242 (the Play description still says it,
  flagged in just-my-weather-vg0).

---

## App Information (app-level)

| Field | Value |
|---|---|
| Name | see "App Name" |
| Bundle ID | `io.raylytics.justmyweather` (same as Android) |
| SKU | `justmyweather-ios` |
| Primary Language | English (U.S.) |
| Primary Category | **Weather** |
| Secondary Category | **TBD**. Utilities is the obvious candidate; leave empty if unsure. |
| Content Rights | Does not contain, show, or access third-party content: **No**. The weather data is public government data the app fetches and displays itself; there is no third-party media. |

### Age Rating

Every content item **None** / **No**, except:

| Question | Answer |
|---|---|
| Advertising | **Yes**. The app shows one banner, mediated by Appodeal, to anyone who has not bought Remove Ads. Leaving it unset halted open-frame's 1.5.1 review (2026-10-10); Apple's scan finds the SDKs. |
| Unrestricted web access | No |
| Gambling and contests | No |
| User-generated content | No |
| Medical or treatment information | None |

Expected result: **4+**. Confirm in App Store Connect; Apple's questionnaire
changes, so answer any new question honestly and record it here.

---

## Listing copy

### App Name (30 chars max)

```
Just My Weather
```

(15 chars.) The same name as on Play. If App Store Connect reports it taken,
the fallback is `Just My Weather – Forecast` (just-my-weather-k7j).

### Subtitle (30 chars max)

```
Modular, custom weather view
```

(28 chars.) Carries the two search targets from `ASO_NOTES.md`
("modular weather app", "custom weather"). App Store search indexes the
name, subtitle and keywords together, so these words are not repeated in the
keyword field. Reserves: `Custom weather, your alerts` (27),
`Your weather, your own alerts` (29).

### Promotional Text (170 chars max, editable without a new build)

```
Your own weather view: pick the numbers, size the tiles, and get alerts for the conditions you care about.
```

(106 chars. No "free" or ads here: the store already shows the price, and
the description covers the banner.)

### Description (4000 chars max)

Adapted from `full-description.txt` (the Play description) for iOS. Paste
verbatim. Plain text; the ALLCAPS lines are the headers.

```
Just My Weather is a modular weather app: a custom weather view built from the data points you care about, arranged how you want, with alerts on exactly the conditions you choose. Nothing else.

Most weather apps decide for you: ten-day forecasts, radar, air quality, pollen, UV, hourly scrubbers, and then they bury the one number you opened the app to check. Just My Weather inverts that. The default is quiet and sparse. The power is building your own custom weather view and your own alerts, and editing everything else away.

A MODULAR, CUSTOM WEATHER VIEW

• The glance is a grid of modules. Choose which data points show: temperature, feels like, conditions, humidity, wind, pressure, dew point, visibility, sun times, hourly forecast, daily forecast, and more.
• Size each module, wide and tall. Size is prominence: the thing you care about most gets the biggest tile.
• Touch and hold to arrange the grid in place, the way you arrange your Home Screen. Drag a corner to resize.
• Pick a density from spacious to compact. Theme it: light, dark, or system; your accent color; your typeface.
• Tap a tile for the details behind it.

YOUR OWN ALERTS

• Rule-based alerts on current conditions and the forecast: "overnight low below 35°", "chance of rain above 50% within 12 hours", "wind over 25 mph".
• Quiet by default. A rule fires once when the condition starts, not every hour it persists.
• Optional quiet hours. Official weather warnings in the US, if you want them.
• Evaluated and delivered on your iPhone. No account, no server.
• In the background, iOS decides when the app may check, so an alert can arrive late. Opening the app checks at once.

FORECASTS FROM THE SOURCE

• Current conditions, hourly, and daily forecasts from the US National Weather Service in the US, and from MET Norway everywhere else. No middleman.
• The daily view can reach nine days, the last two from MET Norway in the US, clearly marked.
• Units, dates and the clock follow your region automatically, or set them yourself.
• Saved places: search a bundled offline list of about 60,000 towns and cities worldwide, or enter coordinates. No geocoding service sees what you type.

NO ACCOUNT, YOUR DATA STAYS PUT

• No sign-up and no analytics of our own. Your view, places, and alert rules stay on your iPhone.
• Location is approximate and optional. The weather services receive only the coordinates of the place you are looking at.
• Ads come through Appodeal, which measures its own ads. Ads are personalized only if you allow tracking and, where the law asks, consent.

If you have been looking for a customizable weather app that shows only what you ask for, this is it.

Weather from the US National Weather Service in the United States and from MET Norway elsewhere. Official weather warnings are available in the US only.
```

(2827 chars, measured with `wc -m`.)

### Keywords (100 chars max, comma-separated, no spaces)

```
forecast,alert,rain,temperature,wind,hourly,daily,minimal,simple,nws,notification,customizable,frost
```

(100 chars.) Strategy, following open-frame's: never repeat words already in
the name or subtitle ("just", "my", "weather", "modular", "custom", "view"),
since Apple already matches them; cover what people type instead of
"weather" (forecast, rain, temperature, wind) and the app's distinctive
features (alert, notification, frost). Revisit once App Store Connect shows
search data.

### URLs

| Field | Value |
|---|---|
| Privacy Policy URL | **TBD**: planned `https://raylytics.io/justmyweather/privacy-ios`, rendered from `store-assets/privacy-policy-ios.md` in the `raylytics-site` repo (just-my-weather-kvr). The app already links this exact URL from App Settings → About (`PRIVACY_POLICY_URL_IOS`), so it must be live before review. |
| Support URL (required) | **TBD**. It must be a live page with a way to reach us. Candidate: a `https://raylytics.io/justmyweather/support` page giving `dev@raylytics.io`; whether such a page exists is unverified. |
| Marketing URL (optional) | **TBD**. Candidate: `https://raylytics.io/justmyweather` once a landing page exists; until then leave empty. |

### Copyright

```
© 2026 Raylytics, LLC
```

---

## App Privacy

Entered under App Privacy, with the privacy policy URL above. Do not fill it
from this file: take the answers from the archive's privacy report, as
`docs/APP_STORE.md` "Privacy labels and the policy" explains (the ad SDKs
declare what they collect in their own manifests, and the report merges
them). Record the published answers here once entered.

**Published 2026-11-29 from build 7's archive** (0.5.0, the Appodeal +
InMobi CMP build). Its 17 `PrivacyInfo.xcprivacy` files, merged the way
Xcode's privacy report merges them (a type is linked or tracking if any SDK
says so; purposes are the union), declare tracking (MyTracker, domain
`consent.tracker-api.my.com`) and the 13 types below. The 2026-11-12 entry
had 9 of them; Crash Data, Customer Support, Purchase History and User ID
were added and Performance Data marked as used for tracking, so the labels
match the report exactly. Several SDKs declare types the app never hands
them (User ID, Purchase History, Customer Support); they are declared
anyway, because an answer narrower than the build's own report invites a
review question (`docs/APP_STORE.md`).

The app's own code collects nothing: it sends forecast coordinates to NWS
and MET Norway and keeps everything else on the device.

**Does this app collect data?** → **Yes.**

| Data type | Purposes | Linked to user | Used for tracking | Declared by |
| --- | --- | --- | --- | --- |
| Location → Precise Location | Third-Party Advertising | No | Yes | Appodeal |
| Location → Coarse Location | Third-Party Advertising, Developer's Advertising or Marketing, App Functionality | No | Yes | Appodeal, BidMachine, UMP |
| User Content → Customer Support | Third-Party Advertising | No | Yes | Appodeal |
| Identifiers → User ID | Third-Party Advertising, Analytics | Yes | Yes | Appodeal, BidMachine, IASDKCore |
| Identifiers → Device ID | Third-Party Advertising, Analytics, App Functionality | Yes | Yes | Appodeal, BidMachine, IASDKCore, myTarget, MyTracker, Stack consent, Unity Ad Quality |
| Purchases → Purchase History | Third-Party Advertising, Analytics | Yes | Yes | Appodeal, MyTracker |
| Usage Data → Product Interaction | Third-Party Advertising, Developer's Advertising or Marketing, Analytics, App Functionality | Yes | Yes | Appodeal, BidMachine, MyTracker, OMSDK, UMP |
| Usage Data → Advertising Data | Third-Party Advertising, Developer's Advertising or Marketing, Analytics | Yes | Yes | Appodeal, BidMachine, IASDKCore, myTarget, OMSDK |
| Usage Data → Other Usage Data | Third-Party Advertising, Analytics | No | No | IASDKCore |
| Diagnostics → Crash Data | Analytics, App Functionality | No | Yes | Appodeal, IASDKCore |
| Diagnostics → Performance Data | Third-Party Advertising, Analytics, App Functionality | No | Yes | Appodeal, BidMachine, UMP, Unity Ad Quality |
| Diagnostics → Other Diagnostic Data | Analytics, App Functionality | No | No | Unity Ad Quality |
| Other Data → Other Data Types | Third-Party Advertising, Developer's Advertising or Marketing, Analytics, App Functionality | Yes | Yes | Appodeal, BidMachine, IASDKCore |

Not declared beyond the manifests: the forecast coordinates (sent per
request to NWS and MET Norway for real-time servicing) and the
bug-report/idea email (the user sends it from their own mail app). Re-check
after any ad SDK or adapter upgrade: regenerate the merge from the uploaded
archive and compare.

---

## In-App Purchase

| Field | Value |
|---|---|
| Type | Non-Consumable |
| Reference name | Remove ads |
| Product ID | `remove_ads_just_my_weather` (created 2026-10-13; `remove_ads` is open-frame's on this account; `shared/…/billing/AppStoreProducts.kt` maps it to the shared `remove_ads`) |
| Price | USD 0.99 |
| Display name (en-US) | Remove ads |
| Description (en-US) | One purchase removes the banner for good. |
| Review screenshot | `store-assets/screenshots/ios/iap-review-remove-ads.png`: App Settings > Ads with Privacy choices, Remove ads · $0.99 and Restore purchases (recaptured 2026-11-28 from the build 7 code on the iOS 27 simulator). App Store Connect still held the 2026-10-14 capture (git 9bde22f, no Restore row) on 2026-11-28: the 11-02 recapture was never uploaded, and the API refuses to delete the old one while the purchase is in the submission, so replace it in the web UI (In-App Purchases > Remove ads > Review Information). |
| Review notes | Where to find it: on the main screen tap App Settings (in the row of buttons under the weather), then Ads > "Remove ads · $0.99". It is offered in every state until bought, whatever was chosen in the consent form, also when no banner is showing. "Restore purchases" is the row under it. After the purchase the Ads section reads "Ads removed" and the banner is gone. (entered 2026-11-28 after the 2.1(b) rejection) |
| Family Sharing | Off (as in `Products.storekit`). **TBD** whether to turn it on. |

The first submission must include the in-app purchase with the version, or
Apple reviews the app without it.

---

## Pricing and Availability

| Field | Value |
|---|---|
| Price | Free |
| Availability | **Only the 15 live regions**: United States, Canada, Australia, New Zealand, United Kingdom, Ireland, India, Philippines, Nigeria, South Africa, Pakistan, Kenya, Ghana, Singapore, Malaysia (just-my-weather-aoi). |
| Make available in new countries automatically | **Off**. Regions open deliberately (docs/REGIONS.md, "On iOS"). |
| Pre-order | Not used. |

---

## App Review Information (per submission)

| Field | Value |
|---|---|
| Contact name | Evan Ray |
| Contact email | `dev@raylytics.io` |
| Contact phone | (provide at submission) |
| Sign-in required | **No**. The app has no accounts. |
| Demo video | None attached; the notes say a recording is available on request. See `docs/APP_STORE.md` "Demo video for review". |

### Notes for Reviewer (paste into the textarea)

```
Just My Weather is a weather app that shows only the data points the user picks, in a grid they arrange, with alerts on conditions they define. Reviewer notes:

1. NO ACCOUNT. Every feature works without signing in. The app has no server of its own.

2. WEATHER DATA. Forecasts come from the US National Weather Service (api.weather.gov) for US places and from MET Norway (api.met.no) elsewhere. Both are free public government services. The app sends them only the coordinates of the place being viewed.

3. LOCATION. Location is optional, while using the app, approximate accuracy. If declined, the app shows its default place and the user can search for a place by name (an offline list bundled in the app).

4. ALERTS. Alerts are rules such as "temperature below 35° overnight", checked with iOS background app refresh, so they can arrive late; the Alerts screen says so. Official NWS warnings (opt-in) post as time-sensitive notifications and exist only for US places during active warnings. A reviewer cannot trigger one on demand; a recording of an alert arriving on a physical iPhone is available on request.

5. ADS, CONSENT AND TRACKING. One banner at the bottom of the main screen, mediated by Appodeal. The order on first launch is fixed: (a) the location request (item 3); (b) the InMobi consent platform decides from the network location which privacy rules apply and, where a form applies, shows it and waits for it to be closed; (c) Apple's App Tracking Transparency (ATT) request, ONLY for a user who agreed on that form, or where no form applies; (d) the ad SDK starts only after the ATT request has been answered. A user who opts out, declines, or closes the form without answering is NOT asked to track, and no ad SDK runs for them: they see no ads.

CHANGED SINCE THE LAST REVIEW. Build 7 was rejected under 5.1.1(iv) because the ATT request appeared after an opt-out on the "Do not sell my data" notice. This build never shows the ATT request after an opt-out, a refusal or a form closed unanswered, on that launch or any later one.

THE REGIONAL VARIATIONS AND HOW TO SEE EACH. Screen recordings on a physical iPhone, fresh install, recorded in the US: accepting, <<RECORDING-URL-ACCEPT>>; opting out, <<RECORDING-URL-OPT-OUT>>
- First: Settings > Privacy & Security > Tracking > "Allow Apps to Request to Track" must be on (with it off, iOS never shows the request). Then delete the app, reinstall it and open it.
- US states with a privacy law, California included: a "Do not sell my data" notice appears after the location request. ACCEPT ALL, then OK: the ATT request follows. CHANGE PREFERENCES > SAVE & CLOSE with any opt-out left on, or the notice swiped away: no ATT request and no ads.
- European Economic Area, United Kingdom, Switzerland: a consent form appears after the location request. AGREE (or MORE OPTIONS > AGREE TO ALL): the ATT request follows when the form closes. DISAGREE, or a choice that leaves personalised advertising off: no ATT request and no ads.
- Elsewhere: no consent form applies; the ATT request appears a few seconds after the location request.
- To change a choice at any time: App Settings (in the row of buttons under the weather) > Ads > Privacy choices reopens whichever form applies. Agreeing there, after an earlier opt-out, brings the ATT request when the form closes.
The consent form loads from InMobi's servers: a VPN or DNS filter that blocks ad and tracking domains stops it, and the app then neither shows ads nor asks to track (it never asks without a consent answer). The ad is never given the user's places, rules or weather.

6. IN-APP PURCHASE. "Remove ads" (remove_ads_just_my_weather), a $0.99 non-consumable. To find it: on the main screen tap App Settings (in the row of buttons under the weather; also on the error screen if the weather cannot load), then Ads > "Remove ads · $0.99". It is offered until it is bought, whatever was chosen in the consent form, also when no banner is showing. "Restore purchases" is the row under it in every state, also after the purchase; it calls AppStore.sync() and re-reads the entitlements. After the purchase the section reads "Ads removed", the banner is gone, and the app stops showing the consent form and asking to track. If the sandbox account already owns Remove ads, the app recognizes it at launch and shows no consent form, no ATT request and no banner (a user who removed ads is not tracked); use a sandbox account without the purchase to see them.

Contact: dev@raylytics.io
```

The 0.4.0 submission's notes (read back from App Store Connect
2026-11-02) were this text with no video line and no "attached video"
sentence in note 4: nothing was attached, so nothing may claim to be.
Keep it that way unless a video is actually attached (a placeholder, or a
promise of one, is a 2.1(a) "Information Needed" rejection).

**The two `<<RECORDING-URL-…>>` tokens in item 5 are not to be pasted.**
Replace them with the links to the recordings made from the build being
submitted (one accepting, one opting out; `docs/APP_REVIEW.md` on main, "Before
every submission", step 5). The 0.5.0 (7) recording
(https://www.youtube.com/shorts/Aq053NhdyF8) shows the accept path of a
build whose opt-out path was rejected; do not reuse it. Item 5 was
rewritten 2026-12-16 after the 5.1.1(iv) rejection of 0.5.0 (7): the old
text told the reviewer that the ATT request follows "make choices and
save", which was the defect.

**Since the 0.5.0 (6) rejection (2026-11-28) a recording is required.**
App Review asked for a screen recording from a physical device showing a
fresh install, the ATT request and the flow after it, "in the Notes
field". The 0.5.0 (7) recording (2026-11-29, iPhone 8 on iOS 16.7,
TestFlight build 7) was made in the US with no VPN: NordVPN on the phone
blocked InMobi's servers, so the CMP never loaded and the app, correctly,
never asked to track (just-my-weather-d3u). The European paths were
checked on the simulator over a German VPN instead (AGREE; decline, then
Privacy choices > AGREE), each followed by the ATT request. Re-record
when the flow changes; a VPN for an EEA recording must not filter ad or
tracking domains.

---

## Per-release fields

| Field | Source |
|---|---|
| Version (`CFBundleShortVersionString`) | `VERSION`, mirrored into `MARKETING_VERSION` by `scripts/sync-version.sh`. |
| Build (`CFBundleVersion`) | `CURRENT_PROJECT_VERSION` in `iosApp/project.yml`; bumped and uploaded by `scripts/ios/release-testflight.sh --confirm-upload`. |
| What's New in This Version | `docs/RELEASES.md`, the version's store-facing block under "iOS". Paste it; do not keep a second copy here. |
| Screenshots | `store-assets/screenshots/ios/`; sizes and capture steps in its README. |
