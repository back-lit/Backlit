package app.backlit.data

import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive

@Serializable
data class SteamGame(
    @SerialName("appid") val appId: Long,
    val name: String = "",
    @SerialName("playtime_forever") val minutes: Int = 0,
    @SerialName("playtime_2weeks") val recentMinutes: Int = 0,
    /** Epoch seconds. 0 when never played or not shared. */
    @SerialName("rtime_last_played") val lastPlayed: Long = 0,
    /** Played while Steam was offline, which [minutes] leaves out. Null when Steam did not say. */
    @Transient val offline: Int? = null,
) {
    val total: Int get() = minutes + (offline ?: 0)

    val lastPlayedOn: Long?
        get() = lastPlayed.takeIf { it > 0 }?.let { Instant.ofEpochSecond(it).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay() }

    /** Steam's portrait box art. Some games lack it, and the cover then falls back to [steamHeader]. */
    val coverUrl get() = "https://cdn.cloudflare.steamstatic.com/steam/apps/$appId/library_600x900.jpg"
}

/** Steam's own wide art without a logo. Newer games keep it elsewhere, and the next picture takes over. */
fun steamScene(appId: Long) = "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/$appId/library_hero.jpg"

private val steamBox = Regex("(/steam/apps/\\d+/)(?:\\w+/)?(library_600x900|library_capsule)\\.jpg(\\?.*)?$")

/** True for Steam box art, whether its address was told by Steam or guessed from the game's number. */
fun isSteamBox(url: Any?) = url is String && steamBox.containsMatchIn(url)

/** True once Steam has said where the picture is. Newer games keep theirs where nobody can guess. */
fun isToldBySteam(url: String?) = url != null && url.startsWith(STEAM_ART)

/** The same box at 600 by 900, twice the usual size. Null when [url] is not Steam box art. */
fun sharpBox(url: Any?): String? = (url as? String)?.takeIf(::isSteamBox)?.replace(steamBox) { "/steam/apps/" + it.value.removePrefix("/steam/apps/").replace(".jpg", "_2x.jpg") }

/** The wide store image, which nearly every Steam game has. Null when [url] is not Steam box art. */
fun steamHeader(url: Any?): String? =
    (url as? String)?.takeIf(::isSteamBox)?.replace(steamBox) { "${it.groupValues[1]}header.jpg" }

/** A game as Steam's shop knows it: what its players call it, with how many said so, and how they like it. */
@Serializable
data class ShopGame(val appId: Long, val title: String, val year: Int? = null, val tags: Map<Int, Int> = emptyMap(), /** The share of reviews in favor, in percent. */ val liked: Int = 0, val votes: Int = 0, val box: String? = null) {
    val game get() = Game(title = title, year = year, priceId = appId, coverUrl = box ?: SteamGame(appId).coverUrl, platforms = "PC")
}

/** Where Steam keeps a game's tall box art and its wide art without a logo. */
data class SteamArt(val box: String?, val hero: String?)

private const val STEAM_ART = "https://shared.akamai.steamstatic.com/store_item_assets/"

/** One achievement. [on] is the day it was unlocked, and [share] the percentage of players who have it. */
data class Achievement(val id: String, val name: String, val about: String, val done: Boolean, val on: Long?, val share: Double?, val icon: String?)

enum class SteamProblem {
    KEY_REFUSED, NO_PROFILE, PRIVATE, LIMIT, OFFLINE, SERVER;

    /** Only the user can end these. */
    val lasts get() = this == KEY_REFUSED || this == NO_PROFILE || this == PRIVATE
}

/** A game on the user's Steam wishlist, and the day it was put there. */
data class SteamWish(val appId: Long, val on: Long?, val place: Int)

class SteamException(val problem: SteamProblem) : Exception(problem.name)

