package app.backlit

import android.app.NotificationManager
import android.app.AlarmManager
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.Game
import app.backlit.data.GameEntry
import app.backlit.data.Mood
import app.backlit.data.Picks
import app.backlit.data.Playthrough
import app.backlit.data.PlaythroughWithSessions
import app.backlit.data.Room
import app.backlit.data.Shelf
import app.backlit.data.SteamGame
import app.backlit.data.Taste
import app.backlit.data.rankOrder
import app.backlit.ui.difference
import app.backlit.ui.release
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** Ranking, taste, picks, wishes, reminders and the user's own pictures. */
@RunWith(AndroidJUnit4::class)
class ChoicesTest {
    private val app = ApplicationProvider.getApplicationContext<TestApp>()
    private val library = app.library
    private val today = LocalDate.now().toEpochDay()

    private fun game(id: Long, tenths: Int?, place: Int? = null, genres: String = "", others: Int? = null, shelf: Shelf = Shelf.FINISHED, hours: Int? = null, on: String = "PC") = GameEntry(
        Game(id, "Game $id", genres = genres, tenths = tenths, place = place, others = others, othersVotes = others?.let { 50 }, shelf = shelf, typicalHours = hours),
        listOf(PlaythroughWithSessions(Playthrough(id, id, on), emptyList())),
    )

    /** Places that were given to equal scores before 2.4 still count. */
    @Test fun `the ranking goes by score, then by an earlier place, and leaves out nothing`() = runBlocking {
        val all = listOf(game(1, 80), game(2, 95), game(3, 80, place = 0), game(4, 80, place = 1), game(5, 70))
        assertEquals(listOf(2L, 3, 4, 1, 5), all.sortedWith(rankOrder).map { it.game.id })
        val id = library.add(Game(title = "G", tenths = 80, place = 1), "PC")
        library.rate(id, 80)
        assertEquals(1, library.entry(id)!!.game.place)
        library.rate(id, 81)
        assertNull(library.entry(id)!!.game.place)
    }

    @Test fun `taste averages by genre, platform and length, and finds disagreements`() {
        val taste = Taste(listOf(
            game(1, 90, genres = "RPG, Indie", others = 70, hours = 5), game(2, 80, genres = "RPG", others = 85, hours = 50, on = "Switch"),
            game(3, 50, genres = "Indie", others = 88, hours = 50), game(4, 70, genres = "Racing"), game(5, null, genres = "RPG"),
        ))
        assertEquals(73, taste.average)
        assertEquals("One racing game says nothing", listOf("RPG" to 85, "Indie" to 70), taste.genres.map { it.name to it.average })
        assertEquals(listOf("Switch" to 80, "PC" to 70), taste.platforms.map { it.name to it.average })
        assertEquals(listOf("Under 10 hours", "Over 40 hours"), taste.lengths.map { it.name })
        assertEquals(listOf(3L to -38, 1L to 20), taste.differ.map { it.entry.game.id to it.by })
        assertEquals(3, taste.compared)
        assertEquals(-8, taste.lean)
        assertNull(Taste(emptyList()).average)
        assertEquals(listOf("+1.2", "\u22120.4", "0"), listOf(12, -4, 0).map(::difference))
    }

    @Test fun `picks come from the backlog, fit the time and mood, and lean towards liked genres`() {
        val all = listOf(game(1, 95, genres = "Puzzle"), game(2, 90, genres = "Puzzle"), game(3, 30, genres = "Shooter"), game(4, 30, genres = "Shooter")) +
            (10L..19).map { game(it, null, genres = if (it % 2 == 0L) "Puzzle" else "Shooter", shelf = Shelf.BACKLOG, hours = if (it < 13) 5 else if (it < 16) 20 else null) }
        val any = Picks.of(all, Room.ANY, Mood.ANY, 1)
        assertEquals((10L..19).toSet(), any.map { it.entry.game.id }.toSet())
        assertTrue("Liked genres lead", any.take(5).all { it.entry.game.genres == "Puzzle" && it.liked?.name == "Puzzle" })
        assertEquals("The same page keeps its order", any, Picks.of(all, Room.ANY, Mood.ANY, 1))
        assertTrue((2..9).any { Picks.of(all, Room.ANY, Mood.ANY, it) != any })
        assertEquals(setOf(10L, 11, 12), Picks.of(all, Room.SHORT, Mood.ANY, 1).map { it.entry.game.id }.toSet())
        assertEquals(setOf(11L), Picks.of(all, Room.SHORT, Mood.ACTION, 1).map { it.entry.game.id }.toSet())
        assertEquals(emptyList<Any>(), Picks.of(all, Room.LONG, Mood.ANY, 1))
    }

