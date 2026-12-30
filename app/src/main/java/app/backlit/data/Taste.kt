package app.backlit.data

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.map

/** What the user's own scores say. Everything is in tenths, like the scores. */
class Taste(entries: List<GameEntry>) {
    data class Group(val name: String, val average: Int, val games: Int)
    /** [by] is above 0 when the user liked it more than others did. */
    data class Gap(val entry: GameEntry, val crowd: Crowd, val by: Int)

    val rated: List<GameEntry> = entries.filter { it.game.tenths != null }
    val average: Int? = mean(rated)

    /** One game says nothing about a genre, so two are needed. */
    val genres: List<Group> = groups(2) { it.game.genreNames }
    val platforms: List<Group> = groups(1) { e -> e.playthroughs.map { it.playthrough.platform.trim() }.filter { it.isNotEmpty() } }
    val lengths: List<Group> = groups(1) { listOfNotNull(it.game.lengthName) }

    val moods: List<Group> = groups(2) { it.game.moodNames }
    /** The user's average for each part of a game, over the games where they scored it. */
    val parts: List<Group> = listOf("Story", "Gameplay", "Art", "Sound").mapIndexedNotNull { i, name ->
        entries.mapNotNull { it.game.parts[i].second }.takeIf { it.size >= 2 }?.let { Group(name, it.average().roundToInt(), it.size) }
    }.sortedByDescending { it.average }
    /** Why games were dropped, the most common reason first. */
    val reasons: List<Pair<DropReason, Int>> = entries.filter { it.game.shelf == Shelf.DROPPED }.mapNotNull { it.game.dropReason }.groupingBy { it }.eachCount().toList().sortedByDescending { it.second }

    private val gaps = rated.mapNotNull { e -> e.game.crowd?.let { Gap(e, it, e.game.tenths!! - it.tenths) } }
    val compared: Int = gaps.size
    /** How far above or below other players the user scores on the whole. */
    val lean: Int? = gaps.takeIf { it.isNotEmpty() }?.map { it.by }?.average()?.roundToInt()
    /** Where the other scores are from, the source of most of them first. */
    val sources: List<String> = gaps.groupingBy { it.crowd.from }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
    /** The games they disagree on most. Less than a full point is not a disagreement. */
    val differ: List<Gap> = gaps.filter { abs(it.by) >= 10 }.sortedWith(compareByDescending<Gap> { abs(it.by) }.thenBy { it.entry.game.title }).take(6)

    private fun groups(least: Int, names: (GameEntry) -> List<String>) = rated.flatMap { e -> names(e).distinct().map { it to e } }
        .groupBy({ it.first }, { it.second }).filterValues { it.size >= least }
        .map { (name, games) -> Group(name, mean(games)!!, games.size) }
        .sortedWith(compareByDescending<Group> { it.average }.thenByDescending { it.games }.thenBy { it.name })

    private fun mean(games: List<GameEntry>) = games.mapNotNull { it.game.tenths }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
}
