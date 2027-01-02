package app.backlit.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

/** A year, one month of it, or with the year 0 everything there is, told in a few facts. Hours are logged sessions only. */
class Recap(entries: List<GameEntry>, val year: Int, val month: Int? = null, unlocked: List<Feat> = emptyList()) {
    val days: LongRange = if (year == 0) Long.MIN_VALUE..Long.MAX_VALUE else if (month == null) yearDays(year) else YearMonth.of(year, month).let { it.atDay(1).toEpochDay()..it.atEndOfMonth().toEpochDay() }
    private val before: LongRange = if (year == 0) LongRange.EMPTY else if (month == null) yearDays(year - 1) else YearMonth.of(year, month).minusMonths(1).let { it.atDay(1).toEpochDay()..it.atEndOfMonth().toEpochDay() }
    private val sessions = entries.sessions(days)

    val minutes: Int = sessions.sumOf { it.second.minutes }
    val minutesBefore: Int = entries.sessions(before).sumOf { it.second.minutes }
    val daysPlayed: Int = sessions.map { it.second.playedOn }.distinct().size

    /** Most played first, with the minutes. */
    val most: List<Pair<GameEntry, Int>> = sessions.groupBy({ it.first }, { it.second.minutes }).map { (e, all) -> e to all.sum() }.sortedByDescending { it.second }
    /** The same for games that were new to the user in this time. */
    val fresh: List<Pair<GameEntry, Int>> = if (year == 0) emptyList() else most.filter { (e, _) -> e.began in days }
    /** How much of the time went to them, in percent. */
    val freshShare: Int? = if (fresh.isEmpty() || minutes == 0) null else (fresh.sumOf { it.second } * 100L / minutes).toInt()
    /** What was unlocked, the rarest first. */
    val feats: List<Pair<GameEntry, Feat>> = entries.associateBy { it.game.id }.let { by -> unlocked.filter { it.doneOn != null && it.doneOn in days }.mapNotNull { f -> by[f.gameId]?.let { it to f } } }.sortedBy { it.second.share ?: 101.0 }
    val finishes: Int = entries.finishes(days).size
    val finished: List<GameEntry> = entries.finishes(days).map { it.entry }.distinctBy { it.game.id }
    /** The best rated of what was played or finished. */
    val best: List<GameEntry> = (finished + most.map { it.first }).distinctBy { it.game.id }.filter { it.game.tenths != null }.sortedWith(rankOrder)

    /** The single day with the most time in it. */
    val longest: Pair<Long, Int>? = sessions.groupBy({ it.second.playedOn }, { it.second.minutes }).map { (on, all) -> on to all.sum() }.maxByOrNull { it.second }
    val longestGame: GameEntry? = longest?.let { (on, _) -> sessions.filter { it.second.playedOn == on }.groupBy({ it.first }, { it.second.minutes }).maxByOrNull { it.value.sum() }?.key }
    val genre: Pair<String, Int>? = sessions.flatMap { (e, s) -> e.game.genreNames.map { it to s.minutes } }.groupBy({ it.first }, { it.second }).map { (name, all) -> name to all.sum() }.maxByOrNull { it.second }
    val awards: List<Pair<AwardKind, GameEntry>> = if (month != null) emptyList() else AwardKind.entries.mapNotNull { kind -> entries.find { e -> e.awards.any { it.year == year && it.kind == kind } }?.let { kind to it } }

    val empty: Boolean get() = minutes == 0 && finishes == 0

    companion object {
        /** Months of a year with anything in them, January first. */
        fun months(entries: List<GameEntry>, year: Int): List<Int> = yearDays(year).let { days ->
            (entries.sessions(days).map { it.second.playedOn } + entries.finishes(days).filter { it.playthrough.playthrough.rough != Rough.YEAR }.map { it.on }).map { LocalDate.ofEpochDay(it).monthValue }.distinct().sorted()
        }
    }
}

/** The first day it was played. Hours from before logging, without a day, lie before everything else. */
val GameEntry.began: Long get() = playthroughs.minOfOrNull { p ->
    val first = listOfNotNull(p.playthrough.startedOn, p.sessions.minOfOrNull { it.playedOn }).minOrNull()
    if (p.playthrough.startingMinutes > 0) p.playthrough.startedOn ?: Long.MIN_VALUE else first ?: Long.MAX_VALUE
} ?: Long.MAX_VALUE

/** Figures over the whole log, or one year of it. */
class Statistics(entries: List<GameEntry>, year: Int? = null) {
    data class Line(val name: String, val minutes: Int, val games: Int)

    private val days = year?.let(::yearDays) ?: Long.MIN_VALUE..Long.MAX_VALUE
    private val sessions = entries.sessions(days)

    /** By platform. Over all time, hours from before logging count as well, as they have a platform if no date. */
    val platforms: List<Line> = entries.flatMap { e -> e.playthroughs.map { p -> Triple(p.playthrough.platform.trim(), e, p.sessions.filter { it.playedOn in days }.sumOf { it.minutes } + if (year == null) p.playthrough.startingMinutes else 0) } }
        .filter { it.first.isNotEmpty() && it.third > 0 }.groupBy { it.first }
        .map { (name, all) -> Line(name, all.sumOf { it.third }, all.map { it.second.game.id }.distinct().size) }.sortedByDescending { it.minutes }

    /** Minutes on each day of the week, Monday first. */
    val weekdays: List<Int> = DayOfWeek.entries.map { day -> sessions.filter { LocalDate.ofEpochDay(it.second.playedOn).dayOfWeek == day }.sumOf { it.second.minutes } }
    val busiest: DayOfWeek? = weekdays.max().takeIf { it > 0 }?.let { DayOfWeek.entries[weekdays.indexOf(it)] }

    val minutes: Int = sessions.sumOf { it.second.minutes }
    val average: Int? = sessions.count { it.second.minutes > 0 }.takeIf { it > 0 }?.let { minutes / it }
    val longest: Pair<GameEntry, Session>? = sessions.maxByOrNull { it.second.minutes }

    /** Every year with something in it, newest first. */
    val years: List<Line> = YearReview.years(entries).map { y -> Line("$y", entries.sessions(yearDays(y)).sumOf { it.second.minutes }, entries.finishes(yearDays(y)).size) }.filter { it.minutes > 0 || it.games > 0 }

    /** Money spent on games that have a price, and the hours it bought. */
    val paid: List<GameEntry> = entries.filter { it.game.paid != null }
    val spent: Int = paid.sumOf { it.game.paid!! }
    val perHour: Int? = perHour(spent, paid.sumOf { it.minutes })
    /** Best value first. A game bought and not played yet has none. */
    val value: List<Pair<GameEntry, Int>> = paid.mapNotNull { e -> perHour(e.game.paid!!, e.minutes)?.let { e to it } }.sortedBy { it.second }
}

/** Hundredths for each hour. Less than an hour says nothing yet. */
fun perHour(paid: Int, minutes: Int): Int? = if (minutes < 60) null else (paid * 60.0 / minutes).toInt()
