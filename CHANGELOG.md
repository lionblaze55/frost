# Changelog

## 2.13
- Frost's own wallpapers and the photo option are back, and the blur works with all of them on every phone, with no permission needed. Blurring the phone's own wallpaper turned out to depend too much on the phone.
- Frost no longer asks for "All files access" or access to your photos, and the popups about it are gone.
- **Use system wallpaper** is still there. With it, the dock, folders and menus get a plain tint instead of blur.
- New installs start with Aurora, one of Frost's wallpapers. If you had one of Frost's wallpapers or a photo before 2.12, you'll see Aurora after updating. Pick your wallpaper or photo again in **Settings → Wallpaper**.
- If you started with 2.11.2 or 2.12, you keep your phone's wallpaper, but it isn't blurred any more. Pick a Frost wallpaper or a photo to get the blur back.
- **Dim in dark mode** is back.
- For anyone working on Frost: the code is tidied up and commented throughout, the [wiki](wiki/Home.md) has a new section for developers, and crash reports now show real names. Nothing about how Frost works has changed because of this.

## 2.12.2
- Fixed: on some phones the wallpaper blur never appeared, even with "All files access" on. Those phones also want access to photos before they share the wallpaper, so Frost now asks for that too, but only if the phone won't share it otherwise. Choose **Allow all**. Frost still only reads the wallpaper.
- **Settings → Wallpaper** now says whether the blur is on and, if it isn't, why.
- Fixed: after reinstalling Frost, the popup about wallpaper blur might never appear, because Android's own backup remembered the old answer but not the permission.
- The popup now comes back if you close it by accident, or come back from Android's settings without turning the switch on. **Not Now** still ends it for good.
- Fixed: that popup was skipped if another one was open, such as the question about the default home app.

## 2.12
- Frost can now blur your phone's own wallpaper. The dock, folders, menus, search and widgets all get the frosted look, whatever picture you use.
- This needs a permission, and Frost asks once with a popup. On Android 13 and newer it's called "All files access", because Android has nothing smaller that works. Frost uses it for the wallpaper and nothing else. It's optional: without it you get a plain tint. Live wallpapers can't be blurred.
- Frost's built-in wallpapers and the photo option are gone. Frost now always shows the wallpaper you set on your phone. If you were using one of Frost's wallpapers or a photo, you'll see your phone's wallpaper after updating. To get a photo back, set it as your phone's wallpaper.
- **Settings → Wallpaper** has a **Change wallpaper** button that opens your phone's own wallpaper picker, and Frost follows the change when you go back to the home screen.
- **Dim in dark mode** is gone too, because it only worked with Frost's own wallpapers.
- Fixed: the frosted backing behind widgets didn't update when the wallpaper loaded or the page moved, so it could stay a plain tint or show the wrong part of the wallpaper.

## 2.11.2
- Fixed: with **Use system wallpaper** on, swiping between pages left copies of every icon smeared across the screen. This started in 2.9.
- New installs now start with your phone's own wallpaper. If you already use Frost, your wallpaper stays as it is.

## 2.11.1
Fixes from a full review of the code:
- Touching the screen while a page was still sliding could leave the home screen stuck between two pages. The page now finishes its slide.
- Dragging a tint slider or changing icon settings quickly could save some icons with the wrong look, and they stayed wrong after a restart.
- Portrait photos from the camera could show up sideways as wallpaper.
- Restoring a backup now also resets settings that were at their defaults when the backup was made, and brings back custom app names straight away.
- Update checks now happen once a day while you use Frost, not only when it starts, which for a home screen can be weeks apart. Reset All Settings no longer turns the update popup back on.
- Leaving Settings while Check for updates was still waiting could crash Frost.
- Taps during the loading screen could open apps hidden behind it.
- Undoing a home screen layout reset took two taps on Undo. It now takes one.
- An app's long-press shortcuts update as soon as the app changes them.
- An icon could stay dimmed if the screen turned off while you were pressing it.
- Built-in apps' icons refresh after a system update.
- Choosing a wallpaper photo no longer freezes Settings while it copies, and a failed copy can't damage the current photo.
- Search finds the Updates, Backup & Restore and Notification Badges settings pages.

