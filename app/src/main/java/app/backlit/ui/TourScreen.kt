package app.backlit.ui

import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.MutableIntState
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateIntAsState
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.GameArt
import app.backlit.data.Phone
import app.backlit.data.Picked
import app.backlit.data.Shelf
import app.backlit.data.StoreGame
import app.backlit.data.artOf
import app.backlit.data.holds
import app.backlit.data.plain
import app.backlit.data.popularGames
import app.backlit.tr
import app.backlit.trn
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private const val STEPS = 4

/** Everything said on the tour. Nothing reaches the library before its end. [assumed] were already marked as being played when the user got there. */
@Serializable
private data class Tour(
    val step: Int = 1, val rest: Boolean = true, val finished: List<Picked> = emptyList(), val playing: List<Picked> = emptyList(), val assumed: List<Picked>? = null,
)

private val TourSaver = Saver<Tour, String>({ Json.encodeToString(Tour.serializer(), it) }, { Json.decodeFromString(Tour.serializer(), it) })

private fun List<Picked>.toggled(pick: Picked) = if (any { it.key == pick.key }) filter { it.key != pick.key } else this + pick

/**
 * Fills a new library in four steps: sources, finished games, games in progress and scores. Every step can be left as it is.
 * [again] is for someone who opened it from Settings, and can leave the way they came.
 */
@Composable
fun TourScreen(model: BacklitViewModel, state: AppState, again: Boolean, open: (Connection) -> Unit, choose: (String) -> Unit, done: () -> Unit) {
    var tour by rememberSaveable(stateSaver = TourSaver) { mutableStateOf(Tour()) }
    val steam by model.steam.collectAsStateWithLifecycle()
    val people by model.social.state.collectAsStateWithLifecycle()
    val copy by model.vault.collectAsStateWithLifecycle()
    LaunchedEffect(state.preferences.steamConnected) { if (state.preferences.steamConnected) model.loadSteam() }

    // On Steam, but not in the library yet.
    val owned = remember(steam.owned, state.entries) {
        val here = state.entries.mapNotNull { it.game.steamAppId }.toSet()
        steam.owned.orEmpty().filter { it.appId !in here }.sortedByDescending { it.total }
    }
    // The user's own games come first, the most played at the front, and then what many people have played.
    val candidates = remember(owned, state.entries) {
        val mine = state.entries.filter { it.game.shelf == Shelf.BACKLOG || it.game.shelf == Shelf.PLAYING }.sortedByDescending { it.minutes }
            .map { Picked(it.game.title, it.game.year, it.game.coverUrl, it.game.id, it.game.steamAppId, it.game.tenths) } +
            owned.map { Picked(it.name, null, it.coverUrl, appId = it.appId) }
        val names = (state.entries.map { it.game.title } + owned.map { it.name }).map(::plain).toSet()
        mine + popularGames.filter { plain(it.title) !in names }.map { it.picked() }
    }
    val here = remember(state.entries) { state.entries.map { plain(it.game.title) }.toSet() }
    val recent = remember(owned, state.entries) {
        val now = state.playing.map { it.game.id }.toSet()
        val fresh = owned.filter { it.recentMinutes > 0 }.map { it.appId }.toSet()
        candidates.filter { it.gameId in now || it.appId != null && it.appId in fresh }
    }
    fun finish(skip: Boolean = false) {
        // Whoever only came to look leaves everything as it was.
        if (skip && again && tour.finished.isEmpty() && tour.playing.map { it.key }.toSet() == tour.assumed.orEmpty().map { it.key }.toSet()) return done()
        val playing = tour.playing.filter { p -> tour.finished.none { it.key == p.key } }
        val dropped = tour.assumed.orEmpty().filter { p -> (playing + tour.finished).none { it.key == p.key } }
        model.endTour(tour.finished, playing, dropped, tour.rest && owned.isNotEmpty() && !skip)
        done()
    }
    fun next() {
        val to = tour.step + 1
        if (to > STEPS || to == STEPS && tour.finished.isEmpty()) finish()
        else if (to == 3 && tour.assumed == null) tour = tour.copy(step = to, assumed = recent, playing = recent.filter { r -> tour.finished.none { it.key == r.key } })
        else tour = tour.copy(step = to)
    }
    // The library came back, so there is nothing left to fill in.
    LaunchedEffect(copy, state.entries.isEmpty()) { if (!again && copy.found && copy.safe && state.entries.isNotEmpty()) { model.welcome(); done() } }
    val back = { if (tour.step > 1) tour = tour.copy(step = tour.step - 1) else done() }
    BackHandler(tour.step > 1) { back() }
    val art = { pick: Picked -> state.entry(pick.gameId ?: -1)?.let { model.covers.art(it.game) } ?: artOf(pick.title, pick.coverUrl) }

    AnimatedContent(
        tour.step, label = "step",
        transitionSpec = {
            val way = if (targetState > initialState) 1 else -1
            (fadeIn(tween(220, easing = EnterEasing)) + slideInHorizontally(Springs.slide) { it / 5 * way }) togetherWith
                (fadeOut(tween(180, easing = TouchEasing)) + slideOutHorizontally(Springs.slide) { -it / 5 * way })
        },
    ) { step ->
        val top = @Composable { TourTop(step, if (step > 1 || again) back else null) { finish(skip = true) } }
        when (step) {
            1 -> Sources(model, state, owned.size, steam.busy, tour.rest, { tour = tour.copy(rest = it) }, people.joined, open, choose, top, ::next)
            2 -> PickStep(
                model, here, tr("Which have you finished?"), { trn(it, "game finished", "games finished") }, tour.finished, candidates, art, top, tr("Next"), ::next,
            ) { tour = tour.copy(finished = tour.finished.toggled(it)) }
            3 -> PickStep(
                model, here + tour.finished.map { plain(it.title) }, tr("What are you playing now?"), { trn(it, "game in progress", "games in progress") }, tour.playing,
                candidates.filter { c -> tour.finished.none { it.key == c.key } }, art, top, if (tour.finished.isEmpty()) tr("Done") else tr("Next"), ::next,
            ) { tour = tour.copy(playing = tour.playing.toggled(it)) }
            else -> ScoreStep(tour.finished, art, top, { finish() }) { key, tenths -> tour = tour.copy(finished = tour.finished.map { if (it.key == key) it.copy(tenths = tenths) else it }) }
        }
    }
}

