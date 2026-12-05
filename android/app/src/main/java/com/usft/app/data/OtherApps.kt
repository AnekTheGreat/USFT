package com.usft.app.data

/** An app on the shelf beside this one. */
data class OtherApp(
    val name: String,
    val blurb: String,
    val url: String,
    val color: Long,
    val monogram: String
)

/**
 * The rest of the shelf, listed the same way every app in the family lists it: name, the
 * one-line description, and the page or release it installs from.
 */
val FamilyApps: List<OtherApp> = listOf(
    OtherApp(
        name = "FamTM",
        blurb = "The family tree in your pocket: everyone, their dates, their photos, and how they are related.",
        url = "https://github.com/AnekTheGreat/FamTM/releases/latest",
        color = 0xFFE5484D,
        monogram = "F"
    ),
    OtherApp(
        name = "SideCut",
        blurb = "A music player with its own equaliser.",
        url = "https://play.google.com/store/apps/details?id=com.SideCut.myapp",
        color = 0xFF3B82F6,
        monogram = "S"
    ),
    OtherApp(
        name = "UJournal",
        blurb = "Keeps the days you write down, and the birthdays this family hands over.",
        url = "https://github.com/AnekTheGreat/Journal/releases/latest",
        color = 0xFF12A594,
        monogram = "J"
    ),
    OtherApp(
        name = "MeasureT",
        blurb = "Elevation, location, a level and a converter.",
        url = "https://anekthegreat.github.io/Compass-EDC/",
        color = 0xFFF5A524,
        monogram = "M"
    ),
    OtherApp(
        name = "UNote",
        blurb = "Notes that link themselves, with a Vault behind a PIN you choose.",
        url = "https://anekthegreat.github.io/UNote/",
        color = 0xFF8B6CFF,
        monogram = "N"
    ),
    OtherApp(
        name = "My Hub",
        blurb = "One screen that launches everything here, and keeps each one up to date.",
        url = "https://github.com/AnekTheGreat/My-Hub/releases/latest",
        color = 0xFF8B6CFF,
        monogram = "H"
    )
)
