package app.backlit.data

import app.backlit.mark
import app.backlit.anyOf
import app.backlit.tr
import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/** The rules of a list. They are worked out each time, so games join and leave it by themselves. Without rules it only keeps the name of a list that has no games yet. */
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

/** One of the user's lists: what they put on it by hand, and what fits its rules when it has any. */
class OwnList(val name: String, private val kept: List<SmartList>) {
    val rules: SmartList get() = kept.firstOrNull() ?: SmartList(name = name)
    fun fits(entry: GameEntry) = kept.any { it.has(entry) }
    fun has(entry: GameEntry) = entry.game.listNames.any { it.equals(name, ignoreCase = true) } || fits(entry)
}

/** Every list there is, in alphabetical order. */
fun ownLists(entries: List<GameEntry>, kept: List<SmartList>): List<OwnList> =
    (kept.map { it.name } + entries.flatMap { it.game.listNames }).distinctBy { it.lowercase() }.sortedBy { it.lowercase() }.map { name -> OwnList(name, kept.filter { it.name.equals(name, ignoreCase = true) }) }

/** What the user has it on or played it on. Empty when they never said. */
val GameEntry.ownSystems: Set<Platform> get() = (playthroughs.map { it.playthrough.platform } + game.copies.map { it.platform }).mapNotNullTo(mutableSetOf(), Platform::of)

/** The user's own copies when they are known, and otherwise everything the game came out on. */
fun GameEntry.systems(): Set<Platform> =
    (playthroughs.map { it.playthrough.platform } + game.copies.map { it.platform }).filter { it.isNotBlank() }.ifEmpty { game.platforms.split("|") }.mapNotNullTo(mutableSetOf(), Platform::of)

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
