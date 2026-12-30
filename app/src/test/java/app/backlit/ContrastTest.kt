package app.backlit

import app.backlit.ui.shadesOf
import android.graphics.Color as AndroidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.Hues
import app.backlit.data.LightChoice
import app.backlit.ui.OnShade
import app.backlit.ui.ReadableTint
import app.backlit.ui.Shade
import app.backlit.ui.Smoke
import app.backlit.ui.smokeOf
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.random.Random

/** Any cover can light the app, so the rooms here are lit at random. */
@RunWith(AndroidJUnit4::class)
class ContrastTest {
    private val random = Random(7)
    private fun any() = AndroidColor.rgb(random.nextInt(256), random.nextInt(256), random.nextInt(256))
    private val pure = listOf(AndroidColor.WHITE, AndroidColor.BLACK, AndroidColor.YELLOW, AndroidColor.RED, AndroidColor.BLUE, AndroidColor.GREEN, AndroidColor.CYAN, AndroidColor.MAGENTA)
    private val rooms: List<Smoke> = (List(1500) { Hues(any(), any(), any()) } + pure.map { Hues(it, it, it) } + LightChoice.entries.mapNotNull { it.hues })
        .flatMap { listOf(smokeOf(it, true), smokeOf(it, false)) }

    private fun ratio(a: Color, b: Color): Float {
        val (x, y) = listOf(a.luminance(), b.luminance()).sorted()
        return (y + .05f) / (x + .05f)
    }

    private fun check(name: String, text: Color, on: Color, least: Float = 4.5f) =
        assertTrue("$name is ${ratio(text, on)} on ${Integer.toHexString(on.toArgb())}", ratio(text, on) >= least)

    @Test fun `text passes in the light of any game, bare and on glass`() = rooms.forEach { c ->
        for (light in listOf(c.ground, c.lampA, c.lampB, c.sheet)) {
            check("ink", c.ink, light)
            check("muted", c.muted, light)
            for (pane in listOf(c.pane, c.paneLow)) {
                val glass = pane.compositeOver(light)
                check("ink on glass", c.ink, glass)
                check("muted on glass", c.muted, glass)
                check("ink on a second button", c.ink, c.quiet.compositeOver(glass))
                check("filled block beside an empty one", c.edge, c.quiet.compositeOver(glass), 1.8f)
            }
            check("tab icon", c.ink, c.bar.compositeOver(light))
        }
        check("open tab", c.onEdge, c.edge)
        check("main button", c.onMain, c.main)
    }

    /** Every moving room mixes the ground and the two lights, and the mix of two colours can be darker or lighter than both. */
    @Test fun `text passes over every shade of the lava lamp, aurora and dust`() = rooms.filterIndexed { i, _ -> i % 10 < 2 }.forEach { c ->
        shadesOf(c).forEach { shade ->
            val light = Color(shade)
            check("muted", c.muted, light)
            check("ink", c.ink, light)
            check("muted on glass", c.muted, c.pane.compositeOver(light))
            check("ink on a second button", c.ink, c.quiet.compositeOver(c.pane.compositeOver(light)))
        }
    }

    @Test fun `text passes on glass over any picture`() = listOf(true, false).forEach { dark ->
        val c = smokeOf(Hues.House, dark)
        (List(4000) { any() } + pure).forEach { pixel ->
            val glass = c.glass.compositeOver(Color(ReadableTint.readable(pixel, dark)))
            check("ink", c.ink, glass)
            check("muted", c.muted, glass)
            check("ink on a second button", c.ink, c.quiet.compositeOver(glass))
        }
    }

    /** Slate adds light of its own on top of its glass, so it is measured where that is brightest. */
    @Test fun `text passes in Slate where its light is brightest`() = listOf(true, false).forEach { dark ->
        for (hues in listOf(Hues.Slate) + List(300) { Hues.Slate.copy(accent = any()) }) {
            val c = smokeOf(hues, dark)
            assertTrue(c.slate)
            for (light in listOf(c.ground, c.lampA, c.lampB, c.sheet)) for (pane in listOf(c.pane, c.paneLow)) {
                val glass = c.bloom.compositeOver(pane.compositeOver(light))
                check("ink", c.ink, glass)
                check("muted", c.muted, glass)
                check("ink on a second button", c.ink, c.quiet.compositeOver(glass))
                check("accent", c.edge, glass, 3f)
            }
        }
        val c = smokeOf(Hues.Slate, dark)
        (List(4000) { any() } + pure).forEach { pixel ->
            val glass = c.bloom.compositeOver(c.sheen.compositeOver(c.glass.compositeOver(Color(ReadableTint.readable(pixel, dark)))))
            check("ink on a picture", c.ink, glass)
            check("muted on a picture", c.muted, glass)
            check("ink on a second button on a picture", c.ink, c.quiet.compositeOver(glass))
        }
    }

    @Test fun `what lies straight on a picture passes over white`() {
        check("small card", Color(0xFFE9E4E1), Shade.copy(alpha = .70f).compositeOver(Color.White))
        check("badge", OnShade, Color(0xFF141014).copy(alpha = .74f).compositeOver(Color.White))
        check("calendar day", OnShade, Shade.copy(alpha = .58f).compositeOver(Color.White))
        check("round button", OnShade, Color(0xFF141014).copy(alpha = .62f).compositeOver(Color.White))
    }
}
