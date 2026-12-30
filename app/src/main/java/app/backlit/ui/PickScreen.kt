package app.backlit.ui

import app.backlit.tr
import app.backlit.trn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.backlit.data.artOf
import kotlinx.coroutines.flow.map

data class PickItem(val key: String, val title: String, val detail: String, val cover: Any?, val played: Boolean)

fun lastPlayed(minutes: Int, on: Long?) =
    if (minutes == 0) tr("Never played") else joinDetails(hours(minutes), on?.let { tr("last played {1}", day(it).replaceFirstChar(Char::lowercase)) })

/** Pick which games to bring in from somewhere else. [items] is null while they load. */
@Composable
fun PickScreen(
    title: String,
    items: List<PickItem>?,
    nothingLeft: String,
    back: () -> Unit,
    add: (Set<String>) -> Unit,
    problem: (@Composable ColumnScope.() -> Unit)? = null,
    chips: @Composable () -> Unit = {},
    note: String = tr("Games from the last two weeks go to Playing, the rest to Backlog."),
) {
    var find by rememberSaveable { mutableStateOf("") }
    var picked by rememberSaveable { mutableStateOf(ArrayList<String>()) }
    val keys = remember(picked) { picked.toSet() }
    val chosen = remember(keys, items) { items.orEmpty().map { it.key }.filterTo(mutableSetOf()) { it in keys } }
    val shown = remember(items, find) { items?.filter { it.title.contains(find.trim(), ignoreCase = true) } }

    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 600.dp).padding(horizontal = 20.dp)) {
            PageHeader(title, back)
            if (items != null) {
                if (items.isNotEmpty()) SearchField(find, { find = it }, trn(items.size, "Find in 1 game", "Find in {n} games"), Modifier.fillMaxWidth())
                Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (items.isNotEmpty()) {
                        val played = remember(items) { items.filter { it.played }.map { it.key } }
                        val all = remember(items) { items.map { it.key } }
                        if (played.isNotEmpty()) Chip(chosen == played.toSet(), { picked = ArrayList(played) }, tr("Pick played"))
                        Chip(chosen == all.toSet(), { picked = ArrayList(all) }, tr("Pick all"))
                    }
                    chips()
                    if (chosen.isNotEmpty()) Chip(false, { picked = ArrayList() }, tr("Clear"))
                }
            }
        }
        val wait = rememberWait()
        LazyColumn(
            Modifier.widthIn(max = 600.dp).weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 16.dp),
        ) {
            when {
                shown == null && problem != null -> item { Slab(Modifier.fillMaxWidth(), content = problem) }
                shown == null -> item {
                    Waiting(tr("Loading games"), wait, Modifier.fillMaxWidth()) { FaintGames() }
                }
                items.isNullOrEmpty() -> item { Muted(nothingLeft, Modifier.padding(vertical = 24.dp), Backlit.body) }
                shown.isEmpty() -> item { Muted(tr("No games match \"{1}\"", find.trim()), Modifier.padding(vertical = 24.dp), Backlit.body) }
                else -> items(shown, key = { it.key }) { item ->
                    val on = item.key in keys
                    Row(
                        Modifier.fillMaxWidth().after(wait).toggleable(on, role = Role.Checkbox) { put -> picked = ArrayList(if (put) picked + item.key else picked - item.key) }
                            .padding(vertical = 6.dp),
                        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                    ) {
                        Cover(remember(item) { artOf(item.title, item.cover) }, item.title, 12.dp, Modifier.size(48.dp, 64.dp), small = true)
                        Column(Modifier.weight(1f)) {
                            Text(item.title, style = Backlit.item, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Muted(item.detail, Modifier.padding(top = 2.dp), Backlit.meta)
                        }
                        Checkbox(on, null, colors = CheckboxDefaults.colors(Backlit.colors.ink, Backlit.colors.muted, Backlit.colors.ground))
                    }
                }
            }
        }
        if (!items.isNullOrEmpty()) Column(Modifier.widthIn(max = 600.dp).padding(horizontal = 20.dp, vertical = 12.dp)) {
            if (note.isNotEmpty()) Muted(note, Modifier.padding(bottom = 12.dp), Backlit.meta)
            MainButton(
                when (chosen.size) { 0 -> tr("Pick games to add"); 1 -> tr("Add 1 game"); else -> tr("Add {1} games", chosen.size) },
                { add(chosen); picked = ArrayList(); back() }, Modifier.fillMaxWidth(), chosen.isNotEmpty(),
            )
        }
    }
}
