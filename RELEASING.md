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
4. **Test the APK** on a real phone, installed over the previous release, using [TESTING.md](TESTING.md): the quick check every time, plus the sections for whatever changed.
5. **Commit and push:**

   ```
   git add -A && git commit -m "Frost 2.8.3" && git push
   ```

   GitHub Pages republishes the website (from `docs/`) within a minute or two.
6. **GitHub publishes the release by itself.** The push changed the version in `app/build.gradle.kts`, which starts the **Release** workflow (`.github/workflows/release.yml`). It builds the APK, signs it with Frost's key, checks the signature, then creates tag `v2.8.3` and release "Frost 2.8.3" with the changelog section as the notes and `Frost-2.8.3.apk` attached. Watch it under the repository's **Actions** tab; it takes a few minutes. If a run fails, fix the cause and use **Run workflow** on the Release page of the Actions tab to try again. It never makes the same release twice.

## Automatic releases: one-time setup

The Release workflow signs with Frost's key, which it reads from three repository secrets. Add them once under **Settings → Secrets and variables → Actions → New repository secret**:

| Secret | Value |
|---|---|
| `FROST_KEYSTORE` | `signing/frost.p12`, base64-encoded: `base64 -w0 signing/frost.p12` (on a Mac, `base64 -i signing/frost.p12`) |
| `FROST_STORE_PASSWORD` | `storePassword` from `signing/signing.properties` |
| `FROST_KEY_PASSWORD` | `keyPassword` from `signing/signing.properties` |

GitHub keeps secrets encrypted and never shows them in logs, and the workflow deletes the key from the build machine when it's done. As a safety net it also compares the APK's certificate with Frost's known fingerprint (in the workflow file), and refuses to publish anything signed with another key.

You can still publish by hand if you ever need to: Releases → Draft a new release → tag `v2.8.3` on `main` → title "Frost 2.8.3" → paste the changelog section → attach `dist/Frost-2.8.3.apk` → Publish. The workflow then sees the release exists and leaves it alone.

## If something goes wrong

- **The Release workflow says the signing secrets aren't set:** add them (see the setup above), then run it again from the Actions tab.
- **"The APK is unsigned":** `signing/signing.properties` is missing or wrong. See CONTRIBUTING.md.
- **Users can't update:** the APK was signed with a different key. Rebuild with the release key. Never publish a differently-signed APK as an update.
- **A bad release:** release a fixed version with a higher `versionCode`. Android won't install a lower `versionCode` over a higher one, so you can't roll back by re-publishing the old APK.
