package app.backlit.ui

import app.backlit.Language
import app.backlit.tr
import app.backlit.trn
import androidx.compose.foundation.lazy.items
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.Extra
import app.backlit.data.YearReview
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import kotlin.math.max
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** One year: what it came to, its goal and its challenges. */
@Composable
internal fun YearPart(
    model: BacklitViewModel, state: AppState, openGame: (Long, String) -> Unit, open: (String) -> Unit, back: () -> Unit,
    /** Whether every other part is there already. */ complete: Boolean, parts: @Composable () -> Unit,
) {
    val now = LocalDate.now().year
    var year by rememberSaveable { mutableIntStateOf(now) }
    var setting by rememberSaveable { mutableStateOf(false) }
    val years = remember(state.entries, state.challenges) { (YearReview.years(state.entries) + state.challenges.map { it.year }).distinct().sortedDescending() }
    val review = remember(state.entries, year) { YearReview(state.entries, year) }
    val goal = state.preferences.goal
    val layer = rememberGraphicsLayer()
    val scope = rememberCoroutineScope()

    LightOf(review.mostPlayed?.let { model.covers.art(it.game) }) {
        val c = Backlit.colors
        Box(Modifier.fillMaxSize()) {
            Glow()
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).systemBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.widthIn(max = 600.dp).padding(bottom = 32.dp)) {
                    PageHeader(tr("Statistics"), back, Modifier.padding(horizontal = 20.dp)) {
                        if (review.played.isNotEmpty()) RoundAction(Icons.Share, tr("Share this year"), {
                            scope.launch { model.share(layer.toImageBitmap().asAndroidBitmap(), "$year") }
                        })
                    }
                    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp), Arrangement.spacedBy(12.dp)) {
                        parts()
                        if (years.size > 1) Strip(8.dp) { items(years) { y -> Chip(year == y, { year = y }, "$y", small = true, role = Role.RadioButton) } }
                    }
                    Poster(
                        model, review, goal.takeIf { year == now } ?: 0, { setting = true }, { openGame(it, "year") },
                        // The picture that is shared gets the light of the room behind it.
                        Modifier.drawWithContent {
                            layer.record { glow(c); this@drawWithContent.drawContent() }
                            drawContent()
                        },
                    )
                    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp), Arrangement.spacedBy(12.dp)) {
                        if (review.played.isNotEmpty()) Column(Modifier.fillMaxWidth().acrylic()) {
                            OpenRow(tr("Recap"), null, { open("recap/$year/0") })
                            if (state.preferences.shows(Extra.AWARDS)) {
                                HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = c.line)
                                OpenRow(tr("Your awards"), null, { open("awards/$year") }, under = tr("Game, story, art and soundtrack of the year"))
                            }
                        }
                        if (year == now && goal == 0) Slab(Modifier.fillMaxWidth(), onClick = { setting = true }) {
                            SectionTitle(tr("Goal"))
                            Muted(tr("Choose how many games to finish this year"), Modifier.padding(top = 4.dp), Backlit.body)
                        }
                        if (state.ready(Extra.CHALLENGES)) ChallengesPart(model, state, year)
                        if (!complete) Muted(tr("More appears here once you have logged three days and scored three games."), Modifier.padding(4.dp), Backlit.meta)
                        Muted(tr("Hours count logged sessions only."), Modifier.padding(4.dp), Backlit.meta)
                    }
                }
            }
        }
    }

    if (setting) LightOf(review.mostPlayed?.let { model.covers.art(it.game) }) { SheetFrame({ setting = false }) { leave ->
        var games by rememberSaveable { mutableIntStateOf(if (goal > 0) goal else 12) }
        SheetTitle(tr("Goal for each year"), tr("How many games you want to finish"))
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            IconAction(Icons.Minus, tr("One less"), { games = (games - 1).coerceAtLeast(1) })
            Text("$games", Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, style = Backlit.numeral(44), textAlign = TextAlign.Center)
            IconAction(Icons.Add, tr("One more"), { games = (games + 1).coerceAtMost(365) })
        }
        MainButton(tr("Save goal"), { model.setGoal(games); leave() }, Modifier.fillMaxWidth())
        if (goal > 0) QuietButton(tr("Remove goal"), { model.setGoal(0); leave() }, Modifier.fillMaxWidth())
    } }
}

