# Keeping Frost going

What it takes for one person to look after Frost for years: what needs doing, how often, what must never be lost, and how to hand it over.

## How much work it is

Very little, if you want it to be. Frost uses no libraries, has no server and isn't in an app store, so nothing outside the project forces an update. A phone that runs it today will keep running it.

| When | What | Roughly |
|---|---|---|
| Someone reports a bug | [Find it, fix it](Dev-Debugging.md), release | as it comes |
| Once a year, when a new Android comes out | [Test Frost on it](Dev-New-Android-Versions.md) and fix what changed | a weekend |
| Once a year | Check that you can still [build and release](#a-yearly-check) | an hour |
| Every year or two | Raise the target Android version | a day |
| Before every release | [Testing by hand](Dev-Testing.md) | 10 minutes, more for big changes |

## What must never be lost

### The signing key

Android only installs an update if it's signed with the same key as the version on the phone. **If the key is lost, nobody can ever update again.** They'd have to uninstall Frost, lose their setup and install a differently signed one.

The key is two files in the `signing/` folder: `frost.p12` and `signing.properties`, which holds its password. Git ignores that folder, so **they're not on GitHub, and a fresh copy of the project won't have them**.

- Keep copies in at least two other places, like a USB stick in a drawer and an encrypted cloud folder or password manager.
- Never put them in the repository, an email or a chat. Anyone who has them can make an "update" that phones will accept.
- Check once a year that a copy still works: put it in `signing/` and run `scripts/release.sh`.

### The GitHub account

It holds the code, the releases, the website, and the place where Frost looks for updates. Turn on two-factor login and keep the recovery codes with the signing key.

The code itself is hard to lose, because every computer with a copy of the repository has the full history.

## A yearly check

1. Get a fresh copy: `git clone https://github.com/lionblaze55/frost.git frost-check`.
2. Copy `signing/` into it from your **backup**, not from your working folder.
3. Run `scripts/check.sh`, then `./gradlew :app:assembleRelease`.
4. If `app/build/outputs/apk/release/` holds an APK without `unsigned` in its name, everything you need still exists. Delete the copy.

Things that go stale, and what to do:

| What | How you notice | Fix |
|---|---|---|
| Build tools | Android Studio offers an upgrade or refuses to open the project | [Build tools](Dev-New-Android-Versions.md#build-tools). One at a time, only when needed |
| The automatic builds on GitHub | An email that a workflow failed, or a warning about old "actions" | In `.github/workflows/` and `scripts/publish-apk.yml`, raise the number after the `@`, like `actions/checkout@v4` |
| Search engines and links | A search opens the wrong page | `SettingsLinks.kt` |
| Android settings shortcuts | "Not available on this phone" on many phones | `SettingsLinks.kt` |

## Rules that keep it manageable

- **Say no to most things.** Every setting is something to test, document and explain for years. When someone asks for one, wait until a few people have.
- **No libraries.** Each one brings its own updates and breakages. `scripts/check.sh` guards this.
- **One change per commit, small releases.** When something breaks, there's less to search through.
- **Fix the docs in the same commit as the code.** You're writing for yourself, a year from now.
- **Write down why.** The code shows what it does. Only a comment can say that a strange line is there because of one Android version.

`scripts/check.sh` helps with the last ones: it fails when a file isn't in the docs, when a setting isn't listed, or when a page mentions code that no longer exists.

## If GitHub's side breaks

You can always release by hand: run `scripts/release.sh 2.14`, then on GitHub choose **Releases → Draft a new release**, create the tag `v2.14`, and attach `dist/Frost-2.14.apk`. The tag has to look exactly like that, because Frost compares it with its own version.

If the project ever moves away from GitHub, change `RELEASES` in `Updates.kt` and release that version **before** the move, so installed copies know where to look.

## Handing it over, or stopping

**To hand it over:** transfer the repository on GitHub (**Settings → Transfer ownership**), which keeps the releases, and give the new person the signing key in person or through a password manager. Old addresses keep working.

**To stop:** archive the repository (**Settings → Archive**) and say so at the top of the README. Frost keeps working on people's phones, the download stays up, and because it's open source, anyone can carry on with [their own version](Dev-Recipes.md#make-your-own-version).
