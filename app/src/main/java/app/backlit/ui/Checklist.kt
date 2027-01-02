package app.backlit.ui

import app.backlit.tr
import app.backlit.trn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.backlit.BacklitViewModel
import app.backlit.data.GameEntry
import app.backlit.data.Step
import app.backlit.data.StepKind
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** Quests, bosses and things to find in one game, in the order they were written down. */
@Composable
internal fun Checklist(model: BacklitViewModel, entry: GameEntry, openSheet: (Sheet) -> Unit, modifier: Modifier = Modifier) {
    val groups = StepKind.entries.map { kind -> kind to entry.steps.filter { it.kind == kind }.sortedBy { it.id } }.filter { it.second.isNotEmpty() }
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(20.dp)) {
        AddStep(model, entry.game.id, entry.steps.maxByOrNull { it.id }?.kind ?: StepKind.QUEST)
        if (groups.isEmpty()) Muted(tr("A boss counts your tries, and a set counts what you found."), Modifier, Backlit.body)
        groups.forEach { (kind, steps) ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    SectionTitle(kind.many, Modifier.alignByBaseline())
                    Muted(tr("{1} of {2}", steps.count { it.done }, steps.size), Modifier.alignByBaseline().semantics { contentDescription = tr("{1} of {2} done", steps.count { it.done }, steps.size) })
                }
                Column(Modifier.fillMaxWidth().acrylic().padding(vertical = 4.dp)) {
                    steps.forEachIndexed { i, step ->
                        if (i > 0) HorizontalDivider(Modifier.padding(start = 56.dp, end = 16.dp), color = Backlit.colors.line)
                        StepRow(model, step) { openSheet(Sheet(Sheet.Kind.STEP, step.id)) }
                    }
                }
            }
        }
    }
}

/** What a step says about itself under its name. */
internal fun about(step: Step): String = when (step.kind) {
    StepKind.QUEST -> joinDetails(if (step.done && step.doneOn != null) tr("Done {1}", day(step.doneOn).midway()) else null, step.note)
    StepKind.BOSS -> joinDetails(
        if (step.done) tr("Beaten on try {1}", step.count.coerceAtLeast(1)) else if (step.count == 0) tr("Not tried yet") else trn(step.count, "1 try", "{n} tries"),
        if (step.deaths == 0) null else trn(step.deaths, "1 death", "{n} deaths"), step.note,
    )
    StepKind.COLLECTIBLE -> joinDetails(if (step.total > 0) tr("{1} of {2} found", step.count, step.total) else null, step.note)
}

@Composable
private fun StepRow(model: BacklitViewModel, step: Step, open: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    Checkbox(
        step.done, { model.setDone(step, it) }, Modifier.semantics { contentDescription = step.text },
        colors = CheckboxDefaults.colors(Backlit.colors.ink, Backlit.colors.muted, Backlit.colors.ground),
    )
    Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = tr("Edit"), role = Role.Button, onClick = open).padding(horizontal = 4.dp, vertical = 8.dp)) {
        Text(step.text, color = if (step.done) Backlit.colors.muted else Backlit.colors.ink, style = Backlit.item)
        val more = about(step)
        if (more.isNotEmpty()) Muted(more, Modifier.padding(top = 2.dp), Backlit.meta, 2)
    }
    when {
        step.kind == StepKind.BOSS && !step.done -> TextButton({ model.update(step.copy(count = maxOf(step.count, step.deaths) + 1, deaths = step.deaths + 1)) }, Modifier.heightIn(min = 48.dp)) { Text(tr("Died"), color = Backlit.colors.ink, style = Backlit.nav) }
        step.kind == StepKind.COLLECTIBLE && step.total > 0 && !step.done -> IconAction(Icons.Add, tr("Found one more of {1}", step.text), { model.update(step.copy(count = step.count + 1)) })
    }
}

