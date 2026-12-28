# How Frost is built

A map of the code for anyone changing it. New to it? Start with [Reading the code](Dev-Reading-the-Code.md). To make a particular change, see [How to change things](Dev-Recipes.md). For what the app does, see the [wiki](Home.md). To check a change by hand, see [Testing by hand](Dev-Testing.md); for keeping up with new Android versions, [New Android versions](Dev-New-Android-Versions.md).

## Ground rules

- **Plain Android and Kotlin only.** No AndroidX, no third-party libraries, no WebView. Everything is drawn with standard Views and Canvas. That keeps the APK under 300 KB and startup instant.
- **Online for update checks only.** Frost has the internet permission so it can read its release list on GitHub (`Updates.kt`), and nothing else goes online: web searches hand off to the browser. `scripts/check.sh` fails if network code appears in any other file.
- **Smooth first.** Nothing allocates in `onDraw` or per animation frame. Lint's `DrawAllocation` count must stay at 0.
- **Settings and dialogs use the phone's own controls** (Switch, SeekBar, AlertDialog), so they match the system.
- **Original artwork only.** Icon shapes, glyphs and wallpapers are drawn in code. No third-party assets or other platforms' product names in the app, docs or website.

## Where things live

All code is in `app/src/main/java/com/frost/launcher/`.

| File | Responsibility |
|---|---|
| `FrostApp.kt` | What's created once when Frost starts and shared by every screen: settings, installed apps, the layout, icons, wallpaper, widgets |
| `LauncherActivity.kt` | The home activity: window setup, Home/Back, resume, settings and app-change listeners, the widget bind/setup flow |
| `HomeView.kt` | The whole home screen: the view tree, laying out pages and the dock, the loading screen, the blur behind overlays, the app-open and going-home animations. Its helpers below each live in their own file |
| `HomePaging.kt` | Which page is showing (`cur`, `pos`) and the spring that moves between pages |
| `HomeTouch.kt` | What each finger gesture means: who gets a touch, the gesture state machine, long-press, tap, and what's under a finger |
| `HomeEdit.kt` | Edit mode: jiggling icons and the Edit / Done bar |
| `HomeDrag.kt` | Drag and drop: moving items, making folders, turning pages at the edge, pushing items onto the next page |
| `HomeChrome.kt` | What HomeView draws but doesn't lay out: the wallpaper layer (`WallView`), the dock's frosted background (`DockView`), the Search button and page dots (`Indicator`), and the loading screen (`LoadingView`) |
| `Updates.kt` | Checking GitHub for a newer release, and the update popup (Settings → Updates). The only code that goes online |
| `Restart.kt` | Settings → Restart Frost, and the tiny helper activity that relaunches Frost from its own process |
| `IconView.kt` | One item on the home screen: app icon, folder tile or hosted widget, with its name, badge, delete badge and resize handle |
| `FolderView.kt` | An open folder: the panel, its pages, the name field in edit mode |
| `MenuView.kt` | Long-press menus for apps, folders, widgets and the Edit menu |
| `SearchView.kt` | The search screen and its result sections |
| `SettingsLinks.kt` | What search can jump to: Frost's settings pages, Android's settings screens, and the web search engines |
| `Calc.kt` | The calculator in search |
| `LibraryPage.kt` | App Library: the A–Z list, search field, letter strip and Hidden Apps row |
| `TodayPage.kt` | Today View: the widget column, snapping, nested scrolling, its menu |
| `WidgetPicker.kt` | The widget gallery sheet (home screen and Today View modes) |
| `Widgets.kt` | The AppWidgetHost: creating, sizing and deleting hosted widgets; `WSize` |
| `Layout.kt` | What a home screen is, as data: the `Item` types, `Layout` (and its JSON), and `Grid` (which spot each item gets) |
| `Model.kt` | The layout and everything that changes it: loading, saving, syncing with installed apps, undo, folders, hiding |
| `Categories.kt` | Which category an app belongs to, for making and naming folders |
| `Geo.kt` | All home screen measurements in pixels, from the screen size and settings |
| `AppRepo.kt` | Installed apps (all profiles) via LauncherApps, launching with animations, change tracking |
| `Icons.kt` | Building icon bitmaps in the chosen shape and style, off the main thread, with a cache |
| `Shapes.kt` | The icon shapes |
| `IconPacks.kt`, `IconPicker.kt` | ADW/Nova icon pack loading and the Edit Icon picker |
| `Wallpapers.kt` | Generated wallpapers, photos, the system wallpaper, and the pre-blurred copies frosted surfaces are drawn from |
| `Motion.kt` | `Spring` (interpolator), `PhysicsSpring` (velocity-aware, for paging), `springTo`, `animateValue`, and the motion settings |
| `Prefs.kt` | Every setting, as SharedPreferences-backed properties that notify listeners on change |
| `SettingsPages.kt` | What's on every page of Frost Settings, one function per page |
| `SettingsActivity.kt` | How a settings page is drawn: the kinds of row, dialogs, picking files. One activity per page, built from stock widgets |
| `Dialogs.kt` | Native dialogs for hide, delete, remove and rename |
| `Sheets.kt` | The Customize dialog from the Edit menu |
| `BadgeService.kt` | Counting notifications for badges |
| `Backup.kt` | Backup JSON, the backup folder (Storage Access Framework), scheduled backups (`BackupJob`) |
| `Ui.kt` | Shared helpers: dp, fonts, colours (`Palette`), the Glass look (`Glass`), rounded backgrounds, haptics |
| `Glyph.kt` | Frost's own line icons |

