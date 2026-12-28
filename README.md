# Just My Weather

[![CI](https://github.com/Raylytics/just-my-weather/actions/workflows/ci.yml/badge.svg)](https://github.com/Raylytics/just-my-weather/actions/workflows/ci.yml)
[![release](https://img.shields.io/github/v/release/Raylytics/just-my-weather)](https://github.com/Raylytics/just-my-weather/releases/latest)
[![License: Apache-2.0](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](LICENSE)

**[Get it on Google Play](https://play.google.com/store/apps/details?id=io.raylytics.justmyweather)** — live since 2026-10-05 (0.2.0). Free, with one banner ad; a one-time purchase removes it. US weather (NWS).

A weather app that shows you exactly what you care about, arranged exactly how
you want it, alerts you on exactly the conditions you choose, and nothing else.

Most weather apps decide for you — ten-day forecasts, radar, air quality, pollen,
UV, hourly scrubbers — then bury the one number you opened the app to check. Just
My Weather inverts that. The default is quiet and sparse. The power is letting you
build your own view and your own alerts, and editing everything else away.

It's the personal-alerting sibling to a hazard-alert weather app: same underlying
[National Weather Service](https://www.weather.gov/documentation/services-web-api)
data, different intent. One watches for danger; this one watches for whatever
*you* tell it to.

## A look

| The calm default | Build your own view | Your own alerts |
|:---:|:---:|:---:|
| <img src="docs/screenshots/glance.png" width="240" alt="The default glance: location, a big temperature, one line of conditions"> | <img src="docs/screenshots/customize.png" width="240" alt="Customize: density, which fields show and their order, and look"> | <img src="docs/screenshots/alerts.png" width="240" alt="Personal alerts: a rule, the builder, and quiet hours"> |
| One glance answers "what's it like now." | Pick the fields, order, density, and theme. | Rule-based, quiet by default, with quiet hours. |

## Status

Pre-1.0, but the core product is in place:

- ✅ Project scaffold (Kotlin · Jetpack Compose · Material 3 · single module)
- ✅ Weather data layer over the free NWS API (no API key), ported from a
  battle-tested reference — retries, unit conversion, fully unit-tested; the
  grid resolution is cached across launches. Past the seven days NWS
  forecasts, the Daily view can reach nine with days eight and nine from
  [MET Norway](https://api.met.no) (also free and keyless), marked as such
- ✅ The default minimalist home view: location · big temperature · one line of
  conditions, with an hourly forecast beneath it — two grids, and no more
- ✅ View customization — the glance is a modular grid: pick which data points
  show, set each module's width (width is prominence), reorder and relabel
  them, choose a density (spacious ↔ compact), and theme it
  (light/dark/system · accent · typeface). Long-press a module to arrange the
  grid in place, launcher-style. Sun times are a module too — full width draws
  a table of as many days as you choose (up to two weeks, scrolling past the
  tile's height), narrower condenses to today's pair
- ✅ Profiles — save more than one setup (modules, Glance options and look)
  under a name and switch between them, in Settings → Advanced
- ✅ Personal rule-based alerting — thresholds on current conditions *and* the
  forecast ("overnight low below 35°", "chance of rain above 50% within 12h"),
  quiet by default, fires once per onset, with a per-rule limit (once, up to
  99 times, or every time), optional quiet hours, and a configurable polling
  cadence
- ✅ Saved places — search bundled US towns and cities offline, or enter
  coordinates; a chosen place drives the glance and the alert poll alike
- ✅ Free with one banner ad at the foot of the glance (personalized only
  with consent, through Google's consent form);
  a one-time $0.99 purchase in App settings removes it
- ✅ Snooze an alert from its notification: for an hour, or until tomorrow
  morning
- ✅ A sound for each alert: the phone's own, silent, or a chime made for
  the app (quiet hours stay silent)

See the issue tracker (beads) for the live plan.

## Build & run

Requires **JDK 17+** and the **Android SDK**. Point Gradle at your SDK:

```bash
echo "sdk.dir=$HOME/Library/Android/sdk" > local.properties   # adjust path
./gradlew :app:assembleDebug          # build
./gradlew :app:testDebugUnitTest      # run unit tests
scripts/hooks/install.sh              # the project gate (test + ktlint)
pre-commit install --hook-type pre-commit --hook-type commit-msg   # the standard hooks
```

Tool versions are pinned in `.tool-versions` (JDK), the Gradle wrapper, and
`gradle/libs.versions.toml`; `.github/workflows/ci.yml` reads the same values.

Testing builds ship through Google Play's internal testing track (see
[`docs/PLAY_STORE.md`](docs/PLAY_STORE.md)); the GitHub releases were the
pre-Play sideloads. For development, install the debug APK on a specific
device or emulator (a bare `installDebug` fans out to every attached device):

```bash
adb devices                       # pick the serial
adb -s <serial> install -r app/build/outputs/apk/debug/app-debug.apk
```

## Contributing

This app is built to be forked. The code aims to be easy to read and easy to
change: adding a data point, an alert subject, or a theme should be obvious, not
surgery. See **[CONTRIBUTING.md](CONTRIBUTING.md)** for the build/test gate and
workflow, **[docs/architecture.md](docs/architecture.md)** for the map, and
**[docs/extending.md](docs/extending.md)** for step-by-step recipes for the
common extension points.

## Releasing

`scripts/release.sh X.Y.Z` on a clean, green `main` opens a pull request that
bumps `VERSION` (synced into Android's `versionName` and iOS's
`MARKETING_VERSION`), bumps `versionCode` and prepends the release to
[CHANGELOG.md](CHANGELOG.md) from the commits with git-cliff. Once it is merged
and `ci` is green on `main`, `scripts/release.sh --tag X.Y.Z` signs and pushes
the tag, and the `release` workflow creates the GitHub Release. Store uploads
run after the tag with
`scripts/android/release-internal.sh` and `scripts/ios/release-testflight.sh`
([docs/PLAY_STORE.md](docs/PLAY_STORE.md), [docs/APP_STORE.md](docs/APP_STORE.md));
the per-cut log stays in [docs/RELEASES.md](docs/RELEASES.md).

## Data & privacy

Weather comes from the public US National Weather Service API in its coverage
area and from MET Norway everywhere else — no key, no account. Location is
**coarse** and optional (the platform location provider, not Google Play
Services). You can also pick and save places by name: tap the place name on the
glance to search a list of about 60,000 towns and cities worldwide **bundled in
the app**, or enter coordinates for somewhere unlisted. The search does no
network call and needs no geocoding key — the list is the public-domain US
Census Gazetteer for the US and its territories plus GeoNames abroad (see
[NOTICE](NOTICE)), rebuildable with `scripts/build-gazetteer.sh`.
A chosen place is what the background alert poll watches too. Personal alerts
are evaluated and delivered on-device.

Full privacy policy: <https://raylytics.io/justmyweather/privacy> (source in
[`store-assets/privacy-policy.md`](store-assets/privacy-policy.md)).

### Why the "Observed" time doesn't move when you refresh

It is the time the weather **station** took the reading, not the time the app
fetched it. Refresh always re-fetches — nothing caches the observation — but
the reading itself only changes when the station publishes a new one.

Two things bound that, both measured against the live API on 2026-08-03:
stations report on their own cadence (Louisville's post every 5 minutes; many
are hourly), and NWS serves the endpoint with `max-age=183, s-maxage=300`, so
even a fresh observation can be ~5 minutes behind. At 12:52 PM local the newest
record available was 12:40 PM.

Showing the fetch time instead would let a three-hour-old reading claim to be
current the moment you tapped Refresh, which is exactly what this line exists
to prevent. The age sits beside it instead — "Observed 12:40 PM · 12 min ago" —
and that half does move, both as the reading ages on screen and when a refresh
brings back a newer one.

## License

Licensed under the [Apache License 2.0](LICENSE) — fork it, ship it, build on
it. See [NOTICE](NOTICE) for attribution.

Weather data: the [National Weather Service](https://www.weather.gov) (public
domain), and for days eight and nine of the daily forecast, the
[Norwegian Meteorological Institute](https://api.met.no) (MET Norway) under
[CC BY 4.0](https://creativecommons.org/licenses/by/4.0/), which permits
commercial use (the Play build carries ads; Open-Meteo, the previous source,
allows only non-commercial use on its free tier).
