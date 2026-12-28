# Keeping up with new Android versions

Google releases a new major version of Android about once a year. A launcher sits closer to the system than most apps, so each one can change something Frost relies on: gestures, the back button, widgets, how other apps open, or how the screen edges work. Budget **a few days** each year for this. Most years, little breaks.

There are two separate jobs, and it's worth doing them in this order:

1. **Running on the new Android.** Frost keeps working on new versions without any change, as long as its *target* (`targetSdk`) stays the same. Do this first, when the new version reaches your phone (or its beta, if you want a head start).
2. **Targeting the new Android.** Raising `targetSdk` opts Frost in to that version's new rules. Some rules only apply to apps that target the new version, so this is where most breakage happens. There's no rush: Frost isn't on Google Play, so nothing forces this. But don't fall more than two or three versions behind, since newer Android versions eventually refuse to install apps that target very old ones.

## Step 1: run the current Frost on the new Android

1. Install the current release on a phone (or emulator) with the new Android.
2. Run the full checklist in [TESTING.md](TESTING.md).
3. Read Google's **"Behavior changes: all apps"** page for that version (search for "Android 17 behavior changes all apps", for example). Look for anything in the [list below](#the-parts-of-frost-that-depend-on-android-versions).
4. Fix what broke, and release as usual.

## Step 2: raise the target

1. Read Google's **"Behavior changes: apps targeting Android N"** page for the new version. Note every change that touches the list below.
2. Install the new platform: Android Studio → SDK Manager → SDK Platforms, or `sdkmanager "platforms;android-NN"`.
3. In `app/build.gradle.kts`, set `compileSdk` and `targetSdk` to the new number. Leave `minSdk` alone unless you mean to drop old phones.
4. If the build asks for a newer Android Gradle Plugin, update it (see [Build tools](#build-tools) below).
5. Run `scripts/check.sh`. (Lint's "not targeting the latest Android" warning, `OldTargetApi`, is turned off in `app/build.gradle.kts`, because this runbook is how the target gets raised.) Lint often finds new warnings with a new target: fix them, or, if one is deliberate, suppress it with a comment saying why (the existing `@SuppressLint` lines show the style).
6. Fix the changes you noted in step 1, then run the full [TESTING.md](TESTING.md) on the new Android **and** on an older one. A change that fixes the new version must not break the old one: wrap it in `if (Build.VERSION.SDK_INT >= NN)`.
7. Add a CHANGELOG line ("Now targets Android N"), and release.

## The parts of Frost that depend on Android versions

These are the places where a new Android has broken launchers before, or is likely to. Check each against the behaviour-change pages. To find every version check in the code: `grep -rn "SDK_INT" app/src/main/java`. To find every use of an older Android feature that still works: `grep -rn 'Suppress("DEPRECATION")' app/src/main/java`.

| What | Where | What to check |
|---|---|---|
| **Back button** | `LauncherActivity.onBackPressed`; `android:enableOnBackInvokedCallback="false"` in the manifest | Since Android 16, apps that target it no longer get `onBackPressed` unless they keep that manifest switch at `false`, which Frost does. If a future version removes the switch, move back handling to `OnBackInvokedCallback` (Android 13+), keeping `onBackPressed` for older phones. Test: Back closes menus, search, folders and edit mode. |
| **Drawing behind the system bars ("edge to edge")** | `HomeView` (its window insets listener), `LauncherActivity` and `SettingsActivity` window setup; `res/values-v35/themes.xml` | The home screen already handles insets itself. **Settings doesn't:** its theme opts out with `windowOptOutEdgeToEdgeEnforcement`, which Android 16 ignores for apps that target API 36 or higher. Before raising the target to 36, give Settings proper top and bottom padding from its window insets, or its first row will sit under the status bar. |
| **Portrait lock** | `android:screenOrientation="portrait"` on `LauncherActivity` | Apps that target Android 16 or higher can't lock orientation on large screens (tablets, unfolded foldables). Test the home screen rotated on a big screen, or an emulator tablet, after raising the target. |
| **Pulling down for notifications** | `LauncherActivity.expandNotifications` | Uses a hidden part of Android (`StatusBarManager.expandNotificationsPanel`, called by reflection). There's no official replacement, so any version can quietly stop it working. If it does, the gesture simply does nothing. Test it every year. |
| **Opening apps and their animations** | `AppRepo.launch` (`ActivityOptions`), `LauncherActivity` (background-start options) | Rules about starting other apps and about launch animations tighten often. Test every Opening apps animation and opening from widgets. |
| **Widgets** | `LauncherActivity` (binding and setup screens, using `startActivityForResult`), `Widgets.kt` | Binding a widget, its setup screen, and "setup is optional" (Android 12+). Test adding a widget that needs setup and one that doesn't. |
| **Blur behind overlays** | `HomeView.overlayBackground` (`RenderEffect`, Android 12+) | Check folders, menus and search still blur the home screen smoothly. |
| **Splash screen** | `res/values-v31/themes.xml` | Android 12+ shows a system splash; Frost hides its icon so the loading screen takes over. Check that starting Frost shows only the loading screen. |
| **Gesture strip** | `HomeView` insets listener (`systemGestures`) | Swiping up from the bottom edge must go to Android's recents, not open search. |
| **Notification badges** | `BadgeService` in `LauncherActivity.kt` | Notification access rules. Test that badges still appear after granting access. |
| **Seeing installed apps** | `QUERY_ALL_PACKAGES` in the manifest, `AppRepo` | Launchers are allowed to list every app, but check the rule hasn't changed. Test App Library shows every app. |
| **App shortcuts** | `AppRepo.shortcuts` (`LauncherApps.ShortcutQuery`) | Test that long-pressing a browser or messaging app still shows its shortcuts. |
| **Reading the wallpaper** | `Wallpapers.need`, `read`, `askToRead` | Android has tightened this twice (13 and 14). Some phones already want photo access on top of "All files access". If blur stops working with everything allowed, see what Settings → Wallpaper says and check the `WallpaperManager.getDrawable` docs. |
| **Wallpaper colours** | `LoadingView` in `HomeChrome.kt` (`WallpaperColors`) | Test the loading screen without the wallpaper permission. |
| **Status and navigation bar colours** | `LauncherActivity.lightBars`, `SettingsActivity` | Older calls (`systemUiVisibility`, `statusBarColor`) are kept for old phones. If a new version ignores them, the bars' icons may be the wrong colour: test with a light wallpaper. |

When you fix one of these, update this table, so the next person knows what changed and why.

## Build tools

The build tools are separate from Android versions, and only need updating when something forces it: a new `compileSdk` the old plugin can't handle, or Android Studio no longer opening the project. Versions live in three places:

| Tool | Where | Notes |
|---|---|---|
| Android Gradle Plugin | `build.gradle.kts` (top level), `com.android.application` | Each version supports Android up to a certain level, and needs a minimum Gradle version. Google publishes a compatibility table. |
| Kotlin | `build.gradle.kts` (top level), `org.jetbrains.kotlin.android` | Update together with the plugin if the build asks for it. |
| Gradle | `gradle/wrapper/gradle-wrapper.properties`, `distributionUrl` | Change the version in the URL; `./gradlew` downloads it. |
| Java | `app/build.gradle.kts` (`JavaVersion`, `jvmTarget`) and both workflow files in `.github/workflows` (`java-version`) | Keep all of these the same. |

Update one tool at a time, run `scripts/check.sh` after each, and do the quick check from [TESTING.md](TESTING.md) before releasing. Frost has no libraries, so there's nothing else to update.
