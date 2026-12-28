#!/usr/bin/env bash
# Walk every answer a user (or App Review) can give on the way to an ad, on
# a simulator, and check what follows each: Apple's tracking prompt (ATT)
# exactly once where it is owed, never after a refusal, never twice, and
# never before the consent form.
#
# Why this exists: App Review rejected 0.4.2 (4) for a tracking prompt that
# came before the consent form and 0.5.0 (7) for one that followed an
# opt-out (docs/APP_REVIEW.md). The second had two askers: this app's own
# code, and the ad SDK of the time. A flow that only looks at the screen
# can miss an SDK asking by itself, so each path here is judged on the
# system log, which records every ATT request the app's process makes,
# whoever made it. Today the askers are this app (AdsService.askToTrack)
# and Google's consent SDK, where the AdMob account has an IDFA explainer
# message published; the count must come to the same either way.
#
# Usage:  scripts/ios/check-consent-paths.sh <simulator-udid>
#
# Needs: the simulator BOOTED (boot it yourself: CLAUDE.md "iOS simulator
# hygiene"), a Debug build in build/ios/DerivedData made with the real
# AdMob app id in iosApp/Config/AdMob.xcconfig (the consent forms belong to
# the app id), and Maestro. Any network will do: each path picks its region
# with Google's debug geography (`-JMWConsentGeography`, a Debug build only,
# GoogleConsentPlatform.debugSettings), so no VPN is needed. Steps 10 and
# 11 use that switch's `unreachable` (every request of the launch fails
# without being sent) and `unreachable-us` (only the first does) to walk a
# launch with Google out of reach, and its recovery. Step 12 changes the
# geography between two launches of one install: a refusal given on the EEA
# form, then a launch where no form applies. The first step prints what
# this network gets with no geography set, for the record.
#
# Each path is a fresh install: the app is uninstalled and its privacy
# answers reset, so nothing carries from one to the next. Run it before
# every App Store submission (docs/APP_REVIEW.md), on the iPhone simulator
# and on the iPad one: App Review has used an iPad every time.
#
# On an iPad the app runs in a window (it is iPhone-only) and Maestro cannot
# read Google's forms or the app's own screens there, so the flows in
# .maestro/consent-paths/ipad tap by position on "JMW iPad (iOS 27)", and
# the script checks on the log what the iPhone flows check on the screen.
# Steps 6b, 7 and 9 go through the app's Settings, whose button moves when the
# banner arrives, so there the script first waits for the banner
# (wait_for_banner).

set -uo pipefail

UDID="${1:-}"
[ -n "$UDID" ] || { echo "usage: $0 <simulator-udid>" >&2; exit 2; }

ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
APP_ID="io.raylytics.justmyweather"
APP="$ROOT/build/ios/DerivedData/Build/Products/Debug-iphonesimulator/JustMyWeather.app"
FLOWS="$ROOT/.maestro/consent-paths"
IPAD=0
if xcrun simctl list devices | grep "$UDID" | grep -q "iPad"; then
  xcrun simctl list devices | grep "$UDID" | grep -q "JMW iPad (iOS 27)" \
    || { echo "error: the iPad flows tap by position and fit only \"JMW iPad (iOS 27)\"" >&2; exit 2; }
  IPAD=1
  FLOWS="$FLOWS/ipad"
fi

xcrun simctl list devices | grep "$UDID" | grep -q "(Booted)" \
  || { echo "error: simulator $UDID is not booted" >&2; exit 2; }
[ -d "$APP" ] || { echo "error: no Debug build at $APP" >&2; exit 2; }
command -v maestro >/dev/null 2>&1 || { echo "error: maestro not found" >&2; exit 2; }
if /usr/libexec/PlistBuddy -c "Print :GADApplicationIdentifier" "$APP/Info.plist" | grep -q "3940256099942544"; then
  echo "error: this build carries Google's SAMPLE app id, so it would show the sample app's" >&2
  echo "       consent messages, not this app's. Add iosApp/Config/AdMob.xcconfig and rebuild." >&2
  exit 2
fi

FAILED=0
PID=""
SINCE=""

# A system alert outlives the app that raised it: left up, it would sit over
# the next install and read as that install's prompt.
clear_alerts() {
  printf 'appId: %s\n---\n- tapOn:\n    text: "Ask App Not to Track"\n    optional: true\n' "$APP_ID" > "$TMP/dismiss.yaml"
  maestro --device "$UDID" test "$TMP/dismiss.yaml" >/dev/null 2>&1 || true
}

# fresh_install [eea|us|other]: a new install, launched in that debug
# geography (none: wherever this network really is).
fresh_install() {
  clear_alerts
  xcrun simctl terminate "$UDID" "$APP_ID" >/dev/null 2>&1 || true
  xcrun simctl uninstall "$UDID" "$APP_ID"
  xcrun simctl privacy "$UDID" reset all "$APP_ID"
  xcrun simctl install "$UDID" "$APP"
  launch "${1:-}"
}

