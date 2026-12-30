package app.backlit.ui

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
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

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
        val tabs = GameTab.entries.filter { (it != GameTab.CHECKLIST || state.preferences.shows(Extra.CHECKLIST) && (game.shelf == Shelf.PLAYING || shown.steps.isNotEmpty())) && (it != GameTab.ACHIEVEMENTS || service != null && live?.achievements?.isEmpty() != true) }
        if (tab !in tabs) tab = GameTab.ABOUT
        val scroll = rememberScrollState()
        val scope = rememberCoroutineScope()
        val tilt = LocalTilt.current
        val density = LocalDensity.current
        // The bar at the top, under which the tabs come to rest.
        val bar = WindowInsets.statusBars.getTop(density) + with(density) { 64.dp.roundToPx() }
        val passed by remember(bar) { derivedStateOf { words > 0 && scroll.value > words - bar } }
        val shade by animateFloatAsState(if (passed) 1f else 0f, tween(180, easing = TouchEasing), label = "bar")
        val inner = Modifier.widthIn(max = 600.dp).fillMaxWidth()
        val showing = @Composable {
                    when (tab) {
                        GameTab.ABOUT -> {
                            val loading = visit?.loading ?: (game.id in lookingUp)
                            val seen = shown.without(state.preferences.hidden)
                            val about = @Composable {
                                if (game.about.isNotEmpty() || loading) About(game, loading, inner)
                                else if (visit == null) trouble[game.id]?.let { Trouble(it, { model.refreshAbout(shown) }, { openSheet(Sheet(Sheet.Kind.MATCH, game.id)) }, inner.padding(horizontal = 20.dp)) }
                                ScreenshotRow(game, loading && game.about.isEmpty(), inner)
                            }
                            val length = @Composable { TimeToBeat(shown, inner) }
                            // What people here think, then what the big sites count.
                            val others = @Composable { OnBacklit(model, game, open, inner); Others(game, inner) }
                            val rating = @Composable {
                                // Its parts are asked about after the score, and never of someone who has none to give yet.
                                val parts = state.preferences.shows(Extra.PARTS) && (game.tenths != null || game.parts.any { it.second != null } || game.moods.isNotEmpty() || game.pace != null)
                                YourRating(model, shown, openReview, { openSheet(Sheet(Sheet.Kind.PARTS, game.id)) }.takeIf { parts }, inner.padding(horizontal = 20.dp))
                            }
                            val links = @Composable { LinksPart(model, game, { openSheet(Sheet(Sheet.Kind.LINKS, game.id)) }, inner) }
                            val series = @Composable {
                                if (visit == null) InSeries(seen.game, state, openSeries, inner)
                                if (visit == null) Family(model, shown, state.entries, { openGame(it, "game") }, inner)
                            }
                            // The same parts in the order they are wanted: what helps while playing, what the user made of it, or what helps to choose.
                            when {
                                visit == null && game.shelf == Shelf.PLAYING -> {
                                    LeftOff(shown, inner.padding(horizontal = 20.dp)); about(); links(); length(); rating(); others(); series()
                                }
                                visit == null && (game.shelf == Shelf.FINISHED || game.shelf == Shelf.DROPPED) -> {
                                    // A game without a score is asked for one first. A score given here stays where it was given.
                                    val ask = rememberSaveable(game.id) { game.tenths == null }
                                    if (ask) rating()
                                    about()
                                    if (!ask) rating()
                                    others(); series(); length(); links()
                                }
                                else -> {
                                    about(); length(); others()
                                    // Nobody rates a game they are still waiting for.
                                    if (game.shelf != Shelf.WISHLIST || game.tenths != null || game.review.isNotBlank()) rating()
                                    links(); series()
                                }
                            }
                            DetailsTable(seen, inner)
                            live?.playing?.takeIf { it > 0 }?.let { PlayingNow(it, inner.padding(horizontal = 20.dp)) }
                        }
                        GameTab.LOG -> {
                            if (shown.playthroughs.isNotEmpty()) LogPart(model, shown, openSheet, inner)
                            else Muted(state.preferences.countedBy(shown)?.let { "Nothing logged yet. What you play is listed here once ${it.removePrefix("From ")} has counted it." } ?: "Nothing logged yet. Each session you log is listed here.", inner.padding(horizontal = 20.dp), Backlit.body)
                        }
                        GameTab.CHECKLIST -> Checklist(model, shown, openSheet, inner.padding(horizontal = 20.dp))
                        GameTab.ACHIEVEMENTS -> Achievements(live, service ?: "Steam", { tries++ }, inner.padding(horizontal = 20.dp))
                    }
        }
        val action = @Composable {
                val timer = state.preferences.timer?.takeIf { it.gameId == game.id }
                val counted = state.preferences.countedBy(shown)
                val start = rememberStartTimer(model)
                if (visit != null) VisitActions(visit, inner)
                else if (shown.current != null) Row(inner, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    if (timer == null && counted != null) MainButton("Add a note", { openSheet(Sheet(Sheet.Kind.LOG, game.id)) }, Modifier.weight(1f))
                    else if (timer == null) {
                        MainButton("Log session", { openSheet(Sheet(Sheet.Kind.LOG, game.id)) }, Modifier.weight(1f), icon = Icons.Clock)
                        RoundAction(Icons.Timer, "Start the timer", { start(game.id) }, Modifier.size(52.dp))
                    } else {
                        MainButton("Stop at ${clock(rememberMillis(timer))}", { model.pauseTimer(); openSheet(Sheet(Sheet.Kind.LOG, game.id)) }, Modifier.weight(1f))
                        RoundAction(if (timer.paused) Icons.Play else Icons.Pause, if (timer.paused) "Resume the timer" else "Pause the timer", { if (timer.paused) start(game.id) else model.pauseTimer() }, Modifier.size(52.dp))
                    }
                }
                else if (game.shelf == Shelf.WISHLIST && (game.releasedOn == null || game.releasedOn <= java.time.LocalDate.now().toEpochDay())) Row(inner, Arrangement.spacedBy(8.dp)) {
                    MainButton("I have it now", { model.moveTo(game.id, Shelf.BACKLOG) }, Modifier.weight(1f))
                    QuietButton("Start playing", { openSheet(Sheet(Sheet.Kind.START, game.id)) })
                }
                else MainButton(if (shown.playthroughs.isEmpty()) "Start playing" else "Start a new playthrough", { openSheet(Sheet(Sheet.Kind.START, game.id)) }, inner, icon = Icons.Play)
        }
        val facts = @Composable { sides: Dp ->
            if (visit != null) VisitNote(game, visit.loading, inner.padding(start = sides, end = sides, top = 16.dp))
            else Shelves(model, shown, openSheet, inner.padding(start = (sides - 12.dp).coerceAtLeast(0.dp), end = (sides - 12.dp).coerceAtLeast(0.dp), top = 16.dp))
            if (visit != null) Unit
            else if (game.shelf == Shelf.WISHLIST) Countdown(model, game, { openSheet(Sheet(Sheet.Kind.RELEASE, game.id)) }, inner.padding(start = sides, end = sides, top = 16.dp).then(entrance(arriving, 0)))
            else Facts(shown, openSheet, inner.padding(start = sides, end = sides, top = 16.dp))
        }
        val title = @Composable {
            GameTitle(
                game.title, listOf(64, 52, 44, 36, 30),
                // Capitals leave the bottom of their line empty, so the next one moves up into it.
                Modifier.layout { words, room -> words.measure(room).let { layout(it.width, it.height - 8.dp.roundToPx()) { it.place(0, 0) } } },
            )
            val made = madeBy(game)
            if (made.isNotEmpty()) Muted(made, Modifier.padding(top = 4.dp), Backlit.body)
            // What it comes down to stands on the first screen, before anything that can be changed.
            if (visit == null && (game.tenths != null || shown.minutes > 0)) Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(24.dp)) {
                game.tenths?.let { ScoreNumeral(it, "of 10", 32, Modifier.clearAndSetSemantics { contentDescription = "Your score, ${score(it)} out of 10" }) }
                if (shown.minutes > 0) hoursAndUnit(shown.minutes).let { (value, unit) -> Numeral(value, "$unit played", 32) }
            }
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
                        Spacer(Modifier.height(24.dp))
                        action()
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight().statusBarsPadding().padding(top = 64.dp, end = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (visit == null) GameTabs(tabs, tab, { tab = it; scope.launch { scroll.scrollTo(0) } }, inner.padding(bottom = 12.dp))
                    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(top = 4.dp).then(entrance(arriving, 60)), Arrangement.spacedBy(28.dp), Alignment.CenterHorizontally) {
                        showing()
                        Spacer(Modifier.navigationBarsPadding().height(24.dp))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                RoundAction(Icons.Back, "Back", back, onArt = true)
                GameMenu(model, shown, openSheet, openShare, onArt = false, visit)
            }
        } else Box(Modifier.fillMaxSize()) {
            Glow()
            CompositionLocalProvider(LocalBringIntoViewSpec provides clearOfBars) { Column(Modifier.fillMaxSize().verticalScroll(scroll), horizontalAlignment = Alignment.CenterHorizontally) {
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
                        .graphicsLayer { translationY = (scroll.value - (tabsAt.toLong() - bar)).coerceAtLeast(0).toFloat() }
                        // Text that passes under the tabs fades out below them.
                        .drawBehind { if (scroll.value > tabsAt - bar) drawRect(Brush.verticalGradient(0f to c.ground, .72f to c.ground.copy(alpha = .94f), 1f to c.ground.copy(alpha = 0f), endY = size.height)) },
                    Alignment.TopCenter,
                ) {
                    if (visit == null) GameTabs(tabs, tab, {
                        tab = it
                        // Each tab starts at its top, unless the page was still above the tabs.
                        if (scroll.value > tabsAt - bar) scope.launch { scroll.scrollTo(tabsAt - bar) }
                    }, inner.padding(bottom = 12.dp))
                }
                Column(Modifier.fillMaxWidth().padding(top = 4.dp).then(entrance(arriving, 60)), Arrangement.spacedBy(28.dp), Alignment.CenterHorizontally) {
                    showing()
                }
                Spacer(Modifier.navigationBarsPadding().height(120.dp))
            } }
            Box(Modifier.fillMaxWidth().drawBehind { if (shade > 0f) drawRect(c.ground.copy(alpha = shade)) }) {
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    RoundAction(Icons.Back, "Back", back, onArt = !passed)
                    Box(Modifier.weight(1f), Alignment.Center) {
                        // Where this game is in the list it was opened from, which is what swiping follows.
                        if (place != null && !passed) OnArt {
                            Text(place, Modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xFF141014).copy(alpha = .62f)).padding(horizontal = 12.dp, vertical = 6.dp), Backlit.colors.ink, style = Backlit.meta)
                        }
                        if (shade > 0f) Text(game.title, Modifier.graphicsLayer { alpha = shade }.clearAndSetSemantics {}, style = Backlit.item, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    GameMenu(model, shown, openSheet, openShare, onArt = !passed, visit)
                }
            }
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(0f to c.ground.copy(alpha = 0f), .45f to c.ground.copy(alpha = .86f), 1f to c.ground))
                    .navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 32.dp, bottom = 12.dp),
                Alignment.Center,
            ) {
                action()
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
            Modifier.fillMaxWidth().clickable(enabled = people.signedIn, onClickLabel = "Change who sees it", role = Role.DropdownList) { choosing = true }.heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 8.dp),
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
private fun YourRating(model: BacklitViewModel, entry: GameEntry, openReview: () -> Unit, openParts: (() -> Unit)?, modifier: Modifier) {
    val game = entry.game
    // The score already stands under the title, so here it only says that it can be changed. One being given stays open.
    var scoring by rememberSaveable(game.id) { mutableStateOf(game.tenths == null) }
    Slab(modifier, padding = PaddingValues(top = if (scoring) 12.dp else 4.dp)) {
        if (!scoring) Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = "Change your score", role = Role.Button) { scoring = true }.heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 8.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) {
            Text("Your rating", Modifier.weight(1f), style = Backlit.section)
            Muted("Change")
            Icon(Icons.Down, null, Modifier.size(20.dp))
        } else Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp)) {
            RatingField(game.tenths, { model.rate(game.id, it) }, game.id)
            // What it was before, once the user has changed their mind about it.
            val all = entry.opinions.sortedBy { it.id }
            val past = all.filterIndexed { i, o -> o.tenths != (all.getOrNull(i + 1)?.tenths ?: game.tenths) }
            if (past.isNotEmpty()) Muted(past.takeLast(2).reversed().joinToString(", ") { "${score(it.tenths)} until ${java.time.LocalDate.ofEpochDay(it.changedOn).format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()))}" }, Modifier.padding(top = 12.dp), Backlit.meta)
        }
        WhoSees(model, entry)
        HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = Backlit.colors.line)
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = "Edit your review", role = Role.Button, onClick = openReview).heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 16.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            if (game.review.isBlank()) Text("Write a review", Modifier.weight(1f), style = Backlit.item)
            else Text(game.review, Modifier.weight(1f), style = Backlit.body, maxLines = 8, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Next, null, Modifier.size(20.dp))
        }
        if (openParts == null) return@Slab
        HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = Backlit.colors.line)
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = "Edit parts and mood", role = Role.Button, onClick = openParts).heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 16.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            val parts = game.parts.mapNotNull { (name, tenths) -> tenths?.let { "$name\u00A0${score(it)}" } }.joinToString(", ")
            val feel = (game.moodNames + listOfNotNull(game.pace?.let { "${it.label.lowercase()} pace" })).joinToString(", ")
            Column(Modifier.weight(1f)) {
                if (parts.isEmpty() && feel.isEmpty()) Text("Score its parts and mood", style = Backlit.item)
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
            past != null -> Text("Out since $past", style = Backlit.currentTitle)
            days == null -> Text("No release day yet", style = Backlit.currentTitle)
            days > 1 -> Numeral("$days", "days to go", 88, Modifier.snug(88), Backlit.section)
            else -> Text(if (days == 1L) "Tomorrow" else if (days == 0L) "Out today" else "Out now", style = Backlit.numeral(56))
        }
        Row(Modifier.fillMaxWidth().padding(top = if (days == null) 0.dp else 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Muted(if (past != null) "The day is not known" else if (on == null) "Set one to count down to it" else (if (days!! < 0) "Since " else "") + longDay(on), Modifier.weight(1f), Backlit.body)
            Pill(if (on == null) "Set a day" else "Change", change, does = "Change the release day")
        }
        if (game.price != null) Text(
            if (game.onSale) "${money(game.price, game.currency)} on ${game.shopName} now, usually ${money(game.fullPrice!!, game.currency)}" else "${money(game.price, game.currency)} on ${game.shopName}",
            Modifier.padding(top = 8.dp), style = Backlit.body,
        )
        game.shopLink?.let { TextLink("Open in ${game.shopName}", it) }
        if (days != null && days > 0) {
            HorizontalDivider(Modifier.padding(top = 8.dp), color = Backlit.colors.line)
            SwitchRow("Remind me that morning", game.remind, { wanted ->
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
                Text("Your rating", Modifier.clearAndSetSemantics {}, style = Backlit.section)
                if (shown == null) Muted("Tap or drag to rate", Modifier.padding(top = 4.dp).clearAndSetSemantics {})
                else Box(
                    Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { onChange(null) }.heightIn(min = 48.dp).widthIn(min = 48.dp).semantics { contentDescription = "Clear your rating" },
                    Alignment.CenterStart,
                ) { Muted("Clear", Modifier.clearAndSetSemantics {}) }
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
fun ScoreSteps(tenths: Int, onChange: (Int?) -> Unit, score: @Composable () -> Unit = {}) {
    val said = Modifier.semantics { stateDescription = "${score(tenths)} out of 10" }
    IconAction(Icons.Minus, "A tenth lower", { onChange(tenths - 1) }, said, enabled = tenths > 1)
    score()
    IconAction(Icons.Add, "A tenth higher", { onChange(tenths + 1) }, said, enabled = tenths < 100)
}

@Composable
private fun GameMenu(model: BacklitViewModel, entry: GameEntry, openSheet: (Sheet) -> Unit, openShare: () -> Unit, onArt: Boolean, visit: Visit?) {
    var open by remember { mutableStateOf(false) }
    Box {
        RoundAction(Icons.More, "More options", { open = true }, onArt = onArt)
        if (visit != null) DropdownMenu(open, { open = false }) { DropdownMenuItem({ Text("Not part of this series") }, { open = false; visit.leave() }) }
        else DropdownMenu(open, { open = false }) {
            DropdownMenuItem({ Text("Share") }, { open = false; openShare() })
            DropdownMenuItem({ Text("Edit details") }, { open = false; openSheet(Sheet(Sheet.Kind.DETAILS, entry.game.id)) })
            DropdownMenuItem({ Text(if (entry.game.aboutSource == null) "Find description" else "Update description") }, { open = false; model.refreshAbout(entry) })
            if (entry.game.aboutSource != null) DropdownMenuItem({ Text("Remove description") }, { open = false; model.removeAbout(entry.game.id) })
            if (entry.game.phonePackage != null) DropdownMenuItem({ Text("Stop counting phone play time") }, { open = false; model.stopPhone(entry.game.id) })
            DropdownMenuItem({ Text("Delete game") }, { open = false; model.deleteGame(entry) })
        }
    }
}
