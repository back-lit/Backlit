package app.backlit.social

import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.JsonPrimitive
import app.backlit.data.Spot
import app.backlit.mark
import app.backlit.tr
import java.text.BreakIterator
import java.time.Instant
import java.time.DateTimeException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** What happened, in the words that follow a name. */
enum class Kind(val id: String, val englishDid: String, val englishAlone: String) {
    FINISHED("finished", mark("finished"), mark("Finished")), STARTED("started", mark("is playing"), mark("Playing")), DROPPED("dropped", mark("dropped"), mark("Dropped")),
    PLANNED("planned", mark("wants to play"), mark("In the backlog")), WISHED("wished", mark("wants to get"), mark("On the wishlist")), LIST("list", mark("made a list"), mark("List")),
    /** As many games finished in a year as someone set out to. */
    GOAL("goal", mark("reached a goal"), mark("Goal")),
    /** Two to four games, and whoever sees it says which one to play. */
    VOTE("vote", mark("asks what to play next"), mark("Vote")),
    /** One game that several people start on the same day. */
    ALONG("along", mark("starts a play along"), mark("Play along")),
    /** A year of playing, with its best games. */
    YEAR("year", mark("looks back on a year"), mark("Year"));

    val did get() = tr(englishDid)
    val alone get() = tr(englishAlone)
    /** Whether a share of this kind is about one game. */
    val ofGame get() = this != LIST && this != GOAL && this != VOTE && this != YEAR
}

/** Who sees a score and the review with it. */
enum class Seen(val english: String, val englishUnder: String) {
    EVERYONE(mark("Everyone"), mark("Counts in the average")), FRIENDS(mark("Friends only"), mark("You follow each other")), PHONE(mark("Just this phone"), mark("Nobody else sees it"));

    val label get() = tr(english)
    val under get() = tr(englishUnder)
}

/** Who gets to see a share. */
enum class Audience(val english: String, val englishUnder: String) {
    FRIENDS(mark("Friends only"), mark("You follow each other")), BACKLIT(mark("Everyone on Backlit"), mark("Stays off Bluesky, but not secret")), BLUESKY(mark("Backlit and Bluesky"), mark("Also a public post on your profile"));

    val label get() = tr(english)
    val under get() = tr(englishUnder)
}

/** A game in a shared list. [cover] is the name of a picture on the server of whoever shared it. */
@Serializable
data class Listed(val title: String, val year: Int? = null, val tenths: Int? = null, val cover: String? = null, val spot: Spot? = null)

/** A screenshot that goes with a share. [name] is that of the picture on the server of whoever shared it. */
@Serializable
data class Shot(val name: String, val wide: Int = 16, val high: Int = 9) { val shape: Float get() = (wide / high.toFloat()).coerceIn(.5f, 2.4f) }

/** Something shared, by the user or by someone else. */
@Serializable
data class Post(
    val uri: String, val cid: String, val by: String, val at: Long, val kind: Kind, val title: String,
    val year: Int? = null, val steam: Long? = null, val igdb: Long? = null, val rawg: Long? = null, val tenths: Int? = null, val minutes: Int? = null, val platform: String = "",
    val words: String = "", val spoilers: Boolean = false, val cover: String? = null, val friends: Boolean = false,
    val games: List<Listed> = emptyList(), val size: Int = 0, val bluesky: String? = null,
    /** What someone thinks of a game. There is one of these for each of their games, and it changes with their mind. */
    val rating: Boolean = false,
    /** How far through the game they are, in percent. */
    val progress: Int? = null,
    /** For a goal: how many games were finished, out of [size]. */
    val done: Int = 0,
    /** Who made the game, or who brought it out. Shares from before version 3.0 do not say. */
    val studio: String = "",
    /** The words were changed after it was shared. */
    val edited: Boolean = false,
    /** The score this one takes the place of, for someone who changed their mind. */
    val before: Int? = null,
    val shot: Shot? = null,
    /** How it felt, in names from MOODS and Pace. */
    val feels: List<String> = emptyList(),
    /** The day a play along begins. */
    val starts: Long? = null,
) {
    val key: String get() = uri.substringAfterLast('/')
    /** What happened, in the words that follow a name. The game stands below, so it is "it" here. */
    val did: String get() {
        val rated = tenths?.let { tr("rated it {1}", app.backlit.ui.score(it)) }
        return when {
            kind == Kind.YEAR -> tr("looks back on {1}", year)
            kind == Kind.GOAL -> tr("reached a goal for {1}", year)
            rating && tenths != null && before != null && before != tenths -> tr("changed the score from {1} to {2}", app.backlit.ui.score(before), app.backlit.ui.score(tenths))
            rating -> rated ?: tr("reviewed")
            rated != null && kind != Kind.LIST -> tr("{1} and {2}", kind.did, rated)
            else -> kind.did
        }
    }
    val about: String get() = app.backlit.data.core(title)
    /** Whether it is about one game. */
    val ofGame get() = kind.ofGame
}

