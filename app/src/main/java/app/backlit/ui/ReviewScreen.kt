package app.backlit.ui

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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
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

private val PANE = 36.dp

/** The cover fills the screen and the review is written on a pane of glass laid over it. Leaving saves. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReviewScreen(model: BacklitViewModel, state: AppState, entry: GameEntry?, back: () -> Unit) {
    LaunchedEffect(entry == null) { if (entry == null) back() }
    if (entry == null) return
    val game = entry.game
    val art = model.covers.art(game)
    var text by rememberSaveable { mutableStateOf(game.review) }
    val before = rememberSaveable { game.review }
    var pane by remember { mutableStateOf(Rect.Zero) }
    val typing = WindowInsets.isImeVisible
    val people by model.social.state.collectAsStateWithLifecycle()
    // Without an account there is nobody to choose between, and the page is only about the words.
    val joined = people.joined && people.signedIn
    val now = people.rated(game.title)
    var picked by rememberSaveable { mutableStateOf<Seen?>(null) }
    val seen = picked ?: if (now != null) people.seen(game.title) else people.known.rates ?: Seen.EVERYONE
    var spoilers by rememberSaveable { mutableStateOf(now?.spoilers ?: false) }
    var done by rememberSaveable { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    // What others see waits until the page is left, so nobody watches a review being written.
    if (joined) DisposableEffect(game.id) { model.social.writing(game.id, true); onDispose { model.social.writing(game.id, false) } }
    fun finish(save: Boolean) {
        val today = LocalDate.now().toEpochDay()
        if (done) model.finish(game.id, today, game.tenths, text) else model.review(game.id, text, before)
        // Going back shares nothing the user did not ask for. A choice they made by hand still counts.
        if (joined && (save || picked != null || now != null && spoilers != now.spoilers))
            model.social.rate(entry.copy(game = game.copy(review = text.trim(), shelf = if (done) Shelf.FINISHED else game.shelf)), seen, spoilers)
        back()
    }
    val leave = { finish(save = false) }
    BackHandler(onBack = leave)
    // Switching to another app must not lose a long review.
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { if (text != before) model.keepReview(game.id, text) }

    LightOf(art) {
        val c = Backlit.colors
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // The cover needs room to be seen, and gives it up while the keyboard is open.
            val room = (maxHeight * .40f).coerceIn(120.dp, 364.dp)
            GlassScene(art.scenes, pane, PANE, Modifier.fillMaxSize(), 560.dp)
            Box(Modifier.fillMaxSize().imePadding(), Alignment.TopCenter) {
                Column(
                    Modifier.statusBarsPadding().padding(start = 12.dp, end = 12.dp, top = if (typing) 72.dp else room - 40.dp).navigationBarsPadding().padding(bottom = 12.dp)
                        .widthIn(max = 600.dp).fillMaxSize().onGloballyPositioned { at -> pane = boundsOnScreen(at) }.clip(RoundedCornerShape(PANE)),
                ) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 24.dp)) {
                    GameTitle(game.title, listOf(44, 36, 30, 26))
                    val facts = joinDetails(entry.minutes.takeIf { it > 0 }?.let { tr("{1} played", hours(it)) }, entry.lastPlayedOn?.let(::day)?.let { tr("last played {1}", it.replaceFirstChar(Char::lowercase)) })
                    if (facts.isNotEmpty()) Muted(facts, Modifier.padding(top = 8.dp))
                    var dragged by remember { mutableStateOf<Int?>(null) }
                    Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        val given = dragged ?: game.tenths
                        Box(Modifier.weight(1f).clearAndSetSemantics {}) {
                            if (given != null) ScoreNumeral(given, tr("out of 10"), 64, unitStyle = Backlit.section) else Muted(tr("Tap or drag to rate"), style = Backlit.body)
                        }
                        if (given != null) ScoreSteps(game.tenths ?: given, { model.rate(game.id, it) })
                    }
                    RatingBlocks(game.tenths, { model.rate(game.id, it) }, onDrag = { dragged = it })
                    Nearby(game.id, dragged ?: game.tenths, Modifier.padding(top = 12.dp))
                    BasicTextField(
                        text, { text = it }, Modifier.fillMaxWidth().padding(top = 24.dp).heightIn(min = 160.dp).semantics { contentDescription = tr("Review") },
                        textStyle = Backlit.writing.copy(color = c.ink), cursorBrush = SolidColor(c.edge),
                        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
                        decorationBox = { field ->
                            Box {
                                if (text.isEmpty()) Muted(tr("What stayed with you?"), style = Backlit.writing)
                                field()
                            }
                        },
                    )
                    if (joined) {
                        FlowRow(Modifier.padding(top = 16.dp), Arrangement.spacedBy(8.dp)) {
                            Chip(spoilers, { spoilers = !spoilers }, tr("Spoilers"), small = true)
                            if (game.shelf == Shelf.PLAYING || game.shelf == Shelf.FINISHED && done) Chip(done, { done = !done }, tr("Finished"), small = true)
                        }
                    }
                }
                // Who sees it and the way out stay in sight, however long the review gets.
                if (joined) Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)) {
                        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) {
                                Row(
                                    Modifier.fillMaxWidth().control(28.dp).clickable(role = Role.DropdownList) { choosing = true }.heightIn(min = 56.dp).padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)
                                        .semantics(mergeDescendants = true) { stateDescription = tr("Who sees it") },
                                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                                ) {
                                    Icon(seen.icon, null, Modifier.size(20.dp))
                                    Column(Modifier.weight(1f)) { Text(seen.label, style = Backlit.nav); Muted(seen.under, style = Backlit.meta) }
                                    Icon(Icons.Down, null, Modifier.size(20.dp))
                                }
                                SeenMenu(people, choosing, { choosing = false }) { picked = it }
                            }
                            MainButton(tr("Save"), { finish(save = true) })
                        }
                        // Said until the choice was made once.
                        if (people.known.rates == null) Muted(tr("You can also keep it to friends or this phone."), Modifier.padding(top = 8.dp, start = 8.dp), Backlit.meta)
                }
                }
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    RoundAction(Icons.Back, tr("Back"), leave, onArt = true)
                    if (!joined) OnPane { MainButton(tr("Done"), leave, Modifier.shadow(8.dp, RoundedCornerShape(26.dp))) }
                }
            }
        }
    }
}

private fun boundsOnScreen(at: LayoutCoordinates): Rect {
    var root = at
    while (true) root = root.parentLayoutCoordinates ?: break
    return root.localBoundingBoxOf(at)
}
