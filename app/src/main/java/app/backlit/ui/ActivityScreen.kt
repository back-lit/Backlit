package app.backlit.ui

import app.backlit.social.tidy
import app.backlit.social.MOST_REPLY
import app.backlit.AppState
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.PaddingValues
import app.backlit.tr
import app.backlit.trn
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.backlit.BacklitViewModel
import app.backlit.Reminder
import androidx.compose.ui.platform.LocalContext
import app.backlit.social.Happening
import app.backlit.social.Kind
import app.backlit.social.Post
import app.backlit.social.SocialState
import app.backlit.social.What

/** The bell at the top of the first screen. A dot says that there is something new behind it. */
@Composable
internal fun Bell(fresh: Int, open: () -> Unit) = Box {
    IconAction(Icons.Bell, if (fresh == 0) tr("Activity") else tr("Activity, {1} new", fresh), open)
    if (fresh > 0) Box(Modifier.align(Alignment.TopEnd).offset(x = (-10).dp, y = 10.dp).size(12.dp).clip(CircleShape).background(Backlit.colors.ground).padding(2.dp).clip(CircleShape).background(Backlit.colors.rose))
}

/** Whether a notification tells of all this. */
@Composable
internal fun RepliesRow(model: BacklitViewModel, state: AppState, modifier: Modifier = Modifier) {
    val ask = rememberAskToNotify()
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(Reminder.allowed(context)) }
    SwitchRow(tr("Tell me about replies and likes"), state.preferences.replies && allowed, { on -> if (!on) model.setReplies(false) else ask { yes -> allowed = yes; if (yes) model.setReplies(true) else model.tellBlocked() } }, modifier, under = tr("Once a day at most, without a sound"))
}

/** What others did with what the user shared, the latest first. Looking at it is all it takes to have seen it. */
@Composable
internal fun ActivityScreen(model: BacklitViewModel, state: AppState, open: (String) -> Unit, back: () -> Unit) {
    val people by model.social.state.collectAsStateWithLifecycle()
    val mine = rememberMine(state)
    // What was new on the way in stays marked while the list is open.
    val before = rememberSaveable { people.known.lookedAt }
    LaunchedEffect(people.fresh) { if (people.fresh > 0) model.social.looked() }
    val (fresh, seen) = remember(people.activity, before) { people.activity.partition { it.found > before } }
    val context = LocalContext.current
    val offered = remember { !Reminder.allowed(context) } || !state.preferences.replies
    val week = remember { System.currentTimeMillis() - 7 * 86_400_000L }
    val (lately, earlier) = remember(seen) { seen.partition { it.at > week } }
    // The latest comment that is new can be answered here.
    val asked = fresh.firstOrNull { it.reply != null && (it.what == What.COMMENTED || it.what == What.ANSWERED) && it.about?.let(people::post) != null }
    val page = { one: Happening -> if (one.what == What.FOLLOWED) "person/${one.by.first()}" else "post/${Uri.encode(one.about)}" }
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Ground()
        Column(Modifier.widthIn(max = 600.dp).fillMaxSize().statusBarsPadding().imePadding()) {
            Box(Modifier.padding(horizontal = 20.dp)) { PageHeader("", back) }
            LazyColumn(Modifier.weight(1f).fillMaxWidth().fadesFoot(.6f to 0f) { 24.dp.toPx() }, contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                item { PageTitle(tr("Activity"), Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) }
                if (people.activity.isEmpty()) item { Box(Modifier.padding(horizontal = 12.dp)) { Empty(tr("Nothing yet"), tr("Likes, comments and new followers show up here.")) } }
                // Offered here once there is something to be told about, and gone as soon as it is on.
                if (people.activity.isNotEmpty() && offered) item(key = "tell") { RepliesRow(model, state, Modifier.padding(horizontal = 12.dp)) }
                items(fresh, key = { it.key }) { one -> Line(model, people, mine, one, true) { open(page(one)) } }
                if (lately.isNotEmpty()) item(key = "week") { SectionTitle(tr("This week"), Modifier.padding(start = 12.dp, top = 16.dp, bottom = 4.dp)) }
                items(lately, key = { it.key }) { one -> Line(model, people, mine, one, false) { open(page(one)) } }
                // With nothing above it there is nothing to tell it from.
                if (earlier.isNotEmpty() && fresh.size + lately.size > 0) item(key = "earlier") { SectionTitle(tr("Earlier"), Modifier.padding(start = 12.dp, top = 16.dp, bottom = 4.dp)) }
                items(earlier, key = { it.key }) { one -> Line(model, people, mine, one, false) { open(page(one)) } }
                item { Box(Modifier.navigationBarsPadding()) }
            }
            if (asked != null && people.signedIn) key(asked.key) { Answer(model, people, asked) { open(page(asked)) } }
        }
    }
}

