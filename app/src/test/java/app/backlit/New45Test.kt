package app.backlit

import android.app.NotificationManager
import android.content.Context
import android.os.PowerManager
import androidx.compose.ui.test.*
import app.backlit.data.*
import app.backlit.data.Session
import app.backlit.social.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/** What came with 4.5: votes, taste, news of replies, fewer extras for someone new. */
class New45Test : SocialScreens(Look.DARK) {
    private fun people() = app.social.state.value
    private fun read() = ui.waitUntil(PATIENCE) { ui.waitForIdle(); people().known.readAt > 0 }
    private fun stored(kind: String) = net.records[net.me].orEmpty().filterKeys { it.startsWith("$kind/") }.values.toList()

    @Test fun `a vote is read from its record, and what is no vote is not one`() {
        val draft = Draft(Kind.VOTE, "", games = listOf(Listed("Hades", 2020) to null, Listed("Tunic", 2022) to null))
        val record = recordOf(draft, "x.share", null, emptyList(), null, 0, true)
        assertFalse("It is about no game", "about" in record); assertTrue(record.toString(), "\"vote\"" in record.toString())
        assertEquals(1, choiceIn("backlit:choice/1")); listOf("backlit:choice/4", "backlit:choice/-1", "backlit:score/1", "").forEach { assertNull(it, choiceIn(it)) }
    }

    @Test fun `votes are counted once per person, and the user's own can change`() {
        lateinit var ask: String
        open(before = {
            net.neighbourhood(); net.joined(); val jonas = net.did("Jonas"); val noor = net.did("Noor")
            ask = net.ask(net.did("Mira"), 1, "Tunic" to "tunic", "Outer Wilds" to "outer-wilds", "Hades" to "hades"); net.like(jonas, ask, 1); net.like(noor, ask, 1); net.like(net.did("Ada"), ask, 7)
        }) {
            toFeed(); waitFor("asks what to play next"); shoot("vote")
            val post = people().known.posts.values.flatten().first { it.kind == Kind.VOTE }
            assertEquals(listOf(0, 2, 0), people().votes(post)); ui.onAllNodesWithText("2 votes").assertCountEquals(0)
            ui.onNode(hasText("Hades") and isSelectable()).press(ui); waitFor("3 votes"); ui.waitForIdle(); shoot("vote-given")
            assertEquals(listOf(0, 2, 1), people().votes(post)); ui.waitUntil(PATIENCE) { stored(net.client.like).any { "backlit:choice/2" in it.toString() } }
            ui.onNode(hasText("Tunic") and isSelectable()).press(ui); ui.waitUntil(PATIENCE) { ui.waitForIdle(); people().votes(post) == listOf(1, 2, 0) }
            ui.waitUntil(PATIENCE) { stored(net.client.like).count { "choice" in it.toString() } == 1 && stored(net.client.like).any { "backlit:choice/0" in it.toString() } }
            ui.onNode(hasText("Tunic") and isSelectable()).press(ui); ui.waitUntil(PATIENCE) { ui.waitForIdle(); people().votes(post) == listOf(0, 2, 0) }
            ui.waitUntil(PATIENCE) { stored(net.client.like).none { "choice" in it.toString() } }
            ui.onNodeWithText("What should I play next?").press(ui); waitFor("Add comment..."); ui.waitForIdle(); shoot("vote-page")
        }
    }

    @Test fun `asking others what to play`() = open(before = { net.neighbourhood(); net.joined() }) {
        meanwhile { listOf("Hades II", "Inside").forEach { app.library.add(Game(title = it), "PC") } }
        val count = meanwhile { app.library.all() }.count { it.game.shelf == Shelf.BACKLOG && it.game.parentId == null }; ui.atHome(); tab("Library"); waitFor("Find in your library"); ui.bar("Backlog $count"); ui.onNodeWithText("Backlog $count").performClick()
        waitFor("What to play next"); ui.onNode(hasText("What to play next") and hasClickAction()).press(ui); waitFor("Play this"); waitFor("Ask others"); ui.onNodeWithText("Ask others").press(ui)
        waitFor("What should I play next?"); ui.waitForIdle(); shoot("ask-others"); ui.onNode(hasText("Share") and hasClickAction()).performScrollTo().press(ui)
        ui.waitUntil(PATIENCE) { ui.waitForIdle(); stored(net.client.share).any { "\"vote\"" in it.toString() } }
        ui.waitUntil(PATIENCE) { ui.waitForIdle(); people().known.posts[net.me].orEmpty().any { it.kind == Kind.VOTE } }; val post = people().known.posts[net.me]!!.first { it.kind == Kind.VOTE }; assertTrue(post.games.size in 2..4); assertTrue("Its author sees the count", people().votes(post).all { it == 0 })
    }

