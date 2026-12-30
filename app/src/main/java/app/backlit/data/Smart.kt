package app.backlit.data

import app.backlit.mark
import app.backlit.anyOf
import app.backlit.tr
import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/** A filter the user saved as a list. It is worked out each time, so games join and leave it by themselves. */
@Serializable
@Entity(tableName = "smart_lists")
data class SmartList(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Names of [Shelf], joined with "|". Empty takes every shelf. */
    val shelves: String = "",
    /** Names of [Platform], joined with "|". A game on any of them counts. */
    val platforms: String = "",
    /** Genres, kinds and moods, joined with "|". A game needs all of them. */
    val tags: String = "",
    /** How long it usually takes, in hours. */
    val longest: Int? = null,
    val shortest: Int? = null,
    /** The user's own score, in tenths. */
    val lowest: Int? = null,
    /** Only games without any time played. */
    val unplayed: Boolean = false,
    val service: Service? = null,
) {
    val shelfList: List<Shelf> get() = shelves.split("|").mapNotNull { name -> Shelf.entries.find { it.name == name } }
    val platformList: List<Platform> get() = platforms.split("|").mapNotNull { name -> Platform.entries.find { it.name == name } }
    val tagList: List<String> get() = tags.split("|").filter { it.isNotBlank() }

    /** Without any of them it would be the whole library. */
    val isEmpty: Boolean get() = rules.isEmpty()

    /** What a game must be to be on it, in words. */
    val rules: List<String> get() = buildList {
        if (unplayed) add(tr("Not played"))
        shelfList.takeIf { it.isNotEmpty() }?.let { add(anyOf(it.map { shelf -> shelf.label })) }
        platformList.takeIf { it.isNotEmpty() }?.let { add(tr("On {1}", anyOf(it.map { platform -> platform.label }))) }
        addAll(tagList.map { tr(it) })
        if (shortest != null && longest != null) add(tr("{1} to {2} hours", shortest, longest)) else if (longest != null) add(tr("Up to {1} hours", longest)) else if (shortest != null) add(tr("{1} hours or more", shortest))
        lowest?.let { add(tr("Scored {1} or more", "${it / 10}.${it % 10}")) }
        service?.let { add(if (it == Service.OTHER) tr("Another subscription") else it.label) }
    }

    fun has(entry: GameEntry): Boolean {
        val game = entry.game
        return !isEmpty &&
            (shelves.isEmpty() || game.shelf in shelfList) &&
            (platforms.isEmpty() || entry.systems().any { it in platformList }) &&
            tagList.all { it in game.genreNames || it in game.traitNames || it in game.moodNames } &&
            (longest == null || game.lengthHours.let { it != null && it <= longest }) &&
            (shortest == null || game.lengthHours.let { it != null && it >= shortest }) &&
            (lowest == null || game.tenths.let { it != null && it >= lowest }) &&
            (!unplayed || entry.minutes == 0) &&
            (service == null || game.ownership == Ownership.SUBSCRIPTION && game.service == service)
    }
}

/** The user's own copies when they are known, and otherwise everything the game came out on. */
fun GameEntry.systems(): Set<Platform> =
    (playthroughs.map { it.playthrough.platform } + game.ownedOn).filter { it.isNotBlank() }.ifEmpty { game.platforms.split("|") }.mapNotNullTo(mutableSetOf(), Platform::of)

/** What a subscription costs and since when. One of each kind. */
@Serializable
@Entity(tableName = "subscriptions")
data class Subscription(
    @PrimaryKey val service: Service,
    /** Hundredths of the user's own currency, for one month or one year. */
    val price: Int,
    val yearly: Boolean = false,
    /** The first day it was paid for, as an epoch day. */
    val since: Long,
    /** The last day of it. Null while it runs. */
    val until: Long? = null,
)

/** What one subscription cost and gave over some days. */
class Worth(val subscription: Subscription, val paid: Int, val minutes: Int, val games: List<GameEntry>, val finished: Int, val lastPlayedOn: Long?) {
    /** Hundredths for each hour. Null under an hour, where it would only be a large number. */
    val anHour: Int? = if (minutes >= 60) Math.round(paid * 60.0 / minutes).toInt() else null
}

/**
 * What [subscription] cost between two days, both included, against the hours logged in games played through it.
 * It is charged by the day: a year at 60 that began in July has cost 30 by the end of December.
 * Null when it did not run then.
 */
