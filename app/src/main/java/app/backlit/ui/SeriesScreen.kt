package app.backlit.ui

import android.net.Uri
import app.backlit.Language
import app.backlit.within
import app.backlit.tr
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.Game
import app.backlit.data.Series
import app.backlit.data.Shelf
import app.backlit.data.Volume
import app.backlit.data.allSeries
import java.time.LocalDate
import kotlinx.coroutines.delay

/** Every series with more than one game to show. */
@Composable
fun AllSeriesScreen(model: BacklitViewModel, state: AppState, openSeries: (String) -> Unit, back: () -> Unit) {
    val all = rememberSeries(state)
    LightOf(all.firstOrNull()?.own?.firstOrNull()?.let { model.covers.art(it.game) }) { Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Glow()
        LazyColumn(Modifier.widthIn(max = 600.dp).fillMaxSize().systemBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { PageHeader(tr("Series"), back) }
            if (all.isEmpty()) item { Empty(tr("No series yet"), tr("Series are found on their own. You can also name one under Edit details on a game.")) { MainButton(tr("Back"), back) } }
            items(all, key = { it.name.lowercase() }) { series ->
                Slab(Modifier.fillMaxWidth(), padding = PaddingValues(12.dp), onClick = { openSeries(series.name) }) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        val face = series.own.maxBy { it.minutes }.game
                        Cover(model.covers.art(face), face.title, 12.dp, Modifier.size(60.dp, 80.dp), small = true)
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(series.name, style = Backlit.section, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Muted(howFar(series), Modifier.padding(top = 2.dp, bottom = 12.dp), Backlit.meta)
                            SeriesBlocks(series, 12.dp)
                        }
                    }
                }
            }
        }
    } }
}

@Composable
internal fun rememberSeries(state: AppState): List<Series> {
    val today = LocalDate.now().toEpochDay()
    return remember(state.seen, state.volumes, today) { allSeries(state.seen, state.volumes, today) }
}

private fun howFar(series: Series) = joinDetails(tr("{1} of {2} finished", series.finished, series.parts.size), series.minutes.takeIf { it > 0 }?.let { tr("{1} played", hours(it)) })

/** One block for each game in the order they came out, lit once it is finished. The one on the go is half lit. */
@Composable
internal fun SeriesBlocks(series: Series, height: Dp, modifier: Modifier = Modifier) {
    val c = Backlit.colors
    val gap = if (series.parts.size > 14) 2.dp else 4.dp
    Row(modifier.fillMaxWidth().height(height).clearAndSetSemantics {}, Arrangement.spacedBy(gap)) {
        series.parts.forEach { part ->
            val lit = when (part.entry?.game?.shelf) { Shelf.FINISHED -> 1f; Shelf.PLAYING -> .5f; else -> 0f }
            Box(Modifier.weight(1f).widthIn(max = 48.dp).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(c.quiet)) {
                if (lit > 0f) Box(Modifier.fillMaxHeight().fillMaxWidth(lit).background(c.edge))
            }
        }
    }
}

/** One series from its first game to its last, with what the user played and what is missing. */
@Composable
fun SeriesScreen(model: BacklitViewModel, state: AppState, name: String, openGame: (Long, String) -> Unit, visit: (Volume) -> Unit, back: () -> Unit) {
    val today = LocalDate.now().toEpochDay()
    var called by rememberSaveable { mutableStateOf(name) }
    val series = remember(state.seen, state.volumes, called) { Series(called, state.seen, state.volumes, today) }
    var naming by rememberSaveable { mutableStateOf(false) }
    if (naming) SheetFrame({ naming = false }) { leave ->
        var text by rememberSaveable { mutableStateOf(called) }
        SheetTitle(tr("Rename the series"), tr("For every game in it"))
        OutlinedTextField(
            text, { text = it.take(80) }, Modifier.fillMaxWidth(), label = { Text(tr("Name")) }, singleLine = true, shape = RoundedCornerShape(16.dp),
            textStyle = Backlit.body, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words),
        )
        MainButton(tr("Save"), { val to = text.trim(); if (to != called) { model.renameSeries(called, to); called = to }; leave() }, Modifier.fillMaxWidth(), text.isNotBlank())
    }
    // An undone rename leaves nothing under the new name.
    LaunchedEffect(series.own.isEmpty()) { if (series.own.isEmpty() && called != name) { delay(400); called = name } }
    LightOf(series.own.maxByOrNull { it.minutes }?.let { model.covers.art(it.game) }) { Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Glow()
        LazyColumn(Modifier.widthIn(max = 600.dp).fillMaxSize().systemBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp)) {
            item {
                PageHeader(called, back) {
                    if (series.own.isNotEmpty()) {
                        var open by remember { mutableStateOf(false) }
                        Box {
                            RoundAction(Icons.More, tr("More"), { open = true })
                            DropdownMenu(open, { open = false }) { DropdownMenuItem({ Text(tr("Rename")) }, { open = false; naming = true }) }
                        }
                    }
                }
            }
            if (series.own.isEmpty()) { item { Empty(tr("Nothing left here"), tr("None of your games belong to this series now.")) { MainButton(tr("Back"), back) } }; return@LazyColumn }
            item {
                Column(Modifier.padding(top = 24.dp, bottom = 16.dp).semantics(mergeDescendants = true) {}) {
                    Numeral("${series.finished}", tr("of {1} finished", series.parts.size), 88, Modifier.snug(88), Backlit.section)
                    val more = joinDetails(series.minutes.takeIf { it > 0 }?.let { tr("{1} played", hours(it)) }, series.average?.let { tr("{1} on average", score(it)) })
                    if (more.isNotEmpty()) Muted(more, Modifier.padding(top = 12.dp), Backlit.body)
                    SeriesBlocks(series, 24.dp, Modifier.padding(top = 20.dp))
                }
            }
            series.next?.let { next ->
                item {
                    Slab(Modifier.fillMaxWidth().padding(bottom = 12.dp), padding = PaddingValues(16.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Cover(artOf(model, next), next.title, 12.dp, Modifier.size(72.dp, 96.dp), small = true)
                            Column(Modifier.weight(1f)) {
                                Muted(if (next.entry?.game?.shelf == Shelf.PLAYING) tr("Playing now") else tr("Next in the series"), style = Backlit.meta)
                                Text(next.title, Modifier.padding(top = 2.dp, bottom = 12.dp), style = Backlit.section, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                val entry = next.entry
                                if (entry != null) Pill(tr("Open"), { openGame(entry.game.id, "series") }, does = tr("Open {1}", next.title))
                                else Pill(tr("See the game"), { next.volume?.let(visit) }, does = tr("See {1}", next.title))
                            }
                        }
                    }
                }
            }
            item { SectionTitle(tr("In order of release"), Modifier.padding(top = 12.dp, bottom = 4.dp)) }
            items(series.parts, key = { it.entry?.game?.id ?: it.title }) { part -> PartRow(model, part, { openGame(it, "series") }, visit, Modifier.animateItem(tween(180), Springs.slide, tween(120))) }
        }
    } }
}

