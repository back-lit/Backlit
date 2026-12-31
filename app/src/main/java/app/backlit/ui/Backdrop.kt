package app.backlit.ui

import android.graphics.Bitmap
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.awaitCancellation

/** How far down the room starts, in pixels, for a page with a picture across its top. Read while drawing, as it follows the scrolling. */
class RoomBelow { var by: (() -> Float)? by mutableStateOf(null) }
/** How many pages that stand still have a room of their own. */
val LocalCovered = staticCompositionLocalOf<MutableIntState?> { null }
val LocalRoomBelow = staticCompositionLocalOf<RoomBelow?> { null }

/** Lets the room start lower, so that it shows where the picture has faded instead of being hidden by it. */
private fun Modifier.startingAt(ground: () -> Color, below: () -> Float) = drawWithContent {
    val down = below()
    if (down < 1f) return@drawWithContent drawContent()
    val soft = down.coerceAtMost(140.dp.toPx())
    drawRect(ground())
    clipRect { translate(top = down) { this@drawWithContent.drawContent() } }
    drawRect(Brush.verticalGradient(0f to ground(), 1f to ground().copy(alpha = 0f), startY = down, endY = down + soft), Offset(0f, 0f), Size(size.width, down + soft))
}

/** The aurora behind everything on a page. On a page about one game it takes the colours of the cover, which run in from the light of the page before. */
@Composable
fun Glow(modifier: Modifier = Modifier, below: (() -> Float)? = null) {
    val light = rememberTurning(Backlit.colors)
    val shared = LocalRoomBelow.current
    val covered = LocalCovered.current
    val page = LocalLifecycleOwner.current.lifecycle
    // A page is resumed once it has arrived, and no longer is as soon as it starts to leave.
    if (covered != null) LaunchedEffect(covered, page) { page.repeatOnLifecycle(Lifecycle.State.RESUMED) { covered.intValue++; try { awaitCancellation() } finally { covered.intValue-- } } }
    Box(modifier.fillMaxSize().startingAt({ light.now().ground }) { (below ?: shared?.by)?.invoke() ?: 0f }) {
        LivingGlow(light)
    }
}

/**
 * What scrolls away under a bar fades out by itself, so the aurora goes on behind the bar. [reach] is how far down the bar comes,
 * in pixels, and [much] how far the page has gone under it, from 0 to 1.
 */
internal fun Modifier.fadesTop(reach: Float, much: () -> Float) = graphicsLayer {
    compositingStrategy = if (much() > 0f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
}.drawWithContent {
    drawContent()
    val gone = much()
    if (gone > 0f) drawRect(Brush.verticalGradient(0f to left(1 - gone), .6f to left(1 - gone * .8f), 1f to left(1f), endY = reach), size = Size(size.width, reach), blendMode = BlendMode.DstIn)
}

/** The same at the foot of a page, over [reach] pixels. [stays] is how much is still seen halfway down and at the very end. */
internal fun Modifier.fadesFoot(stays: Pair<Float, Float>, reach: DrawScope.() -> Float) = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val top = (size.height - reach()).coerceAtLeast(0f)
    drawRect(Brush.verticalGradient(0f to left(1f), .55f to left(stays.first), 1f to left(stays.second), startY = top, endY = size.height), Offset(0f, top), Size(size.width, size.height - top), blendMode = BlendMode.DstIn)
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
