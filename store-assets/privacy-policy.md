# Privacy Policy — Just My Weather

_Last updated: 2027-01-01_

Just My Weather is a free Android weather app published by Raylytics, LLC. It shows the weather for a place you choose, lets you build your
own view of it, and sends you notifications for conditions you define. This
policy explains what data the app accesses and what happens to it.

Canonical URL: https://raylytics.io/justmyweather/privacy

## Summary

**Just My Weather does not sell your personal information, and the developer
collects none unless you choose to email a bug report or an idea.** It has no
accounts and no backend server of its own, and the developer runs no
analytics, telemetry, or automatic crash reporting (the ad library's own
measurement is described under "Ads and purchases").

The app is free and shows one banner ad at the bottom of the screen, served
by **Google AdMob**. Google receives standard advertising signals from your
device to serve that ad (see "Ads and purchases"). A one-time $0.99
purchase removes the ad. In the United Kingdom, the European Economic Area and
Switzerland the app asks first, using **Google's consent form**, and shows no
ad until you have chosen. In Connecticut it offers an opt-out instead. You can
change your choice any time in Settings → Ads → Privacy choices. Versions
0.5.1 and 0.5.2 show their ad through other companies; see "If you still have
version 0.5.1 or 0.5.2".

Everything you set up — which modules show, how they are arranged, your theme,
your saved places, your alert rules — stays on your phone (and in your own
Android backup, if you use it). If you turn on the Gadgetbridge hand-off, the
weather and forecast and that place's name can also reach your paired watch. The
only data the app itself sends off your device is the latitude and longitude
of the place you are viewing, or that your alerts watch, sent to public
weather services so the app can fetch the forecast; separately, the ad library
sends Google what it needs to show the banner (where one is shown);
each time the app opens it asks Google's consent platform whether your consent
is needed (see "Ads and purchases"), unless you have bought ad removal; and
Google Play Billing handles the ad-removal purchase and its restore check. A
bug report or idea you send from the app goes from your own email app, and you
see every line of it before you send it.

## What the app accesses

**Your device's approximate location (optional).** If you grant the coarse
location permission, the app reads your device's approximate position to show
the weather where you are. It never requests precise (GPS-level) location. You
can decline the permission and pick a place by name instead.

Alert checks run in the background on the schedule you set, and home screen
widgets, if you place any, refresh in the background about every 15 minutes.
Both use the place you chose or, if you follow the device, the last position
the app knew. On Android 9 and earlier those background runs may also read
your device's current approximate position to keep that up to date; on
Android 10 and later the system does not give this app location in the
background, so they use the last position from when the app was open.

**Places you choose.** You can search a list of about 60,000 towns and
cities worldwide that is bundled inside the app, or type coordinates. The
search runs entirely on your phone; nothing you type is sent anywhere.

**Your region.** To show the weather in your units and your date and time
format, the app works out which country you are in. It reads the country of
the mobile network your phone is connected to (which needs no permission), or
the country of your approximate location or of the place you are viewing,
matched against the bundled place list, or your phone's language settings; you
can also set your region yourself in App settings. Whether an ad may be shown
does not depend on any of this: the consent platform decides that (see "Ads
and purchases"). All of this happens on your phone, and the country is not
sent to the developer or to any weather or ad service.

## Where your data goes

To fetch the weather, the app sends the coordinates of the selected place to:

- **The US National Weather Service** (api.weather.gov), a US federal agency,
  for current conditions, the hourly and seven-day forecasts, and active
  weather alerts. As the NWS requires, each request identifies the app and
  includes the developer's contact email; it does not include anything that
  identifies you.
- **The Norwegian Meteorological Institute** (api.met.no, "MET Norway"), a
  Norwegian government agency, for any place outside the National Weather
  Service's coverage (the whole forecast for that place), and for days eight
  and nine of the daily forecast when you have set it to show more than
  seven days. Weather from MET Norway is marked as such in the app. As MET requires, each request identifies the app
  and includes the developer's contact email; it does not include anything
  that identifies you.

Those services' own privacy practices apply to the requests they receive. The
app sends them coordinates and nothing else: no account, no device identifier,
no advertising ID.

## Ads and purchases

Unless you have bought ad removal, the app shows **one banner ad** at the
bottom of the screen, served by **Google AdMob** (the Google Mobile Ads
SDK). Each time the app opens it asks **Google's consent platform** (the
User Messaging Platform, an IAB-registered consent management platform)
whether your consent is needed where you are; Google answers from the
request (your IP address, as for any connection), and stores your answer on
your device in the industry-standard IAB format. Where consent is needed —
the United Kingdom, the European Economic Area and Switzerland — the app
shows Google's consent form and starts the ad SDK only after you have
chosen. If you consent, ads may be personalized. If you do not, Google
serves a limited ad that uses no advertising ID and no profile of you. You
can change your choice any time in Settings → Ads → Privacy choices.