/** Reads owned games and hours. Nothing is ever written to Steam. [pause] is the wait before asking again when Steam is busy. */
class Steam(private val baseUrl: String = "https://api.steampowered.com", private val pause: Long = 5_000) {
    @Serializable private data class Reply<T>(val response: T)
    @Serializable private data class Owned(@SerialName("game_count") val count: Int? = null, val games: List<SteamGame> = emptyList())
    @Serializable private data class Vanity(val success: Int = 0, @SerialName("steamid") val id: String? = null)

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    /** Accepts a 17 digit Steam ID, a profile link, or the custom name at the end of one. */
    suspend fun resolve(profile: String, key: String): String {
        val name = profile.trim().trimEnd('/').substringAfterLast('/').substringBefore('?')
        if (name.length == 17 && name.all { it in '0'..'9' }) return name
        if (name.isEmpty()) throw SteamException(SteamProblem.NO_PROFILE)
        val found = get<Vanity>("/ISteamUser/ResolveVanityURL/v1/?key=${key.trim().encoded()}&vanityurl=${name.encoded()}")
        return found.id?.takeIf { found.success == 1 } ?: throw SteamException(SteamProblem.NO_PROFILE)
    }

    suspend fun owned(steamId: String, key: String): List<SteamGame> {
        val reply = get<Owned>(
            "/IPlayerService/GetOwnedGames/v1/?key=${key.trim().encoded()}&steamid=${steamId.encoded()}" +
                "&include_appinfo=1&include_played_free_games=1&skip_unvetted_apps=false&format=json",
        )
        // Steam answers with an empty object, not an error, when game details are private.
        if (reply.count == null) throw SteamException(SteamProblem.PRIVATE)
        return reply.games.filter { it.name.isNotBlank() }
    }

    @Serializable private data class Played(val games: List<One> = emptyList()) {
        @Serializable data class One(
            @SerialName("appid") val appId: Long = 0, @SerialName("playtime_forever") val minutes: Int = 0, @SerialName("playtime_2weeks") val recent: Int = 0,
            @SerialName("last_playtime") val last: Long = 0, @SerialName("playtime_disconnected") val offline: Int = 0,
        )
    }

    /**
     * [owned] with what was played offline, and after it the games Steam counts but does not call owned, such as shared ones. Those have no name.
     * Steam answers for whoever the key belongs to, so its list only counts when it agrees with [owned]. Otherwise, or without an answer, [owned] stays as it is.
     */
    suspend fun everything(owned: List<SteamGame>, key: String): List<SteamGame> {
        val all = try { get<Played>("/IPlayerService/ClientGetLastPlayedTimes/v1/?key=${key.trim().encoded()}&min_last_played=0").games } catch (e: SteamException) { return owned }.associateBy { it.appId }
        val played = owned.filter { it.minutes > 0 }
        val same = played.count { mine -> all[mine.appId]?.let { it.minutes == mine.minutes || it.last > 0 && it.last == mine.lastPlayed } == true }
        if (same == 0 || same * 10 < played.size * 8) return owned
        val here = owned.mapTo(mutableSetOf()) { it.appId }
        return owned.map { mine -> all[mine.appId].let { mine.copy(offline = it?.offline?.coerceAtLeast(0) ?: 0, lastPlayed = maxOf(mine.lastPlayed, it?.last ?: 0)) } } +
            all.values.filter { it.appId > 0 && it.appId !in here }.map { SteamGame(it.appId, "", it.minutes, it.recent, it.last, it.offline.coerceAtLeast(0)) }
    }

    @Serializable private data class Items(@SerialName("store_items") val items: List<Item> = emptyList()) {
        @Serializable data class Item(val appid: Long = 0, val name: String = "", val assets: Assets? = null, val release: Out? = null)
        @Serializable data class Assets(
            @SerialName("asset_url_format") val format: String = "",
            @SerialName("library_capsule") val box: String = "", @SerialName("library_hero") val hero: String = "",
        ) {
            fun address(file: String) = if (file.isEmpty() || !format.startsWith("steam/") || NAME !in format) null else STEAM_ART + format.replace(NAME, file)
        }
    }