/** [choice] is which of the games of a vote it is for, counted from 0. On a play along it is 0 for "I'm in", and the rest says how far they are. */
@Serializable data class Like(val uri: String, val by: String, val subject: String, val choice: Int? = null, val progress: Int? = null, val minutes: Int? = null, val done: Boolean = false)
/** How far someone is in a game that is played along. */
data class Reached(val progress: Int? = null, val minutes: Int? = null, val done: Boolean = false)
@Serializable data class Reply(
    val uri: String, val by: String, val subject: String, val text: String, val at: Long, val friends: Boolean = false, val cid: String = "",
    /** The comment this one answers. [subject] is the share either way, so versions that know no answers still show it. */
    val parent: String? = null,
)

/** What the user is about to share. The pictures are small JPEGs. */
class Draft(
    val kind: Kind, val title: String, val year: Int? = null, val steam: Long? = null, val igdb: Long? = null, val rawg: Long? = null, val tenths: Int? = null, val minutes: Int? = null,
    val platform: String = "", val words: String = "", val spoilers: Boolean = false, val cover: ByteArray? = null, val games: List<Pair<Listed, ByteArray?>> = emptyList(), val size: Int = 0,
    val rating: Boolean = false, val progress: Int? = null, val done: Int = 0, val studio: String = "",
    /** A screenshot of the user's, with how wide and how high it is. */
    val shot: ByteArray? = null, val shotSize: Pair<Int, Int> = 16 to 9,
    val feels: List<String> = emptyList(), val starts: Long? = null,
)

const val MOST_WORDS = 3000
const val MOST_REPLY = 500
private const val MOST_LISTED = 100

/**
 * Every public share points at this, so the index of links knows them all, newest first. It is no page, and nobody sees it.
 * It must never change: shares that point elsewhere are not found.
 */
const val MARK = "backlit:app"

/** The same for one game, whatever the shop it came from calls it, so all that was shared about it can be found. */
fun markOf(title: String): String = "backlit:game/" + sha256(app.backlit.data.core(title).toByteArray()).take(12).joinToString("") { "%02x".format(it) }

/** Every rating points at its score, so the index can add up all ratings of a game without anyone reading them. */
private const val SCORE = "backlit:score/"
internal fun scoreIn(mark: String): Int? = mark.takeIf { it.startsWith(SCORE) }?.removePrefix(SCORE)?.toIntOrNull()?.takeIf { it in 1..100 }

/** A vote is a like that says which game it is for. It points at the choice the way a rating points at its score, and is counted the same way. */
private const val CHOICE = "backlit:choice/"
internal const val MOST_CHOICES = 4
internal fun choiceIn(mark: String): Int? = mark.takeIf { it.startsWith(CHOICE) }?.removePrefix(CHOICE)?.toIntOrNull()?.takeIf { it in 0 until MOST_CHOICES }
internal fun choiceOf(choice: Int) = "$CHOICE$choice"

/** How a game felt goes the same way, so that the index can say what most people found, and name the games that feel like this. */
private const val FEEL = "backlit:feel/"
private val FEELS = (app.backlit.data.MOODS + app.backlit.data.Pace.entries.map { it.english }).associateBy { it.lowercase() }
internal fun feelMark(feel: String) = FEEL + feel.lowercase()
internal fun feelIn(mark: String): String? = mark.takeIf { it.startsWith(FEEL) }?.removePrefix(FEEL)?.let(FEELS::get)

