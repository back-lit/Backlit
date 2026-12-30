package app.backlit.ui

import android.content.ActivityNotFoundException
import android.content.Intent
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
enum class Connection(val title: String) { STEAM("Steam"), XBOX("Xbox"), RETRO("RetroAchievements"), PHONE("Games on this phone"), SEARCH("Game search"), TIMES("Time to beat"), COVERS("Box art"), DEALS("Sales in other stores") }

/** One row of the settings: what is on it, and what someone may type to find it. */
private class Setting(val title: String, val detail: String?, val words: String, val leads: (() -> Unit)? = null, val body: @Composable ColumnScope.() -> Unit = {})

private const val FOLLOW_WORDS = "bluesky friends social share people account sign in sign out profile feed blocked"

/** Everything on one page. Rows fold out in place, and typing leaves only what fits. */
@Composable
fun SettingsScreen(model: BacklitViewModel, state: AppState, open: (String) -> Unit, back: () -> Unit) {
    val saved = state.preferences
    val phone by model.phone.collectAsStateWithLifecycle()
    val steam by model.steam.collectAsStateWithLifecycle()
    val xbox by model.xbox.collectAsStateWithLifecycle()
    val retro by model.retro.collectAsStateWithLifecycle()
    val people by model.social.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val changes by model.changes.collectAsStateWithLifecycle(emptyList())
    val counted = state.entries.count { it.game.phonePackage != null }
    val update by model.update.collectAsStateWithLifecycle()
    val untidy = remember(state.entries) { Untidy(state.entries).count }
    var find by rememberSaveable { mutableStateOf("") }
    var folded by rememberSaveable { mutableStateOf(ArrayList<String>()) }

    val stopped = saved.stopped().map { it.service }
    fun connection(to: Connection) = Setting(
        to.title,
        when (to) {
            Connection.STEAM -> if (!saved.steamConnected) "Off" else if (steam.problem != null || "Steam" in stopped) "Needs a look" else "Connected"
            Connection.XBOX -> if (!saved.xboxConnected) "Off" else if (xbox.problem != null || "Xbox" in stopped) "Needs a look" else "Connected"
            Connection.RETRO -> if (!saved.retroConnected) "Off" else if (retro.problem != null || "RetroAchievements" in stopped) "Needs a look" else "Connected"
            Connection.PHONE -> if (!phone.allowed) "Off" else if (counted == 0) "On" else if (counted == 1) "1 game" else "$counted games"
            Connection.SEARCH -> if (saved.rawgKey.isEmpty() && !saved.igdbReady) "Stores only" else "Ready"
            Connection.TIMES -> if (saved.igdbReady) "Ready" else "No key"
            Connection.COVERS -> if (saved.gridKey.isEmpty()) "No key" else "Ready"
            Connection.DEALS -> if (saved.dealKey.isEmpty()) "No key" else "Ready"
        },
        when (to) {
            Connection.STEAM -> "account sync hours import disconnect"
            Connection.XBOX -> "account sync hours import openxbl disconnect"
            Connection.RETRO -> "account achievements import disconnect"
            Connection.PHONE -> "mobile android usage access play time"
            Connection.SEARCH -> "rawg key database"
            Connection.TIMES -> "igdb twitch key hours length"
            Connection.COVERS -> "steamgriddb key covers pictures"
            Connection.DEALS -> "isthereanydeal itad key prices cheap discount shops wishlist"
        },
    ) { Connect(model, state, to, open) }

    // Only what is set up has a row of its own. The rest waits behind one.
    val (linked, others) = Connection.entries.map(::connection).partition { it.detail !in setOf("Off", "No key", "Stores only") }
    var adding by rememberSaveable { mutableStateOf(false) }
    val groups = listOf(
        "" to listOfNotNull(
            Setting("Look", saved.theme.label, "theme dark light slate graphite background colour color effect lava aurora dust movement tilt") { Look(model, state) },
            Setting("What to show", if (saved.hidden.isEmpty()) "Everything" else "${saved.hidden.size} hidden", "hide turn off " + Extra.entries.joinToString(" ") { it.label }) { Shown(model, state) },
            if (people.joined) Setting("Bluesky account", if (people.signedIn) people.me?.at else "Needs a look", FOLLOW_WORDS) { SocialSettings(model, people, open) } else null,
            // Only where Android sends them to the browser.
            if (phone.links) null else Setting("Open links in Backlit", "Off", "browser web page post share link default", {
                try { context.startActivity(Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, Uri.parse("package:${context.packageName}"))) } catch (e: ActivityNotFoundException) { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
            }),
            Setting("Alerts", null, "notifications remind ask sales steam after play note monthly recap") { Alerts(model, state) },
        ),
        "Connections" to linked + if (find.isNotBlank()) others else emptyList(),
        "Your data" to listOfNotNull(
            Setting("Recent changes", if (changes.isEmpty()) "None" else null, "undo history sync take back restore") { Changes(model, changes) },
            Setting("Backup", if (saved.backupFolder.isEmpty() && saved.backupFile.isEmpty()) "Off" else if (saved.backupFailed || saved.fileFailed) "Needs a look" else "Weekly", "google drive folder save") { BackupFile(model, saved); Backups(model, saved) },
            Setting("Export and import", null, "file spreadsheet csv excel sheets goodreads move new phone") { Files(model, state) },
            Setting("Tidy up", if (untidy > 0) "$untidy" else null, "duplicates twice merge combine missing covers finish dates platforms unknown days", { open("tidy") }).takeIf { state.entries.isNotEmpty() },
            Setting("Delete games", null, "remove backlog library everything clear") { Removing(model, state) },
        ),
        "Backlit" to listOfNotNull(
            if (model.updates) Setting("Updates", update.ready?.let { "$it is ready" } ?: BuildConfig.VERSION_NAME, "version new release install download automatic github") { Updates(model, saved, update) } else null,
            Setting("Take the tour again", null, "help welcome start introduction", { open("tour") }),
            Setting("Credits and privacy", null, "about rawg igdb isthereanydeal licence data tracking") { Credits() },
        ),
    )
    val typed = find.trim().lowercase()
    fun Setting.fits() = typed.isEmpty() || typed in "$title $words".lowercase()
    val left = groups.map { (title, all) -> title to all.filter { it.fits() } }.filter { (title, all) -> all.isNotEmpty() || title == "Connections" && typed.isEmpty() }
    // With only one row left, there is nothing else to tap.
    val only = left.flatMap { it.second }.singleOrNull()?.takeIf { typed.isNotEmpty() }

    SettingsPage("Settings", back) {
        SearchField(find, { find = it }, "Search settings", Modifier.fillMaxWidth())
        if (left.isEmpty()) Muted("No setting matches \"${find.trim()}\"", Modifier.padding(4.dp), Backlit.body)
        left.forEach { (title, all) ->
            Group(title) {
                val rows = @Composable { some: List<Setting> ->
                    some.forEachIndexed { i, one ->
                        if (i > 0) Line()
                        key(one.title) {
                            if (one.leads != null) OpenRow(one.title, one.detail, one.leads)
                            else FoldRow(one.title, one.detail, one === only || one.title in folded, { folded = ArrayList(if (one.title in folded) folded - one.title else folded + one.title) }, one.body)
                        }
                    }
                }
                rows(all)
                if (title == "Connections" && typed.isEmpty() && others.isNotEmpty()) {
                    if (all.isNotEmpty()) Line()
                    FoldRow("Add a connection", if (linked.isEmpty()) "Steam, Xbox and more" else null, adding, { adding = !adding }) { Line(); rows(others) }
                }
            }
        }
    }
}

