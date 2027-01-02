package app.backlit.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.*
import app.backlit.social.Post
import app.backlit.social.SocialState
import app.backlit.tr
import app.backlit.trn
import java.time.LocalDate
import kotlin.random.Random

/** Where the app opens: what is being played, one game from the backlog, and games the user may like, each with the reason why. */
@Composable
fun HomeScreen(
    model: BacklitViewModel, state: AppState, people: SocialState, openGame: (Long, String) -> Unit, openSheet: (Sheet) -> Unit,
    openSearch: () -> Unit, openSettings: () -> Unit, open: (String) -> Unit,
) {
    val today = LocalDate.now().toEpochDay()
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
    val backlog = remember(state.seen) { state.seen.any { it.game.shelf == Shelf.BACKLOG } }
    val ideas by model.ideas.collectAsStateWithLifecycle()
    LaunchedEffect(today) { model.suggest() }
    if (people.joined) LaunchedEffect(Unit) { model.social.refresh().join(); model.social.tastes() }
    val mine = rememberMine(state)
    val loved = rememberLoved(model, state, people)
    val fits = Modifier.widthIn(max = 600.dp)
    val from = ideas.from?.let(state::entry)?.takeIf { ideas.because.isNotEmpty() }

    // The first section shares its line with the button.
    val gear = @Composable { RoundAction(Icons.Settings, tr("Settings"), openSettings) }
    val first = if (notice != null || asked != null) null else if (state.playing.isNotEmpty()) "playing" else if (backlog) "ahead" else null
    fun LazyListScope.part(key: String, content: @Composable (end: (@Composable () -> Unit)?) -> Unit) = item(key = key) { Box(fits.padding(top = if (key == first) 0.dp else 12.dp).then(entrance(play, 60))) { content(gear.takeIf { key == first }) } }

    val list = rememberLazyListState()
    OnAgain(Tab.HOME) { list.toTop() }
    val pulling by model.pulling.collectAsStateWithLifecycle()
    PullToRefreshBox(pulling, { model.refreshHome(); model.suggest(again = true) }, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), list, tabPadding(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (first == null) item(key = "head") { Box(fits) { TopLine(null) { gear() } } }
            if (notice != null) item(key = "notice") { NoticeOf(model, notice, open, fits.then(entrance(play, 60))) }
            if (asked != null) item(key = "quiet") { QuietCard(model, asked, { openGame(asked.entry.game.id, "home") }, { openSheet(Sheet(Sheet.Kind.DROP, asked.entry.game.id)) }, fits.then(entrance(play, 60))) }
            if (state.entries.isEmpty()) item(key = "none") { Empty(tr("Your shelves are empty"), "", fits.then(entrance(play, 60))) { MainButton(tr("Add a game"), openSearch) } }
            if (state.playing.isNotEmpty()) part("playing") { end -> NowPlaying(model, state, { openGame(it, "now") }, openSheet, end) }
            if (backlog) part("ahead") { end -> FromBacklog(model, state, { openGame(it, "home") }, { openSheet(Sheet(Sheet.Kind.START, it)) }, open, end) }
            if (from != null) part("because") { _ ->
                val score = from.game.tenths
                IdeaRow(model, state, if (score != null) tr("Because you gave {1} {2}", from.game.title, score(score)) else tr("Because you played {1}", from.game.title), ideas.because, open = open)
            }
            if (wishes.isNotEmpty()) part("wishes") { _ -> Wishes(model, wishes, today) { openGame(it, "home") } }
            if (ideas.liked.isNotEmpty()) part("liked") { _ -> IdeaRow(model, state, tr("You like {1} games", ideas.liking), ideas.liked, open = open) }
            if (loved != null) part("loved") { _ ->
                Section(if (loved.alike) tr("Loved by people who score like you") else tr("Loved by people you follow")) {
                    items(loved.posts, { it.uri }) { post -> IdeaCover(model, state, post.title, artOf(model, mine, post.title, post.cover, post), gameOf(post), "${people.person(post.by).short} ${score(post.tenths!!)}", open) }
                }
            }
            if (memories.isNotEmpty()) part("memories") { _ -> Memories(model, memories, { openGame(it, "home") }) }
            if (ideas.climbed.isNotEmpty()) part("popular") { _ ->
                Section(tr("Popular this week"), tr("on Steam")) { items(ideas.climbed, { it.game.appId }) { (shop, by) -> IdeaCover(model, state, shop.title, shopArt(model, shop), shop.game, trn(by, "Up 1 place", "Up {n} places"), open) } }
            }
        }
    }
}

