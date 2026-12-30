package app.backlit

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeTestRule

/** The Home page has come up. It carries its name only for whoever listens. */
fun ComposeTestRule.atHome() { waitUntil(8_000) { onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Home")).fetchSemanticsNodes().isNotEmpty() }; waitForIdle() }

/** To the Library, where what is being played stands at the top. */
fun ComposeTestRule.toLibrary() {
    waitUntil(8_000) { onAllNodes(hasContentDescription("Library") and isSelectable()).fetchSemanticsNodes().isNotEmpty() }
    onNode(hasContentDescription("Library") and isSelectable()).performClick()
    waitUntil(8_000) { onAllNodes(hasContentDescription("Find in your library", substring = true) or hasText("Find in your library", substring = true)).fetchSemanticsNodes().isNotEmpty() }
    waitForIdle()
}

/** From Home to the shelf where the game being played has everything. */
fun ComposeTestRule.toPlaying() {
    val way = SemanticsMatcher("leads to what is being played") { node -> SemanticsActions.OnClick in node.config && node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Details" || it.text.matches(Regex("All [0-9]+")) } }
    toLibrary()
    waitUntil(8_000) { onAllNodes(way).fetchSemanticsNodes().isNotEmpty() }
    waitForIdle(); onAllNodes(way).onFirst().performClick()
    waitUntil(8_000) { onAllNodes(hasContentDescription("Find in your library", substring = true) or hasText("Find in your library", substring = true)).fetchSemanticsNodes().isNotEmpty() }
    waitForIdle()
}
