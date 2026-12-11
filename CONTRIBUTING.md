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

The debug build installs as `com.frost.launcher.debug`, alongside the release version, so you can test without losing your real layout.

### Signing release builds

Releases must all be signed with the same key, or Android refuses to update over them. To sign your own builds, put your keystore in `signing/` (it's ignored by git) and add `signing/signing.properties`:

```
storeFile=signing/your-key.p12
storePassword=...
keyAlias=...
keyPassword=...
```

Never commit anything in `signing/`.

## Before you send a change

1. Read [ARCHITECTURE.md](ARCHITECTURE.md), especially the ground rules and the traps under Touch and Animations.
2. Run `scripts/check.sh`. It builds, runs lint and checks for known problems.
3. Test on a real phone. Gestures, animations and widgets can't be tested any other way.
4. Update the docs: the wiki page for the feature, `wiki/Settings-Reference.md` for any new setting, and a line in `CHANGELOG.md` under a new version heading.

## Code style

- Kotlin, 4-space indents, lines up to about 140 characters (see `.editorconfig`).
- Every class gets a short doc comment saying what it's for. Explain *why* in comments, especially for workarounds: say which Android version or behaviour they're for.
- Keep it dependency-free: no AndroidX or other libraries.
- Reuse Paints, Paths and Rects as fields, never allocate in `onDraw`, and attach animation end actions before `start()` (use `springTo(…, end = { })`).
- New settings follow the recipe in ARCHITECTURE.md. A renamed stored value needs a migration in `Prefs.migrate()`.
- Wording in the app and docs is plain and friendly: sentence case, no jargon, say what something does.

## Pull requests

Keep each pull request to one change, describe what it does and how you tested it, and include screenshots for anything visual. By contributing, you agree that your work is licensed under the project's GPL-3.0-or-later license.
