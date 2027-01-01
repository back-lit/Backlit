package app.backlit

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.*
import app.backlit.ui.alike
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Which game it is, two that are one, lists that fill themselves, links, and finding what was written. */
@RunWith(AndroidJUnit4::class)
class TidyTest {
    private val app = ApplicationProvider.getApplicationContext<TestApp>()
    private var day = 21_000L
    private val library = Library(app.database, { day })
    private val stores = FakeRawg()
    private val rawg = FakeRawg()
    private val igdb = FakeRawg()

    @Before fun start() = runBlocking<Unit> {
        app.storesUrl = stores.url; app.dataUrl = stores.url; app.rawgUrl = rawg.url; app.igdbUrl = igdb.url
        app.settings.setRawgKey(""); app.settings.setGridKey(""); app.settings.setIgdb("", "")
        igdb.routes["/token"] = """{"access_token":"pass","expires_in":5000000}"""
        library.deleteAll()
    }

    @After fun stop() = runBlocking<Unit> { listOf(stores, rawg, igdb).forEach { it.stop() }; app.settings.setIgdb("", ""); app.settings.setRawgKey("") }

    private suspend fun the(id: Long) = library.entry(id)!!
    private suspend fun add(title: String, shelf: Shelf = Shelf.BACKLOG, platform: String = "PC", change: (Game) -> Game = { it }) = library.add(change(Game(title = title, shelf = shelf)), platform)

    // Two that are one

    @Test fun `the same game under two titles is found, and a remake or a second part is not`() {
        fun pairs(vararg titles: Pair<String, Int?>) = twins(titles.mapIndexed { i, (t, y) -> GameEntry(Game(id = i + 1L, title = t, year = y), emptyList()) }).size
        assertEquals(1, pairs("The Witcher 3: Wild Hunt" to 2015, "The Witcher\u00AE 3: Wild Hunt - Game of the Year Edition" to 2016))
        assertEquals(1, pairs("Hades" to null, "Hades (Windows)" to 2020))
        assertEquals(1, pairs("Final Fantasy VII" to 1997, "FINAL FANTASY 7" to null))
        assertEquals(1, pairs("Sea of Thieves 2023 Edition".replace(" 2023 Edition", "") to 2018, "Sea of Thieves Deluxe Edition" to 2018))
        assertEquals(0, pairs("Resident Evil 4" to 2005, "Resident Evil 4" to 2023))
        assertEquals(0, pairs("Hades" to 2020, "Hades II" to 2025))
        assertEquals(0, pairs("The Last of Us" to 2013, "The Last of Us Remastered" to 2014))
        assertEquals(0, pairs("Portal" to 2007, "Portal 2" to 2011))
        assertEquals("Three make two pairs, both with the first", 2, pairs("Celeste" to null, "Celeste" to null, "Celeste" to null))
    }

    @Test fun `two of one shop are two games, and so is a pair the user parted`() = runBlocking<Unit> {
        val a = add("Doom") { it.copy(steamAppId = 1) }
        val b = add("DOOM") { it.copy(steamAppId = 2) }
        assertTrue(twins(library.all()).isEmpty())
        library.update(the(b).game.copy(steamAppId = null))
        assertEquals(1, twins(library.all()).size)
        library.keepApart(a, b)
        assertTrue(twins(library.all()).isEmpty())
    }

