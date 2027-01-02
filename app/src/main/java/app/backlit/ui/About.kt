package app.backlit.ui

import androidx.compose.runtime.CompositionLocalProvider
import app.backlit.tr
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.backlit.BacklitViewModel
import app.backlit.data.CoverChoice
import app.backlit.data.CoverChoices
import app.backlit.data.GRID
import app.backlit.data.Game
import app.backlit.data.GameEntry
import app.backlit.data.Source
import app.backlit.data.Trouble as Why
import app.backlit.data.artOf
import app.backlit.data.fullSize
import app.backlit.data.thumbnail
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch

private val SHOT_HEIGHT = 160.dp

/** What the stores say, set straight on the page. */
@Composable
fun About(game: Game, loading: Boolean, modifier: Modifier = Modifier) {
    Column(modifier.animateContentSize(Springs.fold)) {
        val wait = rememberWait()
        if (game.about.isNotEmpty() || !loading) Column(Modifier.after(wait)) { Description(game) }
        else Waiting(tr("Looking for a description"), wait, Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) { FaintLines(1f, .94f, .98f, .56f) }
    }
}

/** Says why there is no description, with the way out that fits. */
@Composable
fun Trouble(why: Why, again: () -> Unit, match: () -> Unit, modifier: Modifier = Modifier) = Column(modifier.fillMaxWidth()) {
    Muted(when (why) {
        Why.OFFLINE -> tr("The game stores could not be reached. Check your connection")
        Why.SILENT -> tr("The game stores are not answering")
        Why.REFUSED -> tr("Your game search key was refused. Change it in Settings")
        Why.UNKNOWN -> tr("No store knows a game with this title")
    }, style = Backlit.body)
    if (why == Why.UNKNOWN) Pill(tr("Find the right game"), match, Modifier.padding(top = 4.dp)) else Pill(tr("Try again"), again, Modifier.padding(top = 4.dp))
}

/** The pictures run out to both edges. [loading] holds their place, so the page does not jump when they arrive. */
@Composable
fun ScreenshotRow(game: Game, loading: Boolean, modifier: Modifier = Modifier) {
    val shots = game.screenshotUrls
    if (shots.isEmpty() && !loading) return
    var open by rememberSaveable { mutableIntStateOf(-1) }
    val c = Backlit.colors
    val shape = RoundedCornerShape(12.dp)
    Part(tr("Screenshots"), modifier) {
        if (shots.isNotEmpty()) LazyRow(
            Modifier.fillMaxWidth().keepsSwipe().height(SHOT_HEIGHT),
            contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(shots) { i, url ->
                // Phone screenshots are tall and most others wide. The picture itself settles it.
                var ratio by rememberSaveable(url) { mutableFloatStateOf(if (game.aboutSource == Source.APPLE) 9 / 16f else 16 / 9f) }
                AsyncImage(
                    thumbnail(url), tr("Screenshot {1} of {2}", i + 1, shots.size),
                    Modifier.height(SHOT_HEIGHT).aspectRatio(ratio, matchHeightConstraintsFirst = true).clip(shape).background(c.sheet)
                        .border(1.dp, c.line, shape).clickable(onClickLabel = tr("Enlarge"), role = Role.Button) { open = i },
                    contentScale = ContentScale.Crop,
                    onSuccess = { it.painter.intrinsicSize.let { size -> if (size.isSpecified && size.height > 0) ratio = (size.width / size.height).coerceIn(.4f, 2.4f) } },
                )
            }
        } else Box(Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(SHOT_HEIGHT).clip(shape).background(c.sheet))
    }
    if (open in shots.indices) Screenshots(shots, open) { open = -1 }
}

@Composable
private fun Description(game: Game) {
    var whole by rememberSaveable { mutableStateOf(false) }
    var cut by remember { mutableStateOf(false) }
    if (game.about.isNotEmpty()) Text(
        game.about, Modifier.padding(start = 20.dp, end = 20.dp), style = Backlit.body,
        maxLines = if (whole) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis, onTextLayout = { if (!whole) cut = it.hasVisualOverflow },
    )
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp), Arrangement.SpaceBetween) {
        if (cut) TextButton({ whole = !whole }, Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(0.dp)) {
            Text(if (whole) tr("Show less") else tr("Read more"), color = Backlit.colors.ink, style = Backlit.item)
        }
        // RAWG is credited in Settings.
        val store = when (game.aboutSource) {
            Source.STEAM -> tr("View on Steam")
            Source.APPLE -> tr("View on the App Store")
            Source.IGDB -> tr("View on IGDB")
            Source.WIKIPEDIA -> tr("From Wikipedia, CC BY-SA 4.0")
            else -> null
        }
        if (store != null && game.aboutLink != null) TextLink(store, game.aboutLink)
    }
}

