package app.backlit.ui

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.PlayTimer
import app.backlit.Reminder
import app.backlit.Said
import app.backlit.data.FROM_PHONE
import app.backlit.data.Feel
import app.backlit.data.Game
import app.backlit.data.GameEntry
import app.backlit.data.PlayState
import app.backlit.data.Playthrough
import app.backlit.data.Running
import app.backlit.data.Series
import app.backlit.data.Session
import app.backlit.data.Shelf
import app.backlit.data.Steam
import app.backlit.data.noted
import app.backlit.dates
import app.backlit.mark
import app.backlit.tr
import java.time.LocalDate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val DAY = 86_400_000L
private const val LONGEST_SESSION = 24 * 60
private fun today() = LocalDate.now().toEpochDay()

@Composable
fun Sheets(model: BacklitViewModel, state: AppState, sheet: Sheet, change: (Sheet?) -> Unit) {
    val entry = when (sheet.kind) {
        Sheet.Kind.PLAYTHROUGH -> state.entries.find { e -> e.playthroughs.any { it.playthrough.id == sheet.id } }
        Sheet.Kind.SESSION -> state.entries.find { e -> e.playthroughs.any { p -> p.sessions.any { it.id == sheet.id } } }
        Sheet.Kind.STEP -> state.entries.find { e -> e.steps.any { it.id == sheet.id } }
        else -> state.entry(sheet.id)
    }
    if (entry == null) {
        LaunchedEffect(sheet) { change(null) }
        return
    }
    val close = { change(null) }
    androidx.compose.runtime.key(sheet) { LightOf(model.covers.art(entry.game)) {
        SheetFrame(close) { leave ->
            when (sheet.kind) {
                Sheet.Kind.LOG -> {
                    val timer = state.preferences.timer?.takeIf { it.gameId == entry.game.id }
                    val source = state.preferences.countedBy(entry)
                    if (source != null && timer == null) NoteForm(model, entry, source, state.preferences.askAfter) { model.note(entry.game.id, it, source); leave() }
                    else SessionForm(
                        model, entry, null,
                        { made, _ -> if (timer == null) model.log(entry.game.id, made.playedOn, made.minutes, made.note, made.photoFiles, made.feel) else model.logTimer(entry.game.id, made.playedOn, made.minutes, made.note, made.photoFiles, made.feel); leave() },
                        timer = timer, forget = { model.dropTimer(); leave() },
                    )
                }
                Sheet.Kind.SESSION -> {
                    val session = entry.playthroughs.flatMap { it.sessions }.first { it.id == sheet.id }
                    SessionForm(
                        model, entry, session,
                        { made, away -> if (away == null) model.update(entry.game.id, made) else model.split(entry.game.id, made, away); leave() },
                        { model.delete(entry.game.id, session); leave() },
                    )
                }
                Sheet.Kind.FINISH -> FinishForm(entry, model.drafts) { on, score, review -> model.finish(entry.game.id, on, score, review); leave() }
                Sheet.Kind.RATE -> RateForm(model, entry) { score, review -> model.rethink(entry, score, review); leave() }
                Sheet.Kind.START -> StartForm(entry, state) { model.start(entry.game.id, it); leave() }
                Sheet.Kind.PLAYTHROUGH -> PlaythroughForm(
                    entry, sheet.id,
                    save = { model.update(it); leave() },
                    delete = { model.deletePlaythrough(entry.game.id, sheet.id); leave() },
                    openSession = { change(Sheet(Sheet.Kind.SESSION, it)) },
                )
                Sheet.Kind.DROP -> DropForm(entry) { reason ->
                    if (entry.game.shelf == Shelf.DROPPED) model.setDropReason(entry.game.id, reason) else model.drop(entry.game.id, today(), reason)
                    leave()
                }
                Sheet.Kind.PARTS -> PartsForm(entry.game) { p, moods, pace -> model.setParts(entry.game.id, p[0], p[1], p[2], p[3]); model.setFeel(entry.game.id, moods, pace); leave() }
                Sheet.Kind.PARENT -> ParentForm(model, entry.game, state.entries) { model.setParent(entry.game.id, it); leave() }
                Sheet.Kind.MATCH -> MatchForm(model, entry, state.preferences) { model.rematch(entry, it); leave() }
                Sheet.Kind.MERGE -> CombineForm(model, entry, state.entries) { keep, gone -> model.merge(keep, gone); leave() }
                Sheet.Kind.LINKS -> LinksForm(model, entry.game, leave)
                Sheet.Kind.STEP -> entry.steps.first { it.id == sheet.id }.let { step -> StepForm(step, entry.game.title, { model.update(it); leave() }, { model.delete(step); leave() }) }
                Sheet.Kind.QUICK -> QuickForm(model, entry, state.preferences.countedBy(entry) != null, null, change)
                Sheet.Kind.HELD -> QuickForm(model, entry, state.preferences.countedBy(entry) != null, { model.choose(setOf(entry.game.id)); leave() }, change)
                Sheet.Kind.RELEASE -> ReleaseForm(model, entry.game, leave)
                Sheet.Kind.PROGRESS -> ProgressForm(model, entry.game) { model.setProgress(entry.game.id, it); leave() }
                Sheet.Kind.COPY -> CopyForm(entry) { platform, ownership, facts -> model.setCopy(entry.game.id, platform, ownership, facts); leave() }
                Sheet.Kind.LISTS -> ListsForm(entry.without(state.preferences.hidden), state) { model.setLists(entry.game.id, it); leave() }
                Sheet.Kind.DETAILS -> {
                    DetailsForm(model, entry.game, tr("Edit details"), tr("Save")) { model.update(it); leave() }
                    MoreDetails(entry.game) { change(Sheet(it, entry.game.id)) }
                }
                Sheet.Kind.COVER -> CoverForm(model, entry, state.preferences.gridKey.isNotEmpty(), leave)
            }
        }
    } }
}

