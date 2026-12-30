package app.backlit

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.Game
import app.backlit.data.PhoneGame
import app.backlit.data.PhoneUse
import app.backlit.data.PlayState
import app.backlit.data.Shelf
import app.backlit.data.UseEvent
import app.backlit.data.UseEvent.Kind.HIDDEN
import app.backlit.data.UseEvent.Kind.SHOWN
import app.backlit.data.UseEvent.Kind.SHUTDOWN
import app.backlit.data.playTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
class PhoneTest {
    private val library = ApplicationProvider.getApplicationContext<TestApp>().library
    private val day = 20_000L
    private val midnight = day * 86_400_000
    private fun at(minute: Int) = midnight + minute * 60_000L
    private fun read(from: Int, now: Int, vararg events: Triple<String, Int, UseEvent.Kind>) =
        playTime(events.map { (app, minute, kind) -> UseEvent(app, at(minute), kind) }, setOf("game", "other"), at(from), at(now), ZoneOffset.UTC)
            .map { Triple(it.day - day, it.totalMinutes, it.newMinutes) }

    @Test fun `time is counted between showing and hiding, only for chosen games`() =
        assertEquals(listOf(Triple(0L, 30, 30)), read(0, 600, Triple("game", 60, SHOWN), Triple("game", 90, HIDDEN), Triple("mail", 90, SHOWN), Triple("mail", 200, HIDDEN)))

    @Test fun `play past midnight is split between the days`() =
        assertEquals(listOf(Triple(0L, 20, 20), Triple(1L, 40, 40)), read(0, 1600, Triple("game", 1420, SHOWN), Triple("game", 1480, HIDDEN)))

    @Test fun `only time after the last read is new`() =
        assertEquals(listOf(Triple(0L, 60, 25)), read(95, 600, Triple("game", 60, SHOWN), Triple("game", 120, HIDDEN)))

    @Test fun `a game still open counts up to now, and one open since before midnight from midnight`() {
        assertEquals(listOf(Triple(0L, 40, 40)), read(0, 100, Triple("game", 60, SHOWN)))
        assertEquals(listOf(Triple(0L, 15, 15)), read(0, 100, Triple("game", 15, HIDDEN)))
    }

    @Test fun `screens inside one game do not stop the clock, and a shutdown does`() {
        assertEquals(listOf(Triple(0L, 30, 30)), read(0, 600, Triple("game", 60, SHOWN), Triple("game", 70, SHOWN), Triple("game", 90, HIDDEN)))
        assertEquals(listOf(Triple(0L, 10, 10)), read(0, 600, Triple("game", 60, SHOWN), Triple("game", 70, SHUTDOWN)))
    }

    @Test fun `another app taking over ends the game even without a hide`() =
        assertEquals(listOf(Triple(0L, 10, 10)), read(0, 600, Triple("game", 60, SHOWN), Triple("mail", 70, SHOWN)))

    @Test fun `many short reads add up to the whole`() {
        val events = listOf(UseEvent("game", at(0), SHOWN))
        val step = 40_000L // Two thirds of a minute, which would round wrongly if each read stood alone.
        val sum = (0 until 90).sumOf { i ->
            playTime(events, setOf("game"), midnight + i * step, midnight + (i + 1) * step, ZoneOffset.UTC).sumOf { it.newMinutes }
        }
        assertEquals(60, sum)
    }

    private suspend fun only() = library.all().single()
    private fun use(total: Int, new: Int, on: Long = day) = listOf(PhoneUse("p", on, total, new, 5))

    @Test fun `a day is one session, and hours logged by hand are not doubled`() = runBlocking {
        library.addFromPhone(listOf(PhoneGame("p", "Balatro", 100, System.currentTimeMillis(), null)))
        assertEquals(1, library.syncPhone(use(20, 20)))
        assertEquals(1, library.syncPhone(use(35, 15)))
        assertEquals(35, only().playthroughs.single().sessions.single().minutes)
        assertEquals(135, only().minutes)
        library.logSession(only().game.id, day + 1, 60, "By hand")
        assertEquals(0, library.syncPhone(use(50, 50, day + 1)))
        assertEquals(1, library.syncPhone(use(70, 20, day + 1)))
        assertEquals(205, only().minutes)
    }

    @Test fun `a deleted automatic session does not come back`() = runBlocking {
        library.addFromPhone(listOf(PhoneGame("p", "Balatro", 0, System.currentTimeMillis(), null)))
        library.syncPhone(use(20, 20))
        library.deleteSession(only().playthroughs.single().sessions.single())
        library.syncPhone(use(25, 5))
        assertEquals(5, only().minutes)
    }

    @Test fun `a finished game gains hours and stays finished`() = runBlocking {
        library.addFromPhone(listOf(PhoneGame("p", "Balatro", 100, System.currentTimeMillis(), null)))
        library.endCurrent(only().game.id, PlayState.FINISHED, day)
        library.syncPhone(use(10, 10))
        assertEquals(Shelf.FINISHED, only().game.shelf)
        assertEquals(110, only().minutes)
    }

    @Test fun `a game already here is joined by title, unless it was played elsewhere`() = runBlocking {
        val id = library.add(Game(title = "Balatro", shelf = Shelf.PLAYING), "Android", 200)
        library.add(Game(title = "Hades", shelf = Shelf.PLAYING), "Nintendo Switch", 200)
        library.addFromPhone(listOf(PhoneGame("p", "BALATRO", 100, 1, null), PhoneGame("h", "Hades", 50, 1, null)))
        assertEquals(3, library.all().size)
        assertEquals("p", library.entry(id)!!.game.phonePackage)
        assertEquals("The hours entered by hand win", 200, library.entry(id)!!.minutes)
        assertTrue(library.all().any { it.game.phonePackage == "h" && it.minutes == 50 && it.game.shelf == Shelf.BACKLOG })
    }
}
