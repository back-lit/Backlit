package app.backlit

import androidx.compose.ui.test.*
import app.backlit.data.*
import app.backlit.social.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

/** The five tabs of 5.1. */
abstract class Renders51(look: Look) : SocialScreens(look) {
    protected val shop = FakeSteam()
    @After fun close() = shop.stop()

    /** Steam's numbers for the games in the library, and a few more with a score. */
    protected fun known() {
        app.steamUrl = shop.url
        meanwhile {
            val steam = mapOf("Hades" to 1145360L, "Celeste" to 504230L, "Outer Wilds" to 753640L, "Balatro" to 2379780L, "Hollow Knight" to 367520L, "Tunic" to 553420L)
            app.library.replaceAll(app.library.all().map { it.copy(game = it.game.copy(priceId = steam[it.game.title])) })
        }
    }
    protected fun to(text: String) { ui.onAllNodes(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange)).onFirst().performScrollToNode(hasText(text, substring = true)); ui.waitForIdle() }

    @Test fun home() = open(before = { known() }) {
        ui.atHome(); waitFor("From your backlog"); ui.waitForIdle(); shoot("51-home")
        ui.waitUntil(PATIENCE) { ui.waitForIdle(); app.suggest.now.value.let { it.because.isNotEmpty() && it.climbed.isNotEmpty() } }
        to("Because you gave"); shoot("51-home-because"); to("Popular this week"); shoot("51-home-popular")
    }

    @Test fun `home with people`() = open(before = { net.neighbourhood(); net.joined(); known(); listOf("Dead Cells" to 96, "Stardew Valley" to 94, "Hollow Knight" to 92).forEach { (g, s) -> net.rate(net.did("Mira"), g, s, 50) } }) {
        ui.atHome(); ui.waitUntil(PATIENCE) { ui.waitForIdle(); app.social.state.value.known.readAt > 0 }; waitFor("Loved by"); to("Loved by"); shoot("51-home-loved")
    }

    @Test fun search() = open(before = { known() }) {
        tab("Search"); waitFor("Genres"); ui.waitForIdle(); shoot("51-search")
        ui.onNodeWithText("Action").press(ui); waitFor("Add "); ui.waitForIdle(); shoot("51-genre")
        ui.onNodeWithContentDescription("Back").performClick(); waitFor("Genres")
        ui.onNodeWithText("By mood").press(ui); waitFor("Cozy"); ui.onNodeWithText("Cozy").performClick(); ui.waitUntil(PATIENCE) { ui.waitForIdle(); ui.onAllNodes(hasContentDescription("Add ", substring = true)).fetchSemanticsNodes().size > 3 }; shoot("51-mood")
        ui.onNodeWithContentDescription("Back").performClick(); waitFor("Genres"); ui.onNodeWithText("Well known").performScrollTo().press(ui); ui.waitUntil(PATIENCE) { ui.waitForIdle(); ui.onAllNodes(hasContentDescription("Add ", substring = true)).fetchSemanticsNodes().size > 3 }; shoot("51-known")
    }

    @Test fun typing() {
        val stores = FakeRawg()
        open(before = {
            net.neighbourhood(); net.joined(); app.storesUrl = stores.url
            stores.routes["storesearch"] = """{"total":6,"items":[${listOf("Hades" to 1145360, "Hades II" to 1145350, "Hades Star" to 1, "Hadean Tactics" to 2, "Hades Prime" to 3, "Hade" to 4).joinToString(",") { (t, id) -> """{"type":"app","name":"$t","id":$id,"platforms":{"windows":true}}""" }}]}"""
            stores.routes["appdetails"] = "{}"
        }) {
            tab("Search"); waitFor("Genres"); ui.onNode(hasSetTextAction()).performTextInput("had"); waitFor("Hades II"); ui.waitForIdle(); shoot("51-typing")
            ui.onNode(hasSetTextAction()).performTextReplacement("mi"); waitFor("Mira"); ui.waitForIdle(); to("People"); shoot("51-typing-people")
        }
    }

    @Test fun community() = open { tab("Community"); waitFor("Share what you play"); ui.waitForIdle(); shoot("51-community-out") }

    @Test fun feed() = joined { tab("Community"); waitFor("Mira finished"); ui.waitForIdle(); shoot("51-community") }

    @Test fun empty() = open(full = false, before = { app.steamUrl = shop.url }) { ui.atHome(); waitFor("Your shelves are empty"); waitFor("Popular this week"); ui.mainClock.advanceTimeBy(1_500); ui.waitForIdle(); shoot("51-empty"); ui.onNodeWithText("Add a game").performClick(); waitFor("Genres"); ui.waitForIdle(); shoot("51-empty-search") }
}

class Light51Test : Renders51(Look.LIGHT)
class Large51Test : Renders51(Look.LARGE_TEXT)
class Tablet51Test : Renders51(Look.TABLET)
class Dark51Test : Renders51(Look.DARK)

/** What is suggested, and why. */
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
class SuggestTest {
    private val shop = FakeSteam()
    @After fun close() = shop.stop()
    private val steam = Steam(shop.url, 0)
    private val today = 20_700L
    private fun own(id: Long, appId: Long, title: String, tenths: Int? = null, shelf: Shelf = Shelf.FINISHED, minutes: Int = 0) =
        GameEntry(Game(id, title, priceId = appId, shelf = shelf, tenths = tenths), if (minutes > 0) listOf(PlaythroughWithSessions(Playthrough(id, id, "PC", PlayState.FINISHED, 1, 2, minutes), emptyList())) else emptyList())
    private val some = listOf(own(1, 1145360, "Hades", 95), own(2, 504230, "Celeste", 92), own(3, 753640, "Outer Wilds", 98), own(4, 367520, "Hollow Knight", 90), own(5, 264710, "Subnautica", 45))

