package app.backlit.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import kotlinx.serialization.Serializable

/** One game of a series as a game database tells it, here so the series can be read offline and shows what is missing. */
@Serializable
@Entity(tableName = "volumes", primaryKeys = ["series", "title"])
data class Volume(
    val series: String,
    val title: String,
    val releasedOn: Long? = null,
    val year: Int? = null,
    val picture: String? = null,
    val rawgId: Long? = null,
    val igdbId: Long? = null,
    /** Where the user dismissed it, as not really one of these. */
    @ColumnInfo(defaultValue = "0") val left: Boolean = false,
) {
    fun isFor(game: Game) = igdbId != null && igdbId == game.igdbId || rawgId != null && rawgId == game.rawgId || plain(title) == plain(game.title)

    fun toGame() = Game(
        title = title, year = year, releasedOn = releasedOn, coverUrl = picture, rawgId = rawgId, igdbId = igdbId, series = series, shelf = Shelf.WISHLIST,
    )
}

/** What a game database says about one series. */
data class FoundSeries(val name: String, val volumes: List<Volume>)

/** A series in the order its games came out, with the user's own among them. */
class Series(val name: String, entries: List<GameEntry>, volumes: List<Volume>, today: Long) {
    class Part(val title: String, val year: Int?, val releasedOn: Long?, val entry: GameEntry?, val volume: Volume?)

    val own: List<GameEntry> = entries.filter { it.game.series.equals(name, ignoreCase = true) }
    val parts: List<Part>
    val finished = own.count { it.game.shelf == Shelf.FINISHED }
    val minutes = own.sumOf { it.minutes }
    val average: Int? = own.mapNotNull { it.game.tenths }.takeIf { it.size > 1 }?.average()?.let { Math.round(it).toInt() }

    /** The first one after the last they finished that is out and not over. Null before they have finished any. */
    val next: Part?

    init {
        val rest = own.toMutableList()
        val told = volumes.filter { it.series.equals(name, ignoreCase = true) && !it.left }.map { volume ->
            val entry = rest.find { volume.isFor(it.game) }?.also { rest -= it }
            Part(entry?.game?.title ?: volume.title, entry?.game?.year ?: volume.year, entry?.game?.releasedOn ?: volume.releasedOn, entry, volume)
        }
        parts = (told + rest.map { Part(it.game.title, it.game.year, it.game.releasedOn, it, null) })
            .sortedWith(compareBy<Part> { it.year ?: Int.MAX_VALUE }.thenBy { it.releasedOn ?: Long.MAX_VALUE }.thenBy { it.title })
        val last = parts.indexOfLast { it.entry?.game?.shelf == Shelf.FINISHED }
        next = if (last < 0) null else parts.drop(last + 1).firstOrNull { p ->
            val shelf = p.entry?.game?.shelf
            shelf != Shelf.FINISHED && shelf != Shelf.DROPPED && (p.releasedOn?.let { it <= today } ?: (p.year != null))
        }
    }
}

/** Every series with at least two games to show, the ones played most first. */
fun allSeries(entries: List<GameEntry>, volumes: List<Volume>, today: Long): List<Series> = entries.map { it.game.series }.filter { it.isNotBlank() }
    .distinctBy { it.lowercase() }.map { Series(it, entries, volumes, today) }.filter { it.parts.size > 1 }
    .sortedWith(compareByDescending<Series> { it.own.size }.thenByDescending { it.minutes }.thenBy { it.name.lowercase() })

private val loose = setOf("the", "of", "and", "a", "an", "in", "part", "episode", "chapter", "volume", "vol", "edition")
private val number = Regex("(?i)^(\\d+|[ivx]+|\\d+(st|nd|rd|th))$")

/**
 * A name for games that belong together, from what their titles share. RAWG groups games and does not name the group.
 * The longest beginning of [title] that at least half of the others start with too, or any of them when none is that common.
 */
fun seriesName(title: String, others: List<String>): String {
    fun words(of: String) = Regex("[^\\s:]+").findAll(of).filter { it.value.any(Char::isLetterOrDigit) }.toList()
    val places = words(title)
    val own = places.map { it.value }
    val rest = others.map { all -> words(all).map { it.value.lowercase() } }
    fun sharing(length: Int) = own.take(length).map(String::lowercase).let { start -> rest.count { it.take(length) == start } }
    // Cut from the title itself, so its colons stay.
    fun tidied(length: Int) = places.take(length).dropLastWhile { it.value.lowercase() in loose || number.matches(it.value) }
        .lastOrNull()?.let { title.substring(places[0].range.first, it.range.last + 1).trim(' ', '-', ',', '\u2122', '\u00AE') }.orEmpty()
    val lengths = own.size downTo 1
    val found = lengths.firstOrNull { sharing(it) * 2 >= rest.size && tidied(it).isNotEmpty() } ?: lengths.firstOrNull { sharing(it) > 0 && tidied(it).isNotEmpty() }
    return tidied(found ?: own.size).ifEmpty { title }
}
