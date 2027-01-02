package app.backlit.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.SearchState
import app.backlit.data.*
import app.backlit.mark
import app.backlit.social.Found
import app.backlit.social.Post
import app.backlit.social.SocialState
import app.backlit.tr
import app.backlit.trn
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json

/** Made once. The list never changes. */
private val wellKnown by lazy { popularGames.map { Tile(it.title, artOf(it.title, it.coverUrl), Game(title = it.title, year = it.year, priceId = it.appId, coverUrl = it.coverUrl), null, null) } }

internal class Tile(val title: String, val art: GameArt, val game: Game, val badge: String?, val said: String?)

private val GameSaver = Saver<Game?, String>(
    save = { it?.let { game -> Json.encodeToString(game) } ?: "" },
    restore = { if (it.isEmpty()) null else Json.decodeFromString<Game>(it) },
)

/** How many games stand over the people and lists before the rest is asked for. */
private const val FEW = 4

/** One field for games, people and lists. While it is empty, there are ways to look around. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(model: BacklitViewModel, state: AppState, people: SocialState, /** Where games can be brought in from. */ ways: List<Pair<String, () -> Unit>>, openKeys: () -> Unit, openGame: (Long) -> Unit, open: (String) -> Unit) {
    val query by model.query.collectAsStateWithLifecycle()
    val search by model.search.collectAsStateWithLifecycle()
    val typed = query.trim()
    var byHand by rememberSaveable { mutableStateOf(false) }
    var placing by rememberSaveable(stateSaver = GameSaver) { mutableStateOf(null) }
    val to = model.placed ?: Shelf.BACKLOG
    val add = { game: Game -> shelfFor(game, to).let { on -> suggestedPlatform(game, state).let { model.addAndStay(game.copy(shelf = on, ownedOn = if (on == Shelf.BACKLOG) it else game.ownedOn), it, 0) { } } } }
    val table = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { uri -> model.importTable(uri) { } } }
    BackHandler(query.isNotEmpty()) { model.query.value = "" }

    val (_, ideas) = rememberDiscover(model)
    val mine = rememberMine(state)
    val wait = rememberWait()
    val asking = rememberFound(model, if (people.joined) typed else "")
    val found = asking?.getOrNull()
    val lists = remember(ideas, typed) { if (typed.length < 2) emptyList() else ideas.lists.filter { l -> l.title.holds(typed) || l.games.any { plain(it.title) == plain(typed) } } }
    var allGames by rememberSaveable(typed) { mutableStateOf(false) }
    var allPeople by rememberSaveable(typed) { mutableStateOf(false) }

    val focus = remember { FocusRequester() }
    val asked by model.searchRequest.collectAsStateWithLifecycle()
    LaunchedEffect(asked) { if (asked) { model.searchRequest.value = false; focus.requestFocus() } }
    val list = rememberLazyListState()
    OnAgain(Tab.SEARCH) { list.toTop(); focus.requestFocus() }

    val fits = Modifier.widthIn(max = 600.dp).fillMaxWidth()
    val room = tabPadding()
    Column(Modifier.fillMaxSize().padding(top = room.calculateTopPadding()), horizontalAlignment = Alignment.CenterHorizontally) {
        SearchField(query, { model.query.value = it }, tr("Games, people and lists"), fits.padding(horizontal = 20.dp).focusRequester(focus))
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().imePadding(), list, PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = if (WindowInsets.isImeVisible) 16.dp else room.calculateBottomPadding()),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (search == SearchState.Idle) {
                item(key = "ways") { Ways(model, people, ideas, fits, ways + (tr("From a spreadsheet") to { table.launch(TABLES) }), first = state.entries.isEmpty(), open) }
                item(key = "genres") { SectionTitle(tr("Genres"), fits.padding(top = 16.dp, bottom = 4.dp)) }
                genres(open)
                return@LazyColumn
            }
            val rows = (search as? SearchState.Results)?.hits?.all.orEmpty()
            // Alone on the page, the games need not make room for anything.
            val cut = !allGames && rows.size > FEW && (found?.isNotEmpty() == true || lists.isNotEmpty())
            item(key = "games") { HeadOf(tr("Games"), cut, fits) { allGames = true } }
            when (val s = search) {
                SearchState.Idle -> Unit
                SearchState.Loading -> item(key = "wait") { Waiting(tr("Searching"), wait, fits) { FaintGames() } }
                is SearchState.Nothing -> item(key = "nothing") { Muted(if (s.hits.onlyStores) tr("No games found. The games database did not answer, so console games may be missing. Try again in a moment.") else tr("No games found"), fits.semantics { liveRegion = LiveRegionMode.Polite }, Backlit.body) }
                is SearchState.Results -> items(if (cut) rows.take(FEW) else rows, { it.key }) { one ->
                    val game = one.game
                    val had = remember(state.entries, one) { state.entries.having(game) }
                    Row(
                        fits.after(wait).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClickLabel = if (had != null) tr("Open game") else tr("Add")) { if (had != null) openGame(had.game.id) else placing = game }.padding(vertical = 4.dp),
                        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                    ) {
                        Cover(remember(one) { artOf(game.title, one.picture) }, game.title, 12.dp, Modifier.size(48.dp, 72.dp), small = true)
                        Column(Modifier.weight(1f)) {
                            Text(game.title, style = Backlit.item, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val out = game.releasedOn?.takeIf { it > LocalDate.now().toEpochDay() }?.let { release(it) } ?: game.year?.toString()
                            Muted(joinDetails(out, had?.let { it.game.tenths?.let { given -> tr("you gave it {1}", score(given)) } ?: tr("in {1}", it.game.shelf.label) } ?: one.detail).replaceFirstChar(Char::uppercase), Modifier.padding(top = 2.dp), Backlit.meta, 1)
                        }
                        if (had != null) Box(Modifier.padding(4.dp).size(40.dp).clip(CircleShape).background(Backlit.colors.main).semantics { contentDescription = tr("In library") }, Alignment.Center) { Icon(Icons.Check, null, Modifier.size(20.dp), Backlit.colors.onMain) }
                        else RoundAction(Icons.Add, tr("Add {1} to {2}", game.title, shelfFor(game, to).label), { add(game) })
                    }
                }
                is SearchState.Problem -> item(key = "problem") {
                    if (s.problem == RawgProblem.OFFLINE) Notice(tr("No connection"), tr("Check your internet connection."), fits) { MainButton(tr("Try again"), model::retrySearch, Modifier.fillMaxWidth()) }
                    else Notice(tr("Search is not responding"), tr("Try again in a few minutes."), fits) { MainButton(tr("Try again"), model::retrySearch, Modifier.fillMaxWidth()) }
                }
            }
            val hits = when (val s = search) { is SearchState.Results -> s.hits; is SearchState.Nothing -> s.hits; else -> null }
            // Only for those it concerns, and under what was found.
            if (hits != null && !hits.complete) item(key = "part") {
                OpenRow(
                    when (hits.refused) {
                        RawgProblem.KEY_REFUSED -> tr("RAWG refused your key")
                        RawgProblem.LIMIT -> tr("Your RAWG key is used up for now")
                        null -> if (hits.onlyStores) tr("Console games may be missing") else tr("Some games may be missing")
                        else -> tr("RAWG is not responding")
                    },
                    null, if (hits.refused == null) model::retrySearch else openKeys, fits.acrylic(),
                    under = if (hits.refused == null) (if (hits.onlyStores) tr("The games database did not answer. Tap to try again") else tr("A store did not answer. Tap to try again")) else tr("Results from {1}", if (hits.onlyStores) tr("Steam and the App Store") else tr("the other databases")),
                )
            }
            if (!found.isNullOrEmpty()) {
                val some = !allPeople && found.size > FEW - 1
                item(key = "people") { HeadOf(tr("People"), some, fits.padding(top = 20.dp)) { allPeople = true } }
                items(if (some) found.take(FEW - 1) else found, { it.person.did }) { one -> Box(fits) { PersonRow(model, people, one.person, one.here, open) } }
            }
            if (asking?.isFailure == true) item(key = "nobody") { HeadOf(tr("People"), false, fits.padding(top = 20.dp)) { }; Muted(tr("Bluesky did not answer. Try again in a moment"), fits, Backlit.body) }
            if (lists.isNotEmpty()) {
                item(key = "lists") { HeadOf(tr("Lists"), false, fits.padding(top = 20.dp)) { } }
                items(lists.take(8), { it.uri }) { l -> Box(fits) { ListRow(model, mine, people, l, open) } }
            }
            if (search != SearchState.Loading) item(key = "hand") { Box(fits.padding(top = 12.dp)) { Pill(tr("Not here? Add it yourself"), { byHand = true }) } }
        }
    }

    val picked = placing
    if (picked != null) SheetFrame({ placing = null }) {
        PlaceForm(model, picked, state, model.placed) { game, platform, minutes ->
            // Something to wish for says little about the next one.
            if (game.shelf != Shelf.WISHLIST || model.placed != null) model.placed = game.shelf
            model.addAndStay(game, platform, minutes) { placing = null }
        }
    } else if (byHand) SheetFrame({ byHand = false }) {
        DetailsForm(model, Game(title = typed), tr("Enter a game"), tr("Next")) { placing = it; byHand = false }
    }
}

