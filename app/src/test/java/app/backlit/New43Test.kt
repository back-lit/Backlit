package app.backlit

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.social.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** What came with 4.3: nobody fills Everyone alone. */
@RunWith(AndroidJUnit4::class)
class New43Test {
    private val hour = 60 * 60_000L
    private val now = 1_000 * hour
    private var next = 0
    private fun post(by: String, ago: Double, words: String = "", score: Int? = null) = "p${next++}".let { Post("at://$by/x/$it", "", by, now - (ago * hour).toLong(), Kind.FINISHED, "Game $it", tenths = score, words = words, rating = score != null) }
    private fun calmed(vararg posts: Post, free: String = "") = calm(posts.sortedByDescending { it.at }) { it == free }

    @Test fun `a flood leaves the newest three of a day, and others stay`() {
        val flood = Array(200) { post("spam", it * .1) }; val quiet = post("mira", 19.95)
        val left = calmed(*flood, quiet); assertEquals(flood.take(3) + quiet, left)
    }

    @Test fun `the next day has room again`() {
        val posts = Array(10) { post("jonas", it * 6.0) }
        assertEquals(listOf(0, 1, 2, 4, 5, 6, 8, 9).map { posts[it] }, calmed(*posts))
    }

    @Test fun `someone followed, and the user, have no limit`() = assertEquals(50, calmed(*Array(50) { post("mira", it * .1) }, free = "mira").size)

    @Test fun `scores given in one go are one card`() {
        val scores = Array(9) { post("noor", 2 + it * .1, score = 80) }; val more = Array(4) { post("noor", 5.0 + it) }
        val left = calmed(*scores, *more); assertEquals(scores.toList() + more.take(2), left); assertEquals(3, bundled(left).size)
        assertEquals("No way around it", 3, bundled(calmed(*Array(300) { post("spam", it * .01, score = 100) })).size)
    }

    @Test fun `a text said again stands once, and a copy hides nobody else`() {
        val text = "Come and see my shop for the best offers on every game"
        val a = post("spam", 1.0, text); val b = post("spam", 30.0, text.uppercase() + "!"); val c = post("mira", 40.0, text)
        assertEquals(listOf(a, c), calmed(a, b, c)); assertEquals("Short words come up again", 2, calmed(post("mira", 1.0, "Loved it"), post("mira", 2.0, "Loved it")).size)
    }
}
