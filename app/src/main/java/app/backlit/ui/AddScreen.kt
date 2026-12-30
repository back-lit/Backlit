package app.backlit.ui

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import app.backlit.data.Ownership
import app.backlit.data.RawgProblem
import app.backlit.data.artOf
import java.time.LocalDate
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

private val GameSaver = Saver<Game?, String>(
    save = { it?.let { game -> Json.encodeToString(game) } ?: "" },
    restore = { if (it.isEmpty()) null else Json.decodeFromString<Game>(it) },
)

@Composable
fun AddScreen(model: BacklitViewModel, state: AppState, openSettings: () -> Unit, openSteam: () -> Unit, openWishes: () -> Unit, openPhone: () -> Unit, openXbox: () -> Unit, openRetro: () -> Unit, openGame: (Long) -> Unit, open: (String) -> Unit, back: () -> Unit) {
    val query by model.query.collectAsStateWithLifecycle()
    val search by model.search.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    var byHand by rememberSaveable { mutableStateOf(false) }
    var placing by rememberSaveable(stateSaver = GameSaver) { mutableStateOf(null) }
    var scanning by rememberSaveable { mutableStateOf(false) }
    // What the last scanned box said, until a game is chosen for it.
    var barcode by rememberSaveable { mutableStateOf("") }
    fun boxed(game: Game) = if (barcode.isEmpty()) game else game.copy(barcode = barcode, ownership = Ownership.DISC)
    val table = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { uri -> model.importTable(uri, back) } }

    val (people, ideas) = rememberDiscover(model, state)
    val wait = rememberWait()
    // With something to look at, the keyboard waits until the field is tapped.
    LaunchedEffect(Unit) { if (query.isEmpty() && ideas.empty) focus.requestFocus() }

    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 600.dp).padding(horizontal = 20.dp)) {
            PageHeader(tr("Add a game"), back) {
                RoundAction(Icons.Barcode, tr("Scan a barcode"), { scanning = true })
                Import(listOf(tr("From Steam") to openSteam, tr("Steam wishlist") to openWishes, tr("From Xbox") to openXbox, tr("From RetroAchievements") to openRetro, tr("From this phone") to openPhone, tr("From a spreadsheet") to { table.launch(TABLES) }))
            }
            SearchField(query, { model.query.value = it; if (it.isBlank()) barcode = "" }, tr("Search by title"), Modifier.fillMaxWidth().focusRequester(focus))
        }
        LazyColumn(
            Modifier.widthIn(max = 600.dp).weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (val s = search) {
                SearchState.Idle -> item {
                    if (ideas.empty) Muted(tr("Type at least two letters to search"), style = Backlit.body)
                    else DiscoverParts(model, state, people, ideas, open) { post -> val had = state.entries.having(gameOf(post))?.game?.id; if (had != null) openGame(had) else placing = boxed(gameOf(post)) }
                }
                SearchState.Loading -> item {
                    Waiting(tr("Searching"), wait, Modifier.fillMaxWidth()) { FaintGames() }
                }
                is SearchState.Nothing -> item { Notice(tr("No games found"), if (s.hits.onlyStores) tr("Only Steam and the App Store were searched. Check the spelling.") else tr("Check the spelling.")) }
                is SearchState.Results -> items(s.hits.all, key = { it.key }) { found ->
                    val game = found.game
                    val existing = remember(state.entries, found) { state.entries.having(game)?.game?.id }
                    Slab(
                        Modifier.fillMaxWidth().after(wait), padding = PaddingValues(12.dp),
                        onClick = { if (existing != null) openGame(existing) else placing = boxed(game) },
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Cover(remember(found) { artOf(game.title, found.picture) }, game.title, 12.dp, Modifier.size(48.dp, 64.dp), small = true)
                            Column(Modifier.weight(1f)) {
                                Text(game.title, style = Backlit.item, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Muted(joinDetails(game.releasedOn?.takeIf { it > java.time.LocalDate.now().toEpochDay() }?.let { release(it) } ?: game.year?.toString(), found.detail), Modifier.padding(top = 2.dp), Backlit.meta, 1)
                            }
                            if (existing != null) Muted(tr("In library"), style = Backlit.meta)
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
            if (hits != null && (hits.refused != null || hits.onlyStores)) item {
                OpenRow(
                    when (hits.refused) {
                        RawgProblem.KEY_REFUSED -> tr("RAWG refused your key")
                        RawgProblem.LIMIT -> tr("Your RAWG key is used up for now")
                        null -> tr("Looking for a console game?")
                        else -> tr("RAWG is not responding")
                    },
                    null, openSettings, Modifier.acrylic(),
                    under = if (hits.refused == null) tr("A free key adds them to the search") else tr("Results from {1}", if (hits.onlyStores) tr("Steam and the App Store") else tr("IGDB and the stores")),
                )
            }
            if (search != SearchState.Idle && search != SearchState.Loading) item { AddManually(search is SearchState.Results) { byHand = true } }
        }
    }

    val picked = placing
    if (picked != null) SheetFrame({ placing = null }) {
        PlaceForm(model, picked, state) { game, platform, minutes ->
            model.add(game, platform, minutes) { id ->
                model.query.value = ""
                barcode = ""
                placing = null
                openGame(id)
            }
        }
    } else if (scanning) SheetFrame({ scanning = false }) {
        BarcodeForm(model, state.entries, { scanning = false; openGame(it) }) { code, title, platform ->
            barcode = code
            model.query.value = title
            scanning = false
            if (platform != null) model.scanned(platform)
        }
    } else if (byHand) SheetFrame({ byHand = false }) {
        DetailsForm(model, boxed(Game(title = query.trim())), tr("Enter a game"), tr("Next")) { placing = it; byHand = false }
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
