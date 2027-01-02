package app.backlit.ui

import app.backlit.trn
import androidx.compose.material3.AlertDialog
import app.backlit.data.tempo
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.IntrinsicSize
import app.backlit.within
import app.backlit.dates
import app.backlit.tr
import app.backlit.data.achievementsOf
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.Extra
import app.backlit.data.Game
import app.backlit.data.GameEntry
import app.backlit.data.Live
import app.backlit.data.Shelf
import java.time.LocalDate
import kotlinx.coroutines.launch
import app.backlit.data.gap

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GameScreen(model: BacklitViewModel, state: AppState, entry: GameEntry?, openGame: (Long, String) -> Unit, from: String, place: String?, openReview: () -> Unit, openShare: () -> Unit, openSeries: (String) -> Unit, openSheet: (Sheet) -> Unit, back: () -> Unit, open: (String) -> Unit, visit: Visit? = null) {
    // Deleting the game leaves nothing to show. Keep the last frame while the page fades out.
    var last by remember { mutableStateOf(entry) }
    if (entry != null) last = entry
    val shown = last ?: return
    val service = state.preferences.achievementsOf(shown.game)
    LaunchedEffect(entry == null) { if (entry == null) back() }
    LaunchedEffect(shown.game.id, shown.game.title) { if (visit == null) model.loadAbout(shown) }
    var tries by remember { mutableIntStateOf(0) }
    val live by produceState<Live?>(null, shown.game.id, shown.game.storeId, service, tries) { value = null; if (visit == null) value = model.live(shown.game) }
    val lookingUp by model.lookingUp.collectAsStateWithLifecycle()
    val trouble by model.lookupTrouble.collectAsStateWithLifecycle()

    val game = shown.game
    val art = model.covers.art(game)
    LightOf(art, own = true) {
        val c = Backlit.colors
        // Not again on the way back from the review.
        var arrived by rememberSaveable { mutableStateOf(false) }
        val arriving = remember { !arrived }
        LaunchedEffect(Unit) { arrived = true }
        val clearOfBars = rememberClearOfBars()
        var words by remember { mutableIntStateOf(0) }
        var tabsAt by remember { mutableIntStateOf(Int.MAX_VALUE) }
        var tab by rememberSaveable { mutableStateOf(GameTab.ABOUT) }
        val people by model.social.state.collectAsStateWithLifecycle()
        val said = if (people.joined) people.reviewCount(game.title) else 0
        val tabs = if (visit != null) listOfNotNull(GameTab.ABOUT, GameTab.REVIEWS.takeIf { said > 0 }) else GameTab.entries.filter { (it != GameTab.REVIEWS || said > 0) && (it != GameTab.CHECKLIST || state.preferences.shows(Extra.CHECKLIST) && (game.shelf == Shelf.PLAYING || shown.steps.isNotEmpty())) && (it != GameTab.ACHIEVEMENTS || service != null && live?.achievements?.isEmpty() != true) }
        if (tab !in tabs) tab = GameTab.ABOUT
        val scroll = rememberScrollState()
        val scope = rememberCoroutineScope()
        val tilt = LocalTilt.current
        val density = LocalDensity.current
        // The bar at the top, under which the tabs come to rest.
        val bar = WindowInsets.statusBars.getTop(density) + with(density) { 64.dp.roundToPx() }
        val passed by remember(bar) { derivedStateOf { words > 0 && scroll.value > words - bar } }
        val shade by animateFloatAsState(if (passed) 1f else 0f, tween(180, easing = TouchEasing), label = "bar")
        // The title is on its way out long before it has gone, and nothing may shine through the buttons.
        val long = with(density) { 88.dp.toPx() }
        val going by remember(bar) { derivedStateOf { if (words == 0) 0f else ((scroll.value - (words - bar - long * 1.6f)) / long).coerceIn(0f, 1f) } }
        val resting by remember { derivedStateOf { scroll.value < long / 4 } }
        val inner = Modifier.widthIn(max = 600.dp).fillMaxWidth()
        val showing = @Composable {
                    when (tab) {
                        GameTab.ABOUT -> {
                            val loading = visit?.loading ?: (game.id in lookingUp)
                            val tempo = remember(state.entries) { tempo(state.entries) }
                            val seen = shown.without(state.preferences.hidden)
                            val about = @Composable {
                                if (game.about.isNotEmpty() || loading) About(game, loading, inner)
                                else if (visit == null) trouble[game.id]?.let { Trouble(it, { model.refreshAbout(shown) }, { openSheet(Sheet(Sheet.Kind.MATCH, game.id)) }, inner.padding(horizontal = 20.dp)) }
                                ScreenshotRow(game, loading && game.about.isEmpty(), inner)
                            }
                            val length = @Composable { TimeToBeat(shown, inner, tempo) }
                            val here = @Composable { OnBacklit(model, game, open, inner) }
                            val others = @Composable { Others(game, inner) }
                            val rating = @Composable {
                                // Its parts are asked about after the score, and never of someone who has none to give yet.
                                val parts = state.preferences.shows(Extra.PARTS) && (game.tenths != null || game.parts.any { it.second != null } || game.moods.isNotEmpty() || game.pace != null)
                                YourRating(model, shown, openReview, { openSheet(Sheet(Sheet.Kind.RATE, game.id)) }, { openSheet(Sheet(Sheet.Kind.PARTS, game.id)) }.takeIf { parts }, inner.padding(horizontal = 20.dp))
                            }
                            val links = @Composable { LinksPart(model, game, { openSheet(Sheet(Sheet.Kind.LINKS, game.id)) }, inner) }
                            val series = @Composable {
                                if (visit == null) InSeries(seen.game, state, openSeries, inner)
                                if (visit == null) Family(model, shown, state.entries, { openGame(it, "game") }, inner)
                                Similar(model, game, state, open, inner)
                            }
                            // The same parts in the order they are wanted: what helps while playing, what the user made of it, or what helps to choose.
                            when {
                                visit == null && game.shelf == Shelf.PLAYING -> {
                                    LeftOff(shown, inner.padding(horizontal = 20.dp)); about(); here(); links(); length(); rating(); others(); series()
                                }
                                visit == null && (game.shelf == Shelf.FINISHED || game.shelf == Shelf.DROPPED) -> {
                                    // A game without a score is asked for one first. A score given here stays where it was given.
                                    val ask = rememberSaveable(game.id) { game.tenths == null }
                                    if (ask) rating()
                                    about(); here()
                                    if (!ask) rating()
                                    others(); series(); length(); links()
                                }
                                else -> {
                                    about(); here(); length(); others()
                                    // Nobody rates a game they are still waiting for.
                                    if (game.shelf != Shelf.WISHLIST || game.tenths != null || game.review.isNotBlank()) rating()
                                    links(); series()
                                }
                            }
                            DetailsTable(seen, inner, { openSheet(Sheet(Sheet.Kind.COPY, game.id)) }.takeIf { visit == null && game.shelf != Shelf.WISHLIST })
                            live?.playing?.takeIf { it > 0 }?.let { PlayingNow(it, inner.padding(horizontal = 20.dp)) }
                        }
                        GameTab.LOG -> {
                            if (shown.playthroughs.isNotEmpty()) LogPart(model, shown, remember(shown, state.preferences) { shown.gap(state.preferences) }, openSheet, inner)
                            else Muted(if (state.preferences.countedBy(shown) != null) tr("Nothing logged yet. Your play time is added on its own.") else tr("Nothing logged yet"), inner.padding(horizontal = 20.dp), Backlit.body)
                        }
                        GameTab.REVIEWS -> ReviewsPart(model, state, people, game, open, inner.padding(horizontal = 20.dp))
                        GameTab.CHECKLIST -> Checklist(model, shown, openSheet, inner.padding(horizontal = 20.dp))
                        GameTab.ACHIEVEMENTS -> Achievements(live, service ?: "Steam", { tries++ }, inner.padding(horizontal = 20.dp))
                    }
        }
        val action = @Composable { m: Modifier ->
            val timer = state.preferences.timer?.takeIf { it.gameId == game.id }
            val counted = state.preferences.countedBy(shown)
            val start = rememberStartTimer(model)
            fun sheet(kind: Sheet.Kind) = { openSheet(Sheet(kind, game.id)) }
            val main = @Composable { w: Modifier ->
                val again = shown.playthroughs.isNotEmpty()
                when {
                    shown.current != null && timer != null -> MainButton(tr("Stop at {1}", clock(rememberMillis(timer))), { model.pauseTimer(); openSheet(Sheet(Sheet.Kind.LOG, game.id)) }, w)
                    shown.current != null && counted != null -> MainButton(tr("Add a note"), sheet(Sheet.Kind.LOG), w)
                    shown.current != null -> MainButton(tr("Log"), sheet(Sheet.Kind.LOG), w, icon = Icons.Add)
                    game.shelf == Shelf.WISHLIST && (game.releasedOn == null || game.releasedOn <= java.time.LocalDate.now().toEpochDay()) -> MainButton(tr("I have it now"), { model.moveTo(game.id, Shelf.BACKLOG) }, w)
                    again && game.shelf in listOf(Shelf.FINISHED, Shelf.DROPPED) && game.tenths == null -> MainButton(tr("Rate it"), sheet(Sheet.Kind.RATE), w)
                    else -> MainButton(if (again) tr("Play again") else tr("Start playing"), sheet(Sheet.Kind.START), w, icon = Icons.Play)
                }
            }
            val round = @Composable {
                if (shown.current != null && timer != null) RoundAction(if (timer.paused) Icons.Play else Icons.Pause, if (timer.paused) tr("Resume the timer") else tr("Pause the timer"), { if (timer.paused) start(game.id) else model.pauseTimer() }, Modifier.size(52.dp))
                else if (shown.current != null && counted == null) RoundAction(Icons.Timer, tr("Start the timer"), { start(game.id) }, Modifier.size(52.dp))
            }
            if (visit != null) VisitActions(visit, m)
            // The time on the clock, or large letters, need the width for themselves.
            else if (timer != null || density.fontScale > 1.15f) Column(m, Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { main(Modifier.weight(1f)); round() }
                ShelfMenu(model, shown, openSheet, Modifier.fillMaxWidth())
            }
            else Row(m.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { main(Modifier.weight(1f)); ShelfMenu(model, shown, openSheet, Modifier.width(IntrinsicSize.Max)); round() }
        }
        val facts = @Composable { sides: Dp ->
            if (visit != null) VisitNote(game, visit.loading, inner.padding(start = sides, end = sides, top = 16.dp))
            action(inner.padding(start = sides, end = sides, top = 16.dp))
            if (visit == null && game.shelf == Shelf.WISHLIST) Countdown(model, game, { openSheet(Sheet(Sheet.Kind.RELEASE, game.id)) }, inner.padding(start = sides, end = sides, top = 16.dp).then(entrance(arriving, 0)))
        }
        // Nobody is part way through a game that waits, and one that is finished says so itself.
        val along = visit == null && (game.shelf == Shelf.PLAYING || game.shelf == Shelf.DROPPED || game.progress != null && game.shelf != Shelf.FINISHED)
        val title = @Composable {
            GameTitle(
                game.title, listOf(64, 52, 44, 36, 30),
                // Capitals leave the bottom of their line empty, so the next one moves up into it.
                Modifier.layout { words, room -> words.measure(room).let { layout(it.width, it.height - 8.dp.roundToPx()) { it.place(0, 0) } } },
            )
            val made = joinDetails(madeBy(game), tr("Private").takeIf { visit == null && game.secret })
            if (made.isNotEmpty()) Muted(made, Modifier.padding(top = 4.dp), Backlit.body)
            // What it comes down to stands on the first screen, before anything that can be changed.
            if (visit == null && (game.tenths != null || shown.minutes > 0 && !along)) Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(24.dp)) {
                game.tenths?.let { ScoreNumeral(it, tr("of 10"), 32, Modifier.clearAndSetSemantics { contentDescription = tr("Your score, {1} out of 10", score(it)) }) }
                if (shown.minutes > 0 && !along) hoursAndUnit(shown.minutes).let { (value, unit) -> Numeral(value, tr("{1} played", unit), 32) }
            }
            if (along) Along(shown, openSheet)
        }
        if (twoPanes) Box(Modifier.fillMaxSize()) {
            Glow()
            Row(Modifier.fillMaxSize()) {
                // The game itself stays in view on the left. What there is to read scrolls on the right.
                Box(Modifier.weight(.8f).fillMaxHeight()) {
                    Picture(
                        rememberShowing(art.scenes),
                        Modifier.fillMaxSize().travels("$from-${game.id}").graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                            drawContent()
                            drawRect(Brush.verticalGradient(0f to Color.Black, .36f to Color.Black.copy(alpha = .92f), .62f to Color.Black.copy(alpha = .16f), 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                            drawRect(Brush.horizontalGradient(.7f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                        }, 1440,
                    )
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 24.dp, end = 12.dp, top = 88.dp, bottom = 24.dp), Arrangement.Bottom) {
                        title()
                        facts(0.dp)
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight().statusBarsPadding().padding(top = 64.dp, end = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (tabs.size > 1) GameTabs(tabs, tab, { tab = it; scope.launch { scroll.scrollTo(0) } }, inner.padding(bottom = 12.dp)) { if (it == GameTab.REVIEWS) said else 0 }
                    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(top = 4.dp).then(entrance(arriving, 60)), Arrangement.spacedBy(28.dp), Alignment.CenterHorizontally) {
                        showing()
                        Spacer(Modifier.navigationBarsPadding().height(24.dp))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                RoundAction(Icons.Back, tr("Back"), back, onArt = true)
                GameMenu(model, shown, openSheet, openShare, onArt = false, visit)
            }
        } else Box(Modifier.fillMaxSize()) {
            Glow()
            CompositionLocalProvider(LocalBringIntoViewSpec provides clearOfBars) { Column(Modifier.fillMaxSize().goneUnder(bar) { maxOf(shade, going) }.verticalScroll(scroll), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().onSizeChanged { words = it.height }, Alignment.BottomCenter) {
                    // The picture dissolves into the room. Under the words, no more than a fifth of it is left.
                    var under by remember { mutableIntStateOf(0) }
                    Picture(
                        rememberShowing(art.scenes),
                        Modifier.matchParentSize().travels("$from-${game.id}").graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                            // The picture lags behind the page. The fade stays where the words are.
                            val reach = 8.dp.toPx()
                            if (tilt == null) drawContent() else withTransform({
                                translate(tilt.value.x * reach, scroll.value * .2f + tilt.value.y * reach)
                                scale(OVERSIZE, OVERSIZE)
                            }) { this@drawWithContent.drawContent() }
                            val top = ((size.height - under) / size.height).coerceIn(.2f, .9f)
                            drawRect(
                                Brush.verticalGradient(0f to Color.Black, (top - .22f).coerceAtLeast(.02f) to Color.Black.copy(alpha = .92f), top to Color.Black.copy(alpha = .18f), 1f to Color.Transparent),
                                blendMode = BlendMode.DstIn,
                            )
                        }, 1440,
                    )
                    Column(inner.padding(top = 152.dp).onSizeChanged { under = it.height }.padding(horizontal = 20.dp)) {
                        title()
                    }
                }
                facts(20.dp)
                Spacer(Modifier.height(16.dp))
                Box(
                    Modifier.fillMaxWidth().zIndex(1f).onPlaced { tabsAt = it.positionInParent().y.toInt() }
                        .graphicsLayer { translationY = (scroll.value - (tabsAt.toLong() - bar)).coerceAtLeast(0).toFloat() },
                    Alignment.TopCenter,
                ) {
                    if (tabs.size > 1) GameTabs(tabs, tab, {
                        tab = it
                        // Each tab starts at its top, unless the page was still above the tabs.
                        if (scroll.value > tabsAt - bar) scope.launch { scroll.scrollTo(tabsAt - bar) }
                    }, inner.padding(bottom = 12.dp)) { if (it == GameTab.REVIEWS) said else 0 }
                }
                Column(Modifier.fillMaxWidth().fadesUnderTabs { scroll.value - (tabsAt.toLong() - bar).toFloat() }.padding(top = 4.dp).then(entrance(arriving, 60)), Arrangement.spacedBy(28.dp), Alignment.CenterHorizontally) {
                    showing()
                }
                Spacer(Modifier.navigationBarsPadding().height(32.dp))
            } }
            Box(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    RoundAction(Icons.Back, tr("Back"), back, onArt = !passed)
                    Box(Modifier.weight(1f), Alignment.Center) {
                        // Where this game is in the list it was opened from, which is what swiping follows.
                        androidx.compose.animation.AnimatedVisibility(place != null && resting, enter = fadeIn(tween(160)), exit = fadeOut(tween(120))) { OnArt {
                            Text(place.orEmpty(), Modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xFF141014).copy(alpha = .62f)).padding(horizontal = 12.dp, vertical = 6.dp), Backlit.colors.ink, style = Backlit.meta)
                        } }
                        if (shade > 0f) Text(game.title, Modifier.graphicsLayer { alpha = shade }.clearAndSetSemantics {}, style = Backlit.item, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    GameMenu(model, shown, openSheet, openShare, onArt = !passed, visit)
                }
            }
        }
    }
}

/** Who sees the score, for someone who joined and has given one. */
@Composable
private fun WhoSees(model: BacklitViewModel, entry: GameEntry) {
    val people by model.social.state.collectAsStateWithLifecycle()
    if (!people.joined || entry.game.tenths == null && people.rated(entry.game.title) == null) return
    var choosing by remember { mutableStateOf(false) }
    val seen = people.seen(entry.game.title)
    HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = Backlit.colors.line)
    Box {
        Row(
            Modifier.fillMaxWidth().clickable(enabled = people.signedIn, onClickLabel = tr("Change who sees it"), role = Role.DropdownList) { choosing = true }.heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 8.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Icon(seen.icon, null, Modifier.size(20.dp))
            Column(Modifier.weight(1f)) { Text(seen.label, style = Backlit.item); Muted(seen.under) }
            Icon(Icons.Down, null, Modifier.size(20.dp))
        }
        SeenMenu(people, choosing, { choosing = false }) { model.social.rate(entry, it) }
    }
}

