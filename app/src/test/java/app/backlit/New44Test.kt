package app.backlit

import androidx.compose.ui.test.*
import app.backlit.data.core
import app.backlit.social.*
import org.junit.Assert.*
import org.junit.Test

/** What came with 4.4: the order of Everyone. */
class New44Test : SocialScreens(Look.DARK) {
    private val hour = 60 * 60_000L
    private val noon = 1_000 * 24 * hour + 20 * hour
    private var next = 0
    private fun line(by: String, ago: Double, title: String = "Game ${next + 1}", words: String = "") = Bundle(listOf(Post("at://$by/x/${next++}", "", by, noon - (ago * hour).toLong(), Kind.FINISHED, title, words = words)))
    private fun List<Bundle>.names() = map { it.first.by }
    private val to = Leaning("me", setOf("pal", "near"), setOf(core("Celeste")))
    private fun order(vararg lines: Bundle, cuts: List<Long> = emptyList(), to: Leaning = this.to) = arranged(lines.sortedByDescending { it.first.at }, to, cuts) { it / (24 * hour) }

    @Test fun `what matters to the user moves up some hours`() {
        assertEquals(listOf("game", "words", "a", "b"), order(line("a", 1.0), line("words", 2.5, words = "Good"), line("b", 2.0), line("game", 4.0, "Celeste")).names())
        assertEquals(listOf("near", "a"), order(line("a", 1.0), line("near", 5.0)).names()); assertEquals("Only so far", listOf("a", "near"), order(line("a", 1.0), line("near", 7.0)).names())
        assertEquals("Your own new post is first", "me", order(line("me", 0.0), line("pal", 0.5, "Celeste", "Great")).names().first())
    }

    @Test fun `it never leaves its day`() = assertEquals(listOf("a", "near"), order(line("a", 19.0), line("near", 21.0, "Celeste", "Great")).names())

    @Test fun `the same person or game does not come twice in a row`() {
        assertEquals(listOf("a", "b", "a", "c"), order(line("a", 1.0), line("a", 2.0), line("b", 3.0), line("c", 4.0)).names())
        assertEquals(listOf("a", "c", "b"), order(line("a", 1.0, "Hades"), line("b", 2.0, "HADES"), line("c", 3.0)).names())
        assertEquals("Also at the end of the day", listOf("m", "n", "j", "n"), order(line("m", 1.0), line("j", 2.0), line("n", 3.0), line("n", 4.0)).names())
        assertEquals("Unless there is nothing else", listOf("a", "a", "a"), order(line("a", 1.0), line("a", 2.0), line("a", 3.0)).names())
    }

    @Test fun `the next page goes below what was there`() {
        val first = arrayOf(line("a", 1.0), line("b", 2.0), line("c", 3.0)); val cut = noon - 3 * hour
        val before = order(*first); val after = order(*first, line("pal", 3.5, "Celeste", "Great"), line("d", 4.0), cuts = listOf(cut))
        assertEquals(before, after.take(3)); assertEquals(listOf("pal", "d"), after.drop(3).names())
    }

    @Test fun `nothing is lost or doubled`() {
        val many = Array(300) { line("p${it % 7}", it * .37, "G${it % 11}", if (it % 3 == 0) "Yes" else "") }
        assertEquals(many.toSet(), order(*many, cuts = listOf(noon - 30 * hour, noon - 60 * hour)).also { assertEquals(300, it.size) }.toSet())
    }

    @Test fun `people followed by those the user follows are known`() {
        open(before = {
            net.neighbourhood(); net.joined(); val far = net.person("Farah"); val stranger = net.person("Stan"); net.follow(net.did("Mira"), far)
            net.share(stranger, "Something", 1); net.share(far, "Elsewhere", 2)
        }) {
            ui.atHome(); ui.waitUntil(PATIENCE) { ui.waitForIdle(); app.social.state.value.known.readAt > 0 }
            assertTrue(net.did("Farah") in app.social.state.value.known.near); assertTrue(net.did("Mira") !in app.social.state.value.known.near); ui.waitForIdle(); shoot("feed-order")
        }
    }
}
