package app.backlit.data

import java.io.IOException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

enum class LinkProblem { KEY_REFUSED, LIMIT, OFFLINE, SERVER }

class LinkException(val problem: LinkProblem) : IOException(problem.name)

/** One answer from a linked service, or the reason there is none. */
private suspend fun link(url: String, headers: Map<String, String> = emptyMap(), post: String? = null): JsonElement = withContext(Dispatchers.IO) {
    val (status, body) = try { http(url, headers, post) } catch (e: IOException) { throw LinkException(LinkProblem.OFFLINE) }
    fun check(code: Int) = when (code) {
        200 -> Unit
        401, 403 -> throw LinkException(LinkProblem.KEY_REFUSED)
        429 -> throw LinkException(LinkProblem.LIMIT)
        else -> throw LinkException(LinkProblem.SERVER)
    }
    check(status)
    val answer = try { lenient.parseToJsonElement(body) } catch (e: SerializationException) { throw LinkException(LinkProblem.SERVER) }
    // OpenXBL can say 200 on the outside and put Xbox's own refusal beside the content.
    if (answer is JsonObject && "content" in answer) {
        (answer["code"] as? JsonPrimitive)?.intOrNull?.let(::check)
        answer.getValue("content")
    } else answer
}

private inline fun <reified T> JsonElement.read(): T = try { lenient.decodeFromJsonElement<T>(this) } catch (e: IllegalArgumentException) { throw LinkException(LinkProblem.SERVER) }

private fun dayOf(millis: Long): Long? = millis.takeIf { it > 0 }?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay() }

/** [minutes] is 0 when the game does not report time, and null while nobody could tell. [lastPlayed] is in epoch milliseconds, or 0. */
data class XboxGame(val id: String, val name: String, val picture: String?, val lastPlayed: Long, val minutes: Int? = null) {
    val lastPlayedOn: Long? get() = dayOf(lastPlayed)
}

/**
 * Reads the user's own Xbox history through OpenXBL, an independent service, with a key it gives the user after
 * they sign in there. Microsoft has no public way to do this. The free plan allows about 150 questions an hour.
 */
class Xbox(private val baseUrl: String = "https://xbl.io/api/v2") {
    @Serializable private data class History(val xuid: String? = null, val titles: List<Title> = emptyList())
    @Serializable private data class Title(
        val titleId: String = "", val name: String = "", val type: String = "Game", val displayImage: String? = null,
        val devices: List<String> = emptyList(), val titleHistory: Played? = null, val achievement: Earned? = null,
    )
    @Serializable private data class Played(val lastTimePlayed: String? = null)
    @Serializable private data class Earned(val totalAchievements: Int = 0, val totalGamerscore: Int = 0, val currentAchievements: Int = 0)

    class Titles(val player: String, val games: List<XboxGame>)

    private fun headers(key: String) = mapOf("X-Authorization" to key.trim(), "Accept-Language" to "en-US", "Content-Type" to "application/json")

    /** Everything played on this account, without its hours. One question. */
    suspend fun titles(key: String): Titles {
        val history = link("$baseUrl/player/titleHistory", headers(key)).read<History>()
        val games = history.titles.filter { it.titleId.isNotEmpty() && it.name.isNotBlank() && it.titleId !in SHELLS && !it.type.equals("App", ignoreCase = true) && !it.isPcProgram() }
        return Titles(history.xuid.orEmpty(), games.map { XboxGame(it.titleId, it.name.trim(), it.displayImage?.replace("http://", "https://"), millis(it.titleHistory?.lastTimePlayed)) })
    }

    /** The Xbox app also lists other shops' games that ran on the user's PC. They have no hours and no achievements here. */
    private fun Title.isPcProgram() = devices.isNotEmpty() && devices.all { it.equals("Win32", ignoreCase = true) } && (achievement == null || achievement.totalAchievements + achievement.totalGamerscore + achievement.currentAchievements == 0)

