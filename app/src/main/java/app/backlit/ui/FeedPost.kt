package app.backlit.ui

import androidx.compose.runtime.saveable.rememberSaveable
import app.backlit.data.MadeArt
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import app.backlit.BacklitViewModel
import app.backlit.data.Game
import app.backlit.data.GameArt
import app.backlit.data.Shelf
import app.backlit.social.*
import app.backlit.tr
import app.backlit.trn
import kotlinx.coroutines.delay

/** The title of a page that begins with it: large and light. */
@Composable
internal fun PageTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.semantics { heading() }, style = Backlit.screenTitle.copy(fontSize = 36.sp, lineHeight = 42.sp, fontWeight = FontWeight(300)), maxLines = 3, overflow = TextOverflow.Ellipsis)

/**
 * A game's wide picture with words under it. The picture runs out into its own colors, so the card belongs to the game all the way down.
 * [scenes] are the wide pictures, best first, or null while they are being looked up. One that is tall after all is shown whole.
 */
@Composable
internal fun ArtCard(art: GameArt, scenes: List<Any>?, modifier: Modifier = Modifier, words: @Composable ColumnScope.() -> Unit) = Box(modifier.fillMaxWidth().clip(RoundedCornerShape(CARD)).background(Shade)) {
    val hues = rememberHues(art)
    if (hues != null) Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(Color(hues.first), Color(hues.second)))).background(Shade.copy(alpha = .72f)))
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().aspectRatio(16 / 9f)) {
            if (scenes != null) {
                val showing = rememberShowing(remember(scenes) { scenes.map { if (it is MadeArt) it.copy(use = MadeArt.Use.WIDE) else it } })
                var tall by remember(showing.picture) { mutableStateOf(false) }
                Picture(
                    showing,
                    Modifier.fillMaxSize().then(if (tall) Modifier.padding(top = 16.dp, bottom = 4.dp).wrapContentWidth().aspectRatio(2 / 3f).clip(RoundedCornerShape(12.dp)) else Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                        drawContent()
                        drawRect(Brush.verticalGradient(.62f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                    }),
                    1080,
                ) { size -> tall = size.height > size.width }
            }
        }
        OnArt { Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 4.dp), content = words) }
    }
}

/**
 * The box art of the game a post is about. For one the user does not have, Steam is asked for it. When that takes longer than a moment, the
 * picture that came with the post stands in until it is there. Null before either.
 */
@Composable
private fun boxOf(model: BacklitViewModel, own: Boolean, art: GameArt, steam: Long?): GameArt? {
    if (own || steam == null) return art
    val told by produceState(model.boxKnown(steam), steam) { if (value == null) value = model.box(steam) }
    val waited by produceState(false, steam) { delay(500); value = true }
    val box = told
    return remember(box, waited, art) { if (box == null) art.takeIf { waited } else if (box.isEmpty()) art else art.copy(covers = listOf(box) + art.covers) }
}

/** What someone did. The game stands below it by name. */
private fun didIt(post: Post): String = when {
    !post.ofGame || post.kind == Kind.ALONG -> post.did
    post.rating && post.before != null && post.tenths != null && post.before != post.tenths -> tr("changed the score from {1}", score(post.before))
    post.rating && post.tenths != null -> tr("rated")
    post.rating -> tr("reviewed")
    post.kind == Kind.FINISHED -> tr("finished")
    post.kind == Kind.STARTED -> tr("is playing")
    post.kind == Kind.DROPPED -> tr("dropped")
    post.kind == Kind.WISHED -> tr("wants to get")
    else -> tr("wants to play")
}

