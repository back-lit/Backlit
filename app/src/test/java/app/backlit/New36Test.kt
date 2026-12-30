package app.backlit

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.*
import app.backlit.data.Session as Logged
import app.backlit.social.*
import app.backlit.ui.*
import java.time.LocalDate
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** What came with 3.6: the profile someone shapes themselves, and less work behind the scenes. */
class New36Test : SocialScreens(Look.DARK) {
    private fun until(what: String, ok: () -> Boolean) = try { ui.waitUntil(9_000) { ui.waitForIdle(); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); ok() } } catch (e: Throwable) { throw AssertionError("$what: ${app.social.state.value.trouble}", e) }
    private fun saved() = meanwhile { app.settings.values.first() }
    private fun front() = net.records[net.me]?.get("${net.client.profile}/self") ?: kotlinx.serialization.json.JsonObject(emptyMap())
    private fun edit() { ui.onNode((hasText("Edit profile") or hasContentDescription("Edit profile")) and hasClickAction()).press(ui); waitFor("Banner") }
    private fun save() = ui.onNode(hasText("Save") and hasClickAction()).press(ui)
    private fun pick(game: String) { ui.onNode(hasText("Choose a game") and hasClickAction()).press(ui); waitFor("Hollow Knight"); ui.onAllNodes(hasText(game) and hasClickAction()).onLast().press(ui); waitFor("Picture 1 of"); shoot("banner-art"); ui.onNodeWithContentDescription("Picture 1 of", substring = true).press(ui); waitFor("Use my best game") }

    @Test fun `banner, bio and picture are changed in one place, and others see them`() = joined {
        tab("Profile"); waitFor("@robin.bsky.social"); shoot("profile-36"); edit(); shoot("edit-36"); pick("Tunic"); shoot("edit-36-chosen")
        assertNull("Nothing before it is saved", saved().banner); ui.onNode(hasSetTextAction()).performTextReplacement("Mostly short games, on trains"); save()
        until("sent") { "Tunic" in front()["banner"].toString() && saved().banner != null }; assertEquals("Tunic", saved().banner!!.title); assertTrue("Mostly short games" in front()["bio"].toString()); assertTrue("cover" in front()["banner"].toString())
        waitFor("Mostly short games, on trains"); shoot("profile-36-changed")
        // Everything else on the page stays, whatever is changed.
        runBlocking { app.social.present(icon = "owl") }; assertTrue("Tunic" in front()["banner"].toString() && "Mostly short" in front()["bio"].toString() && "owl" in front()["icon"].toString())
        edit(); ui.onNodeWithText("Use my best game").press(ui); ui.onNode(hasSetTextAction()).performTextReplacement(""); save()
        until("back to the best game") { front()["banner"] == null && front()["bio"] == null && saved().banner == null }
    }

    @Test fun `a banner is dragged into place, and others see it there`() = joined {
        fun part(name: String) = (front()["banner"] as? kotlinx.serialization.json.JsonObject)?.get(name)?.toString()?.toInt()
        fun spot() = saved().banner?.spot
        tab("Profile"); waitFor("@robin.bsky.social"); edit(); pick("Tunic")
        val frame = ui.onNode(hasContentDescription("Banner") and SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))
        frame.performTouchInput { pinch(center - androidx.compose.ui.geometry.Offset(40f, 0f), center - androidx.compose.ui.geometry.Offset(140f, 0f), center + androidx.compose.ui.geometry.Offset(40f, 0f), center + androidx.compose.ui.geometry.Offset(140f, 0f)) }; ui.waitForIdle(); shoot("banner-closer")
        frame.performTouchInput { swipe(center, center - androidx.compose.ui.geometry.Offset(width * .1f, height * .15f), 400) }; ui.waitForIdle(); shoot("banner-moved")
        save(); until("sent") { part("zoom") != null && spot() != null }
        val kept = spot()!!; assertTrue("$kept", kept.zoom > 100 && kept.x > 50 && kept.y > 50); assertEquals(listOf(kept.x, kept.y, kept.zoom), listOf(part("x"), part("y"), part("zoom")))
        ui.waitForIdle(); shoot("profile-placed"); runBlocking { app.social.visit(net.me) }; assertEquals(kept, app.social.state.value.known.fronts[net.me]?.banner?.spot)
        // The best game can be placed too, and is then the one that was chosen.
        edit(); ui.onNodeWithText("Use my best game").press(ui); ui.waitForIdle()
        ui.runOnIdle { frame.fetchSemanticsNode().config[SemanticsActions.CustomActions].single { it.label == "Zoom in" }.action() }; ui.waitForIdle(); save()
        until("the best game, closer") { spot()?.zoom == 120 && saved().banner?.picture == "" && part("zoom") == 120 }
    }

    @Test fun `the banner and bio of someone else are theirs`() = joined {
        val ada = net.did("Mira"); net.put(ada, net.client.profile, "self", kotlinx.serialization.json.buildJsonObject { put("icon", kotlinx.serialization.json.JsonPrimitive("fox")); put("bio", kotlinx.serialization.json.JsonPrimitive("Plays everything twice")) })
        runBlocking { app.social.visit(ada) }; assertEquals("Plays everything twice", app.social.state.value.known.fronts[ada]?.bio)
    }

    @Test fun `another score is a post of its own, and nobody has to play the game again`() = joined {
        fun game() = meanwhile { app.library.all() }.single { it.game.title == "Celeste" }
        fun mine() = app.social.state.value.known.posts[net.me].orEmpty().filter { it.title == "Celeste" }.sortedByDescending { it.at }
        val first = game()
        net.put(net.me, net.client.share, "old", recordOf(SocialModel.draftOf(first, true, true, false, rating = true), net.client.share, null, emptyList(), null, System.currentTimeMillis() - 5 * 86_400_000L, true))
        until("known") { renew(); mine().singleOrNull()?.rating == true }
        fun change(to: Float) { ui.onNode(hasText("Change your rating") and hasClickAction()).press(ui); waitFor("Review (optional)"); ui.score(to) }
        ui.toLibrary(); ui.cover("Celeste").performClick(); waitFor("Play again"); shoot("game-36"); change(7f); shoot("rate-again")
        ui.onNode(hasText("Post") and hasClickAction()).press(ui); until("a second post") { mine().size == 2 && mine().count { it.rating } == 1 }
        assertEquals("changed the score from 8.5 to 7.0", mine().first().did); assertTrue(mine().first().rating); assertEquals("What stood there stays, and no longer counts", 85 to false, mine().last().let { it.tenths to it.rating })
        assertEquals(1, net.records[net.me]!!.values.count { "\"rating\":true" in it.toString() })
        waitFor("Play again"); change(7.5f); ui.onNode(hasText("Post") and hasClickAction()).press(ui)
        until("corrected on the same day") { mine().size == 2 && mine().first().tenths == 75 }; assertEquals("changed the score from 8.5 to 7.5", mine().first().did)
        assertEquals("Still finished, as often as before", first.game.shelf to first.playthroughs.size, game().let { it.game.shelf to it.playthroughs.size })
    }

    @Test fun `without an account the banner stays on the phone`() = open(before = { net.neighbourhood(); app.netUrl = net.url }) {
        ui.atHome(); tab("Profile"); edit(); waitFor("Only on this phone until you sign in"); ui.onNodeWithText("Bio").assertDoesNotExist(); pick("Hades"); save(); until("kept") { saved().banner?.title == "Hades" }; assertTrue("${net.asked}", net.asked.isEmpty())
        meanwhile { app.settings.setBanner(null) }
    }

    @Test fun `games from Xbox can be taken out again in one go`() {
        val server = FakeRawg(); app.linksUrl = server.url
        server.routes["/player/titleHistory"] = """{"xuid":"99","titles":[{"titleId":"1","name":"Halo Infinite","type":"Game","titleHistory":{"lastTimePlayed":"2026-05-01T20:00:00Z"}}]}"""
        server.routes["/player/stats"] = """{"statlistscollection":[{"stats":[{"name":"MinutesPlayed","titleid":"1","value":"754"}]}]}"""
        open(full = false, before = { meanwhile { app.settings.setXbox("key", "99") } }) {
            ui.atHome(); shoot("empty-home-36"); ui.onNodeWithText("Add a game").performClick(); waitFor("Search by title"); ui.onNodeWithText("Import").performClick(); waitFor("From Xbox"); ui.onNodeWithText("From Xbox").performClick(); waitFor("Halo Infinite"); ui.onNodeWithText("Last played May 1", substring = true).assertExists(); ui.onNode(hasText("Halo Infinite") and hasClickAction()).press(ui); ui.onNodeWithText("Add 1 game").performClick()
            until("added") { meanwhile { app.library.all() }.singleOrNull()?.minutes == 754 }; waitFor("1 game added"); ui.onNodeWithText("Undo").performClick(); until("undone") { meanwhile { app.library.all() }.isEmpty() }
        }
        server.stop()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun `a score can be given with the keyboard`() = open {
        ui.toLibrary(); ui.cover("Celeste").performClick(); waitFor("More options"); ui.rescore()
        val bar = ui.onNode(hasContentDescription("Your rating") and SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)); bar.performScrollTo(); bar.requestFocus()
        fun now() = (bar.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo].current * 10).let(Math::round)
        bar.performKeyInput { pressKey(androidx.compose.ui.input.key.Key.Seven) }; until("seven") { now() == 70 }
        bar.performKeyInput { pressKey(androidx.compose.ui.input.key.Key.DirectionRight) }; until("a half more") { now() == 75 }
    }

    @Test fun `only Backlit itself can ask for a timer or a page`() {
        val id = meanwhile { app.library.replaceAll(app.sampleLibrary()); app.settings.setWelcomed(true); app.settings.setTab(""); app.library.all().first { it.game.shelf == Shelf.PLAYING }.game.id }
        fun ask(extra: (Intent) -> Unit) = Intent(app, MainActivity::class.java).also(extra)
        ActivityScenario.launch<MainActivity>(ask { it.putExtra(MainActivity.TIME, id) }).use { ui.atHome(); assertNull(saved().timer) }
        ActivityScenario.launch<MainActivity>(ask { it.putExtra(MainActivity.RECAP, "not a month") }).use { ui.atHome() }
        ActivityScenario.launch<MainActivity>(ask { it.putExtra(MainActivity.TIME, id).putExtra("app.backlit.INSIDE", "guess") }).use { ui.atHome(); assertNull(saved().timer) }
        ActivityScenario.launch<MainActivity>(Inside.own(app, ask { it.putExtra(MainActivity.TIME, id) })).use { until("timing") { saved().timer?.gameId == id } }
        assertTrue(Shortcuts.make(app, meanwhile { app.library.all() }.filter { it.game.shelf == Shelf.PLAYING }, emptyList()).all { Inside.owns(app, it.intent!!) })
        meanwhile { PlayTimer.clear(app) }
    }

    @Test fun `every screen of a large library is worked out once`() = open(full = false, before = { meanwhile { large().forEach { e -> app.database.library().insert(e.game); e.playthroughs.forEach { p -> app.database.library().insert(p.playthrough); p.sessions.forEach { app.database.library().insert(it) } } } } }) {
        tab("Profile"); waitFor("Search your notes"); waitFor("Statistics"); shoot("large-profile")
        ui.onNode(hasText("Statistics") and hasClickAction()).press(ui); waitFor("Recap"); ui.onNode(hasText("Habits") and hasClickAction()).press(ui); waitFor("is your day"); shoot("large-habits")
    }
}

