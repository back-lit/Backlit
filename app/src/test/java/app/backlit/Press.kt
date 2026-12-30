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

/** Scrolls to something and taps it, moving it out from under the buttons that stay at the bottom, as a person would. */
fun SemanticsNodeInteraction.press(ui: ComposeTestRule) {
    performScrollTo()
    ui.waitForIdle()
    // A sheet or a dialog has a window of its own, and nothing lies over it.
    val windows = ui.onAllNodes(isRoot())
    if (windows.fetchSemanticsNodes().size > 1) { performClick(); return }
    val screen = windows.onLast()
    val height = screen.fetchSemanticsNode().size.height
    // A picture in a row that scrolls sideways can still be below the screen.
    fun middle() = fetchSemanticsNode().let { it.positionInRoot.y + it.size.height / 2 }
    var swipes = 0
    while (middle() > height * .8f && swipes++ < 10) {
        screen.performTouchInput { swipe(Offset(centerX, height * .6f), Offset(centerX, height * .4f), 400) }
        ui.waitForIdle()
    }
    performClick()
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

/** The row of shelves and lists at the bottom of the library, brought to [name]. It is away after going down the page, and comes back on the way up. */
fun ComposeTestRule.bar(name: String): SemanticsNodeInteraction {
    waitForIdle()
    if (onAllNodes(hasContentDescription("Find in your library")).fetchSemanticsNodes().isEmpty()) {
        onRoot().performTouchInput { swipeDown(centerY * .7f, centerY * 1.2f, 400) }
        waitUntil(5_000) { waitForIdle(); onAllNodes(hasContentDescription("Find in your library")).fetchSemanticsNodes().isNotEmpty() }
    }
    return onNode(hasScrollToNodeAction() and hasAnySibling(hasContentDescription("Find in your library"))).performScrollToNode(hasText(name, substring = true))
}

/** Opens the sheet that changes the score of a game that has one. [set] moves it there, and [keep] closes it with what it says by then. */
fun ComposeTestRule.score(set: Float) = onNode(hasContentDescription("Your rating") and SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).performSemanticsAction(SemanticsActions.SetProgress) { it(set) }
fun ComposeTestRule.keep() { waitForIdle(); onNode((hasText("Save") or hasText("Post")) and hasClickAction()).press(this); waitUntil(5_000) { waitForIdle(); onAllNodes(hasText("Review (optional)")).fetchSemanticsNodes().isEmpty() } }
fun ComposeTestRule.rescore() {
    waitForIdle()
    onNode(SemanticsMatcher("changes the score") { (if (SemanticsActions.OnClick in it.config) it.config[SemanticsActions.OnClick].label else null) == "Change your score" }).press(this)
    waitUntil(5_000) { waitForIdle(); onAllNodes(hasContentDescription("Your rating") and SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).fetchSemanticsNodes().isNotEmpty() }
}

/** From the top of the profile down to the diary. With large letters it starts below the screen. */
fun ComposeTestRule.diary() { onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange)).performTouchInput { swipeUp(centerY * 1.4f, centerY * .6f, 500) }; waitForIdle() }
