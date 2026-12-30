package app.backlit.ui

import app.backlit.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.Written
import app.backlit.data.search

/** Finds words in everything the user wrote, and leads to where they wrote it. */
@Composable
fun NoteSearchScreen(model: BacklitViewModel, state: AppState, openDay: (Long) -> Unit, openReview: (Long) -> Unit, openGame: (Long, String) -> Unit, back: () -> Unit) {
    var find by rememberSaveable { mutableStateOf("") }
    val found = remember(state.seen, find) { search(state.seen, find) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (find.isEmpty()) focus.requestFocus() }
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 600.dp).fillMaxSize().systemBarsPadding().imePadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { PageHeader(tr("Your notes"), back) }
            item { SearchField(find, { find = it }, tr("A word you wrote"), Modifier.fillMaxWidth().focusRequester(focus)) }
            item {
                Muted(when {
                    find.trim().length < 2 -> tr("Searches your reviews, session notes and checklists")
                    found.isEmpty() -> tr("Nothing you wrote has \"{1}\" in it", find.trim())
                    found.size == 1 -> tr("Found once")
                    else -> tr("Found {1} times", found.size)
                }, Modifier.padding(vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }, Backlit.body)
            }
            items(found.take(200)) { hit ->
                val game = hit.entry.game
                Slab(Modifier.fillMaxWidth(), padding = PaddingValues(16.dp), onClick = {
                    when (hit.kind) {
                        Written.Kind.NOTE -> openDay(hit.day!!)
                        Written.Kind.REVIEW -> openReview(game.id)
                        Written.Kind.STEP -> openGame(game.id, "notes")
                    }
                }) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Cover(model.covers.art(game), game.title, 8.dp, Modifier.size(36.dp, 48.dp), small = true)
                        Column(Modifier.weight(1f)) {
                            Text(game.title, style = Backlit.item, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Muted(joinDetails(hit.kind.label, hit.day?.let(::fullDay)), style = Backlit.meta, maxLines = 1)
                        }
                    }
                    val (text, at) = remember(hit) { hit.excerpt() }
                    val mark = SpanStyle(Backlit.colors.ink, background = Backlit.colors.quiet)
                    Text(
                        buildAnnotatedString { append(text.take(at.first)); withStyle(mark) { append(text.substring(at)) }; append(text.drop(at.last + 1)) },
                        Modifier.padding(top = 12.dp), Backlit.colors.muted, style = Backlit.body,
                    )
                }
            }
        }
    }
}
