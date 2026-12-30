package app.backlit.ui

import app.backlit.tr
import app.backlit.trn
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.GameArt
import app.backlit.data.*
import app.backlit.social.*
import app.backlit.social.Found
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalDensity

@Composable
private fun Page(art: GameArt? = null, content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
    val scroll = rememberScrollState()
    val under = with(LocalDensity.current) { UNDER.toPx() }
    Glow(below = if (art == null) null else ({ (under - scroll.value).coerceAtLeast(0f) }))
    if (art != null) Banner(art) { scroll.value.toFloat() }
    Column(Modifier.widthIn(max = 600.dp).fillMaxSize().verticalScroll(scroll).systemBarsPadding().imePadding().padding(horizontal = 20.dp).padding(bottom = 32.dp), content = content)
}

/** Follow in one tap. Following again lets go. */
@Composable
internal fun FollowButton(model: BacklitViewModel, people: SocialState, person: Person) {
    val changing by model.social.changing.collectAsStateWithLifecycle()
    val on = people.follows(person.did)
    val free = person.did !in changing && people.signedIn
    val said = Modifier.semantics { contentDescription = if (on) tr("Following {1}. Tap to stop", person.short) else tr("Follow {1}", person.short) }
    if (on) QuietButton(tr("Following"), { model.social.unfollow(person) }, said, free) else MainButton(tr("Follow"), { model.social.follow(person) }, said, free)
}

