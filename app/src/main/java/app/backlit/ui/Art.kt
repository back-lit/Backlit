package app.backlit.ui

import android.graphics.Bitmap
import androidx.collection.LruCache
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.backlit.data.GameArt
import app.backlit.data.Hues
import app.backlit.data.MadeArt
import app.backlit.data.Spot
import app.backlit.data.carriesTitle
import app.backlit.data.huesOf
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.network.HttpException
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.transformations
import coil3.size.Precision
import coil3.toBitmap
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.put

/** Addresses a store has answered with "not found" since the app started. No reason to ask again on every visit. */
private val missing = mutableSetOf<Any>()

/** Which of several pictures is on show. Moves to the next one when one cannot be loaded. */
class Showing(val pictures: List<Any>) {
    private var at by mutableIntStateOf(pictures.indexOfFirst { it !in missing }.coerceAtLeast(0))
    val picture get() = pictures[at]

    fun failed(which: Any, why: Throwable) {
        if ((why as? HttpException)?.response?.code == 404) missing += which
        if (which == picture && at < pictures.lastIndex) at++
    }
}

@Composable
fun rememberShowing(pictures: List<Any>) = remember(pictures) { Showing(pictures) }

/** [size] is the longest side worth decoding, or null to follow the space on screen. */
@Composable
fun Picture(showing: Showing, modifier: Modifier = Modifier, size: Int? = null, readable: Boolean = false, alignment: Alignment = Alignment.Center, spot: Spot? = null, seen: ((Size) -> Unit)? = null) {
    val picture = showing.picture
    val dark = Backlit.colors.dark
    val context = LocalContext.current
    val request = remember(picture, size, readable, dark) {
        ImageRequest.Builder(context).data(picture).apply {
            if (size != null) size(size).precision(Precision.INEXACT)
            if (readable) allowHardware(false).transformations(ReadableTint(dark))
        }.build()
    }
    AsyncImage(request, null, modifier, alignment = if (spot == null) alignment else BiasAlignment(spot.x / 50f - 1, spot.y / 50f - 1), contentScale = if (spot == null || spot.zoom == 100) ContentScale.Crop else remember(spot.zoom) { Closer(spot.zoom / 100f) },
        onSuccess = { seen?.invoke(it.painter.intrinsicSize) }, onError = { showing.failed(picture, it.result.throwable) })
}

/** Fills the space, and then some. */
private class Closer(private val by: Float) : ContentScale {
    override fun computeScaleFactor(srcSize: Size, dstSize: Size) = ContentScale.Crop.computeScaleFactor(srcSize, dstSize).let { ScaleFactor(it.scaleX * by, it.scaleY * by) }
}

private val known = LruCache<Any, Hues>(200)

/** The light a game gives the app, or null until its cover has been read once. */
@Composable
fun rememberHues(art: GameArt?): Hues? {
    if (art == null) return Hues.House
    val context = LocalContext.current
    val key = art.covers.first()
    val found by produceState(known[key], art) {
        value = known[key]
        if (value != null) return@produceState
        for (picture in art.covers) {
            if (picture in missing) continue
            val request = ImageRequest.Builder(context).data(picture).size(96).precision(Precision.INEXACT).allowHardware(false).build()
            val image = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap() ?: continue
            val small = android.graphics.Bitmap.createScaledBitmap(image, 40, 40, true)
            val pixels = IntArray(1600).also { small.getPixels(it, 0, 40, 0, 0, 40, 40) }
            value = huesOf(pixels).also { known.put(key, it) }
            return@produceState
        }
    }
    return found
}

/** Hangs an aurora in the colours of the cover behind a page about one game. Any other page keeps the app's own. */
@Composable
fun LightOf(art: GameArt?, own: Boolean = false, content: @Composable () -> Unit) = GameLight(if (own && art != null) rememberHues(art) else null, content)

/**
 * A game's cover as an object on the shelf. With [titled], the title is written on pictures that do not carry it themselves.
 * [lift] keeps the title clear of a button below it. [badge] is a score or a shelf, and [small] is for thumbnails. Says nothing to a screen reader: whatever holds it does.
 */
@Composable
fun Cover(art: GameArt, title: String, corner: Dp, modifier: Modifier = Modifier, titled: Boolean = false, badge: String? = null, small: Boolean = false, lift: Dp = 12.dp, badgeAt: Alignment = Alignment.BottomEnd) {
    val showing = rememberShowing(remember(art, small) { if (small) art.covers.map { if (it is MadeArt) it.copy(use = MadeArt.Use.ROW) else it } else art.covers })
    Box(modifier.clip(RoundedCornerShape(corner)).background(Backlit.colors.sheet).clearAndSetSemantics {}) {
        Picture(showing, Modifier.fillMaxSize())
        // The shade starts above the title, however many lines that takes.
        if (titled && !carriesTitle(showing.picture)) Box(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().drawBehind {
                val rise = (RISE.toPx() / size.height).coerceAtMost(1f)
                drawRect(Brush.verticalGradient(0f to Color.Transparent, rise to Shade.copy(alpha = UNDER_TITLE), 1f to Shade.copy(alpha = .88f)))
            }.padding(top = RISE),
        ) {
            GameTitle(title, COVER_TITLE, Modifier.padding(start = 10.dp, end = 10.dp, bottom = if (badge == null) lift else maxOf(lift, 40.dp)), color = OnShade, isHeading = false)
        }
        if (badge != null) Box(
            Modifier.align(badgeAt).padding(6.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF141014).copy(alpha = .74f))
                .padding(horizontal = 10.dp, vertical = 5.dp),
        ) { Text(badge, color = OnShade, style = Backlit.meta.copy(fontWeight = androidx.compose.ui.text.font.FontWeight(600)), maxLines = 1) }
    }
}

val Shade = Color(0xFF080608)
/** How dark a cover is at least where its title stands, and how far above it that begins. */
internal const val UNDER_TITLE = .68f
private val RISE = 32.dp
val OnShade = Color(0xFFF7F4F1)

/** Down to what still reads on a cover a quarter of a phone wide. */
private val COVER_TITLE = listOf(16, 14, 12, 11)

/** A title in capitals at the largest of [sizes] that fits in [maxLines] without cutting a word. Read out as it is really written. */
@Composable
fun GameTitle(title: String, sizes: List<Int>, modifier: Modifier = Modifier, maxLines: Int = 3, color: Color = Color.Unspecified, isHeading: Boolean = true) {
    val measurer = rememberTextMeasurer()
    val shown = title.uppercase()
    BoxWithConstraints(modifier) {
        val width = constraints.maxWidth
        val style = remember(shown, width, sizes, maxLines, measurer) { sizes.map(::display).firstOrNull { fits(measurer, shown, it, width, maxLines) } ?: display(sizes.last()) }
        Text(
            shown, Modifier.clearAndSetSemantics { text = AnnotatedString(title); if (isHeading) heading() },
            color = color, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun fits(measurer: androidx.compose.ui.text.TextMeasurer, words: String, style: TextStyle, width: Int, lines: Int) =
    words.split(" ").all { measurer.measure(it, style, softWrap = false).size.width <= width } &&
        !measurer.measure(words, style, constraints = Constraints(maxWidth = width), maxLines = lines).hasVisualOverflow
