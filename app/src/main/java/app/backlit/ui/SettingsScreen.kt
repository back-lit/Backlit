package app.backlit.ui

import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.LaunchedEffect
import app.backlit.mark
import app.backlit.tr
import app.backlit.trn
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import app.backlit.Language
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.BuildConfig
import app.backlit.UpdateState
import app.backlit.Reminder
import app.backlit.data.Change
import app.backlit.data.Covers
import app.backlit.data.Extra
import app.backlit.data.Hues
import app.backlit.data.LightChoice
import app.backlit.data.Preferences
import app.backlit.social.Copy
import app.backlit.social.SocialState
import app.backlit.data.RawgProblem
import app.backlit.data.RoomChoice
import app.backlit.data.Shelf
import app.backlit.data.Steam
import app.backlit.data.ThemeChoice
import app.backlit.data.Untidy
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.launch

/** What the app can read from, each with a page of its own. */
enum class Connection(val english: String) { STEAM("Steam"), XBOX("Xbox"), RETRO("RetroAchievements"), PHONE(mark("Games on this phone")), SEARCH(mark("Game search")), TIMES(mark("Time to beat")), COVERS(mark("Box art")), DEALS(mark("Sales in other stores")); val title get() = tr(english) }

/** One row of the settings: what is on it, and what someone may type to find it. */
private class Setting(val title: String, val detail: String?, val words: String, val leads: (() -> Unit)? = null, val body: @Composable ColumnScope.() -> Unit = {})

private val FOLLOW_WORDS = mark("bluesky friends social share people account sign in sign out profile feed blocked muted unmute")

