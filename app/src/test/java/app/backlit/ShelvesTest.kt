package app.backlit

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.Preferences
import app.backlit.data.*
import java.io.StringWriter
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The rules that came with 2.0: how a game is played, the queue, checklists, awards, challenges, forecasts and spreadsheets. */
@RunWith(AndroidJUnit4::class)
class ShelvesTest {
    private val app = ApplicationProvider.getApplicationContext<TestApp>()
    private var today = LocalDate.of(2026, 6, 15).toEpochDay()
    private var now = 1_000L
    private val library = Library(app.database, { today }, { now++ })

    private fun game(title: String, shelf: Shelf = Shelf.BACKLOG, change: (Game) -> Game = { it }) = runBlocking { library.add(change(Game(title = title, shelf = shelf)), "PC") }
    private fun entry(id: Long) = runBlocking { library.entry(id)!! }

    @Test fun `coming back to a finished game is a replay, and playing a paused one takes the pause off`() = runBlocking {
        val hades = game("Hades", Shelf.FINISHED)
        library.startPlaythrough(hades, "PC")
        assertEquals(Mode.REPLAYING, entry(hades).game.status)
        library.setMode(hades, Mode.PAUSED)
        library.logSession(hades, today, 30, "")
        assertNull(entry(hades).game.status)
        library.setMode(hades, Mode.ENDLESS)
        library.logSession(hades, today, 30, "")
        assertEquals("an endless game stays endless", Mode.ENDLESS, entry(hades).game.status)
        assertNull(entry(hades).timeLeft)
        library.endCurrent(hades, PlayState.DROPPED, today)
        library.setDropReason(hades, DropReason.LONG)
        assertNull(entry(hades).game.mode)
        library.startPlaythrough(hades, "PC")
        assertNull("a second chance forgets the reason", entry(hades).game.dropReason)
    }

    @Test fun `the queue keeps its order, and a game leaves it when it is started`() = runBlocking {
        val (a, b, c) = listOf("A", "B", "C").map { game(it) }
        listOf(a, b, c).forEach { library.queue(it, true) }
        library.queue(listOf(c, a, b))
        assertEquals(listOf("C", "A", "B"), library.all().upNext().map { it.game.title })
        library.startPlaythrough(c, "PC")
        assertEquals(listOf("A", "B"), library.all().upNext().map { it.game.title })
        library.queue(b, false)
        library.queue(b, true)
        assertEquals(listOf("A", "B"), library.all().upNext().map { it.game.title })
        library.moveTo(a, Shelf.DROPPED)
        assertEquals(listOf("B"), library.all().upNext().map { it.game.title })
    }

    @Test fun `the leading game is the last one played that is not paused`() = runBlocking {
        val a = game("A", Shelf.PLAYING); val b = game("B", Shelf.PLAYING)
        assertEquals("B", library.all().lead()!!.game.title)
        library.setMode(b, Mode.PAUSED)
        assertEquals("A", library.all().lead()!!.game.title)
        library.setMode(a, Mode.PAUSED)
        assertEquals("B", library.all().lead()!!.game.title)
    }

    @Test fun `a boss keeps its tries, a counted set ticks itself off, and both come back with their game`() = runBlocking {
        val id = game("Hollow Knight", Shelf.PLAYING)
        library.addStep(Step(gameId = id, kind = StepKind.BOSS, text = " Mantis Lords "))
        library.addStep(Step(gameId = id, kind = StepKind.COLLECTIBLE, text = "Grubs", total = 46))
        val boss = entry(id).steps.first { it.kind == StepKind.BOSS }
        assertEquals("Mantis Lords", boss.text)
        library.setDone(boss, true)
        assertEquals("beaten without counting is one try", 1, entry(id).steps.first { it.id == boss.id }.count)
        val grubs = entry(id).steps.first { it.kind == StepKind.COLLECTIBLE }
        library.updateStep(grubs.copy(count = 46))
        assertTrue(entry(id).steps.all { it.done && it.doneOn == today })
        library.award(2026, AwardKind.SOUNDTRACK, id)
        val before = entry(id)
        val undo = library.deleteGame(id)
        assertTrue(library.all().isEmpty())
        undo()
        assertEquals(before, entry(id))
    }

