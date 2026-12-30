package app.backlit.ui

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
import androidx.compose.ui.unit.times
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import app.backlit.BacklitViewModel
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

internal val BANNER = 264.dp
/** Where the room behind it begins: the picture is nearly gone there. */
internal val UNDER = 112.dp
/** How much of the banner is left free above the name. */
internal val ABOVE = 60.dp

/** What stands for the user on their profile: the list named Favorites, or else the best scores. Never more than four. */
internal fun List<GameEntry>.favorites(): List<GameEntry> = favored().ifEmpty { filter { it.game.tenths != null } }.sortedWith(rankOrder).take(4)

/** One cover of a [Fan]. Without [open] it is only looked at. */
internal class FanCard(val art: GameArt, val title: String, val tenths: Int?, val modifier: Modifier = Modifier, val open: (() -> Unit)? = null)

/** Where the covers of a fan stand from left to right: which one, how far it leans, how far it hangs lower, and how wide it is. The best stand in the middle. */
private class Leaf(val at: Int, val lean: Float, val low: Int, val wide: Int)
private val fans = listOf(
    listOf(Leaf(0, 0f, 0, 104)),
    listOf(Leaf(0, -4f, 0, 104), Leaf(1, 4f, 0, 104)),
    listOf(Leaf(1, -7f, 14, 88), Leaf(0, 0f, 0, 104), Leaf(2, 7f, 14, 88)),
    listOf(Leaf(2, -7f, 14, 84), Leaf(0, -2f, 0, 98), Leaf(1, 3f, 0, 98), Leaf(3, 8f, 14, 84)),
)

/** Up to four covers held like cards. */
@Composable
internal fun Fan(cards: List<FanCard>, modifier: Modifier = Modifier) = BoxWithConstraints(modifier.fillMaxWidth(), Alignment.TopCenter) {
    if (cards.isEmpty()) return@BoxWithConstraints
    val unit = (maxWidth / 350.dp).coerceIn(.7f, 1.2f)
    Row(Modifier.padding(top = 8.dp, bottom = 12.dp), Arrangement.spacedBy(-10.dp * unit)) {
        fans[cards.size.coerceAtMost(4) - 1].forEach { leaf ->
            val card = cards[leaf.at]
            val corner = RoundedCornerShape(14.dp)
            Cover(
                card.art, card.title, 14.dp,
                Modifier.zIndex(4f - leaf.at).padding(top = leaf.low.dp * unit).width(leaf.wide.dp * unit).aspectRatio(2 / 3f)
                    .graphicsLayer { rotationZ = leaf.lean; shadowElevation = 12.dp.toPx(); shape = corner; clip = false }.then(card.modifier).clip(corner)
                    .then(if (card.open != null) Modifier.clickable(onClickLabel = tr("Open game"), role = Role.Button, onClick = card.open) else Modifier)
                    .semantics { contentDescription = listOfNotNull(card.title, card.tenths?.let { tr("{1} out of 10", score(it)) }).joinToString(", ") },
                titled = true, badge = card.tenths?.let(::score), badgeAt = if (leaf.lean < -5f) Alignment.BottomStart else Alignment.BottomEnd,
            )
        }
    }
}