@Composable
private fun Group(title: String, rows: @Composable ColumnScope.() -> Unit) {
    if (title.isNotEmpty()) SectionTitle(title, Modifier.padding(top = 16.dp))
    Column(Modifier.fillMaxWidth().acrylic(), content = rows)
}

@Composable
private fun SettingsPage(title: String, back: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).systemBarsPadding().imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 600.dp).padding(horizontal = 20.dp).padding(bottom = 32.dp), Arrangement.spacedBy(12.dp)) {
            PageHeader(title, back)
            content()
        }
    }
}

@Composable
fun ConnectScreen(model: BacklitViewModel, state: AppState, to: Connection, open: (String) -> Unit, back: () -> Unit) = SettingsPage(to.title, back) { Connect(model, state, to, open) }

/** The backup by itself, where the offer on the first screen leads. */
@Composable
fun BackupScreen(model: BacklitViewModel, state: AppState, back: () -> Unit) = SettingsPage("Backup", back) { BackupFile(model, state.preferences); Backups(model, state.preferences) }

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
    Muted("Turning one off hides it and deletes nothing. Challenges appear once three games are finished.", Modifier.padding(top = 8.dp), Backlit.meta)
}

@Composable
private fun Alerts(model: BacklitViewModel, state: AppState) = Slab(Modifier.fillMaxWidth()) {
    val context = LocalContext.current
    val ask = rememberAskToNotify()
    // Android has the last word, so the switch shows what will really happen.
    var allowed by remember { mutableStateOf(Reminder.allowed(context)) }
    SwitchRow("Ask how it was after I play", state.preferences.askAfter && allowed, { on -> if (!on) model.setAskAfter(false) else ask { yes -> allowed = yes; if (yes) model.setAskAfter(true) else model.tellBlocked() } }, under = "For games that Steam or Xbox counts")
    SalesRow(model, state)
    SwitchRow("Recap of the last month", state.preferences.monthly && allowed, { on -> if (!on) model.setMonthly(false) else ask { yes -> allowed = yes; if (yes) model.setMonthly(true) else model.tellBlocked() } }, under = "On the 1st, if you played something")
}

