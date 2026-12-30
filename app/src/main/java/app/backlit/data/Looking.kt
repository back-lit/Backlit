package app.backlit.data

import java.time.LocalDate
import java.time.YearMonth

/** A score somebody has lived with for this long is an opinion. A change before that only corrects it. */
const val SETTLED_DAYS = 30L
private const val HALF_A_YEAR = 182L
private const val QUIET_DAYS = 30L

/** When the score was given, as well as anybody can tell. */
private val GameEntry.ratedAround: Long? get() = game.ratedOn ?: lastPlayedOn ?: game.touchedAt.takeIf { it > 0 }?.let(::dayAt)

private fun dayAt(millis: Long) = java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay()

/** Games that were scored at least half a year ago and are over, the oldest score first. */
fun List<GameEntry>.secondThoughts(today: Long): List<GameEntry> = filter {
    it.game.tenths != null && (it.game.shelf == Shelf.FINISHED || it.game.shelf == Shelf.DROPPED) && (it.ratedAround ?: today) <= today - HALF_A_YEAR
}.sortedWith(compareBy({ it.ratedAround }, { it.game.id }))

/** A score that did not last. [by] is above 0 when the user came to like the game more. */
class Turn(val entry: GameEntry, val from: Opinion) { val by: Int = entry.game.tenths!! - from.tenths }

/** Where the user changed their mind since the first score, the largest changes first. */
fun List<GameEntry>.turns(): List<Turn> = filter { it.game.tenths != null }
    .mapNotNull { e -> e.opinions.minByOrNull { it.id }?.let { Turn(e, it) } }.filter { it.by != 0 }
    .sortedWith(compareByDescending<Turn> { kotlin.math.abs(it.by) }.thenBy { it.entry.game.title })

/** A game on the go that has not been played for a while. */
class Quiet(val entry: GameEntry, val days: Long)

/** Paused and endless games are meant to rest, and a game the user is still playing by their own word is left alone for a month. */
fun List<GameEntry>.quiet(today: Long): List<Quiet> = filter {
    it.game.shelf == Shelf.PLAYING && it.game.status != Mode.PAUSED && it.game.status != Mode.ENDLESS && (it.game.quietUntil ?: today) <= today
}.mapNotNull { e -> (e.lastPlayedOn ?: e.game.touchedAt.takeIf { it > 0 }?.let(::dayAt))?.let { Quiet(e, today - it) } }
    .filter { it.days >= QUIET_DAYS }.sortedByDescending { it.days }

/** The day after which a quiet game may be asked about again. */
fun quietUntil(today: Long) = today + QUIET_DAYS

/** Something the user did around this day in another year. */
class Memory(val entry: GameEntry, val on: Long, val years: Int, val exact: Boolean, val minutes: Int, val sessions: List<Session>, val ended: PlayState?) {
    val note: String get() = sessions.firstOrNull { it.note.isNotBlank() }?.note.orEmpty()
    val photos: List<String> get() = sessions.flatMap { it.photoFiles }
}

/** This very day in earlier years, or else the nearest day at most three days off. Up to [most], the fullest memories first. */
fun List<GameEntry>.memories(today: LocalDate, most: Int = 3): List<Memory> {
    val first = flatMap { e -> e.playthroughs.flatMap { p -> p.sessions.map { it.playedOn } + listOfNotNull(p.playthrough.endedOn) } }.minOrNull() ?: return emptyList()
    val back = (1..maxOf(0, today.year - LocalDate.ofEpochDay(first).year)).map { it to today.minusYears(it.toLong()).toEpochDay() }
    // Only the games that have anything around one of these days are looked at closely.
    val near = back.flatMap { (_, day) -> day - 3..day + 3 }.toHashSet()
    val some = filter { e -> e.playthroughs.any { p -> p.playthrough.endedOn in near || p.sessions.any { it.playedOn in near } } }
    fun on(off: Int) = back.flatMap { (years, day) ->
        some.mapNotNull { entry ->
            val on = day + off
            val sessions = entry.playthroughs.flatMap { it.sessions }.filter { it.playedOn == on }
            val ended = entry.playthroughs.firstOrNull { it.playthrough.endedOn == on && it.playthrough.state != PlayState.IN_PROGRESS }?.playthrough?.state
            if (sessions.isEmpty() && ended == null) null else Memory(entry, on, years, off == 0, sessions.sumOf { it.minutes }, sessions, ended)
        }
    }
    return listOf(0, -1, 1, -2, 2, -3, 3).asSequence().map(::on).firstOrNull { it.isNotEmpty() }.orEmpty()
        .sortedWith(compareByDescending<Memory> { it.photos.isNotEmpty() }.thenByDescending { it.ended == PlayState.FINISHED }.thenByDescending { it.note.isNotEmpty() }.thenByDescending { it.minutes })
        .take(most).sortedBy { it.years }
}

/** What is still to come out, month by month. */
class Releases(entries: List<GameEntry>, today: Long) {
    private val waited = entries.filter { it.game.shelf != Shelf.FINISHED && it.game.shelf != Shelf.DROPPED }
    val months: List<Pair<YearMonth, List<GameEntry>>> = waited.filter { (it.game.releasedOn ?: Long.MIN_VALUE) >= today }
        .sortedWith(compareBy({ it.game.releasedOn }, { it.game.title.lowercase() })).groupBy { YearMonth.from(LocalDate.ofEpochDay(it.game.releasedOn!!)) }.toList()
    private val wished = waited.filter { it.game.shelf == Shelf.WISHLIST }
    /** Wishes that came out in the last month, the newest first. */
    val out: List<GameEntry> = wished.filter { it.game.releasedOn != null && it.game.releasedOn in today - 30 until today }.sortedByDescending { it.game.releasedOn }
    /** Wishes nobody has a day for. One that came out in an earlier year is not waited for. */
    val undated: List<GameEntry> = wished.filter { it.game.releasedOn == null && (it.game.year == null || it.game.year >= LocalDate.ofEpochDay(today).year) }.sortedBy { it.game.title.lowercase() }
    val dated: Int = months.sumOf { it.second.size }
    val next: GameEntry? = months.firstOrNull()?.second?.first()
}
