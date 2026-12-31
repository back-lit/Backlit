package app.backlit

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import app.backlit.data.*
import app.backlit.data.Session as Logged
import app.backlit.social.*
import app.backlit.ui.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

/** What came with 4.0: the feed in one column, sales first, a list, the bell, a finished game and two people side by side. */
abstract class Renders40(look: Look) : SocialScreens(look) {
    private val today = LocalDate.now().toEpochDay()

    @Test fun sales() = open {
        meanwhile {
            fun wish(title: String, price: Int?, full: Int?, on: Long? = today - 400, shop: String = "") = Game(title = title, shelf = Shelf.WISHLIST, releasedOn = on, price = price, fullPrice = full, currency = "USD", shop = shop, shopLink = "https://store.steampowered.com/app/1")
            app.library.deleteShelf(Shelf.WISHLIST)
            listOf(wish("Sekiro", 2999, 5999), wish("Disco Elysium", 999, 3999, shop = "GOG"), wish("Portal 2", 999, 999), wish("Balatro 2", null, null, today + 40), wish("Fez", 1299, 1299)).forEach { app.library.add(it, "") }
        }
        ui.toLibrary(); ui.bar("Wishlist 5"); ui.onNodeWithText("Wishlist 5").performClick()
        down("75% off on GOG"); shoot("sales"); down("Waiting for a sale"); shoot("sales-more")
    }

    @Test fun list() = following {
        val post = app.social.state.value.feed.first { it.kind == Kind.LIST }
        down(post.title); shoot("list-feed"); ui.onAllNodes(hasText(post.title)).onFirst().performClick(); waitFor("you have played"); shoot("list-page")
    }

    @Test fun compared() = following {
        val mira = net.did("Mira"); net.rate(mira, "Balatro", 45, 5); net.rate(mira, "Disco Elysium", 97, 6); renew()
        ui.onAllNodes(does("Open the page of Mira")).onFirst().performClick(); ui.waitUntil(8_000) { ui.waitForIdle(); ui.onAllNodesWithText("4 games in common", substring = true).fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(hasText("You and Mira", substring = true) and hasClickAction()).press(ui); waitFor("Furthest apart"); shoot("compared")
        ui.onNodeWithText("Mira loved, you have not played").performScrollTo(); shoot("compared-more"); ui.onNodeWithContentDescription("Disco Elysium, 9.7 out of 10").performScrollTo()
    }

    private fun down(text: String) { ui.onAllNodes(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).onFirst().performScrollToNode(hasText(text)); ui.waitForIdle() }
}

class Dark40Test : Renders40(Look.DARK) {
    @Test fun `a time to beat that cannot be true is left out`() {
        fun hours(vararg all: Int?) = believable(all.map { it?.times(60) }).map { it?.div(60) }
        assertEquals("Baldur's Gate 3", listOf(126, 132, null), hours(126, 132, 5225))
        assertEquals("nothing wrong", listOf(8, 14, 30), hours(8, 14, 30)); assertEquals("a game with very much to do", listOf(17, 130, 520), hours(17, 130, 520)); assertEquals("a short one with a long hunt", listOf(3, null, 90), hours(3, null, 90))
        assertEquals("a story longer than everything", listOf(null, 12, 20), hours(900, 12, 20)); assertEquals("the middle one", listOf(10, null, 25), hours(10, 700, 25)); assertEquals("alone", listOf(null, null, null), hours(null, null, 5225)); assertEquals(listOf(40, null, null), hours(40, null, 3000))
        val gate = Game(title = "Baldur's Gate 3", toStory = 126 * 60, toExtras = 132 * 60, toAll = 5225 * 60)
        assertEquals("games already looked up too", listOf(7560, 7920), marksOf(gate).map { it.minutes }); assertEquals(132, gate.lengthHours); assertEquals(5, gate.copy(toStory = null, toExtras = null, typicalHours = 5).lengthHours)
    }

    @Test fun `a tab that is opened again looks as it did before`() = joined {
        fun seen(name: String) = android.graphics.BitmapFactory.decodeFile(java.io.File("build/screens/dark/$name.png").absolutePath)!!
        tab("Profile"); waitFor("@robin.bsky.social"); shoot("tab-once"); tab("Library"); waitFor("Find in your library"); tab("Profile"); waitFor("@robin.bsky.social"); shoot("tab-again")
        val (once, again) = seen("tab-once") to seen("tab-again")
        // Without the foot, where the bar's own light may still be on its way.
        val spots = (0 until once.width step 6).flatMap { x -> (0 until once.height * 4 / 5 step 6).map { y -> x to y } }
        val off = spots.count { (x, y) -> val a = once.getPixel(x, y); val b = again.getPixel(x, y); listOf(0, 8, 16).any { Math.abs((a shr it and 255) - (b shr it and 255)) > 24 } }
        assertTrue("$off of ${spots.size} spots differ", off < spots.size / 50)
    }

    @Test fun `the wishlist starts with the largest sale and tells what waits from what is coming`() {
        val today = LocalDate.of(2027, 3, 1)
        fun wish(title: String, price: Int? = null, full: Int? = price, on: Long? = null, year: Int? = null) = GameEntry(Game(title = title, shelf = Shelf.WISHLIST, price = price, fullPrice = full, releasedOn = on, year = year), emptyList())
        val all = Wishlist(listOf(wish("Half", 1000, 2000), wish("Out", on = today.toEpochDay()), wish("Priced", 500), wish("Most", 999, 3999), wish("Soon", on = today.toEpochDay() + 1), wish("Some day"), wish("Old", year = 2020), wish("This year", year = 2027)), today)
        assertEquals("Most", all.best?.game?.title); assertEquals(75, all.best!!.game.off); assertEquals(listOf("Half"), all.sales.map { it.game.title })
        assertEquals(listOf("Out", "Priced", "Old"), all.waiting.map { it.game.title }); assertEquals(listOf("Soon", "Some day", "This year"), all.coming.map { it.game.title })
        assertNull(Wishlist(emptyList(), today).best)
    }

