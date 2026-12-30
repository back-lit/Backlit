package app.backlit

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.*
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** The library in 3.5: dates, hours and imports that were not quite right. */
@RunWith(AndroidJUnit4::class)
class New35Test {
    private val app = ApplicationProvider.getApplicationContext<TestApp>()
    private val library = Library(app.database, { 20_000 }, { 5 })
    private val zone = ZoneId.systemDefault()
    private fun at(day: LocalDate, hour: Int, minute: Int = 0) = day.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
    private suspend fun only() = library.all().single()

    @Test fun `a timer paused at night belongs to the day it began`() = runBlocking<Unit> {
        val evening = at(LocalDate.now().minusDays(1), 22)
        assertEquals(LocalDate.now().minusDays(1).toEpochDay(), PlayTimer.day(Running(1, 0, 3_600_000, evening)))
        assertEquals("Resumed in the morning", LocalDate.now().minusDays(1).toEpochDay(), PlayTimer.day(Running(1, System.currentTimeMillis(), 3_600_000, evening)))
        val id = app.library.add(Game(title = "A", shelf = Shelf.PLAYING), "PC"); PlayTimer.start(app, id); PlayTimer.pause(app)
        val began = app.settings.values.first().timer!!.began; assertTrue(began > 0); PlayTimer.start(app, id); assertEquals(began, app.settings.values.first().timer!!.began); PlayTimer.clear(app)
    }

    @Test fun `finishing a game again keeps the day that was picked`() = runBlocking<Unit> {
        suspend fun ends() = only().playthroughs.map { it.playthrough.endedOn }
        val id = library.add(Game(title = "A", shelf = Shelf.BACKLOG)); library.endCurrent(id, PlayState.FINISHED, null); assertEquals(listOf<Long?>(null), ends())
        library.moveTo(id, Shelf.BACKLOG); library.endCurrent(id, PlayState.FINISHED, 19_000); assertEquals("The missing day is filled in", listOf<Long?>(19_000), ends())
        library.moveTo(id, Shelf.BACKLOG); library.endCurrent(id, PlayState.FINISHED, 19_000); assertEquals(1, ends().size)
        library.moveTo(id, Shelf.BACKLOG); library.endCurrent(id, PlayState.FINISHED, 19_500); assertEquals("Another time through", listOf<Long?>(19_000, 19_500), ends())
    }

    @Test fun `days of playing offline are not one long day`() {
        val monday = LocalDate.of(2026, 3, 9); val day0 = monday.toEpochDay()
        // Read an hour ago, and suddenly ten hours more, the last of them just now.
        assertEquals(listOf(PlayPart(day0 + 3, 600, day0)), playDays(600, at(monday.plusDays(3), 20), at(monday.plusDays(3), 19), at(monday.plusDays(3), 20, 10), day0, STEAM_LAG, true, zone))
        assertEquals("An hour that came late is no riddle", listOf(PlayPart(day0 + 3, 150)), playDays(150, at(monday.plusDays(3), 20), at(monday.plusDays(3), 19), at(monday.plusDays(3), 20, 10), day0, STEAM_LAG, true, zone))
    }

    @Test fun `Xbox games without hours are asked about once`() = runBlocking<Unit> {
        fun game(id: String, minutes: Int?, played: Long = 0) = XboxGame(id, "G$id", null, played, minutes)
        library.addFromXbox(listOf(game("1", null), game("2", null))); assertEquals(listOf("1", "2"), library.wantingXbox(listOf(game("1", null), game("2", null)), 100))
        library.syncXbox(listOf(game("1", 0), game("2", null))); assertEquals("Only the one nobody asked about", listOf("2"), library.wantingXbox(listOf(game("1", null), game("2", null)), 100))
        assertEquals("Played since", listOf("1", "2"), library.wantingXbox(listOf(game("1", null, 200), game("2", null)), 100))
        library.syncXbox(listOf(game("1", 500))); assertEquals("A first total is where counting starts", 500, library.all().first { it.game.xboxId == "1" }.minutes); assertTrue(library.all().all { e -> e.playthroughs.all { it.sessions.isEmpty() } })
    }

    @Test fun `what Android forgot is not made up`() {
        val monday = LocalDate.of(2026, 3, 9); val friday = monday.plusDays(11)
        val events = listOf(UseEvent("a", at(friday, 18), UseEvent.Kind.HIDDEN), UseEvent("a", at(friday, 19), UseEvent.Kind.SHOWN), UseEvent("a", at(friday, 20), UseEvent.Kind.HIDDEN))
        assertEquals(listOf(friday.toEpochDay() to 60), playTime(events, setOf("a"), at(monday, 12), at(friday, 21), zone).map { it.day to it.newMinutes })
        assertEquals("One night is known", listOf(monday.toEpochDay() to 30), playTime(listOf(UseEvent("a", at(monday, 0, 30), UseEvent.Kind.HIDDEN)), setOf("a"), at(monday, 0), at(monday, 9), zone).map { it.day to it.newMinutes })
    }

