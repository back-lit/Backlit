package app.backlit

import android.app.NotificationManager
import android.app.RemoteInput
import android.content.Intent
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.FROM_PHONE
import app.backlit.data.FROM_STEAM
import app.backlit.data.Feel
import app.backlit.data.Game
import app.backlit.data.Library
import app.backlit.data.PhoneUse
import app.backlit.data.PlayPart
import app.backlit.data.STEAM_LAG
import app.backlit.data.Session
import app.backlit.data.Shelf
import app.backlit.data.Steam
import app.backlit.data.SteamGame
import app.backlit.data.SteamProblem
import app.backlit.data.SteamException
import app.backlit.data.XBOX_LAG
import app.backlit.data.XboxGame
import app.backlit.data.playDays
import app.backlit.ui.exactly
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** On which day synced time lands, what can be undone, and what is asked after playing. */
@RunWith(AndroidJUnit4::class)
class DaysTest {
    @org.junit.Before fun noon() { Evening.hour = { 12 }; runBlocking { app.settings.asNew() } }

    private val app = ApplicationProvider.getApplicationContext<TestApp>()
    private val zone = ZoneId.systemDefault()
    private val monday = LocalDate.of(2026, 3, 9)
    private val day0 = monday.toEpochDay()
    private fun at(day: Int, hour: Int, minute: Int = 0) = LocalDateTime.of(monday.plusDays(day.toLong()), java.time.LocalTime.of(hour, minute)).atZone(zone).toInstant().toEpochMilli()
    private fun days(minutes: Int, last: Long, from: Long, now: Long, before: Long? = day0 - 3, lag: Long = STEAM_LAG, startsToo: Boolean = true) = playDays(minutes, last, from, now, before, lag, startsToo, zone)
    private fun part(day: Int, minutes: Int, since: Int? = null) = PlayPart(day0 + day, minutes, since?.let { day0 + it })

    @Test fun `an evening read every hour lands on its day, to the minute`() {
        assertEquals(listOf(part(0, 47)), days(47, at(0, 20, 50), at(0, 20), at(0, 21)))
        assertEquals("Steam is half an hour behind", listOf(part(0, 60)), days(60, at(0, 20, 30), at(0, 20), at(0, 21)))
    }

    @Test fun `play past midnight is cut at midnight`() {
        assertEquals(listOf(part(0, 60), part(1, 35)), days(95, at(1, 0, 35), at(0, 23), at(1, 0, 36)))
        assertEquals("Read only the next morning", listOf(part(0, 60), part(1, 90)), days(150, at(1, 1, 30), at(0, 22, 30), at(1, 9)))
        assertEquals("A few minutes over are not a day of their own", listOf(part(0, 62)), days(62, at(1, 0, 2), at(0, 23), at(1, 0, 35)))
    }

    @Test fun `when Steam gives the start, time runs on from there`() {
        // Started at 23:30, quit at 1:00, and the time of last play is the start.
        assertEquals(listOf(part(0, 30), part(1, 60)), days(90, at(0, 23, 30), at(0, 23, 20), at(1, 1, 5)))
    }

    @Test fun `what nobody can know is said, and not guessed`() {
        // The phone was off from Monday noon to Thursday. Two hours in between, the last of it on Wednesday.
        assertEquals(listOf(part(2, 120, since = 0)), days(120, at(2, 21), at(0, 12), at(3, 9)))
        // Off all day, but the time fills the gap, so there is only one day it can be.
        assertEquals(listOf(part(0, 170)), days(170, at(0, 21), at(0, 18), at(3, 9)))
        // The first read ever goes back to the last entry.
        assertEquals(listOf(part(0, 300, since = -3)), days(300, at(0, 21), 0, at(0, 22)))
        assertEquals("With nothing before it, the last day is all there is", listOf(part(0, 300)), days(300, at(0, 21), 0, at(0, 22), before = null))
    }

    @Test fun `Xbox may take two hours to catch up`() {
        assertEquals(listOf(part(0, 100)), days(100, at(0, 21), at(0, 21, 30), at(0, 23), lag = XBOX_LAG, startsToo = false))
    }

