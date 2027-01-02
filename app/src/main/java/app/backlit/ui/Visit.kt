package app.backlit.ui

import app.backlit.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.Game
import app.backlit.data.Shelf
import app.backlit.data.GameEntry
import app.backlit.data.Volume
import java.time.LocalDate

/** A look at a game that is not in the library: what may be done with it, in place of what only an own game has. [leave] is there for one of a series. */
class Visit(val loading: Boolean, val wish: () -> Unit, val place: () -> Unit, val leave: (() -> Unit)?)

/** The page of a game the user does not have, from a series or from a list someone shared. Once it is added, the page turns into the game's own. */
@Composable
fun VolumeScreen(model: BacklitViewModel, state: AppState, volume: Volume?, added: (Long) -> Unit, openSeries: (String) -> Unit, open: (String) -> Unit, back: () -> Unit, /** Its number on Steam, where that is known. */ steam: Long? = null) {
    // Kept while the page fades out, after the game was taken out of the series.
    var last by remember { mutableStateOf(volume) }
    if (volume != null) last = volume
    val shown = last
    LaunchedEffect(shown == null) { if (shown == null) back() }
    if (shown == null) return
    val here = state.entries.find { shown.isFor(it.game) }?.game?.id
    LaunchedEffect(here) { if (here != null) added(here) }
    val (game, loading) = remember(shown.series, shown.title) { model.visit(shown, steam) }.collectAsStateWithLifecycle(shown.toGame().copy(priceId = steam) to true).value
    var placing by rememberSaveable { mutableStateOf(false) }
    val visit = Visit(loading, { model.wishFor(game) }, { placing = true }, if (shown.series.isEmpty()) null else ({ model.leave(shown); back() }))
    GameScreen(model, state, GameEntry(game, emptyList()), { _, _ -> }, "volume", null, {}, {}, openSeries, {}, back, open, visit)
    if (placing) SheetFrame({ placing = false }) { leave -> PlaceForm(model, game, state) { placed, platform, minutes -> if (placed.shelf != Shelf.WISHLIST) model.placed = placed.shelf; model.add(placed, platform, minutes) {}; leave() } }
}

@Composable
internal fun VisitActions(visit: Visit, modifier: Modifier) = Buttons(modifier) {
    MainButton(tr("Add to wishlist"), visit.wish, Modifier.weight(1f))
    QuietButton(tr("Other shelf"), visit.place)
}

/** Says at once that this one is not theirs, and when it came or comes out. */
@Composable
internal fun VisitNote(game: Game, loading: Boolean, modifier: Modifier) = Column(modifier) {
    val days = game.releasedOn?.let { it - LocalDate.now().toEpochDay() }
    Text(tr("Not in your library"), style = Backlit.section)
    val out = when {
        game.releasedOn == null -> null // The year stands under the title.
        days!! > 0 -> release(game.releasedOn)
        else -> tr("Released {1}", fullDay(game.releasedOn))
    }
    if (out != null) Muted(out, Modifier.padding(top = 4.dp), Backlit.body)
    if (!loading && game.about.isEmpty()) Muted(tr("No description found. Check your connection if you expected one"), Modifier.padding(top = 4.dp), Backlit.body)
}
