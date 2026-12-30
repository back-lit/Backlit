package app.backlit.ui

import app.backlit.mark
import app.backlit.tr
import app.backlit.trn
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.*
import app.backlit.social.*

internal fun postPage(post: Post) = "post/${Uri.encode(post.uri)}"
private fun ratings(n: Int) = trn(n, "1 rating", "{1} ratings", "%,d".format(n))

/** "Finished, 41 h", for a line under a name. */
private fun stateOf(post: Post): String = when (post.kind) {
    Kind.DROPPED -> if (post.minutes == null) tr("Dropped") else tr("Dropped after {1}", hours(post.minutes))
    Kind.STARTED -> joinDetails(tr("Playing"), post.minutes?.let { tr("{1} in", hours(it)) })
    else -> joinDetails(post.kind.alone, post.minutes?.let(::hours))
}

internal val Seen.icon get() = when (this) { Seen.EVERYONE -> Icons.Globe; Seen.FRIENDS -> Icons.People; Seen.PHONE -> Icons.Lock }

/** Who sees a score. The same choice stands where a review is written and beside the score of a game. */
@Composable
internal fun SeenMenu(people: SocialState, open: Boolean, close: () -> Unit, choose: (Seen) -> Unit) = DropdownMenu(open, close, Modifier.widthIn(min = 280.dp)) {
    Seen.entries.forEach { one ->
        val works = one != Seen.FRIENDS || people.known.friendsWork == true
        DropdownMenuItem(
            { Column(Modifier.padding(vertical = 12.dp)) { Text(one.label, style = Backlit.item); Muted(if (works) one.under else tr("Your Bluesky server does not offer this yet")) } },
            { close(); choose(one) }, enabled = works, leadingIcon = { Icon(one.icon, null) },
        )
    }
}

/** How many ratings there are at each whole number. The bar that holds [own] is the bright one. */
@Composable
internal fun Spread(counts: List<Int>, own: Int?, modifier: Modifier = Modifier) {
    val c = Backlit.colors
    val most = counts.max().coerceAtLeast(1)
    val mine = own?.let(::bucketOf)
    Row(
        modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = tr("Ratings by score.") + " " + counts.withIndex().filter { it.value > 0 }.joinToString(", ") { (i, n) -> tr("{1} at {2}", n, i + 1) } + (mine?.let { ". " + tr("Yours is at {1}", it) } ?: "") },
        Arrangement.spacedBy(4.dp),
    ) {
        counts.forEachIndexed { i, n ->
            val here = i + 1 == mine
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(72.dp), Alignment.BottomCenter) {
                    // The baseline stays where nobody gave a score, so ten places can be counted.
                    Box(Modifier.fillMaxWidth().height(if (n == 0) 2.dp else (72 * n / most.toFloat()).coerceAtLeast(6f).dp).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).background(if (here) c.main else c.muted.copy(alpha = if (n == 0) .3f else .5f)))
                }
                Text("${i + 1}", Modifier.padding(top = 6.dp), color = if (here) c.ink else c.muted, style = Backlit.meta, textAlign = TextAlign.Center, maxLines = 1)
            }
        }
    }
}