    @Test fun `no minute is lost or made up, whatever the times`() {
        val hours = listOf(at(0, 1), at(0, 12), at(0, 23, 40), at(1, 0, 20), at(1, 13), at(2, 4), at(4, 18))
        for (from in listOf(0L) + hours) for (last in listOf(0L) + hours) for (now in hours) for (minutes in listOf(1, 4, 45, 90, 300, 1000, 2000)) {
            if (from > now || last > now) continue
            for (runs in listOf(true, false)) {
                val parts = days(minutes, last, from, now, startsToo = runs)
                assertEquals(minutes, parts.sumOf { it.minutes })
                assertTrue("$parts", parts.all { it.minutes > 0 && it.day <= LocalDate.ofInstant(java.time.Instant.ofEpochMilli(now), zone).toEpochDay() && (it.since == null || it.since!! < it.day) })
                assertTrue("$parts", parts.size == 1 || parts.all { it.minutes <= 25 * 60 } && parts.map { it.day }.distinct().size == parts.size)
            }
        }
    }

    @Test fun `a night of short days, as when the clocks change, still adds up`() {
        val berlin = ZoneId.of("Europe/Berlin")
        val night = LocalDate.of(2026, 3, 29)
        fun t(day: LocalDate, hour: Int) = day.atTime(hour, 0).atZone(berlin).toInstant().toEpochMilli()
        // 22:00 to 4:00 is five hours in this night.
        val parts = playDays(300, t(night, 4), t(night.minusDays(1), 22), t(night, 5), null, STEAM_LAG, true, berlin)
        assertEquals(listOf(PlayPart(night.toEpochDay() - 1, 120), PlayPart(night.toEpochDay(), 180)), parts)
    }

    private var clock = at(0, 20)
    private val library = Library(app.database, { LocalDate.ofInstant(java.time.Instant.ofEpochMilli(clock), zone).toEpochDay() }, { clock })
    private suspend fun sessions() = library.all().single().playthroughs.flatMap { it.sessions }.sortedBy { it.playedOn }
    private fun portal(minutes: Int, last: Long) = SteamGame(400, "Portal", minutes, 1, last / 1000)
    private suspend fun start() = library.add(Game(title = "Portal", shelf = Shelf.PLAYING, steamAppId = 400, steamAhead = 0), "PC")

    @Test fun `hourly reads of one long evening become two exact entries`() = runBlocking<Unit> {
        start()
        // In the game from 21:10 to 1:25, read on the way. Steam's time of last play is the start until the game is closed.
        val began = at(0, 21, 10)
        clock = at(0, 22); library.syncSteam(listOf(portal(50, began)), at(0, 21), playing = 400)
        clock = at(0, 23); library.syncSteam(listOf(portal(110, began)), at(0, 22), playing = 400)
        clock = at(1, 0, 35); library.syncSteam(listOf(portal(205, began)), at(0, 23), playing = 400)
        clock = at(1, 2, 5); library.syncSteam(listOf(portal(255, at(1, 1, 25))), at(1, 0, 35))
        assertEquals(listOf(day0 to 170, day0 + 1 to 85), sessions().map { it.playedOn to it.minutes })
        assertTrue(sessions().all { it.since == null && it.source == FROM_STEAM })
        // Nothing new is nothing new.
        assertEquals(0, library.syncSteam(listOf(portal(255, at(1, 1, 25))), at(1, 2, 5)))
    }

    @Test fun `an open day can be settled, or split, and the total never moves`() = runBlocking<Unit> {
        start()
        library.syncSteam(listOf(portal(30, at(0, 19))), at(0, 18))
        clock = at(4, 9); library.syncSteam(listOf(portal(210, at(3, 22))), at(0, 20))
        val open = sessions().last()
        assertEquals(listOf<Any?>(day0 + 3, 180, day0), listOf<Any?>(open.playedOn, open.minutes, open.since))
        library.updateSession(open.copy(note = "Test chamber 9"))
        assertEquals("A note does not settle the day", day0, sessions().last().since)
        library.split(sessions().last(), mapOf(day0 + 1 to 60, day0 + 3 to 120))
        assertEquals(listOf(day0 to 30, day0 + 1 to 60, day0 + 3 to 120), sessions().map { it.playedOn to it.minutes })
        assertTrue(sessions().all { it.since == null }); assertEquals("Test chamber 9", sessions().last().note)
        // Parts that do not add up change nothing.
        library.split(sessions().last(), mapOf(day0 + 2 to 10)); assertEquals(210, sessions().sumOf { it.minutes })
        assertEquals("Steam has nothing to add", 0, library.syncSteam(listOf(portal(210, at(3, 22))), clock)); assertEquals(210, library.all().single().minutes)
        library.updateSession(sessions().first().copy(since = day0 - 1)); library.updateSession(sessions().first().copy(since = null)); assertNull(sessions().first().since)
    }

