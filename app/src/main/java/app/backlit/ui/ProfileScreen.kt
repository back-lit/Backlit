package app.backlit.ui

import app.backlit.within
import app.backlit.dates
import app.backlit.Language
import app.backlit.tr
import app.backlit.social.Missing
import app.backlit.social.Post
import app.backlit.social.SocialModel
import java.time.Instant
import java.time.ZoneId
import androidx.compose.animation.Crossfade
import app.backlit.social.SocialState
import app.backlit.data.Shelf
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.derivedStateOf
import kotlinx.coroutines.launch
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.geometry.Size
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.Game
import app.backlit.data.GameEntry
import app.backlit.data.PlayState
import app.backlit.data.Session
import app.backlit.data.Settings
import app.backlit.data.YearReview
import app.backlit.data.parse
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.map
import app.backlit.data.favored
import androidx.compose.runtime.DisposableEffect

internal sealed interface DiaryLine {
    val on: Long
    val entry: GameEntry
    data class Played(override val on: Long, override val entry: GameEntry, val session: Session) : DiaryLine
    data class Ended(override val on: Long, override val entry: GameEntry, val state: PlayState, val id: Long) : DiaryLine
}

internal class DiaryDay(val lines: List<DiaryLine>, val shares: List<Post> = emptyList()) {
    val minutes = lines.filterIsInstance<DiaryLine.Played>().sumOf { it.session.minutes }
    val finished = lines.any { it is DiaryLine.Ended && it.state == PlayState.FINISHED }

    /** The game that took most of the day. None on a day when something was only shared. */
    val game: Game? = (lines.filterIsInstance<DiaryLine.Played>().groupBy { it.entry }.maxByOrNull { (_, all) -> all.sumOf { it.session.minutes } }?.key ?: lines.firstOrNull()?.entry)?.game
}

private fun dayOf(post: Post): Long = Instant.ofEpochMilli(post.at).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

/** What was played, what came to an end and what was shared, by day. */
internal fun diary(entries: List<GameEntry>, shared: List<Post>): Map<Long, DiaryDay> {
    val lines = entries.flatMap { entry ->
    entry.playthroughs.flatMap { p ->
        val ended = p.playthrough.endedOn?.takeIf { p.playthrough.state != PlayState.IN_PROGRESS }
        listOfNotNull(ended?.let { DiaryLine.Ended(it, entry, p.playthrough.state, p.playthrough.id) }) +
            p.sessions.sortedByDescending { it.id }.map { DiaryLine.Played(it.playedOn, entry, it) }
    }
}.groupBy { it.on }
    val shares = shared.groupBy(::dayOf)
    return (lines.keys + shares.keys).associateWith { DiaryDay(lines[it].orEmpty(), shares[it].orEmpty()) }
}

private fun monthOf(day: Long): YearMonth = YearMonth.from(LocalDate.ofEpochDay(day))
private val monthName get() = dates("LLLL yyyy")
private val dayName get() = dates("EEEE d MMMM")
private val dayOnly get() = dates("d MMMM")

/** The diary as one long list, newest first: a month, its days, and what was played on them. */
internal sealed interface DiaryItem {
    val on: Long
    val key: String
    data class OfMonth(override val on: Long, val month: YearMonth, val minutes: Int) : DiaryItem { override val key get() = "m$month" }
    data class OfDay(override val on: Long, val minutes: Int) : DiaryItem { override val key get() = "d$on" }
    data class OfShare(override val on: Long, val post: Post) : DiaryItem { override val key get() = post.uri }
    data class OfLine(override val on: Long, val line: DiaryLine) : DiaryItem {
        override val key get() = when (line) { is DiaryLine.Played -> "s${line.session.id}"; is DiaryLine.Ended -> "e${line.id}" }
    }
}

internal fun listed(days: Map<Long, DiaryDay>): List<DiaryItem> = buildList {
    val minutes = days.entries.groupBy({ monthOf(it.key) }) { it.value.minutes }.mapValues { it.value.sum() }
    var month: YearMonth? = null
    days.toSortedMap(reverseOrder()).forEach { (on, day) ->
        val here = monthOf(on)
        // The bar at the top names the first month.
        if (month != null && here != month) add(DiaryItem.OfMonth(on, here, minutes.getValue(here)))
        month = here
        // A day of one entry has its hours on the entry.
        add(DiaryItem.OfDay(on, if (day.lines.size > 1) day.minutes else 0))
        // Shared once it was played, so it stands above.
        day.shares.forEach { add(DiaryItem.OfShare(on, it)) }
        day.lines.forEach { add(DiaryItem.OfLine(on, it)) }
    }
}