internal const val FAILED = "Android could not install it. Try again, or download it from back-lit.github.io/backlit."

@Composable
private fun Updates(model: BacklitViewModel, saved: Preferences, update: UpdateState) = Slab(Modifier.fillMaxWidth()) {
    val ready = update.ready
    SwitchRow("Update by itself", saved.updates, { model.setUpdates(it) }, under = "Looks for a new version once a day")
    Muted(
        when {
            update.busy -> "Looking for a new version."
            ready != null && update.failed -> FAILED
            ready != null && (model.updateNeedsTap(saved) || !saved.updates) -> "Backlit closes for a moment to install it."
            ready != null -> "Installs once you leave Backlit."
            saved.updateCheckedAt > 0 -> "This is the newest version. Last checked: ${ago(saved.updateCheckedAt)}."
            else -> "Not checked yet."
        },
        Modifier.padding(top = 4.dp, bottom = 16.dp),
    )
    if (ready != null) QuietButton("Install $ready", model::installUpdate, Modifier.fillMaxWidth(), enabled = !update.busy)
    else QuietButton("Check now", model::checkForUpdate, Modifier.fillMaxWidth(), enabled = !update.busy)
}

/** What was done lately, by the user or by a sync, newest first. */
@Composable
private fun Changes(model: BacklitViewModel, changes: List<Change>) = Slab(Modifier.fillMaxWidth()) {
    var most by rememberSaveable { mutableIntStateOf(10) }
    if (changes.isEmpty()) Muted("Changes by you or a sync stay here for 30 days and can be undone.")
    changes.take(most).forEach { change ->
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(change.title, style = Backlit.item, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Muted(joinDetails(change.text, ago(change.at)), style = Backlit.meta, maxLines = 2)
            }
            Pill("Undo", { model.takeBack(change) }, does = "Undo ${change.text}, ${change.title}")
        }
    }
    if (changes.size > most) TextButton({ most += 20 }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Show older changes", color = Backlit.colors.ink) }
}

/** "14:05" today, and the day for anything older. */
private fun ago(at: Long): String {
    val on = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
    return if (on.toLocalDate() == LocalDate.now()) on.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)) else day(on.toLocalDate().toEpochDay()).replaceFirstChar(Char::lowercase)
}

