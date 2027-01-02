package app.backlit.social

import app.backlit.data.endDay
import app.backlit.data.PlayState
import app.backlit.data.Recap
import app.backlit.ui.longDay
import androidx.compose.foundation.layout.size
import app.backlit.data.told
import app.backlit.careful
import app.backlit.trn
import app.backlit.tr
import app.backlit.data.core
import app.backlit.data.favored
import app.backlit.data.rankOrder
import app.backlit.data.Returned
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.flowOn
import app.backlit.data.YearReview
import java.time.LocalDate
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import app.backlit.BacklitApp
import app.backlit.BuildConfig
import app.backlit.Message
import app.backlit.Reminder
import app.backlit.data.GameArt
import app.backlit.data.GameEntry
import app.backlit.data.Shelf
import app.backlit.data.artOf
import app.backlit.ui.score
import app.backlit.ui.hours
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import app.backlit.data.BannerArt

/** [opinions] are for games that are here without a score or a review, by their id. */
data class Missing(val games: List<Returned> = emptyList(), val opinions: Map<Long, Returned> = emptyMap()) { val none get() = games.isEmpty() && opinions.isEmpty() }

/** What the social screens do, with a word to the user when something went wrong. */
class SocialModel(private val graph: BacklitApp, scope: CoroutineScope, private val say: suspend (Message) -> Unit) {
    private val social = graph.social
    private val scope = scope + careful()
    val state = social.state
    /** Where others can get the app, or empty while it has no page. */
    val home = BuildConfig.SIGN_IN_PAGE.substringBeforeLast("/", "")

    private fun doing(block: suspend () -> Unit) = scope.launch { try { block() } catch (e: SocialException) { say(Message(wordsFor(e.trouble))) } }

    /** Comments that were begun, by the post they are for. */
    val unsent = mutableMapOf<String, String>()

    // Joining

    /** Opens the browser at Bluesky, where the user signs in. */
    fun join(handle: String?) = scope.launch {
        val page = social.join(handle) ?: return@launch
        val visit = Intent(Intent.ACTION_VIEW, Uri.parse(page)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { graph.startActivity(visit) } catch (e: android.content.ActivityNotFoundException) { say(Message(tr("There is no browser on this phone"))) }
    }

    fun arrive(answer: Uri) { answer.encodedQuery?.let { query -> scope.launch { arrive(query) } } }
    private suspend fun arrive(query: String) {
        lookingNow.value = true
        try {
            // Nothing new here means the library here is the one to go there.
            val fresh = !graph.vault.state.value.safe
            social.arrive(query, graph.settings.values.first().face)
            val back = graph.vault.sync(always = true) ?: 0
            if (fresh && back > 0) say(Message(trn(back, "1 game is back", "{n} games are back")))
            else if (fresh && graph.vault.state.value.safe) say(Message(tr("Signed in. Your library is saved")))
            // A banner from before the account goes along, like the picture.
            val banner = graph.settings.values.first().banner
            if (state.value.joined && banner != null && state.value.known.let { it.fronts[it.me]?.banner == null }) try { social.present(banner = portrait(banner)) } catch (e: SocialException) { }
        } finally { lookingNow.value = false }
        offer()
    }
    /** While the account is asked for the library, nothing is offered from anywhere else. */
    private val lookingNow = MutableStateFlow(false)
    /** Everything about the profile at once. It is kept on the phone, and with the account of whoever signed in, where others see it. Null leaves a thing alone. */
    fun present(face: String?, bio: String?, banner: Chosen?) = doing {
        if (state.value.joined) social.present(face, bio, banner?.let { portrait(it.art) })
        if (face != null) graph.settings.setFace(face)
        if (banner != null) graph.settings.setBanner(banner.art)
    }
    /** A banner that was chosen, where null is the best game again. */
    class Chosen(val art: BannerArt?)
    private suspend fun portrait(art: BannerArt?): Portrait {
        if (art == null) return Portrait()
        val game = graph.library.entries.first().find { it.game.title == art.title }?.game
        return Portrait(art.title, jpeg(art.art(graph.covers, game), 1200, 800, 84, whole = true) ?: throw SocialException(Trouble.OFFLINE), art.spot)
    }
    fun setEveryone(on: Boolean) = scope.launch { social.setEveryone(on) }
    fun forgetProblem() = social.forgetProblem()
    fun leave(erase: Boolean, then: () -> Unit) = doing {
        val me = state.value.known.me
        if (erase && me != null) graph.vault.forget(me) { social.leave(true) }
        // What was done last goes along, as nothing is sent afterwards.
        else { withTimeoutOrNull(10_000) { graph.vault.sync(look = false) }; social.leave(false) }
        then(); say(Message(if (erase) tr("Everything you shared in Backlit is deleted") else tr("Signed out of Bluesky")))
    }

    // Reading

    private var leaned: Pair<List<Any?>, Leaning>? = null
    /** Home's feed as it is shown, put together away from the screen. Null until that was done once. */
    val lines: StateFlow<List<Bundle>?> = combine(state, graph.library.entries) { people, entries ->
        // What the user cares about is looked at anew with each reading, or a post would move away under the finger that added its game.
        val key = listOf(people.known.me, people.known.readAt, entries.isEmpty())
        val leaning = leaned?.takeIf { it.first == key }?.second ?: Leaning(people.known.me, people.known.follows + people.known.near, entries.filter { it.game.shelf != Shelf.DROPPED }.map { core(it.game.title) }.toSet()).also { leaned = key to it }
        Parts(people.feed, leaning, people.known.everyone, people.known.cuts)
    }.distinctUntilChanged { a, b -> a.feed === b.feed && a.leaning === b.leaning && a.everyone == b.everyone }
        .map { p -> bundled(p.feed).let { if (p.everyone) arranged(it, p.leaning, p.cuts) else it } }.flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)
    private class Parts(val feed: List<Post>, val leaning: Leaning, val everyone: Boolean, val cuts: List<Long>)