    @Test fun `combining adds up, loses nothing, and can be undone`() = runBlocking<Unit> {
        val steam = add("Celeste", Shelf.PLAYING) { it.copy(steamAppId = 504230, steamMinutes = 100, tenths = 90, ratedOn = 20_000, review = "Hard", lists = "Cosy", links = "https://a.com Wiki", paid = 500) }
        val console = add("Celeste (Switch)", Shelf.FINISHED, "Nintendo Switch") { it.copy(tenths = 80, ratedOn = 19_000, review = "Harder", lists = "cosy|Short", links = "https://b.com Map", paid = 1000, developer = "Maddy Makes Games") }
        val extra = add("Celeste Classic") { it.copy(parentId = console) }
        library.logSession(steam, 20_990, 60, "Chapter 2")
        library.addStep(Step(gameId = console, kind = StepKind.QUEST, text = "Berries"))
        library.updatePlaythrough(the(console).playthroughs.first().playthrough.copy(startingMinutes = 300))
        val before = library.all()
        val total = the(steam).minutes + the(console).minutes
        val undo = library.merge(steam, console)
        assertEquals(2, library.all().size)
        with(the(steam)) {
            assertEquals(total, minutes)
            assertEquals(listOf("Celeste", Shelf.PLAYING, 90, "Hard\n\nHarder", "Cosy|Short", 1500, 504230L, "Maddy Makes Games"), listOf(game.title, game.shelf, game.tenths, game.review, game.lists, game.paid, game.steamAppId, game.developer))
            assertEquals(listOf("Wiki", "Map"), game.linkList.map { it.name })
            assertEquals("The other score is an earlier one", listOf(80), opinions.map { it.tenths })
            assertEquals(listOf("Berries"), steps.map { it.text })
            assertEquals(setOf("PC", "Nintendo Switch"), playthroughs.map { it.playthrough.platform }.toSet())
            assertEquals(1, playthroughs.count { it.playthrough.state == PlayState.IN_PROGRESS })
        }
        assertEquals("What belonged to the other belongs to it now", steam, the(extra).game.parentId)
        undo()
        val after = library.all()
        assertEquals(before.map { it.game }.sortedBy { it.id }, after.map { it.game }.sortedBy { it.id })
        assertEquals(before.sumOf { it.minutes }, after.sumOf { it.minutes })
        assertEquals(before.sortedBy { it.game.id }.map { e -> e.playthroughs.map { it.playthrough }.toSet() }, after.sortedBy { it.game.id }.map { e -> e.playthroughs.map { it.playthrough }.toSet() })
        assertEquals(1, the(console).steps.size)
    }

    @Test fun `one run on one system in both stays one run`() = runBlocking<Unit> {
        val a = add("Hades", Shelf.PLAYING); val b = add("Hades", Shelf.PLAYING)
        library.logSession(a, 20_990, 60, "One"); library.logSession(b, 20_991, 30, "Two")
        library.merge(a, b)
        with(the(a)) { assertEquals(1, playthroughs.size); assertEquals(90, minutes); assertEquals(setOf("One", "Two"), playthroughs.single().sessions.map { it.note }.toSet()) }
    }

    @Test fun `titles that share words are offered first`() = runBlocking<Unit> {
        val a = add("Zelda: Breath of the Wild"); listOf("Astro Bot", "Breath of Fire", "The Legend of Zelda BOTW, Breath Wild").forEach { add(it) }
        assertEquals("The Legend of Zelda BOTW, Breath Wild", alike(the(a).game, library.all()).first().game.title)
        assertEquals(3, alike(the(a).game, library.all()).size)
    }

    // Which game it is

    @Test fun `three databases make one list, and a shared title is not guessed at`() {
        val old = Match("Prey", 2006, igdbId = 1); val new = Match("Prey", 2017, igdbId = 2, steamId = 480490)
        fun rawg(id: Long, year: Int) = RawgGame(id = id, slug = "prey-$id", name = "Prey", released = "$year-05-05")
        val all = together(listOf(old, new), listOf(rawg(10, 2017), rawg(11, 2006)), listOf(StoreGame(title = "Prey", year = null, appId = 480490), StoreGame(title = "Prey", year = null, appId = 3970)))
        assertEquals(listOf(11L, 10L), all.take(2).map { it.rawg?.id })
        assertEquals("Two games have this title, so the third entry stands alone", listOf(null, 480490L, 3970L), all.map { it.steamId })
        assertEquals(1, together(listOf(Match("Tunic", 2022, igdbId = 5)), emptyList(), listOf(StoreGame(title = "TUNIC", year = null, appId = 553420))).single().let { if (it.steamId == 553420L) 1 else 0 })
    }

