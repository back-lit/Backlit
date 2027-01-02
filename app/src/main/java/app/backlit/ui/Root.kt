package app.backlit.ui

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import app.backlit.mark
import app.backlit.tr
import android.os.Build
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.ripple
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.backlit.data.Volume
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.Extra
import app.backlit.data.Library
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlin.math.abs
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.compose.runtime.mutableIntStateOf

/** A bottom sheet, by kind and record. Saved as text so a rotation keeps it open. */
data class Sheet(val kind: Kind, val id: Long) {
    enum class Kind { LOG, SESSION, FINISH, START, PLAYTHROUGH, DETAILS, LISTS, COVER, RELEASE, QUICK, HELD, PROGRESS, COPY, DROP, PARTS, PARENT, STEP, MATCH, MERGE, LINKS, RATE }

    companion object {
        val Saver = Saver<Sheet?, String>(
            save = { it?.let { s -> "${s.kind}:${s.id}" } ?: "" },
            restore = { if (it.isEmpty()) null else Sheet(Kind.valueOf(it.substringBefore(':')), it.substringAfter(':').toLong()) },
        )
    }
}

enum class Tab(val english: String, val icon: ImageVector) {
    HOME(mark("Home"), Icons.Home), LIBRARY(mark("Library"), Icons.Library),
    /** The diary and the statistics, for everyone, and with them what the user shared or the way to sign in. */
    PROFILE(mark("Profile"), Icons.Person),;

    val label get() = tr(english)
}

@OptIn(ExperimentalSharedTransitionApi::class)
private val LocalShared = compositionLocalOf<SharedTransitionScope?> { null }
private val LocalStage = compositionLocalOf<AnimatedVisibilityScope?> { null }