    /**
     * Minutes by title, ten at a time. The list sometimes skips a title that has hours, so those are asked for one by one,
     * [single] of them at most. A title missing from the answer was not read, which is not the same as no time.
     */
    suspend fun minutes(key: String, player: String, ids: List<String>, single: Int = 30): Map<String, Int> {
        val found = mutableMapOf<String, Int>()
        if (player.isNotEmpty()) for (some in ids.distinct().chunked(10)) {
            val ask = buildJsonObject {
                put("arrangebyfield", "xuid")
                put("xuids", buildJsonArray { add(JsonPrimitive(player)) })
                put("groups", buildJsonArray { some.forEach { add(buildJsonObject { put("name", "Hero"); put("titleId", it) }) } })
                put("stats", buildJsonArray { some.forEach { add(buildJsonObject { put("name", "MinutesPlayed"); put("titleId", it) }) } })
            }
            try {
                read(link("$baseUrl/player/stats", headers(key), ask.toString()), null, found)
            } catch (e: LinkException) {
                if (e.problem != LinkProblem.SERVER) throw e
            }
        }
        for (id in ids.distinct().filter { it !in found }.take(single)) try {
            val one = mutableMapOf<String, Int>()
            read(link("$baseUrl/achievements/stats/$id", headers(key)), id, one)
            found[id] = one[id] ?: 0
        } catch (e: LinkException) {
            // The limit is an hour long. What was read so far still counts.
            if (e.problem == LinkProblem.LIMIT || e.problem == LinkProblem.OFFLINE) break
        }
        return found.filterKeys { it in ids }
    }

    @Serializable private data class Earnable(val achievements: List<One> = emptyList()) {
        @Serializable data class One(
            val id: JsonElement? = null, val name: String = "", val description: String = "", val lockedDescription: String = "", val isSecret: Boolean = false,
            val progressState: String = "", val progression: Progress? = null, val mediaAssets: List<Asset> = emptyList(), val rarity: Rarity? = null,
            /** Only for games of the Xbox 360. */
            val unlocked: Boolean? = null, val timeUnlocked: String? = null,
        )
        @Serializable data class Progress(val timeUnlocked: String? = null)
        @Serializable data class Asset(val type: String = "", val url: String = "")
        @Serializable data class Rarity(val currentPercentage: Double? = null)
    }

    /** The user's achievements in one game, earned ones first. Games of the Xbox 360 have a list of their own, asked for when the first is empty. */
    suspend fun achievements(key: String, player: String, titleId: String): List<Achievement> {
        if (player.isEmpty()) throw LinkException(LinkProblem.SERVER)
        val all = link("$baseUrl/achievements/player/$player/$titleId", headers(key)).read<Earnable>().achievements
            .ifEmpty { link("$baseUrl/achievements/x360/$player/title/$titleId", headers(key)).read<Earnable>().achievements }
        return all.filter { it.name.isNotBlank() }.mapIndexed { i, one ->
            val done = one.unlocked ?: (one.progressState == "Achieved")
            Achievement(
                (one.id as? JsonPrimitive)?.contentOrNull ?: "$i", if (one.isSecret && !done) "Secret achievement" else one.name.trim(),
                if (done) one.description else if (one.isSecret) "" else one.lockedDescription.ifBlank { one.description }, done,
                if (done) dayOf(millis(one.progression?.timeUnlocked ?: one.timeUnlocked)) else null,
                one.rarity?.currentPercentage?.takeIf { it > 0 }, one.mediaAssets.firstOrNull { it.type == "Icon" }?.url?.replace("http://", "https://")?.takeIf { it.startsWith("https://") },
            )
        }.sortedWith(compareByDescending<Achievement> { it.done }.thenByDescending { it.on ?: 0 }.thenByDescending { it.share ?: 0.0 })
    }

