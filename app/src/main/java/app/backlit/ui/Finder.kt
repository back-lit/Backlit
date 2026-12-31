package app.backlit.ui

import app.backlit.mark
import app.backlit.tr
import app.backlit.trn
import app.backlit.data.Untidy
import app.backlit.data.rankOrder
import java.time.LocalDate
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.Device
import app.backlit.data.GameEntry
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import app.backlit.data.LibraryView
import app.backlit.data.Service
import app.backlit.data.Shelf
import app.backlit.data.SmartList
import app.backlit.within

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
    shelf: MutableState<Shelf?>, device: MutableState<Device?>, list: MutableState<String?>, automatic: MutableState<String?>, smart: MutableState<Long?>,
    find: MutableState<String>, finding: MutableState<Boolean>, open: MutableState<Boolean>, shaping: MutableState<Long?>,
) {
    var shelf by shelf
    var device by device
    var list by list
    var automatic by automatic
    var smart by smart
    var find by find
    /** Whether the bar is a text field right now. */
    var finding by finding
    /** Whether the sheet with the rest of the filters is open. */
    var open by open
    /** The smart list being made or changed. 0 is a new one. */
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
    fun here(state: AppState) = state.seen.filter { (shelf == null || it.game.shelf == shelf) && (device == null || device in it.devices) }

    /** A list with rules of its own is read over the whole library. */
    fun pick(list: SmartList) { choose(smart = list.id.takeIf { smart != it }); shelf = null; device = null }
    fun all() { list = null; automatic = null; smart = null; device = null }
    fun choose(list: String? = null, automatic: String? = null, smart: Long? = null) { this.list = list; this.automatic = automatic; this.smart = smart }
}

/** In pixels: a few millimetres on any phone. */
private const val TURN = 60f

@Composable
internal fun rememberFinder(): Finder {
    val shelf = rememberSaveable { mutableStateOf<Shelf?>(null) }
    val device = rememberSaveable { mutableStateOf<Device?>(null) }
    val list = rememberSaveable { mutableStateOf<String?>(null) }
    val automatic = rememberSaveable { mutableStateOf<String?>(null) }
    val smart = rememberSaveable { mutableStateOf<Long?>(null) }
    val find = rememberSaveable { mutableStateOf("") }
    val finding = rememberSaveable { mutableStateOf(false) }
    val open = rememberSaveable { mutableStateOf(false) }
    val shaping = rememberSaveable { mutableStateOf<Long?>(null) }
    return remember { Finder(shelf, device, list, automatic, smart, find, finding, open, shaping) }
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
        Modifier.heightIn(min = 48.dp).selectable(on, role = role, onClick = choose).drawBehind { if (on) drawRect(c.ink, Offset(0f, size.height - 6.dp.toPx()), Size(size.width, 2.dp.toPx())) },
        Alignment.Center,
    ) { Text(label, color = if (on) c.ink else c.muted, style = if (on) Backlit.item else Backlit.body, maxLines = 1) }
}

/** Every shelf and list that has something in it, and the way to all the other filters. */
@Composable
private fun RowScope.Shelves(state: AppState, finder: Finder, gap: Dp = 8.dp, one: @Composable (Boolean, () -> Unit, String, Int) -> Unit) {
    val here = remember(state.seen, finder.shelf, finder.device) { finder.here(state) }
    val lists = remember(here) { allLists(here) }
    // The chosen shelf comes fully into view, with a bit of the one before it.
    val row = rememberLazyListState()
    val peek = with(LocalDensity.current) { 56.dp.roundToPx() }
    LaunchedEffect(finder.shelf) { row.animateScrollToItem(finder.shelf?.let { it.ordinal + 1 } ?: 0, if (finder.shelf == null) 0 else -peek) }
    LazyRow(Modifier.weight(1f).keepsSwipe().softEdges { row.canScrollBackward to row.canScrollForward }, row, horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
        item { one(finder.shelf == null && finder.smart == null, { finder.shelf = null; finder.smart = null }, tr("All"), state.seen.size) }
        items(Shelf.entries) { s ->
            one(finder.shelf == s, { finder.shelf = if (finder.shelf == s) null else s; finder.smart = null }, s.label, state.seen.count { it.game.shelf == s })
        }
        if (lists.isNotEmpty() || state.smartLists.isNotEmpty()) item { Box(Modifier.padding(horizontal = 4.dp).size(1.dp, 28.dp).background(Backlit.colors.line)) }
        items(state.smartLists, key = { "smart-${it.id}" }) { l ->
            one(finder.smart == l.id, { finder.pick(l) }, l.name, state.seen.count(l::has))
        }
        items(lists) { l -> one(finder.list == l, { finder.choose(list = l.takeIf { finder.list != it }) }, l, here.count { l in it.game.listNames }) }
    }
    val narrowed = finder.automatic != null || finder.device != null
    Box {
        IconAction(Icons.Sort, tr("Sort and filter"), { finder.open = true }, Modifier.semantics { if (narrowed) stateDescription = tr("Filter on") })
        if (narrowed) Box(Modifier.align(Alignment.TopEnd).offset((-10).dp, 10.dp).size(8.dp).clip(CircleShape).background(Backlit.colors.edge))
    }
}

