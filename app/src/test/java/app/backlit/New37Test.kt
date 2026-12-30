package app.backlit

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
}
