package app.backlit.data

import java.time.LocalDate
import kotlin.math.ceil

private const val WEEKS = 12

/**
 * How many times as long as most this player takes for a game, from the games they finished with their own hours. Null until five of them say something.
 * The one in the middle counts, as a game left running says nothing about the others.
 */
fun tempo(entries: List<GameEntry>): Double? = entries.mapNotNull { e ->
    val usual = e.game.lengthHours?.takeIf { it > 0 && !e.game.lengthSet } ?: return@mapNotNull null
    e.playthroughs.filter { it.playthrough.state == PlayState.FINISHED && it.minutes > 0 }.minByOrNull { it.playthrough.id }?.let { it.minutes / 60.0 / usual }
}.sorted().takeIf { it.size >= 5 }?.let { it[it.size / 2].coerceIn(.4, 3.0) }

/** How long the games at hand would take at the pace the user really plays. */
class Forecast(entries: List<GameEntry>, val today: Long) {
    /** [minutes] is null when nothing says how long the game takes. */
    data class Ahead(val entry: GameEntry, val minutes: Int?, val doneOn: Long?)

    private val open = entries.filter { it.game.shelf == Shelf.BACKLOG || (it.game.shelf == Shelf.PLAYING && it.game.status != Mode.ENDLESS) }
    val games: Int = open.size
    val tempo: Double? = tempo(entries)
    private val left = open.associateWith { it.leftFor(tempo) }
    val unknown: Int = left.values.count { it == null }
    private val known = left.values.filterNotNull()

    /** What games of unknown length are taken to need: the average of the others. */
    val guess: Int? = known.takeIf { it.isNotEmpty() }?.average()?.toInt()
    val minutes: Int = known.sum() + unknown * (guess ?: 0)

    private val logged = entries.flatMap { e -> e.playthroughs.flatMap { it.sessions } }
    private val since = today - WEEKS * 7 + 1

    /** Weeks to average over: twelve, or fewer for someone who has only just begun to log. */
    private val weeks: Double = logged.minOfOrNull { it.playedOn }?.let { first -> ((today - maxOf(first, since) + 1) / 7.0).coerceIn(1.0, WEEKS.toDouble()) } ?: 1.0
    val perWeek: Int = (logged.filter { it.playedOn in since..today }.sumOf { it.minutes } / weeks).toInt()

    /** What the user plays on a Saturday and a Sunday together. */
    val weekend: Int = (logged.filter { it.playedOn in since..today && LocalDate.ofEpochDay(it.playedOn).dayOfWeek.value >= 6 }.sumOf { it.minutes } / weeks).toInt()

    /** How much they play until [day]. */
    fun until(day: Long): Int = (perWeek * (day - today).coerceAtLeast(0) / 7).toInt()

    /** Null while nothing has been logged lately, or no length is known. */
    val doneOn: Long? = if (minutes > 0) after(minutes) else null

    /** What is being played first, then the queue, each after the one before. */
    val queue: List<Ahead> = buildList {
        var sum = 0
        val order = open.filter { it.game.shelf == Shelf.PLAYING && it.game.status != Mode.PAUSED }.sortedByDescending { it.game.touchedAt } + open.upNext()
        order.forEach { entry ->
            val need = left[entry]
            sum += need ?: guess ?: 0
            add(Ahead(entry, need, if (need != null || guess != null) after(sum) else null))
        }
    }

    private fun after(minutes: Int): Long? = if (perWeek <= 0) null else (today + ceil(minutes * 7.0 / perWeek).toLong()).takeIf { it - today < 100 * 365 }
}
