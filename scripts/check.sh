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

# Frost must never be able to go online
if grep -q "android.permission.INTERNET" app/src/main/AndroidManifest.xml; then echo "✗ the INTERNET permission is in the manifest"; fail=1; else echo "✓ no internet permission"; fi

# No AndroidX or other libraries: the app has no dependencies block on purpose
if grep -qE "^\s*(implementation|api)\(" app/build.gradle.kts; then echo "✗ a library dependency was added to app/build.gradle.kts"; fail=1; else echo "✓ no library dependencies"; fi

# withEndAction after start() can miss the end of a short animation; use springTo(…, end = { }) instead
if grep -nE "\.start\(\)\s*\.withEndAction|\.start\(\);\s*[a-zA-Z_.]*\.withEndAction" "$src"/*.kt; then echo "✗ an end action is attached after start() (see ARCHITECTURE.md, Animations)"; fail=1; else echo "✓ animation end actions attached before start()"; fi

# Secrets must never be committed
if git ls-files 2>/dev/null | grep -qE "^signing/|\.p12$|\.keystore$|local\.properties$"; then echo "✗ a signing key or local.properties is tracked by git"; fail=1; else echo "✓ no keys or local paths tracked"; fi

exit $fail
