package app.backlit.ui

import androidx.compose.material3.Icon
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.GameEntry
import app.backlit.data.PlaythroughWithSessions
import app.backlit.data.Session
import app.backlit.data.Untidy

/** How many of each kind are shown before the rest is asked for. */
private const val FEW = 5

/** Everything the library lacks, each with the shortest way to put it right. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TidyScreen(model: BacklitViewModel, state: AppState, openGame: (Long, String) -> Unit, openSheet: (Sheet) -> Unit, open: (String) -> Unit, back: () -> Unit) {
    val left = remember(state.entries) { Untidy(state.entries) }
    var whole by rememberSaveable { mutableStateOf(ArrayList<String>()) }
    var several by rememberSaveable { mutableStateOf(false) }

    fun <T : Any> LazyListScope.part(title: String, about: String, all: List<T>, key: (T) -> String, end: @Composable () -> Unit = {}, row: @Composable (T) -> Unit) {
        if (all.isEmpty()) return
        item(key = title) {
            Column(Modifier.animateItem(tween(180), Springs.slide, tween(120)).padding(top = 24.dp, bottom = 4.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    SectionTitle(title, Modifier.weight(1f))
                    end()
                    Muted("${all.size}")
                }
                Muted(about, Modifier.padding(top = 2.dp), Backlit.meta)
            }
        }
        items(if (title in whole) all else all.take(FEW), key = key) { Box(Modifier.animateItem(tween(180), Springs.slide, tween(120))) { row(it) } }
        if (all.size > FEW && title !in whole) item(key = "$title more") {
            TextButton({ whole = ArrayList(whole + title) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Show all ${all.size}", color = Backlit.colors.ink) }
        }
    }

    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 600.dp).fillMaxSize().systemBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { PageHeader("Tidy up", back) }
            if (left.count == 0) item { Empty("Nothing to tidy up", "Every game has a cover and a platform, and every entry has its day.") { MainButton("Back", back) } }
            if (left.twice > 0) item(key = "twice") {
                Column(Modifier.fillMaxWidth().acrylic()) { OpenRow("Games here twice", "${left.twice}", { open("twins") }, under = "Combine them, or say they are two games") }
            }
            part("Unknown days", "Your phone could not reach the service in between, so these could be from any of the days shown", left.unsure, { "s${it.second.id}" }) { (entry, session) ->
                Unsure(model, entry, session) { openSheet(Sheet(Sheet.Kind.SESSION, session.id)) }
            }
            part("No finish date", "They count for no year until they have one", left.endless, { "p${it.second.playthrough.id}" }) { (entry, play) -> Endless(model, entry, play) { openSheet(Sheet(Sheet.Kind.PLAYTHROUGH, play.playthrough.id)) } }
            part("No platform", "What you play them on, for filters and statistics", left.placeless, { "c${it.game.id}" }, end = { if (left.placeless.size > 1) Pill("Set for all", { several = true }) }) {
                GameRow(model, it, it.game.shelf.label, end = { Icon(Icons.Next, null, Modifier.size(20.dp)) }) { openSheet(Sheet(Sheet.Kind.COPY, it.game.id)) }
            }
            part("No cover", if (state.preferences.gridKey.isEmpty()) "Choose a picture, or connect box art in Settings to have more found" else "None was found, so choose one", left.coverless, { "v${it.game.id}" }) {
                GameRow(model, it, it.game.year?.toString(), end = { Icon(Icons.Next, null, Modifier.size(20.dp)) }) { openSheet(Sheet(Sheet.Kind.COVER, it.game.id)) }
            }
        }
    }
    if (several && left.placeless.isNotEmpty()) SheetFrame({ several = false }) { leave ->
        val games = remember { left.placeless }
        CopyForSeveral(games) { platform, ownership -> model.setCopyAll(games.mapTo(mutableSetOf()) { it.game.id }, platform, ownership); leave() }
    }
}

/** One entry and the days it could be from. A tap settles it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Unsure(model: BacklitViewModel, entry: GameEntry, session: Session, edit: () -> Unit) = Column(Modifier.fillMaxWidth().acrylic()) {
    val from = session.since ?: return@Column
    Box(Modifier.padding(start = 12.dp, end = 20.dp, top = 8.dp)) {
        GameRow(model, entry, joinDetails(exactly(session.minutes), session.source.replaceFirstChar(Char::lowercase))) { edit() }
    }
    FlowRow(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp), Arrangement.spacedBy(8.dp)) {
        (from..session.playedOn).toList().takeLast(7).forEach { d -> Pill(day(d), { model.settle(entry.game.id, session, d) }, does = "Put ${entry.game.title} on ${longDay(d)}") }
        if (session.playedOn - from >= 7) Pill("Another day", edit)
    }
}

@Composable
private fun Endless(model: BacklitViewModel, entry: GameEntry, play: PlaythroughWithSessions, edit: () -> Unit) {
    val last = play.sessions.maxOfOrNull { it.playedOn }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { GameRow(model, entry, joinDetails(play.playthrough.state.label, play.playthrough.platform), open = edit) }
        // The day it was last played is most often the day it ended.
        if (last != null) Pill(day(last), { model.update(play.playthrough.copy(endedOn = last)) }, does = "Set ${entry.game.title} to its last session, ${longDay(last)}")
        else Pill("Set a day", edit, does = "Set the day for ${entry.game.title}")
    }
}

