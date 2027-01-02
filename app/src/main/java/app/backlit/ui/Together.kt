package app.backlit.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.core
import app.backlit.social.*
import app.backlit.tr
import app.backlit.trn
import kotlin.math.abs

/** The games both scored. Worked out on this phone, so nobody else learns the user's scores. */
@Composable
internal fun rememberCommon(state: AppState, posts: List<Post>): Common = remember(posts, state.entries) {
    common(posts, state.entries.filter { it.game.tenths != null }.associate { core(it.game.title) to (it.game.id to it.game.tenths!!) })
}

/** How alike two people score, in percent: what is left of the scale after the average distance between them. */
internal val Common.agree: Int get() = (100 - average).let { Math.round(it).toInt() }.coerceIn(0, 100)

/** [pairs] as they are shown: a few of the closest and a few of the furthest, and never one game in both. */
internal fun Common.ends(most: Int = 3): Pair<List<Common.Pair>, List<Common.Pair>> {
    val far = minOf(most, pairs.size / 2)
    return pairs.take(minOf(most, pairs.size - far)) to pairs.takeLast(far).reversed()
}

/** The user beside someone else: how alike they score, where they part, and what one loved and the other has not played. */
@Composable
internal fun TogetherScreen(model: BacklitViewModel, state: AppState, people: SocialState, did: String, open: (String) -> Unit, back: () -> Unit) {
    val person = people.person(did)
    val me = people.me
    val posts = people.postsBy(did)
    val mine = rememberMine(state)
    val both = rememberCommon(state, posts)
    val loved = remember(posts, state.entries) { posts.filter { it.ofGame && (it.tenths ?: 0) >= 80 && mine.find(it.title) == null }.distinctBy { it.about }.sortedByDescending { it.tenths }.take(12) }
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Ground()
        Column(Modifier.widthIn(max = 600.dp).fillMaxSize().verticalScroll(rememberScrollState()).systemBarsPadding().padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
            PageHeader("", back)
            Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(136.dp, 76.dp)) {
                    Face(person, 72, Modifier.align(Alignment.CenterEnd))
                    Box(Modifier.align(Alignment.CenterStart).size(76.dp).clip(CircleShape).background(Backlit.colors.ground), Alignment.Center) { if (me != null) Face(me, 72) }
                }
                if (both.enough) Text("${both.agree}%", Modifier.padding(top = 12.dp), style = Backlit.numeral(72), maxLines = 1)
                PageLine(tr("You and {1}", person.short), if (both.pairs.isEmpty()) tr("No game that you both rated yet") else if (both.enough) trn(both.pairs.size, "1 game in common", "{n} games in common") + ", " + tr("{1} apart on average", score(Math.round(both.average).toInt())) else trn(both.pairs.size, "1 game in common", "{n} games in common"))
            }
            val (near, far) = both.ends()
            // With only a few, near and far say nothing.
            if (both.pairs.size < 4) Column(Modifier.padding(top = 20.dp)) { both.pairs.forEach { Scale(model, state, me, person, it, open) } }
            else {
                SectionTitle(tr("Closest"), Modifier.padding(top = 24.dp, bottom = 4.dp)); near.forEach { Scale(model, state, me, person, it, open) }
                SectionTitle(tr("Furthest apart"), Modifier.padding(top = 24.dp, bottom = 4.dp)); far.forEach { Scale(model, state, me, person, it, open) }
            }
            if (loved.isNotEmpty()) {
                SectionTitle(tr("{1} loved, you have not played", person.short), Modifier.padding(top = 28.dp, bottom = 12.dp))
                Strip(8.dp) {
                    items(loved.size, { loved[it].uri }) { i ->
                        val post = loved[i]
                        Cover(
                            artOf(model, mine, post.title, post.cover, post), post.title, 12.dp,
                            Modifier.width(104.dp).aspectRatio(2 / 3f).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = tr("Open game"), role = Role.Button) { open("look/${Uri.encode(post.title)}?year=${post.year ?: 0}") }
                                .semantics { contentDescription = tr("{1}, {2} out of 10", post.title, score(post.tenths!!)) },
                            titled = true, badge = score(post.tenths!!),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PageLine(title: String, under: String) {
    Text(title, Modifier.padding(top = 8.dp), style = Backlit.currentTitle, textAlign = TextAlign.Center)
    Muted(under, Modifier.padding(top = 4.dp), Backlit.body.copy(textAlign = TextAlign.Center))
}

/** One game with both faces on the same scale from 0 to 10. */
@Composable
private fun Scale(model: BacklitViewModel, state: AppState, me: Person?, person: Person, pair: Common.Pair, open: (String) -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClickLabel = tr("Open game"), role = Role.Button) { open("game/${pair.gameId}?from=shelf") }.padding(vertical = 8.dp)
        .semantics(mergeDescendants = true) { contentDescription = tr("{1}. You {2}, {3} {4}", pair.title, score(pair.mine), person.short, score(pair.theirs)) },
    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
) {
    val c = Backlit.colors
    pair.gameId?.let(state::entry)?.let { Cover(model.covers.art(it.game), pair.title, 8.dp, Modifier.width(48.dp).aspectRatio(2 / 3f), small = true) }
    Column(Modifier.weight(1f).clearAndSetSemantics {}, Arrangement.spacedBy(8.dp)) {
        Text(pair.title, style = Backlit.item, maxLines = 2, overflow = TextOverflow.Ellipsis)
        BoxWithConstraints(Modifier.fillMaxWidth().height(24.dp)) {
            val room = maxWidth - 24.dp
            Box(Modifier.align(Alignment.Center).fillMaxWidth().height(2.dp).background(c.line))
            Box(Modifier.align(Alignment.CenterStart).offset(x = 12.dp + room * (minOf(pair.mine, pair.theirs) / 100f)).width(room * (abs(pair.mine - pair.theirs) / 100f)).height(3.dp).background(c.muted))
            @Composable fun at(who: Person, points: Int) = Box(Modifier.align(Alignment.CenterStart).offset(x = room * (points / 100f)).size(24.dp).clip(CircleShape).background(c.ground), Alignment.Center) { Face(who, 22) }
            at(person, pair.theirs)
            if (me != null) at(me, pair.mine)
        }
    }
    Column(Modifier.widthIn(min = 36.dp).clearAndSetSemantics {}, horizontalAlignment = Alignment.End) { Text(score(pair.mine), style = Backlit.nav); Muted(score(pair.theirs)) }
}
