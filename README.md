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

Sheets open as a real grid: A/B/C column headers, numbered rows, up to 100 sheets of 20,000 rows × 256 columns. Values are printed the way their Excel format says — percentages, currency, thousands separators and dates — and the row numbers are the sheet's own, including the empty rows Excel leaves out of the file. A sheet of up to four columns fits the phone's width so every column stays on screen; wider ones scroll sideways at a fixed column width. A cell shows four lines and opens its full value (with Copy) on tap; a cell that links to another tab is underlined and opens that tab (at the row the link names) instead, and a link to a web address opens in the browser; a number Excel backs with a data bar gets that bar drawn behind it, measured against the range its rule covers the way Excel measures it. The gear in the top-right corner opens Settings, which has **Updates** (every release with its Eastern date and time), **Other apps** (the rest of the shelf) and **About**. A What's new popup appears once per version; the notes live in `android/app/src/main/java/com/usft/app/data/Changelog.kt`.

Every push builds both packages and attaches them to the workflow run: **Actions → Build APK and AAB → Artifacts** (`usft-apk` for sideloading, `usft-aab` for Google Play). Every push to `main` also publishes the APK to **Releases** under the tag matching `versionName` (e.g. `v0.4`), with `release-notes/<version>.md` as the release body — that release is what the app updates from.

### Over-the-air updates
**Settings → Updates** has an App updates card: it asks GitHub for the newest release, shows its notes and download size, then hands the APK to Android's own downloader, which puts it in **Downloads** with a notification. Tapping that notification is what installs it, and the card's last button is **Open downloads** for when the notification was swiped away. The first time, Android asks to allow installs from Downloads; after that the notification goes straight to the installer. The app therefore never declares `REQUEST_INSTALL_PACKAGES` — a sideloaded app that installs apps is what Google Play Protect blocks as harmful, and it blocked v0.2 for exactly that. A newer build also shows a banner on the home screen. The check runs once at launch and on tap; only the version check and the APK download touch the network.

Release builds are signed with the key in `android/usft-release.jks`, whose `android/keystore.properties` is committed next to it — every build then installs straight over the last one. This is a public, free, sideloaded app; move that key into Actions secrets (below) before it is ever published somewhere that matters.

The workflow prefers a key from Settings → Secrets and variables → Actions when one is set:

- `ANDROID_KEYSTORE_BASE64` — `base64 -w0 release.jks`
- `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`

Locally: `cd android && ./gradlew assembleRelease bundleRelease` (JDK 17 + Android SDK 34).

`android/testdata/make_sample.py <outdir>` writes `UStats.xlsx` (two sheets, one 60×40), `UStats.ods` and `UStats.csv` for testing the viewer without a real file.

## Files
- `index.html`: the whole app
- `sw.js`: offline cache and update logic
- `xlsx.mini.min.js`: SheetJS 0.18.5 (bundled, no network needed)
- `manifest.webmanifest`, `icon.svg`: install metadata

Read-only viewer. No charts, images or cell colours from the source file.