    fun refresh(force: Boolean = false) = scope.launch {
        val copy = launch { graph.vault.sync(always = force); if (!lookingNow.value) graph.vault.state.value.let { if (it.on && it.safe && it.found && state.value.known.returning) social.returned() } }
        social.refresh(force); copy.join(); if (!lookingNow.value) offer(); if (state.value.signedIn) { settle(); keepUp(); along() }
    }
    /** The next page of everyone's shares. */
    fun more() = scope.launch { social.more() }
    suspend fun notice(post: Post) = social.notice(post)
    fun visit(did: String) = doing { social.visit(did) }
    fun open(post: Post) = doing { social.open(post) }
    suspend fun picture(name: String, by: String, friends: Boolean): File? = social.picture(name, by, friends)

    private val suggestedNow = MutableStateFlow<Suggestions?>(null)
    val suggested = suggestedNow.asStateFlow()
    fun suggest() { doing { suggestedNow.value = social.suggestions() }; doing { social.tasteAround() } }
    /** What people near the user score, for suggestions. */
    fun tastes() = doing { social.tasteAround() }
    /** Null when Bluesky did not answer. */
    suspend fun search(words: String): List<Found>? = try { social.search(words) } catch (e: SocialException) { null }

    // Doing

    /** Who is being followed or let go right now. */
    private val changingNow = MutableStateFlow(emptySet<String>())
    val changing = changingNow.asStateFlow()

    private fun changing(did: String, block: suspend () -> Unit) = doing { changingNow.value += did; try { block() } finally { changingNow.value -= did } }
    fun follow(person: Person) = changing(person.did) { social.follow(person) }
    fun unfollow(person: Person) = changing(person.did) { social.unfollow(person.did); say(Message(tr("You no longer follow {1}", person.short)) { social.follow(person) }) }
    fun block(person: Person) = doing { social.block(person.did); say(Message(tr("{1} is blocked", person.short)) { social.unblock(person.did) }) }
    fun unblock(did: String) = doing { social.unblock(did) }
    fun mute(person: Person) = doing { social.mute(person.did, true); say(Message(tr("{1}\u2019s posts stay off Home", person.short)) { social.mute(person.did, false) }) }
    fun unmute(did: String) = doing { social.mute(did, false) }
    fun muteGame(title: String) = doing { social.muteGame(title, true); say(Message(tr("Posts about {1} stay off Home", title)) { social.muteGame(title, false) }) }
    fun unmuteGame(title: String) = doing { social.muteGame(title, false) }
    fun save(list: Post, on: Boolean) = doing { social.save(list, on) }
    fun report(person: Person, reason: Reason, words: String, post: Post?) = doing { social.report(person.did, reason, words, post); say(Message(tr("Sent to Bluesky\u2019s moderators"))) }
    fun like(post: Post, on: Boolean) = doing { social.like(post, on) }
    fun vote(post: Post, choice: Int?) = doing { social.vote(post, choice) }
    fun like(reply: Reply, on: Boolean) = doing { social.like(reply, on) }
    fun reply(post: Post, text: String, to: Reply?, then: () -> Unit) = doing { social.reply(post, text, to); then() }
    fun edit(post: Post, words: String, spoilers: Boolean, then: () -> Unit) = doing { social.edit(post, words, spoilers); then(); say(Message(tr("Post changed"))) }
    fun looked() = scope.launch { Reminder.told(graph); social.looked() }

    /** Fetches a share that is not on this phone. False when there is none, which the user has been told by then. */
    suspend fun find(uri: String): Boolean = try { (social.find(uri) != null).also { if (!it) say(Message(tr("This post is not there any more"))) } } catch (e: SocialException) { say(Message(wordsFor(e.trouble))); false }