/** The score, and under it the words. */
@Composable
private fun YourRating(model: BacklitViewModel, entry: GameEntry, openReview: () -> Unit, change: () -> Unit, openParts: (() -> Unit)?, modifier: Modifier) {
    val game = entry.game
    // The score already stands under the title, so here it only says that it can be changed. One being given stays open.
    val scoring by rememberSaveable(game.id) { mutableStateOf(game.tenths == null) }
    Slab(modifier, padding = PaddingValues(top = if (scoring) 12.dp else 4.dp)) {
        if (!scoring) Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = tr("Change your score"), role = Role.Button, onClick = change).heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 8.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) {
            Text(tr("Your rating"), Modifier.weight(1f), style = Backlit.section)
            Muted(tr("Change"))
            Icon(Icons.Down, null, Modifier.size(20.dp))
        } else Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp)) {
            RatingField(game.tenths, { model.rate(game.id, it) }, game.id)
        }
        WhoSees(model, entry)
        HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = Backlit.colors.line)
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = tr("Edit your review"), role = Role.Button, onClick = openReview).heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 16.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            if (game.review.isBlank()) Text(tr("Write a review"), Modifier.weight(1f), style = Backlit.item)
            else Text(game.review, Modifier.weight(1f), style = Backlit.body, maxLines = 8, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Next, null, Modifier.size(20.dp))
        }
        if (openParts == null) return@Slab
        HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = Backlit.colors.line)
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = tr("Edit parts and mood"), role = Role.Button, onClick = openParts).heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 16.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            val parts = game.parts.mapNotNull { (name, tenths) -> tenths?.let { "$name\u00A0${score(it)}" } }.joinToString(", ")
            val feel = (game.moodNames.map { tr(it) } + listOfNotNull(game.pace?.let { tr("{1} pace", it.label.within()) })).joinToString(", ")
            Column(Modifier.weight(1f)) {
                if (parts.isEmpty() && feel.isEmpty()) Text(tr("Score its parts and mood"), style = Backlit.item)
                if (parts.isNotEmpty()) Text(parts, style = Backlit.secondary)
                if (feel.isNotEmpty()) Muted(feel.replaceFirstChar(Char::uppercase))
            }
            Icon(Icons.Next, null, Modifier.size(20.dp))
        }
    }
}

