package app.backlit.ui

import app.backlit.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.backlit.data.Covers
import app.backlit.data.Found
import app.backlit.data.Game
import app.backlit.data.GameEntry
import app.backlit.data.Shared
import app.backlit.data.Shelf
import app.backlit.data.isHere
import app.backlit.data.plain
import java.time.LocalDate

/** The game another app shared, one tap from the wishlist. [found] is null while the stores are being asked, and nobody has to wait for them. */
@Composable
internal fun WishForm(covers: Covers, shared: Shared, found: Found?, entries: List<GameEntry>, add: (Game, Shelf) -> Unit, open: (Long) -> Unit, search: ((String) -> Unit)?) {
    val game = found?.game ?: shared.game
    // Once it is added it is in the library too, and the sheet should not say so on its way out.
    var added by rememberSaveable { mutableStateOf(false) }
    val here = if (added) null else remember(entries, found) { shared.among(entries) ?: entries.find { it.game.isHere(game) } }
    var typing by rememberSaveable { mutableStateOf(false) }
    var typed by rememberSaveable { mutableStateOf<String?>(null) }
    val title = typed ?: game.title
    val unsure = found?.sure == false && here == null
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Cover(covers.art(here?.game ?: game), here?.game?.title ?: title, 14.dp, Modifier.size(72.dp, 96.dp), small = true)
        Column(Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }) {
            SheetTitle(
                here?.game?.title ?: title.ifBlank { if (found == null) tr("Shared game") else tr("Which game is it?") },
                when {
                    here != null -> tr("Already in your library, under {1}", here.game.shelf.label)
                    found == null -> tr("Looking it up")
                    unsure -> if (game.title.isBlank()) tr("The page did not say") else tr("No store confirmed this title, so check it")
                    else -> joinDetails(game.releasedOn?.takeIf { it > LocalDate.now().toEpochDay() }?.let { release(it) } ?: game.year?.toString(), kinds(game.genres))
                },
            )
        }
    }
    if (here != null) {
        MainButton(tr("Open it"), { open(here.game.id) }, Modifier.fillMaxWidth())
        return
    }
    if (typing || unsure) OutlinedTextField(
        title, { typed = it.take(120) }, Modifier.fillMaxWidth(), label = { Text(tr("Title")) }, singleLine = true, shape = RoundedCornerShape(20.dp),
        textStyle = Backlit.body, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words),
    )
    // Another title is another game, so nothing that was found about the first may come along.
    val kept = if (plain(title) == plain(game.title)) game.copy(title = title.trim()) else Game(title = title.trim(), platforms = game.platforms)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MainButton(tr("Add to wishlist"), { added = true; add(kept, Shelf.WISHLIST) }, Modifier.fillMaxWidth(), title.isNotBlank() && !added)
        QuietButton(tr("Add to backlog"), { added = true; add(kept, Shelf.BACKLOG) }, Modifier.fillMaxWidth(), title.isNotBlank() && !added)
        val other = search?.let { { it(title.trim()) } } ?: { typing = true }.takeIf { !typing && !unsure }
        if (other != null) TextButton(other, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(if (search != null) tr("Search for another game") else tr("Not this game"), color = Backlit.colors.ink) }
    }
}
