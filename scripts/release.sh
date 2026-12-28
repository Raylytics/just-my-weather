#!/usr/bin/env bash
# Raylytics VC Standard, scripts/release.sh (STANDARD.md §7), in two steps
# because main takes changes only through a pull request.
#
#   scripts/release.sh X.Y.Z        (from the repo root, on main)
#     Refuses unless main is clean, level with origin and green in ci. Cuts
#     chore/release-vX.Y.Z with the version bump and the new CHANGELOG.md
#     section, pushes that branch and opens its pull request. A failure
#     before the commit puts the checkout back as it was.
#
#   scripts/release.sh --tag X.Y.Z  (after that pull request is merged)
#     Finds the release commit on main and refuses unless ci is green on it
#     and CHANGELOG.md names every change that is in it.
#     Signs the tag and pushes the tag only; release.yml then creates the
#     GitHub Release. Run it again if the push failed.
#
# Stacks: python (pyproject.toml), extension (manifest.json), react-native
# (package.json + android/ + ios/), js (package.json), android
# (app/build.gradle(.kts)), go (tag only; goreleaser builds).
set -euo pipefail

die() { echo "release.sh: $*" >&2; exit 1; }

MODE="pr"
if [ "${1:-}" = --tag ]; then MODE="tag"; shift; fi
[ $# -eq 1 ] || { echo "usage: $0 [--tag] X.Y.Z" >&2; exit 2; }
VERSION="$1"
[[ "$VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-rc\.[0-9]+)?$ ]] || { echo "not a SemVer version: $VERSION" >&2; exit 2; }
TAG="v$VERSION"
BRANCH="chore/release-$TAG"
SUBJECT="chore(release): $TAG"

# ---- 1. preconditions -------------------------------------------------------
# Every tool and every refusal comes before the first change.
command -v gh >/dev/null || die "gh is not on PATH"
command -v git-cliff >/dev/null || die "git-cliff is not on PATH"
[ "$(git rev-parse --abbrev-ref HEAD)" = main ] || die "not on main"
[ -z "$(git status --porcelain)" ] || die "working tree not clean"
git fetch -q origin main
[ "$(git rev-parse HEAD)" = "$(git rev-parse origin/main)" ] || die "main is not in sync with origin/main"

on_origin() { # <full ref>; a failed lookup is not a "no"
  local out
  out="$(git ls-remote origin "$1")" || die "could not ask origin about $1"
  [ -n "$out" ]
}
require_green() { # <commit>: a ci run on main for exactly this commit passed
  [ -f .github/workflows/ci.yml ] || return 0
  local ok
  ok="$(gh run list --branch main --workflow ci.yml --commit "$1" --json conclusion \
    --jq 'any(.[]; .conclusion == "success")')" || die "could not read ci runs from GitHub"
  [ "$ok" = true ] || die "no green ci run on main for $(git rev-parse --short "$1"): wait for it, or rerun it if a later merge cancelled it"
}

if on_origin "refs/tags/$TAG"; then die "tag $TAG is already on origin"; fi

# ---- --tag: the merged release commit gets its tag ----------------------------
if [ "$MODE" = tag ]; then
  # The squash merge's subject is the pull request's title plus " (#N)". The
  # commit is looked up, not assumed to be HEAD: main may have moved on.
  commits="$(git log --first-parent --format='%H %s' HEAD \
    | awk -v s="$SUBJECT" '{ h = $1; sub(/^[^ ]+ /, ""); sub(/ \(#[0-9]+\)$/, ""); if ($0 == s) print h }')"
  [ -n "$commits" ] || die "no '$SUBJECT' commit on main: is the release pull request merged?"
  [ "$(printf '%s\n' "$commits" | wc -l)" -eq 1 ] || die "more than one '$SUBJECT' commit on main; tag by hand"
  require_green "$commits"
  # The changelog was written when the release branch was cut. A change merged
  # while its pull request was open is in the release but not in that section,
  # and the next release would not list it either: it starts at this tag.
  # Main's file is read, not the release commit's, so adding the line there
  # is the way out.
  previous="$(git describe --tags --abbrev=0 --match 'v[0-9]*' --exclude '*-*' "$commits^" 2>/dev/null || true)"
  entries="$(git cliff --tag "$TAG" -- "${previous:+$previous..}$commits^")" || die "git-cliff could not list the changes in $TAG"
  missing=""
  for id in $(printf '%s\n' "$entries" | grep -oE '/commit/[0-9a-f]{40}' | cut -d/ -f3 | sort -u); do
    grep -q "$id" CHANGELOG.md || missing="$missing"$'\n'"  $(git log -1 --format='%h %s' "$id")"
  done
  [ -z "$missing" ] || die "$TAG contains changes that CHANGELOG.md does not name; add them to its $TAG section through a pull request, then run this again:$missing"
  if git rev-parse -q --verify "refs/tags/$TAG" >/dev/null; then
    [ "$(git rev-parse "$TAG^{commit}")" = "$commits" ] || die "a local tag $TAG points at another commit"
    echo "$TAG exists here on the release commit; pushing it"
  else
    git tag -s -a "$TAG" -m "$TAG" "$commits"
  fi
  git push origin "refs/tags/$TAG"
  echo "== pushed $TAG ($(git rev-parse --short "$commits")); release.yml creates the GitHub Release"
  exit 0
fi

if [ -x scripts/sync-version.sh ] && [[ "$VERSION" == *-* ]]; then
  die "scripts/sync-version.sh takes X.Y.Z only, not $VERSION"
fi
if git rev-parse -q --verify "refs/tags/$TAG" >/dev/null; then die "tag $TAG already exists here"; fi
if git rev-parse -q --verify "refs/heads/$BRANCH" >/dev/null; then die "branch $BRANCH already exists here"; fi
if on_origin "refs/heads/$BRANCH"; then die "branch $BRANCH is already on origin"; fi
if [ -f CHANGELOG.md ] && grep -q "^## \[$VERSION\]" CHANGELOG.md; then die "CHANGELOG.md already has an entry for $VERSION"; fi
require_green "$(git rev-parse HEAD)" # GitHub matches a full commit id only

# ---- 2. bump ----------------------------------------------------------------
detect_stack() {
  if [ -f go.mod ]; then echo go
  elif [ -f pyproject.toml ]; then echo python
  elif [ -f manifest.json ] && [ -f package.json ]; then echo extension
  elif [ -f manifest.json ]; then echo extension
  elif [ -f package.json ] && { [ -d android ] || [ -d ios ]; }; then echo react-native
  elif [ -f package.json ]; then echo js
  elif [ -f app/build.gradle.kts ] || [ -f app/build.gradle ]; then echo android
  else echo none; fi
}

sedi() { if sed --version >/dev/null 2>&1; then sed -i "$@"; else sed -i '' "$@"; fi; }

current_json_version() { python3 -c 'import json,sys;print(json.load(open(sys.argv[1]))["version"])' "$1"; }
set_json_version() {
  python3 - "$1" "$2" <<'PY'
import json, sys, re
path, version = sys.argv[1], sys.argv[2]
raw = open(path).read()
new, n = re.subn(r'("version"\s*:\s*")[^"]*(")', r'\g<1>' + version + r'\2', raw, count=1)
if n != 1: sys.exit(f"{path}: no \"version\" field")
open(path, "w").write(new)
PY
}

gradle_file() { if [ -f app/build.gradle.kts ]; then echo app/build.gradle.kts; else echo app/build.gradle; fi; }
gradle_version_name() { sed -nE 's/^[[:space:]]*versionName[[:space:]]*=?[[:space:]]*"([^"]+)".*/\1/p' "$1" | head -1; }
gradle_version_code() { sed -nE 's/^[[:space:]]*versionCode[[:space:]]*=?[[:space:]]*([0-9]+).*/\1/p' "$1" | head -1; }
bump_gradle() { # file version
  local f="$1" v="$2" code
  code="$(gradle_version_code "$f")"; [ -n "$code" ] || die "$f: versionCode not found"
  sedi -E "s/^([[:space:]]*versionName[[:space:]]*=?[[:space:]]*\")[^\"]+(\".*)/\1$v\2/" "$f"
  sedi -E "s/^([[:space:]]*versionCode[[:space:]]*=?[[:space:]]*)[0-9]+/\1$((code + 1))/" "$f"
  echo "$f: versionName $v, versionCode $((code + 1))"
}

bump_python() {
  grep -Eq '^version *= *"' pyproject.toml || die "pyproject.toml: project.version not found"
  sedi -E "s/^(version *= *\")[^\"]+(\")/\1$VERSION\2/" pyproject.toml
  echo "pyproject.toml: version $VERSION"
}
bump_extension() {
  set_json_version manifest.json "$VERSION"; echo "manifest.json: version $VERSION"
  [ -f package.json ] && { set_json_version package.json "$VERSION"; echo "package.json: version $VERSION"; }
}
bump_js() { set_json_version package.json "$VERSION"; echo "package.json: version $VERSION"; [ -f package-lock.json ] && npm install --package-lock-only --ignore-scripts >/dev/null && echo "package-lock.json: synced"; }
bump_react_native() {
  local pkg gf
  pkg="$(current_json_version package.json)"
  if [ -d android ]; then
    gf="android/app/build.gradle"; [ -f "$gf" ] || gf="android/app/build.gradle.kts"
    [ "$(gradle_version_name "$gf")" = "$pkg" ] || die "drift: $gf versionName $(gradle_version_name "$gf") != package.json $pkg"
  fi
  if [ -d ios ]; then
    local mv; mv="$(grep -ho 'MARKETING_VERSION = [^;]*' ios/*.xcodeproj/project.pbxproj | head -1 | awk '{print $3}')"
    [ "$mv" = "$pkg" ] || die "drift: ios MARKETING_VERSION $mv != package.json $pkg"
  fi
  bump_js
  [ -d android ] && bump_gradle "$gf" "$VERSION"
  if [ -d ios ]; then
    sedi -E "s/(MARKETING_VERSION = )[^;]*;/\1$VERSION;/" ios/*.xcodeproj/project.pbxproj
    local cur; cur="$(grep -ho 'CURRENT_PROJECT_VERSION = [0-9]*' ios/*.xcodeproj/project.pbxproj | head -1 | awk '{print $3}')"
    sedi -E "s/(CURRENT_PROJECT_VERSION = )[0-9]*;/\1$((cur + 1));/" ios/*.xcodeproj/project.pbxproj
    echo "ios: MARKETING_VERSION $VERSION, CURRENT_PROJECT_VERSION $((cur + 1))"
  fi
}
bump_android() {
  local gf; gf="$(gradle_file)"
  if [ -f VERSION ] && [ -x scripts/sync-version.sh ]; then
    # Repos with a second app (just-my-weather's iOS target) keep one semver in
    # VERSION and copy it into versionName and MARKETING_VERSION with their own
    # sync script; versionCode is still bumped here (§7: +1 per upload).
    [ "$(cat VERSION)" = "$(gradle_version_name "$gf")" ] || die "drift: VERSION $(cat VERSION) != $gf versionName $(gradle_version_name "$gf")"
    printf '%s\n' "$VERSION" > VERSION; scripts/sync-version.sh; echo "VERSION: $VERSION (synced by scripts/sync-version.sh)"
    local code; code="$(gradle_version_code "$gf")"
    sedi -E "s/^([[:space:]]*versionCode[[:space:]]*=?[[:space:]]*)[0-9]+/\1$((code + 1))/" "$gf"; echo "$gf: versionCode $((code + 1))"
  else
    bump_gradle "$gf" "$VERSION"
    [ -f VERSION ] && { printf '%s\n' "$VERSION" > VERSION; echo "VERSION: $VERSION"; }
  fi
}
bump_go() { echo "go: the tag is the version; nothing to bump"; }

STACK="$(detect_stack)"
[ "$STACK" != none ] || die "no version source-of-truth file found (§7)"
echo "== release $TAG ($STACK)"

# From here until the commit, any failure returns to main. Only the files this
# script wrote are put back: the commit hooks can run for minutes, and an
# edit someone makes in the checkout meanwhile is theirs.
WROTE=""
written() { git diff --name-only HEAD; git ls-files --others --exclude-standard; }
undo() {
  echo "release.sh: stopped before the commit; putting its changes back" >&2
  [ -n "$WROTE" ] || WROTE="$(written)"
  git reset -q
  printf '%s\n' "$WROTE" | while IFS= read -r file; do
    [ -n "$file" ] || continue
    if git cat-file -e "HEAD:$file" 2>/dev/null; then git checkout -q HEAD -- "$file"; else rm -f -- "$file"; fi
  done
  git checkout -q main && git branch -q -D "$BRANCH"
}
git checkout -q -b "$BRANCH"
trap undo EXIT
trap 'exit 130' INT TERM

case "$STACK" in
  python) bump_python ;; extension) bump_extension ;; react-native) bump_react_native ;;
  js) bump_js ;; android) bump_android ;; go) bump_go ;;
esac

# ---- 3. changelog -----------------------------------------------------------
if [ -f CHANGELOG.md ]; then
  git cliff --tag "$TAG" --unreleased --prepend CHANGELOG.md
else
  git cliff --tag "$TAG" > CHANGELOG.md
fi
echo "CHANGELOG.md: $TAG entry written"

# ---- 4. commit, push the branch, open the pull request ----------------------
WROTE="$(written)"
git add -A
git commit -q -m "$SUBJECT" -m "Source: VC Standard §7"
trap - EXIT INT TERM

BODY="Version bump and changelog for $TAG, made by scripts/release.sh.

Keep the title as it is: after the merge, \`scripts/release.sh --tag $VERSION\` finds the commit by it and tags it."
git push -q -u origin "$BRANCH" \
  || die "the release commit is on $BRANCH but was not pushed; push that branch and open its pull request titled '$SUBJECT'"
gh pr create --base main --head "$BRANCH" --title "$SUBJECT" --body "$BODY" \
  || die "$BRANCH is pushed but has no pull request; open one titled '$SUBJECT'"
git checkout -q main
echo "== once it is merged: git pull, then scripts/release.sh --tag $VERSION"