/** The part that is shared as an image, so what is on screen is exactly what gets sent. */
@Composable
private fun Poster(model: BacklitViewModel, review: YearReview, goal: Int, editGoal: () -> Unit, openGame: (Long) -> Unit, modifier: Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp), Arrangement.spacedBy(12.dp)) {
        if (review.played.isEmpty()) {
            Text("${review.year}", style = Backlit.numeral(88))
            Muted(tr("Nothing logged or finished in {1}", review.year), style = Backlit.body)
        } else {
            Column(Modifier.padding(bottom = 8.dp).semantics(mergeDescendants = true) {}) {
                val (value, unit) = hoursAndUnit(review.minutes / 60 * 60 + if (review.minutes < 60) review.minutes else 0)
                Text(value, Modifier.snug(88), style = Backlit.numeral(88), maxLines = 1)
                Muted(if (unit == "h") if (value == "1") tr("hour logged in {1}", review.year) else tr("hours logged in {1}", review.year) else tr("minutes logged in {1}", review.year), Modifier.padding(top = 12.dp), Backlit.section)
            }
            if (review.minutes > 0 || review.finishes > 0) Months(review)
        }
        if (goal > 0) Goal(review.finishes, goal, review.year, editGoal)
        if (review.played.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Figure("${review.daysPlayed}", trn(review.daysPlayed, "day played", "days played"), Modifier.weight(1f))
                Figure("${review.finishes}", trn(review.finishes, "game finished", "games finished"), Modifier.weight(1f))
            }
            SectionTitle(tr("Your top games"), Modifier.padding(top = 8.dp))
            review.top.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { entry ->
                        val game = entry.game
                        Cover(
                            model.covers.art(game), game.title, 18.dp,
                            Modifier.travels("year-${game.id}").weight(1f).aspectRatio(2 / 3f).clip(RoundedCornerShape(18.dp))
                                .clickable(onClickLabel = tr("Open game"), role = Role.Button) { openGame(game.id) }.semantics { text = AnnotatedString(game.title) },
                            titled = true, badge = game.tenths?.let(::score),
                        )
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        Muted(tr("Logged in Backlit"), Modifier.padding(top = 4.dp), Backlit.meta)
    }
}