@Composable
fun ProfileScreen(
    model: BacklitViewModel,
    state: AppState,
    people: SocialState,
    openGame: (Long, String) -> Unit,
    openSheet: (Sheet) -> Unit,
    openSettings: () -> Unit,
    open: (String) -> Unit,
    /** How much of this page is on the screen, from 0 to 1. */
    there: () -> Float = { 1f },
) {
    val today = LocalDate.now().toEpochDay()
    val shared = people.known.me?.let(people::postsBy).orEmpty()
    val worked = rememberWorked(model.worked, "diary", state.entries.size, state.entries, shared) { diary(state.entries, shared).let { it to listed(it) } }
    val days = worked?.first.orEmpty()
    val items = worked?.second.orEmpty()
    val unsure = remember(state.entries) { state.entries.sumOf { e -> e.playthroughs.sumOf { p -> p.sessions.count { it.since != null } } } }
    val list = rememberLazyListState()
    OnAgain(Tab.PROFILE) { list.toTop() }
    val scope = rememberCoroutineScope()
    val mine = rememberMine(state)
    val wide = twoPanes && (worked == null || days.isNotEmpty() || people.joined)
    val missing by remember(model) { model.social.missing }.collectAsStateWithLifecycle(Missing())
    // What stands above the entries. Beside them, on something wide.
    val lead = if (wide) 0 else (if (state.entries.isEmpty()) 1 else 2) + (if (days.isEmpty()) 0 else 1) + if (missing.none) 0 else 1
    val at by remember(items, lead) { derivedStateOf { items.getOrNull((list.firstVisibleItemIndex - lead).coerceAtLeast(0))?.on } }
    val month = monthOf(at ?: today)
    fun goTo(day: Long, slowly: Boolean) {
        val index = items.indexOfFirst { it is DiaryItem.OfDay && it.on == day }.takeIf { it >= 0 } ?: return
        scope.launch { if (slowly) list.animateScrollToItem(index + lead) else list.scrollToItem(index + lead) }
    }
    // A note that was found leads to its day.
    val wanted by model.dayRequest.collectAsStateWithLifecycle()
    LaunchedEffect(wanted, items) { wanted?.let { goTo(it, slowly = false); model.dayRequest.value = null } }
    var choosing by rememberSaveable { mutableStateOf(false) }

    val numbers = @Composable {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            TwoWeeks(days, today, { open("stats") }) { goTo(it, slowly = true) }
            Column(Modifier.fillMaxWidth().acrylic()) {
                val scores = remember(state.entries) { state.entries.mapNotNull { it.game.tenths } }
                val finished = state.entries.count { it.game.shelf == Shelf.FINISHED }
                val played = state.entries.sumOf { it.minutes }
                OpenRow(
                    tr("Statistics"), null, { open("stats") },
                    under = joinDetails(if (finished > 0) tr("{1} finished", finished) else null, if (played > 0) hours(played) else null, if (scores.isEmpty()) null else tr("{1} on average", score(scores.average().roundToInt()))),
                )
                if (people.saved.isNotEmpty()) { Line(); OpenRow(tr("Saved lists"), "${people.saved.size}", { open("lists") }) }
                if (unsure > 0) { Line(); OpenRow(tr("Settle unknown days"), "$unsure", { open("tidy") }) }
            }
        }
    }
    val monthButton = @Composable { modifier: Modifier, total: Boolean ->
        Row(
            modifier.clip(RoundedCornerShape(16.dp)).clickable(onClickLabel = tr("Choose a day"), role = Role.Button) { choosing = true }.heightIn(min = 48.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) {
            Text(nameOf(month), Modifier.semantics { heading() }, style = Backlit.currentTitle)
            Icon(Icons.Down, null, Modifier.size(20.dp))
            if (total) {
                Spacer(Modifier.weight(1f))
                days.filterKeys { monthOf(it) == month }.values.sumOf { it.minutes }.takeIf { it > 0 }?.let { Muted(hours(it)) }
            }
        }
    }
    // Once the diary fills the page, the line at the top names the month, which leads to any other day.
    val inDiary by remember(lead, wide, days.isEmpty()) { derivedStateOf { !wide && days.isNotEmpty() && list.firstVisibleItemIndex >= lead } }
    val best = remember(state.entries) { state.entries.favorites() }
    val art = ownBanner(model, state, people)
    var editing by rememberSaveable { mutableStateOf(false) }
    val left = rememberScrollState()
    fun gone() = if (wide) left.value.toFloat() else if (list.firstVisibleItemIndex > 0) Float.MAX_VALUE else list.firstVisibleItemScrollOffset.toFloat()
    val density = LocalDensity.current
    // The room begins where the picture ends. Beside a picture, on something wide, it stays where it was.
    val room = LocalRoomBelow.current
    DisposableEffect(room, art != null, wide) {
        val under = with(density) { UNDER.toPx() }
        if (art != null && !wide) room?.by = { (under - gone()).coerceAtLeast(0f) * there() }
        onDispose { room?.by = null }
    }
    // While the picture is behind the buttons, they are lit for a picture.
    val onArt by remember(art != null, wide) { derivedStateOf { art != null && gone() < with(density) { 96.dp.toPx() } } }
    val back = @Composable {
        NoticeCard(tr("{1} from your posts", SocialModel.what(missing)), tr("Scores, reviews and hours come back. Your play log is only in a backup.")) {
            Pill(tr("Bring back"), { model.social.bringBack(missing) }); Pill(tr("Not now"), { model.social.dismissMissing() })
        }
    }
    val face = @Composable {
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally) {
            if (art != null) Spacer(Modifier.height(ABOVE - 20.dp))
            WhoAmI(model, people, state.preferences.face, art != null, { editing = true }, open)
            if (best.isNotEmpty()) Fan(best.map { entry -> FanCard(model.covers.art(entry.game), entry.game.title, entry.game.tenths, Modifier.travels("profile-${entry.game.id}")) { openGame(entry.game.id, "profile") } })
        }
    }
    val link = people.me?.let(model.social::linkTo)
    val header = @Composable {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Crossfade(inDiary, Modifier.weight(1f), tween(160, easing = EnterEasing), "title") { deep ->
                if (deep) monthButton(Modifier, false)
                else Row(Modifier.heightIn(min = 48.dp), Arrangement.spacedBy(8.dp)) {
                    RoundAction(Icons.Pen, tr("Edit profile"), { editing = true }, onArt = onArt)
                    if (link != null) RoundAction(Icons.Share, tr("Share your profile"), { model.social.send(link) }, onArt = onArt)
                }
            }
            if (days.isNotEmpty()) RoundAction(Icons.Search, tr("Search your notes"), { open("notes") }, onArt = onArt)
            RoundAction(Icons.Settings, tr("Settings"), openSettings, onArt = onArt)
        }
    }
    val rows = @Composable { modifier: Modifier, padding: PaddingValues ->
        LazyColumn(modifier, list, padding, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            fun part(key: String, above: Dp = 0.dp, content: @Composable () -> Unit) = item(key = key) { Box(Modifier.widthIn(max = 600.dp).padding(top = above)) { content() } }
            if (!wide) {
                part("who") { face() }
                if (!missing.none) part("back", 12.dp) { back() }
                if (state.entries.isNotEmpty()) part("numbers", 12.dp) { numbers() }
            }
            if (worked == null) Unit
            else if (days.isEmpty()) part("none", 12.dp) { Empty(tr("No entries yet"), if (people.joined) tr("Sessions, finished games and posts show up here.") else tr("Sessions and finished games show up here.")) }
            else {
                if (!wide) {
                    part("month", 12.dp) { monthButton(Modifier.fillMaxWidth(), true) }
                }
                items(items, key = { it.key }, contentType = { it::class }) { item ->
                    Box(Modifier.widthIn(max = 600.dp)) {
                        when (item) {
                            is DiaryItem.OfMonth -> Heading(nameOf(item.month), item.minutes, Backlit.currentTitle, Modifier.padding(top = 32.dp))
                            is DiaryItem.OfDay -> Heading(LocalDate.ofEpochDay(item.on).format(dayName).replaceFirstChar(Char::titlecase), item.minutes, Backlit.section, Modifier.padding(top = 12.dp, bottom = 4.dp))
                            is DiaryItem.OfShare -> PostCard(model, people, mine, item.post, open, underDay = true)
                            is DiaryItem.OfLine -> DiaryRow(model, item.line, openGame, openSheet)
                        }
                    }
                }
            }
        }
    }
    val bars = tabPadding()
    if (wide) Row(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxHeight()) {
        if (art != null) Banner(art, aside = true, gone = ::gone)
        Column(Modifier.fillMaxSize().verticalScroll(left).padding(bars), Arrangement.spacedBy(12.dp)) {
            header()
            face()
            if (!missing.none) back()
            if (state.entries.isNotEmpty()) numbers()
            if (days.isNotEmpty()) Slab(Modifier.fillMaxWidth(), padding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp)) { Calendar(model, days, month, at, today) { goTo(it, slowly = true) } }
        }
        }
        rows(Modifier.weight(1f).fillMaxHeight(), tabPadding(beside = true))
    } else Box(Modifier.fillMaxSize()) {
        if (art != null) Banner(art, gone = ::gone)
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 640.dp).padding(start = 20.dp, end = 20.dp, top = bars.calculateTopPadding())) { header() }
        rows(
            Modifier.weight(1f).fillMaxWidth().softTop(),
            PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = bars.calculateBottomPadding()),
        )
        }
    }
    if (editing) SheetFrame({ editing = false }) { leave -> ProfileForm(model, state, people, leave) }
    if (choosing) SheetFrame({ choosing = false }) { leave -> Calendar(model, days, month, at, today) { goTo(it, slowly = false); leave() } }
}

