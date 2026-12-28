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
4. **Test the APK** on a real phone, installed over the previous release, using [Testing by hand](Dev-Testing.md): the quick check every time, plus the sections for whatever changed.
5. **Commit and push:**

   ```
   git add -A && git commit -m "Frost 2.8.3" && git push
   ```

   GitHub Pages republishes the website (from `docs/`) within a minute or two.
6. **Publish it:** run `scripts/drop-release.sh`. It checks `dist/Frost-2.8.3.apk` is signed with Frost's key, then force-pushes it to the `apk-drop` branch along with its version and the `main` commit it was built from. The **Publish APK** workflow on that branch then creates tag `v2.8.3` and the release "Frost 2.8.3", with the changelog section as notes, the APK and its SHA-256. Watch it under the **Actions** tab; it takes about a minute. Running the script twice is harmless: a version that's already released is skipped.

## How publishing works

There are two routes. Either way, the same version is never released twice.

**From a signed build (how it's done now).** The APK is built and signed where the signing key lives, by `scripts/release.sh`, and `scripts/drop-release.sh` hands it to GitHub on the `apk-drop` branch. That branch holds only the latest drop: the APK, `version.txt`, `commit.txt` and the workflow itself (copied from `scripts/publish-apk.yml`). It's replaced each time, so it never grows. The workflow uses GitHub's own token to make the tag and release, so no secrets are needed. Before publishing, it checks the APK's signing certificate against Frost's known fingerprint and refuses anything signed with another key.

**Fully on GitHub (optional).** If the signing key is stored in the repository's secrets, the **Release** workflow (`.github/workflows/release.yml`) builds, signs and publishes by itself whenever the version in `app/build.gradle.kts` changes on `main`, and step 6 isn't needed. Without the secrets it skips quietly with a note and leaves releasing to the drop. To set it up, add these under **Settings → Secrets and variables → Actions**:

| Secret | Value |
|---|---|
| `FROST_KEYSTORE` | `signing/frost.p12`, base64-encoded: `base64 -w0 signing/frost.p12` (on a Mac, `base64 -i signing/frost.p12`) |
| `FROST_STORE_PASSWORD` | `storePassword` from `signing/signing.properties` |
| `FROST_KEY_PASSWORD` | `keyPassword` from `signing/signing.properties` |

GitHub keeps secrets encrypted and never shows them in logs, and the workflow deletes the key from the build machine when it's done.

## Signing

Releases must all be signed with the same key, or Android refuses to update over them. To sign your own builds, put your keystore in `signing/` (it's ignored by git) and add `signing/signing.properties`:

```
storeFile=signing/your-key.p12
storePassword=...
keyAlias=...
keyPassword=...
```

Never commit anything in `signing/`, and keep [copies of the key](Dev-Keeping-Frost-Going.md#the-signing-key).

## If something goes wrong

- **The Publish APK run failed:** open it under the Actions tab. If it says the APK isn't signed with Frost's key, the APK in `dist/` was built with a different key: rebuild it with `scripts/release.sh`. Otherwise fix the cause and run `scripts/drop-release.sh` again.
- **"The APK is unsigned":** `signing/signing.properties` is missing or wrong. See the [signing section](#signing).
- **Users can't update:** the APK was signed with a different key. Rebuild with the release key. Never publish a differently-signed APK as an update.
- **A bad release:** release a fixed version with a higher `versionCode`. Android won't install a lower `versionCode` over a higher one, so you can't roll back by re-publishing the old APK.