    fun linkTo(post: Post) = Way.to(home, post)
    fun linkTo(person: Person) = Way.to(home, person.did)
    fun wayOf(query: String?) = Way.read(query, social.client.share)
    fun send(link: String) = graph.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    fun remove(reply: Reply) = doing { social.remove(reply) }
    /** What the user shared about one game, in any place. */
    fun about(people: SocialState, title: String): List<Post> = people.known.let { k -> k.posts[k.me].orEmpty() }.filter { it.ofGame && it.about == core(title) }
    fun remove(posts: List<Post>) = doing { posts.forEach { social.remove(it) }; say(Message(trn(posts.size, "Post deleted", "{n} posts deleted"))) }
    fun remove(post: Post, then: () -> Unit = {}) = doing { social.remove(post); then(); say(Message(if (post.bluesky != null) tr("Deleted here and on Bluesky") else tr("Post deleted"))) }
    fun setAudience(audience: Audience) = social.setAudience(audience)

    fun invite() {
        val me = state.value.me ?: return
        send(tr("I share the games I play on Backlit. Follow me there as {1}.", me.at.ifEmpty { me.short }) + linkTo(me)?.let { " $it" }.orEmpty())
    }

    // Ratings

    /** Games whose review is being written. What others see waits until that is done. */
    private val writing = MutableStateFlow(emptySet<Long>())
    fun writing(gameId: Long, on: Boolean) = writing.update { if (on) it + gameId else it - gameId }
    private val turn = Mutex()

    init { scope.launch { graph.following = true; graph.vault.watch() } }
    init { scope.launch { state.map { it.known.me }.distinctUntilChanged().collectLatest { if (it != null) watch() } } }

    private fun said(entry: GameEntry) = entry.game.let { listOf(it.title, it.year, it.tenths, it.review.trim(), it.shelf, it.moods, it.pace) }
    private fun opinion(entry: GameEntry) = entry.game.tenths to entry.game.review.trim()
    private val none = null to ""

    /** Keeps shared ratings in step with the library. Only what changes from here on counts, so nothing old or brought in goes online by itself. */
    private suspend fun watch() = coroutineScope {
        launch {
            var before: Map<Long, GameEntry>? = null
            var library = graph.library.restored.value
            combine(graph.library.entries, graph.library.restored) { all, _ -> all }.collect { all ->
                val count = graph.library.restored.value
                // Another library is not a change of this one. Counting starts over once all of it is here.
                if (count % 2 == 1) { before = null; return@collect }
                if (count != library) { library = count; before = graph.library.all().associateBy { it.game.id }; return@collect }
                val prev = before
                before = all.associateBy { it.game.id }
                if (prev != null) compare(prev, all)
            }
        }
        launch { combine(state.map { it.signedIn to it.known.owed.keys }, writing, social.asked) { (on, owed), busy, asked -> (if (on) owed - busy else emptySet()) to asked }.distinctUntilChanged().collectLatest { (owed, _) -> if (owed.isNotEmpty()) { delay(SETTLES); scope.launch { settle() } } } }
    }

    private suspend fun compare(prev: Map<Long, GameEntry>, all: List<GameEntry>) {
        val owed = mutableMapOf<Long, Boolean>()
        val due = mutableMapOf<Long, Due>()
        val titles by lazy { all.mapTo(HashSet()) { core(it.game.title) } }
        for (e in all) {
            val old = prev[e.game.id] ?: continue
            if (old === e || e.game.secret || said(old) == said(e)) continue
            val shared = state.value.rated(old.game.title)
            val rates = state.value.known.rates
            val first = old.game.tenths == null && e.game.tenths != null && rates != null && rates != Seen.PHONE
            if (shared != null) {
                // A game that was added again knows nothing of what was shared about it. That is a gap here, and no reason to take anything back there.
                if (opinion(old) == none && (opinion(e) == none || opinion(e) == shared.tenths to shared.words)) continue
                val tenths = shared.tenths.takeIf { old.game.tenths == null && e.game.tenths == null }
                val words = shared.words.takeIf { it.isNotEmpty() && old.game.review.isBlank() && e.game.review.isBlank() }
                if (tenths != null || words != null) graph.library.adopt(e.game.id, tenths, words)
            }
            val renamed = shared != null && core(old.game.title) != core(e.game.title) && core(old.game.title) !in titles
            if (renamed) { due[e.game.id] = Due(if (shared!!.friends) Seen.FRIENDS else Seen.EVERYONE, shared.spoilers); doing { social.remove(shared) } }
            else if (first && shared == null && e.game.id !in state.value.known.due) due[e.game.id] = Due(rates!!)
            if (shared != null || first) owed[e.game.id] = first || renamed
        }
        if (owed.isNotEmpty()) { social.owe(owed, due); social.keepOwed() }
    }