@Composable
private fun Look(model: BacklitViewModel, state: AppState) {
    Slab(Modifier.fillMaxWidth(), padding = PaddingValues(top = 20.dp, bottom = 8.dp)) {
        SectionTitle("Theme", Modifier.padding(start = 20.dp, bottom = 4.dp))
        Column(Modifier.selectableGroup()) {
            ThemeChoice.entries.forEach { choice ->
                val selected = state.preferences.theme == choice
                Row(
                    Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton) { model.setTheme(choice) }
                        .heightIn(min = 48.dp).padding(horizontal = 20.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                ) {
                    RadioButton(selected, null, colors = RadioButtonDefaults.colors(selectedColor = Backlit.colors.ink))
                    Text(choice.label, style = Backlit.body)
                }
            }
        }
    }
    Background(model, state)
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
        SectionTitle("Your whole library")
        Muted("Export a copy before changing phones. Your keys are not included.", Modifier.padding(top = 2.dp, bottom = 12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuietButton("Export", { exporter.launch("backlit-${LocalDate.now()}.json") }, Modifier.weight(1f), state.entries.isNotEmpty())
            QuietButton("Import", { if (state.entries.isEmpty()) pickImport() else askImport = true }, Modifier.weight(1f))
        }
    }
    Slab(Modifier.fillMaxWidth()) {
        SectionTitle("Spreadsheet")
        Muted("For Excel, Google Sheets and other trackers. To import, the first row must name the columns, one of them Title.", Modifier.padding(top = 2.dp, bottom = 12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuietButton("Export", { tableOut.launch("backlit-${LocalDate.now()}.csv") }, Modifier.weight(1f), state.entries.isNotEmpty())
            QuietButton("Import", { tableIn.launch(TABLES) }, Modifier.weight(1f))
        }
    }
    if (askImport) AlertDialog(
        { askImport = false },
        title = { Text("Replace your library?") },
        text = { Text("The file replaces the ${if (state.entries.size == 1) "game" else "${state.entries.size} games"} here now. Export first to keep ${if (state.entries.size == 1) "it" else "them"}.") },
        confirmButton = { TextButton({ askImport = false; pickImport() }) { Text("Choose a file", color = Backlit.colors.ink) } },
        dismissButton = { TextButton({ askImport = false }) { Text("Cancel", color = Backlit.colors.ink) } },
    )
}

/** The backlog can be brought back from Recent changes, so it goes without a question. The whole library cannot. */
@Composable
private fun Removing(model: BacklitViewModel, state: AppState) = Slab(Modifier.fillMaxWidth()) {
    var askDelete by rememberSaveable { mutableStateOf(false) }
    val waiting = state.entries.count { it.game.shelf == Shelf.BACKLOG }
    QuietButton(if (waiting == 1) "Remove 1 backlog game" else "Remove $waiting backlog games", { model.emptyBacklog() }, Modifier.fillMaxWidth(), waiting > 0)
    Muted("You can undo this for 30 days, under Recent changes", Modifier.padding(top = 4.dp, bottom = 12.dp), Backlit.meta)
    QuietButton("Delete entire library", { askDelete = true }, Modifier.fillMaxWidth(), state.entries.isNotEmpty())
    if (askDelete) AlertDialog(
        { askDelete = false },
        title = { Text("Delete your entire library?") },
        text = {
            Text(
                "This removes ${if (state.entries.size == 1) "your game" else "all ${state.entries.size} games"}, with every session, rating, review and list. " +
                    "After a few seconds, only an export or backup brings ${if (state.entries.size == 1) "it" else "them"} back.",
            )
        },
        confirmButton = { TextButton({ askDelete = false; model.deleteLibrary() }) { Text("Delete everything", color = Backlit.colors.ink) } },
        dismissButton = { TextButton({ askDelete = false }) { Text("Cancel", color = Backlit.colors.ink) } },
    )
}

@Composable
private fun Credits() {
    Slab(Modifier.fillMaxWidth()) {
        SectionTitle("What leaves this phone")
        Muted(
            "Backlit has no ads or tracking. Your scores, reviews and hours stay here unless you share them. To find descriptions, pictures, lengths and prices, it sends a game's title or store number to Steam, the App Store, RAWG, SteamGridDB, IGDB or IsThereAnyDeal, and for the App Store and prices also your country. What you type into the search goes to Steam, the App Store and the databases you connected. " +
                "Steam, OpenXBL and RetroAchievements are asked about your account only once you connect them. A scanned barcode goes to UPCitemdb as a number. If you sign in with Bluesky, what you share, like, reply to and follow is kept on your Bluesky server, where anyone can read it unless it is for friends only. Constellation, a public index, is asked who replied. Once a day Backlit asks GitHub for a newer version, unless you turn that off under Updates.",
            Modifier.padding(top = 6.dp),
        )
    }
    Slab(Modifier.fillMaxWidth(), padding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp)) {
        SectionTitle("Credits")
        Muted("Game search comes from Steam, the App Store and RAWG. Some descriptions, pictures, genres, release days, play times and scores also come from RAWG.", Modifier.padding(top = 6.dp))
        TextLink("Visit rawg.io", "https://rawg.io")
        Muted("Times to beat, studios of console games and one of the scores come from IGDB. Metacritic scores come from Steam, and prices from Steam and IsThereAnyDeal.")
        TextLink("Visit isthereanydeal.com", "https://isthereanydeal.com")
        TextLink("Visit igdb.com", "https://www.igdb.com")
        Muted("Typefaces are Hanken Grotesk and Anton, under the SIL Open Font License.", Modifier.padding(bottom = 12.dp))
    }
}

