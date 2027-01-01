package app.backlit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.backlit.data.Covers
import app.backlit.data.GameEntry
import app.backlit.data.plain
import app.backlit.tr
import app.backlit.trn
import coil3.compose.AsyncImage

/** The game these pictures are from: what is being played now, or another by name. [files] is null while they are being copied. */
@Composable
internal fun PhotoForm(covers: Covers, files: List<String>?, entries: List<GameEntry>, now: Long?, add: (GameEntry) -> Unit) {
    var picked by rememberSaveable { mutableStateOf(now) }
    var find by rememberSaveable { mutableStateOf("") }
    var added by rememberSaveable { mutableStateOf(false) }
    if (files?.isEmpty() == true) {
        SheetTitle(tr("That picture could not be opened"))
        return
    }
    if (entries.isEmpty()) {
        SheetTitle(tr("No games in your library yet"), tr("Add the game to Backlit first, then share the screenshot again."))
        return
    }
    SheetTitle(trn(files?.size ?: 1, "Which game is this from?", "Which game are these from?"))
    LazyRow(Modifier.fillMaxWidth().height(144.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(files.orEmpty()) { i, name ->
            AsyncImage(covers.file(name), tr("Your picture {1} of {2}", i + 1, files.orEmpty().size), Modifier.height(144.dp).aspectRatio(16 / 9f).clip(RoundedCornerShape(14.dp)), contentScale = ContentScale.Crop)
        }
    }
    // The last ones played, and among them the one that is chosen, wherever it came from.
    val shown = remember(entries, find, picked) {
        val recent = entries.filter { find.isBlank() || it.game.title.contains(find.trim(), ignoreCase = true) || plain(find).let { f -> f.isNotEmpty() && f in plain(it.game.title) } }.sortedByDescending { it.game.touchedAt }
        (if (find.isBlank()) recent.filter { it.game.id == picked } + recent.filter { it.game.id != picked } else recent).take(SHOWN)
    }
    Column {
        shown.forEach { entry ->
            val on = entry.game.id == picked
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).selectable(on, role = Role.RadioButton) { picked = entry.game.id }.heightIn(min = 64.dp).padding(vertical = 4.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Cover(covers.art(entry.game), entry.game.title, 8.dp, Modifier.size(40.dp, 56.dp), small = true)
                Column(Modifier.weight(1f)) {
                    Text(entry.game.title, style = Backlit.item, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Muted(entry.game.shelf.label, style = Backlit.meta)
                }
                if (on) Icon(Icons.Check, tr("Chosen"))
            }
        }
        if (shown.isEmpty()) Muted(tr("No game in your library matches."), Modifier.padding(vertical = 12.dp))
    }
    if (entries.size > SHOWN) SearchField(find, { find = it }, tr("Find another game"), Modifier.fillMaxWidth())
    val entry = entries.find { it.game.id == picked }
    MainButton(tr("Add to log"), { entry?.let { added = true; add(it) } }, Modifier.fillMaxWidth(), entry != null && files != null && !added)
}

private const val SHOWN = 3
