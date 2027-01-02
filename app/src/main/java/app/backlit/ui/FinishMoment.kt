package app.backlit.ui

import androidx.compose.foundation.clickable
import androidx.compose.material3.Icon
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material3.TextButton
import app.backlit.social.Seen
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.backlit.data.Rough
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.GameEntry
import app.backlit.data.MadeArt
import app.backlit.data.PlayState
import app.backlit.tr
import app.backlit.trn
import java.time.LocalDate

/** What there is to say about a game that was just finished. Only what was really written down: a day that is not known is not counted. */
internal class Ending(entry: GameEntry, all: List<GameEntry>) {
    private val last = entry.playthroughs.filter { it.playthrough.state == PlayState.FINISHED }.maxByOrNull { it.playthrough.id }
    val on: Long? = last?.playthrough?.endedOn
    val rough: Rough? = last?.playthrough?.rough
    val minutes: Int = last?.minutes ?: 0
    private val days = last?.sessions.orEmpty().filter { it.since == null }.groupBy { it.playedOn }.mapValues { (_, s) -> s.sumOf { it.minutes } }
    /** On how many days it was played. Time from before the app knew the game has no days, so then there is no number. */
    val evenings: Int? = days.size.takeIf { it > 1 && last?.playthrough?.startingMinutes == 0 && last.sessions.none { s -> s.since != null } }
    val longest: Int? = days.values.maxOrNull()?.takeIf { days.size > 1 && it >= 60 }
    val started: Long? = last?.playthrough?.startedOn?.takeIf { it < (on ?: Long.MAX_VALUE) }
    /** How many were finished in that year, this one included. */
    val place: Int? = on?.let { LocalDate.ofEpochDay(it).year }?.let { year ->
        all.sumOf { e -> e.playthroughs.count { p -> p.playthrough.state == PlayState.FINISHED && p.playthrough.endedOn?.let { LocalDate.ofEpochDay(it).year } == year } }
    }
}