/** Everything on one page. Rows fold out in place, and typing leaves only what fits. */
@Composable
fun SettingsScreen(model: BacklitViewModel, state: AppState, open: (String) -> Unit, back: () -> Unit) {
    val saved = state.preferences
    val phone by model.phone.collectAsStateWithLifecycle()
    val steam by model.steam.collectAsStateWithLifecycle()
    val xbox by model.xbox.collectAsStateWithLifecycle()
    val retro by model.retro.collectAsStateWithLifecycle()
    val people by model.social.state.collectAsStateWithLifecycle()
    val copy by model.vault.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val changes by model.changes.collectAsStateWithLifecycle(emptyList())
    val counted = state.entries.count { it.game.phonePackage != null }
    val update by model.update.collectAsStateWithLifecycle()
    val untidy = remember(state.entries) { Untidy(state.entries).count }
    var find by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var folded by rememberSaveable { mutableStateOf(ArrayList<String>()) }

    val stopped = saved.stopped().map { it.service }
    fun connection(to: Connection) = Setting(
        to.title,
        when (to) {
            Connection.STEAM -> if (!saved.steamConnected) tr("Off") else if (steam.problem != null || "Steam" in stopped) tr("Needs a look") else tr("Connected")
            Connection.XBOX -> if (!saved.xboxConnected) tr("Off") else if (xbox.problem != null || "Xbox" in stopped) tr("Needs a look") else tr("Connected")
            Connection.RETRO -> if (!saved.retroConnected) tr("Off") else if (retro.problem != null || "RetroAchievements" in stopped) tr("Needs a look") else tr("Connected")
            Connection.PHONE -> if (!phone.allowed) tr("Off") else if (counted == 0) tr("On") else trn(counted, "1 game", "{n} games")
            Connection.SEARCH -> if (saved.rawgKey.isEmpty() && !saved.igdbReady) tr("Stores only") else tr("Ready")
            Connection.TIMES -> if (saved.igdbReady) tr("Ready") else tr("No key")
            Connection.COVERS -> if (saved.gridKey.isEmpty()) tr("No key") else tr("Ready")
            Connection.DEALS -> if (saved.dealKey.isEmpty()) tr("No key") else tr("Ready")
        },
        when (to) {
            Connection.STEAM -> tr("account sync hours import disconnect")
            Connection.XBOX -> tr("account sync hours import openxbl disconnect")
            Connection.RETRO -> tr("account achievements import disconnect")
            Connection.PHONE -> tr("mobile android usage access play time")
            Connection.SEARCH -> tr("rawg key database")
            Connection.TIMES -> tr("igdb twitch key hours length")
            Connection.COVERS -> tr("steamgriddb key covers pictures")
            Connection.DEALS -> tr("isthereanydeal itad key prices cheap discount shops wishlist")
        },
    ) { Connect(model, state, to, open) }

    // Only what is set up has a row of its own. The rest waits behind one.
    val (linked, others) = Connection.entries.map(::connection).partition { it.detail !in setOf(tr("Off"), tr("No key"), tr("Stores only")) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val updates = if (model.updates) Setting(tr("Updates"), update.ready?.let { tr("{1} is ready", it) } ?: BuildConfig.VERSION_NAME, tr("version new release install download automatic github")) { Updates(model, saved, update) } else null
    val first = listOfNotNull(
        updates?.takeIf { update.ready != null },
        Setting(tr("Colors and movement"), saved.light.label, tr("theme look dark light slate graphite background colour color effect lava aurora dust tilt follow phone spark")) { if (find.isNotBlank()) Column(Modifier.padding(horizontal = 20.dp)) { Look(model, state) }; Background(model, state) },
        if (people.joined) Setting(tr("Bluesky account"), if (people.signedIn) people.me?.at else tr("Needs a look"), tr(FOLLOW_WORDS)) { SocialSettings(model, people, open) } else null,
    ) + linked
    val second = listOfNotNull(
        if (people.signedIn && (copy.on || copy.declined || copy.stranger || !people.keeps && people.known.friendsWork == true)) Setting(
                tr("Your library"), if (!people.keeps || copy.stranger || copy.declined) tr("Only on this phone") else if (copy.waiting) tr("Waiting") else if (copy.safe) tr("In your account") else tr("Saving"), tr("backup sync cloud bluesky private copy new phone export import"),
            ) { Account(model, people, copy) } else null,
        // In the account, nothing is lost with the phone. What was set up before goes on until it is turned off.
        if (copy.safe && saved.backupFolder.isEmpty() && saved.backupFile.isEmpty()) null else Setting(tr("Backup"), if (saved.backupFolder.isEmpty() && saved.backupFile.isEmpty()) tr("Off") else if (saved.backupFailed || saved.fileFailed) tr("Needs a look") else tr("Weekly"), tr("google drive folder save")) { BackupFile(model, saved); Backups(model, saved) },
        Setting(tr("Alerts"), null, tr("notifications remind ask sales steam after play note monthly recap")) { Alerts(model, state) },
    )
    val rest = listOfNotNull(
        Setting(tr("What to show"), if (saved.hidden.isEmpty()) tr("Everything") else tr("{1} hidden", saved.hidden.size), tr("hide turn off") + " " + Extra.entries.joinToString(" ") { it.label }) { Shown(model, state) },
        // Only where Android sends them to the browser.
        if (phone.links) null else Setting(tr("Open links in Backlit"), tr("Off"), tr("browser web page post share link default"), {
                try { context.startActivity(Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, Uri.parse("package:${context.packageName}"))) } catch (e: ActivityNotFoundException) { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
            }),
        if (Build.VERSION.SDK_INT < 33 || !Language.several) null else Setting(tr("Language"), Language.locale.getDisplayLanguage(Language.locale).replaceFirstChar(Char::titlecase), "language translation", {
                context.startActivity(Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.parse("package:${context.packageName}")))
            }),
        Setting(tr("Recent changes"), if (changes.isEmpty()) tr("None") else null, tr("undo history sync take back restore")) { Changes(model, changes) },
        if (copy.safe) null else Setting(tr("Export and import"), null, tr("file backup spreadsheet csv excel sheets goodreads move new phone")) { Files(model, state) },
        Setting(tr("Tidy up"), if (untidy > 0) "$untidy" else null, tr("duplicates twice merge combine missing covers finish dates platforms unknown days"), { open("tidy") }).takeIf { state.entries.isNotEmpty() },
        Setting(tr("Delete games"), null, tr("remove backlog library everything clear")) { Removing(model, state) },
        updates?.takeIf { update.ready == null },
        Setting(tr("Take the tour again"), null, tr("help welcome start introduction"), { open("tour") }),
        Setting(tr("Credits and privacy"), null, tr("about rawg igdb isthereanydeal licence data tracking")) { Credits() },
    )
    val typed = find.trim().lowercase()
    fun Setting.fits() = typed.isEmpty() || typed in "$title $words".lowercase()
    val lit = tr("Lit by the game")
    val left = (first + others + second + rest).filter { it.fits() }
    // With only one row left, there is nothing else to tap.
    val only = left.singleOrNull()?.takeIf { typed.isNotEmpty() }
    val focus = remember { FocusRequester() }
    fun fold(name: String) { folded = ArrayList(if (name in folded) folded - name else folded + name) }

    val rows = @Composable { some: List<Setting> ->
        some.forEach { one ->
            key(one.title) {
                Line()
                if (one.leads != null) OpenRow(one.title, one.detail, one.leads)
                else FoldRow(one.title, one.detail, one === only || one.title in folded, { fold(one.title) }, one.body)
            }
        }
    }
    val litRow = @Composable { Line(); SwitchRow(lit, saved.spark || saved.light == LightChoice.GAME, { model.setSpark(it) }, Modifier.padding(horizontal = 20.dp), under = tr("Ratings and progress take the color of their cover")) }

    SettingsPage(tr("Settings"), back, wide = true, { RoundAction(if (searching) Icons.Close else Icons.Search, if (searching) tr("Close search") else tr("Search settings"), { searching = !searching; find = "" }) }) {
        if (searching) {
            LaunchedEffect(Unit) { focus.requestFocus() }
            SearchField(find, { find = it }, tr("Search settings"), Modifier.fillMaxWidth().focusRequester(focus))
        }
        if (typed.isNotEmpty()) Column(Modifier.outset(20.dp)) {
            rows(left)
            val found = typed in "$lit ${tr("spark color cover")}".lowercase() && saved.light != LightChoice.GAME
            if (found) litRow()
            if (left.isEmpty() && !found) Muted(tr("No setting matches \"{1}\"", find.trim()), Modifier.padding(horizontal = 24.dp), Backlit.body)
        } else {
            val main = @Composable { Column {
                Look(model, state)
                Column(Modifier.padding(top = 20.dp).outset(20.dp)) {
                    rows(first)
                    if (others.isNotEmpty()) { Line(); FoldRow(tr("Add a connection"), if (linked.isEmpty()) tr("Steam, Xbox and more") else null, adding, { adding = !adding }) { rows(others) } }
                    rows(second)
                    // With a light of its own on every page, the choice is made already.
                    if (saved.light != LightChoice.GAME) litRow()
                    if (!twoPanes) { Line(); FoldRow(tr("More"), null, tr("More") in folded, { fold(tr("More")) }) { rows(rest) } }
                }
            } }
            // On a tablet there is room for all of it.
            if (twoPanes) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(48.dp)) { Box(Modifier.weight(1f)) { main() }; Column(Modifier.weight(1f)) { Column(Modifier.outset(20.dp)) { rows(rest) } } }
            else main()
        }
    }
}

