package app.backlit.social

import android.content.Context
import app.backlit.noRoom
import app.backlit.data.Covers
import app.backlit.data.GameEntry
import app.backlit.data.Kept
import app.backlit.data.Library
import app.backlit.data.Settings
import app.backlit.data.lenient
import app.backlit.tr
import app.backlit.trn
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** How the copy in the user's account is doing. */
data class Copy(
    /** Their account takes it and they agreed. */
    val on: Boolean = false,
    /** All of the library is there, so nothing is lost with this phone. */
    val safe: Boolean = false,
    val busy: Boolean = false,
    /** Something did not get through and is sent later. */
    val waiting: Boolean = false,
    /** The library on this phone belongs to another account, and the user has not said what to do. */
    val stranger: Boolean = false,
    /** They said it stays out of this one. */
    val declined: Boolean = false,
    /** There was a library in the account already. */
    val found: Boolean = false,
    /** It was kept in an account whose sign-in has run out, so what changes now is only on this phone. */
    val ended: Boolean = false,
    /** When all of it was there last. */
    val at: Long = 0,
)

/**
 * The whole library, kept in the user's own Bluesky account where only they can read it, and on every phone they sign in on.
 * It is sent when something changes and read when the app opens or Home is refreshed. Nothing of it is ever a post.
 */