/** One post in the feed: the game's box fills its left side from top to bottom, and what was said stands beside it. */
@Composable
internal fun FeedPost(model: BacklitViewModel, people: SocialState, mine: OwnGames, post: Post, open: (String) -> Unit) {
    val many = !post.ofGame
    val vote = post.kind == Kind.VOTE
    val lead = post.games.firstOrNull().takeIf { many }
    if (many && lead == null) return PostCard(model, people, mine, post, open)
    val list = post.kind == Kind.LIST
    val year = post.kind == Kind.YEAR
    val own = if (many) null else mine.find(post.title)?.game
    val art = artOf(model, mine, lead?.title ?: post.title, if (many) lead?.cover else post.cover, post)
    Boxed(
        model, people, post, didIt(post), art, open, review = reviewOf(mine, post, open),
        side = {
            if (vote || (list || year) && post.games.size > 3) Four(post.games.map { artOf(model, mine, it.title, it.cover, post) to it.title }, it)
            else boxOf(model, many || own != null, art, post.steam)?.let { box -> Cover(box, lead?.title ?: post.title, 0.dp, it) }
        },
        // What to do with the game itself stands on its box.
        act = { at ->
            if (list) { if (people.joined) people.saved(post.uri).let { saved -> RoundAction(if (saved) Icons.SaveFull else Icons.Save, if (saved) tr("Do not save this list") else tr("Save this list"), { model.social.save(post, !saved) }, at, onArt = true) } }
            else if (!many && own == null) RoundAction(Icons.Add, tr("Add {1} to your backlog", post.title), { model.add(wanted(post), "", 0) { } }, at, onArt = true)
        },
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(post.title, style = Backlit.section, maxLines = 3, overflow = TextOverflow.Ellipsis)
                // The first studio of several is enough here. The post's own page has them all.
                (if (vote) null else if (year) yearFacts(post) else if (list) gameCount(post.size) else if (many) tr("Most liked: {1}", joinDetails(lead!!.title, lead.tenths?.let(::score))) else post.studio.substringBefore(',')?.trim()?.takeIf { it.isNotEmpty() }?.let { tr("by {1}", it) })?.let { Muted(it, style = Backlit.meta, maxLines = 2) }
            }
            if (!list) post.tenths?.let { Scored(it, 40) }
        }
        if (vote) Ballot(model, people, mine, post, open, Modifier.padding(top = 12.dp))
        if (post.kind == Kind.ALONG) Along(model, people, post, open)
        if (post.progress != null) Progress(post)
        else if (year) Muted(post.games.joinToString(", ") { it.title }, Modifier.padding(top = 8.dp), Backlit.meta, 3)
        else if (!list) joinDetails(post.platform.takeIf { !post.rating }, post.minutes?.takeIf { !post.rating }?.let(::hours)).takeIf { it.isNotEmpty() }?.let { Muted(it, Modifier.padding(top = 8.dp), Backlit.meta) }
        Words(model, post, above = 8.dp)
    }
}

/** Ratings given in one go, as one post. Each title opens its own, and the heart is for the newest. */
@Composable
internal fun RatedPost(model: BacklitViewModel, people: SocialState, mine: OwnGames, posts: List<Post>, open: (String) -> Unit) {
    val first = posts.first()
    var all by rememberSaveable(first.uri) { mutableStateOf(false) }
    Boxed(model, people, first, trn(posts.size, "rated 1 game", "rated {n} games"), artOf(model, mine, first.title, first.cover, first), open, side = { Four(posts.map { artOf(model, mine, it.title, it.cover, it) to it.title }, it) }) {
        (if (all || posts.size <= RATED + 1) posts else posts.take(RATED)).forEach { post ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClickLabel = tr("Open the post")) { open(postPage(post)) }.heightIn(min = 48.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Text(post.title, Modifier.weight(1f), style = Backlit.item, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Scored(post.tenths!!, 24)
            }
        }
        if (!all && posts.size > RATED + 1) Pill(trn(posts.size - RATED, "And 1 more game", "And {n} more games"), { all = true }, Modifier.padding(top = 4.dp))
    }
}

/** How many of the games rated in one go are named before the rest is asked for. */
private const val RATED = 4

@Composable
private fun Scored(tenths: Int, size: Int) = Text(score(tenths), Modifier.semantics { contentDescription = tr("{1} out of 10", score(tenths)) }, style = Backlit.numeral(size), maxLines = 1)

/** The first four of several games. Of three, the last lies across, and two stand one above the other. */
@Composable
private fun Four(games: List<Pair<GameArt, String>>, modifier: Modifier) = Column(modifier) {
    games.take(4).chunked(if (games.size == 2) 1 else 2).forEach { two -> Row(Modifier.weight(1f)) { two.forEach { (art, title) -> Cover(art, title, 0.dp, Modifier.weight(1f).fillMaxHeight()) } } }
}