    @Test fun `no answer about a release day erases none`() = runBlocking<Unit> {
        val id = library.add(Game(title = "A", shelf = Shelf.WISHLIST, releasedOn = 21_000)); library.moveRelease(id, null); assertEquals(21_000L, only().game.releasedOn); library.moveRelease(id, 21_100); assertEquals(21_100L, only().game.releasedOn)
    }

    @Test fun `a spreadsheet keeps its days, hours and namesakes`() = runBlocking<Unit> {
        val rows = Csv.read("Title,Status,Finished,Hours,Year\nA,Finished,\"May 05, 2023\",12.333,\nB,Finished,2023-05-05 04:10:00,\"1,234\",\nC,Finished,2023-05-05T18:00:00Z,12h 30m,\nResident Evil 4,Finished,,,2005\nResident Evil 4,Finished,,,2023\nResident Evil 4,Backlog,,,2024\nResident Evil 4,Backlog,,,")!!
        val day = LocalDate.of(2023, 5, 5).toEpochDay(); assertEquals(listOf<Long?>(day, day, day), rows.take(3).map { it.endedOn }); assertEquals(listOf(740, 74_040, 750), rows.take(3).map { it.minutes })
        assertEquals(5, library.addRows(rows)); assertEquals(listOf(2005, 2023), library.all().filter { it.game.title == "Resident Evil 4" }.map { it.game.year }.sortedBy { it })
        assertEquals("Nothing twice", 0, library.addRows(rows))
    }

    @Test fun `a link that comes back brings its count along`() = runBlocking<Unit> {
        fun portal(minutes: Int) = SteamGame(400, "Portal", minutes, 0, 1_754_000_000)
        library.add(Game(title = "Portal", shelf = Shelf.PLAYING, steamAppId = 400), "PC"); library.syncSteam(listOf(portal(60))); library.syncSteam(listOf(portal(100)))
        library.all().single().playthroughs.flatMap { it.sessions }.let { all -> library.deleteSession(all.last()) }; val left = only().minutes; assertTrue(left < 100)
        val change = library.history.doing("Portal", only().game.id, say = { "Unlinked" }) { library.unlinkSteam(only().game.id) }.id!!
        library.history.undo(change); assertEquals(400L, only().game.steamAppId); library.syncSteam(listOf(portal(100))); assertEquals("What was deleted stays deleted", left, only().minutes)
    }

    @Test fun `taking back a change to Up next puts the game where it was`() = runBlocking<Unit> {
        val ids = listOf("A", "B", "C").map { library.add(Game(title = it, shelf = Shelf.BACKLOG)) }; library.queue(ids)
        val back = library.queue(ids[1], false); assertEquals(listOf("A", "C"), library.all().upNext().map { it.game.title }); back(); assertEquals(listOf("A", "B", "C"), library.all().upNext().map { it.game.title })
    }

    @Test fun `a backup holds every picture and reads like the ones before`() = runBlocking<Unit> {
        val bytes = ByteArray(70_001) { (it * 31).toByte() }; val names = List(3) { n -> "p$n.jpg".also { app.covers.file(it).writeBytes(bytes.copyOf(70_001 - n)) } }
        val id = library.add(Game(title = "A \"B\"", shelf = Shelf.PLAYING, coverFile = names[0])); library.logSession(id, 19_000, 10, "Look", names.drop(1) + "gone.jpg")
        val backup = Backup(library, app.covers); val text = backup.write(); kotlinx.serialization.json.Json.parseToJsonElement(text); names.forEach { app.covers.file(it).delete() }
        assertEquals(1, backup.read(text)); val back = only(); assertEquals("A \"B\"", back.game.title); assertArrayEquals(bytes, app.covers.file(back.game.coverFile!!).readBytes()); assertEquals(listOf(70_000, 69_999), back.photoFiles.map { app.covers.file(it).length().toInt() })
        // Files from before this version have the pictures as one block, in any order.
        val old = "{\"format\":3,\"games\":[{\"photos\":{\"x.jpg\":\"AAAA\"},\"coverImage\":\"AAAA\",\"iconImage\":null,\"game\":{\"id\":1,\"title\":\"Old\",\"halfPoints\":17},\"playthroughs\":[{\"playthrough\":{\"id\":1,\"gameId\":1},\"sessions\":[{\"playthroughId\":1,\"playedOn\":19000,\"minutes\":5,\"photos\":\"x.jpg\"}]}]}]}"
        assertEquals(1, backup.read(old)); assertEquals(85, only().game.tenths); assertEquals(1, only().photoFiles.size); assertTrue(app.covers.has(only().game.coverFile!!))
    }
}