/** What people on Backlit make of one game: the average, those the user follows, and the reviews. Each part is there only once it has something to say. */
@Composable
internal fun OnBacklit(model: BacklitViewModel, game: Game, open: (String) -> Unit, modifier: Modifier = Modifier) {
    val people by model.social.state.collectAsStateWithLifecycle()
    if (!people.joined) return
    LaunchedEffect(game.title) { model.social.look(game.title) }
    val tally = people.tally(game.title)?.takeIf { it.count > 0 }
    val friends = people.friendsOn(game.title).filter { it.kind != Kind.WISHED && it.kind != Kind.PLANNED }
    val talk = people.talks[markOf(game.title)]
    val reviews = people.reviews(game.title)
    if (tally != null) Slab(modifier.padding(horizontal = 20.dp)) {
        if (tally.enough) {
            val own = people.rated(game.title)?.takeIf { !it.friends }?.tenths
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(20.dp)) {
                if (game.tenths != null) {
                    Mean(score(game.tenths), tr("Your score"), if (own != null) tr("Public") else if (people.rated(game.title) != null) tr("Friends only") else tr("On this phone"), Modifier.weight(1f))
                    VerticalDivider(color = Backlit.colors.line)
                }
                Mean(score(tally.average), tr("On Backlit"), ratings(tally.count), Modifier.weight(1f))
            }
            Spread(tally.spread, own, Modifier.padding(top = 20.dp))
        } else {
            Text(tr("{1} on Backlit so far", ratings(tally.count)), style = Backlit.item)
            Muted(tr("The average shows once there are {1}", Tally.ENOUGH), Modifier.padding(top = 2.dp))
        }
    }
    if (friends.isNotEmpty()) Column(modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(8.dp)) {
        var all by rememberSaveable(game.title) { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { SectionTitle(tr("People you follow"), Modifier.weight(1f)); Muted(tr("{1} played it", friends.size)) }
        Column(Modifier.fillMaxWidth().acrylic().padding(vertical = 8.dp)) {
            friends.take(if (all) friends.size else 4).forEach { post ->
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { open(postPage(post)) }.heightIn(min = 64.dp).padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Face(people.person(post.by), 40)
                    Column(Modifier.weight(1f)) { Text(people.person(post.by).short, style = Backlit.item, maxLines = 1, overflow = TextOverflow.Ellipsis); Muted(stateOf(post)) }
                    post.tenths?.let { Text(score(it), style = Backlit.numeral(28)) }
                }
            }
            if (friends.size > 4 && !all) TextButton({ all = true }, Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp)) { Text(tr("Show all {1}", friends.size), color = Backlit.colors.ink, style = Backlit.nav) }
        }
    }
    if (reviews.isNotEmpty() && talk != null) Column(modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp)) {
        val total = maxOf(talk.total, reviews.size)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { SectionTitle(tr("Reviews"), Modifier.weight(1f)); Muted("$total") }
        reviews.popular(people).take(2).forEach { ReviewCard(model, people, it, open) }
        if (total > 2) QuietButton(tr("All {1} reviews", total), { open("reviews/${Uri.encode(game.title)}") }, Modifier.fillMaxWidth())
    }
}

@Composable
private fun Mean(value: String, label: String, under: String, modifier: Modifier) = Column(modifier.semantics(mergeDescendants = true) {}) {
    Text(value, style = Backlit.numeral(44), maxLines = 1)
    Text(label, Modifier.padding(top = 8.dp), style = Backlit.item)
    Muted(under, Modifier.padding(top = 2.dp))
}

private fun List<Post>.popular(people: SocialState) = sortedWith(compareByDescending<Post> { people.hearts(it.uri) }.thenByDescending { people.replies(it.uri).size }.thenByDescending { it.at })

/** Somebody's review of the game whose page this is, so it does not name the game again. */
@Composable
internal fun ReviewCard(model: BacklitViewModel, people: SocialState, post: Post, open: (String) -> Unit) = Slab(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).clickable(role = Role.Button, onClickLabel = tr("Open the review")) { open(postPage(post)) }, padding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp)) {
    val by = people.person(post.by)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button, onClickLabel = tr("Open the page of {1}", by.short)) { open("person/${post.by}") }.heightIn(min = 48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Face(by, 40)
            Column {
                Text(if (post.by == people.known.me) tr("You") else by.short, style = Backlit.item, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Muted(joinDetails(since(post.at), if (post.kind == Kind.FINISHED) (post.minutes?.let { tr("finished in {1}", hours(it)) } ?: tr("finished")) else if (post.kind == Kind.DROPPED) tr("dropped") else null))
            }
        }
        post.tenths?.let { Text(score(it), Modifier.semantics { contentDescription = tr("{1} out of 10", score(it)) }, style = Backlit.numeral(32)) }
    }
    Words(post, whole = false, above = 8.dp)
    Marks(model, people, post, true) { open("${postPage(post)}?write=true") }
}

private enum class Order29(val english: String) { POPULAR(mark("Popular")), NEWEST(mark("Newest")), FOLLOWING(mark("Following")); val label get() = tr(english) }
private enum class Only(val english: String, val holds: (Post) -> Boolean) {
    ANY(mark("Any score"), { true }), HIGH(mark("9 and up"), { (it.tenths ?: 0) >= 90 }), LOW(mark("Under 6"), { (it.tenths ?: 100) < 60 });

    val label get() = tr(english)
}

