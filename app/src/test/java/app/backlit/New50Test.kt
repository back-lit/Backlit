package app.backlit

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.SemanticsMatcher
import androidx.test.espresso.Espresso
import app.backlit.data.*
import app.backlit.social.*
import org.junit.Assert.*
import org.junit.Test

/** What came with 4.9.1 and 5.0. */
abstract class Renders50(look: Look) : SocialScreens(look) {
    private fun posted() = net.records[net.me].orEmpty().keys.count { it.startsWith(net.client.share) }
    private fun entry(title: String) = meanwhile { app.library.all() }.first { it.game.title == title }

    @Test fun `words on a sheet outlive a swipe, and are gone once saved`() = open {
        ui.atHome(); ui.toLibrary()
        fun log() = ui.onAllNodes(hasText("Log") and hasClickAction()).onFirst()
        log().press(ui); waitFor("Where did you leave off?"); ui.onNode(hasText("Where did you leave off?", substring = true) and hasSetTextAction()).performScrollTo().performTextInput("By the gate"); Espresso.pressBack(); ui.waitForIdle()
        log().press(ui); waitFor("By the gate"); ui.onNode(hasText("Save") and hasClickAction()).press(ui); waitFor("Session logged"); ui.waitForIdle()
        log().press(ui); waitFor("Where did you leave off?"); ui.onAllNodes(hasText("By the gate") and hasSetTextAction()).assertCountEquals(0)
    }

    @Test fun `a comment that was begun is there after going back`() = joined {
        toFeed(); waitFor("Jonas")
        ui.onAllNodes(hasContentDescription("Comment", substring = true) and hasClickAction()).onFirst().press(ui); waitFor("Add comment"); ui.onNode(hasText("Add comment", substring = true) and hasSetTextAction()).performTextInput("Half a sen")
        Espresso.pressBack(); ui.waitForIdle(); if (ui.onAllNodes(hasText("Half a sen")).fetchSemanticsNodes().isNotEmpty()) { Espresso.pressBack(); ui.waitForIdle() }
        ui.onAllNodes(hasContentDescription("Comment", substring = true) and hasClickAction()).onFirst().press(ui); waitFor("Half a sen")
    }

    @Test fun `finishing says that it posts, and waits for the last word on the score`() = joined {
        val before = posted()
        meanwhile { app.social.setRates(Seen.EVERYONE); app.library.all().filter { it.game.shelf == Shelf.PLAYING }.forEach { app.library.update(it.game.copy(tenths = null)) } }
        ui.toPlaying(); ui.onAllNodes((hasText("Finish") or hasContentDescription("Finish")) and hasClickAction()).onFirst().reach(ui).performClick(); waitFor("moved to Finished"); Thread.sleep(400); ui.waitForIdle()
        ui.onNode(hasContentDescription("Your rating") and SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).performSemanticsAction(SemanticsActions.SetProgress) { it(8.5f) }
        Thread.sleep(300); ui.waitForIdle(); shoot("finish-post"); assertEquals("Not while the score can change", before, posted())
        ui.onNode(hasText("Post") and hasClickAction()).performClick(); ui.waitUntil(PATIENCE) { ui.waitForIdle(); posted() == before + 1 }
    }
}
class Dark50Test : Renders50(Look.DARK)
