package app.backlit.ui

import app.backlit.within
import app.backlit.tr
import app.backlit.trn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.backlit.BacklitViewModel
import app.backlit.data.Feel
import app.backlit.data.GameEntry
import app.backlit.data.Session
import app.backlit.data.Gap

/** The log of one game. Once there is something to read or look at in it, the same time can be read back as a story. */
@Composable
fun LogPart(model: BacklitViewModel, entry: GameEntry, gap: Gap?, open: (Sheet) -> Unit, modifier: Modifier = Modifier) = Column(modifier, Arrangement.spacedBy(16.dp)) {
    val told = entry.playthroughs.any { p -> p.sessions.any { it.note.isNotBlank() || it.photoFiles.isNotEmpty() } }
    var story by rememberSaveable { mutableStateOf(false) }
    if (told) Segments(listOf(tr("Sessions"), tr("Story")), if (story) 1 else 0, { story = it == 1 }, Modifier.padding(horizontal = 20.dp))
    if (told && story) Story(model, entry, open) else PlayLog(entry, gap, { model.catchUp(entry) }, open, Modifier.padding(horizontal = 20.dp))
}

/** What the user wrote and kept, from the first day to the last. */
@Composable
private fun Story(model: BacklitViewModel, entry: GameEntry, open: (Sheet) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(28.dp)) {
    val several = entry.playthroughs.size > 1
    entry.playthroughs.sortedBy { it.playthrough.id }.forEach { item ->
        val said = item.sessions.filter { it.note.isNotBlank() || it.photoFiles.isNotEmpty() }.sortedWith(compareBy({ it.playedOn }, { it.id }))
        if (said.isEmpty()) return@forEach
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            if (several) SectionTitle(playthroughName(entry.ordinalOf(item.playthrough.id)), Modifier.padding(horizontal = 20.dp))
            said.forEach { s ->
                // How far in it was says more than the date alone.
                val before = item.playthrough.startingMinutes + item.sessions.filter { it.playedOn < s.playedOn || it.playedOn == s.playedOn && it.id <= s.id }.sumOf { it.minutes }
                Column(Modifier.fillMaxWidth().clickable(onClickLabel = tr("Edit session"), role = Role.Button) { open(Sheet(Sheet.Kind.SESSION, s.id)) }, Arrangement.spacedBy(8.dp)) {
                    Muted(joinDetails(span(s), before.takeIf { it > 0 }?.let { tr("{1} in", hours(it)) }, s.feel?.label?.within()), Modifier.padding(horizontal = 20.dp), Backlit.meta)
                    if (s.note.isNotBlank()) Text(s.note, Modifier.padding(horizontal = 20.dp), style = Backlit.body)
                    if (s.photoFiles.isNotEmpty()) Moments(model, s.photoFiles, 200.dp, edge = 20.dp)
                }
            }
        }
    }
}

/** How each evening was, from the first to the last: the taller, the better. */
@Composable
private fun Feelings(sessions: List<Session>) {
    val felt = sessions.filter { it.feel != null }.sortedWith(compareBy({ it.playedOn }, { it.id })).mapNotNull { it.feel }
    if (felt.isEmpty()) return
    val counts = Feel.entries.mapNotNull { f -> felt.count { it == f }.takeIf { it > 0 }?.let { "$it ${f.word}" } }
    val c = Backlit.colors
    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp), Alignment.Bottom) {
        Muted(counts.joinToString(", ").replaceFirstChar(Char::uppercase), Modifier.weight(1f), Backlit.meta)
        if (felt.size > 1) Row(Modifier.height(20.dp), Arrangement.spacedBy(4.dp), Alignment.Bottom) {
            felt.takeLast(24).forEach { f ->
                Box(Modifier.size(4.dp, when (f) { Feel.GREAT -> 20.dp; Feel.FINE -> 12.dp; Feel.SLOG -> 4.dp }).clip(RoundedCornerShape(2.dp)).background(if (f == Feel.GREAT) c.edge else c.muted))
            }
        }
    }
}

