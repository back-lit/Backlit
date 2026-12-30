package app.backlit.ui

import app.backlit.dates
import app.backlit.Language
import app.backlit.mark
import app.backlit.tr
import app.backlit.trn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import app.backlit.BacklitViewModel
import app.backlit.data.Achievement
import app.backlit.data.Award
import app.backlit.data.Game
import app.backlit.data.GameEntry
import app.backlit.data.Live
import app.backlit.data.Mode
import app.backlit.data.Ownership
import app.backlit.data.Phone
import app.backlit.data.Platform
import app.backlit.data.Service
import app.backlit.data.Shelf
import app.backlit.data.perHour
import app.backlit.data.under
import coil3.compose.AsyncImage
import java.text.NumberFormat
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

enum class GameTab(val english: String) { ABOUT(mark("About")), LOG(mark("Your log")), CHECKLIST(mark("Checklist")), ACHIEVEMENTS(mark("Achievements")); val label get() = tr(english) }

/** Who made it and when it came out, or the year and genres while the studio is unknown. */
internal fun madeBy(game: Game): String {
    // The wishlist counts down to the day further on.
    val out = game.releasedOn.takeIf { game.shelf != Shelf.WISHLIST }?.let { on ->
        if (on > LocalDate.now().toEpochDay()) release(on) else LocalDate.ofEpochDay(on).format(dates("MMMM yyyy"))
    } ?: game.year?.toString()
    return if (game.developer.isEmpty()) joinDetails(out, kinds(game.genres)) else joinDetails(game.developer, out)
}

/** The shelves as four round buttons. Moving to some of them asks a word first. */
@Composable
internal fun Shelves(model: BacklitViewModel, entry: GameEntry, openSheet: (Sheet) -> Unit, modifier: Modifier = Modifier) {
    val shelf = entry.game.shelf
    var more by remember { mutableStateOf(false) }
    var how by remember { mutableStateOf(false) }
    val game = entry.game
    val elsewhere = shelf == Shelf.WISHLIST || shelf == Shelf.DROPPED
    Row(modifier.fillMaxWidth().selectableGroup()) {
        listOf(Shelf.PLAYING to Icons.Play, Shelf.FINISHED to Icons.Flag, Shelf.BACKLOG to Icons.Box).forEach { (to, icon) ->
            // A second tap on Playing says how it is played.
            val asks = to == Shelf.PLAYING && shelf == to
            Round(if (asks && game.status == Mode.PAUSED) Icons.Pause else icon, if (asks) game.status?.label ?: to.label else if (to == Shelf.BACKLOG && shelf == to && game.queued != null) tr("Up next") else to.label, shelf == to, if (asks) tr("Tap to say how you play it") else null) {
                if (asks) how = true else moveTo(model, entry, to, openSheet)
            }
            if (asks) Box {
                DropdownMenu(how, { how = false }) {
                    (listOf<Mode?>(null) + Mode.entries).forEach { m -> DropdownMenuItem({ Text(m?.label ?: to.label) }, { how = false; model.setMode(game.id, m) }, trailingIcon = { if (game.status == m) Icon(Icons.Check, tr("Current")) }) }
                }
            }
        }
        Round(Icons.More, if (elsewhere) shelf.label else tr("Other"), elsewhere, tr("Wishlist, dropped and lists")) { more = true }
        Box {
            DropdownMenu(more, { more = false }) {
                listOf(Shelf.WISHLIST, Shelf.DROPPED).forEach { to ->
                    DropdownMenuItem(
                        { Text(to.label) }, { more = false; moveTo(model, entry, to, openSheet) },
                        trailingIcon = { if (shelf == to) Icon(Icons.Check, tr("Current shelf")) },
                    )
                }
                HorizontalDivider(color = Backlit.colors.line)
                if (shelf == Shelf.DROPPED) DropdownMenuItem({ Text(tr("Why you dropped it")) }, { more = false; openSheet(Sheet(Sheet.Kind.DROP, game.id)) })
                if (shelf == Shelf.BACKLOG || shelf == Shelf.WISHLIST) DropdownMenuItem({ Text(if (game.queued == null) tr("Add to Up next") else tr("Take out of Up next")) }, { more = false; model.queue(game.id, game.queued == null) })
                val lists = entry.game.listNames
                DropdownMenuItem({ Text(if (lists.isEmpty()) tr("Lists") else tr("Lists, {1}", lists.size)) }, { more = false; openSheet(Sheet(Sheet.Kind.LISTS, entry.game.id)) })
            }
        }
    }
}

