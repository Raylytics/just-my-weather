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
| Advertising | **Yes**. The app shows one banner, served by Google AdMob, to anyone who has not bought Remove Ads. Leaving it unset halted open-frame's 1.5.1 review (2026-10-10); Apple's scan finds the SDKs. |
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
• Ads come through Google AdMob, which measures its own ads. Your iPhone's advertising identifier is used only if you allow tracking, and where the law asks, only if you also consent.

If you have been looking for a customizable weather app that shows only what you ask for, this is it.

Weather from the US National Weather Service in the United States and from MET Norway elsewhere. Official weather warnings are available in the US only.
```

(2826 chars, measured with `wc -m`.)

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
| Privacy Policy URL | **TBD**: planned `https://raylytics.io/justmyweather/privacy-ios`, rendered from `store-assets/privacy-policy-ios.md` in the `raylytics-site` repo (just-my-weather-kvr). The app already links this exact URL from Settings → About (`PRIVACY_POLICY_URL_IOS`), so it must be live before review. |
| Support URL (required) | **TBD**. It must be a live page with a way to reach us. Candidate: a `https://raylytics.io/justmyweather/support` page giving `evan@raylytics.io`; whether such a page exists is unverified. |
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

**To enter with the AdMob build (0.5.0 (11) and later).** The build's
only third-party code is Google Mobile Ads 13.13.0 and Google's User
Messaging Platform 3.1.0. Their two `PrivacyInfo.xcprivacy` files, merged
the way Xcode's privacy report merges them, declare the seven types
below, one of them used for tracking, and no tracking domain (read
2026-12-17 from the simulator build; confirm against the privacy report
of the archive that is submitted). This is the table the first AdMob
archive gave on 2026-10-13. **Published 2026-12-19**, when build 11
was attached to the version; the labels of 2026-11-29 (further down)
described SDKs this build no longer contains.

| Data type | Purposes | Linked to user | Used for tracking | Declared by |
| --- | --- | --- | --- | --- |
| Location → Coarse Location | Third-Party Advertising, Developer's Advertising or Marketing, Analytics, App Functionality | Yes | No | Google Mobile Ads, UMP |
| Identifiers → Device ID | Third-Party Advertising, Developer's Advertising or Marketing, Analytics | Yes | Yes | Google Mobile Ads |
| Usage Data → Product Interaction | Third-Party Advertising, Developer's Advertising or Marketing, Analytics, App Functionality | Yes | No | Google Mobile Ads, UMP |
| Usage Data → Advertising Data | Third-Party Advertising, Developer's Advertising or Marketing, Analytics | Yes | No | Google Mobile Ads |
| Diagnostics → Crash Data | Analytics | No | No | Google Mobile Ads |
| Diagnostics → Performance Data | Third-Party Advertising, Developer's Advertising or Marketing, Analytics, App Functionality | No | No | Google Mobile Ads, UMP |
| Diagnostics → Other Diagnostic Data | Third-Party Advertising, Developer's Advertising or Marketing, Analytics | No | No | Google Mobile Ads |