/** Full screen, one picture at a time. Pinch or double tap to look closer. */
@Composable
internal fun Screenshots(urls: List<String>, first: Int, noun: String = tr("Screenshot"), close: () -> Unit) {
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val pages = rememberPagerState(first) { urls.size }
        var zoomed by remember { mutableStateOf(false) }
        Box(Modifier.fillMaxSize()) {
            CompositionLocalProvider(LocalCovered provides null) { Glow() }
            HorizontalPager(pages, Modifier.fillMaxSize(), userScrollEnabled = !zoomed, pageSpacing = 16.dp) { page ->
                Zoomable(fullSize(urls[page]), tr("{1} {2} of {3}", noun, page + 1, urls.size), page == pages.currentPage) { zoomed = it }
            }
            Row(Modifier.fillMaxWidth().systemBarsPadding().padding(4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                RoundAction(Icons.Close, tr("Close"), close, onArt = true)
                Box(
                    Modifier.padding(end = 12.dp).clip(RoundedCornerShape(14.dp)).background(Backlit.colors.sheet).padding(horizontal = 12.dp, vertical = 4.dp)
                        .clearAndSetSemantics {},
                ) { Text(tr("{1} of {2}", pages.currentPage + 1, urls.size), style = Backlit.secondary, color = Backlit.colors.ink) }
            }
        }
    }
}

@Composable
private fun Zoomable(url: String, label: String, current: Boolean, onZoom: (Boolean) -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var shift by remember { mutableStateOf(Offset.Zero) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(current) { if (!current) { scale = 1f; shift = Offset.Zero } }
    LaunchedEffect(scale > 1f, current) { if (current) onZoom(scale > 1f) }
    BoxWithConstraints(Modifier.fillMaxSize(), Alignment.Center) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        fun move(to: Float, by: Offset) {
            scale = to.coerceIn(1f, 5f)
            val reach = Offset(width * (scale - 1) / 2, height * (scale - 1) / 2)
            shift = Offset((shift.x + by.x).coerceIn(-reach.x, reach.x), (shift.y + by.y).coerceIn(-reach.y, reach.y))
        }
        val gesture = rememberTransformableState { zoom, pan, _ -> move(scale * zoom, pan) }
        AsyncImage(
            url, label,
            Modifier.fillMaxSize().transformable(gesture, canPan = { scale > 1f })
                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { if (scale > 1f) move(1f, Offset.Zero) else move(2.5f, Offset.Zero) }) }
                .graphicsLayer { scaleX = scale; scaleY = scale; translationX = shift.x; translationY = shift.y },
            contentScale = ContentScale.Fit, onError = { failed = true },
        )
        if (failed) Muted(tr("This picture could not be loaded"), style = Backlit.body)
    }
}

/** The cover sheet: everything the sources offer, the user's own photos, or no cover at all. */
@Composable
fun CoverForm(model: BacklitViewModel, entry: GameEntry, hasKey: Boolean, leave: () -> Unit) {
    val game = entry.game
    val found by produceState<CoverChoices?>(null, game.id) { value = model.coverChoices(entry) }
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) { model.setCover(game, uri); leave() }
    }
    SheetTitle(tr("Change cover"), game.title)
    val choices = found?.choices
    val wait = rememberWait()
    if (choices == null) Waiting(tr("Looking for covers"), wait, Modifier.fillMaxWidth()) { FaintCovers() }
    else Column(Modifier.after(wait), Arrangement.spacedBy(16.dp)) {
        val (community, own) = choices.partition { it.from == GRID }
        CoverChoiceGrid(model, game, own, choices, leave)
        if (community.isNotEmpty()) {
            if (own.isNotEmpty()) SectionTitle(tr("From SteamGridDB"))
            CoverChoiceGrid(model, game, community, choices, leave)
        }
        val note = found?.problem ?: when {
            !hasKey -> tr("Add a SteamGridDB key in Settings for more covers.")
            choices.isEmpty() -> tr("No covers found under this title. Check its spelling, or use a photo.")
            else -> null
        }
        if (note != null) Muted(note, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, Backlit.body)
    }
    QuietButton(tr("Use a photo"), { photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.fillMaxWidth())
    if (game.coverFile != null || game.coverUrl != null) TextButton({ model.setCover(game.id, null, null); leave() }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(tr("Remove cover"), color = Backlit.colors.ink)
    }
}

@Composable
private fun CoverChoiceGrid(model: BacklitViewModel, game: Game, some: List<CoverChoice>, all: List<CoverChoice>, leave: () -> Unit) {
    if (some.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        some.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { choice ->
                    val using = if (choice.file != null) choice.file == game.coverFile else game.coverFile == null && choice.url == game.coverUrl
                    val shown = when {
                        choice.icon != null -> model.covers.art(game.copy(coverUrl = null, coverFile = null, iconFile = choice.icon))
                        choice.file != null -> model.covers.art(game.copy(coverFile = choice.file))
                        else -> artOf(game.title, choice.preview)
                    }
                    val caption = if (using) tr("In use") else choice.from.takeIf { it != GRID }
                    Column(
                        Modifier.weight(1f).clickable(onClickLabel = tr("Use this cover"), role = Role.Button) {
                            if (!using) model.setCover(game.id, if (choice.icon != null) null else choice.url ?: game.coverUrl, choice.file, choice.icon)
                            leave()
                        }.semantics(mergeDescendants = true) { contentDescription = tr("Cover {1} of {2}, from {3}", all.indexOf(choice) + 1, all.size, choice.from) },
                    ) {
                        Cover(
                            shown, game.title, 18.dp,
                            Modifier.fillMaxWidth().aspectRatio(2 / 3f)
                                .then(if (using) Modifier.border(2.dp, Backlit.colors.ink, RoundedCornerShape(18.dp)) else Modifier),
                        )
                        if (caption != null) Muted(caption, Modifier.padding(top = 4.dp), Backlit.meta, 1)
                    }
                }
                repeat(3 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}
