package app.backlit.data

import app.backlit.mark
import app.backlit.tr
import java.io.File
import java.io.IOException
import kotlin.math.log10
import kotlin.math.sqrt
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString

/** The ways into the search for someone without a title in mind. [tag] is Steam's number for it, and [art] the game whose picture stands for it. */
enum class Genre(val english: String, val tag: Int, val art: Long, /** Which side of the wide art shows, from -1 to 1. */ val side: Float = 0f) {
    ACTION(mark("Action"), 19, 814380), RPG(mark("RPG"), 122, 1086940), PLATFORMER(mark("Platformer"), 1625, 504230), STRATEGY(mark("Strategy"), 9, 289070), PUZZLE(mark("Puzzle"), 1664, 620),
    ADVENTURE(mark("Adventure"), 21, 1496590), HORROR(mark("Horror"), 1667, 883710), COZY(mark("Cozy"), 97376, 413150, 1f), STORY(mark("Story"), 1742, 1903340), OPEN(mark("Open world"), 1695, 292030);

    val label get() = tr(english)
}

/** What Steam's players say for the moods of the app. Not every mood has a word there. */
val moodTags = mapOf("Calm" to 1654, "Cozy" to 97376, "Funny" to 4136, "Sad" to 5608, "Dark" to 4342, "Tense" to 4064, "Scary" to 1667, "Epic" to 3965, "Thoughtful" to 15277, "Challenging" to 4026, "Social" to 7178)

/** A word that can end up in "You like ... games". [feel] says what a game is like rather than what it is. [weight] is small for what half of all games are. */
private class Word(val english: String, val feel: Boolean, val weight: Double = 1.0)

private val words = mapOf(
    4166 to Word(mark("atmospheric"), true, .6), 1654 to Word(mark("relaxing"), true), 97376 to Word(mark("cozy"), true), 4026 to Word(mark("difficult"), true, .8), 4136 to Word(mark("funny"), true, .9),
    5608 to Word(mark("emotional"), true), 4342 to Word(mark("dark"), true, .8), 4726 to Word(mark("cute"), true, .8), 1742 to Word(mark("story-rich"), true, .6), 1695 to Word(mark("open world"), true, .7),
    15277 to Word(mark("thoughtful"), true), 1677 to Word(mark("turn-based"), true, .9), 4004 to Word(mark("retro"), true, .7),
    1716 to Word(mark("roguelike"), false), 1628 to Word(mark("metroidvania"), false), 29482 to Word(mark("soulslike"), false), 32322 to Word(mark("deckbuilding"), false), 1662 to Word(mark("survival"), false, .9),
    1643 to Word(mark("building"), false, .9), 4328 to Word(mark("city building"), false), 87918 to Word(mark("farming"), false), 4434 to Word(mark("Japanese role-playing"), false), 122 to Word(mark("role-playing"), false, .6),
    5716 to Word(mark("mystery"), false), 3942 to Word(mark("science fiction"), false, .6), 1684 to Word(mark("fantasy"), false, .5), 1667 to Word(mark("horror"), false), 1685 to Word(mark("co-op"), false, .7),
    1774 to Word(mark("shooter"), false, .8), 1743 to Word(mark("fighting"), false), 699 to Word(mark("racing"), false), 701 to Word(mark("sports"), false), 1752 to Word(mark("rhythm"), false), 12472 to Word(mark("management"), false),
    1687 to Word(mark("stealth"), false), 1664 to Word(mark("puzzle"), false, .8), 1625 to Word(mark("platform"), false, .8), 9 to Word(mark("strategy"), false, .7), 255534 to Word(mark("automation"), false),
    1698 to Word(mark("point and click"), false), 3834 to Word(mark("exploration"), false, .6),
)

/** Close relatives count as one. */
private val kin = mapOf(3959 to 1716, 42804 to 1716, 1741 to 1677, 4325 to 1677, 14139 to 1677, 1721 to 1667, 3978 to 1667, 4231 to 122, 4474 to 122, 5537 to 1625, 1719 to 4136, 19995 to 4136, 1663 to 1774, 3814 to 1774, 5613 to 5716, 7332 to 1643)

