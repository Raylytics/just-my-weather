# Regions

How Just My Weather adapts to where its user is, and the exact steps for
adding, opening, pausing and removing a region. If you are about to touch
the Play Console's country list, App Store Connect's availability list, or
`region/Regions.kt`, read this first. The region code is shared: both apps
run it from `shared/src/commonMain/kotlin/io/raylytics/justmyweather/region/`.
Where the iPhone differs, see "On iOS" below.

## What a region is

A **region is a Google Play country/region**. It's keyed by the same ISO 3166-1
alpha-2 code that the Play Console, the Play Developer API and Play's
[supported locations](https://support.google.com/googleplay/android-developer/answer/10532353)
page use: `GB`, not `UK`. Puerto Rico, Guam, the US Virgin Islands,
American Samoa and the Northern Mariana Islands are regions of their own on
Play (`PR`, `GU`, `VI`, `AS`, `MP`), and so here too.

Switching region switches, all at once:

| What | How | Where in code |
|---|---|---|
| Units: temperature, wind, pressure, precipitation, visibility | Per-country table (°F in the US and a handful of others; mph and miles in the US and UK; kPa in Canada; m/s in the Nordics; metric elsewhere) | `region/Regions.kt` `conventionsFor` |
| Date order (10/6 or 6/10) and clock (4:05 PM or 16:05) | Written into each prepared region's entry, so it reads the same on every phone; for any other country, the platform's CLDR locale data | `region/Regions.kt` `PREPARED`, `conventionsFor` |
| Where a first run opens with no location and no saved place | The region's default place | `region/Regions.kt` `PREPARED` |

What a region does **not** decide: where the weather comes from. That is per
**place**. NWS covers its own territory, and MET Norway covers everything
else (`data/WeatherRepository.kt`). Someone in Leeds who looks at Ohio gets
NWS's Ohio forecast, read in Celsius.

A region the user picks by hand changes units and dates only. **Whether an
ad may be shown is not a region matter at all.** The consent platform
decides that on every launch: it asks the user where the law requires it
(the EEA, the UK, Switzerland) and answers "not required" everywhere else.
See "Ads and consent" below.

The user can pin any unit by hand. A pinned unit overrides the region's,
and the unpinned ones keep following the region. The date order and the
clock always follow the region; choosing a region is how to change them.

## How the app decides which region it is in

`region/RegionResolver.kt`, in this order (Android; the iPhone's order is
under "On iOS"). The first clue that names a real
country wins:

1. **The user's choice**, if they made one in App settings → Region &
   units. This is the override.
2. **The phone's mobile network country** (`TelephonyManager.networkCountryIso`).
   This is where the phone physically is: a roaming phone reports the
   network it is visiting. It needs no permission. It's empty on Wi-Fi-only
   devices and in airplane mode.
3. **The phone's last location fix**, turned into a country by the nearest
   place in the bundled gazetteer (`data/places/PlaceCatalog.nearest`). No
   geocoder and no network is involved.
4. **The country of the place the app is showing.**
5. **The phone's language settings** (en-GB → GB).
6. **The United States**, the app's home.

The phone outranks the place on purpose. A region is about the *person*:
the units they think in, and the ads they may be shown.

Clues are gathered on every refresh of the glance and of each background
worker, and are remembered. That way a cold start, and a worker running with
no location, reads in the right units from the first frame. Gathering stops
at the first real country, so a phone on a mobile network never loads the
gazetteer just to learn where it is.

App settings → **Region & units** shows the region in force *and the clue
that decided it*. Look there first when someone reports the wrong units.

## The registry

`shared/src/commonMain/kotlin/io/raylytics/justmyweather/region/Regions.kt` holds
`PREPARED`, one entry per region we ship to or intend to:

```kotlin
Prepared(
    "GB",
    PlayStatus.PLANNED,
    DefaultPlace("London, United Kingdom", 51.51, -0.13, "Europe/London"),
    DateOrder.DAY_FIRST,
    clock24 = true,
),
```

The date order and clock are written down rather than derived. CLDR data
changes between Java and Android versions (Java 17 and 21 disagree for a
wave-2 country), and iOS ships its own CLDR through Foundation
(`region/CountryLocale.kt` is an `expect` with one `actual` per platform).
A region we ship to must read the same on every phone, Android or iPhone.

| `PlayStatus` | Means | Who sets it |
|---|---|---|
| `PLANNED` | On the plan; not yet through the gate below | An agent or developer, when it's added |
| `READY` | Every gate item passed; waiting on the console | An agent or developer, after the gate |
| `LIVE` | Selected in the Play Console's **production** track | Only after a human has made the console change |

`PlayStatus` tracks Google Play. App Store availability is not in the
registry; it must match the `LIVE` set by hand (see "On iOS").

Any country *not* in `PREPARED` still works: `Regions.of` derives its
conventions. It just isn't a region we ship to, and it has no first-run
place.

`scripts/check-regions.sh` compares the registry's `LIVE` set with Play's
production track (read-only, through the Play API) and fails when they
differ. Run it before and after every console change.

## The per-region gate

A region moves from `PLANNED` to `READY` only when every item holds:

1. **Forecast depth.** MET returns at least seven full days for three
   spread-out cities, folded by `MetNoClient.getDailyForecast`. Record
   the cities in the wave notes.
2. **Units.** `RegionsTest` pins the region's conventions, and they are
   right: units, date order, clock. Add the region to that test.
3. **Language.** The UI is in a language the region's Play listing is in.
   Today the UI is English only, so only English-reading regions pass.
4. **Place search.** The region's major cities resolve from the gazetteer
   with the right label and time zone. Add them to `BundledGazetteerTest`.
5. **Ads and billing.** The ad network serves there and the `remove_ads`
   product is purchasable (Play Billing's country list; on iOS, the App
   Store storefront exists and the in-app purchase is available there).
   Consent is handled by the consent platform (see "Ads and consent"), so
   nothing per region is needed in code.
6. **Privacy.** The privacy policy's claims hold there. If the country has
   a privacy law of its own beyond GDPR (India's DPDP, US state laws), it
   has been read.
7. **Honest degradation.** Outside NWS territory the glance says
   "Forecast for …" rather than "Observed", the Alerts screen explains
   that there are no official warnings, and nothing renders as an empty
   state that looks broken. This is all automatic; check it once on the
   emulator with a place in the region.

## Adding a region — step by step

1. **Add the entry** to `PREPARED` in `region/Regions.kt`, with
   `PlayStatus.PLANNED`, a default place (the largest or capital city, with
   its IANA zone), and the region's date order and clock. Take those from
   current CLDR (`Regions.conventionsFor` on Java 21 prints them), then
   check them against how the country actually writes dates.
2. **Check the conventions.** Add the region to `RegionsTest` with the
   units, date order and clock it should read in. If its units are wrong,
   fix the per-country unit tables in `Regions.kt` and say why in a
   comment.
3. **Check its privacy regime.** The consent platform covers GDPR countries
   and the US state laws it is configured for. A country with its own
   consent law may need a notice configured in the CMP's dashboard.
4. **Check place search.** Add two or three of its cities to
   `BundledGazetteerTest`. If they are missing, the gazetteer only carries
   places of 15,000+ people (GeoNames `cities15000`); see
   `scripts/build-gazetteer.sh`.
5. **Run the gate** above. `scripts/verify.sh` covers 2 and 4; 1, 5, 6
   and 7 are manual. Record them in `localization/wave-N.md`.
6. **Set it to `READY`** and commit, with a message that names the gate
   evidence.
7. **Ship a build that contains it.** Bump `versionName`
   (CLAUDE.md "Versioning") and cut to internal **only on Evan's explicit
   go-ahead for that upload**, then promote as usual.
8. **The console change (human only).** Play Console → the app →
   **Production** → **Countries / regions** → **Add countries/regions** →
   tick the region → **Save** → send the change for review in **Publishing
   overview**. Agents never do this; hand it off with `wyk handoff`, and
   include this checklist as the runbook.
9. **Mark it `LIVE`** in `Regions.kt` once the change has been published,
   and run `scripts/check-regions.sh` until it reports that the registry
   and Play agree. Commit.
10. **Update the listing if needed:** `store-assets/play-store-listing.md`
    (it names the data sources), and the release notes.
11. **iOS.** Add the storefront's row to `region/Storefronts.kt` (alpha-3
    → alpha-2), in a build that reaches the App Store before or with the
    change below. Do it with step 1: `StorefrontsTest` fails once the region
    is `LIVE` without a row. Then, as a human hand-off: App
    Store Connect → Just My Weather → Pricing and Availability →
    Availability → tick the country → Save. Update
    `store-assets/app-store-listing.md` if its copy names countries.

Order matters. Never mark a region `LIVE` before the console says so, and
never open a region on the console in a build whose registry doesn't have
it at least `READY`: the build would serve the wrong units.

## Pausing or removing a region

1. **Console first (human only):** Production → Countries / regions →
   untick the region → Save → publish. Existing installs keep working;
   new installs stop. Do the same in App Store Connect → Pricing and
   Availability, so the two stores keep offering the same countries.
2. Set the region back to `READY` (paused, still passes the gate) or
   `PLANNED` (it needs work), and say why in the commit message.
3. Run `scripts/check-regions.sh` and commit.

Removing a line from `PREPARED` entirely is rarely right: the country
still resolves through derived conventions either way, and the line is
where its history and default place live.

## Ads and consent

Ad traffic from the EEA, the UK and Switzerland needs the user's consent,
collected through an IAB TCF consent management platform (CMP), even for
non-personalized ads. The app keeps that behind one seam on each platform:
`ads/ConsentGateway` + `ads/AdsConsent` on Android, `AdsService.swift` on
iOS. The shared UI sees only `canShowAds` and `privacyOptionsRequired`.

**google-ads-exit (2026-11):** Google's UMP and the Google Mobile Ads SDK
were removed in Stage A. Stage B puts the **InMobi CMP** (IAB CMP 10,
`raylytics-763`) and **Appodeal mediation** (`raylytics-0cz`) behind the
seams on Android, in `ads/InMobiConsentGateway` and `ads/AppodealAds` (a
build without ids falls back to `NoConsentGateway`, which answers "no").
The iPhone app ran the same stack from 0.4.2 to 0.5.0 (10) and went back
to **Google Mobile Ads behind Google's UMP** on 2026-12-17
(`AdsService.swift`; docs/APP_STORE.md "Gotchas" has why). "The CMP" below
is InMobi's on Android and Google's on the iPhone. The rules the
integration keeps:

- Every launch, MainActivity (on iOS, `AdsService.swift`) asks the CMP
  whether consent is needed, after the store has answered whether the user
  owns Remove Ads — an owner never meets the consent flow. Where consent is
  needed, the CMP shows its form.
- The ad SDK starts, and the banner loads, only once the CMP allows ads.
  Before an answer there are no ads.
- Where a form applies, App settings shows **Privacy choices**, which
  reopens the CMP's form (the TCF form in the EEA, UK and Switzerland; on
  Android also the US opt-out notice in states with a privacy law, which
  the iPhone's AdMob account has no message for as of 2026-12-17). Remove Ads is offered
  until it is bought, also while no banner can show: App Review has to
  find the purchase whatever it chose in the form (docs/APP_STORE.md, the
  0.5.0 (6) rejection).
- Requests carry no personalization override: the SDK applies the user's
  choice, serving personalized ads only with consent or where none is
  required (decided 2026-10-13 with the iOS port, as open-frame).
- On iOS, Apple's App Tracking Transparency prompt follows only a yes on
  the consent form, or comes alone where no form applies
  (`AdsRules.mayAskToTrack`). It is never shown on top of the form, never
  before it, and never after a refusal; someone who refused still gets
  the banner, served without the advertising identifier. The app's own
  location prompt is asked first, before any of it.

## On iOS

The registry, the resolver, the conventions and the gate are the same code
on the iPhone. What differs is where the clues come from
(`region/IosRegionSignals.kt` in `shared/src/iosMain`), because an iPhone
app cannot read the mobile network's country.

**What a region is, on iOS.** The analogue of a Play country is the **App
Store storefront**: the country of the Apple Account's App Store
(`Storefront.current.countryCode`, read at launch by `StoreService.swift`).
Apple names storefronts in ISO alpha-3 (`GBR`); the registry keys by
alpha-2 (`GB`). `region/Storefronts.kt` maps between them, for the
storefronts the app is offered in only. An unknown storefront maps to null,
and the resolver moves to the next clue. **When a region opens on the App
Store, `Storefronts.kt` must gain its row**; `StorefrontsTest` checks that
every `LIVE` region has one.

**The order on iOS.** The same `RegionResolver`, in which the network clue is
always empty on an iPhone:

1. **The user's choice** (App settings → Region & units).
2. **The App Store storefront.**
3. **The phone's last location fix**, through the gazetteer, as on Android.
4. **The country of the place the app is showing.**
5. **The device's Region setting** (Settings → General → Language & Region →
   Region; `NSLocale.currentLocale.countryCode`). This is a choice the user
   made, unlike a language. The Region & units screen still labels this clue
   "from your phone's language settings" on both platforms.
