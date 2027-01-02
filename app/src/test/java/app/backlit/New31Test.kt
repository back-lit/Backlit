package app.backlit

import app.backlit.data.Shelf
import app.backlit.data.Game
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import app.backlit.ui.wheel
import org.junit.Assert.*
import org.junit.Test

class New31Test : Renders(Look.DARK) {
    @Test fun `the wheels of a score turn together only at the carry`() {
        assertEquals(8f, wheel(87f, 10), 0f); assertEquals(87f, wheel(87f, 1), 0f)
        assertEquals(8.5f, wheel(89.5f, 10), .001f)
        assertEquals(9.5f, wheel(99.5f, 10), .001f); assertEquals(.5f, wheel(99.5f, 100), .001f)
        assertEquals(1f, wheel(100f, 100), 0f)
    }

    private fun selected(name: String) = ui.waitUntil(PATIENCE) { ui.waitForIdle(); ui.onAllNodes(hasContentDescription(name) and isSelected()).fetchSemanticsNodes().isNotEmpty() }

    @Test fun `the app opens on the tab used last`() {
        open { ui.atHome(); selected("Home"); ui.toLibrary(); ui.waitUntil(PATIENCE) { ui.waitForIdle(); meanwhile { app.settings.tab() } == "LIBRARY" } }
        androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java).use { waitFor("Find in your library"); selected("Library") }
        meanwhile { app.settings.setTab("SOMETHING_OLD") }
        androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java).use { ui.atHome(); selected("Home") }
    }

    private fun offset() = ui.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))

    @Test fun `the filter bar goes away on the way down and comes back on the way up`() = open {
        meanwhile { repeat(24) { app.library.add(Game(title = "Shelf filler $it", shelf = Shelf.BACKLOG)) } }
        ui.toLibrary(); val bar = { ui.onAllNodes(hasContentDescription("Sort and filter")).fetchSemanticsNodes().size }
        assertEquals("The shelves stand above the games", 1, bar()); shoot("bar-there")
        repeat(3) { offset().performTouchInput { swipeUp(centerY * 1.5f, centerY * .5f, 400) } }; ui.waitUntil(PATIENCE) { ui.waitForIdle(); bar() == 0 }; shoot("bar-away")
        offset().performTouchInput { swipeDown(centerY * .7f, centerY * 1.3f, 400) }; ui.waitUntil(PATIENCE) { ui.waitForIdle(); bar() == 1 }; shoot("bar-back")
    }

    @Test fun `settings offer to open links here only where the browser takes them`() {
        val row = "Open links in Backlit"
        open { ui.onNodeWithContentDescription("Settings").performClick(); ui.part("About"); ui.onAllNodesWithText(row).assertCountEquals(0) }
        app.phone.linked = false
        open {
            ui.onNodeWithContentDescription("Settings").performClick(); ui.part("About"); ui.onNodeWithText(row).performScrollTo().performClick(); ui.waitForIdle()
            val sent = generateSequence { org.robolectric.Shadows.shadowOf(app).nextStartedActivity }.first { it.action == android.provider.Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS }
            assertEquals("package:" + app.packageName, sent.dataString)
        }
    }

    @Test fun `settings show what is linked and keep the rest one tap away`() = open(before = { meanwhile { app.settings.connectSteam("key", "7656") } }) {
        ui.atHome(); ui.onNodeWithContentDescription("Settings").performClick(); waitFor("Connections"); waitFor("Needs a look"); ui.onAllNodesWithText("Xbox").assertCountEquals(0); shoot("settings-short")
        ui.part("Connections"); waitFor("Steam"); waitFor("Xbox"); shoot("settings-connections")
    }

    @Test fun `a game that has a score shows it in one line, and Change opens the slider`() = open {
        val slider = { ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress) and hasContentDescription("Your rating")).fetchSemanticsNodes().size }
        ui.toLibrary(); ui.cover("Celeste").performClick(); waitFor("More options"); ui.waitForIdle(); shoot("game-scored"); assertEquals(0, slider())
        ui.rescore(); assertEquals(1, slider())
    }
}