    /** Where the pictures of these games are, by store number. Needs no key. A game Steam does not know is left out. */
    suspend fun art(appIds: Collection<Long>): Map<Long, SteamArt> {
        val ask = """{"ids":[${appIds.joinToString(",") { "{\"appid\":$it}" }}],"context":{"language":"english","country_code":"US"},"data_request":{"include_assets":true}}"""
        return parse<Reply<Items>>(lookup("$baseUrl/IStoreBrowseService/GetItems/v1/?input_json=${ask.encoded()}")).response.items
            .mapNotNull { item -> item.assets?.let { item.appid to SteamArt(it.address(it.box), it.address(it.hero)) } }.toMap()
    }

    /** The day each of these comes out, where Steam names one. Needs no key. One that only says "2027" or "coming soon" is left out. */
    suspend fun releases(appIds: Collection<Long>): Map<Long, Long> = appIds.distinct().chunked(25).flatMap { some ->
        val ask = """{"ids":[${some.joinToString(",") { "{\"appid\":$it}" }}],"context":{"language":"english","country_code":"US"},"data_request":{"include_release":true}}"""
        parse<Reply<Items>>(lookup("$baseUrl/IStoreBrowseService/GetItems/v1/?input_json=${ask.encoded()}")).response.items.mapNotNull { item ->
            item.release?.takeIf { it.at > 0 && (!it.soon || it.shown == "date_full") }?.let { item.appid to Instant.ofEpochSecond(it.at).atZone(STORE).toLocalDate().toEpochDay() }
        }
    }.toMap()

    @Serializable private data class Shop(@SerialName("store_items") val items: List<One> = emptyList()) {
        @Serializable data class One(
            val appid: Long = 0, val name: String = "", val type: Int = -1, val tags: List<Tag> = emptyList(), val assets: Items.Assets? = null, val release: Out? = null,
            val reviews: Votes = Votes(), @SerialName("content_descriptorids") val warns: List<Int> = emptyList(),
        )
        @Serializable data class Tag(@SerialName("tagid") val id: Int = 0, val weight: Int = 0)
        @Serializable data class Votes(@SerialName("summary_filtered") val all: Sum = Sum())
        @Serializable data class Sum(@SerialName("review_count") val count: Int = 0, @SerialName("percent_positive") val liked: Int = 0)

        /** Only games. What the shop sells to adults alone is left out, as are demos, films and programs. */
        fun games() = items.filter { it.appid > 0 && it.type == 0 && it.name.isNotBlank() && it.warns.none { w -> w == 3 || w == 4 } && it.tags.none { t -> t.id == 9130 } }.map { one ->
            ShopGame(
                one.appid, one.name.replace(Regex("[™®©]"), "").replace(Regex("\\s+"), " ").trim(), one.release?.at?.takeIf { it > 0 }?.let { Instant.ofEpochSecond(it).atZone(STORE).year },
                one.tags.associate { it.id to it.weight }, one.reviews.all.liked, one.reviews.all.count, one.assets?.let { it.address(it.box) },
            )
        }
    }

    /** What the shop says about these games. Needs no key. */
    suspend fun shop(appIds: Collection<Long>): List<ShopGame> = appIds.distinct().chunked(50).flatMap { some ->
        val ask = """{"ids":[${some.joinToString(",") { "{\"appid\":$it}" }}],$SHOP}"""
        parse<Reply<Shop>>(lookup("$baseUrl/IStoreBrowseService/GetItems/v1/?input_json=${ask.encoded()}")).response.games()
    }

    /** Games that players gave all of these [tags], the most played first. Needs no key. */
    suspend fun tagged(tags: List<Int>, from: Int = 0, count: Int = 50): List<ShopGame> {
        val must = tags.joinToString(",") { "{\"tagids\":[\"$it\"]}" }
        val ask = """{"query":{"start":$from,"count":$count,"sort":11,"filters":{"released_only":true,"type_filters":{"include_games":true},"tagids_must_match":[$must]}},$SHOP}"""
        return parse<Reply<Shop>>(lookup("$baseUrl/IStoreQueryService/Query/v1/?input_json=${ask.encoded()}")).response.games()
    }

