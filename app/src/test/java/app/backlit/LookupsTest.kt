package app.backlit

import app.backlit.data.Igdb
import app.backlit.data.LookupException
import app.backlit.data.RawgGame
import app.backlit.data.SteamStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.Game
import app.backlit.data.NEVER_AGAIN
import app.backlit.data.Rawg
import app.backlit.data.Shelf
import app.backlit.data.Source
import app.backlit.data.SteamGame
import app.backlit.data.carriesTitle
import app.backlit.data.fullSize
import app.backlit.data.GameEntry
import app.backlit.data.genre
import app.backlit.data.thumbnail
import app.backlit.data.tidy
import app.backlit.ui.automaticCounts
import app.backlit.ui.automaticLists
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Descriptions, screenshots and covers: which source answers, and what is never overwritten. */
@RunWith(AndroidJUnit4::class)
class LookupsTest {
    private val app = ApplicationProvider.getApplicationContext<TestApp>()
    private val stores = FakeRawg()
    private val rawg = FakeRawg()
    /** Wikipedia has no article about any of them. */
    private val wiki = FakeRawg(body = """{"query":{"pages":[]}}""")
    private val library get() = app.library

    private val portal = """{"400":{"success":true,"data":{"name":"Portal","short_description":"A test &amp; a lie.","screenshots":[
        {"id":0,"path_thumbnail":"https://x/t.jpg","path_full":"https://shared.akamai.steamstatic.com/a/ss_1.1920x1080.jpg?t=1"}],
        "release_date":{"coming_soon":false,"date":"10 Oct, 2007"},"genres":[{"id":"1","description":"Action"}],"categories":[{"id":2,"description":"Single-player"},{"id":9,"description":"Co-op"},{"id":28,"description":"Full controller support"}]}}}"""
    private val gone = """{"400":{"success":false}}"""
    private val threes = """{"resultCount":2,"results":[
        {"trackName":"Threes Helper","genres":["Utilities"],"description":"no"},
        {"trackName":"Threes: The number game","genres":["Games","Puzzle","Card"],"description":"Slide\nnumbers","trackViewUrl":"https://apps.apple.com/app/id1",
         "artworkUrl512":"https://is1-ssl.mzstatic.com/i/512x512bb.jpg","releaseDate":"2014-02-06T08:00:00Z","screenshotUrls":["https://is1-ssl.mzstatic.com/s/392x696bb.png"]}]}"""

    @Before fun start() = runBlocking {
        app.storesUrl = stores.url
        app.rawgUrl = rawg.url
        app.wikiUrl = wiki.url
        app.settings.setRawgKey("")
        app.settings.setGridKey("")
    }

    @After fun stop() { stores.stop(); rawg.stop(); wiki.stop() }

    private suspend fun ask(id: Long) = library.entry(id)!!.let { app.lookups.about(it) }.let { library.entry(id)!!.game }
    private suspend fun steamGame() = library.addFromSteam(listOf(SteamGame(400, "Portal"))).let { library.all().single().game.id }

    @Test fun `a Steam game is described by Steam, and gaps are filled`() = runBlocking {
        stores.body = portal
        val game = ask(steamGame())
        assertEquals("A test & a lie.", game.about)
        assertEquals(Source.STEAM, game.aboutSource)
        assertEquals("https://store.steampowered.com/app/400", game.aboutLink)
        assertEquals(1, game.screenshotUrls.size)
        assertEquals(2007, game.year)
        assertEquals("Action", game.genres)
        assertEquals(listOf("Co-op"), game.traitNames)
    }

    @Test fun `RAWG answers when Steam has nothing or is refusing`() = runBlocking {
        app.settings.setRawgKey("k")
        rawg.routes["/screenshots"] = """{"results":[{"image":"https://media.rawg.io/media/screenshots/a.jpg"}]}"""
        rawg.routes["search="] = """{"results":[{"id":1,"name":"Portal Stories"},{"id":4200,"name":"PORTAL"}]}"""
        rawg.routes["/games/4200?"] = """{"slug":"portal","description_raw":"About\n###Plot\nCake","released":"2007-10-09","genres":[{"name":"Puzzle"}]}"""
        stores.status = 429
        val id = steamGame()
        val game = ask(id)
        assertEquals(Source.RAWG, game.aboutSource)
        assertEquals("About\nPlot\nCake", game.about)
        assertEquals("https://rawg.io/games/portal", game.aboutLink)
        assertEquals(listOf("https://media.rawg.io/media/screenshots/a.jpg"), game.screenshotUrls)
    }

