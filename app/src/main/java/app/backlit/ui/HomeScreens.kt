package app.backlit.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.BuildConfig
import app.backlit.data.GameEntry
import app.backlit.data.LibraryView
import app.backlit.data.MadeArt
import app.backlit.data.Releases
import app.backlit.data.Settings
import app.backlit.data.Shelf
import app.backlit.data.loose
import app.backlit.data.quickMinutes
import app.backlit.data.twins
import app.backlit.data.upNext
import app.backlit.tr
import app.backlit.trn
import app.backlit.within
import java.time.LocalDate
import kotlinx.coroutines.flow.map
import androidx.compose.ui.text.style.TextAlign

/** Room for the floating bar. */
@Composable
internal fun tabPadding(beside: Boolean = false, selecting: Boolean = false, bar: Boolean = false): PaddingValues {
    val bars = WindowInsets.systemBars.asPaddingValues()
    return PaddingValues(
        start = if (beside) 4.dp else 20.dp, end = 20.dp,
        top = bars.calculateTopPadding() + 12.dp,
        // Room for the bar with the tabs, where that is at the bottom, or for what can be done with the chosen games.
        bottom = bars.calculateBottomPadding() + (if (selecting) 176.dp else if (railed) 32.dp else 112.dp) + if (bar) 64.dp else 0.dp,
    )
}

/** The first line of a tab: the heading of what comes first, if it has one, and at its [end] the buttons of the whole page. The dock already says which tab it is. */
@Composable
internal fun TopLine(title: String?, end: @Composable RowScope.() -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
    if (title != null) SectionTitle(title, Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
    end()
}

/** Rises 12 dp into place when [play] is true at first. */
@Composable
internal fun entrance(play: Boolean, delay: Int): Modifier {
    val progress = remember { Animatable(if (play) 0f else 1f) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(delay.toLong()); progress.animateTo(1f, Springs.rise) }
    return Modifier.graphicsLayer {
        alpha = progress.value.coerceIn(0f, 1f)
        translationY = (1 - progress.value) * 12.dp.toPx()
    }
}

@Composable
internal fun Lead(model: BacklitViewModel, state: AppState, entry: GameEntry, height: Dp, openGame: (Long, String) -> Unit, openSheet: (Sheet) -> Unit, modifier: Modifier) {
    val game = entry.game
    val current = entry.current
    val counted = state.preferences.countedBy(entry)
    SceneCard(model.covers.art(game).boxes, { openGame(game.id, "playing") }, modifier, height, hold = { openSheet(Sheet(Sheet.Kind.QUICK, game.id)) }) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GameTitle(game.title, listOf(36, 28, 24), Modifier.weight(1f), maxLines = 4, isHeading = false)
            if (current != null && current.minutes > 0) hoursAndUnit(current.minutes).let { (value, unit) -> Numeral(value, unit, 36) }
        }
        Text(
            if (current == null || current.minutes == 0) joinDetails(current?.playthrough?.platform, game.status?.label?.within(), game.progress?.let { tr("{1}% through", it) }, tr("no time logged yet")).replaceFirstChar(Char::uppercase)
            else joinDetails(current.playthrough.platform, counted?.let { tr("time {1}", it.replaceFirstChar(Char::lowercase)) }, game.status?.label?.within(), game.progress?.let { tr("{1}% through", it) }, entry.timeLeft?.let { tr("about {1} left", hours(it / 60 * 60 + if (it < 60) it else 0)) }, playthroughName(entry.ordinalOf(current.playthrough.id)).lowercaseUnless(current.playthrough.platform).takeIf { entry.playthroughs.size > 1 }),
            Modifier.padding(top = 4.dp), Backlit.colors.muted, style = Backlit.secondary,
        )
        // While the timer runs, the time is what matters.
        if (state.preferences.timer?.gameId != game.id) LeftOff(entry, Modifier.padding(top = 12.dp))
        LinkPills(model, game, Modifier.padding(top = 8.dp))
        // One tap is enough for a day like any other. Everything else has the button under it.
        if (state.preferences.timer?.gameId != game.id && current != null && counted == null) FlowRow(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
            entry.quickMinutes().forEach { m -> Pill("+${exactly(m)}", { model.logNow(entry, m) }, does = tr("Log {1} for today", exactly(m))) }
        }
        Spacer(Modifier.height(12.dp))
        PlayActions(model, entry, state.preferences.timer, counted != null, openSheet)
    }
}

