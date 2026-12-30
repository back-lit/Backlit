package app.backlit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.backlit.data.Covers
import app.backlit.data.GameEntry
import app.backlit.data.Shelf
import app.backlit.data.holds
import app.backlit.tr
import androidx.compose.foundation.layout.ColumnScope

/** More than this is found by typing. */
private const val MOST = 20

/** The game a widget stays with. [chosen] is null while it follows the current one. */
@Composable
internal fun ColumnScope.WidgetForm(covers: Covers, entries: List<GameEntry>, chosen: Long?, choose: (Long?) -> Unit) {
    SheetTitle(tr("Which game?"), tr("For this widget only"))
    GameList(covers, entries, chosen, { find -> if (find.isBlank()) Choice(chosen == null, { choose(null) }, tr("The game you are playing"), tr("Changes when you play something else")) {
        Box(Modifier.size(48.dp, 64.dp).control(12.dp), Alignment.Center) { Icon(Icons.Play, null, Modifier.size(20.dp)) }
    } }) { choose(it) }
}

/** Every game to choose one from, with what is played now first, and a field to find the rest. [first] stands above them. */
@Composable
internal fun ColumnScope.GameList(covers: Covers, entries: List<GameEntry>, chosen: Long?, first: @Composable (find: String) -> Unit = {}, choose: (Long) -> Unit) {
    var find by rememberSaveable { mutableStateOf("") }
    val shown = remember(entries, find, chosen) {
        entries.filter { it.game.title.holds(find) }
            .sortedWith(compareBy<GameEntry> { it.game.id != chosen }.thenBy { it.game.shelf != Shelf.PLAYING }.thenByDescending { it.game.touchedAt })
    }
    if (entries.size > MOST) SearchField(find, { find = it }, tr("Find in {1} games", entries.size), Modifier.fillMaxWidth())
    Column(Modifier.selectableGroup()) {
        first(find)
        shown.take(MOST).forEach { entry ->
            Choice(chosen == entry.game.id, { choose(entry.game.id) }, entry.game.title, entry.game.shelf.label) {
                Cover(covers.art(entry.game), entry.game.title, 12.dp, Modifier.size(48.dp, 64.dp), small = true)
            }
        }
    }
    if (shown.isEmpty()) Muted(tr("No games match \"{1}\"", find.trim()), style = Backlit.body)
    else if (shown.size > MOST) Muted(tr("{1} more. Type a title to find one", shown.size - MOST), style = Backlit.meta)
}

@Composable
private fun Choice(on: Boolean, choose: () -> Unit, title: String, under: String, picture: @Composable () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).selectable(on, role = Role.RadioButton, onClick = choose).heightIn(min = 72.dp).padding(vertical = 4.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    picture()
    Column(Modifier.weight(1f)) {
        Text(title, style = Backlit.item, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Muted(under, Modifier.padding(top = 2.dp), Backlit.meta)
    }
    if (on) Icon(Icons.Check, null, Modifier.size(20.dp))
}
