package app.backlit.ui

import app.backlit.R
import androidx.compose.ui.res.painterResource
import app.backlit.tr
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil
import kotlin.math.roundToInt
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint

/** The one card: a flat pane of smoked glass with no line around it. The rim of light belongs to the glass that floats. */
@Composable
fun Modifier.acrylic(corner: Dp = CARD): Modifier {
    val c = Backlit.colors
    val shape = RoundedCornerShape(corner)
    return clip(shape).background(remember(c) { Brush.linearGradient(listOf(c.pane, c.paneLow)) }, shape)
}

/** What a finger acts on, on a card or beside one. A step apart from the card in fill, also without a line. */
@Composable
fun Modifier.control(corner: Dp): Modifier = clip(RoundedCornerShape(corner)).background(Backlit.colors.quiet)

val CARD = 24.dp

/** True inside a row that has folded open. */
internal val LocalInPane = compositionLocalOf { false }

@Composable
fun Slab(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(20.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    // Inside a pane there is no second one. What was in it stands on the first.
    // Rows that keep their own distance from the sides do so in there as well.
    val sides = if (padding.calculateLeftPadding(LayoutDirection.Ltr) == 0.dp) 0.dp else 20.dp
    if (LocalInPane.current) return Column(modifier.padding(start = sides, end = sides, top = 4.dp, bottom = 16.dp), content = content)
    val touch = remember { MutableInteractionSource() }
    Column(
        modifier
            .pressScale(touch)
            .acrylic()
            .then(if (onClick != null) Modifier.clickable(touch, androidx.compose.material3.ripple(), role = Role.Button, onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

@Composable
fun Modifier.pressScale(source: MutableInteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .97f else 1f, Springs.touch, label = "press")
    return graphicsLayer { scaleX = scale; scaleY = scale }
}

private val buttonShape = RoundedCornerShape(26.dp)

@Composable
fun MainButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null) {
    val touch = remember { MutableInteractionSource() }
    val c = Backlit.colors
    Button(
        onClick, modifier.pressScale(touch).heightIn(min = 52.dp), enabled, buttonShape,
        colors = ButtonDefaults.buttonColors(c.main, c.onMain, disabledContainerColor = c.quiet, disabledContentColor = c.muted),
        elevation = null, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp), interactionSource = touch,
    ) {
        if (icon != null) Icon(icon, null, Modifier.padding(end = 8.dp).size(20.dp))
        Text(label, style = Backlit.item, textAlign = TextAlign.Center)
    }
}

@Composable
fun QuietButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, sides: Dp = 20.dp, icon: ImageVector? = null) {
    val touch = remember { MutableInteractionSource() }
    val c = Backlit.colors
    Button(
        onClick, modifier.pressScale(touch).heightIn(min = 52.dp), enabled, buttonShape,
        colors = ButtonDefaults.buttonColors(c.quiet, c.ink, disabledContainerColor = c.quiet.copy(alpha = c.quiet.alpha / 2), disabledContentColor = c.muted.copy(alpha = .6f)),
        elevation = null, contentPadding = PaddingValues(horizontal = sides, vertical = 12.dp), interactionSource = touch,
    ) {
        if (icon != null) Icon(icon, null, Modifier.padding(end = 8.dp).size(20.dp))
        Text(label, style = Backlit.item, textAlign = TextAlign.Center)
    }
}

@Composable
fun IconAction(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    IconButton(onClick, modifier.size(48.dp), enabled) { Icon(icon, label, tint = if (enabled) Backlit.colors.ink else Backlit.colors.muted.copy(alpha = .4f)) }
}

/** Buttons side by side. Where large text would break a word, the next one goes on a line of its own. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Buttons(modifier: Modifier = Modifier, content: @Composable FlowRowScope.() -> Unit) =
    FlowRow(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp), content = content)

/** An icon on a round piece of glass. On a picture it is dark enough to hold its icon over anything. */
@Composable
fun RoundAction(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, onArt: Boolean = false) {
    if (onArt) OnArt {
        IconAction(icon, label, onClick, modifier.clip(CircleShape).background(Color(0xFF141014).copy(alpha = .62f)))
    } else IconAction(icon, label, onClick, modifier.control(24.dp))
}

/** One of several choices. The chosen one is filled. */
@Composable
fun Chip(selected: Boolean, onClick: () -> Unit, label: String, modifier: Modifier = Modifier, count: Int? = null, small: Boolean = false, role: Role = Role.Checkbox) {
    val c = Backlit.colors
    val corner = if (small) 18.dp else 22.dp
    val shape = RoundedCornerShape(corner)
    Box(
        modifier.minimumInteractiveComponentSize().then(if (selected) Modifier.clip(shape).background(c.main) else Modifier.control(corner))
            .selectable(selected, role = role, onClick = onClick).heightIn(min = if (small) 36.dp else 44.dp).padding(horizontal = if (small) 14.dp else 16.dp, vertical = if (small) 6.dp else 8.dp),
        Alignment.Center,
    ) {
        Text(
            buildAnnotatedString {
                append(label)
                if (count != null) withStyle(SpanStyle(fontWeight = FontWeight(400))) { append(" $count") }
            },
            color = if (selected) c.onMain else c.ink, style = Backlit.nav,
        )
    }
}

/** A small button. The visible pill is lower than its 48 dp touch area. */
@Composable
fun Pill(
    label: String, onClick: () -> Unit, modifier: Modifier = Modifier, count: Int? = null, icon: ImageVector? = null,
    does: String? = null, role: Role = Role.Button,
) {
    Box(modifier.clip(RoundedCornerShape(18.dp)).clickable(onClickLabel = does, role = role, onClick = onClick).heightIn(min = 48.dp), Alignment.Center) {
        Row(
            Modifier.control(18.dp).padding(start = 16.dp, end = if (icon != null) 10.dp else 16.dp, top = 8.dp, bottom = 8.dp),
            Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
        ) {
            Text(
                buildAnnotatedString {
                    append(label)
                    if (count != null) withStyle(SpanStyle(fontWeight = FontWeight(400))) { append(" $count") }
                },
                style = Backlit.nav,
            )
            if (icon != null) Icon(icon, null, Modifier.size(16.dp))
        }
    }
}

/** Two or three views of the same thing, side by side in one piece of glass. */
@Composable
fun Segments(labels: List<String>, chosen: Int, choose: (Int) -> Unit, modifier: Modifier = Modifier, tight: Boolean = labels.size > 3, icons: List<ImageVector> = emptyList()) {
    val c = Backlit.colors
    Row(modifier.fillMaxWidth().control(28.dp).padding(4.dp).selectableGroup()) {
        labels.forEachIndexed { i, label ->
            Box(
                // Four of them leave no room to be equal once the text is large.
                Modifier.weight(if (labels.size > 3) label.length + 3f else 1f).clip(RoundedCornerShape(24.dp)).then(if (i == chosen) Modifier.background(c.main) else Modifier)
                    .selectable(i == chosen, role = Role.Tab) { choose(i) }.heightIn(min = 48.dp).padding(horizontal = if (tight) 4.dp else 12.dp),
                Alignment.Center,
            ) {
                val ink = if (i == chosen) c.onMain else c.ink
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    // Large text needs the room for itself.
                    if (LocalDensity.current.fontScale < 1.2f) icons.getOrNull(i)?.let { Icon(it, null, Modifier.size(18.dp), ink) }
                    Text(label, color = ink, style = Backlit.nav, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/** Title row of a page that was opened from another. */
@Composable
fun PageHeader(title: String, back: () -> Unit, modifier: Modifier = Modifier, onArt: Boolean = false, actions: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        RoundAction(Icons.Back, tr("Back"), back, onArt = onArt)
        Text(title, Modifier.weight(1f).semantics { heading() }, style = Backlit.currentTitle.copy(fontWeight = FontWeight(400)), maxLines = 2, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

/** A light numeral with its unit beside it. */
@Composable
fun Numeral(value: String, unit: String, size: Int, modifier: Modifier = Modifier, unitStyle: androidx.compose.ui.text.TextStyle = Backlit.body) {
    val c = Backlit.colors
    Text(
        buildAnnotatedString {
            append(value)
            if (unit.isNotEmpty()) withStyle(SpanStyle(c.muted, unitStyle.fontSize, FontWeight(400))) { append("\u00A0$unit") }
        },
        modifier, c.ink, style = Backlit.numeral(size),
    )
}

@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.semantics { heading() }, style = Backlit.screenTitle)
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.semantics { heading() }, style = Backlit.section)
}

@Composable
fun Muted(text: String, modifier: Modifier = Modifier, style: androidx.compose.ui.text.TextStyle = Backlit.secondary, maxLines: Int = Int.MAX_VALUE) {
    Text(text, modifier, Backlit.colors.muted, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

/**
 * The signature. Ten acrylic blocks, one per point, set by tapping or dragging in tenths.
 * [onDrag] says where the finger is, before the score is settled.
 */
@Composable
fun RatingBlocks(tenths: Int?, onChange: (Int?) -> Unit, modifier: Modifier = Modifier, onDrag: (Int?) -> Unit = {}) {
    val haptics = LocalHapticFeedback.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var dragged by remember { mutableStateOf<Int?>(null) }
    val shown = dragged ?: tenths ?: 0
    val change by rememberUpdatedState(onChange)
    val say by rememberUpdatedState(onDrag)
    var focused by remember { mutableStateOf(false) }
    val ring = Backlit.colors.ink

    fun valueAt(x: Float, width: Int): Int {
        val along = if (rtl) width - x else x
        return ceil(along / width * 100).toInt().coerceIn(1, 100)
    }

    Row(
        modifier
            .fillMaxWidth()
            .height(48.dp)
            // By keyboard: arrows go in halves, with Shift in tenths, and a digit is a score.
            .onKeyEvent { key ->
                val now = tenths ?: 0
                val by = if (key.isShiftPressed) 1 else 5
                val next = when (key.key) {
                    Key.DirectionRight -> now + if (rtl) -by else by
                    Key.DirectionLeft -> now + if (rtl) by else -by
                    Key.Delete, Key.Backspace -> 0
                    Key.Zero, Key.NumPad0 -> 100
                    else -> "123456789".indexOf(key.utf16CodePoint.toChar()).takeIf { it >= 0 }?.let { it * 10 + 10 } ?: return@onKeyEvent false
                }.coerceIn(0, 100)
                if (key.type == KeyEventType.KeyDown && next != now) onChange(next.takeIf { it > 0 })
                true
            }
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .drawBehind { if (focused) drawRoundRect(ring, Offset(-4.dp.toPx(), -4.dp.toPx()), Size(size.width + 8.dp.toPx(), size.height + 8.dp.toPx()), CornerRadius(14.dp.toPx()), Stroke(2.dp.toPx())) }
            .semantics {
                contentDescription = tr("Your rating")
                stateDescription = tenths?.let { tr("{1} out of 10", score(it)) } ?: tr("Not rated")
                // A screen reader moves in halves. The buttons beside the score move in tenths.
                progressBarRangeInfo = ProgressBarRangeInfo((tenths ?: 0) / 10f, 0f..10f, 19)
                setProgress { target ->
                    val next = (target * 10).roundToInt().coerceIn(0, 100)
                    if (next == (tenths ?: 0)) false else {
                        onChange(next.takeIf { it > 0 })
                        true
                    }
                }
            }
            .pointerInput(rtl) {
                detectTapGestures { at ->
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    change(valueAt(at.x, size.width))
                }
            }
            .pointerInput(rtl) {
                detectHorizontalDragGestures(
                    onDragStart = { dragged = valueAt(it.x, size.width); say(dragged) },
                    onDragCancel = { dragged = null; say(null) },
                    onDragEnd = {
                        dragged?.let { change(it) }
                        dragged = null
                        say(null)
                    },
                ) { pointer, _ ->
                    pointer.consume()
                    val value = valueAt(pointer.position.x, size.width)
                    if (value != dragged) {
                        // A tick at every half. One at every tenth would only buzz.
                        val ticks = (value + 4) / 5 != ((dragged ?: value) + 4) / 5
                        dragged = value
                        say(value)
                        if (ticks) haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                    }
                }
            },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        repeat(10) { i ->
            val target = ((shown - i * 10) / 10f).coerceIn(0f, 1f)
            // While dragging, the light stays under the finger. Otherwise it settles.
            val animated by animateFloatAsState(target, Springs.settle, label = "block")
            Block(if (dragged != null) target else animated.coerceIn(0f, 1f), Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun Block(fill: Float, modifier: Modifier) {
    val c = Backlit.colors
    Box(modifier.clip(RoundedCornerShape(8.dp)).background(c.quiet)) {
        if (fill > 0f) Box(Modifier.fillMaxHeight().fillMaxWidth(fill).background(c.edge))
    }
}

/** An empty screen that says what goes here and offers the way to fill it. */
@Composable
fun Empty(title: String, text: String, modifier: Modifier = Modifier, actions: @Composable ColumnScope.() -> Unit = {}) {
    Slab(modifier.fillMaxWidth(), padding = PaddingValues(24.dp)) {
        Text(title, style = Backlit.currentTitle)
        if (text.isNotEmpty()) Muted(text, Modifier.padding(top = 8.dp).widthIn(max = 420.dp), Backlit.body)
        Spacer(Modifier.height(20.dp))
        actions()
    }
}

/** The rating blocks as a picture, for places where the score cannot be changed. */
@Composable
fun ScoreBlocks(tenths: Int, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth().height(36.dp), Arrangement.spacedBy(4.dp)) {
    repeat(10) { Block(((tenths - it * 10) / 10f).coerceIn(0f, 1f), Modifier.weight(1f).fillMaxHeight()) }
}

@Composable
fun SwitchRow(label: String, on: Boolean, change: (Boolean) -> Unit, modifier: Modifier = Modifier, under: String = "") {
    Row(
        modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = change).heightIn(min = 56.dp).padding(vertical = 8.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = Backlit.body)
            if (under.isNotEmpty()) Muted(under, Modifier.padding(top = 2.dp), Backlit.meta)
        }
        Switch(on, null)
    }
}

/** A row that opens a page, with what is on it. */
@Composable
fun OpenRow(label: String, detail: String?, open: () -> Unit, modifier: Modifier = Modifier, under: String = "", edge: Dp = 20.dp) {
    Row(
        modifier.fillMaxWidth().clickable(role = Role.Button, onClick = open).heightIn(min = 56.dp).padding(horizontal = edge, vertical = 8.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = Backlit.item)
            if (under.isNotEmpty()) Muted(under, Modifier.padding(top = 2.dp), Backlit.meta, 3)
        }
        if (detail != null) Muted(detail)
        Icon(Icons.Next, null, Modifier.size(20.dp))
    }
}

/** A sideways row that keeps its swipe to itself, also at its ends. Without this the page under it would turn. */
fun Modifier.keepsSwipe() = nestedScroll(object : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = available.copy(y = 0f)
    override suspend fun onPostFling(consumed: Velocity, available: Velocity) = available.copy(y = 0f)
})

/** Cuts the empty room a font keeps above and below its digits, which is a lot at this size. What follows can then sit close. */
fun Modifier.snug(size: Int) = layout { text, room ->
    val placed = text.measure(room)
    val top = placed[FirstBaseline] - (size * .72f).sp.roundToPx()
    layout(placed.width, placed[LastBaseline] - top) { placed.place(0, -top) }
}

/** A circle that fills with the accent, clockwise from the top. */
@Composable
fun Ring(part: Float, size: Dp, stroke: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit = {}) {
    val c = Backlit.colors
    Box(modifier.size(size).drawBehind {
        val line = Stroke(stroke.toPx(), cap = StrokeCap.Butt)
        val at = Offset(line.width / 2, line.width / 2)
        val room = Size(this.size.width - line.width, this.size.height - line.width)
        drawArc(c.quiet, 0f, 360f, false, at, room, style = line)
        if (part > 0f) drawArc(c.edge, -90f, 360f * part.coerceAtMost(1f), false, at, room, style = line)
    }, Alignment.Center) { content() }
}

/** A row with more to it, which folds out in place. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FoldRow(label: String, detail: String?, open: Boolean, toggle: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val turn by animateFloatAsState(if (open) 180f else 0f, Springs.settle, label = "fold")
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = if (open) tr("Close") else tr("Open"), onClick = toggle).semantics { stateDescription = if (open) tr("Open") else tr("Closed") }
            .heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 8.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        // What does not fit beside the name goes under it.
        FlowRow(Modifier.weight(1f), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) { Text(label, Modifier.padding(end = 8.dp), style = Backlit.item); if (detail != null) Muted(detail) }
        Icon(Icons.Down, null, Modifier.size(20.dp).graphicsLayer { rotationZ = turn })
    }
    AnimatedVisibility(open, enter = expandVertically(Springs.fold) + fadeIn(tween(220)), exit = shrinkVertically(Springs.fold) + fadeOut(tween(120))) {
        CompositionLocalProvider(LocalInPane provides true) { Column(Modifier.fillMaxWidth().padding(bottom = 4.dp), content = content) }
    }
}

/** The name, drawn with the B of the logo. */
@Composable
fun Wordmark(width: Dp, modifier: Modifier = Modifier, color: Color = Backlit.colors.ink) =
    Icon(painterResource(R.drawable.wordmark), "Backlit", modifier.size(width, width * 56 / 289), color)