private fun nameOf(month: YearMonth) = month.format(monthName).replaceFirstChar(Char::titlecase)

@Composable
private fun Heading(text: String, minutes: Int, style: androidx.compose.ui.text.TextStyle, modifier: Modifier) = Row(modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    Text(text, Modifier.weight(1f).alignByBaseline().semantics { heading() }, style = style)
    if (minutes > 0) Muted(hours(minutes), Modifier.alignByBaseline())
}

/** Slate lends no light of its own, so the bars bring a warm one. */
private fun barsOf(c: Smoke) = if (!c.slate) c.edge else if (c.dark) Color(0xFFE5AC55) else Color(0xFFB87414)

/** The hours of the last fourteen days, side by side. A tap on a day that has some leads to it, and the line above to everything else. */
@Composable
private fun TwoWeeks(days: Map<Long, DiaryDay>, today: Long, all: () -> Unit, pick: (Long) -> Unit) {
    val span = (today - 13)..today
    val minutes = span.map { days[it]?.minutes ?: 0 }
    val sum = minutes.sum()
    if (sum == 0) return
    val most = max(minutes.max(), 60)
    Column {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = tr("Statistics"), role = Role.Button, onClick = all).heightIn(min = 48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Text(tr("Last two weeks"), Modifier.weight(1f).semantics { heading() }, style = Backlit.section); Muted(hours(sum))
        }
        Row(Modifier.fillMaxWidth().height(64.dp), Arrangement.spacedBy(4.dp)) {
            span.forEachIndexed { i, on ->
                val here = minutes[i]
                Box(
                    Modifier.weight(1f).fillMaxHeight().then(
                        if (days[on] == null) Modifier.clearAndSetSemantics {}
                        else Modifier.clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button) { pick(on) }.semantics { contentDescription = joinDetails(LocalDate.ofEpochDay(on).format(dayName), if (here > 0) hours(here) else null) },
                    ),
                    Alignment.BottomCenter,
                ) { Box(Modifier.fillMaxWidth().height(12.dp + 52.dp * (here / most.toFloat())).clip(RoundedCornerShape(6.dp)).background(if (here > 0) barsOf(Backlit.colors).copy(alpha = .45f + .55f * here / most) else shadeOf(0, true, Backlit.colors))) }
            }
        }
    }
}

