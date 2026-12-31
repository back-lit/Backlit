package app.backlit.ui

import app.backlit.Language
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.backlit.BacklitViewModel
import app.backlit.data.Feel
import app.backlit.dates
import app.backlit.tr
import java.time.LocalDate
import java.time.format.TextStyle
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

// What the sheets that log a session are made of.

/** One line on the dial, in minutes. */
private const val LINE = 5

/** How long it was: the time, which a tap lets type, and under it a dial to slide. */
@Composable
internal fun TimeField(minutes: Int, most: Int, other: Boolean = false, change: (Int) -> Unit) = Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
    var typing by rememberSaveable { mutableStateOf(false) }
    val top = most.coerceAtLeast(1)
    if (typing) Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), Arrangement.spacedBy(12.dp)) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        // Ninety minutes turn into an hour and a half on their own.
        NumberField(tr("Hours"), minutes / 60, 2, Modifier.weight(1f).focusRequester(focus)) { change((it * 60 + minutes % 60).coerceIn(0, top)) }
        NumberField(tr("Minutes"), minutes % 60, 2, Modifier.weight(1f)) { change((minutes / 60 * 60 + it).coerceIn(0, top)) }
    } else {
        val c = Backlit.colors
        val large = LocalDensity.current.fontScale > 1.15f
        Text(
            // The numbers are large and their units small.
            buildAnnotatedString {
                exactly(minutes).split('\u00A0').forEachIndexed { i, part ->
                    if (i % 2 == 0) append(if (i > 0) "\u00A0$part" else part) else withStyle(SpanStyle(c.muted, Backlit.section.fontSize, FontWeight(400))) { append("\u00A0$part") }
                }
            },
            Modifier.clip(RoundedCornerShape(20.dp)).clickable(onClickLabel = tr("Type the time"), role = Role.Button) { typing = true }.padding(horizontal = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
            style = Backlit.numeral(if (other) 32 else if (large) 52 else 72), textAlign = TextAlign.Center, maxLines = 1,
        )
    }
    Dial(minutes, top, if (other) tr("Time on the other day") else tr("Time played"), change)
}

/** A ruler that slides under a mark that stays, five minutes to a line. */
@Composable
private fun Dial(minutes: Int, most: Int, name: String, change: (Int) -> Unit) {
    val c = Backlit.colors
    val haptics = LocalHapticFeedback.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val gap = with(LocalDensity.current) { 11.dp.toPx() }
    val scope = rememberCoroutineScope()
    val tell by rememberUpdatedState(change)
    var told by remember { mutableIntStateOf(minutes) }
    val at = remember { Animatable(minutes.toFloat()) }
    val end by rememberUpdatedState(most)
    LaunchedEffect(most) { at.updateBounds(0f, most.toFloat()) }
    // Typed or added elsewhere, the dial follows. What it said itself it has already reached.
    LaunchedEffect(minutes) { if (minutes != told) { told = minutes; at.snapTo(minutes.toFloat()) } }
    fun near() = ((at.value / LINE).roundToInt() * LINE).coerceIn(0, end)
    fun say() {
        val now = near()
        if (now == told) return
        haptics.performHapticFeedback(if (now % 60 == 0) HapticFeedbackType.SegmentTick else HapticFeedbackType.SegmentFrequentTick)
        told = now
        tell(now)
    }
    Box(
        Modifier.fillMaxWidth().height(64.dp)
            .semantics {
                contentDescription = name
                stateDescription = exactly(minutes)
                progressBarRangeInfo = ProgressBarRangeInfo(minutes.toFloat(), 0f..most.toFloat(), (most / 15 - 1).coerceAtLeast(0))
                setProgress { to -> tell(to.roundToInt().coerceIn(0, end)); true }
            }
            .focusable()
            .draggable(
                rememberDraggableState { by -> scope.launch { at.snapTo((at.value - by / gap * LINE).coerceIn(0f, end.toFloat())); say() } },
                Orientation.Horizontal, reverseDirection = rtl,
                onDragStopped = { speed ->
                    at.animateDecay(-speed / gap * LINE, exponentialDecay(1.6f)) { say() }
                    at.animateTo(near().toFloat(), Springs.settle)
                },
            )
            .drawBehind { ruler(at.value, most, gap, rtl, c.ink, c.edge) },
    )
}