/** [content] receives a function that slides the sheet away before closing it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SheetFrame(close: () -> Unit, content: @Composable ColumnScope.(leave: () -> Unit) -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(
        close, sheetState = sheet, containerColor = Backlit.colors.sheet, contentColor = Backlit.colors.ink,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp), sheetMaxWidth = 600.dp,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            content { scope.launch { sheet.hide() }.invokeOnCompletion { close() } }
        }
    }
}

@Composable
fun SheetTitle(title: String, subtitle: String? = null) {
    Column {
        Text(title, Modifier.semantics { heading() }, style = Backlit.currentTitle)
        if (!subtitle.isNullOrBlank()) Muted(subtitle, Modifier.padding(top = 2.dp))
    }
}

/** [save] gets the entry as it is now, and what part of it goes to another day. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SessionForm(model: BacklitViewModel, entry: GameEntry, session: Session?, save: (Session, Pair<Long, Int>?) -> Unit, delete: (() -> Unit)? = null, timer: Running? = null, forget: () -> Unit = {}) {
    // Starts from the length of the last session, so a regular habit is one tap to save.
    var minutes by rememberSaveable { mutableIntStateOf(session?.minutes ?: timer?.minutes()?.coerceAtLeast(1) ?: entry.lastSession?.minutes?.takeIf { it > 0 } ?: 60) }
    var on by rememberSaveable { mutableLongStateOf(session?.playedOn ?: timer?.let(PlayTimer::day) ?: today()) }
    var note by rememberSaveable { mutableStateOf(session?.note.orEmpty()) }
    var photos by rememberSaveable { mutableStateOf(ArrayList(session?.photoFiles.orEmpty())) }
    var feel by rememberSaveable { mutableStateOf(session?.feel) }
    var certain by rememberSaveable { mutableStateOf(session?.since == null) }
    var otherDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var otherMinutes by rememberSaveable { mutableIntStateOf(0) }
    // A sync can add time or a note while this is open. It counts wherever the user has not said something else.
    var had by rememberSaveable { mutableIntStateOf(session?.minutes ?: 0) }
    var said by rememberSaveable { mutableStateOf(session?.note.orEmpty()) }
    LaunchedEffect(session?.minutes, session?.note) {
        if (session == null) return@LaunchedEffect
        if (minutes == had) minutes = session.minutes
        if (note == said) note = session.note
        had = session.minutes; said = session.note
    }
    val away = otherDay?.takeIf { it != on && otherMinutes in 1 until minutes }?.let { it to otherMinutes }

    SheetTitle(if (session == null) tr("Log session") else tr("Edit session"), joinDetails(entry.game.title, session?.source?.replaceFirstChar(Char::lowercase)))
    MinutesField(minutes, false, LONGEST_SESSION.coerceAtLeast(session?.minutes ?: 0)) { minutes = it }
    // Steam, Xbox and the phone have said how long it was.
    if (session == null || session.source.isEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), modifier = Modifier.fillMaxWidth()) {
        listOf(30, 60, 90, 120, 180).forEach { Chip(minutes == it, { minutes = it }, exactly(it)) }
    }
    if (session?.since != null) Column {
        SectionTitle(tr("Which day was it?"))
        Muted(tr("It could be any of these days. Tap the right one, or leave it open."), Modifier.padding(top = 2.dp, bottom = 4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (session.since..session.playedOn).toList().takeLast(7).forEach { d -> Chip(certain && on == d, { on = d; certain = true }, day(d), small = true, role = Role.RadioButton) }
        }
    }
    DateField(tr("Played"), on, { on = it ?: today(); certain = true })
    if (session != null && session.minutes > 1) {
        val other = otherDay
        if (other == null) Pill(tr("Some of it was on another day"), { otherDay = (session.since ?: (on - 1)).takeIf { it != on } ?: (on - 1); otherMinutes = (minutes / 2).coerceAtLeast(1); certain = true })
        else Slab(Modifier.fillMaxWidth(), padding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle(tr("On the other day"), Modifier.weight(1f))
                IconAction(Icons.Close, tr("Keep it on one day"), { otherDay = null })
            }
            MinutesField(otherMinutes, true, minutes - 1) { otherMinutes = it }
            DateField(tr("Other day"), other, { otherDay = it ?: (on - 1) })
            Muted(if (other == on) tr("Choose a day that is not the same as the one above") else if (away != null) tr("{1} stay on {2}", exactly(minutes - otherMinutes), day(on).midway()) else tr("Nothing would be left on the first day"), Modifier.padding(top = 8.dp))
        }
    }
    FeelField(feel) { feel = it }
    OutlinedTextField(
        note, { note = it }, Modifier.fillMaxWidth(), label = { Text(tr("Where you left off (optional)")) }, shape = RoundedCornerShape(14.dp),
        textStyle = Backlit.body, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences), maxLines = 4,
    )
    MomentsField(model, photos) { photos = ArrayList(it) }
    MainButton(if (session == null) tr("Save session") else tr("Save changes"), {
        val made = (session ?: Session(playthroughId = 0, playedOn = on, minutes = minutes))
            .copy(playedOn = on, minutes = minutes, note = note, photos = photos.joinToString("\n"), feel = feel, since = session?.since.takeIf { !certain })
        save(made, away)
    }, Modifier.fillMaxWidth(), enabled = (otherDay == null || away != null) && (minutes > 0 || session?.minutes == 0))
    if (timer != null) TextButton(forget, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(tr("Throw this time away"), color = Backlit.colors.ink) }
    if (delete != null) TextButton(delete, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(tr("Delete session"), color = Backlit.colors.ink) }
}

/** A length of time with a step down and a step up. [of] tells two of them apart for a screen reader. */
@Composable
private fun MinutesField(minutes: Int, other: Boolean, most: Int, change: (Int) -> Unit) {
    var typing by rememberSaveable { mutableStateOf(false) }
    if (typing) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        // Ninety minutes turn into an hour and a half on their own.
        NumberField(tr("Hours"), minutes / 60, 2, Modifier.weight(1f).focusRequester(focus)) { change((it * 60 + minutes % 60).coerceIn(0, most.coerceAtLeast(1))) }
        NumberField(tr("Minutes"), minutes % 60, 2, Modifier.weight(1f)) { change((minutes / 60 * 60 + it).coerceIn(0, most.coerceAtLeast(1))) }
    } else Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
    IconAction(Icons.Minus, if (other) tr("15 minutes less on the other day") else tr("15 minutes less"), { change((minutes - 15).coerceAtLeast(minOf(5, minutes))) })
    Text(
        exactly(minutes), Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).clickable(onClickLabel = tr("Type the time")) { typing = true }.semantics { liveRegion = LiveRegionMode.Polite },
        style = Backlit.numeral(if (other) 28 else 44), textAlign = TextAlign.Center,
    )
    IconAction(Icons.Add, if (other) tr("15 minutes more on the other day") else tr("15 minutes more"), { change((if (minutes < 15) 15 else minutes + 15).coerceAtMost(most.coerceAtLeast(1))) })
    }
}

