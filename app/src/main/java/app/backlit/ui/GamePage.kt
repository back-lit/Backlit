package app.backlit.ui

import app.backlit.within
import app.backlit.data.copyIn
import app.backlit.data.GameCopy
import app.backlit.data.copies
import kotlin.math.abs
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.interaction.MutableInteractionSource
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

enum class GameTab(val english: String) { ABOUT(mark("About")), LOG(mark("Your log")), REVIEWS(mark("Reviews")), CHECKLIST(mark("Checklist")), ACHIEVEMENTS(mark("Achievements")); val label get() = tr(english) }

/** Who made it and when it came out, or the year and genres while the studio is unknown. */
internal fun madeBy(game: Game): String {
    // The wishlist counts down to the day further on.
    val out = game.releasedOn.takeIf { game.shelf != Shelf.WISHLIST }?.let { on ->
        if (on > LocalDate.now().toEpochDay()) release(on) else LocalDate.ofEpochDay(on).format(dates("MMMM yyyy"))
    } ?: game.year?.toString()
    return if (game.developer.isEmpty()) joinDetails(out, kinds(game.genres)) else joinDetails(game.developer, out)
}

/** Where the game stands, and everything that changes it. Moving to some shelves asks a word first. */
@Composable
internal fun ShelfMenu(model: BacklitViewModel, entry: GameEntry, openSheet: (Sheet) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    val game = entry.game
    val shelf = game.shelf
    fun leave(act: () -> Unit) = { open = false; act() }
    fun sheet(kind: Sheet.Kind) = leave { openSheet(Sheet(kind, game.id)) }
    Box(modifier) {
        val touch = remember { MutableInteractionSource() }
        Row(
            Modifier.fillMaxWidth().pressScale(touch).control(26.dp).clickable(touch, androidx.compose.material3.ripple(), onClickLabel = tr("Move it, or change how you play it"), role = Role.DropdownList) { open = true }
                .heightIn(min = 52.dp).padding(start = 16.dp, end = 12.dp),
            Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
        ) {
            Text(if (shelf == Shelf.PLAYING) game.status?.label ?: shelf.label else if (shelf == Shelf.BACKLOG && game.queued != null) tr("Up next") else shelf.label, style = Backlit.item, maxLines = 1)
            Icon(Icons.Down, null, Modifier.size(20.dp))
        }
        DropdownMenu(open, { open = false }) {
            @Composable fun one(label: String, on: Boolean, act: () -> Unit) = DropdownMenuItem({ Text(label) }, act, Modifier.semantics { selected = on }, trailingIcon = { if (on) Icon(Icons.Check, null) })
            Shelf.entries.forEach { to -> one(to.label, shelf == to && (to != Shelf.PLAYING || game.status == null), leave { if (shelf == to) { if (to == Shelf.PLAYING) model.setMode(game.id, null) } else moveTo(model, entry, to, openSheet) }) }
            HorizontalDivider(color = Backlit.colors.line)
            if (shelf == Shelf.PLAYING) {
                Mode.entries.forEach { m -> one(m.label, game.status == m, leave { model.setMode(game.id, m) }) }
                HorizontalDivider(color = Backlit.colors.line)
            }
            if (shelf == Shelf.DROPPED) DropdownMenuItem({ Text(tr("Why you dropped it")) }, sheet(Sheet.Kind.DROP))
            if (shelf == Shelf.BACKLOG || shelf == Shelf.WISHLIST) DropdownMenuItem({ Text(if (game.queued == null) tr("Add to Up next") else tr("Take out of Up next")) }, leave { model.queue(game.id, game.queued == null) })
            val lists = game.listNames
            DropdownMenuItem({ Text(if (lists.isEmpty()) tr("Lists") else tr("Lists, {1}", lists.size)) }, sheet(Sheet.Kind.LISTS))
            DropdownMenuItem({ Text(tr("Your copy")) }, sheet(Sheet.Kind.COPY))
        }
    }
}