private fun StoreGame.picked() = Picked(title, year, coverUrl)

/** The way back, how far along it is in the app's own blocks, and the way out. */
@Composable
private fun TourTop(step: Int, back: (() -> Unit)?, skip: () -> Unit) {
    val c = Backlit.colors
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Box(Modifier.width(72.dp)) { if (back != null) RoundAction(Icons.Back, tr("Back"), back) else Spacer(Modifier.size(48.dp)) }
        Row(Modifier.width(136.dp).clearAndSetSemantics { contentDescription = tr("Step {1} of {2}", step, STEPS) }, Arrangement.spacedBy(6.dp)) {
            repeat(STEPS) { Box(Modifier.weight(1f).height(12.dp).clip(RoundedCornerShape(4.dp)).background(if (it < step) c.edge else c.quiet)) }
        }
        TextButton(skip, Modifier.widthIn(min = 72.dp).heightIn(min = 48.dp)) { Text(tr("Skip"), color = c.ink, style = Backlit.item) }
    }
}

@Composable
private fun Heading(text: String, modifier: Modifier = Modifier) = Text(text, modifier.semantics { heading() }, style = Backlit.currentTitle.copy(fontWeight = Backlit.body.fontWeight))

/** The button that stays at the bottom, and what stands beside it. */
@Composable
private fun TourBottom(modifier: Modifier, foot: MutableIntState, tall: Boolean = false, content: @Composable () -> Unit) = Box(
    modifier.fillMaxWidth().onSizeChanged { foot.intValue = it.height }
        .navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = if (tall) 48.dp else 32.dp, bottom = 16.dp),
    Alignment.BottomCenter,
) { Box(Modifier.widthIn(max = 600.dp).fillMaxWidth()) { content() } }

/** The page fades out before the buttons at its foot. */
private fun Modifier.aboveFoot(foot: MutableIntState) = fadesFoot(.04f to 0f) { foot.intValue.toFloat() }

