package app.backlit.ui

import androidx.compose.ui.graphics.Brush
import app.backlit.mark
import app.backlit.tr
import app.backlit.trn
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.key
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import app.backlit.social.tidy
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withTimeoutOrNull
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.*
import app.backlit.social.*
import coil3.compose.AsyncImage
import java.io.File
import java.time.Instant
import java.time.ZoneId

/** "2 h ago" for today, and the day for anything older. */
internal fun since(at: Long, now: Long = System.currentTimeMillis()): String {
    val minutes = ((now - at) / 60_000).toInt()
    if (minutes < 1) return tr("Just now")
    if (minutes < 60) return tr("{1} min ago", minutes)
    if (minutes < 12 * 60) return tr("{1} h ago", minutes / 60)
    return tr("{1} at {2}", day(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()), timeAt(at))
}

/** The time of day, the way the phone writes it. */
internal fun timeAt(at: Long): String = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalTime().format(java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT))

/** Someone's picture, or their letter on a colour that stays theirs. */
@Composable
internal fun Face(person: Person, size: Int, modifier: Modifier = Modifier) {
    Faces.of(person.icon)?.let { return FaceOf(it, size, modifier) }
    val tone = TONES[Math.floorMod(person.did.hashCode(), TONES.size)]
    Box(modifier.size(size.dp).clip(CircleShape).background(tone).clearAndSetSemantics {}, Alignment.Center) {
        Text(person.short.take(if (person.short.first().isHighSurrogate()) 2 else 1).uppercase(), color = Color(0xFFF3F4F6), style = if (size >= 64) Backlit.screenTitle else if (size >= 40) Backlit.item else Backlit.meta)
        if (person.avatar != null) AsyncImage(person.avatar, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
    }
}

private val TONES = listOf(0xFF4A5468, 0xFF5A4A60, 0xFF45594C, 0xFF5C5145, 0xFF5B5A43, 0xFF42566A, 0xFF654A4A).map { Color(it) }

/** The user's own games by title, to tell which of someone's they have and to show their own cover for it. */
internal class OwnGames(entries: List<GameEntry>) { private val all = entries.associateBy { core(it.game.title) }; fun find(title: String) = all[core(title)] }

@Composable
internal fun rememberMine(state: AppState): OwnGames = remember(state.entries) { OwnGames(state.entries) }

@Composable
private fun rememberFile(model: BacklitViewModel, name: String?, by: String, friends: Boolean): File? = produceState<File?>(null, name) { value = name?.let { model.social.picture(it, by, friends) } }.value

@Composable
internal fun artOf(model: BacklitViewModel, mine: OwnGames, title: String, cover: String?, post: Post): GameArt = artOf(model, mine, title, cover, post.by, post.friends)

@Composable
internal fun artOf(model: BacklitViewModel, mine: OwnGames, title: String, cover: String?, by: String, friends: Boolean = false): GameArt {
    val own = mine.find(title)?.let { model.covers.art(it.game) }
    val file = rememberFile(model, cover.takeIf { own == null }, by, friends)
    return remember(own, file, title) { SocialModel.artFor(title, own, file) }
}

/** The banner someone chose, or null until it has been fetched. */
@Composable
internal fun shownBanner(model: BacklitViewModel, banner: Listed, by: String): GameArt? = rememberFile(model, banner.cover, by, false)?.let { file -> remember(file, banner.spot) { GameArt(listOf(file), listOf(file), spot = banner.spot) } }

/** Shown once the sign-in has run out. Reading goes on without it. */
@Composable
internal fun Ended(model: BacklitViewModel, people: SocialState) = Slab(Modifier.fillMaxWidth()) {
    SectionTitle(tr("Your Bluesky sign-in has ended"))
    val copy by model.vault.collectAsStateWithLifecycle()
    Muted(tr("Sign in again to share, comment and follow."), Modifier.padding(top = 4.dp, bottom = if (copy.ended) 4.dp else 16.dp))
    if (copy.ended) Muted(tr("Until then, changes to your library are only on this phone."), Modifier.padding(bottom = 16.dp))
    MainButton(if (people.joining) tr("Opening Bluesky") else tr("Sign in again"), { model.social.join(people.me?.handle?.ifEmpty { null } ?: people.known.me) }, Modifier.fillMaxWidth(), !people.joining)
    people.joinProblem?.let { Muted(wordsFor(it), Modifier.padding(top = 12.dp)) }
}

internal fun wordsFor(problem: SignInProblem) = when (problem) {
    SignInProblem.NO_SUCH_HANDLE -> tr("No Bluesky account has this handle. It looks like name.bsky.social")
    SignInProblem.OFFLINE -> tr("Bluesky did not answer. Check your connection and try again")
    SignInProblem.REFUSED -> tr("Bluesky did not accept the sign-in. Try again in a moment")
    SignInProblem.CANCELLED -> tr("You turned the sign-in down on Bluesky")
    SignInProblem.STALE -> tr("The sign-in took too long. Start it again")
}

/** A name, and what whoever has it did. */
@Composable
internal fun named(name: String, did: String) = buildAnnotatedString { withStyle(SpanStyle(fontWeight = FontWeight(600))) { append(name) }; append(" "); append(did) }

/** Who made a game, under its title. */
@Composable
internal fun By(studio: String, modifier: Modifier = Modifier) {
    if (studio.isNotEmpty()) Text(buildAnnotatedString { withStyle(SpanStyle(color = Backlit.colors.muted)) { append(tr("by {1}", "\u0000").substringBefore("\u0000")) }; append(studio); withStyle(SpanStyle(color = Backlit.colors.muted)) { append(tr("by {1}", "\u0000").substringAfter("\u0000")) } }, modifier, style = Backlit.secondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

/** The frame of every post: who did what and when, then the post itself, and at the foot what others make of it. */
@Composable
internal fun PostFrame(
    model: BacklitViewModel, people: SocialState, post: Post, did: String, open: (String) -> Unit, underDay: Boolean = false,
    comment: () -> Unit = { open("post/${Uri.encode(post.uri)}?write=true") }, review: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit,
) {
    LaunchedEffect(post.uri) { delay(600); model.social.notice(post) }
    val by = people.person(post.by)
    val c = Backlit.colors
    val own = post.by == people.known.me
    val go = { open("post/${Uri.encode(post.uri)}") }
    Column(Modifier.fillMaxWidth().acrylic().clickable(onClickLabel = tr("Open the post"), role = Role.Button, onClick = go).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button, onClickLabel = tr("Open the page of {1}", by.short)) { open("person/${post.by}") }.heightIn(min = 48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Face(by, 40)
                Column {
                    Text(named(by.short, did), style = Backlit.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Muted(joinDetails(if (underDay) timeAt(post.at) else since(post.at), tr("friends only").takeIf { post.friends }, tr("also on Bluesky").takeIf { own && post.bluesky != null }, tr("edited").takeIf { post.edited }), style = Backlit.meta)
                }
            }
            Box(Modifier.offset(x = 12.dp)) { PersonMenu(model, people, by, post, review) {} }
        }
        Column(Modifier.fillMaxWidth().padding(top = 12.dp), content = content)
        Marks(model, people, post, true, comment = comment)
        // What is said below a review can give away what the review hides.
        if (!post.spoilers) people.replies(post.uri).firstOrNull()?.let { first ->
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClickLabel = tr("Open the comments"), onClick = go), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Face(people.person(first.by), 32)
                Text(buildAnnotatedString { withStyle(SpanStyle(color = c.ink, fontWeight = Backlit.nav.fontWeight)) { append(if (first.by == people.known.me) tr("You") else people.person(first.by).short) }; append(" "); append(first.text) }, color = c.muted, style = Backlit.secondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** One share as a small post: the game with who made it, what was said about it, and the shelf it stands on here. */
@Composable
internal fun PostCard(
    model: BacklitViewModel, people: SocialState, mine: OwnGames, post: Post, open: (String) -> Unit, underDay: Boolean = false,
    comment: () -> Unit = { open("post/${Uri.encode(post.uri)}?write=true") },
) = PostFrame(model, people, post, post.did, open, underDay, comment, reviewOf(mine, post, open)) {
    if (post.kind == Kind.LIST) ListCard(model, mine, post)
    else if (post.kind == Kind.GOAL) GoalCard(post)
    else if (post.kind == Kind.YEAR) YearCard(model, mine, post)
    else if (post.kind == Kind.VOTE) { Text(post.title, Modifier.padding(bottom = 12.dp), style = Backlit.section); Ballot(model, people, mine, post, open, covers = true) }
    else {
        val own = mine.find(post.title)?.game
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
            Cover(artOf(model, mine, post.title, post.cover, post), post.title, 12.dp, Modifier.width(96.dp).aspectRatio(2 / 3f), small = true)
            Column(Modifier.weight(1f)) {
                Text(post.title, style = Backlit.section, maxLines = 3, overflow = TextOverflow.Ellipsis)
                By(post.studio.ifEmpty { own?.studio.orEmpty() }, Modifier.padding(top = 4.dp))
                post.tenths?.let { ScoreBlocks(it, Modifier.padding(top = 12.dp).widthIn(max = 168.dp).height(8.dp).clearAndSetSemantics {}) }
                if (post.progress != null) Progress(post)
                else joinDetails(post.platform, post.minutes?.let(::hours)).takeIf { it.isNotEmpty() }?.let { Muted(it, Modifier.padding(top = 8.dp)) }
                Spacer(Modifier.height(4.dp))
                Standing(model, people, own, post, open)
            }
        }
        Words(model, post)
    }
}

/** The shelf a posted game stands on here, or the way onto one. */
@Composable
private fun Standing(model: BacklitViewModel, people: SocialState, own: Game?, post: Post, open: (String) -> Unit) {
    if (own != null) Pill(own.shelf.label, { open("game/${own.id}?from=shelf") }, icon = Icons.Next, does = tr("Open your copy"))
    else if (post.by != people.known.me) Pill(tr("Want to play"), { model.add(wanted(post), "", 0) { } }, icon = Icons.Add, does = tr("Add to your backlog"))
}

/** What a rating says is the review on the game's own page, so that is where it is changed. */
internal fun reviewOf(mine: OwnGames, post: Post, open: (String) -> Unit): (() -> Unit)? = if (!post.rating) null else mine.find(post.title)?.let { entry -> { open("review/${entry.game.id}") } }

/** The heart and the comments of a share. */
@Composable
internal fun Marks(model: BacklitViewModel, people: SocialState, post: Post, talks: Boolean, bare: Boolean = false, comment: () -> Unit) {
    val liked = people.liked(post.uri)
    val hearts = people.hearts(post.uri)
    val replies = people.replies(post.uri).size
    Row(Modifier.padding(top = 4.dp).offset(x = (-12).dp), verticalAlignment = Alignment.CenterVertically) {
        // A vote is what a like would be there.
        if (post.kind != Kind.VOTE && post.kind != Kind.ALONG) Count(hearts, if (liked) tr("Take back your like") else tr("Like"), trn(hearts, "1 like", "{n} likes"), people.signedIn, { model.social.like(post, !liked) }, bare) { HeartMark(liked) }
        Count(replies, tr("Comment"), trn(replies, "1 comment", "{n} comments"), talks, comment, bare) { Icon(Icons.Talk, null, Modifier.size(22.dp)) }
        if (!bare && post.kind == Kind.LIST && people.joined && post.by != people.known.me) people.saved(post.uri).let { saved -> Mark(if (saved) tr("Do not save this list") else tr("Save this list"), if (saved) tr("Saved") else tr("Not saved"), true, { model.social.save(post, !saved) }, { Icon(if (saved) Icons.SaveFull else Icons.Save, null, Modifier.size(22.dp)) }) { Text(if (saved) tr("Saved") else tr("Save"), style = Backlit.secondary, maxLines = 1) } }
    }
}

@Composable
internal fun Words(model: BacklitViewModel, post: Post, whole: Boolean = false, above: androidx.compose.ui.unit.Dp = 12.dp) {
    if (post.words.isEmpty() && post.shot == null) return
    var shown by rememberSaveable(post.uri) { mutableStateOf(!post.spoilers) }
    if (!shown) return Pill(if (post.words.isEmpty()) tr("Show the screenshot, it has spoilers") else tr("Show the review, it has spoilers"), { shown = true }, Modifier.padding(top = above))
    if (post.words.isNotEmpty()) Text(post.words, Modifier.padding(top = above), style = if (whole) Backlit.writing else Backlit.body, maxLines = if (whole) Int.MAX_VALUE else 5, overflow = TextOverflow.Ellipsis)
    post.shot?.let { Taken(model, post, it, Modifier.padding(top = above)) }
}

/** The screenshot that goes with a post. Its place is kept while it is fetched, and a tap shows it whole. */
@Composable
private fun Taken(model: BacklitViewModel, post: Post, shot: Shot, modifier: Modifier) {
    val file = rememberFile(model, shot.name, post.by, post.friends)
    var open by rememberSaveable { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Box(modifier.heightIn(max = 320.dp).aspectRatio(shot.shape).clip(shape).background(Backlit.colors.sheet).then(if (file == null) Modifier else Modifier.clickable(onClickLabel = tr("Enlarge"), role = Role.Button) { open = true })) {
        if (file != null) coil3.compose.AsyncImage(file, tr("Screenshot from {1}", post.title), Modifier.matchParentSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
    }
    if (open && file != null) Screenshots(listOf("file://${file.path}"), 0) { open = false }
}

/** A mark with its name, or with how many there are of it. The line rolls the way it went. */
@Composable
private fun Count(count: Int, does: String, said: String, enabled: Boolean, act: () -> Unit, bare: Boolean = false, mark: @Composable () -> Unit) = Mark(does, said, enabled, act, mark) {
    AnimatedContent(count, label = "count", transitionSpec = {
        val way = if (targetState > initialState) 1 else -1
        (slideInVertically(Springs.slide) { it / 2 * way } + fadeIn(tween(160))) togetherWith (slideOutVertically(Springs.slide) { -it / 2 * way } + fadeOut(tween(120))) using SizeTransform(clip = false)
    }) { if (!bare || it > 0) Text(if (bare) "$it" else if (it > 0) said else does.takeIf { d -> d == tr("Comment") } ?: tr("Like"), style = Backlit.secondary.copy(fontFeatureSettings = "tnum"), maxLines = 1) }
}

/** One thing to do at the foot of a post. */
@Composable
private fun Mark(does: String, said: String, enabled: Boolean, act: () -> Unit, mark: @Composable () -> Unit, words: @Composable () -> Unit) = Row(
    Modifier.clip(RoundedCornerShape(24.dp)).clickable(enabled = enabled, onClickLabel = does, role = Role.Button, onClick = act).heightIn(min = 48.dp).widthIn(min = 56.dp).padding(horizontal = 12.dp).semantics(mergeDescendants = true) { contentDescription = does; stateDescription = said },
    Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) {
    mark()
    Box(Modifier.clearAndSetSemantics {}) { words() }
}

/** How long a like is on the move, in milliseconds. */
private const val LIKING = 950f

private fun part(at: Float, from: Float, length: Float) = ((at - from) / length).coerceIn(0f, 1f)
private fun slowing(x: Float) = 1f - (1f - x) * (1f - x)
/** Shoots past its end and comes back. */
private fun springing(x: Float): Float { val left = x - 1f; return left * left * (5f * left + 4f) + 1f }

/**
 * A like in three beats: the outline gives way to a disc, the disc opens into a ring that thins out to nothing, and the full heart springs up inside it
 * while seven pairs of sparks fly off. The timing follows the open LikeButton for Android, which took it from Twitter's heart. Taking a like back only shrinks for a moment.
 */
@Composable
private fun HeartMark(liked: Boolean, wide: androidx.compose.ui.unit.Dp = 22.dp) {
    val haptics = LocalHapticFeedback.current
    val size = remember { Animatable(1f) }
    val at = remember { Animatable(LIKING) }
    // Not for a heart that was there already when the card came up.
    var before by remember { mutableStateOf(liked) }
    LaunchedEffect(liked) {
        if (liked == before) return@LaunchedEffect
        before = liked
        haptics.performHapticFeedback(if (liked) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
        if (liked) { size.snapTo(1f); at.snapTo(0f); at.animateTo(LIKING, tween(LIKING.toInt(), easing = LinearEasing)) }
        else { at.snapTo(LIKING); size.snapTo(.8f); size.animateTo(1f, spring(.7f, 520f)) }
    }
    val rose = Backlit.colors.rose
    val sparks = remember(rose) { listOf(rose, lerp(rose, Color(0xFFFFB07C), .7f), lerp(rose, Color.White, .45f), lerp(rose, Color(0xFFC79BFF), .6f)) }
    // Only the moment where the outline gives way is a new composition. All the rest is drawn.
    val leaving by remember { derivedStateOf { at.value < 90f } }
    Box(
        Modifier.size(wide).drawBehind {
            val now = at.value
            if (now >= LIKING) return@drawBehind
            val full = wide.toPx() * .82f
            val outer = full * (.1f + .9f * slowing(part(now, 0f, 250f)))
            val inner = full * slowing(part(now, 180f, 240f))
            if (outer > inner) drawCircle(lerp(rose, sparks[3], part(now, 60f, 260f)), (outer + inner) / 2, style = Stroke(outer - inner))
            val fly = part(now, 50f, 900f).let { if (it < .5f) 2 * it * it else 1 - 2 * (1 - it) * (1 - it) }
            if (fly <= 0f) return@drawBehind
            val fade = 1f - part(fly, .6f, .4f)
            val out = wide.toPx() * if (fly < .3f) fly / .3f * .8f else .8f + .2f * part(fly, .3f, .7f)
            val close = wide.toPx() * .77f * part(fly, 0f, .3f)
            val dot = 2.dp.toPx()
            repeat(7) { i ->
                val angle = i * 360f / 7 * PI.toFloat() / 180f
                fun spark(turn: Float, far: Float, wide: Float, color: Color) { if (wide > 0f) drawCircle(color.copy(alpha = fade), wide, center + Offset(cos(turn) * far, sin(turn) * far)) }
                spark(angle, out, dot * (1f - part(fly, .7f, .3f)), sparks[i % sparks.size])
                spark(angle - .18f, close, dot * .8f * if (fly < .2f) 1f else if (fly < .5f) 1f - .7f * part(fly, .2f, .3f) else .3f * (1f - part(fly, .5f, .5f)), sparks[(i + 1) % sparks.size])
            }
        }.graphicsLayer {
            val now = at.value
            val s = if (now >= LIKING) size.value else if (now < 90f) 1f - now / 90f else if (now < 250f) 0f else springing(part(now, 250f, 350f)) * .8f + .2f
            scaleX = s; scaleY = s
        },
        Alignment.Center,
    ) { val filled = liked && !leaving; Icon(if (filled) Icons.HeartFull else Icons.Heart, null, Modifier.fillMaxSize(), tint = if (filled) rose else Backlit.colors.ink) }
}

@Composable
private fun ListCard(model: BacklitViewModel, mine: OwnGames, post: Post) = Column(Modifier.fillMaxWidth()) {
    Text(post.title, style = Backlit.section, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Muted(gameCount(post.size), Modifier.padding(top = 4.dp))
    post.games.take(SocialModel.COVERED).let { row ->
        Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp)) {
            row.forEach { game ->
                Box(Modifier.weight(1f).semantics { contentDescription = game.title }) { Cover(artOf(model, mine, game.title, game.cover, post), game.title, 12.dp, Modifier.fillMaxWidth().aspectRatio(2 / 3f), titled = true, badge = game.tenths?.let(::score)) }
            }
            repeat(SocialModel.COVERED - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** A comment on its way to Bluesky. */
private class Leaving(val words: String, val at: Long, val to: Reply?)

/** One share with everything said about it. With [write] the keyboard is up at once. */
@Composable
fun PostScreen(model: BacklitViewModel, state: AppState, uri: String, write: Boolean, open: (String) -> Unit, back: () -> Unit) {
    val people by model.social.state.collectAsStateWithLifecycle()
    val post = people.post(uri)
    // Known before it is gone means it was deleted. One that was never here is fetched first, for a link leads anywhere.
    var had by rememberSaveable { mutableStateOf(false) }
    var gone by remember { mutableStateOf(false) }
    LaunchedEffect(post == null) { if (post != null) { had = true; model.social.open(post) } else if (had || !model.social.find(uri)) gone = true }
    if (gone) LaunchedEffect(Unit) { back() }
    if (post == null) {
        Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
            Ground()
            Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().systemBarsPadding().padding(horizontal = 20.dp)) { PageHeader("", back); Muted(tr("Getting the post"), Modifier.padding(top = 16.dp), Backlit.body) }
        }
        return
    }
    val mine = rememberMine(state)
    val by = people.person(post.by)
    // Going back to look something up is no reason to start over.
    var text by rememberSaveable { mutableStateOf(model.social.unsent[uri].orEmpty()) }
    LaunchedEffect(text) { if (text.isBlank()) model.social.unsent -= uri else model.social.unsent[uri] = text }
    var leaving by remember { mutableStateOf<Leaving?>(null) }
    val field = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scroll = rememberScrollState()
    var asked by rememberSaveable { mutableStateOf(!write) }
    LaunchedEffect(Unit) { if (!asked && people.signedIn) { asked = true; delay(320); field.requestFocus(); keyboard?.show() } }

    val replies = people.replies(uri)
    // It stands in the list at once, and gives its place to the real one when that has arrived.
    val waiting = leaving?.takeIf { l -> replies.none { it.by == people.known.me && it.text == l.words && it.at >= l.at } }
    // The comment being answered.
    var toward by rememberSaveable { mutableStateOf("") }
    val answered = replies.find { it.uri == toward }
    LaunchedEffect(waiting == null) { if (waiting == null) leaving = null }
    LaunchedEffect(leaving) { if (leaving != null && leaving?.to == null) withTimeoutOrNull(900) { snapshotFlow { scroll.maxValue }.collectLatest { scroll.animateScrollTo(it, tween(300, easing = EnterEasing)) } } }
    fun send() {
        val words = tidy(text, MOST_REPLY, lines = true)
        if (words.isEmpty() || leaving != null) return
        var arrived = false
        leaving = Leaving(words, System.currentTimeMillis() - 1_000, answered)
        text = ""; toward = ""
        focus.clearFocus(); keyboard?.hide()
        // What could not be sent comes back into the field.
        model.social.reply(post, words, answered) { arrived = true }.invokeOnCompletion { if (!arrived) { leaving = null; if (text.isBlank()) { text = words; toward = answered?.uri.orEmpty() } } }
    }
    val game = post.ofGame
    val vote = post.kind == Kind.VOTE
    val year = post.kind == Kind.YEAR
    val list = post.kind == Kind.LIST || year
    val lead = if (game) post.title to post.cover else post.games.firstOrNull()?.let { it.title to it.cover }
    val art = lead?.let { (title, cover) -> artOf(model, mine, title, cover, post) }
    val own = if (game) mine.find(post.title)?.game else null
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Ground()
        Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.weight(1f).fillMaxWidth().fadesFoot(.6f to 0f) { 24.dp.toPx() }.underTop(scroll).verticalScroll(scroll).padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                // A list has its own covers on top, and no picture that only stands for one of its games.
                if ((list || vote) && post.games.isNotEmpty()) Fan(post.games.take(4).map { artOf(model, mine, it.title, it.cover, post) to it.title }, Modifier.statusBarsPadding().padding(top = 72.dp))
                ArtHead(art.takeIf { !list && !vote }, 216.dp, if ((list || vote) && post.games.isNotEmpty()) 24.dp else 72.dp) {
                    if (list || vote) PageTitle(post.title)
                    if (game) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.Bottom) {
                        GameTitle(post.title, listOf(44, 36, 30, 24), Modifier.weight(1f))
                        post.tenths?.let { Text(score(it), Modifier.semantics { contentDescription = tr("{1} out of 10", score(it)) }, style = Backlit.numeral(56), maxLines = 1) }
                    }
                    if (game) By(post.studio.ifEmpty { own?.studio.orEmpty() }, Modifier.padding(top = 4.dp))
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button, onClickLabel = tr("Open the page of {1}", by.short)) { open("person/${post.by}") }.heightIn(min = 48.dp),
                        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                    ) {
                        Face(by, 40)
                        Column {
                            Text(named(by.short, post.did), style = Backlit.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Muted(joinDetails(yearFacts(post).takeIf { year }, post.minutes?.takeIf { game && post.progress == null }?.let(::hours), post.platform.takeIf { game }, (gameCount(post.size) + if (post.by == people.known.me) "" else played(mine, post.games).let { if (it == 0) "" else ", " + tr("you have played {1}", it) }).takeIf { list && !year }, since(post.at), tr("friends only").takeIf { post.friends }, tr("also on Bluesky").takeIf { post.by == people.known.me && post.bluesky != null }, tr("edited").takeIf { post.edited }), style = Backlit.meta)
                        }
                    }
                }
                Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 20.dp)) {
                if (game) Progress(post)
                Words(model, post, whole = true, above = 16.dp)
                if (vote) Ballot(model, people, mine, post, open, Modifier.padding(top = 16.dp), covers = true)
                if (post.kind == Kind.ALONG) Along(model, people, post, open, whole = true)
                if (post.kind == Kind.GOAL) Column(Modifier.padding(top = 12.dp)) { GoalCard(post) }
                if (game) Box(Modifier.padding(top = 8.dp)) { Standing(model, people, own, post, open) }
                Marks(model, people, post, people.signedIn) { field.requestFocus(); keyboard?.show() }
                if (list) ListRows(model, mine, post, open)
                HorizontalDivider(Modifier.padding(top = 8.dp, bottom = 16.dp), color = Backlit.colors.line)
                val going = @Composable { l: Leaving ->
                    key(l) {
                        val there = remember { MutableTransitionState(false).apply { targetState = true } }
                        AnimatedVisibility(there, enter = expandVertically(Springs.fold) + fadeIn(tween(220))) { Comment(people, people.known.me!!, l.words, tr("Sending"), null) }
                    }
                }
                val answer = { to: Reply -> toward = to.uri; field.requestFocus(); keyboard?.show(); Unit }
                Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                    threads(replies).forEach { (head, under) ->
                        key(head.uri) {
                            ReplyRow(model, people, head, open, answer)
                            Column(Modifier.padding(start = 36.dp), Arrangement.spacedBy(8.dp)) {
                                under.forEach { key(it.uri) { ReplyRow(model, people, it, open, answer) } }
                                waiting?.takeIf { l -> l.to != null && (l.to.uri == head.uri || under.any { it.uri == l.to.uri }) }?.let { going(it) }
                            }
                        }
                    }
                    waiting?.takeIf { it.to == null }?.let { going(it) }
                }
                }
            }
            Column(Modifier.widthIn(max = 600.dp)) {
            if (people.signedIn && answered != null) Row(Modifier.fillMaxWidth().padding(start = 72.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Muted(tr("Replying to {1}", if (answered.by == people.known.me) tr("yourself") else people.person(answered.by).short), Modifier.weight(1f), maxLines = 1)
                IconAction(Icons.Close, tr("Comment on the post instead"), { toward = "" })
            }
            if (people.signedIn) Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                people.me?.let { Face(it, 40) }
                OutlinedTextField(
                    text, { text = it.take(MOST_REPLY) }, Modifier.weight(1f).focusRequester(field), placeholder = { Text(if (answered != null) tr("Add reply...") else tr("Add comment...")) }, maxLines = 5, shape = RoundedCornerShape(28.dp), textStyle = Backlit.body,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    trailingIcon = {
                        AnimatedVisibility(text.isNotBlank(), enter = scaleIn(Springs.settle, .6f) + fadeIn(tween(120)), exit = scaleOut(tween(120), .6f) + fadeOut(tween(120))) {
                            IconButton(::send, Modifier.padding(end = 4.dp).size(48.dp), leaving == null) {
                                Box(Modifier.size(40.dp).clip(CircleShape).background(Backlit.colors.main), Alignment.Center) { Icon(Icons.Send, tr("Send comment"), Modifier.size(20.dp), tint = Backlit.colors.onMain) }
                            }
                        }
                    },
                )
            }
            }
        }
        FloatingTop {
            RoundAction(Icons.Back, tr("Back"), back, onArt = game && art != null)
            PersonMenu(model, people, by, post, reviewOf(mine, post, open), onArt = game && art != null, gone = back)
        }
    }
}