    private fun look(suggest: Suggest, all: List<GameEntry> = some, day: Long = today, again: Boolean = false) = kotlinx.coroutines.runBlocking { suggest.look(all, day, again); suggest.now.value }

    @Test fun `it starts from a game the user loves, leaves out what they have, and says what they like`() {
        val suggest = Suggest(steam)
        val starts = (0..3).map { look(suggest, again = it > 0) }
        assertEquals("Pulling the page down goes on to another of the good ones", setOf(1L, 2L, 3L, 4L), starts.mapNotNull { it.from }.toSet())
        for (ideas in starts) {
            val all = ideas.because + ideas.liked
            assertTrue("${ideas.because.size}", ideas.because.size >= 4)
            assertTrue("None that the user has", all.none { it.appId in listOf(1145360L, 504230L, 753640L, 367520L, 264710L) })
            assertTrue("Nothing for adults alone", all.none { it.appId == 9999901L }); assertTrue(all.all { it.liked >= 78 && it.votes >= 800 })
            assertEquals("One of each series", ideas.because.size, ideas.because.map { family(it.title) }.distinct().size)
        }
        assertTrue("Hades leads to games like it", starts.first { it.from == 1L }.because.take(5).any { it.title in listOf("Hades II", "Dead Cells", "Noita", "Enter the Gungeon", "Risk of Rain 2") })
        assertTrue(starts.last().liking, starts.last().liking.isNotEmpty())
    }

    @Test fun `it asks once a day, keeps what it knows, and says nothing wrong without a connection`() {
        val file = java.io.File.createTempFile("ideas", ".json").apply { delete() }
        val first = look(Suggest(steam, file)); val asked = shop.asked.size
        assertEquals("The same after the app was closed", first, look(Suggest(steam, file))); assertEquals("without asking again", asked, shop.asked.size)
        shop.down = true
        assertEquals("What was there stays", first.because, look(Suggest(steam, file), day = today + 1).because)
        assertEquals(Ideas(), look(Suggest(steam), again = true))
        shop.down = false
        val next = look(Suggest(steam, file), day = today + 1); assertEquals(today + 1, next.on); assertNotEquals("Another game the next day", first.from, next.from)
        val gone = look(Suggest(steam, file), some.filter { it.game.id != next.from }, today + 1); assertNotEquals("A game that was taken out suggests nothing", next.from, gone.from)
        assertNull("Nor does an empty library", look(Suggest(steam, file), emptyList(), today + 1).from)
        assertTrue("Nothing of the user's leaves the phone but the numbers of games", shop.asked.none { "Hades" in it || "95" in java.net.URLDecoder.decode(it, "UTF-8").substringBefore("context").filter { c -> c.isDigit() || c == ',' }.split(",") })
    }

    @Test fun `what rose the most comes first, and a game that is new to the list counts as from below it`() {
        val climbed = look(Suggest(steam), emptyList()).climbed
        assertTrue(climbed.size > 10); assertEquals(climbed.sortedByDescending { it.by }, climbed); assertTrue(climbed.all { it.by > 0 })
        shop.down = true; assertEquals(emptyList<Ideas.Climber>(), look(Suggest(steam), emptyList()).climbed)
    }

    @Test fun `parts and editions of one series count as one`() {
        assertEquals(1, listOf("DARK SOULS II: Scholar of the First Sin", "Dark Souls III", "DARK SOULS: REMASTERED", "Dark Souls").map(::family).distinct().size)
        assertEquals(1, listOf("Resident Evil 4", "Resident Evil 2", "Resident Evil Village").map(::family).let { it.take(2).distinct().size })
        assertNotEquals(family("Hollow Knight"), family("Hollow Lands")); assertEquals("Portal", family("Portal"), family("Portal 2")); assertTrue(family("7 Days to Die").isNotEmpty())
    }

    @Test fun `a disliked game weighs against its words, and three liked ones make a taste`() {
        fun of(i: Int, tenths: Int?, vararg tags: Int, shelf: Shelf = Shelf.FINISHED) = own(i.toLong(), i.toLong(), "Game $i", tenths, shelf) to ShopGame(i.toLong(), "Game $i", tags = tags.associateWith { 500 })
        fun likes(vararg all: Pair<GameEntry, ShopGame>) = Suggesting.likes(Suggesting.taste(all.map { it.first }, all.associate { it.second.appId to it.second }))
        assertEquals("Two are not enough", emptyList<Int>(), likes(of(1, 95, 4166), of(2, 95, 4166)))
        assertEquals(4166, likes(of(1, 95, 4166), of(2, 92, 4166), of(3, 90, 4166)).single())
        assertTrue("Dropped ones speak against it", 1667 !in likes(of(1, 95, 4166), of(2, 92, 4166), of(3, 90, 4166), of(4, null, 1667, shelf = Shelf.DROPPED), of(5, 30, 1667), of(6, 20, 1667)))
        assertTrue("A wish says nothing yet", Suggesting.taste(listOf(own(1, 1, "Game", shelf = Shelf.WISHLIST)), emptyMap()).isEmpty())
    }
}
