package app.backlit.ui

import app.backlit.tr
import app.backlit.trn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.backlit.BacklitViewModel
import app.backlit.data.*
import app.backlit.social.*
import coil3.compose.AsyncImage

private val Audience.icon get() = when (this) { Audience.FRIENDS -> Icons.People; Audience.BACKLIT -> Icons.Library; Audience.BLUESKY -> Icons.Globe }

/** Who sees it, and the button that sends it. */
@Composable
internal fun ShareBar(model: BacklitViewModel, people: SocialState, modifier: Modifier = Modifier, share: (Audience) -> Unit) {
    val sharing by model.social.sharing.collectAsStateWithLifecycle()
    val audience = people.known.audience
    var choosing by remember { mutableStateOf(false) }
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            Row(Modifier.fillMaxWidth().control(28.dp).clickable(role = Role.DropdownList) { choosing = true }.heightIn(min = 56.dp).padding(start = 20.dp, end = 16.dp).semantics(mergeDescendants = true) { stateDescription = tr("Who sees it") }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Icon(audience.icon, null); Text(audience.label, Modifier.weight(1f), style = Backlit.nav, maxLines = 2); Icon(Icons.Down, null)
            }
            DropdownMenu(choosing, { choosing = false }, Modifier.widthIn(min = 320.dp)) {
                Audience.entries.forEach { one ->
                    val works = one != Audience.FRIENDS || people.known.friendsWork == true
                    val friends = people.known.friends.size
                    DropdownMenuItem(
                        { Column(Modifier.padding(vertical = 12.dp)) { Text(one.label, style = Backlit.item); Muted(if (one != Audience.FRIENDS) one.under else if (!works) tr("Your Bluesky server does not offer this yet") else one.under + ", " + if (friends == 0) tr("nobody yet") else trn(friends, "1 person", "{n} people")) } },
                        { choosing = false; model.social.setAudience(one) }, leadingIcon = { Icon(one.icon, null) }, trailingIcon = { if (one == audience) Icon(Icons.Check, tr("Chosen")) }, enabled = works,
                    )
                }
            }
        }
        MainButton(if (sharing) tr("Sharing") else tr("Share"), { share(audience) }, Modifier.heightIn(min = 56.dp), !sharing)
    }
}