fun worthOf(subscription: Subscription, entries: List<GameEntry>, from: Long, to: Long): Worth? {
    val first = maxOf(from, subscription.since)
    val last = minOf(to, subscription.until ?: to)
    if (last < first) return null
    val days = first..last
    val aDay = subscription.price * (if (subscription.yearly) 1 else 12) / 365.25
    val here = entries.filter { it.game.ownership == Ownership.SUBSCRIPTION && it.game.service == subscription.service }
    fun GameEntry.sessions() = playthroughs.flatMap { it.sessions }.filter { it.playedOn in days }
    val played = here.filter { it.sessions().isNotEmpty() }.sortedByDescending { entry -> entry.sessions().sumOf { it.minutes } }
    return Worth(
        subscription, Math.round(aDay * (last - first + 1)).toInt(), played.sumOf { entry -> entry.sessions().sumOf { it.minutes } }, played,
        here.count { entry -> entry.playthroughs.any { it.playthrough.state == PlayState.FINISHED && it.playthrough.endedOn.let { day -> day != null && day in days } } },
        here.mapNotNull { entry -> entry.sessions().maxOfOrNull { it.playedOn } }.maxOrNull(),
    )
}

/** The user's own games just above and just below a score. */
class Neighbours(val above: GameEntry?, val same: List<GameEntry>, val below: GameEntry?) {
    val isEmpty get() = above == null && below == null && same.isEmpty()
}

fun neighboursOf(entries: List<GameEntry>, gameId: Long, tenths: Int): Neighbours {
    val rated = entries.filter { it.game.id != gameId && it.game.tenths != null }
    // Among equals the one nearest to the score: the last of those above it, the first of those below.
    val above = rated.filter { it.game.tenths!! > tenths }.sortedWith(compareBy<GameEntry> { it.game.tenths }.thenByDescending { it.game.place ?: Int.MAX_VALUE }.thenByDescending { it.game.touchedAt }).firstOrNull()
    val below = rated.filter { it.game.tenths!! < tenths }.sortedWith(compareByDescending<GameEntry> { it.game.tenths }.thenBy { it.game.place ?: Int.MAX_VALUE }.thenByDescending { it.game.touchedAt }).firstOrNull()
    return Neighbours(above, rated.filter { it.game.tenths == tenths }.sortedWith(compareBy<GameEntry> { it.game.place ?: Int.MAX_VALUE }.thenByDescending { it.game.touchedAt }), below)
}

/** Something the user wrote, with where the words they looked for stand in it. */
class Written(val entry: GameEntry, val kind: Kind, val text: String, val day: Long?, val at: IntRange) {
    enum class Kind(val english: String) { REVIEW(mark("Review")), NOTE(mark("Note")), STEP(mark("Checklist")); val label get() = tr(english) }

    /** The part around the words, short enough to read in a list, and where they stand in it. */
    fun excerpt(): Pair<String, IntRange> {
        var start = (at.first - 60).coerceAtLeast(0)
        if (start > 0) start = text.indexOf(' ', start).takeIf { it in 0 until at.first }?.plus(1) ?: start
        var end = (at.last + 121).coerceAtMost(text.length)
        if (end < text.length) end = text.lastIndexOf(' ', end).takeIf { it > at.last } ?: end
        val before = if (start > 0) "\u2026" else ""
        val cut = before + text.substring(start, end).replace('\n', ' ') + if (end < text.length) "\u2026" else ""
        val shift = before.length - start
        return cut to (at.first + shift..at.last + shift)
    }
}

/** Every review, session note and checklist line with [query] in it, the latest first. What an automatic read wrote does not count. */
fun search(entries: List<GameEntry>, query: String): List<Written> {
    val words = query.trim()
    if (words.length < 2) return emptyList()
    fun find(entry: GameEntry, kind: Written.Kind, text: String, day: Long?) =
        text.indexOf(words, ignoreCase = true).takeIf { it >= 0 }?.let { Written(entry, kind, text, day, it until it + words.length) }
    return entries.flatMap { entry ->
        listOfNotNull(find(entry, Written.Kind.REVIEW, entry.game.review, entry.game.ratedOn ?: entry.lastPlayedOn)) +
            entry.playthroughs.flatMap { it.sessions }.mapNotNull { find(entry, Written.Kind.NOTE, it.note, it.playedOn) } +
            entry.steps.mapNotNull { find(entry, Written.Kind.STEP, listOf(it.text, it.note).filter(String::isNotBlank).joinToString("\n"), it.doneOn) }
    }.sortedWith(compareByDescending<Written> { it.day ?: Long.MIN_VALUE }.thenBy { it.entry.game.title })
}

/** Lengths to log in one tap: what this game usually takes at a time, with a shorter and a longer one beside it. In quarters of an hour. */
fun GameEntry.quickMinutes(): List<Int> {
    val last = playthroughs.flatMap { it.sessions }.filter { it.minutes > 0 }.sortedWith(compareByDescending<Session> { it.playedOn }.thenByDescending { it.id }).take(5).map { it.minutes }.sorted()
    fun quarters(minutes: Double) = (Math.round(minutes / 15) * 15).toInt().coerceIn(15, 480)
    val usual = quarters(if (last.isEmpty()) 60.0 else last[last.size / 2].toDouble())
    return listOf(quarters(usual / 2.0), usual, quarters(usual * 2.0)).distinct()
}
