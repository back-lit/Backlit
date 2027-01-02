package app.backlit.social

import app.backlit.mark
import app.backlit.tr
import app.backlit.data.core
import android.content.Context
import app.backlit.data.lenient
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URLDecoder
import kotlin.concurrent.thread
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.JsonElement

/** What was read last, kept so the tab is there without a connection. */
@Serializable
data class Known(
    val me: String? = null,
    /** The app's own name in the records. With another one, nothing kept here can be found again, so it starts afresh. */
    val names: String = "",
    val follows: Set<String> = emptySet(),
    /** Who follows the user, as far as anyone can tell. */
    val followers: Set<String> = emptySet(),
    val blocked: Set<String> = emptySet(),
    /** Blocked on Bluesky itself. Read, never changed. */
    val barred: Set<String> = emptySet(),
    /** Whose posts stay off Home, and the games nobody else's post there may be about, by what they are called in short. Only this phone knows. */
    val muted: Set<String> = emptySet(),
    val mutedGames: Map<String, String> = emptyMap(),
    /** Lists of others the user wants to find again, the last one first. */
    val saved: List<Post> = emptyList(),
    val people: Map<String, Person> = emptyMap(),
    val posts: Map<String, List<Post>> = emptyMap(),
    val likes: List<Like> = emptyList(),
    val replies: List<Reply> = emptyList(),
    /** Comments that were answered and then deleted. What was said below them goes with them. */
    val gone: Set<String> = emptySet(),
    /** How many hearts others counted, including people the user does not know. */
    val hearts: Map<String, Int> = emptyMap(),
    /** What others chose in each vote that was looked at: how many are for which of its games. */
    val polls: Map<String, Map<Int, Int>> = emptyMap(),
    /** The state of each person's records when they were last read. */
    val marks: Map<String, String> = emptyMap(),
    val readAt: Long = 0,
    /** Whether the feed holds everyone on Backlit, or only the people the user follows. */
    val everyone: Boolean = true,
    /** People the user does not follow whose shares were read for it. */
    val others: Set<String> = emptySet(),
    /** Shares the index of links named, how far down the feed they reach, and where the next page starts. Null at the end. */
    val wall: Set<String> = emptySet(),
    val depth: Long = 0,
    val next: String? = null,
    /** How far down each page before the last one reached. */
    val cuts: List<Long> = emptyList(),
    /** Whom the people the user follows do follow, those most of them do first, when that was read, and for which follows. */
    val near: Set<String> = emptySet(),
    val nearAt: Long = 0,
    val nearOf: Set<String> = emptySet(),
    /** Who chose which of the app's pictures. Empty for someone who was asked and has none. */
    val icons: Map<String, String> = emptyMap(),
    /** Whether the user's server can keep something between friends. Null until it was asked. */
    val friendsWork: Boolean? = null,
    val audience: Audience = Audience.BACKLIT,
    /** Who sees a new score. Null until the user chose once, and until then nobody does. */
    val rates: Seen? = null,
    /** Games whose score or review changed on this phone and not yet online, and whether the score is their first. */
    val owed: Map<Long, Boolean> = emptyMap(),
    /** How they are to be shown, where that is settled already. The choice made for one game never holds for another that waits. */
    val due: Map<Long, Due> = emptyMap(),
    /** Someone signed in just now, so what their posts know and the library does not is offered once. */
    val returning: Boolean = false,
    /** The ratings of a game, by its mark. */
    val tallies: Map<String, Tally> = emptyMap(),
    /** How games felt to people, by their marks. */
    val felt: Map<String, Felt> = emptyMap(),
    /** What people show of their library. The user's own is here once they turned it on. */
    val pages: Map<String, PublicPage> = emptyMap(),
    /** What people say about themselves in Backlit, and the art at the top of their page. */
    val fronts: Map<String, Intro> = emptyMap(),
    /** Years whose goal was shared. */
    val told: Set<Int> = emptySet(),
    /** When each thing others did about the user was first seen here, or 0 for what was there before anyone counted. Null until then. */
    val noticed: Map<String, Long>? = null,
    /** What was first seen after this is new to the user. */
    val lookedAt: Long = 0,
) {
    /** People who follow each other. */
    val friends: Set<String> get() = follows.filter { it in followers && !hidden(it) }.toSet()
    fun hidden(did: String) = did in blocked || did in barred
    /** Whether a post is about something or from someone the user has heard enough of. */
    fun quiet(post: Post) = post.by != me && (post.by in muted || post.ofGame && post.about in mutedGames)
    /** What people said, less whatever answers a comment that is gone. */
    fun standing(): List<Reply> = standing(replies, gone)
}

@Serializable data class Due(val to: Seen, val spoilers: Boolean = false, /** Someone changed their mind, which is a post of its own. */ val again: Boolean = false)

/** What only this phone knows about an account. It is still there when the same person signs in again, and it is part of a backup. */
@Serializable
data class Choices(
    val me: String, val blocked: Set<String> = emptySet(), val muted: Set<String> = emptySet(), val mutedGames: Map<String, String> = emptyMap(), val saved: List<Post> = emptyList(),
    val rates: Seen? = null, val audience: Audience = Audience.BACKLIT, val everyone: Boolean = true, val told: Set<Int> = emptySet(),
    /** These name games of this library, so they never leave the phone. */
    val owed: Map<Long, Boolean> = emptyMap(), val due: Map<Long, Due> = emptyMap(),
) {
    /** What both know. Where only one of them can be right, it is this one. */
    fun and(other: Choices) = copy(blocked = blocked + other.blocked, muted = muted + other.muted, mutedGames = other.mutedGames + mutedGames, saved = (saved + other.saved).distinctBy { it.uri }, rates = rates ?: other.rates, told = told + other.told)
}

internal val Known.choices get() = me?.let { Choices(it, blocked, muted, mutedGames, saved, rates, audience, everyone, told, owed, due) }
/** Lets go of what nothing on the screen can lead to any more, or the file grows for as long as the app is used. */
internal fun Known.trimmed(now: Long): Known {
    val shares = posts.mapValues { (did, all) -> if (did == me) all else all.take(if (did in follows) 500 else 60) }.filterValues { it.isNotEmpty() }
    val there = shares.values.flatten().mapTo(HashSet()) { it.uri }.apply { saved.forEach { add(it.uri) } }
    val said = replies.filter { it.by == me || it.subject in there }
    val all = there + said.map { it.uri }
    val hands = likes.filter { it.by == me || it.subject in all }
    val near = follows + others + followers + blocked + muted + shares.keys + said.map { it.by } + hands.map { it.by } + saved.map { it.by } + listOfNotNull(me)
    return copy(posts = shares, replies = said, likes = hands, hearts = hearts.filterKeys { it in all }, polls = polls.filterKeys { it in all }, people = people.filter { (did, p) -> did in near || p.askedAt > now - 7 * 24 * 60 * 60_000L },
        icons = icons.filterKeys { it in near }, pages = pages.filterKeys { it in near }, fronts = fronts.filterKeys { it in near }, marks = marks.filterKeys { it.removePrefix("some ") in near })
}

private fun Known.with(c: Choices) = copy(blocked = c.blocked, muted = c.muted, mutedGames = c.mutedGames, saved = c.saved, rates = c.rates, audience = c.audience, everyone = c.everyone, told = c.told, owed = c.owed, due = c.due)

/** The feed as it was put together last. A like or a picture that arrives changes nothing in it, so it is not sorted again. */
class Sorted internal constructor() {
    internal class Last { private var from: List<Any?> = emptyList(); private var list: List<Post>? = null
        @Synchronized fun of(parts: List<Any?>, make: () -> List<Post>): List<Post> {
            list?.takeIf { from.size == parts.size && from.indices.all { from[it] === parts[it] || from[it] !is Map<*, *> && from[it] == parts[it] } }?.let { return it }
            return make().also { list = it; from = parts }
        }
    }
    internal val following = Last(); internal val everyone = Last()
    // It says nothing about the state it belongs to.
    override fun equals(other: Any?) = other is Sorted
    override fun hashCode() = 0
}

enum class Trouble { OFFLINE, ENDED, REFUSED, BUSY }

data class SocialState(
    val known: Known = Known(),
    /** False once the sign-in has run out. What was read stays, and reading goes on. */
    val signedIn: Boolean = false,
    /** Whether the user let Backlit keep their library in their account. */
    val keeps: Boolean = false,
    val busy: Boolean = false,
    /** While the next page of the feed is on its way, and when it did not come. */
    val further: Boolean = false,
    val stuck: Boolean = false,
    val trouble: Trouble? = null,
    val joining: Boolean = false,
    val joinProblem: SignInProblem? = null,
    /** The reviews of the games looked at, by their mark. */
    val talks: Map<String, Talk> = emptyMap(),
    val best: Best? = null,
    /** Games that feel a certain way, by that word. Null while they are looked up. */
    val feeling: Map<String, List<Post>?> = emptyMap(),
    /** What people who reviewed something gave to other games, to see whose taste is like the user's. */
    val tastes: Map<String, List<Post>> = emptyMap(),
    private val sorted: Sorted = Sorted(),
) {
    /** True for good once someone joined, until they leave. */
    val joined get() = known.me != null
    val me: Person? get() = known.me?.let(::person)
    fun person(did: String) = (known.people[did] ?: Person(did)).let { it.copy(icon = known.icons[did]?.ifEmpty { null }, about = known.fronts[did]?.bio?.ifEmpty { null } ?: it.about) }
    fun follows(did: String) = did in known.follows
    /** What the people followed and the user shared, newest first. */
    val following: List<Post> by lazy { sorted.following.of(parts()) { from(known.follows + listOfNotNull(known.me)) } }
    /** The same, and what others on Backlit shared with everyone. Someone Bluesky took down or flagged is left out. */
    val everyone: List<Post> by lazy { sorted.everyone.of(parts() + listOf(known.others, known.people, known.next, known.depth)) {
        from(known.follows + listOfNotNull(known.me) + known.others.filter(::proper))
            // What is older than the last page waits for the next one, or that would slip in above what was just read.
            .let { all -> if (known.next == null) all else all.filter { it.at >= known.depth } }
            .let { all -> calm(all) { it == known.me || it in known.follows } }
    } }
    /** All that decides who and what is in the feed. */
    private fun parts() = listOf<Any?>(known.posts, known.follows, known.me, known.blocked, known.muted, known.mutedGames)
    val feed get() = if (known.everyone) everyone else following
    private fun from(who: Set<String>) = who.filter { !known.hidden(it) }.flatMap { known.posts[it].orEmpty() }.filter { !known.quiet(it) }.sortedByDescending { it.at }
    /** Lists other people shared, the best liked first. */
    val lists: List<Post> by lazy { from(known.follows + known.others.filter(::proper)).filter { it.kind == Kind.LIST }.sortedByDescending { hearts(it.uri) } }
    /** The saved ones as they are now, or as they were when they were saved. */
    val saved: List<Post> by lazy { known.saved.filter { !known.hidden(it.by) }.map { here(it.uri) ?: it } }
    fun saved(uri: String) = known.saved.any { it.uri == uri }
    private fun proper(did: String) = known.people[did]?.let { it.handle.isNotEmpty() && !it.flagged } == true
    /** Whether what someone says stands where everyone reads. Whom the user follows they know themselves. */
    private fun fit(did: String) = !known.hidden(did) && (did == known.me || did in known.follows || known.people[did]?.flagged != true)
    fun postsBy(did: String) = known.posts[did].orEmpty()
    fun post(uri: String) = here(uri) ?: known.saved.find { it.uri == uri }
    private fun here(uri: String) = known.posts.values.firstNotNullOfOrNull { all -> all.find { it.uri == uri } }
    fun likes(uri: String) = known.likes.filter { it.subject == uri && !known.hidden(it.by) }.distinctBy { it.by }
    fun hearts(uri: String) = maxOf(likes(uri).size, known.hearts[uri] ?: 0)
    fun liked(uri: String) = known.likes.any { it.subject == uri && it.by == known.me }
    /** Which game of a vote the user chose. */
    fun choice(uri: String): Int? = known.likes.find { it.subject == uri && it.by == known.me }?.choice
    /** How many votes each game of a vote has. */
    fun votes(post: Post): List<Int> {
        val others = known.polls[post.uri] ?: known.likes.filter { it.subject == post.uri && it.by != known.me && it.choice != null && !known.hidden(it.by) }.distinctBy { it.by }.groupingBy { it.choice!! }.eachCount()
        val own = choice(post.uri)
        return post.games.indices.map { (others[it] ?: 0) + if (it == own) 1 else 0 }
    }
    /** The user's own rating of a game as others see it, or null when it is only on this phone. */
    fun rated(title: String): Post? = known.me?.let { me -> core(title).let { it -> known.posts[me].orEmpty().find { p -> p.rating && p.about == it } } }
    fun seen(title: String): Seen = rated(title).let { if (it == null) Seen.PHONE else if (it.friends) Seen.FRIENDS else Seen.EVERYONE }
    fun felt(title: String): Felt? = known.felt[markOf(title)]
    /** Who plays along, whoever is furthest first. */
    fun along(post: Post): List<Like> = known.likes.filter { it.subject == post.uri && it.choice != null && !known.hidden(it.by) }.distinctBy { it.by }.sortedWith(compareByDescending<Like> { it.done }.thenByDescending { it.progress ?: 0 }.thenByDescending { it.minutes ?: 0 })
    /** What people who shared something lately found their games to be. */
    val moods: List<String> by lazy { known.posts.values.flatten().filter { !it.friends }.flatMap { it.feels }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key } }
    fun tally(title: String): Tally? = known.tallies[markOf(title)]
    /** What the people followed shared last about a game, highest score first. A rating wins over anything else of theirs. */
    fun friendsOn(title: String): List<Post> = core(title).let { about ->
        known.follows.filter { !known.hidden(it) }.mapNotNull { did -> known.posts[did].orEmpty().filter { it.ofGame && it.about == about }.let { all -> all.find { it.rating } ?: all.firstOrNull() } }.sortedWith(compareByDescending<Post> { it.tenths ?: -1 }.thenByDescending { it.at })
    }
    /** Those the user follows who have this game on their list of games to play. */
    fun wanting(title: String): List<Person> = core(title).let { about ->
        val told = friendsOn(title).associateBy { it.by }
        known.follows.filter { !known.hidden(it) }.filter { did ->
            told[did]?.let { it.kind == Kind.WISHED || it.kind == Kind.PLANNED } ?: known.pages[did]?.shelves?.find { it.id == "want" }?.games.orEmpty().any { core(it.title) == about }
        }.map(::person)
    }
    fun reviews(title: String): List<Post> = known.let { k -> talks[markOf(title)]?.uris.orEmpty().filter { fit(it.removePrefix("at://").substringBefore("/")) }.mapNotNull(::post).filter { it.words.isNotEmpty() } }
    val activity: List<Happening> by lazy { happenings(known) }
    /** How much of it the user has not looked at. */
    val fresh: Int by lazy { activity.count { it.found > known.lookedAt } }
    private val standing: Map<String, List<Reply>> by lazy { known.standing().groupBy { it.subject } }
    fun replies(uri: String) = standing[uri].orEmpty().filter { fit(it.by) }.sortedBy { it.at }
    /** Everything said below a comment, by anyone. */
    fun under(reply: Reply): List<Reply> = below(reply.uri, standing[reply.subject].orEmpty()).filter { fit(it.by) }
}

