package app.backlit

import app.backlit.data.Feat
import app.backlit.data.GameCopy
import app.backlit.data.Backup
import app.backlit.data.Rough
import android.app.Application
import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.setProgress
import androidx.core.content.FileProvider
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.backlit.ui.Worked
import app.backlit.data.ownLists
import app.backlit.data.OwnList
import app.backlit.data.AwardKind
import app.backlit.data.Challenge
import app.backlit.data.Change
import app.backlit.data.Csv
import app.backlit.data.DropReason
import app.backlit.data.Extra
import app.backlit.data.FROM_PHONE
import app.backlit.data.FROM_STEAM
import app.backlit.data.FROM_XBOX
import app.backlit.data.Feel
import app.backlit.data.Game
import app.backlit.data.GameEntry
import app.backlit.data.Hits
import app.backlit.data.InstalledApp
import app.backlit.data.LibraryView
import app.backlit.data.Link
import app.backlit.data.LinkException
import app.backlit.data.LinkProblem
import app.backlit.data.LookupException
import app.backlit.data.Match
import app.backlit.data.Mode
import app.backlit.data.Ownership
import app.backlit.data.Pace
import app.backlit.data.PhoneGame
import app.backlit.data.Picked
import app.backlit.data.PlayState
import app.backlit.data.Playthrough
import app.backlit.data.Preferences
import app.backlit.data.RawgException
import app.backlit.data.RawgProblem
import app.backlit.data.Releases
import app.backlit.data.Session
import app.backlit.data.Shelf
import app.backlit.data.ShopGame
import app.backlit.data.SmartList
import app.backlit.data.SteamException
import app.backlit.data.SteamGame
import app.backlit.data.SteamProblem
import app.backlit.data.Step
import app.backlit.data.StoreGame
import app.backlit.data.ThemeChoice
import app.backlit.data.Volume
import app.backlit.data.XboxGame
import app.backlit.data.YearReview
import app.backlit.data.upNext
import app.backlit.social.SocialModel
import app.backlit.ui.exactly
import app.backlit.ui.joinDetails
import app.backlit.ui.score
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import app.backlit.data.gap
import app.backlit.data.BannerChoice

data class AppState(val entries: List<GameEntry>, val preferences: Preferences, val challenges: List<Challenge> = emptyList(), val volumes: List<Volume> = emptyList(), val smartLists: List<SmartList> = emptyList(), val feats: List<Feat> = emptyList()) {
    /** The last one played leads. Paused games come after the rest. */
    val playing: List<GameEntry> get() = seen.filter { it.game.shelf == Shelf.PLAYING }.sortedWith(compareBy({ it.game.id != preferences.timer?.gameId }, { it.game.status == Mode.PAUSED }))
    fun entry(id: Long) = entries.find { it.game.id == id }
    /** Every game without what the user chose not to see. Only for showing, never for saving. */
    /** Whether a part of the app has something to say yet. A new library starts with little on the screen, and more appears as it grows. */
    fun ready(extra: Extra): Boolean = preferences.shows(extra) && when (extra) {
        Extra.CHALLENGES -> challenges.isNotEmpty() || entries.count { it.game.shelf == Shelf.FINISHED } >= 3
        else -> true
    }

    val seen: List<GameEntry> by lazy { entries.map { it.without(preferences.hidden) } }
    val lists: List<OwnList> by lazy { ownLists(seen, smartLists) }
}

sealed interface SearchState {
    data object Idle : SearchState
    data object Loading : SearchState
    data class Nothing(val hits: Hits) : SearchState
    data class Results(val hits: Hits) : SearchState
    data class Problem(val problem: RawgProblem) : SearchState
}

/** [owned] is null until Steam has been read since the app opened. */
data class SteamState(val busy: Boolean = false, val problem: SteamProblem? = null, val owned: List<SteamGame>? = null)

/** [games] is null until the service has been read since the app opened. */
data class LinkState<T>(val busy: Boolean = false, val problem: LinkProblem? = null, val games: List<T>? = null)

/** [apps] is null until the picker has asked for them. */
data class PhoneState(val allowed: Boolean = false, val apps: List<InstalledApp>? = null, val links: Boolean = true)

private const val SYNC_EVERY = 60 * 60 * 1000L
private const val UPDATE_EVERY = 6 * 3_600_000L
/** Pulling the feed down again and again asks GitHub once in this time. */
private const val UPDATE_PULLED = 5 * 60_000L

/** A short message at the bottom of the screen, with an undo when there is something to undo. */
class Message(val text: String, val undo: (suspend () -> Unit)?, val label: String) {
    constructor(text: String, undo: (suspend () -> Unit)? = null) : this(text, undo, tr("Undo"))
}

