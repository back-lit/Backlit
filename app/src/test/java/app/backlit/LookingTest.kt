package app.backlit

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.FoundSeries
import app.backlit.data.Game
import app.backlit.data.GameEntry
import app.backlit.data.Igdb
import app.backlit.data.Library
import app.backlit.data.Mode
import app.backlit.data.Opinion
import app.backlit.data.PlayState
import app.backlit.data.Playthrough
import app.backlit.data.PlaythroughWithSessions
import app.backlit.data.Rawg
import app.backlit.data.Releases
import app.backlit.data.Series
import app.backlit.data.Session
import app.backlit.data.Shelf
import app.backlit.data.Volume
import app.backlit.data.allSeries
import app.backlit.data.memories
import app.backlit.data.quiet
import app.backlit.data.secondThoughts
import app.backlit.data.seriesName
import app.backlit.data.turns
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** Scores over time, series, quiet games, the release calendar, and what happened on this day. */
@RunWith(AndroidJUnit4::class)
class LookingTest {
    private val app = ApplicationProvider.getApplicationContext<TestApp>()
    private var day = LocalDate.of(2027, 3, 10).toEpochDay()
    private val library = Library(app.database, { day })
    private val now = System.currentTimeMillis()

    private suspend fun the(id: Long) = library.entry(id)!!
    private fun entry(id: Long, shelf: Shelf, vararg played: Pair<Long, Int>, change: (Game) -> Game = { it }) = GameEntry(
        change(Game(id = id, title = "Game $id", shelf = shelf)),
        listOf(PlaythroughWithSessions(Playthrough(id = id, gameId = id, state = if (shelf == Shelf.PLAYING) PlayState.IN_PROGRESS else PlayState.FINISHED), played.mapIndexed { i, (on, minutes) -> Session(id * 100 + i, id, on, minutes) })),
    )

    // Scores over time

    @Test fun `a score that stood for a month is kept, and one given lately is only corrected`() = runBlocking {
        val id = library.add(Game(title = "Celeste", shelf = Shelf.FINISHED))
        library.rate(id, 80)
        library.rate(id, 85)
        assertTrue("Settling on a score is no change of mind", the(id).opinions.isEmpty())
        val first = day
        day += 200
        library.rate(id, 92)
        library.rate(id, 90)
        with(the(id)) {
            assertEquals(listOf(Triple(85, first, day)), opinions.map { Triple(it.tenths, it.ratedOn, it.changedOn) })
            assertEquals(listOf<Any?>(90, day), listOf<Any?>(game.tenths, game.ratedOn))
        }
        library.rate(id, 85)
        with(the(id)) {
            assertTrue("Back to the old score on the same day leaves no trace", opinions.isEmpty())
            assertEquals(listOf<Any?>(85, first), listOf<Any?>(game.tenths, game.ratedOn))
        }
        library.rate(id, null)
        assertEquals("A cleared score is remembered too", listOf(85), the(id).opinions.map { it.tenths })
        assertNull(the(id).game.ratedOn)
    }

    @Test fun `agreeing with an old score is kept and can be undone`() = runBlocking {
        val id = library.add(Game(title = "Celeste", shelf = Shelf.FINISHED))
        library.update(the(id).game.copy(tenths = 85))
        val undo = library.stand(id)
        assertEquals(day, the(id).game.ratedOn)
        assertTrue("Not asked again for half a year", library.all().secondThoughts(day + 100).isEmpty())
        undo()
        assertNull(the(id).game.ratedOn)
        assertTrue(the(id).opinions.isEmpty())
    }

    @Test fun `old scores of games that are over come up, the oldest first`() {
        val today = 20_000L
        val all = listOf(
            entry(1, Shelf.FINISHED, 19_700L to 60) { it.copy(tenths = 80) }, entry(2, Shelf.FINISHED) { it.copy(tenths = 70, ratedOn = 19_000) },
            entry(3, Shelf.PLAYING, 19_000L to 60) { it.copy(tenths = 70) }, entry(4, Shelf.FINISHED, 19_950L to 60) { it.copy(tenths = 70) }, entry(5, Shelf.FINISHED, 19_000L to 60),
        )
        assertEquals(listOf(2L, 1L), all.secondThoughts(today).map { it.game.id })
        val changed = all.map { if (it.game.id == 1L) it.copy(opinions = listOf(Opinion(1, 1, 95, null, 19_800), Opinion(2, 1, 90, null, 19_900))) else it.copy(opinions = listOf(Opinion(3, it.game.id, it.game.tenths ?: 5, null, 1))) }
        assertEquals("Counted from the first score, and agreeing is no change", listOf(1L to -15), changed.turns().map { it.entry.game.id to it.by })
    }