    @Test fun `reviews by people with the same taste come first`() = open(before = {
        net.neighbourhood(); net.joined(); val far = net.person("Farah"); val near = net.person("Nadia")
        val mine = meanwhile { app.library.all() }.filter { it.game.tenths != null }.map { it.game.title to it.game.tenths!! }.take(4)
        mine.forEachIndexed { i, (title, score) -> net.rate(near, title, score, 200 + i); net.rate(far, title, 101 - score.coerceAtMost(100), 200 + i) }
        net.rate(far, "Celeste", 20, 3, text = "Not for me at all."); net.rate(near, "Celeste", 95, 40, text = "The climb of a lifetime.")
    }) {
        read(); tab("Library"); waitFor("Find in your library"); ui.cover("Celeste").performClick(); waitFor("More options")
        ui.waitUntil(PATIENCE) { ui.waitForIdle(); people().tastes.isNotEmpty() }
        ui.onNode(hasText("Reviews", substring = true) and isSelectable()).performScrollTo().press(ui); waitFor("% alike")
        ui.onAllNodesWithText("% alike", substring = true).onFirst().performScrollTo(); ui.waitForIdle(); shoot("reviews-alike")
    }

    @Test fun `what others did is told once a day, quietly, and not what was seen`() = open(before = {
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS); net.neighbourhood(); net.joined()
    }) {
        ui.atHome(); read(); val notes = shadowOf(app.getSystemService(NotificationManager::class.java))
        meanwhile { app.social.looked(); app.settings.setRepliesTold(0); Reminder.replies(app) }; assertEquals("Seen", 0, notes.size())
        val mine = net.share(net.me, "Hades", 1); meanwhile { app.social.refresh() }
        net.say(net.did("Mira"), mine, "Which weapon first?", 0); net.like(net.did("Jonas"), mine)
        // The app looks at most every few minutes, so the day in between is skipped here.
        meanwhile { app.social.refresh(true); Reminder.replies(app) }
        val note = notes.allNotifications.single { it.channelId == "replies" }
        assertEquals("Mira commented on your post about Hades", note.extras.getString("android.title")); assertEquals("And 1 more", note.extras.getString("android.text"))
        assertEquals(NotificationManager.IMPORTANCE_LOW, app.getSystemService(NotificationManager::class.java).getNotificationChannel("replies").importance)
        assertTrue(shadowOf(note.contentIntent).savedIntent.getBooleanExtra(MainActivity.ACTIVITY, false))
        app.getSystemService(NotificationManager::class.java).cancelAll(); meanwhile { Reminder.replies(app) }; assertEquals("Once", 0, notes.size())
        meanwhile { app.settings.setReplies(false); app.settings.setRepliesTold(0); Reminder.replies(app) }; assertEquals("Turned off", 0, notes.size())
        tab("Community"); ui.onNode(hasContentDescription("Activity", substring = true)).press(ui); waitFor("Tell me about replies and likes"); shoot("activity-offer")
        ui.onNodeWithText("Tell me about replies and likes").press(ui); ui.waitUntil(PATIENCE) { ui.waitForIdle(); meanwhile { app.settings.values.first() }.replies }
    }

    @Test fun `only someone new starts with fewer extras`() {
        fun hidden() = meanwhile { app.settings.values.first() }.hidden
        meanwhile { app.settings.asNew(); app.settings.greet(new = true) }; assertEquals(Extra.LATER, hidden())
        assertTrue("Not in the look that other phones take over", meanwhile { "hidden" !in app.settings.look.first() })
        meanwhile { app.settings.setShown(Extra.QUIET, true) }; assertEquals("One turned on leaves the rest", Extra.LATER - Extra.QUIET, hidden())
    }

    @Test fun `whoever used it before keeps everything`() {
        fun hidden() = meanwhile { app.settings.values.first() }.hidden
        meanwhile { app.settings.asNew(); app.settings.setWelcomed(true); app.settings.greet(new = true) }; assertEquals(emptySet<Extra>(), hidden())
        meanwhile { app.settings.asNew(); app.settings.greet(new = false) }; assertEquals(emptySet<Extra>(), hidden())
        meanwhile { app.settings.asNew(); app.settings.greet(new = true); app.settings.knownBefore() }; assertEquals("A library came back", emptySet<Extra>(), hidden())
    }

    @Test fun `the app goes on while the battery saver comes on`() {
        val power = shadowOf(app.getSystemService(Context.POWER_SERVICE) as PowerManager)
        open { ui.atHome(); power.setIsPowerSaveMode(true); app.sendBroadcast(android.content.Intent(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)); shadowOf(android.os.Looper.getMainLooper()).idle(); ui.waitForIdle(); tab("Library"); waitFor("Find in your library"); power.setIsPowerSaveMode(false) }
    }

    @Test fun `what the web app writes is read as it was meant`() {
        val e = Kept.entry(kotlinx.serialization.json.Json.parseToJsonElement("""{"$'type":"x.game","game":{"title":"Celeste","year":2018,"genres":"Platform, Indie","steamAppId":504230,"shelf":"FINISHED","tenths":92,"ratedOn":20818,"touchedAt":1798700000000,"progress":100,"lists":"Cozy|Hard ones","later":7},
            "playthroughs":[{"startedOn":20810,"endedOn":20818,"state":"FINISHED","sessions":[{"playedOn":20817,"minutes":150,"note":"Summit","feel":"GREAT"}]},{"platform":"PC","startedOn":20818,"sessions":[]}],"opinions":[{"tenths":80,"changedOn":20818}],"someday":{"a":1}}""".replace("$'type", "\u0024type")) as kotlinx.serialization.json.JsonObject)!!
        assertEquals(Shelf.FINISHED, e.game.shelf); assertEquals(92, e.game.tenths); assertEquals("Cozy|Hard ones", e.game.lists); assertEquals(150, e.minutes)
        assertEquals(listOf(PlayState.FINISHED, PlayState.IN_PROGRESS), e.playthroughs.map { it.playthrough.state }); // It is where the game is in the store. Nobody has read its hours there, so Steam does not count them.
        assertEquals(504230L, e.game.priceId); assertNull(e.game.steamAppId)
    }

    @Test fun `goals, the order and copies set on the web are read as they were meant`() {
        fun json(text: String) = kotlinx.serialization.json.Json.parseToJsonElement(text) as kotlinx.serialization.json.JsonObject
        val rest = Kept.restOf(json("""{"look":{"goal":4},"challenges":[{"kind":"SHORT","year":2027,"bound":10,"target":3},{"kind":"GENRES","year":2027,"target":2}],"subscriptions":[{"service":"GAME_PASS","price":1199,"since":20000}]}"""))
        assertEquals(listOf(Triple(ChallengeKind.SHORT, 3, 10), Triple(ChallengeKind.GENRES, 2, 0)), rest.challenges.map { Triple(it.kind, it.target, it.bound) }); assertEquals(setOf(2027), rest.challenges.map { it.year }.toSet())
        assertTrue("What an older version wrote is not carried on", "subscriptions" !in Kept.carriedRest(json("{}"), json("""{"subscriptions":[1],"later":2}""")).also { assertTrue("later" in it) })
        val e = Kept.entry(json("""{"game":{"title":"Hades","upNext":0,"service":"PS_PLUS","toStory":1380,"lengthSet":true,"ownership":"SUBSCRIPTION","typicalHours":20,"shelf":"BACKLOG"},"playthroughs":[{"state":"FINISHED","platform":"Nintendo Switch","startedOn":20419,"endedOn":20440,"startingMinutes":300,"sessions":[]}]}"""))!!
        assertEquals(listOf<Any?>(0, Ownership.SUBSCRIPTION, Service.PS_PLUS, true, 20), with(e.game) { listOf(upNext, ownership, service, lengthSet, typicalHours) })
        with(e.playthroughs.single().playthrough) { assertEquals(listOf<Any?>("Nintendo Switch", 20_419L, 20_440L, 300), listOf<Any?>(platform, startedOn, endedOn, startingMinutes)) }
    }

    @Test fun `in January the statistics open on the year before until something is in the new one`() {
        fun played(vararg days: String) = listOf(GameEntry(Game(id = 1, title = "Hades"), listOf(PlaythroughWithSessions(Playthrough(1, 1, "PC"), days.mapIndexed { i, d -> Session(i + 1L, 1, java.time.LocalDate.parse(d).toEpochDay(), 60) }))))
        val on = java.time.LocalDate.parse("2027-01-01")
        assertEquals(2026, YearReview.latest(played("2026-03-02", "2024-01-01"), on)); assertEquals(2027, YearReview.latest(played("2026-03-02", "2027-01-01"), on)); assertEquals(2027, YearReview.latest(emptyList(), on))
    }
}
