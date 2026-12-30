package app.backlit

import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.Game
import app.backlit.data.GameEntry
import app.backlit.data.Library
import app.backlit.data.LinkProblem
import app.backlit.data.Ownership
import app.backlit.data.PlayState
import app.backlit.data.Preferences
import app.backlit.data.RawgException
import app.backlit.data.RawgProblem
import app.backlit.data.Shelf
import app.backlit.data.SteamProblem
import app.backlit.data.StoreGame
import app.backlit.data.Untidy
import app.backlit.data.achievementsOf
import app.backlit.data.having
import app.backlit.ui.Notice
import app.backlit.ui.Order
import app.backlit.ui.noticeFor
import app.backlit.ui.reasonFor
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** Search without a key, other shops' prices, the wishlist, what needs tidying, notices, the monthly recap, and the game of a widget. */
@RunWith(AndroidJUnit4::class)
class New25Test {
    private val app = ApplicationProvider.getApplicationContext<TestApp>()
    private val server = FakeRawg()
    private var day = 21_000L
    private val library = Library(app.database, { day })

    @Before fun start() = runBlocking<Unit> {
        app.storesUrl = server.url; app.rawgUrl = server.url; app.steamUrl = server.url; app.linksUrl = server.url; app.dealsUrl = server.url
        app.settings.setRawgKey(""); app.settings.setGridKey(""); app.settings.setIgdb("", ""); app.settings.setDealKey("")
        app.settings.disconnectSteam(); app.settings.setXbox("", "")
        library.deleteAll()
    }

    @After fun end() = server.stop()

    private suspend fun saved() = app.settings.values.first()
    private suspend fun game(title: String): GameEntry = library.all().single { it.game.title == title }

    // Search

    @Test fun `a search needs no key and joins the shops`() = runBlocking {
        server.routes["storesearch"] = """{"items":[{"type":"app","id":504230,"name":"Celeste"},{"type":"app","id":3,"name":"Celeste Soundtrack Player"},{"type":"app","id":646570,"name":"Slay the Spire"}]}"""
        server.routes["/search?"] = """{"results":[{"trackName":"Slay the Spire","trackViewUrl":"https://apps.apple.com/1","genres":["Games"],"releaseDate":"2020-06-13T07:00:00Z"},{"trackName":"Slay the Spire Pocket","trackViewUrl":"https://apps.apple.com/2","genres":["Games"],"releaseDate":"2014-02-06T08:00:00Z"}]}"""
        val hits = app.search.games("slay the spire")
        assertTrue(hits.onlyStores)
        assertNull(hits.refused)
        assertEquals("The exact title leads", "Slay the Spire", hits.all.first().game.title)
        val both = hits.all.first().game
        assertEquals(646570L, both.priceId)
        assertTrue("It is one game, on the computer and on the phone", "Android" in both.platforms && "PC" in both.platforms)
        assertEquals(1, hits.all.count { it.game.title == "Slay the Spire" })
        assertTrue(hits.all.any { it.game.title == "Slay the Spire Pocket" && it.detail == "Mobile" })
        assertTrue("No key was sent anywhere", server.all.none { "key=" in it })
        assertEquals("Every row can be told apart", hits.all.size, hits.all.map { it.key }.distinct().size)
    }

    @Test fun `a refused key still finds games, and says so`() = runBlocking {
        app.settings.setRawgKey("old"); server.status = 401
        // The shops refuse here too, so nobody answered.
        assertEquals(RawgProblem.SERVER, assertThrows(RawgException::class.java) { runBlocking { app.search.games("hades") } }.problem)
        app.rawgUrl.let { assertTrue(server.all.any { "key=old" in it }) }
    }

    @Test fun `a game of the search is known by its number or its title, unless the years differ`() = runBlocking {
        library.add(Game(title = "Prey", year = 2006), ""); library.add(Game(title = "Hades", priceId = 1145360))
        val all = library.all()
        assertNull(all.having(Game(title = "Prey", year = 2017)))
        assertNotNull(all.having(Game(title = "Prey")))
        assertNotNull(all.having(Game(title = "Hades: Something", priceId = 1145360)))
    }

    // The wishlist and prices

