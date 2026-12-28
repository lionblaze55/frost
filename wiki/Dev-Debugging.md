# Finding and fixing problems

What to do when something's wrong, and where in the code to look for it.

## Where to look

| What's wrong | Start here |
|---|---|
| Icons, names or badges look wrong | `IconView.kt` draws them; `Icons.kt` makes the icon pictures |
| An icon shows its old look after a settings change | `looksKey()` in `Icons.kt` is missing that setting |
| A setting does nothing until Frost restarts | `applyPrefs` in `LauncherActivity.kt` is missing that setting |
| Icons are in the wrong place, or overlap the dock | `Geo.kt` for sizes, `Grid.flow` in `Layout.kt` for which spot |
| A tap or swipe does the wrong thing, or nothing | `HomeTouch.kt`: `intercept` (who gets the touch), then `down`, `move` and `up` |
| Taps only work on the first page | Something is narrower than all the pages together (see [Touch](Dev-Architecture.md#touch)) |
| Dragging, making folders, or moving to another page | `HomeDrag.kt` |
| The wrong page shows, or paging feels off | `HomePaging.kt`, and `PhysicsSpring` in `Motion.kt` |
| Something is left on screen after opening an app | `onPaused` in `HomeView.kt` doesn't close it |
| Back or Home doesn't close something | `onBack` and `onHomePressed` in `HomeView.kt` |
| The loading screen stays too long | `checkReady` in `HomeView.kt`: it waits for the layout, the wallpaper and every icon, for 6 seconds at most |
| Blur is missing or lines up wrong | `Wallpapers.drawFrost`, and who calls `invalidateFrost` |
| Smears or trails behind moving icons | The window lost its translucent format: `LauncherActivity.onCreate` |
| A widget doesn't get added, or its setup never opens | "widgets" in `LauncherActivity.kt` |
| A widget is blank | `Widgets.view`, and whether `Widgets.info` still knows it |
| An app is missing, or an uninstalled one is still there | `AppRepo.load`, then `Model.sync` |
| Search misses something, or ranks it badly | `score` and `results` in `SearchView.kt` |
| The layout was lost or changed by itself | `Model.load` and `Model.sync`; then look at [layout.json](Dev-Files-and-Settings.md#layoutjson) |
| A restored backup is incomplete | `Backup.restore`, and `Prefs.migrate` |
| No update popup | `Updates.checkIfDue`: at most one check a day |

## Reading a crash

When Frost crashes, Android writes down where. From 2.13 on, the released app keeps its real names, so a report from anyone's phone can be read as it is.

**With the phone plugged in:** open **Logcat** in Android Studio and choose Frost from the list, or run:

```
adb logcat -b crash
```

**After the fact:** `adb bugreport` saves a zip with recent crashes in it.

It looks like this:

```
java.lang.IndexOutOfBoundsException: Index 3 out of bounds for length 3
    at java.util.ArrayList.get(ArrayList.java:437)
    at com.frost.launcher.HomeView.layoutPage(HomeView.kt:458)
    at com.frost.launcher.HomeView.rebuild(HomeView.kt:391)
```

Read it from the top. The first line says what happened. The first line with `com.frost.launcher` in it is where: here line 458 of `HomeView.kt`. The lines under it say how it got there.

Line numbers belong to the version that crashed, so look at that version's code: `git checkout v2.13`, then `git checkout main` to come back.

## Seeing what the code is doing

- **Print something.** Add `android.util.Log.d("frost", "cur=$cur pos=$pos")` and filter Logcat for `frost`. It's the quickest way to follow touches and animations. Take it out again before you commit.
- **Stop at a line.** Click next to a line number in Android Studio to set a breakpoint, then use **Debug** instead of **Run**. It's good for layouts and settings, but not for gestures, because stopping interrupts your finger.
- **See the views.** **Tools → Layout Inspector** shows every view, its size and what contains it. Use it when something is invisible or can't be tapped.
- **See the saved files.** **Device Explorer** shows them for the debug build. Double-click `layout.json` to read it.

## Is it slow?

- On the phone, **Developer options → Profile HWUI rendering → On screen as bars** draws a bar for every frame. Bars above the green line are the stutters you see.
- Test speed with the **release** build. Debug builds are always slower.
- The usual causes are something created in `onDraw`, a view redrawing that didn't need to, or slow work on the main thread. **View → Tool Windows → Profiler** shows which.

## It used to work

Git can find the change that broke it, by testing halfway points:

```
git bisect start
git bisect bad              # the version you're on is broken
git bisect good v2.11.2     # this one was fine
```

Git picks a version in between. Run it, then type `git bisect good` or `git bisect bad`. After six or seven rounds it names the exact commit. `git bisect reset` takes you back.

## Getting to a clean start

| To test… | Do this |
|---|---|
| A first start | Settings → Reset → Erase Frost, or uninstall the debug build |
| Without saved icons | Android's app info for Frost → Storage → Clear cache |
| An update | Install the released APK, set it up, then install yours over it. Both must be release builds signed with the same key |
| Someone else's setup | Ask them for a backup file and restore it |

If a reinstalled Frost remembers old settings, that's Android's own backup putting them back. Erase Frost clears them.

## Someone reports a bug

1. Ask for the phone model, Android version, Frost version (Settings → About Frost), and what they did. A screen recording helps the most.
2. Try it on your phone with the same settings. A backup file from them gives you exactly their setup.
3. If it only happens on their phone, it's usually the Android version or the phone maker. Search the code for `SDK_INT` near the problem. Your phone may be taking the other branch.
4. An emulator with their Android version often shows it. It won't show things that Samsung or others changed.
5. When you've fixed it, add a line to [Testing by hand](Dev-Testing.md), so it's checked from now on.

## The build fails

| Message | What to do |
|---|---|
| `SDK location not found` | Create `local.properties` (see [Getting set up](Dev-Getting-Set-Up.md#without-android-studio)), or open the project once in Android Studio |
| `Unresolved reference: something` | The name is misspelled, or was renamed or removed |
| `'when' expression must be exhaustive` | You added a new kind of something. Add a branch for it here too |
| `requires Android Gradle plugin …` or `compileSdk …` | The build tools are out of step: see [Build tools](Dev-New-Android-Versions.md#build-tools) |
| Lint errors | Open `app/build/reports/lint-results-debug.html`. Each one has an explanation |
| Something that makes no sense | **Build → Clean Project**, or delete the `build`, `app/build` and `.gradle` folders and try again |