/** From far down it jumps the most of the way, so it never takes long. */
internal suspend fun LazyListState.toTop() { if (firstVisibleItemIndex > 6) scrollToItem(6); animateScrollToItem(0) }

/** What is being played, a small card for each. The large picture of it is in the Library. */
@Composable
private fun NowPlaying(model: BacklitViewModel, state: AppState, open: (Long) -> Unit, openSheet: (Sheet) -> Unit, end: (@Composable () -> Unit)?) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
    TopLine(tr("Playing")) { end?.invoke() }
    val playing = state.playing
    BoxWithConstraints {
        // The next one shows at the edge, so it is plain that there are more.
        val wide = if (playing.size == 1) maxWidth else (maxWidth - 64.dp).coerceAtMost(340.dp)
        Strip(8.dp) { items(playing, { it.game.id }) { entry -> PlayingCard(model, state, entry, Modifier.width(wide), { open(entry.game.id) }, openSheet) } }
    }
}

@Composable
private fun PlayingCard(model: BacklitViewModel, state: AppState, entry: GameEntry, modifier: Modifier, open: () -> Unit, openSheet: (Sheet) -> Unit) {
    val game = entry.game
    val touch = remember { MutableInteractionSource() }
    val timer = state.preferences.timer?.takeIf { it.gameId == game.id }
    val counted = state.preferences.countedBy(entry) != null
    val log = { openSheet(Sheet(Sheet.Kind.LOG, game.id)) }
    Row(modifier.pressScale(touch).height(IntrinsicSize.Min).acrylic().opens(touch, { openSheet(Sheet(Sheet.Kind.QUICK, game.id)) }, open = open), verticalAlignment = Alignment.CenterVertically) {
        Cover(model.covers.art(game), game.title, 0.dp, Modifier.travels("now-${game.id}").width(76.dp).fillMaxHeight().heightIn(min = 112.dp), small = true)
        Column(Modifier.weight(1f).padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 6.dp)) {
            Text(game.title, style = Backlit.item, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val minutes = entry.current?.minutes ?: 0
            Muted(
                if (timer != null) clock(rememberMillis(timer)).let { if (timer.paused) tr("Paused at {1}", it) else it }
                else joinDetails(if (minutes > 0) hours(minutes) else tr("Just started"), entry.lastPlayedOn?.takeIf { minutes > 0 }?.let { tr("last played {1}", day(it).midway()) }),
                Modifier.padding(top = 2.dp), Backlit.meta, 1,
            )
            Row(Modifier.padding(top = 2.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                SmallButton(if (timer != null) tr("Stop and log") else if (counted) tr("Add a note") else tr("Log"), { if (timer != null) model.pauseTimer(); log() }, main = true)
                // One tap is enough for a day like any other.
                val usual = entry.quickMinutes().let { it.getOrNull(1) ?: it.firstOrNull() }?.takeIf { timer == null && !counted && entry.current != null }
                if (usual != null) SmallButton("+${exactly(usual)}", { model.logNow(entry, usual) }, does = tr("Log {1} for today", exactly(usual)))
            }
        }
    }
}

/** 36 dp to look at and 48 dp to touch. */
@Composable
private fun SmallButton(label: String, act: () -> Unit, main: Boolean = false, does: String? = null) = Box(Modifier.clip(RoundedCornerShape(18.dp)).clickable(role = Role.Button, onClick = act).heightIn(min = 48.dp).then(if (does != null) Modifier.semantics { contentDescription = does } else Modifier), Alignment.Center) {
    val c = Backlit.colors
    Box((if (main) Modifier.clip(RoundedCornerShape(18.dp)).background(c.main) else Modifier.control(18.dp)).heightIn(min = 36.dp).padding(horizontal = 16.dp, vertical = 6.dp), Alignment.Center) { Text(label, color = if (main) c.onMain else c.ink, style = Backlit.nav, maxLines = 1) }
}

/** One game from the backlog, and another for whoever does not feel like it. What the user lined up goes first. */
@Composable
private fun FromBacklog(model: BacklitViewModel, state: AppState, openGame: (Long) -> Unit, start: (Long) -> Unit, open: (String) -> Unit, end: (@Composable () -> Unit)?) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
    // The same order for as long as the app runs, so nothing changes under the finger.
    val seed = rememberSaveable { Random.nextInt() }
    var at by rememberSaveable { mutableIntStateOf(0) }
    val lead = remember(state.entries) { state.entries.upNext().firstOrNull { it.game.shelf == Shelf.BACKLOG }?.game?.id }
    val picks = remember(state.seen, lead) { Picks.of(state.seen, Room.ANY, Mood.ANY, seed).sortedBy { it.entry.game.id != lead } }
    val ahead = remember(state.entries) { Forecast(state.entries, LocalDate.now().toEpochDay()) }
    val entry = picks.getOrNull(if (picks.isEmpty()) 0 else at % picks.size)?.entry ?: return@Column
    val game = entry.game
    TopLine(if (game.id == lead) tr("Up next") else tr("From your backlog")) {
        TextButton({ open("pick") }, Modifier.offset(x = if (end == null) 12.dp else 0.dp).heightIn(min = 48.dp)) { Text(tr("Time and mood"), color = Backlit.colors.muted, style = Backlit.nav) }
        end?.invoke()
    }
    val touch = remember(game.id) { MutableInteractionSource() }
    val art = model.covers.art(game)
    ArtCard(art, art.scenes, Modifier.travels("home-${game.id}").pressScale(touch).clip(RoundedCornerShape(CARD)).opens(touch, null) { openGame(game.id) }.semantics { text = AnnotatedString(game.title); liveRegion = LiveRegionMode.Polite }) {
        GameTitle(game.title, listOf(36, 30, 24), color = OnShade, isHeading = false)
        val fits = ahead.weekend >= 60 && entry.leftFor(ahead.tempo)?.let { it <= ahead.weekend } == true
        val facts = joinDetails(kinds(game.genres), game.lengthHours?.let { tr("about {1}\u00A0h", it) }).replaceFirstChar(Char::uppercase)
        val said = listOfNotNull(facts.ifEmpty { null }, tr("Fits this weekend").takeIf { fits })
        if (said.isNotEmpty()) Muted(if (said.size > 1) "${said[0]}. ${said[1]}" else said[0], Modifier.padding(top = 4.dp))
        Buttons(Modifier.padding(top = 12.dp, bottom = 12.dp)) {
            MainButton(tr("Start"), { start(game.id) }, icon = Icons.Play)
            if (picks.size > 1) QuietButton(tr("Another"), { at = (at + 1) % picks.size }, icon = Icons.Shuffle)
        }
    }
}