/** A game is finished: its art fills the screen, with what it took and the ten blocks to rate it. It stays until it is closed. */
@Composable
fun FinishMoment(model: BacklitViewModel, state: AppState, id: Long, open: (String) -> Unit, over: () -> Unit) {
    val entry = state.entry(id)
    if (entry == null) { LaunchedEffect(id) { over() }; return }
    val game = entry.game
    val end = remember(entry, state.entries) { Ending(entry, state.entries) }
    val haptics = LocalHapticFeedback.current
    val veil = remember { Animatable(if (moving()) 0f else 1f) }
    val rise = remember { Animatable(if (moving()) 0f else 1f) }
    LaunchedEffect(id) { veil.animateTo(1f, tween(280, easing = EnterEasing)); haptics.performHapticFeedback(HapticFeedbackType.Confirm) }
    LaunchedEffect(id) { rise.animateTo(1f, Springs.rise) }
    BackHandler(onBack = over)
    // The score can still change here, so others see it once this page is closed.
    DisposableEffect(id) { model.social.writing(id, true); onDispose { model.social.writing(id, false) } }
    val leave = { page: String -> over(); open(page) }
    val art = model.covers.art(game)
    val people by model.social.state.collectAsStateWithLifecycle()
    val now = people.rated(game.title)
    var picked by rememberSaveable { mutableStateOf<Seen?>(null) }
    val seen = (picked ?: if (now != null) people.seen(game.title) else people.known.rates ?: Seen.EVERYONE).takeIf { people.joined && people.signedIn && game.tenths != null && !game.secret }
    var dating by rememberSaveable { mutableStateOf(false) }
    // It brings its own light, and leaves that of the page beneath as it was. What lies under it is out of reach.
    CompositionLocalProvider(LocalLastLight provides null) { OnArt {
        BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { alpha = veil.value }.background(Shade).pointerInput(Unit) {}.semantics { isTraversalGroup = true; paneTitle = "" }) {
            val high = maxHeight
            val aside = maxWidth >= 720.dp
            Picture(
                rememberShowing(remember(art) { art.covers.map { if (it is MadeArt) it.copy(use = MadeArt.Use.WIDE) else it } }),
                Modifier.fillMaxSize().graphicsLayer { val s = 1.08f - .08f * rise.value; scaleX = s; scaleY = s }, 1600, alignment = Alignment.TopCenter,
            )
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Shade.copy(alpha = .30f), .22f to Color.Transparent, .34f to Shade.copy(alpha = .30f), .56f to Shade.copy(alpha = .80f), 1f to Shade.copy(alpha = .94f))))
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = if (aside) Alignment.Start else Alignment.CenterHorizontally) {
                Column(
                    Modifier.widthIn(max = 600.dp).fillMaxWidth().heightIn(min = high).systemBarsPadding().padding(horizontal = 20.dp).padding(top = high * .36f, bottom = 20.dp).graphicsLayer { translationY = (1 - rise.value) * 24.dp.toPx() },
                    Arrangement.Bottom,
                ) {
                    val today = LocalDate.now().toEpochDay()
                    Row(
                        Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = tr("Change the day"), role = Role.Button) { dating = true }.heightIn(min = 48.dp),
                        Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
                    ) {
                        Text(end.on.let { if (it == null) tr("Finished") else if (it == today) tr("Finished today") else if (end.rough != null) tr("Finished {1}", dated(it, end.rough).midway()) else tr("Finished on {1}", day(it).midway()) }, Modifier.semantics { liveRegion = LiveRegionMode.Polite; contentDescription = listOf(game.title, tr("moved to Finished")).joinToString(", ") }, style = Backlit.section)
                        Icon(Icons.Down, null, Modifier.size(20.dp))
                    }
                    if (dating) DayPicker(end.on, { dating = false }, clearable = true, about = { first, much -> model.finishedOn(id, first, much) }) { model.finishedOn(id, it, null) }
                    GameTitle(game.title, listOf(48, 40, 32, 26), Modifier.padding(top = 4.dp), color = OnShade)
                    Figures(
                        listOfNotNull(
                            end.minutes.takeIf { it > 0 }?.let { hours(it) to tr("played") }, end.evenings?.let { "$it" to trn(it, "day", "days") }, end.place?.let { "$it" to trn(it, "game finished this year", "games finished this year").takeIf { _ -> LocalDate.ofEpochDay(end.on!!).year == LocalDate.now().year } }?.takeIf { it.second != null }?.let { it.first to it.second!! },
                        ), Modifier.padding(top = 20.dp),
                    )
                    listOfNotNull(end.started?.let { tr("You started on {1}.", day(it).midway()) }, end.longest?.let { tr("Your longest day was {1}.", hours(it)) }).joinToString(" ").takeIf { it.isNotEmpty() }?.let { Muted(it, Modifier.padding(top = 16.dp)) }
                    Spacer(Modifier.height(16.dp))
                    RatingField(game.tenths, { model.rate(id, it) }, id)
                    Buttons(Modifier.padding(top = 20.dp)) {
                        if (seen != null) SeenRow(people, seen, Modifier.weight(1f)) { picked = it }
                        MainButton(if (seen == null || seen == Seen.PHONE) tr("Done") else tr("Post"), { if (seen != null) model.social.rate(entry, seen); over() }, if (seen == null) Modifier.weight(1f) else Modifier.heightIn(min = 56.dp))
                        if (seen == null) QuietButton(if (game.review.isBlank()) tr("Write a review") else tr("Edit review"), { leave("review/$id") }, Modifier.weight(1f))
                    }
                    if (seen != null) TextButton({ leave("review/$id") }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(if (game.review.isBlank()) tr("Write a review") else tr("Edit review"), color = OnShade, style = Backlit.nav) }
                }
            }
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.SpaceBetween) {
                RoundAction(Icons.Close, tr("Close"), over, onArt = true)
                if (!game.secret) RoundAction(Icons.Share, tr("Share"), { leave("share/$id") }, onArt = true)
            }
        }
    } }
}
