package app.backlit.data

import java.text.Normalizer
import app.backlit.mark
import app.backlit.tr
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import kotlin.math.roundToInt
import android.text.Html
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import java.io.IOException
import java.util.Locale

/** What a store or database says about a game. Any part can be missing. */
data class About(
    val source: Source,
    val text: String,
    val screenshots: List<String>,
    val link: String,
    val year: Int? = null,
    val genres: String = "",
    val traits: Set<String> = emptySet(),
    val developer: String = "",
    val publisher: String = "",
    val players: String = "",
    val metacritic: Int? = null,
    val releasedOn: Long? = null,
    /** What the store calls it. Empty when nobody asked by number. */
    val title: String = "",
) {
    val isEmpty get() = text.isEmpty() && screenshots.isEmpty()
}

enum class Source(val english: String) { STEAM("Steam"), APPLE(mark("the App Store")), RAWG("RAWG"), IGDB("IGDB"), WIKIPEDIA("Wikipedia"); val label get() = tr(english) }

/** The service answered, but not with something usable. Being offline is a plain IOException. */
/** [busy] when the service itself has had enough or is down. Otherwise it only has no usable answer to this one question. */
open class LookupException(val refused: Boolean, val busy: Boolean = false) : IOException(if (refused) "Key refused" else "No usable answer") {
    /** Whether the next question can still be answered. */
    val onlyThis get() = !refused && !busy
}

private const val LONGEST = 4_000
private const val MOST_SCREENSHOTS = 10

/** Reads one JSON answer. Throws IOException for anything else, so callers can try again another time. */
internal suspend fun lookup(url: String, headers: Map<String, String> = emptyMap()): String = withContext(Dispatchers.IO) {
    val (status, body) = fetch(url, headers)
    if (status != 200) throw LookupException(refused = status == 401 || status == 403, busy = status == 429 || status >= 500)
    body
}

internal val lenient = Json { ignoreUnknownKeys = true; coerceInputValues = true }

internal inline fun <reified T> parse(body: String): T = try {
    lenient.decodeFromString<T>(body)
} catch (e: SerializationException) {
    throw LookupException(refused = false)
}

/** Store text as plain paragraphs: no tags, no entities, no runs of blank lines. */
internal fun tidy(html: String): String {
    val text = if ('<' in html || '&' in html) Html.fromHtml(html.replace("\n", "<br>"), Html.FROM_HTML_MODE_COMPACT).toString() else html
    val lines = text.replace("\r", "").replace("\uFFFC", "").lines().map { it.trim().trimStart('#') }
        .filter { line -> line.isEmpty() || line.any { it.isLetterOrDigit() } } // Rows of ==== and the like.
    return lines.joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim().shortened()
}

private fun String.shortened() = if (length <= LONGEST) this else take(LONGEST).substringBeforeLast(' ') + "\u2026"

/** The stores name the same genre differently, and a list per spelling helps nobody. */
internal fun genre(name: String) = when (name.trim().lowercase()) {
    "rpg", "role playing", "role-playing", "roleplaying", "role-playing games (rpg)" -> mark("RPG")
    "massively multiplayer" -> mark("Online")
    "platformer", "platform" -> mark("Platformer")
    "sports", "sport" -> mark("Sports")
    else -> name.trim()
}

/** Steam's features and RAWG's player tags, cut down to the few worth a list. Everything else is dropped. */
object Traits {
    private val names = mapOf(
        mark("Co-op") to setOf("co-op", "online co-op", "local co-op", "lan co-op", "shared/split screen co-op", "cooperative"),
        mark("Multiplayer") to setOf("multi-player", "multiplayer", "pvp", "online pvp", "shared/split screen pvp", "mmo", "online multiplayer", "local multiplayer"),
        mark("Split screen") to setOf("shared/split screen", "split screen", "shared/split screen co-op", "shared/split screen pvp"),
        mark("VR") to setOf("vr only", "vr supported", "vr"),
        mark("Cozy") to setOf("cozy", "relaxing", "wholesome", "cute"),
        mark("Story rich") to setOf("story rich", "narrative", "visual novel"),
        mark("Open world") to setOf("open world"),
        mark("Roguelike") to setOf("roguelike", "rogue-like", "roguelite", "rogue-lite", "action roguelike"),
        mark("Metroidvania") to setOf("metroidvania"),
        mark("Soulslike") to setOf("souls-like", "soulslike"),
        mark("Horror") to setOf("horror", "survival horror", "psychological horror"),
        mark("Turn-based") to setOf("turn-based", "turn-based strategy", "turn-based combat", "turn-based tactics"),
        mark("Difficult") to setOf("difficult"),
        mark("Pixel art") to setOf("pixel graphics", "pixel art"),
    )

