package app.backlit.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.Platform
import app.backlit.data.ownSystems
import app.backlit.data.GameEntry
import app.backlit.data.LibraryView
import app.backlit.data.OwnList
import app.backlit.data.Service
import app.backlit.data.Shelf
import app.backlit.data.SmartList
import app.backlit.data.Untidy
import app.backlit.data.rankOrder
import app.backlit.mark
import app.backlit.tr
import app.backlit.trn
import app.backlit.within
import java.time.LocalDate

internal enum class Order(val english: String) {
    PLAYED(mark("Last played")), RATING(mark("Rating")), TITLE(mark("Title")), HOURS(mark("Hours played")), LENGTH(mark("Shortest first")), RELEASE(mark("Release date")), ADDED(mark("Date added"));

    val label get() = tr(english)

    companion object { fun of(name: String) = entries.find { it.name == name } ?: PLAYED }

    /** What a game lacks puts it last. */
    fun sort(): Comparator<GameEntry> = when (this) {
        PLAYED -> compareByDescending<GameEntry> { it.lastPlayedOn ?: Long.MIN_VALUE }.thenByDescending { it.game.touchedAt }
        RATING -> rankOrder
        TITLE -> byTitle
        HOURS -> compareByDescending<GameEntry> { it.minutes }.then(byTitle)
        LENGTH -> compareBy<GameEntry> { it.game.lengthHours ?: Int.MAX_VALUE }.then(byTitle)
        RELEASE -> compareByDescending<GameEntry> { e -> e.game.releasedOn ?: e.game.year?.let { LocalDate.ofYearDay(it, 1).toEpochDay() } ?: Long.MIN_VALUE }.then(byTitle)
        // Games are numbered as they come in.
        ADDED -> compareByDescending { it.game.id }
    }
}

private val byTitle = compareBy<GameEntry, String>(String.CASE_INSENSITIVE_ORDER) { it.game.title }

/** What the library shows. The bar at the bottom sets it, and the page above follows. */
@Stable
internal class Finder(
    shelf: MutableState<Shelf?>, system: MutableState<Platform?>, list: MutableState<String?>, automatic: MutableState<String?>,
    find: MutableState<String>, finding: MutableState<Boolean>, open: MutableState<Boolean>, shaping: MutableState<String?>,
) {
    var shelf by shelf
    /** What the user has or played it on. */
    var system by system
    var list by list
    var automatic by automatic
    var find by find
    /** Whether the bar is a text field right now. */
    var finding by finding
    /** Whether the sheet with the rest of the filters is open. */
    var open by open
    /** The list being made or changed. An empty name is a new one. */
    var shaping by shaping
    /** Whether the bar has made way for the games. Scrolling on moves it away and scrolling back brings it again. */
    var away by mutableStateOf(false)
    /** Whether the page shows the shelves itself, at their own place above the games. */
    var inPage by mutableStateOf(true)
    /** Whether the bar above the tabs is there: once the shelves have scrolled away, and for typing. */
    val barred get() = finding || !inPage && !away
    val makesWay = object : NestedScrollConnection {
        private var run = 0f
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            // Counted since the finger last turned, so a hand that trembles moves nothing.
            run = if (run * consumed.y < 0) consumed.y else run + consumed.y
            if (run < -TURN) away = true else if (run > TURN) away = false
            return Offset.Zero
        }
    }

    /** What can be chosen from, and how many each choice would leave, follows the shelf. */
    fun here(state: AppState) = state.seen.filter { (shelf == null || it.game.shelf == shelf) && (system == null || system in it.ownSystems) }

    /** A list begins with all of its games. A shelf chosen after it narrows it down. */
    fun pick(list: OwnList) { choose(list = list.name.takeIf { this.list != it }); shelf = null; system = null }
    fun all() { list = null; automatic = null; system = null }
    fun choose(list: String? = null, automatic: String? = null) { this.list = list; this.automatic = automatic }
}

/** In pixels: a few millimetres on any phone. */
private const val TURN = 60f

@Composable
internal fun rememberFinder(): Finder {
    val shelf = rememberSaveable { mutableStateOf<Shelf?>(null) }
    val system = rememberSaveable { mutableStateOf<Platform?>(null) }
    val list = rememberSaveable { mutableStateOf<String?>(null) }
    val automatic = rememberSaveable { mutableStateOf<String?>(null) }
    val find = rememberSaveable { mutableStateOf("") }
    val finding = rememberSaveable { mutableStateOf(false) }
    val open = rememberSaveable { mutableStateOf(false) }
    val shaping = rememberSaveable { mutableStateOf<String?>(null) }
    return remember { Finder(shelf, system, list, automatic, find, finding, open, shaping) }
}