@Composable
private fun SettingsPage(title: String, back: () -> Unit, wide: Boolean = false, action: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).systemBarsPadding().imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = if (wide) pageWidth else 600.dp).padding(horizontal = 20.dp).padding(bottom = 32.dp), Arrangement.spacedBy(12.dp)) {
            PageHeader(title, back) { action() }
            content()
        }
    }
}

@Composable
fun ConnectScreen(model: BacklitViewModel, state: AppState, to: Connection, open: (String) -> Unit, back: () -> Unit) = SettingsPage(to.title, back) { Connect(model, state, to, open) }

/** The backup by itself, where the offer on the first screen leads. */
@Composable
fun BackupScreen(model: BacklitViewModel, state: AppState, back: () -> Unit) = SettingsPage(tr("Backup"), back) { BackupFile(model, state.preferences); Backups(model, state.preferences) }

@Composable
private fun Connect(model: BacklitViewModel, state: AppState, to: Connection, open: (String) -> Unit) {
    when (to) {
        Connection.STEAM -> SteamSettings(model, state.preferences) { open("steam") }
        Connection.XBOX -> XboxSettings(model, state.preferences) { open("xbox") }
        Connection.RETRO -> RetroSettings(model, state.preferences) { open("retro") }
        Connection.PHONE -> PhoneSettings(model, state) { open("phone") }
        Connection.SEARCH -> GameSearch(model, state.preferences.rawgKey)
        Connection.TIMES -> TimeToBeat(model, state.preferences)
        Connection.COVERS -> BoxArt(model, state.preferences.gridKey)
        Connection.DEALS -> OtherStores(model, state.preferences.dealKey)
    }
}

/** A switch for each thing that not everyone uses. */
@Composable
private fun Shown(model: BacklitViewModel, state: AppState) = Slab(Modifier.fillMaxWidth()) {
    Extra.entries.forEach { extra -> SwitchRow(extra.label, state.preferences.shows(extra), { model.setShown(extra, it) }, under = extra.about) }
    Muted(tr("Turning one off hides it and deletes nothing. More goals appear once three games are finished."), Modifier.padding(top = 8.dp), Backlit.meta)
}

@Composable
private fun Alerts(model: BacklitViewModel, state: AppState) = Slab(Modifier.fillMaxWidth()) {
    val context = LocalContext.current
    val ask = rememberAskToNotify()
    // Android has the last word, so the switch shows what will really happen.
    var allowed by remember { mutableStateOf(Reminder.allowed(context)) }
    SwitchRow(tr("Ask how it was after I play"), state.preferences.askAfter && allowed, { on -> if (!on) model.setAskAfter(false) else ask { yes -> allowed = yes; if (yes) model.setAskAfter(true) else model.tellBlocked() } }, under = tr("For games that Steam or Xbox counts"))
    SalesRow(model, state)
    SwitchRow(tr("Recap of the last month"), state.preferences.monthly && allowed, { on -> if (!on) model.setMonthly(false) else ask { yes -> allowed = yes; if (yes) model.setMonthly(true) else model.tellBlocked() } }, under = tr("On the 1st, if you played something"))
}

