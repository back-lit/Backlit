package app.backlit

import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import app.backlit.ui.hidden
import app.backlit.ui.SpotState
import app.backlit.data.Spot
import app.backlit.data.BannerArt
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import app.backlit.ui.wallGames
import app.backlit.ui.wallPlace
import app.backlit.ui.wallSize
import org.junit.Assert.*
import org.junit.Test

/** The leaning wall of covers on the sign-in page. */
class New37Test {
    @Test fun `the covers of a column never leave a gap`() {
        val rows = wallSize(390f, 560f).second
        for (column in 0..5) for (seconds in listOf(0f, 7.3f, 60f, 3_600f)) {
            val places = (0 until rows).map { wallPlace(it, rows, column, seconds) }.sorted()
            assertTrue("The first one waits above the edge", places.first() < 0f)
            places.zipWithNext { a, b -> assertEquals(237f, b - a, .6f) }
        }
    }

    @Test fun `neighbors never move in step`() {
        fun moved(column: Int) = wallPlace(0, 9, column, 1f) - wallPlace(0, 9, column, 0f)
        for (column in 0..4) assertNotEquals(moved(column), moved(column + 1), 1f)
    }

    @Test fun `a wider page gets more columns`() {
        assertTrue(wallSize(390f, 560f).first >= 5)
        assertTrue(wallSize(1200f, 560f).first > wallSize(390f, 560f).first)
        assertEquals("No game hangs twice", wallGames.size, wallGames.distinctBy { it.app }.size)
    }

    @Test fun `a banner follows the finger, and never shows a gap`() {
        val frame = Size(300f, 200f); val wide = Size(1200f, 400f)
        val s = SpotState(Spot()); assertEquals("Twice as wide as the frame", Size(300f, 0f), hidden(frame, wide, 100f))
        s.move(Offset(30f, 40f), 1f, frame, wide); assertEquals("30 of 300 pixels, and nothing up or down", Spot(40, 50), s.whole)
        s.move(Offset(9_000f, 0f), 1f, frame, wide); assertEquals(Spot(0, 50), s.whole)
        s.reset(); s.move(Offset.Zero, 2f, frame, wide); assertEquals("It grows around the middle", Spot(50, 50, 200), s.whole)
        s.move(Offset(0f, -50f), 1f, frame, wide); assertEquals("Closer, it also moves up and down", Spot(50, 75, 200), s.whole)
        s.move(Offset.Zero, .01f, frame, wide); assertEquals(Spot(50, 50), s.whole)
        s.move(Offset.Zero, 99f, frame, wide); assertEquals(Spot.MOST, s.whole.zoom)
    }

    @Test fun `where a banner stands is kept and sent, and nonsense is put right`() {
        val art = BannerArt("A", "", Spot(20, 70, 150)); assertEquals(art, BannerArt.of(Json.encodeToString(art)))
        assertEquals("One from before", Spot(), BannerArt.of("""{"title":"A","picture":"a.jpg"}""")!!.spot)
        assertEquals(Spot(0, 100, Spot.MOST), Spot(-5, 900, 9_000).tidy())
    }
}