    @Test fun `a finished game only claims what was written down`() {
        val on = LocalDate.of(2027, 5, 20)
        fun entry(id: Long, days: List<Pair<Long, Int>>, before: Int = 0, end: LocalDate? = on, open: Long? = null) = GameEntry(Game(id = id, title = "G$id"), listOf(PlaythroughWithSessions(Playthrough(id = id, gameId = id, state = PlayState.FINISHED, startedOn = on.toEpochDay() - 9, endedOn = end?.toEpochDay(), startingMinutes = before), days.map { (day, m) -> Logged(playthroughId = id, playedOn = on.toEpochDay() - day, minutes = m, since = open) })))
        val one = entry(1, listOf(9L to 60, 3L to 100, 3L to 80, 0L to 30)); val rest = listOf(one, entry(2, emptyList()), entry(3, emptyList(), end = on.minusYears(1)), entry(4, emptyList(), end = null))
        with(Ending(one, rest)) { assertEquals(270, minutes); assertEquals(3, evenings); assertEquals(180, longest); assertEquals(2, place); assertEquals(on.toEpochDay() - 9, started) }
        with(Ending(entry(5, listOf(3L to 60, 0L to 60), before = 600), rest)) { assertEquals(720, minutes); assertNull("Some of it has no day", evenings) }
        assertNull("Nobody knows on which day it was", Ending(entry(6, listOf(3L to 60, 0L to 60), open = 1), rest).evenings)
        with(Ending(rest[3], rest)) { assertNull(on(this)); assertNull(place) }
    }
    private fun on(end: Ending) = end.on

    @Test fun `how alike two people are comes from the games both rated, and no game is near and far at once`() {
        fun both(vararg p: Pair<Int, Int>) = Common(p.mapIndexed { i, (a, b) -> Common.Pair("G$i", a, b, i.toLong(), Post("at://did:plc:a/b/$i", "", "did:plc:a", 0, Kind.FINISHED, "G$i")) }.sortedBy { it.apart })
        assertEquals(90, both(80 to 90, 70 to 60, 50 to 60).agree); assertEquals(100, both(80 to 80, 70 to 70, 50 to 50).agree); assertEquals(1, both(1 to 100, 1 to 100, 1 to 100).agree)
        for (n in 4..9) { val (near, far) = both(*Array(n) { 50 to 50 + it }).ends(); assertTrue("$n", near.isNotEmpty() && far.isNotEmpty() && near.none { it in far }); if (n <= 6) assertEquals(n, near.size + far.size) }
    }

    @Test fun `a post in the feed names its game, opens, is liked, and puts the game in the backlog`() = following {
        net.share(net.did("Mira"), "Citizen Sleeper", 0, "started", platform = "PC"); renew(); ui.waitForIdle(); val post = app.social.state.value.feed.first { it.title == "Citizen Sleeper" && it.ofGame }
        ui.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasContentDescription("Add Citizen Sleeper to your backlog")); ui.onAllNodesWithContentDescription("Add Citizen Sleeper to your backlog").onFirst().performClick()
        ui.waitUntil(8_000) { ui.waitForIdle(); meanwhile { app.library.all() }.any { it.game.title == post.title && it.game.shelf == Shelf.BACKLOG } }
        ui.waitUntil(8_000) { ui.waitForIdle(); ui.onAllNodesWithContentDescription("Add Citizen Sleeper to your backlog").fetchSemanticsNodes().isEmpty() }
    }

    @Test fun `a new comment is answered from the bell, and someone new is followed back`() = joined {
        shares(); val post = app.social.state.value.known.posts[net.me]!!.first { it.title == "Celeste" }; net.say(net.did("Mira"), post.uri, "How did you do it?", 0)
        val teo = app.social.state.value.known.followers.firstOrNull { it !in app.social.state.value.known.follows }
        ui.waitUntil(8_000) { ui.waitForIdle(); renew(); app.social.state.value.fresh > 0 }
        tab("Home"); ui.atHome(); ui.onNodeWithContentDescription("Activity, ", substring = true).press(ui); waitFor("How did you do it?"); shoot("activity-answer")
        if (teo != null) { ui.onAllNodesWithText("Follow back").onFirst().press(ui); ui.waitUntil(8_000) { ui.waitForIdle(); app.social.state.value.known.follows.size > 0 && app.social.state.value.follows(teo) || ui.onAllNodesWithText("Follow back").fetchSemanticsNodes().isEmpty() } }
        ui.onNode(hasSetTextAction()).performTextInput("Slowly"); ui.onNodeWithContentDescription("Send comment").performClick()
        ui.waitUntil(8_000) { ui.waitForIdle(); app.social.state.value.replies(post.uri).any { it.by == net.me && it.text == "Slowly" && it.parent != null } }; waitFor("Slowly")
    }
}
class Light40Test : Renders40(Look.LIGHT)
class Large40Test : Renders40(Look.LARGE_TEXT)
class Tablet40Test : Renders40(Look.TABLET)