    @Test fun `the Steam wishlist comes in its own order, and nothing twice`() = runBlocking {
        server.routes["GetWishlist"] = """{"response":{"items":[{"appid":10,"priority":0,"date_added":1700000000},{"appid":20,"priority":2,"date_added":1700000000},{"appid":30,"priority":1,"date_added":1600000000}]}}"""
        server.routes["GetItems"] = """{"response":{"store_items":[{"appid":10,"name":"Ten"},{"appid":20,"name":"Twenty"},{"appid":30,"name":"Thirty"}]}}"""
        val wishes = app.steam.wishlist("7656")
        assertEquals(listOf(30L, 20L, 10L), wishes.map { it.appId })
        val names = app.steam.names(wishes.map { it.appId })
        library.add(Game(title = "Twenty"))
        val picked = wishes.map { StoreGame(names.getValue(it.appId), null, it.appId) }
        assertEquals(2, library.addWishes(picked))
        assertEquals(0, library.addWishes(picked))
        assertEquals(listOf("Thirty", "Ten"), library.all().filter { it.game.shelf == Shelf.WISHLIST }.sortedByDescending { it.game.touchedAt }.map { it.game.title })
        server.routes["GetWishlist"] = """{"response":{}}"""
        assertTrue("A private one is empty", app.steam.wishlist("7656").isEmpty())
    }

    @Test fun `with a key the lowest price of all shops counts, and without one Steam's`() = runBlocking {
        val id = library.add(Game(title = "Hades", shelf = Shelf.WISHLIST, priceId = 1145360))
        server.routes["appdetails"] = """{"1145360":{"success":true,"data":{"price_overview":{"currency":"USD","initial":2499,"final":2499}}}}"""
        app.sync.prices(pause = 0)
        assertEquals(listOf<Any?>(2499, "", null), library.entry(id)!!.game.run { listOf(price, shop, shopLink) })
        assertTrue(server.all.none { "lookup" in it })

        app.settings.setDealKey("k"); library.forgetPrices()
        server.routes["/games/lookup"] = """{"found":true,"game":{"id":"abc"}}"""
        server.routes["/games/prices"] = """[{"id":"abc","deals":[
            {"shop":{"id":61,"name":"Steam"},"price":{"amount":24.99,"amountInt":2499,"currency":"USD"},"regular":{"amount":24.99,"amountInt":2499,"currency":"USD"},"url":"https://a/1"},
            {"shop":{"id":35,"name":"GOG"},"price":{"amount":9.99,"amountInt":999,"currency":"USD"},"regular":{"amount":24.99,"amountInt":2499,"currency":"USD"},"url":"https://a/2"}]}]"""
        app.sync.prices(pause = 0)
        assertEquals(listOf<Any?>(999, 2499, "GOG", "https://a/2"), library.entry(id)!!.game.run { listOf(price, fullPrice, shop, shopLink) })
        // The other shops stay silent one day, and Steam still answers.
        library.forgetPrices(); server.routes["/games/prices"] = "not json"
        app.sync.prices(pause = 0)
        assertEquals(listOf<Any?>(2499, ""), library.entry(id)!!.game.run { listOf(price, shop) })
    }

    // Xbox

    @Test fun `achievements on Xbox tell what is done, and keep a secret`() = runBlocking {
        server.routes["/achievements/player/99/7"] = """{"achievements":[
            {"id":"1","name":"Later","description":"Did it","lockedDescription":"Do it","progressState":"NotStarted","rarity":{"currentPercentage":12.5}},
            {"id":"2","name":"Ending","description":"The end","progressState":"NotStarted","isSecret":true},
            {"id":"3","name":"First steps","description":"Began","progressState":"Achieved","progression":{"timeUnlocked":"2026-05-01T20:00:00.0000000Z"}}]}"""
        val all = app.xbox.achievements("k", "99", "7")
        assertEquals(listOf("First steps", "Later", "Secret achievement"), all.map { it.name }.sortedBy { listOf("First steps", "Later", "Secret achievement").indexOf(it) })
        assertEquals("First steps", all.first().name)
        assertTrue(all.first().done && all.first().on != null)
        assertFalse("What it is stays hidden", all.any { "end" in it.about })
        // One from an older console has a list of its own.
        server.routes["/achievements/player/99/8"] = """{"achievements":[]}"""
        server.routes["/achievements/x360/99/title/8"] = """{"achievements":[{"id":4,"name":"Old","description":"x","unlocked":true,"timeUnlocked":"2012-05-01T20:00:00Z"}]}"""
        assertTrue(app.xbox.achievements("k", "99", "8").single().done)
        val linked = Preferences(xboxKey = "k", xboxPlayer = "99")
        assertEquals("Xbox", linked.achievementsOf(Game(title = "a", xboxId = "7")))
        assertNull(linked.achievementsOf(Game(title = "a", steamAppId = 7)))
    }

    // Notices