/** A line to answer the newest comment with. Sending it leads to the post, where it stands among the others. */
@Composable
private fun Answer(model: BacklitViewModel, people: SocialState, asked: Happening, then: () -> Unit) {
    val to = asked.reply ?: return
    val post = asked.about?.let(people::post) ?: return
    var text by rememberSaveable { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        text, { text = it.take(MOST_REPLY) }, Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp), placeholder = { Text(tr("Reply to {1}", people.person(to.by).short), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        maxLines = 4, shape = RoundedCornerShape(28.dp), textStyle = Backlit.body, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        trailingIcon = {
            val words = tidy(text, MOST_REPLY, lines = true)
            if (words.isNotEmpty()) IconButton({
                sending = true; keyboard?.hide()
                // What could not be sent stays in the field.
                var arrived = false
                model.social.reply(post, words, to) { arrived = true }.invokeOnCompletion { sending = false; if (arrived) then() }
            }, Modifier.padding(end = 4.dp).size(48.dp), !sending) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(Backlit.colors.main), Alignment.Center) { Icon(Icons.Send, tr("Send comment"), Modifier.size(20.dp), tint = Backlit.colors.onMain) }
            }
        },
    )
}

@Composable
private fun Line(model: BacklitViewModel, people: SocialState, mine: OwnGames, one: Happening, fresh: Boolean, go: () -> Unit) = Row(
    Modifier.fillMaxWidth().then(if (fresh) Modifier.acrylic(20.dp) else Modifier.clip(RoundedCornerShape(20.dp))).clickable(role = Role.Button, onClick = go).heightIn(min = 64.dp).padding(horizontal = 12.dp, vertical = 12.dp).semantics { if (fresh) stateDescription = tr("New") },
    Arrangement.spacedBy(12.dp),
) {
    if (one.by.size == 1) Face(people.person(one.by.first()), 40)
    else Box(Modifier.size(40.dp)) {
        Face(people.person(one.by[0]), 28)
        Face(people.person(one.by[1]), 28, Modifier.align(Alignment.BottomEnd))
    }
    Column(Modifier.weight(1f).heightIn(min = 40.dp), Arrangement.Center) {
        Text(buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight(600))) { append(namesOf(one.by.map { people.person(it).short })) }; append(" "); append(didWhat(one))
        }, style = Backlit.body, maxLines = 3, overflow = TextOverflow.Ellipsis)
        one.reply?.text?.let { Muted(it, Modifier.padding(top = 2.dp), maxLines = 3) }
        if (one.at > 0) Muted(since(one.at), Modifier.padding(top = 4.dp), Backlit.meta)
    }
    val who = one.by.first()
    val post = one.post ?: one.about?.let(people::post)
    if (one.what == What.FOLLOWED) { if (people.signedIn && !people.follows(who)) Pill(tr("Follow back"), { model.social.follow(people.person(who)) }, Modifier.align(Alignment.CenterVertically)) }
    else if (post != null) (if (post.ofGame) post.title to post.cover else post.games.firstOrNull()?.let { it.title to it.cover })?.let { (title, cover) ->
        Cover(artOf(model, mine, title, cover, post), title, 8.dp, Modifier.width(44.dp).aspectRatio(2 / 3f), small = true)
    }
}

/** "Mira", "Mira and Jonas" or "Mira and 3 others". */
internal fun namesOf(names: List<String>) = when (names.size) { 1 -> names[0]; 2 -> tr("{1} and {2}", names[0], names[1]); else -> tr("{1} and {2} others", names[0], names.size - 1) }

internal fun didWhat(one: Happening): String = when (one.what) {
    What.LIKED_POST -> if (one.post!!.kind == Kind.VOTE) tr("voted on what you play next") else if (one.post.kind == Kind.ALONG) tr("plays {1} along with you", one.post.title) else tr("liked {1}", thing(one.post))
    What.LIKED_COMMENT -> tr("liked your comment")
    What.COMMENTED -> tr("commented on {1}", thing(one.post!!))
    What.ANSWERED -> tr("replied to your comment")
    What.FOLLOWED -> trn(one.by.size, "follows you", "follow you")
}

private fun thing(post: Post) = if (post.kind == Kind.VOTE) tr("your question what to play next") else if (post.kind == Kind.GOAL) tr("your goal for {1}", post.year) else if (post.kind == Kind.LIST) tr("your list {1}", post.title) else if (post.rating) tr("your rating of {1}", post.title) else tr("your post about {1}", post.title)
