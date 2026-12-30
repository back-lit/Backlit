package app.backlit.ui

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

@Composable
private fun Page(art: GameArt? = null, content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
    Glow()
    val scroll = rememberScrollState()
    if (art != null) Banner(art) { scroll.value.toFloat() }
    Column(Modifier.widthIn(max = 600.dp).fillMaxSize().verticalScroll(scroll).systemBarsPadding().imePadding().padding(horizontal = 20.dp).padding(bottom = 32.dp), content = content)
}

/** Follow in one tap. Following again lets go. */
@Composable
internal fun FollowButton(model: BacklitViewModel, people: SocialState, person: Person) {
    val changing by model.social.changing.collectAsStateWithLifecycle()
    val on = people.follows(person.did)
    val free = person.did !in changing && people.signedIn
    val said = Modifier.semantics { contentDescription = if (on) "Following ${person.short}. Tap to stop" else "Follow ${person.short}" }
    if (on) QuietButton("Following", { model.social.unfollow(person) }, said, free) else MainButton("Follow", { model.social.follow(person) }, said, free)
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
    val art = if (people.known.hidden(did)) null else shown?.favorites?.firstOrNull()?.let { artOf(model, mine, it.title, it.cover, did) } ?: best.firstOrNull()?.let { artOf(model, mine, it.title, it.cover, it) }
    Page(art) {
        if (art != null) OnArt { PageHeader("", back) { PersonMenu(model, people, person, null, gone = back) } } else PageHeader("", back) { PersonMenu(model, people, person, null, gone = back) }
        Row(Modifier.fillMaxWidth().padding(top = if (art != null) ABOVE else 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Face(person, 80)
            Column(Modifier.weight(1f)) {
                Text(person.short, style = Backlit.screenTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Muted(person.at, maxLines = 1)
                if (did in people.known.followers) Muted(if (did in people.known.friends) "You follow each other" else "Follows you")
            }
        }
        if (person.about.isNotEmpty()) Text(person.about, Modifier.padding(top = 16.dp), style = Backlit.body, maxLines = 6, overflow = TextOverflow.Ellipsis)
        if (!own) Box(Modifier.padding(top = 16.dp)) { if (did in people.known.blocked) QuietButton("Unblock", { model.social.unblock(did) }) else FollowButton(model, people, person) }
        if (people.known.hidden(did)) { Muted("You blocked ${person.short}, so nothing of theirs shows here", Modifier.padding(top = 24.dp), Backlit.body); return@Page }
        if (own) Slab(Modifier.fillMaxWidth().padding(top = 24.dp), padding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
            val busy by model.social.publishing.collectAsStateWithLifecycle()
            SwitchRow("Public shelves", if (busy) shown == null else shown != null, { if (people.signedIn) model.social.setPublic(it) }, under = if (busy) "Putting them up to date" else if (shown != null) "Anyone can see your shelves, goal and favorites here" else "Show your shelves, goal and favorites on this page")
        }
        if (posts.isEmpty() && shown == null) { Muted(if (own) "What you share shows up here. Open a game and choose Share in its menu." else "Nothing shared yet", Modifier.padding(top = 32.dp), Backlit.body); return@Page }

        if (shown != null && shown.favorites.isNotEmpty()) FavoritesShown(model, mine, did, shown.favorites)
        if (best.size >= 2) {
            SectionTitle("Highest scores", Modifier.padding(top = 32.dp, bottom = 12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                best.forEach { post -> Cover(artOf(model, mine, post.title, post.cover, post), post.title, 16.dp, Modifier.weight(1f).aspectRatio(2 / 3f).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button) { open("post/${Uri.encode(post.uri)}") }, titled = true, badge = score(post.tenths!!)) }
                repeat(4 - best.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (games.isNotEmpty()) Slab(Modifier.fillMaxWidth().padding(top = if (own) 12.dp else 24.dp)) {
            Figures(listOf(
                "${scored.size}" to if (scored.size == 1) "rating" else "ratings", games.count { it.words.isNotEmpty() }.let { "$it" to if (it == 1) "review" else "reviews" },
                (if (scored.isEmpty()) null else score(scored.map { it.tenths!! }.average().let { Math.round(it).toInt() })) to "average score",
            ))
            if (scored.size >= 3) Spread(spreadOf(scored.map { it.tenths!! }), null, Modifier.padding(top = 20.dp))
        }
        if (games.isNotEmpty()) Muted(if (own) "Counted from what you shared" else "Counted from what ${person.short} shared", Modifier.padding(top = 8.dp), Backlit.meta)

        if (!own) Together(model, state, person, posts)

        if (shown != null) {
            shown.goal?.let { GoalShown(it, Modifier.padding(top = 24.dp)) }
            if (shown.shelves.isNotEmpty()) ShelvesShown(model, mine, did, shown.shelves, open)
        }
        val reviews = posts.count { it.words.isNotEmpty() }
        val lists = posts.count { it.kind == Kind.LIST }
        if (reviews + lists > 0) Column(Modifier.fillMaxWidth().padding(top = 32.dp).acrylic()) {
            if (reviews > 0) OpenRow("Reviews", "$reviews", { open("person/$did/reviews") })
            if (reviews > 0 && lists > 0) Line()
            if (lists > 0) OpenRow("Lists", "$lists", { open("person/$did/lists") })
        }
        if (posts.isEmpty()) return@Page
        SectionTitle("Shared lately", Modifier.padding(top = 32.dp, bottom = 12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { posts.take(12).forEach { key(it.uri) { PostCard(model, people, mine, it, open) } } }
    }
}

/** The scores both gave, side by side. Worked out on this phone, so nobody else learns the user's. */
@Composable
private fun Together(model: BacklitViewModel, state: AppState, person: Person, posts: List<Post>) {
    val both = remember(posts, state.entries) { common(posts, state.entries.filter { it.game.tenths != null }.associate { core(it.game.title) to (it.game.id to it.game.tenths!!) }) }
    if (both.pairs.isEmpty()) return
    Row(Modifier.fillMaxWidth().padding(top = 32.dp, bottom = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        SectionTitle("You and ${person.short}", Modifier.weight(1f)); Muted(if (both.pairs.size == 1) "1 game in common" else "${both.pairs.size} games in common", style = Backlit.meta)
    }
    Slab(Modifier.fillMaxWidth()) {
        if (both.enough) both.average.let { apart ->
            Text(if (apart < 8) "You mostly agree, give or take ${score(Math.round(apart).toInt())}" else if (apart < 16) "You agree on some, ${score(Math.round(apart).toInt())} apart on average" else "You see games differently, ${score(Math.round(apart).toInt())} apart on average", style = Backlit.currentTitle)
        }
        if (both.pairs.size == 1) Versus(model, state, person, both.closest, null, both.enough)
        else { Versus(model, state, person, both.closest, "Closest", both.enough); Versus(model, state, person, both.furthest, "Furthest", true) }
    }
}

@Composable
private fun Versus(model: BacklitViewModel, state: AppState, person: Person, pair: Common.Pair, lead: String?, gap: Boolean) = Row(Modifier.fillMaxWidth().padding(top = if (gap) 16.dp else 0.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
    pair.gameId?.let(state::entry)?.let { Cover(model.covers.art(it.game), pair.title, 12.dp, Modifier.width(56.dp).aspectRatio(2 / 3f), small = true) }
    Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
        Text(if (lead == null) pair.title else "$lead: ${pair.title}", style = Backlit.item, maxLines = 2, overflow = TextOverflow.Ellipsis)
        listOf(Triple("You", pair.mine, Backlit.colors.main), Triple(person.short, pair.theirs, Backlit.colors.muted.copy(alpha = .6f))).forEach { (who, points, color) ->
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
            item { PageHeader(if (what == "lists") "Lists" else "Reviews", back) }
            items(posts, { it.uri }) { PostCard(model, people, mine, it, open) }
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
        PageHeader("Find people", back)
        SearchField(words, { words = it }, "Name or Bluesky handle", Modifier.fillMaxWidth())
        val wait = rememberWait()
        Column(Modifier.padding(top = 24.dp)) {
            if (typed.length >= 2) {
                val all = found?.getOrNull()
                if (found == null) Waiting("Searching", wait, Modifier.fillMaxWidth()) { FaintPeople(3) }
                else if (all == null) Muted("Bluesky did not answer. Try again in a moment", style = Backlit.body)
                else if (all.isEmpty()) Muted("Nobody on Bluesky has this name", style = Backlit.body)
                else all.forEachIndexed { i, one -> if (i > 0) HorizontalDivider(color = Backlit.colors.line); PersonRow(model, people, one.person, one.here, open) }
            } else {
                val now = suggested
                if (now == null) Waiting("Looking for people you know", wait, Modifier.fillMaxWidth()) { FaintPeople() }
                else Column(Modifier.after(wait)) {
                    if (now.fromBluesky.isEmpty() && now.followedBy == null) Muted("Nobody you follow on Bluesky uses Backlit yet", style = Backlit.body)
                    if (now.fromBluesky.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { SectionTitle("Already on your Bluesky", Modifier.weight(1f)); Muted("${now.fromBluesky.size}") }
                        Muted("Following someone here stays in Backlit", Modifier.padding(top = 4.dp, bottom = 8.dp))
                        now.fromBluesky.forEachIndexed { i, one -> if (i > 0) HorizontalDivider(color = Backlit.colors.line); PersonRow(model, people, one, true, open) }
                    }
                    now.followedBy?.let { (who, theirs) ->
                        SectionTitle("Followed by ${who.short}", Modifier.padding(top = if (now.fromBluesky.isEmpty()) 0.dp else 32.dp, bottom = 8.dp))
                        theirs.forEachIndexed { i, one -> if (i > 0) HorizontalDivider(color = Backlit.colors.line); PersonRow(model, people, one, true, open) }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 32.dp).acrylic().clickable(role = Role.Button) { model.social.invite() }.padding(20.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Icon(Icons.Link, null)
            Column(Modifier.weight(1f)) { Text("Invite someone", style = Backlit.item); Muted(if (model.social.home.isEmpty()) "Sends your handle" else "Sends your handle and a link to Backlit") }
            Icon(Icons.Next, null, tint = Backlit.colors.muted)
        }
    }
}

@Composable
private fun PersonRow(model: BacklitViewModel, people: SocialState, person: Person, here: Boolean, open: (String) -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 72.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Row(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).then(if (here) Modifier.clickable(role = Role.Button) { open("person/${person.did}") } else Modifier).padding(vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Face(person, 48)
        Column { Text(person.short, style = Backlit.item, maxLines = 1, overflow = TextOverflow.Ellipsis); Muted(if (here) person.at else "${person.at}, not on Backlit", maxLines = 1) }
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
internal fun WhoAmI(model: BacklitViewModel, people: SocialState, kept: String, open: (String) -> Unit) {
    val me = people.me
    var picking by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Box {
                OwnFace(me, kept, 72) { picking = true }
                Box(Modifier.align(Alignment.BottomEnd).size(24.dp).clip(CircleShape).background(Backlit.colors.ink), Alignment.Center) { Icon(Icons.Pen, null, Modifier.size(14.dp), tint = Backlit.colors.ground) }
            }
            Row(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button, onClickLabel = if (me == null) "Sign in" else "See your page as others do") { open(if (me == null) "join" else "person/${me.did}") }.padding(8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    if (me == null) {
                        Text("Sign in or sign up", style = Backlit.section)
                        Muted("Optional. Share games and see what others play", Modifier.padding(top = 2.dp))
                    } else {
                        Text(me.short, style = Backlit.currentTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Muted(me.at, maxLines = 1)
                        Muted(joinDetails("follows ${people.known.follows.size}", people.known.friends.size.let { if (it == 0) "" else if (it == 1) "1 friend" else "$it friends" }).replaceFirstChar(Char::uppercase), maxLines = 1)
                    }
                }
                Icon(Icons.Next, null, tint = Backlit.colors.muted)
            }
        }
        if (me != null && !people.signedIn) Ended(model, people)
    }
    if (picking) SheetFrame({ picking = false }) { leave -> FacePicker(model, people, kept, leave) }
}

/** The only place an account is asked for, and only reached from the profile. */
@Composable
fun JoinScreen(model: BacklitViewModel, state: AppState, joined: () -> Unit, back: () -> Unit) {
    val people by model.social.state.collectAsStateWithLifecycle()
    var handle by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(people.joined) { if (people.joined) joined() }
    DisposableEffect(Unit) { onDispose { model.social.forgetProblem() } }
    val best = remember(state.entries) { state.entries.filter { it.game.tenths != null }.sortedByDescending { it.game.tenths }.take(3) }
    val go = { if (handle.isNotBlank() && !people.joining) model.social.join(handle) }
    Page {
        PageHeader("", back)
        if (best.size == 3) Row(Modifier.padding(bottom = 32.dp), Arrangement.spacedBy(12.dp)) { best.forEach { Cover(model.covers.art(it.game), it.game.title, 20.dp, Modifier.weight(1f).aspectRatio(2 / 3f), titled = true, badge = score(it.game.tenths!!)) } }
        ScreenTitle("Follow what others play")
        Column(Modifier.padding(top = 16.dp)) {
            listOf(
                Triple(Icons.Talk, "Posts stay in Backlit", "Nothing is posted to Bluesky unless you say so"), Triple(Icons.Phone, "Your library stays on this phone", "Only what you share goes online"),
                Triple(Icons.Lock, "Friends only when you want it", "Other posts are not secret, only kept off Bluesky"),
            ).forEachIndexed { i, (icon, title, under) ->
                if (i > 0) HorizontalDivider(color = Backlit.colors.line)
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), Arrangement.spacedBy(16.dp)) { Icon(icon, null); Column { Text(title, style = Backlit.item); Muted(under, Modifier.padding(top = 2.dp)) } }
            }
        }
        OutlinedTextField(
            handle, { handle = it.take(300); model.social.forgetProblem() }, Modifier.fillMaxWidth().padding(top = 16.dp), label = { Text("Your Bluesky handle") }, placeholder = { Text("name.bsky.social") }, singleLine = true, isError = people.joinProblem != null,
            supportingText = people.joinProblem?.let { problem -> { Text(wordsFor(problem)) } }, shape = RoundedCornerShape(24.dp), textStyle = Backlit.body,
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, false, KeyboardType.Uri, ImeAction.Go), keyboardActions = KeyboardActions(onGo = { go() }),
        )
        MainButton(if (people.joining) "Opening Bluesky" else "Continue on Bluesky", { go() }, Modifier.fillMaxWidth().padding(top = 16.dp), handle.isNotBlank() && !people.joining)
        TextButton({ model.social.join(null) }, Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp), !people.joining) { Text("Create a free account", color = Backlit.colors.ink) }
        Muted("Everything else in Backlit works without an account. A sign-in lasts about two weeks.", Modifier.padding(top = 8.dp), Backlit.meta)
    }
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
        Muted(if (people.known.friendsWork == false) "Your Bluesky server does not offer friends-only posts yet." else "You follow ${people.known.follows.size} on Backlit. " + (people.known.friends.size.let { if (it == 1) "One of them follows" else "$it of them follow" }) + " you back and can see what you share with friends.", Modifier.padding(top = 12.dp, bottom = 16.dp))
        QuietButton("Sign out", { model.social.leave(false) {} }, Modifier.fillMaxWidth())
        QuietButton("Delete what I shared and sign out", { asking = true }, Modifier.fillMaxWidth().padding(top = 8.dp), people.signedIn)
    }
    if (people.known.blocked.isNotEmpty()) Slab(Modifier.fillMaxWidth()) {
        SectionTitle("Blocked")
        people.known.blocked.forEach { did -> Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { val who = people.person(did); Face(who, 32); Text(who.short, Modifier.weight(1f), style = Backlit.item); Pill("Unblock", { model.social.unblock(did) }, does = "Unblock ${who.short}") } }
    }
    if (asking) AlertDialog(
        { asking = false }, title = { Text("Delete what you shared?") },
        text = { Text("This deletes every post, comment, like and follow you made in Backlit, and cannot be undone. Posts you also made on Bluesky stay there. Your library on this phone is not touched.") },
        confirmButton = { TextButton({ asking = false; model.social.leave(true) {} }) { Text("Delete and sign out", color = Backlit.colors.ink) } },
        dismissButton = { TextButton({ asking = false }) { Text("Cancel", color = Backlit.colors.ink) } },
    )
}