/** One game for other people. The card is what they will see, and turns into the post when it goes to Bluesky too. */
@Composable
fun ShareOnlineScreen(model: BacklitViewModel, people: SocialState, entry: GameEntry?, open: (String) -> Unit, back: () -> Unit) {
    LaunchedEffect(entry == null) { if (entry == null) back() }
    if (entry == null) return
    val game = entry.game
    var points by rememberSaveable { mutableStateOf(true) }
    var time by rememberSaveable { mutableStateOf(true) }
    var spoilers by rememberSaveable { mutableStateOf(false) }
    val photos = remember(entry) { entry.playthroughs.flatMap { it.sessions }.sortedWith(compareByDescending<app.backlit.data.Session> { it.playedOn }.thenByDescending { it.id }).flatMap { it.photoFiles }.distinct().filter(model.covers::has).take(MOST_SHOWN) }
    // A game still ahead, or only just begun, can be played along with others.
    val can = game.shelf != Shelf.FINISHED && game.shelf != Shelf.DROPPED
    var along by rememberSaveable { mutableStateOf(false) }
    var starts by rememberSaveable { mutableStateOf(java.time.LocalDate.now().toEpochDay()) }
    var photo by rememberSaveable { mutableStateOf<String?>(null) }
    val shot = photo?.takeIf { it in photos }
    val draft = SocialModel.draftOf(entry, points, time, spoilers, pictured = shot != null)
    val art = model.covers.art(game)
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Ground()
        Column(Modifier.widthIn(max = 480.dp).fillMaxSize().systemBarsPadding()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp), Arrangement.spacedBy(16.dp)) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    RoundAction(Icons.Close, tr("Close"), back)
                    Text(tr("Share"), Modifier.weight(1f), style = Backlit.currentTitle)
                    Pill(tr("Send as image"), { open("card/${game.id}") })
                }
                if (people.known.audience == Audience.BLUESKY) BlueskyPost(people, if (along) app.backlit.social.fitting(tr("I start {1} on {2}. Who plays along?", game.title, longDay(starts))) else SocialModel.wordsFor(draft), art, game.title, shot?.takeIf { !spoilers }?.let(model.covers::file))
                else SceneCard(art.boxes, {}, height = 520.dp) {
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        GameTitle(game.title, listOf(36, 28, 24), Modifier.weight(1f), isHeading = false)
                        draft.tenths?.takeIf { !along }?.let { Text(score(it), style = Backlit.numeral(44)) }
                    }
                    if (along) Muted(tr("Play along, starts {1}", longDay(starts)), Modifier.padding(top = 4.dp))
                    else Muted(joinDetails(draft.kind.alone, draft.platform, draft.minutes?.let(::hours)), Modifier.padding(top = 4.dp))
                    if (along) Unit
                    else if (draft.spoilers) Muted(if (draft.words.isEmpty()) tr("Your screenshot waits behind a tap") else if (shot == null) tr("Your review waits behind a tap") else tr("Your review and screenshot wait behind a tap"), Modifier.padding(top = 12.dp), Backlit.body)
                    else if (draft.words.isNotEmpty()) Text(draft.words, Modifier.padding(top = 12.dp), style = Backlit.body, maxLines = 6, overflow = TextOverflow.Ellipsis)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (can) Chip(along, { along = !along }, tr("Play along"))
                    if (!along && game.tenths != null) Chip(points, { points = !points }, tr("Score"))
                    if (!along && entry.minutes > 0) Chip(time, { time = !time }, tr("Hours"))
                    if (!along && (game.review.isNotBlank() || shot != null)) Chip(spoilers, { spoilers = !spoilers }, tr("Hide spoilers"))
                }
                if (along) DateField(tr("Starts"), starts, { it?.let { day -> starts = day } }, future = true)
                if (!along && photos.isNotEmpty()) Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                    Text(tr("Add a screenshot"), style = Backlit.item)
                    LazyRow(Modifier.fillMaxWidth().height(96.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(photos) { i, name ->
                            val on = name == shot
                            Box(Modifier.height(96.dp).aspectRatio(16 / 9f).clip(RoundedCornerShape(12.dp)).selectable(on, role = Role.Checkbox) { photo = name.takeIf { !on } }) {
                                AsyncImage(model.covers.file(name), tr("Your picture {1} of {2}", i + 1, photos.size), Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                                if (on) Box(Modifier.matchParentSize().border(3.dp, Backlit.colors.ink, RoundedCornerShape(12.dp))) { Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(28.dp).clip(CircleShape).background(Backlit.colors.main), Alignment.Center) { Icon(Icons.Check, null, Modifier.size(16.dp), Backlit.colors.onMain) } }
                            }
                        }
                    }
                }
            }
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp)) { if (people.signedIn) ShareBar(model, people) { if (along) model.social.along(entry, starts, it, back) else model.social.share(entry, points, time, spoilers, it, shot, back) } else Ended(model, people) }
        }
    }
}

/** How the post will look on Bluesky. */
@Composable
private fun BlueskyPost(people: SocialState, words: String, art: GameArt, title: String, shot: java.io.File?) = Slab(Modifier.fillMaxWidth(), padding = PaddingValues(16.dp)) {
    val me = people.me ?: return@Slab
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Face(me, 40); Column(Modifier.weight(1f)) { Text(me.short, style = Backlit.item, maxLines = 1); Muted(me.at, style = Backlit.meta, maxLines = 1) }; Muted(tr("On Bluesky"), style = Backlit.meta) }
    Text(words, Modifier.padding(vertical = 12.dp), style = Backlit.body)
    if (shot == null) Cover(art, title, 16.dp, Modifier.fillMaxWidth(.7f).aspectRatio(2 / 3f))
    else Row(Modifier.fillMaxWidth().height(200.dp), Arrangement.spacedBy(4.dp)) {
        Cover(art, title, 12.dp, Modifier.weight(1f).fillMaxHeight())
        AsyncImage(shot, tr("Your screenshot"), Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
    }
}

/** How many of the newest pictures there are to choose from. */
private const val MOST_SHOWN = 24