/** The two sheets the library can open: everything that sorts and filters, and the rules of a smart list. */
@Composable
internal fun FinderSheets(model: BacklitViewModel, state: AppState, finder: Finder, go: (String) -> Unit) {
    val here = finder.here(state)
    val shaping = finder.shaping
    if (shaping != null) {
        val draft = state.smartLists.find { it.id == shaping } ?: draft(finder, here)
        SheetFrame({ finder.shaping = null }) { leave -> SmartForm(draft, state.seen, { model.save(it); leave() }, if (draft.id == 0L) null else ({ model.delete(draft); leave() })) }
    } else if (finder.open) SheetFrame({ finder.open = false }) { leave -> FinderForm(model, state, finder, here, { finder.open = false; go(it) }, leave) }
}

/** The rules of a smart list that shows what the filters show now. */
private fun draft(finder: Finder, here: List<GameEntry>): SmartList {
    val automatic = finder.automatic
    return SmartList(
        name = "", shelves = finder.shelf?.name.orEmpty(), tags = automatic?.takeIf { a -> here.any { a in it.game.genreNames || a in it.game.traitNames || a in it.game.moodNames } }.orEmpty(),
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
    val own = remember(here) { allLists(here) }
    if (own.isNotEmpty() || state.smartLists.isNotEmpty()) Part(tr("Your lists")) {
        state.smartLists.forEach { l -> Chip(finder.smart == l.id, { finder.pick(l); leave() }, l.name, count = state.seen.count(l::has), small = true) }
        own.forEach { l -> Chip(finder.list == l, { finder.choose(list = l.takeIf { finder.list != it }); leave() }, l, count = here.count { l in it.game.listNames }, small = true) }
    }
    // Only worth the room once there is something to tell apart.
    val devices = Device.entries.filter { d -> state.seen.any { d in it.devices } }
    if (devices.size > 1 || finder.device != null) Part(tr("Played on")) { devices.forEach { d -> Chip(finder.device == d, { finder.device = d.takeIf { finder.device != it }; leave() }, d.label, small = true) } }
    automaticCounts(here).forEach { (title, names) ->
        Part(title) { names.forEach { (name, games) -> Chip(finder.automatic == name, { finder.choose(automatic = name.takeIf { finder.automatic != it }); leave() }, tr(name), count = games, small = true) } }
    }
    val series = rememberSeries(state).size
    val untidy = remember(state.entries) { Untidy(state.entries).count }
    Column(Modifier.fillMaxWidth().acrylic()) {
        if (series > 0) { OpenRow(tr("Series"), trn(series, "1 series", "{n} series"), { go("series") }); Line() }
        val kept = finder.automatic?.let { name -> joinDetails(tr(name), finder.shelf?.label?.within()) }
        if (kept != null && state.smartLists.none { it.name == kept }) { OpenRow(tr("Keep this filter as a list"), null, { model.save(draft(finder, here).copy(name = kept)); leave() }, under = kept); Line() }
        OpenRow(tr("New smart list"), null, { finder.open = false; finder.shaping = 0 }, under = tr("Such as not played, under 10 hours, on Switch"))
        Line()
        OpenRow(tr("Select several games"), null, { leave(); model.choose(emptySet()) })
        if (untidy > 0) { Line(); OpenRow(tr("Tidy up"), "$untidy", { go("tidy") }, under = tr("Missing covers, platforms and dates")) }
        if (finder.shelf == Shelf.BACKLOG && here.isNotEmpty()) { Line(); OpenRow(tr("Remove all backlog games"), null, { leave(); model.emptyBacklog() }) }
    }
}

/** Chips run out softly on the side where there are more of them. */
private fun Modifier.softEdges(more: () -> Pair<Boolean, Boolean>) = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val (before, after) = more()
    val soft = 16.dp.toPx()
    if (before) drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), 0f, soft), size = Size(soft, size.height), blendMode = BlendMode.DstIn)
    if (after) drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), size.width - soft, size.width), Offset(size.width - soft, 0f), Size(soft, size.height), blendMode = BlendMode.DstIn)
}

/** Between the rows of one pane. */
@Composable
internal fun Line() = HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = Backlit.colors.line)
