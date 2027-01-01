package app.backlit.data

import app.backlit.ui.about
import java.io.IOException
import java.net.URLDecoder
import kotlinx.coroutines.flow.first

/** What another app sent, as far as its words tell. [title] is a guess until a store knows it. */
data class Shared(val title: String = "", val steam: Long? = null, val android: String? = null, val apple: Boolean = false) {
    val mobile get() = android != null || apple
    /** What can be kept when no store has been asked, or none answered. */
    val game get() = Game(
        title = title, coverUrl = steam?.let { SteamGame(it).coverUrl }, priceId = steam,
        platforms = if (steam != null) "PC" else if (android != null) "Android" else if (apple) "iOS" else "",
    )

    /** The game this is about, when the library has it. */
    fun among(entries: List<GameEntry>): GameEntry? = entries.find { it.game.isHere(game) || android != null && it.game.phonePackage == android }
}

/** The same game as [other], by its number on Steam or RAWG or by its title. */
internal fun Game.isHere(other: Game) = other.priceId.let { it != null && (it == storeId || it == priceId) } ||
    other.rawgId.let { it != null && it == rawgId } || plain(other.title).let { it.isNotEmpty() && it == plain(title) }

private val STEAM_PAGE = Regex("""(?:steampowered|steamcommunity)\.com/(?:agecheck/)?app/(\d{1,12})(?:/([^/?#\s]+))?""")
private val STEAM_SHORT = Regex("""s\.team/a/(\d{1,12})""")
private val PLAY_PAGE = Regex("""play\.google\.com/store/apps/details\?(?:\S*&)?id=([A-Za-z0-9._]+)""")
private val APPLE_PAGE = Regex("""(?:apps|itunes)\.apple\.com/\S*?app/(?:([^/\s]+)/)?id\d+""")
private val LINK = Regex("""https?://\S+""")
private val QUOTED = Regex("""["\u201C](.+?)["\u201D]""")
private val BEFORE = Regex("""^(?:check out|save \d+% on|buy|pre-?order|pre-?purchase)\s+""", RegexOption.IGNORE_CASE)
private val AFTER = Regex("""\s+(?:(?:on|in) (?:steam|the app\s?store|google play|gog(?:\.com)?)|for (?:nintendo switch|playstation|ps[45]|xbox|pc|windows|ios|android)|\((?:\d{4} )?(?:video )?game\))(?![\p{L}\d]).*$""", RegexOption.IGNORE_CASE)
/** What stands between the title of a page and the name of its site. */
private val SITE = Regex("""\s+(?:[|\u00B7\u2013\u2014-]|::)\s+""")
private const val LONGEST_TITLE = 80

/** Reads a page, a link or a line of text shared from another app. Shops and browsers word it each in their own way, so it only guesses. */
fun readShared(subject: String?, text: String?): Shared {
    val words = text.orEmpty()
    val steam = STEAM_PAGE.find(words)
    val apple = APPLE_PAGE.find(words)
    val said = listOf(subject.orEmpty(), words.replace(LINK, " ")).flatMap { it.lines() }.map { it.trim() }.filter { it.isNotEmpty() }
    val title = said.firstNotNullOfOrNull(::titleIn)
        ?: listOfNotNull(steam?.groupValues?.get(2), apple?.groupValues?.get(1)).firstNotNullOfOrNull(::unslug)
        ?: if (steam == null) LINK.find(words)?.value?.substringAfter("://")?.substringBefore('?')?.substringBefore('#')?.trimEnd('/')
            ?.split('/')?.drop(1)?.lastOrNull()?.takeIf { '.' !in it }?.let(::unslug) else null
    return Shared(
        title.orEmpty(), (steam ?: STEAM_SHORT.find(words))?.groupValues?.get(1)?.toLongOrNull(),
        PLAY_PAGE.find(words)?.groupValues?.get(1), apple != null,
    )
}

private fun titleIn(line: String): String? {
    val quoted = QUOTED.find(line)?.groupValues?.get(1)
    val name = (quoted ?: line).replace(Regex("[\u2122\u00AE\u00A9\u200E\u200F]"), "").replace(Regex("[\\s\u00A0]+"), " ").trim().replace(BEFORE, "").replace(AFTER, "").split(SITE).first().trim(' ', ':', ',')
    return name.takeIf { it.length <= LONGEST_TITLE && it.any(Char::isLetterOrDigit) }
}

/** "hades-ii" or "Hades_II" out of an address, as words. */
private fun unslug(part: String): String? {
    val words = (try { URLDecoder.decode(part, "UTF-8") } catch (e: IllegalArgumentException) { part }).split('-', '_', ' ').filter { it.isNotEmpty() }
    return words.joinToString(" ") { it.replaceFirstChar(Char::uppercase) }.takeIf { it.length <= LONGEST_TITLE && it.any(Char::isLetter) }
}

/** [sure] is true when a store or database lists it under this title. */
data class Found(val game: Game, val sure: Boolean)

/** Turns what was shared into a game. */
class Finder(private val settings: Settings, private val rawg: Rawg, private val steam: SteamStore, private val apps: AppStore, private val wikidata: Wikidata) {
    suspend fun find(shared: Shared): Found {
        shared.steam?.let { id -> onSteam(id)?.let { return Found(it, true) } }
        val title = shared.title.ifEmpty { return Found(shared.game, false) }
        if (shared.mobile) quietly { apps.find(title) }?.let { return Found(shared.game.copy(year = it.releaseDate.take(4).toIntOrNull(), genres = it.about().genres), true) }
        val key = settings.values.first().rawgKey
        if (key.isNotEmpty()) quietly { rawg.search(title, key) }?.find { plain(it.name) == plain(title) }?.let { return Found(it.toGame().copy(priceId = shared.steam), true) }
        if (shared.steam == null && !shared.mobile) quietly { steam.search(title) }?.find { plain(it.title) == plain(title) }?.let { match ->
            val known = shared.copy(title = match.title, steam = match.appId)
            return Found(match.appId?.let { onSteam(it) } ?: known.game, true)
        }
        // What never came to a computer or a phone is in no shop that answers.
        if (shared.steam == null && !shared.mobile) quietly { wikidata.search(title) }?.find { plain(it.title) == plain(title) }?.let { return Found(it.toGame(), true) }
        return Found(shared.game, false)
    }

    private suspend fun onSteam(id: Long): Game? = quietly { steam.about(id) }?.takeIf { it.title.isNotBlank() }?.let {
        Shared(it.title, id).game.copy(year = it.year, genres = it.genres, releasedOn = it.releasedOn)
    }

    /** A store that does not answer is passed over. */
    private suspend fun <T> quietly(ask: suspend () -> T?): T? = try { ask() } catch (e: IOException) { null } catch (e: RawgException) { null }
}
