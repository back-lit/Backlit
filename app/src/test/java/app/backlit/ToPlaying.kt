package app.backlit

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeTestRule

/** The Home page has come up. It carries its name only for whoever listens. */
fun ComposeTestRule.atHome() { waitUntil(PATIENCE) { onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Home")).fetchSemanticsNodes().isNotEmpty() }; waitForIdle(); mainClock.advanceTimeBy(400); waitForIdle() }

/** To the page that finds and adds games. */
fun ComposeTestRule.toSearch() {
    val tab = hasContentDescription("Search") and isSelectable()
    waitUntil(PATIENCE) { onAllNodes(tab).fetchSemanticsNodes().isNotEmpty() }
    onNode(tab).performClick()
    waitUntil(PATIENCE) { onAllNodes(hasText("Games, people and lists", substring = true)).fetchSemanticsNodes().isNotEmpty() }
    waitForIdle()
}

/** To the Library, where what is being played stands at the top. */
fun ComposeTestRule.toLibrary() {
    waitUntil(PATIENCE) { onAllNodes(hasContentDescription("Library") and isSelectable()).fetchSemanticsNodes().isNotEmpty() }
    onNode(hasContentDescription("Library") and isSelectable()).performClick()
    waitUntil(PATIENCE) { onAllNodes(hasContentDescription("Find in your library", substring = true) or hasText("Find in your library", substring = true)).fetchSemanticsNodes().isNotEmpty() }
    waitForIdle()
}

/** From Home to the shelf where the game being played has everything. */
fun ComposeTestRule.toPlaying() {
    toLibrary(); bar("Playing")
    onAllNodes(hasText("Playing", substring = true) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)).onLast().performClick()
    waitForIdle()
}

/** Waits for the first page, which comes once the library and the settings were read. With [name], for that tab. A test that starts elsewhere goes on after a while. */
fun ComposeTestRule.shown(name: String? = null) {
    val there = if (name != null) hasContentDescription(name) and isSelectable() else SemanticsMatcher("says something") { SemanticsProperties.Text in it.config || SemanticsProperties.ContentDescription in it.config }
    try { waitUntil(PATIENCE) { runCatching { onAllNodes(there).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false) } } catch (e: ComposeTimeoutException) { }
}