@Composable
internal fun NoticeOf(model: BacklitViewModel, notice: Notice, open: (String) -> Unit, modifier: Modifier) = when (notice) {
    Notice.Crashed -> NoticeCard(tr("Backlit closed by itself"), tr("A report helps to fix it. Your games, notes and keys are not in it."), modifier) {
        Pill(tr("Send the report"), model::sendCrash)
        Pill(tr("No thanks"), model::dropCrash, does = tr("Delete the report"))
    }
    is Notice.Silent -> NoticeCard(tr("{1} stopped syncing", notice.what.service), reasonFor(notice.what), modifier) {
        Pill(tr("Fix it"), { open("connect/" + when (notice.what.service) { "Steam" -> Connection.STEAM; "Xbox" -> Connection.XBOX; else -> Connection.RETRO }.name) }, does = tr("Open the {1} settings", notice.what.service))
    }
    is Notice.NewVersion -> NoticeCard(tr("Backlit {1} is ready", notice.version), if (notice.failed) tr(FAILED) else tr("Backlit closes for a moment to install it."), modifier) {
        Pill(tr("Install"), model::installUpdate, does = tr("Install Backlit {1}", notice.version))
        Pill(tr("Not now"), { model.updateLater(notice.version) })
    }
    Notice.News -> NoticeCard(tr("New in Backlit {1}", BuildConfig.VERSION_NAME), BuildConfig.NEWS.split("\n").map { tr(it) }, modifier) { Pill(tr("OK"), model::newsSeen, does = tr("Close the news")) }
    Notice.Keep -> NoticeCard(tr("Keep your library in your account"), tr("Other people can\u2019t see it, and it comes back when you sign in."), modifier) {
        Pill(tr("Allow"), model::keepLibrary, does = tr("Allow it on Bluesky"))
        Pill(tr("Not now"), model::keepAsked)
    }
    is Notice.Stranger -> NoticeCard(tr("Add this library to {1}?", notice.account), tr("It is kept in another account so far."), modifier) {
        Pill(tr("Add it"), model::addToAccount)
        Pill(tr("Not now"), model::leaveOutOfAccount)
    }
    is Notice.NoBackup -> NoticeCard(tr("{1} games and no backup", notice.games), tr("Save a copy every week, to Google Drive or a folder."), modifier) {
        Pill(tr("Set up a backup"), { model.backupAsked(); open("backup") })
        Pill(tr("Not now"), model::backupAsked)
    }
}

/** A game's picture as a large card, with a pane of glass at its foot that holds the words. */
@Composable
internal fun SceneCard(scenes: List<Any>, onClick: () -> Unit, modifier: Modifier = Modifier, height: Dp = 440.dp, hold: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val touch = remember { MutableInteractionSource() }
    var pane by remember { mutableStateOf(Rect.Zero) }
    OnPane {
        Box(
            modifier.fillMaxWidth().pressScale(touch).clip(RoundedCornerShape(36.dp))
                .opens(touch, hold, open = onClick).heightIn(min = height),
            Alignment.BottomCenter,
        ) {
            // The pane covers the foot, so a tall picture is shown from its top.
            GlassScene(scenes, pane, 28.dp, Modifier.matchParentSize(), alignment = Alignment.TopCenter)
            Column(
                // On a long title the pane grows, and the picture above it keeps its room. With large text the buttons need some of it.
                Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp, top = if (LocalDensity.current.fontScale > 1.15f) 144.dp else 232.dp).fillMaxWidth()
                    .onGloballyPositioned { pane = it.boundsInParent() }.padding(if (Backlit.colors.slate) 20.dp + RIM / 2 else 20.dp),
                content = content,
            )
        }
    }
}

/** What comes after: the user's own queue, or a suggestion. */
@Composable
internal fun Ahead(state: AppState, open: (String) -> Unit, modifier: Modifier = Modifier) = Column(modifier.fillMaxWidth().acrylic()) {
    val queue = state.entries.upNext()
    OpenRow(tr("Up next"), null, { open("queue") }, under = queue.take(3).joinToString(", ") { it.game.title }.ifEmpty { tr("Line up games, or let Backlit pick one") })
}

