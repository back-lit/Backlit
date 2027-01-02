package app.backlit.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * Remembers what was done to the library, by the user or by a sync, so that it can be taken back days later.
 * It compares the library before and after, so it needs to know nothing about what was done.
 */
class History(private val db: BacklitDatabase, private val held: Entries, private val now: () -> Long) {
    private val dao = db.library()

    val changes: Flow<List<Change>> = dao.observeChanges()

    /** How one table is read and written. [parent] is false when what a row hangs from is gone. */
    private inner class Kind<T : Any>(
        val name: String, val form: KSerializer<T>, val key: (T) -> String, val find: suspend (String) -> T?,
        val put: suspend (T) -> Unit, val delete: suspend (T) -> Unit, val parent: suspend (T) -> Boolean = { true },
    ) {
        fun text(item: Any?): String? = item?.let { @Suppress("UNCHECKED_CAST") JSON.encodeToString(form, it as T) }

        suspend fun restore(row: ChangeRow) {
            val before = row.before ?: return
            val current = find(row.item)
            if (current == null) {
                // Gone for another reason since: that was a decision of its own.
                if (row.after != null) return
                val item = JSON.decodeFromString(form, before)
                if (parent(item)) put(item)
            } else if (row.after != null) {
                val was = JSON.parseToJsonElement(before).jsonObject
                val became = JSON.parseToJsonElement(row.after).jsonObject
                val here = JSON.encodeToJsonElement(form, current).jsonObject
                val back = here.toMutableMap()
                // Only what this change touched, and only where nobody has touched it since.
                // A link that comes back brings its count along, or what was counted before would be added again.
                val linked = COUNTS.filter { (link, _) -> was[link] != became[link] && here[link] == became[link] }.flatMap { it.value }
                was.forEach { (field, value) -> if (value != became[field] && (field in linked || here[field] == became[field] && field !in KEPT)) back[field] = value }
                if (back != here) put(JSON.decodeFromJsonElement(form, JsonObject(back)))
            }
        }

        /** False when it stays, because the user has done something with it since. */
        suspend fun remove(row: ChangeRow): Boolean {
            val current = find(row.item) ?: return true
            val then = row.after?.let { JSON.decodeFromString(form, it) }
            // Later sessions keep the playthrough they are in, and so does an end it has come to.
            if (current is Playthrough && (dao.sessionsOf(current.id).isNotEmpty() || then is Playthrough && current.state != then.state)) return true
            if (current is Game && then is Game && lived(current, then)) return false
            delete(current)
            return true
        }
    }

    /** What came with the game is gone by now, so whatever still hangs from it came later. */
    private suspend fun lived(game: Game, then: Game): Boolean {
        if (game.tenths != null && game.tenths != then.tenths || game.review.isNotBlank() && game.review != then.review) return true
        val entry = dao.entry(game.id) ?: return false
        return entry.playthroughs.isNotEmpty() || entry.steps.isNotEmpty() || entry.awards.isNotEmpty() || entry.opinions.isNotEmpty()
    }

    /** Parents come first. */
    private val kinds: List<Kind<*>> = listOf(
        Kind("games", Game.serializer(), { "${it.id}" }, { dao.entry(it.toLong())?.game }, { dao.put(it) }, { dao.delete(it) }),
        Kind("playthroughs", Playthrough.serializer(), { "${it.id}" }, { dao.playthrough(it.toLong()) }, { dao.put(it) }, { dao.delete(it) }, { dao.entry(it.gameId) != null }),
        Kind("sessions", Session.serializer(), { "${it.id}" }, { dao.session(it.toLong()) }, { dao.put(it) }, { dao.delete(it) }, { dao.playthrough(it.playthroughId) != null }),
        Kind("steps", Step.serializer(), { "${it.id}" }, { id -> dao.step(id.toLong()) }, { dao.put(it) }, { dao.delete(it) }, { dao.entry(it.gameId) != null }),
        Kind("awards", Award.serializer(), { "${it.year} ${it.kind}" }, { key -> key.split(" ").let { (year, kind) -> dao.award(year.toInt(), AwardKind.valueOf(kind)) } }, { dao.put(it) }, { dao.delete(it) }, { dao.entry(it.gameId) != null }),
        Kind("opinions", Opinion.serializer(), { "${it.id}" }, { dao.opinion(it.toLong()) }, { dao.put(it) }, { dao.delete(it) }, { dao.entry(it.gameId) != null }),
        Kind("challenges", Challenge.serializer(), { "${it.id}" }, { id -> dao.challenges().find { "${it.id}" == id } }, { dao.save(it) }, { dao.delete(it) }),
        Kind("volumes", Volume.serializer(), { "${it.series}\n${it.title}" }, { key -> dao.volumes().find { "${it.series}\n${it.title}" == key } }, { dao.save(it) }, { dao.delete(it) }),
        Kind("smart_lists", SmartList.serializer(), { "${it.id}" }, { id -> dao.smartLists().find { "${it.id}" == id } }, { dao.save(it) }, { dao.delete(it) }),
    )

