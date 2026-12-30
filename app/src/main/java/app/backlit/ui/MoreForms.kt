package app.backlit.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import app.backlit.BacklitViewModel
import app.backlit.data.Condition
import app.backlit.data.DropReason
import app.backlit.data.Game
import app.backlit.data.GameEntry
import app.backlit.data.MOODS
import app.backlit.data.Ownership
import app.backlit.data.Pace
import app.backlit.data.Service
import app.backlit.data.Shelf
import app.backlit.data.holds
import app.backlit.tr
import java.util.Locale
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.put

/** Why it was dropped. One tap says it and closes. */
@Composable
internal fun DropForm(entry: GameEntry, drop: (DropReason?) -> Unit) {
    val already = entry.game.shelf == Shelf.DROPPED
    SheetTitle(if (already) tr("Why you dropped it") else tr("Drop {1}", entry.game.title), if (already) entry.game.title else tr("What made you stop?"))
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        DropReason.entries.forEach { Chip(entry.game.dropReason == it, { drop(it) }, it.label, role = Role.Button) }
    }
    QuietButton(if (already) tr("No reason") else tr("Drop without a reason"), { drop(null) }, Modifier.fillMaxWidth())
}

/** Optional scores for parts of a game, and how it feels. None of it changes the score itself. */
@Composable
internal fun PartsForm(game: Game, save: (List<Int?>, List<String>, Pace?) -> Unit) {
    var parts by rememberSaveable { mutableStateOf(ArrayList(game.parts.map { it.second ?: 0 })) }
    var moods by rememberSaveable { mutableStateOf(ArrayList(game.moodNames)) }
    var pace by rememberSaveable { mutableStateOf(game.pace) }
    SheetTitle(tr("Parts and mood"), game.title)
    Column {
        game.parts.forEachIndexed { i, (name, _) ->
            val value = parts[i]
            fun put(to: Int) { parts = ArrayList(parts).also { it[i] = to.coerceIn(0, 100) } }
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f), style = Backlit.body)
                // The first tap starts from the score of the whole.
                if (value == 0) TextButton({ put(game.tenths ?: 70) }, Modifier.heightIn(min = 48.dp)) { Text(tr("Score it"), color = Backlit.colors.ink, style = Backlit.nav) }
                else {
                    IconAction(Icons.Minus, tr("{1}, half a point lower", name), { put(value - 5) })
                    Rolling(value, Modifier.width(56.dp).clearAndSetSemantics { liveRegion = LiveRegionMode.Polite; contentDescription = tr("{1} {2} out of 10", name, score(value)) }, Backlit.numeral(28), TextAlign.Center)
                    IconAction(Icons.Add, tr("{1}, half a point higher", name), { put(value + 5) }, enabled = value < 100)
                }
            }
        }
    }
    Column {
        SectionTitle(tr("How it feels"), Modifier.padding(bottom = 4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { MOODS.forEach { m -> Chip(m in moods, { moods = ArrayList(if (m in moods) moods - m else moods + m) }, tr(m), small = true) } }
    }
    Column {
        SectionTitle(tr("Pace"), Modifier.padding(bottom = 4.dp))
        Row(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) { Pace.entries.forEach { p -> Chip(pace == p, { pace = if (pace == p) null else p }, p.label, small = true, role = Role.RadioButton) } }
    }
    MainButton(tr("Save"), { save(parts.map { it.takeIf { v -> v > 0 } }, moods, pace) }, Modifier.fillMaxWidth())
}

/** Files an expansion or another edition under its main game. */
@Composable
internal fun ParentForm(model: BacklitViewModel, game: Game, entries: List<GameEntry>, choose: (Long?) -> Unit) {
    var find by rememberSaveable { mutableStateOf("") }
    val words = remember(game.title) { game.title.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 2 }.toSet() }
    val all = remember(entries) {
        entries.filter { it.game.id != game.id && it.game.parentId == null }
            // Games that share a name come first, as "Elden Ring" does for its expansion.
            .sortedWith(compareByDescending<GameEntry> { e -> e.game.title.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).count { it in words } }.thenBy { it.game.title.lowercase() })
    }
    val shown = all.filter { it.game.title.holds(find) }.take(8)
    SheetTitle(tr("Belongs to"))
    if (all.size > 8) SearchField(find, { find = it }, tr("Find the main game"), Modifier.fillMaxWidth())
    Column {
        shown.forEach { entry -> GameRow(model, entry, null, entry.game.id == game.parentId) { choose(entry.game.id) } }
        if (shown.isEmpty()) Muted(if (all.isEmpty()) tr("Add the main game to your library first") else tr("No games match \"{1}\"", find.trim()), Modifier.padding(vertical = 12.dp), Backlit.body)
    }
    if (game.parentId != null) QuietButton(tr("A game of its own"), { choose(null) }, Modifier.fillMaxWidth())
}

