package app.backlit

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.*
import app.backlit.ui.DiaryLine
import app.backlit.ui.automaticLists
import app.backlit.ui.diary
import app.backlit.ui.rarity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** The ideas of version 5.0 that stay on the phone. */
@RunWith(AndroidJUnit4::class)
class Ideas50Test {
    private val app = ApplicationProvider.getApplicationContext<TestApp>()
    private val library get() = app.library
    private val today = 20_000L
    private fun entry(id: Long, title: String = "Game $id", state: PlayState = PlayState.IN_PROGRESS, minutes: Int = 0, on: Long = today, change: (Game) -> Game = { it }) =
        GameEntry(change(Game(id = id, title = title, shelf = if (state == PlayState.FINISHED) Shelf.FINISHED else Shelf.PLAYING)), listOf(PlaythroughWithSessions(Playthrough(id = id, gameId = id, platform = "PC", state = state, endedOn = on.takeIf { state == PlayState.FINISHED }), if (minutes == 0) emptyList() else listOf(Session(id, id, on, minutes, "")))))
    private fun feat(name: String, about: String = "", on: Long? = today, game: Long = 1, share: Double? = 10.0) = Feat(game, name, name, about, null, share, on)

    @Test fun `an achievement gives away an ending, and a part of a game does not`() {
        listOf("Complete the game", "Finish the main story on any difficulty", "Beat the campaign", "Watched the credits", "Reach the true ending", "See an ending", "Finish the epilogue").forEach { assertTrue(it, feat("X", it).ends) }
        listOf("Complete the game's tutorial", "Finish chapter 2 of the story", "Earn 1000 credits", "Beat the first boss", "Complete the story missions of act 1", "Start a new game", "Finish the demo").forEach { assertFalse(it, feat("X", it).ends) }
        assertEquals("The first one counts", 5L, endings(listOf(feat("A", "Finish the game", 9), feat("B", "Reach the best ending", 5), feat("C", "Finish the game", null))).getValue(1).doneOn)
    }

    @Test fun `what may be finished is asked about once`() {
        val one = entry(1, minutes = 60); val feats = listOf(feat("The end", "Finish the game", today - 3))
        assertEquals(listOf(1L), Untidy(listOf(one), feats).ended.map { it.first.game.id }); assertTrue(Untidy(listOf(one), feats, setOf("ended 1")).ended.isEmpty())
        assertTrue("Finished already", Untidy(listOf(entry(1, state = PlayState.FINISHED)), feats).ended.isEmpty())
        val open = entry(1, state = PlayState.FINISHED).let { e -> e.copy(playthroughs = e.playthroughs.map { it.copy(playthrough = it.playthrough.copy(endedOn = null)) }) }
        assertEquals(today - 3, Untidy(listOf(open), feats).dayFor(open))
    }

    @Test fun `achievements stand in the diary once, with the last entry of their day`() {
        val e = entry(1, minutes = 60).let { e -> e.copy(playthroughs = e.playthroughs.map { it.copy(sessions = it.sessions + Session(9, 1, today, 30, "")) }) }
        val lines = diary(listOf(e), emptyList(), listOf(feat("A", share = 4.2), feat("B", share = 50.0), feat("C", on = today - 1))).getValue(today).lines.filterIsInstance<DiaryLine.Played>()
        assertEquals(listOf(2, null), lines.map { it.unlocked?.count }); assertEquals("A", lines[0].unlocked!!.rarest!!.name)
        assertEquals("4", rarity(4.2)); assertTrue(rarity(.31).endsWith("3"))
    }

    @Test fun `only games played since are asked for their achievements`() {
        val saved = Preferences(steamId = "7", steamKey = "k"); val now = today * 86_400_000L + 20 * 3_600_000L
        fun linked(id: Long, asked: Long, on: Long) = entry(id, minutes = 60, on = on) { it.copy(steamAppId = id, featsAskedAt = asked) }
        val all = listOf(linked(1, 0, today - 9), linked(2, now - 86_400_000L * 2, today - 5), linked(3, now - 86_400_000L * 2, today), linked(4, now - 60_000, today), entry(5, minutes = 60))
        assertEquals(listOf(3L, 1L), wantingFeats(all, saved, now).map { it.game.id }); assertTrue(wantingFeats(all, Preferences(), now).isEmpty())
    }