/** What lights the room, and whether it moves. */
@Composable
private fun Background(model: BacklitViewModel, state: AppState) {
    val c = Backlit.colors
    val lead = state.playing.firstOrNull() ?: state.entries.firstOrNull()
    val own = rememberHues(lead?.let { model.covers.art(it.game) }) ?: Hues.House
    Slab(Modifier.fillMaxWidth(), padding = PaddingValues(top = 20.dp, bottom = 8.dp)) {
        SectionTitle("Background light", Modifier.padding(horizontal = 20.dp))
        Muted("Each game lights its own pages, or one color lights them all.", Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 8.dp))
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
        if (state.preferences.light == LightChoice.SLATE) {
            SectionTitle("Ratings and progress", Modifier.padding(start = 20.dp, top = 12.dp))
            FlowRow(Modifier.selectableGroup().padding(horizontal = 20.dp), Arrangement.spacedBy(8.dp)) {
                Chip(!state.preferences.spark, { model.setSpark(false) }, if (c.dark) "White" else "Black", small = true, role = Role.RadioButton)
                Chip(state.preferences.spark, { model.setSpark(true) }, "Each game\u2019s color", small = true, role = Role.RadioButton)
            }
        }
        SectionTitle("Effect", Modifier.padding(start = 20.dp, top = 12.dp))
        FlowRow(Modifier.selectableGroup().padding(horizontal = 20.dp), Arrangement.spacedBy(8.dp)) {
            RoomChoice.entries.forEach { Chip(state.preferences.room == it, { model.setRoom(it) }, it.label, small = true) }
        }
        if (state.preferences.room != RoomChoice.LAMPS) Muted("Uses more battery. Holds still in Battery Saver", Modifier.padding(horizontal = 20.dp, vertical = 4.dp), Backlit.meta)
        SwitchRow("Move with the phone", state.preferences.moves, { model.setMoves(it) }, Modifier.padding(horizontal = 20.dp))
    }
}

