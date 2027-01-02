package app.backlit.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.social.SocialState
import app.backlit.social.Trouble
import app.backlit.tr

/** What people share. Without an account it is the way to one. */
@Composable
fun CommunityScreen(model: BacklitViewModel, state: AppState, people: SocialState, open: (String) -> Unit) {
    if (!people.joined) return JoinScreen(model, {}, null)
    LaunchedEffect(Unit) { model.social.refresh() }
    val mine = rememberMine(state)
    val fits = Modifier.widthIn(max = 600.dp)
    val wait = rememberWait()
    val feed by model.social.lines.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    OnAgain(Tab.COMMUNITY) { list.toTop() }
    val pulling by model.pulling.collectAsStateWithLifecycle()
    PullToRefreshBox(pulling || people.busy && people.known.readAt > 0, model::refreshHome, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), list, tabPadding(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "head") { TopLine(people, { model.social.setEveryone(it) }, open, fits) }
            val lines = feed ?: return@LazyColumn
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
    }
}

/** Whose posts are shown, and what happened to the user's own. */
@Composable
private fun TopLine(people: SocialState, setEveryone: (Boolean) -> Unit, open: (String) -> Unit, modifier: Modifier) = Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    FlowRow(Modifier.weight(1f).selectableGroup(), Arrangement.spacedBy(20.dp)) {
        WordTab(tr("Everyone"), people.known.everyone, Role.RadioButton) { setEveryone(true) }
        WordTab(tr("Following"), !people.known.everyone, Role.RadioButton) { setEveryone(false) }
    }
    Bell(people.fresh) { open("activity") }
}
