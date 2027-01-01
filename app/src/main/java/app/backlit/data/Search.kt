package app.backlit.data

import java.io.IOException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** One line of a search. [picture] is what the list shows, which can be an app icon that is no cover. */
data class Hit(val key: String, val game: Game, val detail: String, val picture: String? = game.coverUrl)

/**
 * What a search found. [onlyStores] says that only shops answered, so games that never came to PC or a phone are missing.
 * [refused] is why the user's own RAWG key did not help.
 */
data class Hits(val all: List<Hit>, val onlyStores: Boolean = false, val refused: RawgProblem? = null)

/** Looks for a game to add. Works without any key, through the shops, and better with one. */
class Search(private val settings: Settings, private val rawg: Rawg, private val igdb: Igdb, private val steam: SteamStore, private val apps: AppStore, private val wikidata: Wikidata, private val wikipedia: Wikipedia) {
    /** Throws a [RawgException] when nobody could be reached. */
    suspend fun games(title: String): Hits {
        val saved = settings.values.first()
        var refused: RawgProblem? = null
        if (saved.rawgKey.isNotBlank()) try {
            return Hits(rawg.search(title, saved.rawgKey).map { Hit("rawg${it.id}", it.toGame(), it.platformNames.take(3).joinToString(", ")) })
        } catch (e: RawgException) {
            // A phone without a connection reaches nobody else either.
            if (e.problem == RawgProblem.OFFLINE) throw e
            refused = e.problem
        }
        return coroutineScope {
            var asked = 0
            val failures = mutableListOf<IOException>()
            suspend fun <T> quietly(ask: suspend () -> List<T>): List<T> { asked++; return try { ask() } catch (e: IOException) { failures += e; emptyList() } }
            var all = saved.igdbReady
            val known = async { if (saved.igdbReady) quietly { igdb.search(title, saved.igdbId, saved.igdbSecret) } else quietly { wikidata.search(title).also { all = true } }.let { boxed(it) } }
            val sold = async { quietly { steam.search(title) } }
            val mobile = async { quietly { apps.search(title) } }
            val found = found(title, together(known.await(), emptyList(), sold.await()), mobile.await())
            if (found.isEmpty() && failures.size == asked) throw RawgException(if (failures.any { it is LookupException }) RawgProblem.SERVER else RawgProblem.OFFLINE)
            Hits(found, onlyStores = !all, refused = refused)
        }
    }

    /** With the boxes of those that Steam has none of. Without an answer they stay as they are. */
    private suspend fun boxed(games: List<Match>): List<Match> {
        val without = games.filter { it.picture == null && it.article != null }
        val boxes = try { if (without.isEmpty()) emptyMap() else wikipedia.boxesOf(without.map { it.article!! }) } catch (e: IOException) { emptyMap() }
        return games.map { if (it.picture == null) it.copy(picture = boxes[it.article]) else it }
    }
}

/** One list from the databases and the shops. A phone game that is on the list already only adds its platform. The exact title leads. */
internal fun found(title: String, matches: List<Match>, apps: List<AppleApp>): List<Hit> {
    val phone = apps.associateBy { plain(nameOf(it)) }
    val wanted = plain(title)
    val listed = matches.map { match ->
        val here = plain(match.title) in phone && MOBILE.none { it in match.platforms.split("|") }
        val game = match.toGame().let { if (here) it.copy(platforms = listOf(it.platforms, MOBILE.joinToString("|")).filter(String::isNotEmpty).joinToString("|")) else it }
        val names = match.platforms.split("|").filter { it.isNotBlank() && it !in MOBILE }.take(if (here) 2 else 3) + if (here || MOBILE.any { it in match.platforms.split("|") }) listOf("Mobile") else emptyList()
        Hit(match.igdbId?.let { "igdb$it" } ?: match.steamId?.let { "steam$it" } ?: "other${match.title}${match.year}", game, names.distinct().take(3).joinToString(", "))
    }
    val only = phone.filterKeys { key -> matches.none { plain(it.title) == key } }.values.map { app ->
        val about = app.about()
        Hit("app${app.link.ifEmpty { app.name }}", Game(title = nameOf(app), year = about.year, genres = about.genres, platforms = MOBILE.joinToString("|")), "Mobile", app.icon)
    }
    return (listed + only).distinctBy { it.key }.sortedByDescending { plain(it.game.title) == wanted }
}

/** Without what a shop puts behind the title, such as "Threes: The game". A title that is a series and a name keeps both. */
private fun nameOf(app: AppleApp) = app.name.split(" - ", "\u2013", "\u2014", "|").first().trim()

private val MOBILE = listOf("Android", "iOS")

internal fun Match.toGame() = Game(title = title, year = year, coverUrl = picture, priceId = steamId, igdbId = igdbId, releasedOn = releasedOn, platforms = platforms)

/** The entry that already has the game of a search. Titles only count when the years do not speak against it. */
fun List<GameEntry>.having(game: Game): GameEntry? =
    find { e -> game.rawgId != null && e.game.rawgId == game.rawgId || game.igdbId != null && e.game.igdbId == game.igdbId || game.priceId != null && (e.game.storeId == game.priceId || e.game.priceId == game.priceId) }
        ?: if (game.rawgId != null) null else find { e -> plain(e.game.title) == plain(game.title) && (e.game.year == null || game.year == null || kotlin.math.abs(e.game.year - game.year) <= 1) }