/** "Great: up to the summit". */
fun told(s: Session): String = listOfNotNull(s.feel?.label, s.note.ifBlank { null }).joinToString(": ")

/** The day of an entry, or the days it can have been. */
fun span(s: Session): String = if (s.since == null) day(s.playedOn) else tr("{1} to {2}", day(s.since), day(s.playedOn).midway())

/** All the time in one game: each playthrough, newest first, with the sessions that make it up. */
@Composable
private fun PlayLog(entry: GameEntry, gap: Gap?, catchUp: () -> Unit, open: (Sheet) -> Unit, modifier: Modifier = Modifier) = Slab(modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)) {
    if (entry.minutes > 0) hoursAndUnit(entry.minutes).let { (value, unit) -> Numeral(value, tr("{1} played", unit), 44) }
    else Muted(tr("No time logged yet"), style = Backlit.body)
    if (gap != null) Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Muted(tr("{1} counts {2}", gap.service, hours(gap.total)), Modifier.weight(1f))
        Pill(tr("Add {1}", hours(gap.minutes)), catchUp)
    }
    val several = entry.playthroughs.size > 1
    entry.playthroughs.sortedByDescending { it.playthrough.id }.forEach { item ->
        val p = item.playthrough
        val edit = { open(Sheet(Sheet.Kind.PLAYTHROUGH, p.id)) }
        Column {
            Row(
                Modifier.fillMaxWidth().clickable(onClickLabel = tr("Edit playthrough"), role = Role.Button, onClick = edit).heightIn(min = 48.dp).padding(vertical = 8.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(if (several) playthroughName(entry.ordinalOf(p.id)) else p.platform.ifBlank { tr("Playthrough") }, style = Backlit.section)
                    val details = joinDetails(p.platform.takeIf { several }, item.minutes.takeIf { several && it > 0 }?.let(::hours), status(p).replaceFirstChar(Char::lowercase)).replaceFirstChar(Char::uppercase)
                    if (details.isNotEmpty()) Muted(details, Modifier.padding(top = 2.dp), Backlit.meta)
                }
                Icon(Icons.Next, null, Modifier.size(16.dp), Backlit.colors.muted)
            }
            Feelings(item.sessions)
            Sessions(item.sessions) { open(Sheet(Sheet.Kind.SESSION, it)) }
            if (p.startingMinutes > 0) {
                HorizontalDivider(color = Backlit.colors.line)
                Row(
                    Modifier.fillMaxWidth().clickable(onClickLabel = tr("Edit playthrough"), role = Role.Button, onClick = edit).heightIn(min = 48.dp).padding(vertical = 8.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                ) {
                    Muted(tr("Before logging"), Modifier.weight(1f))
                    Text(exactly(p.startingMinutes), style = Backlit.secondary)
                }
            }
        }
    }
}

@Composable
fun Sessions(sessions: List<Session>, open: (Long) -> Unit) {
    sessions.sortedWith(compareByDescending<Session> { it.playedOn }.thenByDescending { it.id }).forEach { s ->
        HorizontalDivider(color = Backlit.colors.line)
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = tr("Edit session"), role = Role.Button) { open(s.id) }.heightIn(min = 48.dp).padding(vertical = 8.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(span(s), style = Backlit.secondary)
                val more = joinDetails(tr("Exact day unknown").takeIf { s.since != null }, told(s).ifBlank { s.source.takeIf { s.since == null } }, s.photoFiles.size.takeIf { it > 0 }?.let { trn(it, "1 picture", "{n} pictures") })
                if (more.isNotEmpty()) Muted(more, style = Backlit.meta, maxLines = 2)
            }
            if (s.minutes > 0) Text(exactly(s.minutes), style = Backlit.secondary)
        }
    }
}
