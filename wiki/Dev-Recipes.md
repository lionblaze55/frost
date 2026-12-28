# How to change things

Step-by-step recipes for the changes people make most. Each one lists every place that has to change. All paths are in `app/src/main/java/com/frost/launcher/` unless they say otherwise.

**On this page**

- [Before you start](#before-you-start)
- Settings: [change a default](#change-a-settings-default) · [add a switch](#add-a-setting) · [other kinds of row](#other-kinds-of-row) · [add a choice to a setting](#add-a-choice-to-a-setting) · [add a page](#add-a-settings-page) · [rename a saved value](#rename-a-saved-value)
- Look: [text](#change-the-wording) · [colours](#change-colours) · [sizes and spacing](#change-sizes-and-spacing) · [a wallpaper](#add-a-wallpaper) · [an icon shape](#add-an-icon-shape) · [an icon style](#icon-styles) · [a glyph](#add-a-glyph) · [animations](#change-an-animation)
- Behaviour: [a menu row](#add-a-row-to-a-long-press-menu) · [a swipe action](#add-something-a-swipe-can-do) · [search](#add-something-to-search) · [a widget size](#add-a-widget-size) · [app categories](#change-how-apps-are-grouped) · [icon packs](#support-more-icon-packs)
- Bigger things: [save something new in the layout](#save-something-new-in-the-layout) · [add a new kind of screen](#add-a-new-kind-of-screen) · [add a permission](#add-a-permission) · [remove a feature](#remove-a-feature) · [translate Frost](#translate-frost) · [make your own version](#make-your-own-version)

## Before you start

- Run `git status` first. Starting from a clean copy means `git diff` shows exactly what you changed, and `git checkout .` undoes it.
- After any change: run it on the phone, run `scripts/check.sh`, and add a line to `CHANGELOG.md`.
- Files and functions are named, not line numbers, because line numbers move. Search for the name.

---

## Settings

### Change a setting's default

In `Prefs.kt`, change the value in brackets:

```kotlin
var swipeDown by s("notifications") // search, notifications, none
```

The new default applies to everyone who never touched that setting, including people updating. If they should keep the old behaviour, add a step to `Prefs.migrate()` that saves the old value for existing users.

Then change the default in [Settings reference](Settings-Reference.md) and [Saved files and settings](Dev-Files-and-Settings.md#every-setting).

### Add a setting

The example adds a switch that makes notification badges blue.

1. **`Prefs.kt`**: add a line next to related settings, with a comment saying what it does.

   ```kotlin
   var badgeBlue by b(false) // blue badges instead of red
   ```

   The property's name is what gets saved on people's phones, so choose one you can keep.

2. **`SettingsPages.kt`**: add a row to the page it belongs on, here `badgesPage`.

   ```kotlin
   Row.Toggle("Blue badges", null, { p.badgeBlue }) { p.badgeBlue = it },
   ```

   The first text is the name, the second is smaller text under it (or `null`). The first `{ }` reads the setting and the second saves it.

3. **Use it.** In `IconView.kt`, in `dispatchDraw`, before the badge is drawn:

   ```kotlin
   badgeP.color = if (home.prefs.badgeBlue) 0xFF0A84FF.toInt() else 0xFFFF3B30.toInt()
   ```

4. **`LauncherActivity.kt`**: if the home screen should change straight away, add the name to one of the sets in `applyPrefs`:

   | Set | What it redoes |
   |---|---|
   | `iconKeys` | every icon |
   | `packKeys` | the icon pack and every icon |
   | `wallKeys` | the wallpaper and its blurred copies |
   | `layoutKeys` | the layout and everything drawn on it (`"badgeBlue"` goes here) |

   Settings that are only read at the moment they're used, like a gesture or an animation, don't need this step.

5. **`Icons.kt`**: only if it changes how icons themselves look, add it to `looksKey()` too. That list decides whether a saved icon can be reused. Leave it out and people keep seeing old icons.

6. **Docs**: add it to [Settings reference](Settings-Reference.md) and [Saved files and settings](Dev-Files-and-Settings.md#every-setting). `scripts/check.sh` fails if the second one is missing.

Backups, restore and Reset All Settings pick it up by themselves. If it describes this phone rather than the user's taste (a folder, a time), add it to `LOCAL` in `Backup.kt` so it isn't backed up.

### Other kinds of row

All of them are defined at the top of `SettingsActivity.kt`.

```kotlin
// pick one from a list: pairs of saved value and shown text
Row.Choice("Badge size", listOf("small" to "Small", "big" to "Big"), { p.badgeSize }) { p.badgeSize = it }

// a slider from .5 to 2, shown as a percentage
Row.Slider("Badge size", .5f, 2f, { p.badgeScale }, { p.badgeScale = it }, ::pct)

// one of several choices that are all visible
Row.Radio("Small", "Fits more", { p.badgeSize == "small" }) { p.badgeSize = "small" }

// a button; red = true for something destructive
Row.Button("Clear badges") { toast("Done") }

// plain text
Row.Info("Status", "On")
```

To show a row only sometimes, write `if (p.badges) Row.Toggle(…) else null`. If another **switch** on that page makes it appear, also add the page's id to the set in `SettingsActivity.row` (look for `setOf("blur"`), which redraws the page after a switch.

### Add a choice to a setting

Say icons should also open with a new animation called `slide`.

1. Search the whole project for an existing value, in quotes: `"zoom"`. Every place that comes up is a place to look at.
2. Add the choice to the list in `SettingsPages.kt`: `"slide" to "Slide up"`.
3. Handle it where the setting is used, here `HomeView.launch` and `AppRepo.launch`.
4. Add it to the comment in `Prefs.kt`, and to the list in `Prefs.migrate()` if there's one for this setting. Those lists reset any value they don't know, so a new one that's missing would switch itself off at the next start.
5. Update the two settings tables in the docs.

### Add a settings page

1. **`SettingsPages.kt`**: write the page.

   ```kotlin
   /** What this page is for. */
   internal fun SettingsActivity.soundsPage() =
       Page(
           "Sounds",
           listOf(Section("Heading", listOf(Row.Info("Hello", "World")), "Grey text under the section.")),
       )
   ```

2. **`SettingsActivity.kt`**: give it an id in `page()`: `"sounds" -> soundsPage()`.
3. **`SettingsPages.kt`**: link to it from `mainPage` with `nav(…)`. It takes the name, a [glyph](#add-a-glyph), the glyph's colour, the id, and the grey text:

   ```kotlin
   nav("Sounds", "bell", 0xFF2EAD5B.toInt(), "sounds") { "Taps and clicks" },
   ```

4. **`SettingsLinks.kt`**: add `"Sounds" to "sounds"` to `frost`, so search finds it.

To open it from somewhere else: `home.act.openSettings("sounds")`.

### Rename a saved value

Don't, if you can avoid it. The text on screen can change freely without touching the saved value.

If you must, keep understanding the old one. In `Prefs.migrate()`:

```kotlin
if (shape == "squircle") shape = "oneui"
```

It runs at every start and after restoring a backup, so it has to be harmless when there's nothing to do.

---

## Look

### Change the wording

Search the project for the text you see on screen, in quotes. All of it is written directly in the code. Curly apostrophes (`’`) are used in text people see, so search for a part without one.

If the wording is also in the wiki, update it there.

### Change colours

- Frost's own colours, light and dark, are in `Palette` in `Ui.kt`, with a comment on each.
- The Glass look is the four values in `Glass`, also in `Ui.kt`.
- Settings and dialogs take their colours from the phone, so there's nothing to change.
- Anything else is written where it's drawn. Search for the hex code if you know it, or open the file for that part of the screen.

A colour is `0xAARRGGBB`: how solid it is (`FF` fully, `80` half, `00` invisible), then red, green and blue.

### Change sizes and spacing

Everything on the home screen is measured in one place, `Geo.kt`: icon size, gaps between rows and columns, dock height, the Search button and folder width. Each value has a comment. Change it there and the pages, dock, widgets, folders and dragging all follow.

Check a short phone and a tall one (an emulator is good for this), with 5, 6 and 7 rows, and with **Large icons** on.

### Add a wallpaper

In `Wallpapers.kt`, add a `Palette` to the **end** of `palettes`:

```kotlin
Palette(
    "Meadow",
    intArrayOf(0xFF08200F.toInt(), 0xFF123018.toInt()), // the background: top and bottom
    intArrayOf(0xFF3FA34D.toInt(), 0xFF9BD770.toInt(), 0xFF1E6B52.toInt(), 0xFFE3D26F.toInt(), 0xFF2B8A6B.toInt()), // five soft spots
),
```

There must be exactly five spots. Add `true` as a last value for a pale wallpaper. It shows up in Settings by itself.

It has to go at the end because the choice is saved as a number. Adding one in the middle would change other people's wallpapers.

Then add its name to [Wallpapers and appearance](Wallpapers-and-Appearance.md) and [Settings reference](Settings-Reference.md).

### Add an icon shape

1. **`Shapes.kt`**: add it to `names`, as saved name and shown name: `"leaf" to "Leaf"`.
2. **`Shapes.kt`**: add a branch to `path()` that draws its outline in a square of `size` pixels:

   ```kotlin
   "leaf" -> {
       val r = size * .5f
       val s = size * .12f // corners: top left, top right, bottom right, bottom left (each needs two numbers)
       Path().apply { addRoundRect(0f, 0f, size, size, floatArrayOf(r, r, s, s, r, r, s, s), Path.Direction.CW) }
   }
   ```

3. **`Prefs.kt`**: add `"leaf"` to the list of shapes in `migrate()`, or it'll be reset to Smooth at the next start.
4. Update the shape lists in [Icons and icon packs](Icons-and-Icon-Packs.md), [Settings reference](Settings-Reference.md) and [Saved files and settings](Dev-Files-and-Settings.md#every-setting).

The pickers, folders and the Clear style use it by themselves.

### Icon styles

Default, Dark, Tinted and Clear are drawn at the end of `render()` in `Icons.kt`. To add one:

1. **`Icons.kt`**: add a branch to the last `when` in `render()`. This one makes everything grey:

   ```kotlin
   "grey" -> {
       val grey = Paint(p).apply { colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) }) }
       val colour = shaped(s, drawBase)
       val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
       Canvas(b).drawBitmap(colour, 0f, 0f, grey)
       colour.recycle()
       IconBmp(b, false, true)
   }
   ```

   The two values at the end say whether the icon needs a frosted tile behind it (like Clear), and whether it has been cut to the shape.

2. **`Icons.kt`**: icons from an icon pack are handled a little earlier, under `if (fromPack)`. Without a branch there, they fall through to yours.
3. Add the choice in **two** places: `iconsPage` in `SettingsPages.kt`, and the Customize dialog in `Sheets.kt`. Add its name to `styleName()` in `SettingsPages.kt` as well.
4. If your style has a setting of its own, like a strength, add it to `looksKey()` in `Icons.kt` and to `iconKeys` in `LauncherActivity.applyPrefs`.
5. Update the docs, as for a shape.

### Add a glyph

Glyphs are Frost's own line icons. In `Glyph.kt`, add a branch to the big `when`:

```kotlin
"heart" ->
    c.drawPath(
        Path().apply {
            moveTo(12f, 20f)
            cubicTo(2f, 13f, 3f, 5f, 8f, 5f)
            quadTo(11f, 5f, 12f, 8f)
            quadTo(13f, 5f, 16f, 5f)
            cubicTo(21f, 5f, 22f, 13f, 12f, 20f)
        },
        p,
    )
```

You draw on a 24 × 24 grid, and it's scaled to fit. Then use `"heart"` wherever a glyph name goes. A misspelled name draws nothing, without an error.

### Change an animation

- **How springy or slow things feel:** the named springs at the bottom of `Spring` in `Motion.kt`. The first number is roughly how long it takes, in seconds. The second is how much it bounces: 1 is not at all, lower is more.
- **Opening an app and coming home:** `flyOut`, `flyIn` and `flyApply` in `HomeView.kt`.
- **Folders:** `open` and `close` in `FolderView.kt`. **Menus:** `show` and `close` in `MenuView.kt`.
- **Icons jiggling:** `HomeEdit.kt`.

For a new one, use `springTo`, which follows the user's animation settings for you:

```kotlin
view.springTo(Spring.snappy, end = { /* when it's finished */ }) { translationX(0f); alpha(1f) }
```

Always check it with animations set to **Reduced** and **Off**. With Off, `end` still has to run.

---

## Behaviour

### Add a row to a long-press menu

In `MenuView.kt`, at the bottom, pick the menu:

| Function | Menu |
|---|---|
| `forItem` | something on the home screen, in the dock or in a folder (one section each for apps, folders and widgets) |
| `forApp` | an app in App Library or search |
| `editMenu` | the Edit button |

Add a row where you want it to appear:

```kotlin
rows += Row("Copy Name", "pencil") {
    home.context.getSystemService(android.content.ClipboardManager::class.java)
        .setPrimaryClip(android.content.ClipData.newPlainText("app name", app.label))
}
```

`red = true` marks something destructive, and `Row("", gap = true)` is a thick divider. The menu closes by itself before your code runs.

If your row changes the layout, follow this order so Undo works and the change is saved:

```kotlin
home.model.snapshot()   // so Undo can go back
home.model.L.dock.clear()   // the change
home.model.save()
home.rebuild()
```

Then update [Long-press menus](Long-Press-Menus.md). Today View widgets have their own menu, `showMenu` in `TodayPage.kt`.

### Add something a swipe can do

Say swiping up should be able to open Frost Settings.

1. **`SettingsPages.kt`**, `searchPage`: add `"settings" to "Frost Settings"` to the Swipe up list (and Swipe down, if it should be there too).
2. **`SettingsPages.kt`**, `gestureName`: add the same pair, for the text on the first page.
3. **`HomeTouch.kt`**, `up`: find `Mode.GESTURE` and add a branch next to `"library"`:

   ```kotlin
   "settings" -> home.act.openSettings(null)
   ```

4. Update the comment in `Prefs.kt` and the docs: [Search and gestures](Search-and-Gestures.md), and the two settings tables.

A completely new gesture, like a two-finger swipe, is more work: add a `Mode`, choose it in `move`, act on it in `move`, and finish in `up`. The comment at the top of `HomeTouch.kt` explains how the modes fit together. Test every other gesture afterwards, because they share the same code.

### Add something to search

- **A search engine:** one line in `engines` in `SettingsLinks.kt`. What was typed is added to the end of the address.
- **One of Android's settings screens:** one line in `system`, in the same file. If a phone doesn't have that screen, Frost says so.
- **A whole new section of results:** `results()` in `SearchView.kt`. Sections appear in the order they're added. Each is a `header`, a `card` and a `row` per result:

  ```kotlin
  if (q == "hello") {
      header("Greeting")
      val c = card()
      row(c, "Hello!", "Frost", ImageView(context).apply { setImageDrawable(Glyph("snow", 0xFFFFFFFF.toInt())) }, { closeInstant() })
  }
  ```

  Keep it quick: it runs on every letter typed.
- **Better calculator:** `Calc.kt`. Its comment explains how it reads a sum.

### Add a widget size

Sizes are the three lines in `WSize` in `Widgets.kt`, in grid cells. For example, `WIDE(4, 1, "Wide")`.

1. Add the line in order from smallest to largest, because `defaultSize` picks "the next one up".
2. Check `defaultSize` still chooses sensibly.
3. If it's two cells wide, it snaps to the left or right half of the page (`Grid.flow` in `Layout.kt`).

The widget's menu, the gallery and the resize handle offer it by themselves, to widgets that say they fit. Today View has its own heights, in `TodayPage.kt`.

### Change how apps are grouped

`Categories.kt` decides which folder an app goes into when you organize apps into folders, and what a new folder is called. Add words to a category's pattern, separated by `|`. An app goes to the first category that matches, so order matters.

### Support more icon packs

If a pack isn't offered in Settings, it probably announces itself for a launcher Frost doesn't look for. Find the action in the pack's documentation and add it to `ACTIONS` in `IconPacks.kt`.

---

## Bigger things

### Save something new in the layout

The layout is in `Layout.kt`. Say folders should remember a colour.

1. Add it to the class, with a default: `class FolderItem(…, var color: Int = 0)`.
2. Write it in `toJson`: `.put("color", it.color)`.
3. Read it in `fromJson`, with the same default: `j.optInt("color", 0)`. Use `opt…`, never `get…`, because layouts saved by older versions don't have it.
4. Document it in [Saved files and settings](Dev-Files-and-Settings.md#layoutjson).

Undo and backups use the same two functions, so they work by themselves. Test by updating over the previous release with a real layout on the phone.

A new **kind** of item needs more: a class next to `AppItem`, a letter for `t`, and a branch everywhere Kotlin complains that a `when` isn't complete. Those errors are your to-do list.

### Add a new kind of screen

Search (`SearchView.kt`) is a good one to copy. The pattern is:

1. A class that extends `FrameLayout` and takes `home: HomeView`.
2. Open it by adding it to `home.overlay`, and call `home.overlayBackground(1f, "menu")` to blur what's behind.
3. Close it by calling `home.overlayBackground(0f, "menu")` and removing it.
4. In `HomeView.kt`, make **Home**, **Back** and **leaving Frost** close it: `onHomePressed`, `onBack` and `onPaused`. Miss one and people get stuck on your screen.
5. Add it to `modalOpen()`, so touches don't reach the home screen underneath.

For something simple, use a dialog instead: `Dialogs.alert(home, "Title", "Message", listOf(Dialogs.Btn("Cancel"), Dialogs.Btn("OK") { … }))`.

### Add a permission

1. Add a `<uses-permission …>` line to `app/src/main/AndroidManifest.xml`, with a comment saying why.
2. If Android wants the user to agree, ask when they turn the feature on, not at startup, and make sure Frost still works if they say no.
3. Add it to [Privacy and permissions](Privacy-and-Permissions.md).

Think twice about it. Frost asks for very little, and people notice. 2.12 blurred the phone's own wallpaper with a wide file permission, which turned out to be unreliable and was taken out again in 2.13.

Going online is limited to `Updates.kt`. `scripts/check.sh` fails if any other file does it.

### Remove a feature

1. Start from its rows in `SettingsPages.kt` and delete them.
2. Delete its setting in `Prefs.kt`. Now build: every error is a place that used it.
3. Remove its name from `applyPrefs` in `LauncherActivity.kt`, `looksKey()` in `Icons.kt`, and `SettingsLinks.kt`. Those are written as text, so the build doesn't notice them.
4. Leave old saved values alone. An unknown setting on someone's phone does no harm.
5. Remove it from the wiki, the README and the website. `scripts/check.sh` lists docs that mention code that's gone.

### Translate Frost

Frost is in English, with the text written in the code. Translating it means moving that text into Android's language files:

1. In Android Studio, click a text, press **Alt+Enter** and choose **Extract string resource**. It goes into `res/values/strings.xml`.
2. When everything is out, use the Translations Editor to add a language.
3. Remove `SetTextI18n` and `HardcodedText` from the `lint` part of `app/build.gradle.kts`, so new text can't slip in untranslated.

It's a long but simple job, and can be done one file at a time. The app keeps working in between.

### Make your own version

To publish a version of your own, change these so it doesn't clash with Frost:

| What | Where |
|---|---|
| App id (must be unique; this makes it a separate app) | `applicationId` in `app/build.gradle.kts` |
| Name | `android:label` in `AndroidManifest.xml`, and the text in `SettingsPages.kt` |
| Icon and loading-screen logo | `ic_frost.png` and `frost_logo.webp` in `app/src/main/res/drawable-nodpi/`, and `selfIcon` in `Icons.kt` |
| Where it looks for updates | `RELEASES` in `Updates.kt`, or it'll offer people Frost's updates |
| Links | `updatesPage` and `aboutPage` in `SettingsPages.kt` |
| Signing key | your own: see [Releasing](Dev-Releasing.md#signing) |
| Certificate check | `FROST_CERT_SHA256` in `scripts/publish-apk.yml` |
| Website | `docs/` |

Frost is GPL-3.0-or-later, so your version has to stay open source under the same license.