**Published 2026-11-29 from build 7's archive, superseded by the table
above** (0.5.0, the Appodeal +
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
| Review screenshot | `store-assets/screenshots/ios/iap-review-remove-ads.png`: Settings > Ads with Privacy choices, Remove ads · $0.99 and Restore purchases (recaptured 2026-11-28 from the build 7 code on the iOS 27 simulator). App Store Connect still held the 2026-10-14 capture (git 9bde22f, no Restore row) on 2026-11-28: the 11-02 recapture was never uploaded, and the API refuses to delete the old one while the purchase is in the submission, so replace it in the web UI (In-App Purchases > Remove ads > Review Information). Still the old capture on 2026-12-19 (it shows 0.4.0 (2) and a restore link): the web UI disables the upload too while the purchase is an item of an open submission, so it can only be replaced between submissions. |
| Review notes | Where to find it: on the main screen tap Settings (in the row of buttons under the weather), then Ads > "Remove ads · $0.99". It is offered in every state until bought, whatever was chosen in the consent form, also when no banner is showing. "Restore purchases" is the row under it. After the purchase the Ads section reads "Ads removed" and the banner is gone. (entered 2026-11-28 after the 2.1(b) rejection) |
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
| Contact email | `evan@raylytics.io` |
| Contact phone | (provide at submission) |
| Sign-in required | **No**. The app has no accounts. |
| Demo video | None attached, and the notes do not offer one. See `docs/APP_STORE.md` "Demo video for review". |

### Notes for Reviewer (paste into the textarea)

The field takes 4000 characters. Count before pasting (the 2026-12-16
rewrite of item 5 ran to 4358 and had to be cut back):

    awk '/^### Notes for Reviewer/{f=1;next} f&&/^```/{c++; if(c==2) exit; next} f&&c==1' store-assets/app-store-listing.md | wc -m

```
Just My Weather shows only the weather data the user picks, in a grid they arrange, with alerts on conditions they define. Reviewer notes:

1. NO ACCOUNT. Every feature works without signing in. The app has no server of its own.

2. WEATHER DATA. Forecasts come from the US National Weather Service (api.weather.gov) for US places and from MET Norway (api.met.no) elsewhere, both public services. The app sends them only the coordinates of the place being viewed.

3. LOCATION. Location is optional, while using the app, approximate accuracy. If declined, the app shows its default place and the user can search for a place by name.

4. ALERTS. Alerts are rules such as "temperature below 35° overnight", checked with iOS background app refresh, so they can arrive late; the Alerts screen says so. Official NWS warnings (opt-in) post as time-sensitive notifications and exist only for US places during active warnings. A reviewer cannot trigger one on demand.

5. ADS, CONSENT AND TRACKING. One banner at the bottom of the main screen, served by Google AdMob. Consent is handled by Google's consent platform (the User Messaging Platform). The order on first launch is fixed: (a) the location request (item 3); (b) where the law asks for consent first (European Economic Area, United Kingdom, Switzerland), Google's consent form; (c) Apple's App Tracking Transparency (ATT) request, ONLY for a user who consented on that form, or where no form applies; (d) the banner loads after that. A user who does not consent on the form is NOT asked to track, on that launch or any later one. They still see the banner, served without the advertising identifier.

CHANGED SINCE THE LAST REVIEW. Build 7 was rejected under 5.1.1(iv) because the ATT request appeared after an opt-out on a "Do not sell my data" notice. That notice belonged to a different consent platform and ad SDK, which this build no longer contains. It now uses Google AdMob with Google's consent platform, and nothing in it shows the ATT request after a refusal.

THE REGIONAL VARIATIONS AND HOW TO SEE EACH.
- First: Settings > Privacy & Security > Tracking > "Allow Apps to Request to Track" must be on (with it off, iOS never shows the request). Then delete the app, reinstall it and open it.
- United States, and everywhere outside the regions in the next line: no consent form applies. After the location request comes the ATT request. Whichever answer is given, the banner follows (its space stays empty if no ad is available).
- European Economic Area, United Kingdom, Switzerland: a consent form appears after the location request. Consent: the ATT request follows when the form closes. Manage options > Confirm choices without the personalised-advertising switches on (a refusal): no ATT request.
- To change that choice at any time: the app's Settings > Ads > Privacy choices (item 6 says where that is) reopens the form. The row is shown only where the form applies. Consenting there, after an earlier refusal, brings the ATT request when the form closes.
The consent form loads from Google's servers: with no network, or behind a filter that blocks ad domains, the app neither shows ads nor asks to track.

6. IN-APP PURCHASE. "Remove ads" (remove_ads_just_my_weather), a $0.99 non-consumable. To find it: on the main screen tap Settings (in the row of buttons under the weather; also on the error screen if the weather cannot load), then Ads > "Remove ads · $0.99". It is offered until it is bought, whatever was chosen in the consent form, also when no banner is showing. "Restore purchases" is the row under it in every state, also after the purchase. After the purchase the section reads "Ads removed", the banner is gone, and the app stops showing the consent form and asking to track. A sandbox account that already owns Remove ads gets no consent form, no ATT request and no banner; use one without the purchase to see them.

Contact: evan@raylytics.io
```

The 0.4.0 submission's notes (read back from App Store Connect
2026-11-02) were this text with no video line and no "attached video"
sentence in note 4: nothing was attached, so nothing may claim to be.
Keep it that way unless a video is actually attached (a placeholder, or a
promise of one, is a 2.1(a) "Information Needed" rejection).

**Item 5 describes what the AdMob account serves, not only the build.**
Rewritten 2026-12-17 for the return to AdMob (0.5.0 (11)). Google's
messages are set in AdMob > Privacy & messaging, and the app shows what
is published there, so read item 5 against a fresh
`scripts/ios/check-consent-paths.sh` run before every submission
(`docs/APP_REVIEW.md` "Before every submission"). Since 2026-12-18 the
account has a European regulations message and nothing else: the IDFA
explainer message (the "Our app wants to stay free for you" screen) was
unpublished that day, and there is no US states message. If that
changes, change the text:

- IDFA explainer published again: don't, while item 5 says the ATT
  request follows only consent. With it published Google's SDK asks by
  its own rule, and showed the request after Manage options with only
  "Store and/or access information on a device" switched on
  (`docs/APP_REVIEW.md`, rule 3). If it must come back, the United States
  line gets "comes a short screen from Google (...), then the ATT
  request", and the European line has to say what a partial choice does.
- A US states message published: a "Privacy choices" row appears in US
  states too, with Google's opt-out form behind it; say so in the "To
  change that choice" line, and walk that path first (it has never been
  seen in this app).
- "Do not consent" enabled on the form's first screen: name it as the
  refusal instead of Manage options > Confirm choices.

**Item 5 carries no recording (Evan's decision, 2026-12-17).** After the
0.5.0 (6) rejection (2026-11-28) App Review asked for a screen recording
from a physical device showing a fresh install, the ATT request and the
flow after it, "in the Notes field", and may ask again. If it does,
record from the build under review, once consenting and once refusing.
Do not reuse the 0.5.0 (7) recording
(https://www.youtube.com/shorts/Aq053NhdyF8): it shows a consent platform
this build no longer has. The European paths need no VPN on the
simulator: a Debug build takes Google's debug geography
(`-JMWConsentGeography eea`, `GoogleConsentPlatform.debugSettings`).

---

## Per-release fields

| Field | Source |
|---|---|
| Version (`CFBundleShortVersionString`) | `VERSION`, mirrored into `MARKETING_VERSION` by `scripts/sync-version.sh`. |
| Build (`CFBundleVersion`) | `CURRENT_PROJECT_VERSION` in `iosApp/project.yml`; bumped and uploaded by `scripts/ios/release-testflight.sh --confirm-upload`. |
| What's New in This Version | `docs/RELEASES.md`, the version's store-facing block under "iOS". Paste it; do not keep a second copy here. |
| Screenshots | `store-assets/screenshots/ios/`; sizes and capture steps in its README. |