/** What scrolls under the bar above fades out first. */
private fun Modifier.softTop() = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val soft = 12.dp.toPx()
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), 0f, soft), size = Size(size.width, soft), blendMode = BlendMode.DstIn)
}

/** A month at a time, lit by the hours played. A tap on a day leads to it. */
@Composable
private fun Calendar(model: BacklitViewModel, days: Map<Long, DiaryDay>, now: YearMonth, day: Long?, today: Long, pick: (Long) -> Unit) = Column(Modifier.fillMaxWidth()) {
    // It follows the list, and can be turned ahead of it.
    var month by rememberSaveable(now.toString()) { mutableStateOf(now.toString()) }
    val shown = YearMonth.parse(month)
    val years = remember(days) { days.keys.map { LocalDate.ofEpochDay(it).year }.distinct().sortedDescending() }
    if (years.size > 1) FlowRow(Modifier.padding(bottom = 4.dp), Arrangement.spacedBy(8.dp)) {
        years.forEach { y -> Chip(shown.year == y, { month = monthOf(days.keys.filter { LocalDate.ofEpochDay(it).year == y }.max()).toString() }, "$y", small = true, role = Role.RadioButton) }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SectionTitle(nameOf(shown), Modifier.weight(1f).padding(start = 6.dp))
        IconAction(Icons.Previous, tr("Previous month"), { month = shown.minusMonths(1).toString() }, enabled = shown > monthOf(days.keys.min()))
        IconAction(Icons.Next, tr("Next month"), { month = shown.plusMonths(1).toString() }, enabled = shown < monthOf(maxOf(today, days.keys.max())))
    }
    AnimatedContent(
        shown, label = "month",
        transitionSpec = {
            val way = if (targetState > initialState) 1 else -1
            (slideInHorizontally(Springs.slide) { it / 4 * way } + fadeIn(tween(220))) togetherWith
                (slideOutHorizontally(Springs.slide) { -it / 4 * way } + fadeOut(tween(120))) using SizeTransform(clip = false)
        },
    ) { Month(model, it, days, day, today, pick) }
    MonthNote(days.filterKeys { monthOf(it) == shown }.values.sumOf { it.minutes })
}

