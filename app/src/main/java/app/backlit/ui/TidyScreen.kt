package app.backlit.ui

import app.backlit.data.PlayState
import androidx.compose.runtime.LaunchedEffect
import app.backlit.data.twins
import app.backlit.tr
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
fun TidyScreen(model: BacklitViewModel, state: AppState, openSheet: (Sheet) -> Unit, open: (String) -> Unit, back: () -> Unit) {
    val left = remember(state.entries, state.feats, state.preferences.waved) { Untidy(state.entries, state.feats, state.preferences.waved) }
    var whole by rememberSaveable { mutableStateOf(ArrayList<String>()) }
    var several by rememberSaveable { mutableStateOf(false) }
    val pairs = remember(state.entries) { twins(state.entries) }
    var joining by rememberSaveable { mutableStateOf<List<Long>?>(null) }
    joining?.let { (a, b) ->
        val one = state.entry(a)
        val other = state.entry(b)
        if (one == null || other == null) LaunchedEffect(Unit) { joining = null }
        else SheetFrame({ joining = null }) { leave -> MergeForm(model, one, other) { keep, gone -> model.merge(keep, gone); leave() } }
    }

    fun <T : Any> LazyListScope.part(title: String, about: String, all: List<T>, key: (T) -> String, end: @Composable () -> Unit = {}, row: @Composable (T) -> Unit) {
        if (all.isEmpty()) return
        item(key = title) {
            Column(Modifier.animateItem(tween(180), Springs.slide, tween(120)).padding(top = 24.dp, bottom = 4.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    SectionTitle(title, Modifier.weight(1f))
                    end()
                    Muted("${all.size}")
                }
                if (about.isNotEmpty()) Muted(about, Modifier.padding(top = 2.dp), Backlit.meta)
            }
        }
        items(if (title in whole) all else all.take(FEW), key = key) { Box(Modifier.animateItem(tween(180), Springs.slide, tween(120))) { row(it) } }
        if (all.size > FEW && title !in whole) item(key = "$title more") {
            TextButton({ whole = ArrayList(whole + title) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(tr("Show all {1}", all.size), color = Backlit.colors.ink) }
        }
    }

    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 600.dp).fillMaxSize().systemBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { PageHeader(tr("Tidy up"), back) }
            if (left.count == 0) item { Empty(tr("Nothing to tidy up"), "") { MainButton(tr("Back"), back) } }
            part(tr("Here twice"), tr("Combining adds up the hours and keeps every note."), pairs, { "t${it.keep.game.id}-${it.other.game.id}" }) { pair -> TwinRow(model, pair) { joining = listOf(pair.keep.game.id, pair.other.game.id) } }
            part(tr("Maybe finished"), tr("An achievement says so"), left.ended, { "f${it.first.game.id}" }) { (entry, feat) ->
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { GameRow(model, entry, joinDetails(feat.name, day(feat.doneOn!!))) { open("game/${entry.game.id}?from=tidy") } }
                    Pill(tr("Finished"), { model.endedThen(entry, feat.doneOn!!) }, does = tr("Move {1} to Finished, on {2}", entry.game.title, longDay(feat.doneOn!!)))
                    IconAction(Icons.Close, tr("{1} is not finished", entry.game.title), { model.wave("ended ${entry.game.id}") })
                }
            }
            part(tr("Unknown days"), tr("These could be from any of the days shown"), left.unsure, { "s${it.second.id}" }) { (entry, session) ->
                Unsure(model, entry, session) { openSheet(Sheet(Sheet.Kind.SESSION, session.id)) }
            }
            part(tr("No finish date"), tr("They count for no year until they have one"), left.endless, { "p${it.second.playthrough.id}" }) { (entry, play) -> Endless(model, entry, play, left.dayFor(entry)) { openSheet(Sheet(Sheet.Kind.PLAYTHROUGH, play.playthrough.id)) } }
            part(tr("No platform"), "", left.placeless, { "c${it.game.id}" }, end = { if (left.placeless.size > 1) Pill(tr("Set for all"), { several = true }) }) {
                GameRow(model, it, it.game.shelf.label, end = { Icon(Icons.Next, null, Modifier.size(20.dp)) }) { openSheet(Sheet(Sheet.Kind.COPY, it.game.id)) }
            }
            part(tr("No cover"), if (state.preferences.gridKey.isEmpty()) tr("Connect box art in Settings to have more found") else "", left.coverless, { "v${it.game.id}" }) {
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
        (from..session.playedOn).toList().takeLast(7).forEach { d -> Pill(day(d), { model.settle(entry.game.id, session, d) }, does = tr("Put {1} on {2}", entry.game.title, longDay(d))) }
        if (session.playedOn - from >= 7) Pill(tr("Another day"), edit)
    }
}

@Composable
private fun Endless(model: BacklitViewModel, entry: GameEntry, play: PlaythroughWithSessions, told: Long?, edit: () -> Unit) {
    val last = told.takeIf { play.playthrough.state == PlayState.FINISHED } ?: play.sessions.maxOfOrNull { it.playedOn }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { GameRow(model, entry, joinDetails(play.playthrough.state.label, play.playthrough.platform), open = edit) }
        // The day it was last played is most often the day it ended.
        if (last != null) Pill(day(last), { model.update(play.playthrough.copy(endedOn = last)) }, does = tr("Set the day for {1} to {2}", entry.game.title, longDay(last)))
        else Pill(tr("Set a day"), edit, does = tr("Set the day for {1}", entry.game.title))
    }
}

