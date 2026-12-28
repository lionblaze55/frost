# Getting set up

How to build Frost, put it on your phone and make a first change. You don't need any special knowledge beyond a little programming. If Kotlin or Android is new to you, read [Reading the code](Dev-Reading-the-Code.md) next.

## What you need

| | |
|---|---|
| A computer | Windows, Mac or Linux |
| [Android Studio](https://developer.android.com/studio) | It brings everything else with it: Java (JDK 17 or newer), the Android SDK and an emulator |
| Git | To download the code and keep track of your changes |
| An Android phone | Android 8 or newer. An emulator works for most things, but gestures and speed only feel real on a phone |

## Build it and run it

1. Get the code:

   ```
   git clone https://github.com/lionblaze55/frost.git
   ```

2. In Android Studio, choose **Open** and pick the `frost` folder. The first time, it downloads Gradle and the Android platform. This can take a while.
3. On your phone, turn on developer options (Settings → About phone → tap **Build number** seven times; on Samsung it's under Software information). Then turn on **USB debugging** and plug the phone in.
4. Pick your phone at the top of Android Studio and press **Run**.

Your build installs as a second app, `com.frost.launcher.debug`, next to the released Frost. It has its own layout and settings, so you can break it without losing your real home screen. Press Home and Android asks which one to use.

### Without Android Studio

You need JDK 17 or newer and the Android SDK with platform 35.

```
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Your first change

This changes the colour of notification badges from red to blue. It takes two minutes and shows the whole loop.

1. Find the code. Open `IconView.kt`, the file that draws one icon, and search for `badgeP`. The line that makes it says:

   ```kotlin
   private val badgeP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF3B30.toInt() }
   ```

   A colour is written `0xAARRGGBB`: how solid it is, then red, green and blue.
2. Change `0xFFFF3B30` to `0xFF0A84FF`.
3. Press **Run**.
4. In the debug Frost, open **Settings → Notification badges**, allow notification access, and get a notification from any app. Its badge is blue.
5. Undo the change with `git checkout app/src/main/java/com/frost/launcher/IconView.kt`.

## The everyday loop

1. Find where the thing lives: the tables in [How Frost is built](Dev-Architecture.md#where-things-live) and [Where to look](Dev-Debugging.md#where-to-look) are made for this.
2. Check [How to change things](Dev-Recipes.md). Most common changes have a recipe with every step.
3. Make one small change, run it, and look at it on the phone.
4. Run `scripts/check.sh`. It builds, looks for mistakes, and checks that the docs still match the code.
5. Test by hand with the parts of [Testing by hand](Dev-Testing.md) that match the files you changed.
6. Write a line in `CHANGELOG.md` and commit:

   ```
   git add -A && git commit -m "Say what changed and why"
   ```

Commit often. Each commit is a place you can go back to, and [finding which change broke something](Dev-Debugging.md#it-used-to-work) depends on them being small.

## What's in the project

| Folder or file | What it is |
|---|---|
| `app/src/main/java/com/frost/launcher/` | All the code, about 35 files |
| `app/src/main/AndroidManifest.xml` | What Android needs to know: screens, services and permissions |
| `app/src/main/res/` | The app icon, the logo and the window styles. Almost everything else is drawn in code |
| `app/build.gradle.kts` | Version number, supported Android versions, build settings |
| `wiki/` | This wiki |
| `docs/` | The website (see [docs/README.md](../docs/README.md)) |
| `scripts/` | `check.sh` (is everything fine?), `format.sh` (tidy the code), `release.sh` and `drop-release.sh` (make a release) |
| `.github/` | The automatic builds and the forms for reporting bugs |
| `signing/` | The release key. Not in the repository, and never should be (see [Keeping Frost going](Dev-Keeping-Frost-Going.md#the-signing-key)) |
