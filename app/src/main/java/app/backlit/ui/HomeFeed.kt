package app.backlit.ui

import androidx.compose.foundation.selection.selectableGroup
import app.backlit.tr
import app.backlit.social.Leaning
import app.backlit.social.arranged
import app.backlit.social.bundled
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.*
import app.backlit.social.SocialState
import app.backlit.social.Trouble
import java.time.LocalDate

/** Where the app opens, with what is new: for someone who joined, what people shared, and for everyone else, what their own library has to say today. */
@Composable
fun HomeScreen(
    model: BacklitViewModel, state: AppState, people: SocialState, openGame: (Long, String) -> Unit, openSheet: (Sheet) -> Unit,
    openAdd: () -> Unit, openSettings: () -> Unit, open: (String) -> Unit, openLibrary: () -> Unit,
) {
    val today = LocalDate.now().toEpochDay()
    val backlog = state.entries.count { it.game.shelf == Shelf.BACKLOG }
    val play = remember { !model.entrancePlayed }
    LaunchedEffect(Unit) { model.entrancePlayed = true }
    val crash by model.crash.collectAsStateWithLifecycle()
    val update by model.update.collectAsStateWithLifecycle()
    val copy by model.vault.collectAsStateWithLifecycle()
    val waits = update.ready?.takeIf { model.updateNeedsTap(state.preferences) }?.let { Notice.NewVersion(it, update.failed) }
    val notice = noticeFor(state.preferences, state.entries.size, crash != null, waits = waits, newer = model.updated, account = noticeFor(state.preferences, state.entries.size, people, copy), kept = copy.safe || copy.on)
    // One question at a time.
    val asked = if (notice == null && state.preferences.shows(Extra.QUIET)) state.seen.quiet(today).firstOrNull { it.entry.game.id != state.preferences.timer?.gameId } else null
    val memories = remember(state.entries, state.preferences.hidden, today) { if (state.preferences.shows(Extra.MEMORIES)) state.entries.memories(LocalDate.ofEpochDay(today)) else emptyList() }
    val wishes = remember(state.seen, today) { state.seen.wishesNow(today) }
    val last = remember(state.seen) { state.seen.mapNotNull { e -> e.playthroughs.mapNotNull { it.playthrough.takeIf { p -> p.state == PlayState.FINISHED }?.endDay }.maxOrNull()?.let { e to it } }.maxByOrNull { it.second }?.first }
    val mine = rememberMine(state)
    if (people.joined) LaunchedEffect(Unit) { model.social.refresh() }
    val fits = Modifier.widthIn(max = 600.dp)

    val gear = @Composable { RoundAction(Icons.Settings, tr("Settings"), openSettings) }
    // What starts the page for someone who has not joined shares its line with the button.
    val first = if (memories.isNotEmpty()) "memories" else if (wishes.isNotEmpty()) "wishes" else if (backlog > 0) "ahead" else null
    fun endOf(part: String): (@Composable () -> Unit)? = gear.takeIf { !people.joined && notice == null && asked == null && first == part }

    fun LazyListScope.own() {
        if (people.joined) item(key = "head") { FeedLine(people, { model.social.setEveryone(it) }, open, openSettings, fits) }
        else if (notice != null || asked != null || first == null) item(key = "head") { Box(fits) { TopLine(null) { gear() } } }
        if (notice != null) item(key = "notice") { NoticeOf(model, notice, open, fits.then(entrance(play, 60))) }
        if (asked != null) item(key = "quiet") { QuietCard(model, asked, { openGame(asked.entry.game.id, "home") }, { openSheet(Sheet(Sheet.Kind.DROP, asked.entry.game.id)) }, fits.then(entrance(play, 120))) }
    }
    fun LazyListScope.library() {
        if (memories.isNotEmpty()) item(key = "memories") { Memories(model, memories, { openGame(it, "home") }, fits.then(entrance(play, 120)), endOf("memories")) }
        if (people.joined) return
        if (wishes.isNotEmpty()) item(key = "wishes") { Wishes(model, wishes, today, { openGame(it, "home") }, fits.padding(top = if (first == "wishes") 0.dp else 8.dp).then(entrance(play, 120)), endOf("wishes")) }
        if (backlog > 0) item(key = "ahead") { NextUp(model, state, { openGame(it, "home") }, { openSheet(Sheet(Sheet.Kind.START, it)) }, open, fits.padding(top = if (first == "ahead") 0.dp else 8.dp).then(entrance(play, 120)), endOf("ahead")) }
        if (last != null) item(key = "last") { LastOne(model, last, { openGame(last.game.id, "home") }, fits.padding(top = 8.dp).then(entrance(play, 180))) }
        if (state.entries.isEmpty()) item(key = "none") { Empty(tr("Your shelves are empty"), "", fits.then(entrance(play, 60))) { MainButton(tr("Add a game"), openAdd) } }
        // Someone with nothing to wait for and nothing to look back on yet.
        else if (backlog == 0 && wishes.isEmpty() && memories.isEmpty() && notice == null && asked == null) item(key = "none") {
            Empty(tr("Nothing new today"), tr("Wishlist sales, what to play next and memories show up here."), fits.then(entrance(play, 60))) { MainButton(tr("Open the Library"), openLibrary) }
        }
    }
    val wait = rememberWait()
    val feed by model.social.lines.collectAsStateWithLifecycle()
    fun LazyListScope.feed() {
        if (!people.joined) return
        val lines = feed ?: return
        if (!people.signedIn) item(key = "ended") { Box(fits) { Ended(model, people) } }
        else if (people.trouble == Trouble.OFFLINE && !people.busy) item(key = "trouble") { Muted(tr("Some posts may be missing. Pull down to try again."), fits) }
        if (lines.isEmpty()) item(key = "empty") {
            if (people.busy) Waiting(tr("Looking for what is new"), wait, fits.fillMaxWidth().padding(top = 8.dp)) { FaintPosts() }
            else if (people.known.everyone || people.known.follows.isNotEmpty()) Empty(tr("Nothing shared yet"), tr("To share a game, open its menu."), fits) { MainButton(tr("Find people"), { open("people") }, Modifier.fillMaxWidth()) }
            else Empty(tr("Nobody to follow yet"), "", fits) { MainButton(tr("Find people"), { open("people") }, Modifier.fillMaxWidth()) }
        }
        items(lines, { it.key }) { some -> Box(fits.outset(12.dp).padding(bottom = 4.dp).after(wait)) { if (some.posts.size > 1) RatedPost(model, people, mine, some.posts, open) else FeedPost(model, people, mine, some.first, open) } }
        if (people.known.everyone && people.known.next != null && lines.isNotEmpty()) item(key = "more") {
            // Reaching the end asks for the next page, and so does its arrival when all of it is hidden.
            LaunchedEffect(people.known.next) { model.social.more() }
            Box(fits.fillMaxWidth().heightIn(min = 48.dp), Alignment.Center) {
                if (people.stuck && !people.further) Pill(tr("Older posts did not load. Try again"), { model.social.more() }) else Waiting(tr("Loading older posts"), wait, Modifier.fillMaxWidth()) { FaintPosts(1) }
            }
        }
    }

    val list = rememberLazyListState()
    OnAgain(Tab.HOME) { list.toTop() }
    val page = @Composable { LazyColumn(Modifier.fillMaxSize(), list, tabPadding(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) { own(); library(); feed() } }
    val pulling by model.pulling.collectAsStateWithLifecycle()
    PullToRefreshBox(pulling || people.busy && people.known.readAt > 0, model::refreshHome, Modifier.fillMaxSize()) { page() }
}

/** What of the feed is shown, with the page's buttons at its end. Where that is too narrow, or the letters are large, the choice has a line of its own. */
@Composable
private fun FeedLine(people: SocialState, setEveryone: (Boolean) -> Unit, open: (String) -> Unit, openSettings: () -> Unit, modifier: Modifier) = BoxWithConstraints(modifier.fillMaxWidth()) {
    // The two words grow with the text, and the buttons do not.
    val beside = maxWidth >= 150.dp * LocalDensity.current.fontScale + 150.dp
    val choice = @Composable { m: Modifier -> Row(m.selectableGroup(), Arrangement.spacedBy(20.dp)) { WordTab(tr("Everyone"), people.known.everyone, Role.RadioButton) { setEveryone(true) }; WordTab(tr("Following"), !people.known.everyone, Role.RadioButton) { setEveryone(false) } } }
    val actions = @Composable {
        Bell(people.fresh) { open("activity") }
        IconAction(Icons.PersonAdd, tr("Find people"), { open("people") })
        IconAction(Icons.Settings, tr("Settings"), openSettings)
    }
    if (beside) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { choice(Modifier.weight(1f)); actions() }
    else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { TopLine(null) { actions() }; choice(Modifier) }
}

/** From far down it jumps the most of the way, so it never takes long. */
internal suspend fun LazyListState.toTop() { if (firstVisibleItemIndex > 6) scrollToItem(6); animateScrollToItem(0) }

/** What to play after this: the user's own queue, or else what they added last. */
@Composable
private fun NextUp(model: BacklitViewModel, state: AppState, openGame: (Long) -> Unit, start: (Long) -> Unit, open: (String) -> Unit, modifier: Modifier, end: (@Composable () -> Unit)?) = Column(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
    val queue = remember(state.entries) { state.entries.upNext() }
    val backlog = remember(state.entries) { state.entries.filter { it.game.shelf == Shelf.BACKLOG }.sortedByDescending { it.game.id } }
    TopLine(if (queue.isEmpty()) tr("From your backlog") else tr("Up next")) {
        val pick = queue.isEmpty() && backlog.size > 1
        TextButton({ open("pick") }, Modifier.offset(x = if (end == null) 12.dp else 0.dp).heightIn(min = 48.dp)) { Text(if (pick) tr("Pick for me") else if (queue.isEmpty()) tr("Line up") else tr("Change"), color = Backlit.colors.ink, style = Backlit.nav) }
        end?.invoke()
    }
    val games = queue.ifEmpty { backlog }
    games.firstOrNull()?.let { entry ->
        val game = entry.game
        val touch = remember(game.id) { MutableInteractionSource() }
        val art = model.covers.art(game)
        ArtCard(art, art.scenes, Modifier.travels("home-${game.id}").pressScale(touch).clip(RoundedCornerShape(CARD)).opens(touch, null) { openGame(game.id) }.semantics { text = AnnotatedString(game.title) }) {
            GameTitle(game.title, listOf(36, 30, 24), color = OnShade, isHeading = false)
            val facts = joinDetails(kinds(game.genres), game.lengthHours?.let { tr("about {1}\u00A0h", it) }).replaceFirstChar(Char::uppercase)
            if (facts.isNotEmpty()) Muted(facts, Modifier.padding(top = 4.dp))
            MainButton(tr("Start"), { start(game.id) }, Modifier.padding(top = 12.dp, bottom = 12.dp), icon = Icons.Play)
        }
    }
    if (games.size > 1) Strip(12.dp) {
        items(games.drop(1).take(10), { it.game.id }) { entry ->
            val touch = remember { MutableInteractionSource() }
            Cover(model.covers.art(entry.game), entry.game.title, 18.dp, Modifier.travels("home-${entry.game.id}").pressScale(touch).width(112.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(18.dp)).opens(touch, null) { openGame(entry.game.id) }.semantics { text = AnnotatedString(entry.game.title) }, titled = true)
        }
    }
}

/** What was finished last. Nothing new, and still the nicest thing on a quiet day. */
@Composable
private fun LastOne(model: BacklitViewModel, entry: GameEntry, open: () -> Unit, modifier: Modifier) = Column(modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    val game = entry.game
    SectionTitle(tr("Finished last"))
    Row(Modifier.fillMaxWidth().acrylic().clickable(onClickLabel = tr("Open game"), role = Role.Button, onClick = open).padding(start = 12.dp, end = 20.dp, top = 12.dp, bottom = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Cover(model.covers.art(game), game.title, 12.dp, Modifier.size(48.dp, 64.dp), small = true)
        Column(Modifier.weight(1f)) {
            Text(game.title, style = Backlit.item, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val on = entry.playthroughs.mapNotNull { it.playthrough.takeIf { p -> p.state == PlayState.FINISHED }?.endDay }.maxOrNull()
            Muted(joinDetails(on?.let(::day), entry.minutes.takeIf { it > 0 }?.let { tr("{1} played", hours(it)) }), Modifier.padding(top = 2.dp))
        }
        game.tenths?.let { Text(score(it), style = Backlit.numeral(24), maxLines = 1) }
    }
}

/** Wishes worth a word today: the ones on sale, then what comes out within two months. */
internal fun List<GameEntry>.wishesNow(today: Long): List<GameEntry> = filter { it.game.shelf == Shelf.WISHLIST }.let { all ->
    (all.filter { it.game.onSale } + all.filter { !it.game.onSale && (it.game.releasedOn ?: 0) in today..today + 60 }.sortedBy { it.game.releasedOn }).take(3)
}

@Composable
private fun Wishes(model: BacklitViewModel, wishes: List<GameEntry>, today: Long, open: (Long) -> Unit, modifier: Modifier, end: (@Composable () -> Unit)?) = Column(modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    if (end == null) SectionTitle(tr("From your wishlist")) else TopLine(tr("From your wishlist")) { end() }
    Column(Modifier.fillMaxWidth().acrylic()) {
        wishes.forEachIndexed { i, entry ->
            val game = entry.game
            if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = Backlit.colors.line)
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { open(game.id) }.padding(start = 12.dp, end = 20.dp, top = 12.dp, bottom = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Cover(model.covers.art(game), game.title, 12.dp, Modifier.size(48.dp, 64.dp), small = true)
                Column(Modifier.weight(1f)) {
                    Text(game.title, style = Backlit.item, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Muted(if (game.onSale) tr("{1}, was {2}", money(game.price!!, game.currency), money(game.fullPrice!!, game.currency)) else release(game.releasedOn!!, LocalDate.ofEpochDay(today)), Modifier.padding(top = 2.dp))
                }
            }
        }
    }
}