    @Serializable private data class Chart(@SerialName("rollup_date") val on: Long = 0, val ranks: List<Place> = emptyList()) {
        @Serializable data class Place(val rank: Int = 0, @SerialName("appid") val appId: Long = 0, @SerialName("last_week_rank") val before: Int = 0)
    }

    /** The most played games with how many places each has gained since last week. One that was not among them gained as if it came from just below. Needs no key. */
    suspend fun climbs(): Map<Long, Int> = parse<Reply<Chart>>(lookup("$baseUrl/ISteamChartsService/GetMostPlayedGames/v1/")).response.ranks.filter { it.appId > 0 && it.rank > 0 }.let { all ->
        val end = all.maxOfOrNull { it.rank } ?: 0
        all.associate { it.appId to (if (it.before > 0) it.before else end + 1) - it.rank }
    }

    @Serializable private data class Out(@SerialName("steam_release_date") val at: Long = 0, @SerialName("is_coming_soon") val soon: Boolean = false, @SerialName("coming_soon_display") val shown: String = "")

    @Serializable private data class Wishes(val items: List<Wish> = emptyList()) {
        @Serializable data class Wish(@SerialName("appid") val appId: Long = 0, val priority: Int = 0, @SerialName("date_added") val at: Long = 0)
    }

    /**
     * The wishlist of a public profile, in the user's own order. Games they never ranked have the place 0 and come last.
     * Empty when there is none, and also when the profile is private, as Steam answers both alike.
     */
    suspend fun wishlist(steamId: String): List<SteamWish> = get<Wishes>("/IWishlistService/GetWishlist/v1/?steamid=${steamId.encoded()}").items.filter { it.appId > 0 }
        .sortedWith(compareBy({ if (it.priority == 0) Int.MAX_VALUE else it.priority }, { -it.at }))
        .mapIndexed { i, wish -> SteamWish(wish.appId, wish.at.takeIf { it > 0 }?.let { Instant.ofEpochSecond(it).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay() }, i) }

    /** What these games are called, by store number. Needs no key. One Steam does not name is left out. */
    suspend fun names(appIds: List<Long>): Map<Long, String> = appIds.chunked(50).flatMap { some ->
        val ask = """{"ids":[${some.joinToString(",") { "{\"appid\":$it}" }}],"context":{"language":"english","country_code":"US"},"data_request":{}}"""
        get<Items>("/IStoreBrowseService/GetItems/v1/?input_json=${ask.encoded()}").items.filter { it.appid > 0 && it.name.isNotBlank() }.map { it.appid to it.name.trim() }
    }.toMap()

    @Serializable private data class Count(@SerialName("player_count") val players: Int? = null)
    @Serializable private data class Mine(@SerialName("playerstats") val stats: Stats = Stats()) {
        @Serializable data class Stats(val achievements: List<One> = emptyList())
        @Serializable data class One(
            @SerialName("apiname") val id: String = "", val achieved: Int = 0, @SerialName("unlocktime") val at: Long = 0,
            val name: String = "", val description: String = "",
        )
    }
    @Serializable private data class Everyone(@SerialName("achievementpercentages") val shares: Shares = Shares()) {
        @Serializable data class Shares(val achievements: List<Share> = emptyList())
        /** Steam writes the number as text. */
        @Serializable data class Share(val name: String = "", val percent: JsonPrimitive? = null)
    }
    @Serializable private data class Schema(val game: Game = Game()) {
        @Serializable data class Game(@SerialName("availableGameStats") val stats: Stats = Stats())
        @Serializable data class Stats(val achievements: List<One> = emptyList())
        @Serializable data class One(val name: String = "", val displayName: String = "", val icon: String = "", @SerialName("icongray") val grey: String = "")
    }

    @Serializable private data class Players(val players: List<Player> = emptyList()) {
        @Serializable data class Player(@SerialName("gameid") val game: String? = null, @SerialName("personastate") val state: Int = 0)
    }