    fun from(tags: List<String>): Set<String> {
        val given = tags.map { it.trim().lowercase() }.toSet()
        return names.filterValues { words -> words.any { it in given } }.keys
    }
}

/** Whether it is played alone or together, from the words Steam and IGDB use. */
internal fun players(modes: List<String>): String {
    val given = modes.map { it.lowercase() }
    return listOfNotNull(
        mark("Single player").takeIf { given.any { it.startsWith("single") } },
        mark("Co-op").takeIf { given.any { "co-op" in it || "co-operative" in it } },
        mark("Multiplayer").takeIf { given.any { it.startsWith("multi") || "pvp" in it || "mmo" in it || "battle royale" in it } },
    ).joinToString(", ")
}

/** "18 Jun, 2020" or "Jun 18, 2020", as Steam writes a full date. Anything vaguer gives null. */
internal fun storeDay(date: String): Long? = listOf("d MMM, yyyy", "MMM d, yyyy").firstNotNullOfOrNull {
    try { LocalDate.parse(date.trim(), DateTimeFormatter.ofPattern(it, Locale.ENGLISH)).toEpochDay() } catch (e: DateTimeParseException) { null }
}

/** Letters and digits only, so "Portal™" and "PORTAL" are the same title. */
internal fun plain(title: String) = title.lowercase().filter { it.isLetterOrDigit() }

private val ACCENTS = Regex("\\p{M}+")

/** What a search goes by: "Pokemon" finds "Pokémon", and "spiderman" finds "Spider-Man". */
internal fun loose(text: String) = plain(ACCENTS.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "")).ifEmpty { text.trim().lowercase() }

private val YEARED = Regex("\\s*\\((19|20)\\d{2}\\)$")

/** A title without the year some databases put behind it to tell remakes apart. Stores have none there. */
internal fun bare(title: String) = title.replace(YEARED, "").trim()

/** Those with this title. Where none is written the same, those that differ only in accents, numerals, "&" or an edition. */
internal fun <T> List<T>.called(title: String, name: (T) -> String): List<T> = filter { plain(name(it)) == plain(title) }.ifEmpty { loose(core(title)).let { wanted -> filter { loose(core(name(it))) == wanted } } }

/** Whether a title has what was typed in it. */
internal fun String.holds(typed: String) = loose(typed) in loose(this)

/** In hundredths of [currency]. [before] is the price without a discount. */
data class StorePrice(val now: Int, val before: Int, val currency: String)

/** A game's page in the Steam store. */
fun steamPage(appId: Long) = "https://store.steampowered.com/app/$appId"

/** Steam's public store details. Needs no key. Valve does not document it, so every field is optional here. */
class SteamStore(private val baseUrl: String = "https://store.steampowered.com") {
    @Serializable private data class Reply(val success: Boolean = false, val data: Data? = null)
    @Serializable private data class Data(
        val name: String = "",
        @SerialName("short_description") val short: String = "",
        @SerialName("about_the_game") val long: String = "",
        val screenshots: List<Shot> = emptyList(),
        @SerialName("release_date") val release: Release = Release(),
        val genres: List<Genre> = emptyList(),
        val categories: List<Genre> = emptyList(),
        val developers: List<String> = emptyList(),
        val publishers: List<String> = emptyList(),
        val metacritic: Critics? = null,
    )
    @Serializable private data class Critics(val score: Int = 0)
    @Serializable private data class Reviews(@SerialName("query_summary") val summary: Summary = Summary()) {
        @Serializable data class Summary(@SerialName("total_positive") val liked: Int = 0, @SerialName("total_reviews") val all: Int = 0)
    }
    @Serializable private data class Shot(@SerialName("path_full") val full: String = "")
    @Serializable private data class Release(val date: String = "")
    @Serializable private data class Genre(val description: String = "")

    @Serializable private data class Found(val items: List<Item> = emptyList())
    @Serializable private data class Item(val type: String = "", val id: Long = 0, val name: String = "")