/** 1,500 games with twelve sessions each. */
private fun large(): List<GameEntry> { val today = LocalDate.now().toEpochDay(); return (1L..1500L).map { i ->
    GameEntry(Game(id = i, title = "Game $i", shelf = Shelf.entries[(i % 5).toInt()], tenths = if (i % 3 == 0L) (40 + i % 60).toInt() else null, genres = "Action, Indie", touchedAt = i, aboutAskedAt = 1, igdbAskedAt = 1, seriesAskedAt = 1),
        listOf(PlaythroughWithSessions(Playthrough(id = i, gameId = i, platform = "PC", startedOn = today - i, startingMinutes = 100), (1L..12L).map { Logged(i * 100 + it, i, today - (i * 3 + it * 7) % 1400, 45, "") })))
} }

@RunWith(AndroidJUnit4::class)
class New36WorkTest {
    private val app = ApplicationProvider.getApplicationContext<TestApp>()

    /** Answers that come in one after the other while a large library fills in. */
    @Test fun `many changes in a row reach the screens together`() = runBlocking<Unit> {
        app.library.replaceAll(large().map { it.copy(playthroughs = emptyList()) }); val ids = app.library.all().map { it.game.id }
        var seen = 0; var last: List<GameEntry> = emptyList(); val reading = launch(kotlinx.coroutines.Dispatchers.Default) { app.library.entries.collect { seen++; last = it } }
        kotlinx.coroutines.withTimeout(10_000) { while (seen == 0) kotlinx.coroutines.delay(5) }; kotlinx.coroutines.delay(250); val from = seen; val before = last
        ids.take(60).forEach { app.library.setLiked(it, 90); kotlinx.coroutines.delay(5) }
        kotlinx.coroutines.withTimeout(10_000) { while (last.count { it.game.liked == 90 } < 60) kotlinx.coroutines.delay(5) }
        assertTrue("60 answers, ${seen - from} readings", seen - from in 1..20)
        val same = before.associateBy { it.game.id }; assertEquals("Only what changed is new", 60, last.count { same[it.game.id] !== it }); reading.cancelAndJoin()
    }

