#!/usr/bin/env bash
# Build a Release archive at $BUILD_DIR/JustMyWeather.xcarchive
# (build/ios/JustMyWeather.xcarchive).
#
# Cleans the archive dir first to avoid stale leftovers (Xcode will
# happily re-use a partial archive and produce confusing IPAs).
#
# Pre-flight: regenerate the Xcode project from iosApp/project.yml (it is
# not committed), then check the signing team is set — run
# scripts/ios/setup-team.sh first if you haven't.
#
# The shared Kotlin framework is not built here: the target's pre-build
# script phase runs `./gradlew :shared:embedAndSignAppleFrameworkForXcode`,
# so a Release archive compiles the Release framework itself. That makes the
# first archive slow (Kotlin/Native release linking), not stuck.
#
#   scripts/ios/archive.sh                    # the build number in project.yml
#   scripts/ios/archive.sh --build-number N   # N instead, project.yml untouched
#
# --build-number is the release rehearsal's: it archives with the number the
# cut will bump to, passed to xcodebuild as a setting, so App Store Connect
# validates what the cut will upload and the tree stays clean. Either way the
# archive's own version and build number are read back and printed.

set -euo pipefail
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=common.sh
. "$SCRIPT_DIR/common.sh"

build_number=""
while [ $# -gt 0 ]; do
  case "$1" in
    # An empty number is refused, not ignored: the caller asked for another
    # number than project.yml's, and would get an archive with project.yml's.
    --build-number)
      shift
      [ -n "${1:-}" ] || die "--build-number needs a number"
      build_number="$1"; shift ;;
    --build-number=*)
      build_number="${1#--build-number=}"
      [ -n "$build_number" ] || die "--build-number needs a number"
      shift ;;
    *) die "unknown arg: $1 (usage: archive.sh [--build-number N])" ;;
  esac
done
BUILD_NUMBER_ARGS=()
if [ -n "$build_number" ]; then
  [[ "$build_number" =~ ^[0-9]+$ ]] || die "--build-number '$build_number' is not a plain integer"
  BUILD_NUMBER_ARGS=("CURRENT_PROJECT_VERSION=$build_number")
fi

cd "$PROJECT_ROOT"

ARCHIVE_PATH="$BUILD_DIR/JustMyWeather.xcarchive"

xcodegen_generate

# Sanity: the team must reach the JustMyWeather target. open-frame grepped the
# pbxproj for it; here the pbxproj is generated, so check the inputs that feed
# it (Team.xcconfig, the includes, and nothing in project.yml shadowing them).
require_team_configured

# And the ad and consent ids: a Release archive is a store build.
require_ads_configured

# Clean the archive dir.
echo "==> Cleaning $ARCHIVE_PATH" >&2
rm -rf "$ARCHIVE_PATH"
mkdir -p "$BUILD_DIR"

# Archive. -allowProvisioningUpdates lets Xcode auto-fetch / generate
# the right provisioning profile for the bundle ID + team — without
# it, a fresh App ID like io.raylytics.justmyweather fails with "No
# profiles for 'X' were found" because the local Xcode hasn't seen
# this bundle ID before. Equivalent to ticking "Automatically manage
# signing" in the Xcode UI. (The archive is development-signed; the
# App Store signature is applied at export, with MANUAL signing — see
# export-ipa.sh for why the two steps differ.)
#
# The -authenticationKey* flags pass the App Store Connect API key
# creds so xcodebuild can call ASC's API directly to register the
# new bundle ID's Distribution certificate and provisioning profile,
# instead of failing because the local keychain doesn't have one
# yet. Same key info is used downstream by altool for upload — see
# upload-testflight.sh.
#
# team.properties is optional here: the team itself comes from
# Team.xcconfig, and the ASC key only smooths provisioning.
if [ -f "$TEAM_PROPERTIES" ] || [ -n "${IOS_TEAM_ID:-}" ]; then
  load_team_properties
fi

if [ -n "$build_number" ]; then
  echo "==> Archiving (Release configuration) as build $build_number, overriding project.yml" >&2
else
  echo "==> Archiving (Release configuration)" >&2
fi
asc_auth_args

# -project, never -workspace: there is no workspace (no CocoaPods; the Swift
# packages resolve through the project itself).
xcodebuild archive \
  -project "$XCODEPROJ" \
  -scheme "$SCHEME" \
  -configuration Release \
  -archivePath "$ARCHIVE_PATH" \
  -destination "generic/platform=iOS" \
  -allowProvisioningUpdates \
  ${ASC_AUTH_ARGS[@]+"${ASC_AUTH_ARGS[@]}"} \
  ${BUILD_NUMBER_ARGS[@]+"${BUILD_NUMBER_ARGS[@]}"} \
  | grep -E "^(===|Archive Succeeded|error:|\*\* )" || true

# The grep above hides xcodebuild's exit status (and `|| true` keeps a
# no-match grep from killing the script), so the archive directory is the
# verdict.
if [ ! -d "$ARCHIVE_PATH" ]; then
  die "archive failed — $ARCHIVE_PATH was not created. \
Run xcodebuild archive without the grep filter to see full output."
fi

# Embedded frameworks with Info.plist values App Store Connect rejects are
# repaired and re-signed in the archive (Appodeal's needed it; with none
# embedded this does nothing).
bash "$SCRIPT_DIR/fix-framework-plists.sh" "$ARCHIVE_PATH/Products/Applications/$SCHEME.app"

# What the archive says it is, read from the app and not from the inputs: the
# number App Store Connect will see. With --build-number a mismatch means the
# override did not reach the app, and the rehearsal would be validating the
# wrong thing.
APP_PLIST="$ARCHIVE_PATH/Products/Applications/$SCHEME.app/Info.plist"
archived_version=$(/usr/libexec/PlistBuddy -c "Print :CFBundleShortVersionString" "$APP_PLIST" 2>/dev/null || true)
archived_build=$(/usr/libexec/PlistBuddy -c "Print :CFBundleVersion" "$APP_PLIST" 2>/dev/null || true)
[ -n "$archived_build" ] || die "could not read CFBundleVersion from $APP_PLIST"
if [ -n "$build_number" ] && [ "$archived_build" != "$build_number" ]; then
  die "archive carries build $archived_build, not the $build_number asked for with --build-number"
fi
echo "==> Archive ready: $ARCHIVE_PATH ($archived_version, build $archived_build)" >&2
