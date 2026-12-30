package app.backlit

import androidx.compose.ui.geometry.Offset
import app.backlit.ui.Tilt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionTest {
    private val held = floatArrayOf(0f, 6.9f, 6.9f)

    private fun Tilt.hold(x: Float, y: Float, z: Float, readings: Int): Offset {
        var last = Offset.Zero
        repeat(readings) { last = read(x, y, z) }
        return last
    }

    @Test fun `any way of holding the phone is the middle`() {
        assertEquals(Offset.Zero, Tilt().hold(held[0], held[1], held[2], 100))
        assertEquals(Offset.Zero, Tilt().hold(0f, 0f, 9.8f, 100))
    }

    @Test fun `a tilt moves it, smoothly and never past the end, and it comes back to rest`() {
        val tilt = Tilt()
        tilt.hold(held[0], held[1], held[2], 10)
        val first = tilt.read(5f, 5.9f, 5.9f)
        assertTrue("No jump on the first reading: $first", first.x in .01f..0.25f)
        val far = tilt.hold(5f, 5.9f, 5.9f, 30)
        assertTrue("$far", far.x in .7f..1f)
        assertTrue("$far", tilt.hold(9.8f, 0f, .1f, 20).x <= 1f)
        val rested = Tilt().apply { hold(0f, 6.9f, 6.9f, 10) }.hold(5f, 5.9f, 5.9f, 1500)
        assertTrue("$rested", rested.getDistance() < .01f)
    }

    @Test fun `turning over does not throw the picture across`() {
        val tilt = Tilt()
        tilt.hold(0f, .5f, -9.7f, 10)
        assertTrue(tilt.read(0f, -.5f, -9.7f).getDistance() < .2f)
    }
}
