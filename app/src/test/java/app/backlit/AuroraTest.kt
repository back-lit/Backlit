package app.backlit

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.Hues
import app.backlit.data.LightChoice
import app.backlit.ui.AuroraColors
import app.backlit.ui.Curtains
import app.backlit.ui.Smoke
import app.backlit.ui.Turning
import app.backlit.ui.auroraOf
import app.backlit.ui.smokeOf
import app.backlit.ui.wheel
import java.io.File
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AuroraTest {
    private val wide = 72
    private fun sky(c: Smoke, seconds: Double, high: Int = 160, light: Turning = Turning(c)) =
        IntArray(wide * high).also { Curtains().fill(it, wide, high, seconds, Offset.Zero, light) }

    private fun ratio(a: Color, b: Color) = listOf(a.luminance(), b.luminance()).sorted().let { (x, y) -> (y + .05f) / (x + .05f) }

    /** Measured on what is really drawn, in the light of many covers and at many moments. */
    @Test fun `text passes over the aurora in the light of any game, bare and on a card`() {
        val random = Random(11)
        fun any() = random.nextInt() or (255 shl 24)
        val hues = List(60) { Hues(any(), any(), any()) } + LightChoice.entries.mapNotNull { it.hues } + Hues.Slate
        for (dark in listOf(true, false)) for (h in hues) for (own in listOf(null, Hues(any(), any(), any()))) {
            val c = smokeOf(h, dark).let { if (own != null) it.copy(aurora = auroraOf(own)) else it }
            sky(c, random.nextDouble(600.0), 80).distinct().forEach { pixel ->
                val light = Color(pixel)
                fun check(name: String, text: Color, on: Color, least: Float = 4.5f) = assertTrue("$name is ${ratio(text, on)} on ${Integer.toHexString(pixel)}, dark $dark", ratio(text, on) >= least)
                check("ink", c.ink, light); check("muted", c.muted, light)
                check("ink on a second button", c.ink, c.quiet.compositeOver(light))
                for (pane in listOf(c.pane, c.paneLow)) {
                    val card = pane.compositeOver(light)
                    check("ink on a card", c.ink, card); check("muted on a card", c.muted, card)
                    check("ink on a second button on a card", c.ink, c.quiet.compositeOver(card))
                    check("accent on a card", c.edge, card, 3f)
                }
            }
        }
    }

    @Test fun `it moves, leaves the bottom of the page dark, and begins in the light it came from`() {
        val c = smokeOf(Hues.Slate, true)
        val now = sky(c, 0.0)
        assertTrue(!now.contentEquals(sky(c, 3.0)))
        assertEquals("The far corner is bare ground", c.ground, Color(now[159 * wide]))
        assertEquals(AuroraColors, c.aurora)
        val game = c.copy(aurora = auroraOf(Hues(0xFFB02010.toInt(), 0xFF702008.toInt(), 0xFFFF6030.toInt())))
        val light = Turning(c)
        kotlinx.coroutines.runBlocking { light.turn(c, null) }
        assertTrue("Nothing to turn to", now.contentEquals(sky(c, 0.0, light = light)))
        fun warmth(p: IntArray) = p.sumOf { (it shr 16 and 255) - (it and 255) }
        assertTrue("A red cover makes a red aurora", warmth(sky(game, 0.0)) > 0 && warmth(now) < 0)
    }

    @Test fun `the wheels of a score turn together only at the carry`() {
        assertEquals(8f, wheel(87f, 10), 0f); assertEquals(87f, wheel(87f, 1), 0f)
        assertEquals(8.5f, wheel(89.5f, 10), .001f)
        assertEquals(9.5f, wheel(99.5f, 10), .001f); assertEquals(.5f, wheel(99.5f, 100), .001f)
        assertEquals(1f, wheel(100f, 100), 0f)
    }

    @Test fun pictures() {
        val out = File("build/screens/aurora").apply { mkdirs() }
        for (dark in listOf(true, false)) for (t in listOf(0, 12)) for ((name, w, h) in listOf(Triple("phone", 412, 915), Triple("tablet", 1280, 800))) {
            val c = smokeOf(Hues.Slate, dark).copy(ground = Color(if (dark) 0xFF18181B else 0xFFFAFAFA))
            val high = wide * h / w
            val small = Bitmap.createBitmap(sky(c, t.toDouble(), high), wide, high, Bitmap.Config.ARGB_8888)
            File(out, "${name}_${if (dark) "dark" else "light"}_$t.png").outputStream().use { Bitmap.createScaledBitmap(small, w, h, true).compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
