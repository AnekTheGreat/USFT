# USFT

A spreadsheet viewer made for a phone. It opens `.xlsx`, `.xlsm`, `.xls`, `.ods`, `.csv` and `.tsv`
on the device — no upload, no account, no server. The Android app is a small native shell around one
web page (`index.html`), which is also where all of the look and the reading happens.

Privacy policy: <https://anekthegreat.github.io/USFT/privacy-policy/>

- Home page with recent files, kept on the phone
- **New spreadsheet**: a blank workbook you type into, with sheets you add and rename, saved to the
  phone as a real `.xlsx` through the system save dialog
- Every file you open is editable too: changes save on the phone, and **To phone** writes a `.xlsx`
  that can be opened back into USFT — export, re-import, keep editing
- **Settings**: theme, cards or grid as the default, table text size, striped rows and row numbers
- Deleting a recent file asks first; it waits in **Recently deleted** for 30 days, with Restore
- Cards view (one card per row) and Grid view (sticky header and row numbers, striped rows, tap to sort)
- Search, sheet picker, and working links — stored hyperlinks, `=HYPERLINK(...)` formulas, and
  any cell that names another sheet (a summary tab that lists its own tabs)
- Updates arrive over the air, the way SideCut's do: a new screen is one file, not an APK
- The phone's back button walks back through the app, and only the home screen asks "Exit USFT?"

## How it works

`index.html` is the app: the home screen, the cards, the grid, the sheet reader (SheetJS), the
recent files. It runs in a WebView that the shell owns.

`android/` is the shell — one WebView, the bridge the page talks to (`Bridge.kt`), the page store
and the updater. It does four things the page cannot do for itself: open the phone's document
picker, take a file another app shared, keep the page current, and answer the back button.

At build time Gradle folds `xlsx.mini.min.js` into `index.html` to make one self-contained page.
That single file is what ships inside the APK and what an update replaces.

The page is served from `https://appassets.androidplatform.net/...` by `WebViewAssetLoader`, not
from `file://`, so its own storage (recent files, the last sheet you read) works normally.

### No installs, no PWA

Nothing here is installed twice and nothing is a PWA. There is no service worker and no install
prompt: the APK is the app, and only its *screen* changes over the air.

## Over-the-air updates

1. Change `index.html` and bump `USFT_PAGE` (for example `1.0` → `1.1`).
2. Commit and push. CI builds the APK and AAB, and publishes three files on the release: the APK,
   `page.html` (the built screen) and `updates.json` (the release manifest with the page's version).
3. The app checks once at launch, and from **Check for updates** on the home page. A newer page is
   downloaded into the app's own storage and drawn immediately — no download folder, no installer,
   no notification, nothing to tap.

The APK only changes when the shell itself does; the release page is then the way to a new build.
A page update is installed only if it carries the `usft-page` marker and names exactly the version
the release promised. A page that loads but never draws is thrown away, and the copy inside the APK
is drawn instead.

## The web copy

The page still runs in a browser (`python3 -m http.server 8000`) for quick editing. In a browser it
uses its file picker and drag-and-drop, and **Check for updates** says to reload.

## Files

- `index.html`: the whole app, its design and its reader
- `xlsx.mini.min.js`: SheetJS 0.18.5 (bundled, no network needed)
- `android/`: the shell (`MainActivity.kt`, `Bridge.kt`, `data/PageStore.kt`, `data/Updater.kt`)
- `updates.json`: written by CI for each release; the app reads the newest copy from
  `releases/latest/download/updates.json`
- `icon.svg`: the mark

## Building the app

Release builds are signed with the key in `android/usft-release.jks`, whose
`android/keystore.properties` is committed next to it. The workflow prefers a key from
Settings → Secrets and variables → Actions when one is set:

- `ANDROID_KEYSTORE_BASE64` — `base64 -w0 release.jks`
- `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`

Locally: `cd android && ./gradlew assembleRelease bundleRelease` (JDK 17 + Android SDK 34).

`android/testdata/make_sample.py <outdir>` writes `UStats.xlsx` (two sheets, one 60×40),
`UStats.ods` and `UStats.csv` for testing the viewer without a real file.

Files opened from the phone are editable copies kept in USFT: typing saves to the phone, and **To
phone** exports a new `.xlsx`. No charts or images from the source file.
