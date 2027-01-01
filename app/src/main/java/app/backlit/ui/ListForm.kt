package app.backlit.ui

import app.backlit.tr
import app.backlit.trn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.backlit.data.GameEntry
import app.backlit.data.Platform
import app.backlit.data.Shelf
import app.backlit.data.SmartList
import app.backlit.data.systems
import kotlinx.serialization.json.Json

private val AT_MOST = listOf(5, 10, 20, 40)
private val AT_LEAST = listOf(70, 80, 90)

/** The name of a list, and the rules for those who want it to fill itself. What it holds now is counted while they change. [was] is its name so far, and null for a new one. */
@Composable
internal fun ListForm(start: SmartList, was: String?, entries: List<GameEntry>, save: (SmartList) -> Unit, delete: (() -> Unit)?) {
    var draft by rememberSaveable(stateSaver = DRAFT) { mutableStateOf(start) }
    var every by rememberSaveable { mutableStateOf(false) }
    fun flip(all: String, one: String) = all.split("|").filter { it.isNotBlank() }.let { if (one in it) it - one else it + one }.joinToString("|")
    var ruled by rememberSaveable { mutableStateOf(!start.isEmpty) }
    SheetTitle(if (was == null) tr("New list") else tr("Edit list"))
    val named = draft.rules.joinToString(", ").replaceFirstChar(Char::uppercase)
    OutlinedTextField(
        draft.name, { draft = draft.copy(name = it.take(60)) }, Modifier.fillMaxWidth(), label = { Text(tr("Name")) }, placeholder = { Text(named, maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = true,
        shape = RoundedCornerShape(16.dp), textStyle = Backlit.body, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
    )
    SwitchRow(tr("Add games by rules"), ruled, { ruled = it }, under = tr("What fits joins and leaves by itself"))
    if (ruled) {
        SwitchRow(tr("Not played yet"), draft.unplayed, { draft = draft.copy(unplayed = it) })
        Choices(tr("On the shelf")) { Shelf.entries.forEach { s -> Chip(s in draft.shelfList, { draft = draft.copy(shelves = flip(draft.shelves, s.name)) }, s.label, small = true) } }
        val systems = remember(entries) { Platform.entries.filter { p -> entries.any { p in it.systems() } } }
        if (systems.isNotEmpty()) Choices(tr("Playable on")) { (systems + draft.platformList).distinct().forEach { p -> Chip(p in draft.platformList, { draft = draft.copy(platforms = flip(draft.platforms, p.name)) }, p.label, small = true) } }
        Choices(tr("Usual length")) {
            AT_MOST.forEach { h -> Chip(draft.longest == h, { draft = draft.copy(longest = if (draft.longest == h) null else h, shortest = null) }, tr("Up to {1} h", h), small = true) }
            Chip(draft.shortest == 40, { draft = draft.copy(shortest = if (draft.shortest == 40) null else 40, longest = null) }, tr("40 h or more"), small = true)
        }
        Choices(tr("Your score")) { AT_LEAST.forEach { t -> Chip(draft.lowest == t, { draft = draft.copy(lowest = if (draft.lowest == t) null else t) }, tr("{1} or more", t / 10), small = true) } }
        val tags = remember(entries, start) {
            val counted = entries.flatMap { (it.game.genreNames + it.game.traitNames + it.game.moodNames).distinct() }.groupingBy { it }.eachCount()
            (start.tagList + counted.toList().sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first }).map { it.first }).distinct()
        }
        if (tags.isNotEmpty()) Choices(tr("Genre, kind and mood")) {
            tags.filterIndexed { i, tag -> every || i < 10 || tag in draft.tagList }.forEach { tag -> Chip(tag in draft.tagList, { draft = draft.copy(tags = flip(draft.tags, tag)) }, tr(tag), small = true) }
            if (!every && tags.size > 10) Pill(tr("{1} more", tags.size - 10), { every = true }, icon = Icons.Down)
        }
        val services = remember(entries) { entries.mapNotNull { it.game.service }.distinct().sorted() }
        if (services.isNotEmpty() || draft.service != null) Choices(tr("Played through")) {
            (services + listOfNotNull(draft.service)).distinct().forEach { s -> Chip(draft.service == s, { draft = draft.copy(service = if (draft.service == s) null else s) }, s.label, small = true) }
        }
    }
    val rules = if (ruled) draft else SmartList(id = draft.id, name = draft.name)
    val count = remember(rules, entries, was) { entries.count { rules.has(it) || was != null && it.game.listNames.any { l -> l.equals(was, ignoreCase = true) } } }
    if (was != null || !rules.isEmpty) Muted(trn(count, "1 game now", "{n} games now"), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, Backlit.body)
    // Rules are a name of their own.
    MainButton(tr("Save list"), { save(rules.copy(name = draft.name.trim().ifEmpty { named.take(60) })) }, Modifier.fillMaxWidth(), draft.name.isNotBlank() || !rules.isEmpty)
    if (delete != null) TextButton(delete, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(tr("Delete list"), color = Backlit.colors.ink) }
}

private val DRAFT = Saver<SmartList, String>({ Json.encodeToString(SmartList.serializer(), it) }, { Json.decodeFromString(SmartList.serializer(), it) })

@Composable
private fun Choices(title: String, chips: @Composable () -> Unit) = Column {
    SectionTitle(title, Modifier.padding(bottom = 4.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
}
