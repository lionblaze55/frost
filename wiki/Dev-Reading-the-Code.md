# Reading the code

The words Frost uses, the bits of Kotlin that look odd at first, and a good order to read things in.

## Where to start

Read these four files' opening comments, in this order. Together they explain most of the app:

1. `FrostApp.kt`: what gets created when Frost starts.
2. `Layout.kt`: what a home screen is, as plain data.
3. `HomeView.kt`: how that data becomes something you see.
4. `HomeTouch.kt`: how a finger becomes an action.

After that, only open what you need. No file needs all the others to make sense.

## Words used in the code

| Word | Meaning |
|---|---|
| **item** | Something on the home screen: an app, a folder or a widget (`AppItem`, `FolderItem`, `WidgetItem`) |
| **app key** | How an app is identified everywhere: `package/activity`, plus `#number` for a work app |
| **page** | One screen you can swipe to. Numbered from the left, and Today View counts if it's on. `home0` is the first home page's number |
| **track** | The long strip holding all the pages, which slides sideways |
| **scene** | Everything that gets blurred when a folder, menu or search opens |
| **overlay** | Where folders, menus, search and the widget gallery go, above the scene |
| **tile** | The square of an icon, or the whole rectangle of a widget, without the name |
| **frost** | The blurred copy of the wallpaper, and surfaces painted with it |
| **glyph** | One of Frost's own line icons (`Glyph.kt`) |
| **indicator**, `ind` | The Search button that turns into page dots |
| **sheet** | A panel that slides up from the bottom |
| **inset** | Space taken by Android's status and navigation bars |
| **snapshot** | A saved copy of the layout, for Undo |
| **rebuild** | Making the home screen match the layout and settings again |

## Kotlin that may look odd

**`var pageDots by b(true)`** (in `Prefs.kt`) is a setting. Reading `prefs.pageDots` reads the saved value, and `prefs.pageDots = false` saves it and tells the home screen. `b`, `i`, `f`, `l` and `s` stand for Boolean, Int, Float, Long and String.

**`view.apply { … }`** runs the block "inside" the view, so `text = "Hi"` in there means `view.text = "Hi"`, and gives the view back. Most screens are built from nested `apply` blocks.

**`x?.let { … }`** runs the block only if `x` isn't null, and `x ?: y` means "x, or y if x is null".

**`{ a, b -> … }`** is a function without a name. When the last thing passed to a function is one of these, it goes after the brackets: `Row("Undo", "undo") { … }`.

**`fun View.dp(v: Float)`** adds a function to an existing class. Every view can call `dp(12f)` because of one line in `Ui.kt`.

**`object Glass`** is a class with exactly one instance, used by name: `Glass.on(prefs)`.

**`when`** is like `switch`, but it can also give back a value and check any condition.

**`val (x, y) = geo.cell(c, r)`** takes a pair apart into two variables.

**`0xFF1C1C1E.toInt()`** is a colour. The `.toInt()` is only there because Kotlin sees the number as too big otherwise.

**`home.springTo(Spring.snappy) { translationX(0f) }`** is Frost's own way to animate a view (`Motion.kt`).

## Things that are true everywhere

- **Sizes are in dp, drawing is in pixels.** `dp(12f)` turns 12 dp into pixels. If something is tiny on one phone and huge on another, a `dp()` is missing.
- **Only the main thread touches views.** Slow work (icons, wallpaper, backups, the update check) runs in the background and hands its result back with `main.post { … }` or `runOnUiThread { … }`.
- **Nothing is created while drawing.** `onDraw` can run 120 times a second, so paints and paths are made once and reused.
- **`try { … } catch (_: Exception) {}`** around a call to Android means some phone, somewhere, throws an error there. A launcher that crashes leaves you without a home screen, so Frost would rather carry on.
- **The data comes first, then the view.** Nothing on screen remembers the layout. Change `model.L`, save, and rebuild.

## How files are laid out

Each file starts with a comment saying what it's for and how it works. Longer ones are divided by lines like this, which you can search for:

```kotlin
// ---------------------------------------------------------------- loading screen
```

Android Studio shows the comment for anything you hover over, and **Ctrl+click** (**Cmd+click** on a Mac) jumps to where it's defined. **Alt+F7** lists everywhere it's used, which is the quickest way to see what a change will affect.
