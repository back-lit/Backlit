package app.backlit

import app.backlit.ui.score
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.Game
import app.backlit.data.Library
import app.backlit.data.PlayState
import app.backlit.data.Shelf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryTest {
    private val app = ApplicationProvider.getApplicationContext<TestApp>()
    private var clock = 0L
    private val library = Library(app.database, { 100 }, { ++clock })

    private suspend fun add(shelf: Shelf, minutes: Int = 0) = library.add(Game(title = "Tunic", shelf = shelf), "PC", minutes)
    private suspend fun get(id: Long) = library.entry(id)!!

    @Test fun `adding to Playing starts a playthrough today`() = runBlocking {
        val current = get(add(Shelf.PLAYING)).current!!
        assertEquals(100L, current.playthrough.startedOn)
        assertEquals("PC", current.playthrough.platform)
    }

    @Test fun `adding a finished game invents no dates`() = runBlocking {
        val entry = get(add(Shelf.FINISHED, 600))
        val p = entry.playthroughs.single()
        assertEquals(PlayState.FINISHED, p.playthrough.state)
        assertNull(p.playthrough.endedOn)
        assertEquals(600, p.minutes)
    }

    @Test fun `backlog games have no playthrough`() = runBlocking {
        assertTrue(get(add(Shelf.BACKLOG)).playthroughs.isEmpty())
    }

    @Test fun `hours are sessions plus the starting amount`() = runBlocking {
        val id = add(Shelf.PLAYING, 90)
        library.logSession(id, 100, 45, " a note ")
        library.logSession(id, 99, 30, "")
        val entry = get(id)
        assertEquals(165, entry.current!!.minutes)
        assertEquals("a note", entry.lastSession!!.note)
    }

    @Test fun `logging on a backlog game starts it`() = runBlocking {
        val id = add(Shelf.BACKLOG)
        library.logSession(id, 98, 20, "")
        val entry = get(id)
        assertEquals(Shelf.PLAYING, entry.game.shelf)
        assertEquals(98L, entry.current!!.playthrough.startedOn)
    }

    @Test fun `finishing then replaying keeps both playthroughs`() = runBlocking {
        val id = add(Shelf.PLAYING)
        library.endCurrent(id, PlayState.FINISHED, 100)
        assertEquals(Shelf.FINISHED, get(id).game.shelf)
        assertNull(get(id).current)
        library.startPlaythrough(id, "Steam Deck")
        val entry = get(id)
        assertEquals(Shelf.PLAYING, entry.game.shelf)
        assertEquals(2, entry.playthroughs.size)
        assertEquals(2, entry.ordinalOf(entry.current!!.playthrough.id))
    }

    @Test fun `starting twice does not open two playthroughs`() = runBlocking {
        val id = add(Shelf.PLAYING)
        library.startPlaythrough(id, "PC")
        assertEquals(1, get(id).playthroughs.size)
    }

    @Test fun `editing a playthrough state moves the shelf`() = runBlocking {
        val id = add(Shelf.PLAYING)
        val p = get(id).current!!.playthrough
        library.updatePlaythrough(p.copy(state = PlayState.DROPPED, endedOn = 100))
        assertEquals(Shelf.DROPPED, get(id).game.shelf)
        library.updatePlaythrough(p.copy(state = PlayState.IN_PROGRESS))
        assertEquals(Shelf.PLAYING, get(id).game.shelf)
    }

    @Test fun `editing only a date leaves the shelf alone`() = runBlocking {
        val id = add(Shelf.FINISHED)
        library.moveTo(id, Shelf.BACKLOG)
        library.updatePlaythrough(get(id).playthroughs.single().playthrough.copy(endedOn = 50))
        assertEquals(Shelf.BACKLOG, get(id).game.shelf)
    }

    @Test fun `ratings stay between a tenth and ten`() = runBlocking {
        val id = add(Shelf.BACKLOG)
        library.rate(id, 87); assertEquals(87, get(id).game.tenths)
        library.rate(id, 400); assertEquals(100, get(id).game.tenths)
        library.rate(id, null); assertNull(get(id).game.tenths)
    }

    @Test fun `every delete can be undone`() = runBlocking {
        val id = add(Shelf.PLAYING)
        library.logSession(id, 100, 45, "")
        val before = get(id)

        val undoSession = library.deleteSession(before.lastSession!!)
        assertNull(get(id).lastSession)
        undoSession(); assertEquals(before, get(id))

        val undoPlaythrough = library.deletePlaythrough(before.current!!.playthrough.id)
        assertTrue(get(id).playthroughs.isEmpty())
        undoPlaythrough(); assertEquals(before, get(id))

        val undoGame = library.deleteGame(id)
        assertNull(library.entry(id))
        undoGame(); assertEquals(before, get(id))
    }

    @Test fun `undo after the parent is gone does nothing`() = runBlocking {
        val id = add(Shelf.PLAYING)
        library.logSession(id, 100, 45, "")
        val undo = library.deleteSession(get(id).lastSession!!)
        library.deleteGame(id)
        undo()
        assertNull(library.entry(id))
    }

    @Test fun `export and import keep everything, including picked covers`() = runBlocking {
        app.library.replaceAll(app.sampleLibrary())
        val before = app.library.all()
        val file = app.backup.write()
        assertFalse(file.contains("rawg_key"))
        app.library.deleteGame(before.first().game.id)
        assertEquals(before.size, app.backup.read(file))
        val after = app.library.all()
        assertEquals(before.map { it.copy(game = it.game.copy(coverFile = null)) }, after.map { it.copy(game = it.game.copy(coverFile = null)) })
        val cover = after.first().game.coverFile
        assertNotNull(cover)
        assertTrue(app.covers.file(cover!!).length() > 0)
    }

    @Test fun `a file from before 2_3 says who counted in the note, and that moves out of the way`() = runBlocking<Unit> {
        val old = """{"format":1,"games":[{"game":{"id":1,"title":"A"},"playthroughs":[{"playthrough":{"id":1,"gameId":1},"sessions":[{"id":1,"playthroughId":1,"playedOn":20000,"minutes":30,"note":"From Steam"},{"id":2,"playthroughId":1,"playedOn":20001,"minutes":30,"note":"Mine"}]}]}]}"""
        app.backup.read(old)
        assertEquals(listOf("" to "From Steam", "Mine" to ""), app.library.all().single().playthroughs.single().sessions.sortedBy { it.id }.map { it.note to it.source })
    }

    @Test fun `an export from before tenths keeps its scores`() = runBlocking {
        val old = """{"format":1,"games":[{"game":{"id":1,"title":"A","halfPoints":17},"playthroughs":[]},{"game":{"id":2,"title":"B","halfPoints":null},"playthroughs":[]}]}"""
        assertEquals(2, app.backup.read(old))
        assertEquals(listOf(85, null), app.library.all().map { it.game.tenths })
        // Written again and read back, they are not scaled twice.
        app.backup.read(app.backup.write())
        assertEquals(listOf(85, null), app.library.all().map { it.game.tenths })
        assertEquals(listOf("0.1", "8.7", "9.0", "10"), listOf(1, 87, 90, 100).map(::score))
    }

    @Test fun `a file that is not an export changes nothing`() = runBlocking {
        app.library.replaceAll(app.sampleLibrary())
        val before = app.library.all()
        assertNull(app.backup.read("hello"))
        assertNull(app.backup.read("{\"a\":1}"))
        // Two games with one id: the insert fails part way and must roll back.
        val g = "{\"game\":{\"id\":1,\"title\":\"A\"},\"playthroughs\":[]}"
        runCatching { app.backup.read("{\"format\":1,\"games\":[$g,$g]}") }
        assertEquals(before, app.library.all())
    }
}
