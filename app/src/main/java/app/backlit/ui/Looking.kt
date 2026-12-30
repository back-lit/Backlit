package app.backlit.ui

import app.backlit.dates
import app.backlit.tr
import app.backlit.trn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.GameEntry
import app.backlit.data.Memory
import app.backlit.data.PlayState
import app.backlit.data.Quiet
import app.backlit.data.Turn
import app.backlit.data.secondThoughts
import java.time.LocalDate
import kotlin.math.abs

private fun weeks(days: Long) = if (days < 60) tr("{1} weeks", days / 7) else tr("{1} months", days / 30)

/** Asks about one game that has been left lying. */
@Composable
internal fun QuietCard(model: BacklitViewModel, quiet: Quiet, open: () -> Unit, drop: () -> Unit, modifier: Modifier = Modifier) {
    val game = quiet.entry.game
    Column(modifier.fillMaxWidth().acrylic()) {
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = tr("Open game"), role = Role.Button, onClick = open).padding(start = 12.dp, end = 20.dp, top = 12.dp, bottom = 8.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Cover(model.covers.art(game), game.title, 12.dp, Modifier.size(48.dp, 64.dp), small = true)
            Column(Modifier.weight(1f)) {
                Text(tr("Still playing {1}?", game.title), style = Backlit.section)
                Muted(tr("Not played for {1}", weeks(quiet.days)), Modifier.padding(top = 2.dp))
            }
        }
        FlowRow(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp), Arrangement.spacedBy(8.dp)) {
            Pill(tr("Still playing"), { model.stillPlaying(quiet.entry) }, does = tr("Keep it and ask again in a month"))
            Pill(tr("Pause it"), { model.pause(quiet.entry) })
            Pill(tr("Drop it"), drop)
        }
    }
}

/** What the user did around this day in other years. */
@Composable
internal fun Memories(model: BacklitViewModel, memories: List<Memory>, open: (Long) -> Unit, modifier: Modifier = Modifier, end: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(top = if (end == null) 20.dp else 0.dp), Arrangement.spacedBy(8.dp)) {
        val title = if (memories.first().exact) tr("On this day") else tr("Around this day")
        if (end == null) SectionTitle(title, Modifier.padding(bottom = 4.dp)) else TopLine(title) { end() }
        memories.forEach { memory ->
            val game = memory.entry.game
            Column(Modifier.fillMaxWidth().acrylic()) {
                Row(
                    Modifier.fillMaxWidth().clickable(onClickLabel = tr("Open game"), role = Role.Button) { open(game.id) }.padding(start = 12.dp, end = 20.dp, top = 12.dp, bottom = 12.dp),
                    Arrangement.spacedBy(12.dp), if (memory.note.length > 80) Alignment.Top else Alignment.CenterVertically,
                ) {
                    Cover(model.covers.art(game), game.title, 12.dp, Modifier.size(48.dp, 64.dp), small = true)
                    Column(Modifier.weight(1f)) {
                        val ago = trn(memory.years, "A year ago", "{n} years ago")
                        Muted(if (memory.exact) ago else "$ago, ${LocalDate.ofEpochDay(memory.on).format(dates("d MMMM"))}", style = Backlit.meta)
                        Text(game.title, Modifier.padding(top = 2.dp), style = Backlit.section, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val did = when (memory.ended) { PlayState.FINISHED -> tr("You finished it"); PlayState.DROPPED -> tr("You dropped it"); else -> null }
                        if (memory.note.isNotEmpty()) Muted(memory.note, Modifier.padding(top = 2.dp), maxLines = 6)
                        if (did != null) Muted(did, Modifier.padding(top = 2.dp))
                    }
                    if (memory.minutes > 0) hoursAndUnit(memory.minutes).let { (value, unit) -> Numeral(value, unit, 24) }
                }
                if (memory.photos.isNotEmpty()) Moments(model, memory.photos, 144.dp, Modifier.padding(bottom = 12.dp), edge = 12.dp)
            }
        }
    }
}

private val monthYear get() = dates("MMMM yyyy")

/** Old scores, one at a time, to be kept or changed. Nothing when there are none. */
@Composable
internal fun SecondThoughts(model: BacklitViewModel, state: AppState, modifier: Modifier = Modifier) {
    val today = LocalDate.now().toEpochDay()
    var skipped by rememberSaveable { mutableStateOf(longArrayOf()) }
    val left = remember(state.entries, skipped) { state.entries.secondThoughts(today).filter { it.game.id !in skipped } }
    val entry = left.firstOrNull() ?: return
    Column(modifier) {
        SectionTitle(tr("Second thoughts"), Modifier.padding(bottom = 12.dp))
        AnimatedContent(entry.game.id, label = "score", transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) using SizeTransform(clip = false) }) { id ->
            // The one that leaves keeps showing its own game.
            val shown = remember(id) { entry }
            Again(model, shown, left.size) { skipped += id }
        }
    }
}

@Composable
private fun Again(model: BacklitViewModel, entry: GameEntry, left: Int, skip: () -> Unit) {
    val game = entry.game
    val before = game.tenths ?: return
    var now by rememberSaveable(game.id) { mutableIntStateOf(before) }
    Slab(Modifier.fillMaxWidth(), padding = PaddingValues(20.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(model.covers.art(game), game.title, 16.dp, Modifier.size(96.dp, 128.dp))
            Column(Modifier.weight(1f)) {
                Text(tr("Is {1} still a {2}?", game.title, score(before)), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = Backlit.currentTitle)
                val given = game.ratedOn?.let { tr("Rated in {1}", LocalDate.ofEpochDay(it).format(monthYear)) } ?: entry.lastPlayedOn?.let { tr("Last played in {1}", LocalDate.ofEpochDay(it).format(monthYear)) }
                Muted(joinDetails(given, entry.minutes.takeIf { it > 0 }?.let(::hours)), Modifier.padding(top = 8.dp))
            }
        }
        if (game.review.isNotBlank()) Muted(game.review, Modifier.padding(top = 16.dp), Backlit.body, 4)
        Spacer(Modifier.height(16.dp))
        RatingField(now, { now = it ?: before }, entry.game.id)
        MainButton(if (now == before) tr("Still a {1}", score(before)) else tr("Change to {1}", score(now)), { if (now == before) model.stand(entry) else model.rerate(entry, now) }, Modifier.fillMaxWidth().padding(top = 20.dp))
        TextButton(skip, Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 48.dp)) { Text(trn(left, "Skip", "Skip, {1} more after this", left - 1), color = Backlit.colors.ink) }
    }
}

/** A game with its first score and what became of it. */
@Composable
internal fun TurnRow(model: BacklitViewModel, turn: Turn, from: String, open: () -> Unit) =
    GameRow(
        model, turn.entry, tr("{1}, now {2}", score(turn.from.tenths), score(turn.entry.game.tenths!!)), from = from,
        end = { Text(difference(turn.by), Modifier.semantics { contentDescription = score(kotlin.math.abs(turn.by)).let { if (turn.by > 0) tr("{1} higher", it) else tr("{1} lower", it) } }, style = Backlit.numeral(24)) }, open = open,
    )
