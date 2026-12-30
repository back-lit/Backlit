package app.backlit

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** What other apps share, and which game that turns out to be. */
@RunWith(AndroidJUnit4::class)
class SharedTest {
    private val app = ApplicationProvider.getApplicationContext<TestApp>()
    private val stores = FakeRawg()
    private val rawg = FakeRawg()

    @Before fun start() = runBlocking { app.storesUrl = stores.url; app.rawgUrl = rawg.url; app.settings.setRawgKey("") }
    @After fun stop() { stores.stop(); rawg.stop() }

    @Test fun `titles are read from what shops and browsers send`() {
        listOf(
            Triple("Save 75% on Hades on Steam", "https://store.steampowered.com/app/1145360/Hades/", "Hades"),
            Triple("Hades II on Steam", "https://store.steampowered.com/app/1145350/Hades_II/?snr=1", "Hades II"),
            Triple(null, "https://store.steampowered.com/app/1145350/Hades_II/", "Hades II"),
            Triple(null, "Check out \"Balatro\"\nhttps://play.google.com/store/apps/details?id=com.playstack.balatro.android", "Balatro"),
            Triple("Balatro - Apps on Google Play", "https://play.google.com/store/apps/details?hl=en&id=com.playstack.balatro.android", "Balatro"),
            Triple("\u200EThrees! on the App\u00A0Store", "https://apps.apple.com/us/app/threes/id779157948", "Threes!"),
            Triple(null, "https://apps.apple.com/us/app/monument-valley/id728293409", "Monument Valley"),
            Triple("The Legend of Zelda\u2122: Tears of the Kingdom for Nintendo Switch - Nintendo Official Site", "https://www.nintendo.com/x", "The Legend of Zelda: Tears of the Kingdom"),
            Triple("Celeste (video game) - Wikipedia", "https://en.wikipedia.org/wiki/Celeste_(video_game)", "Celeste"),
            Triple("Spider-Man 2 | PS5", "https://x.com", "Spider-Man 2"),
            Triple(null, "https://www.igdb.com/games/outer-wilds", "Outer Wilds"),
            Triple(null, "Tunic", "Tunic"),
            Triple(null, "Steam World Dig 2", "Steam World Dig 2"),
            Triple(null, "https://www.igdb.com", ""),
            Triple(null, "x".repeat(200), ""),
            Triple(null, null, ""),
        ).forEach { (subject, text, title) -> assertEquals("$subject $text", title, readShared(subject, text).title.trim('\u200E')) }
        assertEquals(1145360L, readShared(null, "https://store.steampowered.com/app/1145360/Hades/").steam)
        assertEquals(620L, readShared(null, "Look https://s.team/a/620").steam)
        assertEquals("com.playstack.balatro.android", readShared(null, "https://play.google.com/store/apps/details?hl=en&id=com.playstack.balatro.android").android)
        assertNull(readShared("Hades", "https://example.com/app/12").steam)
    }

    @Test fun `a Steam link is named by Steam, or by its address when Steam is away`() = runBlocking {
        stores.body = """{"1145360":{"success":true,"data":{"name":"Hades","release_date":{"date":"17 Sep, 2020"},"genres":[{"description":"Action"}]}}}"""
        val shared = readShared(null, "https://store.steampowered.com/app/1145360/hades/")
        with(app.finder.find(shared)) {
            assertTrue(sure); assertEquals("Hades", game.title); assertEquals(2020, game.year); assertEquals("Action", game.genres)
            assertEquals(1145360L, game.priceId); assertTrue(game.coverUrl!!.contains("/1145360/"))
            // It is a wish, not a game on the user's account.
            assertNull(game.steamAppId)
        }
        stores.status = 500
        with(app.finder.find(shared)) { assertFalse(sure); assertEquals("Hades", game.title); assertEquals(1145360L, game.priceId) }
    }