    @Test fun `a sync that stopped is said, a short silence is not`() {
        val now = 1_800_000_000_000L
        fun steam(problem: SteamProblem?, hoursAgo: Int) = Preferences(steamKey = "k", steamId = "7", steamTrouble = problem, steamSyncedAt = now - hoursAgo * 3_600_000L)
        assertNull(noticeFor(steam(null, 200), 3, false, now))
        val refused = noticeFor(steam(SteamProblem.KEY_REFUSED, 1), 3, false, now) as Notice.Silent
        assertEquals("Steam", refused.what.service)
        assertTrue("no longer accepts your key" in reasonFor(refused.what))
        assertNull("One hour without an answer is nothing", noticeFor(steam(SteamProblem.entries.first { !it.lasts }, 1), 3, false, now))
        assertNull("It is not connected any more", noticeFor(Preferences(xboxTrouble = LinkProblem.KEY_REFUSED), 3, false, now))
        assertEquals("A crash comes first", Notice.Crashed, noticeFor(steam(SteamProblem.KEY_REFUSED, 1), 30, true, now))
    }

    @Test fun `a new key for the same account carries on where the old one stopped`() = runBlocking {
        app.settings.connectSteam("old", "7"); app.settings.setSteamSyncedAt(5_000); app.settings.setSteamTrouble(SteamProblem.KEY_REFUSED)
        app.settings.connectSteam("new", "7")
        assertEquals(listOf<Any?>("new", 5_000L, null), saved().run { listOf(steamKey, steamSyncedAt, steamTrouble) })
        app.settings.connectSteam("new", "8"); assertEquals("Another account begins anew", 0L, saved().steamSyncedAt)
        app.settings.setXbox("old", "9"); app.settings.setXboxSyncedAt(6_000); app.settings.setXbox("new", "9"); assertEquals(6_000L, saved().xboxSyncedAt)
        app.settings.setXbox("", ""); assertEquals(0L, saved().xboxSyncedAt)
        app.settings.disconnectSteam()
    }

    @Test fun `a backup is offered once, after ten games, to those without one`() {
        assertNull(noticeFor(Preferences(), 9, false))
        assertEquals(Notice.NoBackup(10), noticeFor(Preferences(), 10, false))
        assertNull(noticeFor(Preferences(backupAsked = true), 10, false))
        assertNull(noticeFor(Preferences(backupFolder = "content://x"), 10, false))
        assertNull(noticeFor(Preferences(backupFile = "content://x"), 10, false))
    }

    @Test fun `a problem report holds the place in the code and no key`() {
        val key = "a1B2c3D4e5F6a7B8c9D0e1F2a3B4c5D6"
        val report = Crash.report(IllegalStateException("https://api.rawg.io/api/games?key=$key&search=x and $key"), LocalDateTime.of(2026, 12, 29, 9, 5, 7))
        assertFalse(key in report)
        assertTrue("https://api.rawg.io/api/games" in report)
        assertTrue("IllegalStateException" in report && "New25Test" in report)
        val quoting = Crash.report(object : IllegalArgumentException("JSON input: Celeste, finished with Sam") {}.let { RuntimeException("Celeste", it) })
        assertFalse("Celeste" in quoting || "Sam" in quoting)
        assertTrue("Caused by" in quoting)
        assertTrue("2026-12-29 09:05" in report)
        assertTrue(BuildConfig.VERSION_NAME in report)
    }

    // Tidy up

    @Test fun `what the library lacks is counted, and settled with one day`() = runBlocking {
        val hades = library.add(Game(title = "Hades", shelf = Shelf.PLAYING, coverUrl = "https://a/1.jpg"), "PC")
        library.logSession(hades, day, 95, "", source = "From Steam")
        val session = library.entry(hades)!!.current!!.sessions.single()
        library.updateSession(session.copy(since = day - 2))
        val done = library.add(Game(title = "Fez", shelf = Shelf.PLAYING), "")
        library.logSession(done, day - 9, 60, ""); library.endCurrent(done, PlayState.FINISHED, null)
        library.add(Game(title = "Later", shelf = Shelf.WISHLIST, coverUrl = "https://a/2.jpg"))
        val left = Untidy(library.all())
        assertEquals(listOf(1, 1, listOf("Fez"), listOf("Fez"), 0), listOf(left.unsure.size, left.endless.size, left.placeless.map { it.game.title }, left.coverless.map { it.game.title }, left.twice))
        assertEquals(4, left.count)

        library.updateSession(left.unsure.single().second.copy(playedOn = day - 1, since = null))
        library.updatePlaythrough(left.endless.single().second.playthrough.copy(endedOn = day - 9))
        val undo = library.setCopyAll(setOf(done), "Nintendo Switch", Ownership.DISC)
        library.update(game("Fez").game.copy(coverUrl = "https://a/3.jpg"))
        assertEquals(0, Untidy(library.all()).count)
        assertEquals("Nintendo Switch" to Ownership.DISC, game("Fez").let { it.platform to it.game.ownership })
        undo()
        assertEquals("", game("Fez").platform)
    }

