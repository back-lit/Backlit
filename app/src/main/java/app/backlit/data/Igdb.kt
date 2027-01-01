package app.backlit.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.math.roundToInt

/** What IGDB knows about one game. Times are in minutes. */
data class IgdbGame(
    val id: Long,
    val score: Int? = null,
    /** What players give it, without the critics, out of 100, and how many did. */
    val byPlayers: Int? = null,
    val votes: Int = 0,
    val toStory: Int? = null,
    val toExtras: Int? = null,
    val toAll: Int? = null,
    val developer: String = "",
    val publisher: String = "",
    val players: String = "",
    val releasedOn: Long? = null,
)

/** IGDB, the games database run by Twitch. It takes a free Twitch developer key in two parts, and allows four questions a second. */
class Igdb(private val baseUrl: String = "https://api.igdb.com/v4", private val tokenUrl: String = "https://id.twitch.tv/oauth2/token") {
    @Serializable private data class Token(@SerialName("access_token") val value: String = "", @SerialName("expires_in") val seconds: Long = 0)
    @Serializable private data class Named(val name: String = "")
    @Serializable private data class Company(val company: Named = Named(), val developer: Boolean = false, val publisher: Boolean = false)
    @Serializable private data class Entry(
        val id: Long, val name: String = "",
        @SerialName("first_release_date") val released: Long? = null,
        @SerialName("total_rating") val rating: Double? = null,
        @SerialName("total_rating_count") val ratings: Int = 0,
        @SerialName("rating") val byPlayers: Double? = null,
        @SerialName("rating_count") val votes: Int = 0,
        val collections: List<Group> = emptyList(),
        @SerialName("similar_games") val similar: List<Member> = emptyList(),
        @SerialName("involved_companies") val companies: List<Company> = emptyList(),
        @SerialName("game_modes") val modes: List<Named> = emptyList(),
        val genres: List<Named> = emptyList(),
        val platforms: List<Named> = emptyList(),
        val summary: String = "",
        val slug: String = "",
        val cover: Picture? = null,
        val screenshots: List<Picture> = emptyList(),
        @SerialName("external_games") val outside: List<Outside> = emptyList(),
        @SerialName("version_parent") val versionOf: Long? = null,
    )
    @Serializable private data class Outside(val uid: String = "", @SerialName("external_game_source") val shop: Int = 0)
    @Serializable private data class Group(val name: String = "", val games: List<Member> = emptyList())
    @Serializable private data class Picture(@SerialName("image_id") val id: String = "")
    @Serializable private data class Member(
        val id: Long = 0, val name: String = "", @SerialName("first_release_date") val released: Long? = null, val cover: Picture? = null,
        @SerialName("game_type") val type: Int = 0, @SerialName("version_parent") val versionOf: Long? = null,
    )
    @Serializable private data class Times(val hastily: Long = 0, val normally: Long = 0, val completely: Long = 0)

    private class Pass(val id: String, val secret: String, val token: String, val until: Long)
    private var pass: Pass? = null
    /** Whole games in IGDB's list of kinds: a main game, one that stands alone, a remake, a remaster or a new version. Not an add-on, a bundle, a port or a mod. */
    private val WHOLE = setOf(0, 4, 8, 9, 10)
    private val turn = Mutex()

