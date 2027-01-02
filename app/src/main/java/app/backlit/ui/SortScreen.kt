package app.backlit.ui

import app.backlit.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import app.backlit.data.GameEntry
import app.backlit.data.Rough
import app.backlit.data.Shelf
import java.time.Instant
import java.time.ZoneId

/** Imported games with hours that landed in the backlog and have not been looked at. Most played first. */
fun toSort(entries: List<GameEntry>) = entries
    .filter { (it.game.steamAppId != null || it.game.phonePackage != null || it.game.xboxId != null) && it.game.shelf == Shelf.BACKLOG && !it.game.sorted && it.minutes > 0 }
    .sortedByDescending { it.minutes }

@Composable
fun SortScreen(model: BacklitViewModel, state: AppState, back: () -> Unit) {
    val queue = remember(state.entries) { toSort(state.entries) }
    val done by model.sorted.collectAsStateWithLifecycle()
    DisposableEffect(Unit) { onDispose { model.endSort() } }
    val entry = queue.firstOrNull()

    LightOf(entry?.let { model.covers.art(it.game) }) { Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Glow()
        Column(
            Modifier.widthIn(max = 600.dp).fillMaxSize().verticalScroll(rememberScrollState()).systemBarsPadding().padding(horizontal = 20.dp),
            Arrangement.spacedBy(12.dp),
        ) {
            PageHeader(if (entry == null) tr("Sort games") else tr("{1} to sort", queue.size), back) {
                if (done.isNotEmpty()) TextButton(model::undoSort, Modifier.heightIn(min = 48.dp)) { Text(tr("Undo last"), color = Backlit.colors.ink) }
            }
            if (entry == null) Empty(tr("All sorted"), "") { MainButton(tr("Done"), back) }
            else key(entry.game.id) { SortCard(model, entry) }
            Box(Modifier.size(24.dp))
        }
    } }
}

@Composable
private fun SortCard(model: BacklitViewModel, entry: GameEntry) {
    val game = entry.game
    val last = remember(game.touchedAt) {
        game.touchedAt.takeIf { it > 0 }?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay() }
    }
    var score by rememberSaveable { mutableStateOf(game.tenths) }
    // The day it was last played is the best guess for when it ended. It is shown, and can be changed or cleared.
    var on by rememberSaveable { mutableStateOf(last) }
    var rough by rememberSaveable { mutableStateOf<Rough?>(null) }
    var tapped by remember { mutableStateOf(false) }
    val file = { shelf: Shelf ->
        if (!tapped) {
            tapped = true
            model.sort(game.id, shelf, on, score, rough.takeIf { on != null })
        }
    }
    Row(Modifier.padding(bottom = 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Cover(model.covers.art(game), game.title, 18.dp, Modifier.size(120.dp, 180.dp))
        Column(Modifier.weight(1f)) {
            GameTitle(game.title, listOf(36, 28, 24), maxLines = 4)
            Muted(tr("{1} played", hours(entry.minutes)), Modifier.padding(top = 4.dp))
        }
    }
    Slab(Modifier.fillMaxWidth()) {
        RatingField(score, { score = it }, entry.game.id)
    }
    Slab(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
        DateField(tr("Finished or stopped"), on, { on = it; rough = null }, clearable = true, rough = rough) { first, much -> on = first; rough = much }
    }
    Buttons(Modifier.padding(top = 4.dp)) {
        MainButton(tr("Finished"), { file(Shelf.FINISHED) }, Modifier.weight(1f))
        QuietButton(tr("Dropped"), { file(Shelf.DROPPED) }, Modifier.weight(1f))
    }
    Buttons {
        QuietButton(tr("Playing"), { file(Shelf.PLAYING) }, Modifier.weight(1f))
        QuietButton(tr("Backlog"), { file(Shelf.BACKLOG) }, Modifier.weight(1f))
    }
}
