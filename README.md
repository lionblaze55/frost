# Frost Launcher 2.12.2

Frost is a free, open-source home screen for Android with a soft, frosted look. You get a tidy icon grid, a floating dock, folders that zoom open, real widgets and smooth, springy animations. It's written in Kotlin from scratch, with no AndroidX and no WebView. It has no ads and no analytics. The only thing it goes online for is checking GitHub for new versions, and you can turn that off in Settings → Updates.

**Website:** https://lionblaze55.github.io/frost/ · **Wiki:** [how every feature works](wiki/Home.md)

## What it does

- **Home screen.** The grid sizes itself to your screen. You get 4 or 5 columns and as many rows as fit, plus a dock, page dots and a Search button. Pages swipe with a bit of spring, and stretch a little when you hit the end.
- **Icons.** Pick a shape: Smooth (continuous corners), Samsung's One UI squircle, circle, rounded or square. Styles are Default, Dark, Automatic, Tinted and Clear, built from each app's adaptive and themed icon layers.
- **Folders.** Drop one app on another to make a folder. Folders zoom open from their icon, page through when they're full, and show a small 3×3 preview that matches the open folder. Drag apps in and out. To rename one, long-press it and choose Rename, or open it in edit mode and tap the name. When a folder is down to one app, it turns back into that app, in the same spot.
- **Long-press menu.** App shortcuts, Edit Home Screen, Rename, Edit Icon, App Info, Hide App and Delete App. Slide your finger onto a row to pick it, or keep dragging the icon to start rearranging.
- **Edit mode.** Icons jiggle and get a ✕ that hides or deletes an app, or removes a folder or widget. Hold an icon over another spot and things move out of the way. Push an icon against the screen edge to change pages. Undo and redo are there if you change your mind, and empty pages clean themselves up.
- **Widgets.** Use any app's Android widgets on your home screen in three sizes: Small (2×2), Medium (4×2) and Large (4×4). They line up with the icon grid, and icons flow around them. In edit mode, tap **Edit → Add Widget**, pick an app, preview its widgets at their real size and tap **Add Widget**. Resize one by dragging its corner in edit mode, or long-press it and pick a size. Widgets that need setting up open their settings first, and you can get back to them later with **Edit Widget**.
- **Hiding apps.** Hide App takes an app off your home screen and out of App Library and search. Hidden apps wait in a collapsed **Hidden Apps** row at the bottom of App Library (and in Settings → Hidden apps). Unhide one and it goes back on your home screen.
- **Renaming apps.** Long-press an app and choose Rename. The new name shows up everywhere, and you can switch back to the original at any time.
- **App Library.** Swipe past your last page to see every app from A to Z. Accented names sit under their plain letter, and anything else is under # at the end. Tap the search bar to filter (Enter opens the top match), or drag down the letters on the right to jump around. If you'd like the keyboard to open as soon as you arrive, turn on **Open keyboard in App Library** in Settings → Home screen & dock.
- **Today View.** The page to the left of your home screen is yours to fill with widgets, like an RSS reader's feed, Google News or a calendar. Each widget can be **Full Page**, **Large** or **Medium**. Full Page widgets take up the whole screen and the page snaps between them. If a widget has its own list, the list scrolls first and the page moves on once you reach the end. Long-press a widget to resize it, edit it, move it up or down, or remove it. There's an optional search field at the top.
- **Swipe right from Home.** Choose what swiping right from your first page does: show Today View, open an app you pick (your RSS reader, say), or nothing at all.
- **Search and gestures.** By default, swipe up to search and swipe down for notifications, and you can change both. Search finds apps and settings, does quick maths, and searches the web or opens addresses. The search field can sit at the top or bottom.
- **Look.** Choose Frosted (the default), Glass or Flat. You can adjust blur strength and switch it on or off for each surface. On Android 12 and up, whatever's behind folders, menus and search is blurred live.
- **Motion.** Choose Full, Reduced (quick fades) or Off, and set the speed. With Full motion, apps grow out of their icons as they open, and the icons fly back into place when you go home. You can also pick plainer zooms or fades.
- **Badges.** Notification counts or dots, once you give Frost notification access.
- **Icon packs.** Frost works with Nova/ADW-format packs such as Arcticons and most packs on the Play Store. Apps a pack doesn't cover can borrow its background and mask. Long-press any app and choose **Edit Icon** to pick a different icon from any pack you have. Icons are fitted to your chosen shape, unless you'd rather keep each pack's own.
- **Backups.** Pick a folder (phone storage, an SD card or a cloud folder). Frost saves your layout, folders, hidden apps, custom icons and settings there on a schedule, anywhere from every 6 hours to every 30 days, and keeps as many copies as you like (3 to 50). You can restore from that folder or from any backup file, or share one.
- **Clean start.** Frost shows its logo over a blurred copy of your wallpaper until everything is ready, so the home screen never appears half-drawn. If anything ever looks stuck, **Settings → Restart Frost** closes and reopens it, keeping your layout.
- **Native settings.** Settings and pop-ups use your phone's own controls, so on a Samsung they look like the rest of One UI.

## Building it

You'll need JDK 17 or newer and the Android SDK (platform 35). Gradle comes with the project.

```
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew :app:assembleDebug
```

Debug builds install next to the release as `com.frost.launcher.debug`, so you can run both. For signing release builds, the code layout and how to send changes, see [CONTRIBUTING.md](CONTRIBUTING.md), [ARCHITECTURE.md](ARCHITECTURE.md) and [RELEASING.md](RELEASING.md). `scripts/check.sh` builds, lints and checks for common mistakes in one go.

## The website

The website lives in [`docs/`](docs/), and GitHub Pages serves it from there. It has no build step and loads nothing from other servers. [docs/README.md](docs/README.md) explains its files, how to swap in real screenshots and how to preview it locally.

## Good to know

- New and uninstalled apps show up the moment you come back to Frost, even if Android's notice about the change got lost.
- Updating from the old 1.x version works because it's the same app and signing key. 2.0 can't read 1.x's saved layout, though, so your home screen starts fresh.
- Frost tells you when a new version is out, with what's changed. Tap **Download**, open the APK, and it updates in place. **Don't show again** turns the popup off; you can still check from Settings → Updates.
- Frost shows your phone's own wallpaper. To blur it, Frost needs a permission: "All files access" on Android 13 and up (some phones want photo access as well), storage access before that. It's optional and only used for the wallpaper. Without it, frosted surfaces get a plain tint. Live wallpapers can't be blurred.

See [CHANGELOG.md](CHANGELOG.md) for what's changed in each version.

## License

GPL-3.0-or-later. All of Frost's icon shapes and glyphs are original.

## Support

Frost is free and always will be. If it's made your phone a little nicer, you can [buy me a coffee on Ko-fi](https://ko-fi.com/lionblaze55). Thank you!