internal val FAILED = mark("Android could not install it. Try again, or download it from back-lit.github.io/backlit.")

@Composable
private fun Updates(model: BacklitViewModel, saved: Preferences, update: UpdateState) = Slab(Modifier.fillMaxWidth()) {
    val ready = update.ready
    SwitchRow(tr("Update by itself"), saved.updates, { model.setUpdates(it) }, under = tr("Checks once a day, and when you refresh Home"))
    Muted(
        when {
            update.busy -> tr("Looking for a new version.")
            ready != null && update.failed -> tr(FAILED)
            ready != null && (model.updateNeedsTap(saved) || !saved.updates) -> tr("Backlit closes for a moment to install it.")
            ready != null -> tr("Installs once you leave Backlit.")
            saved.updateCheckedAt > 0 -> tr("This is the newest version. Last checked: {1}.", ago(saved.updateCheckedAt))
            else -> tr("Not checked yet.")
        },
        Modifier.padding(top = 4.dp, bottom = 16.dp),
    )
    if (ready != null) QuietButton(tr("Install {1}", ready), model::installUpdate, Modifier.fillMaxWidth(), enabled = !update.busy)
    else QuietButton(tr("Check now"), model::checkForUpdate, Modifier.fillMaxWidth(), enabled = !update.busy)
}

/** What was done lately, by the user or by a sync, newest first. */
@Composable
private fun Changes(model: BacklitViewModel, changes: List<Change>) = Slab(Modifier.fillMaxWidth()) {
    var most by rememberSaveable { mutableIntStateOf(10) }
    if (changes.isEmpty()) Muted(tr("Changes by you or a sync stay here for 30 days and can be undone."))
    changes.take(most).forEach { change ->
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(change.title, style = Backlit.item, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Muted(joinDetails(change.text, ago(change.at)), style = Backlit.meta, maxLines = 2)
            }
            Pill(tr("Undo"), { model.takeBack(change) }, does = tr("Undo {1}, {2}", change.text, change.title))
        }
    }
    if (changes.size > most) TextButton({ most += 20 }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(tr("Show older changes"), color = Backlit.colors.ink) }
}

/** "14:05" today, and the day for anything older. */
private fun ago(at: Long): String {
    val on = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
    return if (on.toLocalDate() == LocalDate.now()) on.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)) else day(on.toLocalDate().toEpochDay()).midway()
}

