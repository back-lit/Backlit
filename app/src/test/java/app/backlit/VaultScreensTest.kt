package app.backlit

import androidx.compose.ui.test.*
import app.backlit.data.*
import app.backlit.social.*
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

/** Asked for by the owner: as streamlined as possible, and no backups or files to think of for whoever has an account. */
class VaultScreensTest : SocialScreens(Look.DARK) {
    private val copy get() = app.vault.state.value
    private fun until(what: String, ok: () -> Boolean) = try { ui.waitUntil(12_000) { ui.waitForIdle(); renew(); ok() } } catch (e: Throwable) { throw AssertionError("$what: $copy ${app.social.state.value.trouble} ${net.asked.takeLast(6)}", e) }
    private fun all() = meanwhile { app.library.all() }
    private val model get() = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).single().let { androidx.lifecycle.ViewModelProvider(it as MainActivity)[BacklitViewModel::class.java] }
    private fun find(what: String) { ui.onNodeWithContentDescription("Settings").performClick(); waitFor("Search settings"); ui.onNode(hasSetTextAction()).performTextReplacement(what); ui.waitForIdle() }

    /** What this phone would have put there. */
    private fun kept(vararg titles: String) {
        net.rooms[net.shelf] = 1
        titles.forEachIndexed { i, title -> net.put("${net.shelf}/${net.me}", net.client.game, "k$i", Kept.record(GameEntry(Game(title = title, shelf = Shelf.FINISHED, tenths = 80 + i), emptyList())) { null }) }
    }

    @Test fun `signing in on an empty phone brings the library and ends the tour`() {
        open(full = false, welcomed = false, before = { net.neighbourhood(); app.netUrl = net.url; kept("Celeste", "Hades", "Tunic") }) {
            waitFor("Your Bluesky account"); ui.onNodeWithText("Your Bluesky account").performScrollTo(); shoot("vault-tour")
            ui.onNodeWithText("Your Bluesky account").press(ui); waitFor("Your library comes with you"); shoot("vault-join")
            model.social.arrive(android.net.Uri.parse("app://back?" + net.pending()))
            until("home") { all().size == 3 && ui.onAllNodesWithText("3 games are back").fetchSemanticsNodes().isNotEmpty() }
            ui.atHome(); shoot("vault-back"); assertTrue(copy.safe); assertFalse(app.social.state.value.known.returning)
            assertTrue("Nothing became a post", net.records[net.me].orEmpty().keys.none { "share" in it })
        }
    }

    @Test fun `with an account there is no backup to think of, and without one there is`() {
        joined {
            until("saved") { copy.safe }; assertEquals(all().size, net.games().size)
            find("backup"); waitFor("In your account"); ui.onAllNodesWithText("Export and import").assertCountEquals(0); ui.onAllNodesWithText("Backup").assertCountEquals(0)
            ui.onNodeWithText("Your library").performClick(); waitFor("Other people can\u2019t see it"); shoot("vault-settings")
            runBlocking { app.social.leave(false) }; until("offline") { !copy.on }; waitFor("Export and import"); waitFor("Backup"); ui.onAllNodesWithText("Your library").assertCountEquals(0)
        }
    }

    @Test fun `a change reaches the account by itself, and deleting the account's side leaves the phone alone`() = joined {
        until("saved") { copy.safe }; val id = all().first { it.game.title == "Tunic" }.game.id
        meanwhile { app.library.rate(id, 73) }; until("sent") { net.games().any { it["game"]!!.jsonObject["tenths"]?.jsonPrimitive?.int == 73 } }
        val before = all().size; model.social.leave(true) {}; until("left") { !app.social.state.value.joined }; assertTrue(net.kept().isEmpty()); assertFalse(net.rooms.containsKey(net.shelf)); assertEquals(before, all().size)
        assertFalse(File(app.filesDir, "vault/owner").exists())
    }

    @Test fun `who signed in before is asked once, and never about a backup`() {
        val old = net.client.scope(true).split(" ").filter { net.client.library !in it }.joinToString(" ")
        fun start(block: () -> Unit) = open(before = { net.neighbourhood(); net.joined(scope = old); meanwhile { app.settings.setKeepAsked(false) } }, block = block)
        start {
            ui.atHome(); waitFor("Keep your library in your account"); shoot("vault-ask"); assertTrue(net.asked.none { net.client.library in java.net.URLDecoder.decode(it, "UTF-8") })
            ui.onNodeWithText("Not now").press(ui); until("asked") { ui.onAllNodesWithText("Keep your library in your account").fetchSemanticsNodes().isEmpty() }
            find("new phone"); waitFor("Only on this phone"); ui.onNodeWithText("Your library").performClick(); waitFor("Keep it in"); shoot("vault-later"); waitFor("Export and import")
        }
    }

    @Test fun `the library of another account waits for an answer`() = open(before = { net.neighbourhood(); net.joined(); File(app.filesDir, "vault").apply { mkdirs() }.resolve("owner").writeText("did:plc:another") }) {
        ui.atHome(); waitFor("Add this library to"); shoot("vault-stranger"); assertTrue(net.games().isEmpty())
        ui.onNodeWithText("Add it").press(ui); until("added") { copy.safe && net.games().size == all().size }; ui.onAllNodesWithText("Add this library to", substring = true).assertCountEquals(0)
    }

    @Test fun `home can be pulled down without an account`() = open {
        ui.atHome(); assertFalse(model.pulling.value); val seen = java.util.concurrent.atomic.AtomicInteger()
        model.let { m -> kotlin.concurrent.thread(isDaemon = true) { runBlocking { m.pulling.collect { if (it) seen.incrementAndGet() } } } }; Thread.sleep(100)
        ui.onRoot().performTouchInput { swipeDown(centerY * .6f, centerY * 1.8f, 600) }; ui.waitUntil(5_000) { ui.waitForIdle(); seen.get() > 0 && !model.pulling.value }
    }
}