/** What comes out first is on top, and games without a date are last. */
private val soonest = compareBy<GameEntry> { it.game.releasedOn ?: Long.MAX_VALUE }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.game.title }

@Composable
private fun WishRow(model: BacklitViewModel, entry: GameEntry, chosen: Boolean?, open: () -> Unit, hold: () -> Unit, change: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val game = entry.game
    val days = game.releasedOn?.let { it - java.time.LocalDate.now().toEpochDay() }
    Row(
        Modifier.fillMaxWidth().acrylic().opens(touch, hold, chosen, open).padding(start = 12.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Cover(model.covers.art(game), game.title, 12.dp, Modifier.travels("library-${game.id}").size(60.dp, 80.dp).marked(chosen, 12.dp, small = true), small = true)
        Column(Modifier.weight(1f)) {
            Text(game.title, style = Backlit.section, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Muted(game.releasedOn?.let { release(it) } ?: tr("No release day yet"), Modifier.padding(top = 2.dp))
            if (game.price != null) Text(if (game.onSale) tr("{1}, was {2}", money(game.price, game.currency), money(game.fullPrice!!, game.currency)) + if (game.shop.isEmpty()) "" else " " + tr("on {1}", game.shop) else money(game.price, game.currency) + if (game.shop.isEmpty()) "" else " " + tr("on {1}", game.shop), Modifier.padding(top = 2.dp), style = if (game.onSale) Backlit.nav else Backlit.secondary)
        }
        // Large text needs the room for the title, and the day is under it already.
        if (days != null && days > 1 && LocalDensity.current.fontScale < 1.2f) Numeral("$days", trn(days, "day", "days"), 24)
        // Lit while a reminder is set. The label says the same. A game that is out needs none.
        if (chosen == null && days != null && days > 0) IconButton(change, Modifier.size(48.dp)) {
            Icon(Icons.Bell, if (game.remind) tr("Reminder set, change it") else tr("Set a reminder"), tint = if (game.remind) Backlit.colors.edge else Backlit.colors.muted)
        }
    }
}

private fun String.lowercaseUnless(before: String) = if (before.isBlank()) this else replaceFirstChar(Char::lowercase)

@Composable
internal fun AlsoPlaying(model: BacklitViewModel, entry: GameEntry, openGame: (Long, String) -> Unit, hold: () -> Unit, modifier: Modifier) {
    val game = entry.game
    val touch = remember { MutableInteractionSource() }
    Box(
        modifier.pressScale(touch).heightIn(min = 132.dp).clip(RoundedCornerShape(24.dp))
            .opens(touch, hold) { openGame(game.id, "playing") },
        Alignment.BottomStart,
    ) {
        val scenes = model.covers.art(game).scenes
        Picture(rememberShowing(remember(scenes) { scenes.map { if (it is MadeArt) it.copy(use = MadeArt.Use.WIDE) else it } }), Modifier.travels("playing-${game.id}").matchParentSize().clip(RoundedCornerShape(24.dp)), 720)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(.15f to Color.Transparent, .5f to Shade.copy(alpha = .62f), 1f to Shade.copy(alpha = .88f))))
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 40.dp, bottom = 16.dp)) {
            GameTitle(game.title, listOf(20, 17), maxLines = 2, color = OnShade, isHeading = false)
            Text(joinDetails(entry.current?.minutes?.takeIf { it > 0 }?.let(::hours) ?: tr("Just started"), game.status?.label?.within()), color = Color(0xFFE9E4E1), style = Backlit.meta, maxLines = 1)
        }
    }
}