### How the pieces fit together

```
FrostApp            made once, shared by everything
 ├─ Prefs           settings
 ├─ AppRepo         installed apps
 ├─ Model           the layout (pages, dock, folders, hidden apps)
 ├─ Icons           icon pictures
 ├─ Wallpapers      the wallpaper and its blurred copies
 └─ Widgets         Android widgets

LauncherActivity    the home screen's window
 └─ HomeView        everything you see on it
     ├─ HomeTouch ─── a finger ──► HomePaging, HomeDrag, HomeEdit, menus, search
     ├─ TodayPage, home pages (IconView for each item), LibraryPage
     ├─ DockView, Indicator
     └─ overlay: FolderView, MenuView, SearchView, WidgetPicker

SettingsActivity    Frost Settings, writes to Prefs ──► LauncherActivity.applyPrefs redraws
```

Two rules explain most of the traffic. A change to the layout goes **Model → save → `HomeView.rebuild`**. A change to a setting goes **Prefs → `applyPrefs` → whatever needs redoing**.

## Startup

1. `FrostApp.onCreate` makes the singletons: `Prefs`, `AppRepo` (loads installed apps), `Model` (loads `layout.json`, then syncs with installed apps), `Icons`, `Wallpapers`, `Widgets`, and schedules backups.
2. `LauncherActivity.onCreate` makes the `HomeView` and sets up the window.
3. `HomeView` starts with `LoadingView` on top: the logo and a spinner over the blurred wallpaper copy saved last time (`Wallpapers.loadingBackdrop`). The window's own background is black, so no frame is ever blank or half-drawn. `LauncherActivity.onCreate` still marks the window as translucent (`setFormat`), because it turns see-through later: without that, Android never clears old frames and they smear over the system wallpaper.
4. `HomeView.onSizeChanged` loads the wallpaper for the real screen size and calls `rebuild()`, which requests every icon.
5. When the layout is built, the wallpaper has finished, and `Icons` reports that no icon is still being drawn (`Icons.busy` / `Icons.onIdle`), `HomeView.reveal()` fades the loading screen, makes the window transparent, and plays the intro (the going-home animation). A 6-second timeout reveals the home screen anyway if something never finishes.
6. Afterwards, App Library's icons are drawn in the background so its list never pops in.