    @Test fun `a mobile game asks the App Store and skips apps that are not games`() = runBlocking {
        stores.body = threes
        val id = library.add(Game(title = "Threes"), "Android")
        library.startPlaythrough(id, "Android")
        val game = ask(id)
        assertEquals(Source.APPLE, game.aboutSource)
        assertEquals("Slide\nnumbers", game.about)
        assertEquals("https://apps.apple.com/app/id1", game.aboutLink)
        assertEquals("Puzzle, Card", game.genres)
        assertTrue(stores.asked, "term=Threes&media=software" in stores.asked)
    }

    @Test fun `a console game never asks the App Store`() = runBlocking {
        ask(library.add(Game(title = "Threes", platforms = "PlayStation 5"), ""))
        assertTrue(stores.asked, stores.all.none { "media=software" in it })
    }


    @Test fun `not found is remembered, and being offline or keyless is not`() = runBlocking {
        app.settings.setRawgKey("k")
        stores.body = gone
        rawg.body = """{"results":[]}"""
        val id = steamGame()
        assertTrue(ask(id).aboutAskedAt > 0)
        app.lookups.forget()
        ask(id)
        assertEquals(1, stores.all.size)

        library.update(library.entry(id)!!.game.copy(aboutAskedAt = 0))
        stores.status = 500
        app.lookups.forget()
        assertEquals(0L, ask(id).aboutAskedAt)
        ask(id)
        assertEquals("A failure is not repeated on every visit", 2, stores.all.size)
        assertEquals(emptySet<Long>(), app.lookups.busy.value)
    }

    @Test fun `what the user set stays, and a removed description stays away until undone`() = runBlocking {
        stores.body = portal
        val id = steamGame()
        library.update(library.entry(id)!!.game.copy(year = 1999, genres = "Mine"))
        val game = ask(id)
        assertEquals(1999, game.year)
        assertEquals("Mine", game.genres)
        val undo = library.removeAbout(id)
        app.lookups.forget()
        assertEquals("", ask(id).about)
        assertEquals(NEVER_AGAIN, library.entry(id)!!.game.aboutAskedAt)
        undo()
        assertEquals(game, library.entry(id)!!.game)
    }

    @Test fun `box art replaces wide and missing covers but never a chosen one`() = runBlocking {
        app.settings.setGridKey("secret")
        stores.routes["/autocomplete/"] = """{"success":true,"data":[{"id":7,"name":"Tunic HD"},{"id":8,"name":"Tunic","release_date":1647388800},{"id":9,"name":"TUNIC","release_date":946684800}]}"""
        stores.routes["/grids/"] = """{"success":true,"data":[{"id":1,"url":"https://cdn2.steamgriddb.com/grid/a.png","thumb":"https://cdn2.steamgriddb.com/thumb/a.jpg","score":3}]}"""
        val wide = library.add(Game(title = "Tunic", year = 2022, coverUrl = "https://media.rawg.io/media/a.jpg"))
        val chosen = library.add(Game(title = "Tunic", year = 2022))
        library.setCover(chosen, null, "mine.jpg")
        val removed = library.add(Game(title = "Tunic", coverUrl = "https://media.rawg.io/media/a.jpg"))
        library.setCover(removed, null, null)
        app.lookups.covers()
        assertEquals("https://cdn2.steamgriddb.com/grid/a.png", library.entry(wide)!!.game.coverUrl)
        assertEquals("mine.jpg", library.entry(chosen)!!.game.coverFile)
        assertEquals("It was taken off on purpose", "", library.entry(removed)!!.game.coverUrl)
        assertTrue(stores.asked, stores.asked.contains("/grids/game/8?"))
        assertTrue(stores.headers.contains("Authorization: Bearer secret"))
        val asked = stores.all.size
        app.lookups.covers()
        assertEquals("Each game is looked up once", asked, stores.all.size)

        val choices = app.lookups.coverChoices(library.entry(wide)!!)
        assertNull(choices.problem)
        assertEquals(1, choices.choices.size)
        stores.status = 401
        assertNotNull(app.lookups.coverChoices(library.entry(wide)!!).problem)
    }