@Composable
private fun Month(model: BacklitViewModel, month: YearMonth, days: Map<Long, DiaryDay>, selected: Long?, today: Long, pick: (Long) -> Unit) {
    val starts = WeekFields.of(Locale.getDefault()).firstDayOfWeek
    val first = month.atDay(1)
    val before = Math.floorMod(first.dayOfWeek.value - starts.value, 7)
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clearAndSetSemantics {}) {
            repeat(7) { Muted(starts.plus(it.toLong()).getDisplayName(TextStyle.SHORT_STANDALONE, Language.locale), Modifier.weight(1f), Backlit.meta.copy(textAlign = TextAlign.Center), 1) }
        }
        (0 until before + month.lengthOfMonth()).chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                repeat(7) { i ->
                    val number = (week.getOrNull(i) ?: -1) - before + 1
                    Box(Modifier.weight(1f).padding(2.dp).height(44.dp)) {
                        if (number in 1..month.lengthOfMonth()) {
                            val date = first.toEpochDay() + number - 1
                            Day(model, number, date, days[date], date == selected, date <= today) { pick(date) }
                        }
                    }
                }
            }
        }
    }
}

/** The longest a day can be, in minutes, for each strength of the light behind it. */
private val steps = listOf(60 to .22f, 120 to .42f, 240 to .66f, Int.MAX_VALUE to .95f)

/** A day is lit by the hours played on it, so a busy week shows as a bright band. */
private fun shadeOf(minutes: Int, past: Boolean, c: Smoke): Color = when {
    minutes > 0 -> c.edge.copy(alpha = steps.first { minutes < it.first }.second)
    past -> c.quiet.copy(alpha = c.quiet.alpha * .5f)
    else -> Color.Transparent
}

/** What the month came to, and how to read its light. */
@Composable
private fun MonthNote(minutes: Int) = FlowRow(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 12.dp), Arrangement.SpaceBetween, Arrangement.spacedBy(4.dp)) {
    Muted(if (minutes == 0) tr("No time logged") else tr("{1} logged", hours(minutes)), style = Backlit.meta)
    Row(Modifier.clearAndSetSemantics {}, Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        Muted(tr("Under 1\u00A0h"), Modifier.padding(end = 4.dp), Backlit.meta)
        steps.forEach { Box(Modifier.size(12.dp).clip(RoundedCornerShape(4.dp)).background(Backlit.colors.edge.copy(alpha = it.second))) }
        Muted(tr("4\u00A0h or more"), Modifier.padding(start = 4.dp), Backlit.meta)
    }
}