/** The three looks as small pages, and the effects as they move behind them. */
@Composable
private fun Look(model: BacklitViewModel, state: AppState) = Column(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.spacedBy(20.dp)) {
    val c = Backlit.colors
    val light = state.preferences.light
    Row(Modifier.fillMaxWidth().selectableGroup(), Arrangement.spacedBy(8.dp)) {
        @Composable fun tile(name: String, dark: Boolean, choice: LightChoice) {
            val on = c.dark == dark && light == choice
            val look = remember(dark, choice) { smokeOf(choice.hues!!, dark) }
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).selectable(on, role = Role.RadioButton) { model.setTheme(if (dark) ThemeChoice.DARK else ThemeChoice.LIGHT); model.setLight(choice) },
                Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
            ) {
                Column(
                    Modifier.fillMaxWidth().height(112.dp).border(if (on) 2.dp else 1.dp, if (on) c.ink else c.line, RoundedCornerShape(24.dp)).padding(4.dp).clip(RoundedCornerShape(20.dp))
                        .background(Brush.verticalGradient(listOf(look.lampA.compositeOver(look.ground), look.ground))).padding(12.dp),
                    Arrangement.spacedBy(6.dp, Alignment.Bottom),
                ) {
                    Box(Modifier.fillMaxWidth(.9f).height(6.dp).clip(CircleShape).background(look.ink))
                    Box(Modifier.fillMaxWidth(.5f).height(6.dp).clip(CircleShape).background(look.muted))
                    Box(Modifier.padding(top = 6.dp).fillMaxWidth(.7f).height(14.dp).clip(CircleShape).background(look.main).align(Alignment.CenterHorizontally))
                }
                Text(name, Modifier.padding(bottom = 8.dp), if (on) c.ink else c.muted, style = Backlit.secondary, textAlign = TextAlign.Center)
            }
        }
        tile(LightChoice.SLATE.label, true, LightChoice.SLATE)
        tile(LightChoice.GRAPHITE.label, true, LightChoice.GRAPHITE)
        tile(tr("Light"), false, LightChoice.SLATE)
    }
    Row(Modifier.fillMaxWidth().selectableGroup()) {
        RoomChoice.entries.forEach { room ->
            val on = state.preferences.room == room
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).selectable(on, role = Role.RadioButton) { model.setRoom(room) }.padding(vertical = 4.dp),
                Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(64.dp).border(if (on) 2.dp else 1.dp, if (on) c.ink else c.line, CircleShape).padding(4.dp).clip(CircleShape).background(Color(0xFF0B0F16)).drawBehind { effect(room) })
                Text(room.label, color = if (on) c.ink else c.muted, style = Backlit.secondary, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Each effect as it would stand still. */
private fun DrawScope.effect(room: RoomChoice) {
    val w = size.width
    when (room) {
        RoomChoice.AURORA -> drawRect(Brush.linearGradient(listOf(Color(0xFF123A4A), Color(0xFF3F9C96), Color(0xFF4C5C9E), Color(0xFF6B4A86)), Offset(0f, w), Offset(w, 0f)))
        RoomChoice.LAMPS -> {
            drawRect(Brush.radialGradient(listOf(Color(0xFFB7793F), Color.Transparent), Offset(w * .85f, w * .1f), w * .75f))
            drawRect(Brush.radialGradient(listOf(Color(0xFF2E6E8C), Color.Transparent), Offset(w * .1f, w * .8f), w * .75f))
        }
        RoomChoice.LAVA -> {
            drawRect(Color(0xFF2A120E))
            drawCircle(Color(0xFFD9764C), w * .2f, Offset(w * .36f, w * .34f)); drawCircle(Color(0xFFB4543A), w * .16f, Offset(w * .68f, w * .7f))
        }
        RoomChoice.DUST -> {
            drawRect(Color(0xFF201E19))
            listOf(.3f to .36f, .64f to .24f, .74f to .58f, .42f to .74f, .52f to .5f).forEachIndexed { i, (x, y) -> drawCircle(Color(0xFFE7DDB8), w * if (i % 2 == 0) .028f else .018f, Offset(w * x, w * y)) }
        }
    }
}

/** Phones disagree on what kind of file a CSV is. */
internal val TABLES = arrayOf("text/csv", "text/comma-separated-values", "application/csv", "application/vnd.ms-excel", "text/plain", "application/octet-stream")

@Composable
private fun Files(model: BacklitViewModel, state: AppState) {
    var askImport by rememberSaveable { mutableStateOf(false) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let(model::export) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(model::import) }
    val tableOut = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { it?.let(model::exportTable) }
    val tableIn = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { uri -> model.importTable(uri) } }
    val pickImport = { importer.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }
    Slab(Modifier.fillMaxWidth()) {
        SectionTitle(tr("Your whole library"))
        Muted(tr("Export a copy before changing phones. Your keys are not included."), Modifier.padding(top = 2.dp, bottom = 12.dp))
        Buttons {
            QuietButton(tr("Export"), { exporter.launch("backlit-${LocalDate.now()}.json") }, Modifier.weight(1f), state.entries.isNotEmpty())
            QuietButton(tr("Import"), { if (state.entries.isEmpty()) pickImport() else askImport = true }, Modifier.weight(1f))
        }
    }
    Slab(Modifier.fillMaxWidth()) {
        SectionTitle(tr("Spreadsheet"))
        Muted(tr("For Excel, Google Sheets and other trackers. To import, the first row must name the columns, one of them Title."), Modifier.padding(top = 2.dp, bottom = 12.dp))
        Buttons {
            QuietButton(tr("Export"), { tableOut.launch("backlit-${LocalDate.now()}.csv") }, Modifier.weight(1f), state.entries.isNotEmpty())
            QuietButton(tr("Import"), { tableIn.launch(TABLES) }, Modifier.weight(1f))
        }
    }
    if (askImport) AlertDialog(
        { askImport = false },
        title = { Text(tr("Replace your library?")) },
        text = { Text(tr("The file replaces the {1} here now. Export first to keep {2}.", if (state.entries.size == 1) "game" else tr("{1} games", state.entries.size), if (state.entries.size == 1) "it" else "them")) },
        confirmButton = { TextButton({ askImport = false; pickImport() }) { Text(tr("Choose a file"), color = Backlit.colors.ink) } },
        dismissButton = { TextButton({ askImport = false }) { Text(tr("Cancel"), color = Backlit.colors.ink) } },
    )
}