    /** The store number of the [game] this user is in, or null when there is none. Someone who looks offline can be in one all the same, and then they are not [seen]. */
    data class Now(val game: Long?, val seen: Boolean)

    suspend fun playing(steamId: String, key: String): Now =
        get<Players>("/ISteamUser/GetPlayerSummaries/v2/?key=${key.trim().encoded()}&steamids=${steamId.encoded()}").players.firstOrNull().let { Now(it?.game?.toLongOrNull(), it != null && (it.game != null || it.state > 0)) }

    /** How many are in the game right now. Needs no key. Throws IOException when Steam does not say. */
    suspend fun playingNow(appId: Long): Int? =
        parse<Reply<Count>>(lookup("$baseUrl/ISteamUserStats/GetNumberOfCurrentPlayers/v1/?appid=$appId")).response.players

    /**
     * The user's achievements, the latest first and then the ones still to get, most common first.
     * Empty when the game has none. A refusal means Steam keeps this profile's game details private.
     */
    suspend fun achievements(appId: Long, steamId: String, key: String): List<Achievement> {
        val ask = "key=${key.trim().encoded()}&appid=$appId&l=english"
        val (status, body) = withContext(Dispatchers.IO) { http("$baseUrl/ISteamUserStats/GetPlayerAchievements/v1/?$ask&steamid=${steamId.encoded()}") }
        if (status == 400) return emptyList()
        if (status != 200) throw LookupException(refused = status == 401 || status == 403, busy = status == 429 || status >= 500)
        val mine = parse<Mine>(body).stats.achievements
        if (mine.isEmpty()) return emptyList()
        // Pictures and rarity are extras. The list stands without them.
        val looks = try { parse<Schema>(lookup("$baseUrl/ISteamUserStats/GetSchemaForGame/v2/?$ask")).game.stats.achievements.associateBy { it.name } } catch (e: IOException) { emptyMap() }
        val shares = try {
            parse<Everyone>(lookup("$baseUrl/ISteamUserStats/GetGlobalAchievementPercentagesForApp/v2/?gameid=$appId")).shares.achievements.associate { it.name to it.percent?.content?.toDoubleOrNull() }
        } catch (e: IOException) { emptyMap() }
        return mine.map { one ->
            val done = one.achieved == 1
            Achievement(
                one.id, one.name.ifBlank { looks[one.id]?.displayName.orEmpty() }.ifBlank { one.id }, one.description, done,
                one.at.takeIf { done && it > 0 }?.let { Instant.ofEpochSecond(it).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay() },
                shares[one.id], looks[one.id]?.let { if (done) it.icon else it.grey }?.takeIf { it.startsWith("https://") },
            )
        }.sortedWith(compareByDescending<Achievement> { it.done }.thenByDescending { it.on ?: 0 }.thenByDescending { it.share ?: 0.0 })
    }

    private suspend inline fun <reified T> get(path: String): T = withContext(Dispatchers.IO) {
        try {
            var answer = http(baseUrl + path)
            // Steam says this now and then to people who have not asked for hours, and means it only for a moment.
            var tries = 0
            while (answer.first == 429 && tries++ < 5) { delay(pause); answer = http(baseUrl + path) }
            val (status, text) = answer
            when (status) {
                200 -> json.decodeFromString<Reply<T>>(text).response
                401, 403 -> throw SteamException(SteamProblem.KEY_REFUSED)
                429 -> throw SteamException(SteamProblem.LIMIT)
                else -> throw SteamException(SteamProblem.SERVER)
            }
        } catch (e: IOException) {
            throw SteamException(SteamProblem.OFFLINE)
        } catch (e: SerializationException) {
            throw SteamException(SteamProblem.SERVER)
        }
    }
}

private const val SHOP = """"context":{"language":"english","country_code":"US"},"data_request":{"include_assets":true,"include_release":true,"include_tag_count":20,"include_reviews":true}"""

/** What Steam writes where the name of the file goes. */
private const val NAME = "\${FILENAME}"

/** Steam names its days as they are where it is. */
private val STORE = ZoneId.of("America/Los_Angeles")
