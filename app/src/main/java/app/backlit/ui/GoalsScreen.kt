package app.backlit.ui

import app.backlit.dates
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
import app.backlit.data.daysFor
import app.backlit.data.forecast
import app.backlit.data.progress
import java.time.LocalDate
import kotlinx.coroutines.flow.map
import app.backlit.data.Extra
import app.backlit.trn
import androidx.activity.compose.BackHandler

/** What the user set out to do in a year, with how far each of it is: the games to finish, which stays from year to year, and then the rest. */
@Composable
internal fun GoalsPart(model: BacklitViewModel, state: AppState, year: Int, finished: Int, /** Beside another year, this one says which it is. */ named: Boolean = false) {
    val now = LocalDate.now().year
    // 0 is a new one, and the yearly goal has a number of its own.
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    val more = state.ready(Extra.CHALLENGES)
    val goal = if (year == now) state.preferences.goal else state.preferences.goals[year] ?: 0
    val here = if (more) state.challenges.filter { it.year == year }.sortedBy { it.id } else emptyList()
    val any = goal > 0 || here.isNotEmpty()
    if (!any && year < now) return
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            SectionTitle(if (named) tr("Goals for {1}", year) else tr("Goals"), Modifier.weight(1f))
            if (any && year >= now && (more || goal == 0)) IconAction(Icons.Add, tr("New goal"), { editing = 0 })
        }
        if (goal > 0) GoalCard(trn(goal, "Finish 1 game in {1}", "Finish {n} games in {1}", year), finished, goal, year == now) { editing = YEARLY }
        here.forEach { one -> GoalCard(one.title, one.progress(state.entries), one.target, year == now) { editing = one.id } }
        if (!any) Slab(Modifier.fillMaxWidth(), onClick = { editing = 0 }) {
            Text(tr("New goal"), style = Backlit.item)
            Muted(if (more) tr("Such as 12 games this year, or five under 10 hours") else tr("Such as 12 games this year"), Modifier.padding(top = 4.dp))
        }
    }
    val id = editing
    if (id != null) SheetFrame({ editing = null }) { leave ->
        val old = state.challenges.find { it.id == id }
        GoalForm(
            old ?: Challenge(kind = ChallengeKind.SHORT, target = 5, bound = 10, year = year), yearly = if (id == YEARLY || old == null && goal == 0 && year == now) goal else null, past = year.takeIf { it < now }, only = id == YEARLY || !more,
            saveYearly = { model.setGoal(it, minOf(year, now)); leave() }, save = { model.save(it); leave() },
            delete = if (id == YEARLY) ({ model.setGoal(0, minOf(year, now)); leave() }) else if (old == null) null else ({ model.delete(old); leave() }),
        )
    }
}

private const val YEARLY = -1L

@Composable
private fun GoalCard(title: String, done: Int, target: Int, going: Boolean, edit: () -> Unit) = Slab(Modifier.fillMaxWidth(), padding = PaddingValues(20.dp), onClick = edit) {
    val c = Backlit.colors
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = Backlit.section)
        if (done >= target) Icon(Icons.Check, tr("Done"), Modifier.size(24.dp))
    }
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Box(Modifier.weight(1f).height(12.dp).clip(RoundedCornerShape(4.dp)).background(c.quiet)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth((done / target.toFloat()).coerceIn(0f, 1f)).background(c.edge))
        }
        Text(tr("{1} of {2}", done, target), style = Backlit.nav)
    }
    if (going && done < target) forecast(done, LocalDate.now())?.let { Muted(if (it >= target) tr("At this pace you get there by {1}", LocalDate.now().withDayOfYear(1).plusDays(daysFor(done, target, LocalDate.now())).format(dates("LLLL"))) else tr("At this pace it will be {1} by the end of the year", it), Modifier.padding(top = 8.dp), Backlit.meta) }
}