/** What the app itself knows of a game, for one that Steam does not sell. */
private val known = mapOf(
    "RPG" to 122, "Platformer" to 1625, "Strategy" to 9, "Puzzle" to 1664, "Shooter" to 1774, "Fighting" to 1743, "Racing" to 699, "Sports" to 701, "Co-op" to 1685, "Cozy" to 97376, "Story rich" to 1742, "Open world" to 1695,
    "Roguelike" to 1716, "Metroidvania" to 1628, "Soulslike" to 29482, "Horror" to 1667, "Turn-based" to 1677, "Difficult" to 4026,
) + moodTags

/** On nearly every game, or about the shop more than the game. These say little about what is alike. */
private val loud = setOf(19, 21, 122, 9, 492, 4182, 3859, 7368, 4166, 3871, 4191, 1742, 128, 113, 7481, 3839, 1697, 597, 1684, 21978, 8666, 5350, 493, 12095, 6650, 4667, 4345)

/** How much two games are called the same things, from 0 to 1. */
internal fun likeness(a: Map<Int, Double>, b: Map<Int, Double>): Double {
    val both = a.entries.sumOf { (tag, much) -> much * (b[tag] ?: 0.0) }
    val size = sqrt(a.values.sumOf { it * it } * b.values.sumOf { it * it })
    return if (size == 0.0) 0.0 else both / size
}

/** The words for a game with their strength. The root keeps the first word from drowning the rest. */
internal val ShopGame.voice: Map<Int, Double> get() = tags.mapValues { (tag, many) -> sqrt(many.toDouble()) * if (tag in loud) .35 else 1.0 }

/** How sure it is that most people like it, from 0 to 1. */
internal val ShopGame.worth: Double get() = if (votes < 1) 0.0 else liked / 100.0 * (log10(votes.toDouble()) / 4.5).coerceAtMost(1.0)
private val ShopGame.sound get() = liked >= 78 && votes >= 800 && !partial.containsMatchIn(title)
private val partial = Regex("\\b(prologue|demo|playtest|soundtrack|dedicated server)\\b", RegexOption.IGNORE_CASE)

/** What the parts and editions of one series have in common: "Dark Souls II: Scholar of the First Sin" and "Dark Souls III" are both "dark souls". */
internal fun family(title: String): String = title.lowercase().substringBefore(':').substringBefore(" - ").split(Regex("[^\\p{L}\\p{N}']+")).filter { it.isNotEmpty() }
    .let { all -> all.take(1) + all.drop(1).takeWhile { !it.matches(Regex("\\d+|[ivx]+|remastered|remake|definitive|enhanced|complete|ultimate|deluxe|goty|edition|game|redux|directors?|director's")) } }.joinToString(" ")

/** Its number on Steam, also for one that is played elsewhere. */
private val Game.onSteam get() = storeId ?: priceId

/** What the user thinks of a game: above 0 for more of it, below for less. Null when nothing says. */
internal fun GameEntry.opinion(average: Int?): Double? = when {
    game.shelf == Shelf.WISHLIST -> null
    // A score counts against the user's own, but an 8 is never a complaint.
    game.tenths != null -> ((game.tenths - (average ?: 70)) / 10.0).let { if (game.tenths >= 80) it.coerceAtLeast(.8) else it }
    game.shelf == Shelf.DROPPED -> -1.0
    minutes >= 20 * 60 -> 1.0
    game.shelf == Shelf.FINISHED -> .5
    else -> null
}

/** What the home page suggests, kept for a day. */
@Serializable
data class Ideas(
    val on: Long = -1, val turn: Int = 0, /** Stands for the games it could start from that day. */ val of: Int = 0,
    /** The user's own game that [because] goes by. */
    val from: Long? = null, val because: List<ShopGame> = emptyList(),
    /** What the user likes, by Steam's numbers, and games that are all of it. */
    val likes: List<Int> = emptyList(), val liked: List<ShopGame> = emptyList(),
    val climbed: List<Climber> = emptyList(), val climbedOn: Long = -1,
    /** What Steam said about the user's own games. */
    val own: Map<Long, ShopGame> = emptyMap(),
) {
    /** Up [by] places among the most played games since last week. */
    @Serializable data class Climber(val game: ShopGame, val by: Int)

    /** "atmospheric puzzle", to go before "games". */
    val liking: String get() = likes.mapNotNull { words[it] }.let { all -> if (all.size > 1 && all.all { it.feel }) all.joinToString(", ") { tr(it.english) } else all.joinToString(" ") { tr(it.english) } }
}