internal fun recordOf(draft: Draft, type: String, cover: JsonObject?, covers: List<JsonObject?>, bluesky: String?, now: Long, marked: Boolean, before: Int? = null, shot: JsonObject? = null): JsonObject = buildJsonObject {
    put("\$type", type)
    if (marked) { put("app", MARK); if (draft.kind.ofGame) put("about", markOf(draft.title)) }
    if (draft.rating) {
        put("rating", true)
        if (marked) { draft.tenths?.let { put("scored", "$SCORE$it") }; if (draft.words.isNotBlank()) put("said", markOf(draft.title)) }
        if (marked && draft.feels.isNotEmpty()) put("feels", buildJsonArray { draft.feels.forEach { add(JsonPrimitive(feelMark(it))) } })
    }
    put("kind", draft.kind.id)
    if (draft.kind == Kind.LIST) put("list", buildJsonObject {
        put("name", draft.title); put("size", draft.size)
        put("games", buildJsonArray { draft.games.forEachIndexed { i, (game, _) -> add(gameOf(game.title, game.year, game.tenths, covers.getOrNull(i))) } })
    }) else if (draft.kind == Kind.GOAL) put("goal", buildJsonObject {
        put("year", draft.year); put("target", draft.size); put("done", draft.done)
        put("games", buildJsonArray { draft.games.forEachIndexed { i, (game, _) -> add(gameOf(game.title, game.year, game.tenths, covers.getOrNull(i))) } })
    }) else if (draft.kind == Kind.YEAR) put("lookback", buildJsonObject {
        put("year", draft.year); put("finished", draft.size)
        put("games", buildJsonArray { draft.games.forEachIndexed { i, (game, _) -> add(gameOf(game.title, game.year, game.tenths, covers.getOrNull(i))) } })
    }) else if (draft.kind == Kind.VOTE) put("vote", buildJsonObject {
        put("games", buildJsonArray { draft.games.forEachIndexed { i, (game, _) -> add(gameOf(game.title, game.year, null, covers.getOrNull(i))) } })
    }) else put("game", buildJsonObject {
        put("title", draft.title); draft.year?.let { put("year", it) }
        draft.steam?.let { put("steam", it) }; draft.igdb?.let { put("igdb", it) }; draft.rawg?.let { put("rawg", it) }
        if (draft.studio.isNotBlank()) put("studio", draft.studio)
    })
    draft.tenths?.let { put("score", it) }
    before?.takeIf { draft.rating && draft.tenths != null && it != draft.tenths }?.let { put("before", it) }
    draft.starts?.let { put("starts", java.time.LocalDate.ofEpochDay(it).toString()) }
    draft.minutes?.let { put("minutes", it) }
    if (draft.platform.isNotBlank()) put("platform", draft.platform)
    if (draft.words.isNotBlank()) put("text", draft.words)
    if (draft.spoilers) put("spoilers", true)
    draft.progress?.let { put("progress", it) }
    if (cover != null) put("cover", cover)
    if (shot != null) put("shot", shot)
    if (bluesky != null) put("bluesky", bluesky)
    put("createdAt", Instant.ofEpochMilli(now).toString())
}

/** A screenshot as it stands in a share. */
internal fun shotOf(blob: JsonObject, size: Pair<Int, Int>) = buildJsonObject { put("image", blob); put("width", size.first); put("height", size.second) }

internal fun gameOf(title: String, year: Int?, tenths: Int?, cover: JsonObject?) = buildJsonObject {
    put("title", title); year?.let { put("year", it) }; tenths?.let { put("score", it) }; cover?.let { put("cover", it) }
}

/** Reads a share. Null for anything that is not one, as everyone writes to their own server whatever they like. */
internal fun postOf(uri: String, cid: String, by: String, value: JsonObject, friends: Boolean, now: Long): Post? = reading { postIn(uri, cid, by, value, friends, now) }

/** What cannot be read is left out, whatever it is that is wrong with it. */
private inline fun <T> reading(block: () -> T?): T? = try { block() } catch (e: RuntimeException) { null }