    @Test fun `what was worked out is asked for once`() {
        val worked = Worked(); val all = large(); assertNull(worked.of<String>("diary", listOf(all))); worked.keep("diary", listOf(all), "done")
        assertEquals("done", worked.of<String>("diary", listOf(all))); assertNull(worked.of<String>("diary", listOf(all.drop(1)))); assertEquals("Shown until the new one is there", "done", worked.latest<String>("diary"))
    }

    @Test fun `a like does not sort the feed again`() {
        val posts = (1..300).map { Post("at://did:plc:a/x/$it", "c", "did:plc:a", it * 1000L, Kind.STARTED, "Game $it") }
        val state = SocialState(Known(me = "did:plc:me", follows = setOf("did:plc:a"), posts = mapOf("did:plc:a" to posts), everyone = false)); val feed = state.feed; assertEquals(300, feed.size)
        assertSame(feed, state.copy(busy = true).feed); assertSame(feed, state.copy(known = state.known.copy(readAt = 5)).feed)
        assertEquals("Someone left", 0, state.copy(known = state.known.copy(follows = emptySet())).feed.size); assertEquals(299, state.copy(known = state.known.copy(posts = mapOf("did:plc:a" to posts.drop(1)))).feed.size)
        assertEquals(0, state.copy(known = state.known.copy(muted = setOf("did:plc:a"))).feed.size)
    }