/** A row of covers under a title that says why they are here. */
@Composable
private fun Section(title: String, beside: String? = null, covers: LazyListScope.() -> Unit) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) { SectionTitle(title, Modifier.weight(1f).alignByBaseline()); if (beside != null) Muted(beside, Modifier.alignByBaseline()) }
    Strip(8.dp, align = Alignment.Top, content = covers)
}

@Composable
private fun IdeaRow(model: BacklitViewModel, state: AppState, title: String, games: List<ShopGame>, open: (String) -> Unit) {
    // One that is added stays with a check on it until the page is opened again, so the row does not jump.
    val shown = remember(games) { games.filter { state.entries.having(it.game) == null }.take(12) }
    if (shown.isNotEmpty()) Section(title) { items(shown, { it.appId }) { shop -> IdeaCover(model, state, shop.title, shopArt(model, shop), shop.game, null, open) } }
}

@Composable
internal fun shopArt(model: BacklitViewModel, shop: ShopGame): GameArt = remember(shop.appId) { artOf(shop.title, shop.game.coverUrl) }

/** The page of a game that is not in the library. */
internal fun pageOf(game: Game) = "look/${Uri.encode(game.title)}?year=${game.year ?: 0}&igdb=${game.igdbId ?: 0}&steam=${game.priceId ?: 0}"

