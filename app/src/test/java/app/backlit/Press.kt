package app.backlit

import android.os.Looper
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.robolectric.Shadows.shadowOf

/** How long a test waits for what has to come. A test that passes never waits this long, and a busy computer gets its time. */
const val PATIENCE = 30_000L

/** Scrolls to something and taps it, moving it out from under the buttons that stay at the bottom, as a person would. */
fun SemanticsNodeInteraction.press(ui: ComposeTestRule) { reach(ui); performClick() }

/** Moves something to where a finger can get to it. */
fun SemanticsNodeInteraction.reach(ui: ComposeTestRule): SemanticsNodeInteraction {
    performScrollTo()
    ui.waitForIdle()
    // A sheet or a dialog has a window of its own, and nothing lies over it.
    val windows = ui.onAllNodes(isRoot())
    if (windows.fetchSemanticsNodes().size > 1) return this
    val screen = windows.onLast()
    val height = screen.fetchSemanticsNode().size.height
    // A picture in a row that scrolls sideways can still be below the screen.
    fun middle() = fetchSemanticsNode().let { it.positionInRoot.y + it.size.height / 2 }
    var swipes = 0
    while (middle() > height * .8f && swipes++ < 10) {
        screen.performTouchInput { swipe(Offset(centerX, height * .6f), Offset(centerX, height * .4f), 400) }
        ui.waitForIdle()
    }
    return this
}

/**
 * Does work on the library or the settings while the app is open. The app may be saving something itself and need the
 * main thread to finish, so that thread keeps going. Blocking it here would leave both waiting for each other.
 */
fun <T> meanwhile(work: suspend CoroutineScope.() -> T): T {
    val main = Looper.getMainLooper()
    if (Looper.myLooper() != main) return runBlocking { work() }
    val job = CoroutineScope(Dispatchers.Default).async { work() }
    while (!job.isCompleted) { shadowOf(main).idle(); Thread.sleep(1) }
    return runBlocking { job.await() }
}

/** The shelves and lists of the library, brought to [name]. They stand above the games, and in a bar at the bottom once those have scrolled away. That bar is gone on the way down the page and comes back on the way up. */
fun ComposeTestRule.bar(name: String): SemanticsNodeInteraction {
    val row = hasScrollToNodeAction() and hasAnySibling(hasContentDescription("Sort and filter"))
    waitForIdle()
    if (onAllNodes(row).fetchSemanticsNodes().isEmpty()) {
        onRoot().performTouchInput { swipeDown(centerY * .7f, centerY * 1.2f, 400) }
        waitUntil(PATIENCE) { waitForIdle(); onAllNodes(row).fetchSemanticsNodes().isNotEmpty() }
    }
    return onAllNodes(row).onLast().performScrollToNode(hasText(name, substring = true))
}

/** Opens the page that changes the score of a game that has one. [set] moves it there, and [keep] closes it with what it says by then. */
fun ComposeTestRule.score(set: Float) = onNode(hasContentDescription("Your rating") and SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).performSemanticsAction(SemanticsActions.SetProgress) { it(set) }
fun ComposeTestRule.keep() { waitForIdle(); onNode((hasText("Save") or hasText("Post")) and hasClickAction()).performClick(); waitUntil(PATIENCE) { waitForIdle(); onAllNodes(hasContentDescription("Review") and hasSetTextAction()).fetchSemanticsNodes().isEmpty() } }
fun ComposeTestRule.rescore() {
    waitForIdle()
    onNode(SemanticsMatcher("changes the score") { (if (SemanticsActions.OnClick in it.config) it.config[SemanticsActions.OnClick].label else null) == "Change your score" }).press(this)
    waitUntil(PATIENCE) { waitForIdle(); onAllNodes(hasContentDescription("Your rating") and SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).fetchSemanticsNodes().isNotEmpty() }
}

/** From the top of the profile down to the diary. With large letters it starts below the screen. */
fun ComposeTestRule.diary() { onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange)).performTouchInput { swipeUp(centerY * 1.4f, centerY * .6f, 500) }; waitForIdle() }

/** Opens the calendar: from beside the tabs, or from the month at the top once the diary fills the page. */
fun ComposeTestRule.chooseDay() = onAllNodes(hasContentDescription("Choose a day") or SemanticsMatcher("chooses a day") { (if (SemanticsActions.OnClick in it.config) it.config[SemanticsActions.OnClick].label else null) == "Choose a day" }).onFirst().performClick()

/** Opens a game from the covers in the library, which start below the one being played. */
fun ComposeTestRule.cover(title: String): SemanticsNodeInteraction {
    val one = hasText(title) and hasClickAction()
    waitForIdle()
    if (onAllNodes(one).fetchSemanticsNodes().isEmpty()) onAllNodes(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange)).onFirst().performScrollToNode(one)
    return onAllNodes(one).onLast().reach(this)
}

/** Whether it lies on a page that scrolls down. */
fun SemanticsNodeInteraction.scrolls() = generateSequence(fetchSemanticsNode().parent) { it.parent }.any { androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange in it.config }

/** Types into the search of the settings, which opens from its button. */
fun ComposeTestRule.seek(words: String) {
    waitForIdle()
    if (onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty()) {
        waitUntil(PATIENCE) { waitForIdle(); onAllNodes(hasContentDescription("Search settings")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithContentDescription("Search settings").press(this); waitForIdle()
    }
    onNode(hasSetTextAction()).performTextReplacement(words); waitForIdle()
}

/** Opens a part of the settings from its tile. */
fun ComposeTestRule.part(name: String) {
    val tile = hasText(name) and hasClickAction()
    waitUntil(PATIENCE) { waitForIdle(); onAllNodes(tile).fetchSemanticsNodes().isNotEmpty() }
    onNode(tile).press(this); waitForIdle()
}

/** Something whose tap is announced as [label]. */
fun does(label: String) = SemanticsMatcher("does: $label") { (if (SemanticsActions.OnClick in it.config) it.config[SemanticsActions.OnClick].label else null) == label }

/** Opens the menu on the page of a game that moves it to another shelf. */
fun ComposeTestRule.shelves() {
    waitForIdle()
    onNode(does("Move it, or change how you play it")).performClick()
    waitForIdle()
}
