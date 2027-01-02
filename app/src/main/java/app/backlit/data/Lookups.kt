package app.backlit.data

import app.backlit.tr
import android.os.SystemClock
import java.io.File
import java.io.IOException
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

const val GRID = "SteamGridDB"
private const val ASK_AGAIN = 30 * 86_400_000L

/** [url] is an address, [file] a picture already saved here and [icon] an app icon saved here. One of them is set. */
data class CoverChoice(val from: String, val url: String? = null, val file: String? = null, val icon: String? = null, val preview: String? = url)

/** [problem] says why SteamGridDB added nothing, when it was asked and failed. */
data class CoverChoices(val choices: List<CoverChoice>, val problem: String? = null)

/** [failed] is true when nobody could be reached, which is not the same as nobody knowing the title. */
data class Matches(val found: List<Match>, val failed: Boolean)

/**
 * One list from three. An entry of one source joins that of another by its number, or by its title when
 * only one there has it. A title two games share is left apart, as nobody can tell which is meant.
 */
internal fun together(igdb: List<Match>, rawg: List<RawgGame>, steam: List<StoreGame>): List<Match> {
    val list = igdb.toMutableList()
    for (game in rawg) {
        val same = list.indices.filter { plain(list[it].title) == plain(game.name) && list[it].rawg == null && (list[it].year == null || game.year == null || abs(list[it].year!! - game.year!!) <= 1) }
        if (same.size == 1) list[same[0]] = list[same[0]].let { it.copy(rawg = game, year = it.year ?: game.year, picture = it.picture ?: game.image) }
        else list += Match(game.name, game.year, game.image, rawg = game, platforms = game.platformNames.joinToString("|"))
    }
    for (game in steam) {
        val number = game.appId ?: continue
        if (list.any { it.steamId == number }) continue
        val same = list.indices.filter { plain(list[it].title) == plain(game.title) }
        if (same.size == 1 && list[same[0]].steamId == null) list[same[0]] = list[same[0]].copy(steamId = number)
        else list += Match(game.title, game.year, SteamGame(number).coverUrl, steamId = number, platforms = "PC")
    }
    return list
}

/** What a service says at this moment. [achievements] is null while unknown, and [closed] when [service] keeps them to itself. */
data class Live(val playing: Int? = null, val achievements: List<Achievement>? = null, val closed: Boolean = false, val service: String = "Steam")

/** Where the achievements of a game are read, or null when it is linked to neither. Steam goes first, as it also knows how rare each is without a key of its own. */
fun Preferences.achievementsOf(game: Game): String? = if (game.steamAppId != null && steamConnected) "Steam" else if (game.xboxId != null && xboxConnected) "Xbox" else null

/** Why there is no description. */
enum class Trouble { /** Nothing got through. */ OFFLINE, /** Somebody answered without an answer. */ SILENT, /** A key was turned away. */ REFUSED, /** Everyone answered, and nobody knows it. */ UNKNOWN }