/** Where the library is besides this phone. */
@Composable
private fun Account(model: BacklitViewModel, people: SocialState, copy: Copy) = Slab(Modifier.fillMaxWidth()) {
    val out = copy.stranger || copy.declined
    Muted(
        if (!people.keeps || out) tr("Keep it in your Bluesky account and it comes back when you sign in. Other people can\u2019t see it.")
        else if (copy.waiting) tr("Some changes are not in your account yet. They are sent as soon as it answers.")
        else tr("Other people can\u2019t see it. It comes back when you sign in, on any phone."),
    )
    if (!people.keeps || out) MainButton(if (people.joining) tr("Opening Bluesky") else tr("Keep it in {1}", people.me?.at.orEmpty()), { if (out) model.addToAccount() else model.keepLibrary() }, Modifier.fillMaxWidth().padding(top = 16.dp), !people.joining)
}

/** The backlog can be brought back from Recent changes, so it goes without a question. The whole library cannot. */
@Composable
private fun Removing(model: BacklitViewModel, state: AppState) = Slab(Modifier.fillMaxWidth()) {
    var askDelete by rememberSaveable { mutableStateOf(false) }
    val waiting = state.entries.count { it.game.shelf == Shelf.BACKLOG }
    QuietButton(trn(waiting, "Remove 1 backlog game", "Remove {n} backlog games"), { model.emptyBacklog() }, Modifier.fillMaxWidth(), waiting > 0)
    Muted(tr("You can undo this for 30 days, under Recent changes"), Modifier.padding(top = 4.dp, bottom = 12.dp), Backlit.meta)
    QuietButton(tr("Delete entire library"), { askDelete = true }, Modifier.fillMaxWidth(), state.entries.isNotEmpty())
    if (askDelete) AlertDialog(
        { askDelete = false },
        title = { Text(tr("Delete your entire library?")) },
        text = {
            Text(
                trn(state.entries.size, "This removes your game, with every session, rating, review and list.", "This removes all {n} games, with every session, rating, review and list.") + " " +
                    if (model.vault.collectAsStateWithLifecycle().value.on) tr("It also goes from your account.") else tr("After a few seconds, only an export or backup brings {1} back.", if (state.entries.size == 1) "it" else "them"),
            )
        },
        confirmButton = { TextButton({ askDelete = false; model.deleteLibrary() }) { Text(tr("Delete everything"), color = Backlit.colors.ink) } },
        dismissButton = { TextButton({ askDelete = false }) { Text(tr("Cancel"), color = Backlit.colors.ink) } },
    )
}

@Composable
private fun Credits() {
    Slab(Modifier.fillMaxWidth()) {
        SectionTitle(tr("What leaves this phone"))
        Muted(
            tr("Backlit has no ads or tracking. Your scores, reviews and hours stay here unless you sign in or share them. To find descriptions, pictures, lengths and prices, it sends a game's title or store number to Steam, the App Store, RAWG, SteamGridDB, IGDB or IsThereAnyDeal, and for the App Store and prices also your country. What you type into the search goes to Steam, the App Store and the databases you connected.") + " " +
                tr("Steam, OpenXBL and RetroAchievements are asked about your account only once you connect them. A scanned barcode goes to UPCitemdb as a number. If you sign in with Bluesky, your library is also kept on your Bluesky server. Only you can see it there, apart from whoever runs the server. What you share, like, reply to and follow is kept there too, where anyone can read it unless it is for friends only. Posts and pictures come from their authors\u2019 servers. Constellation, a public index, is asked who replied, and how others rate a game you open.") + " " +
                tr("GitHub is asked for a newer version once a day and when you refresh Home, unless you turn that off under Updates. If Google backup is on and your phone has a screen lock, Android keeps a copy of your library in your Google account that Google cannot read."),
            Modifier.padding(top = 6.dp),
        )
    }
    Slab(Modifier.fillMaxWidth(), padding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp)) {
        SectionTitle(tr("Credits"))
        Muted(tr("Game search comes from Steam, the App Store and RAWG. Some descriptions, pictures, genres, release days, play times and scores also come from RAWG."), Modifier.padding(top = 6.dp))
        TextLink(tr("Visit rawg.io"), "https://rawg.io")
        Muted(tr("Times to beat, studios of console games and one of the scores come from IGDB. Metacritic scores come from Steam, and prices from Steam and IsThereAnyDeal."))
        TextLink(tr("Visit isthereanydeal.com"), "https://isthereanydeal.com")
        TextLink(tr("Visit igdb.com"), "https://www.igdb.com")
        Muted(tr("Typefaces are Hanken Grotesk and Anton, under the SIL Open Font License."), Modifier.padding(bottom = 12.dp))
    }
}