/** Search, shelves and the user's own lists in one row, where the thumb is. [modifier] brings the glass. */
@Composable
internal fun FinderBar(state: AppState, finder: Finder, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    if (finder.finding) {
        val focus = remember { FocusRequester() }
        val stop = { finder.finding = false; finder.find = "" }
        BackHandler(onBack = stop)
        LaunchedEffect(Unit) { if (finder.find.isEmpty()) focus.requestFocus() }
        SearchField(finder.find, { finder.find = it }, tr("Title"), Modifier.weight(1f).focusRequester(focus), close = stop)
        return@Row
    }
    IconAction(Icons.Search, tr("Find in your library"), { finder.finding = true })
    Shelves(state, finder) { on, choose, label, count -> Chip(on, choose, label, count = count, small = true) }
}

/** The shelves as plain words above the games. */
@Composable
internal fun ShelfTabs(state: AppState, finder: Finder, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Shelves(state, finder, 20.dp) { on, choose, label, count ->
        WordTab("$label $count", on, Role.Checkbox, choose)
    }
}

/** A choice that is only a word, underlined while it is on. */
@Composable
internal fun WordTab(label: String, on: Boolean, role: Role = Role.Tab, choose: () -> Unit) {
    val c = Backlit.colors
    Box(
        Modifier.clip(RoundedCornerShape(8.dp)).heightIn(min = 48.dp).selectable(on, role = role, onClick = choose).drawBehind { if (on) drawRect(c.ink, Offset(0f, size.height - 6.dp.toPx()), Size(size.width, 2.dp.toPx())) },
        Alignment.Center,
    ) { Text(label, color = if (on) c.ink else c.muted, style = if (on) Backlit.item else Backlit.body, maxLines = 1) }
}

/** Such words in a row. The open one stays in view, and the row runs out softly where it goes on. */
@Composable
internal fun WordTabs(labels: List<String>, open: Int, modifier: Modifier = Modifier, choose: (Int) -> Unit) {
    val scroll = rememberScrollState()
    val places = remember { mutableStateMapOf<Int, Int>() }
    val peek = with(LocalDensity.current) { 56.dp.roundToPx() }
    LaunchedEffect(open, places[open]) { places[open]?.let { scroll.animateScrollTo((it - peek).coerceAtLeast(0)) } }
    Row(modifier.keepsSwipe().softEdges { scroll.canScrollBackward to scroll.canScrollForward }.horizontalScroll(scroll).padding(horizontal = 20.dp).selectableGroup(), Arrangement.spacedBy(20.dp)) {
        labels.forEachIndexed { i, label -> Box(Modifier.onPlaced { places[i] = it.positionInParent().x.toInt() }) { WordTab(label, i == open) { choose(i) } } }
    }
}

/** Every shelf and list that has something in it, and the way to all the other filters. */
@Composable
private fun RowScope.Shelves(state: AppState, finder: Finder, gap: Dp = 8.dp, one: @Composable (Boolean, () -> Unit, String, Int) -> Unit) {
    val counts = remember(state.lists) { state.lists.associate { l -> l.name to state.seen.count(l::has) } }
    // The chosen shelf comes fully into view, with a bit of the one before it.
    val row = rememberLazyListState()
    val peek = with(LocalDensity.current) { 56.dp.roundToPx() }
    LaunchedEffect(finder.shelf, finder.list) {
        val at = finder.shelf?.let { it.ordinal + 1 } ?: state.lists.indexOfFirst { it.name == finder.list }.takeIf { it >= 0 }?.let { it + Shelf.entries.size + 2 } ?: 0
        row.animateScrollToItem(at, if (at == 0) 0 else -peek)
    }
    LazyRow(Modifier.weight(1f).keepsSwipe().softEdges { row.canScrollBackward to row.canScrollForward }, row, horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
        item { one(finder.shelf == null && finder.list == null, { finder.shelf = null; finder.list = null }, tr("All"), state.seen.size) }
        items(Shelf.entries) { s ->
            one(finder.shelf == s, { finder.shelf = if (finder.shelf == s) null else s }, s.label, state.seen.count { it.game.shelf == s })
        }
        if (state.lists.isNotEmpty()) item { Box(Modifier.padding(horizontal = 4.dp).size(1.dp, 28.dp).background(Backlit.colors.line)) }
        items(state.lists, key = { "list-${it.name}" }) { l -> one(finder.list == l.name, { finder.pick(l) }, l.name, counts[l.name] ?: 0) }
    }
    val narrowed = finder.automatic != null || finder.system != null
    Box {
        IconAction(Icons.Sort, tr("Sort and filter"), { finder.open = true }, Modifier.semantics { if (narrowed) stateDescription = tr("Filter on") })
        if (narrowed) Box(Modifier.align(Alignment.TopEnd).offset((-10).dp, 10.dp).size(8.dp).clip(CircleShape).background(Backlit.colors.edge))
    }
}