    @Test fun `the phone gives each day its own time`() = runBlocking<Unit> {
        library.add(Game(title = "Threes", shelf = Shelf.PLAYING, phonePackage = "c"), "Android")
        assertEquals(1, library.syncPhone(listOf(PhoneUse("c", day0 - 1, 25, 25, at(-1, 23)), PhoneUse("c", day0, 10, 10, at(0, 9)))))
        library.syncPhone(listOf(PhoneUse("c", day0, 15, 5, at(0, 19))))
        assertEquals(listOf(day0 - 1 to 25, day0 to 15), sessions().map { it.playedOn to it.minutes })
    }

    @Test fun `what a sync did is listed once a day, and undoing it does not bring it back at the next read`() = runBlocking<Unit> {
        val id = start()
        library.syncSteam(listOf(portal(30, at(0, 19))), at(0, 18)); clock = at(0, 21); library.syncSteam(listOf(portal(80, at(0, 21))), at(0, 20))
        val change = library.history.changes.first().single()
        assertEquals(listOf("Portal", "Steam added ${exactly(80)}", id), listOf(change.title, change.text, change.gameId))
        val again = library.history.undo(change.id)!!.again
        assertTrue(sessions().isEmpty()); assertEquals(0, library.syncSteam(listOf(portal(80, at(0, 21))), clock)); assertTrue(library.history.changes.first().isEmpty())
        again(); assertEquals(listOf(80), sessions().map { it.minutes }); assertEquals(1, library.history.changes.first().size)
    }

    @Test fun `undoing an old change leaves what was done since`() = runBlocking<Unit> {
        val id = library.add(Game(title = "Hades", shelf = Shelf.PLAYING), "PC")
        val rated = library.history.doing("Hades", id, say = { "Rated 9" }) { library.rate(id, 90) }.id!!
        library.history.doing("Hades", id, say = { "Moved" }) { library.moveTo(id, Shelf.BACKLOG) }
        library.history.doing("Hades", id, say = { "Nothing" }) { }
        assertEquals(listOf("Moved", "Rated 9"), library.history.changes.first().map { it.text })
        library.history.undo(rated)
        assertEquals(null to Shelf.BACKLOG, library.all().single().game.let { it.tenths to it.shelf })
        // Deleted, and back with all that hung on it.
        library.logSession(id, day0, 40, "Down with the bow"); val before = library.all()
        val gone = library.history.doing("Hades", null, about = id, say = { "Deleted" }) { library.deleteAll(setOf(id)) }.id!!
        assertTrue(library.all().isEmpty()); library.history.undo(gone); assertEquals(before, library.all())
        clock += 31L * 86_400_000; library.history.doing("Hades", id, say = { "Rated 8" }) { library.rate(id, 80) }
        assertEquals("Thirty days", listOf("Rated 8"), library.history.changes.first().map { it.text })
    }

    @Test fun `Xbox time is placed by the same rules`() = runBlocking<Unit> {
        library.add(Game(title = "Halo", shelf = Shelf.PLAYING, xboxId = "1"), "Xbox Series X|S")
        clock = at(1, 9); library.syncXbox(listOf(XboxGame("1", "Halo", null, minutes = 100, lastPlayed = at(1, 0, 40))), at(0, 23))
        assertEquals(100, library.all().single().minutes)
        assertEquals(listOf(day0 to 60, day0 + 1 to 40), sessions().map { it.playedOn to it.minutes })
    }

    @Test fun `the night read comes shortly after midnight, twice`() {
        fun next(hour: Int, minute: Int) = NightRead.next(ZonedDateTime.of(monday.atTime(hour, minute), zone)).toLocalDateTime()
        assertEquals(monday.atTime(0, 35), next(0, 10)); assertEquals(monday.atTime(2, 5), next(0, 35)); assertEquals(monday.plusDays(1).atTime(0, 35), next(14, 0))
    }

    @Test fun `Steam says which game is running`() = runBlocking<Unit> {
        val server = FakeRawg(body = """{"response":{"players":[{"steamid":"1","gameid":"400"}]}}""")
        try {
            assertEquals(400L, Steam(server.url).playing("1", "k").game)
            server.body = """{"response":{"players":[{"steamid":"1"}]}}"""; assertNull(Steam(server.url).playing("1", "k").game)
            server.status = 500; assertEquals(SteamProblem.SERVER, try { Steam(server.url).playing("1", "k"); null } catch (e: SteamException) { e.problem })
        } finally { server.stop() }
    }

