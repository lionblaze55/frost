# Contributing to Frost

Thanks for helping! Bug reports, ideas and code are all welcome.

## Reporting a bug

Open an issue and include:

- your phone model and Android version
- the Frost version (Settings → About Frost)
- what you did, what you expected, and what happened instead
- a screenshot or screen recording if you can

## Building

You need **JDK 17 or newer** and the **Android SDK** with platform 35. You don't need to install Gradle: the wrapper downloads the right version.

```
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew :app:assembleDebug
```

New to Android? [Getting set up](wiki/Dev-Getting-Set-Up.md) goes through it step by step.

The debug build installs as `com.frost.launcher.debug`, alongside the release version, so you can test without losing your real layout.

## Before you send a change

1. Read [How Frost is built](wiki/Dev-Architecture.md), especially the ground rules and the traps under Touch and Animations. [How to change things](wiki/Dev-Recipes.md) may already have the steps.
2. Run `scripts/format.sh`, then `scripts/check.sh`. The first tidies the code. The second builds, runs lint, looks for known problems and checks the docs against the code.
3. Test on a real phone with [Testing by hand](wiki/Dev-Testing.md): the quick check, plus the sections for the files you changed (its last table says which). Gestures, animations and widgets can't be tested any other way.
4. Update the docs: the wiki page for the feature, `wiki/Settings-Reference.md` for any new setting, and a line in `CHANGELOG.md` under a new version heading.

## Code style

- Kotlin, 4-space indents, lines up to 140 characters. `scripts/format.sh` does the layout, so there's nothing to remember.
- One statement per line, and one subject per file.
- Every class gets a short doc comment saying what it's for. Explain *why* in comments, especially for workarounds: say which Android version or behaviour they're for.
- Keep it dependency-free: no AndroidX or other libraries.
- Reuse Paints, Paths and Rects as fields, never allocate in `onDraw`, and attach animation end actions before `start()` (use `springTo(…, end = { })`).
- New settings follow [the recipe](wiki/Dev-Recipes.md#add-a-setting). A renamed stored value needs a migration in `Prefs.migrate()`.
- Wording in the app and docs is plain and friendly: sentence case, no jargon, say what something does.

### Keep it easy to read and edit by hand

Frost should stay something a person can open, understand and change without a tour guide. That matters more than shaving off a millisecond, so speed-ups have to earn their keep:

- **Make it fast where it counts, plainly elsewhere.** The hot paths are drawing (`onDraw`, paging, jiggle), touch handling and startup. Code that runs once per tap or per settings change should simply be clear.
- **One source of truth.** If two places must agree (a list of settings, a cache key, a file format), build both from one function or constant, and say so in a comment where it's defined. Never copy a list by hand.
- **Explain every cache where it's declared:** what it saves, what it's keyed by, and what empties it. If something could make it stale, the key must cover it, and [How Frost is built](wiki/Dev-Architecture.md#caches-that-survive-a-restart) lists it under "Caches that survive a restart".
- **Plain names and plain data.** Prefer a small named class (`SavedName(version, name)`) to a `Pair`, a named helper (`prefs.frostOn`) to a repeated condition, and a readable file format (one line per entry, a header saying what it's for) to a clever one.
- **No tricks that need a comment to decode.** No bit-packing, no clever operator chains; if you find yourself writing one, there's usually a simpler shape.
- **Recipes stay current.** When a change adds a step to doing something common (adding a setting, a page, a menu row), update [the recipe](wiki/Dev-Recipes.md) in the same change.

## Pull requests

Keep each pull request to one change, describe what it does and how you tested it, and include screenshots for anything visual. By contributing, you agree that your work is licensed under the project's GPL-3.0-or-later license.
