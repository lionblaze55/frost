# Testing Frost by hand

Frost has no automated tests: almost everything it does is touch, animation, or talking to Android (widgets, other apps, notifications), and those only really show up on a phone. `scripts/check.sh` catches build problems and a few known traps. **This list catches the rest.** Run it on a real phone before every release.

## Which tests to run

- **Every release:** the [quick check](#quick-check-10-minutes) below, about 10 minutes.
- **When you changed an area:** the quick check, plus that area's full section. The [table at the end](#what-to-test-for-what-you-changed) says which sections go with which files.
- **Before a big release or after a new Android version:** everything, on at least two phones if you can: your own, and one other brand or an older Android (Frost supports Android 8 and up; an emulator is fine for the older one).

## Before you start

1. **Back up your own layout first:** Settings → Backup & restore → Back up now. Testing Reset and Restore will change it.
2. Install the new APK **over** the previous release, without uninstalling, so you also test that the update keeps everything.
3. Have a few things on your home screen to test with: two or more pages, a folder, a widget, and something in the dock.

Tick each box as you go. Anything that fails: note the phone, Android version and steps, and fix it or open an issue before releasing.

## Quick check (10 minutes)

- [ ] The update installs over the previous version, and your layout, wallpaper and settings are all still there.
- [ ] Starting up shows the loading screen (logo over your blurred wallpaper), then the home screen zooms in complete: no icons popping in.
- [ ] Swipe between all pages, both ways. Taps work on **every** page, not just the first.
- [ ] Open an app from a page, from the dock and from a folder; press Home to come back. The going-home animation plays, and nothing is left floating.
- [ ] Long-press an app: the menu opens. Slide onto a row and lift: it runs.
- [ ] Long-press empty space: edit mode. Drag an icon to another spot, and onto another page by holding it at the edge. Tap Done: it stays.
- [ ] Pull down on the home screen (search, or notifications, whichever your setting says). Type an app's name and open it.
- [ ] Swipe to App Library, scroll, and open an app.
- [ ] Settings opens, a setting changes the home screen straight away, and **Restart Frost** brings it back looking the same.

## Full check

### Home screen and pages
- [ ] Icons, names and the dock line up with the grid; nothing overlaps the status bar or the gesture bar.
- [ ] Swiping past the first or last page pulls with resistance and springs back.
- [ ] Flick to another page and tap the screen while it's still sliding: the page finishes its slide, and never stops halfway.
- [ ] A fast fling turns exactly one page.
- [ ] Page dots appear while paging and turn back into the Search button about a second after.
- [ ] With Swipe right from Home set to Open an app, pulling right from the first page opens that app.

### Opening apps and coming back
- [ ] Each choice under Settings → Animations → Opening apps works: the two "App grows from its icon" options, Fade, Android default and None.
- [ ] Home from an app plays the going-home animation; Home while already home goes to the first page.
- [ ] Back closes things in order: a dialog, the menu, search, the folder, edit mode, App Library's search, then goes to the first page.
- [ ] Opening an app while a folder, menu or search is open leaves nothing behind when you come back.

### Edit mode and dragging
- [ ] Icons jiggle smoothly (no stutter), and delete badges appear on apps, folders and widgets.
- [ ] Drag within a page, onto another page, into the dock and out of the dock. Other icons move out of the way.
- [ ] A full page pushes its last icon onto the next page, and gets it back when room opens up again.
- [ ] Hold an app over another app: a folder is made and opens. Hold an app over a folder: it joins.
- [ ] Drag an app out of an open folder: the folder closes and you keep dragging on the page.
- [ ] Edit menu: Undo and Redo step through your changes; Add Widget opens the widget gallery.
- [ ] Leaving edit mode removes empty pages and keeps you on the same page.
- [ ] Press Home, or open an app, in the middle of a drag: nothing stays floating over the pages.

### Folders
- [ ] Opens from its icon with the blurred background; closes by tapping outside or pressing Back.
- [ ] Rename it in edit mode; the name keeps its normal (not bold) weight.
- [ ] A folder with more apps than one page swipes between its pages.
- [ ] Removing the last app but one turns the folder back into a plain app.

### Widgets
- [ ] Add a widget from the edit menu; one that needs setting up shows its setup screen first.
- [ ] Widgets can be tapped and scrolled, and a horizontal swipe on one still turns the page.
- [ ] Long-press a widget: its menu opens. In edit mode, the resize handle snaps between sizes.
- [ ] Tapping a jiggling widget that has settings opens them.
- [ ] Widgets survive Restart Frost and a phone restart.

### Today View
- [ ] Set Swipe right from Home to Today View; swiping right from the first page shows it.
- [ ] Add, reorder and remove its widgets; its search field opens search.
- [ ] "Hide This Page" hides it.

### App Library
- [ ] Every app is listed, under the right letter, with names in the right order (accents sorted sensibly).
- [ ] The search field filters as you type, with the keyboard setting respected.
- [ ] Long-press an app here: its menu works, including adding it to the home screen.
- [ ] Swiping back from App Library to the pages works, including from the middle of its list.

### Search and gestures
- [ ] Each swipe-down and swipe-up action in Settings works: search, notifications, App Library, none.
- [ ] A swipe up from the very bottom edge goes to Android's recents, and never opens search.
- [ ] Search finds apps by their custom names, settings, sums (try `12*7`) and offers a web search.
- [ ] Long-press an app in search, then tap outside: search keeps its blur (2.9.1 bug).

### Long-press menus
- [ ] App shortcuts appear for apps that have them (try a browser or messaging app).
- [ ] Rename, Hide App, Edit Icon, App Info, Delete App, Remove Folder and Remove Widget all do what they say.
- [ ] Menus open on the correct side near the screen edges and never go off screen.

### Appearance
- [ ] Switch between Frosted, Glass and Flat: the dock, folders, widgets, menus, search and App Library all change together.
- [ ] Search fields are capsules in every material.
- [ ] Light, dark and automatic themes all work; turning on the phone's dark mode switches Frost when set to automatic.
- [ ] Restart Frost and swipe between pages: icons move cleanly, with no trails or copies left behind.
- [ ] On a fresh install (or after Erase Frost with the permission turned off), the "Blur Your Wallpaper?" popup shows once on the home screen, after the question about the default home app. Not Now leaves a plain tint, and the popup doesn't come back.
- [ ] Settings → Wallpaper → Allow wallpaper blur, then go home: the dock, folders, menus and search are blurred and line up with the wallpaper. Take the permission away: they go back to a tint.
- [ ] On a phone that refuses the wallpaper without photo access, going home after turning on All files access shows "One More Permission". Allow all: the blur appears.
- [ ] Settings → Wallpaper → Change wallpaper opens the phone's wallpaper picker. Set another one and go home: the blur follows.
- [ ] Put a widget with a see-through background on the home screen, then Restart Frost and swipe between pages: its backing is blurred and lines up with the wallpaper the whole way.
- [ ] Set a live wallpaper with the permission allowed: surfaces are tinted, not a blur of some other picture.
- [ ] With blur turned off, nothing looks broken and paging is smooth.

### Icons
- [ ] Each icon shape and style applies to every icon, including in folders, App Library and search.
- [ ] Choose an icon pack: mapped icons change; with Theme other apps on, the others match.
- [ ] Change one app's icon from its menu; reset it.
- [ ] Drag the tint slider back and forth quickly, then stop: every icon ends up the same tint, also after Restart Frost.
- [ ] After changing icon settings, Restart Frost: icons come back with the new look (not a cached old one).

### Badges
- [ ] With notification access granted, a new notification shows a badge; dismissing it removes the badge.
- [ ] Music or navigation notifications don't add badges.

### Hiding and renaming
- [ ] A hidden app disappears from the pages, App Library and search, and comes back when unhidden.
- [ ] A renamed app shows its new name everywhere, and search finds it by that name.

### Installing and removing apps
- [ ] Install an app: it appears in App Library (and on the home screen if that setting is on).
- [ ] Update an app: its icon and name stay right.
- [ ] Uninstall an app that's on a page, in a folder and in the dock: it disappears from all three, and a widget from it is removed.
- [ ] Change the phone's language: app names switch to the new language.

### Backup, restore and reset
- [ ] Back up now, change some settings that were still at their defaults, then Restore: they go back too.
- [ ] Back up now, change things, then Restore: everything comes back, including icon settings.
- [ ] Reset All Settings keeps the layout; Reset Home Screen Layout keeps the settings and can be undone from the Edit menu; Reset Icons and Names puts back the original icons and names.

### Updates
Easiest to test with an older version installed (an older APK from GitHub's releases page), since the newest one has nothing to offer.
- [ ] With "Tell me about new versions" on, opening Frost shows the update popup with what changed in every newer version.
- [ ] **Download** opens the new APK in the browser; installing it keeps your layout and settings.
- [ ] **Later** closes it; it doesn't come back until the next check (a day or more later).
- [ ] **Don't show again** turns the setting off, and the popup stops appearing, even after Restart Frost.
- [ ] Settings → Updates → **Check for updates** still works with the setting off, and says "up to date" on the newest version.
- [ ] With no connection, Check for updates says it couldn't reach GitHub, and nothing else breaks.

### Startup and speed
- [ ] Restart Frost twice in a row: the second start is quick (the caches are being used).
- [ ] Swipe between pages and jiggle in edit mode: smooth, no stutters.
- [ ] Clear Frost's cache in Android's app settings, then open Frost: it rebuilds icons and nothing is lost.

## What to test for what you changed

| If you changed… | Run the quick check, plus… |
|---|---|
| `HomeTouch.kt` | Home screen and pages, Opening apps, Edit mode, Widgets, Search and gestures |
| `HomePaging.kt` | Home screen and pages, Today View, App Library |
| `HomeEdit.kt`, `HomeDrag.kt` | Edit mode and dragging, Folders, Widgets |
| `HomeView.kt` | Home screen and pages, Opening apps, Startup and speed |
| `FolderView.kt` | Folders, Edit mode and dragging |
| `MenuView.kt`, `Dialogs.kt` | Long-press menus, Hiding and renaming |
| `SearchView.kt` | Search and gestures |
| `LibraryPage.kt` | App Library |
| `TodayPage.kt`, `Widgets.kt`, `WidgetPicker.kt` | Widgets, Today View |
| `Icons.kt`, `IconPacks.kt`, `Shapes` | Icons, Startup and speed |
| `Wallpapers.kt`, `HomeChrome.kt`, `Glass` in `Ui.kt` | Appearance, Startup and speed |
| `AppRepo.kt` | Installing and removing apps, Hiding and renaming, App Library |
| `Model.kt` | Edit mode and dragging, Backup, restore and reset |
| `Prefs.kt`, `SettingsActivity.kt` | the settings you touched, Backup, restore and reset |
| `LauncherActivity.kt` | Opening apps and coming back, Widgets, Badges |
| `Backup.kt` | Backup, restore and reset |
| `Updates.kt` | Updates |
