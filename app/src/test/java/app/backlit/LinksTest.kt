package app.backlit

import android.app.Notification
import android.app.NotificationManager
import android.graphics.Bitmap
import android.graphics.Color
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.*
import com.google.zxing.BarcodeFormat
import com.google.zxing.oned.EAN13Writer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** The services 2.0 can be linked to, each played by a local stand-in, and the timer. */
@RunWith(AndroidJUnit4::class)
class LinksTest {
    private val app = ApplicationProvider.getApplicationContext<TestApp>()
    private val server = FakeRawg()
    private val notes get() = app.getSystemService(NotificationManager::class.java)
    private fun saved() = runBlocking { app.settings.values.first() }

    @After fun stop() = runBlocking {
        server.stop()
        app.settings.setTimer(null); app.settings.setXbox("", ""); app.settings.setRetro("", ""); app.settings.setSales(false); app.settings.setBackupFile("")
    }

    private fun problem(block: suspend () -> Unit): LinkProblem? = try { runBlocking { block() }; null } catch (e: LinkException) { e.problem }

    @Test fun `Xbox titles come without apps, shells and other shops' games, and hours are found wherever they are`() = runBlocking {
        server.routes["/player/titleHistory"] = """{"content":{"xuid":"99","titles":[
            {"titleId":"1","name":"Halo Infinite","type":"Game","displayImage":"http://store/halo.png","devices":["XboxSeries"],"titleHistory":{"lastTimePlayed":"2026-05-01T20:00:00.123Z"}},
            {"titleId":"2","name":"Netflix","type":"App"},{"titleId":"750323071","name":"Home","type":"Game"},
            {"titleId":"3","name":"Portal","type":"Game","devices":["Win32"],"achievement":{"totalAchievements":0}},
            {"titleId":"4","name":"Forza","type":"Game","devices":["XboxOne"],"titleHistory":{"lastTimePlayed":""}}]},"code":200}"""
        server.routes["/player/stats"] = """{"content":{"groups":[],"statlistscollection":[{"arrangebyfield":"xuid","stats":[{"name":"MinutesPlayed","titleid":"1","value":"754"},{"name":"MinutesPlayed","titleid":"4"}]}]},"code":200}"""
        server.routes["/achievements/stats/4"] = """{"content":{"statlistscollection":[{"stats":[{"name":"MinutesPlayed","titleid":"4","value":"60"}]}]},"code":200}"""
        val xbox = Xbox(server.url)
        val titles = xbox.titles(" key ")
        assertEquals("99", titles.player)
        assertEquals(listOf("Halo Infinite", "Forza"), titles.games.map { it.name })
        assertEquals("https://store/halo.png", titles.games[0].picture)
        assertTrue(titles.games[0].lastPlayed > 0)
        assertTrue(server.headers.any { it.equals("X-Authorization: key", ignoreCase = true) })
        assertEquals(mapOf("1" to 754, "4" to 60), xbox.minutes("key", "99", listOf("1", "4")))
        assertTrue(server.bodies.any { "\"arrangebyfield\":\"xuid\"" in it && "Hero" in it })
        // A refusal can hide behind a friendly status.
        server.routes["/player/titleHistory"] = """{"content":{"error":"slow down"},"code":429}"""
        assertEquals(LinkProblem.LIMIT, problem { xbox.titles("key") })
        server.status = 401
        assertEquals(LinkProblem.KEY_REFUSED, problem { xbox.titles("key") })
        assertEquals(LinkProblem.OFFLINE, problem { Xbox("http://localhost:1").titles("key") })
    }

    @Test fun `a linked Xbox account brings new time in by itself`() = runBlocking {
        app.linksUrl = server.url
        app.library.addFromXbox(listOf(XboxGame("1", "Halo Infinite", null, 0, 700)))
        app.settings.setXbox("key", "99")
        server.routes["/player/titleHistory"] = """{"xuid":"99","titles":[{"titleId":"1","name":"Halo Infinite","titleHistory":{"lastTimePlayed":"2099-01-01T00:00:00Z"}},{"titleId":"7","name":"Not added","titleHistory":{"lastTimePlayed":"2099-01-01T00:00:00Z"}}]}"""
        server.routes["/player/stats"] = """{"statlistscollection":[{"stats":[{"name":"MinutesPlayed","titleid":"1","value":"745"}]}]}"""
        assertEquals(1, app.sync.xbox()!!.updated)
        assertEquals(745, app.library.all().single().minutes)
        assertFalse("only the user's own games are asked about", server.bodies.any { "\"7\"" in it })
        assertTrue(saved().xboxSyncedAt > 0)
    }

