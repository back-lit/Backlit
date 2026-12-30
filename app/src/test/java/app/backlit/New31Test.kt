package app.backlit

import app.backlit.data.Shelf
import app.backlit.data.Game
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import app.backlit.ui.RoomClock
import org.junit.Assert.*
import org.junit.Test

class New31Test : Renders(Look.DARK) {
    private val second = 1_000_000_000L

    @Test fun `the background stands still while a page scrolls, rests after a minute, and wakes softly`() {
        var now = 0L
        val clock = RoomClock { now }
        fun run(seconds: Double): Long { val before = clock.time; repeat((seconds * 20).toInt()) { now += second / 20; clock.step(second / 20) }; return clock.time - before }
        run(2.0); assertEquals("Full speed", second.toDouble(), run(1.0).toDouble(), second * .01)
        clock.onPostScroll(Offset(0f, 9f), Offset.Zero, NestedScrollSource.UserInput); val still = clock.time
        now += second / 20; assertFalse(clock.step(second / 20)); assertEquals(still, clock.time)
        clock.onPostScroll(Offset.Zero, Offset(0f, 9f), NestedScrollSource.UserInput); run(.2)
        assertTrue("Going again after the scroll", run(2.0) > second)
        run(70.0); assertEquals("At rest", 0L, run(5.0)); now += second / 20; assertFalse(clock.step(second / 20))
        clock.touch(); val slow = run(.2); assertTrue("Softly: $slow", slow in 1 until second / 5); assertTrue(run(2.0) > second)
        val before = clock.time; clock.step(3600 * second); assertTrue("No leap after the app was away", clock.time - before <= second / 10)
    }

    private fun selected(name: String) = ui.waitUntil(8_000) { ui.waitForIdle(); ui.onAllNodes(hasContentDescription(name) and isSelected()).fetchSemanticsNodes().isNotEmpty() }

    @Test fun `the app opens on the tab used last`() {
        open { ui.atHome(); selected("Home"); ui.toLibrary(); ui.waitUntil(5_000) { ui.waitForIdle(); meanwhile { app.settings.tab() } == "LIBRARY" } }
        androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java).use { waitFor("Find in your library"); selected("Library") }
        meanwhile { app.settings.setTab("SOMETHING_OLD") }
        androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java).use { ui.atHome(); selected("Home") }
    }

    private fun offset() = ui.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))

    @Test fun `the filter bar goes away on the way down and comes back on the way up`() = open {
        meanwhile { repeat(24) { app.library.add(Game(title = "Shelf filler $it", shelf = Shelf.BACKLOG)) } }
        ui.toLibrary(); val bar = { ui.onAllNodes(hasContentDescription("Sort and filter")).fetchSemanticsNodes().size }
        assertEquals("The shelves stand above the games", 1, bar()); shoot("bar-there")
        repeat(3) { offset().performTouchInput { swipeUp(centerY * 1.5f, centerY * .5f, 400) } }; ui.waitUntil(5_000) { ui.waitForIdle(); bar() == 0 }; shoot("bar-away")
        offset().performTouchInput { swipeDown(centerY * .7f, centerY * 1.3f, 400) }; ui.waitUntil(5_000) { ui.waitForIdle(); bar() == 1 }; shoot("bar-back")
    }

    @Test fun `settings offer to open links here only where the browser takes them`() {
        val row = "Open links in Backlit"
        open { ui.onNodeWithContentDescription("Settings").performClick(); ui.waitForIdle(); ui.onAllNodesWithText(row).assertCountEquals(0) }
        app.phone.linked = false
        open {
            ui.onNodeWithContentDescription("Settings").performClick(); ui.waitForIdle(); ui.onNodeWithText(row).performScrollTo().performClick(); ui.waitForIdle()
            val sent = generateSequence { org.robolectric.Shadows.shadowOf(app).nextStartedActivity }.first { it.action == android.provider.Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS }
            assertEquals("package:" + app.packageName, sent.dataString)
        }
    }

    @Test fun `settings show what is linked and keep the rest one tap away`() = open(before = { meanwhile { app.settings.setRetro("robin", "key") } }) {
        ui.atHome(); ui.onNodeWithContentDescription("Settings").performClick(); waitFor("Add a connection")
        waitFor("RetroAchievements"); ui.onAllNodesWithText("Xbox").assertCountEquals(0); shoot("settings-short")
        ui.onNodeWithText("Add a connection").press(ui); waitFor("Xbox"); shoot("settings-connections")
    }

    @Test fun `a game that has a score shows it in one line, and Change opens the slider`() = open {
        val slider = { ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress) and hasContentDescription("Your rating")).fetchSemanticsNodes().size }
        ui.toLibrary(); ui.cover("Celeste").performClick(); waitFor("More options"); ui.waitForIdle(); shoot("game-scored"); assertEquals(0, slider())
        ui.rescore(); assertEquals(1, slider())
    }
}