    private val silk = """{"9":{"success":true,"data":{"name":"Silk","short_description":"Sew and leap.","about_the_game":"Sew and leap.<br><br><h2>News</h2><img src=\"a\"><p>Longer.</p>","release_date":{"date":"4 Sep, 2025"}}}}"""

    /** Steam's own answer for a new game, whose pictures no address can be guessed for, and for an older one. */
    private val art = """{"response":{"store_items":[
        {"id":4225980,"appid":4225980,"assets":{"asset_url_format":"steam/apps/4225980/${'$'}{FILENAME}?t=1790979567","library_capsule":"a9d6db3134feed4bb6a2495bcd6b7ecf88d395ed/library_capsule.jpg","library_hero":"94cc95ccd73914a3889c8e9306785e728e8cc3a0/library_hero.jpg"}},
        {"id":2379780,"appid":2379780,"assets":{"asset_url_format":"steam/apps/2379780/${'$'}{FILENAME}?t=1790693638","library_capsule":"library_600x900.jpg","library_hero":"library_hero.jpg"}},
        {"id":9,"appid":9}]}}"""

    @Test fun `Steam says where its box art is, once, and a chosen cover stays`() = runBlocking {
        val web = FakeRawg(body = art); app.steamUrl = web.url
        library.addFromSteam(listOf(SteamGame(4225980, "Trails in the Sky 2nd Chapter"), SteamGame(9, "Gone")))
        // Known to Steam by its description only, as a game played on a Switch is.
        val balatro = library.add(Game(title = "Balatro", coverUrl = "https://media.rawg.io/media/b.jpg", aboutSource = Source.STEAM, aboutLink = "https://store.steampowered.com/app/2379780", aboutAskedAt = NEVER_AGAIN))
        val mine = library.add(Game(title = "Mine", coverUrl = "https://cdn2.steamgriddb.com/x.png", coverSettled = true, priceId = 2379780))
        val photo = library.add(Game(title = "Photo", coverFile = "me.jpg", priceId = 2379780))
        app.lookups.boxes()
        assertEquals(1, web.all.size)
        val base = "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps"
        val trails = library.all().single { it.game.steamAppId == 4225980L }.game
        assertEquals("$base/4225980/a9d6db3134feed4bb6a2495bcd6b7ecf88d395ed/library_capsule.jpg?t=1790979567", trails.coverUrl)
        assertEquals("$base/4225980/94cc95ccd73914a3889c8e9306785e728e8cc3a0/library_hero.jpg?t=1790979567", trails.wideUrl)
        with(app.covers.art(trails)) {
            assertEquals("$base/4225980/a9d6db3134feed4bb6a2495bcd6b7ecf88d395ed/library_capsule_2x.jpg?t=1790979567", boxes.first())
            assertEquals(trails.coverUrl, boxes[1]); assertEquals(trails.wideUrl, scenes.first()); assertTrue(carriesTitle(covers.first()))
        }
        assertEquals("$base/2379780/library_600x900.jpg?t=1790693638", library.entry(balatro)!!.game.coverUrl)
        with(library.entry(mine)!!.game) { assertEquals("https://cdn2.steamgriddb.com/x.png", coverUrl); assertTrue(wideUrl!!.endsWith("library_hero.jpg?t=1790693638")) }
        with(library.entry(photo)!!.game) { assertNull(coverUrl); assertEquals("me.jpg", coverFile) }
        app.lookups.boxes(); assertEquals(1, web.all.size)
        web.stop()
    }

