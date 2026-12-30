package app.backlit.ui

import androidx.compose.ui.semantics.customActions
import androidx.compose.foundation.lazy.items
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.Forecast
import app.backlit.data.Shelf
import app.backlit.data.upNext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.map

private val ROW = 88.dp
private val whenDone get() = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())

/** What comes after the games on the go, in the user's own order, and how long all of it will take. */
@Composable
fun QueueScreen(model: BacklitViewModel, state: AppState, openGame: (Long, String) -> Unit, back: () -> Unit) {
    val seen = remember(state.entries) { Forecast(state.entries, LocalDate.now().toEpochDay()) }
    val saved = remember(state.entries) { state.entries.upNext() }
    // While a game is dragged, the order lives here. It is saved when the finger lifts.
    var order by remember(saved) { mutableStateOf(saved) }
    val rest = remember(state.entries) { state.entries.filter { it.game.shelf == Shelf.BACKLOG && it.game.queued == null }.sortedByDescending { it.game.touchedAt } }
    var dragged by remember { mutableStateOf<Long?>(null) }
    var pulled by remember { mutableFloatStateOf(0f) }
    val haptics = LocalHapticFeedback.current
    val step = with(LocalDensity.current) { ROW.toPx() }
    fun move(id: Long, by: Int): Boolean {
        val from = order.indexOfFirst { it.game.id == id }
        val to = from + by
        if (from < 0 || to !in order.indices) return false
        order = order.toMutableList().apply { add(to, removeAt(from)) }
        return true
    }
    val save = { model.queue(order.map { it.game.id }) }

    LightOf(order.firstOrNull()?.let { model.covers.art(it.game) }) { Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Glow()
        LazyColumn(Modifier.widthIn(max = 600.dp).fillMaxSize().systemBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp)) {
            item { PageHeader("Up next", back) }
            if (seen.games > 0) item { Outlook(seen) }
            if (order.isEmpty()) item {
                if (rest.isEmpty()) Empty("Your backlog is empty", "Games you mean to play go there. Then you can put them in order here.") { MainButton("Back", back) }
                else Muted("Nothing is lined up yet. Add games from your backlog below, and drag them into the order you want to play them.", Modifier.padding(bottom = 8.dp), Backlit.body)
            } else item { SectionTitle("Your order", Modifier.padding(top = 8.dp, bottom = 4.dp)) }
            itemsIndexed(order, key = { _, e -> e.game.id }) { i, entry ->
                val id = entry.game.id
                val held = dragged == id
                val ahead = seen.queue.find { it.entry.game.id == id }
                Row(
                    Modifier.then(if (held) Modifier.zIndex(1f) else Modifier.animateItem(tween(180), Springs.slide, tween(120))).fillMaxWidth().heightIn(min = ROW)
                        .graphicsLayer { translationY = if (held) pulled else 0f }
                        .then(if (held) Modifier.clip(RoundedCornerShape(20.dp)).background(Backlit.colors.sheet) else Modifier)
                        .semantics {
                            customActions = listOfNotNull(
                                if (i > 0) CustomAccessibilityAction("Move up") { move(id, -1).also { save() } } else null,
                                if (i < order.lastIndex) CustomAccessibilityAction("Move down") { move(id, 1).also { save() } } else null,
                            )
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${i + 1}", Modifier.width(36.dp), Backlit.colors.muted, style = Backlit.numeral(20), textAlign = TextAlign.Center)
                    Box(Modifier.weight(1f)) {
                        GameRow(model, entry, joinDetails(ahead?.minutes?.let(::hours) ?: "length unknown", ahead?.doneOn?.let { "done in ${LocalDate.ofEpochDay(it).format(DateTimeFormatter.ofPattern("MMM yyyy", Locale.getDefault()))}" }).replaceFirstChar(Char::uppercase)) { openGame(id, "queue") }
                    }
                    IconAction(Icons.Close, "Take ${entry.game.title} out", { model.queue(id, false) }, Modifier.offset(x = 12.dp))
                    Box(
                        Modifier.offset(x = 12.dp).size(48.dp).clearAndSetSemantics {}.pointerInput(id) {
                            detectVerticalDragGestures(
                                onDragStart = { dragged = id; pulled = 0f; haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
                                onDragEnd = { dragged = null; pulled = 0f; save() },
                                onDragCancel = { dragged = null; pulled = 0f; save() },
                            ) { change, by ->
                                change.consume()
                                pulled += by
                                val way = if (pulled > step / 2) 1 else if (pulled < -step / 2) -1 else 0
                                if (way != 0) { if (move(id, way)) { pulled -= way * step; haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) } else pulled = pulled.coerceIn(-step / 2, step / 2) }
                            }
                        },
                        Alignment.Center,
                    ) { Icon(Icons.Grip, null, tint = Backlit.colors.muted) }
                }
            }
            if (rest.isNotEmpty()) {
                item { SectionTitle("In your backlog", Modifier.padding(top = 24.dp, bottom = 4.dp)) }
                items(rest, key = { "rest-${it.game.id}" }) { entry ->
                    GameRow(model, entry, joinDetails(entry.game.lengthHours?.let { "about $it\u00A0h" }, entry.game.genreNames.firstOrNull()).replaceFirstChar(Char::uppercase), end = { IconAction(Icons.Add, "Add ${entry.game.title} to Up next", { model.queue(entry.game.id, true) }, Modifier.offset(x = 12.dp)) }) { openGame(entry.game.id, "queue") }
                }
            }
        }
    } }
}

/** Everything still to play, at the pace of the last weeks. */
@Composable
private fun Outlook(seen: Forecast) = Column(Modifier.padding(top = 12.dp, bottom = 20.dp)) {
    if (seen.guess == null) {
        Numeral("${seen.games}", if (seen.games == 1) "game to go" else "games to go", 64)
        Muted("How long they take is not known yet. Lengths are looked up on their own, and you can type one in under Edit details.", Modifier.padding(top = 8.dp), Backlit.body)
        return@Column
    }
    Numeral("${(seen.minutes + 30) / 60}", "hours to go", 64)
    Text(
        when {
            seen.perWeek <= 0 -> "Log a few sessions to see when you would be done"
            seen.doneOn == null -> "At ${hours(seen.perWeek)} a week, longer than a lifetime"
            else -> "At ${hours(seen.perWeek)} a week, done around ${LocalDate.ofEpochDay(seen.doneOn).format(whenDone)}"
        },
        Modifier.padding(top = 8.dp), style = Backlit.body,
    )
    Muted(
        "Your backlog and the games on the go, ${if (seen.games == 1) "1 game" else "${seen.games} games"}" +
            if (seen.unknown > 0) ". ${if (seen.unknown == 1) "1 has" else "${seen.unknown} have"} no known length and ${if (seen.unknown == 1) "counts" else "count"} as ${hours(seen.guess)}" else "",
        Modifier.padding(top = 4.dp), Backlit.meta,
    )
}