/** How long until a wished-for game is out, and whether to say so that morning. */
@Composable
private fun Countdown(model: BacklitViewModel, game: Game, change: () -> Unit, modifier: Modifier) {
    val on = game.releasedOn
    val days = on?.let { it - java.time.LocalDate.now().toEpochDay() }
    val ask = rememberAskToNotify()
    // A game from an earlier year is out, even when nobody has the day.
    val past = game.year?.takeIf { on == null && it < java.time.LocalDate.now().year }
    Slab(modifier.fillMaxWidth(), padding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = if (days != null && days > 0) 4.dp else 20.dp)) {
        when {
            past != null -> Text(tr("Out since {1}", past), style = Backlit.currentTitle)
            days == null -> Text(tr("No release day yet"), style = Backlit.currentTitle)
            days > 1 -> Numeral("$days", tr("days to go"), 88, Modifier.snug(88), Backlit.section)
            else -> Text(if (days == 1L) tr("Tomorrow") else if (days == 0L) tr("Out today") else tr("Out now"), style = Backlit.numeral(56))
        }
        Row(Modifier.fillMaxWidth().padding(top = if (days == null) 0.dp else 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Muted(if (past != null) tr("The day is not known") else if (on == null) tr("Set one to count down to it") else if (days!! < 0) tr("Since {1}", longDay(on)) else joinDetails(longDay(on), moved(game)), Modifier.weight(1f), Backlit.body)
            Pill(if (on == null) tr("Set a day") else tr("Change"), change, does = tr("Change the release day"))
        }
        if (game.price != null) Text(
            if (game.onSale) tr("{1} on Steam now, usually {2}", money(game.price, game.currency), money(game.fullPrice!!, game.currency)) else tr("{1} on Steam", money(game.price, game.currency)),
            Modifier.padding(top = 8.dp), style = Backlit.body,
        )
        if (days != null && days > 0) {
            HorizontalDivider(Modifier.padding(top = 8.dp), color = Backlit.colors.line)
            SwitchRow(tr("Remind me that morning"), game.remind, { wanted ->
                if (!wanted) model.setRelease(game.id, on, false)
                else ask { allowed -> if (allowed) model.setRelease(game.id, on, true) else model.tellBlocked() }
            })
        }
    }
}

