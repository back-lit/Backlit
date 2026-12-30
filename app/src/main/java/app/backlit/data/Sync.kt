package app.backlit.data

import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** [touched] are the entries that grew. */
class XboxRead(val games: List<XboxGame>, val updated: Int, val touched: Set<Long> = emptySet())

/** [playing] is the store number of the game the user is in at this moment, when Steam was asked. [sure] is false when it was asked and gave no answer. */
class SteamRead(val owned: List<SteamGame>, val updated: Int, val playing: Long? = null, val sure: Boolean = true)

/** Everything that brings play time in by itself. The screen and the daily job share it, so reads never overlap. */
class Sync(private val library: Library, private val settings: Settings, private val steam: Steam, private val phone: Phone, private val rawg: Rawg, private val xbox: Xbox, private val retro: Retro, private val store: SteamStore, private val deals: Deals) {
    private val turn = Mutex()
    private val asking = Mutex()

    /** Null when Steam is not connected. */
    suspend fun steam(): SteamRead? = try {
        readSteam().also { settings.setSteamTrouble(null) }
    } catch (e: SteamException) {
        settings.setSteamTrouble(e.problem)
        throw e
    }

    private suspend fun readSteam(): SteamRead? = turn.withLock {
        val saved = settings.values.first()
        if (!saved.steamConnected) return null
        val started = System.currentTimeMillis()
        val owned = steam.owned(saved.steamId, saved.steamKey)
        // Only worth a question when there is time to place, or an evening to ask about once it is over.
        var sure = true
        val playing = if (library.behind(owned) || saved.toAsk.isNotEmpty()) try { steam.playing(saved.steamId, saved.steamKey) } catch (e: SteamException) { sure = false; null } else null
        val touched = mutableSetOf<Long>()
        val updated = library.syncSteam(owned, saved.steamSyncedAt, playing, touched)
        settings.askLater(touched)
        settings.setSteamSyncedAt(started)
        SteamRead(owned, updated, playing, sure)
    }

    /** Returns how many games gained time. */
    suspend fun phone(): Int = turn.withLock { readPhone() }

    /** Counts what is due first, so time already in the new games' starting hours is not added again. */
    suspend fun addFromPhone(games: List<PhoneGame>, noted: (suspend (suspend () -> Unit) -> Unit)? = null) = turn.withLock {
        readPhone()
        if (noted == null) library.addFromPhone(games) else noted { library.addFromPhone(games) }
        settings.setPhoneReadTo(System.currentTimeMillis())
    }

    private suspend fun readPhone(): Int {
        val now = System.currentTimeMillis()
        val games = library.all().mapNotNull { it.game.phonePackage }.toSet()
        val readTo = settings.values.first().phoneReadTo
        val allowed = phone.allowed()
        if (allowed != settings.values.first().phoneOn) settings.setPhoneOn(allowed)
        if (!allowed) return 0
        if (games.isEmpty() || readTo == 0L) {
            settings.setPhoneReadTo(now)
            return 0
        }
        val events = withContext(Dispatchers.IO) { phone.events(startOfDay(readTo), now) }
        val updated = library.syncPhone(playTime(events, games, readTo, now))
        settings.setPhoneReadTo(now)
        return updated
    }

    /** Null when Xbox is not connected. Only games played since the last read cost a question. */
    suspend fun xbox(): XboxRead? = try {
        readXbox().also { settings.setXboxTrouble(null) }
    } catch (e: LinkException) {
        settings.setXboxTrouble(e.problem)
        throw e
    }

    private suspend fun readXbox(): XboxRead? = turn.withLock {
        val saved = settings.values.first()
        if (!saved.xboxConnected) return null
        val started = System.currentTimeMillis()
        val titles = xbox.titles(saved.xboxKey)
        // Xbox can report a game an hour or more after it was played.
        val due = library.wantingXbox(titles.games, saved.xboxSyncedAt - 86_400_000L)
        val minutes = if (due.isEmpty()) emptyMap() else xbox.minutes(saved.xboxKey, titles.player.ifEmpty { saved.xboxPlayer }, due)
        val touched = mutableSetOf<Long>()
        val updated = library.syncXbox(titles.games.map { it.copy(minutes = minutes[it.id]) }, saved.xboxSyncedAt, touched)
        settings.askLater(touched)
        settings.setXboxSyncedAt(started)
        XboxRead(titles.games, updated, touched)
    }