@Composable
private fun HeadOf(title: String, more: Boolean, modifier: Modifier, all: () -> Unit) = Row(modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
    SectionTitle(title, Modifier.weight(1f))
    if (more) TextButton(all, Modifier.offset(x = 12.dp).heightIn(min = 48.dp)) { Text(tr("All"), color = Backlit.colors.muted, style = Backlit.nav) }
}

/** People whose name or handle has [typed] in it. Null while Bluesky is being asked. */
@Composable
private fun rememberFound(model: BacklitViewModel, typed: String): Result<List<Found>>? =
    produceState<Result<List<Found>>?>(null, typed) { value = null; if (typed.length >= 2) { delay(400); value = model.social.search(typed)?.let { Result.success(it) } ?: Result.failure(IOException()) } }.value

/** Ways to look around without a word in mind. Only those that lead somewhere are here. */
@Composable
private fun Ways(model: BacklitViewModel, people: SocialState, ideas: Discover, modifier: Modifier, from: List<Pair<String, () -> Unit>>, first: Boolean, open: (String) -> Unit) {
    Row(modifier.outset(20.dp).keepsSwipe().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), Arrangement.spacedBy(8.dp)) {
        // Whoever starts with nothing has the most use for it.
        if (first) Import(from)
        if (ideas.best.isNotEmpty()) Pill(tr("Best rated"), { open("find/best") })
        if (ideas.played.isNotEmpty()) Pill(tr("Played now"), { open("find/now") })
        Pill(tr("By mood"), { open("find/mood") })
        if (ideas.lists.isNotEmpty()) Pill(tr("Lists"), { open("lists") })
        if (people.joined) Pill(tr("People"), { open("people") })
        Pill(tr("Well known"), { open("find/known") })
        if (!first) Import(from)
    }
}

