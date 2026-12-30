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
        }.drawWithContent {
            drawContent()
            fun left(alpha: Float) = Color.Black.copy(alpha = alpha)
            drawRect(
                if (dark) Brush.verticalGradient(0f to left(1f), .3f to left(.82f), .56f to left(.3f), .8f to left(.06f), 1f to left(0f))
                else Brush.verticalGradient(0f to left(1f), .26f to left(.72f), .48f to left(.2f), .7f to left(.04f), 1f to left(0f)),
                blendMode = BlendMode.DstIn,
            )
            // The title is light over the art, so the left side fades within the margin before it.
            if (aside) drawRect(Brush.horizontalGradient(0f to left(0f), .035f to left(1f), .8f to left(1f), 1f to left(0f)), blendMode = BlendMode.DstIn)
        }, 1080,
    )
}

internal val BANNER = 264.dp
/** Where the room behind it begins: the picture is nearly gone there. */
internal val UNDER = 112.dp
/** How much of the banner is left free above the name. */
internal val ABOVE = 72.dp

/** What stands for the user on their profile: the list named Favorites, or else the best scores. Never more than four. */
internal fun List<GameEntry>.favorites(): List<GameEntry> = favored().ifEmpty { filter { it.game.tenths != null } }.sortedWith(rankOrder).take(4)

@Composable
internal fun FavoriteRow(model: BacklitViewModel, games: List<GameEntry>, open: (Long) -> Unit) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
    val across = coversAcross()
    games.take(across).forEach { entry ->
        val game = entry.game
        Cover(
            model.covers.art(game), game.title, 16.dp,
            Modifier.weight(1f).travels("profile-${game.id}").aspectRatio(2 / 3f).clip(RoundedCornerShape(16.dp)).clickable(onClickLabel = tr("Open game"), role = Role.Button) { open(game.id) }
                .semantics { contentDescription = listOfNotNull(game.title, game.tenths?.let { tr("{1} out of 10", score(it)) }).joinToString(", ") },
            titled = true, badge = game.tenths?.let(::score),
        )
    }
    repeat(across - games.size) { Spacer(Modifier.weight(1f)) }
}
