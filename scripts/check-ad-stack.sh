#!/usr/bin/env bash
# Ad stack guardrail: both apps show ads through Google Mobile Ads behind
# Google's User Messaging Platform (UMP), and nothing else. Runs from the
# pre-commit hook set (.pre-commit-config.yaml) and from CI's test job;
# exits non-zero on any hit.
#
#   scripts/check-ad-stack.sh              # scan the tracked tree
#   scripts/check-ad-stack.sh --self-test  # prove the patterns on fixtures
#
# What it refuses is the stack Google's replaced (Appodeal mediation, its
# bundled consent manager, the InMobi CMP) and any mediation adapter. Not
# taste: Appodeal's SDK asks for consent by itself, with a second form that
# overwrites the first one's answer. On the iPhone that cost App Review
# rejections (docs/APP_REVIEW.md; Google since 2026-12-17), and on Android
# it was seen in the EEA on 2026-12-28 (just-my-weather-5j95).
#
# It scans every tracked file except docs, release logs, the tracker export,
# roborev's config, build output and itself. The patterns are artifact
# spellings, so prose may name the old stack. The self-test runs before
# every scan: a broken pattern fails loudly instead of passing everything.
set -euo pipefail

# One extended regex per line. Keep them anchored to the artifact spelling.
DENY=(
  # Appodeal: its Maven group and repository, Swift packages, imports, calls.
  'com\.appodeal\.'
  'artifactory\.appodeal\.com'
  'Appodeal-Swift-Package'
  'import Appodeal'
  'Appodeal\.(initialize|set[A-Z][A-Za-z]*|show|hide|requestConsentInfoUpdate|showConsentForm(IfNeeded)?|showPrivacyOptionsForm|revokeConsent|consentStatus)\b'
  'APD[A-Z][A-Za-z]*(Adapter|View)'
  'StackConsentManager'
  # The InMobi CMP.
  'com\.inmobi[.:]'
  'import InMobiCMP'
  'InMobiCMP\.xcframework'
  'ChoiceCmp\.'
  # Mediation: other networks through Google, or Google through another.
  'com\.google\.ads\.mediation'
  'applovin\.mediation:'
  'AppLovinMediation[A-Za-z]*Adapter'
  'BDMNotsyAdapter'
  'react-native-google-mobile-ads'
)
EXCLUDE='^(docs/|\.beads/|\.roborev/|\.roborev\.toml$|CHANGELOG\.md$|node_modules/|Pods/|build/|iosApp/build/|scripts/check-ad-stack\.sh$|localization/)'
pattern="$(IFS='|'; echo "${DENY[*]}")"

scan() { # scan <file>...  → prints hits, returns 1 if any, 2 on a grep error
  [ "$#" -gt 0 ] || return 0
  local rc=0
  grep -HnIE -- "$pattern" "$@" || rc=$?
  case "$rc" in
    0) return 1 ;;
    1) return 0 ;;
    *) echo "check-ad-stack: grep failed (exit $rc); a deny pattern is probably malformed" >&2; return 2 ;;
  esac
}

self_test() {
  local tmp ok=1 n=0 line
  tmp="$(mktemp -d)"
  # Each line in its own file, so one pattern cannot cover for another.
  while IFS= read -r line; do
    n=$((n + 1)); printf '%s\n' "$line" > "$tmp/allowed-$n"
    scan "$tmp/allowed-$n" >/dev/null || { echo "self-test FAILED: must pass: $line" >&2; ok=0; }
  done <<'ALLOWED'
implementation("com.google.android.gms:play-services-ads:25.5.0")
implementation("com.google.android.ump:user-messaging-platform:4.0.0")
import com.google.android.gms.ads.AdView
import GoogleMobileAds
import UserMessagingPlatform
    url: https://github.com/googleads/swift-package-manager-google-mobile-ads
appId=ca-app-pub-3940256099942544~3347511713
// Appodeal showed its own form; the InMobi CMP is gone too.
ALLOWED
  while IFS= read -r line; do
    n=$((n + 1)); printf '%s\n' "$line" > "$tmp/denied-$n"
    if scan "$tmp/denied-$n" >/dev/null; then echo "self-test FAILED: must be caught: $line" >&2; ok=0; fi
  done <<'DENIED'
implementation("com.appodeal.ads.sdk:core:4.4.0")
maven("https://artifactory.appodeal.com/appodeal") {
import com.appodeal.ads.Appodeal
import com.appodeal.consent.ConsentManager
    url: https://github.com/appodeal/Appodeal-Swift-Package
import Appodeal
Appodeal.setTesting(true)
let banner = APDBannerView()
  - StackConsentManager (4.1.0)
implementation("com.inmobi:inmobicmp:2.4.3")
import com.inmobi.cmp.ChoiceCmp
import InMobiCMP
ChoiceCmp.startChoice(app)
implementation("com.google.ads.mediation:applovin:13.6.4.0")
implementation("com.applovin.mediation:google-adapter:25.5.0.0")
pod "AppLovinMediationGoogleAdapter"
pod "BDMNotsyAdapter"
DENIED
  rm -rf "$tmp"
  [ "$ok" = 1 ]
}

if [ "${1:-}" = "--self-test" ]; then
  self_test && echo "self-test PASS"
  exit $?
fi

# Every real scan proves its own patterns first.
self_test || { echo "check-ad-stack: self-test failed; refusing to report a clean scan" >&2; exit 2; }

cd "$(git rev-parse --show-toplevel)"
files=()
while IFS= read -r f; do
  [[ "$f" =~ $EXCLUDE ]] && continue
  [ -f "$f" ] && files+=("$f")
done < <(git ls-files)

rc=0
scan "${files[@]}" || rc=$?
case "$rc" in
  0) echo "check-ad-stack: clean (${#files[@]} files)" ;;
  1) echo "check-ad-stack: the lines above bring back Appodeal, the InMobi CMP or a mediation adapter. Both apps use Google Mobile Ads behind Google's UMP only (the header says why)." >&2; exit 1 ;;
  *) exit "$rc" ;;
esac