/** Lets a cover travel between a list and the game page. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.travels(key: String): Modifier {
    val shared = LocalShared.current ?: return this
    val stage = LocalStage.current ?: return this
    return with(shared) {
        this@travels.sharedElement(rememberSharedContentState(key), stage, boundsTransform = { _, _ -> Springs.travel })
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Root(model: BacklitViewModel, state: AppState, clock: RoomClock) {
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val at by nav.currentBackStackEntryAsState()
    // The library has a second bar above the tabs, and messages make room for it.
    var lifted by remember { mutableStateOf(false) }
    var sheet by rememberSaveable(stateSaver = Sheet.Saver) { mutableStateOf(null) }
    val kept = rememberSaveableStateHolder()

    LaunchedEffect(Unit) {
        // One after the other. Nobody waits long for the next, and everybody has the time to take something back.
        while (true) {
            val message = model.waiting.first { it.isNotEmpty() }.first()
            val hurry = launch { delay(if (message.undo != null) 4_000 else 1_500); model.waiting.first { it.size > 1 }; snackbar.currentSnackbarData?.dismiss() }
            val result = snackbar.showSnackbar(
                message.text, if (message.undo != null) message.label else null,
                duration = if (message.undo != null) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            hurry.cancel()
            model.said(message)
            if (result == SnackbarResult.ActionPerformed) model.undo(message)
        }
    }

    val logRequest by model.logRequest.collectAsStateWithLifecycle()
    LaunchedEffect(logRequest) {
        val id = logRequest ?: return@LaunchedEffect
        model.logRequest.value = null
        if (state.entry(id) != null) sheet = Sheet(Sheet.Kind.LOG, id)
    }

    // A second tap while the page is still fading out must not close the page beneath it.
    val back: () -> Unit = {
        if (nav.currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED) nav.popBackStack()
    }
    val open = { route: String -> nav.navigate(route) { launchSingleTop = true } }
    val openGame = { id: Long, from: String ->
        // Only these are lists with an order of their own.
        if (from != "library" && from != "playing" && from != "home") model.around = emptyList()
        nav.navigate("game/$id?from=$from") { launchSingleTop = true }
    }

    // Some of what a button asks for needs no sheet.
    val ask: (Sheet?) -> Unit = { next ->
        val on = next?.takeIf { it.kind == Sheet.Kind.START }?.let { state.entry(it.id) }?.let(::usualPlatform)
        sheet = next?.takeIf { it.kind != Sheet.Kind.FINISH && it.kind != Sheet.Kind.RATE && on == null }
        if (on != null) model.start(next.id, on)
        else if (next?.kind == Sheet.Kind.FINISH) model.finish(next.id)
        else if (next?.kind == Sheet.Kind.RATE) open("review/${next.id}")
    }

    val openRequest by model.openRequest.collectAsStateWithLifecycle()
    LaunchedEffect(openRequest) {
        val id = openRequest ?: return@LaunchedEffect
        model.openRequest.value = null
        if (state.entry(id) != null) openGame(id, "reminder")
    }

    val recapRequest by model.recapRequest.collectAsStateWithLifecycle()
    LaunchedEffect(recapRequest) {
        val (year, month) = recapRequest?.split("-")?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 2 } ?: return@LaunchedEffect
        model.recapRequest.value = null
        model.period.value = year to month
        nav.popBackStack("home", false)
    }

    val activityRequest by model.activityRequest.collectAsStateWithLifecycle()
    LaunchedEffect(activityRequest) {
        if (!activityRequest) return@LaunchedEffect
        model.activityRequest.value = false
        open("activity")
    }

    val findRequest by model.findRequest.collectAsStateWithLifecycle()
    LaunchedEffect(findRequest) {
        val title = findRequest ?: return@LaunchedEffect
        model.findRequest.value = null
        model.query.value = title
        open("add")
    }

    // A link from outside. It only ever holds the page of a person or a post.
    val linkRequest by model.linkRequest.collectAsStateWithLifecycle()
    LaunchedEffect(linkRequest) {
        val way = linkRequest ?: return@LaunchedEffect
        model.linkRequest.value = null
        open(way.person?.let { "person/$it" } ?: "post/${Uri.encode(way.post)}")
    }

    val choosing = model.chosen.collectAsStateWithLifecycle().value != null

    val connect = { to: Connection -> open("connect/${to.name}") }
    // Someone who already has games, or has been here before, goes straight in.
    val first = rememberSaveable { if (state.entries.isEmpty() && !state.preferences.welcomed) "welcome" else "home" }
    LaunchedEffect(Unit) { if (first == "home" && !state.preferences.welcomed) model.welcome() }

    // Pages about one game bring their own light. The rest share that of the game being played.
    val lead = state.playing.firstOrNull() ?: state.entries.firstOrNull()
    val scores = remember(state.seen, state.preferences.hidden) { if (state.preferences.shows(Extra.NEARBY)) Scores(state.seen, model.covers) else null }
    val seen = remember { LastLight() }
    val covered = remember { mutableIntStateOf(0) }
    val saving = rememberSaving()
    LaunchedEffect(saving) { if (moving() && !saving) clock.run() }
    LightOf(lead?.let { model.covers.art(it.game) }) { CompositionLocalProvider(LocalScores provides scores, LocalLastLight provides seen, LocalRoomClock provides clock, LocalCovered provides covered) { Box(Modifier.fillMaxSize().touches(seen, clock).nestedScroll(clock)) {
        // Pages that bring a room of their own hide this one, so it is not drawn as well.
        if (covered.intValue == 0) CompositionLocalProvider(LocalCovered provides null) { Glow() }
        SharedTransitionLayout {
            CompositionLocalProvider(LocalShared provides this) {
                NavHost(
                    nav, first,
                    enterTransition = { arrive(1) },
                    exitTransition = { leave(-1) },
                    popEnterTransition = { arrive(-1) },
                    popExitTransition = { leave(1) },
                ) {
                    composable("welcome") {
                        TourScreen(model, state, again = false, open = connect, choose = open) { nav.navigate("home") { popUpTo("welcome") { inclusive = true } } }
                    }
                    composable("tour") { TourScreen(model, state, again = true, open = connect, choose = open) { nav.popBackStack("home", false) } }
                    composable("home") {
                        CompositionLocalProvider(LocalStage provides this) {
                            Home(
                                model, state,
                                openGame = openGame,
                                openSheet = ask,
                                openAdd = { nav.navigate("add") { launchSingleTop = true } },
                                openSettings = { nav.navigate("settings") { launchSingleTop = true } },
                                open = open,
                                lift = { lifted = it },
                            )
                        }
                    }
                    composable(
                        "game/{id}?from={from}",
                        listOf(navArgument("id") { type = NavType.LongType }, navArgument("from") { defaultValue = "" }),
                    ) { stack ->
                        val id = stack.arguments?.getLong("id") ?: 0
                        val from = stack.arguments?.getString("from").orEmpty()
                        CompositionLocalProvider(LocalStage provides this) {
                            val ids = rememberSaveable { ArrayList(model.around.takeIf { id in it } ?: listOf(id)) }
                            val pages = rememberPagerState(ids.indexOf(id)) { ids.size }
                            HorizontalPager(pages, Modifier.fillMaxSize(), key = { ids[it] }) { page ->
                                val shown = ids[page]
                                GameScreen(
                                    model, state, state.entry(shown), openGame, from, if (ids.size > 1) tr("{1} of {2}", page + 1, ids.size) else null,
                                    openReview = { open("review/$shown") }, open = open, openShare = { open("share/$shown") }, openSeries = { open("series/${Uri.encode(it)}") }, openSheet = ask,
                                    back = back,
                                )
                            }
                        }
                    }
                    composable("review/{id}", listOf(navArgument("id") { type = NavType.LongType })) { stack ->
                        ReviewScreen(model, state, state.entry(stack.arguments?.getLong("id") ?: 0), back)
                    }
                    composable("add") {
                        AddScreen(
                            model, state,
                            openSettings = { connect(Connection.SEARCH) },
                            openSteam = { if (state.preferences.steamConnected) open("steam") else connect(Connection.STEAM) },
                            openWishes = { if (state.preferences.steamConnected) open("wishes") else connect(Connection.STEAM) },
                            openXbox = { if (state.preferences.xboxConnected) open("xbox") else connect(Connection.XBOX) },
                            openPhone = { if (model.phone.value.allowed) open("phone") else connect(Connection.PHONE) },
                            openGame = { id -> nav.navigate("game/$id?from=add") { popUpTo("home") } },
                            open = open,
                            back = back,
                        )
                    }
                    composable("settings") { SettingsScreen(model, state, open, back) }
                    composable("settings/{part}") { stack -> SettingsScreen(model, state, open, back, SettingsPart.valueOf(stack.arguments?.getString("part") ?: SettingsPart.ABOUT.name)) }
                    composable("connect/{to}") { stack ->
                        ConnectScreen(model, state, Connection.valueOf(stack.arguments?.getString("to") ?: Connection.STEAM.name), open, back)
                    }
                    composable("phone") { PhoneScreen(model, state, back = back) }
                    composable("share/{id}", listOf(navArgument("id") { type = NavType.LongType })) { stack ->
                        val people by model.social.state.collectAsStateWithLifecycle()
                        val entry = state.entry(stack.arguments?.getLong("id") ?: 0)
                        if (people.joined) ShareOnlineScreen(model, people, entry, open, back) else ShareScreen(model, entry, back)
                    }
                    composable("card/{id}", listOf(navArgument("id") { type = NavType.LongType })) { stack -> ShareScreen(model, state.entry(stack.arguments?.getLong("id") ?: 0), back) }
                    composable("join") { JoinScreen(model, { if (!nav.popBackStack("home", false)) back() }, back) }
                    composable("activity") { ActivityScreen(model, state, open, back) }
                    composable("people") { FindPeopleScreen(model, state, open, back) }
                    composable("person/{did}") { stack -> PersonScreen(model, state, stack.arguments?.getString("did").orEmpty(), open, back) }
                    composable("person/{did}/{what}") { stack -> PersonShares(model, stack.arguments?.getString("did").orEmpty(), stack.arguments?.getString("what").orEmpty(), open, back) }
                    composable("lists") { ListsScreen(model, open, back) }
                    composable("reviews/{title}") { stack -> ReviewsScreen(model, state, stack.arguments?.getString("title").orEmpty(), open, back) }
                    composable("post/{uri}?write={write}", listOf(navArgument("write") { defaultValue = "false" })) { stack -> PostScreen(model, state, stack.arguments?.getString("uri").orEmpty(), stack.arguments?.getString("write") == "true", open, back) }
                    composable("pick") { NextScreen(model, state, openGame, ask, back) }
                    composable("series") { AllSeriesScreen(model, state, { open("series/${Uri.encode(it)}") }, back) }
                    composable("series/{name}") { stack -> SeriesScreen(model, state, stack.arguments?.getString("name").orEmpty(), openGame, { open("volume/${Uri.encode(it.series)}/${Uri.encode(it.title)}") }, back) }
                    composable("volume/{series}/{title}") { stack ->
                        val series = stack.arguments?.getString("series").orEmpty()
                        val title = stack.arguments?.getString("title").orEmpty()
                        VolumeScreen(
                            model, state, state.volumes.find { it.title == title && !it.left && it.series.equals(series, ignoreCase = true) },
                            // The page of the game itself takes the place of this one.
                            added = { nav.navigate("game/$it?from=volume") { popUpTo("volume/{series}/{title}") { inclusive = true }; launchSingleTop = true } },
                            openSeries = { back() }, open = open, back = back,
                        )
                    }
                    composable("look/{title}?year={year}&igdb={igdb}", listOf(navArgument("year") { type = NavType.IntType; defaultValue = 0 }, navArgument("igdb") { type = NavType.LongType; defaultValue = 0L })) { stack ->
                        val asked = remember(stack) { Volume("", stack.arguments?.getString("title").orEmpty(), year = stack.arguments?.getInt("year")?.takeIf { it > 0 }, igdbId = stack.arguments?.getLong("igdb")?.takeIf { it > 0 }) }
                        VolumeScreen(
                            model, state, asked, added = { nav.navigate("game/$it?from=volume") { popUpTo("look/{title}?year={year}&igdb={igdb}") { inclusive = true }; launchSingleTop = true } },
                            openSeries = { back() }, open = open, back = back,
                        )
                    }
                    composable("tidy") { TidyScreen(model, state, openSheet = ask, open = open, back = back) }
                    composable("sharelist") { ShareListScreen(model, state, back) }
                    composable("releases") { ReleasesScreen(model, state, openGame, ask, back) }
                    composable("sort") { SortScreen(model, state, back = back) }
                    composable("cards/{year}/{month}", listOf(navArgument("year") { type = NavType.IntType }, navArgument("month") { type = NavType.IntType })) { stack ->
                        CardsScreen(model, state, stack.arguments?.getInt("year") ?: 0, stack.arguments?.getInt("month") ?: 0, back)
                    }
                    composable("xbox") { XboxScreen(model, state, back) }
                    composable("wishes") { WishesScreen(model, state, back) }
                    composable("steam") { SteamScreen(model, state, back = back) }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (choosing) 156.dp else if (railed && at?.destination?.route == "home") 16.dp else 88.dp).padding(bottom = if (lifted) 60.dp else 0.dp)) {
            Snackbar(
                it, shape = RoundedCornerShape(20.dp),
                containerColor = Backlit.colors.ink, contentColor = Backlit.colors.ground,
                actionColor = Backlit.colors.ground,
            )
        }
        sheet?.let { open -> Sheets(model, state, open, kept, ask) }
        val finished by model.finished.collectAsStateWithLifecycle()
        finished?.let { FinishMoment(model, state, it, open) { model.finished.value = null } }
    } } }
}

/** Remembers where the screen was touched last, for the colour that starts there. It takes nothing from what lies under it. */
private fun Modifier.touches(seen: LastLight, clock: RoomClock) = pointerInput(seen) { awaitPointerEventScope { while (true) {
    val event = awaitPointerEvent(PointerEventPass.Initial)
    clock.touch()
    if (event.type == PointerEventType.Press) event.changes.firstOrNull()?.let { seen.touch = it.position; seen.wide = size.width.toFloat() }
} } }

