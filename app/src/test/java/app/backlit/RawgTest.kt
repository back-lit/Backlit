package app.backlit

import app.backlit.data.Rawg
import app.backlit.data.RawgException
import app.backlit.data.RawgProblem
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Shapes follow the documented RAWG response. The live service is not called. */
class RawgTest {
    private val server = FakeRawg()
    private val rawg = Rawg(server.url)

    @After fun stop() = server.stop()

    private fun problem(key: String = "k", service: Rawg = rawg) = runBlocking {
        try { service.search("a", key); null } catch (e: RawgException) { e.problem }
    }

    @Test fun `reads a result, unknown fields and nulls included`() = runBlocking {
        server.body = """{"count":1,"next":null,"results":[
            {"id":22511,"slug":"outer-wilds","name":"Outer Wilds","released":"2019-05-28","background_image":"https://media.rawg.io/a.jpg","rating":4.3,
             "platforms":[{"platform":{"id":4,"name":"PC","slug":"pc"},"released_at":null},{"platform":{"id":7,"name":"Nintendo Switch"}}],
             "genres":[{"id":3,"name":"Adventure"},{"id":5,"name":"Puzzle"},{"id":6,"name":"Indie"}]},
            {"id":2,"slug":"x","name":"Unreleased","released":null,"background_image":null,"platforms":null,"genres":[]}]}"""
        val (first, second) = rawg.search("outer & wilds", " key ").map { it.toGame() }
        assertEquals("/api/games?key=key&search=outer+%26+wilds&page_size=20", server.asked)
        assertEquals(2019, first.year)
        assertEquals("PC|Nintendo Switch", first.platforms)
        assertEquals("Adventure, Puzzle", first.genres)
        assertNull(second.year)
        assertNull(second.coverUrl)
    }

    @Test fun `each failure is told apart`() {
        assertEquals(RawgProblem.NO_KEY, problem(" "))
        server.status = 401; assertEquals(RawgProblem.KEY_REFUSED, problem())
        server.status = 429; assertEquals(RawgProblem.LIMIT, problem())
        server.status = 502; assertEquals(RawgProblem.SERVER, problem())
        server.status = 200; server.body = "<html>"; assertEquals(RawgProblem.SERVER, problem())
        assertEquals(RawgProblem.OFFLINE, problem(service = Rawg("http://127.0.0.1:1"))) // Nothing listens there.
    }
}
