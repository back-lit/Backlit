package app.backlit.data

import kotlin.math.abs

/** Two games in the library that look like one. */
data class Twins(val keep: GameEntry, val other: GameEntry)

private val BRACKETS = Regex("""\s*[(\[][^)\]]*[)\]]""")
/** What stores add to a title without it being another game. A remake or a remaster is one, so those words stay. */
private val WRAPPING = Regex(
    """[\s:,\u2013\u2014-]+(?:(?:the\s+)?(?:game of the year|goty|definitive|complete|deluxe|digital deluxe|gold|ultimate|standard|premium|special|enhanced|anniversary|legendary|launch|windows(?: 10| 11)?|xbox(?: one| series x\|s| 360)?|pc|console)\s+(?:edition|version)|goty|game preview|for (?:windows|xbox|pc)(?: 10| 11| one| series x\|s)?|windows(?: 10| 11)?|xbox(?: one| series x\|s| 360))$""",
    RegexOption.IGNORE_CASE,
)
private val ROMAN = mapOf("ii" to "2", "iii" to "3", "iv" to "4", "v" to "5", "vi" to "6", "vii" to "7", "viii" to "8", "ix" to "9", "x" to "10", "xi" to "11", "xii" to "12", "xiii" to "13", "xiv" to "14", "xv" to "15", "xvi" to "16")

/** A title without what differs from store to store. */
internal fun core(title: String): String {
    CORES[title]?.let { return it }
    // Posts bring titles of their own, so it does not grow for ever.
    if (CORES.size > 20_000) CORES.clear()
    return cored(title).also { CORES[title] = it }
}
private val CORES = java.util.concurrent.ConcurrentHashMap<String, String>()
private val MARKS = Regex("[\u2122\u00AE\u00A9]")
private val BETWEEN = Regex("""[^\p{L}\p{N}']+""")

private fun cored(title: String): String {
    var name = title.replace(MARKS, "").replace(BRACKETS, "").trim()
    while (true) name = WRAPPING.replace(name, "").trim().takeIf { it != name && it.isNotEmpty() } ?: break
    val words = name.lowercase().replace("&", " and ").split(BETWEEN).map { it.replace("'", "") }.filter { it.isNotEmpty() }
    // The first word is a name even when it is a letter: "X" is not "10".
    return words.mapIndexed { i, word -> if (i == 0) word else ROMAN[word] ?: word }.let { if (it.size > 1 && it[0] == "the") it.drop(1) else it }.joinToString("")
}

/** The likely pairs, the more played one of each first. Never one the user has said is two games. */
fun twins(entries: List<GameEntry>): List<Twins> = entries.groupBy { core(it.game.title) }.filterKeys { it.isNotEmpty() }.values.filter { it.size > 1 }.flatMap { same ->
    val order = same.sortedWith(compareByDescending<GameEntry> { it.minutes }.thenBy { it.game.id })
    order.drop(1).mapNotNull { other -> order.takeWhile { it !== other }.find { couldBeOne(it.game, other.game) }?.let { Twins(it, other) } }
}.sortedBy { it.keep.game.title.lowercase() }

private fun couldBeOne(a: Game, b: Game): Boolean {
    fun differ(x: Any?, y: Any?) = x != null && y != null && x != y
    return b.id !in a.apartIds && a.id !in b.apartIds && a.parentId != b.id && b.parentId != a.id &&
        !(a.parentId != null && a.parentId == b.parentId) &&
        // Two of the same shop are two things the shop sells.
        !differ(a.steamAppId, b.steamAppId) && !differ(a.xboxId, b.xboxId) && !differ(a.phonePackage, b.phonePackage) &&
        !(a.matched && b.matched && differ(a.igdbId, b.igdbId)) &&
        // The same title years apart is a remake or another game.
        !(a.year != null && b.year != null && abs(a.year - b.year) > 2)
}

