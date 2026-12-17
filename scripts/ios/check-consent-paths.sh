#!/usr/bin/env bash
# Walk every answer a user (or App Review) can give on the consent notice,
# on a simulator, and check what follows each: Apple's tracking prompt (ATT)
# only after a yes, never after a no, and the ad SDK never started while
# Apple's question is still open.
#
# Why this exists: App Review rejected 0.5.0 (7) under 5.1.1(iv) because ATT
# followed an opt-out on the notice (just-my-weather-i6h8). Two things asked
# it: this app's own code, and Appodeal's bundled consent manager, which
# asks by itself when the SDK initializes. A flow that only looks at the
# screen can miss the second, so each path here is judged on the system
# log, which records every ATT request the app's process makes.
#
# Usage:  scripts/ios/check-consent-paths.sh <simulator-udid>
#
# Needs: the simulator BOOTED (boot it yourself: CLAUDE.md "iOS simulator
# hygiene"), a Debug build with ad ids in build/ios/DerivedData (CLAUDE.md
# "iOS app"), Maestro, and a network the consent platform places in a US
# state with a privacy law (it shows the "Do not sell my data" notice). On
# any other network the script stops and says so: the EEA form and the
# no-form regions are checked by hand (docs/APP_REVIEW.md, "Consent paths").
#
# Each path is a fresh install: the app is uninstalled and its privacy
# answers reset, so nothing carries from one to the next. Run it before
# every App Store submission (docs/APP_REVIEW.md), on the iPhone simulator
# and on the iPad one: App Review has used an iPad every time.
#
# On an iPad the app runs in a window (it is iPhone-only) and Maestro cannot
# read the notice's buttons or the app's own screens there, so the flows in
# .maestro/consent-paths/ipad tap by position on "JMW iPad (iOS 27)". Two
# things follow: the script checks on the log what the iPhone flows check on
# the screen (the notice closed, the three switches were set), and path 3,
# which goes through the app's Settings, is skipped: walk it by hand.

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

FAILED=0
PID=""

# A system alert outlives the app that raised it: left up, it would sit over
# the next install and read as that install's prompt.
clear_alerts() {
  printf 'appId: %s\n---\n- tapOn:\n    text: "Ask App Not to Track"\n    optional: true\n' "$APP_ID" > "$TMP/dismiss.yaml"
  maestro --device "$UDID" test "$TMP/dismiss.yaml" >/dev/null 2>&1 || true
}

fresh_install() {
  clear_alerts
  xcrun simctl terminate "$UDID" "$APP_ID" >/dev/null 2>&1 || true
  xcrun simctl uninstall "$UDID" "$APP_ID"
  xcrun simctl privacy "$UDID" reset all "$APP_ID"
  xcrun simctl install "$UDID" "$APP"
  launch
}

launch() {
  PID=$(xcrun simctl launch "$UDID" "$APP_ID" | awk '{print $2}')
}

flow() {
  maestro --device "$UDID" test "$FLOWS/$1.yaml" > "$TMP/$1.out" 2>&1 \
    || { echo "    FAIL  flow $1 (see $TMP/$1.out)"; FAILED=1; }
}

# The ads log and every ATT request of the current process, in order.
app_log() {
  xcrun simctl spawn "$UDID" log show --last 6m --info --style compact --predicate \
    "processID == $PID AND (subsystem == \"$APP_ID\" OR eventMessage CONTAINS \"requestTrackingAuthorizationWithCompletionHandler API call invoked\")" \
    2>/dev/null
}

# What the iPhone flows see on the screen and the iPad ones cannot.
expect_on_ipad() { [ "$IPAD" = 0 ] || expect "$@"; }

expect() { # <description> <grep pattern> <expected count>
  local n
  n=$(grep -c -E "$2" "$TMP/log" || true)
  if [ "$n" = "$3" ]; then echo "    ok    $1"; else echo "    FAIL  $1 (found $n, expected $3)"; FAILED=1; fi
}

