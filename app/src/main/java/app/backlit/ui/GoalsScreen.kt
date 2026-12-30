package app.backlit.ui

import app.backlit.tr
import app.backlit.data.title
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.AwardKind
import app.backlit.data.Challenge
import app.backlit.data.ChallengeKind
import app.backlit.data.GameEntry
import app.backlit.data.YearReview
import app.backlit.data.progress
import java.time.LocalDate
import kotlinx.coroutines.flow.map

/** The challenges the user set for a year, with how far each one is. */
@Composable
internal fun ChallengesPart(model: BacklitViewModel, state: AppState, year: Int) {
    val now = LocalDate.now().year
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    val here = state.challenges.filter { it.year == year }.sortedBy { it.id }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            SectionTitle(tr("Challenges"), Modifier.weight(1f))
            if (here.isNotEmpty() && year >= now) IconAction(Icons.Add, tr("New challenge"), { editing = 0 })
        }
        here.forEach { one -> ChallengeCard(one, one.progress(state.entries)) { editing = one.id } }
        if (here.isEmpty()) {
            if (year < now) Muted(tr("None in {1}", year), style = Backlit.body)
            else Slab(Modifier.fillMaxWidth(), onClick = { editing = 0 }) {
                Text(tr("New challenge"), style = Backlit.item)
                Muted(tr("Such as five games under 10 hours, or something from before 2000"), Modifier.padding(top = 4.dp))
            }
        }
    }
    val id = editing
    if (id != null) SheetFrame({ editing = null }) { leave ->
        val old = state.challenges.find { it.id == id }
        ChallengeForm(old ?: Challenge(kind = ChallengeKind.SHORT, target = 5, bound = 10, year = year), { model.save(it); leave() }, if (old == null) null else ({ model.delete(old); leave() }))
    }
}

@Composable
private fun ChallengeCard(one: Challenge, done: Int, edit: () -> Unit) = Slab(Modifier.fillMaxWidth(), padding = PaddingValues(20.dp), onClick = edit) {
    val c = Backlit.colors
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Text(one.title, Modifier.weight(1f), style = Backlit.section)
        if (done >= one.target) Icon(Icons.Check, tr("Done"), Modifier.size(24.dp))
    }
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Box(Modifier.weight(1f).height(12.dp).clip(RoundedCornerShape(4.dp)).background(c.quiet)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth((done / one.target.toFloat()).coerceIn(0f, 1f)).background(c.edge))
        }
        Text(tr("{1} of {2}", done, one.target), style = Backlit.nav)
    }
}

@Composable
private fun ChallengeForm(one: Challenge, save: (Challenge) -> Unit, delete: (() -> Unit)?) {
    var kind by rememberSaveable { mutableStateOf(one.kind) }
    var target by rememberSaveable { mutableIntStateOf(one.target) }
    var bound by rememberSaveable { mutableIntStateOf(one.bound) }
    val now = LocalDate.now().year
    var year by rememberSaveable { mutableIntStateOf(one.year) }
    // A number that suits what it counts, until the user sets their own.
    fun pick(to: ChallengeKind) {
        kind = to
        target = when (to) { ChallengeKind.HOURS -> 200; ChallengeKind.DAYS -> 100; else -> 5 }
        bound = when (to) { ChallengeKind.SHORT -> 10; ChallengeKind.LONG -> 40; ChallengeKind.OLD -> 2010; else -> 0 }
    }
    SheetTitle(if (one.id == 0L) tr("New challenge") else tr("Edit challenge"), one.copy(kind = kind, target = target.coerceAtLeast(1), bound = bound).title)
    FlowRow(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) { ChallengeKind.entries.forEach { Chip(kind == it, { if (kind != it) pick(it) }, it.label, small = true, role = Role.RadioButton) } }
    Column {
        Count(when (kind) { ChallengeKind.GENRES -> tr("Genres"); ChallengeKind.PLATFORMS -> tr("Platforms"); ChallengeKind.HOURS -> tr("Hours"); ChallengeKind.DAYS -> tr("Days"); else -> tr("Games") }, target, if (kind == ChallengeKind.DAYS) 366 else 9999) { target = it }
        kind.ask?.let { ask -> Count(ask, bound) { bound = it } }
    }
    if (one.year <= now) Row(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) { listOf(now, now + 1).plus(one.year).distinct().sorted().forEach { y -> Chip(year == y, { year = y }, "$y", small = true, role = Role.RadioButton) } }
    MainButton(tr("Save challenge"), { save(one.copy(kind = kind, target = target, bound = if (kind.ask == null) 0 else bound, year = year)) }, Modifier.fillMaxWidth(), target > 0 && (kind.ask == null || bound > 0))
    if (delete != null) TextButton(delete, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(tr("Remove challenge"), color = Backlit.colors.ink) }
}

