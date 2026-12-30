package app.backlit.ui

import app.backlit.tr
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.rankOrder

/** Every rated game, from best to worst. */
@Composable
internal fun RankingPart(model: BacklitViewModel, state: AppState, openGame: (Long, String) -> Unit, back: () -> Unit, parts: @Composable () -> Unit) {
    val order = remember(state.entries) { state.entries.filter { it.game.tenths != null }.sortedWith(rankOrder) }
    LightOf(order.firstOrNull()?.let { model.covers.art(it.game) }) { Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Glow()
        LazyColumn(
            Modifier.widthIn(max = 600.dp).fillMaxSize().systemBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
        ) {
            item { PageHeader(tr("Statistics"), back); Box(Modifier.padding(bottom = 12.dp)) { parts() } }
            itemsIndexed(order, key = { _, e -> e.game.id }) { i, entry ->
                val game = entry.game
                Row(
                    Modifier.animateItem(tween(180), Springs.slide, tween(120)).fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .clickable(onClickLabel = tr("Open game"), role = Role.Button) { openGame(game.id, "ranking") }.padding(vertical = 6.dp).padding(end = 8.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                ) {
                    // The first three are set larger. After that it is a list.
                    val top = i < 3
                    Text("${i + 1}", Modifier.widthIn(min = 40.dp), if (top) Backlit.colors.ink else Backlit.colors.muted, style = Backlit.numeral(if (top) 32 else 20), textAlign = TextAlign.Center, maxLines = 1)
                    // Every title starts on the same line, whatever the size of the cover.
                    Box(Modifier.width(60.dp), Alignment.Center) {
                        Cover(model.covers.art(game), game.title, 12.dp, Modifier.travels("ranking-${game.id}").size(if (top) 60.dp else 48.dp, if (top) 80.dp else 64.dp), small = true)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(game.title, style = if (top) Backlit.section else Backlit.item, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val about = joinDetails(game.year?.toString(), game.genreNames.firstOrNull()?.let { tr(it) })
                        if (about.isNotEmpty()) Muted(about, style = Backlit.meta, maxLines = 1)
                    }
                    Text(score(game.tenths!!), Modifier.semantics { contentDescription = tr("{1} out of 10", score(game.tenths)) }, style = Backlit.numeral(24))
                }
            }
        }
    } }
}
