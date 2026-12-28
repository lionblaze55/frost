# The Frost website

This folder is the website, served by GitHub Pages at https://lionblaze55.github.io/frost/ (Settings → Pages → deploy from `main`, folder `/docs`). Every push to `main` republishes it within a minute or two.

## Files

| File | What it is |
|---|---|
| `index.html` | The page: text and structure only |
| `assets/site.css` | All styles, in page order |
| `assets/site.js` | Draws the phone screens and fills the screens carousel and feature list |
| `assets/wallpaper.jpg` | Frost's default Aurora wallpaper, used behind the phone drawings |
| `assets/icon-64.png` | Frost's icon (browser tab, header, footer) |
| `assets/og.jpg` | The 1200×630 picture shown when the link is shared (Reddit, Discord, messages) |
| `assets/fonts/` | Manrope, served from here so the site never contacts another server (SIL Open Font License, see `OFL.txt`) |
| `Frost.apk` | The download button's file. Replace it with every release (`scripts/release.sh` does this) |
| `screenshots/` | Optional real screenshots (see below) |

The site has no build step, framework or tracking. Edit the files and push.

## Common changes

- **Text:** headings and paragraphs are in `index.html`. The screen captions are the `T` array and the feature list is the `F` array, both in `assets/site.js`.
- **Real screenshots instead of drawings:** save phone screenshots as `home.png`, `folder.png`, `library.png`, `today.png`, `menu.png` and `edit.png` in `screenshots/`. Each one replaces its drawing everywhere it appears, and once all six are there, the "these are drawings" note disappears.
- **If the app's layout changes:** the phone drawings use Frost's real measurements, written as constants in `assets/site.js` (look for "geometry"). Its header comment says which app files they come from.
- **The share picture:** `assets/og.jpg` is a screenshot of the top of the page at 1200×630. Retake it if the hero changes a lot.

## Previewing locally

Open `index.html` in a browser, or run a small server so it behaves exactly like GitHub Pages:

```
cd docs && python3 -m http.server 8000
```

Then visit http://localhost:8000.
