package app.backlit

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.Device
import app.backlit.data.Game
import app.backlit.data.Library
import app.backlit.data.PlayState
import app.backlit.data.Shelf
import app.backlit.data.Steam
import app.backlit.data.SteamException
import app.backlit.data.SteamGame
import app.backlit.data.SteamProblem
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Shapes follow Steam's documented replies. The live service is not called. */
@RunWith(AndroidJUnit4::class)
class SteamTest {
    private val app = ApplicationProvider.getApplicationContext<TestApp>()
    private val library = Library(app.database, { 20_000 }, { 5 })
    private val server = FakeRawg()
    private val steam = Steam(server.url)

    @After fun stop() = server.stop()

    private val day = 20_300L
    private fun portal(minutes: Int, recent: Int = 0) =
        SteamGame(400, "Portal", minutes, recent, if (minutes > 0) day * 86_400 + 43_200 else 0)
    private suspend fun only() = library.all().single()
    private fun problem(block: suspend () -> Unit) = runBlocking {
        try { block(); null } catch (e: SteamException) { e.problem }
    }

    @Test fun `profile can be an id, a link or a name`() = runBlocking {
        val id = "76561190000000001"
        assertEquals(id, steam.resolve(id, "k"))
        assertEquals(id, steam.resolve("https://steamcommunity.com/profiles/$id/", "k"))
        server.body = """{"response":{"steamid":"$id","success":1}}"""
        assertEquals(id, steam.resolve("https://steamcommunity.com/id/someone/", "k"))
        assertTrue(server.asked.endsWith("vanityurl=someone"))
    }

    @Test fun `each failure is told apart`() {
        server.body = """{"response":{"success":42,"message":"No match"}}"""
        assertEquals(SteamProblem.NO_PROFILE, problem { steam.resolve("nobody", "k") })
        server.body = """{"response":{}}"""
        assertEquals(SteamProblem.PRIVATE, problem { steam.owned("1", "k") })
        server.status = 403; assertEquals(SteamProblem.KEY_REFUSED, problem { steam.owned("1", "k") })
        server.status = 429; assertEquals(SteamProblem.LIMIT, problem { steam.owned("1", "k") })
        server.status = 500; assertEquals(SteamProblem.SERVER, problem { steam.owned("1", "k") })
        assertEquals(SteamProblem.OFFLINE, problem { Steam("http://127.0.0.1:1").owned("1", "k") }) // Nothing listens there.
    }

    @Test fun `imports land on the right shelf with their hours, once`() = runBlocking {
        val games = listOf(portal(600, recent = 30), SteamGame(2, "Old", 90), SteamGame(3, "Unplayed"))
        library.addFromSteam(games)
        library.addFromSteam(games)
        val (now, old, unplayed) = library.all()
        assertEquals(Shelf.PLAYING, now.game.shelf)
        assertEquals(600, now.current!!.minutes)
        assertEquals(Shelf.BACKLOG, old.game.shelf)
        assertEquals(90, old.playthroughs.single().minutes)
        assertTrue(unplayed.playthroughs.isEmpty())
        assertEquals(3, library.all().size)
    }

    @Test fun `new time becomes one session on the day it was played`() = runBlocking {
        library.addFromSteam(listOf(portal(600)))
        assertEquals(1, library.syncSteam(listOf(portal(645))))
        assertEquals(0, library.syncSteam(listOf(portal(645))))
        val session = only().lastSession!!
        assertEquals(45, session.minutes)
        assertEquals(645, only().current!!.minutes)
        assertEquals(portal(1).lastPlayedOn, session.playedOn)
        assertEquals(Shelf.PLAYING, only().game.shelf)
    }

    @Test fun `time logged by hand is not counted twice`() = runBlocking {
        library.addFromSteam(listOf(portal(600)))
        library.logSession(only().game.id, day, 60, "")
        assertEquals(0, library.syncSteam(listOf(portal(660))))
        assertEquals(1, library.syncSteam(listOf(portal(690))))
        assertEquals(690, only().current!!.minutes)
    }

    @Test fun `a deleted session stays deleted`() = runBlocking {
        library.addFromSteam(listOf(portal(600)))
        library.syncSteam(listOf(portal(645)))
        library.deleteSession(only().lastSession!!)
        assertEquals(0, library.syncSteam(listOf(portal(645))))
        assertEquals(600, only().current!!.minutes)
    }

    @Test fun `new time on a finished game does not reopen it`() = runBlocking {
        library.addFromSteam(listOf(portal(600)))
        library.endCurrent(only().game.id, PlayState.FINISHED, day)
        library.syncSteam(listOf(portal(620)))
        assertEquals(Shelf.FINISHED, only().game.shelf)
        assertEquals(620, only().playthroughs.single().minutes)
    }

    @Test fun `a game added by hand joins its Steam copy without new hours`() = runBlocking {
        library.add(Game(title = "PORTAL™", shelf = Shelf.PLAYING), "PC", 300)
        assertEquals(0, library.syncSteam(listOf(portal(600))))
        assertEquals(400L, only().game.steamAppId)
        assertEquals(300, only().current!!.minutes)
        library.syncSteam(listOf(portal(630)))
        assertEquals(330, only().current!!.minutes)
    }

    @Test fun `console and phone copies are left alone`() = runBlocking {
        library.add(Game(title = "Portal", shelf = Shelf.PLAYING), "Nintendo Switch", 300)
        library.syncSteam(listOf(portal(600)))
        assertNull(only().game.steamAppId)
        assertEquals(300, only().current!!.minutes)
    }

    @Test fun `platforms are told apart by device`() {
        for (p in listOf("PC", "Steam Deck", "macOS", "Linux")) assertEquals(p, Device.PC, Device.of(p))
        for (p in listOf("Android", "iOS", "iPhone", "iPad")) assertEquals(p, Device.MOBILE, Device.of(p))
        for (p in listOf("PlayStation 5", "Xbox Series S/X", "Nintendo Switch 2", "Game Boy Advance", "SNES")) assertEquals(p, Device.CONSOLE, Device.of(p))
        assertNull(Device.of(" "))
    }
}