    @Test fun `a match replaces what was looked up, keeps what the user wrote, and can be undone`() = runBlocking<Unit> {
        val id = add("Prey", Shelf.PLAYING) { it.copy(year = 2006, about = "A garage", aboutSource = Source.RAWG, tenths = 85, review = "Mimics", igdbId = 1, toStory = 600, others = 70, lists = "Space") }
        library.logSession(id, 20_990, 60, "Lobby")
        val before = the(id).game
        val undo = library.rematch(id, Match("Prey", 2017, "https://p/new.jpg", igdbId = 2, steamId = 480490, platforms = "PC|Xbox One"))
        with(the(id)) {
            assertEquals(listOf<Any?>(true, 2017, "", null, 2L, null, null, "https://p/new.jpg", 480490L), listOf<Any?>(game.matched, game.year, game.about, game.aboutSource, game.igdbId, game.toStory, game.others, game.coverUrl, game.storeId))
            assertEquals(listOf<Any?>("Prey", 85, "Mimics", "Space", 60), listOf<Any?>(game.title, game.tenths, game.review, game.lists, minutes))
            assertNull("Not on the user's Steam account", game.steamAppId)
        }
        library.rate(id, 91)
        undo()
        with(the(id).game) { assertEquals(listOf<Any?>(false, 2006, "A garage", 600, 91), listOf<Any?>(matched, year, about, toStory, tenths)) }
        assertEquals(before.coverUrl, the(id).game.coverUrl)
    }

    @Test fun `a matched game is asked about by its number and never by its title`() = runBlocking<Unit> {
        app.settings.setIgdb("a", "b")
        igdb.routes["games"] = """[{"id":2,"name":"Prey","slug":"prey-2017","summary":"A station.","first_release_date":1493942400}]"""
        val id = app.library.add(Game(title = "Prey", matched = true, igdbId = 2), "PC")
        app.lookups.rematched(id)
        val game = app.library.entry(id)!!.game
        assertEquals(listOf<Any?>("A station.", Source.IGDB, "https://www.igdb.com/games/prey-2017"), listOf<Any?>(game.about, game.aboutSource, game.aboutLink))
        assertTrue(igdb.bodies.filter { "fields" in it }.none { "search" in it })
        assertTrue("No shop was asked for a title", stores.all.none { "storesearch" in it || "/search" in it })
        app.library.deleteAll()
    }

    @Test fun `looking for matches says when nobody could be reached`() = runBlocking<Unit> {
        stores.status = 500
        assertTrue(app.lookups.matches("Prey").failed)
        stores.status = 200; stores.routes["list=search"] = "{}"
        stores.routes["storesearch"] = """{"items":[{"type":"app","id":480490,"name":"Prey"}]}"""
        with(app.lookups.matches("Prey")) { assertFalse(failed); assertEquals(480490L, found.single().steamId) }
        stores.routes["storesearch"] = """{"items":[]}"""
        with(app.lookups.matches("Prey")) { assertFalse(failed); assertTrue(found.isEmpty()) }
    }

    @Test fun `Steam stops adding hours to a game it was wrong about`() = runBlocking<Unit> {
        val id = add("Prey") { it.copy(steamAppId = 3970, steamMinutes = 40) }
        val undo = library.unlinkSteam(id)
        with(the(id).game) { assertNull(steamAppId); assertTrue(steamOff) }
        library.syncSteam(listOf(SteamGame(3970, "Prey", 500)))
        assertNull(the(id).game.steamAppId)
        assertEquals(0, the(id).minutes)
        undo()
        assertEquals(3970L, the(id).game.steamAppId)
    }

    @Test fun `a series game that is not here is described without being saved`() = runBlocking<Unit> {
        stores.routes["storesearch"] = """{"items":[{"type":"app","id":400,"name":"Portal"}]}"""
        stores.routes["appdetails"] = """{"400":{"success":true,"data":{"name":"Portal","short_description":"A test.","release_date":{"coming_soon":false,"date":"10 Oct, 2007"}}}}"""
        val seen = app.lookups.preview(Volume("Portal", "Portal", year = 2007).toGame()).toList()
        assertEquals("", seen.first().about)
        assertEquals("A test.", seen.last().about)
        assertEquals("Portal", seen.last().series)
        assertTrue(app.library.all().isEmpty())
    }