/** What the user has to say about one day of play. */
data class Said(val words: String, val photos: List<String> = emptyList(), val feel: Feel? = null)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class BacklitViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = app as BacklitApp
    private val library = graph.library
    private val settings = graph.settings
    val covers = graph.covers
    /** Everything with other people. Idle until the user joins. */
    val vault = graph.vault.state
    val social by lazy { SocialModel(graph, viewModelScope) { outbox.send(it) } }

    val state = combine(library.entries, settings.values, library.challenges, library.volumes, ::AppState)
        .combine(library.smartLists) { state, lists -> state.copy(smartLists = lists) }
        .combine(library.feats) { state, feats -> state.copy(feats = feats) }
        .onStart { if (tab == null) tab = settings.tab() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The tab to open on, known before the first [state]. */
    var tab: String? = null
        private set
    fun setTab(name: String) { if (name != tab) { tab = name; run { settings.setTab(name) } } }

    private val outbox = Channel<Message>(Channel.BUFFERED)
    private val full = careful { outbox.trySend(Message(tr("That could not be saved. Your phone may be full"))) }
    /** What there is to say, in the order it happened. The first one is on the screen, and turning the phone does not lose it. */
    val waiting = MutableStateFlow(emptyList<Message>())
    fun said(message: Message) = waiting.update { all -> all.filter { it !== message } }
    init { viewModelScope.launch { for (message in outbox) waiting.update { it + message } } }
    /** The game that was finished just now, until that has been shown. */
    val finished = MutableStateFlow<Long?>(null)

    val worked = Worked()

    /** The opening entrance plays once per launch. */
    var entrancePlayed = false

    // Search

    val query = MutableStateFlow("")
    private val attempt = MutableStateFlow(0)

    /** The last complete answer, for whoever comes back from a game to the same words. */
    private var answered: Pair<Any, SearchState>? = null

    val search = combine(
        query.map { it.trim() }.distinctUntilChanged(),
        settings.values.map { listOf(it.rawgKey, it.igdbId, it.igdbSecret) }.distinctUntilChanged(),
        attempt,
    ) { text, keys, again -> listOf(text, keys, again) }
        .flatMapLatest { question ->
            val text = question[0] as String
            flow {
                if (text.length < 2) return@flow emit(SearchState.Idle)
                answered?.takeIf { it.first == question }?.let { return@flow emit(it.second) }
                emit(SearchState.Loading)
                delay(400)
                emit(
                    try {
                        graph.search.games(text).let { hits -> (if (hits.all.isEmpty()) SearchState.Nothing(hits) else SearchState.Results(hits)).also { if (hits.complete) answered = question to it } }
                    } catch (e: RawgException) {
                        SearchState.Problem(e.problem)
                    },
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchState.Idle)

    fun retrySearch() { attempt.value++ }

    // Recent changes

    val changes = library.history.changes

    /** Does something to one game and writes it down, so that it can be taken back later. [whole] is for what reaches other games too. */
    private suspend fun <T> noted(gameId: Long, text: String, key: String = "", whole: Boolean = false, say: (Int) -> String = { text }, block: suspend () -> T): T =
        library.history.doing(library.entry(gameId)?.game?.title.orEmpty(), if (whole) null else gameId, key, about = gameId, say = say, block = block).result

    /** The same for something that comes with its own way back. Using that takes it out of the list. */
    private suspend fun undoable(gameId: Long?, title: String, text: String, block: suspend () -> suspend () -> Unit): suspend () -> Unit {
        val done = library.history.doing(title, null, about = gameId, say = { text }, block = block)
        return { done.result(); done.id?.let { library.history.forget(it) } }
    }

    /** The way back is worked out from what changed. */
    private suspend fun reversible(gameId: Long, text: String, whole: Boolean = false, block: suspend () -> Unit): suspend () -> Unit {
        val id = library.history.doing(title(gameId), if (whole) null else gameId, about = gameId, say = { text }, block = block).id
        return { id?.let { library.history.undo(it) } }
    }

    /** For something that adds or changes several games. */
    private suspend fun <T> several(title: String, text: String, block: suspend () -> T): T = library.history.doing(title, null, say = { text }, block = block).result

    /** The same, with what [block] came to and the way back. */
    private suspend fun <T> imported(title: String, text: String, block: suspend () -> T): Pair<T, suspend () -> Unit> =
        library.history.doing(title, null, say = { text }, block = block).let { done -> done.result to { done.id?.let { library.history.undo(it) } } }

    fun takeBack(change: Change) = run {
        val undone = library.history.undo(change.id) ?: return@run
        change.gameId?.let { graph.lookups.forget(it) }
        val text = if (undone.stayed == 0) tr("Taken back: {1}", change.title) else tr("{1} kept, changed since then", games(undone.stayed))
        outbox.send(Message(text, undone.again, tr("Redo")))
    }

    // Library

    fun add(game: Game, platform: String, startingMinutes: Int, done: (Long) -> Unit) = run {
        remember(platform)
        done(added(game) { library.add(game, platform.trim(), startingMinutes) })
        graph.lookups.boxes()
        graph.lookups.covers()
    }

    /** The same from the search, where the user may have more to add. The way to the new game waits in the message. */
    fun addAndStay(game: Game, platform: String, startingMinutes: Int, done: () -> Unit) = add(game, platform, startingMinutes) { id ->
        done()
        run { outbox.send(Message(tr("{1} added to {2}", game.title, game.shelf.label), { openRequest.value = id }, tr("Open"))) }
    }

    /** Takes over the hours a service knows of and the log does not have. */
    fun catchUp(entry: GameEntry) = run {
        val gap = entry.gap(state.value?.preferences ?: return@run) ?: return@run
        val text = tr("{1} added to {2}", exactly(gap.minutes), entry.game.title)
        outbox.send(Message(text, reversible(entry.game.id, tr("{1} added", exactly(gap.minutes))) { library.catchUp(entry.game.id, gap) }))
    }

    private suspend fun added(game: Game, block: suspend () -> Long): Long = several(game.title, if (game.shelf == Shelf.WISHLIST) tr("Added to your wishlist") else tr("Added to {1}", game.shelf.label), block)

    /** Saves an edited title and year. A new title is a new question for the stores. */
    fun update(game: Game) = run {
        val before = library.entry(game.id)?.game
        if (before?.title != game.title) graph.lookups.forget(game.id)
        val asked = if (before?.title != game.title) game.copy(igdbAskedAt = 0, seriesAskedAt = 0) else game
        noted(game.id, tr("Details changed"), "details") { library.update(if (before?.title != game.title && game.about.isEmpty()) asked.copy(aboutAskedAt = 0) else asked) }
    }

    // Descriptions, screenshots and covers

    fun boxKnown(id: Long) = graph.lookups.boxKnown(id)
    suspend fun box(id: Long) = graph.lookups.box(id)
    val lookingUp = graph.lookups.busy.asStateFlow()
    val lookupTrouble = graph.lookups.trouble.asStateFlow()

    fun loadAbout(entry: GameEntry) = run { graph.lookups.about(entry) }

    suspend fun live(game: Game) = graph.lookups.live(game)
    /** What the home page suggests. */
    val ideas = graph.suggest.now
    fun suggest(again: Boolean = false) = run { graph.suggest.look(library.all(), LocalDate.now().toEpochDay(), again) }
    /** Pages of games of one kind, by Steam's number for it, for as long as the app runs. */
    val kinds = MutableStateFlow(emptyMap<Int, Kind>())
    /** [next] is where the next page starts, or null after the last one. */
    data class Kind(val games: List<ShopGame> = emptyList(), val next: Int? = 0, val busy: Boolean = false, val failed: Boolean = false)
    fun moreOf(tag: Int) {
        val had = kinds.value[tag] ?: Kind()
        val from = had.next?.takeIf { !had.busy } ?: return
        kinds.value += tag to had.copy(busy = true, failed = false)
        run {
            kinds.value += tag to try { graph.suggest.kind(tag, from).let { more -> Kind((had.games + more).distinctBy { it.appId }, (from + 50).takeIf { it < 400 }) } } catch (e: IOException) { had.copy(failed = true) }
        }
    }

    /** A tab that something outside the tabs leads to, by its name. */
    val tabRequest = MutableStateFlow<String?>(null)
    /** Set for the search to open with the keyboard. */
    val searchRequest = MutableStateFlow(false)
    /** The shelf the last game went to. Whoever adds thirty finished games says so once, until they leave the search. */
    var placed: Shelf? = null

    suspend fun similar(game: Game) = graph.lookups.similar(game.igdbId)

    fun refreshAbout(entry: GameEntry) = run {
        // Without a description, the page itself says why.
        if (!graph.lookups.refresh(entry) && entry.game.about.isNotEmpty()) outbox.send(Message(tr("No new description found")))
    }

    fun removeAbout(gameId: Long) = run { outbox.send(Message(tr("Description removed"), undoable(gameId, title(gameId), tr("Description removed")) { library.removeAbout(gameId) })) }

    suspend fun coverChoices(entry: GameEntry) = graph.lookups.coverChoices(entry)
    suspend fun bannerChoices(entry: GameEntry): List<BannerChoice> = app.backlit.data.bannerChoices(entry.game, covers, coverChoices(entry).choices)

    fun setCover(gameId: Long, url: String?, file: String?, icon: String? = null) = run {
        outbox.send(Message(tr("Cover changed"), undoable(gameId, title(gameId), tr("Cover changed")) { library.setCover(gameId, url, file, icon) }))
    }

    fun setCover(game: Game, photo: Uri) = run { importCover(photo)?.let { setCover(game.id, game.coverUrl, it) } }

    private suspend fun title(gameId: Long) = library.entry(gameId)?.game?.title.orEmpty()

    fun rate(gameId: Long, tenths: Int?) = run { noted(gameId, tenths?.let { tr("Scored {1}", score(it)) } ?: tr("Score removed"), "score") { library.rate(gameId, tenths) } }

    /** The same score, given again after a second look. */
    fun stand(entry: GameEntry) = run { outbox.send(Message(tr("{1} keeps its {2}", entry.game.title, score(entry.game.tenths ?: return@run)), undoable(entry.game.id, entry.game.title, tr("Score kept")) { library.stand(entry.game.id) })) }

    /** A new score for a game the user looked at again. */
    fun rerate(entry: GameEntry, tenths: Int) = run {
        social.again(entry)
        noted(entry.game.id, tr("Scored {1}", score(tenths)), "score") { library.rate(entry.game.id, tenths) }
        outbox.send(Message(tr("{1} now has {2}", entry.game.title, score(tenths))) { noted(entry.game.id, tr("Score put back"), "score") { library.rate(entry.game.id, entry.game.tenths) } })
    }

    fun stillPlaying(entry: GameEntry) = run { outbox.send(Message(tr("Not asked again for a month"), library.stillPlaying(entry.game.id))) }

    fun pause(entry: GameEntry) = run {
        val before = entry.game.mode
        noted(entry.game.id, tr("Paused"), "mode") { library.setMode(entry.game.id, Mode.PAUSED) }
        outbox.send(Message(tr("{1} is paused", entry.game.title)) { noted(entry.game.id, tr("Pause taken off"), "mode") { library.setMode(entry.game.id, before) } })
    }

    // Series

    fun setSeries(gameId: Long, name: String) = run { noted(gameId, if (name.isBlank()) tr("Taken out of its series") else tr("Series: {1}", name.trim()), "series", whole = true) { library.setSeries(gameId, name) } }

    fun renameSeries(from: String, to: String) = run { outbox.send(Message(tr("Series renamed"), undoable(null, to, tr("Series renamed from {1}", from)) { library.renameSeries(from, to) })) }

    /** Takes a game that is only listed out of a series. */
    fun leave(volume: Volume) = run {
        library.leave(volume)
        outbox.send(Message(tr("{1} taken out", volume.title)) { library.leave(volume, false) })
    }

    fun wishFor(volume: Volume) = run {
        val id = added(volume.toGame()) { library.add(volume.toGame()) }
        outbox.send(Message(tr("{1} is on your wishlist", volume.title)) { noted(id, tr("Taken off your wishlist"), whole = true) { library.deleteGame(id) } })
        graph.lookups.covers()
    }

    // Games that are not here

    /** What was found about them, so going back and forth asks nobody twice. */
    private val visited = mutableMapOf<String, Game>()

    /** A game of a series as its own page, filled in piece by piece. The second value is true while more may come. */
    fun visit(volume: Volume, /** Its number on Steam, where that is known. */ steam: Long? = null): Flow<Pair<Game, Boolean>> = flow {
        val key = "${volume.series}|${volume.title}"
        visited[key]?.let { emit(it to false); return@flow }
        var last = volume.toGame().copy(priceId = steam)
        graph.lookups.preview(last).collect { last = it; emit(it to true) }
        if (last.about.isNotEmpty()) visited[key] = last
        emit(last to false)
    }

    /** Puts a visited game on the wishlist with all that was found about it. */
    fun wishFor(game: Game) = run {
        val wish = game.copy(shelf = Shelf.WISHLIST)
        val id = added(wish) { library.add(wish) }
        outbox.send(Message(tr("{1} is on your wishlist", game.title)) { noted(id, tr("Taken off your wishlist"), whole = true) { library.deleteGame(id) } })
        graph.lookups.covers()
    }

    // Which game it is

    suspend fun matches(title: String) = graph.lookups.matches(title)

    fun rematch(entry: GameEntry, match: Match) = run {
        val undo = undoable(entry.game.id, entry.game.title, tr("Matched to {1}", match.title)) { library.rematch(entry.game.id, match) }
        outbox.send(Message(tr("Matched to {1}", joinDetails(match.title, match.year?.toString()))) { undo(); graph.lookups.forget(entry.game.id) })
        launch { graph.lookups.rematched(entry.game.id); graph.lookups.covers() }
    }

    fun unlinkSteam(entry: GameEntry) = run { outbox.send(Message(tr("Steam no longer adds hours to {1}", entry.game.title), undoable(entry.game.id, entry.game.title, tr("Unlinked from Steam")) { library.unlinkSteam(entry.game.id) })) }

    fun merge(keep: GameEntry, other: GameEntry) = run {
        settleTimer(other.game.id)
        outbox.send(Message(tr("{1} is one game now", keep.game.title), undoable(keep.game.id, keep.game.title, tr("Merged with {1}", other.game.title)) { library.merge(keep.game.id, other.game.id) }))
    }

    fun keepApart(one: GameEntry, other: GameEntry) = run { outbox.send(Message(tr("Kept as two games"), library.keepApart(one.game.id, other.game.id))) }

    // Links and lists that update themselves

    fun setLinks(gameId: Long, links: List<Link>) = run { noted(gameId, tr("Links changed"), "links") { library.setLinks(gameId, links) } }

    fun removeLink(game: Game, link: Link) = run {
        noted(game.id, tr("Links changed"), "links") { library.setLinks(game.id, game.linkList - link) }
        outbox.send(Message(tr("{1} removed", link.name)) { noted(game.id, tr("Links changed"), "links") { library.setLinks(game.id, game.linkList) } })
    }

    fun save(list: SmartList, was: String = list.name) = run { library.history.doing(list.name, null, say = { tr("Lists changed") }) { library.save(list, was) } }
    fun deleteList(name: String) = run { outbox.send(Message(tr("{1} deleted", name), undoable(null, name, tr("List deleted")) { library.deleteList(name) })) }

    /** A day the diary should turn to, after a note was found. */
    val dayRequest = MutableStateFlow<Long?>(null)

    /** For what the screen could not do by itself. */
    fun say(text: String) = run { outbox.send(Message(text)) }

    fun setProgress(gameId: Long, percent: Int?) = run { noted(gameId, percent?.let { tr("{1}% done", it) } ?: tr("Progress removed"), "progress") { library.setProgress(gameId, percent) } }

    /** Nothing about a private game leaves the phone, apart from the copy of the library that only the user can read. */
    fun setSecret(entry: GameEntry, on: Boolean) = run {
        val undo = reversible(entry.game.id, if (on) tr("Made private") else tr("No longer private")) { library.setSecret(entry.game.id, on) }
        outbox.send(Message(if (on) tr("Only you see {1} now", entry.game.title) else tr("{1} is no longer private", entry.game.title), undo))
    }

    /** [facts] holds what goes with the copy: its price, condition or subscription. */
    fun setCopy(gameId: Long, platform: String, ownership: Ownership?, facts: Game, more: List<GameCopy> = emptyList()) = run {
        noted(gameId, tr("Your copy changed"), "copy") {
            library.setCopy(gameId, platform, ownership, more)
            library.setCollection(gameId) { it.copy(paid = facts.paid, condition = facts.condition, edition = facts.edition.trim(), lentTo = facts.lentTo.trim(), service = facts.service, leavesOn = facts.leavesOn) }
        }
    }

    /** Time that is still running belongs to the game before it moves on. */
    private suspend fun settleTimer(gameId: Long) { if (settings.values.first().timer?.gameId == gameId) PlayTimer.stop(graph) }

    /** Saves quietly, for when the app is left in the middle of a sentence. */
    fun keepReview(gameId: Long, text: String) = run { noted(gameId, tr("Review saved"), "review") { library.review(gameId, text) } }

    /** Saves on the way out. Undo goes back to [before] and [scored], what stood there when the page opened. */
    fun review(gameId: Long, text: String, before: String, scored: Int?) = run {
        val said = if (text.isBlank()) tr("Review removed") else tr("Review saved")
        if (text.trim() != before) noted(gameId, said, "review") { library.review(gameId, text) }
        val game = library.entry(gameId)?.game ?: return@run
        if (text.trim() != before || game.tenths != scored) outbox.send(Message(if (text.trim() != before) said else game.tenths?.let { tr("{1} now has {2}", game.title, score(it)) } ?: tr("Score removed")) {
            noted(gameId, tr("Review put back"), "review") { library.review(gameId, before); library.rate(gameId, scored) }
        })
    }

    fun start(gameId: Long, platform: String) = run {
        remember(platform)
        outbox.send(Message(tr("Playthrough started"), reversible(gameId, tr("Playthrough started")) { library.startPlaythrough(gameId, platform.trim()) }))
    }

    fun log(gameId: Long, playedOn: Long, minutes: Int, note: String, photos: List<String>, feel: Feel? = null) = run {
        outbox.send(Message(tr("Session logged"), reversible(gameId, tr("Session logged, {1}", exactly(minutes))) { library.logSession(gameId, playedOn, minutes, note, photos, feel = feel) }))
    }

    /** Notes by day, for time that Steam, Xbox or the phone counts. */
    fun note(gameId: Long, notes: Map<Long, Said>, source: String) = run {
        noted(gameId, tr("Note saved")) { notes.forEach { (on, said) -> library.noteOn(gameId, on, said.words, said.photos, source, said.feel) } }
        outbox.send(Message(tr("Note saved")))
    }

    /** Saves an entry, and gives [away] some of its minutes to another day. */
    fun split(gameId: Long, session: Session, away: Pair<Long, Int>) = run {
        outbox.send(Message(tr("Split over 2 days"), reversible(gameId, tr("Entry split over 2 days")) {
            library.updateSession(session)
            library.split(session, mapOf(session.playedOn to session.minutes - away.second, away))
        }))
    }

    /** Looks for time played just now, so that a note finds its day. */
    fun recount(source: String) = run {
        val saved = settings.values.first()
        fun stale(at: Long) = System.currentTimeMillis() - at > 5 * 60_000L
        if (source == FROM_STEAM && stale(saved.steamSyncedAt)) sync(quiet = true)
        if (source == FROM_XBOX && stale(saved.xboxSyncedAt)) xbox(quiet = true)
        if (source == FROM_PHONE) graph.sync.phone()
    }

    /** One tap: played today, for as long as this. */
    fun logNow(entry: GameEntry, minutes: Int) = run {
        val undo = reversible(entry.game.id, tr("Session logged, {1}", exactly(minutes))) { library.logSession(entry.game.id, LocalDate.now().toEpochDay(), minutes, "") }
        outbox.send(Message(tr("{1} logged today", exactly(minutes)), undo))
    }

    fun update(gameId: Long, session: Session) = run { noted(gameId, tr("Session changed")) { library.updateSession(session) } }

    fun update(playthrough: Playthrough) = run { noted(playthrough.gameId, tr("Playthrough changed")) { library.updatePlaythrough(playthrough) } }

    /** Finished today, until the page that follows says otherwise. */
    fun finish(gameId: Long) = run {
        settleTimer(gameId)
        // The score can still change on that page, so others see it once it is closed.
        social.writing(gameId, true)
        val undo = reversible(gameId, tr("Moved to Finished"), whole = true) { library.endCurrent(gameId, PlayState.FINISHED, LocalDate.now().toEpochDay()) }
        // Its page comes first, and the line with the way back follows it.
        finished.value = gameId; finished.first { it == null }
        outbox.send(Message(tr("Moved to Finished"), undo))
    }

    /** When the last time through ended. */
    fun finishedOn(gameId: Long, on: Long?, rough: Rough?) = run {
        val last = library.entry(gameId)?.playthroughs?.map { it.playthrough }?.filter { it.state == PlayState.FINISHED }?.maxByOrNull { it.id } ?: return@run
        noted(gameId, tr("Finish date changed"), "ended") { library.updatePlaythrough(last.copy(endedOn = on, rough = rough)) }
    }

    /** Finished on a day that an achievement gave away. */
    fun endedThen(entry: GameEntry, on: Long) = run {
        outbox.send(Message(tr("Moved to Finished"), reversible(entry.game.id, tr("Moved to Finished"), whole = true) { library.endCurrent(entry.game.id, PlayState.FINISHED, on) }))
    }

    /** An offer that is not made again. */
    fun wave(offer: String) = run { settings.wave(offer) }

    fun drop(gameId: Long, endedOn: Long, reason: DropReason? = null) = run {
        settleTimer(gameId)
        outbox.send(Message(tr("Moved to Dropped"), reversible(gameId, tr("Moved to Dropped"), whole = true) {
            library.endCurrent(gameId, PlayState.DROPPED, endedOn)
            library.setDropReason(gameId, reason)
        }))
    }

    fun moveTo(gameId: Long, shelf: Shelf) = run {
        settleTimer(gameId)
        val text = tr("Moved to {1}", shelf.label)
        outbox.send(Message(text, reversible(gameId, text) { library.moveTo(gameId, shelf) }))
    }

    // Timer

    fun startTimer(gameId: Long) = run { PlayTimer.start(graph, gameId) }

    fun pauseTimer() = run { PlayTimer.pause(graph) }

    /** Logs what the timer says, with the note, and ends it. [minutes] is what the user made of it. */
    fun logTimer(gameId: Long, playedOn: Long, minutes: Int, note: String, photos: List<String>, feel: Feel? = null) = run {
        val undo = reversible(gameId, tr("Session logged, {1}", exactly(minutes))) { library.logSession(gameId, playedOn, minutes, note, photos, feel = feel) }
        PlayTimer.clear(graph)
        outbox.send(Message(tr("Session logged"), undo))
    }

    /** Throws the time away, with a way back. */
    fun dropTimer() = run {
        val was = settings.values.first().timer ?: return@run
        PlayTimer.clear(graph)
        outbox.send(Message(tr("Timer cleared")) { settings.setTimer(was); PlayTimer.show(graph) })
    }

    // How it is played, the queue and the checklist

    fun setMode(gameId: Long, mode: Mode?) = run { noted(gameId, mode?.let { tr("Marked as {1}", it.label.within()) } ?: tr("Marked as playing"), "mode") { library.setMode(gameId, mode) } }

    fun setDropReason(gameId: Long, reason: DropReason?) = run { noted(gameId, tr("Reason for dropping changed"), "reason") { library.setDropReason(gameId, reason) } }

    fun queue(gameId: Long, on: Boolean) = run {
        val said = if (on) tr("Added to Up next") else tr("Taken out of Up next")
        outbox.send(Message(said, undoable(gameId, title(gameId), said) { library.queue(gameId, on) }))
    }

    fun queue(ids: List<Long>) = run { library.queue(ids) }

    fun addStep(step: Step) = run { noted(step.gameId, tr("Checklist: {1} added", step.text.trim())) { library.addStep(step) } }

    fun setDone(step: Step, done: Boolean) = run { noted(step.gameId, if (done) tr("Checklist: {1} done", step.text) else tr("Checklist: {1} not done", step.text), "step ${step.id}") { library.setDone(step, done) } }

    fun update(step: Step) = run { noted(step.gameId, tr("Checklist: {1} changed", step.text), "step ${step.id}") { library.updateStep(step) } }

    fun delete(step: Step) = run { outbox.send(Message(tr("{1} removed", step.text), undoable(step.gameId, title(step.gameId), tr("Checklist: {1} removed", step.text)) { library.deleteStep(step) })) }

    // Collection, scores and awards

    fun edit(gameId: Long, change: (Game) -> Game) = run { noted(gameId, tr("Details changed"), "details") { library.setCollection(gameId, change) } }

    fun setParts(gameId: Long, story: Int?, play: Int?, art: Int?, sound: Int?) = run { noted(gameId, tr("Scores by part changed"), "parts") { library.setParts(gameId, story, play, art, sound) } }

    fun setFeel(gameId: Long, moods: Collection<String>, pace: Pace?) = run { noted(gameId, tr("Mood and pace changed"), "feel") { library.setFeel(gameId, moods, pace) } }

    fun setParent(gameId: Long, parentId: Long?) = run { noted(gameId, if (parentId == null) tr("Stands on its own again") else tr("Filed under another game"), whole = true) { library.setParent(gameId, parentId) } }

    fun award(year: Int, kind: AwardKind, gameId: Long?) = run { several(gameId?.let { title(it) } ?: "$year", (if (kind == AwardKind.GAME) "${kind.label} $year" else tr("{1} of {2}", kind.label, year)).let { if (gameId == null) tr("{1} taken back", it) else tr("{1} given", it) }) { library.award(year, kind, gameId) } }

    fun save(challenge: Challenge) = run { library.save(challenge) }

    fun delete(challenge: Challenge) = run { outbox.send(Message(tr("Goal removed"), undoable(null, "${challenge.year}", tr("Goal removed")) { library.delete(challenge) })) }

    // Sales

    fun setAskAfter(on: Boolean) = run { settings.setAskAfter(on) }

    fun setSales(on: Boolean) = run {
        settings.setSales(on)
        if (on) { graph.sync.prices(); Reminder.news(graph) }
    }

    // Xbox

    private val xboxNow = MutableStateFlow(LinkState<XboxGame>())
    val xbox = xboxNow.asStateFlow()


    fun connectXbox(key: String) = run {
        xboxNow.value = LinkState(busy = true)
        try {
            val titles = graph.xbox.titles(key)
            settings.setXbox(key, titles.player)
            xbox(quiet = false)
        } catch (e: LinkException) {
            xboxNow.value = LinkState(problem = e.problem)
        }
    }

    fun syncXbox() = run { xbox(quiet = false) }

    fun loadXbox() { if (xboxNow.value.games == null && !xboxNow.value.busy) syncXbox() }

    fun disconnectXbox() = run { settings.setXbox("", ""); xboxNow.value = LinkState() }

    private suspend fun xbox(quiet: Boolean) {
        xboxNow.value = xboxNow.value.copy(busy = true, problem = null)
        try {
            val read = graph.sync.xbox()
            xboxNow.value = LinkState(games = read?.games)
            if (read == null) return
            if (read.updated > 0) outbox.send(Message(tr("Play time added for {1} from Xbox", games(read.updated))))
            else if (!quiet) outbox.send(Message(tr("Xbox is up to date")))
        } catch (e: LinkException) {
            xboxNow.value = xboxNow.value.copy(busy = false, problem = e.problem)
        } finally {
            xboxNow.value = xboxNow.value.copy(busy = false)
        }
    }

    fun addFromXbox(picked: List<XboxGame>) = run {
        outbox.send(Message(tr("Reading hours from Xbox")))
        var undo: suspend () -> Unit = {}
        val without = graph.sync.addFromXbox(picked) { add -> undo = imported(games(picked.size), tr("Added from Xbox"), add).second }
        outbox.send(Message(if (without == 0) tr("{1} added", games(picked.size)) else tr("{1} added. Hours for {2} come with the next sync", games(picked.size), without), undo))
        graph.sync.details()
        graph.lookups.fillAll()
    }

    fun setRelease(gameId: Long, on: Long?, remind: Boolean) = run { noted(gameId, tr("Release day changed"), "release") { library.setRelease(gameId, on, remind) } }

    /** A reminder was wanted and Android will not show it. */
    fun tellBlocked() = run {
        outbox.send(Message(tr("Allow notifications for Backlit in the phone's settings")))
    }

    fun delete(gameId: Long, session: Session) = run { outbox.send(Message(tr("Session deleted"), undoable(gameId, title(gameId), tr("Session deleted, {1}", exactly(session.minutes))) { library.deleteSession(session) })) }

    fun deletePlaythrough(gameId: Long, id: Long) = run { outbox.send(Message(tr("Playthrough deleted"), undoable(gameId, title(gameId), tr("Playthrough deleted")) { library.deletePlaythrough(id) })) }

    fun deleteGame(entry: GameEntry) = run {
        // Time that is running goes into its log first, so that Undo brings it back as well.
        settleTimer(entry.game.id)
        outbox.send(Message(tr("{1} deleted", entry.game.title), undoable(entry.game.id, entry.game.title, tr("Deleted")) { library.deleteGame(entry.game.id) }))
    }

    // Several games at once

    private val chosenNow = MutableStateFlow<Set<Long>?>(null)
    /** Games picked out in the library, or null while a tap opens a game. */
    val chosen = chosenNow.asStateFlow()

    fun choose(ids: Set<Long>?) { chosenNow.value = ids }

    fun moveAll(ids: Set<Long>, shelf: Shelf) = run {
        if (shelf != Shelf.PLAYING) ids.forEach { settleTimer(it) }
        val undo = undoable(null, games(ids.size), tr("Moved to {1}", shelf.label)) { library.moveAll(ids, shelf) }
        outbox.send(Message(tr("{1} moved to {2}", games(ids.size), shelf.label), undo))
    }

    fun setListsAll(ids: Set<Long>, on: Set<String>, off: Set<String>) = run {
        outbox.send(Message(tr("Lists saved for {1}", games(ids.size)), undoable(null, games(ids.size), tr("Lists changed")) { library.setListsAll(ids, on, off) }))
    }

    /** What is null stays as it is on each game. */
    fun setCopyAll(ids: Set<Long>, platform: String?, ownership: Ownership?) = run {
        if (platform != null) remember(platform)
        outbox.send(Message(tr("Copy saved for {1}", games(ids.size)), undoable(null, games(ids.size), tr("Copy changed")) { library.setCopyAll(ids, platform, ownership) }))
    }

    /** Puts an entry that could be of any of several days on [day]. */
    fun settle(gameId: Long, session: Session, day: Long) = run {
        outbox.send(Message(tr("Entry put on its day"), reversible(gameId, tr("Entry put on its day")) { library.updateSession(session.copy(playedOn = day, since = null)) }))
    }

    fun deleteAll(ids: Set<Long>) = run { ids.forEach { settleTimer(it) }; outbox.send(Message(tr("{1} deleted", games(ids.size)), undoable(null, games(ids.size), tr("Deleted")) { library.deleteAll(ids) })) }

    fun undo(message: Message) = run { message.undo?.invoke() }

    suspend fun importPhotos(uris: List<Uri>): List<String> {
        val saved = uris.mapNotNull { covers.importPhoto(it) }
        if (saved.size < uris.size) outbox.send(Message(trn(uris.size, "That picture could not be opened", "{1} of {n} pictures could not be opened", uris.size - saved.size)))
        return saved
    }

    suspend fun importCover(uri: Uri): String? = covers.import(uri).also {
        if (it == null) outbox.send(Message(tr("That image could not be opened")))
    }

    // Steam

    private val steamNow = MutableStateFlow(SteamState())
    val steam = steamNow.asStateFlow()

    private val phoneNow = MutableStateFlow(PhoneState())
    val phone = phoneNow.asStateFlow()

    /** A game the widget asked to log, until the screen has opened its sheet. */
    val logRequest = MutableStateFlow<Long?>(null)

    /** A game a reminder is about, until its page is open. */
    val openRequest = MutableStateFlow<Long?>(null)

    /** Whether the library should show every game from the best score to the worst. */
    val rankingRequest = MutableStateFlow(false)
    fun showRanking() { setOrder("RATING"); rankingRequest.value = true }
    val linkRequest = MutableStateFlow<app.backlit.social.Way?>(null)

    /** A title to search for, until the search is open. */
    val findRequest = MutableStateFlow<String?>(null)

    /** Whether what others did is to be shown, as a notification was tapped. */
    val activityRequest = MutableStateFlow(false)

    /** A month whose recap a notification is about, such as "2026-11", until it is open. */
    val recapRequest = MutableStateFlow<String?>(null)
    /** The year and month the statistics turn to next. 0 is the whole year. */
    val period = MutableStateFlow<Pair<Int, Int>?>(null)

    /** The games of the list a page was opened from, in order. Swiping on the page follows it. */
    var around: List<Long> = emptyList()

    /** The list that is being made into a picture: its name, and the games as they were sorted. */
    var sharing: Pair<String, List<Long>> = "" to emptyList()

    init {
        run {
            library.entries.map { all -> all.filter { it.game.shelf == Shelf.PLAYING }.take(4) }.distinctUntilChanged().collect { PlayTimer.show(graph); Shortcuts.refresh(graph, it) }
        }
        run {
            // What the smaller widgets show. The one with the current game follows it above.
            combine(library.entries, settings.values) { all, saved ->
                val today = LocalDate.now()
                listOf(Releases(all, today.toEpochDay()).next?.game?.let { it.id to it.releasedOn }, all.upNext().firstOrNull()?.game?.id, YearReview(all, today.year).finishes, saved.goal,
                    saved.widgets.values.toSet().mapNotNull { id -> all.find { it.game.id == id } }.map { listOf(it.game.id, it.game.title, it.current?.minutes, it.game.coverUrl, it.game.coverFile) })
            }.flowOn(Dispatchers.Default).distinctUntilChanged().collect { HomeWidget.refresh(graph) }
        }
        run {
            library.entries.map { all -> all.filter { it.game.remind }.map { it.game.id to it.game.releasedOn }.toSet() }.distinctUntilChanged().collect { Reminder.run(graph) }
        }
        run {
            combine(library.entries, settings.values, graph.social.state.map { it.keeps to it.signedIn }.distinctUntilChanged()) { all, saved, (keeps, joined) ->
                keeps || joined && saved.replies || saved.steamConnected || saved.xboxConnected || saved.backupFolder.isNotEmpty() || saved.backupFile.isNotEmpty() || all.any { it.game.phonePackage != null || saved.monthly && it.minutes > 0 || it.game.shelf == Shelf.WISHLIST || it.game.leavesOn != null }
            }.distinctUntilChanged().collect { DailyJob.schedule(graph, it) }
        }
        run { settings.values.map { it.updates && updates }.distinctUntilChanged().collect { UpdateJob.schedule(graph, it) } }
        run { settings.values.map { it.steamConnected || it.xboxConnected }.distinctUntilChanged().collect { TimeJob.schedule(graph, it) } }
        run { settings.keepGoal() }
        run {
            withContext(Dispatchers.IO) {
                library.dropLost({ covers.has(it) }) { graph.vault.pictures() }
                library.all().map { it.game }.filter { it.iconFile == null && it.coverFile != null }.forEach { game ->
                    val old = covers.iconInTile(game.coverFile!!) ?: return@forEach
                    library.setIcon(game.id, covers.saveIcon(game.phonePackage?.let(graph.phone::icon) ?: old))
                }
            }
            withContext(Dispatchers.IO) { covers.prune(library.all().flatMap { listOfNotNull(it.game.coverFile, it.game.iconFile) + it.photoFiles }.toSet() + library.history.files()) }
        }
    }

    // Newer versions of Backlit

    val updates get() = graph.updater.on
    val update get() = graph.updater.state
    fun updateNeedsTap(saved: Preferences) = graph.updater.needsTap(saved)
    fun setUpdates(on: Boolean) = run { settings.setUpdates(on); if (on) lookForUpdate() }
    fun installUpdate() = run { graph.updater.installNow() }
    /** Whether an older version was here before this one. */
    val updated get() = graph.updated
    fun newsSeen() = run { settings.setNewsSeen(BuildConfig.VERSION_NAME) }
    fun updateLater(version: String) = run { settings.setUpdateLater(version) }

    fun checkForUpdate() = run {
        if (graph.updater.check() == Updater.Answer.SILENT) outbox.send(Message(tr("GitHub did not answer. Try again later")))
    }

    private suspend fun lookForUpdate() {
        graph.updater.load()
        val saved = settings.values.first()
        if (saved.updates && System.currentTimeMillis() - saved.updateCheckedAt > UPDATE_EVERY) graph.updater.check()
        // Left while it was loading.
        if (graph.updater.state.value.ready != null && graph.shown == 0) UpdateJob.left(graph)
    }

    private val pullingNow = MutableStateFlow(false)
    val pulling = pullingNow.asStateFlow()

    /** Home was pulled down: hours and prices, what others shared, and with it a new version of Backlit. */
    fun refreshHome() {
        // With an account the feed shows how far it is. Without one, Home is made of the games alone.
        social.refresh(force = true)
        run {
            val saved = settings.values.first()
            pullingNow.value = true
            try {
                withTimeoutOrNull(20_000) { coroutineScope {
                    // Any shorter, and the turning ring would miss that it began.
                    launch { delay(600) }
                    launch { val gained = graph.sync.phone(); if (gained > 0) outbox.send(Message(tr("Play time added for {1} on this phone", games(gained)))) }
                    if (saved.steamConnected) launch { sync(quiet = true) }
                    if (saved.xboxConnected) launch { xbox(quiet = true) }
                } }
            } finally { pullingNow.value = false }
            graph.sync.feats(); graph.sync.releases(); graph.sync.prices()
        }
        run {
            val saved = settings.values.first()
            val before = update.value
            if (!updates || !saved.updates || before.busy || System.currentTimeMillis() - saved.updateCheckedAt <= UPDATE_PULLED) return@run
            graph.updater.check()
            val version = update.value.ready?.takeIf { it != before.ready } ?: return@run
            // Where Android asks first, Home has a card for it.
            if (!updateNeedsTap(saved)) outbox.send(Message(tr("Backlit {1} is now available", version), { graph.updater.installNow() }, tr("Install now")))
        }
    }

    /** Runs each time the app comes to the front. */
    fun onOpen() = run {
        if (updates) run { lookForUpdate() }
        phoneNow.value = phoneNow.value.copy(allowed = graph.phone.allowed(), links = graph.phone.links())
        val gained = graph.sync.phone()
        if (gained > 0) outbox.send(Message(tr("Play time added for {1} on this phone", games(gained))))
        val saved = settings.values.first()
        if (saved.steamConnected && System.currentTimeMillis() - saved.steamSyncedAt > SYNC_EVERY) sync(quiet = true)
        if (saved.xboxConnected && System.currentTimeMillis() - saved.xboxSyncedAt > SYNC_EVERY) xbox(quiet = true)
        graph.autoBackup.runIfDue()
        graph.lookups.boxes()
        graph.sync.feats()
        graph.sync.details()
        graph.sync.releases()
        run { graph.sync.prices(); Reminder.news(graph) }
        this@BacklitViewModel.social.refresh()
        graph.lookups.covers()
        run { graph.lookups.gather() }
        graph.lookups.fillAll()
    }

    // The tour

    /** Null when Steam's store cannot be reached. */
    suspend fun find(title: String): List<Picked>? = try { graph.search.games(title).all.map { it.game.let { g -> Picked(g.title, g.year, g.coverUrl, storeId = g.steamAppId ?: g.priceId) } } } catch (e: IOException) { null } catch (e: RawgException) { null } catch (e: LookupException) { null }

    /** [notPlaying] were marked as being played and are not. With [rest], everything else on Steam comes along too. */
    fun endTour(finished: List<Picked>, playing: List<Picked>, notPlaying: List<Picked>, rest: Boolean) = run {
        val picked = (finished + playing).mapNotNull { it.appId }.toSet()
        val before = library.all().size
        val (_, undo) = imported(tr("Your games"), tr("Added on the tour")) {
            library.addFromSteam(steamNow.value.owned.orEmpty().filter { rest || it.appId in picked })
            val ids = library.all().mapNotNull { e -> e.game.steamAppId?.let { it to e.game.id } }.toMap()
            fun placed(pick: Picked) = pick.copy(gameId = pick.gameId ?: ids[pick.appId])
            library.addPicked(finished.map(::placed), playing.map(::placed), notPlaying.mapNotNull { placed(it).gameId }.toSet())
        }
        val more = library.all().size - before
        if (more > 0) outbox.send(Message(tr("{1} added", games(more)), undo))
        settings.greet(new = true)
        graph.lookups.boxes()
        graph.sync.details()
        graph.lookups.covers()
        run { graph.lookups.gather() }
        graph.lookups.fillAll()
    }

    // Phone games

    fun loadPhone() = run {
        phoneNow.value = phoneNow.value.copy(apps = withContext(Dispatchers.IO) { graph.phone.apps() })
    }

    fun addFromPhone(packages: Set<String>) = run {
        val picked = phoneNow.value.apps.orEmpty().filter { it.packageName in packages }
        val games = withContext(Dispatchers.IO) {
            picked.map { PhoneGame(it.packageName, it.title, it.minutes, it.lastPlayed, it.icon?.let(covers::saveIcon)) }
        }
        var undo: suspend () -> Unit = {}
        graph.sync.addFromPhone(games) { add -> undo = imported(games(picked.size), tr("Added from this phone"), add).second }
        outbox.send(Message(tr("{1} added", games(picked.size)), undo))
        graph.sync.details()
        graph.lookups.fillAll()
    }

    fun stopPhone(gameId: Long) = run {
        library.entry(gameId)?.let { library.update(it.game.copy(phonePackage = null)) }
        outbox.send(Message(tr("Play time on this phone is no longer counted")))
    }

    fun connectSteam(key: String, profile: String) = run {
        steamNow.value = SteamState(busy = true)
        try {
            val id = graph.steam.resolve(profile, key)
            graph.steam.owned(id, key)
            settings.connectSteam(key, id)
        } catch (e: SteamException) {
            steamNow.value = SteamState(problem = e.problem)
            return@run
        }
        sync(quiet = false)
    }

    fun disconnectSteam() = run {
        settings.disconnectSteam()
        steamNow.value = SteamState()
    }

    fun syncSteam() = run { sync(quiet = false) }

    /** Fetches the owned games for the picker, unless a recent sync already did. */
    fun loadSteam() { if (steamNow.value.owned == null && !steamNow.value.busy) syncSteam() }

    fun addFromSteam(games: List<SteamGame>) = run {
        val (_, undo) = imported(games(games.size), tr("Added from Steam")) { library.addFromSteam(games) }
        outbox.send(Message(tr("{1} added", games(games.size)), undo))
        graph.sync.details()
        graph.lookups.fillAll()
    }

    private val wishesNow = MutableStateFlow(LinkState<StoreGame>())
    /** The user's wishlist on Steam, without what is in the library already. */
    val wishes = wishesNow.asStateFlow()

    fun loadWishes() = run {
        if (wishesNow.value.busy) return@run
        wishesNow.value = LinkState(busy = true)
        wishesNow.value = try {
            val all = graph.steam.wishlist(settings.values.first().steamId).map { it.appId }
            val names = if (all.isEmpty()) emptyMap() else graph.steam.names(all)
            LinkState(games = all.mapNotNull { id -> names[id]?.let { StoreGame(it, null, id) } })
        } catch (e: SteamException) {
            LinkState(problem = when (e.problem) { SteamProblem.LIMIT -> LinkProblem.LIMIT; SteamProblem.OFFLINE -> LinkProblem.OFFLINE; else -> LinkProblem.SERVER })
        }
    }

    fun addWishes(picked: List<StoreGame>) = run {
        val (added, undo) = imported(games(picked.size), tr("Added to your wishlist")) { library.addWishes(picked) }
        outbox.send(Message(tr("{1} added to your wishlist", games(added)), undo.takeIf { added > 0 }))
        graph.sync.details()
        graph.lookups.fillAll()
        run { graph.sync.prices() }
    }

    private suspend fun sync(quiet: Boolean) {
        steamNow.value = steamNow.value.copy(busy = true, problem = null)
        try {
            val read = graph.sync.steam()
            steamNow.value = SteamState(owned = read?.owned)
            if (read == null) return
            if (read.updated > 0) outbox.send(Message(tr("Play time added for {1} from Steam", games(read.updated))))
            else if (!quiet) outbox.send(Message(tr("Steam is up to date")))
        } catch (e: SteamException) {
            steamNow.value = steamNow.value.copy(busy = false, problem = e.problem)
        } finally {
            // A refresh that took too long stops here, and the next one has to be able to start.
            steamNow.value = steamNow.value.copy(busy = false)
        }
    }

    // Sorting and lists

    private val sortedNow = MutableStateFlow(emptyList<suspend () -> Unit>())
    val sorted = sortedNow.asStateFlow()

    fun sort(gameId: Long, shelf: Shelf, endedOn: Long?, tenths: Int?, rough: Rough? = null) = run {
        sortedNow.value += undoable(gameId, title(gameId), tr("Sorted into {1}", shelf.label)) { library.sort(gameId, shelf, endedOn, tenths, rough) }
    }

    fun undoSort() = run {
        val last = sortedNow.value.lastOrNull() ?: return@run
        sortedNow.value = sortedNow.value.dropLast(1)
        last()
    }

    /** Going back over old decisions stops when the screen closes, as the games may have changed since. */
    fun endSort() { sortedNow.value = emptyList() }

    fun setLists(gameId: Long, names: List<String>) = run { noted(gameId, tr("Lists changed"), "lists") { library.setLists(gameId, names) } }

    // Settings

    fun setShown(extra: Extra, shown: Boolean) = run { settings.setShown(extra, shown) }

    fun setKey(key: String) = run {
        settings.setRawgKey(key)
        graph.lookups.forget()
        if (key.isNotBlank()) library.askAgainAboutUnknown()
        graph.sync.details()
        run { graph.lookups.gather() }
        graph.lookups.fillAll()
    }

    fun setGridKey(key: String) = run {
        settings.setGridKey(key)
        graph.lookups.covers()
    }

    /** Null when the key works. */
    suspend fun checkGridKey(key: String): RawgProblem? = try {
        graph.gridDb.check(key)
        null
    } catch (e: IOException) {
        if ((e as? LookupException)?.refused == true) RawgProblem.KEY_REFUSED else RawgProblem.OFFLINE
    }

    fun setReplies(on: Boolean) = run { settings.setReplies(on) }
    fun setMonthly(on: Boolean) = run { settings.setMonthly(on) }

    fun setIgdb(id: String, secret: String) = run {
        settings.setIgdb(id, secret)
        graph.lookups.forget()
        graph.lookups.gather()
    }

    /** Null when the key works. */
    suspend fun checkIgdb(id: String, secret: String): RawgProblem? = try {
        graph.igdb.check(id, secret)
        null
    } catch (e: IOException) {
        if ((e as? LookupException)?.refused == true) RawgProblem.KEY_REFUSED else RawgProblem.OFFLINE
    }

    fun setGoal(games: Int, year: Int = LocalDate.now().year) = run { settings.setGoal(games, year) }

    fun deleteLibrary() = run {
        endSort()
        // What is in an account that is not in use here stays there. It was not what the user was looking at.
        graph.vault.emptied { outbox.send(Message(tr("Library deleted"), library.deleteAll())) }
    }

    fun emptyBacklog() = run {
        endSort()
        outbox.send(Message(tr("Backlog removed"), undoable(null, tr("Backlog"), tr("All its games deleted")) { library.deleteShelf(Shelf.BACKLOG) }))
    }

    fun backupAsked() = run { settings.setBackupAsked() }

    // The library in the user's account
    fun keepLibrary() { val people = social.state.value; keepAsked(); social.join(people.me?.handle?.ifEmpty { null } ?: people.known.me) }
    fun keepAsked() = run { settings.setKeepAsked() }
    fun addToAccount() { graph.vault.add() }
    fun leaveOutOfAccount() { graph.vault.decline() }

    /** What was written down when the app closed by itself, or null. */
    private val crashNow = MutableStateFlow(Crash.last(graph))
    val crash = crashNow.asStateFlow()

    fun dropCrash() { Crash.forget(graph); crashNow.value = null }

    fun sendCrash() = run {
        val text = crashNow.value ?: return@run
        if (send("backlit-problem.txt", "text/plain") { it.write(text.toByteArray()); true }) dropCrash()
    }

    /** Files already written stay where they are. */
    fun stopBackups() = run { settings.setBackupFolder("") }

    fun share(image: Bitmap, name: String) = run {
        val saved = send("backlit-$name.png", "image/png") { image.copy(Bitmap.Config.ARGB_8888, false).compress(Bitmap.CompressFormat.PNG, 100, it) }
        if (!saved) outbox.send(Message(tr("The image could not be saved")))
    }

    /** Writes a file and lets the user choose the app it goes to. False when it could not be written. */
    private suspend fun send(name: String, type: String, write: (java.io.OutputStream) -> Boolean): Boolean {
        val uri = withContext(Dispatchers.IO) {
            try {
                val file = File(File(graph.cacheDir, "share").apply { mkdirs() }, name)
                file.outputStream().use(write)
                FileProvider.getUriForFile(graph, "app.backlit.files", file)
            } catch (e: IOException) {
                null
            }
        } ?: return false
        val send = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, uri)
        graph.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
        return true
    }

    fun setTheme(theme: ThemeChoice) = run { settings.setTheme(theme) }
    fun setView(view: LibraryView) = run { settings.setView(view) }

    fun setOrder(order: String) = run { settings.setOrder(order) }
    /** Someone who has held or pushed a game aside needs no hint about it. */
    fun handled() { if (state.value?.preferences?.handled == false) run { settings.setHandled() } }
    fun welcome() = run { settings.greet(library.all().isEmpty()) }
    fun setMoves(on: Boolean) = run { settings.setMoves(on) }

    /** Null when the key works. */
    suspend fun checkKey(key: String): RawgProblem? = try {
        graph.rawg.search("tetris", key, pageSize = 1)
        null
    } catch (e: RawgException) {
        e.problem
    }

    /** Keeps writing to one file the user has just made, in Google Drive or elsewhere. */
    fun backUpToFile(file: Uri) = run {
        try {
            graph.contentResolver.takePersistableUriPermission(file, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        } catch (e: SecurityException) {
            outbox.send(Message(tr("That app does not let Backlit keep writing to the file. Choose another place")))
            return@run
        }
        settings.setBackupFile(file.toString())
        graph.autoBackup.runFile()
        outbox.send(Message(if (settings.values.first().fileFailed) tr("The file could not be written. Choose another place") else tr("Weekly backup to this file is on")))
    }

    fun stopFile() = run { settings.setBackupFile("") }

    fun exportTable(to: Uri) = run {
        val saved = filed { graph.exporting.withLock { graph.contentResolver.openOutputStream(to, "wt")?.bufferedWriter()?.use { Csv.write(library.all(), it) } } } != null
        outbox.send(Message(if (saved) tr("Spreadsheet saved") else tr("The file could not be written. Try another folder")))
    }

    /** Adds the games of a spreadsheet to the library. */
    fun importTable(from: Uri, then: () -> Unit = {}) = run {
        val rows = filed { graph.contentResolver.openInputStream(from)?.use { Csv.read(it.bufferedReader().readText()) } }
        if (rows == null) return@run outbox.send(Message(tr("No column with titles found. Save it as CSV with a first row of names, one of them Title")))
        val (added, undo) = imported(tr("Spreadsheet"), tr("Games added")) { library.addRows(rows) }
        val here = rows.size - added
        outbox.send(Message(listOfNotNull(tr("{1} added", games(added)), if (here > 0) tr("{1} already here", games(here)) else null).joinToString(", "), if (added > 0) undo else null))
        if (added > 0) then()
        graph.lookups.covers()
        graph.lookups.fillAll()
    }

    /** Something with a file that another app keeps. It may refuse that in any way it likes, and then there is nothing. */
    private suspend fun <T : Any> filed(block: suspend () -> T?): T? = withContext(Dispatchers.IO) {
        try { block() } catch (e: CancellationException) { throw e } catch (e: IOException) { null } catch (e: RuntimeException) { null }
    }

    fun export(to: Uri) = run {
        val saved = filed { graph.exporting.withLock { graph.contentResolver.openOutputStream(to, "wt")?.bufferedWriter()?.use { graph.backup.write(it) } } } != null
        outbox.send(Message(if (saved) tr("Library exported") else tr("The file could not be written. Try another folder")))
    }

    /** [then] runs when the library holds games afterwards. */
    fun import(from: Uri, then: () -> Unit = {}) = run {
        // With a damaged file the transaction rolls back, so the library is as it was.
        val found = filed { graph.contentResolver.openInputStream(from)?.use { graph.backup.open(it.bufferedReader()) } }
            ?: return@run outbox.send(Message(tr("That is not a Backlit export. Your library was not changed")))
        // What is here now only goes once the user has seen what comes.
        if (library.all().isEmpty()) takeIn(found, then) else offered.value = found
    }

    /** A file that waits for the user to say that it may take the place of the library. */
    val offered = MutableStateFlow<Backup.Found?>(null)

    fun takeIn(found: Backup.Found, then: () -> Unit = {}) = run {
        offered.value = null
        val undo = filed { graph.backup.take(found).also { settings.knownBefore() } } ?: return@run outbox.send(Message(tr("That could not be saved. Your phone may be full")))
        outbox.send(Message(trn(found.entries.size, "1 game imported", "{n} games imported"), undo))
        if (found.entries.isNotEmpty()) then()
    }

    private suspend fun remember(platform: String) {
        if (platform.isNotBlank()) settings.setLastPlatform(platform)
    }

    private fun games(count: Int) = trn(count, "1 game", "{n} games")

    private fun run(block: suspend CoroutineScope.() -> Unit) {
        viewModelScope.launch(full) { block() }
    }
}
