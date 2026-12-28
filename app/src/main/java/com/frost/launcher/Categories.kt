package com.frost.launcher

/** Rough app categories (by package name and label) for "Organize apps into folders" and folder name suggestions. */
object Categories {
    /** [id] is used in code, [name] is shown, [re] matches words in an app's package name and label */
    data class Cat(val id: String, val name: String, val re: Regex)

    val list =
        listOf(
            Cat(
                "social",
                "Social",
                Regex(
                    "messag|whatsapp|telegram|signal|facebook|instagram|twitter|discord|dialer|contacts|snapchat|tiktok|mastodon|slack|zoom|teams|threema|element|viber|skype|bluesky|phone|mms|sms"
                ),
            ),
            Cat(
                "ent",
                "Entertainment",
                Regex(
                    "music|spotify|podcast|video|youtube|netflix|twitch|vlc|newpipe|player|radio|soundcloud|hulu|disney|prime|plex|jellyfin|kodi|audio|tidal|deezer"
                ),
            ),
            Cat(
                "prod",
                "Productivity & Finance",
                Regex(
                    "docs|office|notes|calendar|drive|keep|mail|gmail|k9|outlook|todo|task|remind|bank|wallet|pay|finance|stock|money|sheets|slides|pdf|word|excel|obsidian|joplin|notion|calc"
                ),
            ),
            Cat("games", "Games", Regex("game|chess|minecraft|steam|puzzle|sudoku|roblox|duolingo")),
            Cat("photo", "Photo & Video", Regex("camera|gallery|photo|snapseed|lightroom|picture|image|gcam")),
            Cat("info", "Information & Reading", Regex("news|reader|reddit|book|kindle|wiki|feed|rss|weather|lemmy|medium")),
            Cat("travel", "Travel", Regex("maps|uber|lyft|waze|osmand|organicmaps|transit|airbnb|booking|flight|train|navigation")),
            Cat("health", "Health & Fitness", Regex("health|fit|strava|sleep|workout|meditat")),
            Cat("util", "Utilities", Regex(".")),
        )
    /** Android's own category numbers (ApplicationInfo.CATEGORY_GAME = 0 and so on), when an app declares one */
    private val android =
        mapOf(0 to "games", 1 to "ent", 2 to "ent", 3 to "photo", 4 to "social", 5 to "info", 6 to "travel", 7 to "prod", 8 to "util")

    /** the category id for an app: the one it declares, or else the first in [list] whose words match */
    fun of(a: App): String {
        android[a.category]?.let {
            return it
        }
        val s = (a.pkg + " " + a.label).lowercase()
        return list.first { it.re.containsMatchIn(s) }.id
    }

    fun name(id: String) = list.firstOrNull { it.id == id }?.name ?: "Utilities"

    /** what "Organize apps into folders" and new folders call each category */
    val folderNames =
        mapOf(
            "social" to "Social",
            "ent" to "Entertainment",
            "prod" to "Productivity",
            "games" to "Games",
            "photo" to "Creativity",
            "info" to "Information & Reading",
            "travel" to "Travel",
            "health" to "Health & Fitness",
            "util" to "Utilities",
        )
}