private fun LazyListScope.genres(open: (String) -> Unit) = item(key = "tiles") {
    BoxWithConstraints(Modifier.widthIn(max = 900.dp).fillMaxWidth()) {
        val across = if (maxWidth < 560.dp) 2 else if (maxWidth < 800.dp) 3 else 5
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Genre.entries.chunked(across).forEach { some -> Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) { some.forEach { GenreTile(it, Modifier.weight(1f).fillMaxHeight()) { open("find/${it.tag}") } }; repeat(across - some.size) { Spacer(Modifier.weight(1f)) } } }
        }
    }
}

@Composable
private fun GenreTile(genre: Genre, modifier: Modifier, open: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    Box(modifier.pressScale(touch).heightIn(min = 92.dp).clip(RoundedCornerShape(18.dp)).background(Shade).opens(touch, null, open = open), Alignment.BottomStart) {
        Picture(
            rememberShowing(remember(genre) { listOf(steamScene(genre.art)) }),
            Modifier.matchParentSize().drawWithContent { drawContent(); drawRect(Shade.copy(alpha = .22f)); drawRect(Brush.verticalGradient(.3f to Shade.copy(alpha = 0f), 1f to Shade.copy(alpha = .8f))) }, 720,
            alignment = BiasAlignment(genre.side, 0f),
        )
        Text(genre.label, Modifier.padding(horizontal = 14.dp, vertical = 12.dp), OnShade, style = Backlit.item)
    }
}