@Composable
private fun RowScope.Round(icon: ImageVector, label: String, chosen: Boolean, does: String? = null, onClick: () -> Unit) {
    val c = Backlit.colors
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).selectable(chosen, role = Role.RadioButton, onClick = onClick).padding(vertical = 4.dp)
            .semantics { if (does != null) stateDescription = does },
        Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(56.dp).then(if (chosen) Modifier.clip(CircleShape).background(c.main) else Modifier.control(28.dp)), Alignment.Center) {
            Icon(icon, null, Modifier.size(22.dp), if (chosen) c.onMain else c.ink)
        }
        Text(label, style = if (chosen) Backlit.meta.copy(fontWeight = Backlit.nav.fontWeight) else Backlit.meta, maxLines = 1)
    }
}

internal fun iconOf(platform: String): ImageVector = when (Platform.of(platform)) {
    null, Platform.PC -> Icons.Computer
    Platform.PHONE -> Icons.Phone
    else -> Icons.Pad
}

internal fun iconOf(ownership: Ownership?): ImageVector = when (ownership) {
    null, Ownership.DIGITAL -> Icons.Cloud
    Ownership.DISC -> Icons.Disc
    Ownership.SUBSCRIPTION -> Icons.Pass
    Ownership.BORROWED -> Icons.Swap
}

/** How far in, on what, and whose copy. Each opens the sheet that changes it. */
@Composable
internal fun Facts(entry: GameEntry, openSheet: (Sheet) -> Unit, modifier: Modifier = Modifier) {
    val game = entry.game
    val copy = { openSheet(Sheet(Sheet.Kind.COPY, game.id)) }
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
        // Nobody is part way through a game that waits, and one that is finished has said so above.
        if (game.shelf != Shelf.FINISHED && (game.progress != null || game.shelf != Shelf.BACKLOG)) Fact(game.progress?.let { tr("{1}% through", it) } ?: tr("Set progress"), { openSheet(Sheet(Sheet.Kind.PROGRESS, game.id)) }) { Ring((game.progress ?: 0) / 100f, 24.dp, 4.dp) }
        Fact(entry.platform.ifBlank { tr("Set platform") }, copy) { Icon(iconOf(entry.platform), null, Modifier.size(24.dp)) }
        Fact(if (game.ownership == Ownership.DISC) tr("Disc") else if (game.ownership == Ownership.SUBSCRIPTION && game.service != null && game.service != Service.OTHER) game.service.label else game.ownership?.label ?: tr("Set copy"), copy) { Icon(iconOf(game.ownership), null, Modifier.size(24.dp)) }
    }
}

@Composable
private fun RowScope.Fact(label: String, open: () -> Unit, picture: @Composable () -> Unit) = Column(
    Modifier.weight(1f).fillMaxHeight().heightIn(min = 72.dp).acrylic().clickable(role = Role.Button, onClick = open).padding(start = 12.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
    Arrangement.SpaceBetween,
) {
    Box(Modifier.size(24.dp), Alignment.CenterStart) { picture() }
    Text(label, Modifier.padding(top = 4.dp), style = Backlit.nav, maxLines = 2)
}

@Composable
internal fun GameTabs(tabs: List<GameTab>, open: GameTab, choose: (GameTab) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp).selectableGroup(), Arrangement.spacedBy(8.dp)) { tabs.forEach { Chip(it == open, { choose(it) }, it.label, small = true, role = Role.Tab) } }
}

/** A part of the page with its title over it. */
@Composable
internal fun Part(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    SectionTitle(title, Modifier.padding(horizontal = 20.dp))
    content()
}

internal data class Mark(val label: String, val minutes: Int)

/** The lengths known for a game, shortest first. */
internal fun marksOf(game: Game): List<Mark> = listOf(tr("Story") to game.toStory, tr("With extras") to game.toExtras, tr("Everything") to game.toAll)
    .mapNotNull { (label, minutes) -> minutes?.let { Mark(label, it) } }.sortedBy { it.minutes }
    .ifEmpty { listOfNotNull(game.typicalHours?.let { Mark(if (game.lengthSet) tr("Your estimate") else tr("Usually"), it * 60) }) }