    /** Brings online what changed on this phone. What does not get through waits for the next time. */
    private suspend fun settle() = turn.withLock {
        games@ for ((id, new) in state.value.known.owed) {
            if (id in writing.value) continue
            var entry = graph.library.entry(id)?.takeIf { !it.game.secret }
            var told = false
            var last: GameEntry? = null
            while (entry != null) {
                val first = new || state.value.known.owed[id] == true
                val now = state.value.rated(entry.game.title)
                val due = state.value.known.due[id]
                // Only the first time round. What changes on the way is part of the same post.
                val again = due?.again == true && !told
                val to = (due?.to ?: if (now != null) state.value.seen(entry.game.title) else state.value.known.rates.takeIf { first })?.takeIf { it != Seen.PHONE } ?: break
                try { bring(entry, to, due?.spoilers ?: now?.spoilers ?: false, again); told = true } catch (e: SocialException) { if (e.trouble == Trouble.REFUSED) say(Message(tr("Bluesky did not accept your rating of {1}", entry.game.title))) else return@withLock }
                // Changed on this phone while it was on its way.
                val sent = entry
                last = sent
                entry = graph.library.entry(id)?.takeIf { !it.game.secret && said(it) != said(sent) }
                if (entry != null && id in writing.value) continue@games
            }
            social.paid(id)
            // Or in the moment before it was crossed off.
            if (last != null && graph.library.entry(id)?.let { said(it) != said(last) } == true) social.owe(mapOf(id to false))
        }
        social.keepOwed()
    }

    private suspend fun bring(entry: GameEntry, to: Seen, spoilers: Boolean, again: Boolean = false) {
        val had = state.value.rated(entry.game.title)
        val bare = draftOf(entry, showScore = true, showHours = true, spoilers, rating = true)
        if (bare.tenths == null && bare.words.isEmpty()) { if (had != null) social.rate(bare, Seen.PHONE); return }
        if (had != null && to == state.value.seen(entry.game.title) && had.tenths == bare.tenths && had.words == bare.words && had.kind == bare.kind && (had.spoilers == bare.spoilers || had.shot != null && had.words.isEmpty())) return
        social.rate(if (to == Seen.PHONE || had?.cover != null) bare else draftOf(entry, true, true, spoilers, jpeg(graph.covers.art(entry.game), 480, 720, 82), rating = true), to, again)
    }

    /** Whether a new score for this game is a post, and not only a number on this phone. */
    fun posts(people: SocialState, title: String) = people.signedIn && (people.rated(title) != null || people.known.rates.let { it != null && it != Seen.PHONE })

    /** The user changed their mind about a game, which others see as a post of its own. */
    suspend fun again(entry: GameEntry) {
        val title = entry.game.title
        if (entry.game.secret || !posts(state.value, title)) return
        val had = state.value.rated(title)
        social.owe(mapOf(entry.game.id to true), mapOf(entry.game.id to Due(if (had != null) state.value.seen(title) else state.value.known.rates!!, had?.spoilers ?: false, again = true)))
        social.keepOwed()
    }

    /** What the user decided about one rating, which is also what happens with the next ones. */
    fun rate(entry: GameEntry, to: Seen, spoilers: Boolean = state.value.rated(entry.game.title)?.spoilers ?: false, /** As a post of its own, as the user changed their mind. */ again: Boolean = false) = scope.launch {
        if (entry.game.secret) return@launch
        social.setRates(to)
        turn.withLock { try {
            // With nothing said here there is nothing to show, and what was shared before stays as it is.
            if (to == Seen.PHONE || opinion(entry) != none) bring(entry, to, spoilers, again)
            social.paid(entry.game.id)
            // Changed on this phone while it was on its way.
            if (to != Seen.PHONE && graph.library.entry(entry.game.id)?.let { said(it) != said(entry) } == true) social.owe(mapOf(entry.game.id to true))
        } catch (e: SocialException) {
            // Taking something back must not wait in silence.
            if (e.trouble != Trouble.REFUSED && to != Seen.PHONE) social.owe(mapOf(entry.game.id to true), mapOf(entry.game.id to Due(to, spoilers, again)))
            else if (to == Seen.PHONE) social.paid(entry.game.id)
            say(Message(wordsFor(e.trouble)))
        } }
        social.keepOwed()
    }

    /** The user's own words, beside those of others. */
    fun feeling(word: String) = scope.launch { social.feeling(word) }
    fun look(title: String) = scope.launch { if (state.value.joined) { launch { social.count(title) }; launch { social.feel(title) }; social.talk(title) } }
    fun moreReviews(title: String) = scope.launch { social.talk(title, further = true) }
    fun findBest() = scope.launch { social.findBest() }

    // Coming back

    /** Games and scores the user's own posts still know and this library does not. Only after signing in, and until the user answered. */
    val missing: Flow<Missing> by lazy { combine(lost, lookingNow) { all, looking -> if (looking) Missing() else all } }
    private val lost: Flow<Missing> = combine(state.map { it.known }.map { k -> if (!k.returning || k.me !in k.marks) null else Told(k.posts[k.me].orEmpty(), k.pages[k.me]) }.distinctUntilChanged(), graph.library.entries) { told, all -> if (told == null) Missing() else missingFrom(told.posts, told.page, all) }.flowOn(Dispatchers.Default)
    private data class Told(val posts: List<Post>, val page: PublicPage?)