    // Quiet games

    @Test fun `only a game meant to be played is quiet, and not again for a month`() = runBlocking {
        val today = 20_000L
        val all = listOf(
            entry(1, Shelf.PLAYING, 19_970L to 60), entry(2, Shelf.PLAYING, 19_971L to 60), entry(3, Shelf.PLAYING, 19_000L to 60) { it.copy(mode = Mode.PAUSED) },
            entry(4, Shelf.PLAYING, 19_000L to 60) { it.copy(mode = Mode.ENDLESS) }, entry(5, Shelf.PLAYING, 19_900L to 60), entry(6, Shelf.FINISHED, 19_000L to 60),
            entry(7, Shelf.PLAYING, 19_000L to 60) { it.copy(quietUntil = 20_001) },
        )
        assertEquals(listOf(5L to 100L, 1L to 30L), all.quiet(today).map { it.entry.game.id to it.days })
        val id = library.add(Game(title = "Hades", shelf = Shelf.PLAYING), "PC")
        val undo = library.stillPlaying(id)
        assertEquals(day + 30, the(id).game.quietUntil)
        undo()
        assertNull(the(id).game.quietUntil)
    }

    // On this day

    @Test fun `the same day in other years comes before the days around it`() {
        val today = LocalDate.of(2028, 2, 29)
        fun on(year: Int, d: Int) = LocalDate.of(year, 2, d).toEpochDay()
        val near = entry(1, Shelf.PLAYING, on(2027, 26) to 60)
        with(listOf(near).memories(today).single()) { assertEquals(listOf<Any>(1, false, on(2027, 26)), listOf<Any>(years, exact, on)) }
        val exact = entry(2, Shelf.PLAYING, on(2027, 28) to 60, on(2028, 29) to 30)
        assertEquals("28 February stands in for the 29th, and today is no memory", listOf(2L to true), listOf(near, exact).memories(today).map { it.entry.game.id to it.exact })
        assertTrue(listOf(entry(3, Shelf.PLAYING, on(2027, 20) to 60)).memories(today).isEmpty())
        assertTrue(emptyList<GameEntry>().memories(today).isEmpty())
        val said = exact.copy(playthroughs = exact.playthroughs.map { p -> p.copy(sessions = p.sessions.map { it.copy(note = "", source = "From Steam") }) })
        assertEquals("What a sync writes is no note", "", listOf(said).memories(today).single().note)
    }

    // The release calendar

    @Test fun `games line up by month, and what is out or undated has its own place`() {
        val today = LocalDate.of(2027, 3, 10).toEpochDay()
        fun wish(id: Long, on: Long?, year: Int? = null, shelf: Shelf = Shelf.WISHLIST) = GameEntry(Game(id = id, title = "Game $id", shelf = shelf, releasedOn = on, year = year), emptyList())
        val seen = Releases(listOf(wish(1, today + 40), wish(2, today), wish(3, today - 5), wish(4, today - 90), wish(5, null), wish(6, null, 2019), wish(7, today + 3, shelf = Shelf.BACKLOG), wish(8, today + 3, shelf = Shelf.FINISHED)), today)
        assertEquals(listOf("2027-03" to listOf(2L, 7L), "2027-04" to listOf(1L)), seen.months.map { (month, games) -> month.toString() to games.map { it.game.id } })
        assertEquals(listOf(listOf(3L), listOf(5L)), listOf(seen.out, seen.undated).map { all -> all.map { it.game.id } })
        assertEquals(2L, seen.next!!.game.id)
        assertEquals(3, seen.dated)
    }

    // Series

    @Test fun `a series gets its name from what the titles share`() {
        assertEquals("The Legend of Heroes: Trails in the Sky", seriesName("The Legend of Heroes: Trails in the Sky SC", listOf("The Legend of Heroes: Trails in the Sky", "The Legend of Heroes: Trails in the Sky the 3rd")))
        assertEquals("Dark Souls", seriesName("Dark Souls III", listOf("Dark Souls II", "Dark Souls: Remastered", "Demon's Souls")))
        assertEquals("Portal", seriesName("Portal 2", listOf("Portal", "Portal Stories: Mel")))
        assertEquals("A title that shares nothing stands for itself", "Bloodborne", seriesName("Bloodborne", listOf("Elden Ring")))
    }