/** The shape of every post on Home: [side] fills the left, and the person, what they did and what others make of it stand beside it. [act] goes on the pictures. */
@Composable
private fun Boxed(
    model: BacklitViewModel, people: SocialState, post: Post, did: String, art: GameArt, open: (String) -> Unit, review: (() -> Unit)? = null,
    side: @Composable (Modifier) -> Unit, act: (@Composable (Modifier) -> Unit)? = null, words: @Composable ColumnScope.() -> Unit,
) {
    LaunchedEffect(post.uri) { delay(600); model.social.notice(post) }
    val by = people.person(post.by)
    val hues = rememberHues(art)
    BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(CARD)).background(Shade).clickable(onClickLabel = tr("Open the post"), role = Role.Button) { open("post/${Uri.encode(post.uri)}") }) {
        val wide = (maxWidth * .38f).coerceAtMost(160.dp)
        if (hues != null) Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(Color(hues.first), Color(hues.second)))).background(Shade.copy(alpha = .72f)))
        // As tall as the words beside it, and never less than the whole box.
        Box(Modifier.matchParentSize()) { side(Modifier.width(wide).fillMaxHeight()) }
        OnArt { Column(Modifier.fillMaxWidth().padding(start = wide).heightIn(min = wide * 1.5f).padding(start = 16.dp, end = 12.dp, top = 12.dp), Arrangement.SpaceBetween) {
            Column {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClickLabel = tr("Open the page of {1}", by.short)) { open("person/${post.by}") }.heightIn(min = 48.dp),
                    Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
                ) {
                    Face(by, 32)
                    Column {
                        Text(named(by.short, did), style = Backlit.secondary.copy(color = Backlit.colors.ink), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Muted(joinDetails(since(post.at), tr("friends only").takeIf { post.friends }, tr("also on Bluesky").takeIf { post.by == people.known.me && post.bluesky != null }, tr("edited").takeIf { post.edited }), style = Backlit.meta)
                    }
                }
                words()
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Marks(model, people, post, true, bare = true) { open("post/${Uri.encode(post.uri)}?write=true") } }
                Box(Modifier.offset(x = 8.dp)) { PersonMenu(model, people, by, post, review) {} }
            }
        } }
        if (act != null && post.by != people.known.me) Box(Modifier.matchParentSize()) { Box(Modifier.width(wide).align(Alignment.BottomStart).padding(8.dp)) { act(Modifier.align(Alignment.BottomEnd)) } }
    }
}

internal fun wanted(post: Post) = Game(title = post.title, year = post.year, priceId = post.steam, igdbId = post.igdb, rawgId = post.rawg, shelf = Shelf.BACKLOG)

/** The first covers of a list, held like a hand of cards. */
@Composable
internal fun Fan(cards: List<Pair<GameArt, String>>, modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(188.dp), Alignment.Center) {
    val middle = (cards.size - 1) / 2f
    cards.forEachIndexed { i, (art, title) ->
        val off = i - middle
        Cover(art, title, 12.dp, Modifier.offset(x = 72.dp * off, y = 6.dp * off * off).graphicsLayer { rotationZ = off * 6f; shadowElevation = 12.dp.toPx(); shape = RoundedCornerShape(12.dp); clip = true }.size(108.dp, 162.dp))
    }
}

/** A shared list as a page of its own: its covers, whose it is, and every game in the order they gave. */
@Composable
internal fun ListRows(model: BacklitViewModel, mine: OwnGames, post: Post, open: (String) -> Unit) = Column(Modifier.fillMaxWidth()) {
    post.games.forEachIndexed { i, game ->
        val here = mine.find(game.title)
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClickLabel = tr("Open game"), role = Role.Button) { open(gamePage(mine, game)) }.padding(vertical = 8.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Muted("${i + 1}", Modifier.widthIn(min = 20.dp))
            Cover(artOf(model, mine, game.title, game.cover, post), game.title, 8.dp, Modifier.width(56.dp).aspectRatio(2 / 3f), small = true)
            Column(Modifier.weight(1f)) {
                Text(game.title, style = Backlit.item, maxLines = 2, overflow = TextOverflow.Ellipsis)
                // What the user knows of it themselves says more than its year.
                (here?.game?.let { g -> g.tenths?.let { tr("You gave it {1}", score(it)) } ?: g.shelf.label } ?: game.year?.toString())?.let { Muted(it, Modifier.padding(top = 4.dp)) }
            }
            game.tenths?.let { Text(score(it), Modifier.semantics { contentDescription = tr("{1} out of 10", score(it)) }, style = Backlit.numeral(26), maxLines = 1) }
        }
    }
    if (post.size > post.games.size) Muted(trn(post.size - post.games.size, "And 1 more game", "And {n} more games"), Modifier.padding(top = 12.dp))
}

internal fun gamePage(mine: OwnGames, game: Listed) = mine.find(game.title)?.let { "game/${it.game.id}?from=shelf" } ?: "look/${Uri.encode(game.title)}?year=${game.year ?: 0}"

/** How many games of a list the user has played already. */
internal fun played(mine: OwnGames, games: List<Listed>) = games.count { g -> mine.find(g.title)?.game?.shelf.let { it != null && it != Shelf.BACKLOG && it != Shelf.WISHLIST } }
