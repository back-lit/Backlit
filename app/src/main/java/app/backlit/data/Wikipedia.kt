package app.backlit.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlin.math.abs

/** True for a box that [Wikipedia] shows. */
fun isWikiBox(picture: Any?) = picture is String && picture.startsWith("https://upload.wikimedia.org/")

/** Box art of games that Steam does not sell, from the article about each. Needs no key. */
class Wikipedia(private val baseUrl: String = "https://en.wikipedia.org/w/api.php") {
    @Serializable private data class Reply(val query: Found = Found())
    @Serializable private data class Found(val normalized: List<Moved> = emptyList(), val redirects: List<Moved> = emptyList(), val pages: List<Page> = emptyList())
    @Serializable private data class Moved(val from: String, val to: String)
    @Serializable private data class Page(val title: String = "", val description: String = "", val original: Picture? = null)
    @Serializable private data class Picture(val source: String = "", val width: Int = 0, val height: Int = 0)

    /** The address of each box that was found. Throws an IOException when Wikipedia does not answer. */
    suspend fun boxes(games: List<Wanted>): Map<Wanted, String> = games.distinct().chunked(50 / NAMES).flatMap { some ->
        val names = some.associateWith { names(it) }
        val found = pages(names.values.flatten().distinct())
        val moved = (found.normalized + found.redirects).associate { it.from to it.to }; val pages = found.pages.associateBy { it.title }
        names.mapNotNull { (game, all) ->
            all.firstNotNullOfOrNull { name -> var at = name; repeat(3) { at = moved[at] ?: at }; pages[at]?.takeIf { it.tellsOf(game, all.first().substringBefore(" (")) }?.original?.takeIf { it.isBox }?.source?.substringBefore('?') }?.let { game to it }
        }
    }.toMap()

    /** The box in each of these articles, by their exact names. */
    suspend fun boxesOf(articles: List<String>): Map<String, String> = pages(articles.distinct().take(50)).pages.mapNotNull { page -> page.original?.takeIf { it.isBox }?.let { page.title to it.source.substringBefore('?') } }.toMap()

    private suspend fun pages(titles: List<String>): Found {
        val (status, body) = withContext(Dispatchers.IO) {
            http("$baseUrl?action=query&format=json&formatversion=2&redirects=1&prop=pageimages%7Cdescription&piprop=original&pilicense=any&pilimit=50&titles=${titles.joinToString("|").encoded()}")
        }
        if (status != 200) throw LookupException(refused = false, busy = true)
        return parse<Reply>(body).query
    }

    /** Articles are named after the game alone only when nothing else has that name. */
    private fun names(game: Wanted): List<String> {
        val title = game.title.replace(Regex("[\\[\\]{}|#<>_®™©\\s]+"), " ").trim()
        return listOfNotNull(game.year?.let { "$title ($it video game)" }, "$title (video game)", title)
    }

    /** An article says in a few words what it is about, such as "2017 video game". One of another year is of another game with that name. */
    private fun Page.tellsOf(game: Wanted, name: String): Boolean {
        if ("video game" !in description && !title.endsWith("video game)") || "series" in description || "franchise" in description) return false
        val year = Regex("\\b(19|20)\\d\\d\\b").find(description)?.value?.toInt()
        // A later edition leads to the article of the game itself.
        return year == null || game.year == null || abs(year - game.year) <= 1 || plain(title.substringBefore(" (")) != plain(name)
    }

    /** What is wide is a logo or a scene. */
    private val Picture.isBox get() = isWikiBox(source) && !source.substringBefore('?').endsWith(".svg", ignoreCase = true) && width > 0 && height >= width * .95

    private companion object { const val NAMES = 3 }
}

/** A game whose box is looked for. */
data class Wanted(val title: String, val year: Int?)