# Launched with simctl, never Maestro's launchApp: that grants every
# permission, tracking included, which would answer Apple's question.
launch() {
  SINCE=$(date "+%Y-%m-%d %H:%M:%S")
  if [ -n "${1:-}" ]; then
    PID=$(xcrun simctl launch "$UDID" "$APP_ID" -JMWConsentGeography "$1" | awk '{print $2}')
  else
    PID=$(xcrun simctl launch "$UDID" "$APP_ID" | awk '{print $2}')
  fi
}

# The app leaves the front and comes back, as when someone goes to turn
# the network on: Settings is opened over it, then the app is opened again.
# `simctl launch` on a running app only brings it forward; the process, and
# so PID and SINCE, stay.
return_to_front() {
  xcrun simctl launch "$UDID" com.apple.Preferences >/dev/null 2>&1 || true
  sleep 3
  xcrun simctl launch "$UDID" "$APP_ID" >/dev/null
  xcrun simctl terminate "$UDID" com.apple.Preferences >/dev/null 2>&1 || true
}

relaunch() {
  xcrun simctl terminate "$UDID" "$APP_ID"
  sleep 2
  launch "${1:-}"
}

flow() { # <flow> [KEY=value ...]
  local name=$1 args=()
  shift
  for kv in "$@"; do args+=(-e "$kv"); done
  maestro --device "$UDID" test ${args[@]+"${args[@]}"} "$FLOWS/$name.yaml" > "$TMP/$name.out" 2>&1 \
    || { echo "    FAIL  flow $name (see $TMP/$name.out)"; FAILED=1; }
}

# The ads log and every ATT request of the current process, in order.
app_log() {
  sleep 6 # an SDK that asks by itself has done so within a few seconds
  xcrun simctl spawn "$UDID" log show --start "$SINCE" --info --style compact --predicate \
    "processID == $PID AND ((subsystem == \"$APP_ID\" AND category == \"ads\") OR eventMessage CONTAINS \"requestTrackingAuthorizationWithCompletionHandler API call invoked\")" \
    2> /dev/null > "$TMP/log"
}

expect_some() { # <description> <grep pattern>: at least one
  local n
  n=$(grep -c -E "$2" "$TMP/log" || true)
  if [ "$n" -gt 0 ]; then echo "    ok    $1"; else echo "    FAIL  $1 (found none)"; FAILED=1; fi
}

expect() { # <description> <grep pattern> <expected count>
  local n
  n=$(grep -c -E "$2" "$TMP/log" || true)
  if [ "$n" = "$3" ]; then echo "    ok    $1"; else echo "    FAIL  $1 (found $n, expected $3)"; FAILED=1; fi
}

# The line number of the first match, or empty.
line_of() { grep -n -E "$1" "$TMP/log" | head -1 | cut -d: -f1; }

# A refusal, or a launch where nothing is owed: nothing asked Apple's
# question. Ads still run, without the advertising id.
judge_not_asked() {
  app_log
  expect "no ATT request from anything" "requestTrackingAuthorization" 0
  expect "this app did not ask" "att: asking" 0
  expect "the ad SDK started (ads without tracking)" "admob: starting" 1
}

# A first launch where the question is owed: asked exactly once, and the
# ad SDK started only after the answer. Who asks depends on the AdMob
# account: Google's SDK, when an IDFA explainer message is published (the
# answer then shows as "ads: trackingAnswered=true"), or else this app
# ("att: answered", with a status other than 0: 0 is iOS coming back with
# the question still open). Either is right; two requests, or none, is not.
judge_asked_once() {
  local asked started
  app_log
  expect "ATT requested exactly once" "requestTrackingAuthorization" 1
  expect "the ad SDK started" "admob: starting" 1
  asked=$(line_of "requestTrackingAuthorization")
  started=$(line_of "admob: starting")
  if [ -n "$asked" ] && [ -n "$started" ] && [ "$asked" -lt "$started" ] \
    && sed -n "${asked},${started}p" "$TMP/log" | grep -q -E "ads: trackingAnswered=true|att: answered, status=[1-3]"; then
    echo "    ok    the ad SDK started after the answer, not before"
  else
    echo "    FAIL  the ad SDK started before ATT was answered"; FAILED=1
  fi
}

# iPad only, before a flow that taps the Settings button by position: the
# button's row sits higher once the banner is showing, and the flows carry
# that position. A banner that never loads fails here, by name, and not as
# a missed tap three steps later.
wait_for_banner() {
  [ "$IPAD" = 1 ] || return 0
  local n
  for _ in 1 2 3 4 5 6 7 8 9 10; do
    n=$(xcrun simctl spawn "$UDID" log show --start "$SINCE" --info --style compact --predicate \
      "processID == $PID AND subsystem == \"$APP_ID\" AND category == \"ads\"" 2> /dev/null \
      | grep -c "banner: loaded" || true)
    [ "$n" -gt 0 ] && return 0
    sleep 3
  done
  echo "    FAIL  no banner loaded in this launch; the iPad's Settings tap needs it in place"
  FAILED=1
}

# On a refusal the consent form must leave nothing consented.
expect_refused() { expect "the form stored a refusal" "form step done.* purposes=0+ " 1; }

