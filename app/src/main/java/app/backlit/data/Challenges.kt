package app.backlit.data

import java.time.LocalDate

/** One finish: a game, the playthrough that ended and the day it did. */
data class Finish(val entry: GameEntry, val playthrough: PlaythroughWithSessions, val on: Long)

fun List<GameEntry>.finishes(days: LongRange): List<Finish> = flatMap { e ->
    e.playthroughs.filter { it.playthrough.state == PlayState.FINISHED }.mapNotNull { p -> p.playthrough.endedOn?.takeIf { it in days }?.let { Finish(e, p, it) } }
}.sortedBy { it.on }

fun List<GameEntry>.sessions(days: LongRange): List<Pair<GameEntry, Session>> = flatMap { e -> e.playthroughs.flatMap { it.sessions }.filter { it.playedOn in days }.map { e to it } }

fun yearDays(year: Int): LongRange = LocalDate.of(year, 1, 1).toEpochDay()..LocalDate.of(year, 12, 31).toEpochDay()

/** What it asks for, in one line: "Finish 5 games under 10 hours". */
val Challenge.title: String get() {
    val games = if (target == 1) "1 game" else "$target games"
    return when (kind) {
        ChallengeKind.SHORT -> "Finish $games under $bound hours"
        ChallengeKind.LONG -> "Finish $games over $bound hours"
        ChallengeKind.OLD -> "Finish $games from before $bound"
        ChallengeKind.GENRES -> "Finish games in $target genres"
        ChallengeKind.PLATFORMS -> "Finish games on $target platforms"
        ChallengeKind.HOURS -> "Play for $target hours"
        ChallengeKind.DAYS -> "Play on $target days"
    }
}

/** How far along it is, in the same unit as its target. Each game counts once, however often it was finished. */
fun Challenge.progress(entries: List<GameEntry>): Int {
    val days = yearDays(year)
    // The length that counts is the user's own, and the usual one only when they logged none.
    fun finished() = entries.finishes(days).groupBy { it.entry.game.id }.values.map { it.last() }
    fun Finish.length() = playthrough.minutes.takeIf { it > 0 } ?: entry.game.lengthHours?.let { it * 60 }
    return when (kind) {
        ChallengeKind.SHORT -> finished().count { f -> f.length()?.let { it <= bound * 60 } == true }
        ChallengeKind.LONG -> finished().count { f -> f.length()?.let { it >= bound * 60 } == true }
        ChallengeKind.OLD -> finished().count { f -> f.entry.game.year?.let { it < bound } == true }
        ChallengeKind.GENRES -> finished().flatMap { it.entry.game.genreNames }.distinct().size
        ChallengeKind.PLATFORMS -> finished().map { it.playthrough.playthrough.platform.trim().lowercase() }.filter { it.isNotEmpty() }.distinct().size
        ChallengeKind.HOURS -> entries.sessions(days).sumOf { it.second.minutes } / 60
        ChallengeKind.DAYS -> entries.sessions(days).map { it.second.playedOn }.distinct().size
    }
}
