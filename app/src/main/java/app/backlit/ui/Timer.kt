package app.backlit.ui

import app.backlit.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.backlit.BacklitViewModel
import app.backlit.data.GameEntry
import app.backlit.data.Running
import app.backlit.data.StepKind
import kotlinx.coroutines.delay

/** What the timer says, once a second while it runs. */
@Composable
internal fun rememberMillis(timer: Running): Long {
    val now by produceState(System.currentTimeMillis(), timer) {
        while (!timer.paused) { value = System.currentTimeMillis(); delay(1000) }
    }
    return timer.millis(maxOf(now, timer.at))
}

/** Asks once whether it may show on the lock screen, and starts either way. */
@Composable
internal fun rememberStartTimer(model: BacklitViewModel): (Long) -> Unit {
    val ask = rememberAskToNotify()
    return { id -> ask { model.startTimer(id) } }
}

/** Logging a game that is being played: by hand, or with the time that is running. Where Steam or Xbox counts, only a note is left to add. */
@Composable
internal fun PlayActions(model: BacklitViewModel, entry: GameEntry, timer: Running?, counted: Boolean, openSheet: (Sheet) -> Unit) {
    val game = entry.game
    val start = rememberStartTimer(model)
    // Large words need the whole width.
    val large = LocalDensity.current.fontScale > 1.15f
    val log = { openSheet(Sheet(Sheet.Kind.LOG, game.id)) }
    if (timer != null && timer.gameId == game.id) {
        val left = entry.timeLeft?.minus(timer.minutes())?.takeIf { it > 0 }
        Row(Modifier.padding(bottom = 16.dp), Arrangement.spacedBy(12.dp), Alignment.Bottom) {
            Text(clock(rememberMillis(timer)), Modifier.alignByBaseline(), if (timer.paused) Backlit.colors.muted else Backlit.colors.ink, style = Backlit.numeral(52), maxLines = 1)
            Muted(if (timer.paused) tr("paused") else if (left != null) tr("about {1} left to finish", hours(left)) else tr("this session"), Modifier.weight(1f).alignByBaseline())
        }
        val stop: @Composable (Modifier) -> Unit = { MainButton(tr("Stop and log"), { model.pauseTimer(); log() }, it) }
        val hold: @Composable (Modifier) -> Unit = { if (timer.paused) QuietButton(tr("Resume"), { start(game.id) }, it) else QuietButton(tr("Pause"), model::pauseTimer, it) }
        if (large) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { stop(Modifier.fillMaxWidth()); hold(Modifier.fillMaxWidth()) }
        else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { stop(Modifier.weight(1f)); hold(Modifier) }
    } else if (counted) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        MainButton(tr("Add a note"), log, Modifier.weight(1f))
        QuietButton(tr("Finish"), { openSheet(Sheet(Sheet.Kind.FINISH, game.id)) })
    } else if (large) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MainButton(tr("Log session"), log, Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuietButton(tr("Start timer"), { start(game.id) }, Modifier.weight(1f))
            QuietButton(tr("Finish"), { openSheet(Sheet(Sheet.Kind.FINISH, game.id)) })
        }
    } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        MainButton(tr("Log session"), log, Modifier.weight(1f))
        RoundAction(Icons.Timer, tr("Start the timer"), { start(game.id) }, Modifier.size(52.dp))
        QuietButton(tr("Finish"), { openSheet(Sheet(Sheet.Kind.FINISH, game.id)) })
    }
}

/** Where the user is in a game, in their own words, and what is next on the checklist. */
@Composable
internal fun LeftOff(entry: GameEntry, modifier: Modifier = Modifier) {
    val note = entry.lastNote?.note
    val next = entry.steps.sortedBy { it.id }.firstOrNull { !it.done && it.kind != StepKind.COLLECTIBLE }?.text
    if (note == null && next == null) return
    Column(modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(4.dp)) {
        if (note != null) Line(tr("Left off"), note, 2)
        if (next != null) Line(tr("Next"), next, 1)
    }
}

@Composable
private fun Line(label: String, text: String, lines: Int) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Muted(label, Modifier.width(56.dp * LocalDensity.current.fontScale).alignByBaseline(), maxLines = 1)
    Text(text, Modifier.weight(1f).alignByBaseline(), style = Backlit.secondary, maxLines = lines, overflow = TextOverflow.Ellipsis)
}