/** How long others took on one line, with the user's own hours running along it. */
@Composable
internal fun TimeToBeat(entry: GameEntry, modifier: Modifier = Modifier) {
    val game = entry.game
    val marks = marksOf(game)
    if (marks.isEmpty()) return
    val fromIgdb = game.toStory != null || game.toExtras != null || game.toAll != null
    Part(tr("How long to beat"), modifier) {
        Slab(Modifier.padding(horizontal = 20.dp).fillMaxWidth(), padding = PaddingValues(20.dp)) {
            val longest = marks.last().minutes
            val end = maxOf(longest, entry.minutes).toFloat()
            val at = marks.map { it.minutes / end }
            if (LocalDensity.current.fontScale > 1.3f) Column(Modifier.padding(bottom = 12.dp), Arrangement.spacedBy(4.dp)) { marks.forEach { Tick(it, Alignment.Start) } }
            else Layout({ marks.forEachIndexed { i, mark -> Tick(mark, if (at[i] > .86f) Alignment.End else Alignment.CenterHorizontally) } }, Modifier.fillMaxWidth().padding(bottom = 12.dp)) { all, room ->
                val placed = all.map { it.measure(room.copy(minWidth = 0)) }
                val gap = 12.dp.roundToPx()
                val lefts = IntArray(placed.size) { i -> (at[i] * room.maxWidth - if (at[i] > .86f) placed[i].width.toFloat() else placed[i].width / 2f).roundToInt().coerceIn(0, room.maxWidth - placed[i].width) }
                // Words that would touch move apart. The marks on the line stay where they are.
                for (i in placed.size - 2 downTo 0) lefts[i] = minOf(lefts[i], lefts[i + 1] - gap - placed[i].width).coerceAtLeast(0)
                for (i in 1 until placed.size) lefts[i] = maxOf(lefts[i], lefts[i - 1] + placed[i - 1].width + gap)
                layout(room.maxWidth, placed.maxOf { it.height }) { placed.forEachIndexed { i, words -> words.place(lefts[i], 0) } }
            }
            val c = Backlit.colors
            Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(12.dp).drawBehind {
                val round = CornerRadius(4.dp.toPx())
                drawRoundRect(c.quiet, cornerRadius = round)
                if (entry.minutes > 0) drawRoundRect(c.edge, size = Size((size.width * entry.minutes / end).coerceAtLeast(8.dp.toPx()), size.height), cornerRadius = round)
                val wide = 2.dp.toPx()
                at.forEach { drawRect(c.ink, Offset((it * size.width - wide / 2).coerceIn(0f, size.width - wide), (-4).dp.toPx()), Size(wide, 20.dp.toPx())) }
            })
            val mine = if (entry.minutes > 0) tr("You are at {1}", hours(entry.minutes)) else null
            if (mine != null || fromIgdb) FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.SpaceBetween) {
                if (mine != null) Text(mine, style = Backlit.meta.copy(fontWeight = Backlit.nav.fontWeight))
                if (fromIgdb) Muted(tr("Times from IGDB"), style = Backlit.meta)
            }
            if (fromIgdb && game.lengthSet && game.typicalHours != null) Muted(tr("You set its usual length to {1}\u00A0h", game.typicalHours), Modifier.padding(top = 4.dp), Backlit.meta)
        }
    }
}

@Composable
private fun Tick(mark: Mark, side: Alignment.Horizontal) = Column(Modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = side) {
    val hours = (mark.minutes + 30) / 60
    if (hours > 0) Numeral("$hours", "h", 28, unitStyle = Backlit.secondary) else Numeral("${mark.minutes}", "min", 28, unitStyle = Backlit.secondary)
    Muted(mark.label, Modifier.padding(top = 4.dp), Backlit.meta, maxLines = 1)
}