    @Test fun `one award goes to one game a year`() = runBlocking {
        val a = game("A", Shelf.FINISHED); val b = game("B", Shelf.FINISHED)
        library.award(2026, AwardKind.GAME, a)
        library.award(2026, AwardKind.GAME, b)
        library.award(2025, AwardKind.GAME, a)
        assertEquals(listOf(Award(2025, AwardKind.GAME, a)), entry(a).awards)
        assertEquals(listOf(Award(2026, AwardKind.GAME, b)), entry(b).awards)
        library.award(2026, AwardKind.GAME, null)
        assertTrue(entry(b).awards.isEmpty())
    }

    @Test fun `expansions stand under the main game, one level deep`() = runBlocking {
        val main = game("Elden Ring"); val dlc = game("Shadow of the Erdtree"); val other = game("Art book")
        library.setParent(other, dlc)
        library.setParent(dlc, main)
        assertEquals(setOf("Shadow of the Erdtree", "Art book"), library.all().under(main).map { it.game.title }.toSet())
        library.setParent(main, dlc)
        assertNull("a game is never under itself", entry(main).game.parentId)
        library.setParent(dlc, null)
        assertEquals(1, library.all().under(main).size)
    }

    @Test fun `challenges count a year's finishes, by the hours really played`() = runBlocking {
        val year = 2026
        fun day(m: Int) = LocalDate.of(year, m, 1).toEpochDay()
        val short = game("Short", Shelf.PLAYING) { it.copy(genres = "Puzzle", year = 1998) }
        library.logSession(short, day(2), 9 * 60, ""); library.endCurrent(short, PlayState.FINISHED, day(2))
        val long = game("Long", Shelf.PLAYING) { it.copy(genres = "RPG, Action", typicalHours = 4) }
        library.logSession(long, day(3), 50 * 60, ""); library.endCurrent(long, PlayState.FINISHED, day(3))
        val unlogged = game("Unlogged", Shelf.PLAYING) { it.copy(typicalHours = 4) }
        library.endCurrent(unlogged, PlayState.FINISHED, day(4))
        val before = game("Last year", Shelf.PLAYING)
        library.endCurrent(before, PlayState.FINISHED, day(1) - 1)
        fun of(kind: ChallengeKind, bound: Int = 0) = runBlocking { Challenge(kind = kind, target = 5, bound = bound, year = year).progress(library.all()) }
        assertEquals("usual length stands in for no hours", 2, of(ChallengeKind.SHORT, 10))
        assertEquals(1, of(ChallengeKind.LONG, 40))
        assertEquals(1, of(ChallengeKind.OLD, 2000))
        assertEquals(3, of(ChallengeKind.GENRES))
        assertEquals(59, of(ChallengeKind.HOURS))
        assertEquals(2, of(ChallengeKind.DAYS))
        assertEquals("Finish 5 games under 10 hours", Challenge(kind = ChallengeKind.SHORT, target = 5, bound = 10, year = year).title)
    }

    @Test fun `the forecast uses the pace of the last weeks, and guesses only what nobody knows`() = runBlocking {
        val playing = game("Playing", Shelf.PLAYING) { it.copy(typicalHours = 20) }
        // Two hours a week, for twelve weeks.
        repeat(12) { library.logSession(playing, today - it * 7, 60, ""); library.logSession(playing, today - it * 7 - 1, 60, "") }
        val next = game("Next") { it.copy(typicalHours = 10) }
        game("Unknown")
        val live = game("Live", Shelf.PLAYING) { it.copy(typicalHours = 500) }
        library.setMode(live, Mode.ENDLESS)
        library.queue(next, true)
        val seen = Forecast(library.all(), today)
        assertEquals(3, seen.games)
        assertEquals("one has no length, and one has run past its own", 2, seen.unknown)
        assertEquals(30 * 60, seen.minutes)
        assertEquals(120.0, seen.perWeek.toDouble(), 12.0)
        assertNotNull(seen.doneOn)
        assertEquals(listOf("Playing", "Next"), seen.queue.map { it.entry.game.title })
    }

    @Test fun `time left is the usual length less what was played, or worked out from progress`() = runBlocking {
        val a = game("A", Shelf.PLAYING) { it.copy(typicalHours = 10) }
        library.logSession(a, today, 240, "")
        assertEquals(360, entry(a).timeLeft)
        library.logSession(a, today, 600, "")
        assertNull(entry(a).timeLeft)
        library.setProgress(a, 70)
        assertEquals(360, entry(a).timeLeft)
    }