**Opting out in Connecticut.** The app shows no form first there. You can opt
out of the sale or sharing of your data and of targeted advertising any time
in Settings → Ads → Privacy choices, which opens Google's opt-out form.

**Personalized ads.** Where no consent form applies, ads may be
personalized unless you have opted out. Deleting your advertising ID, or turning off ad
personalization, in your device settings tells Google to serve
non-personalized ads; resetting the ID only replaces it with a new one. To
serve, measure and — where allowed — personalize that ad, the Google Mobile
Ads SDK built into the app may collect:

- your device's **advertising ID** (you can reset or delete it in your
  device's settings) and other device or account identifiers, such as the
  app set ID;
- your **IP address**, from which an approximate location can be inferred;
- **ad signals from Android** — on devices that support Android's Privacy
  Sandbox, unless you have turned it off in your device settings, interest
  topics the device has assigned and ad-attribution measurement;
- **interactions** — app launches, and whether an ad loaded, was shown, or
  was tapped;
- **diagnostic and performance information** about the app and the SDK,
  including crash logs, launch time and energy use.

That data goes to Google and the advertising partners it works with, not to
the developer. Its processing is governed by the [Google Privacy
Policy](https://policies.google.com/privacy) and [How Google uses
information from sites or apps that use its
services](https://policies.google.com/technologies/partner-sites); where the
consent form applies, its partner list names the other companies involved.
The app never gives the ad your saved places, your alert rules, or the weather you are looking at.

**If you still have version 0.5.1 or 0.5.2.** Those versions show the same one
banner ad through **Appodeal**, a service that asks several ad networks
(AppLovin, Unity Ads, Vungle, Mintegral, InMobi, DT Exchange, BidMachine and
myTarget) for an ad, and ask for consent through **InMobi's consent platform**.
InMobi's platform shows a consent form in the United Kingdom, the European
Economic Area and Switzerland, and an opt-out notice in US states with a
privacy law; Appodeal may then ask for consent again with a form of its own.
If you decline, those versions request no ad. Besides the data listed above,
their ad SDKs may read the approximate location you have allowed the app (never
a precise one), how the app was installed, and your phone's model, memory and
storage. That data goes to Appodeal and the ad network that serves the ad,
under the [Appodeal Privacy Policy](https://www.appodeal.com/privacy-policy)
and each network's own; the consent platform follows the [InMobi Privacy
Policy](https://www.inmobi.com/privacy-policy). Updating the app replaces all
of this with what is described above.

**Remove ads ($0.99, one-time).** The purchase is handled by **Google Play
Billing**; the developer never sees your payment details. The app keeps only a
note on your device that ads are removed, and checks Google Play to restore the
purchase on a new device signed in to the same Google account. Once ads are
removed, the app stops requesting ads.

The app's own requests — the weather services and Google Play — use HTTPS. The
ad and consent SDKs make their own connections; Google says its ad SDK
encrypts the data it sends.

## What stays on your phone

The app stores the following on your device, in its private app storage:

- your view configuration (modules, sizes, order, labels, density, theme);
- your saved places and the last location the app used;
- your alert rules, whether each has fired, and your quiet-hours setting;
- whether you have bought ad removal, and your choice in the consent form
  (stored on your device by Google's consent SDK, or InMobi's in versions
  0.5.1 and 0.5.2, in the IAB format ad companies read);
- your region and unit settings, and the country the app last worked out;
- a short-lived cache of the most recent weather so the app opens instantly;
- a small cache of up to 32 recently looked-up approximate areas (coordinates
  rounded to about 1 km) with the weather-station grid each one maps to, so
  that lookup is not repeated. The oldest lookups are replaced first, and the
  cache is deleted along with the rest of the app's data.

Clearing the app's data in Android settings, or uninstalling the app, deletes
all of it. If you use Android's device backup, Android may include all of the
app's stored data — your settings (including your region and your choice in
the consent form), saved places, last position, the country the app last
worked out, and the area cache — in your Google account backup, under your
control; the developer has no access to that backup.

## Notifications

When you have alert rules (or safety alerts) turned on, the app periodically
fetches the current conditions, forecast, and active NWS alerts for the place
your alerts watch, in the background on the schedule you chose, and evaluates
your rules on your phone. Notifications are generated and delivered locally.
No notification service outside your device is involved.

## Optional watch hand-off

If you turn on "Send to Gadgetbridge" in App settings, the app shares the current
weather and forecast, and the name of the place they are for, with the Gadgetbridge
app installed on the same phone, which can relay them to a paired watch. While the
option is on the app also does this in the background, as often as you choose
under "Update every" in App settings (every 15, 30 or 60 minutes), so
the watch stays current when the app is closed; each time it asks the weather
services for that place's weather, as it does when you open the app. This is a
local hand-off between two apps on your device; Gadgetbridge's own privacy
terms cover what it does from there. The option is off by default and does
nothing if Gadgetbridge is not installed.

## Bug reports and ideas you send

App settings has "Report a bug", and the foot of Customize offers to submit an
idea. Either one opens a form in the app. Nothing leaves your phone until you
tap "Email bug report" or "Email idea", and even then the app only hands a
drafted email to your own email app, addressed to evan@raylytics.io, for you to
review and send yourself. The app never sends it on its own.

- **A bug report** includes what you write, plus a diagnostics block shown on
  the form before you send: the app version, your Android version and phone
  model, a few app settings (whether location permission is granted, how many
  modules are shown, density, theme, whether the Gadgetbridge hand-off is on,
  and whether the weather loaded, with a fixed description of the error if it
  did not), the screen you sent it from, the time, and the most recent log
  lines written by the app's process (up to 50). It does not include your location, saved
  places, or alert rules.
- **An idea** includes what you write, the app version, your Android version
  and phone model, and which screen you sent it from.

Because it is an ordinary email, the developer also receives your email
address and whatever your email provider adds. The developer uses these emails
only to fix bugs, consider ideas, and reply to you; they are not shared with
anyone or used for marketing. To have an email you sent deleted, ask at the
same address.

## Permissions

- **Location (approximate)** — optional; to show the weather where you are.
- **Notifications** — to deliver the alerts you set up (Android 13 and later
  ask you first).
- **Internet and network state** — to fetch forecasts from the services above,
  and to load the banner ad where one is shown.
- **Advertising ID, ad topics and ad attribution** — added by the ad SDK, so
  Google can use the advertising ID and Android's Privacy Sandbox
  topics and attribution as described under "Ads and purchases".
- **Wi-Fi state, install referrer, Play licensing check, vibration, and an
  Amazon anti-fraud attestation** — in versions 0.5.1 and 0.5.2 only, added by
  their ad SDKs for serving and verifying ads; the app's own code uses none of
  them.
- **Google Play billing** — to offer and restore the one-time ad-removal
  purchase.
- **Run at startup, wake lock, and foreground service** — added by Android's
  WorkManager library so your alert rules keep being checked, your home
  screen widgets stay up to date, and the Gadgetbridge hand-off keeps running
  if you turned it on, after a reboot and on their schedules. The app never shows a foreground service
  notification of its own.

## What the app does NOT do

- No accounts or sign-in.
- No personalized ads without a choice: ads are personalized only where you
  consented, or where no consent is required and you have not opted out (see
  "Ads and purchases").
- No analytics, telemetry, or automatic crash reporting run by the developer.
  The ad SDK's own measurement and diagnostics are described under "Ads and
  purchases".
- No selling of personal information.
- No precise location. The positions the app keeps are the ones listed above;
  they leave your phone only as forecast coordinates sent to the weather
  services described here, or inside your own Android backup if you use it;
  never to the developer. (Google's ad and consent SDKs may infer an approximate
  location from your IP address, as any website can, and in versions 0.5.1 and
  0.5.2 the ad SDKs may read the approximate location you allowed the app; see
  "Ads and purchases".)

## Children

The app is intended for users 13 and older and is not directed at children.
It does not knowingly collect any data from children.

## Changes

If this policy changes, the updated version will be published at the same URL
with a new "Last updated" date.

## Contact

Just My Weather is published by Raylytics, LLC. Questions about this policy or
how the app handles data: [evan@raylytics.io](mailto:evan@raylytics.io). This is
the same address the app's support entry uses.
