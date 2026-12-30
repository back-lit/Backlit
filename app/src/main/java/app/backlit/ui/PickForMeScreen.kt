package app.backlit.ui

import app.backlit.tr
import app.backlit.trn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.Mood
import app.backlit.data.Pace
import app.backlit.data.Picks
import app.backlit.data.Room
import app.backlit.data.Shelf
import kotlin.random.Random

/** One game from the backlog at a time, for the time and mood the user is in. */
@Composable
fun PickForMeScreen(model: BacklitViewModel, state: AppState, openGame: (Long, String) -> Unit, openSheet: (Sheet) -> Unit, back: () -> Unit) {
    var room by rememberSaveable { mutableStateOf(Room.ANY) }
    var mood by rememberSaveable { mutableStateOf(Mood.ANY) }
    var pace by rememberSaveable { mutableStateOf<Pace?>(null) }
    // The same order for as long as the page is open, so going back from a game finds it where it was.
    val seed = rememberSaveable { Random.nextInt() }
    var at by rememberSaveable { mutableIntStateOf(0) }
    val picks = remember(state.seen, room, mood, pace) { Picks.of(state.seen, room, mood, seed, pace) }
    val backlog = remember(state.seen) { state.seen.filter { it.game.shelf == Shelf.BACKLOG } }
    val pick = picks.getOrNull(if (picks.isEmpty()) 0 else at % picks.size)

    LightOf(pick?.let { model.covers.art(it.entry.game) }, own = true) { Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Glow()
        Column(
            Modifier.widthIn(max = 600.dp).fillMaxSize().verticalScroll(rememberScrollState()).systemBarsPadding().padding(horizontal = 20.dp).padding(bottom = 24.dp),
            Arrangement.spacedBy(12.dp),
        ) {
            PageHeader(tr("Pick for me"), back)
            if (backlog.isEmpty()) Empty(tr("Your backlog is empty"), tr("Add a few games and Backlit can choose between them.")) { MainButton(tr("Back"), back) }
            else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    // Only what the backlog can answer.
                    Strip(8.dp) { items(Room.entries.filter { r -> r == Room.ANY || r == room || backlog.any { it.game.lengthHours != null && it.game.lengthHours in r.hours!! } }) { r -> Chip(room == r, { room = r; at = 0 }, r.label, small = true) } }
                    Strip(8.dp) { items(Mood.entries.filter { m -> m == Mood.ANY || m == mood || backlog.any { e -> (e.game.genreNames + e.game.traitNames).any { it in m.kinds } || e.game.moodNames.any { it in m.moods } } }) { m -> Chip(mood == m, { mood = m; at = 0 }, m.label, small = true) } }
                    val paces = Pace.entries.filter { p -> backlog.any { it.game.pace == p } }
                    if (paces.isNotEmpty()) Strip(8.dp) { items(paces) { p -> Chip(pace == p, { pace = if (pace == p) null else p; at = 0 }, tr("{1} pace", p.label), small = true) } }
                }
                if (pick == null) Empty(tr("Nothing fits"), "") {
                    MainButton(tr("Show any game"), { room = Room.ANY; mood = Mood.ANY; pace = null; at = 0 })
                } else AnimatedContent(
                    pick, contentKey = { it.entry.game.id }, label = "pick",
                    transitionSpec = {
                        (slideInHorizontally(Springs.slide) { it / 4 } + fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally(Springs.slide) { -it / 4 } + fadeOut(tween(120)))
                    },
                ) { (entry, liked) ->
                    val game = entry.game
                    SceneCard(model.covers.art(game).scenes, { openGame(game.id, "pick") }, height = 520.dp) {
                        GameTitle(game.title, listOf(36, 28, 24), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, maxLines = 4, isHeading = false)
                        val facts = joinDetails(kinds(game.genres), game.lengthHours?.let { tr("about {1}\u00A0h", it) }).replaceFirstChar(Char::uppercase)
                        if (facts.isNotEmpty()) Text(facts, Modifier.padding(top = 4.dp), style = Backlit.body)
                        if (liked != null) Muted(tr("You rate {1} {2} on average", tr(liked.name), score(liked.average)))
                        Row(Modifier.padding(top = 16.dp), Arrangement.spacedBy(8.dp)) {
                            MainButton(tr("Play this"), { openSheet(Sheet(Sheet.Kind.START, game.id)) }, Modifier.weight(1f))
                            if (picks.size > 1) QuietButton(tr("Another"), { at = (at + 1) % picks.size })
                        }
                    }
                }
                if (pick != null) Muted(trn(picks.size, "The only game that fits", "{1} of {n} that fit", at % picks.size + 1), Modifier, Backlit.meta)
                val unknown = if (room == Room.ANY) 0 else backlog.count { it.game.lengthHours == null }
                if (unknown > 0) Muted(trn(unknown, "1 more has no known length", "{n} more have no known length"), Modifier, Backlit.meta)
            }
        }
    } }
}
