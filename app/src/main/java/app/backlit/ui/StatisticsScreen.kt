package app.backlit.ui

import app.backlit.Language
import app.backlit.mark
import app.backlit.tr
import app.backlit.trn
import app.backlit.data.Extra
import app.backlit.data.secondThoughts
import java.time.LocalDate
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.Statistics
import app.backlit.data.YearReview
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.flow.map

/** The parts of the statistics. Each comes once it has something to say. */
internal enum class StatPart(val english: String) { YEAR(mark("Year")), HABITS(mark("Habits")), TASTE(mark("Taste")); val label get() = tr(english) }

internal fun partsOf(state: AppState): List<StatPart> {
    val scored = state.entries.count { it.game.tenths != null } >= 3
    val logged = state.entries.flatMapTo(mutableSetOf()) { e -> e.playthroughs.flatMap { p -> p.sessions.filter { it.minutes > 0 }.map { it.playedOn } } }.size >= 3
    val again = state.preferences.shows(Extra.SECOND) && state.entries.secondThoughts(LocalDate.now().toEpochDay()).isNotEmpty()
    return StatPart.entries.filter { it == StatPart.YEAR || it == StatPart.HABITS && logged || it == StatPart.TASTE && (scored || again) }
}

/** Everything the log and the scores add up to, on one page: a year with its goals, the hours and the taste. */
@Composable
fun StatisticsScreen(model: BacklitViewModel, state: AppState, openGame: (Long, String) -> Unit, open: (String) -> Unit, ranked: () -> Unit, back: () -> Unit) {
    val all = remember(state.entries, state.preferences.hidden) { partsOf(state) }
    var chosen by rememberSaveable { mutableStateOf(StatPart.YEAR) }
    val part = chosen.takeIf { it in all } ?: StatPart.YEAR
    val parts = @Composable { if (all.size > 1) Segments(all.map { it.label }, all.indexOf(part), { chosen = all[it] }) }
    when (part) {
        StatPart.YEAR -> YearPart(model, state, openGame, open, back, complete = all.size == StatPart.entries.size, parts)
        StatPart.HABITS -> HoursPart(model, state, openGame, back, parts)
        StatPart.TASTE -> TastePart(model, state, openGame, ranked, back, parts)
    }
}

/** The page while a large library is still being counted. */
@Composable
internal fun Unready(back: () -> Unit, parts: @Composable () -> Unit) = Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
    Glow()
    Column(Modifier.widthIn(max = pageWidth).fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp)) { PageHeader(tr("Statistics"), back); parts() }
}

/** Figures over the whole log, or one year of it. One chart, and the rest as lists. */
@Composable
private fun HoursPart(model: BacklitViewModel, state: AppState, openGame: (Long, String) -> Unit, back: () -> Unit, parts: @Composable () -> Unit) {
    var year by rememberSaveable { mutableIntStateOf(0) }
    val years = remember(state.entries) { YearReview.years(state.entries) }
    val seen = rememberWorked(model.worked, "hours $year", state.entries.size, state.entries) { Statistics(state.entries, year.takeIf { it > 0 }) } ?: return Unready(back, parts)
    LightOf(seen.longest?.first?.let { model.covers.art(it.game) }) { Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Glow()
        Column(
            Modifier.widthIn(max = pageWidth).fillMaxSize().verticalScroll(rememberScrollState()).systemBarsPadding().padding(horizontal = 20.dp).padding(bottom = 32.dp),
            Arrangement.spacedBy(12.dp),
        ) {
            PageHeader(tr("Statistics"), back)
            parts()
            if (seen.years.isEmpty() && seen.platforms.isEmpty()) Empty(tr("Nothing to count yet"), tr("Log a few sessions first.")) { MainButton(tr("Back"), back) }
            else {
                if (years.size > 1) Strip(8.dp) {
                    item { Chip(year == 0, { year = 0 }, tr("All time"), small = true) }
                    items(years) { y -> Chip(year == y, { year = y }, "$y", small = true) }
                }
                Halves {
                if (seen.minutes == 0) Muted(if (year > 0) tr("Nothing logged in {1}", year) else tr("No sessions logged yet"), Modifier.padding(4.dp), Backlit.body)
                else {
                    Weekdays(seen)
                    Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
                        seen.average?.let { hoursAndUnit(it).let { (value, unit) -> Stat(value, unit, tr("a session on average"), Modifier.weight(1f)) } }
                        seen.longest?.let { (entry, s) -> hoursAndUnit(s.minutes).let { (value, unit) -> Stat(value, unit, tr("longest session, {1}", entry.game.title), Modifier.weight(1f)) { openGame(entry.game.id, "stats") } } }
                    }
                }
                if (seen.platforms.isNotEmpty()) Bars(tr("By platform"), seen.platforms.take(8).map { Triple(it.name, hours(it.minutes), it.minutes) })
                if (year == 0 && seen.years.size > 1) Years(seen.years) { year = it }
                Subscriptions(model, state, year) { openGame(it, "stats") }
                if (year == 0 && seen.paid.isNotEmpty()) Money(model, seen) { openGame(it, "stats") }
                }
            }
        }
    } }
}

