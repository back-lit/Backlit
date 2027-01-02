package app.backlit.data

import java.time.Instant
import java.time.ZoneId

/** What was unlocked in one game on one day. */
data class Unlocked(val count: Int, val rarest: Feat?)

/** By game and day. */
fun unlocked(feats: List<Feat>): Map<Pair<Long, Long>, Unlocked> = feats.filter { it.doneOn != null }.groupBy { it.gameId to it.doneOn!! }
    .mapValues { (_, all) -> Unlocked(all.size, all.filter { it.share != null }.minByOrNull { it.share!! }) }

// Both services are asked for English. What only sounds like an ending, such as the end of a chapter, is left out.
private val END = listOf(
    Regex("""\b(finish|complete|beat|conclude)(ed|d)? (the |your )?(main )?(game|story|campaign|main quest|main story|adventure)\b(?!['\u2019])"""),
    Regex("""\b(see|saw|watch|roll|reach|view|finish)(ed|es)? (the |all the |through the )?(end |ending |final )?credits\b|\b(finish|complete|reach|see)(ed|d)? the epilogue\b"""),
    Regex("""\b(reach|see|get|got|achieve|witness|unlock|view|obtain)(ed|d)? (the |an |any |a |one of the )?([\w-]+ )?ending\b"""),
)
private val PART = Regex("""\b(chapter|act|tutorial|prologue|demo|episode|level|mission|dlc|expansion)s?\b""")

/** Whether an achievement says that the game was played to its end. */
val Feat.ends: Boolean get() = "$name. $about".lowercase().let { said -> END.any { it.containsMatchIn(said) } && !PART.containsMatchIn(said) }

/** The first achievement of each game that says it was played to its end. */
fun endings(feats: List<Feat>): Map<Long, Feat> = feats.filter { it.doneOn != null && it.ends }.groupBy { it.gameId }.mapValues { (_, all) -> all.minBy { it.doneOn!! } }

/** The games whose achievements are due: played since they were read, or never read. Whatever was played last has its turn first. */
fun wantingFeats(entries: List<GameEntry>, saved: Preferences, now: Long): List<GameEntry> {
    fun last(e: GameEntry) = e.playthroughs.maxOfOrNull { p -> p.sessions.maxOfOrNull { it.playedOn } ?: 0 } ?: 0
    return entries.filter { e ->
        val at = e.game.featsAskedAt
        saved.achievementsOf(e.game) != null && (at == 0L && e.minutes > 0 || at > 0 && now - at > AGAIN && last(e) >= Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay())
    }.sortedByDescending(::last)
}

private const val AGAIN = 3 * 3_600_000L

/** A game on Steam that was played lately and is not in the library. [waved] holds those the user does not want to hear about. */
fun strangers(owned: List<SteamGame>, entries: List<GameEntry>, waved: Set<String>): List<SteamGame> {
    val known = entries.mapNotNull { it.game.steamAppId }.toSet(); val titles = entries.map { core(it.game.title) }.toSet()
    return owned.filter { it.name.isNotBlank() && it.recentMinutes >= 30 && it.appId !in known && core(it.name) !in titles && "steam ${it.appId}" !in waved }.sortedByDescending { it.recentMinutes }
}