private fun postIn(uri: String, cid: String, by: String, value: JsonObject, friends: Boolean, now: Long): Post? {
    val kind = Kind.entries.find { it.id == value.text("kind") } ?: return null
    val about = value[when (kind) { Kind.LIST -> "list"; Kind.GOAL -> "goal"; Kind.VOTE -> "vote"; Kind.YEAR -> "lookback"; else -> "game" }].obj() ?: return null
    val games = listed(about, "games", MOST_LISTED)
    if (kind == Kind.GOAL) {
        val goal = goalOf(about)?.takeIf { it.done >= it.target } ?: return null
        return Post(uri, cid, by, timeOf(value, now), kind, tr("{1} of {2} games finished", goal.done, goal.target), goal.year, friends = friends, games = games.take(1), size = goal.target, done = goal.done)
    }
    if (kind == Kind.YEAR) {
        val year = about.year() ?: return null
        return if (games.isEmpty()) null else Post(uri, cid, by, timeOf(value, now), kind, tr("{1} in games", year), year, minutes = value.number("minutes")?.takeIf { it in 1..600_000 }?.toInt(), friends = friends, games = games.take(MOST_CHOICES), size = about.number("finished")?.takeIf { it in 0..10_000 }?.toInt() ?: 0, bluesky = value.text("bluesky")?.takeIf { it.startsWith("at://$by/${Client.POST}/") })
    }
    val starts = if (kind == Kind.ALONG) try { java.time.LocalDate.parse(value.text("starts").orEmpty()).toEpochDay() } catch (e: DateTimeException) { return null } else null
    if (kind == Kind.VOTE) return if (games.size < 2) null else Post(uri, cid, by, timeOf(value, now), kind, tr("What should I play next?"), friends = friends, games = games.take(MOST_CHOICES), size = games.size.coerceAtMost(MOST_CHOICES), bluesky = value.text("bluesky")?.takeIf { it.startsWith("at://$by/${Client.POST}/") })
    val title = tidy(about.text(if (kind == Kind.LIST) "name" else "title"), 200).ifEmpty { return null }
    return Post(
        uri, cid, by, timeOf(value, now), kind, title, about.year(), about.number("steam"), about.number("igdb"), about.number("rawg"), value.points(),
        value.number("minutes")?.takeIf { it in 1..6_000_000 }?.toInt(), tidy(value.text("platform"), 40), tidy(value.text("text"), MOST_WORDS, lines = true), value.yes("spoilers"), picture(value["cover"]), friends,
        games, (about.number("size") ?: 0).coerceIn(games.size.toLong(), 100_000).toInt(), value.text("bluesky")?.takeIf { it.startsWith("at://$by/${Client.POST}/") },
        value.yes("rating") && kind != Kind.LIST, value.number("progress")?.takeIf { it in 1..100 }?.toInt(),
        studio = if (kind == Kind.LIST) "" else tidy(about.text("studio"), 80), edited = value.text("editedAt") != null, before = value.number("before")?.takeIf { it in 1..100 }?.toInt(),
        shot = value["shot"].obj()?.takeIf { kind.ofGame }?.let { s -> picture(s["image"])?.let { Shot(it, s.side("width") ?: 16, s.side("height") ?: 9) } },
        feels = if (!value.yes("rating")) emptyList() else (value["feels"] as? kotlinx.serialization.json.JsonArray).orEmpty().take(FEELS.size).mapNotNull { f -> (f as? JsonPrimitive)?.content?.let(::feelIn) }.distinct(), starts = starts,
    )
}

private fun listed(from: JsonObject, name: String, most: Int) = from.all(name).take(most).mapNotNull { g -> tidy(g.text("title"), 200).ifEmpty { null }?.let { Listed(it, g.year(), g.points(), picture(g["cover"])) } }

/** How many games someone wants to finish in a year. */
@Serializable data class Goal(val year: Int, val target: Int, val done: Int)
@Serializable data class ShelfPage(val id: String, val size: Int, val games: List<Listed>) { val label get() = NAMES[id]?.let { tr(it) } ?: id; companion object { val NAMES = linkedMapOf("playing" to mark("Playing"), "want" to mark("Want to play"), "finished" to mark("Finished")) } }

