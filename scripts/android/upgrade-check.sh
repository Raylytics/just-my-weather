#!/usr/bin/env bash
# The upgrade check (CLAUDE.md "User settings must survive every update",
# rule 6): does someone with the old version's settings still have them
# once the build in this checkout is installed over it?
#
#   scripts/android/upgrade-check.sh <old-ref> <emulator-serial>
#   scripts/android/upgrade-check.sh v0.5.2 emulator-5554
#
# <old-ref> is the tag (or commit) of the version in production now.
#
#   1. builds <old-ref>'s debug APK in a throwaway worktree
#   2. uninstalls the app from the emulator and installs that build
#   3. drives it with .maestro/upgrade/write-settings.yaml, which leaves a
#      look, a module on the glance, an alert rule, a quiet window, a pinned
#      unit and a region chosen by hand
#   4. keeps a copy of every settings file the old build wrote
#   5. builds this checkout's debug APK and installs it OVER the old one
#      (adb install -r, as an update from the store does)
#   6. runs .maestro/upgrade/settings-survived.yaml, which has no
#      clearState and expects to find each of those settings on screen
#   7. copies the settings files again and compares them key by key: every
#      value the old build stored must be there, byte for byte, apart from
#      the few the app rewrites by itself on any launch (VOLATILE below)
#
# Exit 0 only when 6 and 7 both pass. The copies and the report stay in
# build/upgrade-check/ for the release entry in docs/RELEASES.md.
#
# Debug builds on both sides. A release build's files cannot be read back
# (run-as needs a debuggable app), and the old one is built without the ad
# ids, which a worktree does not have: it shows no consent notice, the new
# build shows its first one, and no setting lives there. The code that
# reads and writes settings is the same in debug and release.
#
# Emulators only: step 2 uninstalls the app, and that takes its data. Like
# scripts/e2e.sh, this boots nothing and kills nothing: bring your emulator
# up first (CLAUDE.md "Devices": the three calls) and shut it down after.
set -euo pipefail
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=common.sh
. "$SCRIPT_DIR/common.sh"

APP_ID="io.raylytics.justmyweather"

# Keys the app writes again by itself, whatever the user does: caches, the
# last place shown, what has already been notified, when the watch was last
# sent to, and the version whose What's new was seen (an update is exactly
# when that one moves). A change in any other key fails the check, so a key
# added to the app later is covered until someone decides it belongs here.
VOLATILE="last_snapshot point_cache region_clues day_ranges widget_data
last_location_lat last_location_lon last_location_label
alert_firing_ids safety_notified_ids gadgetbridge_last_sent whats_new_seen"

[ $# -eq 2 ] || die "usage: $(basename "$0") <old-ref> <emulator-serial>   e.g. v0.5.2 emulator-5554"
OLD_REF="$1"
SERIAL="$2"

case "$SERIAL" in
  emulator-*) ;;
  *) die "'$SERIAL' is not an emulator serial. This uninstalls the app and its data; it never runs on a phone." ;;
esac
command -v maestro >/dev/null 2>&1 || die "maestro not found: curl -Ls https://get.maestro.mobile.dev | bash"
command -v python3 >/dev/null 2>&1 || die "python3 not found (it compares the settings files)"

cd "$PROJECT_ROOT"
SDK="$(sed -n 's/^sdk.dir=//p' local.properties 2>/dev/null || true)"
SDK="${SDK:-${ANDROID_HOME:-}}"
ADB="$SDK/platform-tools/adb"
[ -x "$ADB" ] || die "no adb at '$ADB': set sdk.dir in local.properties or ANDROID_HOME"
[ "$("$ADB" -s "$SERIAL" get-state 2>/dev/null || true)" = "device" ] || die "$SERIAL is not up. Boot your emulator first."

OLD_SHA="$(git rev-parse --verify --quiet "$OLD_REF^{commit}")" || die "'$OLD_REF' is not a commit here (git fetch --tags?)"
OUT="$PROJECT_ROOT/build/upgrade-check"
OLD_APK="$OUT/old-$OLD_SHA.apk"
NEW_APK="$PROJECT_ROOT/app/build/outputs/apk/debug/app-debug.apk"
mkdir -p "$OUT"
rm -rf "$OUT/before" "$OUT/after"

# ── 1. The old build. Kept by commit, so a second run does not rebuild it.
if [ ! -f "$OLD_APK" ]; then
  echo "==> building $OLD_REF ($OLD_SHA) in a throwaway worktree" >&2
  WORKTREE="$(mktemp -d)/old"
  cleanup() { git worktree remove --force "$WORKTREE" >/dev/null 2>&1 || true; }
  trap cleanup EXIT
  git worktree add --detach "$WORKTREE" "$OLD_SHA" >/dev/null
  (cd "$WORKTREE" && ANDROID_HOME="$SDK" ./gradlew --quiet :app:assembleDebug)
  cp "$WORKTREE/app/build/outputs/apk/debug/app-debug.apk" "$OLD_APK"
  cleanup
  trap - EXIT
