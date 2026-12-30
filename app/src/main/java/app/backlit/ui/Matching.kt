package app.backlit.ui

import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.Game
import app.backlit.data.GameEntry
import app.backlit.data.Match
import app.backlit.data.Matches
import app.backlit.data.Preferences
import app.backlit.data.artOf
import app.backlit.data.twins
import kotlinx.coroutines.delay

/** Which game this is, for when a lookup took it for another. */
@Composable
internal fun MatchForm(model: BacklitViewModel, entry: GameEntry, preferences: Preferences, choose: (Match) -> Unit) {
    val game = entry.game
    var find by rememberSaveable { mutableStateOf(game.title) }
    var tries by remember { mutableIntStateOf(0) }
    val found by produceState<Matches?>(null, find.trim(), tries) {
        value = null
        if (find.isBlank()) return@produceState
        if (find != game.title) delay(500)
        value = model.matches(find.trim())
    }
    SheetTitle("Which game is this?", "Your title, score, notes and hours stay. The cover, description, lengths and other scores are read again")
    SearchField(find, { find = it }, "Title", Modifier.fillMaxWidth())
    val seen = found
    Column {
        when {
            find.isBlank() -> Muted("Type a title to look for", Modifier.padding(vertical = 12.dp), Backlit.body)
            seen == null -> Muted("Searching", Modifier.padding(vertical = 12.dp), Backlit.body)
            seen.failed -> {
                Muted("Nobody could be reached. Check your connection", Modifier.padding(vertical = 12.dp), Backlit.body)
                QuietButton("Try again", { tries++ })
            }
            seen.found.isEmpty() -> Muted("Nothing found for \"${find.trim()}\". Try fewer words", Modifier.padding(vertical = 12.dp), Backlit.body)
            else -> seen.found.take(20).forEach { match ->
                val now = match.igdbId != null && match.igdbId == game.igdbId || match.rawg != null && match.rawg.id == game.rawgId || match.steamId != null && match.steamId == game.storeId
                val on = match.platforms.split("|").filter { it.isNotBlank() }
                MatchRow(match, joinDetails(match.year?.toString(), on.take(3).joinToString(", "), if (on.size > 3) "${on.size - 3} more" else null), now) { choose(match) }
            }
        }
    }
    if (!preferences.igdbReady && preferences.rawgKey.isBlank()) Muted("Only Steam is searched now. For console games, connect a game database in Settings.", style = Backlit.meta)
    if (game.steamAppId != null) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Hours come from Steam", style = Backlit.item)
            Muted("Stop this if it counts another game", Modifier.padding(top = 2.dp), Backlit.meta)
        }
        Pill("Stop", { model.unlinkSteam(entry) }, does = "Stop adding hours from Steam")
    }
}

@Composable
private fun MatchRow(match: Match, detail: String, now: Boolean, open: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClickLabel = "Choose this game", role = Role.Button, onClick = open).padding(vertical = 4.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Cover(artOf(match.title, match.picture), match.title, 12.dp, Modifier.size(48.dp, 64.dp), small = true)
    Column(Modifier.weight(1f)) {
        Text(match.title, style = Backlit.item, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (detail.isNotEmpty()) Muted(detail, Modifier.padding(top = 2.dp), Backlit.meta, 2)
    }
    if (now) Icon(Icons.Check, "Matched now", Modifier.size(20.dp))
}

/** Games that look like one, a pair at a time. */
@Composable
fun TwinsScreen(model: BacklitViewModel, state: AppState, back: () -> Unit) {
    val pairs = remember(state.entries) { twins(state.entries) }
    var joining by rememberSaveable { mutableStateOf<List<Long>?>(null) }
    joining?.let { (a, b) ->
        val one = state.entry(a)
        val other = state.entry(b)
        if (one == null || other == null) LaunchedEffect(Unit) { joining = null }
        else SheetFrame({ joining = null }) { leave -> MergeForm(model, one, other) { keep, gone -> model.merge(keep, gone); leave() } }
    }
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 600.dp).fillMaxSize().systemBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { PageHeader("Here twice", back) }
            if (pairs.isEmpty()) item { Empty("Nothing is here twice", "Backlit compares titles, and leaves out words that only name an edition. You can also combine two games from the menu on a game's page.") { MainButton("Back", back) } }
            else item { Muted("The same game under two titles. Combining adds up the hours and keeps every note.", Modifier.padding(bottom = 4.dp), Backlit.body) }
            items(pairs, key = { "${it.keep.game.id}-${it.other.game.id}" }) { (keep, other) ->
                Slab(Modifier.fillMaxWidth().animateItem(tween(180), Springs.slide, tween(120)), padding = PaddingValues(16.dp)) {
                    listOf(keep, other).forEach { Side(model, it) }
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(8.dp)) {
                        MainButton("Combine", { joining = listOf(keep.game.id, other.game.id) }, Modifier.weight(1f))
                        QuietButton("Two games", { model.keepApart(keep, other) })
                    }
                }
            }
        }
    }
}

