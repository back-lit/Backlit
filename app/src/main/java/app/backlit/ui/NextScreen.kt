package app.backlit.ui

import app.backlit.data.told
import androidx.compose.runtime.derivedStateOf
import app.backlit.data.GameEntry
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.Forecast
import app.backlit.data.Mood
import app.backlit.data.Pace
import app.backlit.data.Picks
import app.backlit.data.Room
import app.backlit.data.Shelf
import app.backlit.data.holds
import app.backlit.data.upNext
import app.backlit.dates
import app.backlit.mark
import app.backlit.tr
import app.backlit.trn
import java.time.LocalDate
import java.time.LocalTime
import kotlin.random.Random
import kotlinx.coroutines.flow.map

private val ROW = 88.dp
private val whenDone get() = dates("MMMM yyyy")

/** How long the games of one row take. */
private enum class Lane(val english: String, val fits: (Int?) -> Boolean) {
    WEEKEND(mark("Done in a weekend"), { it != null && it <= 12 }), WEEKS(mark("A few weeks"), { it != null && it in 13..40 }), HAUL(mark("For the long haul"), { it != null && it > 40 }), UNKNOWN(mark("Length unknown"), { it == null })
}

/** Everything that answers what to play next: one game at a time for the time and mood the user is in, their own order, other people, and the rest of the backlog by length. */
@Composable
fun NextScreen(model: BacklitViewModel, state: AppState, openGame: (Long, String) -> Unit, openSheet: (Sheet) -> Unit, back: () -> Unit) {
    var room by rememberSaveable { mutableStateOf(Room.ANY) }
    var mood by rememberSaveable { mutableStateOf(Mood.ANY) }
    var pace by rememberSaveable { mutableStateOf<Pace?>(null) }
    // The same order for as long as the page is open, so going back from a game finds it where it was.
    val seed = rememberSaveable { Random.nextInt() }
    var at by rememberSaveable { mutableIntStateOf(0) }
    val people by model.social.state.collectAsStateWithLifecycle()
    val saved = remember(state.entries) { state.entries.upNext() }
    val backlog = remember(state.seen) { state.seen.filter { it.game.shelf == Shelf.BACKLOG } }
    val any = room == Room.ANY && mood == Mood.ANY && pace == null
    // What the user put first goes first, until they ask for something else.
    val leads = saved.firstOrNull { it.game.shelf == Shelf.BACKLOG }?.game?.id?.takeIf { any }
    val seen = remember(state.entries) { Forecast(state.entries, LocalDate.now().toEpochDay()) }
    val next = remember(state.seen) { state.seen.filter { e -> e.game.shelf == Shelf.WISHLIST && e.game.releasedOn?.let { it - seen.today in 2..120 } == true }.minByOrNull { it.game.releasedOn!! }?.game }
    fun most(of: Room) = when (of) { Room.WEEKEND -> seen.weekend; Room.BEFORE -> next?.let { seen.until(it.releasedOn!!) }; else -> null }?.takeIf { it >= 60 }
    fun named(of: Room) = if (of == Room.BEFORE && next != null) tr("Before {1} is out", next.title) else of.label
    val picks = remember(state.seen, room, mood, pace, leads) { Picks.of(state.seen, room, mood, seed, pace, most(room), seen.tempo).sortedBy { it.entry.game.id != leads } }
    val pick = picks.getOrNull(if (picks.isEmpty()) 0 else at % picks.size)
    // While a game is dragged, the order lives here. It is saved when the finger lifts.
    var order by remember(saved) { mutableStateOf(saved) }
    var dragged by remember { mutableStateOf<Long?>(null) }
    var pulled by remember { mutableFloatStateOf(0f) }
    val haptics = LocalHapticFeedback.current
    val step = with(LocalDensity.current) { ROW.toPx() }
    fun move(id: Long, by: Int): Boolean {
        val from = order.indexOfFirst { it.game.id == id }
        val to = from + by
        if (from < 0 || to !in order.indices) return false
        order = order.toMutableList().apply { add(to, removeAt(from)) }
        return true
    }
    val save = { model.queue(order.map { it.game.id }) }

    var asking by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    if (asking) SheetFrame({ asking = false }) { leave -> AskForm(model, people, remember { (listOfNotNull(pick?.entry) + saved + picks.map { it.entry } + backlog).told.filter { it.game.shelf == Shelf.BACKLOG }.distinctBy { it.game.id }.take(60) }, leave) }
    if (adding) SheetFrame({ adding = false }) { LineUp(model, backlog) }
    val art = pick?.let { model.covers.art(it.entry.game) }
    val scroll = rememberLazyListState()
    val reach = with(LocalDensity.current) { 200.dp.toPx() }
    val onArt by remember { derivedStateOf { scroll.firstVisibleItemIndex == 0 && scroll.firstVisibleItemScrollOffset < reach } }
    val side = Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 20.dp)

    LightOf(art, own = true) { Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Glow()
        LazyColumn(Modifier.fillMaxSize().underTop(scroll), scroll, contentPadding = PaddingValues(bottom = 32.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()), horizontalAlignment = Alignment.CenterHorizontally) {
            item(key = "pick") {
                if (pick == null) Spacer(Modifier.statusBarsPadding().height(72.dp))
                else AnimatedContent(
                    pick, contentKey = { it.entry.game.id }, label = "pick",
                    transitionSpec = { (fadeIn(tween(320)) togetherWith fadeOut(tween(220))).using(SizeTransform(clip = false) { _, _ -> Springs.fold }) },
                ) { (entry, liked) ->
                    val game = entry.game
                    val friend = remember(people, game.title) { people.friendsOn(game.title).filter { (it.tenths ?: 0) >= 80 }.maxByOrNull { it.tenths!! } }
                    ArtHead(model.covers.art(game), 296.dp) {
                        val late = remember { LocalTime.now().hour.let { it >= 16 || it < 4 } }
                        Muted(if (entry.game.id == leads) tr("First in Up next") else if (late) tr("Tonight, maybe") else tr("Today, maybe"), style = Backlit.body)
                        GameTitle(game.title, listOf(48, 40, 32, 26), Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = tr("Open game"), role = Role.Button) { openGame(game.id, "pick") }.semantics { liveRegion = LiveRegionMode.Polite }, isHeading = false)
                        val facts = joinDetails(kinds(game.genres), game.lengthHours?.let { tr("about {1}\u00A0h", it) }).replaceFirstChar(Char::uppercase)
                        if (facts.isNotEmpty()) Text(facts, Modifier.padding(top = 4.dp), style = Backlit.body)
                        if (friend != null) Muted(tr("{1} gave it {2}", people.person(friend.by).short, score(friend.tenths!!)))
                        else if (liked != null) Muted(tr("You rate {1} {2} on average", tr(liked.name), score(liked.average)))
                    }
                }
            }
            item(key = "answers") {
                Column(side) {
                    if (backlog.isEmpty()) { if (order.isEmpty()) Empty(tr("Your backlog is empty"), tr("Add a few games and Backlit can choose between them.")) { MainButton(tr("Back"), back) } }
                    else {
                        if (pick == null) Empty(tr("Nothing fits"), "") { MainButton(tr("Show any game"), { room = Room.ANY; mood = Mood.ANY; pace = null; at = 0 }) }
                        else Row(Modifier.fillMaxWidth().padding(top = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                            MainButton(tr("Play this"), { openSheet(Sheet(Sheet.Kind.START, pick.entry.game.id)) }, Modifier.weight(1f))
                            if (picks.size > 1) QuietButton(tr("Another"), { at = (at + 1) % picks.size }, icon = Icons.Shuffle)
                        }
                        // Only what the backlog can answer.
                        Box(Modifier.padding(top = 12.dp)) { Strip(8.dp) {
                            item { Choice(
                                named(room),
                                Room.entries.filter { r -> r == Room.ANY || r == room || (if (r.hours != null) backlog.any { it.game.lengthHours != null && it.game.lengthHours in r.hours } else most(r)?.let { much -> backlog.any { e -> e.leftFor(seen.tempo)?.let { it <= much } == true } } == true) }
                                    .map { named(it) to (it == room) },
                                room != Room.ANY,
                            ) { label -> room = Room.entries.first { named(it) == label }; at = 0 } }
                            item { Choice(mood.label, Mood.entries.filter { m -> m == Mood.ANY || m == mood || backlog.any { e -> (e.game.genreNames + e.game.traitNames).any { it in m.kinds } || e.game.moodNames.any { it in m.moods } } }.map { it.label to (it == mood) }, mood != Mood.ANY) { label -> mood = Mood.entries.first { it.label == label }; at = 0 } }
                            val paces = Pace.entries.filter { p -> backlog.any { it.game.pace == p } }
                            if (paces.isNotEmpty()) item { Choice(pace?.let { tr("{1} pace", it.label) } ?: tr("Any pace"), listOf(tr("Any pace") to (pace == null)) + paces.map { it.label to (it == pace) }, pace != null) { label -> pace = paces.find { it.label == label }; at = 0 } }
                        } }
                        if (people.signedIn && backlog.told.size >= 2) OpenRow(tr("Ask others"), null, { asking = true }, Modifier.padding(top = 8.dp), tr("Let people on Backlit vote"), 0.dp)
                    }
                }
            }
            if (order.isNotEmpty() || backlog.isNotEmpty()) item(key = "order") {
                Column(side.padding(top = 20.dp, bottom = 4.dp)) { SectionTitle(tr("Up next")); Outlook(seen) }
            }
            itemsIndexed(order, key = { _, e -> e.game.id }) { i, entry ->
                val id = entry.game.id
                val held = dragged == id
                val ahead = seen.queue.find { it.entry.game.id == id }
                Row(
                    Modifier.then(if (held) Modifier.zIndex(1f) else Modifier.animateItem(tween(180), Springs.slide, tween(120))).widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 20.dp).heightIn(min = ROW)
                        .graphicsLayer { translationY = if (held) pulled else 0f }
                        .then(if (held) Modifier.clip(RoundedCornerShape(20.dp)).background(Backlit.colors.sheet) else Modifier)
                        .semantics {
                            customActions = listOfNotNull(
                                if (i > 0) CustomAccessibilityAction(tr("Move up")) { move(id, -1).also { save() } } else null,
                                if (i < order.lastIndex) CustomAccessibilityAction(tr("Move down")) { move(id, 1).also { save() } } else null,
                            )
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${i + 1}", Modifier.width(36.dp), Backlit.colors.muted, style = Backlit.numeral(20), textAlign = TextAlign.Center)
                    Box(Modifier.weight(1f)) {
                        GameRow(model, entry, joinDetails(ahead?.minutes?.let(::hours) ?: tr("length unknown"), ahead?.takeIf { it.minutes != null }?.doneOn?.let { tr("done in {1}", LocalDate.ofEpochDay(it).format(dates("MMM yyyy"))) }).replaceFirstChar(Char::uppercase)) { openGame(id, "pick") }
                    }
                    IconAction(Icons.Close, tr("Take {1} out", entry.game.title), { model.queue(id, false) }, Modifier.offset(x = 12.dp))
                    Box(
                        Modifier.offset(x = 12.dp).size(48.dp).clearAndSetSemantics {}.pointerInput(id) {
                            detectVerticalDragGestures(
                                onDragStart = { dragged = id; pulled = 0f; haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
                                onDragEnd = { dragged = null; pulled = 0f; save() },
                                onDragCancel = { dragged = null; pulled = 0f; save() },
                            ) { change, by ->
                                change.consume()
                                pulled += by
                                val way = if (pulled > step / 2) 1 else if (pulled < -step / 2) -1 else 0
                                if (way != 0) { if (move(id, way)) { pulled -= way * step; haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) } else pulled = pulled.coerceIn(-step / 2, step / 2) }
                            }
                        },
                        Alignment.Center,
                    ) { Icon(Icons.Grip, null, tint = Backlit.colors.muted) }
                }
            }
            if (backlog.any { it.game.queued == null }) item(key = "add") { OpenRow(tr("Add to Up next"), null, { adding = true }, side, edge = 0.dp) }
            item(key = "lanes") {
                Column(side) {
                    Lane.entries.forEach { lane ->
                        val games = picks.filter { lane.fits(it.entry.game.lengthHours) }
                        if (games.isNotEmpty()) {
                            Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { SectionTitle(tr(lane.english)); Muted("${games.size}", style = Backlit.meta) }
                            Strip(4.dp) {
                                items(games, { it.entry.game.id }) { (entry, _) ->
                                    val touch = remember { MutableInteractionSource() }
                                    Cover(
                                        model.covers.art(entry.game), entry.game.title, 10.dp,
                                        Modifier.pressScale(touch).width(104.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).opens(touch, null) { openGame(entry.game.id, "pick") }.semantics { contentDescription = joinDetails(entry.game.title, entry.game.lengthHours?.let { tr("about {1}\u00A0h", it) }) },
                                        titled = true, badge = entry.game.lengthHours?.let { "$it\u00A0${tr("h")}" },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        FloatingTop { RoundAction(Icons.Back, tr("Back"), back, onArt = art != null && onArt) }
    } }
}

/** The backlog, to put games at the end of the user's order. */
@Composable
private fun LineUp(model: BacklitViewModel, backlog: List<GameEntry>) {
    var find by rememberSaveable { mutableStateOf("") }
    // Each stays where it is once it is added, so nothing moves under the finger.
    val all = remember { backlog.filter { it.game.queued == null }.sortedByDescending { it.game.touchedAt }.map { it.game.id } }
    val now = remember(backlog) { backlog.associateBy { it.game.id } }
    SheetTitle(tr("Add to Up next"))
    if (all.size > 8) SearchField(find, { find = it }, trn(all.size, "Find in 1 game", "Find in {n} games"), Modifier.fillMaxWidth())
    Column {
        all.mapNotNull { now[it] }.filter { it.game.title.holds(find) }.take(40).forEach { entry ->
            val id = entry.game.id
            val on = entry.game.queued != null
            key(id) {
                GameRow(model, entry, joinDetails(entry.game.lengthHours?.let { tr("about {1}\u00A0h", it) }, entry.game.genreNames.firstOrNull()?.let { tr(it) }).replaceFirstChar(Char::uppercase), on, end = { Icon(if (on) Icons.Check else Icons.Add, null, Modifier.padding(end = 4.dp)) }) { model.queue(id, !on) }
            }
        }
    }
}

/** Everything still to play, at the pace of the last weeks. */
@Composable
private fun Outlook(seen: Forecast) {
    if (seen.guess == null || seen.games == 0) return
    Muted(
        tr("{1} to go in Backlog and Playing", hours(seen.minutes)) + if (seen.doneOn == null) "" else ". " + tr("At {1} a week, done around {2}", hours(seen.perWeek), LocalDate.ofEpochDay(seen.doneOn).format(whenDone)),
        Modifier.padding(top = 4.dp), Backlit.meta,
    )
}

/** One question with its answer on it. A tap shows the others. */
@Composable
private fun Choice(label: String, answers: List<Pair<String, Boolean>>, set: Boolean, choose: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Chip(set, { open = true }, label, small = true, role = Role.DropdownList)
        DropdownMenu(open, { open = false }) {
            answers.forEach { (name, on) -> DropdownMenuItem({ Text(name) }, { open = false; choose(name) }, Modifier.semantics { selected = on }, trailingIcon = { if (on) Icon(Icons.Check, null, Modifier.size(20.dp)) }) }
        }
    }
}