    /** Games whose titles match, best first. Software, soundtracks and bundles are left out. */
    suspend fun search(title: String): List<StoreGame> =
        parse<Found>(lookup("$baseUrl/api/storesearch/?term=${title.trim().encoded()}&l=english&cc=US")).items.filter { it.type == "app" && it.id > 0 && it.name.isNotBlank() }.map { StoreGame(it.name, null, it.id) }

    /** The share of reviews that recommend it, in percent. Null while there are too few to mean much, or when Steam does not say. */
    suspend fun liked(appId: Long): Int? {
        val (status, body) = withContext(Dispatchers.IO) { http("$baseUrl/appreviews/$appId?json=1&language=all&purchase_type=all&num_per_page=0", redirects = false) }
        if (status != 200) throw LookupException(refused = false)
        val found = parse<Reviews>(body).summary
        return if (found.all < 10) null else (found.liked * 100.0 / found.all).roundToInt()
    }

    /** The store number of the game with this title, or null when Steam does not sell it. */
    suspend fun find(title: String): Long? {
        // RAWG tells remakes apart by a year in brackets. Steam does not.
        val name = bare(title)
        return parse<Found>(lookup("$baseUrl/api/storesearch/?term=${name.encoded()}&l=english&cc=US")).items
            .filter { it.type == "app" }.called(name) { it.name }.firstOrNull()?.id
    }

    @Serializable private data class Priced(val success: Boolean = false, val data: JsonElement? = null)
    @Serializable private data class Price(@SerialName("price_overview") val price: Overview? = null) {
        @Serializable data class Overview(val currency: String = "", val initial: Int = 0, val final: Int = 0)
    }

    /** Today's price in the shop of [country]. Null for a game that is free, not out yet or not sold there. */
    suspend fun price(appId: Long, country: String): StorePrice? {
        val reply = parse<Map<String, Priced>>(lookup("$baseUrl/api/appdetails?appids=$appId&filters=price_overview&cc=${country.lowercase().encoded()}"))["$appId"]
        // Without a price, Steam sends an empty list where the details would be.
        val data = reply?.data as? JsonObject ?: return null
        val price = try { lenient.decodeFromJsonElement<Price>(data).price } catch (e: IllegalArgumentException) { throw LookupException(refused = false) } ?: return null
        return StorePrice(price.final, maxOf(price.initial, price.final), price.currency)
    }

    /** The short text leads. The long one often opens by repeating it. */
    private fun together(short: String, long: String): String {
        val more = long.removePrefix(short).trim()
        return listOf(short, more).filter { it.isNotEmpty() }.joinToString("\n\n")
    }

    /** Null when the game has left the store. */
    suspend fun about(appId: Long): About? {
        val reply = parse<JsonObject>(lookup("$baseUrl/api/appdetails?appids=$appId&l=english"))["$appId"] ?: throw LookupException(refused = false)
        val data = try {
            // A game that is gone has an empty list in place of its data.
            if ((reply as? JsonObject)?.get("data") !is JsonObject) return null
            lenient.decodeFromJsonElement<Reply>(reply).data ?: return null
        } catch (e: SerializationException) {
            throw LookupException(refused = false)
        }
        return About(
            Source.STEAM, together(tidy(data.short), tidy(data.long)), data.screenshots.map { it.full }.filter { it.startsWith("https://") }.take(MOST_SCREENSHOTS),
            steamPage(appId),
            Regex("\\b(19|20)\\d{2}\\b").find(data.release.date)?.value?.toInt(),
            data.genres.map { genre(it.description) }.distinct().take(2).joinToString(", "),
            Traits.from(data.categories.map { it.description }),
            data.developers.take(2).joinToString(", "), data.publishers.take(2).joinToString(", "),
            players(data.categories.map { it.description }), data.metacritic?.score?.takeIf { it in 1..100 }, storeDay(data.release.date), data.name.trim(),
        )
    }
}