/** Reviews of one game that were read so far, newest first, out of [total]. [next] is where the rest starts. */
data class Talk(val uris: List<String> = emptyList(), val total: Int = 0, val next: String? = null, val busy: Boolean = false, val at: Long = 0)

/** The best rated games among those people talk about, and when they were looked up. */
class Best(val games: List<Pair<Post, Tally>>, val at: Long)

/** Something that went wrong while doing what the user asked for. */
class SocialException(val trouble: Trouble, cause: Throwable? = null) : Exception(trouble.name, cause)

/** Someone found, and whether they use Backlit. */
class Found(val person: Person, val here: Boolean)
class Suggestions(val fromBluesky: List<Person>, val followedBy: Pair<Person, List<Person>>?, val complete: Boolean)

/**
 * Shares between people who use Backlit. Everyone's shares are on their own Bluesky server, and this reads and writes them there.
 * Nothing here runs or asks anyone anything before the user has joined.
 */
class Social(context: Context, private val hosts: Hosts, val client: Client, private val scope: CoroutineScope,
    /** How long small changes wait for more of them before all that was read is written down again. */
    private val pause: Long = 10_000,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val folder = File(context.filesDir, "social")
    /** One file for each person who has signed in here. */
    private val accounts = File(context.filesDir, "accounts")
    private val pictures by lazy { File(context.cacheDir, "social").apply { mkdirs(); listFiles()?.forEach { if (it.isFile) it.delete() }; roomy() } }
    private val book = AddressBook(hosts)
    private val signIn = SignIn(hosts, book, client, now)
    private val account = Account(signIn, { session }, { fresh -> if (session != null) keep(fresh) }, now)
    private val limit = Semaphore(6)

    @Volatile private var session: Session? = read("session.json")
    /** The user's choices are written before the rest, so where the two differ, they are right. */
    private val live = MutableStateFlow((read<Known>("known.json")?.takeIf { it.names == client.root }?.let { k -> k.me?.let(::choicesOf)?.let { k.with(it) } ?: k } ?: Known().also { session = null }).let { SocialState(it, session != null, keeps(session)) })
    val state = live.asStateFlow()
    private val known get() = live.value.known
    private fun keeps(session: Session?) = session != null && client.library in session.scope

    // Files

    private inline fun <reified T> read(name: String): T? = try { File(folder, name).takeIf { it.exists() }?.readText()?.let { lenient.decodeFromString<T>(it) } } catch (e: Exception) { null }

    /** Written beside the old one first, so a phone that dies in between still has one of them. */
    @Synchronized private fun write(name: String, text: String?): Boolean {
        val file = File(folder.apply { mkdirs() }, name)
        if (text == null) { file.delete(); return true }
        val fresh = File(folder, "$name.new")
        // On a full phone the app goes on with what it has in mind, and the file before this one stays.
        try { fresh.writeText(text) } catch (e: IOException) { fresh.delete(); return false }
        if (!fresh.renameTo(file)) { file.delete(); fresh.renameTo(file) }
        return true
    }

    private fun keep(value: Session?) {
        session = value
        write("session.json", value?.let { lenient.encodeToString(it) })
        live.update { it.copy(signedIn = value != null, keeps = keeps(value)) }
    }

    private fun change(block: (Known) -> Known) = live.update { it.copy(known = block(it.known)) }
    /** The user's own choices are a small file, so they are written at once. */
    private suspend fun store() = change { it.noted(now()) }.let { withContext(Dispatchers.IO) { val all = known; all.choices?.let(::write); unsaved = false; if (!write("known.json", lenient.encodeToString(all))) unsaved = true } }

    /** For small changes, as all that was read can be megabytes. Several in a row are written once. */
    private suspend fun storeSoon() {
        if (pause == 0L) return store()
        change { it.noted(now()) }
        unsaved = true
        withContext(Dispatchers.IO) { known.choices?.let(::write) }
        synchronized(this) { if (waiting?.isActive != true) waiting = scope.launch { delay(pause); if (unsaved) store() } }
    }
    @Volatile private var unsaved = false
    private var waiting: Job? = null

    /** The app is out of sight, and Android may end it any moment. */
    fun left() { if (unsaved) scope.launch { store() } }

    private fun fileOf(did: String) = sha256(did.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
    @Volatile private var written: Choices? = null
    @Synchronized private fun write(choices: Choices) {
        if (choices == written) return
        val fresh = File(accounts.apply { mkdirs() }, "${fileOf(choices.me)}.new")
        try { fresh.writeText(lenient.encodeToString(choices)) } catch (e: IOException) { fresh.delete(); return }
        if (fresh.renameTo(File(accounts, "${fileOf(choices.me)}.json"))) written = choices
    }
    private fun choicesOf(did: String): Choices? = try { File(accounts, "${fileOf(did)}.json").takeIf { it.exists() }?.let { lenient.decodeFromString<Choices>(it.readText()) }?.takeIf { it.me == did } } catch (e: Exception) { null }

    /** For a backup: what is kept about everyone who has signed in here. */
    suspend fun kept(): List<Choices> = withContext(Dispatchers.IO) {
        val here = known.choices
        val others = accounts.listFiles().orEmpty().filter { it.name.endsWith(".json") }.mapNotNull { try { lenient.decodeFromString<Choices>(it.readText()) } catch (e: Exception) { null } }.filter { it.me != here?.me }
        (listOfNotNull(here) + others).map { it.copy(owed = emptyMap(), due = emptyMap()) }
    }

    /** From a backup, which has put another library here. What waited to go online was about the one before it. */
    suspend fun remember(all: List<Choices>) {
        withContext(Dispatchers.IO) {
            val files = accounts.listFiles().orEmpty().filter { it.name.endsWith(".json") }.mapNotNull { try { lenient.decodeFromString<Choices>(it.readText()) } catch (e: Exception) { null } }.associateBy { it.me }
            val given = all.filter { AddressBook.isDid(it.me) }.associateBy { it.me }
            (files.keys + given.keys - setOfNotNull(known.me)).forEach { did -> val had = files[did]; val new = given[did]; write((if (had != null && new != null) had.and(new) else had ?: new!!).copy(owed = emptyMap(), due = emptyMap())) }
        }
        if (known.me == null) return
        change { k -> k.copy(owed = emptyMap(), due = emptyMap()).let { bare -> all.find { it.me == k.me }?.let { bare.with(bare.choices!!.and(it)) } ?: bare } }
        store()
    }

    /** What the user chose on another phone. What this one still owes stays its own. */
    internal suspend fun adopt(choices: Choices, instead: Choices) { change { k -> if (k.me == choices.me && k.choices == instead) k.with(choices.copy(owed = k.owed, due = k.due)) else k }; store() }

    /** Asks the server of [did], for as long as they are the one who is signed in. */
    internal suspend fun asMe(did: String, name: String, params: List<Pair<String, String>> = emptyList(), body: Body? = null, most: Int = 3_000_000): Answer {
        if (session?.did != did) throw AtpException(401, Account.ENDED, "Someone else is signed in")
        return account.call(name, params, body, most = most)
    }

    /** Runs something the user asked for, and says what went wrong in words the screens know. */
    private suspend fun <T> doing(block: suspend () -> T): T = try { block().also { storeSoon() } } catch (e: AtpException) {
        throw SocialException(if (e.code == Account.ENDED) Trouble.ENDED else if (e.status == 429) Trouble.BUSY else if (e.status >= 500) Trouble.OFFLINE else Trouble.REFUSED, e)
    } catch (e: IOException) { throw SocialException(Trouble.OFFLINE, e) }

    // Joining

    private var door: ServerSocket? = null

    /** The page where the user signs in, or null when it did not work out, which [state] then explains. */
    suspend fun join(handle: String?): String? {
        live.update { it.copy(joining = true, joinProblem = null) }
        return try {
            val back = if (client.hosted) "${client.scheme}:${Client.BACK}" else "http://127.0.0.1:${listen()}${Client.BACK}"
            val (page, pending) = signIn.start(handle, back)
            withContext(Dispatchers.IO) { write("pending.json", lenient.encodeToString(pending)) }
            live.update { it.copy(joining = false) }
            page
        } catch (e: SignInException) { shut(); live.update { it.copy(joining = false, joinProblem = e.problem) }; null }
    }

    /** While the app has no page of its own, the browser brings the answer to this phone itself, to a door only this phone can reach. */
    private suspend fun listen(): Int = withContext(Dispatchers.IO) {
        shut()
        val socket = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        door = socket
        socket.soTimeout = 15 * 60_000
        thread(isDaemon = true, name = "sign-in") {
            try {
                while (!socket.isClosed) socket.accept().use { visitor ->
                    visitor.soTimeout = 5_000
                    val asked = visitor.getInputStream().bufferedReader().readLine()?.split(" ")?.getOrNull(1).orEmpty()
                    val ours = asked.substringBefore("?") == Client.BACK
                    val page = "<!doctype html><meta name=viewport content='width=device-width'><title>Backlit</title><body style='background:#0b0c0e;color:#f3f4f6;font:18px sans-serif;text-align:center;padding:30vh 24px'><a href='${client.scheme}:${Client.BACK}' style='color:#0b0c0e;background:#f3f4f6;padding:16px 28px;border-radius:28px;text-decoration:none'>Back to Backlit</a><script>location.href='${client.scheme}:${Client.BACK}'</script>"
                    val bytes = (if (ours) page else "").toByteArray()
                    visitor.getOutputStream().apply { write("HTTP/1.1 ${if (ours) "200 OK" else "404 Not Found"}\r\nContent-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(bytes); flush() }
                    if (ours && "?" in asked) scope.launch { arrive(asked.substringAfter("?")) }
                }
            } catch (e: IOException) { runCatching { socket.close() } }
        }
        socket.localPort
    }

    private fun shut() { runCatching { door?.close() }; door = null }

    private val arriving = Mutex()

    /** The browser is back. [query] is the end of the address it came to. */
    suspend fun arrive(query: String, icon: String = "") = arriving.withLock {
        val pending = read<Pending>("pending.json") ?: return@withLock
        val back = query.split("&").filter { "=" in it }.associate { it.substringBefore("=") to runCatching { URLDecoder.decode(it.substringAfter("="), "UTF-8") }.getOrDefault("") }
        // Any app can open this address, so an answer nobody asked for changes nothing.
        if (back["state"] != pending.state) return@withLock
        write("pending.json", null)
        shut()
        live.update { it.copy(joining = true, joinProblem = null) }
        try {
            val fresh = signIn.finish(pending, back)
            session?.let { old -> SigningKey.drop(old.key) }
            keep(fresh)
            if (known.me != fresh.did) {
                stopReading()
                passes.clear()
                val kept = withContext(Dispatchers.IO) { known.choices?.let(::write); choicesOf(fresh.did) }
                change { Known(me = fresh.did, names = client.root, returning = true).let { if (kept == null) it else it.with(kept) } }
            }
            change { it.copy(friendsWork = null) }
            live.update { it.copy(joining = false, trouble = null) }
            store()
            settle(icon)
        } catch (e: SignInException) { live.update { it.copy(joining = false, joinProblem = e.problem) } }
    }

    /** The user came back without an answer. */
    fun forgetProblem() = live.update { it.copy(joinProblem = null) }

    /** What a new account needs once: a sign that it uses Backlit, and the place for friends. */
    private suspend fun settle(icon: String) {
        // A picture chosen on another phone stays, so a server that did not say is asked once more.
        val me = known.me!!
        try { val there = frontOf(me) ?: frontOf(me); writeFront(there) { if ("icon" !in this) put("icon", icon) } } catch (e: IOException) { }
        refresh(force = true)
    }

    /** One record says it all: that someone uses Backlit, their picture, banner and bio, and what they show of their library. What a later version put there stays. */
    private suspend fun writeFront(there: Front?, change: MutableMap<String, Any?>.() -> Unit) {
        val me = known.me ?: return
        val all = there?.record.orEmpty().toMutableMap<String, Any?>().apply(change)
        val record = buildJsonObject {
            put("\$type", client.profile); put("createdAt", stamp())
            (all - "\$type" - "createdAt").forEach { (key, value) -> when (value) { is JsonElement -> put(key, value); is String -> if (value.isNotEmpty()) put(key, value) } }
        }
        put(client.profile, "self", record)
        change { it.with(me, frontIn(record)) }
    }

    private suspend fun ownFront() = frontOf(known.me ?: throw IOException("Nobody is signed in")) ?: throw IOException("The server did not say what is there")

    /**
     * Shows the shelves, the goal and the favorites on the user's page, or takes them away with null.
     * Pictures that are there already are used again, and [cover] makes the ones that are missing.
     */
    suspend fun publish(page: PublicPage?, cover: suspend (String) -> ByteArray? = { null }) = doing {
        val front = ownFront()
        if (page == null) return@doing writeFront(front) { remove("page") }
        val had = front.record["page"].obj()?.let { raw -> (raw.all("shelves").flatMap { it.all("games") } + raw.all("favorites")).mapNotNull { g -> g["cover"].obj()?.let { g.text("title").orEmpty() to it } }.toMap() }.orEmpty()
        val wanted = (page.shelves.flatMap { it.games.take(PICTURED) } + page.favorites).map { it.title }.distinct()
        val covers = wanted.associateWith { title -> had[title] ?: cover(title)?.let { upload(it) } }
        writeFront(front) { put("page", recordOf(page) { covers[it] }) }
    }

    /**
     * Changes what the user shows of themselves, all in one go. What is null stays as it is, and what is empty goes. Of a picture that comes with
     * the app only its name goes online, as every copy of the app draws it by itself. A banner has a [Portrait.title] and a small JPEG.
     */
    suspend fun present(icon: String? = null, bio: String? = null, banner: Portrait? = null) = doing {
        val front = ownFront()
        val art = banner?.jpeg?.let { upload(it) }
        if (banner?.jpeg != null && art == null) throw IOException("The server kept no picture")
        writeFront(front) {
            if (icon != null) put("icon", icon)
            if (bio != null) put("bio", tidy(bio, Intro.BIO, lines = true))
            if (banner != null) { if (art == null) remove("banner") else put("banner", gameOf(banner.title, null, null, art).at(banner.spot)) }
        }
    }

    /** [record] is everything as it stands on the server. */
    private class Front(val icon: String, val page: PublicPage?, val intro: Intro?, val record: JsonObject)
    private fun frontIn(v: JsonObject) = Front(v.text("icon")?.takeIf { it.length <= 32 }.orEmpty(), pageOf(v), introOf(v), v)

    /** What someone chose to show of themselves, or null when their server did not answer. */
    private suspend fun frontOf(did: String): Front? = try {
        val answer = ask("${book.server(did)}/xrpc/com.atproto.repo.getRecord?" + query(listOf("repo" to did, "collection" to client.profile, "rkey" to "self")))
        if (answer.ok || answer.status == 400 || answer.status == 404) frontIn(answer.json["value"].obj()?.takeIf { answer.ok } ?: JsonObject(emptyMap())) else null
    } catch (e: IOException) { null }

    /** [waiting] is false for a caller that already holds a place in the line. */
    private suspend fun learnIcons(dids: Collection<String>, waiting: Boolean = true) {
        val found = if (!waiting) dids.mapNotNull { did -> frontOf(did)?.let { did to it } }
        else coroutineScope { dids.map { did -> async { limit.withPermit { frontOf(did)?.let { did to it } } } }.awaitAll() }.filterNotNull()
        if (found.isNotEmpty()) change { k -> found.fold(k) { all, (did, front) -> all.with(did, front) } }
    }

    private fun Known.with(did: String, front: Front) = copy(icons = icons + (did to front.icon), pages = if (front.page == null) pages - did else pages + (did to front.page), fronts = if (front.intro == null) fronts - did else fronts + (did to front.intro))

    private fun stamp() = java.time.Instant.ofEpochMilli(now()).toString()

    /** Signs out, and first takes everything back when [erase] is true. */
    suspend fun leave(erase: Boolean) {
        val mine = known.choices
        if (erase) doing { erase() }
        stopReading()
        session?.let { signIn.end(it) }
        keep(null)
        withContext(Dispatchers.IO) { if (erase) mine?.let { File(accounts, "${fileOf(it.me)}.json").delete(); written = null } else mine?.let(::write) }
        synchronized(this) { waiting?.cancel(); unsaved = false }
        change { Known() }
        live.update { it.copy(trouble = null, joinProblem = null) }
        withContext(Dispatchers.IO) { folder.deleteRecursively(); pictures.listFiles()?.forEach { it.deleteRecursively() } }
        passes.clear()
    }

    private suspend fun erase() {
        val me = known.me ?: return
        // What was said in friends' rooms first, as finding it needs the friendships that go below. Someone who closed theirs has nothing to show.
        if (known.friendsWork == true) {
            val there = known.friends.flatMap { owner -> listOf(client.like, client.reply).flatMap { kind -> try { roomRows(owner, me, kind).map { it.key } } catch (e: AtpException) { emptyList() } } }
            val here = (known.likes.filter { it.by == me }.map { it.uri } + known.replies.filter { it.by == me }.map { it.uri }).filter { it.startsWith("at:space/") && !it.startsWith(room(me)) }
            (there + here).distinct().forEach { try { delete(it) } catch (e: AtpException) { if (e.code == Account.ENDED) throw e } }
        }
        for (kind in client.kinds) while (true) {
            val keys = list(me, kind, 100).records.map { it.key }
            if (keys.isEmpty()) break
            account.call("com.atproto.repo.applyWrites", body = Body.json(buildJsonObject {
                put("repo", me)
                put("writes", buildJsonArray { keys.forEach { key -> add(buildJsonObject { put("\$type", "com.atproto.repo.applyWrites#delete"); put("collection", kind); put("rkey", key) }) } })
            }))
        }
        for (space in listOfNotNull(room(me).takeIf { known.friendsWork == true }, Vault.space(client, me).takeIf { live.value.keeps }))
            try { account.call("com.atproto.space.deleteSpace", body = Body.json(buildJsonObject { put("space", space) })) } catch (e: AtpException) { if (e.code != "SpaceNotFound") throw e }
    }

    // Records

    private class Row(val key: String, val cid: String, val value: JsonObject)
    private class Page(val records: List<Row>, val more: String?)

    /** Anyone's public records of one kind, newest first. Needs no sign-in. */
    private suspend fun list(did: String, kind: String, most: Int, cursor: String? = null): Page {
        val json = ask("${book.server(did)}/xrpc/com.atproto.repo.listRecords?" + query(listOfNotNull("repo" to did, "collection" to kind, "limit" to "$most", cursor?.let { "cursor" to it }))).orThrow().json
        return Page(rows(json), json.text("cursor"))
    }

    private fun rows(json: JsonObject) = json.all("records").mapNotNull { r -> Row(r.text("rkey") ?: r.text("uri")?.substringAfterLast('/') ?: return@mapNotNull null, r.text("cid").orEmpty(), r["value"].obj() ?: return@mapNotNull null) }

    private suspend fun every(did: String, kind: String, pages: Int): List<Row> {
        val all = mutableListOf<Row>()
        var cursor: String? = null
        repeat(pages) { val page = list(did, kind, 100, cursor); all += page.records; cursor = page.more ?: return all; if (page.records.isEmpty()) return all }
        return all
    }

    private suspend fun put(kind: String, key: String, record: JsonObject): JsonObject =
        account.call("com.atproto.repo.putRecord", body = Body.json(buildJsonObject { put("repo", known.me); put("collection", kind); put("rkey", key); put("record", record) })).json

    private fun same(kind: String, record: JsonObject, owner: String? = null) = "$owner $kind ${JsonObject(record - "createdAt")}"
    /** The address of something public that may have arrived without an answer, and is not to be tried again. */
    private fun unsend(kind: String, record: JsonObject) = sending.remove(same(kind, record))?.let { uri(known.me!!, kind, it.key) }
    private class Sending(val key: String, val at: Long)
    /** What was sent and never answered. */
    private val sending = java.util.concurrent.ConcurrentHashMap<String, Sending>()
    private var lastKey = 0L

    /** A key as servers make them: it goes up with time. */
    @Synchronized internal fun freshKey(): String {
        lastKey = maxOf(now() * 1000, lastKey + 1)
        val all = (lastKey shl 10) or 7
        return (12 downTo 0).joinToString("") { "${KEYS[(all shr (it * 5)).toInt() and 31]}" }
    }

    /**
     * Writes something new, in a friend's room when there is an [owner]. The phone chooses the key, so when an answer is lost on
     * the way and the user sends the same thing once more, it is found instead of being written twice.
     */
    private suspend fun create(kind: String, record: JsonObject, owner: String? = null): JsonObject {
        val me = known.me!!
        val same = same(kind, record, owner)
        val before = sending[same]?.takeIf { now() - it.at < 24 * 60 * 60_000 }
        val key = before?.key ?: freshKey()
        sending[same] = Sending(key, now())
        val answer = (if (before == null) null else if (owner != null) roomRows(owner, me, kind).find { it.key.endsWith("/$key") }?.let { row -> buildJsonObject { put("uri", row.key); put("cid", row.cid) } }
            else ask("${book.server(me)}/xrpc/com.atproto.repo.getRecord?" + query(listOf("repo" to me, "collection" to kind, "rkey" to key))).takeIf { it.ok }?.json)
            ?: try { account.call(if (owner != null) "com.atproto.space.createRecord" else "com.atproto.repo.createRecord", body = Body.json(buildJsonObject {
                if (owner != null) put("space", room(owner)); put("repo", me); put("collection", kind); put("rkey", key); put("record", record)
            })).json } catch (e: AtpException) { sending.remove(same); throw e }
        sending.remove(same)
        // The address is always known here, whatever the answer calls it.
        return JsonObject(answer + ("uri" to JsonPrimitive(if (owner != null) "${room(owner)}/$me/$kind/$key" else uri(me, kind, key))))
    }

    private suspend fun delete(uri: String) {
        val key = uri.substringAfterLast('/')
        val kind = uri.substringBeforeLast('/').substringAfterLast('/')
        val space = spaceOf(uri)
        account.call(if (space == null) "com.atproto.repo.deleteRecord" else "com.atproto.space.deleteRecord", body = Body.json(buildJsonObject {
            if (space != null) put("space", space)
            put("repo", known.me); put("collection", kind); put("rkey", key)
        }))
        touch(uri)
    }

    private suspend fun upload(jpeg: ByteArray): JsonObject? {
        val blob = account.call("com.atproto.repo.uploadBlob", body = Body("image/jpeg", jpeg)).json["blob"].obj() ?: return null
        picture(blob)?.let { name -> withContext(Dispatchers.IO) { shelf(known.me ?: return@withContext).let { File(it, name).writeBytes(jpeg) } } }
        return blob
    }

    // Between friends

    /** The place on someone's server that only their friends can read. */
    private fun room(did: String) = "at:space/$did/${client.friends}/self"
    private fun spaceOf(uri: String) = if (uri.startsWith("at:space/")) uri.split("/").take(4).joinToString("/") else null

    private class Pass(val token: String, val until: Long)
    private val passes = java.util.concurrent.ConcurrentHashMap<String, Pass>()
    private val passKey by lazy { SigningKey.fresh() }

    /** A pass to a friend's room, which lasts a few minutes. */
    private suspend fun pass(owner: String): Pass {
        passes[owner]?.takeIf { it.until > now() + 60_000 }?.let { return it }
        val letter = account.call("com.atproto.space.getDelegationToken", listOf("space" to room(owner))).json.text("token").orEmpty()
        val answer = ask("${book.server(owner)}/xrpc/com.atproto.space.authorizeSpaceSync", body = Body.json(buildJsonObject { put("space", room(owner)); put("credentialKey", passKey.did); put("delegationToken", letter) })).orThrow().json
        val token = answer.text("credential") ?: throw AtpException(0, "NoPass", "No credential in the answer")
        val until = runCatching { lenient.parseToJsonElement(android.util.Base64.decode(token.split(".")[1], android.util.Base64.URL_SAFE).decodeToString()).obj()?.number("exp") }.getOrNull() ?: 0
        return Pass(token, until * 1000).also { passes[owner] = it }
    }

    private suspend fun inRoom(owner: String, name: String, params: List<Pair<String, String>>, keeper: String, most: Int = 3_000_000): Answer {
        val token = "Atproto-Space-Credential ${pass(owner).token}"
        val covers = "(\"authorization\" \"atproto-space-audience\");tag=\"atproto-space-credential\""
        val seal = passKey.sign("\"authorization\": $token\n\"atproto-space-audience\": $keeper\n\"@signature-params\": $covers".toByteArray())
        return ask("${book.server(keeper)}/xrpc/$name?" + query(listOf("space" to room(owner)) + params), mapOf(
            "Authorization" to token, "Atproto-Space-Audience" to keeper, "Signature-Input" to "sig=$covers", "Signature" to "sig=:${android.util.Base64.encodeToString(seal, android.util.Base64.NO_WRAP)}:",
        ), most = most).orThrow()
    }

    private suspend fun roomRows(owner: String, keeper: String, kind: String): List<Row> {
        val all = mutableListOf<Row>()
        var cursor: String? = null
        for (page in 0 until 5) {
            val json = inRoom(owner, "com.atproto.space.listRecords", listOfNotNull("repo" to keeper, "collection" to kind, "limit" to "100", cursor?.let { "cursor" to it }), keeper).json
            val some = rows(json)
            all += some
            cursor = json.text("cursor")?.takeIf { some.isNotEmpty() } ?: break
        }
        return all.map { Row("${room(owner)}/$keeper/$kind/${it.key}", it.cid, it.value) }
    }

    /** What is in one friend's room: their shares, and what everyone there said about them. */
    private suspend fun readRoom(owner: String): Heard {
        val at = now()
        val posts = roomRows(owner, owner, client.share).mapNotNull { postOf(it.key, it.cid, owner, it.value, true, at) }
        if (posts.isEmpty()) return Heard(at)
        val uris = posts.map { it.uri }.toSet()
        val writers = inRoom(owner, "com.atproto.space.listWriters", listOf("limit" to "200"), owner).json.all("repos").filter { it.text("\$type")?.endsWith("#repoRemoved") != true }.mapNotNull { it.text("repo")?.takeIf(AddressBook::isDid) }.filter { !known.hidden(it) }
        val said = coroutineScope { writers.map { w -> async { limit.withPermit { try { roomRows(owner, w, client.like).mapNotNull { likeOf(it.key, w, it.value) } to roomRows(owner, w, client.reply).mapNotNull { replyOf(it.key, w, it.value, true, at, it.cid) } } catch (e: IOException) { null } } } }.awaitAll() }.filterNotNull()
        val talk = said.flatMap { it.second }.filter { it.subject in uris }
        val liked = uris + talk.map { it.uri }
        return Heard(at, posts, said.flatMap { it.first }.filter { it.subject in liked }, talk)
    }

    private class Heard(val began: Long, val posts: List<Post> = emptyList(), val likes: List<Like> = emptyList(), val replies: List<Reply> = emptyList())

    /** Makes the user's own room if there is none, and lets exactly their friends in. */
    private suspend fun openRoom() {
        val me = known.me ?: return
        if (known.friendsWork == null) {
            val works = client.friends in session?.scope.orEmpty() && try {
                account.call("com.atproto.space.createSpace", body = Body.json(buildJsonObject { put("spaceType", client.friends); put("skey", "self"); put("policy", buildJsonObject { put("\$type", "com.atproto.memberspace.policy") }) })); true
            } catch (e: AtpException) { if (e.code == "SpaceAlreadyExists") true else if (e.code == Account.ENDED || e.status >= 500 && e.status != 501 || e.status == 429) throw e else false }
            change { it.copy(friendsWork = works, audience = if (!works && it.audience == Audience.FRIENDS) Audience.BACKLIT else it.audience) }
        }
        if (known.friendsWork != true) return
        val inside = mutableSetOf<String>()
        var cursor: String? = null
        for (page in 0 until 50) {
            val json = account.call("com.atproto.memberspace.listMembers", listOfNotNull("space" to room(me), "limit" to "100", cursor?.let { "cursor" to it })).json
            val some = json.all("members").mapNotNull { it.text("did") }
            inside += some
            cursor = json.text("cursor")?.takeIf { some.isNotEmpty() } ?: break
        }
        val wanted = known.friends
        (inside - wanted - me).chunked(100).forEach { letOut(it) }
        (wanted - inside).chunked(100).forEach { some ->
            account.call("com.atproto.memberspace.putMembers", body = Body.json(buildJsonObject { put("space", room(me)); put("members", buildJsonArray { some.forEach { did -> add(buildJsonObject { put("did", did); put("read", true); put("write", true) }) } }) }))
        }
    }

    private suspend fun letOut(some: List<String>) { val me = known.me ?: return; account.call("com.atproto.memberspace.removeMembers", body = Body.json(buildJsonObject { put("space", room(me)); put("dids", buildJsonArray { some.forEach { add(JsonPrimitive(it)) } }) })) }

    // Reading

    /** [from] is the key of the oldest share that was read, when there are older ones. */
    private class Read(val began: Long, val mark: String?, val posts: List<Post>, val from: String?, val likes: List<Like>, val replies: List<Reply>, val followsMe: Boolean, val front: Front?)

    /** Everything public by one person, or null when nothing changed since the last time. */
    private suspend fun readPerson(did: String, always: Boolean = false): Read? {
        val mark = try { ask("${book.server(did)}/xrpc/com.atproto.sync.getLatestCommit?did=${did.percent()}").takeIf { it.ok }?.json?.text("rev") } catch (e: IOException) { null }
        if (!always && mark != null && known.marks[did] == mark) return null
        val at = now()
        return coroutineScope {
            // All of the user's own, as a rating has to find the one before it.
            val pages = if (did == known.me) 20 else if (always || did !in known.marks) 5 else 1
            val shares = async { every(did, client.share, pages) }
            val likes = async { every(did, client.like, if (did == known.me) 20 else 1).mapNotNull { likeOf(uri(did, client.like, it.key), did, it.value) } }
            val replies = async { every(did, client.reply, if (did == known.me) 20 else 1).mapNotNull { replyOf(uri(did, client.reply, it.key), did, it.value, false, at, it.cid) } }
            val follows = async { did != known.me && followsMe(did) }
            val front = async { frontOf(did) }
            val rows = shares.await()
            Read(at, mark, rows.mapNotNull { postOf(uri(did, client.share, it.key), it.cid, did, it.value, false, at) }, if (rows.size < pages * 100) null else rows.last().key, likes.await(), replies.await(), follows.await(), front.await())
        }
    }

    private fun uri(did: String, kind: String, key: String) = "at://$did/$kind/$key"

    /** The key of a follow is who is followed, so one question answers it. */
    private suspend fun followsMe(did: String): Boolean {
        val me = known.me ?: return false
        val answer = ask("${book.server(did)}/xrpc/com.atproto.repo.getRecord?" + query(listOf("repo" to did, "collection" to client.follow, "rkey" to me)))
        if (answer.status == 400 || answer.status == 404) return false
        return answer.orThrow().json["value"].obj()?.text("subject") == me
    }

    /** When the user last liked, said or deleted something, by its address. What was read before that knows nothing of it. */
    private val mine = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private fun touch(uri: String) { mine[uri] = now() }
    private fun later(uri: String, than: Long) = (mine[uri] ?: -1) >= than

    private fun Known.with(did: String, read: Read): Known = copy(
        // Something that was added while the pages were read can stand on two of them.
        posts = posts + (did to (read.posts.filter { !later(it.uri, read.began) } + posts[did].orEmpty().filter { it.friends || read.from != null && it.key < read.from || later(it.uri, read.began) }).distinctBy { it.uri }.sortedByDescending { it.at }),
        likes = (likes.filter { it.by != did || it.uri.startsWith("at:space/") || later(it.uri, read.began) } + read.likes.filter { !later(it.uri, read.began) }).distinctBy { it.uri },
        replies = (replies.filter { it.by != did || it.friends || later(it.uri, read.began) } + read.replies.filter { !later(it.uri, read.began) }).distinctBy { it.uri },
        followers = if (did == me) followers else if (read.followsMe) followers + did else followers - did,
        marks = if (read.mark == null) marks - did else marks + (did to read.mark),
    ).let { if (read.front == null) it else it.with(did, read.front) }

    private fun Known.withRoom(owner: String, heard: Heard): Known = copy(
        posts = posts + (owner to (posts[owner].orEmpty().filter { !it.friends } + heard.posts).distinctBy { it.uri }.sortedByDescending { it.at }),
        likes = (likes.filter { !it.subject.startsWith(room(owner) + "/") || later(it.uri, heard.began) } + heard.likes.filter { !later(it.uri, heard.began) }).distinctBy { it.uri },
        replies = (replies.filter { !it.subject.startsWith(room(owner) + "/") || later(it.uri, heard.began) } + heard.replies.filter { !later(it.uri, heard.began) }).distinctBy { it.uri },
        // Everything in a room is read at once, so a comment that is not there was deleted.
    ).let { k -> val there = k.replies.map { it.uri }.toSet(); k.without(heard.replies.mapNotNull { it.parent }.filter { it !in there }) }

    /** Remembers comments that are gone for as long as something still answers them. */
    private fun Known.without(more: Collection<String>): Known { val asked = replies.mapNotNull { it.parent }.toSet(); return copy(gone = (gone + more).filter { it in asked }.toSet()) }

    private val refreshing = Mutex()
    private val visited = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** Reads what is new. Does nothing before the user has joined, or when it was read a moment ago. */
    suspend fun refresh(force: Boolean = false) {
        val work = scope.async(start = CoroutineStart.LAZY) { readAll(force) }
        reading += work
        try { work.await() } catch (e: CancellationException) {
            // Whoever signs out stops the reading, and not what was waiting for it.
            if (currentCoroutineContext().isActive) return
            work.cancel(); throw e
        } finally { reading -= work }
    }

    private val reading = java.util.concurrent.CopyOnWriteArrayList<Job>()
    /** What is still on its way belongs to the account before. It must not be written down for the next one, nor keep that one waiting. */
    private suspend fun stopReading() = reading.toList().forEach { it.cancelAndJoin() }

    private suspend fun readAll(force: Boolean) {
        val me = known.me ?: return
        if (!force && now() - known.readAt < 5 * 60_000) { try { meet() } catch (e: IOException) { }; return }
        if (!refreshing.tryLock()) return
        live.update { it.copy(busy = true) }
        var trouble: Trouble? = null
        /** One part that fails leaves the others standing. */
        suspend fun part(block: suspend () -> Unit) { try { block() } catch (e: CancellationException) { throw e } catch (e: AtpException) { if (e.code == Account.ENDED) trouble = Trouble.ENDED else if (trouble == null && e.status >= 500) trouble = Trouble.OFFLINE } catch (e: IOException) { if (trouble == null) trouble = Trouble.OFFLINE } catch (e: RuntimeException) { /* An answer nobody foresaw. */ } }
        try {
            part {
                val began = now()
                val all = every(me, client.follow, 20).mapNotNull { it.value.text("subject")?.takeIf(AddressBook::isDid) }.toSet() - me
                // Whoever was followed or let go meanwhile is as the user wants it, and not as the list still has it.
                change { k -> (all + k.follows).filter { did -> did in (if (later(uri(me, client.follow, did), began)) k.follows else all) }.toSet().let { k.copy(follows = it) } }
            }
            part { meet(anew = force) }
            part { readPerson(me)?.let { read -> change { it.with(me, read) } } }
            part { every(me, "app.bsky.graph.block", 20).mapNotNull { it.value.text("subject")?.takeIf(AddressBook::isDid) }.toSet().let { all -> change { it.copy(barred = all) } } }
            // A server of somebody else that is down for good is no trouble of the user's, but many at once are.
            val lost = java.util.concurrent.atomic.AtomicInteger()
            val theirs = known.follows.filter { !known.hidden(it) }
            coroutineScope { theirs.map { did -> async { limit.withPermit { part { try { readPerson(did)?.let { read -> change { it.with(did, read) } } } catch (e: IOException) { if ((e as? AtpException)?.code == Account.ENDED) throw e; lost.incrementAndGet() } } } } }.awaitAll() }
            if (trouble == null && lost.get() >= 3 && lost.get() * 2 > theirs.size) trouble = Trouble.OFFLINE
            var indexed = false
            part { book.pointers(me, client.follow, "subject")?.let { links -> indexed = true; change { it.copy(followers = it.followers + links.from.map { l -> l.first }.filter { d -> d !in it.follows }) } } }
            if (session != null) {
                part { openRoom() }
                if (known.friendsWork == true) coroutineScope { (known.friends + me).map { did -> async { limit.withPermit { roomOf(did) } } }.awaitAll() }
            }
            var named = false
            if (known.everyone) part { nearby() }
            if (known.everyone) part { named = page(null) }
            part { meet() }
            // The newest each time, and of the older ones those that nobody asked about for longest.
            val own = known.posts[me].orEmpty().filter { !it.friends }
            part { hear((own.take(8) + own.drop(8).shuffled().sortedBy { heardAt[it.uri] ?: 0 }.take(6) + live.value.feed.take(8)).distinctBy { it.uri }) }
            part { listen(known.replies.filter { it.by == me && !it.friends }.sortedByDescending { it.at }.take(5)) }
            // Shares from before the mark, and all of them while the index is away.
            if (known.everyone) part { crowd(if (named) CROWD else CROWD * 5) }
            part { meet() }
            // What was for friends goes with the friendship, and people who were only visited are kept until the app closes.
            change { all -> val near = all.friends + me; all.copy(readAt = now(), posts = all.posts.filterKeys { it == me || it in all.follows || it in visited || it in all.others }.mapValues { (did, posts) -> if (did in near) posts else posts.filter { !it.friends } }) }
            // What is there the first time is no news. After a reading with holes in it, or while the index is away, that cannot be told yet.
            if (trouble == null) change { it.noted(now(), begin = indexed) }
            change { it.trimmed(now()) }
            store()
        } finally {
            live.update { it.copy(busy = false, trouble = if (session == null) Trouble.ENDED else trouble) }
            refreshing.unlock()
        }
    }

    /** False until the first page was read since the app started. Until then nobody can have scrolled down. */
    @Volatile private var paged = false
    private val turning = Mutex()

    /**
     * One page of everything shared on Backlit, newest first, from the index of links. The first one when [on] is null.
     * The index only says where a share is. What it says comes from the server of whoever shared it. False when the index is away.
     */
    private suspend fun page(on: String?): Boolean {
        val at = now()
        var links = book.pointers(MARK, client.share, "app", PAGE, on) ?: return false
        fun fair() = links.from.groupBy { it.first }.flatMap { (did, all) -> if (did == known.me || did in known.follows) all else all.take(SHARE) }.toSet()
        // Where one account fills page after page, the others come from further down.
        var pages = 1
        while (fair().size < PAGE / 2 && links.more != null && pages++ < FURTHER) { val next = book.pointers(MARK, client.share, "app", PAGE, links.more) ?: break; links = Links(next.total, links.from + next.from, next.more) }
        val some = fair()
        val lost = java.util.concurrent.atomic.AtomicInteger()
        val found = fetch(Links(links.total, links.from.filter { it in some }), lost).filter { !later(it.uri, at) }
        // Without a connection this page is asked for again, or it would be missing for good.
        if (lost.get() * 2 > some.size) return false
        val busy = links.from.groupingBy { it.first }.eachCount().filter { (did, n) -> n > SHARE && did != known.me && did !in known.follows }.keys
        // A date is only what someone wrote down, so a few that are far off do not decide. Nor does someone who wrote more than is shown.
        val reach = found.filter { it.by !in busy }.ifEmpty { found }.map { it.at }.sortedDescending().let { it.getOrNull(it.size * 9 / 10) }
        val uris = found.map { it.uri }.toSet()
        change { k ->
            if (on != null && k.next != on) return@change k
            // Someone who scrolled down keeps what they have, as long as nothing is missing in between.
            val joins = on == null && paged && uris.any { it in k.wall }
            fun own(did: String) = did == k.me || did in k.follows
            val gone = if (on == null && reach != null) k.posts.filterKeys { !own(it) }.values.flatten().filter { it.uri in k.wall && it.uri !in uris && it.at > reach }.map { it.uri }.toSet() else emptySet()
            val left = if (gone.isEmpty()) k.posts else k.posts.mapValues { (_, all) -> all.filter { it.uri !in gone } }
            k.copy(
                posts = left + found.groupBy { it.by }.mapValues { (did, all) -> (all + left[did].orEmpty()).distinctBy { it.uri }.sortedByDescending { it.at } },
                others = k.others + found.map { it.by }.filter { !own(it) },
                wall = if (on == null && !joins) uris else k.wall - gone + uris,
                next = if (joins) k.next else links.more?.takeIf { links.from.isNotEmpty() },
                cuts = if (joins) k.cuts else if (on == null) emptyList() else k.cuts + k.depth,
                depth = if (joins) k.depth else if (on == null) reach ?: 0 else minOf(k.depth, reach ?: k.depth),
            )
        }
        if (on == null) paged = true
        return true
    }

    /** The shares behind some links, each from the server of whoever wrote it, unless it is known already. A rating can change, so it is read again. */
    private suspend fun fetch(links: Links, lost: java.util.concurrent.atomic.AtomicInteger? = null): List<Post> {
        val at = now()
        return coroutineScope { links.from.distinct().filter { !known.hidden(it.first) }.map { (did, key) -> async {
            val uri = uri(did, client.share, key)
            val had = live.value.post(uri)
            had?.takeIf { !it.rating || did == known.me || did in known.follows } ?: limit.withPermit { try {
                val answer = ask("${book.server(did)}/xrpc/com.atproto.repo.getRecord?" + query(listOf("repo" to did, "collection" to client.share, "rkey" to key)))
                if (answer.ok) answer.json.let { r -> r["value"].obj()?.let { postOf(uri, r.text("cid").orEmpty(), did, it, false, at) } } else null
            } catch (e: IOException) { if (had == null) lost?.incrementAndGet(); had } }
        } }.awaitAll() }.filterNotNull()
    }

    /** Reads whom the people the user follows do follow, once a day or when they follow someone else. */
    private suspend fun nearby() {
        val mine = known.follows
        if (mine == known.nearOf && now() - known.nearAt < 24 * 60 * 60_000) return
        val asked = mine.filter { !known.hidden(it) }.take(CIRCLE)
        val theirs = coroutineScope { asked.map { did -> async { limit.withPermit { try { list(did, client.follow, 100).records.mapNotNull { it.value.text("subject")?.takeIf(AddressBook::isDid) }.toSet() } catch (e: IOException) { null } } } }.awaitAll() }.filterNotNull()
        if (theirs.isEmpty() && asked.isNotEmpty()) return
        val near = theirs.flatten().groupingBy { it }.eachCount().filterKeys { it != known.me && it !in mine }.entries.sortedByDescending { it.value }.take(NEAR).map { it.key }.toSet()
        change { it.copy(near = near, nearAt = now(), nearOf = mine) }
    }

    /** The next page, for someone who reached the end of the last one. */
    suspend fun more() {
        val on = known.next ?: return
        turning.withLock {
            // Whoever waited here may find that it has come already. Not waiting would lose the page after one that is still being finished.
            if (known.next != on) return
            live.update { it.copy(further = true, stuck = false) }
            try {
                val came = page(on)
                try { meet() } catch (e: IOException) { }
                storeSoon()
                live.update { it.copy(stuck = !came) }
            } finally { live.update { it.copy(further = false) } }
        }
    }

    private val heardAt = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** Likes and comments of a share that came onto the screen, unless they were counted a moment ago. */
    suspend fun notice(post: Post) {
        if (post.friends || now() - (heardAt[post.uri] ?: 0) < 10 * 60_000) return
        try { hear(listOf(post)); meet() } catch (e: IOException) { }
    }

    /**
     * The newest shares of people the user does not follow, asked of each of them. It looks at [most] of those who use Backlit:
     * whoever shared last, and each day different others.
     */
    private suspend fun crowd(most: Int) {
        val all = users() ?: return
        val open = all.filter { it != known.me && it !in known.follows && !known.hidden(it) }
        val day = now() / (24 * 60 * 60_000)
        val lively = open.filter { it in known.others }.sortedByDescending { known.posts[it]?.firstOrNull()?.at ?: 0 }.take(most / 2)
        val some = (lively + open.sortedBy { (it + day).hashCode() }).distinct().take(most)
        val now = now()
        coroutineScope { some.map { did -> async { limit.withPermit { try {
            // Asked again only when something changed. The mark of a full reading is another one.
            val mark = ask("${book.server(did)}/xrpc/com.atproto.sync.getLatestCommit?did=${did.percent()}").takeIf { it.ok }?.json?.text("rev")
            if (mark == null || known.marks["some $did"] != mark || did !in known.others) {
                val rows = list(did, client.share, 20).records
                val posts = rows.mapNotNull { postOf(uri(did, client.share, it.key), it.cid, did, it.value, false, now) }
                learnIcons(listOf(did), waiting = false)
                change { k -> k.copy(posts = k.posts + (did to (posts + k.posts[did].orEmpty().filter { old -> rows.size == 20 && posts.isNotEmpty() && old.at < posts.last().at }).distinctBy { p -> p.uri }), marks = if (mark == null) k.marks else k.marks + ("some $did" to mark)) }
            }
        } catch (e: IOException) { /* One stranger's server is no trouble of the user's. */ } } } }.awaitAll() }
        change { k -> k.copy(others = some.toSet() + k.wall.map { it.removePrefix("at://").substringBefore("/") }.filter { it != k.me && it !in k.follows }) }
    }

    /** Which of the two feeds is shown. The larger one is read once it is wanted. */
    suspend fun setEveryone(on: Boolean) { change { it.copy(everyone = on) }; storeSoon(); if (on && known.others.isEmpty()) refresh(force = true) }

    /** A friend whose server has no such room, or who has not let the user in yet, simply has nothing there. */
    private suspend fun roomOf(did: String) { try { readRoom(did).let { heard -> change { it.withRoom(did, heard) } } } catch (e: AtpException) { if (e.code == "SpaceNotFound") change { it.withRoom(did, Heard(now())) } } catch (e: IOException) { } }

    /** What people the user does not follow said about these. Gives back those that could be asked about. */
    private suspend fun hear(posts: List<Post>): Set<String> = coroutineScope {
        val at = now()
        posts.forEach { heardAt[it.uri] = at }
        posts.filter { !it.friends }.map { post ->
            async {
                val likes = limit.withPermit { book.pointers(post.uri, client.like, "subject.uri") } ?: return@async null
                val links = limit.withPermit { book.pointers(post.uri, client.reply, "subject.uri", 50) }
                val said = answers(links, at) { it.subject == post.uri }
                // Someone else's comment the index no longer has was deleted. It is some seconds behind, so what is new may stay.
                val lost = if (links == null || links.more != null) emptySet() else links.from.map { (did, key) -> uri(did, client.reply, key) }.toSet().let { there ->
                    known.replies.filter { it.subject == post.uri && it.by != known.me && it.by !in known.follows && it.uri !in there && it.at < at - 10 * 60_000 }.map { it.uri }.toSet()
                }
                if (post.kind == Kind.VOTE) limit.withPermit { book.votes(post.uri, client.like, known.me, live.value.choice(post.uri)) }?.let { votes -> change { it.copy(polls = it.polls + (post.uri to votes)) } }
                // Everyone who plays along says in their own record how far they are.
                val along = if (post.kind != Kind.ALONG) null else likes.from.distinctBy { it.first }.filter { (did, _) -> did != known.me && !known.hidden(did) }.take(MOST_ALONG).map { (did, key) -> async { limit.withPermit { joinedBy(did, key) } } }.awaitAll().filterNotNull().filter { it.subject == post.uri }
                // The index is some seconds behind, so the user's own heart counts as it stands here.
                change { it.copy(hearts = it.hearts + (post.uri to likes.people - (if (likes.from.any { (did, _) -> did == it.me }) 1 else 0) + it.likes.count { l -> l.subject == post.uri && l.by == it.me }), replies = (said + it.replies).distinctBy { r -> r.uri }.filter { r -> r.uri !in lost },
                    // Who liked something of the user's own is worth knowing by name.
                    likes = if (along != null) it.likes.filter { l -> l.subject != post.uri || l.by == it.me } + along else if (post.by != it.me) it.likes else it.likes.filter { l -> l.subject != post.uri || l.by == it.me || l.by in it.follows } + likedBy(it, post.uri, likes)).without(lost) }
                seek(post, at)
                post.uri.takeIf { links != null }
            }
        }.awaitAll().filterNotNull().toSet()
    }

    /** People the user follows were read already, one by one. */
    private suspend fun joinedBy(did: String, key: String): Like? = try {
        ask("${book.server(did)}/xrpc/com.atproto.repo.getRecord?" + query(listOf("repo" to did, "collection" to client.like, "rkey" to key))).takeIf { it.ok }?.json?.get("value").obj()?.let { likeOf(uri(did, client.like, key), did, it) }
    } catch (e: IOException) { null }

    private fun likedBy(k: Known, uri: String, likes: Links) = likes.from.filter { (did, _) -> did != k.me && did !in k.follows }.distinctBy { it.first }.map { (did, key) -> Like(uri(did, client.like, key), did, uri) }

    /** Looks for comments that were answered but are not here. Either they are read now, or they are gone, and so is what answers them. */
    private suspend fun seek(post: Post, at: Long) {
        val all = known.replies.filter { it.subject == post.uri }
        val there = all.map { it.uri }.toSet()
        val lone = all.mapNotNull { it.parent }.distinct().filter { it !in there && it !in known.gone }.take(20).mapNotNull { up -> shareAt(up, client.reply)?.takeIf { !known.hidden(it.first) }?.let { up to it } }
        if (lone.isEmpty()) return
        val gone = mutableSetOf<String>(); val found = mutableListOf<Reply>()
        for ((up, where) in lone) try {
            val answer = limit.withPermit { ask("${book.server(where.first)}/xrpc/com.atproto.repo.getRecord?" + query(listOf("repo" to where.first, "collection" to client.reply, "rkey" to where.second))) }
            if (answer.ok) answer.json.let { r -> r["value"].obj()?.let { replyOf(up, where.first, it, false, at, r.text("cid").orEmpty()) } }?.takeIf { it.subject == post.uri }?.let(found::add)
            else if (answer.status == 400 || answer.status == 404) gone += up
        } catch (e: IOException) { /* Nobody knows, so what answers it stays. */ }
        change { k -> k.copy(replies = (found + k.replies).distinctBy { it.uri }).without(gone) }
    }

    /** Comments whose [path] points at [on] and that are not known yet, each from the server of whoever wrote it. */
    private suspend fun answers(on: String, path: String, at: Long, fits: (Reply) -> Boolean) = answers(limit.withPermit { book.pointers(on, client.reply, path, 50) }, at, fits)

    private suspend fun answers(links: Links?, at: Long, fits: (Reply) -> Boolean): List<Reply> =
        links?.from.orEmpty().filter { (did, key) -> !known.hidden(did) && known.replies.none { it.cid.isNotEmpty() && it.uri == uri(did, client.reply, key) } }.mapNotNull { (did, key) ->
            limit.withPermit { try {
                ask("${book.server(did)}/xrpc/com.atproto.repo.getRecord?" + query(listOf("repo" to did, "collection" to client.reply, "rkey" to key))).takeIf { it.ok }?.json
                    ?.let { r -> r["value"].obj()?.let { replyOf(uri(did, client.reply, key), did, it, false, at, r.text("cid").orEmpty()) } }?.takeIf(fits)
            } catch (e: IOException) { null } }
        }

    /** What was said about these comments: who likes them, and who answered. */
    private suspend fun listen(replies: List<Reply>) = coroutineScope {
        val at = now()
        replies.map { reply -> async {
            val likes = limit.withPermit { book.pointers(reply.uri, client.like, "subject.uri") } ?: return@async
            val said = if (reply.by == known.me) answers(reply.uri, "parent.uri", at) { it.parent == reply.uri } else emptyList()
            change { it.copy(
                hearts = it.hearts + (reply.uri to likes.people - (if (likes.from.any { (did, _) -> did == it.me }) 1 else 0) + it.likes.count { l -> l.subject == reply.uri && l.by == it.me }), replies = (said + it.replies).distinctBy { r -> r.uri },
                likes = if (reply.by != it.me) it.likes else it.likes.filter { l -> l.subject != reply.uri || l.by == it.me || l.by in it.follows } + likedBy(it, reply.uri, likes),
            ) }
        } }.awaitAll()
        Unit
    }

    /**
     * Learns the names and pictures of everyone on the screen. The user's own, and those of [more], are looked at each time, so a new
     * picture on Bluesky shows here right away. Others are asked about once a day, or when the user pulls to look [anew].
     */
    private suspend fun meet(more: Collection<String> = emptyList(), anew: Boolean = false) {
        val all = known
        val close = more + listOfNotNull(all.me)
        val soon = now() - 60_000; val old = if (anew) soon else now() - 24 * 60 * 60_000
        val unknown = (all.follows + all.others + all.replies.map { it.by } + all.followers.take(100) + all.activityBy() + close).filter { (all.people[it]?.askedAt ?: 0) < if (it in close) soon else old }.toSet()
        if (unknown.isEmpty()) return
        val met = book.people(unknown, now()).associateBy { it.did }
        // Someone without a Bluesky profile keeps what is known, and is not asked about again today.
        change { it.copy(people = it.people + unknown.associateWith { did -> met[did] ?: (it.people[did]?.takeIf { _ -> did in it.follows } ?: Person(did)).copy(askedAt = now()) }) }
        // What the user picked is known here. Asking while a new pick is on its way could bring back the old one.
        learnIcons(unknown.filter { it != all.me || anew || it !in all.icons })
    }

    /** Everything about one person, for their page. */
    suspend fun visit(did: String) = doing {
        visited += did
        meet(listOf(did))
        readPerson(did, always = true)?.let { read -> change { it.with(did, read) } }
        if (did in known.friends || did == known.me) roomOf(did)
    }

    /** What was said about one share. */
    suspend fun open(post: Post) = doing {
        if (post.friends) roomOf(post.by) else {
            // The words may have been changed since it was read.
            if (post.by != known.me) getPost(post.by, post.key)?.let { fresh -> change { k -> k.copy(posts = k.posts + (post.by to k.posts[post.by].orEmpty().map { if (it.uri == fresh.uri) fresh else it })) } }
            hear(listOf(post))
            listen(live.value.replies(post.uri).takeLast(20))
        }
        meet()
    }

    private suspend fun getPost(did: String, key: String): Post? {
        val answer = ask("${book.server(did)}/xrpc/com.atproto.repo.getRecord?" + query(listOf("repo" to did, "collection" to client.share, "rkey" to key)))
        if (answer.status == 400 || answer.status == 404) return null
        return answer.orThrow().json.let { r -> r["value"].obj()?.let { postOf(uri(did, client.share, key), r.text("cid").orEmpty(), did, it, false, now()) } }
    }

    /** One public share by its address, for a link or something the feed no longer holds. Null when it is gone. */
    suspend fun find(uri: String): Post? = doing {
        val (did, key) = shareAt(uri, client.share) ?: return@doing null
        if (known.hidden(did)) return@doing null
        val found = getPost(did, key) ?: return@doing null
        visited += did
        change { k -> k.copy(posts = k.posts + (did to (listOf(found) + k.posts[did].orEmpty()).distinctBy { it.uri }.sortedByDescending { it.at })) }
        meet(listOf(did))
        found
    }

    /** The user has seen what is new. */
    suspend fun looked() { change { it.copy(lookedAt = now()) }; storeSoon() }

    /** Pictures of other people are only here to be quick. When they are more than [SHELF] bytes, those not looked at for longest go. */
    private fun File.roomy() {
        val all = walkTopDown().filter { it.isFile }.sortedByDescending { it.lastModified() }
        var size = 0L
        all.forEach { size += it.length(); if (size > SHELF) it.delete() }
    }
    private fun shelf(did: String) = File(pictures, fileOf(did)).apply { mkdirs() }

    /** The picture of a share as a file, or null when there is none. */
    suspend fun picture(name: String, by: String, friends: Boolean): File? = withContext(Dispatchers.IO) {
        // A server can call its picture anything, so each person has a place of their own.
        val place = shelf(by)
        val file = File(place, name)
        if (file.exists()) return@withContext file.also { if (it.lastModified() < now() - 24 * 60 * 60_000) it.setLastModified(now()) }
        try {
            limit.withPermit {
                val bytes = if (friends) inRoom(by, "com.atproto.space.getBlob", listOf("repo" to by, "cid" to name), by, MOST_PICTURE).body
                else ask("${book.server(by)}/xrpc/com.atproto.sync.getBlob?" + query(listOf("did" to by, "cid" to name)), most = MOST_PICTURE).let { first ->
                    // Some servers keep their pictures elsewhere and only say where.
                    first.header("location")?.takeIf { first.status in 301..308 && it.startsWith("https://") }?.let { ask(it, most = MOST_PICTURE) } ?: first
                }.orThrow().body
                val part = File.createTempFile("picture", null, place)
                part.writeBytes(bytes)
                part.renameTo(file)
            }
            file
        } catch (e: IOException) { null }
    }

    // Finding people

    @Volatile private var here: Pair<Long, Set<String>>? = null

    /** Whoever looks for people wants the newest, and the feed can do with a list some minutes old. */
    private suspend fun users(old: Long = 10 * 60_000): Set<String>? = here?.takeIf { it.first > now() - old }?.second ?: book.keepers(client.profile)?.also { here = now() to it }

    private suspend fun isHere(did: String): Boolean = here?.second?.contains(did) == true || try { ask("${book.server(did)}/xrpc/com.atproto.repo.getRecord?" + query(listOf("repo" to did, "collection" to client.profile, "rkey" to "self"))).ok } catch (e: IOException) { false }

    suspend fun suggestions(): Suggestions = doing {
        val me = known.me ?: return@doing Suggestions(emptyList(), null, true)
        val all = users(old = 30_000)
        fun fresh(did: String) = did != me && did !in known.follows && !known.hidden(did)
        val mine = book.follows(me).filter { fresh(it.did) }
        val fromBluesky = if (all != null) mine.filter { it.did in all } else coroutineScope { mine.take(60).map { p -> async { p.takeIf { limit.withPermit { isHere(p.did) } } } }.awaitAll().filterNotNull() }
        // The one whose follows add most, so the page stays short.
        val through = coroutineScope { known.follows.filter { !known.hidden(it) }.take(30).map { did -> async { limit.withPermit { try { did to list(did, client.follow, 100).records.mapNotNull { it.value.text("subject")?.takeIf(AddressBook::isDid) } } catch (e: IOException) { null } } } }.awaitAll() }.filterNotNull()
            .map { (did, theirs) -> did to theirs.filter { d -> fresh(d) && fromBluesky.none { it.did == d } }.take(20) }.filter { it.second.isNotEmpty() }.maxByOrNull { it.second.size }
        learnIcons(fromBluesky.take(100).map { it.did } + through?.second.orEmpty())
        val named = through?.let { (did, theirs) -> live.value.person(did) to book.people(theirs, now()) }?.takeIf { it.second.isNotEmpty() }
        Suggestions(fromBluesky.take(100), named, all != null)
    }

    suspend fun search(words: String): List<Found> = doing {
        val people = book.search(words, now()).filter { it.did != known.me && !known.hidden(it.did) }
        users()
        val found = coroutineScope { people.map { p -> async { Found(p, limit.withPermit { isHere(p.did) }) } }.awaitAll() }.sortedByDescending { it.here }
        learnIcons(found.filter { it.here }.map { it.person.did })
        found
    }

    // Doing

    suspend fun follow(person: Person) = doing {
        change { it.copy(people = it.people + (person.did to person)) }
        put(client.follow, person.did, buildJsonObject { put("\$type", client.follow); put("subject", person.did); put("createdAt", stamp()) })
        touch(uri(known.me!!, client.follow, person.did))
        change { it.copy(follows = it.follows + person.did) }
        readPerson(person.did, always = true)?.let { read -> change { it.with(person.did, read) } }
        try { openRoom(); if (person.did in known.friends) roomOf(person.did) } catch (e: AtpException) { if (e.code == Account.ENDED) throw e }
    }

    suspend fun unfollow(did: String) = doing {
        delete(uri(known.me!!, client.follow, did))
        change { it.copy(follows = it.follows - did) }
        lockOut(did)
    }

    private suspend fun lockOut(did: String) { if (known.friendsWork == true) letOut(listOf(did)); change { it.withRoom(did, Heard(now() + 1)) } }

    /** Hides someone here and now, even without a connection. The rest is made up for at the next refresh. */
    suspend fun block(did: String) {
        change { it.copy(blocked = it.blocked + did) }
        store()
        doing { if (did in known.follows) unfollow(did) else lockOut(did) }
    }

    suspend fun unblock(did: String) { change { it.copy(blocked = it.blocked - did) }; store() }

    /** Nobody but this phone learns of these three. */
    suspend fun mute(did: String, on: Boolean) { change { it.copy(muted = if (on) it.muted + did else it.muted - did) }; storeSoon() }
    suspend fun muteGame(title: String, on: Boolean) { change { it.copy(mutedGames = if (on) it.mutedGames + (core(title) to title) else it.mutedGames - core(title)) }; storeSoon() }
    suspend fun save(list: Post, on: Boolean) { change { it.copy(saved = listOfNotNull(list.takeIf { on }) + it.saved.filter { l -> l.uri != list.uri }) }; storeSoon() }

    fun setAudience(audience: Audience) = change { it.copy(audience = audience) }

    /**
     * Shares a game or a list. With [Audience.BLUESKY] it is also posted there first, with [image] and [words], so the share can say where the post is.
     */
    suspend fun share(draft: Draft, audience: Audience, words: String = "", image: ByteArray? = null, size: Pair<Int, Int> = 2 to 3, alt: String = ""): Post = doing {
        val me = known.me ?: throw AtpException(401, Account.ENDED, "Signed out")
        val cover = draft.cover?.let { upload(it) }
        val covers = draft.games.map { (_, jpeg) -> jpeg?.let { upload(it) } }
        val shot = draft.shot?.let { upload(it) }
        val post = if (audience == Audience.BLUESKY) create(Client.POST, buildJsonObject {
            put("\$type", Client.POST); put("text", fitting(words)); put("createdAt", stamp())
            // Bluesky has nothing that hides a picture until it is tapped, so one with spoilers stays in Backlit.
            val shown = listOfNotNull(image?.let { upload(it) }?.let { Triple(it, size, alt) }, shot?.takeIf { !draft.spoilers }?.let { Triple(it, draft.shotSize, tr("Screenshot from {1}", draft.title)) })
            if (shown.isNotEmpty()) put("embed", buildJsonObject {
                put("\$type", "app.bsky.embed.images")
                put("images", buildJsonArray { shown.forEach { (blob, sides, says) -> add(buildJsonObject { put("alt", says); put("image", blob); put("aspectRatio", buildJsonObject { put("width", sides.first); put("height", sides.second) }) }) } })
            })
        }).text("uri") else null
        val friends = audience == Audience.FRIENDS
        val record = recordOf(draft, client.share, cover, covers, post, now(), marked = !friends, shot = shot?.let { shotOf(it, draft.shotSize) })
        val answer = try { create(client.share, record, me.takeIf { friends }) } catch (e: IOException) {
            // Half of it would be a post nobody can find again from here.
            if (post != null) try { delete(post); unsend(client.share, record)?.let { delete(it) } } catch (again: IOException) { }
            throw e
        }
        val made = postOf(answer.text("uri").orEmpty(), answer.text("cid").orEmpty(), me, record, friends, now()) ?: throw AtpException(0, "Unreadable", "The share cannot be read back")
        val before = if (made.rating) ratingsOf(made.about).filter { it.uri != made.uri } else emptyList()
        touch(made.uri)
        change { it.copy(posts = it.posts + (me to (listOf(made) + it.posts[me].orEmpty()).distinctBy { p -> p.uri }), audience = if (audience == Audience.BLUESKY) Audience.BACKLIT else audience) }
        if (made.rating) { retire(before); recount(made.title, before, made) }
        made
    }

    // Ratings

    private fun ratingsOf(about: String) = known.posts[known.me].orEmpty().filter { it.rating && it.about == about }

    /** The record behind a share, with everything in it that this version of the app may not know. Null when it is gone, which is more than a server that is busy. */
    private suspend fun raw(post: Post): JsonObject? =
        if (post.friends) roomRows(post.by, post.by, client.share).find { it.key == post.uri }?.value
        else ask("${book.server(post.by)}/xrpc/com.atproto.repo.getRecord?" + query(listOf("repo" to post.by, "collection" to client.share, "rkey" to post.key))).let { if (it.status == 400 || it.status == 404) null else it.orThrow().json["value"].obj() }

    private suspend fun overwrite(post: Post, record: JsonObject) = if (post.friends) inOwnRoom(client.share, post.key, record) else put(client.share, post.key, record)

    /** A score changed again within a day takes the place of the last one. */
    private val CORRECTS = 24 * 60 * 60_000L

    /** Whether nobody would miss this share. Likes that could not be counted may be there. */
    private suspend fun lonely(post: Post) = post.bluesky == null && (post.uri in hear(listOf(post)) || post.friends) && live.value.hearts(post.uri) + known.replies.count { it.subject == post.uri } == 0

    /**
     * Older ratings make room for a new one. What someone liked or answered stays as an ordinary share, and no longer counts.
     * So does one with a screenshot, unless that [moved] to the new one.
     */
    private suspend fun retire(old: List<Post>, keep: Boolean = false, moved: Boolean = false) {
        for (post in old) try {
            val kept = if (!keep && (post.shot == null || moved) && lonely(post)) null else raw(post)
            if (kept == null) delete(post.uri) else overwrite(post, JsonObject(kept - "rating" - "scored" - "said"))
            touch(post.uri)
            change { k -> k.copy(posts = k.posts + (post.by to k.posts[post.by].orEmpty().mapNotNull { if (it.uri != post.uri) it else if (kept == null) null else it.copy(rating = false) })) }
        } catch (e: IOException) { /* The new one is out. This one makes room the next time. */ }
    }

    /** The index needs a moment to notice, and the user should not have to wait for their own score. */
    private fun recount(title: String, before: List<Post>, after: Post?) = change { k ->
        val mark = markOf(title)
        val tally = k.tallies[mark] ?: return@change k
        k.copy(tallies = k.tallies + (mark to tally.with(before.firstOrNull { !it.friends }?.tenths, after?.takeIf { !it.friends }?.tenths).copy(at = now())), felt = k.felt - mark)
    }

    /** Remembers who sees new scores from now on. */
    suspend fun setRates(to: Seen) { change { it.copy(rates = to) }; storeSoon() }

    /** Whether the user's own shares were read, so that a rating finds the one before it. */
    private suspend fun knowMine(me: String) { if (me !in known.marks) readPerson(me, always = true)?.let { read -> change { it.with(me, read) } } }

    /**
     * Shows a score and a review to others, changes what is there, or takes it back. Every game has one rating, and likes and comments stay with it.
     * What was written for the first time, or a game that was finished since, is news again and goes to the top.
     * So is another score given [again]: it gets a post of its own, and the one before it stays, unless it was given within the last day and nobody has said anything to it.
     */
    suspend fun rate(draft: Draft, to: Seen, again: Boolean = false) = doing {
        val me = known.me ?: throw AtpException(401, Account.ENDED, "Signed out")
        knowMine(me)
        val old = ratingsOf(core(draft.title))
        val friends = to == Seen.FRIENDS
        val same = old.find { it.friends == friends }?.takeIf { to != Seen.PHONE }
        // One that was to make room before and could not.
        val spare = old.filter { it != same && to != Seen.PHONE && it.friends == friends }
        val gone = old.filter { it != same && it !in spare }
        var made: Post? = null
        if (to != Seen.PHONE) {
            val changed = again && same?.tenths != null && draft.tenths != null && same.tenths != draft.tenths
            val fresh = same != null && now() - same.at < CORRECTS
            val news = changed || same == null || same.kind != draft.kind || same.words.isEmpty() && draft.words.isNotBlank()
            val had = same?.let { raw(it) }
            val cover = had?.get("cover").obj() ?: draft.cover?.let { upload(it) }
            // The screenshot stays with the rating, unless the one that has it goes on as a post of its own.
            val moves = news && !(changed && !fresh) && same?.shot != null && lonely(same)
            val shot = had?.get("shot").obj().takeIf { !news || moves }
            val record = recordOf(draft, client.share, cover, emptyList(), same?.bluesky.takeIf { !news }, if (news) now() else same!!.at, marked = !friends, before = if (changed && !fresh) same!!.tenths else if (changed) same!!.before ?: same.tenths else same?.before, shot = shot).let { if (shot != null && same!!.spoilers && draft.words.isBlank()) JsonObject(it + ("spoilers" to JsonPrimitive(true))) else it }
            val answer = if (!news) overwrite(same!!, record) else create(client.share, record, me.takeIf { friends })
            made = postOf(if (news) answer.text("uri").orEmpty() else same!!.uri, answer.text("cid").orEmpty(), me, record, friends, now()) ?: throw AtpException(0, "Unreadable", "The rating cannot be read back")
            touch(made.uri)
            change { k -> k.copy(posts = k.posts + (me to (k.posts[me].orEmpty().filter { it.uri != made.uri } + made).sortedByDescending { it.at })) }
            if (news) retire(listOfNotNull(same), keep = changed && !fresh, moved = moves)
            retire(spare)
        }
        // Someone who takes a score back wants all of it gone, whatever others said about it.
        gone.forEach { post -> delete(post.uri); change { k -> k.copy(posts = k.posts + (me to k.posts[me].orEmpty().filter { it.uri != post.uri })) } }
        recount(draft.title, old, made)
    }

    fun owe(games: Map<Long, Boolean>, due: Map<Long, Due> = emptyMap()) {
        change { k -> k.copy(owed = k.owed + games.mapValues { (id, first) -> first || k.owed[id] == true }, due = k.due + due) }
        asked.update { it + 1 }
    }

    /** Counts every [owe]. A game that was paid and is owed again at once looks the same as one nobody touched. */
    val asked = kotlinx.coroutines.flow.MutableStateFlow(0)
    suspend fun keepOwed() = store()
    fun paid(id: Long) = change { it.copy(owed = it.owed - id, due = it.due - id) }

    /** What the posts of someone who came back can tell the library was offered, or there was nothing. */
    suspend fun returned() { change { it.copy(returning = false) }; storeSoon() }

    /** Counts the ratings of a game, unless that was done a moment ago. */
    suspend fun count(title: String): Tally? {
        if (known.me == null) return null
        val mark = markOf(title)
        known.tallies[mark]?.takeIf { now() - it.at < 10 * 60_000 }?.let { return it }
        val scores = book.scores(mark, client.share) ?: return known.tallies[mark]
        val tally = Tally(scores, now())
        change { k -> k.copy(tallies = (k.tallies + (mark to tally)).let { all -> if (all.size <= 300) all else all.entries.sortedByDescending { it.value.at }.take(200).associate { it.toPair() } }) }
        return tally
    }

    /** Learns how a game feels to others, unless that was done a moment ago. */
    suspend fun feel(title: String) {
        val mark = markOf(title)
        if (known.me == null || now() - (known.felt[mark]?.at ?: 0) < 10 * 60_000) return
        val felt = book.feels(mark, client.share)?.copy(at = now()) ?: return
        change { k -> k.copy(felt = (k.felt + (mark to felt)).let { all -> if (all.size <= 300) all else all.entries.sortedByDescending { it.value.at }.take(200).associate { it.toPair() } }) }
    }

    /** Finds games that people said feel like this, those most of them did first. */
    suspend fun feeling(word: String) {
        if (known.me == null || word in live.value.feeling) return
        live.update { it.copy(feeling = it.feeling + (word to null)) }
        val links = book.pointers(feelMark(word), client.share, "feels[]", 100)
        if (links == null) { live.update { it.copy(feeling = it.feeling - word) }; return }
        val at = now()
        val found = fetch(links).filter { !later(it.uri, at) && word in it.feels && !known.quiet(it) }.groupBy { it.about }.values.map { all -> (all.find { it.cover != null } ?: all.first()) to all.distinctBy { it.by }.size }
        live.update { it.copy(feeling = it.feeling + (word to found.sortedByDescending { f -> f.second }.map { f -> f.first })) }
    }

    /** Reviews of a game, newest first. The first page, or with [further] the one after those already read. */
    suspend fun talk(title: String, further: Boolean = false) {
        if (known.me == null) return
        val mark = markOf(title)
        val had = live.value.talks[mark]
        if (had?.busy == true || (if (further) had?.next == null else had != null && now() - had.at < 60_000)) return
        fun set(talk: Talk) = live.update { it.copy(talks = it.talks + (mark to talk)) }
        set((had ?: Talk()).copy(busy = true))
        try {
            val links = book.pointers(mark, client.share, "said", PAGE, had?.next.takeIf { further })
            if (links == null) { set((had ?: Talk()).copy(busy = false)); return }
            val at = now()
            val found = fetch(links).filter { !later(it.uri, at) && it.rating && it.words.isNotEmpty() && markOf(it.title) == mark }
            visited += found.map { it.by }
            change { k -> k.copy(posts = k.posts + found.groupBy { it.by }.mapValues { (did, all) -> (all + k.posts[did].orEmpty()).distinctBy { it.uri }.sortedByDescending { it.at } }) }
            set(Talk((if (further) had!!.uris else emptyList()).plus(found.map { it.uri }).distinct(), links.total, links.more, true, now()))
            meet(found.map { it.by })
            hear(found.filter { now() - (heardAt[it.uri] ?: 0) > 10 * 60_000 })
            taste(found.map { it.by })
        } catch (e: IOException) { } finally { live.value.talks[mark]?.let { set(it.copy(busy = false)) } }
    }

    /** Reads the scores of a few people, once while the app is open. Those of the people followed are here already. */
    suspend fun tasteAround() = taste(known.let { k -> (k.near + k.others).filter { k.posts[it].orEmpty().count { p -> p.tenths != null } < 3 } + k.near })

    private suspend fun taste(who: List<String>) = coroutineScope {
        val asked = who.distinct().filter { it != known.me && it !in known.follows && it !in live.value.tastes && !known.hidden(it) }.take((TASTED - live.value.tastes.size).coerceIn(0, 20))
        asked.map { did -> async { limit.withPermit { try {
            val at = now()
            val rated = list(did, client.share, 100).records.mapNotNull { postOf(uri(did, client.share, it.key), it.cid, did, it.value, false, at) }.filter { it.ofGame && it.tenths != null }
            live.update { it.copy(tastes = it.tastes + (did to rated)) }
        } catch (e: IOException) { /* Their review stands there all the same. */ } } } }.awaitAll()
        Unit
    }

    /** Which of the games people here talk about have the best ratings. */
    suspend fun findBest() {
        if (known.me == null || now() - (live.value.best?.at ?: 0) < 10 * 60_000) return
        val rated = (live.value.everyone + live.value.following).distinctBy { it.uri }.filter { it.rating && !it.friends && it.tenths != null }.groupBy { it.about }.values
        val asked = rated.sortedWith(compareByDescending<List<Post>> { all -> all.distinctBy { it.by }.size }.thenByDescending { all -> all.map { it.tenths!! }.average() }).take(CANDIDATES)
        val found = coroutineScope { asked.map { all -> async { limit.withPermit { count(all.first().title) }?.takeIf { it.enough }?.let { (all.find { p -> p.cover != null } ?: all.first()) to it } } }.awaitAll() }.filterNotNull()
        live.update { it.copy(best = Best(found.sortedWith(compareByDescending<Pair<Post, Tally>> { it.second.average }.thenByDescending { it.second.count }).take(9), now())) }
        storeSoon()
    }

    /** Says that the year's goal is reached. Once a year, and never again when the user deletes it. */
    suspend fun tell(draft: Draft) = doing {
        val me = known.me ?: return@doing
        val key = "goal-${draft.year}"
        val covers = draft.games.map { (_, jpeg) -> jpeg?.let { upload(it) } }
        val record = recordOf(draft, client.share, null, covers, null, now(), marked = true)
        val answer = put(client.share, key, record)
        postOf(answer.text("uri").orEmpty(), answer.text("cid").orEmpty(), me, record, false, now())?.let { made -> change { it.copy(posts = it.posts + (me to listOf(made) + it.posts[me].orEmpty().filter { p -> p.uri != made.uri })) } }
        change { it.copy(told = it.told + draft.year!!) }
    }

    private suspend fun inOwnRoom(kind: String, key: String, record: JsonObject, owner: String = known.me!!): JsonObject =
        account.call("com.atproto.space.putRecord", body = Body.json(buildJsonObject { put("space", room(owner)); put("repo", known.me); put("collection", kind); put("rkey", key); put("record", record) })).json

    /** Takes a share back, and the post on Bluesky with it. */
    suspend fun remove(post: Post) = doing {
        delete(post.uri)
        if (post.bluesky != null) try { delete(post.bluesky) } catch (e: AtpException) { if (e.code == Account.ENDED) throw e }
        change { it.copy(posts = it.posts + (post.by to it.posts[post.by].orEmpty().filter { p -> p.uri != post.uri })) }
        if (post.rating) recount(post.title, listOf(post), null)
    }

    private fun pointer(uri: String, cid: String) = buildJsonObject { put("uri", uri); if (cid.isNotEmpty()) put("cid", cid) }

    /** Gives a heart or takes it back. The screen changes at once, and back again if it did not work. */
    suspend fun like(post: Post, on: Boolean) = heart(post.uri, post.cid, post.friends, on)
    suspend fun like(reply: Reply, on: Boolean) = heart(reply.uri, reply.cid, reply.friends, on)

    /** Votes for a game, for another one than before, or with null for none any more. */
    suspend fun vote(post: Post, choice: Int?) = heart(post.uri, post.cid, post.friends, choice != null, choice)

    /** Plays along, and says how far the user is. Null takes them out again. */
    suspend fun along(post: Post, reached: Reached?) = heart(post.uri, post.cid, post.friends, reached != null, 0, reached)

    private suspend fun heart(subject: String, cid: String, friends: Boolean, on: Boolean, choice: Int? = null, reached: Reached? = null) {
        val me = known.me ?: return
        // What is between friends stays in the room it is in.
        val owner = if (friends) subject.split("/")[1] else me
        val before = known.likes.filter { it.subject == subject && it.by == me }
        val key = sha256(subject.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
        val uri = if (friends) "${room(owner)}/$me/${client.like}/$key" else uri(me, client.like, key)
        fun set(all: List<Like>) = change { k -> k.copy(likes = k.likes.filter { !(it.subject == subject && it.by == me) } + all, hearts = k.hearts[subject]?.let { n -> k.hearts + (subject to (n + all.size - k.likes.count { it.subject == subject && it.by == me }).coerceAtLeast(0)) } ?: k.hearts) }
        touch(uri)
        set(if (on) listOf(Like(uri, me, subject, choice, reached?.progress, reached?.minutes, reached?.done == true)) else emptyList())
        try {
            doing {
                if (on) buildJsonObject { put("\$type", client.like); put("subject", pointer(subject, cid)); choice?.let { put("choice", choiceOf(it)) }; reached?.progress?.let { put("progress", it) }; reached?.minutes?.let { put("minutes", it) }; if (reached?.done == true) put("done", true); put("createdAt", stamp()) }.let { if (friends) inOwnRoom(client.like, key, it, owner) else put(client.like, key, it) }
                else delete(uri)
                touch(uri)
            }
        } catch (e: SocialException) { set(before); throw e }
    }

    /** Says something about a share, or answers [to] a comment on it. */
    suspend fun reply(post: Post, text: String, to: Reply? = null): Reply = doing {
        val me = known.me!!
        val record = buildJsonObject {
            put("\$type", client.reply); put("subject", pointer(post.uri, post.cid)); if (to != null) put("parent", pointer(to.uri, to.cid))
            put("text", text.trim().take(MOST_REPLY)); put("createdAt", stamp())
        }
        val answer = create(client.reply, record, post.by.takeIf { post.friends })
        val made = replyOf(answer.text("uri").orEmpty(), me, record, post.friends, now(), answer.text("cid").orEmpty()) ?: throw AtpException(0, "Unreadable", "The reply cannot be read back")
        touch(made.uri)
        change { it.copy(replies = (it.replies + made).distinctBy { r -> r.uri }) }
        made
    }

    /** Changes the words of a share where it stands, so likes and comments stay with it. A copy on Bluesky cannot be changed. */
    suspend fun edit(post: Post, words: String, spoilers: Boolean): Post = doing {
        val me = known.me ?: throw AtpException(401, Account.ENDED, "Signed out")
        val had = raw(post) ?: throw AtpException(0, "Gone", "The share is not there any more")
        val text = tidy(words, MOST_WORDS, lines = true)
        val record = JsonObject(had - "text" - "spoilers" + buildJsonObject { if (text.isNotEmpty()) put("text", text); if (spoilers && (text.isNotEmpty() || post.shot != null)) put("spoilers", true); put("editedAt", stamp()) })
        val answer = overwrite(post, record)
        val made = postOf(post.uri, answer.text("cid").orEmpty(), me, record, post.friends, now()) ?: throw AtpException(0, "Unreadable", "The share cannot be read back")
        touch(made.uri)
        change { k -> k.copy(posts = k.posts + (me to k.posts[me].orEmpty().map { if (it.uri == post.uri) made else it })) }
        made
    }

    /**
     * Deletes a comment of the user's and what was said below it. The user's own answers there are deleted as well. Those of others are
     * on their servers and stay there, but no Backlit shows an answer to something that is gone.
     */
    suspend fun remove(reply: Reply) = doing {
        val own = below(reply.uri, known.replies).filter { it.by == known.me }
        delete(reply.uri)
        // One that cannot be deleted right now is out of sight all the same.
        val left = own.filter { try { delete(it.uri); false } catch (e: IOException) { true } }.map { it.uri }.toSet()
        val gone = own.map { it.uri }.toSet() - left + reply.uri
        change { k -> k.copy(replies = k.replies.filter { it.uri !in gone }).without(gone) }
    }

    /** Tells Bluesky's moderators about a person, or about one public share of theirs. */
    suspend fun report(did: String, reason: Reason, words: String, post: Post? = null) = doing {
        account.call("com.atproto.moderation.createReport", headers = mapOf("atproto-proxy" to hosts.moderation), body = Body.json(buildJsonObject {
            put("reasonType", "com.atproto.moderation.defs#${reason.id}")
            put("reason", listOf("Shared in Backlit, a game tracker.", words.trim()).filter { it.isNotEmpty() }.joinToString(" ").take(2000))
            put("subject", if (post != null && !post.friends) buildJsonObject { put("\$type", "com.atproto.repo.strongRef"); put("uri", post.uri); put("cid", post.cid) } else buildJsonObject { put("\$type", "com.atproto.admin.defs#repoRef"); put("did", did) })
        }))
        Unit
    }

    private companion object {
        const val MOST_PICTURE = 2_000_000
        const val SHELF = 100_000_000L
        /** How many people are asked one by one, beside those the user follows. */
        const val CROWD = 40
        /** How many of the people followed are asked whom they follow, and how many of those are kept. */
        private const val CIRCLE = 40
        private const val NEAR = 1_000
        const val PAGE = 40
        /** How many of those who play along are read. */
        private const val MOST_ALONG = 50
        /** How many pages of the index are read at once when one account fills them. */
        const val FURTHER = 5
        /** How many games of a shelf come with their picture. */
        const val PICTURED = 9
        const val CANDIDATES = 12
        /** Of how many people the scores are read while the app is open. */
        const val TASTED = 60
        const val KEYS = "234567abcdefghijklmnopqrstuvwxyz"
    }
}

enum class Reason(val id: String, val english: String) { SPAM("reasonSpam", mark("Spam")), RUDE("reasonRude", mark("Rude or harassing")), SEXUAL("reasonSexual", mark("Sexual content")), ILLEGAL("reasonViolation", mark("Against the law")), OTHER("reasonOther", mark("Something else")); val label get() = tr(english) }

/** Compares what someone shared with the user's own scores, on this phone. [mine] is the core of a title to its game and score. */
fun common(posts: List<Post>, mine: Map<String, Pair<Long, Int>>): Common = Common(
    posts.sortedByDescending { it.at }.filter { it.kind != Kind.LIST && it.tenths != null }.map { core(it.title) to it }.distinctBy { it.first }
        .mapNotNull { (key, post) -> mine[key]?.let { (id, score) -> Common.Pair(post.title, score, post.tenths!!, id, post) } }.sortedWith(compareBy({ it.apart }, { -it.theirs })),
)