@Composable
private fun Day(model: BacklitViewModel, number: Int, date: Long, here: DiaryDay?, selected: Boolean, past: Boolean, pick: () -> Unit) {
    val c = Backlit.colors
    val room = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(shadeOf(here?.minutes ?: 0, past, c))
    if (here == null) {
        Box(room.clearAndSetSemantics {}, Alignment.Center) { Muted("$number") }
        return
    }
    val said = joinDetails(
        LocalDate.ofEpochDay(date).format(dayOnly), here.lines.map { it.entry.game.title }.distinct().joinToString(", "),
        tr("shared {1}", here.shares.map { it.title }.distinct().joinToString(", ")).takeIf { here.shares.isNotEmpty() }, here.minutes.takeIf { it > 0 }?.let(::hours), if (here.finished) tr("finished a game") else null,
    )
    Box(
        room.then(if (selected) Modifier.border(2.dp, c.main, RoundedCornerShape(12.dp)) else Modifier)
            .selectable(selected, role = Role.Button, onClick = pick).semantics { contentDescription = said },
        Alignment.Center,
    ) {
        Box(Modifier.size(32.dp).clip(CircleShape), Alignment.Center) {
            if (here.game != null) {
                Picture(rememberShowing(model.covers.art(here.game).scenes), Modifier.fillMaxSize(), 160)
                Box(Modifier.fillMaxSize().background(Shade.copy(alpha = .58f)))
            } else Box(Modifier.fillMaxSize().border(1.dp, c.muted, CircleShape))
            if (here.finished) Icon(Icons.Check, null, tint = OnShade)
            else Text("$number", Modifier.clearAndSetSemantics {}, if (here.game != null) OnShade else c.ink, style = Backlit.secondary.copy(fontWeight = FontWeight(600)))
        }
    }
}

@Composable
private fun DiaryRow(model: BacklitViewModel, line: DiaryLine, openGame: (Long, String) -> Unit, openSheet: (Sheet) -> Unit) {
    val game = line.entry.game
    val open = {
        when (line) {
            is DiaryLine.Played -> openSheet(Sheet(Sheet.Kind.SESSION, line.session.id))
            is DiaryLine.Ended -> openGame(game.id, "diary")
        }
    }
    val photos = (line as? DiaryLine.Played)?.session?.photoFiles.orEmpty()
    Column(Modifier.fillMaxWidth().acrylic()) {
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = if (line is DiaryLine.Played) tr("Edit session") else tr("Open game"), onClick = open)
                .padding(start = 12.dp, end = 20.dp, top = 12.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(
                model.covers.art(game), game.title, 12.dp,
                Modifier.size(56.dp, 84.dp).then(if (line is DiaryLine.Played) Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = tr("Open game"), role = Role.Button) { openGame(game.id, "diary") }.semantics { contentDescription = game.title } else Modifier), small = true,
            )
            Column(Modifier.weight(1f)) {
                Text(named(tr("You"), when (line) {
                    is DiaryLine.Played -> if (line.session.minutes > 0) tr("played for {1}", hours(line.session.minutes)) else tr("played")
                    is DiaryLine.Ended -> if (line.state == PlayState.FINISHED) joinDetails(tr("finished"), game.tenths?.let(::score)) else line.state.label.within()
                }), style = Backlit.secondary)
                Text(game.title, style = Backlit.section, maxLines = 2, overflow = TextOverflow.Ellipsis)
                By(game.studio)
                val about = when (line) {
                    is DiaryLine.Ended -> if (line.entry.playthroughs.size > 1) playthroughName(line.entry.ordinalOf(line.id)) else line.entry.playthroughs.find { it.playthrough.id == line.id }?.playthrough?.platform.orEmpty()
                    is DiaryLine.Played -> joinDetails(tr("Exact day unknown").takeIf { line.session.since != null }, told(line.session)).ifBlank { line.session.source }.ifBlank { line.entry.playthroughs.find { it.playthrough.id == line.session.playthroughId }?.playthrough?.platform.orEmpty() }
                }
                if (about.isNotBlank()) Muted(about, Modifier.padding(top = 4.dp), maxLines = 2)
            }
        }
        if (photos.isNotEmpty()) Moments(model, photos, 144.dp, Modifier.padding(bottom = 12.dp), edge = 12.dp)
    }
}