    /** With nothing to bring back there is nothing to ask, now or later. */
    private suspend fun offer() {
        val k = state.value.known
        if (!k.returning) return
        // The library that came back knows better than any post what the user still wants.
        if (graph.vault.state.value.let { it.safe && it.found }) return social.returned()
        if (k.me !in k.marks) return
        val lost = lost.first()
        // Into an empty library everything may come without a question.
        if (lost.none) social.returned() else if (graph.library.all().isEmpty()) bringBack(lost)
    }

    fun dismissMissing() = scope.launch { social.returned() }

    fun bringBack(missing: Missing) = scope.launch {
        social.returned()
        val done = graph.library.history.doing(what(missing), null, say = { tr("Brought back from your posts") }) { graph.library.bringBack(missing.games, missing.opinions) }
        // Asked for twice at once, the second time finds nothing to do and must not take the way back off the screen.
        done.id?.let { id -> say(Message(tr("{1} brought back", what(missing)), suspend { graph.library.history.undo(id); Unit })) }
        graph.sync.details()
        graph.lookups.covers()
        graph.lookups.fillAll()
    }

    // The user's page

    private val publishingNow = MutableStateFlow(false)
    val publishing = publishingNow.asStateFlow()

    fun setPublic(on: Boolean) {
        if (publishingNow.value) return
        publishingNow.value = true
        doing { try { if (on) publish(page()) else social.publish(null) } finally { publishingNow.value = false } }
    }

    private suspend fun page(): PublicPage = pageFor(graph.library.entries.first(), graph.settings.values.first().goal, LocalDate.now().year) { state.value.rated(it)?.takeIf { p -> !p.friends }?.tenths }

    private suspend fun publish(page: PublicPage) {
        val own = graph.library.entries.first().associateBy { it.game.title }
        social.publish(page) { title -> own[title]?.let { jpeg(graph.covers.art(it.game), 240, 360, 80) } }
    }

    /** A page that is shown keeps up with the library, and says when the goal of the year is reached. */
    private suspend fun keepUp() {
        // Two at once would send the same covers twice.
        if (!keeping.tryLock()) return
        try { catchUp() } finally { keeping.unlock() }
    }
    private val keeping = Mutex()

    private suspend fun catchUp() {
        val shown = state.value.known.let { it.pages[it.me] } ?: return
        // It may be the only place that still knows the library from before.
        if (state.value.known.returning) return
        try {
            val page = page()
            // A new phone starts empty, and that is no news.
            if (page.shelves.isEmpty()) return
            if (page.plain != shown.plain) publish(page)
            val goal = page.goal ?: return
            if (goal.done < goal.target || goal.year in state.value.known.told || state.value.known.let { k -> k.posts[k.me].orEmpty().any { it.kind == Kind.GOAL && it.year == goal.year } }) return
            val best = YearReview(graph.library.entries.first().told, goal.year).finished.mapNotNull { e -> state.value.rated(e.game.title)?.takeIf { !it.friends }?.tenths?.let { e to it } }.maxByOrNull { it.second }
            social.tell(Draft(Kind.GOAL, "", goal.year, size = goal.target, done = goal.done, games = listOfNotNull(best?.let { (e, t) -> Listed(e.game.title, e.game.year, t) to jpeg(graph.covers.art(e.game), 240, 360, 80) })))
        } catch (e: SocialException) { }
    }

    // Sharing

    private val sharingNow = MutableStateFlow(false)
    val sharing = sharingNow.asStateFlow()

    /** [shot] is the file of one of the pictures on the log of the game. */
    fun share(entry: GameEntry, showScore: Boolean, showHours: Boolean, spoilers: Boolean, audience: Audience, shot: String? = null, then: () -> Unit) {
        if (sharingNow.value || entry.game.secret) return
        sharingNow.value = true
        doing {
            try {
                val art = graph.covers.art(entry.game)
                // To everyone, a score is a rating. There is one of them for each game, so this takes the place of an earlier one.
                val draft = draftOf(entry, showScore, showHours, spoilers, jpeg(art, 480, 720, 82), rating = audience != Audience.FRIENDS && showScore && entry.game.tenths != null, shot = shot?.let { taken(it) })
                val words = wordsFor(draft)
                social.share(draft, audience, words, if (audience == Audience.BLUESKY) jpeg(art, 1000, 1500, 86, 950_000) else null, 2 to 3, tr("Cover of {1}", entry.game.title))
                then()
                say(Message(sharedWith(audience)))
            } finally { sharingNow.value = false }
        }
    }

    /** A list, with the covers of its first games. [image] is the picture of it for a post. */
    fun share(name: String, all: List<GameEntry>, scores: Boolean, audience: Audience, image: Bitmap?, then: () -> Unit) {
        val games = all.told
        if (sharingNow.value || games.isEmpty()) return
        sharingNow.value = true
        doing {
            try {
                val listed = games.take(MOST).mapIndexed { i, e -> Listed(e.game.title, e.game.year, e.game.tenths.takeIf { scores }) to if (i < COVERED) jpeg(graph.covers.art(e.game), 240, 360, 80) else null }
                val picture = image?.takeIf { audience == Audience.BLUESKY }?.let { shrunk(it, 950_000) }
                social.share(Draft(Kind.LIST, name, games = listed, size = games.size), audience, trn(games.size, "{1}, 1 game", "{1}, {n} games", name), picture, (image?.width ?: 1) to (image?.height ?: 1), tr("Covers of {1}", games.take(8).joinToString(", ") { it.game.title }))
                then()
                say(Message(sharedWith(audience)))
            } finally { sharingNow.value = false }
        }
    }