    @Test fun `RetroAchievements lists what was played lately`() = runBlocking {
        server.body = """[{"GameID":319,"ConsoleID":3,"ConsoleName":"SNES","Title":"Chrono Trigger","ImageIcon":"/Images/1.png","ImageBoxArt":"/Images/2.png","LastPlayed":"2023-10-27 00:30:04","NumPossibleAchievements":77,"NumAchieved":23}]"""
        val game = Retro(server.url).recent("me too", "key").single()
        assertEquals(RetroGame(319, "Chrono Trigger", "SNES", "https://media.retroachievements.org/Images/2.png", 23, 77, 1698366604000), game)
        assertTrue("u=me+too&y=key" in server.asked)
        server.body = """{"message":"Unauthenticated."}"""
        assertEquals(LinkProblem.SERVER, problem { Retro(server.url).recent("a", "b") })
    }

    @Test fun `Steam's price is read, and a game without one is not an error`() = runBlocking {
        val store = SteamStore(server.url)
        server.body = """{"753640":{"success":true,"data":{"price_overview":{"currency":"USD","initial":2499,"final":1249,"discount_percent":50}}}}"""
        assertEquals(StorePrice(1249, 2499, "USD"), store.price(753640, "US"))
        assertTrue("cc=us" in server.asked)
        server.body = """{"753640":{"success":true,"data":[]}}"""
        assertNull(store.price(753640, "US"))
        server.body = """{"753640":{"success":false}}"""
        assertNull(store.price(753640, "US"))
    }