/** A game about to be finished, as far as its sheet was filled in. */
data class FinishDraft(val on: Long?, val tenths: Int?, val review: String)

/** One tap, and the same tap again takes it back. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FeelField(feel: Feel?, change: (Feel?) -> Unit) = Column {
    SectionTitle(tr("How was it?"), Modifier.padding(bottom = 4.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Feel.entries.forEach { Chip(feel == it, { change(it.takeIf { feel != it }) }, it.label) } }
}

/** For time that Steam, Xbox or the phone counts: the user's words on a day, and nothing to count. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoteForm(model: BacklitViewModel, entry: GameEntry, source: String, asks: Boolean, save: (Map<Long, Said>) -> Unit) {
    LaunchedEffect(source) { model.recount(source) }
    val context = LocalContext.current
    val who = source.removePrefix("From ").replaceFirstChar(Char::titlecase)
    val played = entry.current?.sessions.orEmpty().groupBy { it.playedOn }.mapNotNull { (on, day) -> noted(day, source)?.let { on to it } }.toMap()
    val days = (listOf(today()) + played.keys.sortedDescending()).distinct().take(4)
    // Last night's play is still the newest there is the next morning.
    var on by rememberSaveable { mutableLongStateOf(days.getOrNull(1)?.takeIf { days[0] !in played && it == days[0] - 1 && played.getValue(it).bare } ?: days[0]) }
    var notes by rememberSaveable { mutableStateOf(HashMap<Long, String>()) }
    var photos by rememberSaveable { mutableStateOf(HashMap<Long, ArrayList<String>>()) }
    var feels by rememberSaveable { mutableStateOf(HashMap<Long, Feel?>()) }
    fun noteOf(day: Long) = notes[day] ?: played[day]?.note.orEmpty()
    fun photosOf(day: Long): List<String> = photos[day] ?: played[day]?.photoFiles.orEmpty()
    fun feelOf(day: Long) = if (day in feels) feels[day] else played[day]?.feel

    SheetTitle(tr("Add a note"), entry.game.title)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        days.forEach { Chip(on == it, { on = it }, joinDetails(day(it), played[it]?.minutes?.takeIf { m -> m > 0 }?.let(::exactly))) }
    }
    if ((played[on]?.minutes ?: 0) == 0) Muted(tr("Your time is added here once {1} has counted it", if (source == FROM_PHONE) tr("this phone") else who))
    FeelField(feelOf(on)) { feels = HashMap(feels).apply { put(on, it) } }
    OutlinedTextField(
        noteOf(on), { notes = HashMap(notes).apply { put(on, it) } }, Modifier.fillMaxWidth(), label = { Text(tr("Where you left off")) }, shape = RoundedCornerShape(14.dp),
        textStyle = Backlit.body, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences), maxLines = 4,
    )
    MomentsField(model, photosOf(on)) { photos = HashMap(photos).apply { put(on, ArrayList(it)) } }
    MainButton(tr("Save note"), { save((notes.keys + photos.keys + feels.keys).associateWith { Said(noteOf(it), photosOf(it), feelOf(it)) }) }, Modifier.fillMaxWidth(), enabled = notes.isNotEmpty() || photos.isNotEmpty() || feels.isNotEmpty())
    // Offered here once, where it is of use. Settings has it from then on.
    var offered by remember { mutableStateOf(asks && source != FROM_PHONE && !Reminder.allowed(context)) }
    if (offered) {
        val ask = rememberAskToNotify()
        SwitchRow(tr("Ask me after I play"), false, { ask { allowed -> offered = false; model.setAskAfter(allowed); if (!allowed) model.tellBlocked() } }, under = tr("A notification you can answer without opening Backlit"))
    }
}

@Composable
private fun FinishForm(entry: GameEntry, drafts: MutableMap<Long, FinishDraft>, save: (Long?, Int?, String) -> Unit) {
    // A sheet is easily swiped away. What was typed is there when it opens again.
    val draft = remember { drafts[entry.game.id] }
    var on by rememberSaveable { mutableStateOf<Long?>(if (draft != null) draft.on else today()) }
    var score by rememberSaveable { mutableStateOf(if (draft != null) draft.tenths else entry.game.tenths) }
    var review by rememberSaveable { mutableStateOf(draft?.review ?: entry.game.review) }
    val now = FinishDraft(on, score, review)
    LaunchedEffect(now) { if (now != FinishDraft(today(), entry.game.tenths, entry.game.review)) drafts[entry.game.id] = now else drafts.remove(entry.game.id) }
    SheetTitle(tr("Finish {1}", entry.game.title), entry.current?.minutes?.takeIf { it > 0 }?.let { tr("{1} played", hours(it)) })
    DateField(tr("Finished"), on, { on = it }, clearable = true)
    RatingField(score, { score = it }, entry.game.id)
    OutlinedTextField(
        review, { review = it }, Modifier.fillMaxWidth().heightIn(min = 104.dp), label = { Text(tr("Review (optional)")) },
        shape = RoundedCornerShape(20.dp), textStyle = Backlit.body, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
    )
    MainButton(tr("Move to Finished"), { save(on, score, review) }, Modifier.fillMaxWidth())
}

/** Another score, with what there is to say about it. */
@Composable
private fun RateForm(model: BacklitViewModel, entry: GameEntry, save: (Int?, String) -> Unit) {
    val game = entry.game
    val people by model.social.state.collectAsStateWithLifecycle()
    var score by rememberSaveable { mutableStateOf(game.tenths) }
    var review by rememberSaveable { mutableStateOf(game.review) }
    SheetTitle(game.title)
    Column {
        RatingField(score, { score = it }, game.id)
        // What it was before, once the user has changed their mind about it.
        val all = entry.opinions.sortedBy { it.id }
        val past = all.filterIndexed { i, o -> o.tenths != (all.getOrNull(i + 1)?.tenths ?: game.tenths) }
        if (past.isNotEmpty()) Muted(past.takeLast(2).reversed().joinToString(", ") { tr("{1} until {2}", score(it.tenths), LocalDate.ofEpochDay(it.changedOn).format(dates("MMMM yyyy"))) }, Modifier.padding(top = 12.dp), Backlit.meta)
    }
    OutlinedTextField(
        review, { review = it }, Modifier.fillMaxWidth().heightIn(min = 104.dp), label = { Text(tr("Review (optional)")) },
        shape = RoundedCornerShape(20.dp), textStyle = Backlit.body, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
    )
    val seen = score != null && model.social.posts(people, game.title)
    MainButton(if (seen) tr("Post") else tr("Save"), { save(score, review) }, Modifier.fillMaxWidth(), score != game.tenths || review.trim() != game.review)
}