6. **The device's time zone**, turned into a country through the
   gazetteer's IANA zones (`PlaceLookup.countryOfZone`).
7. **The United States.**

Android's signals return null for the storefront and time zone, so the
Android order and its stored clues are unchanged.

**Availability must match.** The App Store must offer the app in exactly the
`LIVE` regions: today the 15 in waves 0–2. That is a manual setting in App
Store Connect, with "make available in new countries automatically" off.
Set to those 15 on 2026-10-13 (just-my-weather-aoi): US, CA, AU, NZ, GB,
IE, IN, PH, NG, ZA, PK, KE, GH, SG, MY. Nothing compares the two
automatically yet: `scripts/check-regions.sh` reads only Play.

**Adding, opening or pausing a region** also touches App Store Connect's
availability list and `Storefronts.kt`; see step 11 of "Adding a region" and
step 1 of "Pausing or removing a region".

## Rollout waves

The order regions are prepared in, English-reading and high-population
first. The detail is in `localization/PLAN.md`.

| Wave | Regions |
|---|---|
| 0 | US (live) |
| 1 | CA, AU, NZ, GB, IE |
| 2 | IN, PH, NG, ZA, PK, KE, GH, SG, MY |
| 3+ | Europe by Play's own grouping, after UI translation |

## Files at a glance

- `region/Region.kt`: what a region is (`Region`, `PlayStatus`).
- `ads/AdsConsent.kt`, `ads/ConsentGateway.kt` (app): whether ads may run (the InMobi CMP through `InMobiConsentGateway`; `NoConsentGateway` in a build without ad ids). iOS: `iosApp/JustMyWeather/Platform/AdsService.swift` (Google's UMP, then ATT where a yes allows it, then Google Mobile Ads).
- `region/Regions.kt`: **the registry**, plus derived conventions for every country.
- `region/RegionResolver.kt`: the decision order, the user's settings, and the clues.
- `region/RegionRepository.kt`, `AndroidRegionSignals.kt` (app), `IosRegionSignals.kt` (iosMain): gathering and remembering clues.
- `region/Storefronts.kt`: App Store storefront (alpha-3) to region (alpha-2).
- `region/CountryLocale.kt`: country names and CLDR date/time patterns, one `actual` per platform.
- `view/Conventions.kt`: every unit conversion and date/time format, in one file.
- `ui/settings/RegionScreen.kt`: the Region & units screen.
- `scripts/android/play-countries.sh`: lists a track's countries from Play (read-only).
- `scripts/check-regions.sh`: registry vs. Play.