/** Focus from a keyboard or a screen reader stops short of the buttons that stay at the top and bottom. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun rememberClearOfBars(): BringIntoViewSpec {
    val room = with(LocalDensity.current) { 144.dp.toPx() }
    return remember(room) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = when {
                size > containerSize - room * 2 || offset < room -> if (offset in 0f..room && size > containerSize - room * 2) 0f else offset - room
                offset + size > containerSize - room -> offset + size - containerSize + room
                else -> 0f
            }
        }
    }
}

@Composable
fun TextLink(text: String, url: String, modifier: Modifier = Modifier) {
    val uri = LocalUriHandler.current
    TextButton({ uri.openUri(url) }, modifier.heightIn(min = 48.dp), shape = androidx.compose.ui.graphics.RectangleShape, contentPadding = PaddingValues(0.dp)) {
        Muted(text, style = Backlit.meta.copy(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline))
    }
}

/** The score, its fine controls and the blocks. */
@Composable
fun RatingField(tenths: Int?, onChange: (Int?) -> Unit, gameId: Long) {
    var dragged by remember { mutableStateOf<Int?>(null) }
    val shown = dragged ?: tenths
    Column {
        // As tall without a score as with one, so the blocks stay under the finger.
        Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr("Your rating"), Modifier.clearAndSetSemantics {}, style = Backlit.section)
                if (shown == null) Muted(tr("Tap or drag to rate"), Modifier.padding(top = 4.dp).clearAndSetSemantics {})
                else Box(
                    Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { onChange(null) }.heightIn(min = 48.dp).widthIn(min = 48.dp).semantics { contentDescription = tr("Clear your rating") },
                    Alignment.CenterStart,
                ) { Muted(tr("Clear"), Modifier.clearAndSetSemantics {}) }
            }
            if (shown != null) ScoreSteps(tenths ?: shown, onChange) {
                Rolling(shown, Modifier.widthIn(min = 72.dp).clearAndSetSemantics {}, Backlit.numeral(44), TextAlign.Center)
            }
        }
        RatingBlocks(tenths, onChange, onDrag = { dragged = it })
        Nearby(gameId, shown, Modifier.padding(top = 12.dp))
    }
}

