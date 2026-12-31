package app.backlit.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.backlit.BacklitViewModel
import app.backlit.data.GameEntry
import app.backlit.social.MOST_CHOICES
import app.backlit.social.Post
import app.backlit.social.SocialState
import app.backlit.tr
import app.backlit.trn

/** The games of a vote. A tap votes for one, or for none when it was the same one again. How many votes each has shows once the user has voted, so nobody is led by it. */
@Composable
internal fun Ballot(model: BacklitViewModel, people: SocialState, mine: OwnGames, post: Post, open: (String) -> Unit, modifier: Modifier = Modifier, covers: Boolean = false) = Column(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
    val c = Backlit.colors
    val own = post.by == people.known.me
    val chosen = people.choice(post.uri)
    val votes = people.votes(post)
    val total = votes.sum()
    val shown = own || chosen != null || !people.signedIn
    post.games.forEachIndexed { i, game ->
        val part by animateFloatAsState(if (shown && total > 0) votes[i] / total.toFloat() else 0f, Springs.settle, label = "votes")
        val count = trn(votes[i], "1 vote", "{n} votes")
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.quiet).drawBehind { drawRect(c.main.copy(alpha = .22f), size = Size(size.width * part.coerceIn(0f, 1f), size.height)) }
                .then(
                    if (own) Modifier.clickable(onClickLabel = tr("Open game"), role = Role.Button) { open(gamePage(mine, game)) }
                    else Modifier.selectable(i == chosen, people.signedIn, Role.RadioButton) { model.social.vote(post, i.takeIf { it != chosen }) },
                ).heightIn(min = 48.dp).padding(horizontal = if (covers) 8.dp else 12.dp, vertical = 8.dp).semantics(mergeDescendants = true) { if (shown) stateDescription = count },
            Arrangement.spacedBy(if (covers) 12.dp else 8.dp), Alignment.CenterVertically,
        ) {
            if (covers) Cover(artOf(model, mine, game.title, game.cover, post), game.title, 8.dp, Modifier.width(44.dp).aspectRatio(2 / 3f), small = true)
            Text(game.title, Modifier.weight(1f), style = Backlit.item, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (i == chosen) Icon(Icons.Check, tr("Your vote"), Modifier.size(20.dp))
            if (shown && total > 0) Text("${votes[i]}", Modifier.semantics { contentDescription = "" }, style = Backlit.item, maxLines = 1)
        }
    }
    if (shown) Muted(if (total == 0) tr("No votes yet") else trn(total, "1 vote", "{n} votes"), style = Backlit.meta)
}

/** Lets others say what to play next. [games] are to choose from, and the first of them are chosen already. */
@Composable
internal fun ColumnScope.AskForm(model: BacklitViewModel, people: SocialState, games: List<GameEntry>, leave: () -> Unit) {
    var picked by rememberSaveable { mutableStateOf(ArrayList(games.take(if (games.size == 2) 2 else 3).map { it.game.id })) }
    val some = picked.mapNotNull { id -> games.find { it.game.id == id } }
    SheetTitle(tr("What should I play next?"), some.joinToString(", ") { it.game.title }.ifEmpty { null })
    Strip(8.dp) {
        items(games, { it.game.id }) { entry ->
            val on = entry.game.id in picked
            val touch = remember { MutableInteractionSource() }
            Cover(
                model.covers.art(entry.game), entry.game.title, 10.dp,
                Modifier.pressScale(touch).width(104.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).marked(on, 10.dp)
                    .opens(touch, null, on) { if (on) picked = ArrayList(picked - entry.game.id) else if (picked.size < MOST_CHOICES) picked = ArrayList(picked + entry.game.id) }
                    .semantics { contentDescription = entry.game.title; stateDescription = if (on) tr("Selected") else tr("Not selected") },
                titled = true,
            )
        }
    }
    if (some.size in 2..MOST_CHOICES) ShareBar(model, people) { audience -> model.social.ask(some, audience, leave) }
    else Muted(tr("Choose two to four games"), style = Backlit.body)
}