    @Test fun `a series is in order of release, knows what is next, and shows what is missing`() {
        val volumes = listOf(Volume("Souls", "Dark Souls II", 16_140, 2014), Volume("Souls", "Dark Souls", 15_240, 2011), Volume("Souls", "Dark Souls III", 16_900, 2016), Volume("Souls", "Dark Souls Pinball", null, 2015, left = true), Volume("Souls", "Dark Souls IV", 30_000, 2052))
        fun own(id: Long, title: String, shelf: Shelf, year: Int, tenths: Int? = null) = GameEntry(Game(id = id, title = title, shelf = shelf, year = year, tenths = tenths, series = "Souls"), emptyList())
        val entries = listOf(own(1, "DARK SOULS\u2122", Shelf.FINISHED, 2011, 90), own(2, "Dark Souls III", Shelf.BACKLOG, 2016))
        val series = Series("Souls", entries, volumes, 20_000)
        assertEquals(listOf("DARK SOULS\u2122", "Dark Souls II", "Dark Souls III", "Dark Souls IV"), series.parts.map { it.title })
        assertEquals("Dark Souls II", series.next!!.title)
        assertNull(series.next!!.entry)
        assertEquals("Without a finished one there is no next", null, Series("Souls", entries.drop(1), volumes, 20_000).next)
        assertEquals(1, series.finished)
        assertEquals("One game alone is no series", emptyList<String>(), allSeries(listOf(own(3, "Dark Souls", Shelf.PLAYING, 2011)), emptyList(), 20_000).map { it.name })
        assertEquals(listOf("Souls"), allSeries(entries, volumes, 20_000).map { it.name })
    }

    @Test fun `one answer files every game of the series, and the user's own word wins`() = runBlocking {
        val ids = listOf("Dark Souls", "Dark Souls III", "Dark Souls II").map { library.add(Game(title = it, shelf = Shelf.BACKLOG)) }
        library.setSeries(ids[2], "")
        val found = FoundSeries("Dark Souls", listOf("Dark Souls", "Dark Souls II", "Dark Souls III").map { Volume("Dark Souls", it) })
        library.fillSeries(ids[0], found)
        assertEquals(listOf("Dark Souls", "Dark Souls", ""), ids.map { the(it).game.series })
        val undo = library.renameSeries("Dark Souls", "Souls")
        assertEquals("Souls", the(ids[1]).game.series)
        library.leave(library.allVolumes().first { it.title == "Dark Souls II" })
        library.fillSeries(ids[1], found)
        assertEquals("The chosen name and what was taken out stay", setOf("Souls") to listOf("Dark Souls II"), library.allVolumes().let { all -> all.map { it.series }.toSet() to all.filter { it.left }.map { it.title } })
        undo()
        assertEquals("Dark Souls", the(ids[1]).game.series)
        assertEquals(3, library.allVolumes().size)
        library.fillSeries(ids[0], null)
        assertEquals("Dark Souls", the(ids[0]).game.series)
    }

    // What the databases say

    @Test fun `IGDB names a series, and leaves out add-ons, editions and the larger family around it`() = runBlocking {
        val igdb = FakeRawg()
        igdb.routes["/token"] = """{"access_token":"pass","expires_in":5000000}"""
        igdb.routes["/games"] = """[{"id":2,"name":"Dark Souls III","collections":[
            {"id":9,"name":"Souls","games":[{"id":1,"name":"Dark Souls"},{"id":2,"name":"Dark Souls III"},{"id":5,"name":"Demon's Souls"}]},
            {"id":8,"name":"Dark Souls","games":[{"id":1,"name":"Dark Souls","first_release_date":1316649600,"cover":{"id":3,"image_id":"co1x78"}},{"id":2,"name":"Dark Souls III","game_type":0},
              {"id":3,"name":"Ashes of Ariandel","game_type":1},{"id":4,"name":"Dark Souls III: Deluxe","version_parent":2}]}]}]"""
        val found = Igdb(igdb.url, igdb.url + "/token").series(2, "a", "b")!!
        assertEquals("Dark Souls", found.name)
        assertEquals(listOf("Dark Souls", "Dark Souls III"), found.volumes.map { it.title })
        with(found.volumes[0]) { assertEquals(listOf<Any?>(2011, 1L), listOf<Any?>(year, igdbId)); assertTrue(picture!!.endsWith("/co1x78.jpg")) }
        igdb.stop()
    }

