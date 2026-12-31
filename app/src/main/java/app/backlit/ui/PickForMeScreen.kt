package app.backlit.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Icon
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.animation.SizeTransform
import java.time.LocalTime
import app.backlit.data.upNext
import app.backlit.mark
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

/** How long the games of one row take. */
private enum class Lane(val english: String, val fits: (Int?) -> Boolean) {
    WEEKEND(mark("Done in a weekend"), { it != null && it <= 12 }), WEEKS(mark("A few weeks"), { it != null && it in 13..40 }), HAUL(mark("For the long haul"), { it != null && it > 40 }), UNKNOWN(mark("Length unknown"), { it == null })
}

/** One game from the backlog at a time, for the time and mood the user is in, and under it the rest by how long they take. */
@Composable
fun PickForMeScreen(model: BacklitViewModel, state: AppState, openGame: (Long, String) -> Unit, openSheet: (Sheet) -> Unit, open: (String) -> Unit, back: () -> Unit) {
    var room by rememberSaveable { mutableStateOf(Room.ANY) }
    var mood by rememberSaveable { mutableStateOf(Mood.ANY) }
    var pace by rememberSaveable { mutableStateOf<Pace?>(null) }
    // The same order for as long as the page is open, so going back from a game finds it where it was.
    val seed = rememberSaveable { Random.nextInt() }
    var at by rememberSaveable { mutableIntStateOf(0) }
    val people by model.social.state.collectAsStateWithLifecycle()
    val picks = remember(state.seen, room, mood, pace) { Picks.of(state.seen, room, mood, seed, pace) }
    val backlog = remember(state.seen) { state.seen.filter { it.game.shelf == Shelf.BACKLOG } }
    val pick = picks.getOrNull(if (picks.isEmpty()) 0 else at % picks.size)
    val queue = remember(state.entries) { state.entries.upNext() }
    var asking by rememberSaveable { mutableStateOf(false) }
    if (asking) SheetFrame({ asking = false }) { leave -> AskForm(model, people, remember { (listOfNotNull(pick?.entry) + queue + picks.map { it.entry } + backlog).filter { it.game.shelf == Shelf.BACKLOG }.distinctBy { it.game.id }.take(60) }, leave) }
    val art = pick?.let { model.covers.art(it.entry.game) }
    val scroll = rememberScrollState()

    LightOf(art, own = true) { Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Glow()
        Column(Modifier.fillMaxSize().underTop(scroll).verticalScroll(scroll).navigationBarsPadding().padding(bottom = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (pick == null) Spacer(Modifier.statusBarsPadding().height(72.dp))
            else AnimatedContent(
                pick, contentKey = { it.entry.game.id }, label = "pick",
                transitionSpec = { (fadeIn(tween(320)) togetherWith fadeOut(tween(220))).using(SizeTransform(clip = false) { _, _ -> Springs.fold }) },
            ) { (entry, liked) ->
                val game = entry.game
                val friend = remember(people, game.title) { people.friendsOn(game.title).filter { (it.tenths ?: 0) >= 80 }.maxByOrNull { it.tenths!! } }
                ArtHead(model.covers.art(game), 296.dp) {
                    val late = remember { LocalTime.now().hour.let { it >= 16 || it < 4 } }
                    Muted(if (late) tr("Tonight, maybe") else tr("Today, maybe"), style = Backlit.body)
                    GameTitle(game.title, listOf(48, 40, 32, 26), Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = tr("Open game"), role = Role.Button) { openGame(game.id, "pick") }.semantics { liveRegion = LiveRegionMode.Polite }, isHeading = false)
                    val facts = joinDetails(kinds(game.genres), game.lengthHours?.let { tr("about {1}\u00A0h", it) }).replaceFirstChar(Char::uppercase)
                    if (facts.isNotEmpty()) Text(facts, Modifier.padding(top = 4.dp), style = Backlit.body)
                    if (friend != null) Muted(tr("{1} gave it {2}", people.person(friend.by).short, score(friend.tenths!!)))
                    else if (liked != null) Muted(tr("You rate {1} {2} on average", tr(liked.name), score(liked.average)))
                }
            }
            Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 20.dp)) {
                if (backlog.isEmpty()) Empty(tr("Your backlog is empty"), tr("Add a few games and Backlit can choose between them.")) { MainButton(tr("Back"), back) }
                else {
                    if (pick == null) Empty(tr("Nothing fits"), "") { MainButton(tr("Show any game"), { room = Room.ANY; mood = Mood.ANY; pace = null; at = 0 }) }
                    else Row(Modifier.fillMaxWidth().padding(top = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                        MainButton(tr("Play this"), { openSheet(Sheet(Sheet.Kind.START, pick.entry.game.id)) }, Modifier.weight(1f))
                        if (picks.size > 1) QuietButton(tr("Another"), { at = (at + 1) % picks.size }, icon = Icons.Shuffle)
                    }
                    // Only what the backlog can answer.
                    Box(Modifier.padding(top = 12.dp)) { Strip(8.dp) {
                        item { Choice(room.label, Room.entries.filter { r -> r == Room.ANY || r == room || backlog.any { it.game.lengthHours != null && it.game.lengthHours in r.hours!! } }.map { it.label to (it == room) }, room != Room.ANY) { label -> room = Room.entries.first { it.label == label }; at = 0 } }
                        item { Choice(mood.label, Mood.entries.filter { m -> m == Mood.ANY || m == mood || backlog.any { e -> (e.game.genreNames + e.game.traitNames).any { it in m.kinds } || e.game.moodNames.any { it in m.moods } } }.map { it.label to (it == mood) }, mood != Mood.ANY) { label -> mood = Mood.entries.first { it.label == label }; at = 0 } }
                        val paces = Pace.entries.filter { p -> backlog.any { it.game.pace == p } }
                        if (paces.isNotEmpty()) item { Choice(pace?.let { tr("{1} pace", it.label) } ?: tr("Any pace"), listOf(tr("Any pace") to (pace == null)) + paces.map { it.label to (it == pace) }, pace != null) { label -> pace = paces.find { it.label == label }; at = 0 } }
                    } }
                    OpenRow(tr("Up next"), queue.size.takeIf { it > 0 }?.toString(), { open("queue") }, Modifier.padding(top = 8.dp), queue.take(3).joinToString(", ") { it.game.title }.ifEmpty { tr("Put games in your own order") }, 0.dp)
                    if (people.signedIn && backlog.size >= 2) OpenRow(tr("Ask others"), null, { asking = true }, under = tr("Let people on Backlit vote"), edge = 0.dp)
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
        FloatingTop { RoundAction(Icons.Back, tr("Back"), back, onArt = art != null) }
    } }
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