/** What someone chose to show of their library on their page. */
@Serializable data class PublicPage(val goal: Goal? = null, val shelves: List<ShelfPage> = emptyList(), val favorites: List<Listed> = emptyList()) {
    /** The same without the pictures, to see whether anything has changed. */
    val plain: PublicPage get() = pageOf(JsonObject(mapOf("page" to recordOf(this) { null }))) ?: this
}

/** What someone says about themselves in Backlit, and the picture of a game they put at the top of their page. */
@Serializable data class Intro(val bio: String = "", val banner: Listed? = null) { companion object { const val BIO = 300 } }

/** A new banner: the game it is from and the picture, or neither to go back to the best game. */
class Portrait(val title: String = "", val jpeg: ByteArray? = null, val spot: Spot = Spot())

/** Whole numbers, as records hold no others. */
private fun spotOf(b: JsonObject): Spot? {
    fun part(name: String) = (b[name] as? JsonPrimitive)?.intOrNull
    return if (part("x") == null && part("y") == null && part("zoom") == null) null else Spot(part("x") ?: 50, part("y") ?: 50, part("zoom") ?: 100).tidy()
}
internal fun JsonObject.at(spot: Spot) = if (spot == Spot()) this else JsonObject(this + mapOf("x" to JsonPrimitive(spot.x), "y" to JsonPrimitive(spot.y), "zoom" to JsonPrimitive(spot.zoom)))

internal fun introOf(value: JsonObject): Intro? = reading {
    val art = value["banner"].obj()?.let { b -> tidy(b.text("title"), 200).ifEmpty { null }?.let { title -> picture(b["cover"])?.let { Listed(title, cover = it, spot = spotOf(b)) } } }
    Intro(tidy(value.text("bio"), Intro.BIO, lines = true), art).takeIf { it != Intro() }
}

internal const val MOST_SHELVED = 60

private fun goalOf(value: JsonObject): Goal? {
    return Goal(value.year() ?: return null, value.number("target")?.takeIf { it in 1..10_000 }?.toInt() ?: return null, value.number("done")?.takeIf { it in 0..10_000 }?.toInt() ?: return null)
}

internal fun pageOf(value: JsonObject): PublicPage? = reading { pageIn(value) }

private fun pageIn(value: JsonObject): PublicPage? {
    val page = value["page"].obj() ?: return null
    return PublicPage(
        page["goal"].obj()?.let(::goalOf),
        page.all("shelves").mapNotNull { s -> val id = s.text("id")?.takeIf { it in ShelfPage.NAMES } ?: return@mapNotNull null; val games = listed(s, "games", MOST_SHELVED); ShelfPage(id, (s.number("size") ?: 0).coerceIn(games.size.toLong(), 100_000).toInt(), games) }.distinctBy { it.id },
        listed(page, "favorites", 4),
    )
}

/** [cover] gives back the picture of a title that is on the server already. */
internal fun recordOf(page: PublicPage, cover: (String) -> JsonObject?): JsonObject = buildJsonObject {
    fun games(all: List<Listed>) = buildJsonArray { all.forEach { add(gameOf(it.title, it.year, it.tenths, cover(it.title))) } }
    page.goal?.let { g -> put("goal", buildJsonObject { put("year", g.year); put("target", g.target); put("done", g.done) }) }
    put("shelves", buildJsonArray { page.shelves.forEach { s -> add(buildJsonObject { put("id", s.id); put("size", s.size); put("games", games(s.games)) }) } })
    put("favorites", games(page.favorites))
}