@Composable
private fun AddStep(model: BacklitViewModel, gameId: Long, last: StepKind) {
    var kind by rememberSaveable(gameId) { mutableStateOf(last) }
    var text by rememberSaveable(gameId) { mutableStateOf("") }
    val add = { if (text.isNotBlank()) { model.addStep(Step(gameId = gameId, kind = kind, text = text)); text = "" } }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) { StepKind.entries.forEach { Chip(kind == it, { kind = it }, it.label, small = true, role = Role.RadioButton) } }
        OutlinedTextField(
            text, { text = it.take(80) }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(20.dp), textStyle = Backlit.body,
            label = { Text(when (kind) { StepKind.QUEST -> tr("What to do"); StepKind.BOSS -> tr("Who to beat"); StepKind.COLLECTIBLE -> tr("What to find") }) },
            trailingIcon = { IconAction(Icons.Add, tr("Add to the checklist"), add, enabled = text.isNotBlank()) },
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { add() }),
        )
    }
}

/** One step in full: its counts and what worked. */
@Composable
internal fun StepForm(step: Step, game: String, save: (Step) -> Unit, delete: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(step.text) }
    var count by rememberSaveable { mutableIntStateOf(step.count) }
    var total by rememberSaveable { mutableIntStateOf(step.total) }
    var deaths by rememberSaveable { mutableIntStateOf(step.deaths) }
    var note by rememberSaveable { mutableStateOf(step.note) }
    var done by rememberSaveable { mutableStateOf(step.done) }
    Typed(text.trim() != step.text || note.trim() != step.note)
    SheetTitle(step.kind.label, game)
    OutlinedTextField(
        text, { text = it.take(80) }, Modifier.fillMaxWidth(), label = { Text(tr("Name")) }, singleLine = true, shape = RoundedCornerShape(20.dp),
        textStyle = Backlit.body, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
    )
    when (step.kind) {
        StepKind.QUEST -> Unit
        StepKind.BOSS -> Column { Count(tr("Tries"), count) { count = it }; Count(tr("Deaths"), deaths) { deaths = it } }
        StepKind.COLLECTIBLE -> Column { Count(tr("Found"), count, if (total > 0) total else 9999) { count = it }; Count(tr("How many there are"), total) { total = it } }
    }
    val counted = step.kind == StepKind.COLLECTIBLE && total > 0
    if (!counted) SwitchRow(if (step.kind == StepKind.BOSS) tr("Beaten") else tr("Done"), done, { done = it; if (it && step.kind == StepKind.BOSS) count = maxOf(count, deaths + 1) })
    OutlinedTextField(
        note, { note = it }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), textStyle = Backlit.body, maxLines = 4,
        label = { Text(if (step.kind == StepKind.BOSS) tr("The winning try (optional)") else tr("Note (optional)")) }, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
    )
    MainButton(tr("Save"), { save(step.copy(text = text, count = count, total = total, deaths = deaths, note = note, done = done, doneOn = step.doneOn.takeIf { step.done })) }, Modifier.fillMaxWidth(), text.isNotBlank())
    TextButton(delete, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(tr("Remove from the checklist"), color = Backlit.colors.ink) }
}

/** A number with a step down and up, that can also be typed. */
@Composable
internal fun Count(label: String, value: Int, most: Int = 9999, change: (Int) -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.weight(1f), style = Backlit.body)
    IconAction(Icons.Minus, tr("One less, {1}", label), { change((value - 1).coerceAtLeast(0)) }, enabled = value > 0)
    BasicTextField(
        "$value", { change(it.filter(Char::isDigit).take(4).toIntOrNull()?.coerceAtMost(most) ?: 0) }, Modifier.width(72.dp).semantics { contentDescription = label },
        textStyle = Backlit.numeral(28).copy(color = Backlit.colors.ink, textAlign = TextAlign.Center), singleLine = true, cursorBrush = SolidColor(Backlit.colors.edge),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
    IconAction(Icons.Add, tr("One more, {1}", label), { change((value + 1).coerceAtMost(most)) }, enabled = value < most)
}