    @Test fun `where you left off skips what an automatic read wrote`() = runBlocking {
        val a = game("A", Shelf.PLAYING)
        library.logSession(a, today - 2, 30, "Stuck at the lift")
        library.logSession(a, today, 30, "", source = FROM_STEAM)
        library.logSession(a, today, 30, "")
        assertEquals("Stuck at the lift", entry(a).lastNote?.note)
    }

    @Test fun `a note on a synced day stays with the time that comes in later`() = runBlocking<Unit> {
        val a = library.add(Game(title = "A", shelf = Shelf.PLAYING, steamAppId = 5, steamMinutes = 60), "PC")
        fun steam(minutes: Int, on: Long) = SteamGame(5, "A", minutes, 0, java.time.LocalDate.ofEpochDay(on).atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toEpochSecond())
        fun lines() = runBlocking { entry(a).current!!.sessions.sortedBy { it.playedOn }.map { listOf(it.playedOn, it.minutes, it.note, it.source) } }
        library.syncSteam(listOf(steam(90, today - 1)))
        library.noteOn(a, today - 1, "Stuck at the lift", emptyList(), FROM_STEAM)
        library.syncSteam(listOf(steam(100, today - 1)))
        assertEquals(listOf(listOf<Any>(today - 1, 40, "Stuck at the lift", FROM_STEAM)), lines())
        // Written before Steam has counted the evening.
        library.noteOn(a, today, "Past the lift", emptyList(), FROM_STEAM)
        assertEquals(listOf<Any>(today, 0, "Past the lift", FROM_STEAM), lines().last())
        library.syncSteam(listOf(steam(145, today)))
        assertEquals(listOf<Any>(today, 45, "Past the lift", FROM_STEAM), lines().last())
        library.noteOn(a, today - 3, "  ", emptyList(), FROM_STEAM)
        assertEquals("An empty note adds no day", 2, lines().size)
        assertEquals("Past the lift", entry(a).lastNote?.note)
    }

    @Test fun `Steam and Xbox count only what is played there and connected`() = runBlocking<Unit> {
        val both = Preferences(steamKey = "k", steamId = "1", xboxKey = "k")
        suspend fun counted(platform: String, game: Game, saved: Preferences = both) = saved.countedBy(entry(library.add(game.copy(shelf = Shelf.PLAYING), platform)))
        val steam = Game(title = "S", steamAppId = 5); val xbox = Game(title = "X", xboxId = "9", xboxMinutes = 60)
        assertEquals(listOf(FROM_STEAM, FROM_STEAM, null, null), listOf(counted("PC", steam), counted("Steam Deck", steam), counted("Nintendo Switch", steam), counted("PC", Game(title = "G"))))
        assertEquals(listOf(FROM_XBOX, null, null), listOf(counted("Xbox Series X", xbox), counted("PlayStation 5", xbox), counted("Xbox Series X", xbox.copy(xboxMinutes = -1))))
        assertEquals(null, counted("PC", steam, Preferences()))
    }

    @Test fun `Xbox hours start from the first total, and only growth becomes a session`() = runBlocking {
        val halo = XboxGame("1", "Halo Infinite", null, now, 600)
        val dark = XboxGame("2", "Forza", null, 0, null)
        library.addFromXbox(listOf(halo, dark))
        fun of(title: String) = runBlocking { library.all().single { it.game.title == title } }
        assertEquals(600, of("Halo Infinite").minutes)
        assertEquals(listOf("2"), library.wantingXbox(listOf(halo, dark), Long.MAX_VALUE))
        assertEquals("years of play are not one long day", 0, library.syncXbox(listOf(halo, dark.copy(minutes = 4000))))
        assertEquals(4000, of("Forza").minutes)
        assertTrue(of("Forza").playthroughs.single().sessions.isEmpty())
        assertEquals(1, library.syncXbox(listOf(halo.copy(minutes = 645), dark.copy(minutes = 4000))))
        assertEquals(645, of("Halo Infinite").minutes)
        assertEquals(FROM_XBOX, of("Halo Infinite").lastSession!!.source)
        // Time logged by hand is not counted twice.
        library.logSession(of("Halo Infinite").game.id, today, 60, "Oddball")
        assertEquals(0, library.syncXbox(listOf(halo.copy(minutes = 705))))
        library.addFromXbox(listOf(halo))
        assertEquals(2, library.all().size)
    }