/** All ratings of one game: how many there are of each score, in tenths. [at] is when they were counted. */
@Serializable data class Tally(val scores: Map<Int, Int>, val at: Long = 0) {
    val count get() = scores.values.sum()
    /** Too few say more about who they are from than about the game. */
    val enough get() = count >= ENOUGH
    val average: Int get() = Math.round(scores.entries.sumOf { it.key.toDouble() * it.value } / count.coerceAtLeast(1)).toInt()
    /** How many ratings are at 1, at 2 and so on up to 10. 8.0 to 8.9 are at 8. */
    val spread: List<Int> get() = IntArray(10).also { all -> scores.forEach { (score, n) -> all[bucketOf(score) - 1] += n } }.toList()
    fun with(old: Int?, new: Int?): Tally = copy(scores = (scores + listOfNotNull(old?.let { it to (scores[it] ?: 0) - 1 })).let { all -> all + listOfNotNull(new?.let { it to (all[it] ?: 0) + 1 }) }.filterValues { it > 0 })
    companion object { const val ENOUGH = 5 }
}

fun bucketOf(tenths: Int) = (tenths / 10).coerceIn(1, 10)
fun spreadOf(all: List<Int>): List<Int> = IntArray(10).also { n -> all.forEach { n[bucketOf(it) - 1]++ } }.toList()

/** How a game felt to those who said so: how many people did, and how many of them chose each word. */
@Serializable data class Felt(val people: Int = 0, val words: Map<String, Int> = emptyMap(), val at: Long = 0) {
    /** What at least a third of them agree on, the most common first. Too few people say nothing. */
    val most: List<String> get() = if (people < Tally.ENOUGH) emptyList() else words.entries.filter { it.value * 3 >= people }.sortedByDescending { it.value }.take(3).map { it.key }
}

/** What people here began in the last week, with how many of them did, the most played first. */
fun playedNow(posts: List<Post>, now: Long): List<Pair<Post, Int>> = posts.filter { it.kind == Kind.STARTED && now - it.at < 7 * 24 * 60 * 60_000L }.groupBy { it.about }.values
    .map { all -> (all.find { it.cover != null } ?: all.first()) to all.distinctBy { it.by }.size }.sortedByDescending { it.second }.take(9)

/** Games that people the user follows scored 9 or higher, less those the user has. Each comes with who they are. */
fun lovedBy(state: SocialState, has: (String) -> Boolean): List<Pair<Post, List<Post>>> = state.known.let { k -> k.follows.filter { !k.hidden(it) }.flatMap { k.posts[it].orEmpty() } }
    .filter { it.ofGame && (it.tenths ?: 0) >= 90 && !state.known.quiet(it) }.sortedByDescending { it.at }.groupBy { it.about }.values.filter { !has(it.first().title) }
    .map { all -> (all.find { it.cover != null } ?: all.first()) to all.distinctBy { it.by }.sortedByDescending { it.tenths } }
    .sortedWith(compareByDescending<Pair<Post, List<Post>>> { it.second.size }.thenByDescending { it.second.first().tenths }).take(4)

/** One line of the feed: a share, or several ratings somebody gave in one go. */
class Bundle(val posts: List<Post>) { val first get() = posts.first(); val key get() = first.uri }

/** A score and nothing else, not even a screenshot, for everyone. Several of these become one card. */
private val Post.quick get() = rating && words.isEmpty() && tenths != null && !friends && shot == null

/** How much of someone the user does not follow stands in Everyone: this many cards out of any day. */
const val DAILY = 3

/** What one account may take of a page of the index, so that nobody fills it alone. */
internal const val SHARE = 15

/**
 * Keeps one account from filling Everyone. Of each stranger the newest [DAILY] of any 24 hours stay, and the same longer text only once.
 * Scores given in one go count as one, as they are one card. Nothing one account writes can hide what another wrote. [feed] is newest first.
 */
fun calm(feed: List<Post>, free: (String) -> Boolean): List<Post> {
    class Seen { val cards = mutableListOf<Long>(); val said = mutableSetOf<String>(); var run = 0L; var length = 0 }
    val seen = mutableMapOf<String, Seen>()
    return feed.filter { post ->
        if (free(post.by)) return@filter true
        val by = seen.getOrPut(post.by, ::Seen)
        if (post.quick && by.length in 1..11 && by.run - post.at <= 12 * 60 * 60_000L) { by.length++; return@filter true }
        if (by.cards.count { it - post.at < 24 * 60 * 60_000L } >= DAILY) return@filter false
        val said = post.words.lowercase().filter { it.isLetterOrDigit() }
        if (said.length >= 40 && !by.said.add(said)) return@filter false
        by.cards += post.at
        if (post.quick) { by.run = post.at; by.length = 1 }
        true
    }
}

