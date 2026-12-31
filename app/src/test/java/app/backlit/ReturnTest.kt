package app.backlit

import androidx.compose.ui.test.*
import app.backlit.data.*
import app.backlit.social.*
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

/** Asked for by the owner: nothing is lost by signing out, or by coming back on an empty phone. */
class ReturnTest : SocialRenders(Look.DARK) {
    private val state get() = app.social.state.value
    private val known get() = state.known
    private fun own() = net.records[net.me].orEmpty().filterKeys { it.startsWith(net.client.share + "/") }
    private fun friends() = net.records["${net.room(net.me)}/${net.me}"].orEmpty()
    private fun until(what: String, ok: () -> Boolean) = try { ui.waitUntil(9_000) { ui.waitForIdle(); renew(); ok() } } catch (e: Throwable) { throw AssertionError("$what: ${own().keys} owed ${known.owed} due ${known.due} ${state.trouble}", e) }
    private fun quiet() = repeat(12) { Thread.sleep(50); ui.waitForIdle(); renew() }
    private fun all() = meanwhile { app.library.all() }
    private fun game(title: String) = all().single { it.game.title == title }
    private fun arrive() = runBlocking { app.social.arrive(net.pending(), "") }
    private val model get() = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).single().let { androidx.lifecycle.ViewModelProvider(it as MainActivity)[BacklitViewModel::class.java] }.social
    private fun fresh(block: () -> Unit) = open(before = { net.neighbourhood(); app.netUrl = net.url }, full = false, block = block)

    @Test fun `signing out and in again brings back every post and every choice`() = joined {
        net.rate(net.me, "Celeste", 92, 50, "Kind"); net.share(net.me, "Hades", 30, friends = true); until("read") { runBlocking { app.social.refresh(true) }; known.posts[net.me].orEmpty().size == 2 }
        val list = known.posts.getValue(net.did("Jonas")).first { it.kind == Kind.LIST }
        runBlocking { with(app.social) { block(net.did("Teo")); mute(net.did("Noor"), true); muteGame("Balatro", true); save(list, true); setEveryone(false); setRates(Seen.FRIENDS); setAudience(Audience.BLUESKY) } }
        val before = known
        runBlocking { app.social.leave(false) }; assertFalse(state.joined); assertTrue(known.blocked.isEmpty())
        assertFalse("Nothing that signs in stays", File(app.filesDir, "social").exists()); assertTrue(File(app.filesDir, "accounts").walk().filter { it.isFile }.none { "access" in it.readText() || "refresh" in it.readText() })
        arrive(); until("back") { state.signedIn && !state.busy && known.posts[net.me].orEmpty().size == 2 }
        assertEquals(setOf("Celeste", "Hades"), known.posts[net.me]!!.map { it.title }.toSet())
        fun chosen(k: Known) = listOf(k.blocked, k.muted, k.mutedGames, k.saved.map { it.uri }, k.everyone, k.rates, k.audience)
        assertEquals(chosen(before), chosen(known)); assertTrue(net.did("Teo") in known.blocked); assertEquals(1, known.saved.size)
        // Whoever deletes what they shared leaves nothing behind.
        runBlocking { app.social.leave(true) }; assertTrue(File(app.filesDir, "accounts").listFiles().orEmpty().isEmpty()); assertTrue(own().isEmpty())
    }

    @Test fun `signing in while the last account is still being read reads the new one`() = joined {
        until("first") { known.readAt > 0 && !state.busy }; net.share(net.me, "Tunic", 2)
        app.social.let { s -> kotlin.concurrent.thread { runBlocking { s.refresh(true) } } }
        runBlocking { app.social.leave(false) }; arrive(); assertTrue(known.posts[net.me].orEmpty().any { it.title == "Tunic" })
    }

    @Test fun `an empty phone gets its games back from the posts, and nothing online moves`() {
        fresh {
            net.rate(net.me, "Celeste", 92, 50, "Hard, but kind", minutes = 1260); net.share(net.me, "Hades", 30, "wished", friends = true); net.share(net.me, "Balatro", 20, "started", minutes = 300, platform = "Android")
            net.rate(net.me, "Tunic", 81, 40); net.share(net.me, "Celeste", 10, "started"); net.share(net.me, "A list", 5, "list", games = listOf("Fez" to null))
            meanwhile { app.library.add(Game(title = "TUNIC", shelf = Shelf.BACKLOG)) }
            val online = net.records.mapValues { it.value.toMap() }.filterKeys { net.me in it }
            arrive(); tab("Profile"); waitFor("3 games and 1 score from your posts"); shoot("profile-back")
            ui.onNodeWithText("Bring back").press(ui); until("brought back") { all().size == 4 }
            with(game("Celeste")) { assertEquals(listOf<Any?>(92, "Hard, but kind", Shelf.PLAYING, 1260), listOf(game.tenths, game.review, game.shelf, minutes)); assertNull(game.steamAppId) }
            assertEquals(Shelf.WISHLIST to 0, game("Hades").let { it.game.shelf to it.playthroughs.size }); assertEquals(Shelf.PLAYING to 300, game("Balatro").let { it.game.shelf to it.minutes })
            assertEquals(81 to Shelf.FINISHED, game("TUNIC").game.let { it.tenths to it.shelf })
            quiet(); assertEquals("What is online stays as it was", online.getValue(net.me).filterKeys { "share" in it }, own()); assertTrue(known.owed.isEmpty())
            assertFalse(known.returning); ui.onAllNodesWithText("Bring back").assertCountEquals(0)
            // Steam comes later and starts from the hours that are here.
            meanwhile { app.library.syncSteam(listOf(SteamGame(9, "Celeste", 1300))) }; assertEquals(1260, game("Celeste").minutes)
            meanwhile { app.library.syncSteam(listOf(SteamGame(9, "Celeste", 1330, 30, System.currentTimeMillis() / 1000))) }; assertEquals(1290, game("Celeste").minutes)
        }
    }

    @Test fun `whoever has it all is not asked`() {
        fresh { net.rate(net.me, "Celeste", 92, 50); meanwhile { app.library.add(Game(title = "Celeste", tenths = 90, shelf = Shelf.FINISHED)) }; arrive(); model.refresh(true); until("settled") { !known.returning } }
    }

    @Test fun `no is an answer`() = fresh {
        meanwhile { app.library.add(Game(title = "Sable", shelf = Shelf.BACKLOG)) }
        net.rate(net.me, "Hades", 80, 40); arrive(); model.refresh(true); tab("Profile"); waitFor("1 game from your posts"); ui.onNodeWithText("Not now").press(ui)
        until("told") { !known.returning }; ui.onAllNodesWithText("Bring back").assertCountEquals(0); assertEquals(1, all().size)
    }

    /** Asked for by the owner: nothing to press. */
    @Test fun `into an empty library everything comes back by itself, and can be undone`() = fresh {
        net.rate(net.me, "Celeste", 92, 50); net.share(net.me, "Hades", 30, "wished"); model.arrive(android.net.Uri.parse("app://back?" + net.pending()))
        until("back") { all().size == 2 && !known.returning }; waitFor("2 games brought back"); ui.onAllNodesWithText("Bring back").assertCountEquals(0)
        ui.onNodeWithText("Undo").performClick(); until("undone") { all().isEmpty() }
    }

    @Test fun `a game that was added again keeps what was shared about it`() = joined {
        net.rate(net.me, "Citizen Sleeper", 88, 90, "Stayed with me"); net.rate(net.me, "Sable", 70, 80); until("read") { runBlocking { app.social.refresh(true) }; known.posts[net.me].orEmpty().size == 2 }
        val (sleeper, sable) = meanwhile { app.library.add(Game(title = "Citizen Sleeper", shelf = Shelf.BACKLOG)) to app.library.add(Game(title = "Sable", shelf = Shelf.BACKLOG)) }; quiet()
        meanwhile { app.library.moveTo(sleeper, Shelf.PLAYING) }; quiet(); meanwhile { app.library.moveTo(sable, Shelf.WISHLIST) }; quiet()
        assertEquals("Moving it takes nothing back", 2, own().size); assertTrue(known.owed.isEmpty())
        // A new score keeps the old words, here and there.
        meanwhile { app.library.rate(sleeper, 95) }; until("rated") { own().values.any { it["score"].toString() == "95" } }
        assertEquals("Stayed with me", game("Citizen Sleeper").game.review); assertTrue(own().values.any { it["score"].toString() == "95" && "Stayed with me" in it.toString() })
        // Only what the user takes away here goes away there.
        meanwhile { app.library.review(sleeper, "") }; until("words gone") { own().values.none { "Stayed with me" in it.toString() } }
        meanwhile { app.library.rate(sleeper, null) }; until("gone") { own().size == 1 }
    }

    @Test fun `what changes as the last change is crossed off still goes out`() = joined {
        net.rate(net.me, "Sable", 70, 80); until("read") { runBlocking { app.social.refresh(true) }; known.posts[net.me].orEmpty().size == 1 }
        val id = meanwhile { app.library.add(Game(title = "Sable", tenths = 70, shelf = Shelf.FINISHED)) }; quiet()
        // Nothing gets through, so it stays owed after the one try.
        net.refuse = "Record" to 503; meanwhile { app.library.rate(id, 75) }; until("owed") { id in known.owed }
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(4)); quiet(); quiet()
        net.refuse = null; quiet(); assertTrue("Waits for a reason to try again", id in known.owed)
        // Both before the app gets to look, as when a change comes in the very moment the last one is crossed off.
        kotlin.concurrent.thread { app.social.paid(id); app.social.owe(mapOf(id to false)) }.join()
        until("sent") { known.owed.isEmpty() && own().values.any { it["score"].toString() == "75" } }
    }

    @Test fun `opening a backup while signed in moves nothing online`() = joined {
        net.rate(net.me, "Celeste", 85, 90); until("read") { runBlocking { app.social.refresh(true) }; state.rated("Celeste") != null }; runBlocking { app.social.setRates(Seen.EVERYONE) }
        val id = game("Celeste").game.id; val other = all().first { it.game.tenths == null }.game.id
        val file = meanwhile { app.library.rate(id, 85); app.backup.write() }
        app.social.owe(mapOf(id to false)); runBlocking { app.social.block(net.did("Teo")) }
        val another = """{"format":3,"accounts":[{"me":"${net.me}","blocked":["${net.did("Ada")}"]},{"me":"${net.did("Kim")}","muted":["${net.did("Ada")}"]}],"games":[{"game":{"id":$id,"title":"Fez","tenths":60},"playthroughs":[]},{"game":{"id":$other,"title":"Celeste","tenths":10,"review":"Not mine"},"playthroughs":[]}]}"""
        meanwhile { assertEquals(2, app.backup.read(another)) }; quiet()
        assertEquals("Nothing owed to games that are gone", emptyMap<Long, Boolean>(), known.owed); assertEquals(listOf("85"), own().values.map { it["score"].toString() })
        assertEquals("What both know", setOf(net.did("Ada"), net.did("Teo")), known.blocked)
        // From here on a change is a change again.
        meanwhile { app.library.rate(other, 20) }; until("changed") { own().values.single()["score"].toString() == "20" }
        assertTrue("The file has the choices and no key", "\"blocked\"" in file && "access" !in file && "\"session\"" !in file); assertTrue(net.did("Ada") in runBlocking { app.social.kept() }.single { it.me == net.did("Kim") }.muted)
    }

    @Test fun `a rating that waits goes to whom it was meant for`() = joined {
        runBlocking { app.social.setRates(Seen.EVERYONE) }; val celeste = game("Celeste"); val hollow = game("Hollow Knight")
        until("read") { known.readAt > 0 && !state.busy }; val m = model
        net.refuse = "xrpc" to 503; m.rate(celeste, Seen.FRIENDS); until("waits") { known.due[celeste.game.id]?.to == Seen.FRIENDS }
        m.rate(hollow, Seen.EVERYONE); until("waits too") { known.due.size == 2 }; assertEquals("Read again after a restart", known.due, Json { ignoreUnknownKeys = true }.decodeFromString<Known>(File(app.filesDir, "social/known.json").readText()).due)
        net.refuse = null; m.refresh(true); until("sent") { known.owed.isEmpty() }
        assertEquals("Hollow Knight", own().values.single().getValue("game").jsonObject["title"]!!.jsonPrimitive.content); assertTrue("Celeste" in friends().values.single().toString()); assertTrue(known.due.isEmpty())
    }

    @Test fun `a title in use by another game is no new name`() = joined {
        net.rate(net.me, "Celeste", 85, 90); until("read") { runBlocking { app.social.refresh(true) }; state.rated("Celeste") != null }
        val twin = meanwhile { app.library.add(Game(title = "Celeste", shelf = Shelf.FINISHED, tenths = 60)) }; quiet()
        meanwhile { app.library.entry(twin)!!.game.let { app.library.update(it.copy(title = "Celeste Classic")) } }; quiet(); assertTrue(own().values.any { "\"title\":\"Celeste\"" in it.toString() })
    }

    @Test fun `the tour offers no backup that would take the place of a library`() = open { ui.atHome(); ui.onAllNodesWithContentDescription("Settings").onFirst().performClick(); waitFor("Take the tour again"); ui.onNode(hasText("Take the tour again")).press(ui); waitFor("Bring your games in"); waitFor("Games on this phone"); ui.onAllNodesWithText("A Backlit backup").assertCountEquals(0) }

    @Test fun `posts that cannot be read are skipped`() = joined {
        val mira = net.did("Mira"); fun odd(key: String, more: JsonObjectBuilder.() -> Unit) = net.put(mira, net.client.share, key, buildJsonObject { put("kind", "finished"); put("app", MARK); put("game", buildJsonObject { put("title", "Odd $key") }); more() })
        odd("a") { put("createdAt", "+999999999-12-31T23:59:59-18:00") }; odd("b") { put("createdAt", "-999999999-01-01T00:00:00+18:00") }; odd("c") { put("createdAt", 5); put("score", "1e999"); put("minutes", 9e300) }
        odd("d") { put("createdAt", buildJsonArray { }); put("cover", "none"); put("game", buildJsonArray { }) }; odd("e") { put("goal", 1); put("list", 2); put("kind", "goal") }
        net.put(mira, net.client.reply, "x", buildJsonObject { put("createdAt", "+999999999-12-31T23:59:59-18:00"); put("text", "Odd"); put("subject", buildJsonObject { put("uri", "at://x") }) })
        net.put(mira, net.client.profile, "self", buildJsonObject { put("page", buildJsonObject { put("goal", buildJsonArray { }); put("shelves", 3); put("favorites", "x") }) })
        net.share(mira, "Sable", 1); runBlocking { app.social.refresh(true) }; until("read") { state.postsBy(mira).any { it.title == "Sable" } }; toFeed(); shoot("odd-posts")
        for (raw in listOf("+999999999-12-31T23:59:59-18:00", "", "x", "2026-13-40T00:00:00Z")) postOf("at://a/b/c", "c", mira, buildJsonObject { put("createdAt", raw); put("kind", "finished"); put("game", buildJsonObject { put("title", "T") }) }, false, 1_000)
    }
}