/** Finds what a game page shows beyond the user's own log. */
class Lookups(
    private val library: Library,
    private val settings: Settings,
    private val rawg: Rawg,
    private val steam: SteamStore,
    private val apps: AppStore,
    private val grids: GridDb,
    private val steamWeb: Steam,
    private val igdb: Igdb,
    private val xbox: Xbox,
    private val saveIcon: suspend (String) -> String?,
    /** Whether another game may be asked about that nobody is waiting for. */
    private val may: () -> Boolean = { true },
    /** Where the box art of games in the feed is written down. */
    private val boxFile: File? = null,
    private val wikipedia: Wikipedia = Wikipedia(),
    private val wikidata: Wikidata = Wikidata(),
) {
    /** Games asked about since the app started. A failure is tried again next time, not on every visit. */
    private val asked = mutableSetOf<Long>()
    private val timed = mutableSetOf<Long>()
    private val lives = java.util.concurrent.ConcurrentHashMap<Long, Pair<Long, Live>>()
    /** Store numbers whose pictures were asked for since the app started. */
    private val boxed = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()
    private val boxing = Mutex()
    private val covering = Mutex()
    private val filling = Mutex()
    private val timing = Mutex()
    private val scoring = Mutex()
    private val gathering = Mutex()
    private val gathered = mutableSetOf<Long>()

    /** Games being asked about right now. */
    val busy = MutableStateFlow(emptySet<Long>())

    /** Why a game has nothing to show, for as long as the app runs. */
    val trouble = MutableStateFlow(emptyMap<Long, Trouble>())

    /** Allows another question about one game, or about all of them. */
    fun forget(gameId: Long? = null) { if (gameId == null) { asked.clear(); timed.clear(); boxed.clear(); gathered.clear() } else { asked -= gameId; timed -= gameId; gathered -= gameId } }

    /** Asks the store that fits the game best, then RAWG. Does nothing when there is something to show already. */
    suspend fun about(entry: GameEntry) {
        look(entry)
        boxes()
        library.entry(entry.game.id)?.let { times(it.game) }
        library.entry(entry.game.id)?.let { series(it.game) }
    }

    /** Asks again about one game, even when it has a description or was told never to. False when no store knew it. */
    suspend fun refresh(entry: GameEntry): Boolean {
        library.askAgain(entry.game.id)
        asked -= entry.game.id
        look(library.entry(entry.game.id) ?: return false)
        return (library.entry(entry.game.id)?.game?.aboutAskedAt ?: 0) > 0 && library.entry(entry.game.id)?.game?.aboutSource != null
    }

    /**
     * Asks about games nobody has opened yet, so genres and automatic lists fill in by themselves.
     * Slow on purpose: Steam and Apple both limit how fast they may be asked. Stops without a connection and when a store has had enough.
     */
    suspend fun fillAll(pause: Long = 4_000) {
        boxes()
        if (!filling.tryLock()) return
        try {
            for (entry in library.all()) {
                if (entry.game.aboutAskedAt != 0L) continue
                if (!may()) return
                val answered = look(entry) ?: continue
                if (!answered) return
                delay(pause)
            }
            // The stores have now said which of the rest Steam sells.
            boxes()
        } finally {
            filling.unlock()
        }
    }

    /** Times, scores and series, one after the other, so no service is asked twice at once. */
    suspend fun gather() { fillTimes(); fillScores(); fillSeries() }

    /** Fills in every game IGDB has not been asked about. Stops at the first failure. */
    suspend fun fillTimes(pause: Long = 700) {
        if (!settings.values.first().igdbReady || !timing.tryLock()) return
        try {
            for (entry in library.all()) {
                if (entry.game.igdbAskedAt != 0L) continue
                if (!may()) return
                if (!times(entry.game)) return
                delay(pause)
            }
        } finally {
            timing.unlock()
        }
    }

    /** Times change as more people send theirs in, so they are read again now and then. False when IGDB did not answer. */
    private suspend fun times(game: Game): Boolean {
        val saved = settings.values.first()
        if (!saved.igdbReady || game.igdbAskedAt > System.currentTimeMillis() - freshFor(game) || !timed.add(game.id)) return true
        return try {
            library.fillTimes(game.id, igdb.find(game, saved.igdbId, saved.igdbSecret))
            true
        } catch (e: IOException) {
            false
        }
    }

    /** The scores of a new game still move, so they are read every week until it has been out for a year. */
    private fun freshFor(game: Game): Long {
        val today = java.time.LocalDate.now()
        val young = game.releasedOn?.let { it > today.toEpochDay() - 365 } ?: (game.year != null && game.year >= today.year)
        return if (young) 7 * 86_400_000L else 2 * ASK_AGAIN
    }

    /** Reads what other players give the games the user has rated, where that is unknown or out of date. Stops at the first failure. */
    suspend fun fillScores(pause: Long = 300) {
        val saved = settings.values.first()
        if (!saved.igdbReady && saved.rawgKey.isBlank() || !scoring.tryLock()) return
        try {
            for (entry in library.all()) {
                val game = entry.game
                if (game.tenths == null) continue
                val due = saved.igdbReady && game.igdbAskedAt <= System.currentTimeMillis() - freshFor(game) || saved.rawgKey.isNotBlank() && game.rawgId != null && game.othersAskedAt <= System.currentTimeMillis() - freshFor(game)
                if (due && !may()) return
                if (saved.igdbReady && game.igdbAskedAt <= System.currentTimeMillis() - freshFor(game)) {
                    if (!times(game)) return
                    delay(pause)
                }
                val id = game.rawgId
                if (saved.rawgKey.isBlank() || id == null || game.othersAskedAt > System.currentTimeMillis() - freshFor(game)) continue
                val (tenths, votes) = rawg.score(id, saved.rawgKey)
                library.fillOthers(game.id, tenths, votes)
                delay(pause)
            }
        } catch (e: IOException) {
            // Offline, over the limit or a refused key. The scores there are stay.
        } finally {
            scoring.unlock()
        }
    }

    /** Finds the series of every game that was never asked about. Stops at the first failure. */
    suspend fun fillSeries(pause: Long = 400) {
        if (!gathering.tryLock()) return
        try {
            for (id in library.all().filter { it.game.seriesAskedAt == 0L }.map { it.game.id }) {
                // An earlier answer may have brought this one with it.
                val game = library.entry(id)?.game?.takeIf { it.seriesAskedAt == 0L } ?: continue
                if (!may()) return
                when (series(game)) { true -> delay(pause); false -> return; null -> Unit }
            }
        } finally {
            gathering.unlock()
        }
    }

    /** False when the one asked did not answer, null when there was nobody to ask or nothing to ask. */
    private suspend fun series(game: Game): Boolean? {
        if (game.seriesAskedAt > System.currentTimeMillis() - 2 * ASK_AGAIN || game.seriesSet && game.series.isEmpty()) return null
        val saved = settings.values.first()
        val ask: suspend () -> FoundSeries? = when {
            saved.igdbReady && game.igdbId != null -> ({ igdb.series(game.igdbId, saved.igdbId, saved.igdbSecret) })
            saved.rawgKey.isNotBlank() && game.rawgId != null -> ({ rawg.series(game, game.rawgId, saved.rawgKey) })
            else -> return null
        }
        if (!gathered.add(game.id)) return null
        return try {
            library.fillSeries(game.id, ask())
            true
        } catch (e: IOException) {
            false
        }
    }

    /** What changes from hour to hour. Anything that cannot be read is left out, and read again next time. */
    suspend fun live(game: Game): Live {
        val saved = settings.values.first()
        val service = saved.achievementsOf(game)
        val appId = game.storeId
        if (appId == null && service == null) return Live()
        lives[game.id]?.let { (at, seen) -> if (System.currentTimeMillis() - at < 10 * 60_000) return seen }
        val playing = if (appId == null) null else try { steamWeb.playingNow(appId) } catch (e: IOException) { null }
        var closed = false
        val achievements = if (service == null) null else try {
            if (service == "Steam") steamWeb.achievements(game.steamAppId!!, saved.steamId, saved.steamKey) else xbox.achievements(saved.xboxKey, saved.xboxPlayer, game.xboxId!!)
        } catch (e: IOException) {
            closed = (e as? LookupException)?.refused == true
            null
        }
        if (achievements != null) library.setFeats(game.id, achievements)
        if (appId != null) try { steam.liked(appId)?.let { library.setLiked(game.id, it) } } catch (e: IOException) { /* The dial stays away. */ }
        return Live(playing, achievements, closed, service ?: "Steam").also { if (playing != null || service == "Xbox" && achievements != null) lives[game.id] = System.currentTimeMillis() to it }
    }

    /** False when the next game would fare no better, null when there was nothing to ask. */
    private suspend fun look(entry: GameEntry): Boolean? {
        val game = entry.game
        val told = game.about.isNotEmpty() || game.screenshots.isNotEmpty()
        // A time of 0 means it is due, also when there is something to show already.
        if (game.aboutAskedAt != 0L && (told || game.aboutAskedAt > System.currentTimeMillis() - ASK_AGAIN)) return null
        if (!asked.add(game.id)) return null
        busy.update { it + game.id }
        try {
            return ask(entry)
        } finally {
            busy.update { it - game.id }
        }
    }

    /** Games the user may have meant by [title], from every source that can be asked. A source that fails is left out. */
    suspend fun matches(title: String): Matches {
        val saved = settings.values.first()
        var failed = 0
        suspend fun <T> quietly(ask: suspend () -> List<T>): List<T> = try { ask() } catch (e: IOException) { failed++; emptyList() } catch (e: RawgException) { failed++; emptyList() }
        val told = if (saved.igdbReady) quietly { igdb.search(title, saved.igdbId, saved.igdbSecret) } else if (saved.rawgKey.isBlank()) quietly { wikidata.search(title) } else emptyList()
        val rawgs = if (saved.rawgKey.isNotBlank()) quietly { rawg.search(title, saved.rawgKey, pageSize = 20) } else emptyList()
        val sold = quietly { steam.search(title) }
        return Matches(together(told, rawgs, sold), failed > 0 && told.isEmpty() && rawgs.isEmpty() && sold.isEmpty())
    }

    /** Asks everything again about a game the user has just matched. */
    suspend fun rematched(gameId: Long) {
        forget(gameId)
        library.entry(gameId)?.let { about(it) }
        val key = settings.values.first().rawgKey
        val game = library.entry(gameId)?.game ?: return
        if (key.isNotBlank() && game.rawgId != null && game.othersAskedAt == 0L) try {
            rawg.score(game.rawgId, key).let { (tenths, votes) -> library.fillOthers(gameId, tenths, votes) }
        } catch (e: IOException) { /* Read with the rest another day. */ }
    }

    /**
     * What there is to say about a game that is not in the library, as one that was never saved.
     * It comes in pieces, so the page fills in as the answers do. The last one is complete.
     */
    fun preview(game: Game): Flow<Game> = flow {
        var shown = game
        val saved = settings.values.first()
        emit(shown)
        try {
            if (saved.igdbReady) shown = shown.timed(igdb.find(shown, saved.igdbId, saved.igdbSecret), System.currentTimeMillis())
            emit(shown)
        } catch (e: IOException) { /* The stores may still answer. */ }
        val answer = describe(GameEntry(shown, emptyList()))
        // Nothing found is not remembered, so the game is asked about once more if it is added.
        if (answer.about != null) shown = shown.told(answer.about, System.currentTimeMillis())
        emit(shown)
        shown.storeId?.let { id ->
            try {
                steamWeb.art(listOf(id))[id]?.let { shown = shown.copy(coverUrl = it.box ?: shown.coverUrl, wideUrl = it.hero ?: shown.wideUrl) }
                shown = shown.copy(liked = steam.liked(id))
            } catch (e: IOException) { /* The picture it came with stays. */ }
            emit(shown)
        }
    }

    /** The App Store for mobile games, then Steam for anything it sells, RAWG for what is left, and IGDB last. */
    private suspend fun ask(entry: GameEntry): Boolean {
        val game = entry.game
        val answer = describe(entry)
        trouble.update { if (answer.trouble == null) it - game.id else it + (game.id to answer.trouble) }
        if (answer.about != null) {
            library.fillAbout(game.id, answer.about)
            val key = settings.values.first().rawgKey
            if (answer.about.source != Source.RAWG && key.isNotBlank()) addTraits(game, key)
            return true
        }
        // Only a real "not found" is remembered.
        if (!answer.failed) library.fillAbout(game.id, null)
        return !answer.stalled
    }

    /** The user's own key for the game search. A store that turns the phone away is another matter. */
    private class KeyRefused : LookupException(refused = true)

    private class Answer(val about: About?, val failed: Boolean, val trouble: Trouble? = null, /** Nobody can be asked about another game either. */ val stalled: Boolean = false)

    private suspend fun describe(entry: GameEntry): Answer {
        val game = entry.game
        val saved = settings.values.first()
        val key = saved.rawgKey
        var doubtful: About? = null
        val stores = buildList<suspend () -> About?> {
            if (isMobile(entry) && !game.matched) add {
                apps.find(game.title)?.also { app ->
                    // Typed in by hand, it has nothing to show yet.
                    if (app.icon != null && game.iconFile == null && game.coverFile == null && game.coverUrl == null && !game.coverSettled && game.id != 0L)
                        saveIcon(app.icon)?.let { library.setIcon(game.id, it) }
                }?.about()
            }
            val number = if (game.matched) game.storeId else game.steamAppId ?: game.priceId
            if (number != null) add { steam.about(number) }
            else if (!game.matched) add {
                val found = steam.find(game.title)?.let { steam.about(it) }
                // The same title years apart can be another game, or an old one that reached Steam late. RAWG goes first then.
                if (found?.year != null && game.year != null && abs(found.year - game.year) > 2) { doubtful = found; null } else found
            }
            if (key.isNotBlank() && (game.rawgId != null || !game.matched)) add {
                val id = game.rawgId ?: try {
                    rawg.search(game.title, key, pageSize = 5).called(game.title) { it.name }.firstOrNull()?.id
                } catch (e: RawgException) {
                    throw if (e.problem == RawgProblem.KEY_REFUSED) KeyRefused() else if (e.problem == RawgProblem.OFFLINE) IOException(e) else LookupException(refused = false)
                }
                id?.let { try { rawg.about(it, key) } catch (e: LookupException) { throw if (e.refused) KeyRefused() else e } }
            }
            if (saved.igdbReady && game.igdbId != null) add { igdb.about(game.igdbId, saved.igdbId, saved.igdbSecret) }
            add { wikipedia.about(game.wanted, wikidata) }
            // Without its number, as the pictures and prices there may be those of another game.
            add { doubtful?.copy(link = "") }
        }
        var trouble: Trouble? = null
        var stalled = false
        for (store in stores) {
            try {
                val found = store()
                if (found != null && !found.isEmpty) return Answer(found, false)
            } catch (e: IOException) {
                // A key that was refused is the one the user can do something about.
                val why = if (e !is LookupException) Trouble.OFFLINE else if (e is KeyRefused) Trouble.REFUSED else Trouble.SILENT
                if (trouble == null || why == Trouble.REFUSED) trouble = why
                if (e !is LookupException || e.busy) stalled = true
            }
        }
        return Answer(null, trouble != null, trouble ?: Trouble.UNKNOWN, stalled)
    }

    /** Steam and Apple do not say whether a game is cozy or a roguelike. RAWG's players do. */
    private suspend fun addTraits(game: Game, key: String) {
        if (game.matched && game.rawgId == null) return
        try {
            val match = rawg.search(game.title, key, pageSize = 5).let { found -> if (game.rawgId != null) found.find { it.id == game.rawgId } else found.called(game.title) { it.name }.firstOrNull() }
            if (match != null) library.fillTraits(game.id, match.toGame().traitNames)
        } catch (e: RawgException) {
            // The description is saved already, and these are only an extra.
        }
    }

    /** Asks Steam where the box art of its games is, many at a time. Offline, it is tried again later. */
    suspend fun boxes() = boxing.withLock {
        val wanted = library.wantingBoxes().filterValues { it !in boxed }
        try {
            for (ids in wanted.values.distinct().chunked(50)) {
                val found = steamWeb.art(ids)
                boxed += ids
                wanted.forEach { (game, id) -> if (id in ids) found[id]?.let { library.fillBox(game, it) } }
            }
        } catch (e: IOException) {
            // The pictures there are keep their place.
        }
    }

    @Serializable private class Box(val url: String, val at: Long)
    private val boxArt = java.util.concurrent.ConcurrentHashMap<Long, Box>()
    private var boxesRead = false
    /** When Steam was last asked in vain. The others that wait must not each find that out for themselves. */
    @Volatile private var boxesFailed = -SILENCE
    private val asking = mutableSetOf<Long>()
    private val fetching = Mutex()
    private companion object { const val SILENCE = 60_000L }

    /** The box art of a game someone else posted about, if it was asked for before. Empty when Steam has none. */
    fun boxKnown(id: Long): String? = boxArt[id]?.url

    /** Asks Steam for it. The posts that come into view together are asked for together, and each only once. */
    suspend fun box(id: Long): String {
        synchronized(asking) { asking += id }
        delay(40)
        return fetching.withLock {
            readBoxes()
            boxArt[id]?.let { return@withLock it.url }
            if (SystemClock.elapsedRealtime() - boxesFailed < SILENCE) return@withLock ""
            val some = synchronized(asking) { asking.toList().also { asking.clear() } }.filter { !boxArt.containsKey(it) }.take(50)
            try {
                val found = steamWeb.art((some + id).distinct())
                val at = System.currentTimeMillis()
                (some + id).forEach { boxArt[it] = Box(found[it]?.box.orEmpty(), at) }
                keepBoxes()
                boxArt[id]?.url.orEmpty()
            } catch (e: IOException) {
                boxesFailed = SystemClock.elapsedRealtime()
                "" // Without a connection the picture that came with the post stands in, and it is asked again later.
            }
        }
    }

    /** What an earlier start asked. An address holds for a month, and "Steam has none" for a week. */
    private suspend fun readBoxes() {
        if (boxesRead) return
        boxesRead = true
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            try { boxFile?.takeIf { it.exists() }?.let { lenient.decodeFromString<Map<Long, Box>>(it.readText()) }.orEmpty().forEach { (id, box) -> if (now - box.at in 0..(if (box.url.isEmpty()) 7 else 30) * 86_400_000L) boxArt.putIfAbsent(id, box) } }
            catch (e: IOException) { } catch (e: IllegalArgumentException) { /* Cut off. It fills again. */ }
        }
    }

    private suspend fun keepBoxes() = withContext(Dispatchers.IO) {
        val all = boxArt.entries.sortedByDescending { it.value.at }.take(1_000).associate { it.key to it.value }
        try { boxFile?.writeText(lenient.encodeToString(all)) } catch (e: IOException) { /* A full phone asks again next time. */ }
    }

    /** Swaps wide or missing pictures for box art. Stops at the first problem and carries on another day. */
    suspend fun covers() = covering.withLock {
        val key = settings.values.first().gridKey
        if (key.isNotBlank()) try {
            for (game in library.wantingCovers()) {
                if (!may()) return@withLock
                val mark = "grid|${game.title}|${game.year}"
                if (wiking.withLock { readWiki(); wikiArt[mark].holds() }) continue
                try {
                    val found = grids.covers(game, key).firstOrNull()?.url ?: wikiBoxes(listOf(game.wanted))[game.wanted].takeIf { game.coverUrl == null }
                    library.fillCover(game.id, found)
                    // New covers are drawn every day, so a game without one is asked about again in a week.
                    if (found == null) wiking.withLock { wikiArt[mark] = Box("", System.currentTimeMillis()); keepWiki() }
                } catch (e: LookupException) { if (!e.onlyThis) throw e }
                delay(250)
            }
        } catch (e: IOException) {
            // Offline, or the key was refused. The cover picker reports the same problem.
        }
        val left = library.wantingWiki()
        if (left.isEmpty() || !may()) return@withLock
        val found = wikiBoxes(left.map { it.wanted })
        left.forEach { game -> found[game.wanted]?.let { library.fillWiki(game.id, it) } }
    }

    private val Game.wanted get() = Wanted(title, year)
    private val wikiFile get() = boxFile?.resolveSibling("wiki.json")
    private val wikiArt = mutableMapOf<String, Box>()
    private var wikiRead = false
    private val wiking = Mutex()

    /** Boxes from Wikipedia, each asked for once a month, or once a week when it had none. Empty without a connection. */
    suspend fun wikiBoxes(games: List<Wanted>): Map<Wanted, String> = wiking.withLock {
        val now = System.currentTimeMillis()
        fun Wanted.key() = "$title|$year"
        readWiki()
        try {
            // A few at a time, and written down each time: what came before a refusal is not asked again.
            games.filter { !wikiArt[it.key()].holds() }.distinct().chunked(Wikipedia.AT_ONCE).forEachIndexed { i, ask ->
                if (i > 0) delay(1_000)
                val found = wikipedia.boxes(ask)
                ask.forEach { wikiArt[it.key()] = Box(found[it].orEmpty(), now) }
                keepWiki()
            }
        } catch (e: IOException) { /* What was found before is still good. */ }
        games.mapNotNull { game -> wikiArt[game.key()]?.url?.ifEmpty { null }?.let { game to it } }.toMap()
    }

    private fun Box?.holds() = this != null && System.currentTimeMillis() - at in 0..(if (url.isEmpty()) 7 else 30) * 86_400_000L

    private suspend fun readWiki() {
        if (wikiRead) return
        wikiRead = true
        withContext(Dispatchers.IO) { try { wikiFile?.takeIf { it.exists() }?.let { wikiArt += lenient.decodeFromString<Map<String, Box>>(it.readText()) } } catch (e: IOException) { } catch (e: IllegalArgumentException) { /* Cut off. It fills again. */ } }
    }

    private suspend fun keepWiki() {
        val all = wikiArt.entries.sortedByDescending { it.value.at }.take(3_000).associate { it.key to it.value }
        withContext(Dispatchers.IO) { try { wikiFile?.writeText(lenient.encodeToString(all)) } catch (e: IOException) { /* A full phone asks again next time. */ } }
    }

    @Serializable private class Alike(val games: List<Volume>, val at: Long)
    private val alikeFile get() = boxFile?.resolveSibling("similar.json")
    private val alike = mutableMapOf<Long, Alike>()
    private var alikeRead = false
    private val likening = Mutex()

    /** Games like one that IGDB knows, asked for once a month. Empty without a key for it, or without a connection. */
    suspend fun similar(igdbId: Long?): List<Volume> = likening.withLock {
        val saved = settings.values.first()
        if (igdbId == null || !saved.igdbReady) return emptyList()
        if (!alikeRead) {
            alikeRead = true
            withContext(Dispatchers.IO) { try { alikeFile?.takeIf { it.exists() }?.let { alike += lenient.decodeFromString<Map<Long, Alike>>(it.readText()) } } catch (e: IOException) { } catch (e: IllegalArgumentException) { } }
        }
        val now = System.currentTimeMillis()
        alike[igdbId]?.takeIf { now - it.at in 0..30 * 86_400_000L }?.let { return it.games }
        try {
            alike[igdbId] = Alike(igdb.similar(igdbId, saved.igdbId, saved.igdbSecret), now)
            val all = alike.entries.sortedByDescending { it.value.at }.take(300).associate { it.key to it.value }
            withContext(Dispatchers.IO) { try { alikeFile?.writeText(lenient.encodeToString(all)) } catch (e: IOException) { /* A full phone asks again next time. */ } }
        } catch (e: IOException) { /* What was found before is still good. */ }
        alike[igdbId]?.games.orEmpty()
    }

    suspend fun coverChoices(entry: GameEntry): CoverChoices {
        val game = entry.game
        val key = settings.values.first().gridKey
        var problem: String? = null
        val choices = buildList {
            if (game.coverFile != null) add(CoverChoice(tr("Saved"), file = game.coverFile))
            if (!game.coverUrl.isNullOrEmpty()) add(CoverChoice(if ("steamgriddb.com" in game.coverUrl) GRID else if (isWikiBox(game.coverUrl)) "Wikipedia" else if ("rawg.io" in game.coverUrl) tr("Game search") else "Steam", game.coverUrl))
            val told = (game.storeId ?: game.priceId)?.let { id -> try { steamWeb.art(listOf(id))[id]?.box } catch (e: IOException) { null } }
            (told ?: game.steamAppId?.takeIf { !isSteamBox(game.coverUrl) }?.let { SteamGame(it).coverUrl })?.let { add(CoverChoice("Steam", it)) }
            if (game.iconFile != null) add(CoverChoice(tr("App icon"), icon = game.iconFile))
            else if (isMobile(entry)) try {
                apps.find(game.title)?.icon?.let { saveIcon(it) }?.let { add(CoverChoice(tr("App icon"), icon = it)) }
            } catch (e: IOException) {
                // The other sources still have something to offer.
            }
            if (told == null && !isMobile(entry)) wikiBoxes(listOf(game.wanted)).values.forEach { add(CoverChoice("Wikipedia", it)) }
            if (key.isNotBlank()) try {
                grids.covers(game, key).take(24).forEach { add(CoverChoice(GRID, it.url, preview = it.thumb)) }
            } catch (e: IOException) {
                problem = if ((e as? LookupException)?.refused == true) tr("SteamGridDB refused your key. Check it in Settings")
                else tr("SteamGridDB could not be reached. Try again later")
            }
        }
        return CoverChoices(choices.distinctBy { it.url ?: it.file ?: it.icon }, problem)
    }

    private fun isMobile(entry: GameEntry) = entry.game.phonePackage != null || entry.devices == setOf(Device.MOBILE)
}