    // Lists that fill themselves

    @Test fun `a smart list follows its rules`() = runBlocking<Unit> {
        add("Tunic", platform = "Nintendo Switch") { it.copy(platforms = "PC|Nintendo Switch", genres = "Adventure", toExtras = 720) }
        val short = add("Celeste", platform = "Nintendo Switch") { it.copy(platforms = "PC|Nintendo Switch", genres = "Platformer", toExtras = 500) }
        add("Balatro") { it.copy(platforms = "PC", toExtras = 400) }
        val list = SmartList(name = "Short on Switch", platforms = Platform.of("Nintendo Switch")!!.name, longest = 10, unplayed = true)
        fun on(l: SmartList) = runBlocking { library.all().filter(l::has).map { it.game.title } }
        assertEquals(listOf("Celeste"), on(list))
        library.logSession(short, 20_999, 30, "")
        assertEquals("It left when it was played", emptyList<String>(), on(list))
        assertTrue(SmartList(name = "Nothing").isEmpty)
        assertEquals("A list without rules holds nothing", emptyList<String>(), on(SmartList(name = "Nothing")))
        library.rate(short, 90)
        assertEquals(listOf("Celeste"), on(SmartList(name = "", tags = "Platformer", lowest = 90)))
        assertEquals("Scored 9.0 or more", SmartList(name = "", lowest = 90).rules.single())
        library.save(list)
        val kept = library.allSmartLists().single()
        library.save(kept.copy(name = "Renamed"), kept.name)
        assertEquals(listOf("Renamed"), library.allSmartLists().map { it.name })
    }

    @Test fun `a list holds what was put on it and what fits its rules`() = runBlocking<Unit> {
        val hades = add("Hades") { it.copy(lists = "Cozy|Short") }
        add("Celeste") { it.copy(toExtras = 500) }
        add("Tunic") { it.copy(toExtras = 1_200) }
        suspend fun lists() = library.all().let { all -> ownLists(all, library.allSmartLists()).associate { l -> l.name to all.filter(l::has).map { it.game.title }.sorted() } }
        library.save(SmartList(name = "short", longest = 10))
        assertEquals("Two lists of one name are one", mapOf("Cozy" to listOf("Hades"), "short" to listOf("Celeste", "Hades")), lists())
        library.save(SmartList(name = "Later"))
        assertEquals("A list can wait for its first game", emptyList<String>(), lists()["Later"])
        library.save(SmartList(name = "Rainy days", longest = 20), "Cozy")
        assertEquals("Its games go along under a new name", mapOf("Later" to emptyList(), "Rainy days" to listOf("Celeste", "Hades", "Tunic"), "short" to listOf("Celeste", "Hades")), lists())
        val back = library.deleteList("Short")
        assertEquals(setOf("Later", "Rainy days"), lists().keys)
        assertEquals(listOf("Rainy days"), library.all().single { it.game.id == hades }.game.listNames)
        back()
        assertEquals(listOf("Celeste", "Hades"), lists()["Short"] ?: lists()["short"])
    }

    @Test fun `one tap offers what a session usually takes`() = runBlocking<Unit> {
        val id = add("Hades", Shelf.PLAYING)
        assertEquals(listOf(30, 60, 120), the(id).quickMinutes())
        listOf(40, 50, 300).forEachIndexed { i, m -> library.logSession(id, 20_900L + i, m, "") }
        assertEquals("One long evening does not change what is usual", listOf(30, 45, 90), the(id).quickMinutes())
        repeat(5) { library.logSession(id, 20_950L + it, 5, "") }
        assertEquals(listOf(15, 30), the(id).quickMinutes())
    }

    // Links

