package app.backlit

import androidx.compose.ui.test.*
import app.backlit.data.Preferences
import app.backlit.data.Shelf
import app.backlit.social.Kind
import app.backlit.ui.Notice
import app.backlit.ui.noticeFor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class New34Test : SocialRenders(Look.DARK) {
    private val state get() = app.social.state.value
    private val rainy = "Rainy Sunday games"
    private fun list() = state.lists.single { it.title == rainy }

    // What's new

    @Test fun `news is told once after an update, and never to someone new`() {
        assertEquals(Notice.News, noticeFor(Preferences(), 0, false, newer = true)); assertNull(noticeFor(Preferences(), 0, false))
        assertNull(noticeFor(Preferences(newsSeen = BuildConfig.VERSION_NAME), 0, false, newer = true))
        assertEquals("Read for an older version", Notice.News, noticeFor(Preferences(newsSeen = "3.3"), 0, false, newer = true))
        assertEquals(Notice.Crashed, noticeFor(Preferences(), 0, true, newer = true)); assertEquals(Notice.News, noticeFor(Preferences(), 30, false, newer = true))
        open { ui.atHome(); ui.onAllNodesWithText("New in Backlit", substring = true).assertCountEquals(0) }
        app.updated = true
        open {
            waitFor("New in Backlit ${BuildConfig.VERSION_NAME}"); val lines = BuildConfig.NEWS.split("\n"); assertTrue("Two or three lines: $lines", lines.size in 2..3); lines.forEach { ui.onNodeWithText(it).assertExists() }; ui.mainClock.advanceTimeBy(1_000); ui.waitForIdle(); shoot("news")
            ui.onNodeWithText("OK").press(ui); ui.waitUntil(PATIENCE) { ui.waitForIdle(); ui.onAllNodesWithText("New in Backlit", substring = true).fetchSemanticsNodes().isEmpty() }
        }
        open { ui.atHome(); ui.waitForIdle(); ui.onAllNodesWithText("New in Backlit", substring = true).assertCountEquals(0) }
    }

    // Lists

    @Test fun `a list is saved, found again, and its games open`() = following {
        ui.waitUntil(PATIENCE) { state.feed.any { it.title == rainy } }; ui.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(rainy)); val uri = list().uri
        ui.onNodeWithContentDescription("Save this list").press(ui); ui.waitUntil(PATIENCE) { state.saved(uri) }; waitFor("Do not save this list"); shoot("list-saved")
        assertTrue("Nobody is told", net.records[net.me]!!.none { rainy in it.value.toString() })
        // Its author takes it down, and the copy here stays.
        net.records[net.did("Jonas")]!!.entries.removeIf { rainy in it.value.toString() }; runBlocking { app.social.refresh(force = true) }
        assertTrue(state.saved.single().title == rainy)
        tab("Profile"); waitFor("Lists"); ui.onNodeWithText("Lists").press(ui); waitFor("Saved from others"); shoot("profile-lists"); ui.onNodeWithText("Saved from others").press(ui); waitFor("Back"); waitFor("Saved"); shoot("lists")
        ui.onAllNodesWithText(rainy).onFirst().performClick(); waitFor("Add comment..."); shoot("list-page")
        ui.onNode(hasText("Citizen Sleeper") and hasClickAction()).press(ui); waitFor("Not in your library"); shoot("list-game"); ui.onAllNodesWithContentDescription("More options").assertCountEquals(0)
        ui.onNodeWithText("Add to wishlist").performClick(); ui.waitUntil(PATIENCE) { meanwhile { app.library.all() }.any { it.game.title == "Citizen Sleeper" && it.game.shelf == Shelf.WISHLIST } }
        ui.waitUntil(PATIENCE) { ui.waitForIdle(); ui.onAllNodesWithText("Not in your library").fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithContentDescription("Back").press(ui); waitFor("Add comment...")
        ui.onNode(hasText("Tunic") and hasClickAction()).press(ui); waitFor("More options"); ui.onAllNodesWithText("Not in your library").assertCountEquals(0)
    }

    @Test fun `lists stand where games are looked for`() = inTown {
        val jonas = net.did("Jonas"); val mira = net.did("Mira")
        repeat(3) { i -> net.share(mira, "Short and sweet $i", 6 + i, "list", games = listOf("Celeste" to "celeste", "Tunic" to "tunic")) }; net.like(mira, list().uri); net.like(net.did("Noor"), list().uri)
        runBlocking { app.social.refresh(force = true) }; ui.waitUntil(PATIENCE) { state.lists.size == 4 }; assertEquals("The best liked first", rainy, state.lists.first().title)
        ui.onAllNodesWithContentDescription("Add a game").onLast().performClick(); waitFor("Best rated"); ui.onNode(hasText("Lists") and isSelectable()).press(ui); ui.waitForIdle()
        ui.onNode(hasScrollToNodeAction() and hasAnyDescendant(hasText("All lists"))).performScrollToNode(hasText("All lists")); shoot("lists-found"); ui.onNodeWithText("All lists").performClick(); waitFor("Short and sweet 0")
        ui.onAllNodesWithText("Saved").assertCountEquals(0); assertEquals(jonas, state.lists.first().by)
    }

    // Mute

    @Test fun `someone muted is off Home and nowhere else`() = following {
        val mira = net.did("Mira"); waitFor("Hard, but"); assertTrue(state.feed.any { it.by == mira })
        ui.onAllNodesWithContentDescription("More options").onFirst().press(ui); waitFor("Mute Mira"); shoot("mute"); ui.onNodeWithText("Mute Mira").performClick(); waitFor("stay off Home")
        ui.waitUntil(PATIENCE) { state.everyone.none { it.by == mira } && state.following.none { it.by == mira } }; assertTrue(state.follows(mira)); assertTrue("The page still has them", state.postsBy(mira).isNotEmpty()); assertTrue(state.friendsOn("Celeste").any { it.by == mira })
        assertTrue("Nobody is told", net.sent.none { "mute" in it.second.lowercase() })
        ui.onNodeWithText("Undo").performClick(); ui.waitUntil(PATIENCE) { state.everyone.any { it.by == mira } }
        runBlocking { app.social.mute(mira, true) }; ui.waitUntil("Kept", 8_000) { java.io.File(app.filesDir, "accounts").walk().any { it.isFile && "\"muted\":[\"" in it.readText() } }
        ui.onAllNodesWithContentDescription("Settings").onFirst().press(ui); ui.waitForIdle(); ui.seek("mute"); waitFor("Muted")
        shoot("muted"); ui.onNode(clicks("Unmute Mira")).performClick(); ui.waitUntil(PATIENCE) { state.known.muted.isEmpty() }
    }

    @Test fun `a muted game is off Home, except in what the user shares`() = following {
        ui.waitUntil(PATIENCE) { state.everyone.any { it.title == "Celeste" } }; runBlocking { app.social.muteGame("Celeste", true) }
        assertEquals(0, state.everyone.count { it.ofGame && it.title == "Celeste" && it.by != net.me }); assertTrue("Lists stay", state.everyone.any { it.kind == Kind.LIST })
        shares(); look(); assertTrue(state.everyone.any { it.title == "Celeste" && it.by == net.me })
        runBlocking { app.social.muteGame("celeste", false) }; assertTrue(state.everyone.any { it.title == "Celeste" && it.by != net.me })
    }
}