@Composable
private fun Sources(
    model: BacklitViewModel, state: AppState, onSteam: Int, reading: Boolean, rest: Boolean, setRest: (Boolean) -> Unit, joined: Boolean,
    open: (Connection) -> Unit, choose: (String) -> Unit, top: @Composable () -> Unit, next: () -> Unit,
) {
    val phone by model.phone.collectAsStateWithLifecycle()
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { uri -> model.import(uri) } }
    val linked = state.preferences.steamConnected
    val counted = state.entries.count { it.game.phonePackage != null }
    val found = state.entries.size + onSteam
    val foot = remember { mutableIntStateOf(0) }
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Column(Modifier.fillMaxSize().aboveFoot(foot).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            top()
            Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp)) {
                if (found == 0) {
                    // The app's own mark lights up, once.
                    var lit by rememberSaveable { mutableStateOf(false) }
                    val light = remember { Animatable(if (lit) 100f else 0f) }
                    LaunchedEffect(Unit) { light.animateTo(100f, tween(900, 200, EnterEasing)); lit = true }
                    ScoreBlocks(light.value.toInt(), Modifier.padding(top = 12.dp).clearAndSetSemantics {})
                    Text("Backlit", Modifier.padding(top = 24.dp).semantics { heading() }, style = Backlit.numeral(64))
                    Muted(tr("What you play, how long, and what you thought of it, kept on this phone"), Modifier.padding(top = 12.dp), Backlit.body)
                } else {
                    val shown by animateIntAsState(found, tween(700, easing = EnterEasing), label = "found")
                    Numeral("$shown", trn(found, "game found", "games found"), 88, Modifier.clearAndSetSemantics { contentDescription = tr("{1} games found", found) })
                }
                Heading(tr("Bring your games in"), Modifier.padding(top = 28.dp))
                Muted(tr("Anything you link keeps itself up to date"), Modifier.padding(top = 4.dp, bottom = 20.dp), Backlit.body)
                Column(Modifier.fillMaxWidth().acrylic()) {
                    SourceRow(Icons.Computer, "Steam", if (linked && reading) tr("Reading your games") else tr("Games and hours"), if (linked) tr("Linked") else null, tr("Link"), tr("Link Steam")) { if (linked) choose("steam") else open(Connection.STEAM) }
                    if (onSteam > 0) SwitchRow(tr("Put the rest of them in your backlog"), rest, setRest, Modifier.padding(start = 54.dp, end = 20.dp))
                    Line()
                    val xbox = state.preferences.xboxConnected
                    SourceRow(Icons.Pad, "Xbox", tr("Games and hours"), if (xbox) tr("Linked") else null, tr("Link"), tr("Link Xbox")) { if (xbox) choose("xbox") else open(Connection.XBOX) }
                    Line()
                    SourceRow(
                        Icons.Phone, tr("Games on this phone"), if (counted > 0) (trn(counted, "1 game counted", "{n} games counted")) else tr("Counts how long each is open"),
                        if (phone.allowed) tr("Linked") else null, tr("Link"), tr("Link games on this phone"),
                    ) { if (phone.allowed) choose("phone") else open(Connection.PHONE) }
                    if (state.entries.isEmpty() && !joined) Line()
                    if (state.entries.isEmpty() && !joined) SourceRow(Icons.Person, tr("Your Bluesky account"), tr("Brings back what you had"), null, tr("Sign in"), tr("Sign in with Bluesky")) { choose("join") }
                    // It would take the place of games that are here.
                    if (state.entries.isEmpty()) Line()
                    if (state.entries.isEmpty()) SourceRow(Icons.File, tr("A Backlit backup"), tr("The library from your last phone"), null, null, tr("Open a backup")) { importer.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }
                }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp).acrylic().heightIn(min = 72.dp).padding(horizontal = 20.dp, vertical = 12.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Icon(Icons.Pad, null, Modifier.size(24.dp), Backlit.colors.muted)
                    Column {
                        Text(tr("PlayStation and Switch"), style = Backlit.item)
                        Muted(tr("You pick these on the next page"), Modifier.padding(top = 2.dp))
                    }
                }
                Spacer(Modifier.navigationBarsPadding().height(120.dp))
            }
        }
        TourBottom(Modifier.align(Alignment.BottomCenter), foot) { MainButton(tr("Next"), next, Modifier.fillMaxWidth()) }
    }
}

@Composable
private fun SourceRow(icon: ImageVector, label: String, about: String, state: String?, offer: String?, does: String, open: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = does, role = Role.Button, onClick = open).heightIn(min = 72.dp).padding(horizontal = 20.dp, vertical = 12.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(24.dp), Backlit.colors.muted)
        Column(Modifier.weight(1f)) {
            Text(label, style = Backlit.item)
            Muted(about, Modifier.padding(top = 2.dp))
        }
        when {
            state != null -> {
                Icon(Icons.Check, null, Modifier.size(18.dp))
                Text(state, style = Backlit.nav)
            }
            offer != null -> Box(Modifier.control(18.dp).padding(horizontal = 16.dp, vertical = 8.dp)) { Text(offer, style = Backlit.nav) }
            else -> Icon(Icons.Next, null, Modifier.size(20.dp))
        }
    }
}

