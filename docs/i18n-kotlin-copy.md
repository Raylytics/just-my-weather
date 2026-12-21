# Catalog: user-facing copy still built in Kotlin

**Purpose.** `nyt.3` moved every string a *composable* draws into
`composeResources`. This document catalogues the user-facing English copy that
still lives as plain Kotlin `"…"` literals — in view-models, enums, and the
pure `view/` and `alerts/` helpers. These are read from **non-composable** code
(and some by the Android widget and by notifications), so a composable
`stringResource(…)` cannot reach them: a second language needs each of these
moved to a `getString` (suspend) call or a `StringResource`-typed label.

This is prep for localization. It is **not** needed before the iOS port, and
nothing here has been migrated yet — it is an inventory, kept so the migration
is one informed pass rather than a hunt. (Issue `nyt.12`.)

Scope: the literals are grouped by file. Each row is
`path:line` · enclosing symbol · the verbatim literal · who reads it. Line
numbers are 1-indexed against `main` at the time of writing (commit on
`docs/i18n-kotlin-copy-catalog`); treat the symbol name as the durable anchor if
lines drift. Package root `SH` = `shared/src/commonMain/kotlin/io/raylytics/justmyweather/`.

**Not catalogued** (deliberately not translatable): enum `key` persistence
tokens, JSON/codec tokens, ISO region codes, `testTag` strings, log/dev-only
strings, the `—` "no data" glyph, visual separators (`·`, `, `), and the
date/time **format patterns** in `Conventions.kt` (month/day names render in
English on purpose — see that file's docstring). Per-file "glyphs/patterns"
notes below give their lines so nothing is hidden.

**Every `view/` and `alerts/` file is accounted for.** The ones not listed
below carry no user-facing label text to translate: codecs
(`ThemeConfigCodec`, `ViewConfigCodec`, `AlertRulesCodec`, `AlertSettingsCodec`),
config/data models (`ViewConfig`, `ViewRender`, `ModuleSize`'s other members,
`WeatherContext`, `VsYesterday`, `VsTomorrow`), count-only
enums (`DailyDays`, `HourlyHours`, `SunDays`), pure logic (`GridPacking`,
`AlertCheck`, `AlertScheduling`, `AlertTransitions`, `BackgroundAlerts`,
`AlertNotifications`), and format-pattern-only files (`TimeFormat`, like
`Conventions`' patterns). `SafetyAlerts` names NWS hazard events
("Air Quality Alert", "Heat Advisory") only inside KDoc explaining the severity
filter — those strings come from the NWS API, not app copy, so there is nothing
to translate.

---

## Why some of these are harder than a `stringResource` swap

Two consumer groups cannot use `composeResources` the way a screen does:

- **The Android widget** (`app/…/widget/`, `app/…/ui/widget/`) renders in a
  Glance composition / worker, from plain Kotlin. It reads:
  `weatherErrorMessage(…)`, `ReadingHeading`, `ObservationAge.label`, all of
  `Conventions` (unit labels + formatting), and `WeatherField` labels/format.
- **Notifications** (alerts) set their body from `AlertEvaluator` reason
  strings (`AlertNotifier.kt:58` → `setContentText(decision.reason)`). The
  fired-branch reasons interpolate `WeatherField.defaultLabel`,
  `Comparison.word`, the `AlertSubject` suffix/unit labels, `Conventions` unit
  labels, and `AlertWindow.phrase` (catalogued in the `AlertWindow.kt` section
  below; its phrases reach the notification body). The notification's **title**
  and its **channel** names/descriptions are also user-facing English, in
  Android-only Kotlin — see the `AlertNotifier.kt` section below.

So the migration wants `getString` (suspend) or `StringResource`-typed labels
that both Compose and these non-composable callers can resolve, not a
`@Composable stringResource`.

---

## `SH/ui/home/HomeViewModel.kt` — `weatherErrorMessage(e)`
Top-level `fun`, shown on the error screen **and** on the widget (via
`WidgetRefreshWorker.kt:90 ::weatherErrorMessage`) and in bug-report diagnostics.

| line | literal |
|---|---|
| `:922` | `Couldn't reach the weather service. Check your connection.` |
| `:925` | `The National Weather Service doesn't forecast for this place. It covers the US.` |
| `:926` | `The weather service returned an error (HTTP ${e.status}). Try again shortly.` |
| `:927` | `Something went wrong fetching the weather.` |

## `SH/ui/home/ObservationAge.kt` — `object ObservationAge.label(…)`
Non-composable `object`; read by the widget (`ReadingLine.kt`), `HomeScreen`, `AppSettingsScreen`.

| line | literal |
|---|---|
| `:37` | `just now` |
| `:38` | `$minutes min ago` |
| `:39` | `${gap.inWholeHours} hr ago` |
| `:40` | `1 day ago` |
| `:41` | `${gap.inWholeDays} days ago` |

## `SH/view/Density.kt` — `enum Density(key, label)`
Customize-screen chip text (compose UI). `key` skipped.

| line | symbol | literal |
|---|---|---|
| `:19` | `SPACIOUS` | `Spacious` |
| `:20` | `COMFORTABLE` | `Comfortable` |
| `:21` | `COMPACT` | `Compact` |

## `SH/view/WeatherField.kt` — `enum WeatherField(key, defaultLabel)` + format
`defaultLabel` is the user-overridable module label, reused as the `AlertSubject.Field`
label (so it reaches **notifications**) and shown in detail sheets + **widget**. `key` skipped.

| line | symbol | literal |
|---|---|---|
| `:20` | `TEMPERATURE` | `Temperature` |
| `:27` | `FEELS_LIKE` | `Feels like` |
| `:28` | `CONDITIONS` | `Conditions` |
| `:29` | `WIND` | `Wind` |
| `:30` | `PRECIPITATION` | `Precip (last hr)` |
| `:31` | `PRESSURE` | `Pressure` |
| `:36` | `HUMIDITY` | `Humidity` |
| `:37` | `DEW_POINT` | `Dew point` |
| `:38` | `VISIBILITY` | `Visibility` |
| `:123` | `formatValue` (HUMIDITY) | `${value.roundToInt()}%` |
| `:138` | `format` (WIND) | `Calm` |
| `:142` | `format` (PRECIPITATION fallback) | `Not reported` |

## `SH/view/ForecastElement.kt` — `enum ForecastElement(key, label)`
Customize-screen chip text (compose UI). `key` skipped.

| line | symbol | literal |
|---|---|---|
| `:15` | `PRECIP_CHANCE` | `Chance of rain` |
| `:16` | `CONDITIONS` | `Conditions` |
| `:17` | `WIND` | `Wind` |
| `:18` | `HUMIDITY` | `Humidity` |
| `:19` | `DEW_POINT` | `Dew point` |

## `SH/view/ReadingHeading.kt` — `object ReadingHeading`
Glance, **widget** (`ReadingLine.kt`), detail sheet.

| line | symbol | literal |
|---|---|---|
| `:14` | `FORECAST_SOURCE` | `MET Norway` |
| `:18` | `NWS_SOURCE` | `NWS` |
| `:24` | `of` | `Forecast for $time` |
| `:25` | `of` | `Forecast` |
| `:26` | `of` | `Observed $time` |
| `:27` | `of` | `Observed` |

## `SH/view/ReadingLines.kt` — `fun render(…)`
| line | literal |
|---|---|
| `:38` | `Refreshed $refreshedTime` |

(`·` join at `:31`, `:38` — not translatable.)

## `SH/view/Conventions.kt` — unit enums + formatting
The one place canonical values become display text: "every screen, sheet,
widget and notification". `key` skipped; `label` is the unit abbreviation.

| line | symbol | literal |
|---|---|---|
| `:23` | `TemperatureUnit.FAHRENHEIT` | `°F` |
| `:24` | `TemperatureUnit.CELSIUS` | `°C` |
| `:33` | `WindUnit.MPH` | `mph` |
| `:34` | `WindUnit.KMH` | `km/h` |
| `:35` | `WindUnit.METRES_PER_SECOND` | `m/s` |
| `:36` | `WindUnit.KNOTS` | `kn` |
| `:45` | `PressureUnit.INCHES_OF_MERCURY` | `inHg` |
| `:46` | `PressureUnit.HECTOPASCALS` | `hPa` |
| `:47` | `PressureUnit.KILOPASCALS` | `kPa` |
| `:48` | `PressureUnit.MILLIMETRES_OF_MERCURY` | `mmHg` |
| `:57` | `PrecipitationUnit.INCHES` | `in` |
| `:58` | `PrecipitationUnit.MILLIMETRES` | `mm` |
| `:68` | `DistanceUnit.MILES` | `mi` |
| `:69` | `DistanceUnit.KILOMETRES` | `km` |
| `:135` | `windSpeed` | `${…} ${units.wind.label}` |
| `:143` | `wind` (calm) | `Calm` |
| `:144` | `wind` | `${windSpeed(mph)} $direction` |
| `:150` | `pressure` | `${fixed(…)} ${units.pressure.label}` |
| `:154` | `precipitation` | `${fixed(…)} ${units.precipitation.label}` |
| `:160` | `visibility` | `${fixed(…)} ${units.distance.label}` |

(`:129` `temperature` → `…°` and `:132` `—` are the degree glyph / no-data glyph.
Format **patterns** at `:166,169,172,175,178,182,187` are specifiers, not labels.)

## More `view/` enums & label helpers (Customize, pickers, App Settings, glance)
Each carries user-facing `label`/`defaultLabel` text; all compose UI unless
noted. `key` tokens skipped.

### `SH/view/ThemeConfig.kt` — `Mood` / `Accent` / `Type`
| line | symbol | literal |
|---|---|---|
| `:16`,`:17`,`:18` | `Mood` SYSTEM/LIGHT/DARK | `System` / `Light` / `Dark` |
| `:33`–`:38` | `Accent` AMBER…VIOLET | `Amber` / `Tangerine` / `Rose` / `Sky` / `Sage` / `Violet` |
| `:50`,`:51`,`:52` | `Type` SANS/SERIF/MONO | `Sans` / `Serif` / `Mono` |

### Other `view/` enums
| file:line | symbol | literal |
|---|---|---|
| `ReadingTime.kt:21–23` | OBSERVED/REFRESHED/BOTH | `Observed` / `Refreshed` / `Both` |
| `TimesIn.kt:20–21` | DEVICE/PLACE | `Phone location` / `Weather location` |
| `ForecastMode.kt:20–21` | HOURLY/DAILY | `Hourly` / `Daily` |
| `DailyStyle.kt:21–22` | COMBINED/HALF_DAY | `High & low` / `Day & night` |
| `ForecastTileLayout.kt:12–13` | SPREAD/STACKED | `Spread out` / `Stacked` |
| `AlertBannerPosition.kt:16–17` | TOP/BOTTOM | `Top` / `Bottom` |
| `ModuleKey.kt:52,72,92,111` | `defaultLabel` | `Sun` / `Forecast` / `Vs. yesterday` / `Vs. tomorrow` |
| `ModuleSize.kt:45` | `label` | `$columns wide, $rows tall` |
| `DayChange.kt:48,49` | `rows()` row names | `High` / `Low` |

(`ModuleKey` default labels are user-overridable and show on glance module
headers and in Customize. `DayChange.rows` feeds the Vs. yesterday/tomorrow
modules and their spoken/printed text.)

> **Also user-facing, outside `view/`+`alerts/`:** `RefreshInterval.label`
> (`SH/data/RefreshSettingsRepository.kt:54`) → `${minutes}m` / `${minutes / 60}h`,
> the "Update every" value in App Settings. This sweep covers `view/` and
> `alerts/` in full, plus the specific non-composable label sources elsewhere
> (`weatherErrorMessage`, `ObservationAge`, `AlertNotifier`, `RefreshInterval`);
> `data/` and the `ui/` composables are not otherwise exhaustively swept.

## `SH/alerts/AlertSubject.kt` — `sealed class AlertSubject`
`Field` subclass reuses `WeatherField` key/label (above). Unique here:

| line | symbol | literal | reaches |
|---|---|---|---|
| `:174` | `PrecipChance.label` | `Chance of rain` | UI + notification |
| `:133` | `Field.suffix` (temp) | `°` | UI + notification |
| `:134` | `Field.suffix` (HUMIDITY) | `%` | UI + notification |
| `:154` | `Field.unitLabel` (HUMIDITY) | `%` | UI (form) |
| `:181` | `PrecipChance.suffix` | `%` | UI + notification |
| `:185` | `PrecipChance.unitLabel` | `%` | UI (form) |

## `SH/alerts/AlertEvaluator.kt` — `object AlertEvaluator`
Builds `FireDecision.reason`. The **fired** branches are the delivered
notification body; the not-fired reasons are built but only shown on entering-fired.

| line | branch | literal |
|---|---|---|
| `:36` | no value (not fired) | `No ${rule.subject.label.lowercase()} reading` |
| `:42` | **fired** | `${rule.subject.label} is $actual, ${rule.comparison.word} your $limit` |
| `:44` | not fired | `${rule.subject.label} $actual is within range` |
| `:57` | no values (not fired) | `No $label forecast ${rule.window.phrase}` |
| `:73` | **fired** | `${rule.subject.label} ${rule.window.phrase} reaches $actual, ${rule.comparison.word} your $limit` |
| `:75` | not fired | `${rule.subject.label} ${rule.window.phrase} stays within range` |

## `SH/alerts/AlertRule.kt` — `enum Comparison(key, word)` + `limitSummary`
`word` reaches UI + notification (via `AlertEvaluator`). `key` skipped.

| line | symbol | literal |
|---|---|---|
| `:7` | `Comparison.ABOVE` | `above` |
| `:8` | `Comparison.BELOW` | `below` |
| `:64` | `limitSummary` (spent) | `Done · fired $times of $times` |
| `:66` | `limitSummary` (multi) | `${limit.label} · fired $firedCount so far` |

(`summary()` at `:51-52` only glues `subject.label`/`comparison.word`/
`window.phrase`/`limit.label`; `window.phrase` → `AlertWindow.kt` and
`limit.label` → `FireLimit.kt`, both catalogued below.)

## `SH/alerts/AlertWindow.kt` — `enum AlertWindow(key, label, phrase)`
`label` is the window chip in the alert builder (compose UI); `phrase` is
interpolated into the **notification body** via `AlertEvaluator` (`:57`,`:73`,`:75`).
`key` skipped.

| line | symbol | `label` | `phrase` (→ notification) |
|---|---|---|---|
| `:35` | `NOW` | `Right now` | (empty) |
| `:36` | `NEXT_6H` | `Next 6h` | `within 6 hours` |
| `:37` | `NEXT_12H` | `Next 12h` | `within 12 hours` |
| `:38` | `NEXT_24H` | `Next 24h` | `within 24 hours` |
| `:39` | `OVERNIGHT` | `Overnight` | `overnight` |

## `SH/alerts/FireLimit.kt` — `label`
Used by `AlertRule.limitSummary` (compose UI, rule row). The builder's "Notify"
chip does **not** use this — it shows the separate private `LimitChoice` enum
(`Every time` / `Once` / `Up to…`), catalogued in the `AlertsScreen.kt` section.

| line | literal |
|---|---|
| `:22` | `Every time` |
| `:23` | `Once` |
| `:24` | `Up to $times times` |

## `SH/alerts/AlertSettings.kt` — `pollLabel`
| line | literal | consumer |
|---|---|---|
| `:54` | `${minutes}m` / `${minutes / 60}h` | compose UI — the alert check-frequency chips (`AlertsScreen.kt:243`) |

(Same format as `RefreshInterval.label`, but a distinct enum in `alerts/`.)

`SH/alerts/AlertTransitions.kt`: **no** user-facing literals.

## `app/…/alerts/AlertNotifier.kt` — notification title & channels (Android-only)
Outside the `shared/commonMain` sweep, but it is user-facing English in Kotlin
that completes the notification copy above: the **title** suffix, and the
notification **channel** names/descriptions the user sees in system settings.
Being Android-only, these would move to **Android string resources** (`strings.xml`),
not `composeResources`. (iOS posts notifications through its own path — check
`iosApp/` for a twin when migrating; not swept here.)

| line | what | literal |
|---|---|---|
| `:31` | `CHANNEL_ID` channel name | `Personal alerts` |
| `:32` | `CHANNEL_ID` description | `Conditions you asked to be told about` |
| `:38` | `SAFETY_CHANNEL_ID` channel name | `Safety alerts` |
| `:41` | `QUIET_CHANNEL_ID` channel name | `Personal alerts (quiet)` |
| `:43` | `QUIET_CHANNEL_ID` description | `Alerts delivered silently during your quiet hours` |
| `:57` | `notify` title | `${rule.subject.label} alert` (the ` alert` suffix) |

## `SH/ui/alerts/AlertsScreen.kt` — mostly migrated; the stragglers
Almost all strings use `Res.string`. Remaining Kotlin literals:

| line | symbol | literal |
|---|---|---|
| `:538` | `enum LimitChoice.EVERY_TIME` | `Every time` |
| `:539` | `enum LimitChoice.ONCE` | `Once` |
| `:540` | `enum LimitChoice.UP_TO` | `Up to…` |
| `:657` | `AddRuleForm` placeholder | `times` |

(`LimitChoice` at `:537-541` is the "alert-rules limit enum carrying a label"
the issue flagged. `:657` `times` is the only other stray placeholder.)

## `SH/region/RegionResolver.kt` — `enum RegionSource(description)`
Shown in App Settings so the user sees *why* the app placed them. Compose UI.

| line | symbol | literal |
|---|---|---|
| `:16` | `MANUAL` | `chosen by you` |
| `:17` | `PHONE_NETWORK` | `from your phone's mobile network` |
| `:18` | `STOREFRONT` | `from your App Store country` |
| `:19` | `PHONE_LOCATION` | `from your phone's location` |
| `:20` | `PLACE` | `from the place the app is showing` |
| `:21` | `DEVICE_SETTINGS` | `from your phone's language settings` |
| `:22` | `TIME_ZONE` | `from your phone's time zone` |
| `:23` | `DEFAULT` | `the app's default` |

> **Per-platform wording to fix on migration** (from the issue): on iOS the
> `DEVICE_SETTINGS` clue is the **Region** setting, not "language settings".
> Word `DEVICE_SETTINGS` (and check `STOREFRONT`, which is iOS-only) per
> platform when this lands.

## `SH/view/Details.kt` — `object Details` (detail sheets; compose UI only)
The densest surface: detail-sheet row labels and long-form body prose. Labels
are short; the body paragraphs are catalogued by line range + lead-in (read the
source for the full text — it is the truth).

**Short labels / subtitles:** `Not available yet` (`:86`,`:130`),
`the day before` (`:89`), `High today…`/`High yesterday…`/`High change`/
`Low today…`/`Low yesterday…`/`Low change` (`:94–104`), `The day after` (`:132`),
the Vs.-tomorrow row labels (`:137–148`), the `source()` suffixes
` · measured` / ` · measured so far` / ` · forecast` (`:162–164`),
`Refreshed` (`:184`), `Nearest station` (`:193`), `Its last report` /
`none received` (`:194`), `Reading time` (`:199`,`:213`,`:235`), `Forecast for`
(`:202`,`:217`), `Source` + `National Weather Service forecast` /
`MET Norway forecast` / `National Weather Service` (`:204`,`:219`,`:246`),
`Observed` (`:239`), `Station` (`:241`), `From the forecast` (`:245`),
` · forecast` lent suffix (`:290`), `Computed for this place` (`:300`),
sun row labels `Sunrise · $date` / `Sunset · $date` / `Daylight · $date`
(`:305–307`), hour-detail labels `Temperature`/`Chance of precipitation`/`Wind`/
`Humidity`/`Dew point`/`Conditions` (`:320–325`), `Forecast · day` /
`Forecast · night` (`:334`), period labels `High`/`Low`/`Chance of precipitation`/
`Wind`/`Conditions` (`:337–340`), daylight `${h} h ${m} min` (`:350`),
percent `${…}%` (`:355`).

**Body prose (translate as whole paragraphs):**

| lines | lead-in |
|---|---|
| `:107–113` | "Today is the National Weather Service forecast for this place, widened by what the nearest station has measured so far today…" |
| `:151–154` | "Tomorrow is the forecast for this place: the National Weather Service's in the US, MET Norway's elsewhere…" |
| `:186–187` | "Refreshed is when the app last fetched the weather, at your "Update every" interval…" (note curly quotes `" "` and `→`) |
| `:206–208` | "The weather stations near this place have no recent report, so the reading is the National Weather Service forecast for the hour…" |
| `:222–223` | "No weather station reports here, so the reading is MET Norway's forecast for the hour…" |
| `:229` | "Observed is when the weather station nearest this place took the reading." |
| `:231–232` | "The station nearest this place has no recent report, so the reading is from the next nearest one that is reporting…" |
| `:248–252` | "Stations report on their own schedule, often hourly, so this time can stay put across several refreshes…" |

(`:258` `stationLabel` `$name ($id)` is parens glue. Glyph/separator lines in
`Details.kt`: `—` at `98,104,142,148,183,202,217,286,305,306,325,340,346,347,349,355`;
`·` at `183,273`; `, ` at `245`.)