    /** Reads the hours of the games picked, then adds them. */
    suspend fun addFromXbox(games: List<XboxGame>, noted: (suspend (suspend () -> Unit) -> Unit)? = null) = turn.withLock {
        val saved = settings.values.first()
        val minutes = try { xbox.minutes(saved.xboxKey, saved.xboxPlayer, games.map { it.id }) } catch (e: LinkException) { emptyMap() }
        val read = games.map { it.copy(minutes = minutes[it.id]) }
        if (noted == null) library.addFromXbox(read) else noted { library.addFromXbox(read) }
        games.count { it.id !in minutes }
    }

    /** The games played lately on RetroAchievements, or null when it is not connected. */
    suspend fun retro(): List<RetroGame>? = try {
        readRetro().also { settings.setRetroTrouble(null) }
    } catch (e: LinkException) {
        settings.setRetroTrouble(e.problem)
        throw e
    }

    private suspend fun readRetro(): List<RetroGame>? = turn.withLock {
        val saved = settings.values.first()
        if (!saved.retroConnected) return null
        val games = retro.recent(saved.retroName, saved.retroKey)
        library.syncRetro(games)
        settings.setRetroSyncedAt(System.currentTimeMillis())
        games
    }

    /** Reads what the wishlist costs once a day, on Steam and, with a key for it, in the other shops too. */
    suspend fun prices(now: Long = System.currentTimeMillis(), pause: Long = 1_500) = asking.withLock {
        try {
            val country = Locale.getDefault().country.ifEmpty { "US" }
            val games = library.wantingPrices(now - 20 * 3_600_000L)
            val elsewhere = elsewhere(games, country)
            for (game in games) {
                val best = elsewhere[game.id]
                val id = game.storeId ?: game.priceId ?: if (game.matched) null else store.find(game.title)
                library.fillPrice(game.id, id, best ?: id?.let { store.price(it, country) })
                delay(pause)
            }
            settings.setPricesReadAt(now)
        } catch (e: IOException) {
            // Another day.
        }
    }

    /** The lowest price of each game over all shops. Empty without a key, and when it did not answer, so Steam's own price stands in. */
    private suspend fun elsewhere(games: List<Game>, country: String): Map<Long, StorePrice> {
        val key = settings.values.first().dealKey
        if (key.isBlank() || games.isEmpty()) return emptyMap()
        return try {
            val ids = games.mapNotNull { game -> deals.find(game.storeId ?: game.priceId, game.title, key)?.let { game.id to it } }.toMap()
            val best = if (ids.isEmpty()) emptyMap() else deals.best(ids.values.distinct(), country, key)
            ids.mapNotNull { (id, there) -> best[there]?.let { id to it } }.toMap()
        } catch (e: IOException) {
            emptyMap()
        }
    }

    /** Asks RAWG about imported games, one at a time. Stops at the first problem and carries on another day. */
    suspend fun details() = asking.withLock {
        val key = settings.values.first().rawgKey
        if (key.isBlank()) return@withLock
        try {
            for (game in library.wantingDetails()) {
                library.fillDetails(game.id, rawg.search(game.title, key, pageSize = 5))
                delay(250)
            }
        } catch (e: RawgException) {
            // Offline, over the limit or a refused key. Search reports the same problem when it is used.
        }
    }

    /** Reads the dates of wished-for games once a day, as they often move. */
    suspend fun releases(now: Long = System.currentTimeMillis()) = asking.withLock {
        val saved = settings.values.first()
        if (saved.rawgKey.isBlank() || now - saved.datesReadAt < 20 * 3_600_000L) return@withLock
        try {
            for (game in library.unreleased()) {
                library.moveRelease(game.id, rawg.released(game.rawgId ?: continue, saved.rawgKey))
                delay(250)
            }
            settings.setDatesReadAt(now)
        } catch (e: IOException) {
            // Another day.
        }
    }
}
