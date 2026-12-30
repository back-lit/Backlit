package app.backlit.data

/** Hours a service counted that the log does not have, such as those from before a game was connected. */
data class Gap(val service: String, val total: Int, val minutes: Int, val platform: String)

/** Where the counts differ by less than this, it is only rounding. */
private const val SMALL = 6

/** The hours missing from this game, going by the service that counts them. Null when nothing is missing. */
fun GameEntry.gap(settings: Preferences): Gap? {
    val (service, total, platform) = when (settings.countedBy(this)) {
        FROM_STEAM -> if (game.steamOff) return null else Triple("Steam", game.steamMinutes, STEAM_PLATFORM)
        FROM_XBOX -> Triple("Xbox", game.xboxMinutes, XBOX_PLATFORM)
        else -> return null
    }
    val missing = total - counted(platform).sumOf { it.minutes }
    return if (missing < SMALL) null else Gap(service, total, missing, platform)
}

/** The playthroughs that a service counts towards its own total. */
internal fun GameEntry.counted(platform: String): List<PlaythroughWithSessions> = playthroughs.filter { p ->
    val on = p.playthrough.platform
    if (platform == XBOX_PLATFORM) on.isBlank() || Platform.of(on) == Platform.XBOX else Device.of(on).let { it == null || it == Device.PC }
}