/** What a search came to. [games] is null while nothing could be reached. */
private data class Found(val title: String, val games: List<Picked>?)

@Composable
private fun PickStep(
    model: BacklitViewModel, taken: Set<String>, title: String, unit: (Int) -> String, picked: List<Picked>, candidates: List<Picked>, art: (Picked) -> GameArt,
    top: @Composable () -> Unit, action: String, next: () -> Unit, toggle: (Picked) -> Unit,
) {
    var search by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf<Found?>(null) }
    val wanted = search.trim()
    val focus = LocalFocusManager.current
    LaunchedEffect(wanted) {
        if (wanted.length < 2) { found = null; return@LaunchedEffect }
        delay(400)
        found = Found(wanted, model.find(wanted))
    }
    val shown = remember(candidates, picked, wanted, found, taken) {
        val known = candidates.map { it.key }.toSet()
        // Picks that came from a search stay in sight after it.
        val own = picked.filter { it.key !in known } + candidates
        if (wanted.isEmpty()) own else {
            val near = own.filter { it.title.holds(wanted) }
            val names = near.map { plain(it.title) }.toSet()
            near + found?.takeIf { it.title == wanted }?.games.orEmpty().filter { plain(it.title) !in names && plain(it.title) !in taken }.distinctBy { plain(it.title) }
        }
    }
    val chosen = picked.map { it.key }.toSet()
    val foot = remember { mutableIntStateOf(0) }
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        LazyVerticalGrid(
            GridCells.Adaptive(104.dp), Modifier.widthIn(max = 600.dp).fillMaxSize().aboveFoot(foot), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 232.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "top") {
                Column {
                    // The top bar reaches past the margins of the grid.
                    Box(Modifier.layout { bar, room -> 16.dp.roundToPx().let { edge -> bar.measure(room.offset(horizontal = edge * 2)).let { layout(it.width - edge * 2, it.height) { it.place(-edge, 0) } } } }) { top() }
                    Column(Modifier.padding(horizontal = 4.dp)) {
                        Numeral("${picked.size}", unit(picked.size), 64, Modifier.padding(top = 4.dp))
                        Heading(title, Modifier.padding(top = 12.dp, bottom = 16.dp))
                        SearchField(search, { search = it }, tr("Search"), Modifier.fillMaxWidth().padding(bottom = 8.dp))
                    }
                }
            }
            items(shown, key = { it.key }) { pick -> CoverPick(pick, art(pick), pick.key in chosen) { toggle(pick) } }
            if (wanted.length >= 2) item(span = { GridItemSpan(maxLineSpan) }, key = "end") {
                Column(Modifier.padding(horizontal = 4.dp), Arrangement.spacedBy(12.dp)) {
                    val answer = found?.takeIf { it.title == wanted }
                    Muted(
                        when {
                            answer == null -> tr("Searching")
                            answer.games == null -> tr("No connection")
                            shown.isEmpty() && plain(wanted) in taken -> tr("Already marked, or in your library")
                            shown.isEmpty() -> tr("Nothing found under this title")
                            else -> tr("Not here? Add it by its title")
                        }, style = Backlit.body,
                    )
                    val typed = Picked(wanted)
                    if (answer != null && plain(wanted) !in taken && shown.none { plain(it.title) == plain(wanted) } && plain(wanted).isNotEmpty()) QuietButton(tr("Add {1}", wanted), { toggle(typed); search = ""; focus.clearFocus() })
                }
            }
        }
        TourBottom(Modifier.align(Alignment.BottomCenter), foot, tall = true) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.Bottom) {
                LitShelf(picked, art, Modifier.weight(1f))
                MainButton(action, next)
            }
        }
    }
}

@Composable
private fun CoverPick(pick: Picked, art: GameArt, chosen: Boolean, toggle: () -> Unit) {
    val c = Backlit.colors
    val shape = RoundedCornerShape(18.dp)
    // The ring stands off the cover, so it reads against any picture.
    Box(
        Modifier.padding(horizontal = 4.dp).aspectRatio(2 / 3f).then(if (chosen) Modifier.border(3.dp, c.edge, shape) else Modifier).padding(if (chosen) 5.dp else 0.dp)
            .clip(RoundedCornerShape(if (chosen) 13.dp else 18.dp)).toggleable(chosen, role = Role.Checkbox) { toggle() }.semantics { contentDescription = pick.title },
    ) {
        Cover(art, pick.title, if (chosen) 13.dp else 18.dp, Modifier.fillMaxSize(), titled = true)
        if (chosen) Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(28.dp).clip(CircleShape).background(c.edge), Alignment.Center) { Icon(Icons.Check, null, Modifier.size(18.dp), c.onEdge) }
    }
}