/** One game on a line that can be tapped. */
@Composable
internal fun GameRow(model: BacklitViewModel, entry: GameEntry, detail: String?, chosen: Boolean = false, from: String? = null, end: @Composable () -> Unit = {}, open: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = open).padding(vertical = 4.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Cover(model.covers.art(entry.game), entry.game.title, 12.dp, (if (from != null) Modifier.travels("$from-${entry.game.id}") else Modifier).size(48.dp, 64.dp), small = true)
    Column(Modifier.weight(1f)) {
        Text(entry.game.title, style = Backlit.item, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (!detail.isNullOrEmpty()) Muted(detail, Modifier.padding(top = 2.dp), Backlit.meta, 4)
    }
    if (chosen) Icon(Icons.Check, tr("Chosen"), Modifier.size(20.dp))
    end()
}

/** Reads "19,99" and "19.99" alike, in hundredths. Null when it is empty or no price. */
internal fun cents(text: String): Int? = text.trim().replace(',', '.').toBigDecimalOrNull()?.takeIf { it.signum() >= 0 && it < 100_000.toBigDecimal() }?.movePointRight(2)?.toInt()

internal fun priceText(cents: Int?): String = if (cents == null) "" else if (cents % 100 == 0) "${cents / 100}" else "%d%s%02d".format(java.util.Locale.ROOT, cents / 100, java.text.DecimalFormatSymbols.getInstance().decimalSeparator, cents % 100)

/** What the copy cost, and what else is worth knowing about it. It depends on how the user has the game. */
@Composable
internal fun CopyFacts(game: Game, ownership: Ownership?, change: (Game) -> Unit) {
    if (ownership == Ownership.SUBSCRIPTION) {
        SectionTitle(tr("Subscription"), Modifier.padding(top = 8.dp))
        FlowRow(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) { Service.entries.forEach { s -> Chip(game.service == s, { change(game.copy(service = if (game.service == s) null else s)) }, s.label, small = true, role = Role.RadioButton) } }
        DateField(tr("Leaves on"), game.leavesOn, { change(game.copy(leavesOn = it)) }, clearable = true, future = true)
        Muted(tr("You get a reminder a week before."), style = Backlit.meta)
        return
    }
    if (ownership == Ownership.DISC) {
        SectionTitle(tr("Condition"), Modifier.padding(top = 8.dp))
        FlowRow(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) { Condition.entries.forEach { s -> Chip(game.condition == s, { change(game.copy(condition = if (game.condition == s) null else s)) }, s.label, small = true, role = Role.RadioButton) } }
    }
    if (ownership == null || ownership == Ownership.BORROWED) return
    Plain(tr("Edition (optional)"), game.edition) { change(game.copy(edition = it.take(60))) }
    if (ownership == Ownership.DISC) Plain(tr("Lent to (optional)"), game.lentTo) { change(game.copy(lentTo = it.take(40))) }
    var price by rememberSaveable { mutableStateOf(priceText(game.paid)) }
    val wrong = price.isNotBlank() && cents(price) == null
    OutlinedTextField(
        price, { price = it.take(9); change(game.copy(paid = cents(it.take(9)))) }, Modifier.fillMaxWidth(), label = { Text(tr("What you paid (optional)")) }, singleLine = true, isError = wrong,
        supportingText = if (wrong) ({ Text(tr("Enter an amount such as {1}", priceText(1999))) }) else null,
        shape = RoundedCornerShape(20.dp), textStyle = Backlit.body, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}

@Composable
private fun Plain(label: String, value: String, change: (String) -> Unit) = OutlinedTextField(
    value, change, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(20.dp),
    textStyle = Backlit.body, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words),
)
