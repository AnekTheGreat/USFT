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
    const val APP_VERSION = "0.8"

    val notes: List<ReleaseNote> = listOf(
        ReleaseNote(
            version = "0.8",
            date = "December 7, 2026 · 12:20 AM EST",
            title = "Links that open, and a back button that stays in the app",
            items = listOf(
                "Your phone's back button now walks back through USFT instead of closing it: a search closes first, a sheet goes back to your file list, and Settings goes back to where you came from.",
                "Leaving the app is a question now: the file list asks Yes or No, so a stray press while reading never drops you out of it.",
                "Links written with Excel's HYPERLINK() function work: =HYPERLINK(\"#'Sheet 2'!A1\",\"Go\") on a summary tab jumps to that tab and row the way it does in Excel, instead of showing the name as plain text.",
                "Web addresses written without a scheme (www.example.com) open in the browser, and mailto: and tel: links open the app that handles them.",
                "Both ways Excel stores a link are read: the cell's own hyperlink and the address kept in the sheet's side file, including the namespaced r:id Excel writes for them.",
                "A link that names a range (A1:A4), or a tab with an apostrophe in its name, resolves to the first cell it covers."
            )
        ),
        ReleaseNote(
            version = "0.7",
            date = "December 6, 2026 · 5:10 PM EST",
            title = "The counts get their bars",
            items = listOf(
                "The summary tab now draws Excel's data bars: a cell whose number Excel backs with a bar has that bar behind the number here too, in the rule's own colour, filling the same share of the cell.",
                "Each bar is the cell's number measured against the smallest and largest numbers in the rule's range, which is how Excel measures it: the biggest count is a full bar, the smallest is a sliver.",
                "Both ends of a bar's scale are honoured: a rule pinned to fixed numbers, a percentage of the range, or a percentile draws the lengths Excel draws.",
                "A rule that names only a theme colour rather than a fixed one falls back to Excel's default data-bar blue.",
                "Only numbers get a bar: a total row written as text, or a cell outside the rule's range, is left as it was."
            )
        ),
        ReleaseNote(
            version = "0.6",
            date = "December 6, 2026 · 12:45 PM EST",
            title = "The summary tab takes you places",
            items = listOf(
                "Cells that link to another tab are links now: underlined, in the link colour, and tapping one opens that tab instead of the cell's text popup.",
                "A link that names a cell, like 'Wi-Fi standards'!A1, also scrolls straight to that row, so a summary page of a workbook with many tabs is one tap per tab.",
                "Links to a web address open in your browser. Excel keeps those addresses in a side file next to the sheet, and that file is read now too.",
                "A link to a tab this file doesn't have says so, rather than doing nothing at all."
            )
        ),
        ReleaseNote(
            version = "0.5",
            date = "December 5, 2026 · 6:50 PM EST",
            title = "Reads the file the way Excel wrote it",
            items = listOf(
                "Cells now come through with their Excel format applied, not just the raw number: 0.153846 reads 15.38%, 1299.5 reads $1,299.50, 1234567 reads 1,234,567 and a date stops showing as 45678.",
                "Empty rows that Excel leaves out of the file entirely are kept, so the row numbers on screen are the sheet's own and no row slides up under the wrong number.",
                "A cell that Excel splits into styled runs (half bold, half not) is joined back into the one string it reads as, and Japanese phonetic guides no longer get glued onto the text.",
                "Workbooks authored on a Mac, which count their days from 1904 instead of 1900, get the right dates.",
                "Formula cells show the result Excel stored with them, and boolean and error cells show TRUE and #DIV/0! instead of empty space."
            )
        ),
        ReleaseNote(
            version = "0.4",
            date = "December 5, 2026 · 6:20 PM EST",
            title = "The whole sheet, not three columns of it",
            items = listOf(
                "Sheets with up to four columns now fit across the phone, so every column is on screen at once, including the first ones that say which row you're on.",
                "That was the odd screen where the headers read C and D and a sliver of text sat against the row numbers: the grid had been swiped sideways and the columns that say which row you're on were off to the left.",
                "Nothing was being dropped — the row count and the data were all there, just scrolled out of view.",
                "Wider sheets (five columns and up) still scroll sideways at the same column width, and the column letters in the header always line up with the cells underneath."
            )
        ),
        ReleaseNote(
            version = "0.3",
            date = "December 5, 2026 · 5:45 PM EST",
            title = "An update Play Protect doesn't block",
            items = listOf(
                "v0.2's APK got \"Harmful app blocked\" from Play Protect because USFT asked for the install-apps permission so it could open Android's installer itself. That is the same shape as a malware dropper.",
                "The permission is gone. Download update now hands the APK to Android's own downloader, which drops it in Downloads, and the system installs it from the notification.",
                "The App updates card ends with Open downloads instead of Install update, and says what to tap next. The download also keeps going if you close the app.",
                "The signing-certificate check went with the in-app installer; Android's installer reports a key mismatch itself.",
                "Unchanged: the GitHub Releases check at launch and from the card, the release notes and size in the card, and nothing about your files ever being sent."
            )
        ),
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
