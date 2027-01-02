package app.backlit.ui

import androidx.compose.foundation.layout.offset
import androidx.compose.material3.TextButton
import app.backlit.data.Pace
import app.backlit.data.MOODS
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandVertically
import androidx.compose.animation.AnimatedVisibility
import app.backlit.within
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.platform.LocalDensity
import app.backlit.dates
import app.backlit.tr
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.foundation.clickable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.material3.Icon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.backlit.AppState
import app.backlit.data.Shelf
import app.backlit.social.Seen
import java.time.LocalDate
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.backlit.BacklitViewModel
import app.backlit.data.GameEntry

/** The game's art runs out into the page, and the score and the words follow under it. Leaving saves. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReviewScreen(model: BacklitViewModel, state: AppState, entry: GameEntry?, back: () -> Unit) {
    LaunchedEffect(entry == null) { if (entry == null) back() }
    if (entry == null) return
    val game = entry.game
    val art = model.covers.art(game)
    var text by rememberSaveable { mutableStateOf(game.review) }
    val before = rememberSaveable { game.review }
    val scored = rememberSaveable { mutableStateOf(game.tenths) }.value
    val people by model.social.state.collectAsStateWithLifecycle()
    // Without an account there is nobody to choose between, and the page is only about the words.
    val joined = people.joined && people.signedIn && !entry.game.secret
    val now = people.rated(game.title)
    var picked by rememberSaveable { mutableStateOf<Seen?>(null) }
    val seen = picked ?: if (now != null) people.seen(game.title) else people.known.rates ?: Seen.EVERYONE
    var spoilers by rememberSaveable { mutableStateOf(now?.spoilers ?: false) }
    var done by rememberSaveable { mutableStateOf(false) }
    // What others see waits until the page is left, so nobody watches a review being written.
    if (joined) DisposableEffect(game.id) { model.social.writing(game.id, true); onDispose { model.social.writing(game.id, false) } }
    fun finish(save: Boolean) {
        if (done) { model.keepReview(game.id, text); model.finish(game.id) } else model.review(game.id, text, before, scored)
        // Another score is news of its own, and other words only change what was posted.
        val again = now != null && scored != null && game.tenths != null && game.tenths != scored
        // Going back shares nothing the user did not ask for. A choice they made by hand still counts.
        if (joined && (save || again || picked != null || now != null && spoilers != now.spoilers))
            model.social.rate(entry.copy(game = game.copy(review = text.trim(), shelf = if (done) Shelf.FINISHED else game.shelf)), seen, spoilers, again)
        back()
    }
    val leave = { finish(save = false) }
    BackHandler(onBack = leave)
    // Switching to another app must not lose a long review.
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { if (text != before) model.keepReview(game.id, text) }

    val scroll = rememberScrollState()
    val c = Backlit.colors
    BoxWithConstraints(Modifier.fillMaxSize(), Alignment.TopCenter) {
        val above = (maxHeight * .34f).coerceIn(112.dp, 296.dp)
        Ground()
        Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.weight(1f).fillMaxWidth().fadesFoot(.6f to 0f) { 24.dp.toPx() }.underTop(scroll).verticalScroll(scroll).padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                ArtHead(art, above) {
                    GameTitle(game.title, listOf(44, 36, 30, 26))
                    val facts = joinDetails(entry.minutes.takeIf { it > 0 }?.let { tr("{1} played", hours(it)) }, entry.lastPlayedOn?.let(::day)?.let { tr("last played {1}", it.midway()) })
                    if (facts.isNotEmpty()) Muted(facts, Modifier.padding(top = 4.dp))
                }
                Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 20.dp)) {
                    var dragged by remember { mutableStateOf<Int?>(null) }
                    val given = dragged ?: game.tenths
                    Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                        Box(Modifier.weight(1f).clearAndSetSemantics {}) {
                            if (given != null) Rolling(given, style = Backlit.numeral(80)) else Muted(tr("Tap or drag to rate"), style = Backlit.body)
                        }
                        if (given != null) ScoreSteps(game.tenths ?: given, { model.rate(game.id, it) }, round = true)
                    }
                    RatingBlocks(game.tenths, { model.rate(game.id, it) }, onDrag = { dragged = it })
                    Nearby(game.id, given, Modifier.padding(top = 16.dp), below = true)
                    // What it was before, once the user has changed their mind about it.
                    val past = remember(entry.opinions, game.tenths) { entry.opinions.sortedBy { it.id }.let { all -> all.filterIndexed { i, o -> o.tenths != (all.getOrNull(i + 1)?.tenths ?: game.tenths) } } }
                    if (past.isNotEmpty() || game.tenths != null) Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                        Muted(past.takeLast(2).reversed().joinToString(", ") { tr("{1} until {2}", score(it.tenths), LocalDate.ofEpochDay(it.changedOn).format(dates("MMMM yyyy"))) }, Modifier.weight(1f), Backlit.meta)
                        if (game.tenths != null) TextButton({ model.rate(game.id, null) }, Modifier.offset(x = 12.dp).heightIn(min = 48.dp).semantics { contentDescription = tr("Clear your rating") }) { Text(tr("Clear"), Modifier.clearAndSetSemantics {}, Backlit.colors.muted, style = Backlit.nav) }
                    }
                    BasicTextField(
                        text, { text = it }, Modifier.fillMaxWidth().padding(top = 24.dp).heightIn(min = 112.dp).semantics { contentDescription = tr("Review") },
                        textStyle = Backlit.writing.copy(color = c.ink), cursorBrush = SolidColor(c.edge),
                        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
                        decorationBox = { field ->
                            Box {
                                if (text.isEmpty()) Muted(tr("What stayed with you?"), style = Backlit.writing)
                                field()
                            }
                        },
                    )
                    var feeling by rememberSaveable { mutableStateOf(false) }
                    run {
                        FlowRow(Modifier.padding(top = 16.dp), Arrangement.spacedBy(8.dp)) {
                            val felt = (game.moodNames.map { tr(it) } + listOfNotNull(game.pace?.let { tr("{1} pace", it.label.within()) })).joinToString(", ")
                            Chip(felt.isNotEmpty(), { feeling = !feeling }, felt.ifEmpty { tr("How it feels") }, small = true)
                            if (joined) Chip(spoilers, { spoilers = !spoilers }, tr("Spoilers"), small = true)
                            if (joined && (game.shelf == Shelf.PLAYING || game.shelf == Shelf.FINISHED && done)) Chip(done, { done = !done }, tr("Finished"), small = true)
                        }
                        AnimatedVisibility(feeling, enter = expandVertically(Springs.fold) + fadeIn(tween(220)), exit = shrinkVertically(Springs.fold) + fadeOut(tween(120))) {
                            Column(Modifier.padding(top = 12.dp), Arrangement.spacedBy(4.dp)) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { MOODS.forEach { m -> val on = m in game.moodNames; Chip(on, { model.setFeel(game.id, if (on) game.moodNames - m else game.moodNames + m, game.pace) }, tr(m), small = true) } }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pace.entries.forEach { p -> val on = p == game.pace; Chip(on, { model.setFeel(game.id, game.moodNames, p.takeIf { !on }) }, tr("{1} pace", p.label), small = true) } }
                            }
                        }
                    }
                }
            }
            // Who sees it and the way out stay in sight, however long the review gets.
            Buttons(Modifier.widthIn(max = 600.dp).padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 16.dp)) {
                if (joined) SeenRow(people, seen, Modifier.weight(1f)) { picked = it }
                MainButton(tr("Save"), { finish(save = true) }, (if (joined) Modifier else Modifier.weight(1f)).heightIn(min = 56.dp))
            }
        }
        val reach = with(LocalDensity.current) { (above * .7f).toPx() }
        val onArt by remember(reach) { derivedStateOf { scroll.value < reach } }
        FloatingTop { RoundAction(Icons.Back, tr("Back"), leave, onArt = onArt) }
    }
}
