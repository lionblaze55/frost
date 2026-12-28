# Privacy and permissions

There are no ads, no analytics, no crash reporting and no account.

Frost goes online for one thing only: checking for new versions. It reads Frost's public list of releases on GitHub, the same page anyone can open in a browser, and sends nothing about you or your phone. It checks at most once a day, while you're on the home screen. Turn off **Settings → Updates → Tell me about new versions** (or tap **Don't show again** on the update popup) and Frost never connects by itself; **Check for updates** in the same place still works when you tap it.

All of Frost's network code is in one small file, `Updates.kt`, and the project's checks fail if network code appears anywhere else.

## Permissions Frost asks for

| Permission | Why |
|---|---|
| Internet | Only to check GitHub for new versions (see above) |
| See all installed apps | To list your apps on the home screen and in App Library. Every launcher needs this |
| Request to delete apps | So **Delete App** can show Android's uninstall prompt. Android always asks you to confirm |
| Vibrate | For haptic feedback. You can turn haptics off |
| Expand the status bar | So swiping down can open your notifications |
| Run at startup | Only so scheduled backups keep working after a restart |

You grant these separately, and they're all optional:

| Access | Why |
|---|---|
| Notification access | Only if you turn on [badges](Notification-Badges.md). Frost counts notifications per app and nothing more |
| A backup folder | Only the folder you pick for [backups](Backup-Restore-and-Reset.md) |
| All files access (storage access before Android 13) | Only if you allow it, in the popup or with **Allow wallpaper blur** in Settings. Android requires it before an app can read your wallpaper. It would let Frost open your other files too, but Frost never does: the wallpaper is read in `Wallpapers.kt`, and nothing else uses the permission |
| Photos (Android 13 and newer, some phones only) | Those phones don't share the wallpaper without it, even with All files access. Frost asks only after the phone has refused, and never opens your photos |

## What stays on your phone

Your layout, settings, hidden apps, custom names and icons, and app-usage counts (used for search suggestions) are stored in Frost's private storage. Other apps can't read them. They only leave your phone if you back them up to a folder you choose or share a backup yourself.

## Web searches

When you search the web from Frost, it hands your search to your browser, which opens your chosen search engine. Frost itself never connects.

## Checking for yourself

Frost is open source under GPL-3.0-or-later. The permissions are listed in `app/src/main/AndroidManifest.xml`, and you can see what Android has granted under **Settings → Apps → Frost → Permissions** on your phone.
