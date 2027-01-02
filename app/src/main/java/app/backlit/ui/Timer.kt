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