/** Ratings without a word that one person gave within half a day stand together, where the newest of them is. */
fun bundled(feed: List<Post>): List<Bundle> {
    val held = mutableMapOf<String, MutableList<Post>>()
    val lines = mutableListOf<MutableList<Post>>()
    for (post in feed) {
        if (!post.quick) { lines += mutableListOf(post); continue }
        val open = held[post.by]?.takeIf { it.first().at - post.at <= 12 * 60 * 60_000L && it.size < 12 }
        if (open != null) open += post else lines += mutableListOf(post).also { held[post.by] = it }
    }
    // Two are still two cards, each with its own picture.
    return lines.flatMap { if (it.size >= 3) listOf(Bundle(it)) else it.map { one -> Bundle(listOf(one)) } }.sortedByDescending { it.first.at }
}

/**
 * What the user may care about: [games] of theirs by what they are called in short, and [people] they follow or whom someone they follow does.
 * It only moves posts about within a day, by as many hours as below.
 */
class Leaning(private val me: String?, private val people: Set<String>, private val games: Set<String>) {
    fun nudge(line: Bundle): Long = HOUR * (
        // Your own never sink below what they would be with everything going for them.
        if (line.first.by == me) CLOSE + GAME + WORDS
        else (if (line.first.by in people) CLOSE else 0) + (if (line.posts.any { it.ofGame && it.about in games }) GAME else 0) + if (line.first.words.isNotEmpty()) WORDS else 0
    )
    companion object { private const val HOUR = 60 * 60_000L; const val CLOSE = 5; const val GAME = 4; const val WORDS = 2 }
}

/**
 * The order of Everyone. Newer days first, and within a day the newest first, but for the nudges of [to].
 * The same person or the same game never comes twice in a row while that day has something else to put between.
 * Each of [cuts] is where a page that was read ended, so what the next one brings always goes below what was there.
 */
fun arranged(lines: List<Bundle>, to: Leaning, cuts: List<Long> = emptyList(), day: (Long) -> Long = { java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay() }): List<Bundle> {
    val out = ArrayList<Bundle>(lines.size)
    fun alike(a: Bundle, b: Bundle) = a.first.by == b.first.by || a.posts.size == 1 && b.posts.size == 1 && a.first.ofGame && b.first.ofGame && a.first.about == b.first.about
    lines.groupBy { line -> cuts.count { line.first.at < it } to -day(line.first.at) }.toSortedMap(compareBy({ it.first }, { it.second })).values.forEach { group ->
        val left = group.sortedByDescending { it.first.at + to.nudge(it) }.toMutableList()
        while (left.isNotEmpty()) {
            // Someone who has more than half of what is left goes next, or their posts would end up in a row at the foot of the day.
            val most = left.groupingBy { it.first.by }.eachCount().entries.find { it.value * 2 > left.size }?.key
            fun fits(it: Bundle) = out.isEmpty() || !alike(out.last(), it)
            out += left.removeAt(left.indexOfFirst { it.first.by == most && fits(it) }.takeIf { it >= 0 } ?: left.indexOfFirst(::fits).coerceAtLeast(0))
        }
    }
    return out
}

internal fun likeOf(uri: String, by: String, value: JsonObject): Like? = reading { subject(value)?.let { Like(uri, by, it, value.text("choice")?.let(::choiceIn), value.number("progress")?.takeIf { n -> n in 1..100 }?.toInt(), value.number("minutes")?.takeIf { n -> n in 1..6_000_000 }?.toInt(), value.yes("done")) } }

internal fun replyOf(uri: String, by: String, value: JsonObject, friends: Boolean, now: Long, cid: String = ""): Reply? = reading { replyIn(uri, by, value, friends, now, cid) }

