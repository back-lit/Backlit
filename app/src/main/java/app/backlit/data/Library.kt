package app.backlit.data

import app.backlit.tr
import androidx.datastore.preferences.core.edit
import androidx.room.withTransaction
import app.backlit.ui.exactly
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

internal const val STEAM_PLATFORM = "PC"
private const val PHONE_PLATFORM = "Android"
internal const val XBOX_PLATFORM = "Xbox"
/** An Xbox game whose hours could not be read yet. */
private const val UNREAD = -1
/** Asked, and Xbox keeps no hours for it. Below zero as well, so a total that comes one day is where counting starts. */
private const val NO_HOURS = -2
private const val DAY_MILLIS = 86_400_000L

/** Every rule about shelves, playthroughs and hours lives here. */
class Library(
    private val db: BacklitDatabase,
    private val today: () -> Long = { LocalDate.now().toEpochDay() },
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val dao = db.library()

    private val held = Entries(db)

    val entries: Flow<List<GameEntry>> = held.flow
    val challenges: Flow<List<Challenge>> = dao.observeChallenges()
    val volumes: Flow<List<Volume>> = dao.observeVolumes()
    val smartLists: Flow<List<SmartList>> = dao.observeSmartLists()
    val history = History(db, held, now)

    suspend fun entry(id: Long) = dao.entry(id)

    suspend fun add(game: Game, platform: String = "", startingMinutes: Int = 0): Long = db.withTransaction {
        val id = dao.insert(game.copy(id = 0, touchedAt = now(), ratedOn = if (game.tenths != null) game.ratedOn ?: today() else null))
        val state = when (game.shelf) {
            Shelf.PLAYING -> PlayState.IN_PROGRESS
            Shelf.FINISHED -> PlayState.FINISHED
            Shelf.DROPPED -> PlayState.DROPPED
            Shelf.BACKLOG, Shelf.WISHLIST -> null
        }
        if (state != null) {
            // A game finished before it was added has no known dates, and the diary should not invent any.
            val started = if (state == PlayState.IN_PROGRESS && startingMinutes == 0) today() else null
            dao.insert(Playthrough(gameId = id, platform = platform, state = state, startedOn = started, startingMinutes = startingMinutes))
        }
        id
    }

    suspend fun update(game: Game) = dao.update(game)

    /** A score that has stood for a month is kept when it changes. One given lately is only corrected. */
    suspend fun rate(gameId: Long, tenths: Int?) = db.withTransaction {
        val entry = dao.entry(gameId) ?: return@withTransaction
        val game = entry.game
        val to = tenths?.coerceIn(1, 100)
        if (to == game.tenths) return@withTransaction
        val day = today()
        val last = entry.opinions.maxByOrNull { it.id }?.takeIf { it.changedOn == day }
        if (last != null && last.tenths == to) {
            // Back to what it was this morning: nobody changed their mind.
            dao.delete(last)
            return@withTransaction dao.update(game.scored(to).copy(ratedOn = last.ratedOn))
        }
        if (last == null && game.tenths != null && (game.ratedOn == null || game.ratedOn <= day - SETTLED_DAYS)) dao.insert(Opinion(gameId = gameId, tenths = game.tenths, ratedOn = game.ratedOn, changedOn = day))
        dao.update(game.scored(to).copy(ratedOn = if (to == null) null else day))
    }

    /** The user looked again and still agrees with the score. */
    suspend fun stand(gameId: Long): suspend () -> Unit = db.withTransaction {
        val game = dao.entry(gameId)?.game?.takeIf { it.tenths != null } ?: return@withTransaction {}
        val id = dao.insert(Opinion(gameId = gameId, tenths = game.tenths!!, ratedOn = game.ratedOn, changedOn = today()))
        dao.update(game.copy(ratedOn = today()))
        suspend {
            db.withTransaction {
                dao.entry(gameId)?.opinions?.find { it.id == id }?.let { dao.delete(it) }
                edit(gameId) { if (it.tenths == game.tenths) it.copy(ratedOn = game.ratedOn) else it }
            }
        }
    }

    /** Not asked about as a quiet game for another month. */
    suspend fun stillPlaying(gameId: Long): suspend () -> Unit {
        val before = dao.entry(gameId)?.game?.quietUntil
        edit(gameId) { it.copy(quietUntil = quietUntil(today())) }
        return { edit(gameId) { it.copy(quietUntil = before) } }
    }

    suspend fun setProgress(gameId: Long, percent: Int?) = edit(gameId) { it.copy(progress = percent?.coerceIn(0, 100)) }

    /** What it is played on and how the user has it. A playthrough that says otherwise is corrected with it. */
    suspend fun setCopy(gameId: Long, platform: String, ownership: Ownership?, /** Other copies of the same game. */ more: List<GameCopy> = emptyList()) = db.withTransaction {
        val entry = dao.entry(gameId) ?: return@withTransaction
        val others = more.map { GameCopy(it.platform.trim(), it.ownership) }.filter { it.platform.isNotEmpty() || it.ownership != null }
        dao.update(entry.game.copy(ownedOn = platform.trim(), ownership = ownership, moreCopies = others.joinToString("\n") { it.line }))
        val latest = (entry.current ?: entry.playthroughs.maxByOrNull { it.playthrough.id })?.playthrough
        // Played on one of the other copies, it stays there.
        if (latest != null && latest.platform != platform.trim() && others.none { it.platform.equals(latest.platform, true) }) dao.update(latest.copy(platform = platform.trim()))
    }

    /** What was shared about a game that lost it here. It is no change of mind, so it leaves no trace among the scores. */
    suspend fun adopt(gameId: Long, tenths: Int?, words: String?) = edit(gameId) { g -> g.copy(tenths = g.tenths ?: tenths, review = g.review.ifBlank { words.orEmpty() }) }

    /** Adds games known from the user's own posts, and gives those that are here their score and review back. Nothing here is overwritten. */
    suspend fun bringBack(games: List<Returned>, opinions: Map<Long, Returned>) = db.withTransaction {
        val known = dao.games().mapTo(mutableSetOf()) { core(it.title) }
        fun day(at: Long) = if (at > 0) Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay() else null
        games.filter { known.add(core(it.title)) }.sortedBy { it.at }.forEach { one ->
            val id = dao.insert(Game(
                title = one.title, year = one.year, platforms = one.platform, igdbId = one.igdb, rawgId = one.rawg, developer = one.studio, shelf = one.shelf, tenths = one.tenths, review = one.review,
                ratedOn = one.tenths?.let { day(one.at) }, progress = if (one.shelf == Shelf.FINISHED) 100 else one.progress.takeIf { one.shelf == Shelf.PLAYING }, touchedAt = one.at, sorted = true,
            ))
            val state = when (one.shelf) { Shelf.PLAYING -> PlayState.IN_PROGRESS; Shelf.FINISHED -> PlayState.FINISHED; Shelf.DROPPED -> PlayState.DROPPED; else -> PlayState.IN_PROGRESS.takeIf { one.minutes > 0 } }
            // When it began and ended is not known, and the diary should not invent it.
            if (state != null) dao.insert(Playthrough(gameId = id, platform = one.platform, state = state, startingMinutes = one.minutes))
        }
        opinions.forEach { (id, one) ->
            val entry = dao.entry(id) ?: return@forEach
            if (entry.game.shelf == Shelf.BACKLOG && one.shelf == Shelf.FINISHED) endCurrent(id, PlayState.FINISHED, null)
            else if (entry.game.shelf == Shelf.BACKLOG && one.shelf == Shelf.DROPPED) endCurrent(id, PlayState.DROPPED, null)
            edit(id) { g -> g.copy(tenths = g.tenths ?: one.tenths, review = g.review.ifBlank { one.review }, ratedOn = if (g.tenths == null && one.tenths != null) day(one.at) else g.ratedOn) }
        }
    }

    suspend fun review(gameId: Long, text: String) = edit(gameId) { it.copy(review = text.trim()) }

    suspend fun startPlaythrough(gameId: Long, platform: String): Long = db.withTransaction {
        val entry = dao.entry(gameId) ?: return@withTransaction 0
        // A new playthrough starts from nothing.
        val progress = entry.game.progress.takeIf { entry.current != null || it != 100 }
        dao.update(entry.game.copy(shelf = Shelf.PLAYING, touchedAt = now(), progress = progress, upNext = null, dropReason = null, mode = replaying(entry)))
        entry.current?.playthrough?.id
            ?: dao.insert(Playthrough(gameId = gameId, platform = platform, startedOn = today()))
    }

    /** Logs against the playthrough in progress, starting one if there is none. */
    suspend fun logSession(gameId: Long, playedOn: Long, minutes: Int, note: String, photos: List<String> = emptyList(), source: String = "", feel: Feel? = null) = db.withTransaction {
        val entry = dao.entry(gameId) ?: return@withTransaction
        val playthroughId = entry.current?.playthrough?.id ?: dao.insert(
            Playthrough(gameId = gameId, platform = lastPlatform(entry), startedOn = playedOn),
        )
        dao.insert(Session(playthroughId = playthroughId, playedOn = playedOn, minutes = minutes, note = note.trim(), photos = photos.joinToString("\n"), source = source, feel = feel))
        dao.update(played(entry, now()))
    }

    /**
     * The user's words on a day whose time is counted by Steam, Xbox or the phone. When that time has not come in yet,
     * the note waits with none, and the next read adds it to the same entry.
     */
    suspend fun noteOn(gameId: Long, on: Long, note: String, photos: List<String>, source: String, feel: Feel? = null) = db.withTransaction {
        val here = dao.entry(gameId)?.current?.sessions?.filter { it.playedOn == on }.orEmpty()
        val session = noted(here, source)
        if (session != null) dao.update(session.copy(note = note.trim(), photos = photos.joinToString("\n"), feel = feel))
        else if (note.isNotBlank() || photos.isNotEmpty() || feel != null) logSession(gameId, on, 0, note, photos, source, feel)
    }

    /**
     * Pictures that came from another app, on the log of the game they are from. They join what was played that day. For a game that is not being
     * played they go to the last time it was, as a picture alone does not start a game again.
     */
    suspend fun keepPhotos(gameId: Long, on: Long, photos: List<String>, source: String, note: String = "") = db.withTransaction {
        val entry = dao.entry(gameId) ?: return@withTransaction
        val last = entry.playthroughs.maxByOrNull { it.playthrough.id }
        val open = entry.current ?: last
        val session = noted(open?.sessions?.filter { it.playedOn == on }.orEmpty(), source) ?: if (entry.current == null) open?.sessions?.maxWithOrNull(compareBy({ it.playedOn }, { it.id })) else null
        if (session != null) dao.update(session.copy(photos = (session.photoFiles + photos).distinct().joinToString("\n"), note = listOf(session.note, note.trim()).filter { it.isNotBlank() }.joinToString("\n")))
        else if (entry.current == null && last != null) dao.insert(Session(playthroughId = last.playthrough.id, playedOn = last.playthrough.endDay ?: on, minutes = 0, note = note.trim(), photos = photos.joinToString("\n")))
        else logSession(gameId, on, 0, note, photos, source)
    }

    /** An answer to "How was it?". Words join what the entry says already, and a feeling takes the place of the one before. */
    suspend fun answer(sessionId: Long, note: String, feel: Feel?) = db.withTransaction {
        val session = dao.session(sessionId) ?: return@withTransaction
        val words = listOf(session.note, note.trim()).filter { it.isNotBlank() }.joinToString("\n")
        dao.update(session.copy(note = words, feel = feel ?: session.feel))
    }

    suspend fun session(id: Long): Session? = dao.session(id)

    /**
     * Turns one entry into one for each day. The first part keeps the note, the pictures and the entry itself.
     * The total stays what it was, so the next read of Steam or Xbox has nothing to make up for.
     */
    suspend fun split(session: Session, parts: Map<Long, Int>): Unit = db.withTransaction {
        val real = parts.filterValues { it > 0 }.toSortedMap()
        val here = dao.session(session.id) ?: return@withTransaction
        if (real.isEmpty() || real.values.sum() != here.minutes) return@withTransaction
        val stays = if (here.playedOn in real) here.playedOn else real.lastKey()
        dao.update(here.copy(playedOn = stays, minutes = real.getValue(stays), since = null))
        real.filterKeys { it != stays }.forEach { (day, minutes) ->
            val there = dao.sessionsOf(here.playthroughId).find { it.id != here.id && it.playedOn == day && it.source == here.source && it.since == null }
            if (there != null && here.source.isNotEmpty()) dao.update(there.copy(minutes = there.minutes + minutes))
            else dao.insert(Session(playthroughId = here.playthroughId, playedOn = day, minutes = minutes, source = here.source))
        }
        val run = dao.playthrough(here.playthroughId)
        if (run?.startedOn != null && real.firstKey() < run.startedOn) dao.update(run.copy(startedOn = real.firstKey()))
    }

    /** Back to a game that was over is a replay. One that is under way keeps what the user calls it. */
    private fun replaying(entry: GameEntry): Mode? = when {
        entry.game.shelf == Shelf.PLAYING -> entry.game.mode.takeIf { it != Mode.PAUSED }
        entry.current == null && entry.playthroughs.any { it.playthrough.state == PlayState.FINISHED } -> Mode.REPLAYING
        else -> null
    }

    /** The game as it stands once it has been played. Playing a paused game takes the pause off. */
    private fun played(entry: GameEntry, at: Long) = entry.game.copy(shelf = Shelf.PLAYING, touchedAt = maxOf(entry.game.touchedAt, at), upNext = null, dropReason = null, mode = replaying(entry))

    /** What the user says about the day settles it. */
    suspend fun updateSession(session: Session) = db.withTransaction {
        val before = dao.session(session.id)
        dao.update(session.copy(note = session.note.trim(), since = session.since.takeIf { before?.playedOn == session.playedOn && before.minutes == session.minutes }))
    }

    /** Closes the playthrough in progress and shelves the game to match. */
    suspend fun endCurrent(gameId: Long, state: PlayState, endedOn: Long?, rough: Rough? = null) = db.withTransaction {
        val entry = dao.entry(gameId) ?: return@withTransaction
        val playthrough = entry.current?.playthrough
        if (playthrough != null) {
            dao.update(playthrough.copy(state = state, endedOn = endedOn, rough = rough))
            // Two games made one can be under way on two systems. It was over on the other one without an end there.
            entry.playthroughs.map { it.playthrough }.filter { it.state == PlayState.IN_PROGRESS && it.id != playthrough.id }.forEach { dao.update(it.copy(state = PlayState.DROPPED, endedOn = endedOn, rough = rough)) }
        } else {
            val before = entry.playthroughs.map { it.playthrough }.filter { it.state == state }
            val open = before.filter { it.endedOn == null }.maxByOrNull { it.id }
            // A day that is new is another time through, or the one that was missing.
            if (before.isEmpty() || endedOn != null && open == null && before.none { it.endedOn == endedOn }) dao.insert(Playthrough(gameId = gameId, state = state, endedOn = endedOn, rough = rough))
            else if (endedOn != null && open != null) dao.update(open.copy(endedOn = endedOn, rough = rough))
        }
        val over = entry.game.copy(mode = null, upNext = null)
        dao.update(if (state == PlayState.DROPPED) over.copy(shelf = Shelf.DROPPED) else over.copy(shelf = Shelf.FINISHED, progress = 100, dropReason = null))
    }

    suspend fun updatePlaythrough(playthrough: Playthrough) = db.withTransaction {
        val before = dao.playthrough(playthrough.id) ?: return@withTransaction
        dao.update(playthrough)
        if (before.state == playthrough.state) return@withTransaction
        val entry = dao.entry(playthrough.gameId) ?: return@withTransaction
        val shelf = when {
            entry.current != null -> Shelf.PLAYING
            playthrough.state == PlayState.DROPPED -> Shelf.DROPPED
            else -> Shelf.FINISHED
        }
        dao.update(entry.game.copy(shelf = shelf))
    }

    // Steam

    /** Adds games from Steam. Recently played ones go to Playing, the rest to Backlog, all with their hours. */
    suspend fun addFromSteam(games: List<SteamGame>) = db.withTransaction {
        val known = dao.games().mapNotNull { it.steamAppId }.toSet()
        games.filter { it.appId !in known }.forEach { steam ->
            val id = dao.insert(
                Game(
                    title = steam.name, platforms = STEAM_PLATFORM, coverUrl = steam.coverUrl,
                    shelf = if (steam.recentMinutes > 0) Shelf.PLAYING else Shelf.BACKLOG,
                    touchedAt = steam.lastPlayed * 1000, steamAppId = steam.appId, steamMinutes = steam.total, steamOffline = steam.offline, steamAhead = 0, ownership = Ownership.DIGITAL,
                ),
            )
            if (steam.total > 0) dao.insert(Playthrough(gameId = id, platform = STEAM_PLATFORM, startingMinutes = steam.total))
        }
    }

    /**
     * Brings hours up to date and returns how many games gained time.
     *
     * A session is added only for time Steam gained since the last read, and never more than Steam's total
     * minus what is already here. So time logged by hand is not counted twice, and a session the user
     * deletes does not come back. Hours that were here before Steam came along are left out of that.
     *
     * What Steam counts apart, for offline play and for games the user does not own, can be years old when it is first
     * seen. It is no session then, and [gap] offers it. From there on it counts like the rest.
     */
    suspend fun syncSteam(owned: List<SteamGame>, readAt: Long = 0, playing: Long? = null, touched: MutableCollection<Long> = mutableSetOf(), /** The first read of another account. Its totals are where counting starts. */ other: Boolean = false): Int = db.withTransaction {
        val byId = owned.associateBy { it.appId }
        val entries = dao.all()
        val linked = entries.mapNotNull { it.game.steamAppId }.toMutableSet()
        val byTitle = owned.filter { it.appId !in linked && it.name.isNotBlank() }.associateBy { plain(it.name) }
        var added = 0
        for (entry in entries) {
            val here = entry.playthroughs.filter { Device.of(it.playthrough.platform).let { d -> d == null || d == Device.PC } }
            val counted = here.sumOf { it.minutes }
            val appId = entry.game.steamAppId
            // Steam's number came with the game from a web page, and nobody has read its hours. That is where counting starts, and no evening.
            if (appId != null && entry.game.uncounted) {
                val steam = byId[appId]
                // Not theirs on Steam, so nobody counts it and they log it themselves.
                if (steam == null) { if (owned.isNotEmpty()) dao.update(entry.game.copy(steamAppId = null, priceId = entry.game.priceId ?: appId)); continue }
                dao.update(entry.game.copy(shelf = if (entry.game.shelf == Shelf.WISHLIST) Shelf.BACKLOG else entry.game.shelf, steamMinutes = steam.total, steamOffline = steam.offline, steamAhead = maxOf(0, counted - steam.total), ownership = entry.game.ownership ?: Ownership.DIGITAL.takeIf { steam.name.isNotBlank() }))
                if (counted == 0 && steam.total > 0) here.maxByOrNull { it.playthrough.id }?.playthrough?.let { dao.update(it.copy(startingMinutes = steam.total)) } ?: dao.insert(Playthrough(gameId = entry.game.id, platform = STEAM_PLATFORM, startingMinutes = steam.total))
                continue
            }
            if (appId == null) {
                // A game added by hand joins its Steam copy, unless it was only played somewhere else.
                if (entry.game.steamOff || !entry.playedOn(Device.PC) && entry.game.shelf != Shelf.WISHLIST) continue
                val steam = byTitle[plain(entry.game.title)]
                    // One that Steam does not call owned has no title, and joins only while it is being played there.
                    ?: entry.game.storeId?.let(byId::get)?.takeIf { it.name.isBlank() && it.recentMinutes > 0 && entry.game.shelf != Shelf.WISHLIST }
                if (steam == null || !linked.add(steam.appId)) continue
                // Once it is owned it is no longer a wish.
                val shelf = if (entry.game.shelf == Shelf.WISHLIST) Shelf.BACKLOG else entry.game.shelf
                dao.update(entry.game.copy(shelf = shelf, steamAppId = steam.appId, steamMinutes = steam.total, steamOffline = steam.offline, steamAhead = maxOf(0, counted - steam.total), ownership = entry.game.ownership ?: Ownership.DIGITAL.takeIf { steam.name.isNotBlank() }, coverUrl = entry.game.coverUrl ?: steam.coverUrl.takeIf { !entry.game.coverSettled }))
                val latest = here.maxByOrNull { it.playthrough.id }?.playthrough
                // The hours so far are where counting starts, so they have to be here.
                if (counted == 0 && steam.total > 0) if (latest != null) dao.update(latest.copy(startingMinutes = steam.total)) else dao.insert(Playthrough(gameId = entry.game.id, platform = STEAM_PLATFORM, startingMinutes = steam.total))
                continue
            }
            val steam = byId[appId] ?: continue
            val apart = entry.game.steamOffline
            val offline = steam.offline ?: apart ?: 0
            val total = steam.minutes + offline
            if (other) { dao.update(entry.game.copy(steamMinutes = total, steamOffline = steam.offline, steamAhead = maxOf(0, counted - total), steamOwed = 0, steamLow = null)); continue }
            // Totals do not go down by themselves. Once can be a mistake, and believing it would bring old hours back as new ones.
            if (total < entry.game.steamMinutes && entry.game.steamLow.let { it == null || total < it }) { dao.update(entry.game.copy(steamLow = total)); continue }
            val ahead = entry.game.steamAhead ?: maxOf(0, counted - total)
            val grewBy = steam.minutes - (entry.game.steamMinutes - (apart ?: 0)); val offlineBy = offline - (apart ?: 0)
            // Offline hours that are in the log already, and that Steam has now added to its total: they come without any play since the last look.
            val owed = entry.game.steamOwed
            val joined = if (owed > 0 && offlineBy <= 0 && grewBy >= owed && (grewBy == owed || grewBy * 60_000L > steam.lastPlayed * 1000 - readAt + 2 * STEAM_LAG)) owed else 0
            var game = entry.game.copy(steamMinutes = total, steamOffline = steam.offline ?: apart, steamAhead = ahead - joined, steamOwed = owed - joined, steamLow = null)
            val gained = if (apart == null && steam.offline != null) {
                if (steam.name.isBlank()) 0 else minOf(steam.minutes - entry.game.steamMinutes, steam.minutes + ahead - counted)
            } else {
                // Steam does not say whether offline time also joins the total later. What grew in both is counted once, and [gap] shows the rest.
                minOf(grewBy + offlineBy, maxOf(grewBy, offlineBy), total + ahead - counted) - joined
            }
            val wasOffline = apart != null && offlineBy > 0
            if (wasOffline && gained > 0) game = game.copy(steamOwed = game.steamOwed + minOf(gained, offlineBy - maxOf(0, grewBy)).coerceAtLeast(0))
            if (gained <= 0) {
                if (game != entry.game) dao.update(game)
                continue
            }
            // Steam says when a game was last played, and that is now while it runs.
            val last = if (playing == appId) now() else steam.lastPlayed * 1000
            // Nobody was there to say when offline time began, so it never runs on from the last time that is known.
            val parts = playDays(gained, last, readAt, now(), before(here), STEAM_LAG, startsToo = !wasOffline)
            told(entry.game, FROM_STEAM, "Steam", parts) { record(game, here, STEAM_PLATFORM, parts, FROM_STEAM, last, touched) }
            added++
        }
        added
    }

    /** Adds what a service counted and the log lacks. Nobody knows on which days it was played, so it goes with the time from before the log. */
    suspend fun catchUp(gameId: Long, gap: Gap) = db.withTransaction {
        val latest = dao.entry(gameId)?.counted(gap.platform)?.maxByOrNull { it.playthrough.id }?.playthrough
        if (latest == null) dao.insert(Playthrough(gameId = gameId, platform = gap.platform, startingMinutes = gap.minutes)) else dao.update(latest.copy(startingMinutes = latest.startingMinutes + gap.minutes))
        Unit
    }

    /** True when some game has more time on Steam than the last read saw. */
    suspend fun behind(owned: List<SteamGame>): Boolean {
        val all = owned.associateBy { it.appId }
        return dao.games().any { g -> g.steamAppId?.let(all::get)?.let { it.minutes + (it.offline ?: g.steamOffline ?: 0) > g.steamMinutes } == true }
    }

    /** As far back as unplaced time can go: the day of the last entry, or the start of the playthrough. */
    private fun before(here: List<PlaythroughWithSessions>): Long? =
        here.flatMap { it.sessions }.filter { it.minutes > 0 }.maxOfOrNull { it.playedOn } ?: here.mapNotNull { it.playthrough.startedOn }.maxOrNull()

    /** Writes a read down among the changes. All that one service adds to a game in a day is one change. */
    private suspend fun told(game: Game, source: String, name: String, parts: List<PlayPart>, block: suspend () -> Unit) {
        history.doing(game.title, game.id, "$source ${parts.last().day}", 86_400_000L, say = { tr("{1} added {2}", name, exactly(it)) }, block = block)
    }

    // Phone

    /** Adds games played on this phone, or joins them to a game already here by the same title. */
    suspend fun addFromPhone(games: List<PhoneGame>) = db.withTransaction {
        val entries = dao.all()
        val known = entries.mapNotNull { it.game.phonePackage }.toSet()
        games.filter { it.packageName !in known }.forEach { phone ->
            val same = entries.find { plain(it.game.title) == plain(phone.title) && it.game.phonePackage == null && it.playedOn(Device.MOBILE) }
            if (same != null) {
                val latest = same.playthroughs.filter { Device.of(it.playthrough.platform).let { d -> d == null || d == Device.MOBILE } }
                    .maxByOrNull { it.playthrough.id }
                dao.update(same.game.copy(phonePackage = phone.packageName, iconFile = same.game.iconFile ?: phone.iconFile))
                if (latest == null) { if (phone.minutes > 0) dao.insert(Playthrough(gameId = same.game.id, platform = PHONE_PLATFORM, startingMinutes = phone.minutes)) }
                else if (latest.minutes == 0) dao.update(latest.playthrough.copy(startingMinutes = phone.minutes))
                return@forEach
            }
            val recent = phone.lastPlayed > now() - 14 * DAY_MILLIS
            val id = dao.insert(
                Game(
                    title = phone.title, platforms = PHONE_PLATFORM, iconFile = phone.iconFile, phonePackage = phone.packageName, ownership = Ownership.DIGITAL,
                    shelf = if (recent) Shelf.PLAYING else Shelf.BACKLOG, touchedAt = phone.lastPlayed,
                ),
            )
            if (phone.minutes > 0 || recent) dao.insert(Playthrough(gameId = id, platform = PHONE_PLATFORM, startingMinutes = phone.minutes))
        }
    }

    /** Adds newly played time, one session per game and day. The same no double counting rule as Steam. */
    suspend fun syncPhone(uses: List<PhoneUse>, touched: MutableCollection<Long> = mutableSetOf(), /** This phone, as [Session.device] knows it. */ device: String = "", /** The clock went to another time zone, so the days do not match what is in the log. */ moved: Boolean = false): Int = db.withTransaction {
        val games = mutableSetOf<Long>()
        for (use in uses.sortedBy { it.day }) {
            val entry = dao.games().find { it.phonePackage == use.packageName }?.let { dao.entry(it.id) } ?: continue
            val here = entry.playthroughs.filter { Device.of(it.playthrough.platform).let { d -> d == null || d == Device.MOBILE } }
            // What another phone of the same user counted that day is no part of what this one did.
            val counted = here.sumOf { p -> p.sessions.filter { it.playedOn == use.day && (it.source != FROM_PHONE || it.device.isEmpty() || it.device == device) }.sumOf { it.minutes } }
            val gained = if (moved) use.newMinutes else minOf(use.newMinutes, use.totalMinutes - counted)
            if (gained <= 0) continue
            val parts = listOf(PlayPart(use.day, gained))
            told(entry.game, FROM_PHONE, "This phone", parts) { record(entry.game, here, PHONE_PLATFORM, parts, FROM_PHONE, use.lastAt, touched, device) }
            games += entry.game.id
        }
        games.size
    }

    /**
     * Files automatic play time and saves the game with it. A second read on the same day extends that day's entry,
     * unless only one of the two is sure of its day. Another look at a finished game adds hours without reopening it.
     */
    private suspend fun record(
        game: Game, here: List<PlaythroughWithSessions>, platform: String, parts: List<PlayPart>, source: String, at: Long, touched: MutableCollection<Long>, device: String = "",
    ) {
        val done = game.shelf == Shelf.FINISHED || game.shelf == Shelf.DROPPED
        val into = here.filter { done || it.playthrough.state == PlayState.IN_PROGRESS }.maxByOrNull { it.playthrough.id }
        val id = into?.playthrough?.id ?: dao.insert(Playthrough(gameId = game.id, platform = platform, startedOn = parts.first().let { it.since ?: it.day }))
        parts.forEach { part ->
            val there = into?.sessions?.find { it.playedOn == part.day && it.source == source && (it.device.isEmpty() || it.device == device) && (it.since == part.since || it.minutes == 0) }
            if (there != null) dao.update(there.copy(minutes = there.minutes + part.minutes, since = part.since, device = device))
            touched += there?.id ?: dao.insert(Session(playthroughId = id, playedOn = part.day, minutes = part.minutes, source = source, since = part.since, device = device))
        }
        dao.update(if (into != null && done) game else game.copy(shelf = Shelf.PLAYING, touchedAt = maxOf(game.touchedAt, at), upNext = null, dropReason = null, mode = game.status.takeIf { it != Mode.PAUSED }))
    }

    // Xbox

    /** Adds games from Xbox, or joins them to a game already here by the same title. */
    suspend fun addFromXbox(games: List<XboxGame>) = db.withTransaction {
        val entries = dao.all()
        val known = entries.mapNotNull { it.game.xboxId }.toSet()
        games.filter { it.id !in known }.forEach { xbox ->
            val same = entries.find { plain(it.game.title) == plain(xbox.name) && it.game.xboxId == null && it.on(Platform.XBOX) }
            if (same != null) {
                val here = same.playthroughs.filter { it.playthrough.platform.isBlank() || Platform.of(it.playthrough.platform) == Platform.XBOX }
                val counted = here.sumOf { it.minutes }; val latest = here.maxByOrNull { it.playthrough.id }?.playthrough; val total = xbox.minutes ?: 0
                dao.update(same.game.copy(xboxId = xbox.id, xboxMinutes = xbox.minutes ?: UNREAD, xboxAhead = xbox.minutes?.let { maxOf(0, counted - it) }))
                if (counted == 0 && total > 0) if (latest != null) dao.update(latest.copy(startingMinutes = total)) else dao.insert(Playthrough(gameId = same.game.id, platform = XBOX_PLATFORM, startingMinutes = total))
                return@forEach
            }
            val recent = xbox.lastPlayed > now() - 14 * DAY_MILLIS
            val id = dao.insert(
                Game(
                    title = xbox.name, platforms = XBOX_PLATFORM, coverUrl = xbox.picture, xboxId = xbox.id, xboxMinutes = xbox.minutes ?: UNREAD, xboxAhead = xbox.minutes?.let { 0 }, ownedOn = XBOX_PLATFORM, ownership = Ownership.DIGITAL,
                    shelf = if (recent) Shelf.PLAYING else Shelf.BACKLOG, touchedAt = xbox.lastPlayed,
                ),
            )
            if ((xbox.minutes ?: 0) > 0 || recent) dao.insert(Playthrough(gameId = id, platform = XBOX_PLATFORM, startingMinutes = xbox.minutes ?: 0))
        }
    }

    /** Hours Xbox gained since the last read become a session, by the same rule as Steam's. Returns how many games gained. */
    suspend fun syncXbox(games: List<XboxGame>, readAt: Long = 0, touched: MutableCollection<Long> = mutableSetOf(), other: Boolean = false): Int = db.withTransaction {
        val byId = games.associateBy { it.id }
        var added = 0
        for (entry in dao.all()) {
            val xbox = byId[entry.game.xboxId ?: continue] ?: continue
            // Some games never report time. One that said so is asked again only once it is played.
            if (xbox.minutes == 0 && entry.game.xboxMinutes == UNREAD) { dao.update(entry.game.copy(xboxMinutes = NO_HOURS, xboxPlayed = xbox.lastPlayed)); continue }
            val total = xbox.minutes?.takeIf { it > 0 } ?: continue
            val here = entry.playthroughs.filter { it.playthrough.platform.isBlank() || Platform.of(it.playthrough.platform) == Platform.XBOX }
            val counted = here.sumOf { it.minutes }
            if (other && entry.game.xboxMinutes >= 0) { dao.update(entry.game.copy(xboxMinutes = total, xboxAhead = maxOf(0, counted - total), xboxLow = null, xboxPlayed = xbox.lastPlayed)); continue }
            if (total < entry.game.xboxMinutes && entry.game.xboxLow.let { it == null || total < it }) { dao.update(entry.game.copy(xboxLow = total)); continue }
            val ahead = entry.game.xboxAhead ?: maxOf(0, counted - total)
            val game = entry.game.copy(xboxMinutes = total, xboxAhead = ahead, xboxLow = null, xboxPlayed = xbox.lastPlayed)
            if (entry.game.xboxMinutes < 0) {
                // The first total holds years of play, so it is where counting starts and not something played today.
                val latest = here.maxByOrNull { it.playthrough.id }?.playthrough
                if (counted == 0) if (latest != null) dao.update(latest.copy(startingMinutes = total)) else dao.insert(Playthrough(gameId = game.id, platform = XBOX_PLATFORM, startingMinutes = total))
                dao.update(game)
                continue
            }
            val gained = minOf(total - entry.game.xboxMinutes, total + ahead - counted)
            if (gained <= 0) {
                if (game != entry.game) dao.update(game)
                continue
            }
            val parts = playDays(gained, xbox.lastPlayed, readAt, now(), before(here), XBOX_LAG, startsToo = false)
            told(entry.game, FROM_XBOX, "Xbox", parts) { record(game, here, XBOX_PLATFORM, parts, FROM_XBOX, xbox.lastPlayed, touched) }
            added++
        }
        added
    }

    /** Games linked to Xbox whose hours may have changed since [since]: those played later, those never read, and those played at another time than the last answer knew of, as play without a connection is reported days late. */
    suspend fun wantingXbox(games: List<XboxGame>, since: Long): List<String> {
        val linked = dao.games().filter { it.xboxId != null }.associateBy { it.xboxId }
        return games.filter { g -> linked[g.id]?.let { it.xboxMinutes == UNREAD || g.lastPlayed >= since || it.xboxPlayed != 0L && it.xboxPlayed != g.lastPlayed } == true }.map { it.id }
    }

    // Spreadsheets

    /** Adds rows from a spreadsheet. A title that is here already is left alone. Returns how many were added. */
    suspend fun addRows(rows: List<Row>): Int = db.withTransaction {
        val known = dao.games().groupByTo(HashMap(), { plain(it.title) }, { it.year })
        // Two games can share a title, years apart. Trackers do not always agree on the year, so one year off is the same game.
        fun same(a: Int?, b: Int?) = a == null || b == null || kotlin.math.abs(a - b) <= 1
        // Trackers give a game that was played twice, or on two systems, a row for each.
        val fresh = mutableListOf<MutableList<Row>>(); val here = HashMap<String, MutableList<MutableList<Row>>>()
        rows.distinct().forEach { row ->
            val title = plain(row.game.title); val year = row.game.year
            if (known[title].orEmpty().any { same(it, year) }) return@forEach
            val all = here.getOrPut(title) { mutableListOf() }
            all.find { some -> some.all { same(it.game.year, year) } }?.add(row) ?: mutableListOf(row).let { all += it; fresh += it }
        }
        fresh.forEach { some ->
            val id = dao.insert(some.map { it.game }.reduce { one, other -> combined(one, other, 0) }.copy(id = 0, touchedAt = 0, sorted = true))
            some.forEach { row ->
                val state = when (row.game.shelf) {
                    Shelf.PLAYING -> PlayState.IN_PROGRESS
                    Shelf.FINISHED -> PlayState.FINISHED
                    Shelf.DROPPED -> PlayState.DROPPED
                    Shelf.BACKLOG, Shelf.WISHLIST -> PlayState.IN_PROGRESS.takeIf { row.minutes > 0 }
                }
                if (state != null) dao.insert(Playthrough(
                    gameId = id, platform = row.game.ownedOn, state = state, startedOn = row.startedOn, endedOn = row.endedOn.takeIf { state != PlayState.IN_PROGRESS }, startingMinutes = row.minutes,
                    rough = row.rough.takeIf { state != PlayState.IN_PROGRESS && row.endedOn != null },
                ))
            }
        }
        fresh.size
    }

    // Sorting, lists and details

    /** Files an imported game that sat in the backlog. [shelf] Backlog means the user wants it there. */
    suspend fun sort(gameId: Long, shelf: Shelf, endedOn: Long?, tenths: Int?, rough: Rough? = null): suspend () -> Unit = db.withTransaction {
        val before = dao.entry(gameId) ?: return@withTransaction {}
        when (shelf) {
            Shelf.FINISHED -> endCurrent(gameId, PlayState.FINISHED, endedOn, rough)
            Shelf.DROPPED -> endCurrent(gameId, PlayState.DROPPED, endedOn, rough)
            Shelf.PLAYING -> startPlaythrough(gameId, lastPlatform(before))
            Shelf.BACKLOG -> Unit
            Shelf.WISHLIST -> moveTo(gameId, shelf)
        }
        rate(gameId, tenths)
        edit(gameId) { it.copy(sorted = true) }
        suspend {
            db.withTransaction {
                if (dao.entry(gameId) != null) {
                    dao.delete(before.game)
                    insertAll(before)
                }
            }
        }
    }

    suspend fun setLists(gameId: Long, names: List<String>) = edit(gameId) { it.listed(names) }

    private fun Game.listed(names: List<String>) =
        copy(lists = names.map { it.replace("|", " ").trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.sortedBy { it.lowercase() }.joinToString("|"))

    // Several games at once. Each of these gives back one undo for all of them.

    /** Puts games on a shelf. The ones already there stay as they are, and nobody's finish date is made up. */
    suspend fun moveAll(ids: Set<Long>, shelf: Shelf): suspend () -> Unit = db.withTransaction {
        val before = dao.entries(ids).filter { it.game.shelf != shelf }
        before.forEach { entry ->
            val id = entry.game.id
            when (shelf) {
                Shelf.PLAYING -> startPlaythrough(id, lastPlatform(entry))
                Shelf.FINISHED -> endCurrent(id, PlayState.FINISHED, null)
                Shelf.DROPPED -> endCurrent(id, PlayState.DROPPED, null)
                Shelf.BACKLOG, Shelf.WISHLIST -> moveTo(id, shelf)
            }
        }
        suspend {
            db.withTransaction { before.forEach { if (dao.entry(it.game.id) != null) { dao.delete(it.game); insertAll(it) } } }
        }
    }

    /** [on] are lists that all of these games join, and [off] lists that they leave. */
    /** Sets the platform, the kind of copy or both on many games. What is null stays as it is. */
    suspend fun setCopyAll(ids: Set<Long>, platform: String?, ownership: Ownership?): suspend () -> Unit = db.withTransaction {
        val before = dao.entries(ids)
        before.forEach { setCopy(it.game.id, platform ?: it.platform, ownership ?: it.game.ownership) }
        suspend {
            db.withTransaction {
                before.forEach { entry ->
                    edit(entry.game.id) { it.copy(ownedOn = entry.game.ownedOn, ownership = entry.game.ownership) }
                    entry.playthroughs.forEach { p -> dao.playthrough(p.playthrough.id)?.let { dao.update(it.copy(platform = p.playthrough.platform)) } }
                }
            }
        }
    }

    suspend fun setListsAll(ids: Set<Long>, on: Set<String>, off: Set<String>): suspend () -> Unit = db.withTransaction {
        val before = dao.games().filter { it.id in ids }
        before.forEach { dao.update(it.listed(it.listNames - off + on)) }
        suspend { db.withTransaction { before.forEach { game -> edit(game.id) { it.copy(lists = game.lists) } } } }
    }

    suspend fun deleteAll(ids: Set<Long>): suspend () -> Unit = db.withTransaction { delete(dao.entries(ids)) }

    private suspend fun delete(entries: List<GameEntry>): suspend () -> Unit {
        entries.forEach { dao.delete(it.game) }
        return { db.withTransaction { entries.forEach { if (dao.entry(it.game.id) == null) insertAll(it) } } }
    }

    /** Imported games whose year, genre or usual length RAWG may know. */
    suspend fun wantingDetails(): List<Game> = dao.games().filter {
        !it.detailsTried && (it.steamAppId != null || it.phonePackage != null || it.rawgId != null || it.xboxId != null)
    }

    /** Fills gaps only. Nothing the user or an import already set is replaced. */
    suspend fun fillDetails(gameId: Long, found: List<RawgGame>) = edit(gameId) { game ->
        val match = found.find { it.id == game.rawgId } ?: found.find { game.rawgId == null && plain(it.name) == plain(game.title) }
        val from = match?.toGame() ?: return@edit game.copy(detailsTried = true)
        game.copy(
            traits = if (game.aboutAskedAt == NEVER_AGAIN) game.traits else joined(game, from.traitNames), year = game.year ?: from.year, genres = game.genres.ifEmpty { from.genres }, typicalHours = game.typicalHours ?: from.typicalHours,
            rawgId = from.rawgId, rawgSlug = from.rawgSlug, detailsTried = true,
            releasedOn = game.releasedOn ?: from.releasedOn.takeIf { !game.releaseSet }, others = from.others ?: game.others, othersVotes = from.othersVotes ?: game.othersVotes, othersAskedAt = now(),
            // RAWG's picture is wide and has no title on it. It is a cover only when there is nothing else.
            coverUrl = game.coverUrl ?: from.coverUrl.takeIf { game.coverFile == null && game.iconFile == null && !game.coverSettled },
            wideUrl = game.wideUrl ?: from.coverUrl,
        )
    }

    // Descriptions, screenshots and covers

    /** Fills gaps only, apart from the description and screenshots, which are never the user's own. */
    suspend fun fillAbout(gameId: Long, about: About?) = edit(gameId) { it.told(about, now()) }

    /** What IGDB knows. Only gaps are filled, apart from its own times and score. */
    suspend fun fillTimes(gameId: Long, found: IgdbGame?) = edit(gameId) { it.timed(found, now()) }

    /**
     * The user says which game this is. Everything looked up goes and is read again by the numbers of [match].
     * What the user wrote stays: the title, score, notes, hours, lists, and a cover from their own photos.
     */
    suspend fun rematch(gameId: Long, match: Match): suspend () -> Unit = db.withTransaction {
        val before = dao.entry(gameId)?.game ?: return@withTransaction {}
        dao.update(before.rematched(match))
        suspend {
            edit(gameId) { now ->
                // Back to what was known, with what the user did since.
                before.copy(
                    shelf = now.shelf, tenths = now.tenths, ratedOn = now.ratedOn, place = now.place, review = now.review, touchedAt = now.touchedAt, lists = now.lists, progress = now.progress,
                    mode = now.mode, upNext = now.upNext, sorted = now.sorted, steamAppId = now.steamAppId, steamMinutes = now.steamMinutes, steamAhead = now.steamAhead, steamOffline = now.steamOffline, steamOwed = now.steamOwed, steamLow = now.steamLow, steamOff = now.steamOff, xboxMinutes = now.xboxMinutes, xboxAhead = now.xboxAhead, xboxLow = now.xboxLow, xboxPlayed = now.xboxPlayed,
                    links = now.links, apart = now.apart, moods = now.moods, pace = now.pace,
                )
            }
        }
    }

    /** Steam adds no more hours to this game, and does not find it again by its title. */
    suspend fun unlinkSteam(gameId: Long): suspend () -> Unit = db.withTransaction {
        val before = dao.entry(gameId)?.game ?: return@withTransaction {}
        dao.update(before.copy(steamAppId = null, steamMinutes = 0, steamAhead = null, steamOffline = null, steamOwed = 0, steamLow = null, steamOff = true))
        suspend { edit(gameId) { it.copy(steamAppId = before.steamAppId, steamMinutes = before.steamMinutes, steamAhead = before.steamAhead, steamOffline = before.steamOffline, steamOwed = before.steamOwed, steamOff = before.steamOff) } }
    }

    // Two that are one

    /** Makes one game of two. Hours, notes, scores and lists of both end up on [keepId], and the other is gone. */
    suspend fun merge(keepId: Long, otherId: Long): suspend () -> Unit = db.withTransaction {
        val keep = dao.entry(keepId)
        val other = dao.entry(otherId)
        if (keep == null || other == null || keepId == otherId) return@withTransaction {}
        val under = dao.games().filter { it.parentId == otherId && it.id != keepId }
        val merged = combined(keep.game, other.game, now())
        dao.update(merged)
        val running = keep.current
        other.playthroughs.sortedBy { it.playthrough.id }.forEach { p ->
            val platform = p.playthrough.platform.ifBlank { other.game.ownedOn }
            // One run on one system stays one run.
            if (running != null && p.playthrough.id == other.current?.playthrough?.id && Platform.of(platform).let { it == null || it == Platform.of(running.playthrough.platform) }) {
                val into = running.playthrough
                dao.update(into.copy(
                    startingMinutes = into.startingMinutes + p.playthrough.startingMinutes, platform = into.platform.ifBlank { platform },
                    startedOn = listOfNotNull(into.startedOn, p.playthrough.startedOn).minOrNull(),
                ))
                p.sessions.forEach { dao.update(it.copy(playthroughId = into.id)) }
            } else dao.update(p.playthrough.copy(gameId = keepId, platform = platform))
        }
        val here = keep.steps.map { it.kind to it.text.lowercase() }.toSet()
        other.steps.filter { (it.kind to it.text.lowercase()) !in here }.forEach { dao.update(it.copy(gameId = keepId)) }
        dao.insertAwards(other.awards.map { it.copy(gameId = keepId) })
        dao.insertOpinions(other.opinions.map { it.copy(id = 0, gameId = keepId) })
        // The score that gives way is kept as an earlier one.
        if (keep.game.tenths != null && other.game.tenths != null && other.game.tenths != keep.game.tenths)
            dao.insert(Opinion(gameId = keepId, tenths = other.game.tenths, ratedOn = other.game.ratedOn, changedOn = today()))
        under.forEach { dao.update(it.copy(parentId = merged.parentId ?: keepId)) }
        dao.delete(other.game)
        suspend {
            db.withTransaction {
                dao.entry(keepId)?.let { dao.delete(it.game) }
                insertAll(keep)
                insertAll(other)
                under.forEach { game -> edit(game.id) { it.copy(parentId = otherId) } }
            }
        }
    }

    /** Remembers that two games with much the same title are two games. */
    suspend fun keepApart(oneId: Long, otherId: Long): suspend () -> Unit {
        suspend fun set(on: Boolean) = db.withTransaction {
            for ((id, from) in listOf(oneId to otherId, otherId to oneId)) edit(id) { it.copy(apart = (if (on) it.apartIds + from else it.apartIds - from).joinToString("|")) }
        }
        set(true)
        return { set(false) }
    }

    // Links and lists

    suspend fun setLinks(gameId: Long, links: List<Link>) = edit(gameId) { it.copy(links = links.distinctBy { l -> l.url }.joinToString("\n") { l -> "${l.url} ${l.name.replace('\n', ' ').trim()}".trim() }) }

    /** A list with the name and rules it has now. Under a new name, the games put on it by hand go along. */
    suspend fun save(list: SmartList, was: String = list.name) = db.withTransaction {
        val name = list.name.replace('|', ' ').trim()
        if (name != was) dao.games().filter { it.on(was) }.forEach { dao.update(it.listed(it.listNames.filterNot { l -> l.equals(was, ignoreCase = true) } + name)) }
        dao.save(list.copy(name = name))
        Unit
    }

    suspend fun deleteList(name: String): suspend () -> Unit = db.withTransaction {
        val rows = dao.smartLists().filter { it.name.equals(name, ignoreCase = true) }
        val games = dao.games().filter { it.on(name) }
        rows.forEach { dao.delete(it) }
        games.forEach { dao.update(it.listed(it.listNames.filterNot { l -> l.equals(name, ignoreCase = true) })) }
        suspend { db.withTransaction { games.forEach { game -> edit(game.id) { it.copy(lists = game.lists) } }; dao.insertSmartLists(rows) } }
    }

    private fun Game.on(list: String) = listNames.any { it.equals(list, ignoreCase = true) }

    suspend fun allSmartLists() = dao.smartLists()

    /** What RAWG's players say now. */
    suspend fun fillOthers(gameId: Long, tenths: Int?, votes: Int) = edit(gameId) { it.copy(others = tenths ?: it.others, othersVotes = votes, othersAskedAt = now()) }

    // Series

    /** The user's own word for the series. Empty means it belongs to none. */
    suspend fun setSeries(gameId: Long, name: String) = edit(gameId) { it.copy(series = name.trim(), seriesSet = true) }

    /**
     * Files a series and every game here that is in it. A series that games here already carry under
     * another name keeps that name, as the user may have chosen it. [found] is null when nobody knows one.
     */
    suspend fun fillSeries(gameId: Long, found: FoundSeries?) = db.withTransaction {
        edit(gameId) { it.copy(seriesAskedAt = now()) }
        if (found == null || found.volumes.size < 2) return@withTransaction
        val games = dao.games()
        val members = games.filter { game -> game.id == gameId || found.volumes.any { it.isFor(game) } }
        val name = members.filter { it.seriesSet && it.series.isNotEmpty() }.groupingBy { it.series }.eachCount().maxByOrNull { it.value }?.key ?: found.name
        members.filter { !it.seriesSet }.forEach { dao.update(it.copy(series = name, seriesAskedAt = now())) }
        val gone = dao.volumes().filter { it.series == name && it.left }.map { plain(it.title) }.toSet()
        dao.clearVolumes(name)
        dao.insertVolumes(found.volumes.map { it.copy(series = name, left = plain(it.title) in gone) })
    }

    /** Takes a game that does not belong out of a series, or puts it back. */
    suspend fun leave(volume: Volume, left: Boolean = true) = dao.save(volume.copy(left = left))

    /** Names a series anew, for every game in it. */
    suspend fun renameSeries(from: String, to: String): suspend () -> Unit = db.withTransaction {
        val name = to.trim()
        if (name.isEmpty() || name == from) return@withTransaction {}
        val before = dao.games().filter { it.series == from }
        val volumes = dao.volumes().filter { it.series == from }
        before.forEach { dao.update(it.copy(series = name, seriesSet = true)) }
        dao.clearVolumes(from)
        dao.insertVolumes(volumes.map { it.copy(series = name) })
        suspend {
            db.withTransaction {
                before.forEach { game -> edit(game.id) { it.copy(series = from, seriesSet = game.seriesSet) } }
                dao.clearVolumes(name)
                dao.insertVolumes(volumes)
            }
        }
    }

    suspend fun allVolumes(): List<Volume> = dao.volumes()

    val feats: Flow<List<Feat>> = dao.observeFeats(0)

    /** Keeps what is unlocked. Without an answer there is ever going to be, [all] is null, and the game has had its turn. */
    suspend fun setFeats(gameId: Long, all: List<Achievement>?, now: Long = System.currentTimeMillis()) = db.withTransaction {
        val game = dao.entry(gameId)?.game ?: return@withTransaction
        if (all != null) {
            dao.clearFeats(gameId)
            dao.insertFeats(all.filter { it.done }.map { Feat(gameId, it.id, it.name, it.about, it.icon, it.share, it.on) })
        }
        dao.update(game.copy(featsDone = if (all == null) game.featsDone else all.count { it.done }, featsAll = if (all == null) game.featsAll else all.size, featsAskedAt = now))
    }

    suspend fun setLiked(gameId: Long, percent: Int) = edit(gameId) { it.copy(liked = percent) }

    /** Files what the tour was told. Games that are here already move, and the rest are added. The playing ones come last, so one of them leads. */
    suspend fun addPicked(finished: List<Picked>, playing: List<Picked>, notPlaying: Set<Long> = emptySet()) = db.withTransaction {
        for ((shelf, picks) in listOf(Shelf.FINISHED to finished.reversed(), Shelf.PLAYING to playing.reversed())) picks.forEach { pick ->
            val here = pick.gameId?.let { dao.entry(it) }
            val id = here?.game?.id ?: add(Game(title = pick.title, year = pick.year, coverUrl = pick.coverUrl, priceId = pick.storeId, shelf = shelf, progress = if (shelf == Shelf.FINISHED) 100 else null))
            if (here != null && (here.game.shelf != shelf || shelf == Shelf.PLAYING && here.current == null)) {
                if (shelf == Shelf.FINISHED) endCurrent(id, PlayState.FINISHED, here.lastPlayedOn) else startPlaythrough(id, lastPlatform(here))
                edit(id) { it.copy(sorted = true) }
            }
            if (pick.tenths != null) rate(id, pick.tenths)
        }
        notPlaying.forEach { moveTo(it, Shelf.BACKLOG) }
    }

    /** Puts games from a wishlist on this one, the first on top. Returns how many were not here yet. */
    suspend fun addWishes(picked: List<StoreGame>): Int = db.withTransaction {
        val here = dao.all()
        val new = picked.filter { wish -> here.having(Game(title = wish.title, priceId = wish.appId)) == null }
        // The last one in is shown first.
        new.reversed().forEachIndexed { i, wish ->
            val id = add(Game(title = wish.title, year = wish.year, coverUrl = wish.coverUrl, priceId = wish.appId, platforms = STEAM_PLATFORM, shelf = Shelf.WISHLIST))
            edit(id) { it.copy(touchedAt = it.touchedAt + i) }
        }
        new.size
    }

    /** Makes a game due for another look. What it shows now stays until there is something better. */
    suspend fun askAgain(gameId: Long) = edit(gameId) { it.copy(aboutAskedAt = 0) }

    /** A new source may know games the others did not. */
    suspend fun askAgainAboutUnknown() = db.withTransaction {
        dao.games().filter { it.aboutSource == null && it.aboutAskedAt in 1 until NEVER_AGAIN }.forEach { dao.update(it.copy(aboutAskedAt = 0)) }
    }

    /** Adds what RAWG's players say to a game another store described. */
    suspend fun fillTraits(gameId: Long, names: Collection<String>) = edit(gameId) { it.copy(traits = joined(it, names)) }

    /** For a store that matched the wrong game. Nothing is looked up for it again. */
    suspend fun removeAbout(gameId: Long): suspend () -> Unit = db.withTransaction {
        val before = dao.entry(gameId)?.game ?: return@withTransaction {}
        dao.update(before.copy(about = "", screenshots = "", traits = "", aboutSource = null, aboutLink = null, aboutAskedAt = NEVER_AGAIN))
        suspend {
            edit(gameId) {
                it.copy(
                    traits = before.traits, about = before.about, screenshots = before.screenshots, aboutSource = before.aboutSource,
                    aboutLink = before.aboutLink, aboutAskedAt = before.aboutAskedAt,
                )
            }
        }
    }

    /** Keeps an app icon for a game that has nothing to show, or moves one out of an old flat tile. */
    suspend fun setIcon(gameId: Long, file: String) = edit(gameId) {
        if (it.coverFile == null) it.copy(iconFile = file)
        else it.copy(iconFile = file, coverFile = null, coverUrl = null, wideUrl = it.wideUrl ?: rawgPicture(it))
    }

    private fun rawgPicture(game: Game) = game.coverUrl?.takeIf { "rawg.io" in it }

    /** A cover the user chose, or none when all are null. No lookup replaces it. */
    suspend fun setCover(gameId: Long, url: String?, file: String?, icon: String? = null): suspend () -> Unit = db.withTransaction {
        val before = dao.entry(gameId)?.game ?: return@withTransaction {}
        // Nothing at all is a choice as well, and not the same as a cover that was never found.
        dao.update(before.copy(coverUrl = url ?: "".takeIf { file == null && icon == null }, coverFile = file, iconFile = icon ?: before.iconFile, wideUrl = before.wideUrl ?: rawgPicture(before), coverSettled = true))
        suspend { edit(gameId) { it.copy(coverUrl = before.coverUrl, coverFile = before.coverFile, iconFile = before.iconFile, coverSettled = before.coverSettled) } }
    }

    /** Games with no box art: an app icon, a wide RAWG picture or nothing. Steam brings its own. */
    /** Android's own backup brings the library back without the pictures, and what is not there must not stand in the way of a cover that is. */
    suspend fun dropLost(here: (String) -> Boolean, /** Those that are still to come. */ coming: suspend () -> Set<String> = { emptySet() }) {
        val gone = all().flatMap(Kept::files).filterNot(here).toSet()
        if (gone.isEmpty()) return
        val late = coming()
        val there = { name: String -> name !in gone || name in late }
        fun lost(name: String?) = name != null && !there(name)
        val some = all().filter { e -> lost(e.game.coverFile) || lost(e.game.iconFile) || e.photoFiles.any(::lost) }
        if (some.isEmpty()) return
        db.withTransaction { some.forEach { e ->
            edit(e.game.id) { g -> g.copy(coverFile = g.coverFile?.takeIf(there), iconFile = g.iconFile?.takeIf(there), coverSettled = g.coverSettled && !lost(g.coverFile)) }
            e.playthroughs.flatMap { it.sessions }.filter { it.photoFiles.any(::lost) }.forEach { s -> dao.update(s.copy(photos = s.photoFiles.filter(there).joinToString("\n"))) }
        } }
    }

    suspend fun wantingCovers(): List<Game> = dao.games().filter { it.open && it.coverFile == null && it.iconFile == null && it.steamAppId == null && !isToldBySteam(it.coverUrl) }

    suspend fun fillCover(gameId: Long, url: String?) = edit(gameId) {
        if (!it.open || it.coverFile != null) it else it.copy(coverUrl = url ?: it.coverUrl, wideUrl = it.wideUrl ?: rawgPicture(it), coverSettled = url != null)
    }

    /** A game without any picture is never settled: one may turn up. */
    private val Game.open get() = !coverSettled || coverUrl == null && coverFile == null && iconFile == null

    /** Games that no shop has a box for, and nobody chose one. */
    suspend fun wantingWiki(): List<Game> = dao.games().filter { it.wantsWiki }
    private val Game.wantsWiki get() = open && coverFile == null && iconFile == null && phonePackage == null && (steamAppId ?: storeId ?: priceId) == null && (coverUrl == null || "rawg.io" in coverUrl)

    /** A better one can still take its place, so it is not settled. */
    suspend fun fillWiki(gameId: Long, url: String) = edit(gameId) { if (it.wantsWiki) it.copy(coverUrl = url, wideUrl = it.wideUrl ?: rawgPicture(it)) else it }

    /** Games Steam sells whose pictures it has not told us about, with their store numbers. The user's own photo needs none. */
    suspend fun wantingBoxes(): Map<Long, Long> = dao.games().filter {
        it.coverFile == null && (!isToldBySteam(it.wideUrl) || it.takesBox && !isToldBySteam(it.coverUrl))
    }.mapNotNull { game -> (game.storeId ?: game.priceId)?.let { game.id to it } }.toMap()

    /** A cover the user chose stays, unless it is the same box at an address that was only guessed. */
    private val Game.takesBox get() = if (coverSettled) isSteamBox(coverUrl) else true

    suspend fun fillBox(gameId: Long, art: SteamArt) = edit(gameId) {
        if (it.coverFile != null) it
        else it.copy(coverUrl = art.box?.takeIf { _ -> it.takesBox } ?: it.coverUrl, wideUrl = art.hero ?: it.wideUrl ?: rawgPicture(it))
    }

    suspend fun moveTo(gameId: Long, shelf: Shelf) = edit(gameId) {
        if (it.shelf == shelf) it
        else it.copy(shelf = shelf, mode = null, upNext = it.upNext.takeIf { shelf == Shelf.BACKLOG || shelf == Shelf.WISHLIST }, dropReason = it.dropReason.takeIf { shelf == Shelf.DROPPED })
    }

    // How it is being played, and what comes after

    suspend fun setMode(gameId: Long, mode: Mode?) = edit(gameId) { it.copy(mode = mode) }

    suspend fun setDropReason(gameId: Long, reason: DropReason?) = edit(gameId) { it.copy(dropReason = reason) }

    /** Puts exactly these games in the queue, in this order. */
    suspend fun queue(ids: List<Long>) = db.withTransaction {
        dao.games().forEach { game ->
            val turn = ids.indexOf(game.id).takeIf { it >= 0 }
            if (turn != game.upNext) dao.update(game.copy(upNext = turn))
        }
    }

    /** Adds a game to the end of the queue, or takes it out. Taking that back puts it where it was. */
    suspend fun queue(gameId: Long, on: Boolean): suspend () -> Unit = db.withTransaction {
        val before = dao.all().upNext().map { it.game.id }
        val now = before - gameId
        queue(if (on) now + gameId else now)
        val at = before.indexOf(gameId)
        suspend { db.withTransaction { queue((dao.all().upNext().map { it.game.id } - gameId).toMutableList().apply { if (at >= 0) add(minOf(at, size), gameId) }) } }
    }

    // Checklist

    suspend fun addStep(step: Step): Long = dao.insert(step.copy(id = 0, text = step.text.trim()))

    /** Ticking off a boss that was never counted still took one try, and a counted collectible is then complete. */
    suspend fun setDone(step: Step, done: Boolean) = dao.update(
        step.copy(
            done = done, doneOn = if (done) today() else null,
            count = when {
                !done -> step.count
                step.kind == StepKind.BOSS -> maxOf(step.count, step.deaths + 1)
                else -> maxOf(step.count, step.total)
            },
        ),
    )

    /** Saves an edited step. Finding the last of a set ticks it off. */
    suspend fun updateStep(step: Step) {
        val full = step.kind == StepKind.COLLECTIBLE && step.total > 0
        val done = if (full) step.count >= step.total else step.done
        dao.update(step.copy(text = step.text.trim(), note = step.note.trim(), done = done, doneOn = if (done) step.doneOn ?: today() else null))
    }

    suspend fun deleteStep(step: Step): suspend () -> Unit {
        dao.delete(step)
        return { if (dao.entry(step.gameId) != null) dao.insert(step) }
    }

    // Collection and what it cost

    suspend fun setSecret(gameId: Long, on: Boolean) = edit(gameId) { it.copy(secret = on) }

    suspend fun setCollection(gameId: Long, change: (Game) -> Game) = edit(gameId, change)

    suspend fun setParts(gameId: Long, story: Int?, play: Int?, art: Int?, sound: Int?) =
        edit(gameId) { it.copy(storyTenths = story, playTenths = play, artTenths = art, soundTenths = sound) }

    suspend fun setFeel(gameId: Long, moods: Collection<String>, pace: Pace?) = edit(gameId) { it.copy(moods = MOODS.filter { m -> m in moods }.joinToString("|"), pace = pace) }

    /** Files a game under its main game. Two levels only: what stood under it moves up with it. */
    suspend fun setParent(gameId: Long, parentId: Long?) = db.withTransaction {
        if (gameId == parentId) return@withTransaction
        val top = parentId?.let { dao.entry(it)?.game }?.let { it.parentId ?: it.id }?.takeIf { it != gameId }
        if (parentId != null && top == null) return@withTransaction
        if (top != null) dao.games().filter { it.parentId == gameId }.forEach { dao.update(it.copy(parentId = top)) }
        edit(gameId) { it.copy(parentId = top) }
    }

    // Prices and leaving dates

    /** Wishes and queued games whose price was not read since [before]. */
    suspend fun wantingPrices(before: Long): List<Game> = dao.games().filter { it.shelf == Shelf.WISHLIST && it.priceAskedAt < before }

    /** [found] is null when no shop sells it, or not yet. */
    suspend fun fillPrice(gameId: Long, storeId: Long?, found: StorePrice?) = edit(gameId) {
        it.copy(
            priceId = storeId ?: it.priceId, priceAskedAt = now(), price = found?.now, fullPrice = found?.before, currency = found?.currency.orEmpty(),
            // A sale that ended may be told again when it comes back.
            toldPrice = it.toldPrice.takeIf { found != null && found.now < found.before },
        )
    }

    /** Wished-for games on sale at a price the user has not heard of. */
    suspend fun newSales(): List<Game> = dao.games().filter { it.shelf == Shelf.WISHLIST && it.onSale && it.toldPrice.let { told -> told == null || it.price!! < told } }

    suspend fun toldPrice(gameId: Long) = edit(gameId) { it.copy(toldPrice = it.price) }

    /** Games that leave their subscription within [days] days and are not finished. */
    suspend fun leaving(days: Int = 7): List<Game> = dao.games().filter {
        it.leavesOn != null && it.leavesOn >= today() && it.leavesOn - today() <= days && it.toldLeaving != it.leavesOn && (it.shelf == Shelf.PLAYING || it.shelf == Shelf.BACKLOG)
    }

    suspend fun toldLeaving(gameId: Long) = edit(gameId) { it.copy(toldLeaving = it.leavesOn) }

    // Awards and challenges

    suspend fun award(year: Int, kind: AwardKind, gameId: Long?) = db.withTransaction {
        if (gameId == null) dao.deleteAward(year, kind) else dao.insertAwards(listOf(Award(year, kind, gameId)))
    }

    suspend fun save(challenge: Challenge) = dao.save(challenge)

    suspend fun allChallenges() = dao.challenges()

    suspend fun delete(challenge: Challenge): suspend () -> Unit {
        dao.delete(challenge)
        return { dao.insertChallenges(listOf(challenge)) }
    }

    // Wishes and ranking

    /** A date the user changes stays as they set it. */
    suspend fun setRelease(gameId: Long, on: Long?, remind: Boolean) = edit(gameId) {
        it.copy(releasedOn = on, year = on?.let { day -> LocalDate.ofEpochDay(day).year } ?: it.year, releaseSet = it.releaseSet || on != it.releasedOn, remind = remind && on != null)
    }

    /** Dates of games that are not out yet move, so they are read again. No date is no news: another source may have given the one here. */
    suspend fun moveRelease(gameId: Long, on: Long?) = edit(gameId) { 
        // A day earlier or later is the same date, told in another part of the world.
        val before = it.releasedOn
        if (it.releaseSet || on == null || before != null && kotlin.math.abs(before - on) <= 1) it
        else it.copy(releasedOn = on, year = LocalDate.ofEpochDay(on).year, releaseWas = before ?: it.releaseWas)
    }

    suspend fun unreleased(): List<Game> = dao.games().filter {
        !it.releaseSet && if (it.releasedOn == null) it.shelf == Shelf.WISHLIST && (it.year == null || it.year >= LocalDate.now().year) else it.releasedOn > today()
    }

    suspend fun reminded(gameId: Long) = edit(gameId) { it.copy(remind = false) }

    // Deletes return what is needed to put things back.

    suspend fun deleteSession(session: Session): suspend () -> Unit {
        dao.delete(session)
        return { if (dao.playthrough(session.playthroughId) != null) dao.insert(session) }
    }

    suspend fun deletePlaythrough(id: Long): suspend () -> Unit = db.withTransaction {
        val playthrough = dao.playthrough(id) ?: return@withTransaction {}
        val sessions = dao.sessionsOf(id)
        dao.delete(playthrough)
        suspend {
            db.withTransaction {
                if (dao.entry(playthrough.gameId) != null) {
                    dao.insert(playthrough)
                    dao.insertSessions(sessions)
                }
            }
        }
    }

    suspend fun deleteGame(id: Long): suspend () -> Unit = db.withTransaction {
        val entry = dao.entry(id) ?: return@withTransaction {}
        dao.delete(entry.game)
        suspend { db.withTransaction { insertAll(entry) } }
    }

    suspend fun deleteAll(): suspend () -> Unit = db.withTransaction {
        val entries = dao.all()
        val challenges = dao.challenges()
        val volumes = dao.volumes()
        val lists = dao.smartLists()
        dao.clear()
        dao.clearChallenges()
        dao.clearVolumes()
        dao.clearSmartLists()
        // Someone who deletes everything does not want a copy kept here.
        dao.clearChanges()
        suspend {
            db.withTransaction {
                entries.forEach { if (dao.entry(it.game.id) == null) insertAll(it) }
                val here = dao.challenges().map { it.id }.toSet()
                dao.insertChallenges(challenges.filter { it.id !in here })
                dao.insertVolumes(volumes)
                val kept = dao.smartLists().map { it.id }.toSet()
                dao.insertSmartLists(lists.filter { it.id !in kept })
            }
        }
    }

    /** Takes every game off one shelf and out of the library, with all that was kept about it. */
    suspend fun deleteShelf(shelf: Shelf): suspend () -> Unit = db.withTransaction {
        delete(dao.entries(dao.games().filter { it.shelf == shelf }.map { it.id }))
    }

    /** Every game in the order they came in. In the middle of a change it is what that change has made so far. */
    suspend fun all(): List<GameEntry> = if (db.inTransaction()) dao.all() else held.now().sortedBy { it.game.id }

    suspend fun replaceAll(entries: List<GameEntry>, challenges: List<Challenge> = emptyList(), volumes: List<Volume> = emptyList(), lists: List<SmartList> = emptyList()) {
        restored.value++
        try {
            db.withTransaction {
                dao.clear()
                dao.clearChanges()
                dao.clearChallenges()
                entries.forEach { insertAll(it) }
                dao.insertChallenges(challenges)
                dao.clearVolumes()
                dao.insertVolumes(volumes)
                dao.clearSmartLists()
                dao.insertSmartLists(lists)
            }
        } finally { restored.value++ }
    }

    /** Odd while another library takes the place of this one, and even again once it is there. */
    val restored = MutableStateFlow(0)

    // The copy in the user's account

    /** What belongs to no game. */
    class Rest(val challenges: List<Challenge>, val volumes: List<Volume>, val lists: List<SmartList>)
    suspend fun rest() = db.withTransaction { Rest(dao.challenges(), dao.volumes(), dao.smartLists()) }

    /** A game as the account and this phone know it together. [over] is the one here it is about, as it was when they were put together. */
    class Came(val key: String, val entry: GameEntry, val over: GameEntry?)

    /** Changes that come from another phone. The user did not make them here, so whoever watches for that starts over. */
    private suspend fun <T> brought(block: suspend () -> T): T { restored.value++; try { return db.withTransaction { block() } } finally { restored.value++ } }

    /** Puts games from the account here and says which ones they are now. One that changed in the meantime is left out, and comes with the next look. */
    suspend fun take(all: List<Came>): Map<String, Long> = brought { buildMap {
        all.forEach { came -> if (came.over == null) put(came.key, insertNew(came.entry)) else if (dao.entry(came.over.game.id) == came.over) { over(came.over, came.entry); put(came.key, came.over.game.id) } }
    } }

    /** Which games belong together, once all of them are here. */
    suspend fun link(all: List<Triple<Long, Long?, Set<Long>>>) = brought {
        all.forEach { (id, parent, apart) -> dao.entry(id)?.game?.let { game ->
            val linked = game.copy(parentId = parent?.takeIf { it != id && dao.entry(it) != null }, apart = if (apart == game.apartIds) game.apart else apart.sorted().joinToString("|"))
            if (linked != game) dao.update(linked)
        } }
    }

    /** Games that were deleted on another phone. One that changed here since stays. */
    suspend fun drop(all: List<GameEntry>): Set<Long> = brought { all.filter { dao.entry(it.game.id) == it }.onEach { dao.delete(it.game) }.mapTo(mutableSetOf()) { it.game.id } }

    suspend fun take(rest: Rest) = brought {
        val lists = dao.smartLists(); val goals = dao.challenges(); val known = dao.volumes().associateBy { it.series to it.title }
        apart(goals, rest.challenges) { it.copy(id = 0) }.let { (old, new) -> old.forEach { dao.delete(it) }; dao.insertChallenges(new) }
        apart(lists, rest.lists) { it.copy(id = 0) }.let { (old, new) -> old.forEach { dao.delete(it) }; dao.insertSmartLists(new) }
        // What a series holds is looked up again anyway, so nothing of it is taken away.
        dao.insertVolumes(rest.volumes.filter { known[it.series to it.title] != it })
    }

    /** What is only [here], and what is only [there]. The same thing can be in both twice. */
    private fun <T> apart(here: List<T>, there: List<T>, bare: (T) -> T): Pair<List<T>, List<T>> {
        val left = there.map(bare).toMutableList()
        return here.filter { !left.remove(bare(it)) } to left
    }

    private suspend fun insertNew(entry: GameEntry): Long {
        val id = dao.insert(entry.game.copy(id = 0))
        entry.playthroughs.forEach { insertNew(id, it) }
        dao.insertSteps(entry.steps.map { it.copy(id = 0, gameId = id) })
        dao.insertAwards(entry.awards.map { it.copy(gameId = id) })
        dao.insertOpinions(entry.opinions.map { it.copy(id = 0, gameId = id) })
        return id
    }

    private suspend fun insertNew(gameId: Long, p: PlaythroughWithSessions) {
        val id = dao.insert(p.playthrough.copy(id = 0, gameId = gameId))
        dao.insertSessions(p.sessions.map { it.copy(id = 0, playthroughId = id) })
    }

    /** Only what differs is written, so what is here keeps its number, and earlier changes can still be taken back. */
    private suspend fun over(here: GameEntry, new: GameEntry) {
        val id = here.game.id
        dao.update(new.game.copy(id = id, parentId = here.game.parentId, apart = here.game.apart))
        fun bare(p: Playthrough) = p.copy(id = 0, gameId = 0)
        val left = here.playthroughs.sortedBy { it.playthrough.id }.toMutableList()
        val same = new.playthroughs.associateWith { p -> left.find { bare(it.playthrough) == bare(p.playthrough) }?.also { left.remove(it) } }.toMutableMap()
        new.playthroughs.filter { same[it] == null }.forEach { p -> same[p] = (left.find { it.playthrough.startedOn == p.playthrough.startedOn && it.playthrough.platform == p.playthrough.platform } ?: left.firstOrNull())?.also { left.remove(it) } }
        left.forEach { dao.delete(it.playthrough) }
        new.playthroughs.forEach { p ->
            val had = same[p] ?: return@forEach insertNew(id, p)
            val own = had.playthrough.id
            if (bare(had.playthrough) != bare(p.playthrough)) dao.update(p.playthrough.copy(id = own, gameId = id))
            apart(had.sessions, p.sessions) { it.copy(id = 0, playthroughId = 0) }.let { (old, more) -> old.forEach { dao.delete(it) }; dao.insertSessions(more.map { it.copy(playthroughId = own) }) }
        }
        apart(here.steps, new.steps) { it.copy(id = 0, gameId = 0) }.let { (old, more) -> old.forEach { dao.delete(it) }; dao.insertSteps(more.map { it.copy(gameId = id) }) }
        apart(here.awards, new.awards) { it.copy(gameId = 0) }.let { (old, more) -> old.forEach { dao.delete(it) }; dao.insertAwards(more.map { it.copy(gameId = id) }) }
        apart(here.opinions, new.opinions) { it.copy(id = 0, gameId = 0) }.let { (old, more) -> old.forEach { dao.delete(it) }; dao.insertOpinions(more.map { it.copy(gameId = id) }) }
    }

    /** The highest number a game has had here. Lower than one that is remembered means this is another database. */
    suspend fun lastId(): Long = db.withTransaction { db.query("SELECT seq FROM sqlite_sequence WHERE name = 'games'", null).use { if (it.moveToFirst()) it.getLong(0) else 0 } }

    private suspend fun insertAll(entry: GameEntry) {
        dao.insert(entry.game)
        entry.playthroughs.forEach {
            dao.insert(it.playthrough)
            dao.insertSessions(it.sessions)
        }
        dao.insertSteps(entry.steps)
        dao.insertAwards(entry.awards)
        dao.insertOpinions(entry.opinions)
    }

    private suspend fun edit(gameId: Long, change: (Game) -> Game) = db.withTransaction {
        dao.entry(gameId)?.let { dao.update(change(it.game)) }
        Unit
    }

    /** True unless everything known about the game points to some other device. */
    private fun GameEntry.playedOn(device: Device): Boolean {
        if (playthroughs.isNotEmpty() && playthroughs.all { p -> Device.of(p.playthrough.platform).let { it != null && it != device } }) return false
        return devices.isEmpty() || device in devices
    }

    private fun GameEntry.on(platform: Platform) = this.platform.isBlank() || Platform.of(this.platform) == platform

    private fun lastPlatform(entry: GameEntry) =
        entry.playthroughs.maxByOrNull { it.playthrough.id }?.playthrough?.platform.orEmpty().ifBlank { entry.game.ownedOn }
}

/** The queue, first turn first. */
fun List<GameEntry>.upNext(): List<GameEntry> = filter { it.game.queued != null }.sortedBy { it.game.queued }

/** Expansions and other editions filed under a game. */
fun List<GameEntry>.under(gameId: Long): List<GameEntry> = filter { it.game.parentId == gameId }

/** What the user's own posts say about one game. [at] is when they last did, or 0. */
data class Returned(
    val title: String, val year: Int?, val shelf: Shelf, val tenths: Int? = null, val review: String = "", val minutes: Int = 0, val platform: String = "", val progress: Int? = null, val at: Long = 0,
    val studio: String = "", val igdb: Long? = null, val rawg: Long? = null,
)

/** One row of a spreadsheet, read. */
data class Row(val game: Game, val minutes: Int = 0, val startedOn: Long? = null, val endedOn: Long? = null, val rough: Rough? = null)

private fun joined(game: Game, more: Collection<String>) = (game.traitNames + more).distinct().sorted().joinToString("|")

/** The game with what a store says about it. */
internal fun Game.told(about: About?, now: Long): Game = when {
    aboutAskedAt == NEVER_AGAIN -> this
    about == null || about.isEmpty -> copy(aboutAskedAt = now)
    else -> copy(
        traits = joined(this, about.traits),
        about = about.text, screenshots = about.screenshots.joinToString("\n"), aboutSource = about.source, aboutLink = about.link.ifEmpty { null },
        aboutAskedAt = now, year = year ?: about.year, genres = genres.ifEmpty { about.genres },
        developer = about.developer.ifEmpty { developer }, publisher = about.publisher.ifEmpty { publisher },
        players = about.players.ifEmpty { players }, metacritic = about.metacritic ?: metacritic,
        // A store can sell a game years after it came out.
        releasedOn = releasedOn ?: about.releasedOn?.takeIf { !releaseSet && (year == null || LocalDate.ofEpochDay(it).year == year) },
    )
}

/** The game with what IGDB knows about it. */
internal fun Game.timed(found: IgdbGame?, now: Long): Game = if (found == null) copy(igdbAskedAt = now) else copy(
    igdbAskedAt = now, igdbId = found.id, igdbScore = found.score, igdbPlayers = found.byPlayers, igdbVotes = found.votes, toStory = found.toStory, toExtras = found.toExtras, toAll = found.toAll,
    developer = developer.ifEmpty { found.developer }, publisher = publisher.ifEmpty { found.publisher }, players = players.ifEmpty { found.players },
    year = year ?: found.releasedOn?.let { LocalDate.ofEpochDay(it).year },
    releasedOn = releasedOn ?: found.releasedOn?.takeIf { !releaseSet && (year == null || LocalDate.ofEpochDay(it).year == year) },
)

/** One game as the databases know it, for the user to say "this one". Any number can be missing. */
data class Match(
    val title: String, val year: Int? = null, val picture: String? = null, val releasedOn: Long? = null,
    val steamId: Long? = null, val igdbId: Long? = null, val rawg: RawgGame? = null, val platforms: String = "",
    /** What the article about it on Wikipedia is called. */
    val article: String? = null,
)

internal fun Game.rematched(match: Match): Game {
    val from = match.rawg?.toGame()
    val day = match.releasedOn ?: from?.releasedOn
    val photo = coverFile != null
    return copy(
        matched = true,
        // Their own copy on Steam still describes a game of the same name.
        priceId = match.steamId ?: steamAppId?.takeIf { plain(match.title) == plain(title) },
         igdbId = match.igdbId, rawgId = from?.rawgId, rawgSlug = from?.rawgSlug, detailsTried = true,
        year = match.year ?: from?.year, releasedOn = if (releaseSet) releasedOn else day, genres = from?.genres.orEmpty(), traits = from?.traits.orEmpty(),
        platforms = (match.platforms.ifEmpty { from?.platforms.orEmpty() }).ifEmpty { platforms },
        about = "", screenshots = "", aboutSource = null, aboutLink = null, aboutAskedAt = 0, developer = "", publisher = "", players = "", metacritic = null, liked = null,
        igdbScore = null, igdbPlayers = null, igdbVotes = null, toStory = null, toExtras = null, toAll = null, igdbAskedAt = 0,
        others = from?.others, othersVotes = from?.othersVotes, othersAskedAt = from?.othersAskedAt ?: 0,
        typicalHours = if (lengthSet) typicalHours else from?.typicalHours,
        price = null, fullPrice = null, currency = "", priceAskedAt = 0, toldPrice = null,
        series = if (seriesSet) series else "", seriesAskedAt = 0,
        coverUrl = if (photo) coverUrl else match.picture ?: from?.coverUrl, coverSettled = photo && coverSettled, wideUrl = from?.coverUrl,
        // An app icon found by the title belongs to the wrong game too. One from this phone does not.
        iconFile = iconFile.takeIf { phonePackage != null },
    )
}