    @Test fun `every way of sorting puts what is missing last`() = runBlocking {
        val a = library.add(Game(title = "Abzu", year = 2016, typicalHours = 2)); val b = library.add(Game(title = "Braid", year = 2008, typicalHours = 6)); val c = library.add(Game(title = "Cocoon"))
        library.logSession(b, day, 300, ""); library.logSession(a, day - 1, 60, "")
        fun by(order: Order) = runBlocking { library.all() }.sortedWith(order.sort()).map { it.game.title.first() }.joinToString("")
        assertEquals("BAC", by(Order.HOURS)); assertEquals("ABC", by(Order.LENGTH)); assertEquals("ABC", by(Order.RELEASE)); assertEquals("CBA", by(Order.ADDED)); assertEquals("ABC", by(Order.TITLE)); assertEquals("BAC", by(Order.PLAYED))
        assertTrue(c > b)
    }

    // The recap of a month

    @Test fun `the first of the month brings the recap once, and only of a month with hours`() = runBlocking {
        val first = LocalDate.of(2026, 12, 1)
        val notes = shadowOf(app.getSystemService(NotificationManager::class.java))
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        app.settings.setMonthly(true)
        library.add(Game(title = "Hades", shelf = Shelf.PLAYING)).let { library.logSession(it, LocalDate.of(2026, 11, 12).toEpochDay(), 150, "") }
        Reminder.month(app, LocalDate.of(2026, 11, 1)); assertEquals("October was empty", 0, notes.size())
        Reminder.month(app, first)
        val note = notes.allNotifications.single()
        assertTrue("Hades" in shadowOf(note).contentText)
        assertEquals("2026-11", shadowOf(note.contentIntent).savedIntent.getStringExtra(MainActivity.RECAP))
        app.getSystemService(NotificationManager::class.java).cancelAll()
        Reminder.month(app, first.plusDays(1)); assertEquals("It was told", 0, notes.size())
        app.settings.setMonthly(false); app.settings.setMonthTold(""); Reminder.month(app, first); assertEquals(0, notes.size())
        app.settings.setMonthly(true)
    }

    // Widgets

    @Test fun `each widget keeps its own game, and follows the current one without a choice`() = runBlocking {
        val lead = library.add(Game(title = "Hades", shelf = Shelf.PLAYING), "PC"); val other = library.add(Game(title = "Celeste", shelf = Shelf.PLAYING), "PC")
        library.logSession(other, day, 10, ""); library.logSession(lead, day, 10, "")
        library.update(library.entry(lead)!!.game.copy(touchedAt = Long.MAX_VALUE / 2))
        val manager = AppWidgetManager.getInstance(app)
        val shadow = shadowOf(manager)
        val a = shadow.createWidget(HomeWidget::class.java, R.layout.widget); val b = shadow.createWidget(HomeWidget::class.java, R.layout.widget)
        val timer = shadow.createWidget(TimerWidget::class.java, R.layout.widget_timer)
        fun title(id: Int) = shadow.getViewFor(id).findViewById<TextView>(R.id.title).text.toString()
        app.settings.setWidget(b, other); app.settings.setWidget(timer, other)
        // Being put on the home screen makes each of them ask for itself as well.
        Thread.sleep(400); HomeWidget.refresh(app)
        assertEquals(listOf("Hades", "Celeste", "Celeste"), listOf(title(a), title(b), title(timer)))
        // Its button starts that game, not the one that leads.
        TimerReceiver.act(app, TimerReceiver.START, other)
        assertEquals(other, saved().timer!!.gameId)
        PlayTimer.clear(app)
        library.deleteGame(other); HomeWidget.refresh(app)
        assertEquals("Its game is gone", "Hades", title(b))
        app.settings.setWidget(b, null); app.settings.setWidget(timer, null)
        assertTrue(saved().widgets.isEmpty())
    }

    @Test fun `the page that chooses a widget's game only opens for our own widgets`() {
        val intent = Intent(app, WidgetActivity::class.java)
        ActivityScenario.launchActivityForResult<WidgetActivity>(intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 4711)).use { assertEquals(android.app.Activity.RESULT_CANCELED, it.result.resultCode) }
        assertTrue(AppWidgetManager.getInstance(app).getAppWidgetIds(ComponentName(app, ReleaseWidget::class.java)).isEmpty())
    }
}
