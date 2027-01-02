package app.backlit.data

import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Every game with all that belongs to it, kept in memory. The database notes which games a change touched, and only those are read again.
 * A game that did not change stays the very same object, so no screen draws it anew.
 */
class Entries(private val db: BacklitDatabase) {
    private val dao = db.library()
    private val one = Mutex()
    private var noting = false
    private var held: Map<Long, GameEntry>? = null
    private var sorted: List<GameEntry> = emptyList()

    /** The last change first. */
    val flow: Flow<List<GameEntry>> = db.invalidationTracker.createFlow(*TABLES).conflate().map { now() }.distinctUntilChanged { a, b -> a === b }
        // Many changes in a row, such as answers about games that were just brought in, reach the screens together. The first one waits for nothing.
        .transform { emit(it); if (it.size >= LARGE) delay(TOGETHER) }

    /** The games as they are at this moment. Never from inside a change that could still be taken back. */
    suspend fun now(): List<GameEntry> = one.withLock {
        // Reading takes the notes away. Whoever asked may leave halfway, and then nobody would hear of those changes.
        withContext(NonCancellable) { read() }
    }

    private suspend fun read(): List<GameEntry> {
        val before = held
        val after = db.withTransaction {
            if (!noting) note()
            val touched = touched()
            // A long list of them is read faster in one go.
            if (before == null || touched.size > MANY) dao.all().associate { fresh -> fresh.game.id to (before?.get(fresh.game.id)?.takeIf { it == fresh } ?: fresh) }
            else if (touched.isEmpty()) before
            else HashMap(before).also { all ->
                val found = dao.entries(touched).associateBy { it.game.id }
                touched.forEach { id -> val fresh = found[id]; if (fresh == null) all.remove(id) else if (all[id] != fresh) all[id] = fresh }
            }
        }
        // Only now is it certain that the notes were read and are gone.
        noting = true
        if (after !== before) {
            held = after
            val order = withContext(Dispatchers.Default) { after.values.sortedWith(LATEST) }
            if (order.size != sorted.size || order.indices.any { order[it] !== sorted[it] }) sorted = order
        }
        return sorted
    }

    /** Room keeps its own notes about tables the same way: in a table of this connection that no file ever sees. */
    private fun note() = db.openHelper.writableDatabase.run {
        // The same game may stand in it twice. Whoever writes decides what a clash does, so a key would fail their change.
        execSQL("CREATE TEMP TABLE IF NOT EXISTS touched_games (id INTEGER)")
        // An award that moves to another game is replaced, and only with this does the first game hear of it.
        execSQL("PRAGMA recursive_triggers = 1")
        fun on(table: String, of: (String) -> String) = listOf("INSERT" to listOf("NEW"), "UPDATE" to listOf("OLD", "NEW"), "DELETE" to listOf("OLD")).forEach { (what, rows) ->
            execSQL("CREATE TEMP TRIGGER IF NOT EXISTS touched_${table}_$what AFTER $what ON main.$table BEGIN " + rows.joinToString("") { "INSERT INTO touched_games ${of(it)}; " } + "END")
        }
        on("games") { "VALUES ($it.id)" }
        listOf("playthroughs", "steps", "awards", "opinions").forEach { table -> on(table) { "VALUES ($it.gameId)" } }
        // When the playthrough goes too, it has said so itself.
        on("sessions") { "SELECT gameId FROM playthroughs WHERE id = $it.playthroughId" }
    }

    private fun touched(): List<Long> = db.openHelper.writableDatabase.run {
        val ids = query("SELECT DISTINCT id FROM touched_games").use { rows -> buildList { while (rows.moveToNext()) add(rows.getLong(0)) } }
        if (ids.isNotEmpty()) execSQL("DELETE FROM touched_games")
        ids
    }

    private companion object {
        val TABLES = arrayOf("games", "playthroughs", "sessions", "steps", "awards", "opinions")
        const val MANY = 300
        const val LARGE = 250
        const val TOGETHER = 200L
        val LATEST = compareByDescending<GameEntry> { it.game.touchedAt }.thenByDescending { it.game.id }
    }
}