    @Test fun `without an answer the pictures stay, and Steam is asked again`() = runBlocking {
        val web = FakeRawg(status = 500, body = art); app.steamUrl = web.url
        library.addFromSteam(listOf(SteamGame(4225980, "Trails")))
        val before = library.all().single()
        app.lookups.boxes(); assertEquals(before, library.all().single())
        web.status = 200; app.lookups.boxes()
        assertTrue(library.all().single().game.coverUrl!!.contains("library_capsule"))
        web.stop()
    }

    @Test fun `any game Steam sells is described by Steam, whatever it was played on`() = runBlocking {
        app.settings.setRawgKey("k")
        stores.routes["storesearch"] = """{"total":3,"items":[{"type":"app","name":"Silk Soundtrack","id":7},{"type":"sub","name":"Silk","id":8},{"type":"app","name":"SILK","id":9}]}"""
        stores.routes["appids=9"] = silk
        rawg.routes["/screenshots"] = """{"results":[]}"""
        rawg.body = """{"slug":"silk","description_raw":"Old words","released":"2025-09-04"}"""
        val id = library.add(Game(title = "Silk (2025)", year = 2025, platforms = "Nintendo Switch", rawgId = 3), "")
        val game = ask(id)
        assertEquals(Source.STEAM, game.aboutSource)
        assertEquals("Sew and leap.\n\nNews\nLonger.", game.about.replace(Regex("\n\n(?=Longer)"), "\n"))
        assertNull("Only a synced game is linked to Steam", game.steamAppId)

        // The same title from another time is a different game until nobody else knows better.
        val old = library.add(Game(title = "Silk", year = 1994, rawgId = 3), "")
        assertEquals(Source.RAWG, ask(old).aboutSource)
        val alone = library.add(Game(title = "Silk", year = 1994), "")
        app.settings.setRawgKey("")
        assertEquals(Source.STEAM, ask(alone).aboutSource)
    }

    @Test fun `asking again replaces the text, and keeps it when nobody answers`() = runBlocking {
        stores.body = portal
        val id = steamGame()
        ask(id)
        library.removeAbout(id)
        assertTrue(app.lookups.refresh(library.entry(id)!!))
        assertEquals("A test & a lie.", library.entry(id)!!.game.about)
        stores.body = portal.replace("A test", "New words")
        app.lookups.refresh(library.entry(id)!!)
        assertTrue(library.entry(id)!!.game.about.startsWith("New words"))
        stores.status = 500
        app.lookups.refresh(library.entry(id)!!)
        assertTrue(library.entry(id)!!.game.about.startsWith("New words"))
    }

    @Test fun `changing a cover can be undone`() = runBlocking {
        val id = library.add(Game(title = "Tunic", coverUrl = "https://a", shelf = Shelf.BACKLOG))
        val before = library.entry(id)!!.game
        library.setCover(id, "https://b", null)()
        assertEquals(before, library.entry(id)!!.game)
    }

    @Test fun `unopened games fill in by themselves, and stop at the first failure`() = runBlocking {
        stores.body = portal
        steamGame()
        val hand = library.add(Game(title = "Typed by hand", platforms = "PlayStation 5"))
        app.lookups.fillAll(0)
        val game = library.all().first { it.game.title == "Portal" }.game
        assertEquals(listOf("Action", "Co-op"), automaticLists(game))
        assertEquals("Steam is asked for the title of any game", 2, stores.all.size)
        assertTrue("Nobody knew it", library.entry(hand)!!.game.aboutAskedAt > 0)

        stores.status = 429
        library.addFromSteam(listOf(SteamGame(1, "A"), SteamGame(2, "B"), SteamGame(3, "C")))
        app.lookups.fillAll(0)
        assertEquals(3, stores.all.size)
    }

    @Test fun `players' tags from RAWG join what Steam says`() = runBlocking {
        app.settings.setRawgKey("k")
        stores.body = portal
        rawg.body = """{"results":[{"id":4200,"name":"Portal","tags":[{"name":"Atmospheric"},{"name":"Cozy"},{"name":"Online Co-Op"}]}]}"""
        assertEquals(listOf("Co-op", "Cozy"), ask(steamGame()).traitNames)
    }

