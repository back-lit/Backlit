package app.backlit

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import app.backlit.data.Csv
import app.backlit.data.Shelf
import app.backlit.ui.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.util.Locale

class LanguageTest : Renders(Look.DARK) {
    @After fun english() = Language.use(Locale.US)

    private val polish = Language.read(
        """
        msgid ""
        msgstr "Language: pl\n"

        #: A.kt
        msgctxt "With: {n} games"
        msgid "1 game"
        msgid_plural "{n} games"
        msgstr[0] "{n} gra"
        msgstr[1] "{n} gry"
        msgstr[2] "{n} gier"

        #. {1} is a title
        msgid "{1} moved to {2}"
        msgstr "Do {2}: "
        "{1}"

        #, fuzzy
        msgid "Library"
        msgstr "Unsure"

        msgid "Home"
        msgstr ""

        msgid "Say \"hello\""
        msgstr "Hej\n\"ty\""
        """.trimIndent(),
    )

    @Test fun `texts count and are ordered the way the language does`() {
        assertEquals(3, polish.size); Language.use(Locale.forLanguageTag("pl"), polish)
        assertEquals(listOf("0 gier", "1 gra", "2 gry", "5 gier", "12 gier", "22 gry", "112 gier"), listOf(0, 1, 2, 5, 12, 22, 112).map { trn(it, "1 game", "{n} games") })
        assertEquals("Do Backlog: {2}", tr("{1} moved to {2}", "{2}", "Backlog")); assertEquals("Hej\n\"ty\"", tr("Say \"hello\""))
        assertEquals("What is not translated stays English", listOf("Library", "Home", "1 book", "3 books"), listOf(tr("Library"), tr("Home"), trn(1, "1 book", "{n} books"), trn(3, "1 book", "{n} books")))
        assertEquals("8,5", score(85)); assertEquals("18,7\u00A0h", hours(1_122)); assertTrue(longDay(LocalDate.of(2027, 3, 13).toEpochDay()), "marca 2027" in longDay(LocalDate.of(2027, 3, 13).toEpochDay()))
        assertEquals("Inside a sentence", "Lista", "Lista".within())
        Language.use(Locale.US)
        assertEquals(listOf("1 game", "2 games", "8.5", "Saturday, March 13, 2027", "list"), listOf(trn(1, "1 game", "{n} games"), trn(2, "1 game", "{n} games"), score(85), longDay(LocalDate.of(2027, 3, 13).toEpochDay()), "List".within()))
    }

    @Test fun `what is kept or sent stays English`() {
        Language.use(Locale.GERMANY, invented()); assertNotEquals("Finished", Shelf.FINISHED.label)
        meanwhile { app.library.replaceAll(app.sampleLibrary()) }
        val out = java.io.StringWriter(); Csv.write(meanwhile { app.library.all() }, out)
        out.toString().lines().let { assertTrue(it.first(), "Title,Shelf,Status" in it.first()); assertTrue(it.any { l -> ",Finished," in l }); assertTrue("[" !in out.toString()) }
    }

    /** Every text of the app, longer and in brackets, as another language would be. */
    private fun invented() = Language.read(File("../languages/backlit.pot").readText().split("\n\n").joinToString("\n\n") { block ->
        fun of(name: String) = Regex("(?m)^$name \"(.*)\"$").find(block)?.groupValues?.get(1).orEmpty()
        val one = of("msgid"); val many = of("msgid_plural")
        fun long(text: String) = "[" + text + "\u00F6".repeat((text.length / 4).coerceAtMost(8)) + "]"
        if (one.isEmpty()) block else if (many.isEmpty()) "msgid \"$one\"\nmsgstr \"${long(one)}\"" else "msgid \"$one\"\nmsgid_plural \"$many\"\nmsgstr[0] \"${long(one)}\"\nmsgstr[1] \"${long(many)}\""
    })

    @Test fun `nothing on the main pages is left in English`() {
        val words = invented(); assertTrue("${words.size}", words.size > 1_500)
        val english = words.keys.filter { "{" !in it && "\u0000" !in it }.toSet()
        fun left(): List<String> = ui.onAllNodes(isRoot().not(), useUnmergedTree = true).fetchSemanticsNodes(false).flatMap { n ->
            n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        }.filter { it in english }.distinct()
        fun page(name: String) { ui.waitForIdle(); shoot("language-$name"); assertEquals(name, emptyList<String>(), left()) }
        fun go(name: String) = ui.onAllNodes(hasContentDescription("[$name", substring = true) and hasClickAction()).onFirst().performClick()
        open(before = { Language.use(Locale.GERMANY, words) }) {
            waitFor("[From your backlog"); ui.mainClock.advanceTimeBy(1_000); page("home")
            go("Library"); waitFor("Celeste"); page("library")
            ui.cover("Celeste").performClick(); waitFor("[More options"); page("game"); go("Back")
            ui.waitForIdle(); go("Profile"); ui.waitForIdle(); page("profile")
            go("Settings"); waitFor("[What to show"); page("settings"); go("Back"); ui.waitForIdle()
            go("Search"); waitFor("[Games, people"); page("add"); go("Community"); waitFor("[Share what"); page("community")
        }
    }
}