/** The week as seven bars. The fullest day carries the accent. */
@Composable
private fun Weekdays(seen: Statistics) {
    val c = Backlit.colors
    val first = WeekFields.of(Locale.getDefault()).firstDayOfWeek
    val order = List(7) { first.plus(it.toLong()) }
    val most = seen.weekdays.max().coerceAtLeast(1)
    val busiest = seen.busiest ?: return
    val narrow = LocalDensity.current.fontScale > 1.15f
    Slab(Modifier.fillMaxWidth(), padding = PaddingValues(20.dp)) {
        Text(tr("{1} is your day", busiest.getDisplayName(TextStyle.FULL_STANDALONE, Language.locale).replaceFirstChar(Char::titlecase)), Modifier.semantics { heading() }, style = Backlit.currentTitle)
        Muted(tr("{1}% of the {2} you logged", seen.weekdays[busiest.ordinal] * 100 / seen.minutes, hours(seen.minutes)), Modifier.padding(top = 4.dp, bottom = 20.dp), Backlit.body)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            order.forEach { day ->
                val minutes = seen.weekdays[day.ordinal]
                Column(
                    Modifier.weight(1f).clearAndSetSemantics { contentDescription = "${day.getDisplayName(TextStyle.FULL_STANDALONE, Language.locale)}, ${if (minutes == 0) tr("nothing") else hours(minutes)}" },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.height(144.dp), Alignment.BottomCenter) {
                        Box(Modifier.fillMaxWidth().fillMaxHeight((minutes / most.toFloat()).coerceAtLeast(.02f)).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).background(if (day == busiest) c.edge else c.muted.copy(alpha = .4f)))
                    }
                    Text(if (minutes == 0) "0" else "${(minutes + 30) / 60}", Modifier.padding(top = 8.dp), style = Backlit.nav, maxLines = 1)
                    Muted(day.getDisplayName(if (narrow) TextStyle.NARROW_STANDALONE else TextStyle.SHORT_STANDALONE, Language.locale), style = Backlit.meta, maxLines = 1)
                }
            }
        }
        Muted(tr("Hours"), Modifier.padding(top = 8.dp), Backlit.meta)
    }
}

@Composable
internal fun Stat(value: String, unit: String, label: String, modifier: Modifier, open: (() -> Unit)? = null) = Slab(modifier.fillMaxHeight().semantics(mergeDescendants = true) {}, onClick = open) {
    Numeral(value, unit, 36)
    Muted(label, Modifier.padding(top = 4.dp), maxLines = 3)
}

/** A ranked list, each line with a thin bar for its share of the first. */
@Composable
internal fun Bars(title: String, lines: List<Triple<String, String, Int>>) = Column {
    SectionTitle(title, Modifier.padding(top = 16.dp, bottom = 4.dp))
    val c = Backlit.colors
    val most = lines.maxOf { it.third }.coerceAtLeast(1)
    lines.forEach { (name, value, amount) ->
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics(mergeDescendants = true) {}) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                Text(name, Modifier.weight(1f), style = Backlit.body)
                Text(value, style = Backlit.nav)
            }
            Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(c.quiet)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(amount / most.toFloat()).clip(RoundedCornerShape(2.dp)).background(c.ink))
            }
        }
    }
}

/** Year against year. */
@Composable
private fun Years(years: List<Statistics.Line>, open: (Int) -> Unit) = Column {
    SectionTitle(tr("Year against year"), Modifier.padding(top = 16.dp, bottom = 4.dp))
    years.forEachIndexed { i, line ->
        if (i > 0) HorizontalDivider(Modifier, color = Backlit.colors.line)
        val before = years.getOrNull(i + 1)?.takeIf { it.name.toInt() == line.name.toInt() - 1 }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = tr("Show {1}", line.name), role = Role.Button) { open(line.name.toInt()) }.heightIn(min = 60.dp).padding(vertical = 8.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Text(line.name, Modifier.width(56.dp), style = Backlit.item)
            Column(Modifier.weight(1f)) {
                Text(trn(line.games, "1 game finished", "{n} games finished"), style = Backlit.secondary)
                if (before != null && before.minutes > 0) Muted(against(line.minutes, before.minutes, before.name), style = Backlit.meta)
            }
            Text(hours(line.minutes), style = Backlit.numeral(20))
        }
    }
}

/** "12 h more than in 2025". Without a [name] it is against the month before. */
internal fun against(now: Int, before: Int, name: String?): String {
    val by = now - before
    if (name == null) return if (kotlin.math.abs(by) < 30) tr("about the same as the month before") else if (by > 0) tr("{1} more than the month before", hours(by)) else tr("{1} less than the month before", hours(-by))
    return if (kotlin.math.abs(by) < 30) tr("about the same as in {1}", name) else if (by > 0) tr("{1} more than in {2}", hours(by), name) else tr("{1} less than in {2}", hours(-by), name)
}

/** What games cost against the time they gave. Only games with a price typed in. */
@Composable
private fun Money(model: BacklitViewModel, seen: Statistics, open: (Long) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    SectionTitle(tr("What it cost"), Modifier.padding(top = 16.dp))
    Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
        Stat(money(seen.spent), "", trn(seen.paid.size, "paid for 1 game", "paid for {n} games"), Modifier.weight(1f))
        seen.perHour?.let { Stat(money(it), "", tr("for each hour played"), Modifier.weight(1f)) }
    }
    if (seen.value.size > 1) Column(Modifier) {
        Muted(tr("Best value first"), Modifier.padding(bottom = 4.dp))
        seen.value.take(6).forEach { (entry, each) -> GameRow(model, entry, tr("{1} for {2}", money(entry.game.paid!!), hours(entry.minutes)), end = { Text("${money(each)}/h", style = Backlit.numeral(20)) }) { open(entry.game.id) } }
    }
}
