package app.backlit.ui

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.ColumnScope
import app.backlit.tr
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.backlit.data.GameArt
import app.backlit.data.GameEntry
import app.backlit.data.favored
import app.backlit.data.rankOrder

/**
 * The art of a favorite game at the top of a profile. It dissolves into the room before the name begins, sooner under dark letters, and
 * scrolls away with [gone], in pixels. Standing [aside] in a column of its own it also fades to the left and right.
 */
@Composable
internal fun Banner(art: GameArt, aside: Boolean = false, gone: () -> Float) {
    val dark = Backlit.colors.dark
    Picture(
        rememberShowing(art.scenes),
        Modifier.fillMaxWidth().height(BANNER).graphicsLayer {
            translationY = -gone()
            alpha = if (gone() >= size.height) 0f else 1f
            compositingStrategy = CompositingStrategy.Offscreen
        }.melting(dark, aside), 1080, spot = art.spot,
    )
}

/** Game art at the top of a page. It dissolves into the room behind the words at its foot. */
@Composable
internal fun ArtHead(art: GameArt?, above: Dp, bare: Dp = 72.dp, words: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxWidth(), Alignment.BottomCenter) {
    var under by remember { mutableIntStateOf(0) }
    if (art != null) Picture(
        rememberShowing(art.scenes),
        Modifier.matchParentSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
            drawContent()
            val top = ((size.height - under) / size.height).coerceIn(.2f, .9f)
            drawRect(Brush.verticalGradient(0f to Color.Black, (top - .22f).coerceAtLeast(.02f) to Color.Black.copy(alpha = .92f), top to Color.Black.copy(alpha = .22f), 1f to Color.Transparent), blendMode = BlendMode.DstIn)
        }, 1440,
    )
    Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(top = if (art == null) bare else above).onSizeChanged { under = it.height }.padding(horizontal = 20.dp), content = words)
}

/** The buttons that stay above a page that begins with art. The page itself is [underTop]. */
@Composable
internal fun FloatingTop(buttons: @Composable RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp),
    Arrangement.SpaceBetween, Alignment.CenterVertically, buttons,
)

/** A page that fades out under the clock and the buttons as it scrolls. Goes before the scrolling itself. */
@Composable
internal fun Modifier.underTop(scroll: ScrollState): Modifier {
    val density = LocalDensity.current
    val reach = WindowInsets.statusBars.getTop(density) + with(density) { 64.dp.toPx() }
    val whole = with(density) { 160.dp.toPx() }
    return fadesTop(reach) { (scroll.value / whole).coerceIn(0f, 1f) }
}

@Composable
internal fun Modifier.underTop(list: LazyListState): Modifier {
    val density = LocalDensity.current
    val reach = WindowInsets.statusBars.getTop(density) + with(density) { 64.dp.toPx() }
    val whole = with(density) { 160.dp.toPx() }
    return fadesTop(reach) { if (list.firstVisibleItemIndex > 0) 1f else (list.firstVisibleItemScrollOffset / whole).coerceIn(0f, 1f) }
}

/** A banner runs out into the room below it. */
internal fun Modifier.melting(dark: Boolean, aside: Boolean = false) = drawWithContent {
            drawContent()
            fun left(alpha: Float) = Color.Black.copy(alpha = alpha)
            drawRect(
                if (dark) Brush.verticalGradient(0f to left(1f), .3f to left(.82f), .56f to left(.3f), .8f to left(.06f), 1f to left(0f))
                else Brush.verticalGradient(0f to left(1f), .26f to left(.72f), .48f to left(.2f), .7f to left(.04f), 1f to left(0f)),
                blendMode = BlendMode.DstIn,
            )
            // The title is light over the art, so the left side fades within the margin before it.
            if (aside) drawRect(Brush.horizontalGradient(0f to left(0f), .035f to left(1f), .8f to left(1f), 1f to left(0f)), blendMode = BlendMode.DstIn)
}

internal val BANNER = 304.dp
/** Where the room behind it begins: the picture is nearly gone there. */
internal val UNDER = 144.dp
/** How much of the banner is left free above the name. */
internal val ABOVE = 88.dp

/** What stands for the user on their profile: the list named Favorites, or else the best scores. Never more than four. */
internal fun List<GameEntry>.favorites(): List<GameEntry> = favored().ifEmpty { filter { it.game.tenths != null } }.sortedWith(rankOrder).take(4)

/** One cover of [BestFour]. Without [open] it is only looked at. */
internal class BestCard(val art: GameArt, val title: String, val tenths: Int?, val modifier: Modifier = Modifier, val open: (() -> Unit)? = null)

/** Up to four covers side by side, as close and as near to the edges as in the library. */
@Composable
internal fun BestFour(cards: List<BestCard>, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth().then(if (cards.size >= 4) Modifier.outset(16.dp) else Modifier), Arrangement.spacedBy(4.dp)) {
    val corner = RoundedCornerShape(8.dp)
    cards.take(4).forEach { card ->
        Cover(
            card.art, card.title, 8.dp,
            Modifier.weight(1f).aspectRatio(2 / 3f).then(card.modifier).clip(corner)
                .then(if (card.open != null) Modifier.clickable(onClickLabel = tr("Open game"), role = Role.Button, onClick = card.open) else Modifier)
                .semantics { contentDescription = listOfNotNull(card.title, card.tenths?.let { tr("{1} out of 10", score(it)) }).joinToString(", ") },
            titled = true, badge = card.tenths?.let(::score),
        )
    }
    // Fewer than four are no larger than four would be.
    repeat(4 - cards.size) { Spacer(Modifier.weight(1f)) }
}