/** Every review of one game. */
@Composable
fun ReviewsScreen(model: BacklitViewModel, title: String, open: (String) -> Unit, back: () -> Unit) {
    val people by model.social.state.collectAsStateWithLifecycle()
    LaunchedEffect(title) { model.social.look(title) }
    var order by rememberSaveable { mutableStateOf(Order29.POPULAR) }
    var only by rememberSaveable { mutableStateOf(Only.ANY) }
    var finished by rememberSaveable { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf<String?>(null) }
    val talk = people.talks[markOf(title)]
    val all = people.reviews(title)
    val words = search?.trim().orEmpty()
    val shown = all.filter { only.holds(it) && (!finished || it.kind == Kind.FINISHED) && (order != Order29.FOLLOWING || people.follows(it.by)) && (words.length < 2 || !it.spoilers && it.words.contains(words, true) || people.person(it.by).short.contains(words, true)) }
        .let { if (order == Order29.POPULAR) it.popular(people) else it.sortedByDescending(Post::at) }
    val wait = rememberWait()
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Glow()
        LazyColumn(Modifier.widthIn(max = 600.dp).fillMaxSize().systemBarsPadding().imePadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "head") {
                PageHeader(tr("Reviews"), back) { if (search == null) RoundAction(Icons.Search, tr("Search the reviews"), { search = "" }) }
                search?.let { SearchField(it, { typed -> search = typed }, tr("A word or a name"), Modifier.fillMaxWidth()) { search = null } }
                    ?: Muted(people.tally(title).let { if (it != null && it.enough) tr("{1}, {2} from {3}", title, score(it.average), ratings(it.count)) else title }, style = Backlit.body)
            }
            item(key = "order") { Segments(Order29.entries.map { it.label }, order.ordinal, { order = Order29.entries[it] }) }
            item(key = "only") {
                Strip(8.dp) {
                    items(Only.entries) { Chip(only == it, { only = it }, it.label, small = true, role = Role.RadioButton) }
                    item { Chip(finished, { finished = !finished }, tr("Finished"), small = true) }
                }
            }
            items(shown, { it.uri }) { Box(Modifier.after(wait)) { ReviewCard(model, people, it, open) } }
            if (talk?.next != null) item(key = "more") {
                LaunchedEffect(talk.next) { model.social.moreReviews(title) }
                Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), Alignment.Center) { if (talk.busy) Waiting(tr("Loading more reviews"), wait, Modifier.fillMaxWidth().padding(top = 8.dp)) { FaintReviews(1) } else Pill(tr("Load more reviews"), { model.social.moreReviews(title) }) }
            } else if (shown.isEmpty()) item(key = "none") {
                if (talk == null || talk.busy) Waiting(tr("Looking for reviews"), wait, Modifier.fillMaxWidth().padding(top = 12.dp)) { FaintReviews() }
                else Muted(if (all.isEmpty()) tr("No reviews yet") else if (order == Order29.FOLLOWING && all.none { people.follows(it.by) }) tr("Nobody you follow has reviewed it yet") else tr("No review fits"), Modifier.padding(top = 12.dp), Backlit.body)
            }
        }
    }
}

// The feed

/** Ratings given in one go, as one row of covers. Each opens its own page, and the heart is for the newest. */
@Composable
internal fun RatedCard(model: BacklitViewModel, people: SocialState, mine: OwnGames, posts: List<Post>, open: (String) -> Unit) = PostFrame(model, people, posts.first(), trn(posts.size, "rated 1 game", "rated {n} games"), open) {
    val across = coversAcross()
    posts.chunked(across).forEachIndexed { i, row ->
        Row(Modifier.fillMaxWidth().padding(top = if (i == 0) 0.dp else 8.dp), Arrangement.spacedBy(8.dp)) {
            row.forEach { post ->
                Cover(
                    artOf(model, mine, post.title, post.cover, post), post.title, 16.dp,
                    Modifier.weight(1f).aspectRatio(2 / 3f).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button) { open(postPage(post)) }.semantics { text = AnnotatedString(tr("{1}, {2} out of 10", post.title, score(post.tenths!!))) },
                    titled = true, badge = score(post.tenths!!),
                )
            }
            repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** How far someone is, against the usual length when it is known. */
@Composable
internal fun Progress(post: Post) {
    val part = post.progress ?: return
    Bar(part / 100f, Modifier.padding(top = 12.dp))
    Muted(joinDetails(post.minutes?.let(::hours), tr("about {1}% of the main story", part)), Modifier.padding(top = 8.dp))
}

@Composable
private fun Bar(part: Float, modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Backlit.colors.quiet)) {
    Box(Modifier.fillMaxHeight().fillMaxWidth(part.coerceIn(0f, 1f)).clip(CircleShape).background(Backlit.colors.main))
}

/** The year's goal, reached. */
@Composable
internal fun GoalCard(post: Post) = Column(Modifier.fillMaxWidth()) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
        Text("${post.done}", Modifier.clearAndSetSemantics {}, style = Backlit.numeral(64), maxLines = 1)
        Column(Modifier.weight(1f)) {
            Text(post.title, style = Backlit.section)
            post.games.firstOrNull()?.let { Muted(tr("Most liked: {1}", it.title) + (it.tenths?.let { t -> ", ${score(t)}" } ?: ""), Modifier.padding(top = 4.dp)) }
        }
    }
}

