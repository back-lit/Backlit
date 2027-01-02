package app.backlit.ui

import app.backlit.data.Pace
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Icon
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import app.backlit.social.Post
import app.backlit.data.popularGames
import app.backlit.data.GameArt
import app.backlit.trn
import app.backlit.mark
import app.backlit.tr
import app.backlit.data.having
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.SearchState
import app.backlit.data.Game
import app.backlit.data.RawgProblem
import app.backlit.data.Shelf
import app.backlit.data.artOf
import java.time.LocalDate
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/** What there is to look at before anything is searched for. */
private enum class Wall(val english: String) { NOW(mark("Played now")), BEST(mark("Best rated")), LOVED(mark("Loved")), MOOD(mark("By mood")), LISTS(mark("Lists")), KNOWN(mark("Well known")); val label get() = tr(english) }

/** Made once. The list never changes. */
private val wellKnown by lazy { popularGames.map { Tile(it.title, artOf(it.title, it.coverUrl), Game(title = it.title, year = it.year, priceId = it.appId, coverUrl = it.coverUrl), null, null) } }

private class Tile(val title: String, val art: GameArt, val game: Game, val badge: String?, val said: String?)

private val GameSaver = Saver<Game?, String>(
    save = { it?.let { game -> Json.encodeToString(game) } ?: "" },
    restore = { if (it.isEmpty()) null else Json.decodeFromString<Game>(it) },
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddScreen(model: BacklitViewModel, state: AppState, openSettings: () -> Unit, openSteam: () -> Unit, openWishes: () -> Unit, openPhone: () -> Unit, openXbox: () -> Unit, openGame: (Long) -> Unit, open: (String) -> Unit, back: () -> Unit) {
    val query by model.query.collectAsStateWithLifecycle()
    val search by model.search.collectAsStateWithLifecycle()
    var byHand by rememberSaveable { mutableStateOf(false) }
    var placing by rememberSaveable(stateSaver = GameSaver) { mutableStateOf(null) }
    // Whoever adds thirty finished games says so once.
    var last by rememberSaveable { mutableStateOf<Shelf?>(null) }
    val add = { game: Game -> shelfFor(game, last ?: Shelf.BACKLOG).let { on -> suggestedPlatform(game, state).let { model.addAndStay(game.copy(shelf = on, ownedOn = if (on == Shelf.BACKLOG) it else game.ownedOn), it, 0) { } } } }
    val table = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { uri -> model.importTable(uri, back) } }

    val (people, ideas) = rememberDiscover(model, state)
    val wait = rememberWait()
    val mine = rememberMine(state)
    val tabs = Wall.entries.filter { when (it) { Wall.NOW -> ideas.played.isNotEmpty(); Wall.BEST -> ideas.best.isNotEmpty(); Wall.LOVED -> ideas.loved.isNotEmpty(); Wall.MOOD -> people.moods.isNotEmpty(); Wall.LISTS -> ideas.lists.isNotEmpty(); Wall.KNOWN -> true } }
    var chosen by rememberSaveable { mutableStateOf<Wall?>(null) }
    val tab = chosen?.takeIf { it in tabs } ?: tabs.first()
    var mood by rememberSaveable { mutableStateOf<String?>(null) }
    val feel = (mood ?: people.moods.firstOrNull()).takeIf { tab == Wall.MOOD }
    LaunchedEffect(feel) { feel?.let { model.social.feeling(it) } }
    fun choose(game: Game) { val had = state.entries.having(game)?.game?.id; if (had != null) openGame(had) else placing = game }
    @Composable fun tile(post: Post, badge: String?, said: String?) = Tile(post.title, artOf(model, mine, post.title, post.cover, post), gameOf(post), badge, said)

    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(top = 8.dp, bottom = 8.dp, end = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            if (search == SearchState.Idle) WordTabs(tabs.map { it.label }, tabs.indexOf(tab), Modifier.weight(1f)) { chosen = tabs[it] }
            else Text(tr("Add a game"), Modifier.weight(1f).padding(start = 20.dp).semantics { heading() }, style = Backlit.section)
            IconAction(Icons.Close, tr("Close"), back)
        }
        if (search == SearchState.Idle && tab != Wall.LISTS && tab != Wall.LOVED) {
            if (feel != null) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 12.dp), Arrangement.spacedBy(8.dp)) { people.moods.forEach { m -> Chip(m == feel, { mood = m }, Pace.entries.find { it.english == m }?.let { tr("{1} pace", it.label) } ?: tr(m), small = true) } }
            val tiles = when (tab) {
                Wall.MOOD -> people.feeling[feel].orEmpty().map { tile(it, null, null) }
                Wall.NOW -> ideas.played.map { (post, n) -> tile(post, null, trn(n, "1 person", "{n} people")) }
                Wall.BEST -> ideas.best.map { (post, tally) -> tile(post, score(tally.average), ratings(tally.count)) }
                else -> wellKnown
            }
            LazyVerticalGrid(GridCells.Adaptive(112.dp), Modifier.widthIn(max = 900.dp).weight(1f).fillMaxWidth().fadesFoot(.6f to 0f) { 24.dp.toPx() }, rememberSaveable(tab, saver = LazyGridState.Saver) { LazyGridState() }, PaddingValues(start = 4.dp, end = 4.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                items(tiles, { it.title }) { t ->
                    val had = remember(state.entries, t) { state.entries.having(t.game)?.game?.id }
                    WallCover(t, had != null, last ?: Shelf.BACKLOG, { if (had != null) openGame(had) else add(t.game) }) { choose(t.game) }
                }
            }
        } else LazyColumn(
            Modifier.widthIn(max = 600.dp).weight(1f).fillMaxWidth().fadesFoot(.6f to 0f) { 24.dp.toPx() },
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (val s = search) {
                SearchState.Idle -> item { Column { if (tab == Wall.LISTS) FoundLists(model, mine, people, ideas.lists, open) else FoundLoved(model, mine, people, ideas.loved) { choose(gameOf(it)) } } }
                SearchState.Loading -> item {
                    Waiting(tr("Searching"), wait, Modifier.fillMaxWidth()) { FaintGames() }
                }
                is SearchState.Nothing -> item { Notice(tr("No games found"), if (s.hits.onlyStores) tr("The games database did not answer, so console games may be missing. Try again in a moment.") else tr("Check the spelling.")) }
                is SearchState.Results -> items(s.hits.all, key = { it.key }) { found ->
                    val game = found.game
                    val existing = remember(state.entries, found) { state.entries.having(game)?.game?.id }
                    Slab(
                        Modifier.fillMaxWidth().after(wait), padding = PaddingValues(12.dp),
                        onClick = { if (existing != null) openGame(existing) else placing = game },
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Cover(remember(found) { artOf(game.title, found.picture) }, game.title, 12.dp, Modifier.size(48.dp, 64.dp), small = true)
                            Column(Modifier.weight(1f)) {
                                Text(game.title, style = Backlit.item, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Muted(joinDetails(game.releasedOn?.takeIf { it > java.time.LocalDate.now().toEpochDay() }?.let { release(it) } ?: game.year?.toString(), found.detail), Modifier.padding(top = 2.dp), Backlit.meta, 1)
                            }
                            if (existing != null) Muted(tr("In library"), style = Backlit.meta)
                            else IconAction(Icons.Add, tr("Add {1} to {2}", game.title, shelfFor(game, last ?: Shelf.BACKLOG).label), { add(game) })
                        }
                    }
                }
                is SearchState.Problem -> item {
                    if (s.problem == RawgProblem.OFFLINE) Notice(tr("No connection"), tr("Check your internet connection.")) { MainButton(tr("Try again"), model::retrySearch, Modifier.fillMaxWidth()) }
                    else Notice(tr("Search is not responding"), tr("Try again in a few minutes.")) { MainButton(tr("Try again"), model::retrySearch, Modifier.fillMaxWidth()) }
                }
            }
            val hits = when (val s = search) { is SearchState.Results -> s.hits; is SearchState.Nothing -> s.hits; else -> null }
            // Only for those it concerns, and under what was found.
            if (hits != null && !hits.complete) item {
                OpenRow(
                    when (hits.refused) {
                        RawgProblem.KEY_REFUSED -> tr("RAWG refused your key")
                        RawgProblem.LIMIT -> tr("Your RAWG key is used up for now")
                        null -> if (hits.onlyStores) tr("Console games may be missing") else tr("Some games may be missing")
                        else -> tr("RAWG is not responding")
                    },
                    null, if (hits.refused == null) model::retrySearch else openSettings, Modifier.acrylic(),
                    under = if (hits.refused == null) (if (hits.onlyStores) tr("The games database did not answer. Tap to try again") else tr("A store did not answer. Tap to try again")) else tr("Results from {1}", if (hits.onlyStores) tr("Steam and the App Store") else tr("the other databases")),
                )
            }
            if (search != SearchState.Idle && search != SearchState.Loading) item { AddManually(search is SearchState.Results) { byHand = true } }
        }
        if (query.isEmpty() && !WindowInsets.isImeVisible) Import(listOf(tr("From Steam") to openSteam, tr("Steam wishlist") to openWishes, tr("From Xbox") to openXbox, tr("From this phone") to openPhone, tr("From a spreadsheet") to { table.launch(TABLES) }))
        SearchField(
            query, { model.query.value = it }, tr("Search any game"), Modifier.widthIn(max = 600.dp).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp).fillMaxWidth(),
        )
    }

    val picked = placing
    if (picked != null) SheetFrame({ placing = null }) {
        PlaceForm(model, picked, state, last) { game, platform, minutes ->
            // Something to wish for says little about the next one.
            if (game.shelf != Shelf.WISHLIST || last != null) last = game.shelf
            model.addAndStay(game, platform, minutes) {
                model.query.value = ""
                placing = null
            }
        }
    } else if (byHand) SheetFrame({ byHand = false }) {
        DetailsForm(model, Game(title = query.trim()), tr("Enter a game"), tr("Next")) { placing = it; byHand = false }
    }
}

@Composable
private fun Notice(title: String, text: String, action: (@Composable () -> Unit)? = null) {
    Slab(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }) {
        SectionTitle(title)
        Muted(text, Modifier.padding(top = 6.dp, bottom = if (action != null) 16.dp else 0.dp), Backlit.body)
        action?.invoke()
    }
}

@Composable
private fun AddManually(asks: Boolean, open: () -> Unit) {
    TextButton(open, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(
            buildAnnotatedString {
                if (asks) withStyle(SpanStyle(Backlit.colors.muted, fontWeight = FontWeight(400))) { append(tr("Don't see it?") + " ") }
                append(tr("Add manually"))
            },
            color = Backlit.colors.ink, style = Backlit.item,
        )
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
private fun WallCover(tile: Tile, had: Boolean, to: Shelf, add: () -> Unit, open: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    Box(Modifier.pressScale(touch)) {
        Cover(
            tile.art, tile.title, 10.dp,
            Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).opens(touch, null, open = open).semantics { contentDescription = joinDetails(tile.title, tile.badge?.let { tr("{1} out of 10", it) }, tile.said) },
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