    @Test fun `RetroAchievements adds progress to a game that is here on the same system`() = runBlocking {
        val id = library.add(Game(title = "Chrono Trigger", shelf = Shelf.FINISHED), "SNES")
        val retro = RetroGame(319, "Chrono Trigger", "SNES", null, 40, 77, 5)
        library.addFromRetro(listOf(retro, retro.copy(id = 5, title = "Metroid", console = "NES")))
        assertEquals(2, library.all().size)
        assertEquals(40, entry(id).game.retroDone)
        library.syncRetro(listOf(retro.copy(done = 41)))
        assertEquals(41, entry(id).game.retroDone)
    }

    @Test fun `a sale is told once, and again only when it is better or new`() = runBlocking {
        val id = game("Outer Wilds", Shelf.WISHLIST)
        library.fillPrice(id, 753640, StorePrice(2499, 2499, "USD"))
        assertTrue(library.newSales().isEmpty())
        library.fillPrice(id, 753640, StorePrice(1249, 2499, "USD"))
        assertEquals(1, library.newSales().size)
        library.toldPrice(id)
        assertTrue(library.newSales().isEmpty())
        library.fillPrice(id, 753640, StorePrice(999, 2499, "USD"))
        assertEquals(1, library.newSales().size)
        library.toldPrice(id)
        library.fillPrice(id, 753640, StorePrice(2499, 2499, "USD"))
        library.fillPrice(id, 753640, StorePrice(999, 2499, "USD"))
        assertEquals("the next sale is news", 1, library.newSales().size)
    }

    @Test fun `a game that leaves within a week is told once for each date`() = runBlocking {
        val id = game("Tunic") { it.copy(service = Service.GAME_PASS, leavesOn = today + 5) }
        game("Later") { it.copy(leavesOn = today + 30) }
        assertEquals(listOf("Tunic"), library.leaving().map { it.title })
        library.toldLeaving(id)
        assertTrue(library.leaving().isEmpty())
        library.setCollection(id) { it.copy(leavesOn = today + 6) }
        assertEquals(1, library.leaving().size)
    }

    @Test fun `a spreadsheet goes out and comes back the same`() = runBlocking {
        game("Hades", Shelf.PLAYING) { it.copy(tenths = 91, genres = "Action, RPG", lists = "Cozy|Hard", review = "Good, \"very\" good\nreally", paid = 1999, storyTenths = 80, moods = "Tense|Epic", pace = Pace.FAST, year = 2020, edition = "Launch, signed") }
            .let { library.logSession(it, today, 90, ""); library.setMode(it, Mode.ENDLESS) }
        val done = game("Celeste", Shelf.PLAYING)
        library.logSession(done, today - 3, 605, ""); library.endCurrent(done, PlayState.FINISHED, today - 1)
        game("Tunic", Shelf.WISHLIST)
        val text = StringWriter().also { Csv.write(library.all(), it) }.toString()
        val before = library.all().associateBy { it.game.title }
        library.deleteAll()
        assertEquals(3, library.addRows(Csv.read(text)!!))
        val after = library.all().associateBy { it.game.title }
        fun facts(e: GameEntry) = with(e.game) { listOf(shelf, tenths, genres, lists, review, paid, storyTenths, moods, pace, year, edition, mode, e.platform) }
        before.forEach { (title, e) -> assertEquals(facts(e), facts(after.getValue(title))) }
        assertEquals(90, after.getValue("Hades").minutes)
        assertEquals("tenths of an hour are kept", 606, after.getValue("Celeste").minutes)
        assertEquals(today - 1, after.getValue("Celeste").playthroughs.single().playthrough.endedOn)
        assertEquals("nothing is added twice", 0, library.addRows(Csv.read(text)!!))
    }