fi

# Every settings file the app has now, into $1. They are DataStore files,
# replaced whole on each write, so a copy is never half of one.
pull() {
  mkdir -p "$1"
  # The app is stopped first so nothing is still on its way to the disk.
  sleep 3
  "$ADB" -s "$SERIAL" shell am force-stop "$APP_ID"
  local name
  for name in $("$ADB" -s "$SERIAL" shell run-as "$APP_ID" ls files/datastore | tr -d '\r'); do
    case "$name" in
      *.preferences_pb) "$ADB" -s "$SERIAL" exec-out run-as "$APP_ID" cat "files/datastore/$name" >"$1/$name" ;;
    esac
  done
  [ -s "$1/settings.preferences_pb" ] || die "no settings file came back from $SERIAL into $1"
}

# ── 2 to 4. From nothing: the old build, its settings, a copy of them.
echo "==> installing $OLD_REF on $SERIAL (uninstalling what is there)" >&2
"$ADB" -s "$SERIAL" uninstall "$APP_ID" >/dev/null 2>&1 || true
"$ADB" -s "$SERIAL" install "$OLD_APK" >/dev/null
maestro --device "$SERIAL" test .maestro/upgrade/write-settings.yaml
pull "$OUT/before"

# ── 5 and 6. The update, and what a user would see after it.
echo "==> building this checkout ($(git rev-parse --short HEAD)) and installing it over $OLD_REF" >&2
./gradlew --quiet :app:assembleDebug
"$ADB" -s "$SERIAL" install -r "$NEW_APK" >/dev/null
SEEN=0
maestro --device "$SERIAL" test .maestro/upgrade/settings-survived.yaml || SEEN=$?
pull "$OUT/after"

# ── 7. Key by key. A preferences file is one protobuf message: a list of
# (key, value) entries, each read here as raw bytes, so "the same" means
# the same bytes and needs no knowledge of what a value holds.
STORED=0
python3 - "$OUT/before" "$OUT/after" "$VOLATILE" <<'PY' | tee "$OUT/report.txt" || STORED=$?
import os, sys

def varint(buf, i):
    n = shift = 0
    while True:
        b = buf[i]; i += 1
        n |= (b & 0x7F) << shift
        if not b & 0x80:
            return n, i
        shift += 7

def fields(buf):
    """(field number, bytes) for each length-delimited field of a message."""
    i = 0
    while i < len(buf):
        tag, i = varint(buf, i)
        if tag & 7 != 2:
            raise SystemExit(f"not a preferences file (wire type {tag & 7})")
        size, i = varint(buf, i)
        yield tag >> 3, buf[i:i + size]
        i += size

def entries(path):
    out = {}
    with open(path, "rb") as f:
        for _, entry in fields(f.read()):
            parts = dict(fields(entry))
            out[parts[1].decode()] = parts.get(2, b"")
    return out

before_dir, after_dir, volatile = sys.argv[1], sys.argv[2], set(sys.argv[3].split())
failed = False
for name in sorted(os.listdir(before_dir)):
    before = entries(os.path.join(before_dir, name))
    after_path = os.path.join(after_dir, name)
    after = entries(after_path) if os.path.exists(after_path) else None
    print(name)
    if after is None:
        print("  FAIL  the whole file is gone after the update")
        failed = True
        continue
    for key in sorted(before):
        if key in volatile:
            print(f"  skip  {key} (the app rewrites it by itself)")
        elif key not in after:
            print(f"  FAIL  {key} is gone after the update")
            failed = True
        elif after[key] != before[key]:
            print(f"  FAIL  {key} was rewritten by the update")
            failed = True
        else:
            print(f"  same  {key} ({len(before[key])} bytes)")
    for key in sorted(set(after) - set(before)):
        print(f"  new   {key}")
sys.exit(1 if failed else 0)
PY

echo >&2
[ "$SEEN" = 0 ] || echo "FAIL: settings-survived.yaml did not find every setting on screen (maestro exited $SEEN)" >&2
[ "$STORED" = 0 ] || echo "FAIL: a stored setting changed or went missing (see above; $OUT/report.txt)" >&2
[ "$SEEN" = 0 ] && [ "$STORED" = 0 ] || exit 1
echo "PASS: $OLD_REF's settings are on screen and byte-identical on disk after the update to $(git rev-parse --short HEAD)" >&2
