package app.backlit

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.*
import app.backlit.social.*
import java.io.File
import java.net.ServerSocket
import java.time.Instant
import java.time.LocalDate
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** What came with 4.2: one failure no longer takes the rest with it. */
@RunWith(AndroidJUnit4::class)
class New42Test {
    private val app = ApplicationProvider.getApplicationContext<TestApp>()
    private val server = FakeRawg()
    private val today = LocalDate.now().toEpochDay()
    private val far = LocalDate.of(2031, 5, 6).toEpochDay()
    @After fun end() = server.stop()

    private fun lookups(url: String) = Lookups(app.library, app.settings, app.rawg, app.steamStore, app.appStore, app.gridDb, Steam(url), app.igdb, app.xbox, { null }, boxFile = File(app.cacheDir, "boxes.json"))
    private fun boxes(vararg ids: Int) = """{"response":{"store_items":[${ids.joinToString(",") { """{"appid":$it,"assets":{"asset_url_format":"steam/apps/$it/${'$'}{FILENAME}?t=1","library_capsule_2x":"b.jpg","library_capsule":"b.jpg"}}""" }}]}}"""

    @Test fun `one game without an answer does not keep the others from their date`() = runBlocking {
        server.body = """{"released":"2031-05-06"}"""; server.routes["/games/1?"] = "<html>"
        app.rawgUrl = server.url; app.settings.setRawgKey("k"); app.settings.setDatesReadAt(0)
        val (bad, good) = listOf(1L, 2L).map { app.library.add(Game(title = "Game $it", rawgId = it, shelf = Shelf.WISHLIST, releasedOn = today + 5), "") }
        app.sync.releases()
        assertEquals("As it was", today + 5, app.library.entry(bad)!!.game.releasedOn); assertEquals(far, app.library.entry(good)!!.game.releasedOn)
        val asked = server.all.size; app.sync.releases(); assertEquals("Once a day is enough", asked, server.all.size)
    }

    @Test fun `a service that refuses is not asked about every game`() = runBlocking {
        server.status = 429; app.rawgUrl = server.url; app.settings.setRawgKey("k"); app.settings.setDatesReadAt(0)
        repeat(4) { app.library.add(Game(title = "Game $it", rawgId = it + 1L, shelf = Shelf.WISHLIST, releasedOn = today + 5), "") }
        app.sync.releases(); assertEquals(1, server.all.size)
    }

    @Test fun `posts do not wait for each other when Steam is silent`() = runBlocking {
        val asked = java.util.concurrent.atomic.AtomicInteger()
        // Takes the question and hangs up, a second later.
        val mute = ServerSocket(0); val hear = kotlin.concurrent.thread(isDaemon = true) { while (!mute.isClosed) runCatching { mute.accept().use { asked.incrementAndGet(); Thread.sleep(1_000) } } }
        val lookups = lookups("http://127.0.0.1:${mute.localPort}")
        val took = measureTimeMillis { assertEquals(listOf("", "", "", ""), (1L..4L).map { async(Dispatchers.IO) { delay(it * 200); lookups.box(it) } }.awaitAll()) }
        val first = asked.get(); lookups.box(9); assertEquals("Not asked again right away", first, asked.get())
        assertNull("Nothing is known yet", lookups.boxKnown(1)); assertTrue("$took ms", took < 5_000)
        mute.close(); hear.interrupt()
    }

    @Test fun `box art is remembered after a restart`() = runBlocking {
        server.body = boxes(7); File(app.cacheDir, "boxes.json").delete()
        val first = lookups(server.url).box(7); assertTrue(first, first.endsWith("b.jpg?t=1")); assertEquals("", lookups(server.url).box(8)); val asked = server.all.size
        val later = lookups(server.url); assertEquals(first, later.box(7)); assertEquals("Steam has none", "", later.box(8)); assertEquals(asked, server.all.size)
        File(app.cacheDir, "boxes.json").writeText("{ cut off"); assertEquals(first, lookups(server.url).box(7))
    }

    @Test fun `a phone without room keeps the choice in mind and does not fall over`() = runBlocking {
        val net = FakeNet(app); net.neighbourhood(); net.joined()
        val known = File(app.filesDir, "social/known.json"); app.social.state.value
        // Stands where the new file would go, as a full phone cannot be made here.
        val block = File(app.filesDir, "social/known.json.new").apply { mkdirs() }; File(block, "x").writeText("x")
        app.social.setEveryone(false); app.social.looked(); delay(3_000)
        assertFalse(app.social.state.value.known.everyone); assertFalse("\"everyone\":false" in known.readText())
        block.deleteRecursively(); app.social.left()
        withTimeout(PATIENCE) { while ("\"everyone\":false" !in known.readText()) delay(20) }
        net.stop()
    }

    @Test fun `several small changes are written once, and none is lost`() = runBlocking {
        val net = FakeNet(app); net.neighbourhood(); net.joined(); app.social.state.value
        val known = File(app.filesDir, "social/known.json"); val before = known.readText()
        app.social.muteGame("Fez", true); app.social.muteGame("Hades", true); assertEquals("Waits", before, known.readText())
        // The phone ends the app before that. What the user chose stands in a file of its own already.
        val again = Social(app, Hosts(net.url, net.url, listOf(net.url), net.url, net.url, local = true), net.client, CoroutineScope(SupervisorJob()))
        assertEquals(2, again.state.value.known.mutedGames.size)
        withTimeout(PATIENCE) { while ("Hades" !in known.readText()) delay(20) }
        net.stop()
    }

    @Test fun `one part of the daily job that fails leaves the rest standing`() = runBlocking {
        val done = mutableListOf<Int>()
        DailyJob.step { error("Odd") }; DailyJob.step { done += 1 }; assertEquals(listOf(1), done)
        assertTrue(runCatching { DailyJob.step { throw CancellationException("Stopped") } }.isFailure)
    }

    @Test fun `a post from the future does not hold the top`() {
        val now = System.currentTimeMillis()
        fun at(ms: Long) = postOf("at://a/b/c", "c", "did:plc:a", buildJsonObject { put("kind", "finished"); put("createdAt", Instant.ofEpochMilli(ms).toString()); put("game", buildJsonObject { put("title", "Fez") }) }, false, now)!!.at
        assertEquals(0L, at(now + 40 * 86_400_000L)); assertEquals("A clock ahead", now, at(now + 60_000)); assertEquals(now - 5_000, at(now - 5_000))
    }
}
