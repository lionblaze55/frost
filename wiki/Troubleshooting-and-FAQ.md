# Troubleshooting and FAQ

## Something looks stuck or out of place

Go to **Settings** and tap **Restart Frost** at the bottom of the main page. Frost closes and opens fresh behind its loading screen, and your layout and settings are kept. If the problem comes back after restarting, please [report it](#somethings-broken).

## An app's icon looks out of date

Frost keeps finished icons on disk so it starts quickly, and redraws one whenever the app, an icon pack or an icon setting changes. If one still looks wrong, open your phone's **Settings → Apps → Frost → Storage** and tap **Clear cache** (not Clear storage, which erases your layout). Frost rebuilds every icon the next time it starts; your layout and settings are kept.

## The Home button takes me to my old launcher

Frost isn't your default home app yet. Open Frost Settings and tap **Set Frost as default Home app** at the top, or set it in Android's settings under **Apps → Default apps → Home app**.

## The dock, folders and menus aren't blurred

- Open **Settings → Wallpaper**. The **Wallpaper blur** line says what's in the way.
- Frost needs your permission to read your wallpaper before it can blur it: tap **Allow wallpaper blur** in **Settings → Wallpaper**. Some phones ask for two permissions, one after the other. For photos, choose **Allow all**: with only selected photos, the phone still won't share the wallpaper.
- Live wallpapers can't be blurred. Choose a still picture instead.
- Check **Settings → Blur & materials**: the material shouldn't be **Flat**, **Blur** should be on, and the surface should be on under **Blur behind**.
- The live blur behind open folders and menus needs Android 12 or newer.

## A widget asks to be set up every time, or won't add

Some widgets need their app opened at least once first, or need you to sign in inside the app. Open the app, then add the widget again. If a widget's settings screen closes without saving, add it once more. Frost places the widget as long as the app finished setting it up.

## A widget is blank or doesn't update

Widgets are drawn by their own apps. Battery savers can stop an app from updating its widget, so try excluding that app from battery optimisation in Android's settings.

## I can't find an app

Check **App Library**, or search for it. If it isn't there either, it may be hidden: tap **Hidden Apps** at the bottom of App Library, or look in **Settings → Hidden apps**.

## A new app didn't appear on my home screen

**Settings → Home screen & dock → Put new apps on** might be set to **App Library only**. New apps always appear in App Library.

## Badges don't show

Badges need notification access: **Settings → Notification badges → Notification access**. Some apps' notifications don't count, like ongoing ones such as music players.

## My icon pack doesn't show up

Frost supports packs in the ADW/Nova format, which is what most packs use. If yours isn't listed under **Settings → App icons → Icon pack**, it probably uses a different format.

## I want my old layout back

**Edit → Undo** steps back through recent layout changes, including resets and auto-organizing. Beyond that, restore a backup (see [Backup, restore and reset](Backup-Restore-and-Reset.md)).

## Can I use the Google Discover feed?

No. Google only lets its own launcher show that feed. You can put any app's widget on [Today View](Today-View.md), including news apps.

## Does Frost work with work profiles?

Yes. Work apps are listed in App Library and in search (marked "Work App"), and you can add them to your home screen from their long-press menu.

## Something's broken

Please open an issue on [GitHub](https://github.com/lionblaze55/frost/issues). Include your phone model, Android version, Frost version (Settings → About Frost) and what you did just before. A screenshot or screen recording helps a lot.