**Restarting:** `Restart.now` saves, starts `RestartActivity` in a separate `:restart` process and exits. The helper relaunches the home screen and exits too. `FrostApp.onCreate` does nothing in that helper process.

## The layout model

`Model.L` (a `Layout`) is the single source of truth: `pages` (lists of items in reading order), `dock`, `hidden` app keys, `known` app keys (to spot new installs) and `today` (Today View's widgets). Items are `AppItem` (an app key), `FolderItem` (name and app keys) and `WidgetItem` (widget id, provider, size in cells).

**Placement** is computed, not stored: `Grid.flow` walks a page's items in order and gives each the first spot it fits. Apps and folders take one cell; widgets take a w×h block, and two-wide ones snap to the left or right half. A page holds whatever fits (`Grid.fits`); overflow cascades to the next page (`Model.cascade`).

**Changing the layout:**

```kotlin
model.snapshot()          // only if the user should be able to undo it
model.L.pages[0].add(...) // change the model
model.save()              // atomic write of layout.json
home.rebuild()            // or layoutPage(pi, animate = true) to spring icons into place
```

**App keys** are `"package/activity"`, plus `"#serial"` for another profile (work apps). Custom names and icons are stored in `Prefs` by app key.

The file itself is described in [Saved files and settings](Dev-Files-and-Settings.md#layoutjson).

**Compatibility:** `layout.json` must keep loading across versions. Add new fields with defaults in `Layout.fromJson`, and never rename existing ones (2.7 reads 2.6's single `today` widget, for example).

## Settings

`Prefs` properties are named after their SharedPreferences keys. Writing one calls every listener with the key. `LauncherActivity.onPref` batches bursts (a slider sends many values a second) and `applyPrefs` decides what to refresh: icons, wallpaper, or a full `rebuild()`. The steps are in [Add a setting](Dev-Recipes.md#add-a-setting), and every setting is listed in [Saved files and settings](Dev-Files-and-Settings.md#every-setting).

**Settings are held in memory.** Each `Prefs` property reads SharedPreferences once, then keeps the value until anything writes to the file (a listener on the file bumps a counter, `Prefs.generation`). Writing through the properties keeps this right automatically. Code that writes to `prefs.sp` directly for bulk changes (restore, reset, erase) must call `prefs.dropCaches()` straight after, before reading any setting again.

**Renaming a stored value** (like the 2.8 shape and animation renames) needs a step in `Prefs.migrate()`, which runs on start and after restoring a backup, so existing users and old backups keep working.

## Drawing and blur

- **Frosted surfaces** (dock, folder icons, widget backings, Today View cards) draw a pre-blurred, quarter-size copy of the wallpaper through their own outline, offset by where they sit on screen (`Wallpapers.drawFrost`). That's why they call `invalidate` while pages move.
- **Behind overlays** (open folders, menus, search), Android 12+ blurs the whole `scene` live with `RenderEffect`. Older versions cross-fade the wallpaper to its blurred copy. See `HomeView.overlayBackground`.
- **The system wallpaper** isn't read, so with it frosted surfaces are just a tint. Reading it takes "All files access", plus photo access on some phones. 2.12 tried that and it was unreliable. Android 12's window blur (`setBackgroundBlurRadius`) is no way around it, because Samsung phones have it turned off.
- Paints, Paths and Rects used while drawing are fields, reused every frame.

## Touch

All touch handling is in `HomeTouch.kt`. `intercept` decides who owns each gesture (its comment lists the cases). Then `down` / `move` / `up` run a small state machine: a gesture starts in `Mode.NONE` and picks exactly one mode (PAGE, PULL, DRAG, MENU, FPAGE, GESTURE, RESIZE, IGNORE) once it passes the touch slop. The modes hand off to the other helpers: PAGE to `HomePaging`, DRAG to `HomeDrag`. To add a gesture: add a mode, pick it in `move`, drive it in `move` and finish it in `up`.

Two traps that have caused real bugs:

- **A view only gets touches inside its own bounds.** The track that holds all the pages is as wide as all of them together (not one screen wide), and so is a folder's page strip. Otherwise taps on any page but the first never arrive.
- **Widgets need their own touches.** On home pages HomeView lets a widget have the touch but keeps watching, taking it back for a horizontal swipe or a long press.

## Animations

- Use `springTo(spring, end = { … }) { translationX(…) }` for view animations. **An end action must be attached before `start()`**: `ViewPropertyAnimator` can finish a short animation before a later `withEndAction` is registered, and the action never runs. `scripts/check.sh` looks for this.
- Page swipes use `PhysicsSpring`, which carries the fling velocity.
- Everything respects `Motion`: `Motion.off` (instant), `Motion.reduce` (fades), and `Motion.d(ms)` for durations scaled by the speed setting.
- The edit-mode jiggle runs off the frame clock, not wall time, and allocates nothing per frame.

## Caches that survive a restart

Three things are expensive to work out and rarely change, so Frost keeps them between runs. Each one is keyed by everything that changes the result, so a stale entry can't be served. **If you add anything that changes how one of these looks, add it to that key.**

| What | Where | Key | Saves |
|---|---|---|---|
| App names | `filesDir/labels.tsv` (`AppRepo`) | app version; the file's header holds the language and system build | opening every app's resources at each start and each install |
| Finished icons | `cacheDir/icons/*.png` (`Icons`) | the same key as the in-memory cache, hashed: the app and its version, the size, and `Icons.looksKey()` (every icon setting, icon packs and their versions, density, night mode) | rebuilding every icon on a cold start; trimmed to 12 MB, least recently used first |
| Photo wallpaper at screen size | `cacheDir/wall-W-H-….jpg` (`Wallpapers.photoAtScreenSize`) | screen size, the photo's time and size | decoding a full-size photo at each start |

In memory, `Icons` also makes smaller sizes of an icon by scaling down a larger one it already has (folder minis, App Library, search), instead of building each size from scratch. Grey placeholder icons (Android didn't hand over the real one) are never saved.

## Widgets

`LauncherActivity.addWidget` allocates an id, asks Android for bind permission if needed, then opens the widget's own setup screen if it has one. Two Android quirks are handled there:

- **Android 14+ drops setup screens** opened from a launcher unless the launch is marked as user-initiated (`userLaunch()`). If the screen still doesn't open, Frost opens it directly (`openConfigDirect`).
- **Setup results lie.** Android often reports "cancelled" after a setup screen opens in its own task. So the widget is placed on the next resume as long as Android still has it bound (`awaitingConfig`).

Widget views belong to an activity, so they're recreated with the activity (`Widgets.dropViews`). Widgets whose app is gone are dropped in `HomeView.pruneWidgets`.

## Installed apps

`AppRepo` listens to LauncherApps callbacks, and on every resume also asks `PackageManager.getChangedPackages` whether anything changed while Frost wasn't listening. That's how uninstalls show up instantly. `Model.sync` then adds or removes apps in the layout.

## Backups

A backup is one JSON file: the saved layout plus every setting with its type, except phone-specific ones (`Backup.LOCAL`). Restore writes the settings back, drops `Prefs`' in-memory values, runs `Prefs.migrate()`, then loads and syncs the layout. Widget ids only mean something on the phone that created them, so restored widgets survive only on that phone.

## Checking your work

- `scripts/check.sh`: build, lint, the checks above, and whether the docs still match the code (`scripts/check-docs.sh`). Lint is kept at **zero warnings**, so a new one stands out. When a warning is deliberate, suppress it at that spot with a comment saying why (`@SuppressLint("…")  // reason`), or in the `lint` block of `app/build.gradle.kts` if it's project-wide.
- CI (`.github/workflows/build.yml`) builds and lints every push and pull request, and keeps the debug APK as a download.
- `scripts/format.sh` lays out the code the same way everywhere, using the width in `.editorconfig`.
- There's no automated UI test suite, so test on a real phone with [Testing by hand](Dev-Testing.md).