    /** Null when IGDB does not know the game. Throws IOException when it gives no usable answer. */
    suspend fun find(game: Game, id: String, secret: String): IgdbGame? {
        val fields = "fields name,first_release_date,total_rating,total_rating_count,rating,rating_count,involved_companies.company.name,involved_companies.developer,involved_companies.publisher,game_modes.name;"
        // The user's choice goes first, then the number a series brought with it.
        val byNumber = game.igdbId?.let { ask<Entry>("games", "$fields where id = $it; limit 1;", id, secret).firstOrNull() }
        // 1 is Steam in IGDB's list of stores.
        val byStore = if (byNumber != null) null else (if (game.matched) game.priceId ?: game.steamAppId else game.steamAppId)?.let { ask<Entry>("games", "$fields where external_games.uid = \"$it\" & external_games.external_game_source = 1; limit 1;", id, secret).firstOrNull() }
        val match = byNumber ?: byStore ?: run {
            val name = game.title.replace(Regex("\\s*\\((19|20)\\d{2}\\)$"), "").replace(Regex("[\"\\\\;™®©]"), " ").trim()
            val found = ask<Entry>("games", "search \"$name\"; $fields limit 20;", id, secret).filter { plain(it.name) == plain(name) && (!game.matched || it.year == game.year) }
            // Remakes often share a title. The nearest year is the one meant.
            if (game.year == null) found.maxByOrNull { it.ratings } else found.minByOrNull { abs((it.day?.let { day -> java.time.LocalDate.ofEpochDay(day).year } ?: 0) - game.year) }
        } ?: return null
        val times = ask<Times>("game_time_to_beats", "fields hastily,normally,completely; where game_id = ${match.id}; limit 1;", id, secret).firstOrNull()
        fun minutes(seconds: Long?) = seconds?.let { (it / 60).toInt() }?.takeIf { it > 0 }
        return IgdbGame(
            match.id, match.rating?.roundToInt()?.takeIf { match.ratings >= 5 && it in 1..100 },
            match.byPlayers?.roundToInt()?.takeIf { it in 1..100 }, match.votes,
            minutes(times?.hastily), minutes(times?.normally), minutes(times?.completely),
            match.companies.filter { it.developer }.map { it.company.name }.take(2).joinToString(", "),
            match.companies.filter { it.publisher }.map { it.company.name }.take(2).joinToString(", "),
            players(match.modes.map { it.name }), match.day,
        )
    }

    /** Games whose titles are like [title], for the user to pick from. */
    suspend fun search(title: String, id: String, secret: String): List<Match> {
        val name = title.replace(Regex("[\"\\\\;\u2122\u00AE\u00A9]"), " ").trim()
        if (name.isEmpty()) return emptyList()
        return ask<Entry>("games", "search \"$name\"; fields name,first_release_date,cover.image_id,platforms.name,version_parent,external_games.uid,external_games.external_game_source; limit 20;", id, secret)
            .filter { it.name.isNotBlank() && it.versionOf == null }.map { found ->
                Match(
                    found.name, found.year, found.cover?.let(::boxOf), found.day, found.outside.firstOrNull { it.shop == 1 }?.uid?.toLongOrNull(), found.id,
                    platforms = found.platforms.joinToString("|") { it.name.replace("PC (Microsoft Windows)", "PC") },
                )
            }
    }

    /** What IGDB writes about a game, for one that no store describes. Null when it has nothing. */
    suspend fun about(igdbId: Long, id: String, secret: String): About? {
        val found = ask<Entry>("games", "fields name,slug,summary,first_release_date,screenshots.image_id,genres.name,game_modes.name,involved_companies.company.name,involved_companies.developer,involved_companies.publisher; where id = $igdbId; limit 1;", id, secret).firstOrNull() ?: return null
        return About(
            Source.IGDB, tidy(found.summary), found.screenshots.filter { it.id.isNotEmpty() }.map { "https://images.igdb.com/igdb/image/upload/t_1080p/${it.id}.jpg" },
            if (found.slug.isEmpty()) "https://www.igdb.com" else "https://www.igdb.com/games/${found.slug}", found.year,
            found.genres.map { genre(it.name) }.distinct().take(2).joinToString(", "),
            developer = found.companies.filter { it.developer }.map { it.company.name }.take(2).joinToString(", "),
            publisher = found.companies.filter { it.publisher }.map { it.company.name }.take(2).joinToString(", "),
            players = players(found.modes.map { it.name }), releasedOn = found.day, title = found.name,
        )
    }