@Composable
internal fun LibraryScreen(
    model: BacklitViewModel,
    state: AppState,
    finder: Finder,
    openGame: (Long, String) -> Unit,
    openAdd: () -> Unit,
    openSettings: () -> Unit,
    openSheet: (Sheet) -> Unit,
    open: (String) -> Unit,
) {
    val chosen by model.chosen.collectAsStateWithLifecycle()
    val selecting = chosen != null
    val find = finder.find
    // Whoever types a title wants that game, on whatever shelf it stands.
    val finding = find.isNotBlank()
    val shelf = finder.shelf.takeIf { !finding }
    val order = Order.of(state.preferences.order)
    val here = remember(state.seen, shelf, finder.device, finding) { if (finding) state.seen else finder.here(state) }
    val lists = remember(here) { allLists(here) }
    // A list disappears with its last game.
    LaunchedEffect(here, finding) {
        if (finding) return@LaunchedEffect
        if (finder.list != null && finder.list !in lists) finder.list = null
        if (finder.automatic != null && here.none { finder.automatic in automaticLists(it.game) }) finder.automatic = null
    }
    val list = finder.list.takeIf { it in lists && !finding }
    val automatic = finder.automatic.takeIf { !finding }
    val smartList = state.smartLists.find { it.id == finder.smart && !finding }

    val shown = remember(here, list, automatic, smartList, order, find, selecting) {
        val typed = loose(find)
        here
            .filter { (list == null || list in it.game.listNames) && (automatic == null || automatic in automaticLists(it.game)) && (smartList == null || smartList.has(it)) && (!finding || typed in loose(it.game.title)) }
            .sortedWith(
                if (shelf == Shelf.WISHLIST) soonest else order.sort(),
            )
            // An expansion stands behind its main game when both are here, unless the user is looking for it or choosing games.
            .let { found -> if (find.isNotBlank() || selecting) found else found.map { it.game.id }.toSet().let { here -> found.filter { it.game.parentId !in here } } }
    }
    // By rating, the library is a ranking, and each scored game says where it stands.
    val places = remember(shown, order, shelf, finding) { if (order != Order.RATING || shelf == Shelf.WISHLIST || finding) emptyMap() else shown.filter { it.game.tenths != null }.withIndex().associate { (i, e) -> e.game.id to i + 1 } }
    val pairs = remember(state.entries) { twins(state.entries).size }
    val behind = remember(state.seen) { state.seen.mapNotNull { it.game.parentId }.groupingBy { it }.eachCount() }

    val filter = smartList?.name ?: joinDetails(finder.device?.label?.takeIf { !finding }, list ?: automatic?.let { tr(it) }).ifEmpty { null }
    // What is being played has a page of its own. Looking for something or choosing games brings back the shelf.
    val playing = if (shelf == Shelf.PLAYING && filter == null && find.isBlank() && !selecting) state.playing.filter { entry -> shown.any { it.game.id == entry.game.id } } else emptyList()
    // What was typed or chosen starts at its first game.
    val grid = rememberLazyGridState()
    OnAgain(Tab.LIBRARY) { if (grid.firstVisibleItemIndex > 12) grid.scrollToItem(12); grid.animateScrollToItem(0) }
    val asked = listOf(shelf, finder.device, list, automatic, finder.smart, order, find)
    var before by rememberSaveable { mutableStateOf(asked.toString()) }
    LaunchedEffect(asked) { if (before != asked.toString()) { before = asked.toString(); grid.scrollToItem(0) } }
    val view = state.preferences.view
    // At the top of the page, or when everything fits on it, the bar is always there.
    LaunchedEffect(grid) { snapshotFlow { grid.canScrollBackward }.collect { if (!it) finder.away = false } }

    LazyVerticalGrid(
        GridCells.Adaptive((if (view == LibraryView.LARGE) 152.dp else 96.dp) + if (railed) 24.dp else 0.dp), Modifier.fillMaxSize().nestedScroll(finder.makesWay), grid, contentPadding = tabPadding(selecting = selecting, bar = state.seen.isNotEmpty()),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val gear = @Composable { RoundAction(Icons.Settings, tr("Settings"), openSettings) }
        if (state.seen.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { TopLine(null) { gear() } }
        if (state.seen.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            Empty(tr("Your shelves are empty"), "") { MainButton(tr("Add a game"), openAdd) }
        } else {
            val now = shelf == null && filter == null && find.isBlank() && !selecting && state.playing.isNotEmpty()
            if (now) item(key = "now", span = { GridItemSpan(maxLineSpan) }) {
                PlayingStrip(model, state, openGame, openSheet, gear) { finder.all(); finder.shelf = Shelf.PLAYING }
            }
            // The line that names what is listed. It stands at the top of the page when nothing else does.
            val line: LazyGridScope.() -> Unit = {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    TopLine(filter ?: if (playing.isNotEmpty()) tr("Playing now") else if (shelf == Shelf.WISHLIST) tr("Release day") else order.label) {
                        if (selecting) {
                            val ids = shown.map { it.game.id }
                            val all = ids.isNotEmpty() && chosen.orEmpty().containsAll(ids)
                            TextButton({ model.choose(if (all) chosen.orEmpty() - ids.toSet() else chosen.orEmpty() + ids) }, Modifier.offset(x = if (now) 12.dp else 0.dp).heightIn(min = 48.dp), shown.isNotEmpty()) { Text(if (all) tr("Select none") else tr("Select all"), color = Backlit.colors.ink, style = Backlit.nav) }
                        }
                        else (filter ?: shelf?.label)?.takeIf { shown.isNotEmpty() }?.let { name -> IconAction(Icons.Share, tr("Share this list"), { model.sharing = name to shown.map { it.game.id }; open("sharelist") }) }
                        if (selecting) Unit
                        else if (smartList != null) TextButton({ finder.shaping = smartList.id }, Modifier.offset(x = if (now) 12.dp else 0.dp).heightIn(min = 48.dp)) { Text(tr("Edit list"), color = Backlit.colors.ink, style = Backlit.nav) }
                        else if (filter != null) TextButton({ finder.all() }, Modifier.offset(x = if (now) 12.dp else 0.dp).heightIn(min = 48.dp)) { Text(tr("Show every game"), color = Backlit.colors.ink, style = Backlit.nav) }
                        if (!now) gear()
                    }
                }
            }
            if (!now) line()
            val toSort = toSort(state.seen).size
            if (toSort > 0 && (shelf == null || shelf == Shelf.BACKLOG)) item(span = { GridItemSpan(maxLineSpan) }) {
                Slab(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 20.dp, vertical = 16.dp), onClick = { open("sort") }) {
                    Text(trn(toSort, "1 played game to sort", "{n} played games to sort"), style = Backlit.item)
                    Muted(tr("Mark them finished or dropped, and rate them"), Modifier.padding(top = 2.dp), Backlit.meta)
                }
            }
            if (pairs > 0 && shelf == null && filter == null) item(span = { GridItemSpan(maxLineSpan) }) {
                Slab(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 20.dp, vertical = 16.dp), onClick = { open("twins") }) {
                    Text(trn(pairs, "1 game may be here twice", "{n} games may be here twice"), style = Backlit.item)
                }
            }
            if (shelf == Shelf.BACKLOG && state.seen.any { it.game.shelf == Shelf.BACKLOG }) item(span = { GridItemSpan(maxLineSpan) }) { Ahead(state, open) }
            if (shelf == Shelf.WISHLIST && state.seen.any { it.game.shelf == Shelf.WISHLIST }) item(span = { GridItemSpan(maxLineSpan) }) { Awaited(model, state, open) }
            if (now) line()
            if (shown.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Muted(when {
                    find.isNotBlank() -> tr("No games match \"{1}\"", find.trim())
                    filter != null -> tr("No games match these filters")
                    shelf == Shelf.WISHLIST -> tr("Nothing on your wishlist yet")
                    else -> tr("Nothing in {1} yet", shelf?.label)
                }, Modifier.padding(vertical = 12.dp), Backlit.body)
            }
            // Said until it is done for the first time.
            else if (!state.preferences.handled && !selecting && playing.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Muted(if (shelf == Shelf.WISHLIST) tr("Swipe right to say you have it, left to move") else if (view == LibraryView.LIST) tr("Swipe right to play or log, left to move") else tr("Hold a game to log, rate or move it"), style = Backlit.meta)
            }
        }
        val hold = { id: Long -> model.handled(); openSheet(Sheet(Sheet.Kind.HELD, id)) }
        // A row can be pushed aside: one way to play or log, the other to move.
        val push = { entry: GameEntry, content: @Composable () -> Unit -> @Composable { Pushed(model, entry, chosen == null, openSheet, content) } }
        val openHere = { id: Long ->
            val now = chosen
            if (now != null) model.choose(if (id in now) now - id else now + id) else { model.around = shown.map { it.game.id }; openGame(id, "library") }
        }
        if (playing.isNotEmpty()) item(key = "playing", span = { GridItemSpan(maxLineSpan) }) {
            PlayingPart(model, state, playing, { id -> model.around = playing.map { it.game.id }; openGame(id, "playing") }, { openSheet(Sheet(Sheet.Kind.HELD, it)) }, openSheet, open)
        }
        else if (shelf == Shelf.WISHLIST) items(shown, key = { it.game.id }, span = { GridItemSpan(maxLineSpan) }) { entry -> push(entry) { WishRow(model, entry, chosen?.contains(entry.game.id), { openHere(entry.game.id) }, { hold(entry.game.id) }) { openSheet(Sheet(Sheet.Kind.RELEASE, entry.game.id)) } }() }
        else items(shown, key = { it.game.id }, span = { GridItemSpan(if (view == LibraryView.LIST) maxLineSpan else 1) }) { entry ->
            val settles = Modifier.animateItem(tween(180), Springs.slide, tween(120))
            if (view == LibraryView.LIST) Box(settles) { push(entry) { LibraryRow(model, entry, places[entry.game.id], behind[entry.game.id] ?: 0, shelf, chosen?.contains(entry.game.id), Modifier, { hold(entry.game.id) }) { openHere(entry.game.id) } }() }
            else LibraryTile(model, entry, places[entry.game.id], behind[entry.game.id] ?: 0, shelf, chosen?.contains(entry.game.id), settles, { hold(entry.game.id) }) { openHere(entry.game.id) }
        }
    }
}

