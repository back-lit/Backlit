package app.backlit.ui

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

/** The games just below and just above [tenths], on the side of the scale they are on. Changes under the finger. */
@Composable
internal fun Nearby(gameId: Long, tenths: Int?, modifier: Modifier = Modifier) {
    val scores = LocalScores.current ?: return
    // Two scores say little about a third.
    val enough = remember(scores.entries, gameId) { scores.entries.count { it.game.id != gameId && it.game.tenths != null } >= 3 }
    if (tenths == null || !enough) return
    val near = remember(scores.entries, gameId, tenths) { neighboursOf(scores.entries, gameId, tenths) }
    val same = near.same
    Column(modifier.fillMaxWidth()) {
        // One line in every case, so nothing below it moves while the finger does.
        Muted(
            when {
                same.size == 1 -> "Level with ${same[0].game.title}"
                same.size > 1 -> "Level with ${same[0].game.title} and ${same.size - 1} more"
                near.above == null -> "Above everything you have rated"
                near.below == null -> "Below everything you have rated"
                else -> "Between these two"
            }, style = Backlit.meta, maxLines = 1,
        )
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(12.dp)) {
            Neighbour(scores.covers, near.below, "Just below", Modifier.weight(1f))
            Neighbour(scores.covers, near.above, "Just above", Modifier.weight(1f))
        }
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
        Muted("$where, ${score(entry.game.tenths!!)}", style = Backlit.meta, maxLines = 1)
    }
}