    @Test fun `a page is looked up by its exact title and no other`() = runBlocking {
        stores.routes["storesearch"] = """{"items":[{"type":"app","id":1,"name":"Tunic Soundtrack"},{"type":"app","id":553420,"name":"TUNIC"}]}"""
        stores.routes["appdetails"] = """{"553420":{"success":true,"data":{"name":"TUNIC"}}}"""
        with(app.finder.find(readShared("Tunic - Metacritic", "https://www.metacritic.com/game/tunic/"))) { assertTrue(sure); assertEquals("TUNIC", game.title); assertEquals(553420L, game.priceId) }
        assertFalse(app.finder.find(readShared("Tunics", null)).sure)
        app.settings.setRawgKey("k")
        rawg.body = """{"results":[{"id":7,"name":"Tunic","released":"2022-03-16"}]}"""
        with(app.finder.find(readShared("Tunic", null))) { assertEquals(7L, game.rawgId); assertEquals(2022, game.year) }
        assertFalse(app.finder.find(readShared(null, null)).sure)
    }

    @Test fun `a game already here is recognised`() = runBlocking {
        val library = app.library
        library.addFromSteam(listOf(SteamGame(1145360, "Hades")))
        library.add(Game(title = "Balatro+", phonePackage = "com.playstack.balatro.android"))
        library.add(Game(title = "Outer Wilds"))
        val all = library.all()
        assertEquals("Hades", readShared(null, "https://s.team/a/1145360").among(all)?.game?.title)
        assertEquals("Balatro+", readShared("Balatro", "https://play.google.com/store/apps/details?id=com.playstack.balatro.android").among(all)?.game?.title)
        assertEquals("Outer Wilds", readShared("OUTER WILDS\u2122", null).among(all)?.game?.title)
        assertNull(readShared("Outer Worlds", null).among(all)); assertNull(readShared(null, null).among(all))
    }

    @Test fun `several games move, change lists and go, and one undo brings each back`() = runBlocking {
        val library = app.library
        val playing = library.add(Game(title = "Hades", shelf = Shelf.PLAYING, lists = "Short|Deck"), "PC")
        library.logSession(playing, 20_000, 90, "Elysium")
        library.addStep(Step(gameId = playing, kind = StepKind.QUEST, text = "Escape"))
        val waiting = library.add(Game(title = "Tunic", shelf = Shelf.BACKLOG, ownedOn = "Nintendo Switch"))
        val done = library.add(Game(title = "Celeste", shelf = Shelf.FINISHED, tenths = 90))
        fun all() = runBlocking { library.all().associateBy { it.game.id } }
        val before = all()
        val ids = setOf(playing, waiting, done)
        library.moveAll(ids, Shelf.FINISHED).let { undo ->
            assertTrue(all().values.all { it.game.shelf == Shelf.FINISHED && it.playthroughs.size == 1 && it.playthroughs.single().playthrough.endedOn == null })
            assertEquals(before[done], all()[done])
            undo(); assertEquals(before, all())
        }
        library.moveAll(ids, Shelf.PLAYING).let { undo ->
            assertEquals("Nintendo Switch", all()[waiting]!!.current!!.playthrough.platform)
            undo(); assertEquals(before, all())
        }
        library.moveAll(ids, Shelf.WISHLIST).let { undo -> assertEquals(90, all()[playing]!!.minutes); undo(); assertEquals(before, all()) }
        library.setListsAll(ids, setOf("Couch"), setOf("Deck")).let { undo ->
            assertEquals(listOf("Couch", "Short"), all()[playing]!!.game.listNames); assertEquals(listOf("Couch"), all()[done]!!.game.listNames)
            undo(); assertEquals(before, all())
        }
        library.deleteAll(setOf(playing, done)).let { undo -> assertEquals(setOf(waiting), all().keys); undo(); assertEquals(before, all()) }
    }

    @Test fun `what is hidden is only out of sight`() = runBlocking {
        val id = app.library.add(Game(title = "Hades", storyTenths = 80, moods = "Tense", pace = Pace.FAST))
        app.library.addStep(Step(gameId = id, kind = StepKind.QUEST, text = "Escape")); app.library.award(2024, AwardKind.GAME, id)
        val whole = app.library.entry(id)!!
        assertEquals(whole, whole.without(emptySet()))
        with(whole.without(Extra.entries.toSet())) { assertTrue(steps.isEmpty() && awards.isEmpty() && game.moodNames.isEmpty() && game.pace == null && game.parts.all { it.second == null }) }
        app.settings.setShown(Extra.AWARDS, false); app.settings.setShown(Extra.PARTS, false); app.settings.setShown(Extra.AWARDS, true)
        app.settings.values.first().let { assertEquals(setOf(Extra.PARTS), it.hidden) }
        app.settings.setShown(Extra.PARTS, true)
        assertEquals(whole, app.library.entry(id))
    }
}