    /** What belongs to no game in particular. There is never much of it. */
    private class Rest(val challenges: List<Challenge>, val volumes: List<Volume>, val lists: List<SmartList>)
    private suspend fun rest() = Rest(dao.challenges(), dao.volumes(), dao.smartLists())

    /** Does [block], works out what it changed, and goes on with that in the same change. With a [gameId], only that game is compared. */
    private suspend fun <T, R> compared(gameId: Long?, block: suspend () -> T, then: suspend (T, List<ChangeRow>) -> R): R {
        if (gameId != null) return db.withTransaction {
            val before = look(listOfNotNull(dao.entry(gameId)))
            val result = block()
            then(result, differences(before, look(listOfNotNull(dao.entry(gameId)))))
        }
        // As a part of a larger change there are no notes to go by.
        if (db.inTransaction()) {
            val before = look(dao.all(), rest())
            val result = block()
            return then(result, differences(before, look(dao.all(), rest())))
        }
        return held.watch({ rest() to block() }) { seen -> then(seen.result.second, differences(look(seen.before, seen.result.first), look(seen.after, rest()))) }
    }

    private fun look(entries: List<GameEntry>, rest: Rest? = null): Map<Pair<String, String>, Any> {
        val found = HashMap<Pair<String, String>, Any>()
        fun <T : Any> put(kind: String, key: String, item: T) { found[kind to key] = item }
        entries.forEach { entry ->
            put("games", "${entry.game.id}", entry.game)
            entry.playthroughs.forEach { p -> put("playthroughs", "${p.playthrough.id}", p.playthrough); p.sessions.forEach { put("sessions", "${it.id}", it) } }
            entry.steps.forEach { put("steps", "${it.id}", it) }
            entry.awards.forEach { put("awards", "${it.year} ${it.kind}", it) }
            entry.opinions.forEach { put("opinions", "${it.id}", it) }
        }
        rest?.challenges?.forEach { put("challenges", "${it.id}", it) }
        rest?.volumes?.forEach { put("volumes", "${it.series}\n${it.title}", it) }
        rest?.lists?.forEach { put("smart_lists", "${it.id}", it) }
        return found
    }

    private fun differences(before: Map<Pair<String, String>, Any>, after: Map<Pair<String, String>, Any>): List<ChangeRow> =
        kinds.flatMap { kind ->
            (before.keys + after.keys).filter { it.first == kind.name && before[it] != after[it] }.map { ChangeRow(kind = kind.name, item = it.second, before = kind.text(before[it]), after = kind.text(after[it])) }
        }

    class Done<T>(val result: T, /** Null when nothing changed. */ val id: Long?)