TMP=$(mktemp -d)
echo "logs and flow output: $TMP"

echo "== 0. what this network gets, with no debug geography (for the record)"
fresh_install
flow to-consent
app_log
grep "consent: updated" "$TMP/log" | sed 's/^.*consent: updated\. /    /' || echo "    (no answer from Google within the wait)"
echo "    status 1 = a form or explainer is due, 2 = nothing due; gdprApplies 1 = the EEA form"

echo "== 1. no consent form (US state): the tracking prompt, declined"
fresh_install us; flow no-form-region "ANSWER=Ask App Not to Track"; judge_asked_once
echo "== 2. the same install relaunched cold"
relaunch us; flow relaunched-quiet; judge_not_asked
expect "nothing was due again" "consent: updated\. status=2 " 1

echo "== 3. no consent form (US state): the tracking prompt, allowed"
fresh_install us; flow no-form-region "ANSWER=Allow"; judge_asked_once

echo "== 4. no consent form (rest of the world): the tracking prompt, declined"
fresh_install other; flow no-form-region "ANSWER=Ask App Not to Track"; judge_asked_once

echo "== 5. EEA form refused (the kind of path App Review took on 0.5.0 (7))"
fresh_install eea; flow eea-refuse; judge_not_asked; expect_refused
echo "== 6. the same install relaunched cold"
relaunch eea; flow relaunched-quiet; judge_not_asked
expect "no form was due again" "consent: updated\. status=3 " 1
echo "== 6b. then Privacy choices, refused again: still no prompt, with the question never answered"
wait_for_banner
# On the iPad this form has other buttons than step 9's (refuse-again.yaml).
if [ "$IPAD" = 1 ]; then flow refuse-again; else flow change-to-refuse; fi
judge_not_asked
expect "the form stored the refusal" "privacy options: closed.* purposes=0+ " 1
echo "== 7. relaunched, then Privacy choices > Consent: now the prompt is owed"
# A new launch, so the form is opened for the first time in it again: the
# iPad flow taps by position, and a reopened form can have other buttons.
relaunch eea; flow relaunched-quiet
wait_for_banner
flow change-to-consent "ANSWER=Allow"
app_log
expect "the form stored the consent" "privacy options: closed.* purposes=1+ " 1
expect "ATT requested exactly once" "requestTrackingAuthorization" 1
expect "asked by this app, after the form closed" "att: asking" 1
expect "and answered" "att: answered" 1

echo "== 8. EEA form accepted, tracking declined"
fresh_install eea; flow eea-consent "ANSWER=Ask App Not to Track"; judge_asked_once
expect "the form stored the consent" "form step done.* purposes=1+ " 1
echo "== 9. then Privacy choices, refused: nothing asks again"
wait_for_banner
flow change-to-refuse
app_log
expect "still exactly one ATT request" "requestTrackingAuthorization" 1
expect "the form stored the refusal" "privacy options: closed.* purposes=0+ " 1

# A request that failed is sent again each time the app becomes active,
# and that is not only a return from another app: a system alert closing
# (the location prompt) does it too. So how many requests fail in step 10
# depends on timing, and only "at least one" is checked.
echo "== 10. Google out of reach for the whole launch: nothing asked, no ads"
fresh_install unreachable; flow unreachable-launch; return_to_front
app_log
expect_some "the request failed" "consent: request failed"
expect_some "and was tried again when the app came back to the front" "consent: no answer yet on this launch; asking again"
expect "no ATT request from anything" "requestTrackingAuthorization" 0
expect "this app did not ask" "att: asking" 0
expect "the ad SDK did not start" "admob: starting" 0
echo "== 11. out of reach at launch, reached on a return: the prompt once, then ads"
fresh_install unreachable-us; flow to-consent; return_to_front
flow answer-tracking "ANSWER=Ask App Not to Track"; judge_asked_once
expect "the first request failed" "consent: request failed" 1
expect "Google was asked again, once" "consent: no answer yet on this launch; asking again" 1

# The refusal must outlive the region it was given in. The second check is
# the premise the rule stands on (AdsRules.mayAskToTrack): Google says no
# form applies here and still holds the refusal. If Google ever clears it
# on such a launch, this step fails by name and the rule needs a marker of
# its own.
echo "== 12. EEA form refused, then the same install where no form applies"
fresh_install eea; flow eea-refuse; app_log; expect_refused
relaunch us; flow relaunched-quiet; judge_not_asked
expect "no form applied on this launch" "consent: updated\. status=[23] .*gdprApplies=0 " 1
expect "and the refusal was still stored" "consent: updated\. .*purposes=0+ " 1

clear_alerts
xcrun simctl terminate "$UDID" "$APP_ID" >/dev/null 2>&1 || true
if [ "$FAILED" = 0 ]; then
  echo "PASS: ATT is asked once where it is owed, never after a refusal, and the ad SDK starts after the answer"
else
  echo "FAILED: do not submit this build (docs/APP_REVIEW.md)"
fi
exit "$FAILED"