/** Picked covers stand on a lit bar, the newest at the front. */
@Composable
private fun LitShelf(picked: List<Picked>, art: (Picked) -> GameArt, modifier: Modifier) {
    val c = Backlit.colors
    val row = rememberLazyListState()
    LaunchedEffect(picked.size) { if (picked.isNotEmpty()) row.animateScrollToItem(picked.lastIndex) }
    Column(modifier.clearAndSetSemantics {}) {
        LazyRow(Modifier.fillMaxWidth().height(84.dp), row, contentPadding = PaddingValues(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy((-18).dp)) {
            items(picked, key = { it.key }) { pick ->
                val drop = remember { Animatable(0f) }
                LaunchedEffect(Unit) { drop.animateTo(1f, Springs.settle) }
                Cover(art(pick), pick.title, 8.dp, Modifier.size(56.dp, 84.dp).graphicsLayer { alpha = drop.value.coerceIn(0f, 1f); translationY = (drop.value - 1) * 12.dp.toPx() }.border(1.dp, c.ground.copy(alpha = .6f), RoundedCornerShape(8.dp)), small = true)
            }
        }
        Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(4.dp)).background(Brush.verticalGradient(listOf(lerp(c.edge, Color.White, if (c.dark) .6f else .25f), c.edge))))
    }
}

/** One swipe and one score for each game just marked as finished, in that game's own light. */
@Composable
private fun ScoreStep(games: List<Picked>, art: (Picked) -> GameArt, top: @Composable () -> Unit, done: () -> Unit, rate: (String, Int?) -> Unit) {
    val pages = rememberPagerState { games.size }
    val scope = rememberCoroutineScope()
    val now = games.getOrNull(pages.currentPage) ?: return
    // The blocks stay above the button, also on a small phone.
    val tall = (window.height - 440.dp).coerceIn(168.dp, 390.dp)
    val wide = tall * 2 / 3
    LightOf(art(now), own = true) {
        Glow()
        val foot = remember { mutableIntStateOf(0) }
        Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
            Column(Modifier.fillMaxSize().aboveFoot(foot).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                top()
                Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp)) {
                    Heading(tr("How good was it?"))
                    Muted(tr("{1} of {2}", pages.currentPage + 1, games.size), Modifier.padding(top = 4.dp), Backlit.body)
                }
                BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                    HorizontalPager(pages, contentPadding = PaddingValues(horizontal = ((maxWidth - wide) / 2).coerceAtLeast(0.dp)), pageSize = PageSize.Fixed(wide), beyondViewportPageCount = 1, key = { games[it].key }) { page ->
                        Box(
                            Modifier.size(wide, tall).graphicsLayer {
                                val off = abs(pages.getOffsetDistanceInPages(page)).coerceAtMost(1f)
                                scaleX = 1 - off * .154f; scaleY = scaleX; alpha = 1 - off * .5f
                            }.semantics { contentDescription = games[page].title },
                        ) { Cover(art(games[page]), games[page].title, 18.dp, Modifier.fillMaxSize(), titled = true) }
                    }
                }
                Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                    var dragged by remember(now.key) { mutableStateOf<Int?>(null) }
                    val shown = dragged ?: now.tenths
                    Row(Modifier.fillMaxWidth().heightIn(min = 72.dp), Arrangement.Center, Alignment.CenterVertically) {
                        if (shown == null) Muted(tr("Tap or drag to rate"), style = Backlit.body)
                        else ScoreSteps(now.tenths ?: shown, { rate(now.key, it) }) {
                            Rolling(shown, Modifier.widthIn(min = 128.dp).clearAndSetSemantics {}, Backlit.numeral(64), TextAlign.Center)
                        }
                    }
                    RatingBlocks(now.tenths, { rate(now.key, it) }, Modifier.padding(top = 12.dp), onDrag = { dragged = it })
                }
                Spacer(Modifier.navigationBarsPadding().height(104.dp))
            }
            TourBottom(Modifier.align(Alignment.BottomCenter), foot) {
                val last = pages.currentPage == games.lastIndex
                MainButton(if (last) tr("Open your library") else tr("Next game"), { if (last) done() else scope.launch { pages.animateScrollToPage(pages.currentPage + 1, animationSpec = Springs.scroll) } }, Modifier.fillMaxWidth())
            }
        }
    }
}
