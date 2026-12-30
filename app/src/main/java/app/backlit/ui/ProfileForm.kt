package app.backlit.ui

import kotlin.math.roundToInt
import kotlin.math.max
import kotlin.math.abs
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.geometry.isUnspecified
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.background
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.*
import app.backlit.social.Intro
import app.backlit.social.SocialModel
import app.backlit.social.SocialState
import app.backlit.tr

private enum class Step { ALL, GAME, ART }

/** What the user chose for the top of their profile, or else what their best game has to show. Null while there is nothing at all. */
@Composable
internal fun ownBanner(model: BacklitViewModel, state: AppState, people: SocialState): GameArt? {
    val chosen = state.preferences.banner
    val there = people.known.me?.let { people.known.fronts[it]?.banner }
    // A banner from another phone, until the library from there has arrived.
    if (chosen == null && there != null) shownBanner(model, there, people.known.me!!)?.let { return it }
    return remember(chosen, state.entries) { if (chosen != null) artOf(model, state, chosen) else defaultBanner(model, state) }
}

private fun artOf(model: BacklitViewModel, state: AppState, chosen: BannerArt) = chosen.art(model.covers, state.entries.find { it.game.title == chosen.title }?.game)

/** Someone who has rated nothing yet sees what they played last. */
private fun defaultGame(state: AppState): GameEntry? =
    state.entries.favorites().firstOrNull() ?: state.playing.firstOrNull() ?: state.entries.maxByOrNull { it.game.id }
private fun defaultBanner(model: BacklitViewModel, state: AppState): GameArt? = defaultGame(state)?.let { model.covers.art(it.game) }

