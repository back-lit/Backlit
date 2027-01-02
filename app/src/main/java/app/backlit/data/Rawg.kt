package app.backlit.data

import kotlin.math.roundToInt
import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException

@Serializable
data class RawgGame(
    val id: Long,
    val slug: String = "",
    val name: String,
    val released: String? = null,
    @SerialName("background_image") val image: String? = null,
    val platforms: List<PlatformSlot>? = null,
    val genres: List<Named>? = null,
    /** Average hours, or 0 when unknown. */
    val playtime: Int = 0,
    val tags: List<Named>? = null,
    /** Players' average out of 5, or 0 when there is none. */
    val rating: Double = 0.0,
    @SerialName("ratings_count") val ratings: Int = 0,
) {
    @Serializable data class PlatformSlot(val platform: Named)
    @Serializable data class Named(val name: String)

    val year: Int? get() = released?.take(4)?.toIntOrNull()
    val platformNames: List<String> get() = platforms.orEmpty().map { it.platform.name }

    fun toGame() = Game(
        title = name,
        year = year,
        genres = genres.orEmpty().map { genre(it.name) }.distinct().take(2).joinToString(", "),
        platforms = platformNames.joinToString("|"),
        rawgId = id,
        rawgSlug = slug.ifEmpty { null },
        coverUrl = image,
        typicalHours = playtime.takeIf { it > 0 },
        detailsTried = true,
        releasedOn = released?.let(::dayOf),
        others = (rating * 20).roundToInt().takeIf { it > 0 && ratings >= 5 },
        othersVotes = ratings,
        othersAskedAt = System.currentTimeMillis(),
        traits = Traits.from(tags.orEmpty().map { it.name }).joinToString("|"),
    )
}

/** "2027-03-12" as an epoch day. */
internal fun dayOf(date: String): Long? = try { LocalDate.parse(date).toEpochDay() } catch (e: DateTimeParseException) { null }

enum class RawgProblem { NO_KEY, KEY_REFUSED, LIMIT, OFFLINE, SERVER }

class RawgException(val problem: RawgProblem) : Exception(problem.name)

class Rawg(private val baseUrl: String = "https://api.rawg.io/api") {
    @Serializable private data class Page(val results: List<RawgGame> = emptyList())

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    @Serializable private data class Details(
        @SerialName("description_raw") val text: String = "",
        val slug: String = "",
        val released: String? = null,
        val genres: List<RawgGame.Named> = emptyList(),
        val tags: List<RawgGame.Named> = emptyList(),
    )
    @Serializable private data class Shots(val results: List<Shot> = emptyList())
    @Serializable private data class Shot(val image: String = "")

    /** Description and screenshots. Throws IOException when RAWG gives no usable answer. */
    suspend fun about(id: Long, key: String): About {
        val ask = "key=${key.trim().encoded()}"
        val details = parse<Details>(lookup("$baseUrl/games/$id?$ask"))
        val shots = parse<Shots>(lookup("$baseUrl/games/$id/screenshots?$ask")).results
        return About(
            // Some entries repeat the whole text in Spanish after the English one.
            Source.RAWG, tidy(details.text.substringBefore("\nEspa\u00F1ol")), shots.map { it.image }.filter { it.startsWith("https://") },
            if (details.slug.isEmpty()) "https://rawg.io" else "https://rawg.io/games/${details.slug}",
            details.released?.take(4)?.toIntOrNull(), details.genres.map { genre(it.name) }.distinct().take(2).joinToString(", "),
            Traits.from(details.tags.map { it.name }),
        )
    }

    /** The release date as it stands now, or null while there is none. */
    suspend fun released(id: Long, key: String): Long? = parse<Details>(lookup("$baseUrl/games/$id?key=${key.trim().encoded()}")).released?.let(::dayOf)

    /** Players' average in tenths, when there is one, and how many of them gave it. */
    suspend fun score(id: Long, key: String): Pair<Int?, Int> = parse<RawgGame>(lookup("$baseUrl/games/$id?key=${key.trim().encoded()}")).toGame().let { it.others to (it.othersVotes ?: 0) }

    /** The other games of a series, or none. RAWG gives the group no name, so it gets one from the titles. */
    suspend fun series(game: Game, id: Long, key: String): FoundSeries? {
        val others = parse<Page>(lookup("$baseUrl/games/$id/game-series?key=${key.trim().encoded()}&page_size=40")).results.filter { it.id != id }
        if (others.isEmpty()) return null
        val name = seriesName(game.title, others.map { it.name })
        val self = Volume(name, game.title, game.releasedOn, game.year, game.wideUrl ?: game.coverUrl?.ifEmpty { null }, id)
        return FoundSeries(name, (listOf(self) + others.map { Volume(name, it.name, it.released?.let(::dayOf), it.year, it.image, it.id) }).distinctBy { plain(it.title) })
    }

    suspend fun search(query: String, key: String, pageSize: Int = 20): List<RawgGame> = withContext(Dispatchers.IO) {
        if (key.isBlank()) throw RawgException(RawgProblem.NO_KEY)
        val url = "$baseUrl/games?key=${key.trim().encoded()}&search=${query.trim().encoded()}&page_size=$pageSize"
        val body = try {
            val (status, text) = fetch(url)
            when (status) {
                200 -> text
                401, 403 -> throw RawgException(RawgProblem.KEY_REFUSED)
                429 -> throw RawgException(RawgProblem.LIMIT)
                else -> throw RawgException(RawgProblem.SERVER)
            }
        } catch (e: IOException) {
            throw RawgException(RawgProblem.OFFLINE)
        }
        try {
            json.decodeFromString<Page>(body).results
        } catch (e: SerializationException) {
            throw RawgException(RawgProblem.SERVER)
        }
    }
}