    /** Finds every MinutesPlayed in an answer, whatever it is wrapped in. */
    private fun read(from: JsonElement, asked: String?, into: MutableMap<String, Int>) {
        when (from) {
            is JsonArray -> from.forEach { read(it, asked, into) }
            is JsonObject -> {
                val name = (from["name"] as? JsonPrimitive)?.contentOrNull
                if (name.equals("MinutesPlayed", ignoreCase = true)) {
                    val id = ((from["titleid"] ?: from["titleId"]) as? JsonPrimitive)?.contentOrNull ?: asked
                    val value = (from["value"] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()
                    if (id != null && value != null && value >= 0) into[id] = value.toInt()
                } else from.values.forEach { read(it, asked, into) }
            }
            is JsonPrimitive, JsonNull -> Unit
        }
    }

    private fun millis(time: String?) = try { if (time.isNullOrBlank()) 0 else Instant.parse(time).toEpochMilli().coerceAtLeast(0) } catch (e: DateTimeParseException) { 0 }

    private companion object {
        /** The home screen, the store and the Xbox app itself. */
        val SHELLS = setOf("750323071", "1022622766", "714681658", "704208617")
    }
}

data class RetroGame(val id: Long, val title: String, val console: String, val picture: String?, val done: Int, val total: Int, val lastPlayed: Long) {
    val lastPlayedOn: Long? get() = dayOf(lastPlayed)
}

/** Old games played in an emulator, from the user's RetroAchievements account. It knows progress, not hours. */
class Retro(private val baseUrl: String = "https://retroachievements.org") {
    @Serializable private data class Recent(
        @SerialName("GameID") val id: Long = 0, @SerialName("ConsoleName") val console: String = "", @SerialName("Title") val title: String = "",
        @SerialName("ImageBoxArt") val box: String = "", @SerialName("ImageIcon") val icon: String = "", @SerialName("LastPlayed") val last: String = "",
        @SerialName("NumPossibleAchievements") val total: Int = 0, @SerialName("NumAchieved") val done: Int = 0,
        @SerialName("AchievementsTotal") val totalNow: Int = 0,
    )

    /** The fifty games played last. */
    suspend fun recent(name: String, key: String): List<RetroGame> =
        link("$baseUrl/API/API_GetUserRecentlyPlayedGames.php?u=${name.trim().encoded()}&y=${key.trim().encoded()}&c=50&o=0").read<List<Recent>>()
            .filter { it.id > 0 && it.title.isNotBlank() }
            .map { RetroGame(it.id, it.title.trim(), it.console, it.box.ifEmpty { it.icon }.takeIf { p -> p.startsWith("/") }?.let { p -> "https://media.retroachievements.org$p" }, it.done, maxOf(it.total, it.totalNow), millis(it.last)) }

    private fun millis(time: String) = try { LocalDateTime.parse(time, STAMP).toInstant(ZoneOffset.UTC).toEpochMilli() } catch (e: DateTimeParseException) { 0 }

    private companion object { val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss") }
}

/** Finds which product a barcode belongs to. The free service answers about a hundred questions a day. */
class Barcodes(private val baseUrl: String = "https://api.upcitemdb.com") {
    @Serializable private data class Found(val items: List<Item> = emptyList())
    @Serializable private data class Item(val title: String = "")

    /** [title] is what to search for, and [platform] the system the box names. */
    data class Product(val title: String, val platform: Platform?)

    suspend fun find(code: String): Product? {
        val found = link("$baseUrl/prod/trial/lookup?upc=${code.encoded()}").read<Found>().items.firstOrNull { it.title.isNotBlank() } ?: return null
        return product(found.title)
    }

    companion object {
        private val extra = Regex("\\b(playstation|ps ?vita|ps ?[1-5]|xbox( one| 360| series [xs/]+)?|nintendo|switch( 2)?|wii ?u?|3ds|ds|pc|windows|dvd|video ?games?|brand new|new|sealed|factory|edition|standard|game|sony|microsoft|for|the game|rated [a-z0-9+]+|pre-?owned|used|import|us|eu|pal|ntsc|cartridge|disc)\\b", RegexOption.IGNORE_CASE)

        /** Shops write "Elden Ring - PlayStation 5 (Brand New)". Only the game's own name finds it anywhere else. */
        fun product(sold: String): Product {
            val platform = Platform.of(sold) ?: Platform.entries.find { p -> sold.split(Regex("[^A-Za-z0-9 ]+| (?=PS[1-5])")).any { Platform.of(it) == p } }
            val parts = sold.replace(Regex("[(\\[].*?[)\\]]"), " ").split(Regex("\\s[-|\u2013\u2014,/]\\s|,\\s|\\sfor\\s", RegexOption.IGNORE_CASE)).map { it.trim() }.filter { it.isNotEmpty() }
            // The first part with a word of its own is the title.
            val name = parts.firstOrNull { part -> extra.replace(part, "").any { it.isLetter() } } ?: sold
            val clean = name.replace(Regex("\\b(playstation [1-5]|ps[1-5]|xbox( one| 360| series [xs]([/| ]+[xs])?)?|nintendo switch( 2)?|pc)\\b.*$", RegexOption.IGNORE_CASE), "").trim(' ', '-', ':', ',')
            return Product(clean.ifEmpty { name }, platform)
        }
    }
}