/** The game page and the review are led by their picture, which travels or stays. Every other page slides in from the side. */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.ledByPicture() =
    listOf(initialState, targetState).any { it.destination.route.orEmpty().let { to -> to.startsWith("game/") || to.startsWith("review/") } }

private fun AnimatedContentTransitionScope<NavBackStackEntry>.arrive(from: Int): EnterTransition =
    fadeIn(tween(220, easing = EnterEasing)) + if (ledByPicture()) EnterTransition.None else slideInHorizontally(Springs.slide) { it / 5 * from }

private fun AnimatedContentTransitionScope<NavBackStackEntry>.leave(to: Int): ExitTransition =
    fadeOut(tween(180, easing = TouchEasing)) + if (ledByPicture()) ExitTransition.None else slideOutHorizontally(Springs.slide) { it / 5 * to }

@Composable
fun Home(
    model: BacklitViewModel,
    state: AppState,
    openGame: (Long, String) -> Unit,
    openSheet: (Sheet) -> Unit,
    openAdd: () -> Unit,
    openSettings: () -> Unit,
    open: (String) -> Unit,
    lift: (Boolean) -> Unit,
) {
    val finder = rememberFinder()
    val people by model.social.state.collectAsStateWithLifecycle()
    val tabs = Tab.entries
    // Back where it was closed.
    val pages = rememberPagerState(tabs.indexOfFirst { it.name == model.tab }.coerceAtLeast(0)) { tabs.size }
    LaunchedEffect(pages) { snapshotFlow { pages.settledPage }.collect { model.setTab(tabs[it].name) } }
    val dock = rememberDock(pages, tabs)
    val scope = rememberCoroutineScope()
    val haze = rememberHazeState()
    val behind = rememberBehind()

    val chosen = model.chosen.collectAsStateWithLifecycle().value?.let { ids -> state.entries.filter { it.game.id in ids } }
    BackHandler(chosen != null) { model.choose(null) }
    var asking by rememberSaveable { mutableStateOf("") }

    val again = remember { MutableSharedFlow<Tab>(extraBufferCapacity = 1) }
    val go = { tab: Tab -> if (pages.settledPage == tabs.indexOf(tab)) again.tryEmit(tab); model.choose(null); dock.leaveFor(tabs.indexOf(tab)); scope.launch { pages.animateScrollToPage(tabs.indexOf(tab), animationSpec = Springs.scroll) }; Unit }
    val rail = railed
    val ranking by model.rankingRequest.collectAsStateWithLifecycle()
    LaunchedEffect(ranking) {
        if (!ranking) return@LaunchedEffect
        model.rankingRequest.value = false
        finder.all(); finder.shelf = null; finder.finding = false; finder.find = ""
        pages.scrollToPage(tabs.indexOf(Tab.LIBRARY))
    }

    // A notification about a month leads to the statistics.
    val period by model.period.collectAsStateWithLifecycle()
    LaunchedEffect(period) { if (period != null) go(Tab.PROFILE) }

    val below = remember { RoomBelow() }
    CompositionLocalProvider(LocalAgain provides again, LocalRoomBelow provides below) { Box(Modifier.fillMaxSize()) {
        // How much of the library is on the screen. Its bar comes and goes with it.
        val near by remember { derivedStateOf { state.seen.isNotEmpty() && abs(pages.currentPage + pages.currentPageOffsetFraction - Tab.LIBRARY.ordinal) < .6f } }
        val here by animateFloatAsState(if (finder.barred) 1f else 0f, Springs.settle, label = "bar")
        fun nearness() = if (state.seen.isEmpty()) 0f else here.coerceIn(0f, 1f) * (1 - abs(pages.currentPage + pages.currentPageOffsetFraction - Tab.LIBRARY.ordinal) / .6f).coerceIn(0f, 1f)
        val lifts by rememberUpdatedState(lift)
        // What scrolls under the bar fades first, so no line of text is cut in half by it. Around clear glass it fades less, or there would be nothing to bend.
        val stays = if (Build.VERSION.SDK_INT >= 33 && chosen == null) .6f to .2f else .18f to 0f
        val foot = if (chosen != null) 196 else if (rail) 32 else 128
        Box(Modifier.fillMaxSize().behindGlass(behind).hazeSource(haze)) {
            Glow()
            HorizontalPager(pages, Modifier.fillMaxSize().fadesFoot(stays) { (foot + 64 * nearness()).dp.toPx() }.then(if (rail) Modifier.windowInsetsPadding(SIDES).padding(start = 88.dp) else Modifier), userScrollEnabled = chosen == null) { page ->
                // A page fades a little on its way out, so the one arriving leads.
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1 - abs(pages.getOffsetDistanceInPages(page)).coerceAtMost(1f) * .6f }.semantics { tabs.getOrNull(page)?.let { paneTitle = it.label } }) { when (tabs.getOrNull(page)) {
                    null -> Unit
                    Tab.HOME -> HomeScreen(model, state, people, openGame, openSheet, openAdd, openSettings, open) { finder.shelf = null; go(Tab.LIBRARY) }
                    Tab.LIBRARY -> LibraryScreen(model, state, finder, openGame, openAdd, openSettings, openSheet, open)
                    Tab.PROFILE -> ProfileScreen(model, state, people, openGame, openSheet, openSettings, open, { list -> finder.all(); finder.shelf = null; finder.finding = false; finder.list = list; go(Tab.LIBRARY) }) { 1 - abs(pages.getOffsetDistanceInPages(page)).coerceIn(0f, 1f) }
                } }
            }
        }
        val barred = near && finder.barred
        LaunchedEffect(near) { if (!near) finder.away = false }
        LaunchedEffect(barred) { lifts(barred) }
        DisposableEffect(Unit) { onDispose { lifts(false) } }
        if (near) FinderSheets(model, state, finder, open)
        val pane = Modifier.widthIn(max = 480.dp).fillMaxWidth()
        if (rail) Rail(dock, behind, haze, go, openAdd.takeIf { chosen == null && state.entries.isNotEmpty() }, Modifier.align(Alignment.CenterStart).windowInsetsPadding(SIDES))
        Column(
            // Typing lifts the bar above the keyboard, and the tabs step aside.
            Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)).padding(start = if (rail) 104.dp else 16.dp, end = 16.dp, bottom = 16.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
        ) {
        // It slips down behind the tabs. Once out of sight it is gone for a finger and a screen reader too.
        if (barred || near && here > .02f) Liquid(behind, haze, 30.dp, Modifier.graphicsLayer { alpha = nearness(); translationY = (1 - here) * 56.dp.toPx() }.then(pane)) { FinderBar(state, finder, Modifier.padding(4.dp)) }
        if (chosen != null) Liquid(behind, haze, 30.dp, pane) { SelectPanel(
            chosen.size, { asking = "move" }, { asking = "lists" }, { asking = "copy" }, { val ids = chosen.mapTo(mutableSetOf()) { it.game.id }; model.choose(null); model.deleteAll(ids) }, { model.choose(null) }, Modifier.fillMaxWidth(),
        ) }
        else if (!rail && !(near && finder.finding)) Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Liquid(behind, haze, 30.dp, Modifier.weight(1f, fill = false)) { DockTabs(dock, Modifier.padding(6.dp), go) }
            if (state.entries.isNotEmpty()) AddButton(behind, haze, openAdd)
        }
        }
    }
    }
    if (chosen.isNullOrEmpty()) return
    val ids = chosen.mapTo(mutableSetOf()) { it.game.id }
    val ask = asking
    if (ask.isNotEmpty()) SheetFrame({ asking = "" }) { leave ->
        if (ask == "move") MoveForm(chosen) { model.moveAll(ids, it); leave(); model.choose(null) }
        else if (ask == "copy") CopyForSeveral(chosen) { platform, ownership -> model.setCopyAll(ids, platform, ownership); leave(); model.choose(null) }
        else ListsForSeveral(chosen, state) { on, off -> model.setListsAll(ids, on, off); leave(); model.choose(null) }
    }
}