/** A tenth down or up, on both sides of [score] or together after it. */
@Composable
/** With [round] each stands on a piece of glass of its own. */
fun ScoreSteps(tenths: Int, onChange: (Int?) -> Unit, round: Boolean = false, score: @Composable () -> Unit = {}) {
    val said = (if (round) Modifier.control(24.dp) else Modifier).semantics { stateDescription = tr("{1} out of 10", score(tenths)) }
    IconAction(Icons.Minus, tr("A tenth lower"), { onChange(tenths - 1) }, said, enabled = tenths > 1)
    score()
    IconAction(Icons.Add, tr("A tenth higher"), { onChange(tenths + 1) }, said, enabled = tenths < 100)
}

@Composable
private fun GameMenu(model: BacklitViewModel, entry: GameEntry, openSheet: (Sheet) -> Unit, openShare: () -> Unit, onArt: Boolean, visit: Visit?) {
    var open by remember { mutableStateOf(false) }
    var asking by rememberSaveable { mutableStateOf(false) }
    val people by model.social.state.collectAsStateWithLifecycle()
    val shared = remember(people.known.posts, entry.game.title) { model.social.about(people, entry.game.title) }
    Box {
        if (visit != null && visit.leave == null) return@Box
        RoundAction(Icons.More, tr("More options"), { open = true }, onArt = onArt)
        if (visit != null) DropdownMenu(open, { open = false }) { DropdownMenuItem({ Text(tr("Not part of this series")) }, { open = false; visit.leave?.invoke() }) }
        else DropdownMenu(open, { open = false }) {
            if (!entry.game.secret) DropdownMenuItem({ Text(tr("Share")) }, { open = false; openShare() })
            DropdownMenuItem({ Text(tr("Edit details")) }, { open = false; openSheet(Sheet(Sheet.Kind.DETAILS, entry.game.id)) })
            DropdownMenuItem({ Text(if (entry.game.aboutSource == null) tr("Find description") else tr("Update description")) }, { open = false; model.refreshAbout(entry) })
            if (entry.game.aboutSource != null) DropdownMenuItem({ Text(tr("Remove description")) }, { open = false; model.removeAbout(entry.game.id) })
            if (entry.game.phonePackage != null) DropdownMenuItem({ Text(tr("Stop counting phone play time")) }, { open = false; model.stopPhone(entry.game.id) })
            DropdownMenuItem({ Text(if (entry.game.secret) tr("Stop keeping it private") else tr("Keep private")) }, { open = false; model.setSecret(entry, !entry.game.secret); if (!entry.game.secret && shared.isNotEmpty()) asking = true })
            DropdownMenuItem({ Text(tr("Delete game")) }, { open = false; model.deleteGame(entry) })
        }
        if (asking) AlertDialog(
            { asking = false },
            title = { Text(trn(shared.size, "Delete your post about it too?", "Delete your {n} posts about it too?")) },
            text = { Text(tr("Others can still see what you shared before.")) },
            confirmButton = { TextButton({ asking = false; model.social.remove(shared) }, enabled = shared.isNotEmpty()) { Text(tr("Delete"), color = Backlit.colors.ink) } },
            dismissButton = { TextButton({ asking = false }) { Text(tr("Keep"), color = Backlit.colors.ink) } },
        )
    }
}

