package app.backlit.ui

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
import app.backlit.social.Happening
import app.backlit.social.Kind
import app.backlit.social.Post
import app.backlit.social.SocialState
import app.backlit.social.What

/** The bell at the top of the first screen. A dot says that there is something new behind it. */
@Composable
internal fun Bell(fresh: Int, open: () -> Unit) = Box {
    RoundAction(Icons.Bell, if (fresh == 0) tr("Activity") else tr("Activity, {1} new", fresh), open)
    if (fresh > 0) Box(Modifier.align(Alignment.TopEnd).offset(x = (-10).dp, y = 10.dp).size(12.dp).clip(CircleShape).background(Backlit.colors.ground).padding(2.dp).clip(CircleShape).background(Backlit.colors.rose))
}

/** What others did with what the user shared, the latest first. Looking at it is all it takes to have seen it. */
@Composable
internal fun ActivityScreen(model: BacklitViewModel, open: (String) -> Unit, back: () -> Unit) {
    val people by model.social.state.collectAsStateWithLifecycle()
    // What was new on the way in stays marked while the list is open.
    val before = rememberSaveable { people.known.lookedAt }
    LaunchedEffect(people.fresh) { if (people.fresh > 0) model.social.looked() }
    val all = people.activity
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Glow()
        Column(Modifier.widthIn(max = 600.dp).fillMaxSize().statusBarsPadding()) {
            Box(Modifier.padding(horizontal = 20.dp)) { PageHeader(tr("Activity"), back) }
            if (all.isEmpty()) Box(Modifier.padding(horizontal = 20.dp)) { Empty(tr("Nothing yet"), tr("Likes, comments and new followers show up here.")) }
            else LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 8.dp, end = 8.dp, bottom = 32.dp)) {
                items(all, key = { it.key }) { one -> Line(people, one, one.found > before) { open(if (one.what == What.FOLLOWED) "person/${one.by.first()}" else "post/${Uri.encode(one.about)}") } }
                item { Box(Modifier.navigationBarsPadding()) }
            }
        }
    }
}

@Composable
private fun Line(people: SocialState, one: Happening, fresh: Boolean, go: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button, onClick = go).heightIn(min = 64.dp).padding(horizontal = 12.dp, vertical = 12.dp).semantics { if (fresh) stateDescription = tr("New") },
    Arrangement.spacedBy(12.dp),
) {
    Face(people.person(one.by.first()), 40)
    Column(Modifier.weight(1f).heightIn(min = 40.dp), Arrangement.Center) {
        Text(buildAnnotatedString { withStyle(SpanStyle(fontWeight = FontWeight(600))) { append(namesOf(one.by.map { people.person(it).short })) }; append(" "); append(didWhat(one)) }, style = Backlit.body, maxLines = 3, overflow = TextOverflow.Ellipsis)
        one.reply?.text?.let { Muted(it, Modifier.padding(top = 2.dp), maxLines = 2) }
        if (one.at > 0) Muted(since(one.at), Modifier.padding(top = 4.dp), Backlit.meta)
    }
    if (fresh) Box(Modifier.align(Alignment.CenterVertically).size(8.dp).clip(CircleShape).background(Backlit.colors.rose))
}

/** "Mira", "Mira and Jonas" or "Mira and 3 others". */
internal fun namesOf(names: List<String>) = when (names.size) { 1 -> names[0]; 2 -> tr("{1} and {2}", names[0], names[1]); else -> tr("{1} and {2} others", names[0], names.size - 1) }

internal fun didWhat(one: Happening): String = when (one.what) {
    What.LIKED_POST -> tr("liked {1}", thing(one.post!!))
    What.LIKED_COMMENT -> tr("liked your comment")
    What.COMMENTED -> tr("commented on {1}", thing(one.post!!))
    What.ANSWERED -> tr("replied to your comment")
    What.FOLLOWED -> trn(one.by.size, "follows you", "follow you")
}

private fun thing(post: Post) = if (post.kind == Kind.GOAL) tr("your goal for {1}", post.year) else if (post.kind == Kind.LIST) tr("your list {1}", post.title) else if (post.rating) tr("your rating of {1}", post.title) else tr("your post about {1}", post.title)
