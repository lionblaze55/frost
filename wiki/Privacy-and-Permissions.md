# Privacy and permissions

Frost has **no internet permission**. Android doesn't let an app without it connect to anything, so Frost can't send data anywhere, even by mistake. There are no ads, no analytics, no crash reporting and no account.

## Permissions Frost asks for

| Permission | Why |
|---|---|
| See all installed apps | To list your apps on the home screen and in App Library. Every launcher needs this |
| Request to delete apps | So **Delete App** can show Android's uninstall prompt. Android always asks you to confirm |
| Vibrate | For haptic feedback. You can turn haptics off |
| Expand the status bar | So swiping down can open your notifications |
| Run at startup | Only so scheduled backups keep working after a restart |

You grant these two separately, and both are optional:

| Access | Why |
|---|---|
| Notification access | Only if you turn on [badges](Notification-Badges.md). Frost counts notifications per app and nothing more |
| A backup folder | Only the folder you pick for [backups](Backup-Restore-and-Reset.md). Frost can't see anything else in your storage |

## What stays on your phone

Your layout, settings, hidden apps, custom names and icons, and app-usage counts (used for search suggestions) are stored in Frost's private storage. Other apps can't read them. They only leave your phone if you back them up to a folder you choose or share a backup yourself.

## Web searches

When you search the web from Frost, it hands your search to your browser, which opens your chosen search engine. Frost itself never connects.

## Checking for yourself

Frost is open source under GPL-3.0-or-later. The permissions are listed in `app/src/main/AndroidManifest.xml`, and you can see what Android has granted under **Settings → Apps → Frost → Permissions** on your phone.