    @Test fun `it asks once the game is over, and the answer goes into the log`() = runBlocking<Unit> {
        val today = LocalDate.now().toEpochDay()
        val real = app.library
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val id = real.add(Game(title = "Portal", shelf = Shelf.PLAYING, steamAppId = 400, steamAhead = 0), "PC")
        real.logSession(id, today, 75, "", source = FROM_STEAM)
        val session = real.all().single().playthroughs.single().sessions.single()
        val shown = shadowOf(app.getSystemService(NotificationManager::class.java))
        app.settings.setAskAfter(true); app.settings.askLater(setOf(session.id))
        Evening.ask(app, playing = 400); assertTrue("Still in the game", shown.allNotifications.isEmpty())
        Evening.ask(app, playing = null)
        val asked = shown.allNotifications.single()
        assertEquals("${exactly(75)} on Steam. How was it?", shadowOf(asked).contentText)
        assertEquals(Feel.entries.map { it.label }, asked.actions.single().remoteInputs.single().choices.map { "$it" })
        Evening.ask(app, playing = null); assertEquals("Only once", 1, shown.allNotifications.size)
        val reply = Intent(app, EveningReply::class.java)
        RemoteInput.addResultsToIntent(asked.actions.single().remoteInputs, reply, Bundle().apply { putCharSequence(Evening.WORDS, "Great") })
        assertNotNull(RemoteInput.getResultsFromIntent(reply))
        Evening.answer(app, session.id, "Great"); Evening.answer(app, session.id, "Chamber 14, look up")
        val said = real.session(session.id)!!
        assertEquals(listOf(Feel.GREAT, "Chamber 14, look up", 75), listOf(said.feel, said.note, said.minutes))
        assertEquals("Saved in your log", shadowOf(shown.allNotifications.single()).contentText)
        // Switched off, or already told: nothing to ask.
        shown.setNotificationsEnabled(true); app.getSystemService(NotificationManager::class.java).cancelAll()
        app.settings.askLater(setOf(session.id)); Evening.ask(app, null); assertTrue(shown.allNotifications.isEmpty())
        app.settings.setAskAfter(true)
    }

    @Test fun `a Steam that does not say who is playing makes the question wait, not the hours`() = runBlocking<Unit> {
        val server = FakeRawg(body = "busy")
        try {
            app.steamUrl = server.url
            app.settings.connectSteam("k", "1"); app.settings.setSteamSyncedAt(System.currentTimeMillis() - 3_600_000)
            shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS); app.settings.setAskAfter(true)
            val id = app.library.add(Game(title = "Portal", shelf = Shelf.PLAYING, steamAppId = 400, steamAhead = 0), "PC")
            server.routes["GetOwnedGames"] = """{"response":{"game_count":1,"games":[{"appid":400,"name":"Portal","playtime_forever":40,"rtime_last_played":${System.currentTimeMillis() / 1000}}]}}"""
            val shown = shadowOf(app.getSystemService(NotificationManager::class.java))
            TimeJob.read(app)
            assertEquals(40, app.library.all().single { it.game.id == id }.minutes)
            assertTrue(shown.allNotifications.isEmpty()); assertTrue(app.settings.values.first().toAsk.isNotEmpty())
            server.routes["GetPlayerSummaries"] = """{"response":{"players":[{"steamid":"1"}]}}"""
            TimeJob.read(app)
            assertTrue(shown.allNotifications.isNotEmpty()); assertTrue(app.settings.values.first().toAsk.isEmpty())
        } finally { server.stop(); app.settings.disconnectSteam() }
    }

    @Test fun `a note for a phone game waits for its time`() = runBlocking<Unit> {
        val id = library.add(Game(title = "Threes", shelf = Shelf.PLAYING, phonePackage = "c"), "Android")
        library.noteOn(id, day0, "768 at last", emptyList(), FROM_PHONE, Feel.GREAT)
        library.syncPhone(listOf(PhoneUse("c", day0, 12, 12, at(0, 9))))
        val one: Session = sessions().single()
        assertEquals(listOf("768 at last", 12, Feel.GREAT), listOf(one.note, one.minutes, one.feel))
    }
}