/** What lights the room, and whether it moves. */
@Composable
private fun Background(model: BacklitViewModel, state: AppState) {
    val c = Backlit.colors
    val lead = state.playing.firstOrNull() ?: state.entries.firstOrNull()
    val own = rememberHues(lead?.let { model.covers.art(it.game) }) ?: Hues.House
    Column(Modifier.fillMaxWidth()) {
        Muted(tr("Each game lights its own pages, or one color lights them all."), Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 8.dp))
        Column(Modifier.selectableGroup().padding(horizontal = 12.dp)) {
            LightChoice.entries.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { choice ->
                        val selected = state.preferences.light == choice
                        val hues = choice.hues ?: own
                        val smoke = remember(hues, c.dark) { smokeOf(hues, c.dark) }
                        Column(
                            Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).selectable(selected, role = Role.RadioButton) { model.setLight(choice) }.padding(vertical = 8.dp),
                            Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally,
                        ) {
                            // A small room: its two lights, and its accent in the middle.
                            Box(
                                Modifier.size(48.dp).border(if (selected) 2.dp else 1.dp, if (selected) c.ink else c.line, CircleShape).padding(4.dp).clip(CircleShape)
                                    .background(Brush.linearGradient(listOf(smoke.lampB, smoke.lampA))),
                                Alignment.Center,
                            ) { Box(Modifier.size(14.dp).clip(CircleShape).background(smoke.edge)) }
                            Text(choice.label, style = Backlit.meta, color = if (selected) c.ink else c.muted, textAlign = TextAlign.Center)
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        SwitchRow(tr("Dark and light with the phone"), state.preferences.theme == ThemeChoice.PHONE, { model.setTheme(if (it) ThemeChoice.PHONE else if (c.dark) ThemeChoice.DARK else ThemeChoice.LIGHT) }, Modifier.padding(horizontal = 20.dp))
        SwitchRow(tr("Move with the phone"), state.preferences.moves, { model.setMoves(it) }, Modifier.padding(horizontal = 20.dp))
        if (state.preferences.room != RoomChoice.LAMPS) Muted(tr("The effect uses more battery. It holds still in Battery Saver."), Modifier.padding(horizontal = 20.dp, vertical = 8.dp), Backlit.meta)
    }
}

/** One file that is written over, which is what Google Drive offers. */
@Composable
private fun BackupFile(model: BacklitViewModel, saved: Preferences) {
    val file = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let(model::backUpToFile) }
    val on = saved.backupFile.isNotEmpty()
    Slab(Modifier.fillMaxWidth()) {
        SectionTitle(tr("Backup to Google Drive"))
        Muted(
            when {
                !on -> tr("Saves to one file every week. Choose Drive in the list that opens.")
                saved.fileFailed -> tr("The file could not be written. Choose a new one.")
                saved.fileBackedUpAt == 0L -> tr("On. Starts with your first game.")
                else -> tr("On. Last written: {1}.", day(Instant.ofEpochMilli(saved.fileBackedUpAt).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()).midway())
            },
            Modifier.padding(top = 6.dp, bottom = 16.dp),
        )
        Buttons {
            QuietButton(if (on) tr("Change file") else tr("Choose a place"), { file.launch("backlit-backup.json") }, Modifier.weight(1f))
            if (on) QuietButton(tr("Turn off"), model::stopFile, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Backups(model: BacklitViewModel, saved: Preferences) {
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { it?.let(model::backUpTo) }
    val on = saved.backupFolder.isNotEmpty()
    Slab(Modifier.fillMaxWidth()) {
        SectionTitle(tr("Backup to a folder"))
        Muted(
            when {
                !on -> tr("Saves a copy every week and keeps the newest five.")
                saved.backupFailed -> tr("The last backup could not be written. Choose the folder again.")
                saved.backedUpAt == 0L -> tr("On. Starts with your first game.")
                else -> tr("On. Last backup: {1}.", day(Instant.ofEpochMilli(saved.backedUpAt).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()).midway())
            },
            Modifier.padding(top = 6.dp, bottom = 16.dp),
        )
        Buttons {
            QuietButton(if (on) tr("Change folder") else tr("Choose a folder"), { folder.launch(null) }, Modifier.weight(1f))
            if (on) QuietButton(tr("Turn off"), model::stopBackups, Modifier.weight(1f))
        }
    }
}

@Composable
private fun GameSearch(model: BacklitViewModel, saved: String) = KeySlab(
    tr("A free key from RAWG, a games database, adds console games to the search. It stays on this phone."),
    tr("Get a key at rawg.io/apidocs"), "https://rawg.io/apidocs", "RAWG", tr("Console games are found now"), saved, model::checkKey, model::setKey,
)

/** IGDB takes a key in two parts, so it has a form of its own. */
@Composable
private fun TimeToBeat(model: BacklitViewModel, saved: Preferences) {
    var id by rememberSaveable(saved.igdbId) { mutableStateOf(saved.igdbId) }
    var secret by rememberSaveable(saved.igdbSecret) { mutableStateOf(saved.igdbSecret) }
    var checking by rememberSaveable { mutableStateOf(false) }
    var result by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    Slab(Modifier.fillMaxWidth()) {
        Muted(tr("IGDB knows how long games take. It belongs to Twitch, so its free key is made there. It stays on this phone."))
        listOf(
            tr("Sign in with a Twitch account that has two factor login on"),
            tr("Register an application with any name, http://localhost as its redirect address, and Application Integration as its category"),
            tr("Open it with Manage, copy the client ID, and make a new secret"),
        ).forEachIndexed { i, text ->
            Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(12.dp)) {
                Text("${i + 1}", Modifier.widthIn(min = 12.dp), style = Backlit.item)
                Muted(text, Modifier.weight(1f))
            }
        }
        TextLink(tr("Open the Twitch developer console"), "https://dev.twitch.tv/console/apps")
        listOf(Triple(tr("Client ID"), id) { to: String -> id = to }, Triple(tr("Client secret"), secret) { to: String -> secret = to }).forEach { (label, value, set) ->
            OutlinedTextField(
                value, { set(it.trim()); result = null }, Modifier.fillMaxWidth().padding(bottom = 8.dp), label = { Text(label) }, singleLine = true,
                shape = RoundedCornerShape(20.dp), textStyle = Backlit.body, keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
            )
        }
        result?.let { Text(it, Modifier.padding(vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = Backlit.secondary) }
        val empty = id.isEmpty() && secret.isEmpty()
        QuietButton(
            if (checking) tr("Checking") else if (empty && saved.igdbReady) tr("Remove key") else tr("Save IGDB key"),
            {
                scope.launch {
                    checking = true
                    val problem = if (empty) null else model.checkIgdb(id, secret)
                    result = when (problem) {
                        null -> if (empty) tr("Key removed") else tr("Saved. Times are on their way")
                        RawgProblem.KEY_REFUSED -> tr("Twitch refused this key. Check that you copied all of both parts")
                        else -> tr("Saved, but IGDB could not be reached to check it")
                    }
                    if (problem != RawgProblem.KEY_REFUSED) model.setIgdb(id, secret)
                    checking = false
                }
            },
            Modifier.fillMaxWidth().padding(top = 4.dp),
            enabled = !checking && (id != saved.igdbId || secret != saved.igdbSecret) && id.isEmpty() == secret.isEmpty(),
        )
    }
}

@Composable
private fun BoxArt(model: BacklitViewModel, saved: String) = KeySlab(
    tr("A free key replaces missing and wide covers, and adds more under Change cover. Covers you chose stay."),
    tr("Get a key in your SteamGridDB preferences"), "https://www.steamgriddb.com/profile/preferences/api", "SteamGridDB", tr("Covers are on their way"),
    saved, model::checkGridKey, model::setGridKey,
)

@Composable
private fun OtherStores(model: BacklitViewModel, saved: String) = KeySlab(
    tr("With a free key, your wishlist shows the lowest price across PC stores, and you hear about their sales too."),
    tr("Get a key at isthereanydeal.com"), "https://isthereanydeal.com/apps/my/", "IsThereAnyDeal", tr("Prices are on their way"), saved, model::checkDealKey, model::setDealKey,
)

@Composable
private fun KeySlab(
    text: String, linkText: String, link: String, service: String, ready: String,
    saved: String, check: suspend (String) -> RawgProblem?, save: (String) -> Unit,
) {
    var key by rememberSaveable(saved) { mutableStateOf(saved) }
    var checking by rememberSaveable { mutableStateOf(false) }
    var result by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Slab(Modifier.fillMaxWidth()) {
        Muted(text)
        TextLink(linkText, link)
        OutlinedTextField(
            key, { key = it.trim(); result = null }, Modifier.fillMaxWidth(), label = { Text(tr("{1} key", service)) }, singleLine = true,
            shape = RoundedCornerShape(20.dp), textStyle = Backlit.body,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
        )
        result?.let { Text(it, Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = Backlit.secondary) }
        QuietButton(
            if (checking) tr("Checking") else tr("Save {1} key", service),
            {
                scope.launch {
                    checking = true
                    val problem = if (key.isBlank()) null else check(key)
                    result = when {
                        key.isBlank() -> tr("Key removed")
                        problem == null -> tr("Saved. {1}", ready)
                        problem == RawgProblem.KEY_REFUSED -> tr("{1} refused this key. Check that you copied all of it", service)
                        else -> tr("Saved, but {1} could not be reached to check it", service)
                    }
                    if (problem != RawgProblem.KEY_REFUSED) save(key)
                    checking = false
                }
            },
            Modifier.fillMaxWidth().padding(top = 12.dp), enabled = !checking && key != saved,
        )
    }
}