    @Test fun `automatic lists count games, merge spellings and keep the user's lists apart`() {
        fun entry(genres: String, traits: String = "", hours: Int? = null) = GameEntry(Game(title = "x", genres = genres, traits = traits, typicalHours = hours, lists = "Mine"), emptyList())
        val kinds = automaticCounts(listOf(entry("Action, RPG", "Co-op", 9), entry("RPG", "Co-op|Cozy", 41), entry("RPG", hours = 10))).toMap()
        assertEquals(listOf("RPG" to 3, "Action" to 1), kinds["Genre"])
        assertEquals(listOf("Co-op" to 2, "Cozy" to 1), kinds["Kind of game"])
        assertEquals(listOf("Under 10 hours", "10 to 40 hours", "Over 40 hours"), kinds["Usual length"]!!.map { it.first })
        assertEquals("RPG", genre("Role Playing"))
        assertEquals(emptyList<Any>(), automaticCounts(listOf(entry(""))))
    }

    @Test fun `picture addresses and store text`() {
        assertEquals("https://shared.akamai.steamstatic.com/ss_1.600x338.jpg?t=1", thumbnail("https://shared.akamai.steamstatic.com/ss_1.1920x1080.jpg?t=1"))
        assertEquals("https://media.rawg.io/media/resize/640/-/screenshots/a.jpg", thumbnail("https://media.rawg.io/media/screenshots/a.jpg"))
        assertEquals("https://is1-ssl.mzstatic.com/s/2400x2400bb.png", fullSize("https://is1-ssl.mzstatic.com/s/392x696bb.png"))
        assertEquals("https://is1-ssl.mzstatic.com/s/900x900bb.png", thumbnail("https://is1-ssl.mzstatic.com/s/320x480bb.png"))
        assertEquals("One\n\nTwo & three", tidy("One<br><br><br><br>Two &amp; <b>three</b>"))
        assertEquals("One\n\nTwo", tidy("One\n\n====\n\nTwo"))
        assertTrue(tidy("word ".repeat(2_000)).length <= 4_001)
    }

    @Test fun `RAWG keeps only the English text`() = runBlocking {
        rawg.routes["/screenshots"] = """{"results":[]}"""
        rawg.body = """{"slug":"a","description_raw":"Hello\n\nEspa\u00f1ol\nHola"}"""
        assertEquals("Hello", Rawg(rawg.url).about(1, "k").text)
    }

    @Test fun `IGDB gives times by the Steam number, and keeps what is known`() = runBlocking {
        val igdb = FakeRawg()
        app.igdbUrl = igdb.url
        igdb.routes["/token"] = """{"access_token":"pass","expires_in":5000000,"token_type":"bearer"}"""
        igdb.routes["/games"] = """[{"id":71,"name":"Portal","first_release_date":1191888000,"total_rating":86.4,"total_rating_count":900,
            "involved_companies":[{"id":1,"company":{"id":2,"name":"Valve"},"developer":true,"publisher":false},{"id":2,"company":{"id":3,"name":"EA"},"developer":false,"publisher":true}],
            "game_modes":[{"id":1,"name":"Single player"}]}]"""
        igdb.routes["/game_time_to_beats"] = """[{"id":5,"hastily":10800,"normally":14400,"completely":36000}]"""
        val id = steamGame()
        library.fillDetails(id, listOf(RawgGame(id = 1, name = "Portal", playtime = 9)))
        // Without a key nobody is asked.
        ask(id)
        assertEquals(emptyList<String>(), igdb.all.toList())
        app.lookups.forget()
        app.settings.setIgdb("me", "secret&more")
        with(ask(id)) {
            assertEquals(listOf(180, 240, 600), listOf(toStory, toExtras, toAll))
            assertEquals(86, igdbScore)
            assertEquals(listOf("Valve", "EA", "Single player"), listOf(developer, publisher, players))
            assertEquals("IGDB's word before RAWG's", 4, lengthHours)
            assertEquals(2007, year)
        }
        // The secret goes to Twitch alone, and never in an address.
        assertEquals("client_id=me&client_secret=secret%26more&grant_type=client_credentials", igdb.bodies[0])
        assertEquals(1, igdb.bodies.count { "secret" in it } + igdb.all.count { "secret" in it })
        assertTrue(igdb.bodies[1].contains("external_games.uid = \"400\""))
        assertTrue(igdb.headers.any { it.equals("Authorization: Bearer pass", ignoreCase = true) })
        // Nor is it asked again on the next visit.
        val before = igdb.all.size
        ask(id)
        assertEquals(before, igdb.all.size)
        app.settings.setIgdb("", "")
        igdb.stop()
    }

