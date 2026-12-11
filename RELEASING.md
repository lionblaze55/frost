# Releasing Frost

## Version numbers

- `versionName` is what people see, like `2.8.3`. Bump the last number for fixes, the middle one for new features.
- `versionCode` only ever goes up, by one per release. Android uses it to decide whether an APK is an update.
- Every release is signed with the **same key**. A build signed with a different key can't be installed over an existing Frost, and users would have to uninstall and lose their layout.

## Checklist

1. **Write the changelog.** Add a `## 2.8.3` section at the top of `CHANGELOG.md`, in plain words, describing what changed for the user.
2. **Update the docs** if features or settings changed: the relevant `wiki/` pages and `wiki/Settings-Reference.md`.
3. **Run the release script:**

   ```
   scripts/release.sh 2.8.3
   ```

   It checks the changelog entry, sets the version and bumps `versionCode`, updates the README title, builds and lints, makes sure the APK is signed, and copies it to `dist/Frost-2.8.3.apk` and `docs/Frost.apk` (the website's download button).
4. **Test the APK** on a real phone by installing it over the previous release. Check your layout survived, then try gestures, a folder, a widget and search.
5. **Commit and push:**

   ```
   git add -A && git commit -m "Frost 2.8.3" && git push
   ```

   GitHub Pages republishes the website (from `docs/`) within a minute or two.
6. **Publish the GitHub release:** Releases → Draft a new release → tag `v2.8.3` on `main` → title "Frost 2.8.3" → paste the changelog section → attach `dist/Frost-2.8.3.apk` → Publish.

## If something goes wrong

- **"The APK is unsigned":** `signing/signing.properties` is missing or wrong. See CONTRIBUTING.md.
- **Users can't update:** the APK was signed with a different key. Rebuild with the release key. Never publish a differently-signed APK as an update.
- **A bad release:** release a fixed version with a higher `versionCode`. Android won't install a lower `versionCode` over a higher one, so you can't roll back by re-publishing the old APK.