/** What is being played, on top of the whole library. A swipe goes through them, and the shelf itself has the rest. */
@Composable
private fun PlayingStrip(model: BacklitViewModel, state: AppState, openGame: (Long, String) -> Unit, openSheet: (Sheet) -> Unit, end: @Composable () -> Unit, all: () -> Unit) {
    val playing = state.playing
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        TopLine(tr("Playing now")) {
            TextButton(all, Modifier.heightIn(min = 48.dp)) { Text(trn(playing.size, "Details", "All {n}"), color = Backlit.colors.ink, style = Backlit.nav) }
            end()
        }
        val open = { id: Long -> model.around = playing.map { it.game.id }; openGame(id, "playing") }
        if (twoPanes) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            playing.take(3).forEach { NowCard(model, state, it, { open(it.game.id) }, openSheet, Modifier.weight(1f, fill = playing.size > 1).widthIn(max = if (playing.size == 1) 560.dp else Dp.Infinity)) }
        } else Strip(12.dp) {
            items(playing, { it.game.id }) { entry -> NowCard(model, state, entry, { open(entry.game.id) }, openSheet, Modifier.fillParentMaxWidth(if (playing.size == 1) 1f else .86f)) }
        }
    }
}

/** A game being played, with the two things done most: the timer and the log. The rest is one tap away, on its page. */
@Composable
private fun NowCard(model: BacklitViewModel, state: AppState, entry: GameEntry, open: () -> Unit, openSheet: (Sheet) -> Unit, modifier: Modifier) {
    val game = entry.game
    val touch = remember { MutableInteractionSource() }
    val timer = state.preferences.timer?.takeIf { it.gameId == game.id }
    val counted = state.preferences.countedBy(entry) != null
    val start = rememberStartTimer(model)
    val log = { openSheet(Sheet(Sheet.Kind.LOG, game.id)) }
    val corner = RoundedCornerShape(CARD)
    Box(modifier.pressScale(touch).heightIn(min = 224.dp).clip(corner).opens(touch, { openSheet(Sheet(Sheet.Kind.QUICK, game.id)) }, open = open), Alignment.BottomStart) {
        val scenes = model.covers.art(game).scenes
        Picture(rememberShowing(remember(scenes) { scenes.map { if (it is MadeArt) it.copy(use = MadeArt.Use.WIDE) else it } }), Modifier.travels("playing-${game.id}").matchParentSize().clip(corner), 1080)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(.2f to Color.Transparent, .6f to Shade.copy(alpha = .62f), 1f to Shade.copy(alpha = .9f))))
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 72.dp, bottom = 12.dp), Arrangement.spacedBy(8.dp), Alignment.Bottom) {
            Column(Modifier.weight(1f).padding(bottom = 4.dp)) {
                GameTitle(game.title, listOf(26, 22, 19), maxLines = 3, color = OnShade, isHeading = false)
                val minutes = entry.current?.minutes ?: 0
                Text(
                    if (timer != null) clock(rememberMillis(timer)).let { if (timer.paused) tr("Paused at {1}", it) else it }
                    else joinDetails(if (minutes > 0) hours(minutes) else tr("Just started"), game.status?.label?.within(), entry.timeLeft?.let { tr("about {1} left", hours(it / 60 * 60 + if (it < 60) it else 0)) }),
                    Modifier.padding(top = 2.dp), Color(0xFFE9E4E1), style = if (timer != null) Backlit.item else Backlit.secondary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                entry.lastNote?.note?.let { Text(it, Modifier.padding(top = 2.dp), OnShade, style = Backlit.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            if (timer != null) {
                if (timer.paused) RoundAction(Icons.Play, tr("Resume"), { start(game.id) }, onArt = true) else RoundAction(Icons.Pause, tr("Pause"), model::pauseTimer, onArt = true)
                RoundAction(Icons.Check, tr("Stop and log"), { model.pauseTimer(); log() }, onArt = true)
            } else {
                if (!counted) RoundAction(Icons.Timer, tr("Start the timer"), { start(game.id) }, onArt = true)
                RoundAction(Icons.Add, if (counted) tr("Add a note") else tr("Log session"), log, onArt = true)
            }
        }
    }
}

/** The shelf of what is being played: the last one large, with everything there is to do, then the others and what comes next. */
@Composable
private fun PlayingPart(model: BacklitViewModel, state: AppState, playing: List<GameEntry>, openGame: (Long) -> Unit, hold: (Long) -> Unit, openSheet: (Sheet) -> Unit, open: (String) -> Unit) {
    val others = @Composable {
        if (playing.size > 1) SectionTitle(tr("Also playing"), Modifier.padding(top = if (twoPanes) 0.dp else 8.dp))
        playing.drop(1).chunked(2).forEach { row -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) { row.forEach { entry -> AlsoPlaying(model, entry, { id, _ -> openGame(id) }, { hold(entry.game.id) }, Modifier.weight(1f)) } } }
        if (state.entries.any { it.game.shelf == Shelf.BACKLOG }) Ahead(state, open, Modifier.padding(top = 8.dp))
    }
    val gaps = Arrangement.spacedBy(12.dp)
    if (twoPanes) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(20.dp)) {
        Lead(model, state, playing.first(), (window.height - 240.dp).coerceIn(440.dp, 640.dp), { id, _ -> openGame(id) }, openSheet, Modifier.weight(1f))
        Column(Modifier.weight(1f), gaps) { others() }
    } else Column(Modifier.fillMaxWidth(), gaps, Alignment.CenterHorizontally) {
        Lead(model, state, playing.first(), 440.dp, { id, _ -> openGame(id) }, openSheet, Modifier.widthIn(max = 600.dp))
        Column(Modifier.widthIn(max = 600.dp).fillMaxWidth(), gaps) { others() }
    }
}

