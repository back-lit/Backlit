package app.backlit.data

import app.backlit.tr
import app.backlit.trn
import java.time.LocalDate

/** One finish: a game, the playthrough that ended and the day it did. */
data class Finish(val entry: GameEntry, val playthrough: PlaythroughWithSessions, val on: Long)

fun List<GameEntry>.finishes(days: LongRange): List<Finish> = flatMap { e ->
    e.playthroughs.filter { it.playthrough.state == PlayState.FINISHED }.mapNotNull { p -> p.playthrough.span?.takeIf { it in days }?.let { Finish(e, p, it.first) } }
}.sortedBy { it.on }

fun List<GameEntry>.sessions(days: LongRange): List<Pair<GameEntry, Session>> = flatMap { e -> e.playthroughs.flatMap { it.sessions }.filter { it.playedOn in days }.map { e to it } }

/** What a year comes to when it goes on as it has so far. Null while a month is not over yet or nothing happened, as that says nothing. */
fun forecast(done: Int, today: LocalDate): Int? = if (today.dayOfYear <= 31 || done == 0) null else done * today.lengthOfYear() / today.dayOfYear

/** On which day of the year, from 0, [target] is reached at the same pace. */
fun daysFor(done: Int, target: Int, today: LocalDate): Long = (target.toLong() * today.dayOfYear / done).coerceAtMost(today.lengthOfYear() - 1L)

fun yearDays(year: Int): LongRange = LocalDate.of(year, 1, 1).toEpochDay()..LocalDate.of(year, 12, 31).toEpochDay()

/** What it asks for, in one line: "Finish 5 games under 10 hours". */
val Challenge.title: String get() {
    val games = trn(target, "1 game", "{n} games")
    return when (kind) {
        ChallengeKind.SHORT -> tr("Finish {1} under {2} hours", games, bound)
        ChallengeKind.LONG -> tr("Finish {1} over {2} hours", games, bound)
        ChallengeKind.OLD -> tr("Finish {1} from before {2}", games, bound)
        ChallengeKind.GENRES -> tr("Finish games in {1} genres", target)
        ChallengeKind.PLATFORMS -> tr("Finish games on {1} platforms", target)
        ChallengeKind.HOURS -> tr("Play for {1} hours", target)
        ChallengeKind.DAYS -> tr("Play on {1} days", target)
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