private fun DrawScope.ruler(at: Float, most: Int, gap: Float, rtl: Boolean, ink: Color, mark: Color) {
    val middle = size.width / 2
    val foot = 48.dp.toPx()
    val wide = 1.5.dp.toPx()
    val reach = middle / gap * LINE
    for (line in ceil(((at - reach) / LINE).coerceAtLeast(0f)).toInt()..floor(((at + reach) / LINE).coerceAtMost(most / LINE.toFloat())).toInt()) {
        val far = (line * LINE - at) / LINE * gap
        val high = (if (line % 12 == 0) 32 else if (line % 3 == 0) 22 else 14).dp.toPx()
        // Bright up to the mark, faint after it, and gone at both ends.
        val fade = (1f - abs(far) / middle).coerceIn(0f, 1f).let { (it * 2.4f).coerceAtMost(1f) }
        drawRect(ink.copy(alpha = fade * if (far <= 0f) .9f else .36f), Offset(middle + (if (rtl) -far else far) - wide / 2, foot - high), Size(wide, high))
    }
    val pin = 3.dp.toPx()
    drawRoundRect(mark, Offset(middle - pin / 2, 8.dp.toPx()), Size(pin, 44.dp.toPx()), CornerRadius(pin / 2))
}

/** Seven days to tap, the last of them [last] or today. Any older one is in the calendar. */
@Composable
internal fun WeekField(on: Long?, last: Long, name: String, change: (Long) -> Unit) = Column(Modifier.fillMaxWidth()) {
    val c = Backlit.colors
    val now = LocalDate.now().toEpochDay()
    var open by rememberSaveable { mutableStateOf(false) }
    // The chosen day stays in view, with those around it.
    var end by rememberSaveable { mutableLongStateOf(last) }
    LaunchedEffect(on) { if (on != null && on !in end - 6..end) end = (on + 3).coerceAtMost(now) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Muted(name, Modifier.weight(1f))
        Muted(LocalDate.ofEpochDay(on ?: end).format(dates("MMMM yyyy")))
        IconAction(Icons.Calendar, tr("Choose a day"), { open = true }, Modifier.offset(x = 12.dp))
    }
    Row(Modifier.fillMaxWidth().selectableGroup()) {
        (end - 6..end).forEach { d ->
            val chosen = d == on
            val date = LocalDate.ofEpochDay(d)
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).selectable(chosen, role = Role.RadioButton) { change(d) }.semantics { contentDescription = day(d) },
                Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
            ) {
                Text(
                    date.dayOfWeek.getDisplayName(if (LocalDensity.current.fontScale > 1.15f) TextStyle.NARROW_STANDALONE else TextStyle.SHORT_STANDALONE, Language.locale),
                    Modifier.clearAndSetSemantics {}, if (chosen) c.ink else c.muted, style = Backlit.meta, maxLines = 1,
                )
                Box(Modifier.size(40.dp).then(if (chosen) Modifier.clip(CircleShape).background(c.main) else Modifier), Alignment.Center) {
                    Text("${date.dayOfMonth}", Modifier.clearAndSetSemantics {}, if (chosen) c.onMain else c.ink, style = Backlit.item, maxLines = 1)
                }
            }
        }
    }
    if (open) DayPicker(on, { open = false }) { change(it ?: now) }
}

/** One tap, and the same tap again takes it back. */
@Composable
internal fun FeelField(feel: Feel?, change: (Feel?) -> Unit) = FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
    Feel.entries.forEach { Chip(feel == it, { change(it.takeIf { feel != it }) }, it.label, Modifier.weight(1f)) }
}

/** As many as one session holds. */
private const val MOST = 8

/** The line about where the user left off, with a button for pictures. They are copied into the app, so the originals can go. */
@Composable
internal fun NoteField(model: BacklitViewModel, note: String, change: (String) -> Unit, photos: List<String>, setPhotos: (List<String>) -> Unit) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    val c = Backlit.colors
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val now by rememberUpdatedState(photos)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MOST)) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            busy = true
            val fresh = model.importPhotos(uris.take(MOST - now.size))
            setPhotos(now + fresh)
            busy = false
        }
    }
    TextField(
        note, change, Modifier.fillMaxWidth(), label = { Text(tr("Where did you leave off?")) }, textStyle = Backlit.body, maxLines = 4,
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
        trailingIcon = if (photos.size >= MOST) null else ({
            IconAction(Icons.Photo, if (busy) tr("Adding pictures") else tr("Add pictures"), { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, enabled = !busy)
        }),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent, focusedIndicatorColor = c.ink, unfocusedIndicatorColor = c.muted.copy(alpha = .5f),
            focusedLabelColor = c.muted, unfocusedLabelColor = c.muted, cursorColor = c.ink,
        ),
    )
    if (photos.isNotEmpty()) Moments(model, photos, 120.dp) { gone -> setPhotos(photos - gone) }
}