@Composable
private fun StartForm(entry: GameEntry, state: AppState, save: (String) -> Unit) {
    val used = entry.playthroughs.maxByOrNull { it.playthrough.id }?.playthrough?.platform
    var platform by rememberSaveable { mutableStateOf(used?.ifBlank { null } ?: entry.game.ownedOn.ifBlank { null } ?: suggestedPlatform(entry.game, state)) }
    SheetTitle(playthroughName(entry.playthroughs.size + 1), entry.game.title)
    PlatformField(platform, { platform = it }, entry.game)
    MainButton(tr("Start playing"), { save(platform) }, Modifier.fillMaxWidth())
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaythroughForm(
    entry: GameEntry, id: Long, save: (Playthrough) -> Unit, delete: () -> Unit, openSession: (Long) -> Unit,
) {
    val item = entry.playthroughs.first { it.playthrough.id == id }
    val p = item.playthrough
    var platform by rememberSaveable { mutableStateOf(p.platform) }
    var stage by rememberSaveable { mutableStateOf(p.state) }
    var started by rememberSaveable { mutableStateOf(p.startedOn) }
    var ended by rememberSaveable { mutableStateOf(p.endedOn) }
    var before by rememberSaveable { mutableIntStateOf(p.startingMinutes) }
    val backwards = started?.let { s -> ended?.let { stage != PlayState.IN_PROGRESS && it < s } } ?: false

    SheetTitle(if (entry.playthroughs.size > 1) playthroughName(entry.ordinalOf(id)) else tr("Playthrough"), entry.game.title)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PlayState.entries.forEach {
            Chip(stage == it, {
                if (it != PlayState.IN_PROGRESS && stage == PlayState.IN_PROGRESS && ended == null) ended = today()
                stage = it
            }, it.label)
        }
    }
    PlatformField(platform, { platform = it }, entry.game)
    DateField(tr("Started"), started, { started = it }, clearable = true)
    if (stage != PlayState.IN_PROGRESS) DateField(stage.label, ended, { ended = it }, clearable = true)
    if (backwards) Text(tr("The end date is before the start date"), style = Backlit.secondary)
    TimeField(tr("Time played before logging"), before, { before = it })
    if (item.sessions.isNotEmpty()) Column {
        SectionTitle(tr("Sessions"), Modifier.padding(bottom = 8.dp))
        Sessions(item.sessions, openSession)
    }
    MainButton(tr("Save changes"), {
        save(
            p.copy(
                platform = platform.trim(), state = stage, startedOn = started,
                endedOn = ended.takeIf { stage != PlayState.IN_PROGRESS }, startingMinutes = before,
            ),
        )
    }, Modifier.fillMaxWidth(), enabled = !backwards)
    TextButton(delete, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(tr("Delete playthrough"), color = Backlit.colors.ink) }
}