@Composable
private fun Comment(people: SocialState, who: String, words: String, time: String, meet: (() -> Unit)?, under: @Composable () -> Unit = {}, does: @Composable () -> Unit = {}) {
    val by = people.person(who)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(48.dp).clip(CircleShape).then(if (meet == null) Modifier else Modifier.clickable(role = Role.Button, onClick = meet).semantics { contentDescription = tr("Open the page of {1}", by.short) }), Alignment.Center) { Face(by, 40) }
        Column(Modifier.weight(1f).padding(top = 4.dp)) {
            Text(buildAnnotatedString { withStyle(SpanStyle(fontWeight = Backlit.nav.fontWeight)) { append(if (who == people.known.me) tr("You") else by.short) }; withStyle(SpanStyle(color = Backlit.colors.muted)) { append("  $time") } }, style = Backlit.secondary)
            Text(words, style = Backlit.body)
            under()
        }
        does()
    }
}

@Composable
private fun ReplyRow(model: BacklitViewModel, people: SocialState, reply: Reply, open: (String) -> Unit, answer: (Reply) -> Unit) {
    var asking by rememberSaveable(reply.uri) { mutableStateOf(false) }
    Comment(people, reply.by, reply.text, since(reply.at), { open("person/${reply.by}") }, {
        Row(Modifier.offset(x = (-12).dp), verticalAlignment = Alignment.CenterVertically) {
            if (people.signedIn) Text(
                tr("Reply"), Modifier.clip(RoundedCornerShape(24.dp)).clickable(role = Role.Button) { answer(reply) }.heightIn(min = 48.dp).padding(horizontal = 12.dp).wrapContentHeight(), Backlit.colors.muted, style = Backlit.secondary,
            )
            if (reply.by == people.known.me) IconAction(Icons.Close, tr("Delete your comment"), { asking = true }, enabled = people.signedIn)
            else PersonMenu(model, people, people.person(reply.by), null) {}
        }
    }) {
        val liked = people.liked(reply.uri)
        val hearts = people.hearts(reply.uri)
        Count(hearts, if (liked) tr("Take back your like of this comment") else tr("Like this comment"), trn(hearts, "1 like", "{n} likes"), people.signedIn, { model.social.like(reply, !liked) }, bare = true) { Box(Modifier.size(18.dp), Alignment.Center) { HeartMark(liked, 18.dp) } }
    }
    if (asking) {
        val under = people.under(reply).size
        AskDelete(tr("Delete your comment?"), (if (under == 0) "" else trn(under, "The reply to it goes too.", "{n} replies to it go too.") + " ") + tr("This cannot be undone."), { asking = false }) { model.social.remove(reply) }
    }
}