## 2.11
- **Update checks.** When a new version of Frost is out, a popup tells you what's changed since yours. **Download** opens the new APK in your browser; open it and Frost updates in place, keeping your layout. **Later** closes it, and **Don't show again** turns the popup off for good.
- New **Settings → Updates**: check for updates by hand, see when Frost last checked, and turn the popup on or off.
- Frost now has the internet permission, used only for this. It reads Frost's public release list on GitHub at most every 6 hours, sends nothing about you, and never goes online by itself once the popup is turned off. All of it is in one file, `Updates.kt`.

## 2.10.2
No visible changes. This release makes Frost easier to look after by hand:
- The home screen's code is split into smaller files, each about one thing: paging, touch, edit mode and dragging.
- New TESTING.md: what to check on a phone before each release, and which checks go with which part of the code.
- New ANDROID-UPGRADES.md: what to do each year when a new Android version comes out, and the parts of Frost that depend on it.

## 2.10.1
No visible changes: the code behind the 2.10 speed-ups was made simpler to read and safer to edit. Contributors will find the rules for keeping Frost readable in CONTRIBUTING.md.

## 2.10
A speed pass, mostly for starting up:
- **Faster cold start.** Finished icons are now kept on disk, so after a reboot, an update or Restart Frost the loading screen waits for small images to load instead of every icon being rebuilt. App names are kept too, instead of being read from every installed app each time Frost starts.
- **Photo wallpapers load faster** and use much less memory at startup: Frost keeps a screen-sized copy instead of decoding the full photo every time.
- **Folders, App Library and search draw their icons faster:** small icons are scaled down from the big ones Frost already made, instead of each being built from scratch.
- **Less work when notifications change.** Music, navigation and other ongoing notifications (some update several times a second) no longer make Frost recount every notification, and icons are only redrawn when a badge number actually changes.
- **Installing or updating an app is quicker to show up,** since only that app's name is read again.
- **Swiping between pages does less work with blur off.**
- Fixed: app names now switch language when you change your phone's language.

