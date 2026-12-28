#!/usr/bin/env bash
# Lays out all the Kotlin code the same way: one statement per line, lines up to the width in .editorconfig. It only
# moves code around and never changes what it does.
#
#   scripts/format.sh           tidy the code
#   scripts/format.sh --check   only say whether it's tidy
#
# It uses ktfmt (https://github.com/facebook/ktfmt), downloaded once into build/. To update it, change the version and
# the checksum (sha256sum of the new file) together. Android Studio has a ktfmt plugin that does the same as you type.
set -euo pipefail
cd "$(dirname "$0")/.."

version=0.61
sha256=df83eccc0d72ed0eac0352509d792f6bb48f7db0cf0902a7edb56090a4804290
jar="build/ktfmt-$version.jar"

if [[ ! -f "$jar" ]]; then
  mkdir -p build
  echo "downloading ktfmt ${version}…"
  curl -fsSL -o "$jar.tmp" "https://repo1.maven.org/maven2/com/facebook/ktfmt/$version/ktfmt-$version-with-dependencies.jar"
  got=$( (sha256sum "$jar.tmp" 2>/dev/null || shasum -a 256 "$jar.tmp") | cut -d' ' -f1)
  [[ "$got" == "$sha256" ]] || { echo "the download isn't the expected file; not using it" >&2; rm -f "$jar.tmp"; exit 1; }
  mv "$jar.tmp" "$jar"
fi

run() { java -jar "$jar" --kotlinlang-style --enable-editorconfig "$@" app/src/main/java/com/frost/launcher/*.kt; }

if [[ "${1:-}" == "--check" ]]; then
  if untidy=$(run --dry-run --set-exit-if-changed 2>/dev/null); then echo "✓ code is tidy"; else echo "✗ run scripts/format.sh to tidy: $(echo $untidy | sed -E 's#[^ ]*/##g')"; exit 1; fi
else
  run 2>&1 | grep -E "^Error" && exit 1
  echo "✓ code is tidy"
fi