    @Test fun `scores are read again, the player's average is told from the critics', and few votes do not count`() = runBlocking {
        val rawg = FakeRawg()
        val igdb = FakeRawg()
        app.rawgUrl = rawg.url
        app.igdbUrl = igdb.url
        igdb.routes["/token"] = """{"access_token":"pass","expires_in":5000000}"""
        igdb.routes["/games"] = """[{"id":71,"name":"Portal","total_rating":86.4,"total_rating_count":900,"rating":84.6,"rating_count":850}]"""
        igdb.routes["/game_time_to_beats"] = "[]"
        rawg.routes["/games/7"] = """{"id":7,"slug":"portal","name":"Portal","rating":4.5,"ratings_count":19}"""
        app.settings.setRawgKey("k")
        val id = app.library.add(Game(title = "Portal", shelf = Shelf.FINISHED, rawgId = 7, tenths = 80, others = 70))
        app.library.add(Game(title = "Not rated", shelf = Shelf.FINISHED, rawgId = 8))
        assertNull("Without a number of votes there is no comparison", app.library.entry(id)!!.game.crowd)
        app.lookups.fillScores(0)
        with(app.library.entry(id)!!.game) { assertEquals(listOf<Any?>(90, 19), listOf<Any?>(others, othersVotes)); assertNull(crowd) }
        assertEquals("Only rated games are asked about", 1, rawg.all.size)
        app.settings.setIgdb("a", "b")
        app.lookups.fillScores(0)
        with(app.library.entry(id)!!.game) {
            assertEquals(listOf<Any?>(86, 85, 850), listOf<Any?>(igdbScore, igdbPlayers, igdbVotes))
            assertEquals(listOf<Any>(85, "IGDB"), listOf<Any>(crowd!!.tenths, crowd!!.from))
        }
        val asked = igdb.all.size to rawg.all.size
        app.lookups.forget()
        app.lookups.fillScores(0)
        assertEquals("Not again the same week", asked, igdb.all.size to rawg.all.size)
        // A new game is read again after a week, and an old one is not.
        app.library.update(app.library.entry(id)!!.game.copy(othersAskedAt = now - 8 * 86_400_000L, releasedOn = LocalDate.now().toEpochDay() - 30))
        app.lookups.fillScores(0)
        assertEquals(asked.second + 1, rawg.all.size)
        app.library.update(app.library.entry(id)!!.game.copy(othersAskedAt = now - 8 * 86_400_000L, releasedOn = 13_000))
        app.lookups.fillScores(0)
        assertEquals(asked.second + 1, rawg.all.size)
        app.settings.setIgdb("", ""); app.settings.setRawgKey("")
        rawg.stop(); igdb.stop()
    }

    @Test fun `RAWG groups a series, and games it brought along are not asked about`() = runBlocking {
        val rawg = FakeRawg()
        app.rawgUrl = rawg.url
        rawg.routes["/game-series"] = """{"results":[{"id":1,"slug":"p","name":"Portal","released":"2007-10-09","background_image":"https://media.rawg.io/media/games/p.jpg"},{"id":3,"slug":"m","name":"Portal Stories: Mel","released":"2015-06-25"}]}"""
        assertEquals("Portal", Rawg(rawg.url).series(Game(title = "Portal 2"), 2, "k")!!.name)
        rawg.all.clear()
        app.settings.setRawgKey("k")
        app.library.add(Game(title = "Portal 2", shelf = Shelf.FINISHED, rawgId = 2, year = 2011))
        app.library.add(Game(title = "Portal", shelf = Shelf.FINISHED, rawgId = 1))
        app.lookups.fillSeries(0)
        assertEquals(1, rawg.all.size)
        assertEquals(listOf("Portal", "Portal"), app.library.all().map { it.game.series })
        assertEquals(listOf("Portal", "Portal 2", "Portal Stories: Mel"), Series("Portal", app.library.all(), app.library.allVolumes(), 20_000).parts.map { it.title })
        app.settings.setRawgKey("")
        rawg.stop()
    }

    @Test fun `a backup keeps old scores and series`() = runBlocking {
        val id = app.library.add(Game(title = "Celeste", shelf = Shelf.FINISHED))
        app.library.update(app.library.entry(id)!!.game.copy(tenths = 85))
        app.library.rate(id, 92)
        app.library.fillSeries(id, FoundSeries("Celeste", listOf(Volume("Celeste", "Celeste"), Volume("Celeste", "Celeste 64"))))
        val out = app.backup.write()
        app.library.deleteAll()
        assertTrue(app.library.allVolumes().isEmpty())
        app.backup.read(out)
        assertEquals(listOf(85), app.library.all().single().opinions.map { it.tenths })
        assertEquals(setOf("Celeste", "Celeste 64"), app.library.volumes.first().map { it.title }.toSet())
    }
}
