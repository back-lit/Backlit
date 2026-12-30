package app.backlit.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.ENOUGH_VOTES
import app.backlit.data.Extra
import app.backlit.data.Taste
import app.backlit.data.rankOrder
import app.backlit.data.turns
import kotlin.math.abs
import kotlinx.coroutines.flow.map

/** What the user's scores say about them. */
@Composable
internal fun TastePart(model: BacklitViewModel, state: AppState, openGame: (Long, String) -> Unit, back: () -> Unit, parts: @Composable () -> Unit) {
    val taste = remember(state.seen) { Taste(state.seen) }
    val average = taste.average
    LightOf(remember(taste) { taste.rated.minWithOrNull(rankOrder) }?.let { model.covers.art(it.game) }) { Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Glow()
        Column(
            Modifier.widthIn(max = 600.dp).fillMaxSize().verticalScroll(rememberScrollState()).systemBarsPadding().padding(horizontal = 20.dp).padding(bottom = 32.dp),
            Arrangement.spacedBy(12.dp),
        ) {
            PageHeader("Statistics", back)
            parts()
            val again = @Composable { if (state.preferences.shows(Extra.SECOND)) SecondThoughts(model, state, Modifier.padding(top = 12.dp)) }
            if (average == null || taste.rated.size < 3) again()
            if (average == null || taste.rated.size < 3) Empty("Not enough scores yet", "Rate at least three games to see which genres, platforms and lengths you like best.") { MainButton("Back", back) }
            else {
                Column(Modifier.padding(top = 12.dp, bottom = 8.dp).semantics(mergeDescendants = true) {}) {
                    Text(score(average), Modifier.snug(88), style = Backlit.numeral(88), maxLines = 1)
                    Muted("average over ${taste.rated.size} rated games", Modifier.padding(top = 12.dp), Backlit.section)
                }
                again()
                if (taste.genres.size > 1) Genres(taste.genres.take(8), average)
                Differences(model, taste, state.preferences.rawgKey.isNotEmpty() || state.preferences.igdbReady) { openGame(it, "taste") }
                val turns = remember(state.entries) { state.entries.turns().take(3) }
                if (turns.isNotEmpty() && state.preferences.shows(Extra.SECOND)) {
                    SectionTitle("You changed your mind", Modifier.padding(top = 12.dp))
                    Column { turns.forEach { TurnRow(model, it, "taste") { openGame(it.entry.game.id, "taste") } } }
                }
                if (taste.lengths.size > 1) Groups("By length", taste.lengths)
                if (taste.platforms.size > 1) Groups("By platform", taste.platforms.take(6))
                if (taste.moods.size > 1) Groups("By mood", taste.moods.take(8))
                if (taste.parts.size > 1) Groups("Parts of a game", taste.parts)
                if (taste.reasons.isNotEmpty()) Bars("Why you drop games", taste.reasons.map { (reason, count) -> Triple(reason.label, games(count), count) })
            }
        }
    } }
}

/** Each genre against the user's own average: how far the point stands from the line is what they think of it. */
@Composable
private fun Genres(genres: List<Taste.Group>, average: Int) {
    val c = Backlit.colors
    // Scores bunch together, so the scale starts where they do. A point has no length to mislead with.
    val low = (minOf(average, genres.minOf { it.average }) - 4).coerceAtLeast(0)
    val high = (maxOf(average, genres.maxOf { it.average }) + 4).coerceAtMost(100)
    fun along(tenths: Int) = (tenths - low) / (high - low).toFloat()
    Slab(Modifier.fillMaxWidth(), padding = PaddingValues(20.dp)) {
        SectionTitle("By genre")
        Muted("The line is your average, ${score(average)}", Modifier.padding(top = 2.dp, bottom = 8.dp))
        genres.forEachIndexed { i, group ->
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = 52.dp).clearAndSetSemantics { contentDescription = "${group.name}, ${score(group.average)} over ${games(group.games)}" },
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Column(Modifier.width(112.dp).padding(vertical = 6.dp)) {
                    Text(group.name, style = Backlit.nav, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Muted(games(group.games), style = Backlit.meta)
                }
                Canvas(Modifier.weight(1f).fillMaxHeight()) {
                    val y = size.height / 2
                    val inset = 7.dp.toPx()
                    fun x(tenths: Int) = inset + along(tenths) * (size.width - inset * 2)
                    val mark = if (i == 0) c.edge else c.ink
                    drawLine(c.muted.copy(alpha = .5f), Offset(x(average), 0f), Offset(x(average), size.height), 1.dp.toPx())
                    drawLine(mark.copy(alpha = .6f), Offset(x(average), y), Offset(x(group.average), y), 2.dp.toPx(), StrokeCap.Round)
                    drawCircle(mark, 6.dp.toPx(), Offset(x(group.average), y))
                }
                Text(score(group.average), Modifier.widthIn(min = 32.dp), style = Backlit.numeral(20), textAlign = TextAlign.End)
            }
        }
    }
}