/** The two sheets the library can open: everything that sorts and filters, and a list of the user's own. */
@Composable
internal fun FinderSheets(model: BacklitViewModel, state: AppState, finder: Finder, go: (String) -> Unit) {
    val here = finder.here(state)
    val shaping = finder.shaping
    if (shaping != null) {
        val rules = state.lists.find { it.name == shaping }?.rules ?: draft(finder, here)
        SheetFrame({ finder.shaping = null }) { leave -> ListForm(rules, shaping.ifEmpty { null }, state.seen, { model.save(it, shaping.ifEmpty { it.name }); if (finder.list == shaping) finder.list = it.name.trim(); leave() }, if (shaping.isEmpty()) null else ({ finder.list = null; model.deleteList(shaping); leave() })) }
    } else if (finder.open) SheetFrame({ finder.open = false }) { leave -> FinderForm(model, state, finder, here, { finder.open = false; go(it) }, leave) }
}

/** The rules of a list that shows what the filters show now. */
private fun draft(finder: Finder, here: List<GameEntry>): SmartList {
    val automatic = finder.automatic
    return SmartList(
        name = "", shelves = finder.shelf?.name.orEmpty(), platforms = finder.system?.name.orEmpty(), tags = automatic?.takeIf { a -> here.any { a in it.game.genreNames || a in it.game.traitNames || a in it.game.moodNames } }.orEmpty(),
        longest = 10.takeIf { automatic == "Under 10 hours" }, shortest = 40.takeIf { automatic == "Over 40 hours" }, service = Service.entries.find { it.label == automatic },
    ).let { if (automatic == "10 to 40 hours") it.copy(shortest = 10, longest = 40) else it }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.FinderForm(model: BacklitViewModel, state: AppState, finder: Finder, here: List<GameEntry>, go: (String) -> Unit, leave: () -> Unit) {
    SheetTitle(tr("Sort and filter"))
    @Composable fun Part(title: String, chips: @Composable () -> Unit) = Column {
        SectionTitle(title, Modifier.padding(bottom = 4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
    }
    if (finder.shelf != Shelf.WISHLIST) {
        Part(tr("Sort by")) { Order.entries.forEach { Chip(Order.of(state.preferences.order) == it, { model.setOrder(it.name); leave() }, it.label, small = true, role = Role.RadioButton) } }
        Part(tr("Show as")) { LibraryView.entries.forEach { Chip(state.preferences.view == it, { model.setView(it); leave() }, it.label, small = true, role = Role.RadioButton) } }
    }
    if (state.lists.isNotEmpty()) Part(tr("Your lists")) {
        state.lists.forEach { l -> Chip(finder.list == l.name, { finder.pick(l); leave() }, l.name, count = state.seen.count(l::has), small = true) }
    }
    // Only worth the room once there is something to tell apart.
    val systems = Platform.entries.filter { p -> state.seen.any { p in it.ownSystems } }
    if (systems.size > 1 || finder.system != null) Part(tr("Played on")) {
        // Counted without this choice, or every other one would say 0.
        val open = state.seen.filter { finder.shelf == null || it.game.shelf == finder.shelf }
        systems.forEach { p -> Chip(finder.system == p, { finder.system = p.takeIf { finder.system != it }; leave() }, p.label, count = open.count { p in it.ownSystems }, small = true) }
    }
    automaticCounts(here).forEach { (title, names) ->
        Part(title) { names.forEach { (name, games) -> Chip(finder.automatic == name, { finder.choose(automatic = name.takeIf { finder.automatic != it }); leave() }, tr(name), count = games, small = true) } }
    }
    val series = rememberSeries(state).size
    Column(Modifier.fillMaxWidth().acrylic()) {
        if (series > 0) { OpenRow(tr("Series"), trn(series, "1 series", "{n} series"), { go("series") }); Line() }
        // A list has no rule for what is paused or has no end.
        val kept = joinDetails(finder.automatic?.takeIf { it !in MODES }?.let { tr(it) }, finder.system?.label, finder.shelf?.label?.within()).takeIf { finder.automatic !in MODES && (finder.automatic != null || finder.system != null) }
        if (kept != null && state.lists.none { it.name == kept }) { OpenRow(tr("Keep this filter as a list"), null, { model.save(draft(finder, here).copy(name = kept)); leave() }, under = kept); Line() }
        OpenRow(tr("New list"), null, { finder.open = false; finder.shaping = "" })
        Line()
        OpenRow(tr("Select several games"), null, { leave(); model.choose(emptySet()) })
    }
}

/** Chips run out softly on the side where there are more of them. */
internal fun Modifier.softEdges(more: () -> Pair<Boolean, Boolean>) = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val (before, after) = more()
    val soft = 16.dp.toPx()
    if (before) drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), 0f, soft), size = Size(soft, size.height), blendMode = BlendMode.DstIn)
    if (after) drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), size.width - soft, size.width), Offset(size.width - soft, 0f), Size(soft, size.height), blendMode = BlendMode.DstIn)
}

/** Between the rows of one pane. */
@Composable
internal fun Line() = HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = Backlit.colors.line)
