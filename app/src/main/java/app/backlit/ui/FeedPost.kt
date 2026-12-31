package app.backlit.ui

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

/** The wide pictures of the game a post is about. For one the user does not have, Steam is asked where its picture is. */
@Composable
internal fun scenesOf(model: BacklitViewModel, own: Boolean, art: GameArt, steam: Long?): List<Any>? {
    if (own || steam == null) return art.scenes
    val told by produceState(model.wideKnown(steam), steam) { if (value == null) value = model.wide(steam) }
    return remember(told, art) { told?.let { listOf(it).filter(String::isNotEmpty) + art.scenes } }
}

/** What someone did, with the game in it. The feed has no other line that names the game. */
internal fun didWith(post: Post): String = when {
    post.kind == Kind.LIST || post.kind == Kind.GOAL -> post.did
    post.rating && post.before != null && post.tenths != null && post.before != post.tenths -> tr("changed the score of {1} from {2}", post.title, score(post.before))
    post.rating && post.tenths != null -> tr("rated {1}", post.title)
    post.rating -> tr("reviewed {1}", post.title)
    post.kind == Kind.FINISHED -> tr("finished {1}", post.title)
    post.kind == Kind.STARTED -> tr("is playing {1}", post.title)
    post.kind == Kind.DROPPED -> tr("dropped {1}", post.title)
    post.kind == Kind.WISHED -> tr("wants to get {1}", post.title)
    else -> tr("wants to play {1}", post.title)
}

/** One post in the feed: the game's own art, with what was said about it on its foot. */
@Composable
internal fun FeedPost(model: BacklitViewModel, people: SocialState, mine: OwnGames, post: Post, open: (String) -> Unit) {
    if (post.kind == Kind.GOAL || post.kind == Kind.LIST && post.games.isEmpty()) return PostCard(model, people, mine, post, open)
    LaunchedEffect(post.uri) { delay(600); model.social.notice(post) }
    val by = people.person(post.by)
    val list = post.kind == Kind.LIST
    val lead = post.games.firstOrNull().takeIf { list }
    val own = if (list) null else mine.find(post.title)?.game
    val go = { open("post/${Uri.encode(post.uri)}") }
    val art = artOf(model, mine, lead?.title ?: post.title, if (list) lead?.cover else post.cover, post)
    ArtCard(
        art, scenesOf(model, list || own != null, art, post.steam),
        Modifier.outset(12.dp).clip(RoundedCornerShape(CARD)).clickable(onClickLabel = tr("Open the post"), role = Role.Button, onClick = go),
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button, onClickLabel = tr("Open the page of {1}", by.short)) { open("person/${post.by}") }.heightIn(min = 48.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Face(by, 40)
                Column {
                    Text(named(by.short, didWith(post)), style = Backlit.body, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Muted(joinDetails(since(post.at), tr("friends only").takeIf { post.friends }, tr("also on Bluesky").takeIf { post.by == people.known.me && post.bluesky != null }, tr("edited").takeIf { post.edited }), style = Backlit.meta)
                }
            }
            if (!list) post.tenths?.let { Text(score(it), Modifier.semantics { contentDescription = tr("{1} out of 10", score(it)) }, style = Backlit.numeral(44), maxLines = 1) }
        }
        if (list) { Text(post.title, Modifier.padding(top = 12.dp), style = Backlit.currentTitle, maxLines = 2, overflow = TextOverflow.Ellipsis); Muted(gameCount(post.size), Modifier.padding(top = 4.dp)) }
        else {
            joinDetails(post.studio?.takeIf { it.isNotBlank() }?.let { tr("by {1}", it) }, post.platform.takeIf { !post.rating }, post.minutes?.takeIf { !post.rating && post.progress == null }?.let(::hours)).takeIf { it.isNotEmpty() }?.let { Muted(it, Modifier.padding(top = 8.dp)) }
            if (post.progress != null) Progress(post)
        }
        Words(post)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Marks(model, people, post, true) { open("post/${Uri.encode(post.uri)}?write=true") } }
            // A game the user has says so on the post's own page.
            if (!list && own == null && post.by != people.known.me) IconAction(Icons.Add, tr("Add {1} to your backlog", post.title), { model.add(wanted(post), "", 0) { } })
            Box(Modifier.offset(x = 12.dp)) { PersonMenu(model, people, by, post, reviewOf(mine, post, open)) {} }
        }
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