# After a no: nothing asked Apple's question, and the ad SDK stayed down.
judge_no() {
  sleep 6 # Appodeal's own prompt came 4 s after it initialized
  app_log > "$TMP/log"
  expect "no ATT request from any SDK" "requestTrackingAuthorization" 0
  expect "ad SDK not started" "appodeal: initializing" 0
}

# After a yes: asked exactly once, and the ad SDK started only after the answer.
judge_yes() {
  sleep 6
  app_log > "$TMP/log"
  expect "ATT requested exactly once" "requestTrackingAuthorization" 1
  expect "ad SDK started" "appodeal: initializing" 1
  if [ "$(grep -n -E "att: answered|appodeal: initializing" "$TMP/log" | head -1 | grep -c "att: answered")" = 1 ]; then
    echo "    ok    ad SDK started after the answer, not before"
  else
    echo "    FAIL  ad SDK started before ATT was answered"; FAILED=1
  fi
}

TMP=$(mktemp -d)
echo "logs and flow output: $TMP"

echo "== which notice does this network get?"
fresh_install
flow to-notice
app_log > "$TMP/log"
if ! grep -q "usRegulation=true" "$TMP/log"; then
  echo "This network is not placed in a US state with a privacy law, so the"
  echo "\"Do not sell my data\" notice does not show. Check the paths by hand:"
  echo "docs/APP_REVIEW.md, \"Consent paths\"."
  grep "cmp loaded" "$TMP/log" | sed 's/^.*\] /  /'
  exit 3
fi

echo "== 1. opt out on the notice (App Review's path on 0.5.0 (7))"
fresh_install; flow us-opt-out; judge_no
expect "recorded as an opt-out" "us notice: reported=optedOut kept=optedOut" 1
expect_on_ipad "all three switches were set" "sale=1 sharing=1 targeted=1" 1
expect_on_ipad "the notice closed" "cmp form closed" 1
echo "== 2. the same install relaunched cold"
xcrun simctl terminate "$UDID" "$APP_ID"; sleep 2; launch
flow relaunched-still-no; judge_no
if [ "$IPAD" = 1 ]; then
  echo "== 3. then Privacy choices > ACCEPT ALL: SKIPPED on the iPad, walk it by hand"
else
  echo "== 3. then Privacy choices > ACCEPT ALL"
  flow change-to-accept; judge_yes
  expect "the yes replaced the opt-out" "us notice: reported=accepted kept=accepted" 1
fi

echo "== 4. CHANGE PREFERENCES > SAVE & CLOSE with nothing touched"
fresh_install; flow us-save-defaults; judge_no
expect "recorded as an opt-out" "us notice: reported=optedOut kept=optedOut" 1
expect_on_ipad "the notice closed" "cmp form closed" 1

echo "== 5. the notice swiped away"
fresh_install; flow us-swipe-away; judge_no
expect "recorded as unanswered" "us notice: reported=unanswered kept=unanswered" 1
expect_on_ipad "the notice closed" "User dismissed US regulation screen" 1
echo "== 6. the same install relaunched cold"
xcrun simctl terminate "$UDID" "$APP_ID"; sleep 2; launch
flow relaunched-still-no; judge_no

echo "== 7. ACCEPT ALL"
fresh_install; flow us-accept; judge_yes
expect "recorded as accepted" "us notice: reported=accepted kept=accepted" 1
expect_on_ipad "the notice closed" "cmp form closed" 1

clear_alerts
xcrun simctl terminate "$UDID" "$APP_ID" >/dev/null 2>&1 || true
if [ "$FAILED" = 0 ] && [ "$IPAD" = 1 ]; then
  echo "PASS on the iPad, path 3 not run: ATT follows only a yes, and the ad SDK never starts with the question open"
elif [ "$FAILED" = 0 ]; then
  echo "PASS: ATT follows only a yes, and the ad SDK never starts with the question open"
else
  echo "FAILED: do not submit this build (docs/APP_REVIEW.md)"
fi
exit "$FAILED"
