package app.backlit.ui

import app.backlit.data.Shelf
import app.backlit.data.Mode
import app.backlit.mark
import app.backlit.tr
import app.backlit.data.Game
import app.backlit.data.GameEntry
import app.backlit.data.Ownership
import app.backlit.data.Service

/** What the stores call the kinds of games, and Backlit the ways to play them. Kept in English, as they tell games apart, and put into words when they are shown. */
@Suppress("unused") private val KINDS = listOf(
    mark("Action"), mark("Adventure"), mark("RPG"), mark("Strategy"), mark("Shooter"), mark("Casual"), mark("Simulation"), mark("Puzzle"), mark("Arcade"), mark("Platformer"), mark("Racing"),
    mark("Sports"), mark("Fighting"), mark("Family"), mark("Board Games"), mark("Educational"), mark("Card"), mark("Indie"), mark("Online"), mark("Music"),
)

/** "Action, Indie", in the user's language. */
fun kinds(names: String): String = if (names.isEmpty()) "" else names.split(",").joinToString(", ") { tr(it.trim()) }

/** Lists a game is on without anyone putting it there. Worked out each time, so they are never out of date. */
fun automaticLists(game: Game): List<String> = (game.genreNames + game.traitNames + game.moodNames + listOfNotNull(game.lengthName, game.going, game.service?.takeIf { it != Service.OTHER && game.ownership == Ownership.SUBSCRIPTION }?.label, mark("Lent out").takeIf { game.lentTo.isNotBlank() })).distinct()

/** Games in Playing that are not simply being played. */
internal val MODES = listOf(Mode.PAUSED.english, Mode.ENDLESS.english)
private val Game.going: String? get() = status?.english?.takeIf { shelf == Shelf.PLAYING && it in MODES }

private val LENGTHS = listOf(mark("Under 10 hours"), mark("10 to 40 hours"), mark("Over 40 hours"))

/** Each kind of automatic list with how many games are on it, fullest first. Empty kinds are left out. */
fun automaticCounts(entries: List<GameEntry>): List<Pair<String, List<Pair<String, Int>>>> {
    fun count(names: (Game) -> List<String>) = entries.flatMap { names(it.game).distinct() }.groupingBy { it }.eachCount().toList()
        .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })
    val genres = count { it.genreNames }
    return listOf(
        tr("Playing") to count { listOfNotNull(it.going) },
        tr("Genre") to genres,
        tr("Kind of game") to count { it.traitNames }.filter { (name, _) -> genres.none { it.first == name } },
        tr("Usual length") to count { listOfNotNull(it.lengthName) }.sortedBy { LENGTHS.indexOf(it.first) },
        tr("Mood") to count { it.moodNames },
        tr("Your copy") to count { game -> listOfNotNull(game.service?.takeIf { it != Service.OTHER && game.ownership == Ownership.SUBSCRIPTION }?.label, mark("Lent out").takeIf { game.lentTo.isNotBlank() }) },
    ).filter { it.second.isNotEmpty() }
}
