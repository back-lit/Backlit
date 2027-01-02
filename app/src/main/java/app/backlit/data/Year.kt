package app.backlit.data

import java.time.LocalDate

/** One year of play. Hours are logged sessions only, because starting hours have no date. */
class YearReview(entries: List<GameEntry>, val year: Int, today: LocalDate = LocalDate.now()) {
    private val days = LocalDate.of(year, 1, 1).toEpochDay()..LocalDate.of(year, 12, 31).toEpochDay()
    // Everything below asks for these, so each game is gone through once.
    private val ended = java.util.IdentityHashMap<GameEntry, List<Playthrough>>()
    private val logged = java.util.IdentityHashMap<GameEntry, List<Session>>()

    /** Newest first. A game finished twice this year appears once here and counts twice in [finishes]. */
    val finished: List<GameEntry> = entries.mapNotNull { e -> endings(e).maxOfOrNull { it.endedOn!! }?.let { e to it } }.sortedByDescending { it.second }.map { it.first }
    val finishes: Int = entries.sumOf { endings(it).size }
    val played: List<GameEntry> = entries.filter { endings(it).isNotEmpty() || sessions(it).isNotEmpty() }
    val minutes: Int = entries.sumOf { e -> sessions(e).sumOf { it.minutes } }
    val best: List<GameEntry> = played.filter { it.game.tenths != null }
        .sortedWith(compareByDescending<GameEntry> { it.game.tenths }.thenBy { it.game.title }).take(5)

    /** Logged minutes in each month, January first. */
    val months: List<Int> = IntArray(12).also { sums ->
        entries.forEach { e -> sessions(e).forEach { sums[LocalDate.ofEpochDay(it.playedOn).monthValue - 1] += it.minutes } }
    }.toList()

    /** Games finished in each month, January first. */
    val finishedIn: List<Int> = IntArray(12).also { sums ->
        entries.forEach { e -> endings(e).forEach { if (it.rough != Rough.YEAR) sums[LocalDate.ofEpochDay(it.endedOn!!).monthValue - 1]++ } }
    }.toList()
    val daysPlayed: Int = entries.flatMap { e -> sessions(e).map { it.playedOn } }.distinct().size

    /** The year before, and for the year that is still going only as much of it. Null when nothing was logged by then. */
    val before: Int? = today.takeIf { it.year == year }.let { now ->
        val until = now?.minusYears(1)?.toEpochDay() ?: (days.first - 1)
        entries.sumOf { e -> e.playthroughs.sumOf { p -> p.sessions.sumOf { if (it.playedOn in LocalDate.of(year - 1, 1, 1).toEpochDay()..until) it.minutes else 0 } } }.takeIf { it > 0 }
    }
    /** What went into each game this year, most first. */
    val hoursIn: List<Pair<GameEntry, Int>> = entries.map { e -> e to sessions(e).sumOf { it.minutes } }.filter { it.second > 0 }.sortedByDescending { it.second }
    val average: Int? = played.mapNotNull { it.game.tenths }.takeIf { it.isNotEmpty() }?.average()?.let { Math.round(it).toInt() }

    /** Its cover lights the page. */
    val mostPlayed: GameEntry? = played.maxByOrNull { e -> sessions(e).sumOf { it.minutes } }

    /** The best rated, then whatever was played most, so an unrated year still has something to show. */
    val top: List<GameEntry> = (best + played.sortedByDescending { e -> sessions(e).sumOf { it.minutes } }).distinctBy { it.game.id }.take(6)

    private fun endings(e: GameEntry): List<Playthrough> = ended.getOrPut(e) { e.playthroughs.map { it.playthrough }.filter { it.state == PlayState.FINISHED && (it.span ?: return@filter false) in days } }
    private fun sessions(e: GameEntry): List<Session> = logged.getOrPut(e) { e.playthroughs.flatMap { p -> p.sessions.filter { it.playedOn in days } } }

    companion object {
        /** This year, or the last one with something in it while this one is still empty. */
        fun latest(entries: List<GameEntry>, today: LocalDate = LocalDate.now()): Int =
            // A picture or a note alone does not turn the page to a new year.
            entries.flatMap { e -> e.playthroughs.flatMap { p -> p.sessions.filter { it.minutes > 0 }.map { it.playedOn } + listOfNotNull(p.playthrough.endedOn) } }.maxOrNull()?.let { LocalDate.ofEpochDay(it).year }?.coerceAtMost(today.year) ?: today.year

        /** Years with anything in them, newest first. This year is always there. */
        fun years(entries: List<GameEntry>): List<Int> = (
            entries.flatMap { e -> e.playthroughs.flatMap { p -> p.sessions.map { it.playedOn } + listOfNotNull(p.playthrough.endedOn) } }
                .map { LocalDate.ofEpochDay(it).year } + LocalDate.now().year
            ).distinct().sortedDescending()
    }
}