/** What the wishlist can do besides listing games. */
@Composable
private fun Awaited(model: BacklitViewModel, state: AppState, open: (String) -> Unit) = Column(Modifier.fillMaxWidth().acrylic()) {
    val seen = remember(state.seen) { Releases(state.seen, LocalDate.now().toEpochDay()) }
    OpenRow(tr("Release calendar"), if (seen.dated == 0) null else trn(seen.dated, "1 day set", "{n} days set"), { open("releases") })
    HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = Backlit.colors.line)
    SalesRow(model, state, Modifier.padding(horizontal = 20.dp))
}

/** One switch for the whole wishlist. */
@Composable
internal fun SalesRow(model: BacklitViewModel, state: AppState, modifier: Modifier = Modifier) {
    val ask = rememberAskToNotify()
    SwitchRow(tr("Tell me about sales"), state.preferences.sales, { on -> if (!on) model.setSales(false) else ask { allowed -> if (allowed) model.setSales(true) else model.tellBlocked() } }, modifier, under = if (state.preferences.dealKey.isEmpty()) tr("On Steam") else tr("On Steam and other PC stores"))
}

/** A row that scrolls out to both edges of the screen, past the page's own margin. */
@Composable
internal fun Strip(gap: Dp, state: LazyListState = rememberLazyListState(), content: LazyListScope.() -> Unit) {
    LazyRow(
        Modifier.layout { row, room ->
            val margin = 20.dp.roundToPx()
            val placed = row.measure(room.copy(minWidth = 0, maxWidth = room.maxWidth + margin * 2))
            layout(room.maxWidth, placed.height) { placed.place(-margin, 0) }
        },
        state, PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically, content = content,
    )
}