/** A second tap on the open tab. */
private val LocalAgain = compositionLocalOf<SharedFlow<Tab>?> { null }

/** The page of [tab] goes back to its top when its tab is tapped again. */
@Composable
internal fun OnAgain(tab: Tab, toTop: suspend () -> Unit) {
    val again = LocalAgain.current ?: return
    val latest by rememberUpdatedState(toTop)
    LaunchedEffect(again) { again.collect { if (it == tab) latest() } }
}

@Composable
private fun AddButton(behind: Behind, page: HazeState, add: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    Liquid(behind, page, 30.dp, Modifier.pressScale(touch).size(60.dp).clip(CircleShape).clickable(touch, ripple(), role = Role.Button, onClick = add), Alignment.Center) { Icon(Icons.Add, tr("Add a game"), Modifier.size(24.dp), Backlit.colors.ink) }
}

/** Bars and cameras at the sides, for a phone lying down. */
private val SIDES @Composable get() = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)

/** The same tabs at the side, where the thumbs are on something wide. Here each one has its name under it. */
@Composable
private fun Rail(dock: DockState, behind: Behind, page: HazeState, go: (Tab) -> Unit, add: (() -> Unit)?, modifier: Modifier) = Column(modifier.padding(start = 16.dp).width(72.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
    Liquid(behind, page, 30.dp, Modifier.fillMaxWidth()) { DockColumn(dock, Modifier.fillMaxWidth().padding(6.dp), go) }
    if (add != null) AddButton(behind, page, add)
}