@Composable
private fun Differences(model: BacklitViewModel, taste: Taste, hasKey: Boolean, open: (Long) -> Unit) {
    SectionTitle("You and other players", Modifier.padding(top = 12.dp))
    val lean = taste.lean
    if (lean == null) {
        Muted(if (hasKey) "No comparison yet. Scores from other players are looked up on their own, and only games that at least $ENOUGH_VOTES of them rated count" else "Add the free game search key in Settings to compare your scores with other players'", Modifier, Backlit.body)
        return
    }
    Muted(
        when {
            kotlin.math.abs(lean) < 3 -> "You score about the same as they do"
            lean > 0 -> "You score ${score(lean)} higher than they do"
            else -> "You score ${score(-lean)} lower than they do"
        } + ", over ${games(taste.compared)}",
        Modifier, Backlit.body,
    )
    if (taste.differ.isEmpty()) return
    Column(Modifier.fillMaxWidth().acrylic().padding(vertical = 4.dp)) {
        taste.differ.forEachIndexed { i, (entry, crowd, by) ->
            if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = Backlit.colors.line)
            Row(
                Modifier.fillMaxWidth().clickable(onClickLabel = "Open game", role = Role.Button) { open(entry.game.id) }.padding(start = 12.dp, end = 20.dp, top = 8.dp, bottom = 8.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Cover(model.covers.art(entry.game), entry.game.title, 12.dp, Modifier.travels("taste-${entry.game.id}").size(48.dp, 64.dp), small = true)
                Column(Modifier.weight(1f)) {
                    Text(entry.game.title, style = Backlit.item, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Muted("You ${score(entry.game.tenths!!)}, ${crowd.from} ${score(crowd.tenths)}")
                }
                Text(difference(by), Modifier.semantics { contentDescription = "${score(kotlin.math.abs(by))} ${if (by > 0) "higher" else "lower"}" }, style = Backlit.numeral(24))
            }
        }
    }
    Muted(
        listOfNotNull(
            "IGDB is the average of its players, out of 100".takeIf { "IGDB" in taste.sources },
            "RAWG players choose one of four words instead of a number, so its scores are rougher".takeIf { "RAWG" in taste.sources },
            "Only games that at least $ENOUGH_VOTES players rated are compared",
        ).joinToString(". "),
        Modifier, Backlit.meta,
    )
}

@Composable
private fun Groups(title: String, groups: List<Taste.Group>) {
    Column {
        SectionTitle(title, Modifier.padding(top = 12.dp, bottom = 4.dp))
        groups.forEachIndexed { i, group ->
            if (i > 0) HorizontalDivider(Modifier, color = Backlit.colors.line)
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Text(group.name, Modifier.weight(1f), style = Backlit.body)
                Muted(games(group.games))
                Text(score(group.average), Modifier.widthIn(min = 32.dp), style = Backlit.numeral(20), textAlign = TextAlign.End)
            }
        }
    }
}

private fun games(count: Int) = if (count == 1) "1 game" else "$count games"