    @Test fun `a wished-for game is found on Steam, priced, and its sale told once`() = runBlocking {
        app.storesUrl = server.url
        server.routes["/storesearch/"] = """{"items":[{"type":"app","name":"Outer Wilds","id":753640}]}"""
        server.routes["/appdetails"] = """{"753640":{"success":true,"data":{"price_overview":{"currency":"USD","initial":2499,"final":1249}}}}"""
        val id = app.library.add(Game(title = "Outer Wilds", shelf = Shelf.WISHLIST))
        app.sync.prices(pause = 0)
        assertEquals(1249, app.library.entry(id)!!.game.price)
        val asked = server.all.size
        app.sync.prices(pause = 0)
        assertEquals("once a day is enough", asked, server.all.size)
        Reminder.news(app)
        assertEquals(0, shadowOf(notes).size())
        app.settings.setSales(true)
        Reminder.news(app)
        val note = shadowOf(notes).allNotifications.single()
        assertEquals("Outer Wilds is 50% off", note.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("\$12.49 on Steam, from \$24.99", note.extras.getString(Notification.EXTRA_TEXT))
        notes.cancelAll()
        Reminder.news(app)
        assertEquals(0, shadowOf(notes).size())
    }

    @Test fun `a barcode is read off a photo, also when it lies on its side`() {
        val bits = EAN13Writer().encode("0711719541028", BarcodeFormat.EAN_13, 600, 300)
        val photo = Bitmap.createBitmap(900, 700, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        for (x in 0 until bits.width) for (y in 0 until bits.height) if (bits[x, y]) photo.setPixel(x + 150, y + 200, Color.BLACK)
        assertEquals("0711719541028", barcodeIn(photo)?.padStart(13, '0'))
        val side = Bitmap.createBitmap(photo, 0, 0, 900, 700, android.graphics.Matrix().apply { postRotate(90f) }, true)
        assertEquals("0711719541028", barcodeIn(side)?.padStart(13, '0'))
        assertNull(barcodeIn(Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }))
        assertTrue(validBarcode("0711719541028") && validBarcode("711719541028"))
        assertFalse(validBarcode("0711719541027") || validBarcode("123") || validBarcode("71171954102a"))
    }

    @Test fun `a shop's title is cut down to the game's own`() {
        mapOf(
            "Elden Ring - PlayStation 5" to ("Elden Ring" to Platform.PLAYSTATION),
            "The Legend of Zelda: Tears of the Kingdom (Nintendo Switch)" to ("The Legend of Zelda: Tears of the Kingdom" to Platform.SWITCH),
            "Halo Infinite Xbox Series X Brand New" to ("Halo Infinite" to Platform.XBOX),
            "Sony PlayStation 4 - Bloodborne" to ("Bloodborne" to Platform.PLAYSTATION),
            "Persona 5 Royal" to ("Persona 5 Royal" to null),
        ).forEach { (sold, wanted) -> assertEquals(sold, wanted, Barcodes.product(sold).let { it.title to it.platform }) }
    }

    @Test fun `the timer survives anything, can be paused, and logs from the lock screen`() = runBlocking {
        val id = app.library.add(Game(title = "Hades", shelf = Shelf.PLAYING, typicalHours = 20), "PC")
        PlayTimer.start(app, id)
        val note = shadowOf(notes).allNotifications.single()
        assertEquals(Notification.VISIBILITY_PUBLIC, note.visibility)
        assertEquals(listOf("Stop and log", "Pause"), note.actions.map { it.title.toString() })
        assertEquals("About 20\u00A0h left to finish", note.extras.getString(Notification.EXTRA_TEXT))
        assertTrue(note.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        // An hour and a bit ago, as after a restart.
        app.settings.setTimer(Running(id, System.currentTimeMillis() - 65 * 60_000L, 0))
        TimerReceiver.act(app, TimerReceiver.PAUSE)
        assertTrue(saved().timer!!.paused)
        assertEquals(65, saved().timer!!.minutes(System.currentTimeMillis() + 9_000_000))
        TimerReceiver.act(app, TimerReceiver.START)
        assertFalse(saved().timer!!.paused)
        TimerReceiver.act(app, TimerReceiver.STOP)
        assertNull(saved().timer)
        assertEquals(65, app.library.entry(id)!!.minutes)
        assertEquals("1\u00A0h\u00A05\u00A0m logged. Tap to add a note", shadowOf(notes).allNotifications.single().extras.getString(Notification.EXTRA_TEXT))
        // Too short to mean anything.
        TimerReceiver.act(app, TimerReceiver.START)
        assertEquals("with nothing to resume, it starts on the current game", id, saved().timer!!.gameId)
        TimerReceiver.act(app, TimerReceiver.STOP)
        assertEquals(65, app.library.entry(id)!!.minutes)
    }

    @Test fun `starting on another game logs the first, and a deleted game takes its timer along`() = runBlocking {
        val a = app.library.add(Game(title = "A", shelf = Shelf.PLAYING)); val b = app.library.add(Game(title = "B", shelf = Shelf.PLAYING))
        app.settings.setTimer(Running(a, System.currentTimeMillis() - 10 * 60_000L, 5 * 60_000L))
        PlayTimer.start(app, b)
        assertEquals(15, app.library.entry(a)!!.minutes)
        assertEquals(b, saved().timer!!.gameId)
        app.library.deleteGame(b)
        PlayTimer.show(app)
        assertNull(saved().timer)
        assertEquals(0, shadowOf(notes).size())
    }

    @Test fun `the smaller widgets and the shortcuts name the current game`() = runBlocking {
        app.library.replaceAll(app.sampleLibrary())
        val playing = app.library.all().filter { it.game.shelf == Shelf.PLAYING }.sortedByDescending { it.game.touchedAt }
        val lead = playing.first()
        fun View.text(id: Int) = findViewById<TextView>(id).text.toString()
        val small = HomeWidget.small(app, lead, null).apply(app, null)
        assertEquals(lead.game.title, small.text(R.id.title))
        val idle = HomeWidget.row(app, lead, null).apply(app, null)
        assertEquals("Start", idle.text(R.id.action))
        val running = HomeWidget.row(app, lead, Running(lead.game.id, System.currentTimeMillis(), 0)).apply(app, null)
        assertEquals("Stop", running.text(R.id.action))
        assertEquals(View.VISIBLE, running.findViewById<View>(R.id.clock).visibility)
        val shortcuts = Shortcuts.make(app, playing, emptyList())
        assertEquals(listOf("Time ${lead.game.title}") + playing.take(3).map { "Log ${it.game.title}" }, shortcuts.map { it.shortLabel.toString() })
        assertEquals(lead.game.id, shortcuts[1].intent!!.getLongExtra(MainActivity.LOG, 0))
    }

    @Test fun `the one file is written over, and a file that is gone is reported`() = runBlocking {
        app.library.add(Game(title = "Hades"))
        val file = java.io.File(app.cacheDir, "drive.json").apply { writeText("x".repeat(100_000)) }
        app.settings.setBackupFile(android.net.Uri.fromFile(file).toString())
        app.autoBackup.runFile()
        assertTrue(saved().fileBackedUpAt > 0 && !saved().fileFailed)
        assertEquals(1, app.backup.read(file.readText()))
        app.settings.setBackupFile("content://nowhere/file")
        app.autoBackup.runFile()
        assertTrue(saved().fileFailed)
    }
}