/** The user's own awards, year by year. */
@Composable
fun AwardsScreen(model: BacklitViewModel, state: AppState, from: Int, openGame: (Long, String) -> Unit, back: () -> Unit) {
    val years = remember(state.entries) { (YearReview.years(state.entries) + state.entries.flatMap { e -> e.awards.map { it.year } }).distinct().sortedDescending() }
    var year by rememberSaveable { mutableIntStateOf(from.takeIf { it in years } ?: years.firstOrNull() ?: LocalDate.now().year) }
    var choosing by rememberSaveable { mutableStateOf<AwardKind?>(null) }
    fun winner(kind: AwardKind) = state.entries.find { e -> e.awards.any { it.year == year && it.kind == kind } }
    LightOf(winner(AwardKind.GAME)?.let { model.covers.art(it.game) }) { Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Glow()
        Column(
            Modifier.widthIn(max = 600.dp).fillMaxSize().verticalScroll(rememberScrollState()).systemBarsPadding().padding(horizontal = 20.dp).padding(bottom = 32.dp),
            Arrangement.spacedBy(12.dp),
        ) {
            PageHeader(tr("Your awards"), back)
            if (years.isEmpty()) Empty(tr("No games to choose from yet"), tr("Play something first, then name your game of the year.")) { MainButton(tr("Back"), back) }
            else {
                if (years.size > 1) Strip(8.dp) { items(years) { y -> Chip(year == y, { year = y }, "$y", small = true) } }
                // The main award is shown as large as it is. The others are lines under it.
                val best = winner(AwardKind.GAME)
                if (best != null) SceneCard(model.covers.art(best.game).scenes, { openGame(best.game.id, "awards") }, height = 400.dp) {
                    Muted("${AwardKind.GAME.label} $year")
                    GameTitle(best.game.title, listOf(36, 28, 24), Modifier.padding(top = 4.dp), isHeading = false)
                    QuietButton(tr("Change"), { choosing = AwardKind.GAME }, Modifier.padding(top = 16.dp))
                } else Slab(Modifier.fillMaxWidth(), padding = PaddingValues(24.dp)) {
                    Text("${AwardKind.GAME.label} $year", style = Backlit.currentTitle)
                    Spacer(Modifier.height(16.dp))
                    MainButton(tr("Choose the game"), { choosing = AwardKind.GAME })
                }
                Column(Modifier.padding(top = 4.dp)) {
                    AwardKind.entries.drop(1).forEach { kind ->
                        val won = winner(kind)
                        if (won != null) GameRow(model, won, kind.label, end = { Icon(Icons.Next, null, Modifier.size(20.dp)) }) { choosing = kind }
                        else Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button) { choosing = kind }.padding(vertical = 4.dp),
                            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(48.dp, 64.dp).control(12.dp), Alignment.Center) { Icon(Icons.Add, null, Modifier.size(20.dp), Backlit.colors.muted) }
                            Column(Modifier.weight(1f)) { Text(kind.label, style = Backlit.item); Muted(tr("Not given yet"), Modifier.padding(top = 2.dp), Backlit.meta) }
                            Icon(Icons.Next, null, Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    } }
    val kind = choosing
    if (kind != null) SheetFrame({ choosing = null }) { leave ->
        val won = winner(kind)
        val review = remember(state.entries, year) { YearReview(state.entries, year) }
        SheetTitle(kind.label, tr("Games you played in {1}", year))
        val part = when (kind) { AwardKind.GAME -> null; AwardKind.STORY -> 0; AwardKind.ART -> 2; AwardKind.SOUNDTRACK -> 3 }
        fun points(e: GameEntry) = part?.let { e.game.parts[it].second } ?: e.game.tenths
        Column {
            review.played.sortedWith(compareByDescending<GameEntry> { points(it) ?: 0 }.thenBy { it.game.title }).forEach { entry ->
                GameRow(model, entry, null, entry == won, end = { points(entry)?.let { Text(score(it), style = Backlit.numeral(20)) } }) { model.award(year, kind, entry.game.id); leave() }
            }
            if (review.played.isEmpty()) Muted(tr("Nothing logged or finished in {1}", year), style = Backlit.body)
        }
        if (won != null) QuietButton(tr("Take the award back"), { model.award(year, kind, null); leave() }, Modifier.fillMaxWidth())
    }
}