private fun artOf(model: BacklitViewModel, part: Series.Part) = model.covers.art(part.entry?.game ?: part.volume!!.toGame())

@Composable
private fun PartRow(model: BacklitViewModel, part: Series.Part, open: (Long) -> Unit, visit: (Volume) -> Unit, modifier: Modifier) {
    val game = part.entry?.game
    val volume = part.volume
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                .clickable(onClickLabel = tr("Open game"), role = Role.Button) { if (game != null) open(game.id) else volume?.let(visit) }.padding(vertical = 8.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            // A game that is not here is dimmer, so what is owned reads as one line down the page.
            Cover(artOf(model, part), part.title, 12.dp, (if (game != null) Modifier.travels("series-${game.id}") else Modifier).size(48.dp, 64.dp).graphicsLayer { alpha = if (game != null) 1f else .5f }, small = true)
            Column(Modifier.weight(1f)) {
                Text(part.title, color = if (game != null) Backlit.colors.ink else Backlit.colors.muted, style = Backlit.item, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val soon = part.releasedOn?.takeIf { it > LocalDate.now().toEpochDay() }
                val where = (game?.let { it.status?.label ?: it.shelf.label } ?: tr("Not in your library")).within()
                Muted(joinDetails(if (soon != null) release(soon) else part.year?.toString(), where).replaceFirstChar(Char::uppercase), Modifier.padding(top = 2.dp), Backlit.meta)
            }
            if (game?.tenths != null) Text(score(game.tenths), Modifier.semantics { contentDescription = tr("Rated {1} out of 10", score(game.tenths)) }, style = Backlit.numeral(24))
        }
        if (game == null && volume != null) IconAction(Icons.Add, tr("Add {1} to your wishlist", part.title), { model.wishFor(volume) }, Modifier.offset(x = 12.dp))
    }
}

private val places = listOf("st", "nd", "rd")
private fun nth(n: Int) = "$n" + if (!Language.english) "" else if (n % 100 in 11..13) "th" else places.getOrElse(n % 10 - 1) { "th" }

/** What IGDB finds like this game, less what the user has already. */
@Composable
internal fun Similar(model: BacklitViewModel, game: Game, state: AppState, open: (String) -> Unit, modifier: Modifier = Modifier) {
    val all by produceState(emptyList<Volume>(), game.igdbId, state.preferences.igdbReady) { value = emptyList(); value = model.similar(game) }
    val shown = remember(all, state.entries) { all.filter { v -> state.entries.none { v.isFor(it.game) } }.take(10) }
    if (shown.isEmpty()) return
    Part(tr("Similar games"), modifier) {
        LazyRow(Modifier.fillMaxWidth().keepsSwipe().height(144.dp), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown, { it.title }) { one ->
                Cover(
                    remember(one) { model.covers.art(one.toGame()) }, one.title, 12.dp,
                    Modifier.size(96.dp, 144.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = tr("Open game"), role = Role.Button) { open("look/${Uri.encode(one.title)}?year=${one.year ?: 0}&igdb=${one.igdbId ?: 0}") }.semantics { contentDescription = joinDetails(one.title, one.year?.toString()) },
                    small = true, titled = true,
                )
            }
        }
    }
}

/** Where a game stands in its series, on the game's own page. */
@Composable
internal fun InSeries(game: Game, state: AppState, open: (String) -> Unit, modifier: Modifier = Modifier) {
    if (game.series.isBlank()) return
    val series = remember(state.seen, state.volumes, game.series) { Series(game.series, state.seen, state.volumes, LocalDate.now().toEpochDay()) }
    if (series.parts.size < 2) return
    Part(tr("Series"), modifier) {
        Slab(Modifier.padding(horizontal = 20.dp).fillMaxWidth(), padding = PaddingValues(20.dp), onClick = { open(series.name) }) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(series.name, style = Backlit.item)
                    val at = series.parts.indexOfFirst { it.entry?.game?.id == game.id }
                    Muted(joinDetails(if (at < 0) null else tr("{1} of {2}", nth(at + 1), series.parts.size), if (series.finished == 0) null else tr("{1} finished", series.finished)), Modifier.padding(top = 2.dp), Backlit.meta)
                }
                Icon(Icons.Next, null, Modifier.size(20.dp))
            }
            SeriesBlocks(series, 16.dp, Modifier.padding(top = 16.dp))
        }
    }
}