class Vault(
    context: Context, private val social: Social, private val library: Library, private val covers: Covers, private val settings: Settings,
    private val scope: CoroutineScope, private val settles: Long = 4_000, private val now: () -> Long = System::currentTimeMillis,
) {
    private val client = social.client
    private val folder = File(context.filesDir, "vault")
    private val live = MutableStateFlow(Copy())
    val state = live.asStateFlow()
    private val turn = Mutex()
    @Volatile private var dirty = false
    @Volatile private var restUntil = 0L
    @Volatile private var lookedAt = 0L

    /** One record there and the game it is here. [mark] tells what the record says, and [cid] which version of it that is. Without one it was never seen there. */
    @Serializable
    private data class Held(val id: Long = 0, val cid: String = "", val mark: String = "", val gone: Boolean = false, /** It says things this version of the app does not know. */ val more: Boolean = false, /** What the server would not take, and how often. */ val refused: String = "", val tries: Int = 0)

    @Serializable
    private data class Index(
        val did: String, val open: Boolean = false, /** When the server said it keeps no such thing. */ val refusedAt: Long = 0, val rev: String = "", val games: Map<String, Held> = emptyMap(), val extras: Held = Held(),
        /** Pictures the server has, by the name of their file. */
        val blobs: Map<String, JsonObject> = emptyMap(), val done: Boolean = false, val declined: Boolean = false, val at: Long = 0, /** The last number a game had. */ val high: Long = 0,
    )

    // Files

    private fun placeOf(did: String) = File(folder, sha256(did.toByteArray()).take(12).joinToString("") { "%02x".format(it) })
    private fun write(file: File, text: String) {
        file.parentFile?.mkdirs()
        val fresh = File(file.path + ".new")
        fresh.writeText(text)
        if (!fresh.renameTo(file)) { file.delete(); fresh.renameTo(file) }
    }

    private fun load(did: String): Index = try { File(placeOf(did), "index.json").takeIf { it.exists() }?.let { lenient.decodeFromString<Index>(it.readText()) } } catch (e: Exception) { null } ?: Index(did)
    private fun save(index: Index) = write(File(placeOf(index.did), "index.json"), lenient.encodeToString(Index.serializer(), index))
    private fun last(did: String, key: String): JsonObject? = try { File(placeOf(did), "$key.game").takeIf { it.exists() }?.let { lenient.parseToJsonElement(it.readText()).obj() } } catch (e: Exception) { null }
    private fun keepLast(did: String, key: String, record: JsonObject?) { val file = File(placeOf(did), "$key.game"); if (record == null) file.delete() else write(file, record.toString()) }

    /** Whose library this is. Empty until it has been in an account. */
    private var owner: String
        get() = File(folder, "owner").takeIf { it.exists() }?.readText().orEmpty()
        set(value) { File(folder, "owner").let { if (value.isEmpty()) it.delete() else write(it, value) } }

    /** Does something that puts another library here. What was which game there means nothing afterwards, so all of it is matched again. */
    suspend fun apart(block: suspend () -> Unit) = turn.withLock { withContext(Dispatchers.IO) { folder.deleteRecursively() }; marks.clear(); block() }

    /** Empties this phone. Only the account that is in use, and has this library, hears of it. In any other one it stays as it is. */
    suspend fun emptied(block: suspend () -> Unit) = turn.withLock {
        val stays = social.state.value.takeIf { it.keeps }?.known?.me?.takeIf { it == owner }?.let(::placeOf)
        withContext(Dispatchers.IO) { folder.listFiles()?.filter { it != stays && (stays == null || it.name != "owner") }?.forEach { it.deleteRecursively() } }
        marks.clear(); block()
    }

    /** Pictures that are in the account and may not have arrived here yet. */
    suspend fun pictures(): Set<String> = withContext(Dispatchers.IO) {
        val did = owner.ifEmpty { return@withContext emptySet() }
        load(did).blobs.keys + placeOf(did).listFiles().orEmpty().filter { it.name.endsWith(".game") }.flatMap { last(did, it.name.removeSuffix(".game"))?.get("art").obj().orEmpty().keys }
    }

    /** After the account's copy was deleted, and the library is this phone's alone again. */
    suspend fun forget(did: String, block: suspend () -> Unit) = turn.withLock { block(); withContext(Dispatchers.IO) { placeOf(did).deleteRecursively(); if (owner == did) owner = "" }; live.value = Copy() }

    // When

    /** Follows the library for as long as the app is open. */
    @OptIn(FlowPreview::class)
    suspend fun watch() = coroutineScope {
        launch { social.state.map { (if (it.keeps) it.known.me else null) to it.signedIn }.distinctUntilChanged().collectLatest { (did, _) -> live.value = if (did == null) Copy(ended = ended()) else withContext(Dispatchers.IO) { load(did) }.let { Copy(it.open && !it.declined, it.done && owner == did, declined = it.declined, at = it.at) } } }
        merge(library.entries, library.challenges, library.smartLists, library.volumes, settings.look, social.state.map { it.known.choices to it.keeps }.distinctUntilChanged()).collectLatest { dirty = true; delay(settles); soon() }
    }

    private fun soon() = scope.launch { sync(look = false) }

    /** Whether this library was kept in an account that the user has to sign in to again. */
    suspend fun ended(): Boolean = social.state.value.let { s -> s.known.me?.takeIf { !s.signedIn } }?.let { me -> withContext(Dispatchers.IO) { owner == me && load(me).let { it.done && !it.declined } } } ?: false

    /** The app is out of sight, and Android may end it any moment. */
    fun left() { if (dirty) soon() }

    fun add() = scope.launch { change { owner = it.did; it.copy(declined = false) }; sync() }
    fun decline() = scope.launch { change { it.copy(declined = true) }; live.update { it.copy(stranger = false, declined = true) } }
    private suspend fun change(block: (Index) -> Index) { val did = social.state.value.known.me ?: return; turn.withLock { withContext(Dispatchers.IO) { try { save(block(load(did))) } catch (e: IOException) { /* A full phone asks again another time. */ } } } }

    // The work

    /**
     * Brings both sides together. Says how many games came that were not here, or null when it did not get done.
     * Without [look] nothing is asked as long as there is nothing to send.
     */
    suspend fun sync(look: Boolean = true, always: Boolean = false): Int? = turn.withLock {
        val did = social.state.value.takeIf { it.keeps }?.known?.me ?: return@withLock null
        if (now() < restUntil) return@withLock null
        withContext(Dispatchers.IO) {
            val work = Work(did, load(did))
            try {
                dirty = false
                if (!work.may()) return@withContext null
                if ((!look || !always && now() - lookedAt < 60_000) && work.index.done && !work.hasNews()) return@withContext 0
                live.update { it.copy(on = true, busy = true, stranger = false, declined = false) }
                work.run()
                lookedAt = now()
                if (work.index.declined) { live.value = Copy(declined = true); return@withContext null }
                if (work.index.done) save(work.index.copy(at = now()))
                live.value = Copy(true, work.index.done, waiting = !work.index.done, found = work.found, at = if (work.index.done) now() else 0)
                work.count
            } catch (e: Exception) {
                if (!e.noRoom) throw e
                dirty = true
                if (e is AtpException && e.status == 429) { restUntil = now() + REST; scope.launch { delay(REST + 1_000); sync(look = false) } }
                live.update { it.copy(busy = false, waiting = it.on) }
                null
            } finally { live.update { it.copy(busy = false) } }
        }
    }

    /** What a game says, worked out once for as long as it stays the same. */
    private val marks = HashMap<Long, Triple<GameEntry, String, String>>()

    private class Row(val key: String, val cid: String, val value: JsonObject)
    private class Send(val key: String, val kind: String, val record: JsonObject, val fresh: Boolean, val then: (String) -> Unit, val refused: () -> Unit)

    private inner class Work(val did: String, var index: Index) {
        val space = space(client, did)
        var count = 0
        var found = index.games.values.any { it.cid.isNotEmpty() }
        private var again = false
        private var whole = true

        private suspend fun ask(name: String, vararg params: Pair<String, String>, most: Int = 3_000_000) = social.asMe(did, "com.atproto.space.$name", listOf("space" to space) + params, most = most)
        private suspend fun tell(name: String, block: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) = social.asMe(did, "com.atproto.space.$name", body = Body.json(buildJsonObject(block)))

        private fun held(key: String, value: Held?) { index = index.copy(games = if (value == null) index.games - key else index.games + (key to value)) }
        /** The name of each game there. */
        private var names: Map<Long, String> = emptyMap()
        private fun name() { names = index.games.entries.filter { it.value.id != 0L }.associate { it.value.id to it.key } }

        private fun said(entry: GameEntry): JsonObject {
            val key = names[entry.game.id]
            val plain = Kept.record(entry) { names[it] }
            return if (key != null && index.games[key]?.more == true) Kept.carried(plain, last(did, key)) else plain
        }

        private fun markOf(entry: GameEntry): String {
            // Which games it names can change without it.
            val about = (listOfNotNull(entry.game.parentId) + entry.game.apartIds).joinToString { names[it].orEmpty() } + did + index.games[names[entry.game.id]]?.more
            marks[entry.game.id]?.let { (one, with, mark) -> if (one === entry && with == about) return mark }
            return Kept.digest(said(entry)).also { marks[entry.game.id] = Triple(entry, about, it) }
        }

        /** Whether this library may go to this account at all. */
        suspend fun may(): Boolean {
            if (index.refusedAt > now() - 7 * 86_400_000L) { live.value = Copy(); return false }
            val whose = owner
            if (whose.isNotEmpty() && whose != did && library.all().isNotEmpty()) { live.value = Copy(on = index.open, stranger = !index.declined, declined = index.declined); return false }
            if (index.declined) { live.value = Copy(declined = true); return false }
            return true
        }

        suspend fun hasNews(): Boolean {
            name()
            val all = library.all()
            return all.any { e -> names[e.game.id]?.let { index.games[it] }.let { it == null || it.gone || it.mark != markOf(e) && it.refused != markOf(e) } } || all.mapTo(HashSet()) { it.game.id }.let { here -> index.games.values.any { it.id != 0L && !it.gone && it.id !in here } } || Kept.markRest(extras()) != index.extras.mark
        }

        suspend fun run() {
            repeat(3) { round ->
                again = false; whole = true
                try { once() } catch (e: AtpException) {
                    if (e.code != "SpaceNotFound" || round > 0) throw e
                    val there = index.done
                    placeOf(did).deleteRecursively(); index = Index(did)
                    // Deleted from another phone. Whoever asked for that does not want it back from this one, and can say so here.
                    if (there) { index = index.copy(declined = true); save(index); return }
                    again = true
                }
                if (!again) return
            }
        }

        private suspend fun once() {
            if (!index.open) {
                try { tell("createSpace") { put("spaceType", client.library); put("skey", "self"); put("policy", buildJsonObject { put("\$type", "com.atproto.personalspace.policy") }) } } catch (e: AtpException) {
                    if (e.code != "SpaceAlreadyExists") { if (e.code == Account.ENDED || e.status >= 500 && e.status != 501 || e.status == 429) throw e; save(index.copy(refusedAt = now())); live.value = Copy(); throw e }
                }
                index = index.copy(open = true)
            }
            // Numbers are never given out twice, so a lower one means the database is another one.
            if (index.high > library.lastId()) { placeOf(did).deleteRecursively(); index = Index(did, open = true, blobs = index.blobs) }
            owner = did
            save(index)
            name()
            val rev = rev()
            if (rev != index.rev || rev.isEmpty()) pull(rev)
            push()
            fetch(library.all().flatMap { e -> names[e.game.id]?.let { key -> Kept.files(e).filter { !covers.has(it) }.map { it to key } }.orEmpty() }.toMap())
            index = index.copy(done = whole, high = library.lastId())
            save(index)
        }

        /** Empty while nothing was ever written. */
        private suspend fun rev() = try { ask("getLatestCommit", "repo" to did).json["commit"].obj()?.text("rev").orEmpty() } catch (e: AtpException) { if (e.code == "RepoNotFound") "" else throw e }

        // From there

        private fun rows(json: JsonObject) = json.all("records").mapNotNull { r -> Row(r.text("rkey") ?: r.text("uri")?.substringAfterLast('/') ?: return@mapNotNull null, r.text("cid").orEmpty(), r["value"].obj() ?: JsonObject(emptyMap())) }

        private suspend fun list(kind: String, values: Boolean, use: suspend (List<Row>) -> Unit) {
            var cursor: String? = null
            do {
                val json = ask("listRecords", *listOfNotNull("repo" to did, "collection" to kind, "limit" to if (values) "50" else "1000", if (values) null else "excludeValues" to "true", cursor?.let { "cursor" to it }).toTypedArray(), most = 60_000_000).json
                val some = rows(json)
                use(some)
                cursor = json.text("cursor")?.takeIf { some.isNotEmpty() && it != cursor }
            } while (cursor != null)
        }

        private suspend fun one(kind: String, key: String): Row? = try { ask("getRecord", "repo" to did, "collection" to kind, "rkey" to key).json.let { Row(key, it.text("cid").orEmpty(), it["value"].obj() ?: return null) } } catch (e: AtpException) { if (e.code == "RecordNotFound") null else throw e }

        private var missed = false
        private val links = mutableListOf<Triple<Long, String?, List<String>>>()

        private suspend fun pull(rev: String) {
            missed = false; links.clear()
            val there = HashMap<String, String>()
            if (rev.isNotEmpty()) list(client.game, false) { some -> some.forEach { there[it.key] = it.cid } }
            if (there.isNotEmpty()) found = true
            if (there.isNotEmpty() && index.games.isEmpty()) settings.knownBefore()
            // What is gone without a word goes there again. Nothing here is ever deleted for that.
            index.games.filter { (key, held) -> held.cid.isNotEmpty() && key !in there }.forEach { (key, held) -> keepLast(did, key, null); held(key, if (held.gone) null else Held(held.id)) }
            val changed = there.filter { (key, cid) -> index.games[key]?.cid != cid }.keys
            if (changed.size > 20) list(client.game, true) { some -> take(some.filter { it.key in changed }) } else if (changed.isNotEmpty()) take(changed.mapNotNull { one(client.game, it) })
            if (links.isNotEmpty()) link()
            if (rev.isNotEmpty()) one(client.extras, SELF).let { if (it != null && it.cid != index.extras.cid) takeRest(it) else if (it == null) index = index.copy(extras = Held()) }
            index = index.copy(rev = if (missed) "" else rev, high = library.lastId())
            save(index)
        }

        private suspend fun take(rows: List<Row>) {
            name()
            val here = library.all().associateBy { it.game.id }
            val free = here.values.filter { it.game.id !in names }.toMutableList()
            val drop = LinkedHashMap<GameEntry, Row>()
            class New(val row: Row, val came: Library.Came?, val merged: JsonObject, val id: Long)
            val new = mutableListOf<New>()
            for (row in rows) {
                val held = index.games[row.key]
                val local = held?.id?.let(here::get)
                if (row.value.yes("gone")) {
                    if (local == null || held.gone) held(row.key, Held(held?.id ?: 0, row.cid, gone = true))
                    else if (held.mark == markOf(local)) drop[local] = row
                    // Something was done with it here since, so it stays, and goes back there.
                    else { keepLast(did, row.key, null); held(row.key, Held(held.id, row.cid)) }
                    continue
                }
                val entry = Kept.entry(row.value)
                if (entry == null) { held(row.key, Held(held?.id ?: 0, row.cid, "?")); continue }
                val mark = Kept.digest(row.value)
                // Deleted here, and nothing new was said about it there.
                if (held != null && held.id != 0L && local == null && !held.gone && held.mark == mark) { held(row.key, held.copy(cid = row.cid)); continue }
                val over = local ?: Kept.same(entry, free)?.also { free.remove(it) }
                val mine = over?.let { if (local != null) said(it) else Kept.record(it) { id -> names[id] } }
                val merged = if (mine == null) row.value else Kept.merged(if (local != null && held.cid.isNotEmpty()) last(did, row.key) else null, mine, row.value)
                val same = mine != null && Kept.digest(merged) == Kept.digest(mine)
                new += New(row, if (same) null else Library.Came(row.key, Kept.entry(merged) ?: continue, over), merged, over?.game?.id ?: 0)
            }
            // Covers first, or the shelves would fill up without them.
            fetch(new.mapNotNull { n -> n.came?.entry?.game }.flatMap { listOfNotNull(it.coverFile, it.iconFile) }.filter { !covers.has(it) }.take(80).toSet(), new.map { it.row.value })
            val ids = new.mapNotNull { it.came }.let { if (it.isEmpty()) emptyMap() else library.take(it) }
            new.forEach { n ->
                val id = if (n.came == null) n.id else ids[n.row.key]
                if (id == null) { missed = true; again = true; return@forEach }
                if (n.came != null && n.came.over == null) count++
                keepLast(did, n.row.key, n.row.value)
                held(n.row.key, Held(id, n.row.cid, Kept.digest(n.row.value), more = Kept.carried(JsonObject(emptyMap()), n.row.value).isNotEmpty()))
                links += Triple(id, n.merged.text("parent"), Kept.names(n.merged, "apart"))
            }
            if (drop.isNotEmpty()) {
                val gone = library.history.doing(drop.keys.singleOrNull()?.game?.title ?: trn(drop.size, "1 game", "{n} games"), null, say = { tr("Deleted on another phone") }) { library.drop(drop.keys.toList()) }.result
                drop.forEach { (entry, row) -> if (entry.game.id in gone) { keepLast(did, row.key, null); held(row.key, Held(entry.game.id, row.cid, gone = true)) } else { missed = true; again = true } }
            }
            save(index)
        }

        private suspend fun link() {
            name()
            val here = library.all().associateBy { it.game.id }
            // A game that has no name there yet is only known here, so what is said about it stays.
            library.link(links.mapNotNull { (id, parent, apart) ->
                val game = here[id]?.game ?: return@mapNotNull null
                val main = parent?.let { index.games[it]?.id } ?: game.parentId?.takeIf { it !in names }
                val others = apart.mapNotNull { index.games[it]?.id?.takeIf { n -> n != 0L } }.toSet() + game.apartIds.filter { it !in names }
                if (main == game.parentId && others == game.apartIds) null else Triple(id, main, others)
            }.ifEmpty { return })
        }

        private suspend fun extras(): JsonObject {
            val people = social.state.value.known.choices?.copy(owed = emptyMap(), due = emptyMap())
            val mine = Kept.rest(library.rest(), buildMap { settings.look.first().let { if (it.isNotEmpty()) put("look", it) }; people?.let { Kept.plain(Choices.serializer(), it, "me") }?.let { if (it.isNotEmpty()) put("people", it) } })
            return if (index.extras.more) Kept.carriedRest(mine, last(did, SELF)) else mine
        }

        private suspend fun takeRest(row: Row) {
            val choices = social.state.value.known.choices
            val mine = extras()
            val merged = Kept.both(if (index.extras.cid.isEmpty()) null else last(did, SELF), JsonObject(mine), JsonObject(row.value - "\$type")).obj() ?: JsonObject(emptyMap())
            if (Kept.digest(merged) != Kept.digest(mine)) {
                library.take(Kept.restOf(merged))
                if (merged["look"] != mine["look"]) merged["look"].obj()?.let { settings.take(it) }
                if (choices != null && merged["people"] != mine["people"]) Kept.read(Choices.serializer(), merged["people"], "me" to JsonPrimitive(did))?.let { social.adopt(it, choices) }
            }
            keepLast(did, SELF, row.value)
            index = index.copy(extras = Held(1, row.cid, Kept.markRest(JsonObject(row.value - "\$type")), more = Kept.carriedRest(JsonObject(emptyMap()), row.value).isNotEmpty()))
        }

        // To there

        private suspend fun push() {
            val all = library.all()
            name()
            // Names are written down before they are sent, so that a lost answer leads to the same ones.
            all.filter { it.game.id !in names }.forEach { held(social.freshKey(), Held(it.game.id)) }
            save(index)
            name()
            val waits = mutableListOf<Send>()
            var size = 0
            suspend fun flush() { if (waits.isNotEmpty()) { send(waits.toList()); waits.clear(); size = 0; save(index) } }
            suspend fun put(send: Send) {
                val long = send.record.toString().length * 2
                if (waits.size == 100 || size + long > 900_000) flush()
                waits += send; size += long
            }
            for (entry in all) {
                val key = names.getValue(entry.game.id); val had = index.games.getValue(key); val mark = markOf(entry)
                if (!had.gone && had.mark == mark && picturesThere(entry, key)) continue
                if (had.refused == mark && had.tries > 1) { whole = false; continue }
                val art = pictures(entry, key)
                val record = JsonObject(mapOf<String, JsonElement>("\$type" to JsonPrimitive(client.game)) + said(entry) + if (art.isEmpty()) emptyMap() else mapOf("art" to JsonObject(art)))
                put(Send(key, client.game, record, had.cid.isEmpty(), { cid -> keepLast(did, key, record); held(key, Held(entry.game.id, cid, mark, more = had.more)) }) {
                    // Perhaps the server no longer has a picture it was given before.
                    index = index.copy(blobs = index.blobs - art.keys)
                    held(key, had.copy(refused = mark, tries = if (had.refused == mark) had.tries + 1 else 1)); whole = false; if (had.refused != mark) again = true
                })
            }
            val here = all.mapTo(HashSet()) { it.game.id }
            index.games.filter { (_, held) -> held.id != 0L && !held.gone && held.id !in here }.forEach { (key, had) ->
                if (had.cid.isEmpty()) held(key, null)
                else put(Send(key, client.game, buildJsonObject { put("\$type", client.game); put("gone", true) }, false, { cid -> keepLast(did, key, null); held(key, Held(had.id, cid, gone = true)) }) { whole = false })
            }
            val rest = extras(); val mark = Kept.markRest(rest)
            if (mark != index.extras.mark && (rest.isNotEmpty() || index.extras.cid.isNotEmpty())) {
                val record = JsonObject(mapOf<String, JsonElement>("\$type" to JsonPrimitive(client.extras)) + rest); val had = index.extras
                put(Send(SELF, client.extras, record, had.cid.isEmpty(), { cid -> keepLast(did, SELF, record); index = index.copy(extras = Held(1, cid, mark, more = had.more)) }) { whole = false })
            }
            val any = waits.isNotEmpty() || sent
            flush()
            // The web page can have written something in between, so the next look compares all of it once more.
            if (any && !again) index = index.copy(rev = "")
        }

        private var sent = false

        /** Whatever the server will not take is found by halves and left behind, so that the rest gets there. */
        private suspend fun send(some: List<Send>) {
            val answer = try {
                tell("applyWrites") {
                    put("space", space); put("repo", did)
                    put("writes", buildJsonArray { some.forEach { s -> add(buildJsonObject { put("\$type", "com.atproto.space.applyWrites#" + if (s.fresh) "create" else "update"); put("collection", s.kind); put("rkey", s.key); put("value", s.record) }) } })
                }.json
            } catch (e: AtpException) {
                if (e.code == Account.ENDED || e.code == "SpaceNotFound" || e.status == 429 || e.status >= 500 || e.status == 401 || e.status == 403) throw e
                // The other phone was faster, or an answer got lost. A new look tells.
                if (e.code == "RecordAlreadyExists" || e.code == "RecordNotFound") { index = index.copy(rev = ""); again = true; return }
                if (some.size == 1) some[0].refused() else some.chunked((some.size + 1) / 2).forEach { send(it) }
                return
            }
            sent = true
            val results = answer.all("results")
            some.forEachIndexed { i, s -> s.then(results.getOrNull(i)?.text("cid").orEmpty()) }
        }

        // Pictures

        private fun picturesThere(entry: GameEntry, key: String): Boolean {
            val files = Kept.files(entry).filter { it !in index.blobs }
            return files.isEmpty() || last(did, key)?.get("art").obj().orEmpty().let { art -> files.all { it in art || !covers.has(it) } }
        }

        private suspend fun pictures(entry: GameEntry, key: String): Map<String, JsonElement> {
            val before = last(did, key)?.get("art").obj().orEmpty()
            return Kept.files(entry).mapNotNull { name ->
                (index.blobs[name] ?: before[name].obj())?.let { return@mapNotNull name to it }
                val file = covers.file(name).takeIf { it.exists() } ?: return@mapNotNull null
                val blob = try { social.asMe(did, "com.atproto.repo.uploadBlob", body = Body(if (name.endsWith(".png")) "image/png" else "image/jpeg", file.readBytes())).json["blob"].obj() } catch (e: AtpException) {
                    if (e.code == Account.ENDED || e.status == 429 || e.status >= 500 || e.status == 401) throw e
                    null
                }
                if (blob == null) { whole = false; return@mapNotNull null }
                index = index.copy(blobs = index.blobs + (name to blob))
                name to blob
            }.toMap()
        }

        private suspend fun fetch(wanted: Map<String, String>) = wanted.keys.chunked(200).forEach { some -> fetch(some.toSet(), some.map { wanted.getValue(it) }.distinct().mapNotNull { last(did, it) }) }

        /** One that does not come now is asked for at the next look. */
        private suspend fun fetch(wanted: Set<String>, records: List<JsonObject>) {
            if (wanted.isEmpty()) return
            val art = records.flatMap { it["art"].obj().orEmpty().entries }.filter { it.key in wanted }.associate { it.key to it.value }
            val line = Semaphore(4)
            coroutineScope { art.map { (name, blob) -> async { line.withPermit {
                val cid = blob.obj()?.get("ref").obj()?.text("\$link") ?: return@withPermit
                try { covers.keep(name, ask("getBlob", "repo" to did, "cid" to cid, most = MOST_OF_ONE).body) } catch (e: AtpException) { if (e.code == Account.ENDED || e.status == 429) throw e }
            } } }.awaitAll() }
            index = index.copy(blobs = index.blobs + art.filterKeys(covers::has).mapNotNull { (name, blob) -> blob.obj()?.let { name to it } })
        }
    }

    companion object {
        internal fun space(client: Client, did: String) = "at:space/$did/${client.library}/self"
        private const val SELF = "self"
        private const val REST = 10 * 60_000L
        private const val MOST_OF_ONE = 20_000_000
    }
}