/** Every list in use, in alphabetical order. A list exists for as long as a game is on it. */
fun allLists(entries: List<GameEntry>) = entries.flatMap { it.game.listNames }.distinctBy { it.lowercase() }.sortedBy { it.lowercase() }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ListsForm(entry: GameEntry, state: AppState, save: (List<String>) -> Unit) {
    var on by rememberSaveable { mutableStateOf(ArrayList(entry.game.listNames)) }
    var fresh by rememberSaveable { mutableStateOf("") }
    val names = (allLists(state.entries) + on).distinctBy { it.lowercase() }
    SheetTitle(tr("Lists"), entry.game.title)
    if (names.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        names.forEach { name -> Chip(name in on, { on = ArrayList(if (name in on) on - name else on + name) }, name) }
    }
    val automatic = automaticLists(entry.game)
    if (automatic.isNotEmpty()) Muted(tr("Automatic: {1}", automatic.joinToString(", ") { tr(it) }))
    OutlinedTextField(
        fresh, { fresh = it.take(30) }, Modifier.fillMaxWidth(), label = { Text(tr("New list")) }, singleLine = true,
        shape = RoundedCornerShape(20.dp), textStyle = Backlit.body, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
    )
    MainButton(tr("Save lists"), {
        // Typing the name of a list that exists, in any case, joins that one.
        val name = fresh.trim().let { typed -> names.find { it.equals(typed, ignoreCase = true) } ?: typed }
        save(on + name)
    }, Modifier.fillMaxWidth())
}

