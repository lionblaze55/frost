#!/usr/bin/env bash
# Publishes the current version as a GitHub release, from the APK that scripts/release.sh built and signed here.
#
#   scripts/drop-release.sh
#
# 1. Takes dist/Frost-<version>.apk and checks it's signed with Frost's own key.
# 2. Force-pushes it to the apk-drop branch, with its version and the main commit it was built from, plus the
#    "Publish APK" workflow (scripts/publish-apk.yml).
# 3. That workflow creates tag v<version> and the release "Frost <version>", with the changelog section as notes,
#    the APK and its SHA-256.
#
# Run it after scripts/release.sh, once that commit is pushed to main. A version that's already released is skipped
# by the workflow, so running it twice is harmless. See wiki/Dev-Releasing.md.
set -euo pipefail
cd "$(dirname "$0")/.."

version=$(sed -nE 's/^ *versionName = "([^"]+)".*/\1/p' app/build.gradle.kts)
apk="dist/Frost-$version.apk"
[ -f "$apk" ] || { echo "No $apk: run scripts/release.sh $version first." >&2; exit 1; }

# the same check the workflow makes: never push an APK that couldn't update Frost
expected=$(sed -nE 's/^ *FROST_CERT_SHA256: ([0-9a-f]+).*/\1/p' scripts/publish-apk.yml)
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/opt/android-sdk}}"
signer=$(ls -d "$sdk"/build-tools/* | sort -V | tail -1)/apksigner
got=$("$signer" verify --print-certs "$apk" | sed -nE 's/^.*certificate SHA-256 digest: ([0-9a-f]+).*$/\1/p' | head -1)   # wording varies between apksigner versions
[ "$got" = "$expected" ] || { echo "$apk isn't signed with Frost's key; not publishing it." >&2; exit 1; }

# the commit on GitHub's main that this APK was built from (push main first)
remote=$(git remote get-url origin 2>/dev/null || echo "https://github.com/lionblaze55/frost")
commit=$(git ls-remote "$remote" refs/heads/main | cut -f1)
[ -n "$commit" ] || { echo "Couldn't read main from $remote." >&2; exit 1; }

work=$(mktemp -d); trap 'rm -rf "$work"' EXIT
mkdir -p "$work/release" "$work/.github/workflows"
cp "$apk" "$work/release/"
echo "$version" > "$work/release/version.txt"
echo "$commit" > "$work/release/commit.txt"
cp scripts/publish-apk.yml "$work/.github/workflows/publish-apk.yml"

name=$(git config user.name || echo "Frost release"); email=$(git config user.email || echo "frost@users.noreply.github.com")
git -C "$work" init -q -b apk-drop
git -C "$work" add -A
git -C "$work" -c user.name="$name" -c user.email="$email" commit -q -m "Frost $version (built from $commit)"
git -C "$work" push -q -f "$remote" apk-drop:apk-drop
echo "Pushed Frost $version to apk-drop; the Publish APK workflow will release it in a minute or two."