@Composable
private fun GoalForm(
    one: Challenge, /** The games to finish each year, where that can be set here. 0 is not set yet. */ yearly: Int?, /** Nothing else can be chosen. */ only: Boolean, /** The year of a goal that is over. */ past: Int? = null,
    saveYearly: (Int) -> Unit, save: (Challenge) -> Unit, delete: (() -> Unit)?,
) {
    // Without a kind it is the goal that stays from year to year.
    var kind by rememberSaveable { mutableStateOf(one.kind.takeIf { yearly == null }) }
    var target by rememberSaveable { mutableIntStateOf(if (yearly == null) one.target else if (yearly > 0) yearly else 12) }
    var bound by rememberSaveable { mutableIntStateOf(one.bound) }
    val now = LocalDate.now().year
    var year by rememberSaveable { mutableIntStateOf(one.year) }
    // A number that suits what it counts, until the user sets their own.
    fun pick(to: ChallengeKind?) {
        kind = to
        target = when (to) { ChallengeKind.HOURS -> 200; ChallengeKind.DAYS -> 100; null -> 12; else -> 5 }
        bound = when (to) { ChallengeKind.SHORT -> 10; ChallengeKind.LONG -> 40; ChallengeKind.OLD -> 2010; else -> 0 }
    }
    val chosen = kind
    SheetTitle(if (delete == null) tr("New goal") else tr("Edit goal"), if (chosen == null) (if (past != null) trn(target.coerceAtLeast(1), "Finish 1 game in {1}", "Finish {n} games in {1}", past) else trn(target.coerceAtLeast(1), "Finish 1 game each year", "Finish {n} games each year")) else one.copy(kind = chosen, target = target.coerceAtLeast(1), bound = bound).title)
    if (!only) FlowRow(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) { (if (yearly != null) listOf(null) + ChallengeKind.entries else ChallengeKind.entries).forEach { Chip(kind == it, { if (kind != it) pick(it) }, it?.label ?: tr("Finish games"), small = true, role = Role.RadioButton) } }
    Column {
        Count(when (kind) { ChallengeKind.GENRES -> tr("Genres"); ChallengeKind.PLATFORMS -> tr("Platforms"); ChallengeKind.HOURS -> tr("Hours"); ChallengeKind.DAYS -> tr("Days"); else -> tr("Games") }, target, if (kind == ChallengeKind.DAYS) 366 else 9999) { target = it }
        kind?.ask?.let { ask -> Count(ask, bound) { bound = it } }
    }
    if (chosen != null && one.year <= now) Row(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) { listOf(now, now + 1).plus(one.year).distinct().sorted().forEach { y -> Chip(year == y, { year = y }, "$y", small = true, role = Role.RadioButton) } }
    MainButton(tr("Save goal"), { if (chosen == null) saveYearly(target) else save(one.copy(kind = chosen, target = target, bound = if (chosen.ask == null) 0 else bound, year = year)) }, Modifier.fillMaxWidth(), target > 0 && (chosen?.ask == null || bound > 0))
    if (delete != null) TextButton(delete, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(tr("Remove goal"), color = Backlit.colors.ink) }
}

/** The user's own awards for one year. Choosing a game takes the place of the list for as long as it lasts. */
@Composable
internal fun AwardsForm(model: BacklitViewModel, state: AppState, year: Int) {
    var choosing by rememberSaveable { mutableStateOf<AwardKind?>(null) }
    fun winner(kind: AwardKind) = state.entries.find { e -> e.awards.any { it.year == year && it.kind == kind } }
    val kind = choosing
    if (kind == null) {
        SheetTitle(tr("Your awards"), "$year")
        Column {
            AwardKind.entries.forEach { one ->
                val won = winner(one)
                if (won != null) GameRow(model, won, one.label, end = { Icon(Icons.Next, null, Modifier.size(20.dp)) }) { choosing = one }
                else Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button) { choosing = one }.padding(vertical = 4.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(48.dp, 64.dp).control(12.dp), Alignment.Center) { Icon(Icons.Add, null, Modifier.size(20.dp), Backlit.colors.muted) }
                    Column(Modifier.weight(1f)) { Text(one.label, style = Backlit.item); Muted(tr("Not given yet"), Modifier.padding(top = 2.dp), Backlit.meta) }
                    Icon(Icons.Next, null, Modifier.size(20.dp))
                }
            }
        }
        return
    }
    BackHandler { choosing = null }
    val won = winner(kind)
    val review = remember(state.entries, year) { YearReview(state.entries, year) }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        RoundAction(Icons.Back, tr("Every award"), { choosing = null })
        Box(Modifier.weight(1f)) { SheetTitle(kind.label, tr("Games you played in {1}", year)) }
    }
    val part = when (kind) { AwardKind.GAME -> null; AwardKind.STORY -> 0; AwardKind.ART -> 2; AwardKind.SOUNDTRACK -> 3 }
    fun points(e: GameEntry) = part?.let { e.game.parts[it].second } ?: e.game.tenths
    Column {
        review.played.sortedWith(compareByDescending<GameEntry> { points(it) ?: 0 }.thenBy { it.game.title }).forEach { entry ->
            GameRow(model, entry, null, entry == won, end = { points(entry)?.let { Text(score(it), style = Backlit.numeral(20)) } }) { model.award(year, kind, entry.game.id); choosing = null }
        }
        if (review.played.isEmpty()) Muted(tr("Nothing logged or finished in {1}", year), style = Backlit.body)
    }
    if (won != null) QuietButton(tr("Take the award back"), { model.award(year, kind, null); choosing = null }, Modifier.fillMaxWidth())
}