/** The hours beside how long it usually takes. A tap says how far in, in percent. */
@Composable
internal fun Along(entry: GameEntry, openSheet: (Sheet) -> Unit, modifier: Modifier = Modifier) {
    val game = entry.game
    val c = Backlit.colors
    val part = game.progress?.let { it / 100f } ?: game.lengthHours?.takeIf { it > 0 && entry.minutes > 0 }?.let { (entry.minutes / 60f / it).coerceAtMost(1f) }
    val played = entry.minutes.takeIf { it > 0 }?.let(::hours)
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = tr("Set progress"), role = Role.Button) { openSheet(Sheet(Sheet.Kind.PROGRESS, game.id)) }.heightIn(min = 48.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        if (part != null) Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(c.ink.copy(alpha = .24f))) { Box(Modifier.fillMaxHeight().fillMaxWidth(part).clip(RoundedCornerShape(2.dp)).background(c.ink)) }
        Text(
            if (game.progress != null) joinDetails(played, tr("{1}% through", game.progress)) else if (part != null) tr("{1} of {2}", played!!, hours(game.lengthHours!! * 60)) else played?.let { tr("{1} played", it) } ?: tr("Set progress"),
            style = Backlit.nav, maxLines = 1,
        )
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

private fun copyOf(game: Game) = if (game.ownership == Ownership.SUBSCRIPTION && game.service != null && game.service != Service.OTHER) game.service.label else game.ownership?.label

/** Words with a line under the open one. [count] is said after the name of a tab. */
@Composable
internal fun GameTabs(tabs: List<GameTab>, open: GameTab, choose: (GameTab) -> Unit, modifier: Modifier = Modifier, count: (GameTab) -> Int = { 0 }) {
    WordTabs(tabs.map { tab -> joinWords(tab.label, count(tab).takeIf { it > 0 }?.toString()) }, tabs.indexOf(open), modifier) { choose(tabs[it]) }
}

internal fun joinWords(first: String, second: String?) = if (second == null) first else "$first\u00A0$second"

/** A part of the page with its title over it. */
@Composable
internal fun Part(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    SectionTitle(title, Modifier.padding(horizontal = 20.dp))
    content()
}

internal data class Mark(val label: String, val minutes: Int)

/** The lengths known for a game, shortest first. */
internal fun marksOf(game: Game): List<Mark> = listOf(tr("Story"), tr("With extras"), tr("Everything")).zip(game.times)
    .mapNotNull { (label, minutes) -> minutes?.let { Mark(label, it) } }.sortedBy { it.minutes }
    .ifEmpty { listOfNotNull(game.typicalHours?.let { Mark(if (game.lengthSet) tr("Your estimate") else tr("Usually"), it * 60) }) }

