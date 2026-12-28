# Saved files and settings

Everything Frost keeps on the phone, and every setting by its saved name. Useful when you add one, read a backup, or work out why something came back the way it did.

## Files

They're in the app's private folder, `/data/data/com.frost.launcher/` (or `com.frost.launcher.debug`). In Android Studio, **View → Tool Windows → Device Explorer** shows them for the debug build.

| File | What's in it | Written by | If it's deleted |
|---|---|---|---|
| `files/layout.json` | Pages, dock, folders, widgets, hidden apps | `Model.save` | Frost starts with a new default layout |
| `files/usage.json` | How often each app was opened, for search suggestions | `Model.saveUsage` | Suggestions start over |
| `files/labels.tsv` | App names, so they don't have to be read again | `AppRepo.saveLabels` | Rebuilt at the next start |
| `files/wallpaper.jpg` | The photo you chose as wallpaper | `Wallpapers.savePhoto` | Falls back to a Frost wallpaper |
| `shared_prefs/frost.xml` | Every setting, custom names and custom icons | `Prefs` | Everything goes back to its default |
| `cache/icons/` | Finished icons | `Icons` | Rebuilt as needed |
| `cache/wall-*.jpg` | The photo wallpaper at screen size | `Wallpapers` | Rebuilt at the next start |
| `files/loading-light.jpg` or `files/loading-dark.jpg` | The blurred picture for the loading screen; the name says which logo colour goes on it | `Wallpapers.saveLoadingBackdrop` | The next start is plain behind the logo |

Files that matter are written to a `.tmp` file first and then renamed, so a crash halfway through can't leave a broken one.

## layout.json

```json
{
  "pages": [
    [
      { "t": "a", "k": "com.android.chrome/com.google.android.apps.chrome.Main" },
      { "t": "f", "id": "f:1a2b3c4d", "name": "Games", "apps": ["…", "…"] },
      { "t": "w", "wid": 42, "p": "com.example/.ClockWidget", "w": 4, "h": 2 }
    ]
  ],
  "dock": [ { "t": "a", "k": "…" } ],
  "hidden": ["…"],
  "known": ["…"],
  "todayList": [ { "t": "w", "wid": 43, "p": "…", "w": 4, "h": 0 } ]
}
```

- `t` is the kind of item: `a` an app, `f` a folder, `w` a widget.
- `k` and the entries in `apps`, `hidden` and `known` are [app keys](Dev-Reading-the-Code.md#words-used-in-the-code).
- `wid` is the number Android gave the widget. It means nothing on another phone.
- `known` lists every app Frost has seen, which is how it notices new ones.
- In `todayList`, `h` is the height: 0 = full page, 4 = large, 2 = medium.
- There are no positions. Items are placed in order, each in the first spot it fits (`Grid.flow`).

## Backups

A backup is one file, `Frost backup 2026-01-31 093000.json`:

```json
{
  "frost": 2,
  "version": "2.13",
  "time": 1767200000000,
  "layout": { "…": "the same as layout.json" },
  "settings": { "cols": 4, "material": "glass" },
  "types": { "cols": "i", "material": "s" }
}
```

`types` says what kind each setting is: `b` Boolean, `i` Int, `l` Long, `f` Float, `s` String. Only settings that were changed from their default are in there. `Backup.LOCAL` lists the ones that stay on the phone.

**Old files must keep working.** People restore backups from years ago. So never rename a field or a saved value without handling the old one, in `Layout.fromJson` for the layout and `Prefs.migrate` for settings.

## Every setting

The names are the properties in `Prefs.kt`, which are also the names in the saved file. What each one does for the user is in the [Settings reference](Settings-Reference.md).

| Setting | Default | Values |
|---|---|---|
| **Home screen** | | |
| `cols` | 4 | 4 or 5 |
| `rows` | 6 | 5, 6 or 7 |
| `iconScale` | 1.0 | 0.8 to 1.2 |
| `labels` | on | names under icons |
| `large` | off | bigger icons without names |
| `dockCount` | 4 | 4, 5 or 6 |
| `showDock` | on | |
| `searchPill` | on | the Search button |
| `pageDots` | on | |
| `newApps` | `home` | `home`, `library` |
| `today` | on | Today View. Set it with `setRightMode` |
| `todaySearch` | on | |
| `swipeRight` | empty | `today`, `app`, `none`. Read it with `rightMode` |
| `rightApp` | empty | an app key |
| `library` | on | App Library |
| `libKeyboard` | off | |
| `askedDefault` | off | the "make Frost your home screen" question was asked |
| **Icons** | | |
| `shape` | `smooth` | `smooth`, `oneui`, `circle`, `rounded`, `square` |
| `iconStyle` | `default` | `default`, `dark`, `auto`, `tinted`, `clear` |
| `wrapLegacy` | on | |
| `tintHue` | 212 | 0 to 360 |
| `tintSat` | 70 | 0 to 100 |
| `tintLight` | off | |
| `iconPack` | empty | a package name |
| `packShape` | on | |
| `packUnthemed` | on | |
| `badges` | on | |
| `badgeDot` | off | |
| `iconOverrides` | | JSON: app key → pack and icon name, joined by a vertical bar |
| `labelOverrides` | | JSON: app key → name |
| **Look** | | |
| `theme` | `auto` | `auto`, `light`, `dark` |
| `material` | `frost` | `frost`, `glass`, `flat` |
| `blur` | on | |
| `blurAmt` | 1.0 | 0.3 to 2 |
| `bgBlur` | 1.0 | 0 to 2 |
| `bgDim` | 1.0 | 0 to 2.5 |
| `bDock`, `bFolders`, `bPanels`, `bMenus`, `bSearch`, `bLibrary` | on | which surfaces are blurred |
| `wallType` | `builtin` | `builtin`, `photo`, `system` |
| `wallId` | 0 | position in `Wallpapers.palettes` |
| `dimWall` | on | |
| **Motion** | | |
| `anim` | `full` | `full`, `reduce`, `off` |
| `animSpeed` | 1.0 | 0.5 to 2 |
| `launchAnim` | `grow` | `grow`, `zoom`, `fade`, `system`, `none` |
| `homeAnim` | `fly` | `fly`, `zoom`, `fade`, `none` |
| `jiggle` | on | |
| `haptics` | on | |
| **Search and gestures** | | |
| `swipeDown` | `notifications` | `search`, `notifications`, `none` |
| `swipeUp` | `search` | `search`, `library`, `notifications`, `none` |
| `searchPos` | `top` | `top`, `bottom` |
| `engine` | `google` | a key of `SettingsLinks.engines` |
| `searchApps`, `searchSettings`, `searchCalc`, `searchWeb` | on | |
| **Backups and updates** | | |
| `backupTree` | empty | the folder, as an Android address |
| `backupEvery` | 0 | hours; 0 = off |
| `backupKeep` | 10 | |
| `lastBackup` | 0 | a time in milliseconds |
| `updatePopup` | on | |
| `updateChecked` | 0 | a time in milliseconds |