/** The rules, apart from the network. */
object Suggesting {
    /** The games a suggestion may start from, the best first. Without scores it is the ones played most. */
    fun seeds(entries: List<GameEntry>): List<GameEntry> = entries.filter { it.game.onSteam != null && it.game.shelf != Shelf.WISHLIST }.let { all ->
        all.filter { (it.game.tenths ?: 0) >= 80 }.sortedWith(compareByDescending<GameEntry> { it.game.tenths }.thenByDescending { it.game.touchedAt }).take(12)
            .ifEmpty { all.filter { it.game.tenths == null && it.game.shelf != Shelf.DROPPED && it.minutes >= 10 * 60 }.sortedByDescending { it.minutes }.take(6) }
    }

    /** Pairs of words to ask the shop for, from the strongest that mean something. */
    fun questions(seed: ShopGame): List<List<Int>> {
        val own = seed.tags.entries.sortedByDescending { it.value }.map { it.key }.filter { it !in loud }.take(4)
        return when (own.size) { 0 -> emptyList(); 1 -> listOf(own); 2 -> listOf(own); 3 -> listOf(listOf(own[0], own[1]), listOf(own[0], own[2]), listOf(own[1], own[2])); else -> listOf(listOf(own[0], own[1]), listOf(own[0], own[2]), listOf(own[1], own[2]), listOf(own[2], own[3])) }
    }

    /** The closest to [to] first, one of each series, and none the user has. */
    fun closest(found: List<ShopGame>, to: Map<Int, Double>, entries: List<GameEntry>, without: Set<Long> = emptySet(), most: Int = 20): List<ShopGame> =
        found.distinctBy { it.appId }.filter { it.sound && it.appId !in without && entries.having(it.game) == null }
            .map { it to likeness(to, it.voice) * it.worth }.sortedByDescending { it.second }.map { it.first }.distinctBy { family(it.title) }.take(most)

    /** What the user's games are called, weighed by what they think of them, with how many liked games each word is on. */
    fun taste(entries: List<GameEntry>, own: Map<Long, ShopGame>): Map<Int, Pair<Double, Int>> {
        val average = entries.mapNotNull { it.game.tenths }.takeIf { it.isNotEmpty() }?.average()?.toInt()
        val sum = mutableMapOf<Int, Pair<Double, Int>>()
        for (entry in entries) {
            val much = entry.opinion(average) ?: continue
            val said = own[entry.game.onSteam]?.let { shop -> shop.tags.entries.sortedByDescending { it.value }.take(12).let { top -> top.associate { it.key to sqrt(it.value / top.first().value.coerceAtLeast(1).toDouble()) } } }
                ?: (entry.game.genreNames + entry.game.traitNames).mapNotNull { known[it] }.associateWith { .7 }
            val all = said + entry.game.moodNames.mapNotNull { known[it] }.associateWith { 1.0 }
            all.entries.groupBy({ kin[it.key] ?: it.key }, { it.value }).forEach { (tag, strong) -> sum[tag] = (sum[tag] ?: (0.0 to 0)).let { (s, n) -> s + much * strong.max() to if (much > 0) n + 1 else n } }
        }
        return sum
    }

    /** The one or two words that say best what the user likes. Empty while too little is known: a word needs three games. */
    fun likes(taste: Map<Int, Pair<Double, Int>>): List<Int> {
        val sure = taste.filter { (tag, v) -> tag in words && v.second >= 3 && v.first > 1 }.map { (tag, v) -> tag to v.first * words.getValue(tag).weight }.sortedByDescending { it.second }
        val first = sure.firstOrNull() ?: return emptyList()
        val near = sure.drop(1).filter { it.second >= first.second * .5 }
        val other = near.firstOrNull { words.getValue(it.first).feel != words.getValue(first.first).feel } ?: near.firstOrNull { words.getValue(first.first).feel }
        return listOfNotNull(first.first, other?.first).sortedByDescending { words.getValue(it).feel }
    }

    /** What rose the most among the games played on Steam. The list itself hardly changes from week to week. */
    fun climbers(climbs: Map<Long, Int>, shop: List<ShopGame>): List<Ideas.Climber> = shop.mapNotNull { game -> climbs[game.appId]?.takeIf { it > 0 }?.let { Ideas.Climber(game, it) } }.sortedByDescending { it.by }
}