/**
 * Title, year, length and genres, and a cover for a game added by hand.
 * A game already in the library changes its cover on a sheet of its own.
 */
@Composable
fun DetailsForm(model: BacklitViewModel, game: Game, title: String, action: String, save: (Game) -> Unit) {
    var name by rememberSaveable { mutableStateOf(game.title) }
    var year by rememberSaveable { mutableStateOf(game.year?.toString().orEmpty()) }
    var cover by rememberSaveable { mutableStateOf(game.coverFile) }
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { model.importCover(uri)?.let { cover = it } }
    }
    var genres by rememberSaveable { mutableStateOf(game.genres) }
    var length by rememberSaveable { mutableStateOf(game.lengthHours?.toString().orEmpty()) }
    var series by rememberSaveable { mutableStateOf(game.series) }
    val number = year.toIntOrNull()
    val yearWrong = year.isNotEmpty() && (number == null || number !in 1950..LocalDate.now().year + 10)

    SheetTitle(title)
    if (game.id == 0L) Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Cover(model.covers.art(game.copy(title = name, coverFile = cover)), name, 18.dp, Modifier.size(88.dp, 132.dp))
        Column {
            QuietButton(if (cover == null && game.coverUrl == null) tr("Choose a cover") else tr("Change cover"), {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            })
            if (cover != null) TextButton({ cover = null }, Modifier.heightIn(min = 48.dp)) { Text(tr("Remove"), color = Backlit.colors.ink) }
        }
    }
    OutlinedTextField(
        name, { name = it }, Modifier.fillMaxWidth(), label = { Text(tr("Title")) }, singleLine = true, shape = RoundedCornerShape(14.dp),
        textStyle = Backlit.body, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words),
    )
    OutlinedTextField(
        year, { year = it.filter(Char::isDigit).take(4) }, Modifier.fillMaxWidth(), label = { Text(tr("Release year (optional)")) },
        singleLine = true, shape = RoundedCornerShape(20.dp), textStyle = Backlit.body, isError = yearWrong,
        supportingText = if (yearWrong) ({ Text(tr("Enter a year such as 2018")) }) else null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
    Column {
        OutlinedTextField(
            length, { length = it.filter(Char::isDigit).take(4) }, Modifier.fillMaxWidth(), label = { Text(tr("Usual length in hours (optional)")) },
            singleLine = true, shape = RoundedCornerShape(14.dp), textStyle = Backlit.body, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        // The site offers apps no way in, so the user looks and types the hours over.
        if (name.isNotBlank()) TextLink(tr("Look it up on HowLongToBeat"), "https://howlongtobeat.com/?q=${Uri.encode(name.trim())}")
    }
    OutlinedTextField(
        genres, { genres = it.take(60) }, Modifier.fillMaxWidth(), label = { Text(tr("Genres (optional)")) }, singleLine = true, shape = RoundedCornerShape(14.dp),
        textStyle = Backlit.body, supportingText = { Text(tr("Separate them with commas. Left empty, they are looked up")) },
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
    )
    if (game.id != 0L) OutlinedTextField(
        series, { series = it.take(80) }, Modifier.fillMaxWidth(), label = { Text(tr("Series (optional)")) }, singleLine = true, shape = RoundedCornerShape(16.dp),
        textStyle = Backlit.body, supportingText = { Text(tr("Games with the same name here belong together")) }, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words),
    )
    // Only a length that was changed here counts as the user's own.
    val hours = length.toIntOrNull()?.takeIf { it > 0 }.let { if (it == game.lengthHours) game.typicalHours else it }
    MainButton(action, { save(game.copy(series = series.trim(), seriesSet = game.seriesSet || series.trim() != game.series, title = name.trim(), year = number, typicalHours = hours, lengthSet = if (hours == game.typicalHours) game.lengthSet else hours != null, coverFile = cover, genres = genres.split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(", "))) }, Modifier.fillMaxWidth(), name.isNotBlank() && !yearWrong)
}