    private fun morning(day: Long) = LocalDate.ofEpochDay(day).atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test fun `a reminder shows on the morning of the release, once`() = runBlocking {
        val notes = shadowOf(app.getSystemService(NotificationManager::class.java))
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
        val soon = library.add(Game(title = "Silksong", shelf = Shelf.WISHLIST, releasedOn = today + 3, remind = true), "")
        library.add(Game(title = "Later", shelf = Shelf.WISHLIST, releasedOn = today + 9, remind = true), "")
        library.add(Game(title = "Quiet", shelf = Shelf.WISHLIST, releasedOn = today + 1), "")
        val stale = library.add(Game(title = "Long out", shelf = Shelf.WISHLIST, releasedOn = today - 30, remind = true), "")

        Reminder.run(app, morning(today + 3) - 1)
        assertEquals(0, notes.size())
        assertFalse(library.entry(stale)!!.game.remind)
        assertEquals(morning(today + 3), alarms.scheduledAlarms.single().triggerAtMs)

        Reminder.run(app, morning(today + 3))
        val note = notes.allNotifications.single()
        assertEquals("Silksong is out", note.extras.getString("android.title"))
        assertEquals(soon, shadowOf(note.contentIntent).savedIntent.getLongExtra(MainActivity.OPEN, 0))
        assertFalse(library.entry(soon)!!.game.remind)
        assertEquals(morning(today + 9), alarms.scheduledAlarms.single().triggerAtMs)
        Reminder.run(app, morning(today + 3) + 5)
        assertEquals(1, notes.size())

        // Blocked by the phone, it waits.
        notes.setNotificationsEnabled(false)
        Reminder.run(app, morning(today + 9))
        assertEquals(1, notes.size())
        notes.setNotificationsEnabled(true)
        Reminder.run(app, morning(today + 9))
        assertEquals(2, notes.size())
    }

    @Test fun `release days follow the search service until the user sets one`() = runBlocking {
        val server = FakeRawg(body = """{"released":"2031-05-06"}""")
        app.rawgUrl = server.url
        app.settings.setRawgKey("k")
        app.settings.setDatesReadAt(0)
        val moving = library.add(Game(title = "A", rawgId = 1, shelf = Shelf.WISHLIST, releasedOn = today + 5), "")
        val mine = library.add(Game(title = "B", rawgId = 2, shelf = Shelf.WISHLIST), "")
        library.setRelease(mine, today + 7, true)
        app.sync.releases()
        assertEquals(LocalDate.of(2031, 5, 6).toEpochDay(), library.entry(moving)!!.game.releasedOn)
        assertEquals(today + 7, library.entry(mine)!!.game.releasedOn)
        assertEquals(1, server.all.size)
        app.sync.releases()
        assertEquals("Once a day is enough", 1, server.all.size)
        app.settings.setRawgKey("")
        server.stop()
        assertEquals(listOf("Out today", "Out tomorrow"), listOf(release(today), release(today + 1)))
    }

    @Test fun `a wish that turns up on Steam moves to the backlog`() = runBlocking {
        val id = library.add(Game(title = "Portal", shelf = Shelf.WISHLIST), "")
        library.syncSteam(listOf(SteamGame(400, "Portal", 0, 0, 0)))
        assertEquals(Shelf.BACKLOG, library.entry(id)!!.game.shelf)
    }

    @Test fun `pictures are kept, backed up and restored`() = runBlocking {
        val source = app.covers.file(app.cover("hades"))
        val photo = app.covers.importPhoto(Uri.fromFile(source))!!
        val id = library.add(Game(title = "Hades"), "PC")
        library.logSession(id, today, 30, "Out", listOf(photo))
        app.covers.prune(setOf(photo))
        assertTrue(app.covers.file(photo).exists())
        val text = app.backup.write()
        library.deleteAll()
        assertEquals(1, app.backup.read(text))
        val session = library.all().single().playthroughs.single().sessions.single()
        val back = session.photoFiles.single()
        assertNotEquals(photo, back)
        assertTrue(app.covers.file(back).readBytes().contentEquals(app.covers.file(photo).readBytes()))
        assertEquals("Out", session.note)

        assertNull(app.backup.read("""{"format":9,"games":[]}"""))
        assertNull(app.backup.read("""{"games":[{"game":5}]}"""))
        assertNull(app.backup.read("""[1]"""))
        assertNull(app.backup.read(text.dropLast(20)))
        assertEquals("A broken file changes nothing", 1, library.all().size)
    }
}