    /**
     * Does [block] and writes down what came of it. With a [gameId], only that game is compared, so anything that reaches
     * other games leaves it to [about]. [say] gets the minutes gained. A change with the same [key] as the one before it
     * for this game joins that one, for as long as [within].
     */
    suspend fun <T> doing(title: String, gameId: Long?, key: String = "", within: Long = SOON, about: Long? = gameId, say: (Int) -> String, block: suspend () -> T): Done<T> = compared(gameId, block) { result, found ->
        var rows = found
        if (rows.isEmpty()) return@compared Done(result, null)
        val last = if (key.isEmpty() || about == null) null else dao.lastChange(about)?.takeIf { it.key == key && it.gameId == about && now() - it.at < within }
        if (last != null) {
            rows = joined(dao.changeRows(last.id), rows)
            dao.deleteChange(last.id)
        }
        // Back where it started: nothing to take back.
        if (rows.all { it.kind == "games" && onlyKept(it) }) return@compared Done(result, null)
        val gained = rows.filter { it.kind == "sessions" }.sumOf { minutes(it.after) - minutes(it.before) }
        val id = dao.insert(Change(at = now(), title = title, text = say(gained), gameId = about, key = key))
        dao.insertChangeRows(rows.map { it.copy(id = 0, changeId = id) })
        dao.pruneChanges(now() - KEEP_FOR, KEEP_MOST)
        Done(result, id)
    }

    private fun minutes(text: String?) = text?.let { JSON.decodeFromString(Session.serializer(), it).minutes } ?: 0

    private fun onlyKept(row: ChangeRow): Boolean {
        val was = JSON.parseToJsonElement(row.before ?: return false).jsonObject
        val became = JSON.parseToJsonElement(row.after ?: return false).jsonObject
        return was.all { (field, value) -> field in KEPT || field == "touchedAt" || value == became[field] }
    }

    private fun joined(earlier: List<ChangeRow>, later: List<ChangeRow>): List<ChangeRow> {
        val rows = earlier.associateByTo(LinkedHashMap()) { it.kind to it.item }
        later.forEach { row -> rows[row.kind to row.item] = rows[row.kind to row.item]?.copy(after = row.after) ?: row }
        return rows.values.filter { it.before != it.after }
    }

    /** [again] does it once more. [stayed] counts games that were not removed, as something was done with them since. */
    class Undone(val again: suspend () -> Unit, val stayed: Int)

    /** Takes a change back. Anything done to the same things since then stays. */
    suspend fun undo(id: Long): Undone? = compared(null, {
        dao.change(id)?.let { change -> dao.changeRows(id).let { rows -> Triple(change, rows, reverse(rows)) } }
    }) { found, done ->
        val (change, rows, stayed) = found ?: return@compared null
        dao.deleteChange(id)
        Undone({
            db.withTransaction {
                reverse(done)
                if (dao.change(id) == null) { dao.insert(change); dao.insertChangeRows(rows) }
            }
        }, stayed)
    }

    private suspend fun reverse(rows: List<ChangeRow>): Int {
        var stayed = 0
        kinds.forEach { kind -> rows.filter { it.kind == kind.name }.forEach { kind.restore(it) } }
        kinds.reversed().forEach { kind -> rows.filter { it.kind == kind.name && it.before == null }.forEach { if (!kind.remove(it)) stayed++ } }
        return stayed
    }

    /** For a change that was taken back some other way. */
    suspend fun forget(id: Long) = dao.deleteChange(id)

    suspend fun clear() = dao.clearChanges()

    /** Pictures that would be wanted again if something were taken back. */
    suspend fun files(): Set<String> = dao.changeRowsWithFiles().flatMap { listOfNotNull(it.before, it.after).flatMap { text ->
        if (it.kind == "games") JSON.decodeFromString(Game.serializer(), text).let { game -> listOfNotNull(game.coverFile, game.iconFile) }
        else JSON.decodeFromString(Session.serializer(), text).photoFiles
    } }.toSet()

    companion object {
        const val SOON = 10 * 60_000L
        const val KEEP_FOR = 30 * 86_400_000L
        private const val KEEP_MOST = 300
        /** Where counting stands. Going back here would add the same hours a second time. */
        private val COUNTS = mapOf("steamAppId" to listOf("steamMinutes", "steamAhead", "steamOffline", "steamOwed", "steamLow"), "xboxId" to listOf("xboxMinutes", "xboxAhead", "xboxLow", "xboxPlayed"))
        private val KEPT = COUNTS.values.flatten().toSet()
        private val JSON = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    }
}