private fun replyIn(uri: String, by: String, value: JsonObject, friends: Boolean, now: Long, cid: String): Reply? {
    val text = tidy(value.text("text"), MOST_REPLY, lines = true).ifEmpty { return null }
    return Reply(uri, by, subject(value) ?: return null, text, timeOf(value, now), friends, cid, value["parent"].obj()?.text("uri")?.takeIf { it.length < 600 && it != uri })
}

private fun subject(value: JsonObject) = value["subject"].obj()?.text("uri")?.takeIf { it.length < 600 }
private fun JsonObject.side(name: String) = number(name)?.takeIf { it in 1..20_000 }?.toInt()
private fun JsonObject.points() = number("score")?.takeIf { it in 1..100 }?.toInt()
private fun JsonObject.year() = number("year")?.takeIf { it in 1950..2100 }?.toInt()

/** The name of a picture, which also becomes a file name, so it may hold nothing but letters and digits. */
internal fun picture(value: JsonElement?): String? = value.obj()?.get("ref").obj()?.text("\$link")?.takeIf { CID.matches(it) }
private val CID = Regex("""[a-z0-9]{30,100}""")

/** Nobody is from the future. A clock that is a little ahead is forgiven, and anything further goes to the end, or it would be the newest at every look. */
private fun timeOf(value: JsonObject, now: Long): Long = try { value.text("createdAt")?.let { Instant.parse(it).toEpochMilli() } ?: 0 } catch (e: DateTimeException) { 0 } catch (e: ArithmeticException) { 0 }
    .let { if (it > now + 86_400_000L) 0 else it.coerceIn(0, now) }

/** Shortens to what fits in a Bluesky post, counting as Bluesky does: what looks like one character is one. */
fun fitting(text: String, most: Int = 300): String {
    val steps = BreakIterator.getCharacterInstance().apply { setText(text) }
    var count = 0
    var cut = 0
    while (true) {
        val next = steps.next()
        if (next == BreakIterator.DONE) return text
        count++
        if (count == most) cut = steps.previous().also { steps.next() }
        if (count > most) return text.substring(0, cut).trimEnd() + "\u2026"
    }
}

/** Two libraries side by side: what both have scored, the closest pair first. */
class Common(val pairs: List<Pair>) {
    class Pair(val title: String, val mine: Int, val theirs: Int, val gameId: Long?, val post: Post) { val apart get() = kotlin.math.abs(mine - theirs) }
    /** How far apart the scores are on average, in tenths. */
    val average: Double get() = pairs.map { it.apart }.average()
    val closest get() = pairs.first()
    /** One or two games say nothing about two people. */
    val enough get() = pairs.size >= 3
}

/** Everything that answers [uri], and what answers that. */
internal fun below(uri: String, replies: List<Reply>): List<Reply> {
    val under = replies.filter { it.parent != null }.groupBy { it.parent }
    val all = linkedMapOf<String, Reply>()
    val next = ArrayDeque(listOf(uri))
    // Anyone can write anything, also two comments that answer each other.
    while (next.isNotEmpty()) under[next.removeFirst()].orEmpty().forEach { if (it.uri != uri && all.put(it.uri, it) == null) next += it.uri }
    return all.values.toList()
}

/** [replies] without the ones in [gone] and all that was said below them. */
internal fun standing(replies: List<Reply>, gone: Set<String>): List<Reply> {
    if (gone.isEmpty()) return replies
    val out = gone.flatMap { below(it, replies) }.map { it.uri }.toSet() + gone
    return replies.filter { it.uri !in out }
}

/** The comments on a share as they are read: each with its answers under it, oldest first. An answer to an answer stands with the rest of them. */
fun threads(replies: List<Reply>): List<Pair<Reply, List<Reply>>> {
    val by = replies.associateBy { it.uri }
    fun top(reply: Reply): String {
        var at = reply
        // Anyone can write anything, also two comments that answer each other.
        val been = mutableSetOf(at.uri)
        while (true) { val up = at.parent?.let(by::get) ?: return at.uri; if (!been.add(up.uri)) return reply.uri; at = up }
    }
    val all = replies.sortedBy { it.at }.groupBy(::top)
    return replies.sortedBy { it.at }.filter { top(it) == it.uri }.map { head -> head to all[head.uri].orEmpty().filter { it.uri != head.uri } }
}