/** The year as one line, by hours or by games finished. Drag along it, or tap a month. */
@Composable
private fun Months(review: YearReview) {
    val c = Backlit.colors
    val both = review.minutes > 0 && review.finishes > 0
    var finishes by rememberSaveable(review.year) { mutableStateOf(review.minutes == 0) }
    val values = if (finishes) review.finishedIn else review.months
    // The line stops at this month. What has not been yet is not a zero.
    val last = if (review.year == LocalDate.now().year) LocalDate.now().monthValue - 1 else 11
    var shown by rememberSaveable(review.year, finishes) { mutableIntStateOf(values.indexOf(values.max())) }
    val grown = remember(review.year, finishes) { Animatable(0f) }
    LaunchedEffect(review.year, finishes) { grown.animateTo(1f, androidx.compose.animation.core.spring(1f, 90f)) }
    val haptics = LocalHapticFeedback.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    fun name(month: Int, style: TextStyle) = Month.of(month + 1).getDisplayName(style, Language.locale)
    fun said(month: Int): Pair<String, String> = if (finishes) "${values[month]}" to (trn(values[month], "game finished", "games finished"))
        else hoursAndUnit(values[month]).let { (value, unit) -> value to if (unit == "m") tr("minutes") else if (value == "1") tr("hour") else tr("hours") }
    val point by rememberUpdatedState { x: Float, width: Int ->
        val month = ((if (rtl) width - x else x) / width * 12).toInt().coerceIn(0, last)
        if (month != shown) { shown = month; haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick) }
    }

    Column {
        if (both) Segments(listOf(tr("Hours"), tr("Finished")), if (finishes) 1 else 0, { finishes = it == 1 }, Modifier.padding(bottom = 24.dp))
        val (value, unit) = said(shown)
        Numeral(value, tr("{1} in {2}", unit, name(shown, TextStyle.FULL_STANDALONE)), 36, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        Box(
            Modifier.fillMaxWidth().height(184.dp).clearAndSetSemantics {}
                .pointerInput(Unit) { detectTapGestures { point(it.x, size.width) } }
                .pointerInput(Unit) { detectHorizontalDragGestures(onDragStart = { point(it.x, size.width) }) { at, _ -> at.consume(); point(at.position.x, size.width) } }
                .drawBehind { line(c, values, last, shown, grown.value, rtl) },
        )
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            repeat(12) { month ->
                val chosen = month == shown
                Box(
                    Modifier.weight(1f).height(48.dp).selectable(chosen, remember { MutableInteractionSource() }, null, enabled = month <= last, role = Role.Tab) { shown = month }
                        .semantics { contentDescription = name(month, TextStyle.FULL_STANDALONE) + if (month <= last) said(month).let { (value, unit) -> ", $value $unit" } else ", " + tr("still to come") },
                    Alignment.TopCenter,
                ) {
                    Box(Modifier.size(28.dp).then(if (chosen) Modifier.clip(CircleShape).background(c.main) else Modifier), Alignment.Center) {
                        Text(
                            name(month, TextStyle.NARROW_STANDALONE), Modifier.clearAndSetSemantics {}, if (chosen) c.onMain else if (month <= last) c.muted else c.muted.copy(alpha = .5f),
                            style = Backlit.meta.copy(fontWeight = FontWeight(if (chosen) 600 else 400)), maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/** The line, the light under it, and a knob on the [shown] month with a dashed drop to its letter. */
private fun DrawScope.line(c: Smoke, values: List<Int>, last: Int, shown: Int, grown: Float, rtl: Boolean) {
    val top = 24.dp.toPx()
    val foot = size.height - 16.dp.toPx()
    val most = values.max().coerceAtLeast(1)
    val points = (0..last).map { Offset((it + .5f) / 12 * size.width, foot - (foot - top) * values[it] / most) }
    val path = Path().apply {
        moveTo(points[0].x, points[0].y)
        val third = size.width / 36
        // Flat at every peak and dip, so the line never goes past what was played.
        fun slope(i: Int) = if (i == 0 || i == last || (points[i + 1].y - points[i].y) * (points[i].y - points[i - 1].y) <= 0) 0f else (points[i + 1].y - points[i - 1].y) / 6
        for (i in 0 until last) cubicTo(points[i].x + third, points[i].y + slope(i), points[i + 1].x - third, points[i + 1].y - slope(i + 1), points[i + 1].x, points[i + 1].y)
    }
    scale(if (rtl) -1f else 1f, 1f) {
        clipRect(right = size.width * grown) {
            if (last > 0) {
                val under = Path().apply { addPath(path); lineTo(points[last].x, size.height); lineTo(points[0].x, size.height); close() }
                drawPath(under, Brush.verticalGradient(listOf(c.edge.copy(alpha = .20f), c.edge.copy(alpha = 0f)), top, size.height))
                drawPath(path, c.edge, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            val at = points[shown.coerceAtMost(last)]
            drawLine(c.muted, at.copy(y = at.y + 12.dp.toPx()), at.copy(y = size.height), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 5.dp.toPx())))
            drawCircle(c.ground, 8.dp.toPx(), at)
            drawCircle(c.edge, 8.dp.toPx(), at, style = Stroke(5.dp.toPx()))
        }
    }
}

@Composable
private fun Figure(value: String, label: String, modifier: Modifier) = Slab(modifier.semantics(mergeDescendants = true) {}) {
    Text(value, style = Backlit.numeral(44))
    Muted(label, Modifier.padding(top = 4.dp))
}

/** How much of the year's goal is done. */
@Composable
private fun Goal(finished: Int, goal: Int, year: Int, edit: () -> Unit) = Slab(Modifier.fillMaxWidth(), onClick = edit) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Muted(tr("Goal for {1}", year))
            Text(tr("{1} of {2} finished", finished, goal), Modifier.padding(top = 4.dp), style = Backlit.currentTitle.copy(fontWeight = FontWeight(400)))
        }
        Ring(finished / goal.toFloat(), 72.dp, 7.dp) { Text("${finished * 100 / goal}%", style = Backlit.item) }
    }
}