/** What else can be set about a game. Each has a sheet of its own, which takes the place of this one. */
@Composable
private fun MoreDetails(game: Game, open: (Sheet.Kind) -> Unit) = Column(Modifier.fillMaxWidth().padding(top = 8.dp).acrylic()) {
    OpenRow(tr("Change cover"), null, { open(Sheet.Kind.COVER) })
    Line()
    OpenRow(if (game.links.isEmpty()) tr("Add a link") else tr("Edit links"), game.linkList.size.takeIf { it > 0 }?.toString(), { open(Sheet.Kind.LINKS) })
    Line()
    OpenRow(tr("Wrong game? Match it"), null, { open(Sheet.Kind.MATCH) })
    Line()
    OpenRow(tr("Combine with another game"), null, { open(Sheet.Kind.MERGE) })
    Line()
    OpenRow(tr("Belongs to another game"), null, { open(Sheet.Kind.PARENT) }, under = tr("For an expansion or add-on"))
}

/** Where a new game goes, and what is already known about playing it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaceForm(model: BacklitViewModel, game: Game, state: AppState, save: (Game, String, Int) -> Unit) {
    var shelf by rememberSaveable { mutableStateOf(if (game.releasedOn != null && game.releasedOn > today()) Shelf.WISHLIST else Shelf.PLAYING) }
    var out by rememberSaveable { mutableStateOf(game.releasedOn) }
    var remind by rememberSaveable { mutableStateOf(true) }
    val ask = rememberAskToNotify()
    var platform by rememberSaveable { mutableStateOf(suggestedPlatform(game, state)) }
    var before by rememberSaveable { mutableIntStateOf(0) }
    SheetTitle(game.title, joinDetails(game.year?.toString(), kinds(game.genres)))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Shelf.entries.forEach { Chip(shelf == it, { shelf = it }, it.label) }
    }
    PlatformField(platform, { platform = it }, game)
    if (shelf == Shelf.WISHLIST) ReleaseFields(out, { out = it }, remind, { remind = it })
    else if (shelf != Shelf.BACKLOG) {
        TimeField(if (shelf == Shelf.PLAYING) tr("Time played so far (optional)") else tr("Time played (optional)"), before, { before = it })
    }
    MainButton(tr("Add to {1}", shelf.label), {
        // A backlog game has no playthrough to hold the platform, so the game remembers it.
        val wish = game.copy(shelf = shelf, platforms = platform.trim().ifEmpty { game.platforms }, releasedOn = out, releaseSet = out != game.releasedOn, year = out?.let { LocalDate.ofEpochDay(it).year } ?: game.year)
        if (shelf == Shelf.WISHLIST) {
            if (remind && isAhead(out)) ask { allowed ->
                save(wish.copy(remind = allowed), platform, 0)
                if (!allowed) model.tellBlocked()
            } else save(wish, platform, 0)
        } else if (shelf == Shelf.BACKLOG) save(game.copy(shelf = shelf, ownedOn = platform.trim()), platform, 0)
        else save(game.copy(shelf = shelf), platform, before)
    }, Modifier.fillMaxWidth())
}

private val commonPlatforms = listOf("PC", "Steam Deck", mark("PlayStation 5"), mark("PlayStation 4"), mark("Xbox Series X"), mark("Nintendo Switch 2"), "Nintendo Switch", "Android", "iPhone")

/** The platform used last, when this game exists on it. Otherwise the only one it exists on, or nothing. */
private fun suggestedPlatform(game: Game, state: AppState): String {
    val known = game.platforms.split("|").filter { it.isNotBlank() }
    val last = state.preferences.lastPlatform
    return when {
        known.isEmpty() || last in known || last == "Steam Deck" && "PC" in known -> last
        else -> known.singleOrNull().orEmpty()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlatformField(value: String, onChange: (String) -> Unit, game: Game) {
    val options = remember(game.platforms) {
        val known = game.platforms.split("|").filter { it.isNotBlank() }
        (if (known.size < 2) (known + commonPlatforms).distinct() else known.flatMap { if (it == "PC") listOf(it, "Steam Deck") else listOf(it) }).take(9)
    }
    Column {
        OutlinedTextField(
            value, onChange, Modifier.fillMaxWidth(), label = { Text(tr("Platform")) }, singleLine = true,
            shape = RoundedCornerShape(20.dp), textStyle = Backlit.body, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words),
        )
        FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { Chip(value == it, { onChange(if (value == it) "" else it) }, it) }
        }
    }
}

