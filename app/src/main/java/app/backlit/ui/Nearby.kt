package app.backlit.ui

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import app.backlit.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.backlit.data.Covers
import app.backlit.data.GameEntry
import app.backlit.data.neighboursOf

/** The user's own games, for showing what a score would stand next to. */
class Scores(val entries: List<GameEntry>, val covers: Covers)

val LocalScores = staticCompositionLocalOf<Scores?> { null }

/** The games just below and just above [tenths], on the side of the scale they are on. Changes under the finger. With [below] the line about them comes after them, and only when it adds something. */
@Composable
internal fun Nearby(gameId: Long, tenths: Int?, modifier: Modifier = Modifier, below: Boolean = false) {
    val scores = LocalScores.current ?: return
    // Two scores say little about a third.
    val enough = remember(scores.entries, gameId) { scores.entries.count { it.game.id != gameId && it.game.tenths != null } >= 3 }
    if (tenths == null || !enough) return
    val near = remember(scores.entries, gameId, tenths) { neighboursOf(scores.entries, gameId, tenths) }
    val same = near.same
    Column(modifier.fillMaxWidth()) {
        val both = @Composable { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            Neighbour(scores.covers, near.below, tr("Just below"), Modifier.weight(1f))
            Neighbour(scores.covers, near.above, tr("Just above"), Modifier.weight(1f))
        } }
        if (below) { both(); Spacer(Modifier.height(4.dp)) }
        // One line in every case, so nothing below it moves while the finger does.
        Muted(
            when {
                same.size == 1 -> tr("Level with {1}", same[0].game.title)
                same.size > 1 -> tr("Level with {1} and {2} more", same[0].game.title, same.size - 1)
                near.above == null -> tr("Above everything you have rated")
                near.below == null -> tr("Below everything you have rated")
                below -> ""
                else -> tr("Between these two")
            }, style = Backlit.meta, maxLines = 1,
        )
        if (!below) { Spacer(Modifier.height(8.dp)); both() }
    }
}

@Composable
private fun Neighbour(covers: Covers, entry: GameEntry?, where: String, modifier: Modifier) = Row(
    modifier.heightIn(min = 48.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) {
    if (entry == null) return@Row
    Cover(covers.art(entry.game), entry.game.title, 8.dp, Modifier.size(36.dp, 48.dp).clearAndSetSemantics {}, small = true)
    Column(Modifier.weight(1f)) {
        Text(entry.game.title, style = Backlit.nav, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Muted("$where, ${score(entry.game.tenths!!)}", style = Backlit.meta, maxLines = 2)
    }
}
