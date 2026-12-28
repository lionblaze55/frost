#!/usr/bin/env bash
# Checks that the docs still match the code, so they can be trusted. scripts/check.sh runs it too.
#
#   scripts/check-docs.sh
#
# It fails when:
#   - a link in the docs points to a page or heading that doesn't exist
#   - a code file isn't in the table in wiki/Dev-Architecture.md
#   - a setting in Prefs.kt isn't listed in wiki/Dev-Files-and-Settings.md
#   - a developer page mentions a file, class or function that's no longer in the code
#   - a wiki page isn't in the sidebar
set -euo pipefail
cd "$(dirname "$0")/.."
src=app/src/main/java/com/frost/launcher
fail=0
# parts of Android the developer pages explain although Frost doesn't use them; add to this if you mention another
android="setBackgroundBlurRadius windowOptOutEdgeToEdgeEnforcement"
bad() { echo "✗ $1"; fail=1; }

docs=(README.md CONTRIBUTING.md docs/README.md wiki/*.md)

# the anchors of a page's headings, the way GitHub makes them: lower case, no punctuation, spaces to dashes
anchors() { grep -E '^#+ ' "$1" | sed -E 's/^#+ +//; s/`//g' | tr '[:upper:]' '[:lower:]' | sed -E "s/[^a-z0-9 _-]//g; s/ /-/g"; }

for f in "${docs[@]}"; do
  dir=$(dirname "$f")
  while IFS= read -r link; do
    case "$link" in ""|http*|mailto:*) continue ;; esac
    path=${link%%#*}; anchor=""; [[ "$link" == *#* ]] && anchor=${link#*#}
    target="$f"; [[ -n "$path" ]] && target="$dir/$path"
    if [[ ! -e "$target" ]]; then bad "$f links to $link, which doesn't exist"; continue; fi
    if [[ -n "$anchor" && "$target" == *.md ]] && ! anchors "$target" | grep -qxF -- "$anchor"; then bad "$f links to $link, but there's no such heading"; fi
  done < <(grep -oE '\]\([^) ]+\)' "$f" | sed -E 's/^\]\(//; s/\)$//' || true)
done

for f in "$src"/*.kt; do
  n=$(basename "$f")
  grep -qF "\`$n\`" wiki/Dev-Architecture.md || bad "$n isn't in the table in wiki/Dev-Architecture.md"
done

while IFS= read -r s; do
  grep -qF "\`$s\`" wiki/Dev-Files-and-Settings.md || bad "the setting $s isn't in wiki/Dev-Files-and-Settings.md"
done < <(sed -nE 's/^    var ([A-Za-z]+) by [bifls]\(.*/\1/p' "$src/Prefs.kt")

# `File.kt`, `Class.member` and `member()` in the developer pages. Examples in ``` blocks are made up, so they're skipped.
for f in wiki/Dev-*.md CONTRIBUTING.md; do
  while IFS= read -r w; do
    if [[ "$w" =~ ^[A-Za-z]+\.kt$ ]]; then
      [[ -e "$src/$w" ]] || bad "$f mentions $w, which doesn't exist"
    elif [[ "$w" =~ ^([A-Z][A-Za-z]+)\.([a-zA-Z]+)(\(\))?$ ]]; then
      c=${BASH_REMATCH[1]}; m=${BASH_REMATCH[2]}
      # only Frost's own classes: Android's (`Build.VERSION`) aren't ours to check
      grep -qE "(class|object) $c\b" "$src"/*.kt || continue
      grep -qwE "$m" $(grep -lE "(class|object) $c\b" "$src"/*.kt; ls "$src/$c"*.kt 2>/dev/null) || bad "$f mentions $w, which isn't in the code"
    elif [[ "$w" =~ ^([a-z]+[A-Z][A-Za-z]*|[a-z]+)\(\)$ || "$w" =~ ^([a-z]+[A-Z][A-Za-z]*)$ ]]; then
      # a function with its brackets, or any nameLikeThis; some of those are settings in the build files
      n=${BASH_REMATCH[1]}
      [[ " $android " == *" $n "* ]] && continue
      grep -qwF -- "$n" "$src"/*.kt app/build.gradle.kts app/src/main/AndroidManifest.xml gradle/wrapper/*.properties || bad "$f mentions $w, which isn't in the code"
    fi
  done < <(awk '/^ *```/{x=!x; next} !x' "$f" | grep -oE '`[^`]+`' | tr -d '`' | sort -u)
done

for f in wiki/*.md; do
  n=$(basename "$f"); [[ "$n" == _* || "$n" == Home.md ]] && continue
  grep -qF "($n)" wiki/_Sidebar.md || bad "wiki/$n isn't in wiki/_Sidebar.md"
done

[[ $fail == 0 ]] && echo "✓ docs match the code"
exit $fail