    @Test fun `achievements are kept and counted, and a private profile has had its turn`() = runBlocking<Unit> {
        val id = library.add(Game(title = "Portal")); fun got(name: String, done: Boolean) = Achievement(name, name, "", done, today.takeIf { done }, 3.0, null)
        library.setFeats(id, listOf(got("A", true), got("B", false)), 7)
        assertEquals(listOf("A"), library.feats.first().map { it.name }); assertEquals(listOf<Any?>(1, 2, 7L), library.entry(id)!!.game.let { listOf(it.featsDone, it.featsAll, it.featsAskedAt) })
        library.setFeats(id, null, 9); assertEquals(1, library.feats.first().size); assertEquals(9L, library.entry(id)!!.game.featsAskedAt)
    }

    @Test fun `a game played on Steam is offered until it is here or waved away`() {
        val owned = listOf(SteamGame(1, "Balatro", 300, 120), SteamGame(2, "Old", 900, 0), SteamGame(3, "Hades", 50, 50))
        assertEquals(listOf("Balatro"), strangers(owned, listOf(entry(1, "Hades")), emptySet()).map { it.name }); assertTrue(strangers(owned, listOf(entry(1, "Hades")), setOf("steam 1")).isEmpty())
    }

    @Test fun `times fit whoever plays slower, once five games say so`() {
        fun done(id: Long, hours: Int) = entry(id, state = PlayState.FINISHED, minutes = hours * 60) { it.copy(typicalHours = 10) }
        assertNull(tempo((1L..4).map { done(it, 15) })); val five = listOf(done(1, 15), done(2, 15), done(3, 15), done(4, 10), done(5, 90))
        assertEquals(1.5, tempo(five)!!, .001); assertEquals(30 * 60, entry(9) { it.copy(typicalHours = 20) }.leftFor(1.5)); assertEquals(20 * 60, entry(9) { it.copy(typicalHours = 20) }.leftFor(null))
    }

    @Test fun `a private game is in nothing that others get to see`() = runBlocking<Unit> {
        val id = library.add(Game(title = "Quiet")); library.add(Game(title = "Loud")); library.setSecret(id, true)
        assertEquals(listOf("Loud"), library.all().told.map { it.game.title })
    }

    @Test fun `every copy is kept, and a playthrough stays on the one it was on`() = runBlocking<Unit> {
        val id = library.add(Game(title = "Hades", shelf = Shelf.PLAYING), "Nintendo Switch")
        library.setCopy(id, "PC", Ownership.DIGITAL, listOf(GameCopy("Nintendo Switch", Ownership.DISC)))
        val e = library.entry(id)!!; assertEquals(listOf("PC", "Nintendo Switch"), e.game.copies.map { it.platform }); assertEquals("Nintendo Switch", e.playthroughs.single().playthrough.platform)
        assertEquals(setOf(Platform.PC, Platform.SWITCH), e.ownSystems); library.setCopy(id, "PC", null); assertEquals("PC", library.entry(id)!!.playthroughs.single().playthrough.platform)
    }

    @Test fun `paused games can be found, and a year knows what was new in it`() {
        assertTrue("Paused" in automaticLists(entry(1) { it.copy(mode = Mode.PAUSED) }.game)); assertFalse("Paused" in automaticLists(entry(1).game))
        val day = java.time.LocalDate.of(2026, 5, 1).toEpochDay(); val old = entry(2, minutes = 300, on = day).let { e -> e.copy(playthroughs = e.playthroughs.map { it.copy(playthrough = it.playthrough.copy(startingMinutes = 60)) }) }
        val recap = Recap(listOf(entry(1, minutes = 100, on = day), old), 2026, null, listOf(feat("A", on = day), feat("B", on = day - 400)))
        assertEquals(25, recap.freshShare); assertEquals(listOf("A"), recap.feats.map { it.second.name }); assertEquals(400, Recap(listOf(entry(1, minutes = 100, on = day), old), 0).minutes)
    }
}
