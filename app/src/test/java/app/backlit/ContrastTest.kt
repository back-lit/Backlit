package app.backlit

import android.graphics.Color as AndroidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.ui.OnShade
import app.backlit.ui.ReadableTint
import app.backlit.ui.Shade
import app.backlit.ui.Smoke
import app.backlit.ui.smokeOf
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.random.Random

/** What is said over the aurora itself is measured in [AuroraTest]. */
@RunWith(AndroidJUnit4::class)
class ContrastTest {
    private val random = Random(7)
    private fun any() = AndroidColor.rgb(random.nextInt(256), random.nextInt(256), random.nextInt(256))
    private val pure = listOf(AndroidColor.WHITE, AndroidColor.BLACK, AndroidColor.YELLOW, AndroidColor.RED, AndroidColor.BLUE, AndroidColor.GREEN, AndroidColor.CYAN, AndroidColor.MAGENTA)
    private val rooms: List<Smoke> = listOf(smokeOf(true), smokeOf(false))

    private fun ratio(a: Color, b: Color): Float {
        val (x, y) = listOf(a.luminance(), b.luminance()).sorted()
        return (y + .05f) / (x + .05f)
    }

    private fun check(name: String, text: Color, on: Color, least: Float = 4.5f) =
        assertTrue("$name is ${ratio(text, on)} on ${Integer.toHexString(on.toArgb())}", ratio(text, on) >= least)

    @Test fun `text passes on the page, bare and on glass`() = rooms.forEach { c ->
        for (light in listOf(c.ground, c.sheet)) {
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

    @Test fun `text passes on glass over any picture`() = listOf(true, false).forEach { dark ->
        val c = smokeOf(dark)
        (List(4000) { any() } + pure).forEach { pixel ->
            val glass = c.glass.compositeOver(Color(ReadableTint.readable(pixel, dark)))
            check("ink", c.ink, glass)
            check("muted", c.muted, glass)
            check("ink on a second button", c.ink, c.quiet.compositeOver(glass))
        }
    }

    /** The glass has light of its own on top, so it is measured where that is brightest. */
    @Test fun `text passes where the glass is brightest`() = listOf(true, false).forEach { dark ->
        val c = smokeOf(dark)
        for (light in listOf(c.ground, c.sheet)) for (pane in listOf(c.pane, c.paneLow)) {
            val glass = c.bloom.compositeOver(pane.compositeOver(light))
            check("ink", c.ink, glass)
            check("muted", c.muted, glass)
            check("ink on a second button", c.ink, c.quiet.compositeOver(glass))
            check("accent", c.edge, glass, 3f)
        }
        (List(4000) { any() } + pure).forEach { pixel ->
            val glass = c.bloom.compositeOver(c.sheen.compositeOver(c.glass.compositeOver(Color(ReadableTint.readable(pixel, dark)))))
            check("ink on a picture", c.ink, glass)
            check("muted on a picture", c.muted, glass)
            check("ink on a second button on a picture", c.ink, c.quiet.compositeOver(glass))
        }
    }

    @Test fun `what lies straight on a picture passes over white`() {
        check("small card", Color(0xFFE9E4E1), Shade.copy(alpha = .70f).compositeOver(Color.White))
        check("title on a cover", OnShade, Shade.copy(alpha = UNDER_TITLE).compositeOver(Color.White))
        check("badge", OnShade, Color(0xFF141014).copy(alpha = .74f).compositeOver(Color.White))
        check("calendar day", OnShade, Shade.copy(alpha = .58f).compositeOver(Color.White))
        check("round button", OnShade, Color(0xFF141014).copy(alpha = .62f).compositeOver(Color.White))
    }
}