    @Test fun `IGDB finds a game without Steam by its title and year, and a wrong key is said to be wrong`() = runBlocking {
        val igdb = FakeRawg()
        val client = Igdb(igdb.url, igdb.url + "/token")
        igdb.routes["/token"] = """{"access_token":"pass","expires_in":5000000}"""
        igdb.routes["/games"] = """[{"id":1,"name":"Resident Evil 4 Remake"},{"id":2,"name":"Resident Evil 4","first_release_date":1105401600},{"id":3,"name":"Resident Evil 4","first_release_date":1679616000}]"""
        igdb.routes["/game_time_to_beats"] = "[]"
        val found = client.find(Game(title = "Resident Evil 4", year = 2023), "a", "b")!!
        assertEquals(3L, found.id)
        assertNull(found.toStory)
        assertNull(client.find(Game(title = "Something else"), "a", "b"))
        igdb.status = 403
        val refused = runCatching { Igdb(igdb.url, igdb.url + "/token").check("a", "wrong") }.exceptionOrNull() as LookupException
        assertTrue(refused.refused)
        igdb.stop()
    }

    @Test fun `Steam names the studio, the critics and how it is played`() = runBlocking {
        stores.body = """{"400":{"success":true,"data":{"name":"Portal","short_description":"Cake.","developers":["Valve"],"publishers":["Valve"],"metacritic":{"score":90,"url":"x"},
            "release_date":{"coming_soon":false,"date":"Oct 10, 2007"},"categories":[{"id":2,"description":"Single-player"},{"id":9,"description":"Co-op"},{"id":1,"description":"Multi-player"}]}}}"""
        with(ask(steamGame())) {
            assertEquals(listOf("Valve", "Valve", "Single player, Co-op, Multiplayer"), listOf(developer, publisher, players))
            assertEquals(90, metacritic)
            assertEquals(java.time.LocalDate.of(2007, 10, 10).toEpochDay(), releasedOn)
        }
    }

    @Test fun `the share of Steam reviews that recommend a game is only given when Steam gives it`() = runBlocking {
        val steam = SteamStore(stores.url)
        stores.body = """{"success":1,"query_summary":{"num_reviews":0,"total_positive":950,"total_negative":50,"total_reviews":1000}}"""
        assertEquals(95, steam.liked(400))
        stores.body = """{"success":1,"query_summary":{"total_positive":3,"total_reviews":3}}"""
        assertNull(steam.liked(400))
        // Some networks are sent to the front page instead.
        stores.status = 302
        assertTrue(runCatching { steam.liked(400) }.exceptionOrNull() is LookupException)
    }

    /** Posts of others show the box art of the game. Those in view together are one question. */
    @Test fun `box art is asked for together, and only once`() = runBlocking {
        val server = FakeRawg(); app.steamUrl = server.url
        server.routes["GetItems"] = """{"response":{"store_items":[{"appid":10,"assets":{"asset_url_format":"steam/apps/10/${'$'}{FILENAME}?t=1","library_capsule":"a.jpg","library_hero":"hero.jpg"}},{"appid":20}]}}"""
        assertNull(app.lookups.boxKnown(10)); val before = server.all.size
        val all = coroutineScope { listOf(10L, 20L, 10L).map { async { app.lookups.box(it) } }.awaitAll() }
        assertTrue(all[0], all[0].endsWith("steam/apps/10/a.jpg?t=1")); assertEquals("Steam has none", "", all[1]); assertEquals(all[0], all[2])
        app.lookups.box(20); assertEquals(1, server.all.size - before); assertEquals(all[0], app.lookups.boxKnown(10))
        // What could not be asked is asked again later.
        server.status = 500; server.routes.clear(); assertEquals("", app.lookups.box(30)); assertNull(app.lookups.boxKnown(30))
    }
}