    @Test fun `other trackers' files are read by their column names and scales`() {
        val stars = Csv.read("Name;Status;Rating;Playtime;Date Finished;Platform\nPortal;Completed;4,5;3h 30m;25/12/2024;PC\nDoom;Unplayed;;;;\nFez;Abandoned;2;1:15;;Vita\nBraid;Now Playing;5;2;;PC")!!
        assertEquals(listOf(Shelf.FINISHED, Shelf.BACKLOG, Shelf.DROPPED, Shelf.PLAYING), stars.map { it.game.shelf })
        assertEquals(listOf(90, null, 40, 100), stars.map { it.game.tenths })
        assertEquals(listOf(210, 0, 75, 120), stars.map { it.minutes })
        assertEquals(LocalDate.of(2024, 12, 25).toEpochDay(), stars[0].endedOn)
        val hundred = Csv.read("id,game,my rating,shelves\n1,Portal,92,\"{\"\"Played\"\": {}}\"\n2,\"Papers, Please\",7,\"{\"\"Wish List\"\": {}}\"")!!
        assertEquals(listOf(92, 7), hundred.map { it.game.tenths })
        assertEquals(listOf(Shelf.FINISHED, Shelf.WISHLIST), hundred.map { it.game.shelf })
        assertEquals("Papers, Please", hundred[1].game.title)
        assertNull(Csv.read("a,b\n1,2"))
        assertNull(Csv.read(""))
    }

    @Test fun `an export holds checklists, awards and challenges, and older files still open`() = runBlocking {
        val id = game("Hades", Shelf.PLAYING)
        library.addStep(Step(gameId = id, kind = StepKind.BOSS, text = "Hades", count = 9, deaths = 8, note = "Shield"))
        library.award(2026, AwardKind.GAME, id)
        library.save(Challenge(kind = ChallengeKind.DAYS, target = 100, year = 2026))
        val backup = Backup(library, app.covers)
        val before = library.all() to library.allChallenges()
        val file = backup.write()
        library.deleteAll()
        assertTrue(library.allChallenges().isEmpty())
        assertEquals(1, backup.read(file))
        assertEquals(before, library.all() to library.allChallenges())
        assertEquals(1, backup.read("""{"format":2,"games":[{"game":{"id":3,"title":"Fez"},"playthroughs":[]}]}"""))
        assertEquals("Fez", library.all().single().game.title)
    }

    @Test fun `a recap tells a month and a year, and statistics add them up`() = runBlocking {
        val a = game("A", Shelf.PLAYING) { it.copy(genres = "Puzzle", tenths = 80, paid = 3000) }
        val b = game("B", Shelf.PLAYING) { it.copy(genres = "RPG", tenths = 90) }
        val monday = LocalDate.of(2026, 5, 4).toEpochDay()
        library.logSession(a, monday, 120, ""); library.logSession(a, monday + 7, 60, ""); library.logSession(b, monday + 1, 90, "")
        library.logSession(b, LocalDate.of(2026, 4, 1).toEpochDay(), 30, "")
        library.endCurrent(b, PlayState.FINISHED, monday + 1)
        val may = Recap(library.all(), 2026, 5)
        assertEquals(listOf(270, 30, 3, 1), listOf(may.minutes, may.minutesBefore, may.daysPlayed, may.finishes))
        assertEquals("A" to 180, may.most.first().let { it.first.game.title to it.second })
        assertEquals("B", may.best.first().game.title)
        assertEquals(monday to 120, may.longest)
        assertEquals(listOf(4, 5), Recap.months(library.all(), 2026))
        val all = Statistics(library.all())
        assertEquals(java.time.DayOfWeek.MONDAY, all.busiest)
        assertEquals(listOf(300), all.platforms.map { it.minutes })
        assertEquals(3000, all.spent)
        assertEquals("30.00 over three hours", 1000, all.perHour)
    }

    @Test fun `mood tags lead Pick for me to a game the stores say nothing about`() = runBlocking {
        val a = game("A"); game("B")
        library.setFeel(a, listOf("Cozy", "not a mood"), Pace.SLOW)
        assertEquals("Cozy", entry(a).game.moods)
        assertEquals(listOf("A"), Picks.of(library.all(), Room.ANY, Mood.CALM, 1).map { it.entry.game.title })
        assertEquals(listOf("A"), Picks.of(library.all(), Room.ANY, Mood.ANY, 1, Pace.SLOW).map { it.entry.game.title })
    }
}