/** Nothing others can see goes without a second tap. */
@Composable
private fun AskDelete(title: String, text: String, leave: () -> Unit, delete: () -> Unit) = AlertDialog(
    leave, title = { Text(title) }, text = { Text(text) },
    confirmButton = { TextButton({ leave(); delete() }) { Text(tr("Delete"), color = Backlit.colors.ink) } },
    dismissButton = { TextButton(leave) { Text(tr("Cancel"), color = Backlit.colors.ink) } },
)

@Composable
private fun DeletePost(model: BacklitViewModel, post: Post, leave: () -> Unit, gone: () -> Unit) =
    AskDelete(tr("Delete this post?"), (if (post.bluesky != null) tr("Its likes and comments go too, and so does the post on Bluesky.") else tr("Its likes and comments go too.")) + " " + tr("This cannot be undone."), leave) { model.social.remove(post, gone) }

/** What can be done about someone or their share: take it back when it is the user's own, or else report and block. */
@Composable
internal fun PersonMenu(model: BacklitViewModel, people: SocialState, person: Person, post: Post?, review: (() -> Unit)? = null, onArt: Boolean = false, gone: () -> Unit) {
    var more by remember { mutableStateOf(false) }
    var reporting by rememberSaveable { mutableStateOf(false) }
    var asking by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    val uris = androidx.compose.ui.platform.LocalUriHandler.current
    Box {
        if (onArt) RoundAction(Icons.More, tr("More options"), { more = true }, onArt = true) else IconAction(Icons.More, tr("More options"), { more = true })
        DropdownMenu(more, { more = false }) {
            val own = person.did == people.known.me
            if (own && post != null && review != null) DropdownMenuItem({ Text(tr("Edit your review")) }, { more = false; review() })
            else if (own && post != null && !post.rating && post.kind != Kind.GOAL && post.kind != Kind.VOTE && post.kind != Kind.YEAR && post.kind != Kind.ALONG) DropdownMenuItem({ Text(tr("Edit post")) }, { more = false; editing = true }, enabled = people.signedIn)
            (if (post != null) model.social.linkTo(post) else model.social.linkTo(person))?.let { link -> DropdownMenuItem({ Text(tr("Send a link")) }, { more = false; model.social.send(link) }) }
            if (own && post != null) DropdownMenuItem({ Text(if (post.bluesky != null) tr("Delete here and on Bluesky") else tr("Delete post")) }, { more = false; asking = true }, enabled = people.signedIn)
            if (person.handle.isNotEmpty() && post == null) DropdownMenuItem({ Text(if (own) tr("Edit name and picture on Bluesky") else tr("Open on Bluesky")) }, { more = false; uris.openUri("https://bsky.app/profile/${person.handle}") })
            if (!own) {
                if (people.joined && post?.ofGame == true) (post.about in people.known.mutedGames).let { muted -> DropdownMenuItem({ Text(if (muted) tr("Unmute {1}", post.title) else tr("Mute posts about {1}", post.title)) }, { more = false; if (muted) model.social.unmuteGame(post.title) else model.social.muteGame(post.title) }) }
                if (people.joined) (person.did in people.known.muted).let { muted -> DropdownMenuItem({ Text(if (muted) tr("Unmute {1}", person.short) else tr("Mute {1}", person.short)) }, { more = false; if (muted) model.social.unmute(person.did) else model.social.mute(person) }) }
                DropdownMenuItem({ Text(tr("Report")) }, { more = false; reporting = true }, enabled = people.signedIn)
                if (person.did in people.known.blocked) DropdownMenuItem({ Text(tr("Unblock {1}", person.short)) }, { more = false; model.social.unblock(person.did) })
                else DropdownMenuItem({ Text(tr("Block {1}", person.short)) }, { more = false; model.social.block(person); gone() })
            }
        }
    }
    if (editing && post != null) SheetFrame({ editing = false }) { leave -> EditPost(model, post, leave) }
    if (asking && post != null) DeletePost(model, post, { asking = false }, gone)
    if (reporting) SheetFrame({ reporting = false }) { leave ->
        var reason by rememberSaveable { mutableStateOf<Reason?>(null) }
        var words by rememberSaveable { mutableStateOf("") }
        Text(if (post == null) tr("Report {1}", person.short) else tr("Report this post"), style = Backlit.currentTitle)
        Muted(tr("This goes to Bluesky\u2019s moderators with your handle. {1} is not told.", person.short))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Reason.entries.forEach { Chip(reason == it, { reason = it }, it.label, role = Role.RadioButton) } }
        OutlinedTextField(words, { words = it.take(1000) }, Modifier.fillMaxWidth(), label = { Text(tr("Details (optional)")) }, shape = RoundedCornerShape(20.dp), textStyle = Backlit.body, maxLines = 5)
        MainButton(tr("Send report"), { reason?.let { model.social.report(person, it, words, post) }; leave() }, Modifier.fillMaxWidth(), reason != null)
    }
}