## 2.9.5
- The rounder shapes from Glass now apply in every material: search fields are capsules (search, App Library, Today View, the widget picker and a folder's name while renaming), and search results and long-press menus have the softer corners. Glass still adds its clear fill and bright edge.

## 2.9.4
- Fixed: pulling down on the home screen to search still showed the old search field in Glass. It now matches, the same as when you tap the Search button.
- New releases are now built, signed and published on GitHub automatically.

## 2.9.3
- Glass now looks the same everywhere. Before, only the dock and the Search button had the clear look and bright edge. Now it also covers home screen widgets, Today View cards, folder icons and Clear-style icons, the open folder, long-press menus, search's field and result cards, and App Library's search bar. Search fields and buttons become rounded capsules in Glass.

## 2.9.2
Performance pass, no visible changes:
- Settings are kept in memory instead of being looked up again for every icon on every frame while you swipe between pages or icons jiggle.
- Drawing an icon no longer creates any temporary objects (the icon shape lookup used to build a new text key each time).
- Looking up an icon builds its cache key from settings worked out once, not a dozen reads per icon (folders do this for nine mini icons each).
- Search no longer recompiles its word-matching pattern for every app on every keystroke.
- App Library sorts faster, and when it's off screen it re-sorts once when the phone is idle, instead of on every change to the home screen.
- Suggestions only sort every app by name when there isn't enough recent use to fill the list.

## 2.9.1
- Fixed: long-pressing an app in search and then closing the menu turned off search's blur, so the home screen showed through over the suggestions. The menu now leaves search's background alone.
- Search results update straight away when you rename, hide or add an app from search's own long-press menu.

## 2.9
- New loading screen: when Frost starts, it shows its logo and a spinner over a blurred copy of your wallpaper until the wallpaper and every icon are ready, then the home screen zooms in, complete. No more icons popping in or things shifting into place. The logo is white on dark wallpapers and black on light ones.
- New **Restart Frost** button at the bottom of Settings: closes Frost and opens it fresh to clear up anything that looks stuck. Your layout and settings are kept.
- App Library's icons are prepared in the background right after startup, so its list never pops in.

## 2.8.4
- Optional widget setup is now only checked on Android 12 and newer, where it exists (no change in behaviour on older phones).
- Calculator results and the animation speed label follow your phone's number format explicitly.
- Under the hood: the dock, wallpaper layer and Search button live in their own file, and the build is lint-clean, with checks to keep it that way.
- Website: loads faster and contacts no other servers (the font is now served from the site itself), is split into separate page, style and script files, and shows a proper preview picture when the link is shared.

## 2.8.3
- Fixed: Undo now works after **Organize apps into folders** or **Reset Home Screen layout**. Entering edit mode used to clear the undo history, so the Edit menu's Undo had nothing to undo.
- New wiki covering every feature and setting, plus guides for developers (architecture, contributing, releasing), a Gradle wrapper, and scripts to check and release builds.

## 2.8.2
- Open folders are wider, so their apps have more space around them, and the small preview on folder icons matches the new spacing.

## 2.8.1
- An open folder's name is now large regular-weight text instead of bold, and so is the rename box in edit mode.

## 2.8
- Settings wording reworked: the default icon shape is now called **Smooth**, the clearer material is **Glass**, and the animation choices describe what they do (Icons fly back into place; App grows from its icon). Your existing choices carry over, including from older backups.
- Website redrawn from Frost's own layout measurements, with the real app icon.

## 2.7.2
- Settings → About has a Support Frost on Ko-fi link.
- Project website in `docs/`.

## 2.7.1
- Folders opened in edit mode can be renamed: the name turns into a text field, and the apps inside jiggle and can be removed, the same as when you enter edit mode with a folder already open.

## 2.7
- Today View holds several widgets in a column, each Full Page, Large or Medium. Full Page widgets fill the screen, and the page snaps between them. A widget's own list scrolls before the page does.
- Long-press a Today widget for its size, Edit Widget, Move Up/Down, Add Widget and Remove Widget.
- Optional search field at the top of Today View (Settings → Home screen & dock → Search on Today View).
- New setting: Swipe right from Home: Today View, open an app, or nothing. Pull right on the first page until it buzzes, then let go, to open the app.
- The widget gallery's Today View mode offers Full Page, Large and Medium.
- A Today widget from 2.6 becomes a Full Page widget.

## 2.6
- Today View holds a full-screen widget from any app (RSS reader, Google News, calendar…), on the same frosted backing as Home Screen widgets. Add one from the empty page; long-press it for Change Widget, Edit Widget and Remove Widget. Widgets that need setting up open their setup first.
- The Today widget is saved with your layout and in backups, and isn't affected by Home Screen undo/redo or reset.
- The widget gallery has a Today View mode: a full-page preview and Add to Today View, with no size choice.

## 2.5.3
- Long-press menu for apps is now **Hide App** and **Delete App** (the same pair as in App Library). The edit-mode ✕ on an app asks whether to hide or delete it. "Remove from Home" is gone: hiding is the one way to take an app off the Home Screen.
- Unhiding an app puts it back on the Home Screen, including Frost's own settings icon.
- App Library:
  - The Home button goes straight home even when the search bar is active, instead of only clearing the search.
  - Back leaves App Library unless you've typed a search.
  - Opening an app from App Library clears the search for next time; with "Open keyboard in App Library" on, the keyboard comes back when you return.
  - Names starting with an accented letter are filed under the plain letter (É under E), and all other names share one # section at the end, instead of a second # section.
  - Search ignores accents.
- Settings: turning App Library on or off shows or hides its keyboard option straight away.

## 2.5.2
- App Library: a jump from the letter strip lands just below the list's soft top edge, the same place rows become clear when you scroll by finger.

## 2.5.1
- App Library: no vibration while jumping through letters. The list no longer scrolls up through the search bar.

## 2.5
- App Library rebuilt: opens straight to an A–Z list with a search field that responds anywhere on the bar, a letter strip on the right, and a collapsed Hidden Apps row at the bottom. Smart categories removed.
- New setting: Open keyboard in App Library.
- Clean-up and speed: removed troubleshooting leftovers and the unused test setup; less work per frame while paging and animating (no repeated layouts, fewer redraws of dock folders and page dots, cached app-name truncation).

## 2.4.x
- Widgets: real Android widgets in Small, Medium and Large, resizable, with Edit Widget. Widgets that need setting up open their setup first, including on Android 14 and later. Widgets accept taps.
- Going-home animation also plays when Frost first starts.
- Folders: every folder page shows its apps; apps on hidden folder pages can't be tapped at the screen edges; a folder left with one app turns back into that app; a folder bumped by a drag returns to its place.
- Empty pages disappear without going through Edit → Done.
- Uninstalled apps leave the Home Screen at once.
- The Android Home gesture no longer opens Frost's search.
- Long-press menus only pick a row you slide your finger onto.