/** Banner, picture and bio in one place. Nothing changes before it is saved. */
@Composable
internal fun ColumnScope.ProfileForm(model: BacklitViewModel, state: AppState, people: SocialState, leave: () -> Unit) {
    val me = people.me
    val before = state.preferences.banner
    val faceNow = if (me != null) me.icon.orEmpty() else state.preferences.face
    val bioNow = people.known.fronts[people.known.me]?.bio.orEmpty()
    var step by rememberSaveable { mutableStateOf(Step.ALL) }
    var face by rememberSaveable { mutableStateOf(faceNow) }
    var bio by rememberSaveable { mutableStateOf(bioNow) }
    // Two texts, as a phone that puts the app away keeps only those.
    var title by rememberSaveable { mutableStateOf(before?.title.orEmpty()) }
    var picture by rememberSaveable { mutableStateOf(before?.picture.orEmpty()) }
    var changed by rememberSaveable { mutableStateOf(false) }
    var game by rememberSaveable { mutableStateOf<Long?>(null) }
    val spot = rememberSaveable(saver = SpotState.Saver) { SpotState(before?.spot?.tidy() ?: Spot()) }
    val banner = if (title.isEmpty()) null else BannerArt(title, picture, spot.whole)
    val up = { step = if (step == Step.ART) Step.GAME else Step.ALL }
    BackHandler(step != Step.ALL) { up() }

    when (step) {
        Step.ALL -> {
            SheetTitle(tr("Edit profile"))
            val art = if (!changed) ownBanner(model, state, people) else remember(title, picture, state.entries) { if (banner != null) artOf(model, state, banner) else defaultBanner(model, state) }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("Banner"), Modifier.semantics { heading() }, style = Backlit.item)
                if (art != null) {
                    // One from another phone can be moved once the library from there has arrived.
                    val waits = !changed && before == null && people.known.fronts[people.known.me]?.banner != null
                    Placing(art, if (waits) art.spot ?: Spot() else spot.whole, if (waits) null else spot) {
                        // Whoever places the art of their best game means that game.
                        if (title.isEmpty()) title = defaultGame(state)?.game?.title.orEmpty()
                        changed = true
                    }
                }
                if (state.entries.isEmpty()) Muted(tr("Add a game first"))
                else Buttons {
                    Pill(tr("Choose a game"), { step = Step.GAME })
                    val custom = if (changed) banner != null else before != null || people.known.fronts[people.known.me]?.banner != null
                    if (custom) Pill(tr("Use my best game"), { title = ""; picture = ""; spot.reset(); changed = true })
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("Picture"), Modifier.semantics { heading() }, style = Backlit.item)
                val c = Backlit.colors
                LazyHorizontalGrid(
                    GridCells.Fixed(2), Modifier.fillMaxWidth().height(120.dp).selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(listOf("") + Faces.all.map { it.id }.sortedByDescending { it == faceNow }) { id ->
                        val label = Faces.of(id)?.label ?: if (me == null) tr("No picture") else if (me.avatar != null) tr("Your Bluesky picture") else tr("Your initial")
                        Box(
                            Modifier.size(56.dp).clip(CircleShape).selectable(id == face, role = Role.RadioButton) { face = id }.then(if (id == face) Modifier.border(2.dp, c.ink, CircleShape) else Modifier).semantics { contentDescription = label },
                            Alignment.Center,
                        ) { FaceShown(me, id, 46) }
                    }
                }
            }
            if (state.entries.isNotEmpty() && state.entries.favored().isEmpty()) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(tr("Favorites"), Modifier.semantics { heading() }, style = Backlit.item)
                Muted(tr("Your best scores. Games in a list named Favorites take their place."))
            }
            if (me != null) OutlinedTextField(
                bio, { bio = it.take(Intro.BIO) }, Modifier.fillMaxWidth(), label = { Text(tr("Bio")) }, shape = RoundedCornerShape(20.dp), textStyle = Backlit.body, minLines = 2, maxLines = 6,
                supportingText = { Text(tr("Only in Backlit. Left empty, it shows your Bluesky bio")) }, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
            )
            else Muted(tr("Only on this phone until you sign in"))
            val news = face != faceNow || bio.trim() != bioNow || changed && (banner != before || banner == null)
            MainButton(tr("Save"), {
                model.social.present(face.takeIf { it != faceNow }, bio.takeIf { me != null && it.trim() != bioNow }, SocialModel.Chosen(banner).takeIf { changed }); leave()
            }, Modifier.fillMaxWidth(), news && (me == null || people.signedIn))
        }
        Step.GAME -> {
            StepTitle(tr("Choose a game"), up)
            GameList(model.covers, state.entries, state.entries.find { it.game.title == title }?.game?.id) { game = it; step = Step.ART }
        }
        Step.ART -> {
            val entry = state.entry(game ?: -1)
            StepTitle(entry?.game?.title.orEmpty(), up)
            if (entry == null) return
            val found by produceState<List<BannerChoice>?>(null, entry.game.id) { value = model.bannerChoices(entry) }
            val wait = rememberWait()
            val choices = found
            if (choices == null) Waiting(tr("Looking for art"), wait, Modifier.fillMaxWidth()) { FaintCovers() }
            else if (choices.isEmpty()) Muted(tr("No art found for this game"), style = Backlit.body)
            else Column(Modifier.after(wait).selectableGroup(), Arrangement.spacedBy(12.dp)) {
                choices.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        pair.forEach { one -> ArtTile(model, one, title == entry.game.title && picture == one.picture, choices.indexOf(one) + 1, choices.size, Modifier.weight(1f)) { if (title != entry.game.title || picture != one.picture) spot.reset(); title = entry.game.title; picture = one.picture; changed = true; step = Step.ALL } }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** Where the banner has been moved to, finer than it is kept. */
@Stable
internal class SpotState(start: Spot) {
    var x by mutableFloatStateOf(start.x.toFloat()); private set
    var y by mutableFloatStateOf(start.y.toFloat()); private set
    var zoom by mutableFloatStateOf(start.zoom.toFloat()); private set
    val whole get() = Spot(x.roundToInt(), y.roundToInt(), zoom.roundToInt())
    fun reset() { x = 50f; y = 50f; zoom = 100f }

    /** Follows the fingers: [pan] in pixels of a frame of [frame], where the picture hides [hidden] pixels each way before any zoom. */
    fun move(pan: Offset, by: Float, frame: Size, picture: Size) {
        val before = zoom
        zoom = (zoom * by).coerceIn(100f, Spot.MOST.toFloat())
        val room = hidden(frame, picture, zoom); val had = hidden(frame, picture, before)
        // The middle of the frame stays where it is while the picture grows.
        fun next(at: Float, pan: Float, room: Float, had: Float, side: Float): Float {
            if (room < 1f) return 50f
            val middle = (had * at / 100 + side / 2) * (zoom / before)
            return ((middle - side / 2 - pan) / room * 100).coerceIn(0f, 100f)
        }
        x = next(x, pan.x, room.width, had.width, frame.width); y = next(y, pan.y, room.height, had.height, frame.height)
    }

    companion object { val Saver = listSaver<SpotState, Int>({ s -> s.whole.let { listOf(it.x, it.y, it.zoom) } }, { SpotState(Spot(it[0], it[1], it[2])) }) }
}

/** How much of a picture does not fit into a frame it fills. */
internal fun hidden(frame: Size, picture: Size, zoom: Float): Size {
    if (picture.isUnspecified || picture.minDimension <= 0 || frame.minDimension <= 0) return Size.Zero
    val scale = max(frame.width / picture.width, frame.height / picture.height) * zoom / 100
    return Size((picture.width * scale - frame.width).coerceAtLeast(0f), (picture.height * scale - frame.height).coerceAtLeast(0f))
}

/** The banner as it will be, fading out below. One finger moves it and two change its size, unless there is no [state] to change. */
@Composable
private fun Placing(art: GameArt, spot: Spot, state: SpotState?, moved: () -> Unit) {
    val c = Backlit.colors
    var picture by remember { mutableStateOf(Size.Unspecified) }
    var frame by remember { mutableStateOf(Size.Zero) }
    val tell by rememberUpdatedState(moved)
    fun step(x: Float = 0f, y: Float = 0f, by: Float = 1f): Boolean { state?.move(Offset(x * frame.width, y * frame.height), by, frame, picture); tell(); return true }
    val hint = tr("Banner"); val says = tr("Drag to move, pinch to zoom")
    Box(
        Modifier.fillMaxWidth().aspectRatio(3 / 2f).clip(RoundedCornerShape(20.dp)).background(c.ground).onSizeChanged { frame = it.toSize() }
            .then(if (state == null) Modifier else Modifier.pointerInput(state) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var run = Offset.Zero; var held = false
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.none { it.pressed } || !held && event.changes.any { it.isConsumed }) break
                        val pan = event.calculatePan(); val by = event.calculateZoom()
                        if (!held) {
                            run += pan
                            val two = event.changes.count { it.pressed } > 1
                            if (!two && run.getDistance() < viewConfiguration.touchSlop) continue
                            // A direction with nothing hidden is left to the page, which scrolls.
                            val room = hidden(frame, picture, state.zoom)
                            if (!two && (if (abs(run.x) > abs(run.y)) room.width else room.height) < 1f) break
                            held = true; tell()
                        }
                        state.move(pan, by, frame, picture)
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                }
            })
            .semantics {
                contentDescription = hint
                if (state != null) customActions = listOf(
                    CustomAccessibilityAction(tr("Move left")) { step(x = -.1f) }, CustomAccessibilityAction(tr("Move right")) { step(x = .1f) },
                    CustomAccessibilityAction(tr("Move up")) { step(y = -.1f) }, CustomAccessibilityAction(tr("Move down")) { step(y = .1f) },
                    CustomAccessibilityAction(tr("Zoom in")) { step(by = 1.2f) }, CustomAccessibilityAction(tr("Zoom out")) { step(by = 1 / 1.2f) },
                )
            },
        Alignment.BottomCenter,
    ) {
        Picture(rememberShowing(art.scenes), Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.melting(c.dark), 1080, spot = spot) { picture = it }
        if (state != null) Muted(says, Modifier.padding(12.dp).clearAndSetSemantics {}, Backlit.meta)
    }
}

/** Cut the way the banner will be. */
@Composable
private fun ArtTile(model: BacklitViewModel, one: BannerChoice, on: Boolean, at: Int, of: Int, modifier: Modifier, choose: () -> Unit) {
    val small: Any = if (one.small.startsWith("https://")) one.small else model.covers.file(one.small)
    Picture(
        rememberShowing(remember(small) { listOf(small) }),
        modifier.aspectRatio(3 / 2f).clip(RoundedCornerShape(16.dp)).control(16.dp).then(if (on) Modifier.border(2.dp, Backlit.colors.ink, RoundedCornerShape(16.dp)) else Modifier)
            .selectable(on, role = Role.RadioButton, onClick = choose).semantics { contentDescription = tr("Picture {1} of {2}", at, of) }, 540,
    )
}

@Composable
private fun StepTitle(title: String, back: () -> Unit) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    RoundAction(Icons.Back, tr("Back"), back)
    Text(title, Modifier.weight(1f).semantics { heading() }, style = Backlit.currentTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
}