@Composable
private fun LibraryTile(model: BacklitViewModel, entry: GameEntry, place: Int?, behind: Int, filter: Shelf?, chosen: Boolean?, modifier: Modifier, hold: () -> Unit, onClick: () -> Unit) {
    val game = entry.game
    val touch = remember { MutableInteractionSource() }
    Cover(
        model.covers.art(game), game.title, 18.dp,
        modifier.travels("library-${game.id}").pressScale(touch).fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(18.dp))
            .marked(chosen, 18.dp).opens(touch, hold, chosen, onClick)
            .semantics {
                text = AnnotatedString(game.title)
                stateDescription = (if (chosen == null) "" else (if (chosen) tr("Selected") else tr("Not selected")) + ", ") + (game.tenths?.let { tr("{1}, rated {2} out of 10", game.shelf.label, score(it)) } ?: game.shelf.label)
            },
        titled = true, badge = listOfNotNull(place?.let { "#$it" }, game.tenths?.let(::score) ?: game.shelf.label.takeIf { game.shelf != filter }, "+$behind".takeIf { behind > 0 }).joinToString("  ").ifEmpty { null },
    )
}

/** One line for each game, for long libraries. */
@Composable
private fun LibraryRow(model: BacklitViewModel, entry: GameEntry, place: Int?, behind: Int, filter: Shelf?, chosen: Boolean?, modifier: Modifier, hold: () -> Unit, onClick: () -> Unit) {
    val game = entry.game
    val touch = remember { MutableInteractionSource() }
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).opens(touch, hold, chosen, onClick).padding(end = 4.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        if (place != null) Text("$place", Modifier.widthIn(min = 28.dp).semantics { contentDescription = tr("Number {1}", place) }, if (place <= 3) Backlit.colors.ink else Backlit.colors.muted, style = Backlit.numeral(20), textAlign = TextAlign.Center, maxLines = 1)
        Cover(model.covers.art(game), game.title, 12.dp, Modifier.travels("library-${game.id}").size(48.dp, 64.dp).marked(chosen, 12.dp, small = true), small = true)
        Column(Modifier.weight(1f)) {
            Text(game.title, style = Backlit.item, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val about = joinDetails(game.shelf.label.takeIf { game.shelf != filter }, game.status?.label?.within(), entry.minutes.takeIf { it > 0 }?.let(::hours), if (behind == 0) null else tr("{1} more with it", behind)).replaceFirstChar(Char::uppercase)
            if (about.isNotEmpty()) Muted(about, Modifier.padding(top = 2.dp), Backlit.meta, 1)
        }
        game.tenths?.let { Text(score(it), Modifier.semantics { contentDescription = tr("Rated {1} out of 10", score(it)) }, style = Backlit.numeral(24)) }
    }
}

@Composable
fun SearchField(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, /** Set where the field itself can go away again. */ close: (() -> Unit)? = null) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value, onChange, modifier,
        placeholder = { Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Search, null) },
        trailingIcon = if (close != null) ({ IconAction(Icons.Close, tr("Close search"), close) }) else if (value.isEmpty()) null else ({ IconAction(Icons.Close, tr("Clear"), { onChange("") }) }),
        singleLine = true, shape = RoundedCornerShape(24.dp), textStyle = Backlit.body,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
    )
}