@Composable
private fun TimeField(label: String, minutes: Int, onChange: (Int) -> Unit) {
    val h = minutes / 60
    val m = minutes % 60
    Column {
        Text(label, Modifier.padding(bottom = 8.dp), style = Backlit.secondary)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NumberField(tr("Hours"), h, 4, Modifier.weight(1f)) { onChange(it * 60 + m) }
            NumberField(tr("Minutes"), m, 2, Modifier.weight(1f)) { onChange(h * 60 + it.coerceAtMost(59)) }
        }
    }
}

@Composable
private fun NumberField(label: String, value: Int, digits: Int, modifier: Modifier, onChange: (Int) -> Unit) {
    OutlinedTextField(
        if (value == 0) "" else "$value", { onChange(it.filter(Char::isDigit).take(digits).toIntOrNull() ?: 0) }, modifier,
        label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(20.dp), textStyle = Backlit.body,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateField(label: String, value: Long?, onChange: (Long?) -> Unit, clearable: Boolean = false, future: Boolean = false) {
    var open by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = tr("Change date")) { open = true }.heightIn(min = 48.dp),
        Arrangement.SpaceBetween, Alignment.CenterVertically,
    ) {
        Text(label, style = Backlit.secondary)
        Text(value?.let { day(it) } ?: tr("Not set"), style = Backlit.item)
    }
    if (open) {
        val picker = rememberDatePickerState(
            initialSelectedDateMillis = (value ?: today()) * DAY,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = future || utcTimeMillis / DAY <= today()
                override fun isSelectableYear(year: Int) = year <= LocalDate.now().year + if (future) 10 else 0
            },
        )
        DatePickerDialog(
            { open = false },
            confirmButton = { TextButton({ onChange(picker.selectedDateMillis?.div(DAY) ?: value); open = false }) { Text(tr("Set date"), color = Backlit.colors.ink) } },
            dismissButton = {
                if (clearable && value != null) TextButton({ onChange(null); open = false }) { Text(tr("Clear"), color = Backlit.colors.ink) }
                TextButton({ open = false }) { Text(tr("Cancel"), color = Backlit.colors.ink) }
            },
            colors = DatePickerDefaults.colors(containerColor = Backlit.colors.sheet),
        ) { DatePicker(picker, colors = DatePickerDefaults.colors(containerColor = Backlit.colors.sheet)) }
    }
}

private fun isAhead(on: Long?) = on != null && on > today()

@Composable
private fun ReleaseFields(on: Long?, change: (Long?) -> Unit, remind: Boolean, setRemind: (Boolean) -> Unit) {
    DateField(tr("Release day"), on, change, clearable = true, future = true)
    if (isAhead(on)) SwitchRow(tr("Remind me that morning"), remind, setRemind)
}

/** When a wished-for game comes out, and whether to say so. */
@Composable
private fun ReleaseForm(model: BacklitViewModel, game: Game, leave: () -> Unit) {
    var on by rememberSaveable { mutableStateOf(game.releasedOn) }
    var remind by rememberSaveable { mutableStateOf(game.remind || !game.releaseSet) }
    val ask = rememberAskToNotify()
    SheetTitle(tr("Release day"), game.title)
    ReleaseFields(on, { on = it }, remind, { remind = it })
    if (!isAhead(on)) Muted(tr("A reminder needs a day that is still to come"), style = Backlit.body)
    MainButton(tr("Save"), {
        if (remind && isAhead(on)) ask { allowed ->
            model.setRelease(game.id, on, allowed)
            if (!allowed) model.tellBlocked()
            leave()
        } else { model.setRelease(game.id, on, false); leave() }
    }, Modifier.fillMaxWidth())
}

/** Asks Android for permission to notify when it is still needed, then says whether it is there. */
@Composable
internal fun rememberAskToNotify(): ((Boolean) -> Unit) -> Unit {
    val context = LocalContext.current
    var then by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { then?.invoke(Reminder.allowed(context)); then = null }
    return { answer ->
        if (Build.VERSION.SDK_INT >= 33 && !Reminder.allowed(context)) { then = answer; launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        else answer(Reminder.allowed(context))
    }
}
