#!/usr/bin/env bash
# Builds a Frost release.
#
#   scripts/release.sh 2.9
#
# What it does, in order:
#   1. checks CHANGELOG.md already has a "## 2.9" section (write that first)
#   2. sets versionName to 2.9 and bumps versionCode by one in app/build.gradle.kts, and updates the README title
#   3. builds the release APK and runs lint (stops on any lint error)
#   4. checks the APK is signed (needs signing/signing.properties, see CONTRIBUTING.md)
#   5. copies it to dist/Frost-2.9.apk and to docs/Frost.apk (the website's download button)
#   6. prints the SHA-256 and what's left to do by hand: commit, push, and publish the GitHub release
#
# It never commits, tags or pushes anything itself.
set -euo pipefail

cd "$(dirname "$0")/.."

ver="${1:-}"
if [[ -z "$ver" || ! "$ver" =~ ^[0-9]+(\.[0-9]+){1,2}$ ]]; then
  echo "usage: scripts/release.sh <version>   e.g. scripts/release.sh 2.9" >&2
  exit 1
fi

if ! grep -q "^## ${ver//./\\.}\$" CHANGELOG.md; then
  echo "CHANGELOG.md has no '## $ver' section yet. Add one describing the changes, then run this again." >&2
  exit 1
fi

gradle_file=app/build.gradle.kts
old_code=$(sed -n 's/^ *versionCode = \([0-9]*\).*/\1/p' "$gradle_file")
new_code=$((old_code + 1))
sed -i.bak -e "s/^\( *versionCode = \)[0-9]*/\1$new_code/" -e "s/^\( *versionName = \)\"[^\"]*\"/\1\"$ver\"/" "$gradle_file"
rm -f "$gradle_file.bak"
sed -i.bak -e "1s/^# Frost Launcher .*/# Frost Launcher $ver/" README.md && rm -f README.md.bak
echo "version $ver (code $new_code)"

# GRADLE=/path/to/gradle overrides the wrapper (e.g. offline)
if [[ -n "${GRADLE:-}" ]]; then gradle="$GRADLE"; elif [[ -x ./gradlew ]]; then gradle=./gradlew; else gradle=gradle; fi
"$gradle" :app:assembleRelease :app:lintRelease --quiet
grep -qE "^(No issues found|0 errors, 0 warnings)" app/build/reports/lint-results-release.txt || { echo "lint found problems: see app/build/reports/lint-results-release.html" >&2; exit 1; }

apk=$(ls app/build/outputs/apk/release/*.apk | head -1)
if [[ "$apk" == *unsigned* ]]; then
  echo "the APK is unsigned: add signing/signing.properties (see CONTRIBUTING.md). Users can only update over a build signed with the same key." >&2
  exit 1
fi

mkdir -p dist
cp "$apk" "dist/Frost-$ver.apk"
cp "$apk" docs/Frost.apk

echo
echo "built dist/Frost-$ver.apk ($(wc -c < "dist/Frost-$ver.apk") bytes)"
echo "sha256 $(sha256sum "dist/Frost-$ver.apk" | cut -d' ' -f1)"
cat <<EOF

Left to do (see RELEASING.md):
  git add -A && git commit -m "Frost $ver" && git push
  On GitHub: Releases → Draft a new release → tag v$ver on main, title "Frost $ver",
  paste the CHANGELOG section, attach dist/Frost-$ver.apk, publish.
EOF
