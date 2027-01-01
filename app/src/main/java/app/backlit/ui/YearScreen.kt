package app.backlit.ui

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.material3.Icon
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.BoxWithConstraints
import app.backlit.data.GameEntry
import app.backlit.Language
import app.backlit.tr
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.heightIn
import app.backlit.trn
import androidx.compose.foundation.lazy.items
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
    model: BacklitViewModel, state: AppState, openGame: (Long, String) -> Unit, open: (String) -> Unit,
    /** Whether every other part is there already. */ complete: Boolean, parts: @Composable () -> Unit,
) {
    // In the first days of January there is nothing in the new year yet, and the old one is what someone comes for.
    var year by rememberSaveable { mutableIntStateOf(YearReview.latest(state.entries)) }
    var awarding by rememberSaveable { mutableStateOf(false) }
    val years = remember(state.entries, state.challenges) { (YearReview.years(state.entries) + state.challenges.map { it.year } + state.entries.flatMap { e -> e.awards.map { it.year } }).distinct().sortedDescending() }
    val review = rememberWorked(model.worked, "year $year", state.entries.size, state.entries) { YearReview(state.entries, year) } ?: return Unready(parts)
    val layer = rememberGraphicsLayer()
    val scope = rememberCoroutineScope()

    LightOf(review.mostPlayed?.let { model.covers.art(it.game) }) {
        val c = Backlit.colors
        Column(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { parts() }
                    if (review.played.isNotEmpty()) IconAction(Icons.Share, tr("Share this year"), { scope.launch { model.share(layer.toImageBitmap().asAndroidBitmap(), "$year") } })
                }
            }
            Halves(0.dp) {
            Poster(
                model, review, years, { year = it }, { openGame(it, "year") },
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
                        OpenRow(tr("Your awards"), null, { awarding = true }, under = tr("Game, story, art and soundtrack of the year"))
                    }
                }
                GoalsPart(model, state, year, review.finishes)
                // Standing in for a new year that is still empty, which is when goals are made.
                val now = LocalDate.now().year
                if (year < now && year == YearReview.latest(state.entries)) GoalsPart(model, state, now, 0, named = true)
                if (!complete) Muted(tr("More appears here once you have logged three days and scored three games."), Modifier.padding(4.dp), Backlit.meta)
                Muted(tr("Hours count logged sessions only."), Modifier.padding(4.dp), Backlit.meta)
            }
            }
        }
    }

    if (awarding) LightOf(review.mostPlayed?.let { model.covers.art(it.game) }) { SheetFrame({ awarding = false }) { AwardsForm(model, state, year) } }
}

/** The part that is shared as an image, so what is on screen is exactly what gets sent. */
@Composable
private fun Poster(model: BacklitViewModel, review: YearReview, years: List<Int>, choose: (Int) -> Unit, openGame: (Long) -> Unit, modifier: Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp), Arrangement.spacedBy(24.dp)) {
        val hours = review.minutes >= 60
        if (review.played.isEmpty()) Column {
            YearChoice(review.year, tr("Nothing logged or finished in {1}", review.year), years, choose)
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.Bottom) {
                Text(if (review.minutes == 0) "${review.finishes}" else "%,d".format(Language.locale, if (hours) review.minutes / 60 else review.minutes), Modifier.snug(88), style = Backlit.numeral(88), maxLines = 1)
                Column(Modifier.offset(y = 8.dp)) {
                    YearChoice(
                        review.year,
                        if (review.minutes == 0) if (review.finishes == 1) tr("game finished in {1}", review.year) else tr("games finished in {1}", review.year)
                        else if (!hours) tr("minutes in {1}", review.year) else if (review.minutes < 120) tr("hour in {1}", review.year) else tr("hours in {1}", review.year),
                        years, choose,
                    )
                    val before = review.before
                    if (before != null && review.minutes > 0) {
                        val by = review.minutes - before
                        Muted(
                            if (review.year < LocalDate.now().year) against(review.minutes, before, "${review.year - 1}").replaceFirstChar(Char::uppercase)
                            else if (kotlin.math.abs(by) < 30) tr("Level with {1}", review.year - 1) else if (by > 0) tr("{1} ahead of {2}", hours(by), review.year - 1) else tr("{1} behind {2}", hours(-by), review.year - 1),
                            style = Backlit.meta,
                        )
                    }
                }
            }
            if (review.minutes > 0 || review.finishes > 0) Months(review)
            FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Arrangement.spacedBy(16.dp)) {
                Figure("${review.finishes}", tr("finished"), Modifier.weight(1f))
                review.average?.let { Figure(score(it), tr("average"), Modifier.weight(1f)) }
                Figure("${review.daysPlayed}", trn(review.daysPlayed, "day played", "days played"), Modifier.weight(1f))
            }
            if (review.hoursIn.isNotEmpty()) Went(model, review.hoursIn.take(5), openGame)
            else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                review.top.take(3).forEach { entry ->
                    val game = entry.game
                    Cover(
                        model.covers.art(game), game.title, 18.dp,
                        Modifier.travels("year-${game.id}").weight(1f).aspectRatio(2 / 3f).clip(RoundedCornerShape(18.dp))
                            .clickable(onClickLabel = tr("Open game"), role = Role.Button) { openGame(game.id) }.semantics { text = AnnotatedString(game.title) },
                        titled = true, badge = game.tenths?.let(::score),
                    )
                }
                repeat(3 - review.top.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Muted(tr("Logged in Backlit"), style = Backlit.meta)
    }
}