/** Someone's page, put together from what they shared. The user's own looks the same. */
@Composable
fun PersonScreen(model: BacklitViewModel, state: AppState, did: String, open: (String) -> Unit, back: () -> Unit) {
    val people by model.social.state.collectAsStateWithLifecycle()
    LaunchedEffect(did) { model.social.visit(did) }
    val person = people.person(did)
    val own = did == people.known.me
    val posts = people.postsBy(did)
    val mine = rememberMine(state)
    val games = remember(posts) { posts.filter { it.kind != Kind.LIST && it.kind != Kind.GOAL }.sortedByDescending { it.rating }.distinctBy { it.about } }
    val scored = games.filter { it.tenths != null }
    val shown = people.known.pages[did]
    val best = if (shown != null && shown.favorites.isNotEmpty()) emptyList() else scored.sortedByDescending { it.tenths }.take(4)
    // Nothing of someone blocked shows, their picture included.
    val chosen = if (own) null else people.known.fronts[did]?.banner?.let { shownBanner(model, it, did) }
    val art = if (people.known.hidden(did)) null else if (own) ownBanner(model, state, people) else chosen ?: shown?.favorites?.firstOrNull()?.let { artOf(model, mine, it.title, it.cover, did) } ?: best.firstOrNull()?.let { artOf(model, mine, it.title, it.cover, it) }
    Page(art) {
        if (art != null) PageHeader("", back, onArt = true) { PersonMenu(model, people, person, null, onArt = true, gone = back) } else PageHeader("", back) { PersonMenu(model, people, person, null, gone = back) }
        Row(Modifier.fillMaxWidth().padding(top = if (art != null) ABOVE else 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Face(person, 80)
            Column(Modifier.weight(1f)) {
                Text(person.short, style = Backlit.screenTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Muted(person.at, maxLines = 1)
                if (did in people.known.followers) Muted(if (did in people.known.friends) tr("You follow each other") else tr("Follows you"))
            }
        }
        if (person.about.isNotEmpty()) Text(person.about, Modifier.padding(top = 16.dp), style = Backlit.body, maxLines = 6, overflow = TextOverflow.Ellipsis)
        if (own) { var editing by rememberSaveable { mutableStateOf(false) }; Pill(tr("Edit profile"), { editing = true }, Modifier.padding(top = 8.dp)); if (editing) SheetFrame({ editing = false }) { leave -> ProfileForm(model, state, people, leave) } }
        if (!own) Box(Modifier.padding(top = 16.dp)) { if (did in people.known.blocked) QuietButton(tr("Unblock"), { model.social.unblock(did) }) else FollowButton(model, people, person) }
        if (people.known.hidden(did)) { Muted(tr("You blocked {1}", person.short), Modifier.padding(top = 24.dp), Backlit.body); return@Page }
        if (own) Slab(Modifier.fillMaxWidth().padding(top = 24.dp), padding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
            val busy by model.social.publishing.collectAsStateWithLifecycle()
            SwitchRow(tr("Public shelves"), if (busy) shown == null else shown != null, { if (people.signedIn) model.social.setPublic(it) }, under = if (busy) tr("Updating") else tr("Lets anyone see your shelves, goal and favorites"))
        }
        if (posts.isEmpty() && shown == null) { Muted(if (own) tr("Nothing shared yet. To share a game, open its menu.") else tr("Nothing shared yet"), Modifier.padding(top = 32.dp), Backlit.body); return@Page }

        if (shown != null && shown.favorites.isNotEmpty()) FavoritesShown(model, mine, did, shown.favorites)
        if (best.size >= 2) {
            SectionTitle(tr("Highest scores"), Modifier.padding(top = 32.dp, bottom = 12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                best.forEach { post -> Cover(artOf(model, mine, post.title, post.cover, post), post.title, 16.dp, Modifier.weight(1f).aspectRatio(2 / 3f).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button) { open("post/${Uri.encode(post.uri)}") }.semantics { contentDescription = listOfNotNull(post.title, post.tenths?.let { tr("{1} out of 10", score(it)) }).joinToString(", ") }, titled = true, badge = score(post.tenths!!)) }
                repeat(4 - best.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (games.isNotEmpty()) Slab(Modifier.fillMaxWidth().padding(top = if (own) 12.dp else 24.dp)) {
            Figures(listOf(
                "${scored.size}" to trn(scored.size, "rating", "ratings"), games.count { it.words.isNotEmpty() }.let { "$it" to trn(it, "review", "reviews") },
                (if (scored.isEmpty()) null else score(scored.map { it.tenths!! }.average().let { Math.round(it).toInt() })) to tr("average score"),
            ))
            if (scored.size >= 3) Spread(spreadOf(scored.map { it.tenths!! }), null, Modifier.padding(top = 20.dp))
        }

        if (!own) Together(model, state, person, posts)

        if (shown != null) {
            shown.goal?.let { GoalShown(it, Modifier.padding(top = 24.dp)) }
            if (shown.shelves.isNotEmpty()) ShelvesShown(model, mine, did, shown.shelves, open)
        }
        val reviews = posts.count { it.words.isNotEmpty() }
        val lists = posts.count { it.kind == Kind.LIST }
        if (reviews + lists > 0) Column(Modifier.fillMaxWidth().padding(top = 32.dp).acrylic()) {
            if (reviews > 0) OpenRow(tr("Reviews"), "$reviews", { open("person/$did/reviews") })
            if (reviews > 0 && lists > 0) Line()
            if (lists > 0) OpenRow(tr("Lists"), "$lists", { open("person/$did/lists") })
        }
        if (posts.isEmpty()) return@Page
        SectionTitle(tr("Shared lately"), Modifier.padding(top = 32.dp, bottom = 12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { posts.take(12).forEach { key(it.uri) { PostCard(model, people, mine, it, open) } } }
    }
}

/** The scores both gave, side by side. Worked out on this phone, so nobody else learns the user's. */
@Composable
private fun Together(model: BacklitViewModel, state: AppState, person: Person, posts: List<Post>) {
    val both = remember(posts, state.entries) { common(posts, state.entries.filter { it.game.tenths != null }.associate { core(it.game.title) to (it.game.id to it.game.tenths!!) }) }
    if (both.pairs.isEmpty()) return
    Row(Modifier.fillMaxWidth().padding(top = 32.dp, bottom = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        SectionTitle(tr("You and {1}", person.short), Modifier.weight(1f)); Muted(trn(both.pairs.size, "1 game in common", "{n} games in common"), style = Backlit.meta)
    }
    Slab(Modifier.fillMaxWidth()) {
        if (both.enough) both.average.let { apart ->
            Text(if (apart < 8) tr("You mostly agree, give or take {1}", score(Math.round(apart).toInt())) else if (apart < 16) tr("You agree on some, {1} apart on average", score(Math.round(apart).toInt())) else tr("You see games differently, {1} apart on average", score(Math.round(apart).toInt())), style = Backlit.currentTitle)
        }
        if (both.pairs.size == 1) Versus(model, state, person, both.closest, null, both.enough)
        else { Versus(model, state, person, both.closest, tr("Closest"), both.enough); Versus(model, state, person, both.furthest, tr("Furthest"), true) }
    }
}

@Composable
private fun Versus(model: BacklitViewModel, state: AppState, person: Person, pair: Common.Pair, lead: String?, gap: Boolean) = Row(Modifier.fillMaxWidth().padding(top = if (gap) 16.dp else 0.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
    pair.gameId?.let(state::entry)?.let { Cover(model.covers.art(it.game), pair.title, 12.dp, Modifier.width(56.dp).aspectRatio(2 / 3f), small = true) }
    Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
        Text(if (lead == null) pair.title else "$lead: ${pair.title}", style = Backlit.item, maxLines = 2, overflow = TextOverflow.Ellipsis)
        listOf(Triple(tr("You"), pair.mine, Backlit.colors.main), Triple(person.short, pair.theirs, Backlit.colors.muted.copy(alpha = .6f))).forEach { (who, points, color) ->
            Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Muted(who, Modifier.width(56.dp), Backlit.meta, maxLines = 1)
                Box(Modifier.weight(1f).height(8.dp).clip(CircleShape).background(Backlit.colors.quiet)) { Box(Modifier.fillMaxHeight().fillMaxWidth(points / 100f).clip(CircleShape).background(color)) }
                Text(score(points), style = Backlit.nav)
            }
        }
    }
}

/** All reviews or all lists of one person. */
@Composable
fun PersonShares(model: BacklitViewModel, did: String, what: String, open: (String) -> Unit, back: () -> Unit) {
    val people by model.social.state.collectAsStateWithLifecycle()
    val state = model.state.collectAsStateWithLifecycle().value ?: return
    if (what.startsWith("shelf-")) return ShelfScreen(model, state, people, did, what.removePrefix("shelf-"), open, back)
    val mine = rememberMine(state)
    val posts = people.postsBy(did).filter { if (what == "lists") it.kind == Kind.LIST else it.words.isNotEmpty() }
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Glow()
        LazyColumn(Modifier.widthIn(max = 600.dp).fillMaxSize().systemBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { PageHeader(if (what == "lists") tr("Lists") else tr("Reviews"), back) }
            items(posts, { it.uri }) { PostCard(model, people, mine, it, open) }
        }
    }
}

/** Lists the user saved, and below them what others shared. */
@Composable
fun ListsScreen(model: BacklitViewModel, open: (String) -> Unit, back: () -> Unit) {
    val people by model.social.state.collectAsStateWithLifecycle()
    val state = model.state.collectAsStateWithLifecycle().value ?: return
    val mine = rememberMine(state)
    // One that is let go keeps its place until the page is opened again, so a slip of the finger is easily put right.
    val saved = remember { people.saved }
    val rest = people.lists.filter { l -> saved.none { it.uri == l.uri } }
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Glow()
        LazyColumn(Modifier.widthIn(max = 600.dp).fillMaxSize().systemBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { PageHeader(tr("Lists"), back) }
            if (saved.isNotEmpty()) item { SectionTitle(tr("Saved")) }
            items(saved, { it.uri }) { PostCard(model, people, mine, it, open) }
            if (saved.isNotEmpty() && rest.isNotEmpty()) item { SectionTitle(tr("From others"), Modifier.padding(top = 20.dp)) }
            items(rest, { it.uri }) { PostCard(model, people, mine, it, open) }
        }
    }
}

@Composable
fun FindPeopleScreen(model: BacklitViewModel, open: (String) -> Unit, back: () -> Unit) {
    val people by model.social.state.collectAsStateWithLifecycle()
    val suggested by model.social.suggested.collectAsStateWithLifecycle()
    var words by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) { model.social.suggest() }
    val typed = words.trim()
    val found by produceState<Result<List<Found>>?>(null, typed) { value = null; if (typed.length >= 2) { kotlinx.coroutines.delay(400); value = model.social.search(typed)?.let { Result.success(it) } ?: Result.failure(java.io.IOException()) } }
    Page {
        PageHeader(tr("Find people"), back)
        SearchField(words, { words = it }, tr("Name or Bluesky handle"), Modifier.fillMaxWidth())
        val wait = rememberWait()
        Column(Modifier.padding(top = 24.dp)) {
            if (typed.length >= 2) {
                val all = found?.getOrNull()
                if (found == null) Waiting(tr("Searching"), wait, Modifier.fillMaxWidth()) { FaintPeople(3) }
                else if (all == null) Muted(tr("Bluesky did not answer. Try again in a moment"), style = Backlit.body)
                else if (all.isEmpty()) Muted(tr("Nobody on Bluesky has this name"), style = Backlit.body)
                else all.forEachIndexed { i, one -> if (i > 0) HorizontalDivider(color = Backlit.colors.line); PersonRow(model, people, one.person, one.here, open) }
            } else {
                val now = suggested
                if (now == null) Waiting(tr("Looking for people you know"), wait, Modifier.fillMaxWidth()) { FaintPeople() }
                else Column(Modifier.after(wait)) {
                    if (now.fromBluesky.isEmpty() && now.followedBy == null) Muted(tr("Nobody you follow on Bluesky uses Backlit yet"), style = Backlit.body)
                    if (now.fromBluesky.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { SectionTitle(tr("Already on your Bluesky"), Modifier.weight(1f)); Muted("${now.fromBluesky.size}") }
                        Muted(tr("Follows here stay in Backlit"), Modifier.padding(top = 4.dp, bottom = 8.dp))
                        now.fromBluesky.forEachIndexed { i, one -> if (i > 0) HorizontalDivider(color = Backlit.colors.line); PersonRow(model, people, one, true, open) }
                    }
                    now.followedBy?.let { (who, theirs) ->
                        SectionTitle(tr("Followed by {1}", who.short), Modifier.padding(top = if (now.fromBluesky.isEmpty()) 0.dp else 32.dp, bottom = 8.dp))
                        theirs.forEachIndexed { i, one -> if (i > 0) HorizontalDivider(color = Backlit.colors.line); PersonRow(model, people, one, true, open) }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 32.dp).acrylic().clickable(role = Role.Button) { model.social.invite() }.padding(20.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Icon(Icons.Link, null)
            Column(Modifier.weight(1f)) { Text(tr("Invite someone"), style = Backlit.item); Muted(if (model.social.home.isEmpty()) tr("Sends your handle") else tr("Sends your handle and a link to Backlit")) }
            Icon(Icons.Next, null, tint = Backlit.colors.muted)
        }
    }
}

@Composable
private fun PersonRow(model: BacklitViewModel, people: SocialState, person: Person, here: Boolean, open: (String) -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 72.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Row(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).then(if (here) Modifier.clickable(role = Role.Button) { open("person/${person.did}") } else Modifier).padding(vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Face(person, 48)
        Column { Text(person.short, style = Backlit.item, maxLines = 1, overflow = TextOverflow.Ellipsis); Muted(if (here) person.at else tr("{1}, not on Backlit", person.at), maxLines = 1) }
    }
    if (here) FollowButton(model, people, person)
}

/** Up to three numbers side by side. Without a value there is nothing to say yet. */
@Composable
internal fun Figures(all: List<Pair<String?, String>>, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
    all.forEach { (value, label) -> if (value != null) Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) { Text(value, style = Backlit.numeral(32), maxLines = 1); Muted(label, Modifier.padding(top = 8.dp), Backlit.meta) } }
}

/** The top of the profile: the user's picture, and who they are to others or the way to sign in for whoever wants to. */
@Composable
internal fun WhoAmI(model: BacklitViewModel, people: SocialState, kept: String, edit: () -> Unit, open: (String) -> Unit) {
    val me = people.me
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            OwnFace(me, if (me != null) me.icon.orEmpty() else kept, 72, edit)
            Row(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button, onClickLabel = if (me == null) tr("Sign in") else tr("See your page as others do")) { open(if (me == null) "join" else "person/${me.did}") }.padding(8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    if (me == null) {
                        Text(tr("Sign in or sign up"), style = Backlit.section)
                        Muted(tr("Optional. Share games and see what others play"), Modifier.padding(top = 2.dp))
                    } else {
                        Text(me.short, style = Backlit.currentTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Muted(me.at, maxLines = 1)
                        Muted(joinDetails(trn(people.known.follows.size, "follows 1", "follows {n}"), people.known.friends.size.let { if (it == 0) "" else trn(it, "1 friend", "{n} friends") }).replaceFirstChar(Char::uppercase), maxLines = 1)
                    }
                }
                Icon(Icons.Next, null, tint = Backlit.colors.muted)
            }
        }
        if (me != null && me.about.isNotEmpty()) Text(me.about, style = Backlit.body, maxLines = 6, overflow = TextOverflow.Ellipsis)
        if (me != null && !people.signedIn) Ended(model, people)
    }
}

/** The only place an account is asked for, and only reached from the profile. Bluesky asks for everything itself, so one button is enough. */
@Composable
fun JoinScreen(model: BacklitViewModel, state: AppState, joined: () -> Unit, back: () -> Unit) {
    val people by model.social.state.collectAsStateWithLifecycle()
    var elsewhere by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(people.joined) { if (people.joined) joined() }
    DisposableEffect(Unit) { onDispose { model.social.forgetProblem() } }
    val wall = remember(state.entries) { state.entries.filter { it.game.coverUrl != null || it.game.coverFile != null }.sortedWith(rankOrder).take(9).let { it.take(it.size / 3 * 3) } }
    Box(Modifier.fillMaxSize()) {
        Glow()
        if (wall.size >= 6) CoverWall(model, wall)
        Column(
            Modifier.align(Alignment.BottomCenter).widthIn(max = 480.dp).verticalScroll(rememberScrollState()).systemBarsPadding().padding(start = 24.dp, end = 24.dp, top = 72.dp, bottom = 8.dp),
        ) {
            ScreenTitle(tr("Share what you play"))
            Column(Modifier.padding(top = 16.dp, bottom = 24.dp), Arrangement.spacedBy(8.dp)) {
                listOf(Icons.People to tr("See what your friends are playing"), Icons.Star to tr("Rate, review, and reply")).forEach { (icon, line) ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { Icon(icon, null, Modifier.size(20.dp)); Text(line, style = Backlit.body) }
                }
            }
            if (!elsewhere) people.joinProblem?.let { Text(wordsFor(it), Modifier.padding(bottom = 16.dp).semantics { liveRegion = LiveRegionMode.Polite }, MaterialTheme.colorScheme.error, style = Backlit.secondary) }
            MainButton(if (people.joining) tr("Opening Bluesky") else tr("Continue with Bluesky"), { model.social.join(null) }, Modifier.fillMaxWidth(), !people.joining, Icons.Butterfly)
            Muted(tr("New to Bluesky? Sign up on the same page."), Modifier.fillMaxWidth().padding(top = 12.dp), Backlit.secondary.copy(textAlign = TextAlign.Center))
            TextButton({ model.social.forgetProblem(); elsewhere = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp), !people.joining) { Text(tr("Use another server"), color = Backlit.colors.muted, style = Backlit.nav) }
        }
        RoundAction(Icons.Back, tr("Back"), back, Modifier.systemBarsPadding().padding(start = 20.dp, top = 8.dp), onArt = wall.size >= 6)
    }
    if (elsewhere) SheetFrame({ elsewhere = false; model.social.forgetProblem() }) { ServerForm(model, people) }
}

/** The user's own covers in three columns that stand at different heights and fade into the page. */
@Composable
private fun CoverWall(model: BacklitViewModel, games: List<GameEntry>) {
    val ground = Backlit.colors.ground
    Box(Modifier.fillMaxWidth().height(window.height * .64f).clipToBounds().clearAndSetSemantics {}, Alignment.TopCenter) {
        Row(Modifier.widthIn(max = 600.dp).fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true), Arrangement.spacedBy(8.dp)) {
            listOf(-52, -104, -24).forEachIndexed { column, up ->
                Column(Modifier.weight(1f).offset(y = up.dp), Arrangement.spacedBy(8.dp)) {
                    games.filterIndexed { i, _ -> i % 3 == column }.forEach { Cover(model.covers.art(it.game), it.game.title, 16.dp, Modifier.fillMaxWidth().aspectRatio(2 / 3f)) }
                }
            }
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to ground.copy(alpha = .34f), .26f to ground.copy(alpha = .06f), .54f to ground.copy(alpha = .3f), .8f to ground.copy(alpha = .94f), 1f to ground)))
    }
}

/** For an account that lives somewhere else than on Bluesky's own server. Its handle says where. */
@Composable
private fun ColumnScope.ServerForm(model: BacklitViewModel, people: SocialState) {
    var handle by rememberSaveable { mutableStateOf("") }
    val go = { if (handle.isNotBlank() && !people.joining) model.social.join(handle) }
    SheetTitle(tr("Use another server"), tr("For accounts that are not on bsky.social"))
    OutlinedTextField(
        handle, { handle = it.take(300); model.social.forgetProblem() }, Modifier.fillMaxWidth(), label = { Text(tr("Your handle")) }, placeholder = { Text("name.example.com") }, singleLine = true, isError = people.joinProblem != null,
        supportingText = people.joinProblem?.let { problem -> { Text(wordsFor(problem)) } }, shape = RoundedCornerShape(24.dp), textStyle = Backlit.body,
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, false, KeyboardType.Uri, ImeAction.Go), keyboardActions = KeyboardActions(onGo = { go() }),
    )
    MainButton(if (people.joining) tr("Opening the page") else tr("Continue"), { go() }, Modifier.fillMaxWidth(), handle.isNotBlank() && !people.joining)
}

