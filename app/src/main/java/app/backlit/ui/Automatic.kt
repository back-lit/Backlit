package app.backlit.ui

import app.backlit.data.Game
import app.backlit.data.GameEntry
import app.backlit.data.Ownership
import app.backlit.data.Service

/** Lists a game is on without anyone putting it there. Worked out each time, so they are never out of date. */
fun automaticLists(game: Game): List<String> = (game.genreNames + game.traitNames + game.moodNames + listOfNotNull(game.lengthName, game.service?.takeIf { it != Service.OTHER && game.ownership == Ownership.SUBSCRIPTION }?.label, "Lent out".takeIf { game.lentTo.isNotBlank() })).distinct()

private val LENGTHS = listOf("Under 10 hours", "10 to 40 hours", "Over 40 hours")

/** Each kind of automatic list with how many games are on it, fullest first. Empty kinds are left out. */
fun automaticCounts(entries: List<GameEntry>): List<Pair<String, List<Pair<String, Int>>>> {
    fun count(names: (Game) -> List<String>) = entries.flatMap { names(it.game).distinct() }.groupingBy { it }.eachCount().toList()
        .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })
    val genres = count { it.genreNames }
    return listOf(
        "Genre" to genres,
        "Kind of game" to count { it.traitNames }.filter { (name, _) -> genres.none { it.first == name } },
        "Usual length" to count { listOfNotNull(it.lengthName) }.sortedBy { LENGTHS.indexOf(it.first) },
        "Mood" to count { it.moodNames },
        "Your copy" to count { game -> listOfNotNull(game.service?.takeIf { it != Service.OTHER && game.ownership == Ownership.SUBSCRIPTION }?.label, "Lent out".takeIf { game.lentTo.isNotBlank() }) },
    ).filter { it.second.isNotEmpty() }
}