/** Nothing is left of a page under its bar, whose height is [bar], once [much] is 1. */
private fun Modifier.goneUnder(bar: Int, much: () -> Float) = drawWithContent {
    val gone = much()
    if (gone <= 0f) drawContent() else apart {
        val left = Color.Black.copy(alpha = 1 - gone)
        drawContent()
        drawRect(Brush.verticalGradient(0f to left, .85f to left, 1f to Color.Black, endY = bar.toFloat()), size = Size(size.width, bar.toFloat()), blendMode = BlendMode.DstIn)
    }
}

/** Text that has gone [under] the tabs, in pixels, is gone, and fades out just before. Only the edge has a layer, as the page can be taller than one may be. */
private fun Modifier.fadesUnderTabs(under: () -> Float) = drawWithContent {
    val cut = under()
    if (cut <= 0f) return@drawWithContent drawContent()
    val soft = 16.dp.toPx()
    clipRect(top = cut) { this@drawWithContent.drawContent() }
    val edge = Rect(0f, cut - soft, size.width, cut)
    drawContext.canvas.saveLayer(edge, Paint())
    clipRect(edge.left, edge.top, edge.right, edge.bottom) {
        this@drawWithContent.drawContent()
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), edge.top, edge.bottom), edge.topLeft, edge.size, blendMode = BlendMode.DstIn)
    }
    drawContext.canvas.restore()
}
