package app.backlit.ui

import app.backlit.dates
import app.backlit.Language
import app.backlit.tr
import app.backlit.trn
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.GameEntry
import app.backlit.data.Releases
import java.time.LocalDate
import java.time.format.TextStyle

/** What is coming, month by month. */
@Composable
fun ReleasesScreen(model: BacklitViewModel, state: AppState, openGame: (Long, String) -> Unit, openSheet: (Sheet) -> Unit, back: () -> Unit) {
    val today = LocalDate.now().toEpochDay()
    val seen = remember(state.seen, today) { Releases(state.seen, today) }
    val next = seen.next
    LightOf(next?.let { model.covers.art(it.game) }) { Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Glow()
        LazyColumn(Modifier.widthIn(max = 600.dp).fillMaxSize().systemBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp)) {
            item { PageHeader(tr("Release calendar"), back) }
            if (next == null && seen.out.isEmpty() && seen.undated.isEmpty()) {
                item { Empty(tr("Nothing to wait for"), tr("Games on your wishlist that are not out yet line up here.")) { MainButton(tr("Back"), back) } }
                return@LazyColumn
            }
            item {
                Column(Modifier.padding(top = 24.dp, bottom = 12.dp).semantics(mergeDescendants = true) {}) {
                    if (next == null) Text(tr("No days set yet"), style = Backlit.currentTitle)
                    else {
                        val days = (next.game.releasedOn!! - today).toInt()
                        if (days > 1) Numeral("$days", trn(days, "day", "days"), 88, Modifier.snug(88), Backlit.section) else Text(trn(days, "Tomorrow", "Today"), style = Backlit.numeral(56))
                        Text(tr("until {1}", next.game.title).takeIf { days > 1 } ?: tr("{1} is out", next.game.title), Modifier.padding(top = 12.dp), Backlit.colors.muted, style = Backlit.section)
                    }
                }
            }
            seen.months.forEach { (month, games) ->
                item(key = month.toString()) { SectionTitle(month.format(dates("LLLL yyyy")).replaceFirstChar(Char::titlecase), Modifier.padding(top = 20.dp, bottom = 4.dp)) }
                items(games, key = { it.game.id }) { entry -> ReleaseRow(model, entry, today, { openGame(entry.game.id, "releases") }) }
            }
            if (seen.out.isNotEmpty()) {
                item { SectionTitle(tr("Out now"), Modifier.padding(top = 20.dp, bottom = 4.dp)) }
                items(seen.out, key = { it.game.id }) { entry -> ReleaseRow(model, entry, today, { openGame(entry.game.id, "releases") }) }
            }
            if (seen.undated.isNotEmpty()) {
                item { SectionTitle(tr("No day yet"), Modifier.padding(top = 20.dp, bottom = 4.dp)) }
                items(seen.undated, key = { it.game.id }) { entry ->
                    GameRow(model, entry, entry.game.year?.let { tr("Expected in {1}", it) } ?: tr("No year yet"), from = "releases", end = { Pill(tr("Set a day"), { openSheet(Sheet(Sheet.Kind.RELEASE, entry.game.id)) }, does = tr("Set the release day of {1}", entry.game.title)) }) { openGame(entry.game.id, "releases") }
                }
            }
        }
    } }
}

@Composable
private fun ReleaseRow(model: BacklitViewModel, entry: GameEntry, today: Long, open: () -> Unit) {
    val game = entry.game
    val on = LocalDate.ofEpochDay(game.releasedOn!!)
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(52.dp).semantics(mergeDescendants = true) {}) {
            Text("${on.dayOfMonth}", style = Backlit.numeral(28), maxLines = 1)
            Muted(on.dayOfWeek.getDisplayName(TextStyle.SHORT, Language.locale), style = Backlit.meta, maxLines = 1)
        }
        Box(Modifier.weight(1f)) {
            val days = game.releasedOn - today
            GameRow(model, entry, joinDetails(if (days > 1) tr("In {1}", if (days < 60) tr("{1} days", days) else tr("{1} months", (days + 15) / 30)) else release(game.releasedOn), moved(game)), from = "releases", open = open)
        }
        if (game.releasedOn >= today) IconAction(Icons.CalendarAdd, tr("Add {1} to your calendar", game.title), { if (!addToCalendar(context, game.title, game.releasedOn)) model.say(tr("No calendar app found on this phone")) }, Modifier.offset(x = 12.dp))
    }
}

/** Opens the phone's calendar with the day filled in. The user saves it there, so no permission is needed. False when there is no calendar. */
private fun addToCalendar(context: Context, title: String, on: Long): Boolean = try {
    // Whole days are counted from midnight in UTC, wherever the phone is.
    context.startActivity(
        Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.Events.TITLE, tr("{1} is out", title)).putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, on * 86_400_000L).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, (on + 1) * 86_400_000L),
    )
    true
} catch (e: ActivityNotFoundException) {
    false
}