/** Everyone else's scores, each on the scale its source uses. Only those that are known. */
@Composable
internal fun Others(game: Game, modifier: Modifier = Modifier) {
    val dials = listOfNotNull(
        game.liked?.let { Dial("$it", it / 100f, "Steam", tr("% liked it"), tr("{1} percent of players on Steam liked it", it)) },
        game.metacritic?.let { Dial("$it", it / 100f, "Metacritic", tr("of 100"), tr("Metacritic, {1} of 100", it)) },
        game.igdbScore?.let { Dial("$it", it / 100f, "IGDB", tr("of 100"), tr("IGDB, {1} of 100", it)) },
        game.others?.let { String.format(Language.locale, "%.1f", it / 20f).let { of5 -> Dial(of5, it / 100f, "RAWG", tr("of 5"), tr("RAWG, {1} of 5", of5)) } },
    )
    if (dials.isEmpty()) return
    Part(tr("What others thought"), modifier) {
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp), if (dials.size == 4) Arrangement.SpaceBetween else Arrangement.spacedBy(28.dp), Arrangement.spacedBy(16.dp),
        ) {
            dials.forEach { dial ->
                Column(Modifier.widthIn(min = 64.dp).clearAndSetSemantics { contentDescription = dial.said }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Ring(dial.part, 64.dp, 5.dp) { Text(dial.value, style = Backlit.section.copy(fontSize = Backlit.writing.fontSize), maxLines = 1) }
                    Text(dial.source, Modifier.padding(top = 8.dp), style = Backlit.meta.copy(fontWeight = Backlit.nav.fontWeight))
                    Muted(dial.scale, style = Backlit.meta)
                }
            }
        }
    }
}

private class Dial(val value: String, val part: Float, val source: String, val scale: String, val said: String)

/** Facts, one to a line. Lines with nothing to say are left out. */
@Composable
internal fun DetailsTable(entry: GameEntry, modifier: Modifier = Modifier) {
    val game = entry.game
    Lines(tr("Your copy"), listOf(
        tr("Edition") to game.edition, tr("Condition") to game.condition?.label.orEmpty(), tr("Lent to") to game.lentTo,
        tr("Paid") to game.paid?.let { paid -> joinDetails(money(paid), perHour(paid, entry.minutes)?.let { tr("{1} an hour", money(it)) }) }.orEmpty(),
        tr("Leaves") to game.leavesOn?.takeIf { game.ownership == Ownership.SUBSCRIPTION }?.let(::fullDay).orEmpty(),
        tr("Barcode") to game.barcode,
    ), modifier)
    Lines(tr("Your verdict"), listOf(
        tr("Awards") to entry.awards.sortedWith(compareByDescending<Award> { it.year }.thenBy { it.kind }).joinToString(", ") { "${it.kind.label} ${it.year}" },
        tr("Dropped for") to game.dropReason?.takeIf { game.shelf == Shelf.DROPPED }?.label.orEmpty(),
        tr("Retro") to game.retroTotal?.takeIf { it > 0 }?.let { tr("{1} of {2} achievements", game.retroDone ?: 0, it) }.orEmpty(),
    ), modifier)
    Lines(tr("Details"), listOf(
        tr("Released") to (game.releasedOn?.let(::fullDay) ?: game.year?.toString().orEmpty()),
        tr("Developer") to game.developer, tr("Publisher") to game.publisher, tr("Genres") to kinds(game.genres), tr("Players") to kinds(game.players),
        tr("Platforms") to game.platforms.split("|").filter { it.isNotBlank() }.joinToString(", "),
    ), modifier)
}

@Composable
private fun Lines(title: String, all: List<Pair<String, String>>, modifier: Modifier) {
    val lines = all.filter { it.second.isNotBlank() }
    if (lines.isEmpty()) return
    Part(title, modifier) {
        Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp)) {
            lines.forEach { (label, value) ->
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
                    Muted(label, Modifier.width(112.dp))
                    Text(value, Modifier.weight(1f), style = Backlit.nav)
                }
            }
        }
    }
}

@Composable
internal fun PlayingNow(players: Int, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().acrylic().padding(16.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Icon(Icons.People, null, Modifier.size(24.dp))
        Column {
            Text(NumberFormat.getIntegerInstance().format(players), style = Backlit.numeral(28))
            Muted(trn(players, "person playing on Steam right now", "playing on Steam right now"), Modifier.padding(top = 4.dp), Backlit.meta)
        }
    }
}

private const val SHOWN = 40