/** A wall of covers: a genre by Steam's number, or "best", "now", "mood" or "known". */
@Composable
fun WallScreen(model: BacklitViewModel, state: AppState, what: String, open: (String) -> Unit, back: () -> Unit) {
    val (people, ideas) = rememberDiscover(model)
    val mine = rememberMine(state)
    val kinds by model.kinds.collectAsStateWithLifecycle()
    var chosen by rememberSaveable { mutableStateOf(MOODS.first { it in moodTags }) }
    val feels = remember(people.moods) { (MOODS.filter { it in moodTags } + people.moods).distinct() }
    val tag = if (what == "mood") moodTags[chosen] else what.toIntOrNull()
    val kind = tag?.let { kinds[it] }
    LaunchedEffect(tag) { if (tag != null && kinds[tag] == null) model.moreOf(tag) }
    if (what == "mood" && people.joined) LaunchedEffect(chosen) { model.social.feeling(chosen) }
    @Composable fun tile(post: Post, badge: String?, said: String?) = Tile(post.title, artOf(model, mine, post.title, post.cover, post), gameOf(post), badge, said)
    val shop = kind?.games.orEmpty().map { Tile(it.title, shopArt(model, it), it.game, null, null) }
    val tiles = when (what) {
        "best" -> ideas.best.map { (post, tally) -> tile(post, score(tally.average), ratings(tally.count)) }
        "now" -> ideas.played.map { (post, n) -> tile(post, null, trn(n, "1 person", "{n} people")) }
        "known" -> wellKnown
        // What people on Backlit felt goes before what Steam's players say.
        "mood" -> (people.feeling[chosen].orEmpty().map { tile(it, null, null) } + shop).distinctBy { plain(it.title) }
        else -> shop
    }
    val title = when (what) { "best" -> tr("Best rated"); "now" -> tr("Played now"); "known" -> tr("Well known"); "mood" -> tr("By mood"); else -> Genre.entries.find { "${it.tag}" == what }?.label.orEmpty() }
    val to = model.placed ?: Shelf.BACKLOG
    val wait = rememberWait()
    val scroll = rememberLazyGridState()
    LaunchedEffect(chosen) { if (what == "mood" && scroll.firstVisibleItemIndex > 1) scroll.scrollToItem(0) }
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Ground()
        LazyVerticalGrid(
            GridCells.Adaptive(112.dp), Modifier.widthIn(max = 900.dp).fillMaxSize().systemBarsPadding(), scroll, PaddingValues(start = 4.dp, end = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val across: (Any, @Composable () -> Unit) -> Unit = { key, content -> item(key, { GridItemSpan(maxLineSpan) }) { Box(Modifier.padding(horizontal = 16.dp)) { content() } } }
            across("\u0000head") { PageHeader(title, back) }
            if (what == "mood") across("\u0000moods") { Row(Modifier.fillMaxWidth().outset(16.dp).horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 8.dp), Arrangement.spacedBy(8.dp)) {
                feels.forEach { m -> Chip(m == chosen, { chosen = m }, Pace.entries.find { it.english == m }?.let { tr("{1} pace", it.label) } ?: tr(m), small = true, role = Role.RadioButton) }
            } }
            items(tiles, { it.title }) { t ->
                val had = remember(state.entries, t.game) { state.entries.having(t.game)?.game?.id }
                val look = { open(if (had != null) "game/$had?from=wall" else pageOf(t.game)) }
                AddableCover(t, had != null, to, { if (had != null) look() else model.addAndStay(t.game.copy(shelf = to, ownedOn = if (to == Shelf.BACKLOG) suggestedPlatform(t.game, state) else ""), suggestedPlatform(t.game, state), 0) { } }, look, 10)
            }
            if (kind != null && (kind.next != null || kind.failed)) across("\u0000more") {
                if (kind.failed) Column(Modifier.padding(vertical = 12.dp), Arrangement.spacedBy(8.dp)) { Muted(tr("Steam did not answer")); Pill(tr("Try again"), { model.moreOf(tag) }) }
                else {
                    LaunchedEffect(kind.next, kind.busy) { if (!kind.busy) model.moreOf(tag) }
                    Waiting(tr("Loading games"), wait, Modifier.fillMaxWidth().padding(vertical = 8.dp)) { FaintCovers(if (tiles.isEmpty()) 3 else 1) }
                }
            }
        }
    }
}

@Composable
private fun Notice(title: String, text: String, modifier: Modifier, action: (@Composable () -> Unit)? = null) {
    Slab(modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        SectionTitle(title)
        Muted(text, Modifier.padding(top = 6.dp, bottom = if (action != null) 16.dp else 0.dp), Backlit.body)
        action?.invoke()
    }
}

/** Every way to bring in many games at once. */
@Composable
private fun Import(ways: List<Pair<String, () -> Unit>>) {
    var open by remember { mutableStateOf(false) }
    Box {
        Pill(tr("Import"), { open = true }, icon = Icons.Down, does = tr("Choose where from"), role = Role.DropdownList)
        DropdownMenu(open, { open = false }) {
            ways.forEach { (name, go) -> DropdownMenuItem({ Text(name) }, { open = false; go() }) }
        }
    }
}

/** A cover that opens its game, with a button in its corner that adds it at once. */
@Composable
internal fun AddableCover(tile: Tile, had: Boolean, to: Shelf, add: () -> Unit, open: () -> Unit, corner: Int = 14) {
    val touch = remember { MutableInteractionSource() }
    Box(Modifier.pressScale(touch)) {
        Cover(
            tile.art, tile.title, corner.dp,
            Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(corner.dp)).opens(touch, null, open = open).semantics { contentDescription = joinDetails(tile.title, tile.badge?.let { tr("{1} out of 10", it) }, tile.said) },
            titled = true, lift = 48.dp, badge = tile.badge, badgeAt = Alignment.TopStart,
        )
        // Small to look at, and as large to touch as any other button.
        Box(
            Modifier.align(Alignment.BottomEnd).size(52.dp).clip(CircleShape).clickable(onClickLabel = if (had) tr("Open game") else tr("Add to {1}", to.label), role = Role.Button, onClick = add)
                .semantics { contentDescription = if (had) tr("{1} is in your library", tile.title) else tr("Add {1}", tile.title) },
            Alignment.Center,
        ) {
            Box(Modifier.size(32.dp).clip(CircleShape).background(if (had) OnShade else Shade.copy(alpha = .74f)), Alignment.Center) { Icon(if (had) Icons.Check else Icons.Add, null, Modifier.size(18.dp), if (had) Shade else OnShade) }
        }
    }
}