    /** Asks which of these games to play next. */
    fun ask(games: List<GameEntry>, audience: Audience, then: () -> Unit) {
        if (sharingNow.value) return
        sharingNow.value = true
        doing {
            try {
                val some = games.told.take(MOST_CHOICES)
                val named = some.map { it.game.title }.let { tr("{1} or {2}", it.dropLast(1).joinToString(", "), it.last()) }
                social.share(Draft(Kind.VOTE, "", games = some.map { Listed(it.game.title, it.game.year) to jpeg(graph.covers.art(it.game), 240, 360, 80) }, size = some.size), audience, fitting(tr("What should I play next: {1}?", named)))
                then()
                say(Message(sharedWith(audience)))
            } finally { sharingNow.value = false }
        }
    }

    /** Starts a game together with whoever joins. The user is in from the beginning. */
    fun along(entry: GameEntry, starts: Long, audience: Audience, then: () -> Unit) {
        if (sharingNow.value || entry.game.secret) return
        sharingNow.value = true
        doing {
            try {
                val art = graph.covers.art(entry.game); val game = entry.game
                val draft = Draft(Kind.ALONG, game.title, game.year, game.steamAppId, game.igdbId, game.rawgId, cover = jpeg(art, 480, 720, 82), studio = tidy(game.studio, 80), starts = starts)
                val post = social.share(draft, audience, fitting(tr("I start {1} on {2}. Who plays along?", game.title, longDay(starts))), if (audience == Audience.BLUESKY) jpeg(art, 1000, 1500, 86, 950_000) else null, 2 to 3, tr("Cover of {1}", game.title))
                then()
                say(Message(sharedWith(audience)))
                social.along(post, reached(entry, starts))
            } finally { sharingNow.value = false }
        }
    }

    /** Joins, or leaves again. How far the user is goes along from then on. */
    fun along(post: Post, on: Boolean) = doing { social.along(post, if (!on) null else entryOf(post)?.let { reached(it, post.starts!!) } ?: Reached()) }

    private suspend fun entryOf(post: Post) = graph.library.all().told.find { core(it.game.title) == post.about }

    /** Keeps what the others see of the user's way through the games they play along. A game that became private leaves. */
    private suspend fun along() {
        val k = state.value.known
        for (like in k.likes.filter { it.by == k.me && it.choice == 0 && !it.done }) {
            val post = state.value.post(like.subject)?.takeIf { it.kind == Kind.ALONG } ?: continue
            val entry = graph.library.all().find { core(it.game.title) == post.about } ?: continue
            val now = if (entry.game.secret) null else reached(entry, post.starts!!)
            if (now != Reached(like.progress, like.minutes, like.done)) try { social.along(post, now) } catch (e: SocialException) { return }
        }
    }

    /** The user's year as a post, with its best games. */
    fun year(recap: Recap, audience: Audience, then: () -> Unit) {
        if (sharingNow.value) return
        sharingNow.value = true
        doing {
            try {
                val best = (recap.best + recap.most.map { it.first }).distinctBy { it.game.id }.filter { !it.game.secret }.take(MOST_CHOICES)
                val scores = best.map { e -> state.value.rated(e.game.title)?.takeIf { !it.friends }?.tenths }
                val said = tr("My {1} in games: {2}", recap.year, best.joinToString(", ") { it.game.title })
                social.share(Draft(Kind.YEAR, "", recap.year, minutes = recap.minutes.takeIf { it > 0 }, size = recap.finished.size, games = best.mapIndexed { i, e -> Listed(e.game.title, e.game.year, scores[i]) to jpeg(graph.covers.art(e.game), 240, 360, 80) }), audience, fitting(said))
                then()
                say(Message(sharedWith(audience)))
            } finally { sharingNow.value = false }
        }
    }

    private fun sharedWith(audience: Audience) = when (audience) { Audience.FRIENDS -> tr("Shared with your friends"); Audience.BACKLIT -> tr("Shared on Backlit"); Audience.BLUESKY -> tr("Shared on Backlit and Bluesky") }

    /** The best cover there is, cut to this size. Left [whole], it only gets small enough to still fill it. */
    /** One of the user's own pictures, small enough to send, with its sides. */
    private suspend fun taken(name: String): Pair<ByteArray, Pair<Int, Int>>? {
        val request = ImageRequest.Builder(graph).data(graph.covers.file(name)).size(1600, 1600).allowHardware(false).build()
        val image = (SingletonImageLoader.get(graph).execute(request) as? SuccessResult)?.image?.toBitmap() ?: return null
        return shrunk(image, 900_000, 84) to (image.width to image.height)
    }