/** The user's achievements on Steam or Xbox. [live] is null while [service] is being asked. */
@Composable
internal fun Achievements(live: Live?, service: String, retry: () -> Unit, modifier: Modifier = Modifier) {
    val all = live?.achievements
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        when {
            live == null -> Muted(tr("Asking {1}", service), Modifier, Backlit.body)
            live.closed && service == "Steam" -> Muted(tr("Steam keeps your achievements private. In Steam, open Edit profile, then Privacy settings, and set Game details to Public."), Modifier, Backlit.body)
            all == null -> {
                Muted(tr("{1} did not answer", service), Modifier, Backlit.body)
                QuietButton(tr("Try again"), retry)
            }
            all.isEmpty() -> Muted(tr("This game has no achievements on {1}", service), Modifier, Backlit.body)
            else -> {
                var shown by rememberSaveable { mutableIntStateOf(SHOWN) }
                val done = all.count { it.done }
                Slab(Modifier.fillMaxWidth(), padding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp)) {
                    Numeral("$done", tr("of {1}", all.size), 44)
                    val c = Backlit.colors
                    Box(Modifier.padding(top = 12.dp, bottom = 12.dp).fillMaxWidth().height(12.dp).clip(RoundedCornerShape(4.dp)).background(c.quiet)) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(done / all.size.toFloat()).background(c.edge))
                    }
                    all.take(shown).forEach { AchievementRow(it) }
                    if (all.size > shown) androidx.compose.material3.TextButton({ shown += SHOWN * 2 }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(tr("Show more"), color = c.ink) }
                }
            }
        }
    }
}

@Composable
private fun AchievementRow(one: Achievement) {
    val c = Backlit.colors
    HorizontalDivider(color = c.line)
    Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(vertical = 12.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        AsyncImage(one.icon, null, Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(c.quiet), contentScale = ContentScale.Crop)
        Column(Modifier.weight(1f)) {
            Text(one.name, style = Backlit.item)
            if (one.about.isNotBlank()) Muted(one.about, Modifier.padding(top = 2.dp), Backlit.meta)
            val more = joinDetails(
                if (one.on != null) day(one.on) else if (one.done) tr("Unlocked") else tr("Not yet"),
                one.share?.let { if (it < 1) tr("under 1% of players have it") else tr("{1}% of players have it", it.roundToInt()) },
            )
            Muted(more, Modifier.padding(top = 2.dp), Backlit.meta)
        }
        if (one.done) Icon(Icons.Check, null, Modifier.size(20.dp))
    }
}

/** How far in, set by dragging around the cover. */
@Composable
internal fun ColumnScope.ProgressForm(model: BacklitViewModel, game: Game, save: (Int) -> Unit) {
    var percent by rememberSaveable { mutableIntStateOf(game.progress ?: 0) }
    val haptics = LocalHapticFeedback.current
    SheetTitle(tr("How far in are you"), game.title)
    Box(
        Modifier.align(Alignment.CenterHorizontally).padding(vertical = 4.dp).size(248.dp)
            .semantics {
                contentDescription = tr("Progress")
                stateDescription = "$percent%"
                progressBarRangeInfo = ProgressBarRangeInfo(percent.toFloat(), 0f..100f, 19)
                setProgress { to -> percent = to.roundToInt().coerceIn(0, 100); true }
            }
            .pointerInput(Unit) {
                fun follow(at: Offset, jump: Boolean) {
                    val turn = atan2(at.x - size.width / 2f, size.height / 2f - at.y) / (2 * PI).toFloat()
                    var to = ((if (turn < 0) turn + 1 else turn) * 100).roundToInt()
                    // The top is both the start and the end. A drag stops there instead of starting over.
                    if (!jump && percent > 70 && to < 30) to = 100
                    if (!jump && percent < 30 && to > 70) to = 0
                    if (to / 5 != percent / 5) haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                    percent = to
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    follow(down.position, jump = true)
                    drag(down.id) { if (it.positionChange() != Offset.Zero) { it.consume(); follow(it.position, jump = false) } }
                }
            },
        Alignment.Center,
    ) {
        Ring(percent / 100f, 248.dp, 20.dp)
        // White on the darkened cover, in both themes.
        OnArt {
            Box(Modifier.size(184.dp).clip(CircleShape).clearAndSetSemantics {}, Alignment.Center) {
                Cover(model.covers.art(game), game.title, 92.dp, Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .55f)))
                Text("$percent%", color = Backlit.colors.ink, style = Backlit.numeral(64), textAlign = TextAlign.Center, maxLines = 1)
            }
        }
    }
    FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        listOf(0, 25, 50, 75, 100).forEach { Chip(percent == it, { percent = it }, "$it%", small = true, role = Role.RadioButton) }
    }
    MainButton(tr("Save"), { save(percent) }, Modifier.fillMaxWidth())
}

