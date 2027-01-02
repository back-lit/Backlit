package app.backlit.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.backlit.BacklitViewModel
import app.backlit.social.Kind
import app.backlit.social.Like
import app.backlit.social.Post
import app.backlit.social.SocialState
import app.backlit.tr
import app.backlit.trn
import java.time.LocalDate

/** When it starts, who is in, and with [whole] how far each of them is. */
@Composable
internal fun Along(model: BacklitViewModel, people: SocialState, post: Post, open: (String) -> Unit, whole: Boolean = false) = Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
    val all = people.along(post)
    val own = post.by == people.known.me
    val inIt = all.any { it.by == people.known.me }
    val starts = post.starts ?: return@Column
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(if (starts > LocalDate.now().toEpochDay()) tr("Starts {1}", day(starts).midway()) else tr("Started {1}", day(starts).midway()), style = Backlit.item)
            if (all.isNotEmpty()) Muted(trn(all.size, "1 person is in", "{n} people are in"), Modifier.padding(top = 2.dp), Backlit.meta)
        }
        if (people.signedIn && !own) Pill(if (inIt) tr("Leave") else tr("I’m in"), { model.social.along(post, !inIt) }, does = if (inIt) tr("Stop playing {1} along", post.title) else tr("Play {1} along", post.title))
    }
    if (whole) all.forEach { one ->
        val who = people.person(one.by)
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { open("person/${one.by}") }.heightIn(min = 64.dp).padding(vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Face(who, 40)
            Column(Modifier.weight(1f)) {
                Text(who.short, style = Backlit.item, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Muted(howFar(one), Modifier.padding(top = 2.dp), Backlit.meta)
                one.progress?.takeIf { !one.done }?.let { Bar(it / 100f, Modifier.padding(top = 8.dp)) }
            }
        }
    }
}

internal fun howFar(one: Like): String = if (one.done) joinDetails(tr("Finished"), one.minutes?.let(::hours)) else joinDetails(one.minutes?.let(::hours), one.progress?.let { tr("about {1}%", it) }).ifEmpty { tr("Not started yet") }

/** "24 games finished, 310 h" */
internal fun yearFacts(post: Post): String = if (post.kind != Kind.YEAR) "" else joinDetails(post.size.takeIf { it > 0 }?.let { trn(it, "1 game finished", "{n} games finished") }, post.minutes?.let(::hours))