/** Something kept from the user, and the way to have it back. */
@Composable
private fun Kept(name: String, back: String, act: () -> Unit, face: (@Composable () -> Unit)? = null) = Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    face?.invoke()
    Text(name, Modifier.weight(1f), style = Backlit.item, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Pill(back, act, does = "$back $name")
}

/** What the settings hold for someone who joined. */
@Composable
internal fun ColumnScope.SocialSettings(model: BacklitViewModel, people: SocialState, open: (String) -> Unit) {
    val me = people.me ?: return
    var asking by rememberSaveable { mutableStateOf(false) }
    if (!people.signedIn) Ended(model, people)
    Slab(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button) { open("person/${me.did}") }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Face(me, 48); Column(Modifier.weight(1f)) { Text(me.short, style = Backlit.item); Muted(me.at) }; Icon(Icons.Next, null, tint = Backlit.colors.muted)
        }
        Muted(if (people.known.friendsWork == false) tr("Your Bluesky server does not offer friends-only posts yet.") else tr("You follow {1}, and {2} you back.", people.known.follows.size, people.known.friends.size.let { if (it == 0) tr("none follow") else trn(it, "1 follows", "{n} follow") }), Modifier.padding(top = 12.dp, bottom = 16.dp))
        QuietButton(tr("Sign out"), { model.social.leave(false) {} }, Modifier.fillMaxWidth())
        QuietButton(tr("Delete what I shared and sign out"), { asking = true }, Modifier.fillMaxWidth().padding(top = 8.dp), people.signedIn)
    }
    val k = people.known
    if (k.muted.isNotEmpty() || k.mutedGames.isNotEmpty()) Slab(Modifier.fillMaxWidth()) {
        SectionTitle(tr("Muted"))
        k.muted.forEach { did -> val who = people.person(did); Kept(who.short, tr("Unmute"), { model.social.unmute(did) }) { Face(who, 32) } }
        k.mutedGames.values.forEach { title -> Kept(title, tr("Unmute"), { model.social.unmuteGame(title) }) }
    }
    if (k.blocked.isNotEmpty()) Slab(Modifier.fillMaxWidth()) {
        SectionTitle(tr("Blocked"))
        k.blocked.forEach { did -> val who = people.person(did); Kept(who.short, tr("Unblock"), { model.social.unblock(did) }) { Face(who, 32) } }
    }
    if (asking) AlertDialog(
        { asking = false }, title = { Text(tr("Delete what you shared?")) },
        text = { Text(tr("Every post, comment, like and follow you made in Backlit goes, and so does the library in your account. This cannot be undone. The library on this phone and posts on Bluesky stay.")) },
        confirmButton = { TextButton({ asking = false; model.social.leave(true) {} }) { Text(tr("Delete and sign out"), color = Backlit.colors.ink) } },
        dismissButton = { TextButton({ asking = false }) { Text(tr("Cancel"), color = Backlit.colors.ink) } },
    )
}