/** One file that is written over, which is what Google Drive offers. */
@Composable
private fun BackupFile(model: BacklitViewModel, saved: Preferences) {
    val file = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let(model::backUpToFile) }
    val on = saved.backupFile.isNotEmpty()
    Slab(Modifier.fillMaxWidth()) {
        SectionTitle("Backup to Google Drive")
        Muted(
            when {
                !on -> "Saves to one file every week. Choose Drive in the list that opens."
                saved.fileFailed -> "The file could not be written. Choose a new one."
                saved.fileBackedUpAt == 0L -> "On. Starts with your first game."
                else -> "On. Last written: ${day(Instant.ofEpochMilli(saved.fileBackedUpAt).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()).replaceFirstChar(Char::lowercase)}."
            },
            Modifier.padding(top = 6.dp, bottom = 16.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuietButton(if (on) "Change file" else "Choose a place", { file.launch("backlit-backup.json") }, Modifier.weight(1f))
            if (on) QuietButton("Turn off", model::stopFile, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Backups(model: BacklitViewModel, saved: Preferences) {
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { it?.let(model::backUpTo) }
    val on = saved.backupFolder.isNotEmpty()
    Slab(Modifier.fillMaxWidth()) {
        SectionTitle("Backup to a folder")
        Muted(
            when {
                !on -> "Saves a copy every week and keeps the newest five."
                saved.backupFailed -> "The last backup could not be written. Choose the folder again."
                saved.backedUpAt == 0L -> "On. Starts with your first game."
                else -> "On. Last backup: ${day(Instant.ofEpochMilli(saved.backedUpAt).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()).replaceFirstChar(Char::lowercase)}."
            },
            Modifier.padding(top = 6.dp, bottom = 16.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuietButton(if (on) "Change folder" else "Choose a folder", { folder.launch(null) }, Modifier.weight(1f))
            if (on) QuietButton("Turn off", model::stopBackups, Modifier.weight(1f))
        }
    }
}

@Composable
private fun GameSearch(model: BacklitViewModel, saved: String) = KeySlab(
    "A free key from RAWG, a games database, adds console games to the search. It stays on this phone.",
    "Get a key at rawg.io/apidocs", "https://rawg.io/apidocs", "RAWG", "Console games are found now", saved, model::checkKey, model::setKey,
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
        Muted("IGDB knows how long games take. It belongs to Twitch, so its free key is made there. It stays on this phone.")
        listOf(
            "Sign in with a Twitch account that has two factor login on",
            "Register an application with any name, http://localhost as its redirect address, and Application Integration as its category",
            "Open it with Manage, copy the client ID, and make a new secret",
        ).forEachIndexed { i, text ->
            Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(12.dp)) {
                Text("${i + 1}", Modifier.widthIn(min = 12.dp), style = Backlit.item)
                Muted(text, Modifier.weight(1f))
            }
        }
        TextLink("Open the Twitch developer console", "https://dev.twitch.tv/console/apps")
        listOf(Triple("Client ID", id) { to: String -> id = to }, Triple("Client secret", secret) { to: String -> secret = to }).forEach { (label, value, set) ->
            OutlinedTextField(
                value, { set(it.trim()); result = null }, Modifier.fillMaxWidth().padding(bottom = 8.dp), label = { Text(label) }, singleLine = true,
                shape = RoundedCornerShape(20.dp), textStyle = Backlit.body, keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
            )
        }
        result?.let { Text(it, Modifier.padding(vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = Backlit.secondary) }
        val empty = id.isEmpty() && secret.isEmpty()
        QuietButton(
            if (checking) "Checking" else if (empty && saved.igdbReady) "Remove key" else "Save IGDB key",
            {
                scope.launch {
                    checking = true
                    val problem = if (empty) null else model.checkIgdb(id, secret)
                    result = when (problem) {
                        null -> if (empty) "Key removed" else "Saved. Times are on their way"
                        RawgProblem.KEY_REFUSED -> "Twitch refused this key. Check that you copied all of both parts"
                        else -> "Saved, but IGDB could not be reached to check it"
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
    "A free key replaces missing and wide covers, and adds more under Change cover. Covers you chose stay.",
    "Get a key in your SteamGridDB preferences", "https://www.steamgriddb.com/profile/preferences/api", "SteamGridDB", "Covers are on their way",
    saved, model::checkGridKey, model::setGridKey,
)

@Composable
private fun OtherStores(model: BacklitViewModel, saved: String) = KeySlab(
    "With a free key, your wishlist shows the lowest price across PC stores, and you hear about their sales too.",
    "Get a key at isthereanydeal.com", "https://isthereanydeal.com/apps/my/", "IsThereAnyDeal", "Prices are on their way", saved, model::checkDealKey, model::setDealKey,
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
            key, { key = it.trim(); result = null }, Modifier.fillMaxWidth(), label = { Text("$service key") }, singleLine = true,
            shape = RoundedCornerShape(20.dp), textStyle = Backlit.body,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
        )
        result?.let { Text(it, Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = Backlit.secondary) }
        QuietButton(
            if (checking) "Checking" else "Save $service key",
            {
                scope.launch {
                    checking = true
                    val problem = if (key.isBlank()) null else check(key)
                    result = when {
                        key.isBlank() -> "Key removed"
                        problem == null -> "Saved. $ready"
                        problem == RawgProblem.KEY_REFUSED -> "$service refused this key. Check that you copied all of it"
                        else -> "Saved, but $service could not be reached to check it"
                    }
                    if (problem != RawgProblem.KEY_REFUSED) save(key)
                    checking = false
                }
            },
            Modifier.fillMaxWidth().padding(top = 12.dp), enabled = !checking && key != saved,
        )
    }
}