/** What the large number counts. With more than one year, a tap chooses another. */
@Composable
private fun YearChoice(year: Int, label: String, years: List<Int>, choose: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            (if (years.size > 1) Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = tr("Choose a year"), role = Role.DropdownList) { open = true }.heightIn(min = 48.dp) else Modifier),
            Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
        ) { Text(label, style = Backlit.section); if (years.size > 1) Icon(Icons.Down, null, Modifier.size(20.dp)) }
        DropdownMenu(open, { open = false }) { years.forEach { y -> DropdownMenuItem({ Text("$y") }, { open = false; choose(y) }, Modifier.semantics { selected = y == year }, trailingIcon = { if (y == year) Icon(Icons.Check, null, Modifier.size(20.dp)) }) } }
    }
}

/** The games the hours went into. The art of each is as wide as its share of the first. */
@Composable
private fun Went(model: BacklitViewModel, games: List<Pair<GameEntry, Int>>, openGame: (Long) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    SectionTitle(tr("Where the hours went"), Modifier.padding(bottom = 4.dp))
    games.forEach { (entry, minutes) ->
        val game = entry.game
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = tr("Open game"), role = Role.Button) { openGame(game.id) },
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            BoxWithConstraints(Modifier.weight(1.7f, fill = false)) {
                Picture(rememberShowing(model.covers.art(game).scenes), Modifier.width(maxWidth * (.24f + .76f * minutes / games.first().second)).height(56.dp).clip(RoundedCornerShape(12.dp)))
            }
            Column(Modifier.weight(1f)) {
                Text(game.title, style = Backlit.item, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Muted(hours(minutes), style = Backlit.meta)
            }
        }
    }
}

/** The year as twelve bars, by hours or by games finished. Drag along them, or tap a month. */
@Composable
private fun Months(review: YearReview) {
    val c = Backlit.colors
    val both = review.minutes > 0 && review.finishes > 0
    var finishes by rememberSaveable(review.year) { mutableStateOf(review.minutes == 0) }
    val values = if (finishes) review.finishedIn else review.months
    // What has not been yet is not a zero.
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
        val (value, unit) = said(shown)
        FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
            Text(tr("{1} in {2}", "$value $unit", name(shown, TextStyle.FULL_STANDALONE)), Modifier.padding(end = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = Backlit.body)
            if (both) Row(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
                Chip(!finishes, { finishes = false }, tr("Hours"), small = true, role = Role.RadioButton)
                Chip(finishes, { finishes = true }, tr("Finished"), small = true, role = Role.RadioButton)
            }
        }
        Box(
            Modifier.fillMaxWidth().padding(top = 12.dp).height(120.dp).clearAndSetSemantics {}
                .pointerInput(Unit) { detectTapGestures { point(it.x, size.width) } }
                .pointerInput(Unit) { detectHorizontalDragGestures(onDragStart = { point(it.x, size.width) }) { at, _ -> at.consume(); point(at.position.x, size.width) } }
                .drawBehind { bars(c, values, last, shown, grown.value, rtl) },
        )
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            repeat(12) { month ->
                val chosen = month == shown
                Box(
                    Modifier.weight(1f).height(48.dp).selectable(chosen, remember { MutableInteractionSource() }, null, enabled = month <= last, role = Role.Tab) { shown = month }
                        .semantics { contentDescription = name(month, TextStyle.FULL_STANDALONE) + if (month <= last) said(month).let { (value, unit) -> ", $value $unit" } else ", " + tr("still to come") },
                    Alignment.TopCenter,
                ) {
                    Box(Modifier.padding(top = 4.dp).height(24.dp), Alignment.Center) {
                        Text(
                            name(month, TextStyle.NARROW_STANDALONE), Modifier.clearAndSetSemantics {}, if (chosen) c.ink else if (month <= last) c.muted else c.muted.copy(alpha = .5f),
                            style = Backlit.meta.copy(fontWeight = FontWeight(if (chosen) 600 else 400)), maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/** A bar for each month up to the [last]. The [shown] one carries the accent. */
private fun DrawScope.bars(c: Smoke, values: List<Int>, last: Int, shown: Int, grown: Float, rtl: Boolean) {
    val most = values.max().coerceAtLeast(1)
    val room = size.width / 12
    val gap = 4.dp.toPx()
    for (month in 0..11) {
        val high = if (month > last || values[month] == 0) 2.dp.toPx() else (size.height * values[month] / most * grown).coerceAtLeast(6.dp.toPx())
        val at = if (rtl) 11 - month else month
        val color = if (month > last) c.muted.copy(alpha = .16f) else if (month == shown) c.edge else c.edge.copy(alpha = .38f)
        drawRoundRect(color, Offset(at * room + gap / 2, size.height - high), Size(room - gap, high), CornerRadius(minOf(5.dp.toPx(), high / 2)))
    }
}

@Composable
private fun Figure(value: String, label: String, modifier: Modifier) = Column(modifier.semantics(mergeDescendants = true) {}) {
    Text(value, style = Backlit.numeral(36), maxLines = 1)
    Muted(label, style = Backlit.meta)
}