    private suspend fun jpeg(art: GameArt, wide: Int, high: Int, quality: Int, most: Int = 400_000, whole: Boolean = false): ByteArray? {
        for (one in art.covers) {
            val request = ImageRequest.Builder(graph).data(one).size(wide, high).allowHardware(false).build()
            val image = (SingletonImageLoader.get(graph).execute(request) as? SuccessResult)?.image?.toBitmap() ?: continue
            return withContext(Dispatchers.Default) {
                val scale = max(wide / image.width.toFloat(), high / image.height.toFloat()).coerceAtLeast(.01f)
                if (whole) return@withContext shrunk(if (scale >= 1f) image else Bitmap.createScaledBitmap(image, (image.width * scale).toInt().coerceAtLeast(1), (image.height * scale).toInt().coerceAtLeast(1), true), most, quality)
                val cut = Bitmap.createBitmap(wide, high, Bitmap.Config.ARGB_8888)
                android.graphics.Canvas(cut).drawBitmap(image, null, android.graphics.RectF((wide - image.width * scale) / 2, (high - image.height * scale) / 2, (wide + image.width * scale) / 2, (high + image.height * scale) / 2), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
                shrunk(cut, most, quality)
            }
        }
        return null
    }

    private suspend fun shrunk(image: Bitmap, most: Int, from: Int = 88): ByteArray = withContext(Dispatchers.Default) {
        var quality = from
        while (true) {
            val bytes = ByteArrayOutputStream().also { image.copy(Bitmap.Config.ARGB_8888, false).compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
            if (bytes.size <= most || quality <= 30) return@withContext bytes
            quality -= 10
        }
        @Suppress("UNREACHABLE_CODE") ByteArray(0)
    }

    companion object {
        private const val MOST = 100
        private const val SETTLES = 2_500L
        /** As many covers as a list shows in the feed. */
        const val COVERED = 4

        fun wordsFor(trouble: Trouble) = when (trouble) {
            Trouble.OFFLINE -> tr("Bluesky did not answer. Try again in a moment")
            Trouble.ENDED -> tr("Your Bluesky sign-in has ended. Sign in again on your profile")
            Trouble.REFUSED -> tr("Bluesky did not accept this")
            Trouble.BUSY -> tr("That was a lot at once for Bluesky. Try again in an hour")
        }

        private fun kindOf(shelf: Shelf) = when (shelf) { Shelf.PLAYING -> Kind.STARTED; Shelf.FINISHED -> Kind.FINISHED; Shelf.BACKLOG -> Kind.PLANNED; Shelf.WISHLIST -> Kind.WISHED; Shelf.DROPPED -> Kind.DROPPED }

        fun draftOf(entry: GameEntry, showScore: Boolean, showHours: Boolean, spoilers: Boolean, cover: ByteArray? = null, rating: Boolean = false, shot: Pair<ByteArray, Pair<Int, Int>>? = null, pictured: Boolean = shot != null): Draft {
            val game = entry.game
            return Draft(
                kindOf(game.shelf), game.title, game.year, game.steamAppId, game.igdbId, game.rawgId, game.tenths.takeIf { showScore }, entry.minutes.takeIf { showHours && it > 0 }, entry.platform,
                game.review.trim(), spoilers && (game.review.isNotBlank() || pictured), cover, shot = shot?.first, shotSize = shot?.second ?: (16 to 9), rating = rating, feels = if (rating) game.moodNames + listOfNotNull(game.pace?.english) else emptyList(), progress = progressOf(entry), studio = tidy(game.studio, 80),
            )
        }

        /** "14 games and 5 scores" */
        fun what(missing: Missing): String {
            val games = trn(missing.games.size, "1 game", "{n} games"); val scores = trn(missing.opinions.size, "1 score", "{n} scores")
            return if (missing.opinions.isEmpty()) games else if (missing.games.isEmpty()) scores else tr("{1} and {2}", games, scores)
        }

        /** The newest post about a game says where it stood, and its rating what the user thought of it. The public shelves know the rest. */
        fun missingFrom(posts: List<Post>, page: PublicPage?, library: List<GameEntry>): Missing {
            val here = library.groupBy { core(it.game.title) }
            val told = posts.filter { it.ofGame && it.kind != Kind.ALONG }.groupBy { it.about }.mapValues { (_, all) ->
                val sorted = all.sortedByDescending { it.at }; val last = sorted.first(); val opinion = sorted.find { it.rating } ?: sorted.find { it.tenths != null || it.words.isNotEmpty() }
                Returned(last.title, last.year, shelfOf(last.kind), opinion?.tenths, opinion?.words.orEmpty(), sorted.mapNotNull { it.minutes }.maxOrNull() ?: 0, sorted.firstOrNull { it.platform.isNotEmpty() }?.platform.orEmpty(), last.progress, last.at, last.studio, last.igdb, last.rawg)
            }
            val shelved = page?.shelves.orEmpty().flatMap { s -> val shelf = when (s.id) { "playing" -> Shelf.PLAYING; "finished" -> Shelf.FINISHED; else -> Shelf.BACKLOG }; s.games.map { Returned(it.title, it.year, shelf) } }
            val games = told.filterKeys { it !in here }.values + shelved.filter { core(it.title).let { key -> key !in here && key !in told } }.distinctBy { core(it.title) }
            val opinions = told.mapNotNull { (key, one) -> here[key]?.singleOrNull()?.takeIf { it.game.tenths == null && it.game.review.isBlank() && (one.tenths != null || one.review.isNotEmpty()) }?.let { it.game.id to one } }.toMap()
            return Missing(games, opinions)
        }

        private fun shelfOf(kind: Kind) = when (kind) { Kind.STARTED -> Shelf.PLAYING; Kind.FINISHED -> Shelf.FINISHED; Kind.WISHED -> Shelf.WISHLIST; Kind.DROPPED -> Shelf.DROPPED; else -> Shelf.BACKLOG }

        /** What the user said, or else what the hours and the usual length come to. */
        /** What the user played of a game since [starts], and how far they are. */
        fun reached(entry: GameEntry, starts: Long): Reached {
            val done = entry.playthroughs.any { p -> p.playthrough.state == PlayState.FINISHED && (p.playthrough.endDay ?: Long.MIN_VALUE) >= starts }
            return Reached(progressOf(entry).takeIf { !done }, entry.playthroughs.sumOf { p -> p.sessions.filter { it.playedOn >= starts }.sumOf { it.minutes } }.takeIf { it > 0 }, done)
        }

        private fun progressOf(entry: GameEntry): Int? = if (entry.game.shelf != Shelf.PLAYING) null else entry.game.progress?.takeIf { it in 1..100 } ?: entry.game.times.first()?.takeIf { it > 0 && entry.minutes > 0 }?.let { (entry.minutes * 100 / it).coerceIn(1, 99) }

        /** What others see of the library. A score is only on it when that is public. */
        fun pageFor(entries: List<GameEntry>, target: Int, year: Int, publicScore: (String) -> Int?): PublicPage {
            fun listed(e: GameEntry, tenths: Int? = null) = Listed(e.game.title, e.game.year, tenths)
            val lately = entries.told.sortedWith(compareByDescending<GameEntry> { it.lastPlayedOn ?: Long.MIN_VALUE }.thenByDescending { it.game.id })
            val shelves = listOf("playing" to setOf(Shelf.PLAYING), "want" to setOf(Shelf.WISHLIST, Shelf.BACKLOG), "finished" to setOf(Shelf.FINISHED)).mapNotNull { (id, of) -> lately.filter { it.game.shelf in of }.takeIf { it.isNotEmpty() }?.let { ShelfPage(id, it.size, it.take(MOST_SHELVED).map(::listed)) } }
            val chosen = entries.told.favored().sortedWith(rankOrder)
            val best = chosen.ifEmpty { entries.told.filter { publicScore(it.game.title) != null }.sortedByDescending { publicScore(it.game.title) } }.take(4)
            return PublicPage(target.takeIf { it > 0 }?.let { Goal(year, it, YearReview(entries, year).finishes) }, shelves, best.map { listed(it, publicScore(it.game.title)) })
        }

        /** The text of a post on Bluesky, where nobody can fold spoilers away, so they stay out. */
        fun wordsFor(draft: Draft): String {
            val lead = when (draft.kind) { Kind.STARTED -> tr("Playing"); Kind.FINISHED -> tr("Finished"); Kind.DROPPED -> tr("Dropped"); Kind.PLANNED -> tr("Next up:"); Kind.WISHED -> tr("On my wishlist:"); Kind.LIST, Kind.GOAL, Kind.VOTE, Kind.ALONG, Kind.YEAR -> "" }
            val on = draft.platform.takeIf { it.isNotBlank() && draft.kind != Kind.PLANNED && draft.kind != Kind.WISHED }?.let { " " + tr("on {1}", it) }.orEmpty()
            val time = draft.minutes?.let { if (draft.kind == Kind.STARTED) ", " + tr("{1} so far", hours(it)) else " " + if (draft.kind == Kind.FINISHED) tr("in {1}", hours(it)) else tr("after {1}", hours(it)) }.orEmpty()
            val points = draft.tenths?.let { ", " + tr("{1} out of 10", score(it)) }.orEmpty()
            val said = if (draft.spoilers && draft.words.isNotBlank()) tr("Spoilers in my review, so it stays in Backlit.") else draft.words
            return fitting(listOf("$lead ${draft.title}$on$time$points.", said).filter { it.isNotBlank() }.joinToString(" ").trim())
        }

        /** Pictures for a share: the user's own cover of the same game when there is one, else the one that came with it. */
        fun artFor(title: String, own: GameArt?, file: File?): GameArt = own ?: artOf(title, file)
    }
}
