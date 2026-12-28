# Backup, restore and reset

## What a backup contains

Your home screen layout (pages, dock, folders and where your widgets sit), Today View, hidden apps, custom names, custom icon choices and all your settings, including your backup schedule. It's a small file called something like `Frost backup 2026-12-11 140503.json`.

Not included: the widgets' own content and settings (they belong to their apps) and your photo wallpaper.

## Setting up automatic backups

**Settings → Backup & restore**

1. Tap **Choose a backup folder…** and pick a folder. It can be on your phone, an SD card, or a cloud folder from apps like Google Drive or Nextcloud that show up in Android's file picker.
2. Set **Back up automatically**: every 6 hours, 12 hours, day, 3 days, week or 30 days. Or leave it **Off** and back up by hand.
3. Choose how many to **Keep**: the newest 3, 5, 10, 20 or 50. Older ones are deleted automatically.

**Back up now** saves one straight away. **Last backup** shows when the latest one was made.

Scheduled backups keep running after your phone restarts.

## Restoring

- **Restore from backup folder…** lists the backups in your folder, newest first.
- **Restore from a file…** opens any backup file, for example one you've copied from another phone.

Restoring replaces your current layout and settings. On the same phone, widgets come back as long as they're still set up. On a different phone they're left out, because Android ties each widget to the phone it was added on, so add them again from the widget gallery. If your backup used a photo wallpaper, choose the photo again too.

## Sharing a backup

**Share a backup…** sends the file to any app: email, messaging, cloud storage and so on.

## Moving to a new phone

1. Back up on the old phone and get the file onto the new one (a shared cloud folder is easiest).
2. Install Frost on the new phone and make it your home app.
3. **Settings → Backup & restore → Restore from a file…**

Apps that aren't installed on the new phone are skipped, and widgets need adding again.

## Reset

**Settings → Reset** has four options, each with a confirmation:

| Option | What it resets | What it keeps |
|---|---|---|
| Reset Icons and Names | Every custom icon and custom name | Everything else |
| Reset Home Screen Layout | Pages, dock and folders back to the default arrangement | Apps, icons, names, settings. Can be undone from the Edit menu |
| Reset All Settings | Every setting back to its default | Layout, custom icons and names, backup folder |
| Erase Frost | Everything: layout, folders, settings, icons and names, photo wallpaper, backup schedule and the link to your backup folder | Nothing. Frost starts over as if just installed |

Only the layout reset can be undone. Erase Frost doesn't delete the backup files already in your folder.
