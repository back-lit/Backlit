package app.backlit

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import app.backlit.data.*
import app.backlit.data.Session as Logged
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

/** What came with 3.9: the pages of a game, a post, a session, a year and the settings, drawn anew. */
class New39Test : Renders(Look.DARK) {
    private fun until(ok: () -> Boolean) = ui.waitUntil(PATIENCE) { ui.waitForIdle(); ok() }
    private fun all() = meanwhile { app.library.all() }

    @Test fun `a session is dialed, typed and put on a day of the week`() = open {
        ui.toPlaying(); waitFor("Log"); val before = all().flatMap { it.playthroughs }.flatMap { it.sessions }.map { it.id }.toSet()
        ui.onAllNodes(hasText("Log") and hasClickAction()).onFirst().press(ui); waitFor("Where did you leave off?")
        val dial = ui.onNodeWithContentDescription("Time played")
        dial.performSemanticsAction(SemanticsActions.SetProgress) { it(95f) }; ui.waitForIdle(); dial.assert(hasStateDescription("1\u00A0h\u00A035\u00A0m"))
        // A finger to the left turns it on, five minutes at a time.
        dial.performTouchInput { swipe(center, center - androidx.compose.ui.geometry.Offset(width * .25f, 0f), 600) }; ui.waitForIdle()
        val dialed = dial.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo].current.toInt()
        assertTrue("$dialed", dialed > 95 && dialed % 5 == 0)
        ui.onNode(SemanticsMatcher("lets the time be typed") { (if (SemanticsActions.OnClick in it.config) it.config[SemanticsActions.OnClick].label else null) == "Type the time" }).performClick(); ui.waitForIdle(); shoot("log-typed")
        ui.onNode(hasText("Hours") and hasSetTextAction()).performTextReplacement("2"); ui.onNode(hasText("Minutes") and hasSetTextAction()).performTextReplacement("10")
        ui.onAllNodes(hasContentDescription("Yesterday") and isSelectable()).onFirst().press(ui); ui.onNode(hasText("Save") and hasClickAction()).press(ui); waitFor("Session logged")
        val made = all().flatMap { it.playthroughs }.flatMap { it.sessions }.single { it.id !in before }
        assertEquals(130, made.minutes); assertEquals(LocalDate.now().toEpochDay() - 1, made.playedOn)
    }

    @Test fun `a cover on the wall is added with one tap, and says that it is there`() = open {
        ui.atHome(); ui.toSearch(); ui.onNodeWithText("Well known").performScrollTo().press(ui); until { ui.onAllNodes(hasContentDescription("Add ", substring = true)).fetchSemanticsNodes().size > 3 }; val had = all().size
        val first = ui.onAllNodes(SemanticsMatcher("adds a game") { (if (SemanticsActions.OnClick in it.config) it.config[SemanticsActions.OnClick].label else null) == "Add to Backlog" }).onFirst()
        val name = first.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription].single().removePrefix("Add "); first.performClick()
        until { all().size == had + 1 }; assertEquals(Shelf.BACKLOG, all().single { it.game.title == name }.game.shelf)
        until { ui.onAllNodesWithContentDescription("$name is in your library").fetchSemanticsNodes().size == 1 }; shoot("add-wall-added")
    }

    @Test fun `a suggestion opens its game, and the rest stands by how long it takes`() = open {
        meanwhile { listOf("Portal" to 4, "Persona 5" to 98, "Control" to 13).forEach { (title, hours) -> app.library.add(Game(title = title, typicalHours = hours, shelf = Shelf.BACKLOG)) } }
        ui.toLibrary(); ui.bar("Backlog"); ui.onAllNodes(hasText("Backlog", substring = true) and isSelectable()).onLast().performClick(); ui.waitForIdle()
        ui.onNode(hasText("What to play next") and hasClickAction()).press(ui); waitFor("Play this"); waitFor("Another"); shoot("next-39")
        listOf("Done in a weekend", "A few weeks", "For the long haul").forEach { ui.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performScrollToNode(hasText(it)) }; ui.waitForIdle(); shoot("next-39-lanes")
        ui.onNode(hasContentDescription("Persona 5", substring = true) and hasClickAction()).press(ui); waitFor("More options"); waitFor("Persona 5")
        ui.onNodeWithContentDescription("Back").performClick(); waitFor("For the long haul")
    }

    @Test fun `a year stands beside the same days of the one before`() {
        val now = LocalDate.of(2026, 6, 15)
        fun on(day: LocalDate, minutes: Int) = Logged(playthroughId = 1, playedOn = day.toEpochDay(), minutes = minutes)
        val entry = GameEntry(Game(id = 1, title = "Hades", tenths = 88), listOf(PlaythroughWithSessions(Playthrough(id = 1, gameId = 1), listOf(on(now, 60), on(now.minusYears(1), 30), on(LocalDate.of(2025, 9, 1), 500), on(LocalDate.of(2024, 2, 1), 45)))))
        assertEquals("Only up to today", 30, YearReview(listOf(entry), 2026, now).before); assertEquals("A year that is over, whole", 45, YearReview(listOf(entry), 2025, now).before)
        assertNull("Nothing to compare with", YearReview(listOf(entry), 2024, now).before); assertEquals(listOf(530), YearReview(listOf(entry), 2025, now).hoursIn.map { it.second }); assertEquals(88, YearReview(listOf(entry), 2025, now).average)
    }
}
