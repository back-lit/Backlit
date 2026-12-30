package app.backlit.ui

import app.backlit.tr
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.backlit.BacklitViewModel
import app.backlit.data.GameEntry
import app.backlit.data.Mode
import app.backlit.data.Shelf
import kotlin.math.abs
import kotlinx.coroutines.launch

/** A tap opens the game, and holding it brings up what is done most often. While games are being chosen, a tap chooses it or leaves it out. */
@Composable
internal fun Modifier.opens(touch: MutableInteractionSource, hold: (() -> Unit)?, chosen: Boolean? = null, open: () -> Unit) =
    if (chosen != null) toggleable(chosen, touch, ripple(), role = Role.Checkbox) { open() }
    else combinedClickable(touch, ripple(), onClickLabel = tr("Open"), role = Role.Button, onLongClickLabel = hold?.let { tr("Log, rate or move") }, onLongClick = hold, onClick = open)

/** Log, rate and move a game without leaving the list it is in. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.QuickForm(model: BacklitViewModel, entry: GameEntry, counted: Boolean, select: (() -> Unit)?, openSheet: (Sheet) -> Unit) {
    val game = entry.game
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Cover(model.covers.art(game), game.title, 14.dp, Modifier.size(60.dp, 80.dp), small = true)
        Column(Modifier.weight(1f)) {
            SheetTitle(game.title, joinDetails(game.releasedOn?.takeIf { game.shelf == Shelf.WISHLIST }?.let { release(it) }, entry.minutes.takeIf { it > 0 }?.let { tr("{1} played", hours(it)) }))
        }
    }
    Buttons {
        if (entry.current != null) {
            MainButton(if (counted) tr("Add a note") else tr("Log session"), { openSheet(Sheet(Sheet.Kind.LOG, game.id)) }, Modifier.weight(1f))
            QuietButton(tr("Finish"), { openSheet(Sheet(Sheet.Kind.FINISH, game.id)) })
        } else if (entry.playthroughs.isNotEmpty() && game.shelf in listOf(Shelf.FINISHED, Shelf.DROPPED)) {
            MainButton(if (game.tenths == null) tr("Rate it") else tr("Change your rating"), { openSheet(Sheet(Sheet.Kind.RATE, game.id)) }, Modifier.weight(1f))
            QuietButton(tr("Play again"), { openSheet(Sheet(Sheet.Kind.START, game.id)) })
        } else MainButton(if (entry.playthroughs.isEmpty()) tr("Start playing") else tr("Start a new playthrough"), { openSheet(Sheet(Sheet.Kind.START, game.id)) }, Modifier.weight(1f))
    }
    // A first score is given right here. Another one is a decision of its own.
    val scoring by rememberSaveable(game.id) { mutableStateOf(game.tenths == null) }
    if (entry.current == null && entry.playthroughs.isNotEmpty() && game.shelf in listOf(Shelf.FINISHED, Shelf.DROPPED)) Unit
    else if (!scoring) OpenRow(tr("Your rating"), score(game.tenths ?: 0).takeIf { game.tenths != null }, { openSheet(Sheet(Sheet.Kind.RATE, game.id)) }, Modifier.acrylic())
    else if (game.shelf != Shelf.WISHLIST) RatingField(game.tenths, { model.rate(game.id, it) }, game.id)
    Column {
        SectionTitle(tr("Shelf"), Modifier.padding(top = 8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Shelf.entries.forEach { shelf -> Chip(shelf == game.shelf, { moveTo(model, entry, shelf, openSheet) }, shelf.label, small = true) }
        }
    }
    when (game.shelf) {
        Shelf.PLAYING -> Column {
            SectionTitle(tr("How you play it"), Modifier.padding(top = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Mode.entries.forEach { m -> Chip(game.status == m, { model.setMode(game.id, m.takeIf { it != game.status }) }, m.label, small = true) } }
        }
        Shelf.BACKLOG, Shelf.WISHLIST -> SwitchRow(tr("Up next"), game.queued != null, { model.queue(game.id, it) })
        Shelf.DROPPED -> OpenRow(tr("Why you dropped it"), game.dropReason?.label ?: tr("Not said"), { openSheet(Sheet(Sheet.Kind.DROP, game.id)) }, Modifier.acrylic())
        Shelf.FINISHED -> Unit
    }
    if (select != null) TextButton(select, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(tr("Select several games"), color = Backlit.colors.ink) }
}

/** Some shelves need a word first: where it is played, or how it ended. */
internal fun moveTo(model: BacklitViewModel, entry: GameEntry, shelf: Shelf, openSheet: (Sheet) -> Unit) {
    val id = entry.game.id
    if (shelf != entry.game.shelf) when (shelf) {
        Shelf.PLAYING -> if (entry.current != null) model.start(id, "") else openSheet(Sheet(Sheet.Kind.START, id))
        Shelf.FINISHED -> openSheet(Sheet(Sheet.Kind.FINISH, id))
        Shelf.BACKLOG, Shelf.WISHLIST -> model.moveTo(id, shelf)
        Shelf.DROPPED -> openSheet(Sheet(Sheet.Kind.DROP, id))
    }
}

/** How far a row can be pushed, and from where on letting go does something. */
private val REACH = 104.dp
private val ENOUGH = 72.dp

/**
 * A row that can be pushed aside: to the right for what comes next with this game, to the left to move it.
 * It always comes back, as nothing is thrown away here.
 */
@Composable
internal fun Pushed(model: BacklitViewModel, entry: GameEntry, on: Boolean, openSheet: (Sheet) -> Unit, content: @Composable () -> Unit) {
    val game = entry.game
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val at = remember { Animatable(0f) }
    val density = LocalDensity.current
    val (reach, enough) = with(density) { REACH.toPx() to ENOUGH.toPx() }
    val (first, forward) = when {
        entry.current != null -> tr("Log") to { openSheet(Sheet(Sheet.Kind.LOG, game.id)) }
        game.shelf == Shelf.WISHLIST -> tr("I have it") to { model.moveTo(game.id, Shelf.BACKLOG) }
        else -> tr("Play") to { openSheet(Sheet(Sheet.Kind.START, game.id)) }
    }
    val second = { openSheet(Sheet(Sheet.Kind.HELD, game.id)) }
    if (!on) { content(); return }
    Box(
        Modifier.fillMaxWidth().semantics { customActions = listOf(CustomAccessibilityAction(first) { forward(); true }, CustomAccessibilityAction(tr("Move")) { second(); true }) }
            .draggable(
                rememberDraggableState { by ->
                    val was = at.value
                    val to = (was + by).coerceIn(-reach, reach)
                    if (abs(was) < enough && abs(to) >= enough) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                    scope.launch { at.snapTo(to) }
                },
                Orientation.Horizontal,
                onDragStopped = {
                    if (abs(at.value) >= enough) { model.handled(); if (at.value > 0) forward() else second() }
                    at.animateTo(0f, Springs.settle)
                },
            ),
    ) {
        if (at.value != 0f) Text(
            if (at.value > 0) first else tr("Move"),
            Modifier.align(if (at.value > 0) Alignment.CenterStart else Alignment.CenterEnd).width(REACH).padding(horizontal = 12.dp).clearAndSetSemantics {}.graphicsLayer { alpha = (abs(at.value) / enough).coerceAtMost(1f) },
            if (abs(at.value) >= enough) Backlit.colors.ink else Backlit.colors.muted, style = Backlit.nav, textAlign = TextAlign.Center,
        )
        Box(Modifier.graphicsLayer { translationX = at.value }) { content() }
    }
}
