package app.backlit.data

import java.io.IOException
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** [touched] are the entries that grew. */
class XboxRead(val games: List<XboxGame>, val updated: Int, val touched: Set<Long> = emptySet())

/** [playing] is the store number of the game the user is in at this moment, when Steam was asked. [growing] are the entries that grew just now and may not be over, as Steam does not say who is in a game while they are invisible. */
class SteamRead(val owned: List<SteamGame>, val updated: Int, val playing: Long? = null, val growing: Set<Long> = emptySet())

/** Everything that brings play time in by itself. The screen and the daily job share it, so reads never overlap. */
class Sync(/** This phone, among the phones of one user. */ private val device: () -> String, private val library: Library, private val settings: Settings, private val steam: Steam, private val wikidata: Wikidata, private val phone: Phone, private val rawg: Rawg, private val xbox: Xbox, private val store: SteamStore) {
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
        val all = steam.everything(steam.owned(saved.steamId, saved.steamKey), saved.steamKey)
        // Only worth a question when there is time to place, or an evening to ask about once it is over.
        val now = if (library.behind(all) || saved.toAsk.isNotEmpty()) try { steam.playing(saved.steamId, saved.steamKey) } catch (e: SteamException) { null } else null
        val touched = mutableSetOf<Long>()
        val updated = library.syncSteam(all, saved.steamSyncedAt, now?.game, touched, saved.steamOther)
        settings.askLater(touched)
        settings.setSteamSyncedAt(started)
        SteamRead(all.filter { it.name.isNotEmpty() }, updated, now?.game, if (now?.seen == true) emptySet() else touched)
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
        val (readTo, zone) = settings.values.first().let { it.phoneReadTo to it.phoneZone }
        val allowed = phone.allowed()
        if (allowed != settings.values.first().phoneOn) settings.setPhoneOn(allowed)
        if (!allowed) return 0
        if (games.isEmpty() || readTo == 0L) {
            settings.setPhoneReadTo(now)
            return 0
        }
        val events = withContext(Dispatchers.IO) { phone.events(startOfDay(readTo), now) }
        val updated = library.syncPhone(playTime(events, games, readTo, now), device = device(), moved = zone.isNotEmpty() && zone != ZoneId.systemDefault().id)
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
        val updated = library.syncXbox(titles.games.map { it.copy(minutes = minutes[it.id]) }, saved.xboxSyncedAt, touched, saved.xboxOther)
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

    /** Reads what the wishlist costs on Steam once a day. */
    suspend fun prices(now: Long = System.currentTimeMillis(), pause: Long = 1_500) = asking.withLock {
        try {
            val country = Locale.getDefault().country.ifEmpty { "US" }
            val games = library.wantingPrices(now - 20 * 3_600_000L)
            for (game in games) {
                // One game the shop has no usable answer for must not keep the rest from theirs.
                try {
                    val id = game.storeId ?: game.priceId ?: if (game.matched) null else store.find(game.title)
                    library.fillPrice(game.id, id, id?.let { store.price(it, country) })
                } catch (e: LookupException) { if (!e.onlyThis) throw e }
                delay(pause)
            }
        } catch (e: IOException) {
            // Another day.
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

    /** Reads what was unlocked in the games played since, a few at a time. One that keeps it private has had its turn too. */
    suspend fun feats(now: Long = System.currentTimeMillis(), pause: Long = 300) = asking.withLock {
        val saved = settings.values.first()
        for (entry in wantingFeats(library.all(), saved, now).take(8)) {
            val game = entry.game
            val all = try {
                if (saved.achievementsOf(game) == "Steam") steam.achievements(game.steamAppId!!, saved.steamId, saved.steamKey) else xbox.achievements(saved.xboxKey, saved.xboxPlayer, game.xboxId!!)
            } catch (e: IOException) { if ((e as? LookupException)?.refused == true) null else return@withLock }
            library.setFeats(game.id, all)
            delay(pause)
        }
    }

    /** Reads the dates of wished-for games once a day, as they often move. */
    suspend fun releases(now: Long = System.currentTimeMillis()) = asking.withLock {
        val saved = settings.values.first()
        if (now - saved.datesReadAt < 20 * 3_600_000L) return@withLock
        try {
            val games = library.unreleased()
            val numbers = games.mapNotNull { game -> (game.storeId ?: game.priceId)?.let { game.id to it } }.toMap()
            // Steam tells about many at once. Only what it has no day for is asked about one by one.
            val told = if (numbers.isEmpty()) emptyMap() else steam.releases(numbers.values)
            val left = games.filter { game -> numbers[game.id]?.let(told::get)?.let { library.moveRelease(game.id, it) } == null }
            val (rated, others) = left.partition { it.rawgId != null && saved.rawgKey.isNotBlank() }
            for (game in rated) {
                try { library.moveRelease(game.id, rawg.released(game.rawgId!!, saved.rawgKey)) } catch (e: LookupException) { if (!e.onlyThis) throw e }
                delay(250)
            }
            // Wikidata wants few questions, so each of these has its turn once a week.
            for (game in others.filter { it.id % 7 == now / 86_400_000L % 7 }.take(10)) {
                wikidata.search(bare(game.title)).called(bare(game.title)) { it.title }.firstNotNullOfOrNull { it.releasedOn }?.let { library.moveRelease(game.id, it) }
                delay(2_000)
            }
            settings.setDatesReadAt(now)
        } catch (e: IOException) {
            // Another day.
        }
    }
}
