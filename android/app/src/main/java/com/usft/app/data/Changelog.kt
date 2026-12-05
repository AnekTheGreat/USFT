package com.usft.app.data

/** One released version, newest first in [Changelog.notes]. */
data class ReleaseNote(
    val version: String,
    val date: String,
    val title: String,
    val items: List<String>
)

/**
 * Every release, with the wall time and the zone written out, in the same shape the rest of
 * the shelf uses ("November 7, 2026 · 6:20 PM EST").
 */
object Changelog {

    /** The version this build reports. Must match versionName in app/build.gradle. */
    const val APP_VERSION = "0.2"

    val notes: List<ReleaseNote> = listOf(
        ReleaseNote(
            version = "0.2",
            date = "December 5, 2026 · 3:00 PM EST",
            title = "Updates without a cable",
            items = listOf(
                "Over-the-air updates: Settings → Updates has an App updates card that checks GitHub for a newer build, shows its notes and size, downloads the APK and opens Android's installer.",
                "A banner on the home screen appears when a newer build is out, so you don't have to go looking for it.",
                "Every push to main now publishes the signed APK to GitHub Releases (tag v0.2), which is the fixed place the app updates from. The Actions artifacts are still there.",
                "Before installing, the app compares the downloaded APK's signing certificate with the copy on the phone and warns you if they differ, instead of letting Android fail silently.",
                "Release builds use a release key kept with the project, so every build installs straight over the last one.",
                "The check runs once when the app opens and whenever you tap Check for updates. Nothing about your files is sent anywhere."
            )
        ),
        ReleaseNote(
            version = "0.1",
            date = "December 5, 2026 · 12:15 PM EST",
            title = "The sheet you actually have",
            items = listOf(
                "The viewer is a real grid now: A, B, C column headers, numbered rows and every cell of the sheet, not a card with \"Column 2\" in it.",
                "Cells show their real value over four lines instead of being sliced at 400 characters, and tapping any cell opens the whole thing with a Copy button.",
                "Limits raised: 20,000 rows by 256 columns per sheet, 100 sheets, and cells keep their full text instead of being sliced at 400 characters.",
                "Settings moved to the gear in the top-right corner of the home and viewer screens.",
                "Settings has an Updates tab: every release and its patch notes, stored with the date and time in Eastern time.",
                "A What's new popup opens once after each update and can be replayed from Settings.",
                "Settings has an Other apps tab with the rest of the shelf, in the same order the family lists them.",
                "Fixed dark mode: text was rendering black on the dark background."
            )
        ),
        ReleaseNote(
            version = "1.0",
            date = "December 5, 2026 · 11:40 AM EST",
            title = "First build",
            items = listOf(
                "Open xlsx, xlsm, ods, csv and tsv straight from the phone.",
                "Recent files, search, and reading with nothing uploaded.",
                "Cards and grid views."
            )
        )
    )

    val latest: ReleaseNote get() = notes.first()
}
