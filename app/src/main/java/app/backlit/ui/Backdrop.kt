package app.backlit.ui

import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.dp
import app.backlit.data.within
import coil3.transform.Transformation
import androidx.compose.ui.draw.drawWithContent

/** The plain slate behind everything on a page. */
@Composable
fun Ground(modifier: Modifier = Modifier) = Box(modifier.fillMaxSize().background(Backlit.colors.ground))

/**
 * What scrolls away under a bar fades out by itself, so nothing shows through the bar. [reach] is how far down the bar comes,
 * in pixels, and [much] how far the page has gone under it, from 0 to 1.
 */
internal fun Modifier.fadesTop(reach: Float, much: () -> Float) = drawWithContent {
    val gone = much()
    if (gone <= 0f) drawContent() else apart {
        drawContent()
        drawRect(Brush.verticalGradient(0f to left(1 - gone), .6f to left(1 - gone * .8f), 1f to left(1f), endY = reach), size = Size(size.width, reach), blendMode = BlendMode.DstIn)
    }
}

/** The same at the foot of a page, over [reach] pixels. [stays] is how much is still seen halfway down and at the very end. */
internal fun Modifier.fadesFoot(stays: Pair<Float, Float>, reach: DrawScope.() -> Float) = drawWithContent {
    val top = (size.height - reach()).coerceAtLeast(0f)
    apart {
        drawContent()
        drawRect(Brush.verticalGradient(0f to left(1f), .55f to left(stays.first), 1f to left(stays.second), startY = top, endY = size.height), Offset(0f, top), Size(size.width, size.height - top), blendMode = BlendMode.DstIn)
    }
}

/**
 * Draws on a sheet of its own, so that something can be taken away again before it lands on the page. A page gets one this way and not as
 * a layer that is kept: parts of it that are such layers themselves went missing in it when a tab was opened again.
 */
internal inline fun ContentDrawScope.apart(draw: () -> Unit) {
    val canvas = drawContext.canvas
    canvas.saveLayer(Rect(Offset.Zero, size), Paint())
    draw()
    canvas.restore()
}

private fun left(much: Float) = Color.Black.copy(alpha = much)

/** An oval of light that is gone at [reach] of its size. */
internal fun DrawScope.lamp(color: Color, center: Offset, wide: Float, high: Float, reach: Float) {
    if (wide <= 0f || high <= 0f) return
    val brush = Brush.radialGradient(0f to color, reach to color.copy(alpha = 0f), center = center, radius = wide)
    scale(1f, high / wide, center) {
        drawRect(brush, Offset(0f, center.y - wide), Size(size.width, wide * 2))
    }
}

/**
 * Caps how bright (or, in the light theme, how dark) the art behind text can get, keeping its hue.
 * This is what holds text at 4.5 to 1 over any cover.
 */
class ReadableTint(private val dark: Boolean) : Transformation() {
    override val cacheKey = "readable-tint-$dark"

    override suspend fun transform(input: Bitmap, size: coil3.size.Size): Bitmap {
        val out = input.copy(Bitmap.Config.ARGB_8888, true)
        val pixels = IntArray(out.width * out.height)
        out.getPixels(pixels, 0, out.width, 0, 0, out.width, out.height)
        for (i in pixels.indices) pixels[i] = readable(pixels[i], dark)
        out.setPixels(pixels, 0, out.width, 0, 0, out.width, out.height)
        return out
    }

    companion object {
        fun readable(color: Int, dark: Boolean): Int = if (dark) within(color, 0.0, .115) else within(color, .55, 1.0)
    }
}