/** What is left of two games once they are one. Where both say something, [keep] is right. */
internal fun combined(keep: Game, other: Game, now: Long): Game {
    fun lines(a: String, b: String) = (a.lines() + b.lines()).filter { it.isNotBlank() }.distinct().joinToString("\n")
    fun names(a: String, b: String) = (a.split("|") + b.split("|")).filter { it.isNotBlank() }.distinctBy { it.lowercase() }.joinToString("|")
    val order = listOf(Shelf.PLAYING, Shelf.FINISHED, Shelf.DROPPED, Shelf.BACKLOG, Shelf.WISHLIST)
    val shelf = order.first { it == keep.shelf || it == other.shelf }
    val told = if (keep.about.isEmpty() && keep.screenshots.isEmpty() && !keep.matched) other else keep
    val timed = if (keep.igdbId == null && !keep.matched) other else keep
    // A picture of their own goes before one from a store.
    val pictured = if (keep.coverFile == null && (other.coverFile != null || keep.coverUrl == null)) other else keep
    val copies = (keep.copies + other.copies).fold(emptyList<GameCopy>()) { all, one -> all.find { it.platform.equals(one.platform, true) && (it.ownership == one.ownership || it.ownership == null || one.ownership == null) }?.let { same -> all.map { if (it === same) it.copy(ownership = it.ownership ?: one.ownership) else it } } ?: (all + one) }
    val played = if (keep.steamAppId != null) keep else other
    val boxed = if (keep.xboxId != null) keep else other
    return keep.copy(
        year = keep.year ?: other.year, genres = keep.genres.ifEmpty { other.genres }, platforms = names(keep.platforms, other.platforms),
        rawgId = keep.rawgId ?: other.rawgId.takeIf { !keep.matched }, rawgSlug = keep.rawgSlug ?: other.rawgSlug.takeIf { !keep.matched },
        coverUrl = pictured.coverUrl, coverFile = pictured.coverFile, coverSettled = pictured.coverSettled, iconFile = keep.iconFile ?: other.iconFile, wideUrl = keep.wideUrl ?: other.wideUrl,
        shelf = shelf, tenths = keep.tenths ?: other.tenths, ratedOn = if (keep.tenths != null) keep.ratedOn else other.ratedOn, place = if (keep.tenths != null) keep.place else other.place,
        review = listOf(keep.review, other.review).filter { it.isNotBlank() }.distinct().joinToString("\n\n"),
        touchedAt = maxOf(keep.touchedAt, other.touchedAt).coerceAtMost(now),
        steamAppId = played.steamAppId, steamMinutes = played.steamMinutes, steamAhead = null, steamOffline = played.steamOffline, steamOwed = played.steamOwed, steamLow = null, steamOff = keep.steamOff && other.steamAppId == null,
        phonePackage = keep.phonePackage ?: other.phonePackage, xboxId = boxed.xboxId, xboxMinutes = boxed.xboxMinutes, xboxAhead = null, xboxLow = null, xboxPlayed = boxed.xboxPlayed,
        typicalHours = if (keep.lengthSet || !other.lengthSet) keep.typicalHours ?: other.typicalHours else other.typicalHours, lengthSet = keep.lengthSet || other.lengthSet,
        sorted = keep.sorted || other.sorted, lists = names(keep.lists, other.lists), traits = names(keep.traits, other.traits),
        about = told.about, screenshots = told.screenshots, aboutSource = told.aboutSource, aboutLink = told.aboutLink, aboutAskedAt = told.aboutAskedAt,
        releasedOn = keep.releasedOn ?: other.releasedOn, releaseSet = keep.releaseSet || keep.releasedOn == null && other.releaseSet, remind = keep.remind || other.remind,
        others = keep.others ?: other.others, othersVotes = if (keep.others != null) keep.othersVotes else other.othersVotes,
        progress = if (shelf == Shelf.FINISHED) 100 else listOfNotNull(keep.progress, other.progress).maxOrNull(),
        ownership = copies.firstOrNull()?.ownership, ownedOn = copies.firstOrNull()?.platform.orEmpty(), moreCopies = copies.drop(1).joinToString("\n") { it.line },
        developer = keep.developer.ifEmpty { other.developer }, publisher = keep.publisher.ifEmpty { other.publisher }, players = keep.players.ifEmpty { other.players },
        metacritic = keep.metacritic ?: other.metacritic, liked = keep.liked ?: other.liked,
        igdbId = timed.igdbId, igdbScore = timed.igdbScore, igdbPlayers = timed.igdbPlayers, igdbVotes = timed.igdbVotes, igdbAskedAt = timed.igdbAskedAt,
        toStory = timed.toStory, toExtras = timed.toExtras, toAll = timed.toAll,
        mode = if (shelf != Shelf.PLAYING) null else if (keep.shelf == Shelf.PLAYING) keep.mode else other.mode,
        upNext = listOfNotNull(keep.queued, other.queued).minOrNull().takeIf { shelf == Shelf.BACKLOG || shelf == Shelf.WISHLIST },
        dropReason = (keep.dropReason ?: other.dropReason).takeIf { shelf == Shelf.DROPPED },
        // Bought twice is paid twice.
        paid = if (keep.paid == null && other.paid == null) null else (keep.paid ?: 0) + (other.paid ?: 0),
        priceId = keep.priceId ?: other.priceId.takeIf { !keep.matched }, service = keep.service ?: other.service, leavesOn = keep.leavesOn ?: other.leavesOn,
        condition = keep.condition ?: other.condition, edition = keep.edition.ifEmpty { other.edition }, lentTo = keep.lentTo.ifEmpty { other.lentTo }, barcode = keep.barcode.ifEmpty { other.barcode },
        parentId = keep.parentId.takeIf { it != other.id } ?: other.parentId.takeIf { it != keep.id },
        storyTenths = keep.storyTenths ?: other.storyTenths, playTenths = keep.playTenths ?: other.playTenths, artTenths = keep.artTenths ?: other.artTenths, soundTenths = keep.soundTenths ?: other.soundTenths,
        moods = names(keep.moods, other.moods), pace = keep.pace ?: other.pace,
        series = if (keep.seriesSet || keep.series.isNotEmpty()) keep.series else other.series, seriesSet = keep.seriesSet || keep.series.isEmpty() && other.seriesSet,
        links = lines(keep.links, other.links), apart = (keep.apartIds + other.apartIds - keep.id - other.id).joinToString("|"),
    )
}