/** The words of a post, changed where it stands. */
@Composable
private fun EditPost(model: BacklitViewModel, post: Post, leave: () -> Unit) {
    var words by rememberSaveable { mutableStateOf(post.words) }
    var spoilers by rememberSaveable { mutableStateOf(post.spoilers) }
    var busy by remember { mutableStateOf(false) }
    Text(tr("Edit post"), style = Backlit.currentTitle)
    Muted(if (post.bluesky != null) tr("{1}. The copy on Bluesky stays as it was.", post.title) else post.title)
    OutlinedTextField(
        words, { words = it.take(MOST_WORDS) }, Modifier.fillMaxWidth(), label = { Text(tr("Your words")) }, shape = RoundedCornerShape(20.dp), textStyle = Backlit.body, minLines = 3, maxLines = 10,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    )
    if (words.isNotBlank() || post.shot != null) SwitchRow(tr("Has spoilers"), spoilers, { spoilers = it }, under = tr("Hidden until someone taps it"))
    val same = words.trim() == post.words && (spoilers == post.spoilers || words.isBlank() && post.shot == null)
    MainButton(if (busy) tr("Saving") else tr("Save changes"), { busy = true; model.social.edit(post, words, spoilers, leave).invokeOnCompletion { busy = false } }, Modifier.fillMaxWidth(), !same && !busy)
}