// Someone's page

@Composable
internal fun GoalShown(goal: Goal, modifier: Modifier = Modifier) = Slab(modifier.fillMaxWidth()) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Muted(tr("Playing goal {1}", goal.year), Modifier.weight(1f)); if (goal.done < goal.target) Muted(tr("{1} to go", goal.target - goal.done)) }
    Text(tr("{1} of {2} finished", goal.done, goal.target), Modifier.padding(top = 4.dp, bottom = 12.dp), style = Backlit.currentTitle.copy(fontWeight = FontWeight(400)))
    Bar(goal.done / goal.target.toFloat())
}

/** The shelves someone shows, each with a look at what is on it. */
@Composable
internal fun ShelvesShown(model: BacklitViewModel, mine: OwnGames, did: String, shelves: List<ShelfPage>, open: (String) -> Unit) {
    SectionTitle(tr("Shelves"), Modifier.padding(top = 32.dp, bottom = 12.dp))
    Column(Modifier.fillMaxWidth().acrylic()) {
        shelves.forEachIndexed { i, shelf ->
            if (i > 0) Line()
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { open("person/$did/shelf-${shelf.id}") }.heightIn(min = 80.dp).padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(shelf.label, style = Backlit.item); Muted(gameCount(shelf.size)) }
                shelf.games.take(3).forEach { Cover(artOf(model, mine, it.title, it.cover, did), it.title, 8.dp, Modifier.size(36.dp, 52.dp), small = true) }
                Icon(Icons.Next, null, Modifier.size(20.dp), tint = Backlit.colors.muted)
            }
        }
    }
}

/** Four covers with their scores, side by side. */
@Composable
internal fun FavoritesShown(model: BacklitViewModel, mine: OwnGames, did: String, games: List<Listed>) {
    SectionTitle(tr("Favorites"), Modifier.padding(top = 32.dp, bottom = 12.dp))
    val across = coversAcross()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { games.chunked(across).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        row.forEach { game -> Cover(artOf(model, mine, game.title, game.cover, did), game.title, 16.dp, Modifier.weight(1f).aspectRatio(2 / 3f).semantics { text = AnnotatedString(game.title) }, titled = true, badge = game.tenths?.let(::score)) }
        repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
    } } }
}

/** With large text a title needs a wider cover, or its words break in the middle. */
@Composable
internal fun coversAcross() = if (LocalDensity.current.fontScale > 1.15f) 3 else 4

/** One shelf of someone who shows theirs. */
@Composable
internal fun ShelfScreen(model: BacklitViewModel, state: AppState, people: SocialState, did: String, id: String, open: (String) -> Unit, back: () -> Unit) {
    val shelf = people.known.pages[did]?.shelves?.find { it.id == id }
    val mine = rememberMine(state)
    LaunchedEffect(shelf == null) { if (shelf == null) back() }
    if (shelf == null) return
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Glow()
        LazyColumn(Modifier.widthIn(max = 600.dp).fillMaxSize().systemBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item(key = "\u0000head") { PageHeader(shelf.label, back); Muted("${if (did == people.known.me) tr("You") else people.person(did).short}, ${gameCount(shelf.size)}", Modifier.padding(bottom = 8.dp), Backlit.body) }
            items(shelf.games) { game ->
                val own = mine.find(game.title)
                Row(Modifier.fillMaxWidth().acrylic().padding(12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Cover(artOf(model, mine, game.title, game.cover, did), game.title, 12.dp, Modifier.size(48.dp, 64.dp), small = true)
                    Column(Modifier.weight(1f)) { Text(game.title, style = Backlit.item, maxLines = 2, overflow = TextOverflow.Ellipsis); game.year?.let { Muted("$it") } }
                    if (did != people.known.me) if (own != null) Pill(own.game.shelf.label, { open("game/${own.game.id}?from=shelf") }, does = tr("Open your copy")) else Pill(tr("Want to play"), { model.wishFor(Game(title = game.title, year = game.year)) })
                }
            }
            if (shelf.size > shelf.games.size) item(key = "\u0000rest") { Muted(trn(shelf.size - shelf.games.size, "And 1 more game", "And {n} more games"), Modifier.padding(top = 8.dp)) }
        }
    }
}

// Finding a game

/** How many lists stand on the page before the row that leads to all of them. */
private const val LISTS = 3

/** What people on Backlit play, rate and love, for someone who does not know yet what to look for. */
class Discover(val played: List<Pair<Post, Int>>, val best: List<Pair<Post, Tally>>, val loved: List<Pair<Post, List<Post>>>, val lists: List<Post> = emptyList()) { val empty get() = played.isEmpty() && best.isEmpty() && loved.isEmpty() && lists.isEmpty() }