@Serializable
data class AppleApp(
    @SerialName("trackName") val name: String = "",
    val description: String = "",
    @SerialName("artworkUrl512") val icon: String? = null,
    val screenshotUrls: List<String> = emptyList(),
    val ipadScreenshotUrls: List<String> = emptyList(),
    @SerialName("trackViewUrl") val link: String = "",
    val releaseDate: String = "",
    val genres: List<String> = emptyList(),
) {
    fun about() = About(
        Source.APPLE, tidy(description), screenshotUrls.ifEmpty { ipadScreenshotUrls }.take(MOST_SCREENSHOTS), link,
        releaseDate.take(4).toIntOrNull(), genres.filter { it != "Games" && it != "Entertainment" }.map(::genre).distinct().take(2).joinToString(", "),
    )
}

/** Apple's public App Store search. Needs no key and allows roughly 20 questions a minute. */
class AppStore(private val baseUrl: String = "https://itunes.apple.com") {
    @Serializable private data class Page(val results: List<AppleApp> = emptyList())

    /** Games with these words in their title. The shop itself is more generous than that. */
    suspend fun search(title: String): List<AppleApp> = ask(title, 25).filter { plain(title) in plain(it.name) }.take(8)

    private suspend fun ask(title: String, limit: Int): List<AppleApp> {
        val country = Locale.getDefault().country.takeIf { it.length == 2 } ?: "US"
        return parse<Page>(lookup("$baseUrl/search?term=${title.trim().encoded()}&media=software&entity=software&limit=$limit&country=$country")).results.filter { "Games" in it.genres }
    }

    /** Null unless a game has this title, give or take a subtitle such as "Threes: The game". */
    suspend fun find(title: String): AppleApp? {
        val found = ask(title, 10)
        val wanted = plain(title)
        return found.find { plain(it.name) == wanted } ?: found.find { app -> plain(app.name.split(":", " - ", "\u2013", "\u2014", "|").first()) == wanted }
    }
}

/** Portrait box art made and picked by players. Needs the user's free key. */
class GridDb(private val baseUrl: String = "https://www.steamgriddb.com/api/v2") {
    @Serializable private data class Reply<T>(val success: Boolean = false, val data: List<T> = emptyList())
    @Serializable private data class Match(val id: Long, val name: String = "", @SerialName("release_date") val released: Long? = null)
    @Serializable data class Grid(val url: String, val thumb: String = url, val score: Int = 0)

    /** Every portrait cover, best first. Empty when the title is not known exactly. */
    suspend fun covers(game: Game, key: String): List<Grid> {
        val number = if (game.matched) game.storeId else game.steamAppId ?: game.priceId
        val path = if (number != null) "steam/$number" else {
            val found = ask<Match>("/search/autocomplete/${bare(game.title).encoded().replace("+", "%20")}", key).called(bare(game.title)) { it.name }
            val match = found.find { game.year != null && it.year == game.year } ?: found.firstOrNull() ?: return emptyList()
            "game/${match.id}"
        }
        return ask<Grid>("/grids/$path?dimensions=600x900,342x482,660x930&types=static&nsfw=false&humor=false", key)
    }

    /** Throws when the key is refused or there is no connection. */
    suspend fun check(key: String) { ask<Match>("/search/autocomplete/tetris", key) }

    private val Match.year get() = released?.let { java.time.Instant.ofEpochSecond(it).atZone(java.time.ZoneOffset.UTC).year }

    private suspend inline fun <reified T> ask(path: String, key: String): List<T> {
        val (status, body) = withContext(Dispatchers.IO) { http(baseUrl + path, mapOf("Authorization" to "Bearer ${key.trim()}")) }
        if (status == 404) return emptyList() // Known to Steam but not here.
        if (status != 200) throw LookupException(refused = status == 401 || status == 403, busy = status == 429 || status >= 500)
        return parse<Reply<T>>(body).data
    }
}

/** The same picture at a size fit for a row of thumbnails. Unknown addresses come back unchanged. */
fun thumbnail(url: String): String = when {
    "mzstatic.com" in url -> appleSize.replace(url, "/900x900bb")
    "steamstatic.com" in url -> url.replace(".1920x1080.", ".600x338.")
    "media.rawg.io/media/" in url && "/resize/" !in url && "/crop/" !in url -> url.replace("media.rawg.io/media/", "media.rawg.io/media/resize/640/-/")
    else -> url
}

/** Apple fits a picture inside whatever box the address asks for. The box it lists is small and says nothing about the shape. */
fun fullSize(url: String): String = if ("mzstatic.com" in url) appleSize.replace(url, "/2400x2400bb") else url

private val appleSize = Regex("/\\d+x\\d+bb")
