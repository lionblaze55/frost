#!/usr/bin/env bash
# Quick health check before sending a change: builds the debug APK, runs lint, and checks for the mistakes that
# have bitten Frost before. Run it from anywhere:
#
#   scripts/check.sh
set -euo pipefail

cd "$(dirname "$0")/.."
src=app/src/main/java/com/frost/launcher
fail=0

# GRADLE=/path/to/gradle overrides the wrapper (e.g. offline)
if [[ -n "${GRADLE:-}" ]]; then gradle="$GRADLE"; elif [[ -x ./gradlew ]]; then gradle=./gradlew; else gradle=gradle; fi
echo "building and linting…"
"$gradle" :app:assembleDebug :app:lintDebug --quiet
report=app/build/reports/lint-results-debug.txt
# Lint is kept at zero warnings, so a new one stands out. Deliberate exceptions are marked where they happen
# (@SuppressLint with a reason, or the lint block in app/build.gradle.kts).
if ! grep -q "^0 errors, 0 warnings" "$report" && ! grep -q "^No issues found" "$report"; then echo "✗ lint: $(tail -1 "$report"). See app/build/reports/lint-results-debug.html"; fail=1; else echo "✓ lint: no errors or warnings"; fi

# Allocating in onDraw stutters scrolling and animations (lint calls it DrawAllocation)
if grep -q "DrawAllocation\]" "$report"; then echo "✗ objects allocated in onDraw (DrawAllocation in the lint report)"; fail=1; else echo "✓ no allocations in onDraw"; fi

# The home window must be translucent before its content is set, or old frames smear over the system wallpaper.
if awk '/setFormat\(.*TRANSLUCENT/{f=NR} /setContentView\(home\)/{c=NR} END{exit !(f && c && f<c)}' app/src/main/java/com/frost/launcher/LauncherActivity.kt
then echo "✓ home window set translucent before its content"; else echo "✗ LauncherActivity must call window.setFormat(TRANSLUCENT) before setContentView"; fail=1; fi
# Frost only goes online to check GitHub for updates, and all of that lives in Updates.kt. Network code anywhere else
# (URL connections, sockets, WebViews) fails the check, so going online stays in one file you can read in a minute.
net=$(grep -lE "HttpURLConnection|openConnection|java\.net\.Socket|URL\(|WebView|okhttp" app/src/main/java -r | grep -v "/Updates.kt$" || true)
if [ -n "$net" ]; then echo "✗ network code outside Updates.kt: $net"; fail=1; else echo "✓ only Updates.kt goes online"; fi

# No AndroidX or other libraries: the app has no dependencies block on purpose
if grep -qE "^\s*(implementation|api)\(" app/build.gradle.kts; then echo "✗ a library dependency was added to app/build.gradle.kts"; fail=1; else echo "✓ no library dependencies"; fi

# withEndAction after start() can miss the end of a short animation; use springTo(…, end = { }) instead
if grep -nE "\.start\(\)\s*\.withEndAction|\.start\(\);\s*[a-zA-Z_.]*\.withEndAction" "$src"/*.kt; then echo "✗ an end action is attached after start() (see wiki/Dev-Architecture.md, Animations)"; fail=1; else echo "✓ animation end actions attached before start()"; fi

# A page nobody can trust is worse than none: links, file names and settings in the docs must match the code
scripts/check-docs.sh || fail=1

# The code is laid out by scripts/format.sh. Skipped if the formatter was never downloaded and there's no connection
if ls build/ktfmt-*.jar >/dev/null 2>&1 || curl -fsI -m 5 https://repo1.maven.org/maven2/ >/dev/null 2>&1; then scripts/format.sh --check || fail=1; else echo "– formatting not checked (offline)"; fi

# Secrets must never be committed
if git ls-files 2>/dev/null | grep -qE "^signing/|\.p12$|\.keystore$|local\.properties$"; then echo "✗ a signing key or local.properties is tracked by git"; fail=1; else echo "✓ no keys or local paths tracked"; fi

exit $fail