@Composable
internal fun rememberDiscover(model: BacklitViewModel, state: AppState): Pair<SocialState, Discover> {
    val people by model.social.state.collectAsStateWithLifecycle()
    if (people.joined) LaunchedEffect(Unit) { model.social.refresh().join(); model.social.findBest() }
    val mine = rememberMine(state)
    return people to remember(people, mine) { if (!people.joined) Discover(emptyList(), emptyList(), emptyList()) else Discover(playedNow((people.everyone + people.following).distinctBy { it.uri }, System.currentTimeMillis()).take(3), people.best?.games.orEmpty().filter { !people.known.quiet(it.first) }, lovedBy(people) { mine.find(it) != null }, (people.saved + people.lists).distinctBy { it.uri }) }
}

internal fun gameOf(post: Post) = Game(title = post.title, year = post.year, steamAppId = null, priceId = post.steam, igdbId = post.igdb, rawgId = post.rawg)

@Composable
internal fun DiscoverParts(model: BacklitViewModel, state: AppState, people: SocialState, found: Discover, open: (String) -> Unit, pick: (Post) -> Unit) = Column(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(32.dp)) {
    val mine = rememberMine(state)
    if (found.played.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle(tr("Being played this week"))
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            found.played.forEach { (post, n) ->
                Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp, 16.dp, 4.dp, 4.dp)).clickable(role = Role.Button, onClickLabel = tr("Open {1}", post.title)) { pick(post) }) {
                    Cover(artOf(model, mine, post.title, post.cover, post), post.title, 16.dp, Modifier.fillMaxWidth().aspectRatio(2 / 3f), titled = true)
                    Text(post.title, Modifier.padding(top = 8.dp), style = Backlit.nav, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Muted(trn(n, "1 person", "{n} people"), style = Backlit.meta)
                }
            }
            repeat(3 - found.played.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    if (found.best.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle(tr("Best rated on Backlit"))
        Column(Modifier.fillMaxWidth().acrylic().padding(vertical = 8.dp)) {
            found.best.forEachIndexed { i, (post, tally) ->
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { pick(post) }.padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Muted("${i + 1}", Modifier.widthIn(min = 16.dp), Backlit.item)
                    Cover(artOf(model, mine, post.title, post.cover, post), post.title, 12.dp, Modifier.size(48.dp, 64.dp), small = true)
                    Column(Modifier.weight(1f)) { Text(post.title, style = Backlit.item, maxLines = 2, overflow = TextOverflow.Ellipsis); Muted(joinDetails(post.year?.toString(), ratings(tally.count))) }
                    Text(score(tally.average), style = Backlit.numeral(28))
                }
            }
        }
    }
    if (found.loved.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle(tr("Loved by people you follow"))
        found.loved.forEach { (post, by) ->
            Row(Modifier.fillMaxWidth().acrylic().clickable(role = Role.Button) { pick(post) }.padding(12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Cover(artOf(model, mine, post.title, post.cover, post), post.title, 12.dp, Modifier.size(48.dp, 64.dp), small = true)
                Column(Modifier.weight(1f)) { Text(post.title, style = Backlit.item, maxLines = 2, overflow = TextOverflow.Ellipsis); Muted(by.take(3).joinToString(", ") { "${people.person(it.by).short} ${score(it.tenths!!)}" }, maxLines = 2) }
                Pill(tr("Want to play"), { model.wishFor(gameOf(post)) })
            }
        }
    }
    if (found.lists.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle(tr("Lists"))
        Column(Modifier.fillMaxWidth().acrylic().padding(top = 8.dp, bottom = if (found.lists.size > LISTS) 0.dp else 8.dp)) {
            found.lists.take(LISTS).forEach { list ->
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { open("post/${Uri.encode(list.uri)}") }.padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    list.games.firstOrNull()?.let { Cover(artOf(model, mine, it.title, it.cover, list), it.title, 12.dp, Modifier.size(48.dp, 64.dp), small = true) }
                    Column(Modifier.weight(1f)) { Text(list.title, style = Backlit.item, maxLines = 2, overflow = TextOverflow.Ellipsis); Muted(joinDetails(people.person(list.by).short, gameCount(list.size)), maxLines = 1) }
                    if (people.saved(list.uri)) Icon(Icons.SaveFull, tr("Saved"))
                }
            }
            if (found.lists.size > LISTS) { Line(); OpenRow(tr("All lists"), "${found.lists.size}", { open("lists") }) }
        }
    }
}