/** Finds games the user may like, by their own scores and what Steam's players call them. Scores and hours stay here: the shop is only asked what it knows about games, by their numbers or by words. */
class Suggest(private val steam: Steam, private val file: File? = null) {
    private val lock = Mutex()
    private val ideas = MutableStateFlow(Ideas())
    val now = ideas.asStateFlow()
    private var read = false

    /** Looks once a day. [again] goes on to the next game of the user's. */
    suspend fun look(entries: List<GameEntry>, today: Long, again: Boolean = false) = lock.withLock {
        if (!read) { read = true; try { file?.takeIf { it.exists() }?.let { ideas.value = lenient.decodeFromString(it.readText()) } } catch (e: IOException) { } catch (e: SerializationException) { } }
        val before = ideas.value
        var now = before
        if (now.climbedOn != today) now = try { climb(now, today) } catch (e: IOException) { now }
        // A game that was taken out, or that the user thinks less of by now, has nothing to suggest.
        val seeds = Suggesting.seeds(entries)
        if (again || now.on != today || (if (now.from == null) now.of != seeds.mark else seeds.none { it.game.id == now.from })) now = try { think(now, entries, seeds, today, if (again) now.turn + 1 else now.turn) } catch (e: IOException) { now }
        if (now != before) { ideas.value = now; try { file?.writeText(lenient.encodeToString(now)) } catch (e: IOException) { } }
    }

    private val List<GameEntry>.mark get() = map { it.game.id }.hashCode()

    private suspend fun climb(had: Ideas, today: Long): Ideas {
        val climbs = steam.climbs()
        val up = climbs.filterValues { it > 0 }.entries.sortedByDescending { it.value }.take(40).map { it.key }
        return had.copy(climbed = if (up.isEmpty()) emptyList() else Suggesting.climbers(climbs, steam.shop(up)).take(20), climbedOn = today)
    }

    private suspend fun think(had: Ideas, entries: List<GameEntry>, seeds: List<GameEntry>, today: Long, turn: Int): Ideas = coroutineScope {
        val average = entries.mapNotNull { it.game.tenths }.takeIf { it.isNotEmpty() }?.average()?.toInt()
        val telling = (seeds + entries.mapNotNull { e -> e.opinion(average)?.let { e to kotlin.math.abs(it) } }.sortedByDescending { it.second }.map { it.first }).mapNotNull { it.game.onSteam }.distinct().take(50)
        val missing = telling.filter { it !in had.own }
        val own = had.own.filterKeys { it in telling } + (if (missing.isEmpty()) emptyList() else steam.shop(missing)).associateBy { it.appId }

        var from: GameEntry? = null
        var because = emptyList<ShopGame>()
        // One whose words lead nowhere makes room for the next.
        for (step in 0 until minOf(3, seeds.size)) {
            val seed = seeds[Math.floorMod(today + turn + step, seeds.size.toLong()).toInt()]
            val shop = own[seed.game.onSteam] ?: continue
            val found = Suggesting.questions(shop).map { async { steam.tagged(it) } }.awaitAll().flatten()
            val close = Suggesting.closest(found, shop.voice, entries, setOf(shop.appId))
            if (close.size >= 4) { from = seed; because = close; break }
        }
        val taste = Suggesting.taste(entries, own)
        val likes = Suggesting.likes(taste)
        val all = taste.mapValues { (tag, v) -> v.first.coerceAtLeast(0.0) * if (tag in loud) .35 else 1.0 }
        val liked = if (likes.isEmpty()) emptyList() else Suggesting.closest(steam.tagged(likes, count = 100), all, entries, because.take(8).mapTo(mutableSetOf()) { it.appId })
        Ideas(today, turn, seeds.mark, from?.game?.id, because, likes, liked, had.climbed, had.climbedOn, own)
    }

    /** Well liked games of one kind, the most played first, from place [from] on. */
    suspend fun kind(tag: Int, from: Int = 0): List<ShopGame> = steam.tagged(listOf(tag), from).filter { it.liked >= 70 && it.votes >= 300 && !partial.containsMatchIn(it.title) }
}
