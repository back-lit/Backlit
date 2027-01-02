package app.backlit

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.Game
import app.backlit.data.Wanted
import app.backlit.data.Wikipedia
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WikipediaTest {
    private val app = ApplicationProvider.getApplicationContext<TestApp>()
    private val server = FakeRawg()
    @After fun stop() = server.stop()

    private fun page(title: String, about: String, file: String? = null, width: Int = 260, height: Int = 420) =
        """{"title":"$title","description":"$about"${file?.let { ""","original":{"source":"https://upload.wikimedia.org/$it?utm_source=en.wikipedia.org","width":$width,"height":$height}""" }.orEmpty()}}"""
    private fun answer(vararg pages: String, redirects: String = "") { server.body = """{"query":{"redirects":[$redirects],"pages":[${pages.joinToString(",")}]}}""" }
    private fun box(title: String, year: Int?) = runBlocking { Wikipedia(server.url).boxes(listOf(Wanted(title, year))).values.singleOrNull()?.substringAfterLast('/') }

    @Test fun `a box comes from the article about the game`() {
        answer(page("Bloodborne", "2015 video game", "b.jpg")); assertEquals("b.jpg", box("Bloodborne", 2015))
        assertTrue("Bloodborne+%282015+video+game%29%7CBloodborne+%28video+game%29%7CBloodborne" in server.asked)
        answer(page("Control", "Topics referred to by the same term"), page("Control (video game)", "2019 video game", "c.png")); assertEquals("c.png", box("Control", 2019))
        answer(page("Mario Kart 8", "2014 video game", "m.png"), redirects = """{"from":"Mario Kart 8 Deluxe","to":"Mario Kart 8"}"""); assertEquals("m.png", box("Mario Kart 8 Deluxe", 2017))
    }

    @Test fun `what is no box of this game is left out`() {
        answer(page("God of War", "2005 video game", "old.jpg")); assertNull("Another game of that name", box("God of War", 2018))
        answer(page("Hades", "Greek god of the underworld", "h.jpg")); assertNull(box("Hades", 2020))
        answer(page("Zelda", "Video game series", "z.jpg"), page("Zelda (video game)", "video game series", "z.jpg")); assertNull(box("Zelda", null))
        answer(page("A", "2020 video game", "logo.svg")); assertNull(box("A", 2020))
        answer(page("A", "2020 video game", "wide.png", 600, 300)); assertNull(box("A", 2020))
        answer(page("A", "2020 video game")); assertNull(box("A", 2020))
    }

    @Test fun `a game without a shop gets its box, and one with a cover keeps it`() = runBlocking {
        app.wikiUrl = server.url
        answer(page("Bloodborne", "2015 video game", "b.jpg"), page("Tetris", "1985 video game", "t.jpg"), page("Portal", "2007 video game", "p.jpg"))
        val made = app.library.add(Game(title = "Bloodborne", year = 2015), "PS4"); val rawg = app.library.add(Game(title = "Tetris", year = 1985, coverUrl = "https://media.rawg.io/t.jpg"), "")
        val sold = app.library.add(Game(title = "Portal", year = 2007, priceId = 400), "PC")
        app.lookups.covers()
        suspend fun game(id: Long) = app.library.all().single { it.game.id == id }.game
        assertEquals("https://upload.wikimedia.org/b.jpg", game(made).coverUrl); assertFalse("A better one may still come", game(made).coverSettled)
        assertEquals("https://upload.wikimedia.org/t.jpg" to "https://media.rawg.io/t.jpg", game(rawg).let { it.coverUrl to it.wideUrl })
        assertNull("Steam has this one", game(sold).coverUrl)
        val asked = server.all.size; app.lookups.covers(); app.lookups.wikiBoxes(listOf(Wanted("Bloodborne", 2015))); assertEquals("Each is asked for once", asked, server.all.size)
    }

    @Test fun `pictures are asked for in Backlit's name`() = runBlocking<Unit>(kotlinx.coroutines.Dispatchers.IO) {
        app.newImageLoader(app).execute(coil3.request.ImageRequest.Builder(app).data(server.url + "/box.jpg").build())
        assertTrue(server.headers.toString(), server.headers.any { it.startsWith("User-Agent: Backlit", ignoreCase = true) })
        server.status = 429; val before = server.all.size
        app.newImageLoader(app).execute(coil3.request.ImageRequest.Builder(app).data(server.url + "/busy.jpg").build()); assertEquals("Asked again when busy", 3, server.all.size - before)
    }
}