private val FactsSaver = Saver<Game, String>({ Json.encodeToString(it) }, { Json.decodeFromString<Game>(it) })

/** What it is played on and how the user has it, together. */
@Composable
internal fun CopyForm(entry: GameEntry, save: (String, Ownership?, Game) -> Unit) {
    var facts by rememberSaveable(stateSaver = FactsSaver) { mutableStateOf(entry.game) }
    var platform by rememberSaveable { mutableStateOf(entry.platform) }
    var ownership by rememberSaveable { mutableStateOf(entry.game.ownership) }
    SheetTitle(tr("Your copy"), entry.game.title)
    SectionTitle(tr("Played on"))
    // A system outside the six stands beside them under its own name.
    val odd = entry.platform.takeIf { it.isNotBlank() && Platform.of(it) == null }
    Options(Platform.entries.map { Triple(it.label, iconOf(it.usual), Platform.of(platform) == it) } + listOfNotNull(odd?.let { Triple(it, Icons.Pad, platform == it) })) { i ->
        val to = Platform.entries.getOrNull(i)
        platform = when {
            to == null -> if (platform == odd) "" else odd!!
            Platform.of(platform) == to -> ""
            // Keep the more exact name that is already there.
            Platform.of(entry.platform) == to -> entry.platform
            else -> to.nameFor(entry.game)
        }
    }
    SectionTitle(tr("Owned as"), Modifier.padding(top = 8.dp))
    Options(Ownership.entries.map { Triple(it.label, iconOf(it), ownership == it) }) { i -> ownership = Ownership.entries[i].takeIf { it != ownership } }
    CopyFacts(facts, ownership) { facts = it }
    MainButton(tr("Save"), { save(platform, ownership, facts) }, Modifier.fillMaxWidth().padding(top = 8.dp))
}

@Composable
internal fun Options(options: List<Triple<String, ImageVector, Boolean>>, choose: (Int) -> Unit) {
    val c = Backlit.colors
    val across = if (LocalDensity.current.fontScale > 1.2f) 1 else 2
    Column(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
        options.withIndex().chunked(across).forEach { row ->
            Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
                row.forEach { (i, option) ->
                    val (label, icon, chosen) = option
                    Row(
                        Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp).then(if (chosen) Modifier.clip(RoundedCornerShape(16.dp)).background(c.main) else Modifier.control(16.dp))
                            .selectable(chosen, role = Role.RadioButton) { choose(i) }.padding(horizontal = 12.dp, vertical = 8.dp),
                        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
                    ) {
                        val ink = if (chosen) c.onMain else c.ink
                        Icon(icon, null, Modifier.size(20.dp), ink)
                        Text(label, color = ink, style = Backlit.nav)
                    }
                }
                if (row.size < across) Box(Modifier.weight(1f))
            }
        }
    }
}

/** The main game this belongs to, or what belongs to it. */
@Composable
internal fun Family(model: BacklitViewModel, entry: GameEntry, entries: List<GameEntry>, open: (Long) -> Unit, modifier: Modifier = Modifier) {
    val main = entry.game.parentId?.let { id -> entries.find { it.game.id == id } }
    val more = entries.under(entry.game.id)
    if (main == null && more.isEmpty()) return
    Part(if (main != null) tr("Belongs to") else tr("Goes with it"), modifier) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            (listOfNotNull(main) + more).forEach { one -> GameRow(model, one, joinDetails(one.game.shelf.label, one.minutes.takeIf { it > 0 }?.let(::hours)), end = { one.game.tenths?.let { Text(score(it), style = Backlit.numeral(20)) } }) { open(one.game.id) } }
        }
    }
}