/** How long others took on one line, with the user's own hours running along it. */
@Composable
internal fun TimeToBeat(entry: GameEntry, modifier: Modifier = Modifier, tempo: Double? = null) {
    val game = entry.game
    val marks = marksOf(game)
    if (marks.isEmpty()) return
    val fromIgdb = game.times.any { it != null }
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
            // Close to what most take, it says nothing new.
            if (tempo != null && abs(tempo - 1) >= .1 && !game.lengthSet && game.shelf != Shelf.FINISHED) game.lengthHours?.let {
                Text(tr("Usually {1}\u00A0h, about {2}\u00A0h for you", it, (it * tempo).roundToInt().coerceAtLeast(1)), Modifier.padding(top = 8.dp), style = Backlit.meta.copy(fontWeight = Backlit.nav.fontWeight))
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
internal fun DetailsTable(entry: GameEntry, modifier: Modifier = Modifier, openCopy: (() -> Unit)? = null) {
    val game = entry.game
    Lines(tr("Your copy"), listOf(
        tr("Played on") to entry.platform.ifBlank { if (openCopy != null) tr("Set platform") else "" },
        tr("Owned as") to (copyOf(game) ?: if (openCopy != null) tr("Set copy") else ""),
        tr("Also on") to game.copies.drop(1).joinToString(", ") { joinWords(it.platform, it.ownership?.let { o -> "(${o.label.within()})" }).trim() },
        tr("Edition") to game.edition, tr("Condition") to game.condition?.label.orEmpty(), tr("Lent to") to game.lentTo,
        tr("Paid") to game.paid?.let { paid -> joinDetails(money(paid), perHour(paid, entry.minutes)?.let { tr("{1} an hour", money(it)) }) }.orEmpty(),
        tr("Leaves") to game.leavesOn?.takeIf { game.ownership == Ownership.SUBSCRIPTION }?.let(::fullDay).orEmpty(),
        tr("Barcode") to game.barcode,
    ), modifier, openCopy)
    Lines(tr("Your verdict"), listOf(
        tr("Awards") to entry.awards.sortedWith(compareByDescending<Award> { it.year }.thenBy { it.kind }).joinToString(", ") { "${it.kind.label} ${it.year}" },
        tr("Dropped for") to game.dropReason?.takeIf { game.shelf == Shelf.DROPPED }?.label.orEmpty(),
    ), modifier)
    Lines(tr("Details"), listOf(
        tr("Released") to (game.releasedOn?.let(::fullDay) ?: game.year?.toString().orEmpty()),
        tr("Developer") to game.developer, tr("Publisher") to game.publisher, tr("Genres") to kinds(game.genres), tr("Players") to kinds(game.players),
        tr("Platforms") to game.platforms.split("|").filter { it.isNotBlank() }.joinToString(", "),
    ), modifier)
}

@Composable
private fun Lines(title: String, all: List<Pair<String, String>>, modifier: Modifier, change: (() -> Unit)? = null) {
    val lines = all.filter { it.second.isNotBlank() }
    if (lines.isEmpty()) return
    Part(title, modifier) {
        Column(if (change == null) Modifier.padding(horizontal = 20.dp) else Modifier.clickable(onClickLabel = tr("Change your copy"), role = Role.Button, onClick = change).padding(horizontal = 20.dp, vertical = 4.dp), Arrangement.spacedBy(12.dp)) {
            lines.forEach { (label, value) ->
                Row(if (change == null) Modifier.fillMaxWidth().semantics(mergeDescendants = true) {} else Modifier.fillMaxWidth()) {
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
    SheetTitle(tr("How far in are you?"), game.title)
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
internal fun CopyForm(entry: GameEntry, save: (List<GameCopy>, Game) -> Unit) {
    var facts by rememberSaveable(stateSaver = FactsSaver) { mutableStateOf(entry.game) }
    // One line for each copy. The first is the one the game page names.
    var copies by rememberSaveable { mutableStateOf(ArrayList((if (entry.game.moreCopies.isBlank()) listOf(GameCopy(entry.platform, entry.game.ownership)) else entry.game.copies).map { it.line })) }
    var at by rememberSaveable { mutableIntStateOf(0) }
    val all = copies.map(::copyIn)
    val here = all[at.coerceAtMost(all.lastIndex)]
    fun change(to: GameCopy) { copies = ArrayList(copies.mapIndexed { i, line -> if (i == at) to.line else line }) }
    SheetTitle(tr("Your copy"), entry.game.title)
    if (all.size > 1) Strip(8.dp) { items(all.size) { i -> Chip(i == at, { at = i }, all[i].platform.ifBlank { tr("Copy {1}", i + 1) }, small = true, role = Role.RadioButton) } }
    SectionTitle(tr("Played on"))
    // A system outside the six stands beside them under its own name.
    val odd = remember(at) { here.platform.takeIf { it.isNotBlank() && Platform.of(it) == null } }
    val exact = remember(at) { here.platform }
    val platform = here.platform
    Options(Platform.entries.map { Triple(it.label, iconOf(it.usual), Platform.of(platform) == it) } + listOfNotNull(odd?.let { Triple(it, Icons.Pad, platform == it) })) { i ->
        val to = Platform.entries.getOrNull(i)
        change(here.copy(platform = when {
            to == null -> if (platform == odd) "" else odd!!
            Platform.of(platform) == to -> ""
            // Keep the more exact name that is already there.
            Platform.of(exact) == to -> exact
            else -> to.nameFor(entry.game)
        }))
    }
    SectionTitle(tr("Owned as"), Modifier.padding(top = 8.dp))
    Options(Ownership.entries.map { Triple(it.label, iconOf(it), here.ownership == it) }) { i -> change(here.copy(ownership = Ownership.entries[i].takeIf { it != here.ownership })) }
    if (at == 0) CopyFacts(facts, here.ownership) { facts = it }
    FlowRow(Modifier.padding(top = 4.dp), Arrangement.spacedBy(8.dp)) {
        // An empty one to fill in is enough.
        if (all.none { it.platform.isBlank() && it.ownership == null }) TextButton({ copies = ArrayList(copies + GameCopy("", null).line); at = copies.lastIndex }, Modifier.heightIn(min = 48.dp)) { Text(tr("Another copy"), color = Backlit.colors.ink) }
        if (all.size > 1) TextButton({ copies = ArrayList(copies.filterIndexed { i, _ -> i != at }); at = 0 }, Modifier.heightIn(min = 48.dp)) { Text(tr("Remove this copy"), color = Backlit.colors.ink) }
    }
    MainButton(tr("Save"), { save(all, facts) }, Modifier.fillMaxWidth().padding(top = 8.dp))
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