    private fun boxOf(picture: Picture) = picture.id.takeIf { it.isNotEmpty() }?.let { "https://images.igdb.com/igdb/image/upload/t_cover_big_2x/$it.jpg" }

    /** The series a game is in, with its other games. Null when it is in none. */
    suspend fun series(igdbId: Long, id: String, secret: String): FoundSeries? {
        val about = MEMBER.joinToString(",") { "collections.games.$it" }
        val groups = ask<Entry>("games", "fields name,collections.name,$about; where id = $igdbId; limit 1;", id, secret).firstOrNull()?.collections.orEmpty()
        return groups.map { group ->
            FoundSeries(group.name, group.games.mapNotNull { it.inSeries(group.name) }.distinctBy { plain(it.title) })
            // A game can be in a small series and in the large one around it. The small one says more.
        }.filter { it.name.isNotBlank() && it.volumes.size > 1 }.minByOrNull { it.volumes.size }
    }

    /** Games that IGDB finds like this one, in its own order. */
    suspend fun similar(igdbId: Long, id: String, secret: String): List<Volume> =
        ask<Entry>("games", "fields name,${MEMBER.joinToString(",") { "similar_games.$it" }}; where id = $igdbId; limit 1;", id, secret).firstOrNull()?.similar.orEmpty().mapNotNull { it.inSeries("") }.filter { it.igdbId != igdbId }.distinctBy { plain(it.title) }

    private val MEMBER = listOf("name", "first_release_date", "cover.image_id", "game_type", "version_parent")

    private fun Member.inSeries(series: String): Volume? {
        if (type !in WHOLE || versionOf != null || name.isBlank()) return null
        val day = released?.let(::dayAt)
        return Volume(series, name, day, day?.let { on -> java.time.LocalDate.ofEpochDay(on).year }, cover?.let(::boxOf), igdbId = id)
    }

    /** Throws when the key is refused or there is no connection. */
    suspend fun check(id: String, secret: String) { ask<Entry>("games", "fields name; limit 1;", id, secret) }

    private val Entry.day get() = released?.let(::dayAt)
    private val Entry.year get() = day?.let { java.time.LocalDate.ofEpochDay(it).year }
    private fun dayAt(seconds: Long) = Instant.ofEpochSecond(seconds).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()

    private suspend inline fun <reified T> ask(what: String, question: String, id: String, secret: String): List<T> {
        var (status, body) = post(what, question, id, token(id, secret))
        if (status == 401) {
            // The pass ran out early. One new one, then it is the key.
            pass = null
            post(what, question, id, token(id, secret)).let { status = it.first; body = it.second }
        }
        if (status != 200) throw LookupException(refused = status == 401 || status == 403, busy = status == 429 || status >= 500)
        return parse(body)
    }

    private suspend fun post(what: String, question: String, id: String, token: String) = withContext(Dispatchers.IO) {
        http("$baseUrl/$what", mapOf("Client-ID" to id, "Authorization" to "Bearer $token", "Content-Type" to "text/plain"), question)
    }

    /** Twitch swaps the key for a pass that lasts about two months. */
    private suspend fun token(id: String, secret: String): String = turn.withLock {
        val now = System.currentTimeMillis()
        pass?.takeIf { it.id == id && it.secret == secret && it.until > now }?.let { return it.token }
        val (status, body) = withContext(Dispatchers.IO) {
            http(tokenUrl, mapOf("Content-Type" to "application/x-www-form-urlencoded"), "client_id=${id.encoded()}&client_secret=${secret.encoded()}&grant_type=client_credentials")
        }
        // Twitch says 400 to an unknown id and 403 to a wrong secret.
        if (status != 200) throw LookupException(refused = status in listOf(400, 401, 403))
        val token = parse<Token>(body)
        if (token.value.isEmpty()) throw LookupException(refused = false)
        pass = Pass(id, secret, token.value, now + token.seconds * 1000 - 60_000)
        token.value
    }
}
