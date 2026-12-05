# USFT

A modern, mobile-first spreadsheet viewer (PWA). Opens `.xlsx`, `.xlsm`, `.xls`, `.ods`, `.csv` and `.tsv` on your phone. No upload, no account, works offline.

- Home page with recent files (kept on your device)
- Cards view (one card per row) and Grid view (sticky header, tap to sort)
- Search, sheet picker, working internal links
- Over-the-air updates (see below)

## Run locally
Static files, no build step. Service workers need localhost or HTTPS, so don't open `index.html` from disk if you want install and updates:

    python3 -m http.server 8000

## Deploy on GitHub Pages
Settings → Pages → Deploy from branch → `main` / root. Open the Pages URL on your phone, then "Add to Home Screen" (or "Install app").

## Over-the-air updates
1. Change the code, then bump `VERSION` in `index.html` and `CACHE` in `sw.js` together (decimal: 1.0 → 1.1).
2. Commit and push.
3. Installed apps check on launch, whenever you return to the app, and from **Check for updates** on the home page. The new version downloads in the background and an **Update** banner appears. Tap it to switch.

If an installed copy seems stuck on an old version, clear the site data once, then reinstall.

## Android app
The `android/` folder is a native Kotlin app (Jetpack Compose) that reads `.xlsx`, `.xlsm`, `.ods`, `.csv` and `.tsv` on the device — no WebView. Legacy `.xls` is not supported yet.

Every push builds both packages and attaches them to the workflow run: **Actions → Build APK and AAB → Artifacts** (`usft-apk` for sideloading, `usft-aab` for Google Play). Builds are debug-signed unless you add a release key under Settings → Secrets and variables → Actions:

- `ANDROID_KEYSTORE_BASE64` — `base64 -w0 release.jks`
- `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`

Locally: `cd android && ./gradlew assembleRelease bundleRelease` (JDK 17 + Android SDK 34).

## Files
- `index.html`: the whole app
- `sw.js`: offline cache and update logic
- `xlsx.mini.min.js`: SheetJS 0.18.5 (bundled, no network needed)
- `manifest.webmanifest`, `icon.svg`: install metadata

Read-only viewer. No charts, images or cell colours from the source file.