/** One suggestion: its cover with a button that puts it in the backlog, its name, and who or what speaks for it. */
@Composable
private fun IdeaCover(model: BacklitViewModel, state: AppState, title: String, art: GameArt, game: Game, said: String?, open: (String) -> Unit) = Column(Modifier.width(112.dp)) {
    val had = remember(state.entries, game) { state.entries.having(game)?.game?.id }
    val look = { open(if (had != null) "game/$had?from=shelf" else pageOf(game)) }
    AddableCover(Tile(title, art, game, null, said), had != null, Shelf.BACKLOG, { if (had != null) look() else model.addAndStay(game.copy(shelf = Shelf.BACKLOG), suggestedPlatform(game, state), 0) { } }, look)
    // Read out with the cover already.
    Column(Modifier.clearAndSetSemantics {}.padding(top = 8.dp, end = 4.dp)) {
        Text(title, style = Backlit.secondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (said != null) Muted(said, style = Backlit.meta, maxLines = 1)
    }
}

/** [posts] are good scores for games the user does not have. [alike] tells whether they are by people who score like the user, or only by those they follow. */
internal class Loved(val posts: List<Post>, val alike: Boolean)

@Composable
private fun rememberLoved(model: BacklitViewModel, state: AppState, people: SocialState): Loved? {
    if (!people.joined) return null
    val near = rememberAlike(state, people, people.known.posts.keys + people.tastes.keys)
    val mine = rememberMine(state)
    return remember(people.known, people.tastes, near, mine) {
        val close = near.filterValues { it >= ALIKE }.keys.filter { !people.known.hidden(it) }.flatMap { people.tastes[it] ?: people.postsBy(it) }.lovedOnes(people) { mine.find(it) != null }
        if (close.size >= 3) Loved(close, true)
        else people.known.follows.filter { !people.known.hidden(it) }.flatMap { people.postsBy(it) }.lovedOnes(people) { mine.find(it) != null }.takeIf { it.isNotEmpty() }?.let { Loved(it, false) }
    }
}

/** Nine or better, one post for each game, and none the user has. */
internal fun List<Post>.lovedOnes(people: SocialState, has: (String) -> Boolean): List<Post> = filter { it.ofGame && (it.tenths ?: 0) >= 90 && !people.known.quiet(it) && !has(it.title) }
    .sortedWith(compareByDescending<Post> { it.tenths }.thenByDescending { it.at }).distinctBy { it.about }.take(12)

/** Wishes worth a word today: the ones on sale, then what comes out within two months. */
internal fun List<GameEntry>.wishesNow(today: Long): List<GameEntry> = filter { it.game.shelf == Shelf.WISHLIST }.let { all ->
    (all.filter { it.game.onSale } + all.filter { !it.game.onSale && (it.game.releasedOn ?: 0) in today..today + 60 }.sortedBy { it.game.releasedOn }).take(3)
}

@Composable
private fun Wishes(model: BacklitViewModel, wishes: List<GameEntry>, today: Long, open: (Long) -> Unit) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    SectionTitle(tr("From your wishlist"))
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