/** What tells one copy from the other: where it is from, its hours and its score. */
private fun sideOf(entry: GameEntry) = joinDetails(
    entry.game.shelf.label, entry.platform.ifBlank { null }, entry.minutes.takeIf { it > 0 }?.let(::hours), entry.game.tenths?.let { "rated ${score(it)}" },
)

@Composable
private fun Side(model: BacklitViewModel, entry: GameEntry, end: @Composable () -> Unit = {}) = Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Cover(model.covers.art(entry.game), entry.game.title, 12.dp, Modifier.size(48.dp, 64.dp), small = true)
    Column(Modifier.weight(1f)) {
        Text(entry.game.title, style = Backlit.item, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Muted(sideOf(entry), Modifier.padding(top = 2.dp), Backlit.meta, 2)
    }
    end()
}

/** Which of the two gives its name and cover, and what comes of it. */
@Composable
internal fun MergeForm(model: BacklitViewModel, one: GameEntry, other: GameEntry, merge: (GameEntry, GameEntry) -> Unit) {
    var second by rememberSaveable { mutableStateOf(false) }
    val keep = if (second) other else one
    val gone = if (second) one else other
    SheetTitle("Combine into one", "Which title and cover should stay?")
    Column(Modifier.selectableGroup()) {
        listOf(one, other).forEach { entry ->
            val on = entry === keep
            Box(Modifier.clip(RoundedCornerShape(16.dp)).selectable(on, role = Role.RadioButton) { second = entry === other }) {
                Side(model, entry) { if (on) Icon(Icons.Check, null, Modifier.size(20.dp)) }
            }
        }
    }
    HorizontalDivider(color = Backlit.colors.line)
    val results = buildList {
        if (one.minutes > 0 && other.minutes > 0) add("${hours(keep.minutes)} and ${hours(gone.minutes)} become ${hours(keep.minutes + gone.minutes)}")
        else if (one.minutes + other.minutes > 0) add("${hours(one.minutes + other.minutes)} stay")
        val a = keep.game.tenths
        val b = gone.game.tenths
        if (a != null && b != null && a != b) add("Rated ${score(a)}. The ${score(b)} is kept as an earlier score")
        else (a ?: b)?.let { add("Rated ${score(it)}") }
        val notes = (one.playthroughs + other.playthroughs).flatMap { it.sessions }.count { it.note.isNotBlank() }
        if (notes > 0) add(if (notes == 1) "1 note stays" else "All $notes notes stay")
        if (one.game.review.isNotBlank() && other.game.review.isNotBlank()) add("Both reviews are put together")
    }
    if (results.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { results.forEach { Text(it, style = Backlit.body) } }
    MainButton("Combine", { merge(keep, gone) }, Modifier.fillMaxWidth())
}

/** Picks the other half by hand, for two titles nothing would connect. */
@Composable
internal fun CombineForm(model: BacklitViewModel, entry: GameEntry, entries: List<GameEntry>, merge: (GameEntry, GameEntry) -> Unit) {
    var with by rememberSaveable { mutableLongStateOf(0) }
    val other = entries.find { it.game.id == with }
    if (other != null) return MergeForm(model, entry, other, merge)
    var find by rememberSaveable { mutableStateOf("") }
    val all = remember(entries, entry.game.id) { alike(entry.game, entries) }
    val shown = all.filter { it.game.title.contains(find.trim(), ignoreCase = true) }.take(8)
    SheetTitle("Combine with", "${entry.game.title} and the game you pick become one")
    if (all.size > 8) SearchField(find, { find = it }, "Title", Modifier.fillMaxWidth())
    Column {
        shown.forEach { GameRow(model, it, sideOf(it)) { with = it.game.id } }
        if (shown.isEmpty()) Muted(if (all.isEmpty()) "There is no other game in your library" else "No games match \"${find.trim()}\"", Modifier.padding(vertical = 12.dp), Backlit.body)
    }
}

/** Every other game, those that share words with [game]'s title first. */
internal fun alike(game: Game, entries: List<GameEntry>): List<GameEntry> {
    fun words(title: String) = title.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 2 }
    val own = words(game.title).toSet()
    return entries.filter { it.game.id != game.id }.sortedWith(compareByDescending<GameEntry> { e -> words(e.game.title).count { it in own } }.thenBy { it.game.title.lowercase() })
}