    @Test fun `an address is completed, and what is none is refused`() {
        assertEquals("https://eldenring.wiki.fextralife.com/Maps", addressOf("eldenring.wiki.fextralife.com/Maps"))
        assertEquals("http://a.com/x?y=1", addressOf("http://a.com/x?y=1"))
        listOf("", "map", "two words.com", "javascript:alert(1)", "file:///etc", "https://", "intent://x.com#Intent;end").forEach { assertNull(it, addressOf(it)) }
        assertEquals("a.com", siteOf("https://www.a.com/b"))
        assertEquals(listOf(Link("https://a.com", "My map"), Link("https://www.b.com/x", "b.com")), Game(title = "", links = "https://a.com My map\nhttps://www.b.com/x").linkList)
    }

    // Scores side by side

    @Test fun `a score stands between the nearest two`() = runBlocking<Unit> {
        val ids = listOf("A" to 95, "B" to 87, "C" to 80, "D" to 60).associate { (t, s) -> t to add(t) { it.copy(tenths = s) } }
        val all = library.all()
        fun near(id: Long, s: Int) = neighboursOf(all, id, s).let { Triple(it.above?.game?.title, it.same.map { e -> e.game.title }, it.below?.game?.title) }
        assertEquals(Triple("A", listOf("B"), "C"), near(0, 87))
        assertEquals("A game is not its own neighbour", Triple("A", emptyList<String>(), "C"), near(ids.getValue("B"), 87))
        assertEquals(Triple(null, emptyList<String>(), "A"), near(0, 100))
        assertEquals(Triple("D", emptyList<String>(), null), near(0, 10))
    }

    // What was written

    @Test fun `words are found in reviews, notes and checklists, and automatic notes are not`() = runBlocking<Unit> {
        val id = add("Outer Wilds", Shelf.PLAYING) { it.copy(review = "The anglerfish still scare me", ratedOn = 20_500) }
        library.update(the(id).game.copy(ratedOn = 20_500))
        library.logSession(id, 20_990, 60, "Past the ANGLERFISH")
        library.logSession(id, 20_991, 60, "", source = AUTOMATIC.first())
        library.addStep(Step(gameId = id, kind = StepKind.BOSS, text = "The anglerfish", note = "Drift past"))
        val found = search(library.all(), " anglerfish ")
        assertEquals(listOf(Written.Kind.NOTE to 20_990L, Written.Kind.REVIEW to 20_500L, Written.Kind.STEP to null), found.map { it.kind to it.day })
        found.forEach { hit -> hit.excerpt().let { (text, at) -> assertEquals("anglerfish", text.substring(at).lowercase()) } }
        assertTrue(search(library.all(), "a").isEmpty())
        assertTrue(search(library.all(), AUTOMATIC.first()).isEmpty())
        val long = "word ".repeat(80) + "needle" + " word".repeat(80)
        val (text, at) = search(listOf(GameEntry(Game(title = "x", review = long), emptyList())), "needle").single().excerpt()
        assertEquals("needle", text.substring(at)); assertTrue(text.length < 220 && text.startsWith("\u2026word") && text.endsWith("word\u2026"))
    }

    // Kept

    @Test fun `a backup holds lists, links and matches`() = runBlocking<Unit> {
        app.library.deleteAll()
        app.library.add(Game(title = "Prey", matched = true, steamOff = true, links = "https://a.com Map", apart = "9"), "PC")
        app.library.save(SmartList(name = "Short", longest = 10))
        val text = app.backup.write()
        app.library.deleteAll()
        assertTrue(app.library.allSmartLists().isEmpty())
        assertEquals("A file from before 4.6 also says what subscriptions cost", 1, app.backup.read(text.replaceFirst("{", "{\"subscriptions\":[{\"service\":\"GAME_PASS\",\"price\":999,\"since\":20000}],")))
        with(app.library.all().single().game) { assertTrue(matched && steamOff); assertEquals("Map", linkList.single().name) }
        assertEquals("Short" to 10, app.library.allSmartLists().single().let { it.name to it.longest })
        app.library.deleteAll()
    }
}
