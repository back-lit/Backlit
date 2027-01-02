package app.backlit

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.Award
import app.backlit.data.AwardKind
import app.backlit.data.Extra
import app.backlit.data.Game
import app.backlit.data.GameEntry
import app.backlit.data.Library
import app.backlit.data.Opinion
import app.backlit.data.PlayState
import app.backlit.data.Playthrough
import app.backlit.data.PlaythroughWithSessions
import app.backlit.data.Preferences
import app.backlit.data.Session
import app.backlit.data.Shelf
import app.backlit.data.Untidy
import app.backlit.data.YearReview
import app.backlit.data.memories
import app.backlit.data.quiet
import app.backlit.data.twins
import app.backlit.data.upNext
import app.backlit.ui.Order
import app.backlit.data.ownLists
import app.backlit.ui.automaticCounts
import app.backlit.ui.toSort
import java.time.LocalDate
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Only what changed is read again, and nothing that changed is ever missed. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = TestApp::class)
class EntriesTest {
    private val app get() = androidx.test.core.app.ApplicationProvider.getApplicationContext<TestApp>()
    private val dao get() = app.database.library()
    private val library get() = app.library

    private suspend fun fill(count: Int) {
        val day = LocalDate.now().toEpochDay()
        val random = Random(4)
        app.library.replaceAll((1..count).map { i ->
            val shelf = Shelf.entries[i % Shelf.entries.size]
            val id = i.toLong()
            GameEntry(
                Game(id = id, title = "Game number $i of the ${random.nextInt(900)}", shelf = shelf, genres = "Action, RPG", traits = "Co-op|Single player", tenths = (i % 100 + 1).takeIf { i % 3 == 0 }, touchedAt = i * 10L, year = 1990 + i % 35),
                if (shelf == Shelf.BACKLOG || shelf == Shelf.WISHLIST) emptyList() else listOf(
                    PlaythroughWithSessions(Playthrough(id = id, gameId = id, state = if (shelf == Shelf.PLAYING) PlayState.IN_PROGRESS else PlayState.FINISHED, startedOn = day - i, endedOn = if (shelf == Shelf.PLAYING) null else day - i / 2), (1..12).map { s -> Session(id = id * 100 + s, playthroughId = id, playedOn = day - i % 400 - s, minutes = 30 + s) }),
                ),
            )
        })
    }

    @Test
    fun aGameThatDidNotChangeStaysTheSameObject() = runBlocking {
        fill(20)
        val before = library.entries.first()
        library.rate(3, 91)
        val after = library.entries.first()
        assertEquals(91, after.first { it.game.id == 3L }.game.tenths)
        assertEquals(1, after.count { new -> before.none { it === new } })
        // Nothing happened since, so it is the very same list.
        assertSame(after, library.entries.first())
        // The copies without what is hidden stay too.
        val hidden = setOf(Extra.SERIES)
        val state = AppState(before, Preferences(hidden = hidden)); val next = AppState(after, Preferences(hidden = hidden))
        assertEquals(19, next.seen.count { new -> state.seen.any { it === new } })
    }

    @Test
    fun everyKindOfChangeIsNoticed() = runBlocking {
        fill(20)
        suspend fun same(what: String) = assertEquals(what, dao.all(), library.entries.first().sortedBy { it.game.id })
        same("start")
        val day = LocalDate.now().toEpochDay()
        val session = dao.insert(Session(playthroughId = 5, playedOn = day, minutes = 45)); same("a session")
        dao.update(dao.session(session)!!.copy(minutes = 50)); same("a changed session")
        dao.delete(dao.session(session)!!); same("a deleted session")
        dao.insert(Opinion(gameId = 6, tenths = 80, ratedOn = null, changedOn = day)); same("a score from before")
        dao.insertAwards(listOf(Award(2026, AwardKind.entries.first(), 7))); same("an award")
        dao.insertAwards(listOf(Award(2026, AwardKind.entries.first(), 8))); same("an award that moved")
        dao.update(dao.playthrough(1)!!.copy(gameId = 2)); same("a playthrough that moved")
        dao.delete(dao.playthrough(6)!!); same("a playthrough that went with its sessions")
        dao.delete(dao.entry(9)!!.game); same("a deleted game")
        library.add(Game(title = "New here", shelf = Shelf.PLAYING)); same("a new game")
        library.deleteAll(setOf(3, 4, 10))(); same("several, and back again")
        library.moveAll((1L..20L).toSet(), Shelf.FINISHED); same("all of them")
        fill(5); same("another library")
        dao.clear(); same("nothing left")
    }

    @Test
    fun whoeverWatchesHearsOfIt() = runBlocking {
        fill(3)
        val heard = mutableListOf<Int?>()
        val job = launch(Dispatchers.Default) { library.entries.collect { all -> synchronized(heard) { heard += all.first { it.game.id == 1L }.game.tenths } } }
        withTimeout(PATIENCE) { while (synchronized(heard) { heard.isEmpty() }) kotlinx.coroutines.delay(10) }
        library.rate(1, 77)
        withTimeout(PATIENCE) { while (synchronized(heard) { 77 !in heard }) kotlinx.coroutines.delay(10) }
        job.cancel()
    }

    /** Not a promise about any phone, only a comparison on one machine. The numbers are printed. */
    @Test
    fun twoThousandGames() = runBlocking {
        fill(2000)
        fun <T> time(name: String, block: () -> T): T { block(); val at = System.nanoTime(); val all = block(); println("TIMED $name ${(System.nanoTime() - at) / 10_000 / 100.0} ms"); return all }
        suspend fun <T> timed(name: String, block: suspend () -> T): T { val at = System.nanoTime(); val all = block(); println("TIMED $name ${(System.nanoTime() - at) / 10_000 / 100.0} ms"); return all }
        timed("first read") { library.entries.first() }
        var tenths = 10
        repeat(3) { library.rate(9, ++tenths); timed("everything again, as before") { dao.all() } }
        repeat(3) { library.rate(9, ++tenths); timed("only what changed") { library.entries.first() } }
        val all = library.entries.first()
        val day = LocalDate.now()
        val state = AppState(all, Preferences(hidden = setOf(Extra.SERIES)))
        time("seen") { AppState(all, state.preferences).seen }
        time("playing") { state.playing }
        time("twins") { twins(all) }
        time("untidy") { Untidy(all).count }
        time("memories") { all.memories(day) }
        time("quiet") { all.quiet(day.toEpochDay()) }
        time("up next") { all.upNext() }
        time("year") { YearReview(all, day.year).finished.size }
        time("to sort") { toSort(all) }
        time("lists") { ownLists(all, emptyList()).map { it.name } }
        time("automatic") { automaticCounts(all) }
        time("last played") { all.sortedWith(Order.PLAYED.sort()) }
        time("equal") { AppState(all, state.preferences) == AppState(all.toList(), state.preferences) }
        assertNotSame(state, all); assertTrue(all.size == 2000)
    }
}