    @Test fun `filling in stops when nobody is there to see it`() = runBlocking<Unit> {
        val server = FakeRawg(); app.storesUrl = server.url; listOf("A", "B", "C").forEach { app.library.add(Game(title = it, steamAppId = it[0].code.toLong())) }
        app.looks = { false }; app.lookups.fillAll(0); assertTrue(app.library.all().all { it.game.aboutAskedAt == 0L }); app.looks = null; assertFalse("Out of sight", app.mayLook()); app.daily = true
        org.robolectric.Shadows.shadowOf(app.getSystemService(android.net.ConnectivityManager::class.java)).setActiveNetworkInfo(null); app.daily = false; app.looks = { true }; server.stop()
    }

    @Test fun `the room rests a minute after the last touch, and wakes with the next`() = runBlocking<Unit> {
        var now = 0L; val clock = RoomClock { now }; assertFalse(clock.resting); assertTrue(clock.left in 59_000..60_001)
        now = RoomClock.REST + 1; assertTrue(clock.resting); var awake = false; val waiting = launch { clock.woken(); awake = true }; kotlinx.coroutines.delay(50); assertFalse(awake); clock.touch(); waiting.join(); assertTrue(awake)
    }

    @Test fun `what a service counted and the log lacks`() {
        val today = 20_000L
        fun entry(steam: Int, logged: Int, off: Boolean = false) = GameEntry(Game(id = 1, title = "A", steamAppId = 4, steamMinutes = steam, steamOff = off), listOf(PlaythroughWithSessions(Playthrough(id = 1, gameId = 1, platform = "PC"), listOf(Logged(1, 1, today, logged, "")))))
        val linked = Preferences(steamId = "7", steamKey = "k"); assertEquals(120, entry(300, 180).gap(linked)?.minutes); assertNull("Rounding", entry(183, 180).gap(linked)); assertNull(entry(300, 180, off = true).gap(linked)); assertNull("Nothing counts it", entry(300, 180).gap(Preferences()))
    }

    @Test fun `a banner survives being put away, and nonsense is none`() {
        assertNull(BannerArt.of("{")); assertNull(BannerArt.of("")); assertEquals(BannerArt("A", "https://x/y.jpg"), BannerArt.of("""{"title":"A","picture":"https://x/y.jpg"}"""))
        val gone = BannerArt("A", "gone.jpg").art(app.covers, Game(title = "A", coverUrl = "https://x/c.jpg")); assertFalse("The game steps in", gone.scenes.any { it is java.io.File }); assertTrue(gone.covers.isNotEmpty() || gone.scenes.isNotEmpty())
    }
}
